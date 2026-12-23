#!/usr/bin/env python3
"""漫藏 v3.1 版本清单发布脚本（仅用 Python 标准库）。

职责：
  1. fetch-latest：读取仓库 latest 正式 Release，保存 JSON 供后续校验（供 GitHub Actions 使用）。
  2. build：校验正式 APK 的附件名、SHA-256、包名 / versionCode / versionName（纯 Python 解析二进制
     AndroidManifest.xml）、签名证书摘要（由 apksigner 提供），再生成只含 version.json 与 index.html
     的静态部署目录。
  3. verify-latest：部署前再次核对 latest 正式 Release 的 tag 与待部署 version.json 是否一致，
     防止旧任务覆盖更高版本。

安全边界：
  - 不读取、不打印、不上传签名密钥；签名校验只比较证书 SHA-256 摘要；
  - 发布正式版前必须先上传 APK 与 SHA256SUMS.txt；校验失败立即失败退出，保留旧清单；
  - version.json 始终重新读取仓库 latest，不信任触发事件里的旧版本号。
"""
from __future__ import annotations

import argparse
import hashlib
import json
import os
import re
import shutil
import struct
import sys
import urllib.error
import urllib.request
import zipfile
from datetime import datetime, timezone
from pathlib import Path

PACKAGE_NAME = "com.mancang.shelf"
CHANNEL_STABLE = "stable"
PINNED_CERT_SHA256 = "603992deaa338b9583c5cfcf4481d075206601c264af8203bcd87aadcd6ff90b"
STRICT_VERSION = re.compile(r"^(0|[1-9][0-9]{0,8})\.(0|[1-9][0-9]{0,8})\.(0|[1-9][0-9]{0,8})$")
# 正式 Release 标签支持 X.Y.Z；也兼容用户要求的两段小版本 X.Y（如 v3.51），
# 此时 APK 附件名按原标签（mancang-v3.51.apk），version.json 规范化为 X.Y.0 以兼容应用内严格三段版本解析。
STRICT_TAG = re.compile(r"^v(0|[1-9][0-9]{0,8})\.(0|[1-9][0-9]{0,8})(?:\.(0|[1-9][0-9]{0,8}))?$")
SHA_LINE = re.compile(r"^([0-9a-fA-F]{64})\s+\*?(.+?)\s*$")

ATTR_VERSION_CODE = 0x0101021B
ATTR_VERSION_NAME = 0x0101021C
ATTR_VERSION_CODE_MAJOR = 0x0101021D


def fail(message: str) -> "None":
    print(f"::error::{message}", file=sys.stderr)
    raise SystemExit(1)


def sha256_file(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(1024 * 1024), b""):
            h.update(chunk)
    return h.hexdigest()


# ----------------------------- 二进制 AndroidManifest.xml 解析 -----------------------------

def _u16(data: bytes, off: int) -> int:
    if off < 0 or off + 2 > len(data):
        raise ValueError("AXML 越界读取 u16")
    return struct.unpack_from("<H", data, off)[0]


def _u32(data: bytes, off: int) -> int:
    if off < 0 or off + 4 > len(data):
        raise ValueError("AXML 越界读取 u32")
    return struct.unpack_from("<I", data, off)[0]


def _decode_len8(data: bytes, p: int) -> tuple[int, int]:
    b0 = data[p]
    p += 1
    if b0 & 0x80:
        value = ((b0 & 0x7F) << 8) | data[p]
        return value, p + 1
    return b0, p


def _decode_len16(data: bytes, p: int) -> tuple[int, int]:
    v = _u16(data, p)
    p += 2
    if v & 0x8000:
        value = ((v & 0x7FFF) << 16) | _u16(data, p)
        return value, p + 2
    return v, p


def _parse_string_pool(chunk: bytes) -> list[str]:
    string_count = _u32(chunk, 8)
    flags = _u32(chunk, 16)
    strings_start = _u32(chunk, 20)
    header_size = _u16(chunk, 2)
    utf8 = bool(flags & 0x100)
    offsets_base = header_size
    if string_count > 5_000_000:
        raise ValueError("字符串池异常")
    strings: list[str] = []
    for i in range(string_count):
        off = _u32(chunk, offsets_base + i * 4)
        p = strings_start + off
        if p <= 0 or p >= len(chunk):
            raise ValueError("字符串偏移越界")
        if utf8:
            _, p = _decode_len8(chunk, p)  # 字符数（UTF-16 单元数）
            byte_len, p = _decode_len8(chunk, p)
            if p + byte_len > len(chunk):
                raise ValueError("UTF-8 字符串越界")
            strings.append(chunk[p:p + byte_len].decode("utf-8"))
        else:
            char_len, p = _decode_len16(chunk, p)
            end = p + char_len * 2
            if end > len(chunk):
                raise ValueError("UTF-16 字符串越界")
            strings.append(chunk[p:end].decode("utf-16-le"))
    return strings


def _attr_value(
    strings: list[str],
    raw_idx: int,
    data_type: int,
    data_val: int,
) -> object:
    if data_type == 0x03:  # TYPE_STRING
        if data_val >= len(strings):
            raise ValueError("属性字符串下标越界")
        return strings[data_val]
    if data_type in (0x10, 0x11, 0x12):  # INT_DEC / INT_HEX / INT_BOOLEAN
        return data_val
    if raw_idx != 0xFFFFFFFF and raw_idx < len(strings):
        return strings[raw_idx]
    return data_val


def parse_apk_manifest(apk_path: Path) -> dict[str, object]:
    with zipfile.ZipFile(apk_path, "r") as zf:
        try:
            data = zf.read("AndroidManifest.xml")
        except KeyError:
            raise ValueError("APK 缺少 AndroidManifest.xml")
    if len(data) < 8 or _u16(data, 0) != 0x0003:
        raise ValueError("AndroidManifest.xml 不是二进制 AXML")
    header_size = _u16(data, 2)
    pos = header_size
    strings: list[str] | None = None
    resource_map: list[int] = []
    while pos + 8 <= len(data):
        ctype, chdr, csize = struct.unpack_from("<HHI", data, pos)
        if csize < 8 or pos + csize > len(data):
            raise ValueError("AXML chunk 长度异常")
        chunk = data[pos:pos + csize]
        if ctype == 0x0001:
            strings = _parse_string_pool(chunk)
        elif ctype == 0x0180:
            n = max(0, (csize - chdr) // 4)
            resource_map = [_u32(chunk, chdr + i * 4) for i in range(n)]
        elif ctype == 0x0102:  # START_ELEMENT
            if strings is None:
                raise ValueError("AXML 缺少字符串池")
            if csize < 16 + 20:
                raise ValueError("START_ELEMENT 长度不足")
            name_idx = _u32(chunk, 20)
            root_name = strings[name_idx] if name_idx < len(strings) else ""
            attr_start = _u16(chunk, 24)
            attr_size = _u16(chunk, 26)
            attr_count = _u16(chunk, 28)
            if attr_size < 20:
                raise ValueError("属性步长异常")
            attrs_off = 16 + attr_start
            if attr_count > 10_000:
                raise ValueError("属性数量异常")
            attrs: list[dict[str, object]] = []
            for i in range(attr_count):
                a = attrs_off + i * attr_size
                if a + 20 > csize:
                    raise ValueError("属性越界")
                ans = _u32(chunk, a)
                aname = _u32(chunk, a + 4)
                raw_idx = _u32(chunk, a + 8)
                data_type = chunk[a + 15]
                data_val = _u32(chunk, a + 16)
                name = strings[aname] if aname < len(strings) else ""
                ns = strings[ans] if ans < len(strings) else ""
                res_id = resource_map[aname] if aname < len(resource_map) else None
                attrs.append(
                    {
                        "ns": ns,
                        "name": name,
                        "res_id": res_id,
                        "raw": strings[raw_idx] if raw_idx != 0xFFFFFFFF and raw_idx < len(strings) else None,
                        "type": data_type,
                        "value": _attr_value(strings, raw_idx, data_type, data_val),
                    }
                )
            if root_name != "manifest":
                raise ValueError(f"根节点不是 manifest：{root_name!r}")

            package = None
            version_code = None
            version_name = None
            version_code_major = 0
            for attr in attrs:
                name = attr["name"]
                res_id = attr["res_id"]
                raw = attr["raw"]
                value = attr["value"]
                if name == "package" and not attr["ns"]:
                    package = raw if isinstance(raw, str) else (value if isinstance(value, str) else None)
                if res_id == ATTR_VERSION_CODE or (res_id is None and name == "versionCode"):
                    if isinstance(value, int):
                        version_code = value
                    elif isinstance(raw, str) and raw.isdigit():
                        version_code = int(raw)
                if res_id == ATTR_VERSION_CODE_MAJOR or (res_id is None and name == "versionCodeMajor"):
                    if isinstance(value, int):
                        version_code_major = value
                if res_id == ATTR_VERSION_NAME or (res_id is None and name == "versionName"):
                    if isinstance(raw, str) and raw:
                        version_name = raw
                    elif isinstance(value, str) and value:
                        version_name = value
            if package is None or version_code is None or version_name is None:
                raise ValueError("AndroidManifest.xml 缺少 package / versionCode / versionName")
            full_code = (version_code_major << 32) | version_code
            return {"packageName": package, "versionCode": full_code, "versionName": version_name}
        pos += csize
    raise ValueError("AXML 中没有找到 START_ELEMENT")


# ----------------------------- 校验与生成 -----------------------------

def normalize_utc_iso(raw: str) -> str:
    value = (raw or "").strip()
    if not value:
        raise ValueError("publishedAt 为空")
    try:
        dt = datetime.fromisoformat(value.replace("Z", "+00:00"))
    except ValueError as exc:
        raise ValueError(f"publishedAt 不是合法 ISO 8601：{raw!r}") from exc
    if dt.tzinfo is None:
        raise ValueError("publishedAt 必须带时区（UTC）")
    return dt.astimezone(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")


def sanitize_notes(raw: str) -> str:
    cleaned = "".join(ch for ch in (raw or "") if ch in "\n\r\t" or ord(ch) >= 0x20)
    return cleaned.strip()[:2000]


def find_checksum(sums_path: Path, apk_name: str) -> str:
    found: list[str] = []
    for line in sums_path.read_text(encoding="utf-8").splitlines():
        m = SHA_LINE.match(line.strip())
        if not m:
            continue
        digest, name = m.group(1).lower(), m.group(2)
        if Path(name).name == apk_name:
            found.append(digest)
    if len(found) != 1:
        raise ValueError(f"SHA256SUMS.txt 中 {apk_name} 的校验行数量为 {len(found)}")
    return found[0]


def load_latest_release(repo: str, token: str | None) -> dict:
    url = f"https://api.github.com/repos/{repo}/releases/latest"
    headers = {
        "Accept": "application/vnd.github+json",
        "User-Agent": "mancang-version-publisher",
        "X-GitHub-Api-Version": "2022-11-28",
    }
    if token:
        headers["Authorization"] = f"Bearer {token}"
    req = urllib.request.Request(url, headers=headers)
    try:
        with urllib.request.urlopen(req, timeout=30) as resp:
            raw = resp.read()
    except urllib.error.HTTPError as exc:
        body = exc.read().decode("utf-8", "replace")[:300]
        raise RuntimeError(f"读取 latest Release 失败：HTTP {exc.code} {body}") from exc
    except Exception as exc:  # noqa: BLE001
        raise RuntimeError(f"读取 latest Release 失败：{exc}") from exc
    data = json.loads(raw.decode("utf-8"))
    if not isinstance(data, dict):
        raise RuntimeError("latest Release 响应不是 JSON 对象")
    return data


def normalized_version_name(tag: str) -> str:
    """把合法 Release 标签规范化为严格 X.Y.Z：两段 vX.Y 规范化为 X.Y.0。"""
    raw = tag[1:]
    return raw if STRICT_VERSION.fullmatch(raw) else f"{raw}.0"


def normalized_tag(tag: str) -> str:
    return f"v{normalized_version_name(tag)}"


def validate_release_meta(rel: dict) -> tuple[str, str, str]:
    if rel.get("draft") or rel.get("prerelease"):
        raise ValueError("latest Release 不是正式发布（draft/prerelease）")
    tag = str(rel.get("tag_name") or "").strip()
    if not STRICT_TAG.fullmatch(tag):
        raise ValueError(f"最新 Release 标签不是 vX.Y.Z 或 vX.Y 稳定版本：{tag!r}")
    published = normalize_utc_iso(str(rel.get("published_at") or ""))
    notes = sanitize_notes(str(rel.get("body") or ""))
    return tag, published, notes


def cmd_fetch_latest(args: argparse.Namespace) -> int:
    token = os.environ.get(args.token_env or "", "") or None
    try:
        rel = load_latest_release(args.repo, token)
        tag, _, _ = validate_release_meta(rel)
    except Exception as exc:  # noqa: BLE001
        fail(str(exc))
    out = Path(args.out)
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_text(json.dumps(rel, ensure_ascii=False, indent=2), encoding="utf-8")
    print(tag)
    return 0


def cmd_verify_latest(args: argparse.Namespace) -> int:
    token = os.environ.get(args.token_env or "", "") or None
    try:
        rel = load_latest_release(args.repo, token)
        latest_tag, _, _ = validate_release_meta(rel)
        manifest = json.loads(Path(args.manifest).read_text(encoding="utf-8"))
        expected_tag = str(manifest.get("tag") or "")
        if not expected_tag.startswith("v") or not STRICT_VERSION.fullmatch(expected_tag[1:]):
            raise ValueError("待部署 version.json 的 tag 非法")
    except Exception as exc:  # noqa: BLE001
        fail(str(exc))
    same = normalized_tag(latest_tag) == expected_tag
    print("true" if same else "false")
    if not same:
        print(
            f"latest 已是 {latest_tag}，而待部署清单为 {expected_tag}；跳过旧任务部署，等待最新任务生成。",
            file=sys.stderr,
        )
    return 0


def cmd_build(args: argparse.Namespace) -> int:
    try:
        release_meta: dict | None = None
        if args.release_json:
            rel = json.loads(Path(args.release_json).read_text(encoding="utf-8"))
            rel_tag, rel_published, rel_notes = validate_release_meta(rel)
            assets = rel.get("assets") or []
            tag = args.tag or rel_tag
            if tag != rel_tag:
                raise ValueError(f"--tag {tag} 与 latest Release {rel_tag} 不一致")
            published_raw = rel_published
            notes_raw = rel_notes
            assets_by_name = {str(a.get("name")): int(a.get("size") or 0) for a in assets if isinstance(a, dict)}
            release_meta = {"tag": rel_tag, "assets": assets_by_name}
        else:
            if not args.tag or not args.published_at:
                raise ValueError("本地模式需要 --tag 与 --published-at")
            tag = args.tag.strip()
            if not STRICT_TAG.fullmatch(tag):
                raise ValueError(f"标签不是 vX.Y.Z 稳定版本：{tag!r}")
            published_raw = args.published_at
            notes_raw = args.notes or ""

        raw_version_name = tag[1:]
        version_name = normalized_version_name(tag)
        # 解析 APK 并校验
        apk_path = Path(args.apk)
        if not apk_path.is_file():
            raise ValueError(f"APK 不存在：{apk_path}")
        # 附件名跟随原始 Release 标签（如 v3.51 -> mancang-v3.51.apk）
        expected_apk_name = f"mancang-v{raw_version_name}.apk"
        if apk_path.name != expected_apk_name:
            raise ValueError(f"附件名必须为 {expected_apk_name}，实际为 {apk_path.name}")
        if release_meta is not None:
            if release_meta["assets"].get(expected_apk_name, 0) <= 0:
                raise ValueError(f"latest Release 缺少正式 APK 附件 {expected_apk_name}（或大小为 0）")
            if release_meta["assets"].get("SHA256SUMS.txt", 0) <= 0:
                raise ValueError("latest Release 缺少 SHA256SUMS.txt")

        # 签名证书摘要（apksigner 已在工作流中验证 APK 签名整体有效性，这里核对固定证书指纹）
        cert = (args.cert_sha256 or "").strip().lower().replace(":", "")
        if args.require_cert and not cert:
            raise ValueError("缺少签名证书 SHA-256 摘要（需先通过 apksigner verify --print-certs 获取）")
        if cert and cert != PINNED_CERT_SHA256:
            raise ValueError(f"签名证书 SHA-256 不匹配：{cert}")

        sums_path = Path(args.sums)
        if not sums_path.is_file():
            raise ValueError(f"SHA256SUMS.txt 不存在：{sums_path}")
        expected_sha = find_checksum(sums_path, expected_apk_name)
        actual_sha = sha256_file(apk_path)
        if actual_sha != expected_sha:
            raise ValueError(f"APK SHA-256 与 SHA256SUMS.txt 不一致：{actual_sha} != {expected_sha}")

        try:
            manifest_info = parse_apk_manifest(apk_path)
        except Exception as exc:  # noqa: BLE001
            raise ValueError(f"解析 APK AndroidManifest.xml 失败：{exc}") from exc
        if manifest_info["packageName"] != PACKAGE_NAME:
            raise ValueError(f"APK 包名不匹配：{manifest_info['packageName']}")
        if manifest_info["versionName"] != raw_version_name:
            raise ValueError(
                f"APK versionName {manifest_info['versionName']} 与发布标签 {tag} 不一致"
            )
        version_code = int(manifest_info["versionCode"])
        if version_code <= 0 or version_code > 2_100_000_000:
            raise ValueError(f"APK versionCode 非法：{version_code}")

        published_at = normalize_utc_iso(published_raw)
        notes = sanitize_notes(notes_raw)
        manifest = {
            "schemaVersion": 1,
            "packageName": PACKAGE_NAME,
            "channel": CHANNEL_STABLE,
            "versionName": version_name,
            "versionCode": version_code,
            "tag": normalized_tag(tag),
            "publishedAt": published_at,
            "notes": notes,
        }

        site_index = Path(args.site_dir) / "index.html"
        if not site_index.is_file():
            raise ValueError(f"缺少静态入口：{site_index}")
        out_dir = Path(args.out_dir)
        if out_dir.exists():
            for child in out_dir.iterdir():
                if child.is_dir():
                    shutil.rmtree(child)
                else:
                    child.unlink()
        out_dir.mkdir(parents=True, exist_ok=True)
        (out_dir / "version.json").write_text(
            json.dumps(manifest, ensure_ascii=False, separators=(",", ":")) + "\n",
            encoding="utf-8",
        )
        shutil.copyfile(site_index, out_dir / "index.html")
        files = sorted(p.name for p in out_dir.iterdir())
        if files != ["index.html", "version.json"]:
            raise ValueError(f"部署目录内容异常：{files}")

        echo = os.environ.get("GITHUB_STEP_SUMMARY")
        summary = (
            f"### 版本清单生成成功\n\n"
            f"- 标签：`{tag}`\n"
            f"- 包名：`{PACKAGE_NAME}`\n"
            f"- versionName：`{version_name}`\n"
            f"- versionCode：`{version_code}`\n"
            f"- 发布时间（UTC）：`{published_at}`\n"
            f"- APK SHA-256：`{actual_sha}`\n"
            f"- 证书校验：{'通过（固定指纹）' if cert else '本地模式未提供 apksigner 摘要'}\n"
        )
        if echo:
            with open(echo, "a", encoding="utf-8") as f:
                f.write(summary)
        print(summary)
        return 0
    except Exception as exc:  # noqa: BLE001
        fail(str(exc))


def build_parser() -> argparse.ArgumentParser:
    p = argparse.ArgumentParser(description="漫藏版本清单发布脚本")
    sub = p.add_subparsers(dest="command", required=True)

    f = sub.add_parser("fetch-latest", help="读取 latest 正式 Release 到 JSON 文件")
    f.add_argument("--repo", required=True)
    f.add_argument("--token-env", default="GITHUB_TOKEN")
    f.add_argument("--out", required=True)
    f.set_defaults(func=cmd_fetch_latest)

    v = sub.add_parser("verify-latest", help="核对待部署 version.json 的 tag 是否仍等于 latest")
    v.add_argument("--repo", required=True)
    v.add_argument("--token-env", default="GITHUB_TOKEN")
    v.add_argument("--manifest", required=True)
    v.set_defaults(func=cmd_verify_latest)

    b = sub.add_parser("build", help="校验 APK / 校验和 / 清单并生成部署目录")
    b.add_argument("--release-json")
    b.add_argument("--apk", required=True)
    b.add_argument("--sums", required=True)
    b.add_argument("--tag")
    b.add_argument("--published-at")
    b.add_argument("--notes", default="")
    b.add_argument("--cert-sha256", default="")
    b.add_argument("--require-cert", action="store_true")
    b.add_argument("--site-dir", default="site")
    b.add_argument("--out-dir", required=True)
    b.set_defaults(func=cmd_build)
    return p


def main() -> int:
    args = build_parser().parse_args()
    return args.func(args)


if __name__ == "__main__":
    raise SystemExit(main())