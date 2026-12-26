# 漫藏（Mancang）

一款**本地优先**的 Android 离线漫画书架与阅读器：把本机图片整理成「漫画 → 章节 → 图片」，在书架里分类阅读，支持文件夹 / ZIP / CBZ 批量导入与追加、**系统分享 / 打开方式 / 专用接口 V1 从其他应用导入一话**、**专用接口 V2 供其他应用批量追加章节（1～200 个 ZIP/CBZ，可为每个 ZIP 指定插入到目标作品的第几话，已有章节自动顺延，未指定仍追加末尾）**、**v3.4 ZIP 一键定位追加（按压缩包文件名里的话号找空位插入，位置冲突不覆盖不顺延）**、**v3.5 开放外部「ZIP 一键定位导入」接口 V3（其他软件一次发送 1～200 个 ZIP/CBZ，按包名话号空位插入到已有作品，不新建、不覆盖、不顺延）**、**v3.6 扩展 V2 批量追加接口**：新增可选 `SELECT_BOOK=true` 总选书模式（不要求 `BOOK_TITLE`，直接进入已有作品选择页、搜索框为空不预选作品），发送端如「网页抓图」v1.10.0 可免输入书名直接选书追加；**v3.51 起 V2 / V3 共用统一 `SELECT_BOOK` 规则，外部预览页支持「更换目标作品」**；**v3.52 新增**：应用内「批量设置章节缩略图（图片 / ZIP 自动匹配）」、V1 新建作品时可选携带书架封面 + 详情图、**外部接口 V4「设置封面 / 详情图 / 章节缩略图」**（对已入库作品补设，不删书、不重导，未传入项保持原样）；**v3.53 新增**：**单话阅读页自动播放（速度与全集共用 1～1000 dp/s 调节）**、**全集播放顶栏「选话」选择从哪一话开始播放**、**全集右侧手指推动快速滑块（拖动大跨度定位并暂停自动播放）**；旧版 V2 调用完全兼容，应用内末尾或中间插入新话（章节序号可选、纯数字、按位置限定范围、同书唯一、手动改号）、**章节缩略图默认「自动·人物优先」（从倒数第二张起逐张离线检测人物，命中裁 3:4 480×640，找不到人物回退旧规则；模型内置随 APK 打包，无网也能用）**、**章节自定义封面（单章裁剪 / 应用内批量 / 外部 V4）**、阅读位置精确恢复与百分比进度、阅读状态、**话内相邻图片 0 px 无缝的条漫阅读**、**全集连续阅读与自动播放（跨章节 0 px 首尾相接，v3.5 起自动播放速度在 1～1000 dp/s 间自定义，最高 1000）**、**应用锁（4～8 位数字密码，清后台重进需解锁）**、备份恢复、读者/作者双模式。**v3.54 新增/调整**：章节缩略图、书架封面、详情图默认**按原图比例保存**（不裁、不放大，仅最长边超限时等比缩小；章节缩略图上限 1600px / 书架封面 1200px / 详情图 2000px），**章节列表固定 48dp 行高、宽度按原图比例自适应（24～140dp）并完整显示**；外部 V4 新增 `CROP_MODE = ORIGINAL（默认）/ COVER`，应用内批量缩略图可选择「原图比例 / 3:4 裁剪」，单章手动裁剪仍为可缩放平移的 3:4 COVER（并修复裁剪矩阵错位与人物缩略图透明补边问题）。所有漫画、图片、进度都保存在应用私有目录，不联网也能完整使用；唯一联网的是「检查更新」——优先读取 GitHub Pages 上的静态版本清单，主渠道不可用或内容异常时才回退到 GitHub Releases 公开接口，下载由系统浏览器打开官方发布页后手动确认安装。

> 当前版本 **v3.54**（versionCode 16）· 包名 `com.mancang.shelf` · 与 v1.0.0 / v2.0.x / v2.1.x / v3.0.0 / v3.1.0 / v3.2.0 / v3.3.0 / v3.4.0 / v3.5.0 / v3.6.0 / v3.51 / v3.52 / v3.53 使用同一签名证书，可直接覆盖升级；数据库版本不变（仍为 Room 3），备份格式不变（schema 3），原有书库、书架、封面、阅读状态与进度全部保留；应用锁密码只保存加盐哈希、不随备份导出。v3.54 沿用内置 4.6 MB 离线人物检测模型，APK 体积约 30 MB（仅打包 arm64-v8a 与 armeabi-v7a 原生库）。

---

## 下载

| 版本 | 文件 | 大小 | SHA-256 |
|---|---|---|---|
| **v3.54（最新）** | [`release/mancang-v3.54.apk`](release/mancang-v3.54.apk) | 30,252,558 字节 | `95e9a3b6acaced09892990cfb3c2281a5341e1f52969a4f96305cf32da5ba7de` |
| v3.53 | [`release/mancang-v3.53.apk`](release/mancang-v3.53.apk) | 30,236,178 字节 | `5cd3112b2fe555b60448e4b34098ea81a724f713ee694c8741a952a5f372d232` |
| v3.52 | [`release/mancang-v3.52.apk`](release/mancang-v3.52.apk) | 30,219,786 字节 | `684d81014a0547a407038a3e54330f3bfdf1233cbd6c0b781f4739590f30335b` |
| v3.51 | [`release/mancang-v3.51.apk`](release/mancang-v3.51.apk) | 30,166,478 字节 | `7597dd2ed6378e7a7d43a706cd95645e2126bd713f3673455450526766745d81` |
| v3.6.0 | [`release/mancang-v3.6.0.apk`](release/mancang-v3.6.0.apk) | 30,154,194 字节 | `76746aaa85001cbd40bed72f9b04f0d106affc2edf478431447ff1bc95b2534e` |
| v3.5.0 | [`release/mancang-v3.5.0.apk`](release/mancang-v3.5.0.apk) | 30,154,194 字节 | `de9c399a6cc3dbb0d164b1f58123e6e14dc964031895a2a0f9b8b7d1b106b1f5` |
| v3.4.0 | [`release/mancang-v3.4.0.apk`](release/mancang-v3.4.0.apk) | 30,141,818 字节 | `3736bce6ed941dd4aeb78ae09977efec641447c2d3ac234c80196fab40340880` |
| v3.3.0 | [`release/mancang-v3.3.0.apk`](release/mancang-v3.3.0.apk) | 2,426,014 字节 | `05ab19e2ca9471d860b6786e1564a18f8e584631ba1b4ca5a71eaa4fbca168db` |
| v3.2.0 | [`release/mancang-v3.2.0.apk`](release/mancang-v3.2.0.apk) | 2,403,266 字节 | `cc08a3cf161c49e95c77672a8c28bfae47d67ca3ebcbb852766ff3e73a6c138d` |
| v3.1.0 | [`release/mancang-v3.1.0.apk`](release/mancang-v3.1.0.apk) | 2,386,386 字节 | `ddfc72e1aedcd825119b82c2b4ac3fbffcbe8ade06fdbd381def74a6eb5223d4` |
| v3.0.0 | [`release/mancang-v3.0.0.apk`](release/mancang-v3.0.0.apk) | 2,357,002 字节 | `98cc4d5fa233a9c810c96043977286c17d8835bce4ac110cb7b9259ac30db88e` |
| v2.1.1 | [`release/mancang-v2.1.1.apk`](release/mancang-v2.1.1.apk) | 2,265,194 字节 | `028441afa67257786a5aae9f75a38673e469898ef0630826c13f9af0c4dd560a` |
| v2.0.1 | [`release/mancang-v2.0.1.apk`](release/mancang-v2.0.1.apk) | 2,106,106 字节 | `0505ca44f71f13ffed79b9c92587539cde18c8d8a5ee855febb0e42877a5114c` |
| v2.0.0 | [`release/mancang-v2.0.0.apk`](release/mancang-v2.0.0.apk) | 2,106,030 字节 | `4d836e58227bb288e7261d5bd021b84dd44bc21b42c8dfccbaf08b29f5c9dd19` |
| v1.0.0 | [`release/mancang-v1.0.0.apk`](release/mancang-v1.0.0.apk) | 2,032,450 字节 | `165239255a3fd78704c868ecb8b2503986601d07061c9055ba6abfa4c6517e5a` |

- 校验文件：[`release/SHA256SUMS.txt`](release/SHA256SUMS.txt)（`sha256sum -c SHA256SUMS.txt`）。
- v3.54 直接下载：<https://github.com/qyl123665408/mancang/releases/download/v3.54/mancang-v3.54.apk>（备用：[Releases 页面](https://github.com/qyl123665408/mancang/releases) / [仓库内 APK](release/mancang-v3.54.apk)）。
- 每个正式版本也会发布在 GitHub Releases 页面（附 APK 与 `SHA256SUMS.txt`）。
- 系统要求：Android 8.0（API 26）及以上；已在 Android 16（API 36）平板联想 TB321FU 上实测。
- 签名证书 SHA-256 指纹：`603992deaa338b9583c5cfcf4481d075206601c264af8203bcd87aadcd6ff90b`（v1、v2、v2.1、v3.0、v3.1、v3.2、v3.3、v3.4、v3.5、v3.6、v3.51、v3.52、v3.53、v3.54 相同）。

---

## v3.54 更新内容（原图比例优先：不裁不放大、章节列表宽度自适应、V4 CROP_MODE）

- **存储端原图原样入库**（`util/ImageRatioRules.kt`、`data/ImageStore.kt`）：
  - 新增 `CropMode { ORIGINAL, COVER }`，`CropSpec` 默认改为 `ORIGINAL`；`saveChapterCoverFromFile / saveChapterCoverFromUri` 默认按原比例保存，不裁、不拉伸、不放大，只有最长边超过 `maxOriginalSide = 1600` 时才等比缩小，白底 JPEG 95 输出。535×360、260×360、520×180 等原尺寸图直接按原尺寸保存。
  - `COVER` 模式保留 480×640 3:4 居中裁剪，支持 `zoom(1..5)` 与 `pan`；本轮修复了 `writeCropped` 裁剪矩阵顺序错误（旧实现先平移后缩放再平移导致输出只占画布左上/上半、其余白底），改为 `CropGeometry.centerCropTransform` 计算 `scale / translate` 后 `setScale + postTranslate`，并新增单测。
  - 书架封面默认原比例保存，最长边上限 1200；详情图默认原比例保存，最长边上限 2000（不再强制旧 3:4 / 5:4 裁剪）。V1 新建作品携带封面 / 详情图同样走原比例；V4 的封面 / 详情图始终按原比例保存。
- **显示端框跟着图走**（`ui/Common.kt`、`ui/DetailScreen.kt` 等）：
  - 章节列表改为固定 48dp 行高，宽度按原图比例自适应（`ChapterThumbLayout.widthDpFor`，夹在 24～140dp，未知比例回退 36dp），`ContentScale.Fit` 完整显示原图：535×360 约 71dp 宽、260×360 约 35dp 宽、520×180 约 139dp 宽；双页跨页可完整露出两页，扁条不再被切成一小块。
  - 本轮修复 `rememberImageBounds` 返回 `Pair?` 导致 Compose 状态变化不触发调用方重算宽度的问题，改为返回 `State<Pair<Int, Int>?>`；修复后章节缩略图宽度实测与上述一致。
  - 书架封面与详情图保持 `ContentScale.Fit` / 模糊背景铺满，完整显示原图。
- **外部接口 V4 新增 `CROP_MODE`**（`data/ExternalBookArtContract.kt`、`ui/ExternalBookArtViewModel.kt`、`ui/ExternalBookArtScreen.kt`）：
  - 新增字符串 extra `com.mancang.shelf.extra.CROP_MODE`，合法值 `ORIGINAL`（默认，缺省即原图比例）与 `COVER`（3:4 居中裁剪 480×640）；`trim + uppercase` 后校验，其他值返回 `invalid_input`。
  - V4 预览页显示保存说明：ORIGINAL「按原图比例保存（不裁不放大，最长边超过 1600 时等比缩小）」/ COVER「3:4 居中裁剪为 480×640」；批量缩略图页面也新增「原图比例 / 3:4 裁剪」切换与按原比例显示的预览框。
  - **兼容性变化**：v3.52 的 V4 默认按 3:4 裁剪，v3.54 起默认改为 `ORIGINAL`；需要 3:4 裁剪的调用方请显式传 `CROP_MODE=COVER`。V1～V3 接口字段与回执不变。
- **附带修复：人物自动缩略图取图**（`data/ChapterAutoThumbService.kt`、`util/PersonThumbRules.kt`）：
  - `renderCrop` 由 `BitmapRegionDecoder.decodeRegion` 改为与人物检测同一坐标系的 `BitmapFactory` 采样解码 + `Canvas.drawBitmap` 源矩形铺满 480×640 白底，修复检测框裁剪结果只占右下角、四周大面积白边的问题；`ALGO_VERSION` 升为 `person_v3` 使旧缓存失效。
- **单章手动裁剪页**：仍使用可调 `zoom / pan` 的 COVER 裁剪，并复用修复后的裁剪矩阵；保存结果与预览一致。
- **真机验证（联想 TB321FU `HA2CMD94` / Android 16 / 1600×2560，v3.54 / versionCode 16 覆盖安装）**：
  - 覆盖安装成功，原 45 本书全部保留；应用锁开启时清后台 / 重装冷启动后进入锁屏，需输入 4～8 位数字密码解锁。
  - V4 缺省 `CROP_MODE`（ORIGINAL）：发送 535×360 红、260×360 绿、520×180 蓝三张图映射第 1/2/3 话，预览标注「保存模式：ORIGINAL — 按原图比例保存（不裁不放大，最长边超过 1600 时等比缩小）」，保存回执 `status=updated chapterCoverCount=3`；返回列表实测宽度约 71 / 35 / 139dp，与 `ChapterThumbLayout` 规则一致，前三话均完整按原比例显示。
  - V4 `CROP_MODE=COVER`：发送 2000×1000 紫色图映射第 4 话，预览标注「3:4 居中裁剪为 480×640」；首次发现输出只填上半，修复裁剪矩阵后重发 `requestId=v354_cover_fix` 回执 `status=updated chapterCoverCount=1`，第 4 话缩略图完整铺满 3:4 框。
  - **最终包已覆盖安装到平板，安装后停在应用锁锁屏；人物缩略图 `person_v3` 修复与裁剪矩阵重构后的最终截屏视觉复查尚待解锁后确认**；V4 非法 `CROP_MODE`、V4 封面/详情图原比例、V1 新书封面/详情图原比例、应用内批量两模式切换、单章手动裁剪保存一致性由单元测试覆盖，尚未逐项真机点测。
- **测试与产物**：`:app:testDebugUnitTest --console=plain` 全量 **28 个测试结果文件 / 240 个用例通过（0 失败、0 错误、0 跳过）**（新增 `OriginalRatioRulesTest` 覆盖原比例缩放不放大、宽度自适应、COVER 居中裁剪与 zoom/pan 矩阵，扩展 `ExternalBookArtContractTest` 覆盖 `CROP_MODE` 缺省/合法/非法）；`:app:assembleRelease` 成功；`release/mancang-v3.54.apk` 30,252,558 字节，SHA-256 `95e9a3b6acaced09892990cfb3c2281a5341e1f52969a4f96305cf32da5ba7de`，同签名证书 `603992de…6ff90b`，`release/SHA256SUMS.txt` 已追加校验行；数据库仍为 Room 3，备份 schema 3 不变，权限不变。

---

## v3.53 更新内容（单话自动播放、全集选话与侧边快速滑块）

- **单话阅读页自动播放**（`ui/ReaderScreen.kt`、`ui/ReaderPlaybackUi.kt`）：
  - 单话阅读底部进度条上方新增「▶ / ⏸」播放按钮、状态文案与「速度：N dp/s」按钮；状态依次为「自动播放」「自动播放中」「已到本话末尾」。
  - 自动播放复用全集同一套 `ReaderAutoScroll` 逐帧滚动规则与同一偏好键 `reader_auto_speed_dps`（1～1000 dp/s，默认 100），在单话页打开「播放速度」修改后全集立即沿用，反之亦然。
  - 手动拖动列表、双指缩放（缩放 > 1）、屏幕宽度变化、切到后台（ON_STOP）、拖动进度条或遇到加载失败页时立即暂停并保存当前进度；播放期间每秒限频保存进度；滚到本话末尾（含话末卡片）自动停止并显示「已到本话末尾」，不会自动跳到下一话；下一次播放或暂停后可按「下一话」继续。
  - 原有双击放大、目录、上一话 / 下一话、话内 0 px 无缝与「已读」判定保持不变。
- **全集播放右侧快速滑块**（`ui/FullReaderScreen.kt`、`util/FullReaderLayout.kt`）：
  - 在全集阅读内容区右边缘（宽 34dp）按下 / 推动手指即出现竖轨、橙色圆角滑块和左侧黑底标签（如「第16话 因下属的前戏爽翻天 · 全篇 42%」）；滑块位置按全篇累计显示高度映射，与滚动比例一致，可在整本范围内大跨度快速下拉，适配超长图章节。
  - 按下滑块立即暂停自动播放并保存当前位置；滑动过程中持续调用 `scrollToItem` 定位，松手后滑块隐藏、停留在目标位置，再点 ▶ 即从当前位置继续自动播放。
  - 滚动条使用按全篇高度计算的比例（`fullReaderTotalAndScrollablePx` / `fullReaderPercent` / `fullReaderScrubTarget`），两侧同时可见的章节会取视口顶部下一项计算所属章节与百分比。
- **全集播放「选话」起始章节**（`ui/FullReaderScreen.kt`、`util/FullReaderLayout.kt`）：
  - 全集顶栏新增「选话」按钮（有上次进度时与「继续上次」并排），打开底部面板「选择从哪一话开始播放」，列出全部有效非空章节的标题、张数与当前话标记。
  - 点选任意一话后跳到该话第一张，并立即开始自动播放；即使选的是最后一话，也会在首帧布局确认已无法继续滚动后自动停止。面板副标题提示「点选后跳到该话开头并立即开始自动播放」。
- **测试与产物**：`:app:testDebugUnitTest` 全量 **26 个测试源文件 / 27 个测试类 / 235 个用例通过（0 失败、0 跳过）**（`FullReaderLayoutTest` 新增 3 例：章节起始项映射、全篇滑块比例反算、越界 / 空布局 / 短章边界）；`release/mancang-v3.53.apk` 30,236,178 字节，SHA-256 `5cd3112b2fe555b60448e4b34098ea81a724f713ee694c8741a952a5f372d232`，与旧版同签名（`603992de…6ff90b`），`release/SHA256SUMS.txt` 已追加校验行。数据库仍为 Room 3，备份 schema 3、权限与 V1～V4 外部协议均不变。

---

## v3.52 更新内容（应用内批量章节缩略图、V1 新书封面/详情图、外部接口 V4）

- **应用内批量设置章节缩略图**（`ui/BatchChapterCoverScreen.kt`、`util/BatchChapterCoverMatch.kt`、`data/ChapterCoverBatch.kt`）：
  - 入口：作品详情页顶栏 ⋮「批量设置章节缩略图（图片 / ZIP）…」或目录操作行「批量缩略图」（仅作者模式）。
  - 支持多选图片（JPG / PNG / 静态 WebP，Android 系统多选选择器）或选择一个缩略图 ZIP / CBZ 包；ZIP 读取安全路径、跳过隐藏文件与 `__MACOSX`，单文件上限 30MB、总大小 300MB、最多 300 张，逐张解码校验。
  - 自动匹配规则：文件名 `第01话.jpg` / `01.png` / `Chapter 1.webp` / 章节名精确匹配；ZIP 还支持目录名回退（如 `第01话/封面.jpg`）。同一话多张重复、无法识别时不会保存，可在预览逐张「更换」手动指定章节或移除；全部匹配成功后才允许保存。
  - 保存：全部新封面写成功后单事务更新，失败删除全部新文件不留残留；统一居中裁成 3:4（480×640），只替换章节缩略图，不改正文图片、不改章节顺序；旧的自定义封面在新文件落盘并提交后清理。
- **V1 扩展：新书导入可直接带书架封面 + 详情图**：
  - `IMPORT_CHAPTER_V1` 的 ClipData 新增可选 `com.mancang.shelf.extra.COVER_INDEX`、`com.mancang.shelf.extra.DETAIL_INDEX`（0 起始下标，不传则保持旧行为；越界、重复、没有正文页返回 `invalid_input`）。
  - 仅新建作品时写入：书架封面按 1200px 竖版 3:4 规则保存，详情图按 2000px 横版 5:4 规则保存；确认页在「新建漫画」下显示两张自定义图片预览；选择「给已有漫画新增一话」时提示不写入，补设请用 V4。封面 / 详情图任一不是有效图片时整笔拒绝，不创建作品。
- **外部接口 V4：设置封面 / 详情图 / 章节缩略图**（`ExternalBookArtActivity`、`data/ExternalBookArtContract.kt`、`data/ExternalBookArtScanner.kt`、`util/ExternalBookArtMatcher.kt`、`ui/ExternalBookArtViewModel.kt`、`ui/ExternalBookArtScreen.kt`）：
  - action `com.mancang.shelf.action.SET_BOOK_ART_V4`，显式组件 `com.mancang.shelf.ExternalBookArtActivity`；只操作已有作品，不新建、不删除、不重导章节、不改正文与顺序。
  - ClipData 顺序 `[HAS_COVER? 书架封面][HAS_DETAIL? 详情图][其余=章节缩略图]`；`HAS_COVER` / `HAS_DETAIL` 默认 false；章节缩略图最多 300 张；`CHAPTER_NUMBERS`（int[]）可显式映射话号（数量必须等于缩略图数、正整数且不重复），不传按文件名自动匹配。
  - 预览页显示目标作品、将替换的封面 / 详情图 / 缩略图及逐张匹配结果；存在未匹配 / 冲突时禁用保存；用户确认后调用 `LibraryRepository.saveComicArtwork` 先写新文件再单事务更新数据库，失败回滚并清理新文件；未传入的项保持原样。
  - 回执：`STATUS=updated`、`COVER_UPDATED`、`DETAIL_UPDATED`、`CHAPTER_COVER_COUNT`、`REQUEST_ID`、`MESSAGE`；取消 `cancelled`；并发 `busy`；坏图 / 重复序号 / 超限等 `invalid_input`。同样受应用锁、读者模式门禁、与 V1~V3 共用外部互斥锁。
  - 对接文档：[`docs/漫藏设置封面详情图与章节缩略图接口V4对接说明.md`](docs/漫藏设置封面详情图与章节缩略图接口V4对接说明.md)；V1 扩展见 [`docs/漫藏V1接口对接说明.md`](docs/漫藏V1接口对接说明.md)。
- **真机验证（联想 TB321FU `HA2CMD94` / Android 16，v3.52 / versionCode 14 覆盖安装）**：
  - V4 显式 `CHAPTER_NUMBERS=[1,2]` + 封面 + 详情图写入《Beautiful Days》：预览逐张显示手动指定目标章节，保存回执 `status=updated coverUpdated=true detailUpdated=true chapterCoverCount=2`；返回详情页确认详情图已替换、第 1、2 话目录缩略图已替换。
  - V4 自动匹配（不传 `CHAPTER_NUMBERS`，`01.png` / `02.png`）：自动命中第一话、第二话，回执 `coverUpdated=false detailUpdated=false chapterCoverCount=2`，原封面 / 详情图保持不变；再次确认未传入项不会被清空。
  - V4 未匹配（`123.png` 超出 104 话）：预览显示「本书没有编号为第 123 话的章节，请手动选择」并禁用保存，点按不提交、按返回回执 `cancelled`；坏图 `bad.png` → `invalid_input`「书架封面「bad.png」不是有效图片或已损坏」；重复 `CHAPTER_NUMBERS=1,1` → `invalid_input`「CHAPTER_NUMBERS 第 1 项与第 2 项都指定了第 1 话，不能重复」。
  - V1 新书带封面 + 详情图：`COVER_INDEX=0 / DETAIL_INDEX=1` 加一个正文 ZIP，确认页显示「随新书一起保存的自定义图片」蓝色封面 3:4 与绿色详情图 5:4，提交后新增《V352新书封面》且回执 `imported imageCount=2`；列表显示蓝色封面、详情页显示绿色详情图、目录为「第一话 图文导入」2 张图片。
  - 应用内批量缩略图：详情页 ⋮ 进入「批量章节缩略图」，选择含 `01.png` 的 ZIP 后提示「已从压缩包读取 1 张图片」，预览显示「自动匹配（纯数字文件名第 1 话）→ 第一话 图文导入」，保存后返回详情页目录缩略图已替换为 ZIP 中的图片，并弹出「已为 1 章保存自定义缩略图」。
- **测试与产物**：`:app:testDebugUnitTest` 全量 **26 个测试源文件 / 27 个测试类 / 232 个用例通过（0 失败、0 跳过）**（新增 `BatchChapterCoverMatchTest` 11 例、`ExternalBookArtContractTest` 8 例）；`release/mancang-v3.52.apk` 30,219,786 字节，SHA-256 `684d81014a0547a407038a3e54330f3bfdf1233cbd6c0b781f4739590f30335b`，与旧版同签名（`603992de…6ff90b`），`release/SHA256SUMS.txt` 已追加校验行。数据库仍为 Room 3，备份 schema 3 不变，不新增权限。

---

## v3.51 更新内容（外部批量导入统一选书与预览页「更换目标作品」）

- **V2 / V3 共用 `SELECT_BOOK` 目标选择规则**（实现：`data/ExternalTargetSelection.kt`）：
  - 两个接口都新增/复用 Boolean extra `com.mancang.shelf.extra.SELECT_BOOK`（V3 `ExternalOneClickImportContract` 从本版起支持；V2 已于 v3.6.0 支持）。`SELECT_BOOK=true` 时不要求 `BOOK_TITLE`，直接进入已有作品选择页：搜索框为空、不预选作品、列出全部已有作品，不新建作品；若同时传非空 `BOOK_TITLE` 或 `SELECT_BOOK` 不是 Boolean，立即 `invalid_input`。
  - `SELECT_BOOK=false` 或未传时按 `BOOK_TITLE` 匹配：唯一完全相同则自动选中进入预览，否则进入选择页。**兼容性差异**：未传 `SELECT_BOOK` 且 `BOOK_TITLE` 也为空时，旧版返回 `invalid_input`，v3.51 起按「由用户在漫藏内选择已有作品」进入选择页（旧调用不受影响）。
- **预览页「更换目标作品」（V2 / V3 均有）**：
  - 仅外部请求进入预览时显示，内部导入不受影响；扫描中、暂存/提交中、已完成页面不显示。预览页标题与目标行仍显示当前作品。
  - 点「更换目标作品」进入标题为「更换目标作品」的选择页，顶部保留「返回当前预览」；返回后原目标、扫描结果、未提交调整完全保留，不产生中间回执、不释放互斥锁。
  - 选择不同目标作品时弹出确认框：「更换目标会按新作品重新扫描和查重，当前预览中未提交的调整会失效；不会写入任何图片或章节。」点取消保留原预览；点确认后清除旧扫描并**按原外部请求重新扫描**：V2 的 `CHAPTER_TITLES` / `CHAPTER_NUMBERS` 原样保留并按新目标重新计算顺延与冲突；V3 按新目标严格空位/内容重复规则重算。选同一作品（同 ID 且同标题）直接回原预览，不重扫。
  - 换目标全程不写库、不创建导入任务、不提前回传结果，最终结果仍只在完成、取消或失败时回传一次。若原目标被删除或改名，选择页会提示；原目标已不存在时返回将取消请求。重新扫描失败且无导入任务时，可「重新选择目标」或取消。
- **包含 v3.6.0 应用内批量严格插入修复（v3.51 同包已真机复验）**：
  - 应用内从详情页批量追加 ZIP / CBZ 时，按每个只解析出一话的压缩包文件名自动识别话号并填入插入位置（如 `第02话`、`Chapter 5`、纯数字）；多话合集/无法识别的包不猜位置。位置可由用户逐话修改或改回末尾。
  - 目标话号已被现有章节占用，或本批多个新章节使用同一话号时，预览提示冲突并阻止导入；**已有章节序号不再自动顺延、不改名、不覆盖**。外部 V2 的 `CHAPTER_NUMBERS` 顺延协议保持不变。
- **真机验证（联想 TB321FU `HA2CMD94` / Android 16，v3.51 / versionCode 13 覆盖安装）**：
  - V2/V3 `SELECT_BOOK=true`+非空书名、`SELECT_BOOK=false`+无书名、非 Boolean `SELECT_BOOK` 均返回 `invalid_input`；V3 旧版只传 `BOOK_TITLE` 自动匹配进入预览；V2 无书名进入空搜索选择页、取消返回 `cancelled`。
  - V2 预览更换目标：进入「更换目标作品」选择页并返回，原预览完整恢复且无结果日志；选 `StarSea_ZIP` 弹确认，取消返回 `cancelled`，确认后重扫到新目标预览。V2 带 `CHAPTER_TITLES/CHAPTER_NUMBERS`（标题 `A-title,B-title`、位置 `2,0`）从《Star Under Sky》换到《StarSea》后仍显示「第2话 A-title」与 `B-title`，并改为新目标的编号样式与顺延提示。
  - V3 选择 `StarSea_ZIP` 预览 `04.zip` 定位第 4 话空位；换到已有第 4 话的《StarSea》后重新扫描显示「第4话位置已存在」，导入按钮变为「没有可导入的章节」。V3 取消回执 `cancelled` 且 `REQUEST_ID` 原样回传。
  - 并发：一个 V2 预览持锁时，独立任务发送 V3 请求返回 `busy`（「已有另一份外部导入正在处理，请稍后重试」）；取消后释放锁。搜索框输入 `StarSea` 过滤出 2 本，清空后恢复 4 本。
  - 应用内批量追加严格插入复验（测试书《V351验收》原有 `第一话`、`第3话占位`）：追加 `第02话 新章.zip` 时预览显示「插入位置：第2话（由压缩包文件名识别，可修改）」「新『第02话 新章』→ 第2话（确认后位于目录第 2 位）」；导入后目录顺序为 **第一话 → 第02话 新章 → 第3话占位**，原 `第3话占位` 未顺延为第4话；`第01话 冲突.zip` 提示「第1话位置已存在：已有章节『第一话』」「位置冲突，修正后才能导入」，点击「开始导入」不提交；批内两个相同第02话 ZIP 提示重复并按相同内容跳过，不重复写入；点「改位置」可打开设置插入位置弹窗。测试后已彻底删除测试书并清理 `/sdcard/Download/V351Test`，首页恢复 4 本。
- **测试与产物**：`:app:testDebugUnitTest` 全量 **24 个测试源文件（Gradle 25 个测试类）/ 213 个用例通过（0 失败、0 跳过）**；`release/mancang-v3.51.apk` 30,166,478 字节，SHA-256 `7597dd2ed6378e7a7d43a706cd95645e2126bd713f3673455450526766745d81`，与旧版同签名（`603992de…6ff90b`），`release/SHA256SUMS.txt` 已追加校验行。数据库仍为 Room 3，备份 schema 3 不变，不新增权限。
- **Pages 发布兼容**：GitHub Release 标签为 `v3.51`、附件 `mancang-v3.51.apk`，APK 内 `versionName=3.51`；发布工作流将两段标签规范化为 `versionName=3.51.0 / tag=v3.51.0` 写入 `version.json`（应用内严格三段版本解析要求），应用内 3.51 与 3.51.0 比较视为相同，不会误报新版本。
- **本轮未真机覆盖**：应用锁门禁 T12（当前设备应用锁为关闭状态，未修改用户锁设置；该门禁代码路径本轮未改动，沿用 v3.5.0 真机记录与源码检查）、空书库/删除原目标提示 T13、V1 成功提交回归 T14、取消后私有临时目录/任务表逐项检查 T15（无法在非 debuggable release 包上直接读取私有目录；由既有取消清理路径与测试覆盖）、跨进程同包双请求等。

---

## v3.6.0 更新内容（V2 批量追加接口新增总选书模式 `SELECT_BOOK`）

- 外部接口 `APPEND_CHAPTERS_V2` 新增可选 Boolean extra `com.mancang.shelf.extra.SELECT_BOOK`（`ExternalBatchAppendContract.EXTRA_SELECT_BOOK`）：
  - `true` = **总选书模式**：发送端无需提供书名；漫藏跳过书名匹配，直接进入「选择要追加的作品」页——搜索框为空、不自动选中任何作品、列表显示全部已有作品，用户点选某本后进入预览确认；页面提示「请选择要追加章节的已有作品；外部请求不会新建作品」。
  - `BOOK_TITLE` 此时必须省略或为空字符串/空白；若同时传非空 `BOOK_TITLE`，或 `SELECT_BOOK` 不是 Boolean，立即返回 `invalid_input`，不弹确认页、不写库。
  - 不传 `SELECT_BOOK` 或传 `false` 时，行为与 v3.5.0 完全一致（`BOOK_TITLE` 必填，唯一同名自动选中，否则预填搜索进入手选页）。
- 书库为空仍返回 `failed`，不新建作品；应用锁、读者模式门禁、导入互斥锁、预览页改话名/调位置、重复跳过、回执字段（`STATUS` / `CHAPTER_COUNT` / `IMAGE_COUNT` / `SKIPPED_CHAPTERS` / `REQUEST_ID` / `MESSAGE`）全部复用 V2 现有逻辑，不新增回执字段。
- **应用内批量追加修复（v3.6.0）**：从详情页批量追加 ZIP / CBZ 时，会按每个只解析出一话的压缩包文件名自动识别话号并填入插入位置（`第05话`、`Chapter 5`、纯数字 `005` 等；多话合集/卷集不会猜位置），仍可逐话改位置、改回末尾或编辑话名。目标话号已被现有章节占用、或本批多个新章节使用同一话号时，预览会直接提示并阻止导入；**不再自动顺延或改写任何已有章节号**。按话号加入新章节只调整目录顺序并插入空位；未识别位置的章节仍追加末尾。外部 V2 的 `CHAPTER_NUMBERS` 协议保持原样（顺延），V1 / V3 不变。
- 对接文档 [`docs/漫藏批量追加章节接口V2对接说明.md`](docs/漫藏批量追加章节接口V2对接说明.md) 已补充 `SELECT_BOOK` 字段、匹配规则、FAQ、v3.6.0 版本记录与真机验证表（8.3 节）。
- 真机验收（联想 TB321FU / Android 16，发送端「网页抓图」v1.10.0）：总选书页空搜索、搜索过滤与无结果提示、点选目标作品进入预览、单章追加新增 1 话 2 张、取消返回来源、批量追加部分重复（新增 1 话 2 张 / 跳过 1 话）、批量全部重复（`duplicate` / 跳过 2 话）均通过；测试书《F2TestBook》验收后已彻底删除。
- 构建与产物：`gradlew :app:testReleaseUnitTest :app:assembleRelease` 通过；最终 APK `release/mancang-v3.6.0.apk`，30,154,194 字节，SHA-256 `76746aaa85001cbd40bed72f9b04f0d106affc2edf478431447ff1bc95b2534e`；`release/SHA256SUMS.txt` 已追加校验行。
- 兼容性：数据库仍为 Room 3，备份 schema 3 不变，不新增权限；签名证书与旧版一致，可直接覆盖安装。

---

## v3.5.0 更新内容（可调播放速度 1–1000 dp/s、外部 ZIP 一键定位导入接口 V3）

**全集自动播放速度可自定义（1～1000 dp/s，最高 1000）**
- 全集阅读页底部速度按钮「速度：N dp/s」改为可点击，弹出「播放速度」设置框：可直接输入 1～1000 的整数（数字输入框）、拖动 1～1000 滑杆，或点选快捷预设 `50 / 100 / 160 / 300 / 500 / 1000`；非法输入（非数字、0、1001 等）提示「请输入 1～1000 的整数」且不会关闭或保存。
- 确认后立即生效并持久化到新偏好键 `reader_auto_speed_dps`（默认 100 dp/s）；旧版三档偏好 `reader_auto_speed` 只在首次升级迁移读取，档位 0 / 1 / 2 分别映射为 50 / 100 / 160 dp/s，其余值按 100 dp/s。滚动换算见 `util/ReaderAutoScroll.kt`（`MIN_SPEED_DP_PER_SEC=1`、`MAX_SPEED_DP_PER_SEC=1000`、单帧上限 100 ms、保留不足 1 px 余量）。

**外部接口 V3：ZIP 一键定位导入（其他 Android 软件接入）**
- 动作 `com.mancang.shelf.action.ONE_CLICK_IMPORT_V3`，接收组件 `com.mancang.shelf.ExternalOneClickImportActivity`（`exported=true`，注册 action intent-filter）；可用显式 ComponentName 或 Action + `setPackage("com.mancang.shelf")` 启动。文件只能放在 `ClipData`（1～200 个 `content://` ZIP/CBZ，带 `FLAG_GRANT_READ_URI_PERMISSION`），`Intent.data` 与 `Intent.type` 必须为空，拒绝嵌套 Intent、`file://`、`http(s)` 和本应用私有 authority。
- `BOOK_TITLE` 必填（清洗、截 200 字符），只作为**已有作品**搜索词：与书库中唯一作品完全同名（忽略大小写）时自动选中，否则进入「选择要导入的作品」页由用户点选；**不新建作品**，书库为空直接 `failed`。`REQUEST_ID` 可选（`[A-Za-z0-9_-]{1,64}`）；不接收 `CHAPTER_TITLES` / `CHAPTER_NUMBERS` 等覆盖位置的字段，章节名与落点完全由应用内一键定位规则决定（按 ZIP 包名话号找空位插入，位置冲突不覆盖、不顺延，内容重复跳过）。
- 外部模式预览页隐藏「重新选择压缩包」「改用批量追加」，冲突 / 无法定位等不可写项只允许「移除」；全部项内容重复时底部按钮为「完成（全部重复 N 项）」，完成后回传 `duplicate`。导入完成页显示「返回来源」；用户点「返回来源」或「查看作品」后才回传结果。
- 回执复用 V2 的字段与结果码：`STATUS` / `CHAPTER_COUNT` / `IMAGE_COUNT` / `SKIPPED_CHAPTERS` / `REQUEST_ID` / `MESSAGE`；`imported` → `RESULT_OK(-1)`，`cancelled` → `RESULT_CANCELED(0)`，`duplicate` / `invalid_input` / `busy` / `failed` / `permission_denied` / `insufficient_space` → `RESULT_FIRST_USER(1)`。与 V1、V2 共用全局外部导入互斥锁，并发时立即返回 `busy`。
- 门禁与 V2 一致：应用锁开启且锁定时先显示锁屏页（不创建导入 ViewModel、不读压缩包），按返回回传 `cancelled`；读者模式显示「需要作者模式」门禁，可取消或切换作者模式继续。
- 对接文档新增 [`docs/漫藏一键定位导入接口V3对接说明.md`](docs/漫藏一键定位导入接口V3对接说明.md)（协议、字段、校验、回执、Kotlin/Java 示例、V1/V2/V3 选型与真机验证）；V2、V1 文档补充 v3.5.0 兼容与交叉指引。

**构建与真机验证（如实区分）**
- JVM 单元测试 **22 个测试文件（23 个测试类，含嵌套 `ReaderAutoScrollTest`）/ 197 个用例全部通过**（新增 `ExternalOneClickImportContractTest` 5 个；`ReaderAutoScrollTest` 更新为 5 个）。
- 最终 Release APK：`release/mancang-v3.5.0.apk`，30,154,194 字节，SHA-256 `de9c399a6cc3dbb0d164b1f58123e6e14dc964031895a2a0f9b8b7d1b106b1f5`；`release/SHA256SUMS.txt` 11 行；`versionCode=11 / versionName=3.5.0`；与旧版同签名（`603992de…6ff90b`）；仅打包 arm64-v8a / armeabi-v7a。
- 平板真机（联想 TB321FU `HA2CMD94` / Android 16 / 1600×2560）已验证：
  - **覆盖安装**：`adb install -r release/mancang-v3.5.0.apk` 成功，`dumpsys package` 确认 `versionCode=11 / versionName=3.5.0`，原有 4 本书保留。
  - **速度设置**：首次打开测试书 `V35目标` 全集阅读器显示旧偏好迁移后的「速度：160 dp/s」；点速度弹出「播放速度」，显示说明「可自定义 1～1000 dp/s（最高 1000），数值越大滚动越快。」、输入框 `160`、当前设置、预设 `50 / 100 / 160✓ / 300 / 500 / 1000`；输入 `1001` 提示「请输入 1～1000 的整数」且点确定不关闭；改 `250` 确定后底栏「速度：250 dp/s」；点预设 `1000` 确定后底栏「速度：1000 dp/s」；点 ▶ 自动滚动 1.2 s 内容明显下移，暂停后仍为 `1000`；强停重启重进全集仍为「速度：1000 dp/s」（持久化）；最后恢复预设 `100`。
  - **V3 成功与空位插入**：通过测试发送端 `com.mancang.v32tester` V1 接口新建测试书 `V35目标`（第一话 开端）；发送 V3 两包（`第02话 新章.zip`、`第04话 空位.zip`，`BOOK_TITLE=V35目标`）→ 预览定位第 2 / 4 话空位 → 完成页「新增 2 话 · 2 张图片」→ 点「返回来源」→ 发送端收到 `imported resultCode=-1 chapterCount=2 imageCount=2 skipped=0 requestId=v3ok001`；详情目录顺序为 第一话 开端(2 张) / 第二话 新章(1 张) / 第三话 新增(1 张) / 第四话 空位(1 张)。
  - **V3 冲突与移除**：发送 `第01话 冲突.zip` + `第03话 新增.zip` → 预览头部「已选 2 个压缩包 · 本次将导入 1 话」；冲突行提示「第1话位置已存在…请重命名压缩包或改用『批量追加章节』」且只有「移除」按钮（无重新选择 / 改用批量追加）；移除后头部「已移除 1 项」，`第03话 新增.zip` 空位插入到第 3 话位置（最终目录第 2 位）；导入 1 话 1 图 → 返回回执 `imported resultCode=-1 chapterCount=1 imageCount=1 skipped=0 requestId=v3conflict02`，目录为 第一话 开端 / 第三话 新增。
  - **V3 全部重复**：发送内容与第一话相同的 `第01话 重名重复.zip` → 预览「内容重复将跳过 1 项」「与现有『第一话 开端』内容完全相同，将自动跳过」，底部「完成（全部重复 1 项）」→ 完成页「新增 0 话 · 0 张图片 · 跳过重复 1 话」→ 返回回执 `duplicate resultCode=1 chapterCount=0 imageCount=0 skipped=1 requestId=v3dup003 message=所选章节均与现有章节内容完全相同，已全部跳过`。
  - **V3 取消 / 选目标 / 非法输入**：预览按返回 → `cancelled resultCode=0 chapterCount=0 imageCount=0 skipped=0 requestId=v3cancel04`；`BOOK_TITLE=不存在的目标作品` 进入仅列已有作品的选目标页（提示无同名、搜索框预填、说明不新建），清空搜索后可见 `V35目标` 并点选进入预览，返回 `cancelled requestId=v3pick05`；缺 `BOOK_TITLE` → `invalid_input requestId=v3badbook message=一键定位导入接口 V3 需要提供 BOOK_TITLE 作为目标作品搜索词（只能定位导入到已有作品，不会新建作品）`；设置 `Intent.data` → `invalid_input message=一键定位导入接口 V3 要求只通过 ClipData 传递文件，不要设置 Intent.data 或 Intent.type`。
  - **V3 启动方式与并发**：仅 Action + `setPackage("com.mancang.shelf")`（不指定组件）可正常进入预览并返回 `cancelled requestId=v3ao01`；首个 V3 预览持锁时用独立任务发送第二个 V3 请求 → `busy resultCode=1 chapterCount=0 imageCount=0 skipped=0 requestId=v3busy06 message=已有另一份外部导入正在处理，请稍后重试`。
  - **V3 读者模式门禁**：切到读者模式后发 V3 → 显示「需要作者模式 / 外部软件请求 ZIP 一键定位导入，这会修改书库… / 收到 1 个压缩包 · 目标搜索词：《V35目标》 / 切换到作者模式并继续 / 取消并返回来源」；点取消 → `cancelled requestId=v3cancel04`；重发点「切换到作者模式并继续」→ 进入预览并已持久化为作者模式，返回 `cancelled`。
  - **V3 应用锁门禁**：开启应用锁 PIN 2468 并强停后发 V3 → 先显示锁屏「漫藏已锁定 / 应用被从后台清除，请输入应用锁密码继续」，未进入预览；按系统返回 → 发送端收到 `cancelled resultCode=0 requestId=v3cancel04`；输入 2468 解锁后进入设置关闭应用锁，确认「我的」显示未开启。
  - **清理与恢复**：测试书 `V35目标` 移入回收站并彻底删除（未动回收站历史项）；卸载测试发送端；删除设备临时样本、脚本与截图；首页恢复原有 4 本（Star Under Sky / StarSea / StarSea_ZIP / 家政姐姐）；作者模式；应用锁关闭；速度恢复 `100 dp/s`。
- **本轮未真机覆盖**：V3 的 0 包 / 201 包、嵌套 Intent、`file://` / `http(s)` / 本应用私有 authority、非 ZIP 坏包、`permission_denied` / `insufficient_space`、`failed` 回执（书库为空等）、`REQUEST_ID` 非法忽略、完成页点「查看作品」及回执延迟；V2 / V1 在 v3.5.0 上的完整提交回归（两者协议与提交代码未改，共用锁与预览路径由 V3 覆盖）；速度滑杆拖动输入与超长图跨分区高速滚动（`1000 dp/s` 已实测 1.2 s）。锁屏页按系统返回在真机上首次按键被输入框焦点 / 转场消费，再按一次才回传 `cancelled`，已如实记录。

---

## v3.4.0 更新内容（ZIP 一键定位追加、人物优先章节缩略图、全集连续阅读与自动播放）

**ZIP 一键定位追加（按文件名话号找空位插入，不覆盖已有章节）**
- 两个入口：首页右下角「＋ 新建 / 导入」第 4 项「一键导入 ZIP（追加到已有漫画，按文件名话号定位空位）」；详情页右上角 ⋮ →「一键导入 ZIP（按话号定位）」。一次可选择多个 ZIP / CBZ（单话包），在「选择目标作品」里选唯一目标书后进入预览。
- 规则（`util/ChapterArchiveName.kt` + `util/VacantChapterPlacement.kt` + `data/ComicImporter.kt` 严格空位分支）：从压缩包文件名识别话号（如「第05话 新篇」「008」「第3话」；多话合集/卷集无法定位），在目标作品里找该话号的空位插入；**已有章节序号与标题保持不变，不覆盖、不顺延**；同一批多个包定位到同一话号判为位置冲突，整批该项阻止；该话号已被占用则标「第N话位置已存在」；包内容与现有某话完全相同则自动跳过；无编号目标书（序章 / 番外等无可识别序号）按未定位处理，追加到末尾并保留原名；无明确话号的包按未定位追加末尾；其他收尾冲突说明与提示保留在预览页。
- 预览页每行展示识别话号与依据（明确话号 / 纯数字推断 / 无法识别）、最终话名、目标作品编号样式（沿用已有补零 / 中文样式，新话名自动适配）、定位说明与最终目录第 N 位，底部有「重新选择压缩包」「改用批量追加」「导入 N 话」；需要处理的行提供「移除 / 重新选择压缩包 / 改用批量追加」。提交复用原有导入暂存、进度与结果页，完成页新增「按话号空位插入 N 话，未定位按末尾追加 M 话；已有章节序号与标题保持不变」备注。
- v3.4.0 当时的旧批量追加章节流程（应用内 + 外部 V2）与顺延规则保留不变；v3.6.0 起应用内批量追加改为按包名识别并严格查重，不再自动顺延，外部 V2 仍保持原协议。

**章节缩略图：自动·人物优先（默认）**
- 默认封面模式 0 改为「自动 · 人物优先」：从该话倒数第二张有效图开始，逐张向前离线检测人物（最后一张始终不参与；整话只有一张时检查该张）；命中第一个可用人物框后按 3:4 裁出人物主区域，输出 480×640 JPEG 缩略图；都没找到合适人物或裁剪失败时回退旧规则「倒数第二张无裁剪」；新增显式旧规则模式 3「自动 · 倒数第二张（旧规则，不检测人物）」，适合想保持旧版封面的用户；封面设置页还可选「自动使用第一张有效图片」、从本话选图裁剪、从手机选独立图片裁剪；自选封面缺失时回退自动人物优先并提示。
- 纯规则在 `util/PersonThumbRules.kt`（置信度 ≥ 0.35、框面积 ≥ 整页 1.2%、宽高 ≥ 整页 6%、相邻 / 重叠框合并、主人物按置信度 + 面积 + 居中加权、3:4 裁剪窗至少覆盖全框且长人物向上偏保留头脸）；用于检测的 `data/PersonDetector.kt` 使用 **MediaPipe Tasks Vision 0.10.14 Object Detector + EfficientDet-Lite0 int8**（COCO person），模型 `efficientdet_lite0_int8.tflite`（4,602,795 字节）随 APK 内置在 `assets/models/`，纯本地 CPU 推理、不联网、不请求任何额外权限、不依赖 Google Play 服务；检测前把图片缩小到最长边约 640 px，命中后只按裁剪区域解码原图，不修改原图。
- 派生缓存存放在私有目录 `files/thumbs/chapter_auto/`（文件名 = 章节 ID + 页文件名序列与算法版本签名 + `.jpg`；无人物 / 全部失败写 `.none` 负缓存标记，页序或算法变化自动失效；检测器暂不可用时不写标记，下次进程重试）。缓存不入备份，删除后可在查看目录时自动重建；缓存大小计入「数据管理 → 存储管理 → 缩略图」，「清理孤立文件」会一并清掉失效 / 孤立的人物缓存。并发上限 1、同键单飞、协程取消立即停止后续候选。
- 真机回归修复的两个问题（详见下文）：① R8 混淆后 MediaPipe 初始化抛 `IllegalStateException: no caller found on the stack`，通过保留 Flogger 原始类名并禁用其优化 / 保留 protobuf 生成类字段解决；② MediaPipe 返回像素坐标而 `PersonBox` 约定 0..1 归一化坐标，导致真机「找不到人物」一直回退旧规则，现改为归一化并通过单测覆盖；算法版本同步升为 `person_v2` 使旧错误负缓存失效。

**全集连续阅读与自动播放**
- 详情页最新章节下方新增独立入口「▶ 全集 · 连续阅读与自动播放」（全部 N 话首尾相接，可调速度自动向下滚动），进入独立页面 `ui/FullReaderScreen.kt`，不影响单话阅读页。
- 布局（`util/FullReaderLayout.kt`）：按 sortOrder（相同再 id）把全部有效非空章节的有效页首尾直接相接，**相邻页之间 0 px**，没有话末卡片 / 下一章按钮 / 分隔线 / 额外空白；每项复用单话阅读的 `ReaderItemView`（含超长图分区、背景色与 0 px 无缝逻辑）。
- 播放与速度（`util/ReaderAutoScroll.kt`）：底部紧凑播放条始终显示播放 / 暂停、当前章节与「第 x/y 张 · 全 N 张」、速度按钮；三档速度「慢 · 50 dp/s」「标准 · 100 dp/s」「快 · 160 dp/s」，选择存偏好下次沿用；自动播放只做固定速度向下滚动（逐帧按真实经过时间并截断单帧上限、保留不足 1 px 余量，不循环）；拖动滚动立即暂停并保存位置；切后台 / 锁屏 / 页面宽度变化立即暂停并保存；到末尾自动停止并显示「已到全集末尾」且禁用播放按钮。
- 进度与已读回写：单纯打开不写进度；播放 / 手动滚动后把当前位置按所属章节写回原 `progress` 与 `chapter_read_state`；连续读到某话话末且该话末页加载成功才记「已读」，跨章跳读 / 跳过的中间章不补记；重开「继续上次」可跳回上次章节与页内偏移；自动播放遇到可见失败页立即暂停不要滚过错误页，等待重试。
- 已知限制与未真机覆盖：失败页暂停、空章节 / 短章节跳过、超长图跨分区自动滚动、跳读不补记等边界由 JVM 单测（`FullReaderLayoutTest`、`ReaderAutoScrollTest`）覆盖；本轮未在真机单独构造失败页 / 空章节场景。

**构建与真机验证（如实区分）**
- JVM 单元测试 **22 个测试类 / 190 个用例全部通过**（新增 `ChapterArchiveNameTest` 8、`VacantChapterPlacementTest` 10、`PersonThumbRulesTest` 9、`FullReaderLayoutTest` 6 / 含 `ReaderAutoScrollTest` 3：4 个新测试类共 33 个用例，另修复原有测试期望；`PersonThumbRulesTest` 新增像素坐标归一化回归用例）。
- 最终 Release APK：`release/mancang-v3.4.0.apk`，30,141,818 字节，SHA-256 `3736bce6ed941dd4aeb78ae09977efec641447c2d3ac234c80196fab40340880`；`release/SHA256SUMS.txt` 10 行；`versionCode=10 / versionName=3.4.0`；与旧版同签名（`603992de…6ff90b`）；仅打包 arm64-v8a / armeabi-v7a。
- 平板真机（联想 TB321FU / Android 16 / 1600×2560）已验证：
  - **覆盖安装**：`adb install -r` 成功，`versionCode=10 / versionName=3.4.0`，原有 4 本书（Star Under Sky / StarSea / StarSea_ZIP / 家政姐姐）与数据保留。
  - **ZIP 一键定位**：首页 FAB 第 4 项与详情 ⋮「一键导入 ZIP（按话号定位）」均可进入；创建测试书 `一键定位测试`（第01、02、10 话）与 `无编号测试`（序章、番外）；首轮 7 包（第05话 新篇、008、第07话 甲、第3-5话 敬请期待、第3卷 设定集、多话合集、番外 日常）预览「已选 7 个压缩包 · 本次将导入 6 话」，008 标「由纯数字文件名推断，请确认」→ 最终话名「第08话」；第3-5话 / 第3卷 / 番外 / 多话合集按未定位追加，多话合集行「这个压缩包包含多话，无法一键定位」带移除 / 重选 / 改用批量追加；点移除后头部「已移除 1 项」；提交完成「新增 6 话 · 7 张图片」与备注，最终目录顺序正确且既有第01/02/10话标题与补零样式未被改写。位置冲突（`第05话 抢位.zip`）整项阻止并提示重命名或改用批量追加；内容重复（`第05话 冲突.zip` 与现有第08话同内容）自动跳过且导入按钮禁用；行内「重新选择压缩包」选 `第06话 重选.zip` 预览刷新；「改用批量追加」进入旧批量追加预览并可取消返回；同批同号 `第06话 同名甲/乙.zip` 冲突，移除甲后导入乙成功；「全部漫画」入口选目标书 `无编号测试` 提示无编号按末尾追加并保留原名，导入「第05话 无编号新章」成功；追加 `第09话 三段.zip` 空位插入到第08话与第10话之间；追加 `第12话 日志.zip`、`第13话 离线.zip` 均按第12、13 位空位插入成功。
  - **人物优先缩略图（含真机缺陷修复）**：修复前真机所有章节均回退旧规则；用临时日志定位到 R8 混淆导致 MediaPipe 初始化失败（`no caller found on the stack`）与 protobuf 字段 `typeUrl_` 被裁，补 `proguard-rules.pro` 后进一步发现检测框像素坐标未归一化导致 `usable=0`；修复并升 `person_v2` 后在平板上验证：`第01话 开端`（倒数第二张直接是人物的 3 页章）、`第02话 雨夜`（倒数第二张风景 → 向前一张命中人物的多候选章）、`第05话 新篇`、`第06话 同名乙`、`第09话 三段`（倒数第二张风景 → 向前命中）、`第12话 日志`、`第13话 离线` 目录缩略图均为 480×640 人物裁剪；`第10话 回归`、`第07话 甲`、`第3卷 设定集`、`第3-5话 敬请期待`、`番外 日常` 等无人物页按旧规则回退；封面设置页显示第01话「自动 · 人物优先（已从倒数第二张起找到人物并裁剪 3:4）」，切「自动 · 倒数第二张（旧规则）」保存后状态变为「（旧规则，不检测人物；第 2 张）」，再切回人物优先保存恢复；**开启飞行模式后导入新章 `第13话 离线` 仍成功生成人物缩略图**，证明离线推理可用。
  - **全集连续阅读与自动播放**：入口位于详情页最新章下方、章节目录上方；进入显示「全集 ·《一键定位测试》/ 第01话 开端 / 第 1 / 3 张 · 全 22 张 / ▶ / 速度：标准 · 100 dp/s」，首次打开未产生进度（无「继续上次」）；点 ▶ 后底部变 ⏸ 且内容在 100 dp/s 下自动向下滚动并出现「继续上次」；打开速度菜单切「快 · 160 dp/s」后底栏更新并生效，重进沿用快档；播放中拖动滚动立即变回 ▶ 暂停；手动滚过第01话末页到第02话首页时章节标题从「第01话 开端」切到「第02话 雨夜」且两页之间无分隔条 / 空白控件（0 px 直接相邻）；退出再进默认回到第01话第1张且顶部有「继续上次」，点它跳回第02话第1张；播放中按 Home 再回来自动暂停为 ▶；快速滚到第12话第3张时显示「已到全集末尾」，点 ▶ 不启动播放；详情页各话状态与进度正确回写（第01~13话已读，继续阅读按钮出现）；将速度恢复为「标准 · 100 dp/s」。
  - **回归与数据清理**：单话阅读第02话打开正常（第 1 / 3 张 · 0%），0 px 布局未回归；「我的」显示应用锁未开启；验收后把 `一键定位测试`、`无编号测试` 移入回收站并彻底删除（未动回收站原有 `ZipImportTest` 与 `家政姐姐` 历史章节项），首页恢复原有 4 本；删除平板 `/sdcard/Download/v34` 测试 ZIP 与临时文件，关闭飞行模式，恢复 `svc power stayon false` / `screen_off_timeout=600000`。
- **本轮未真机覆盖**：人物设置页「自动使用第一张有效图片」保存、从本话 / 手机选图裁剪、自选封面缺失回退提示、清理孤立文件对人物缓存的清理计数；全集页面失败页暂停 / 空章节跳过 / 超长图跨分区滚动 / 旋转或分屏宽度变化暂停 / 跳读不补记；旧批量追加完整提交与 V1 / V2 外部接口在 v3.4.0 上的回归、备份恢复含 v3.4 封面规则与旧规则模式 3 的往返；以上除明确代码与单测覆盖外，仍需后续真机补测。

---

## v3.3.0 更新内容（批量追加按 ZIP 指定第几话插入、应用锁）

**批量追加章节：每个 ZIP 可指定插入位置（应用内预览 + 外部 V2 接口）**
- 应用内批量追加预览页每一话新增「设置第几话」：输入 1～999999 即把该话插入到目标作品第 N 话位置（留空或清除 = 仍追加末尾）；目标话名没有开头编号时按目标作品编号样式自动补（如「第二话 06_e」）。预览页同时展示「插入位置结果预览」：新话落点与已有章节顺延后的新序号；已指定位置的章节禁用 ↑ / ↓ 调整顺序（未指定的仍可排序），校验错误（如多个新话落到同一目标号、编号范围不合法）会阻止开始导入。
- 插入规则（`util/BatchPlacement.kt` 纯 JVM，可单测）：已有带编号且序号 ≥ 目标号 N 的章节依次顺延 +1；顺延时只替换话名开头编号，保留中文 / 阿拉伯数字样式、补零、单位与副标题；不编号章节（序章 / 番外 / 无编号包名等）保持原名与相对位置；多个指定目标号按升序依次插入；若目标作品全部章节都没有编号，则按目录下标 N-1 插入（超过末尾则追加）；最终目录序号唯一，新章节话名开头编号必须等于目标号，未编号章节不得同名。
- 提交时用与预览相同的 `BatchPlacement.plan` 生成最终顺序，并在单个事务内对已有章节执行 `updateTitle + updateSortOrder`、再插入新话；任务记录了目标作品目录快照（`placementSnapshot`），若预览后目录被改动会阻止提交并提示丢弃任务重新导入，避免错位。未指定位置的旧任务 / 旧调用路径完全不变。
- 外部接口 `APPEND_CHAPTERS_V2` 新增可选 `int[]` extra `com.mancang.shelf.extra.CHAPTER_NUMBERS`（`ExternalBatchAppendContract.EXTRA_CHAPTER_NUMBERS`）：长度必须等于 ClipData 压缩包数；每项 `0` = 该包仍追加末尾，正整数 = 该包起始章节序号（多话合集包按包内顺序从 N 起依次分配）；负数、超过 999999、多个包指定相同正数起始号 → 整批 `invalid_input`，不读包不写库；不传该 extra 时与 v3.2 行为一致。
- V2 预览页仍可逐话改标题、调整 / 取消位置；完成页备注改为「已按指定位置插入章节到《…》（已有 N 话序号已顺延）」。

**应用锁（4～8 位数字密码，清后台重进必须解锁）**
- 入口：「我的 → 应用锁」。未开启时输入两次 4～8 位数字开启；已开启时填写当前密码可修改密码，或验证当前密码并关闭应用锁；开启后「我的」副标题显示「已开启 · 清后台重进需要密码」。
- 锁定语义：开启后**从最近任务划掉「漫藏」/ 任务被清除**（任一 Activity 非正常结束销毁，`ActivityLifecycleCallbacks.onActivityDestroyed` 且 `!isFinishing && !isChangingConfigurations`）即记录 `lock_pending` 并进入锁定；应用进程被系统回收 / 强停后冷启动也锁定；锁定后必须输入正确密码才能继续。**只按 Home 键切到后台再回来不锁定**（不会销毁 Activity）。解锁后本次进程会话保持解锁。
- 锁屏页（`ui/AppLockScreen.kt`）：4～8 位数字输入、自动聚焦、错误提示与连续输错次数、忘记密码无法找回提示；`MainActivity`、`ExternalImportActivity`、`ExternalBatchAppendActivity` 三个入口都在 Compose 顶层按锁定状态分流，未解锁时不创建导入 ViewModel、不读取外部文件。主界面锁屏按返回只把任务退到后台（不绕过）；外部 V1 / V2 请求在锁定时先显示锁屏，返回来源按取消回执（V1 `cancelled` 且保留 `REQUEST_ID`，V2 `cancelled`）。
- 安全实现：`util/AppLockHasher.kt` 纯 JVM，仅接受 4～8 位 ASCII 数字；PBKDF2WithHmacSHA256 120,000 次迭代、每密码 16 字节随机盐、256 位输出，Base64 保存盐 + 哈希，校验用 `MessageDigest.isEqual` 常量时间比较。`data/AppLockManager.kt` 用独立 SharedPreferences `app_lock` 保存盐 / 哈希 / pending 标志；密码明文不落盘、不随备份导出、不参与任何网络请求，界面不显示密码。

**对接与说明**
- [`docs/漫藏批量追加章节接口V2对接说明.md`](docs/漫藏批量追加章节接口V2对接说明.md) 已更新：新增 `CHAPTER_NUMBERS` 字段、类型 / 数量 / 取值范围、多话合集起始号规则、插入顺延示例、失败回执与 Kotlin / Java 示例；[`docs/漫藏V1接口对接说明.md`](docs/漫藏V1接口对接说明.md) 更新适用版本说明与锁定页取消时的 `REQUEST_ID` 回传。
- 本地 [`代码说明与功能文档.md`](代码说明与功能文档.md) 新增第 15 章（v3.3.0 功能 → 代码位置、规则、验证与发布记录），[`README.md`](README.md) 即本页。

**构建与真机验证（如实区分）**
- JVM 单元测试 17 个测试类 / **154 个用例全部通过**（新增 `BatchPlacementTest` 10 个、`AppLockHasherTest` 4 个；`ExternalBatchAppendContractTest` 新增 4 个 `CHAPTER_NUMBERS` 校验用例）。
- 最终 Release APK：`release/mancang-v3.3.0.apk`，2,426,014 字节，SHA-256 `05ab19e2ca9471d860b6786e1564a18f8e584631ba1b4ca5a71eaa4fbca168db`；`release/SHA256SUMS.txt` 9 行；`versionCode=9 / versionName=3.3.0`；与旧版同签名。
- 平板真机（联想 TB321FU / Android 16 / 1600×2560）已验证：
  - **V2 `CHAPTER_NUMBERS`**：联合调用 `[2,0]`（第一包插入第 2 话、第二包末尾）后目录为 第一话 / 第2话 插入测试 / 第三话 基础乙 / 第四话 基础丙 / 第五话 基础丁 / 11_new；多话合集起始号 `[3]` 两话自动分配 3、4 且原 3～5 话顺延为 5～7 话（原样保留补零与中文样式）；重复起始号 `[2,2]`、负数 `[-1]`、数量不符 `[2]` 均整批 `invalid_input`、不弹确认页不写库；不传 `CHAPTER_NUMBERS` 的回归请求仍提示「插入位置：末尾追加」并追加到末尾，回执 `imported chapterCount=1 imageCount=1 skipped=0 requestId=v33reg01`。
  - **应用内批量追加指定位置**：多选 3 个 ZIP（`06_e.zip` / `07_f.zip` / `08_g.zip`）→ 分别设置第 2 话、第 4 话、末尾 → 预览页「插入位置结果预览」列出 第一话 开篇、第二话 06_e、第3话 插入测试、第四话 07_f、第05话 合集甲…；提交后目录共 12 话，与预览一致（含 08_g、11_new 等未编号章节保持相对顺序），完成页备注「已按指定位置插入章节到《V32V1Fix2》（已有 6 话序号已顺延）」。
  - **应用锁**：开启 2468 → 应用锁设置页显示已开启；按 Home 后从后台返回仍停留在当前页面不锁定；强停冷启动显示「漫藏已锁定」；错误密码 1111 → 提示「密码错误，请重试（已连续输错 1 次）」；锁屏按返回 → 退到桌面，再进仍锁定；输入 2468 正确解锁；**从最近任务卡片上划掉漫藏后重进 → 必须输入密码**（核心路径实测通过）；修改密码为 1357 后旧密码 2468 失效、新密码 1357 可解锁；锁定状态下外部 V2 / V1 请求都先显示锁屏，按返回分别回传 `cancelled`（V1 回执保留 `requestId=v1lock01`，修复前丢失已修复并复测）；用当前密码关闭应用锁后强停重启直接进入书库。
- 验收后已卸载测试发送端 `com.mancang.v32tester`、清理测试 ZIP、彻底删除测试作品 `V32V1Fix2`（未动回收站历史项），书库恢复原有 4 本（Star Under Sky / StarSea / StarSea_ZIP / 家政姐姐），应用锁已恢复为**未开启**。

---

## v3.2.0 更新内容（外部批量追加章节接口 V2、V1 兼容与稳定性修复）

**新增：外部批量追加章节接口 V2（给其他 Android 软件接入）**
- 动作 `com.mancang.shelf.action.APPEND_CHAPTERS_V2`，接收组件 `com.mancang.shelf.ExternalBatchAppendActivity`（`exported=true`，同时注册 action intent-filter）；可通过显式 ComponentName 或 Action + `setPackage("com.mancang.shelf")` 启动；文件只放在 `ClipData`（1～200 个 `content://` ZIP/CBZ），`Intent.data` 与 `Intent.type` 必须为空，配合 `FLAG_GRANT_READ_URI_PERMISSION`。
- 请求 Extras：`BOOK_TITLE` 必填（去控制字符、最多 200 字符），作为已有作品搜索词，**只能追加到已有作品，绝不新建**；`CHAPTER_TITLES` 可选（`String[]` 或 `ArrayList<String>`，数量必须等于压缩包数，空白/null 用默认话名，单话包覆盖话名，多话合集保留包内章节名并在预览提示未使用覆盖标题）；`REQUEST_ID` 可选（1～64 位 `[A-Za-z0-9_-]`）。拒绝嵌套 Intent、`file://`、`http(s)`、本应用私有 authority 与任何非法项，整批拒绝、不截取部分执行。
- 目标匹配：`BOOK_TITLE` 与作品标题 `trim()` 后忽略大小写完全相等且只有 1 部时自动预选；否则进入「选择要追加的作品」页（搜索框预填、只列已有作品、无新建入口）。V2 只追加到所选作品末尾，不接收目标书库 ID、中间插入、改号、跳过预览等指令；复用批量追加预览页（可改名、排序、查看/排除图片、重复内容标记与用户确认）。
- 读者模式门禁：显示「需要作者模式」；「取消并返回来源」直接回 `cancelled`，不读取压缩包、不写书库；「切换到作者模式并继续」会把应用持久化为作者模式再继续。
- 回执（全新 Intent）：`STATUS`、`CHAPTER_COUNT`、`IMAGE_COUNT`、`SKIPPED_CHAPTERS`、合法时的 `REQUEST_ID`、最多 500 字符的 `MESSAGE`。`imported` → `RESULT_OK(-1)`；`cancelled` → `RESULT_CANCELED(0)`；`duplicate`（全部重复，`skipped>0`）及 `invalid_input` / `busy` / `permission_denied` / `insufficient_space` / `failed` → `RESULT_FIRST_USER(1)`；部分重复仍为 `imported` 且 `SKIPPED_CHAPTERS>0`。
- 与 V1 共用全局外部导入互斥锁：另一份外部导入持锁时立即返回 `busy`；压缩包扫描致命错误会先显示漫藏内错误页，用户点「返回来源」后才回传 `invalid_input`；完成页点「查看作品」会打开漫藏主界面，发送端的回执可能延迟到返回发送端后回调，发送端不应自动重发。
- 对接说明：新增 [`docs/漫藏批量追加章节接口V2对接说明.md`](docs/漫藏批量追加章节接口V2对接说明.md)（含 V1/V2 选择表、字段约束、结果码、回传时机、Kotlin/Java 发送端示例、真机验证与未覆盖项）；同步更新 [`docs/漫藏V1接口对接说明.md`](docs/漫藏V1接口对接说明.md) 与 [`docs/漫藏多话与多ZIP导入对接说明.md`](docs/漫藏多话与多ZIP导入对接说明.md)。

**V1 单章接口兼容与竞态修复**
- V1 的 Action、组件、字段与回执 extras 完全未变。本轮修复 V1「新建漫画并创建一话」偶发卡在“正在保存数据…”的缺陷：数据库事务已提交，但 `ExternalImportViewModel.confirm()` 中从 IO 线程 `mainHandler.post` 的进度消息晚于 `Stage.Success` 执行，把终态覆盖回 `Stage.Committing`，导致界面不进入结果页、发送端收不到回执。修复为 3 处进度 `post` 增加 `gen == generation && confirming && stage is Stage.Committing` 守卫，并在 Success 前置 `confirming = false`；修复后真机复测 V1 新建与 V1 追加均正常回传 `imported`。

**批量追加重复跳过计数修复**
- 修复部分重复场景（1 个重复包 + 1 个新包）完成页未显示跳过数量、V2 `SKIPPED_CHAPTERS` 误报 0 的问题：`ImportPlanInput` / `ImportJob` 记录 `preSkippedDuplicates`（预览阶段已判定内容重复且未点「仍然导入」的章节数），`ComicImporter.commitJob` 返回 `preSkippedDuplicates + dupSkipped`；完成页显示「跳过与现有内容完全相同的章节 Z 话（不重复导入）」，V2 回执 `imported` 时同步携带 `SKIPPED_CHAPTERS=Z`。全部重复仍走 `duplicate`（`CHAPTER_COUNT=0 / IMAGE_COUNT=0 / SKIPPED_CHAPTERS=N`）。

**构建与真机验证（如实区分）**
- JVM 单元测试 15 个测试类 / **136 个用例全部通过**（新增 `ExternalBatchAppendContractTest` 8 个，覆盖 V2 动作/字段名、标题数量与清洗、结果码与消息清洗）。
- 最终 Release APK：`release/mancang-v3.2.0.apk`，2,403,266 字节，SHA-256 `cc08a3cf161c49e95c77672a8c28bfae47d67ca3ebcbb852766ff3e73a6c138d`；`release/SHA256SUMS.txt` 8 行；`apksigner` 核对 versionName `3.2.0` / versionCode `8`，签名证书 SHA-256 与旧版一致。
- 平板真机（联想 TB321FU / Android 16 / 1600×2560）已验证：V2 3 包（2 ZIP + 1 CBZ）批量追加 3 话 5 图、标题覆盖/默认名/多话合集 2 话 2 图/单包覆盖/无标题数组；全部重复 `duplicate skipped=3`；部分重复（本轮修复后）`imported chapterCount=1 imageCount=1 skipped=1`；取消；不存在同名/仅部分匹配进入手选页并点选/取消；缺 `BOOK_TITLE`、标题数不符、`Intent.data` 非空、非 ZIP 错误页后回 `invalid_input`；仅 Action + `setPackage` 启动；并发 `busy` 与锁释放；读者模式门禁取消与切换作者继续（重启仍为作者）；完成页「查看作品」及回执延迟；最终 APK 上 V1 追加与 V1 新建回归通过。
- 验收后已删除全部 6 本 V32 测试书并彻底删除，首页恢复原有 4 本（Star Under Sky / StarSea / StarSea_ZIP / 家政姐姐），卸载测试发送端并清理设备测试文件、恢复常亮设置；未改动回收站原有历史项。未单独真机覆盖的边界（200 包上限、嵌套 Intent、`permission_denied` / `insufficient_space`、进程回收、旋转等）见 V2 对接说明第 8 节，以代码与单元测试为准。

---

## v3.1.0 更新内容（检查更新双渠道与话内 0 px 无缝阅读，按 `ProjectPlan/projectplan3.1.txt` 落地）

**检查更新：GitHub Pages 静态版本清单为主、GitHub Releases API 为备**
- 主渠道 `https://qyl123665408.github.io/mancang/version.json`（静态文件，不消耗 GitHub REST API 匿名额度）；主渠道超时 / 解析异常 / 404 / 受限 / 版本冲突或明显落后时，才尝试一次备用渠道 `https://api.github.com/repos/qyl123665408/mancang/releases/latest`。主渠道成功时 API 请求数为 0；每轮每渠道最多一次，不同时请求、不查询 `/rate_limit`、无后台循环重试。
- 单次检查总预算 10 秒：主渠道最多 4 秒，备用最多 6 秒且只使用剩余预算；离开页面后后台继续，点「取消本次检查」会断开当前连接并阻止后续备用请求，迟到响应旧世代不会覆盖新状态。启动、设置页开关与手动点击共用一个检查任务；手动点击 30 秒防抖（复用当前状态），自动检查默认关闭、开启后按最近一次**实际网络请求**至少间隔 24 小时；仅真正发请求才记录「最近尝试」，同一轮两次请求只记一笔。
- 严格数据校验：`version.json` 要求 `schemaVersion=1`、`packageName=com.mancang.shelf`、`channel=stable`、严格 `X.Y.Z` 无前导零的 `versionName`、`tag=v<versionName>`、正整数 `versionCode`、ISO 8601 `publishedAt`，`notes` 截断至 2000 字；主渠道 64 KiB、API 1 MiB 响应上限，超限 / 截断 / HTML 登录页 / 缺字段按数据异常处理。备用 API 排除草稿、预发布与非正式标签，并要求同一次响应存在非空附件 `mancang-v<versionName>.apk`，否则提示「正式安装包暂不可用」。
- 版本比较：备用渠道把版本名按整数逐段比较（`3.10.0 > 3.9.0`），主渠道同时比较 `versionCode` 与版本名；同名不同号、同号不同名、方向矛盾判为发布信息不一致并转备用；备用返回同一冲突标签时提示人工核对发布页，不绕过冲突。主渠道低于本机或较新缓存时用 API 核对：单份可信但落后显示「版本信息可能尚未同步」且不覆盖较新缓存；两渠道都返回同一较低版本时接受公共版本、停止推荐旧高缓存且不提示降级（低于本机提示已安装版本高于公开版本）。
- 缓存与 304：有效结果与成功时间在同一次 `SharedPreferences.Editor` 提交；主渠道验证标记（ETag / Last-Modified）与对应的已校验内容一起保存，只有同渠道、同 URL、本次带验证标记且内容有效时才复用 304；无对应内容的 304 视为未取得数据。旧版缓存可读取并在恢复时重新校验版本与重建固定链接，但旧缓存无验证标记，不参与 304；失败、取消、404、格式错误、冲突均不改写最近成功时间与缓存。
- 限流与错误分类：API `403/429 + X-RateLimit-Remaining: 0` 为主要额度用尽，取 `X-RateLimit-Reset`（UTC 纪元秒）与有效 `Retry-After` 较晚者，并结合响应的 `Date` 校正设备时钟偏差；带明确 secondary / rate limit exceeded 证据的 403 按确认限流遵守 `Retry-After`；任意渠道 429 只暂停该渠道且不误称为 GitHub API 每小时额度耗尽；普通 403 显示「访问被拒绝」、不编造恢复时间但遵守有效 `Retry-After`；Pages 404 为版本清单不可用、API 404 为未取得正式发布信息（不写成功时间）；超时 / 网络 / 证书安全连接失败 / 5xx / 解析 / 超限分别记录。确认限流但无有效恢复时间时本地退避 1 → 2 → 4 → 8 → 16 → 30 分钟封顶，仅在下次允许时尝试，不创建自动重试任务。
- 分渠道限制持久化：各渠道的「下次可请求时间 / 连续限流次数」分开保存、重启仍生效；等待期跳过该渠道并发起另一个，两渠道都在等待期时整轮 0 请求并显示最早可重试时间（如「备用接口预计今天 14:23 后可重试」）；成功访问某渠道只清除该渠道限制（API 成功恰好用尽最后额度时先处理成功再记录重置时间；主渠道后续成功不清除 API 未到期的等待）。
- 所有网络请求只允许预设 HTTPS 地址，禁用自动重定向并拒绝跨域 / 降级跳转；响应体按上限读取并严格 UTF-8 解码；界面只打开固定官方发布页或由校验通过的稳定 tag 构造的 `https://github.com/qyl123665408/mancang/releases/tag/v...`，不直接使用响应里的 `html_url`。

**「关于与更新」与「我的」**
- 暖橙界面重排：应用信息、自动检查开关（默认关，开启立即走同一 24 小时判断）、检查 / 取消按钮（文案随状态与记录显示「立即检查更新 / 重新检查 / 取消本次检查」）、始终保留「打开官方发布页」；支持 Idle / Checking / UpToDate / Available / Failed 状态，旧缓存明确标注「上次检查结果 / 上次成功检查」，失败时同时显示原因与上次有效版本（与新版本比较）。
- 「查看原因 ▾」可展开：最近尝试、最近成功、主渠道与备用渠道各自失败类别 / 状态码 / 是否跳过等待 / 预计可重试时间、两个固定地址、结果来源；不展示响应正文。
- 失败标题区分「暂时无法确认最新版本」（无可用结果）与「本次检查未成功」（有旧结果）；普通 403、429、Pages 404、API 404、缺 APK、冲突、超时 / 网络 / 安全连接 / 服务异常等均有对应中文说明；「忽略此版本 / 取消忽略」只影响「我的」提示，手动检查仍可看到该版本。
- 「我的」页实时同步：Available 且未忽略时显示新版本提醒（来自缓存时写「上次发现新版本 vX」）；检查失败且缓存版本高于本机时显示灰色「上次发现新版本 vX · 本次检查未成功，上次成功检查 …」；「关于与更新」副标题随检查状态与时间更新。
- 隐私说明与 Manifest 注释同步为「正常优先读取 GitHub Pages 静态版本清单，异常时才访问 GitHub Releases 公开接口；不带漫画、图片、作者信息、阅读记录或设备唯一标识，不上传私人数据；下载由系统浏览器打开发布页手动确认」；应用仍只有 `INTERNET` 一个权限，不申请安装权限、不静默更新、不内置令牌。

**话内图片 0 px 无缝阅读**
- 移除 `ui/ReaderScreen.kt` 每张图最后一段后面的 4dp `Spacer` 与中间 `Column`，正文直接渲染每个图片项；相邻图片上下紧接，新增间距固定 0 dp、布局空隙 0 px（普通图之间、普通图与超长图之间、两张超长图之间均不加边距 / 分隔线 / 背景条），话末「本话阅读结束」卡片仍在最后一张图之后并手动切换章节。
- 超长图最后一个分区的 `bottomFraction` 改为 `(tileIndex + 1) / tileCount`，与下一分区 `topFraction` 同源，共用同一像素边界；不重叠、不拉伸、不裁画面。
- 阅读背景纯黑 / 深灰 / 暖白保留，显示在图片未覆盖的区域；原图自带白边、透明边缘与作者留白按原图显示，不自动裁剪或改写；进度百分比、滑块、精确位置恢复、加载失败原位重试与已读判定逻辑不变。

**版本清单发布流程（GitHub Pages）**
- `.github/scripts/generate_version.py`（仅 Python 标准库）：`fetch-latest` 读取 latest 正式 Release；`build` 校验 latest 非 draft / prerelease、存在 `mancang-v<versionName>.apk` 与 `SHA256SUMS.txt`、附件名与 tag / 版本名一致、SHA256SUMS 唯一匹配且与实际 APK 哈希一致，直接解析 APK 二进制 AXML 清单核对包名 `com.mancang.shelf`、`versionName`、正整数 `versionCode`，并用 `--cert-sha256` 比对 APK 签名证书指纹；输出目录清空后只生成 `version.json`（单行 UTF-8，`schemaVersion/packageName/channel/versionName/versionCode/tag/publishedAt/notes`，notes ≤ 2000）与站点入口 `index.html`，校验输出恰好两个文件；`verify-latest` 用于部署前再次确认 latest 未被更高版本取代。
- `.github/workflows/publish-version.yml`：监听 `release: published` 与手动 `workflow_dispatch`，排除草稿 / 预发布；下载最新正式附件、用 apksigner 核对唯一签名者指纹后生成清单；`concurrency` 串行部署；deploy 前再次 `verify-latest`，若已有更高正式版则跳过旧任务部署，防止旧清单覆盖新版本；Pages 仅发布 `dist/` 的 `index.html` 与 `version.json`，不包含源码、密钥或 APK（APK 仍由 Releases 提供）。注意：`release.published` 运行的 ref 是标签，仓库 `github-pages` 环境的部署策略已同时允许 `main` 分支与 `v*` 正式标签；若同一提交先手动部署过旧清单，需要在新提交上手动 `workflow_dispatch` 刷新（发布记录见下方「测试与验证」及《代码说明与功能文档》13.10）。
- `site/index.html`：无外部资源的暖橙静态介绍页，列出主要功能、官方发布页 / 版本清单 / 仓库链接与隐私说明。
- 旧版升级路径保留：v3.1.0 同时发布正式签名 APK、`SHA256SUMS.txt` 与升级说明；v3.0.0 及更早版本仍可通过原 GitHub Releases 接口或直接打开官方发布页下载覆盖安装，无需卸载或清数据。

**测试与真机验证（如实区分）**
- JVM 单元测试 14 个测试类 / **128 个用例全部通过**：`UpdateErrorClassifierTest` 按新契约重写（9 个），`VersionCompareTest` 扩展至 8 个，新增 `UpdateProtocolTest`（10 个）、`UpdateEngineTest`（36 个，使用 FakeTransport / FakeStorage / 可控时钟覆盖 U01–U14、U17 的渠道选择、冲突、限流等待、304、缓存、预算与取消状态等）、`UpdateCheckCoordinatorTest`（5 个，真实 IO + Latch 覆盖并发防重、防抖、取消断连、旧响应不覆盖、自动 24 小时与忽略）；`ReaderLayoutTest` 9 个继续覆盖长图分区首尾相接与位置 / 进度往返。
- 最终 Release APK：`release/mancang-v3.1.0.apk`，2,386,386 字节，SHA-256 `ddfc72e1aedcd825119b82c2b4ac3fbffcbe8ade06fdbd381def74a6eb5223d4`；`release/SHA256SUMS.txt` 7 行；`apksigner` 验证签名证书指纹与旧版一致。
- 平板真机（联想 TB321FU / Android 16 / 1600×2560）已验证：v3.0.0（versionCode 6）→ v3.1.0（versionCode 7）`adb install -r` 同签名覆盖升级成功，首页 4 本漫画、阅读记录、个人设置与旧偏好保留；「我的 → 关于与更新」显示版本 v3.1.0、自动检查默认关、动态「重新检查」按钮与 Idle 文案、双渠道隐私说明、官方发布页入口；离线 / 平板当前网络 SSL 失败时点击检查：日志按序请求 `qyl123665408.github.io/mancang/version.json`（约 4.04 s 超时）→ `api.github.com/.../releases/latest`（约 5 s 后 SSL 失败），最终显示「暂时无法确认最新版本 / 版本清单请求超时，备用接口安全连接失败。」，不写成功时间与缓存，最近尝试时间更新，证明 4 s / 6 s 预算、主备切换与真实失败组合提示。
- 话内无缝真机验证：StarSea 第2话（2 张 800×1200 测试图，原图首行 alpha=128、上/下为浅绿背景）滚动至交界处，隐藏工具栏后截取 1600×2560 原始画面逐行分析：第 1 张显示高度 2400 px（等比铺满屏宽 1600），第 2 张顶边位于 y=1244，交界处直接由第 1 张底行浅绿背景 (23,184,144) 过渡到第 2 张原图首行半透明混合 (12,92,72)，第 2 张内部深绿面板边框出现在 y=1323–1327（= 第 2 张顶边 + 80 px，与原图第 40 行 × 2 倍缩放一致）；原 4dp 缝会额外插入约 8 px 背景条，实际测量不存在，证明正文图片 0 px 无缝且保留原图自带透明边。样图截图见 `E:\\AndroidBuild\\dl\\shots\\v31_seam_raw.png`（本地验收材料，不入库）。
- 真机在线成功路径（2026-12-22 补测）：GitHub Pages 线上 `version.json` 已更新为 v3.1.0 后，用 PC 本地临时 HTTP CONNECT 隧道（只透传 TLS、不解析或修改响应）+ `adb reverse tcp:18790` + 平板临时系统代理完成真实在线检查：清空日志后点「重新检查」，代理仅记录 1 条 `CONNECT qyl123665408.github.io:443`、无 `api.github.com` 连接，logcat 仅 `GET qyl123665408.github.io/mancang/version.json timeout=4000ms conditional=false` 后 `检查成功 state=UpToDate ... source=PAGES`，界面显示「当前版本与正式版一致（v3.1.0）」「检查时间：2026-12-22 20:41 · 来源：版本清单」，「查看原因」显示最近尝试 / 最近成功与双地址；30 秒后再次检查发送 `conditional=true` 条件请求并成功（仍 1 次 Pages CONNECT、0 次 API，检查时间更新 20:42）；返回「我的」副标题同步为「漫藏 v3.1.0 · 当前已是最新版本（2026-12-22 20:42）」。测试后已恢复平板系统代理为 `null`、只移除 18790 映射（保留原有 tcp:8765）并关闭代理进程。未真机覆盖的场景（如 `Available` 新版本提示在 v3.1.0 真机、连续多轮限流倒计时、HTTP 304 响应码直接观测、越权证书、旋转等）以单测 / 状态机测试为准，详见《代码说明与功能文档》第 13 章。

---

## v3.0.0 更新内容（从其他应用导入一话，按 `ProjectPlan/projectplan3.0.txt` 落地）

**系统分享与打开方式**
- 在相册选中一张 / 多张图片，点「分享 → 漫藏」；或在文件管理器把单话 ZIP / CBZ「分享给漫藏」或「用漫藏打开」，直接进入「导入一话」确认页。支持 `ACTION_SEND`（单图、单包）、`ACTION_SEND_MULTIPLE`（多图；多图 + 压缩包混发整批拒绝）、`ACTION_VIEW`（图片或压缩包，限 `content://`）。
- 每次只接收**一话**：散图按发送方给的顺序排列；单个 ZIP / CBZ 按完整相对路径自然排序（`1.jpg → 2.jpg → 10.jpg`），自动逐层跳过「只有唯一子目录」的外壳（如 `书名/第01话/…`），展开后若发现多个含图顶层目录则判为多话合集并拒绝，提示改用应用内「批量导入 / 批量追加章节」；备份 ZIP 只提示去「从备份恢复」，不触发恢复；嵌套 / 分卷 / 加密 / 路径不安全 / 重名条目的包整包拒绝。
- 读者模式下只显示「收到 N 个文件 · 导入漫画需要作者模式，当前为读者模式，未读取文件内容或书库」，可「取消」或「切换到作者模式并继续」；未主动切换不会读文件或书库。

**专用接口 `IMPORT_CHAPTER_V1`（给其他 Android 应用接入）**
- 动作 `com.mancang.shelf.action.IMPORT_CHAPTER_V1`，组件 `com.mancang.shelf.ExternalImportActivity`；文件只放在 `ClipData`（`Intent.data` 与 `type` 必须为空），通过 `FLAG_GRANT_READ_URI_PERMISSION` 授权；可选字段前缀 `com.mancang.shelf.extra.`：`BOOK_TITLE` / `CHAPTER_TITLE` / `REQUEST_ID`。目标书 ID、插入位置、改号指令、跳过预览、覆盖等字段一律不采纳。
- 退出时用全新 Intent 回传 `STATUS`、`IMAGE_COUNT` 与原 `REQUEST_ID`（若合法）：`RESULT_OK / imported`、`RESULT_CANCELED / cancelled`、`RESULT_FIRST_USER / duplicate | invalid_input | permission_denied | insufficient_space | busy | failed`。不返回图片、Uri、书名、话名、书库 ID、路径或内部异常。完整接口说明与 Kotlin 调用示例见 [`代码说明与功能文档.md`](代码说明与功能文档.md) 第 12 章。

**共用确认页（系统分享 / 打开方式 / V1 / 应用内插入共用）**
- 顶部「导入一话」+ 取消；缩略图横排带序号，可按文件名排序、倒序、恢复原序，「查看全部 / 调整顺序」对话框内可长按拖动、↑/↓、点开大图、勾选 / 排除单页；坏图 / 不支持格式逐条列出原因，必须点「跳过这几张，继续导入其余 N 张」确认后才能继续；全部无效则整批停止。
- 去向每次由作者亲自选：**新建漫画并创建一话**（书名必填，同名书存在时必须明确选择「改为给已有漫画新增一话」或「继续新建同名漫画」；默认勾选「同时加入我的书架」）或**给已有漫画新增一话**（可搜索全部有效漫画，含未加入书架的，排除回收站；显示封面 / 话数 / 最近一话）。不自动选书或直接保存。
- 已有书支持「末尾插入」与「中间插入」：默认末尾插入；中间插入点选目标章节前后位置，从章节行 ⋮ 的「在此话前 / 后插入…」进入时位置锁定。默认从完整阅读顺序取「前一章序号 + 1」；新书默认「第一话」，样式沿用「第N话 / 第N章」、中文数字或补零格式。
- **章节序号选填、只输入数字**：点右侧 `▼` 展开并自动聚焦数字键盘，收起保留手填值；输入框只接受 `0～9` 组成的正整数（不接受汉字、正负号、小数、字母或单独的 0），显示「可填 3～9，留空默认 3」/「请输入大于 10 的整数，留空默认 11」；越界禁用确认且不自动改到最近可用数；点「清空并恢复自动编号」立即恢复默认。无可用序号（相邻编号差 1、首章为第 1 章前、候选均被占用）时提示「此位置没有可用序号，请先手动修改已有章节序号或重选位置」并提供「修改章节序号 / 重选位置」。
- **手动改号**：预览中可「修改章节序号…」调整已有章节编号，只替换编号保留副标题与补零宽度，改号与新章节在同一事务保存；改号与已有章节重号（按数字值比较，格式 / 单位 / 副标题不能绕过）会被拦截。
- **内容查重**：按最终保留图片的 SHA-256 顺序摘要与目标书全部有效章节比对，图片内容与顺序完全相同即提示「这组图片已在本书中」，可换书 / 返回调整 / 结束本次导入（V1 返回 `duplicate`）；改章节号不能绕过；未编号章节同名但内容不同要求改话名。
- 成功页显示「最终书名 / 最终话名 / 实际写入 N 张图片」，可「查看新增章节」或「返回来源」（V1 以 Activity Result 回传）。失败时书库不改动；提交前清理本次生成文件，提交后即使清理或回传失败也绝不删除已入库图片；启动时 `files/incoming` 遗留会话按清单与数据库引用核验恢复。

**应用内插入入口（作者）**
- 详情页「＋ 添加话」新增「从图片新建一话（可选末尾或中间插入）」「从单话 ZIP / CBZ 新建一话（可选末尾或中间插入）」；章节行 ⋮ 新增「在此话前插入…」「在此话后插入…」，可选「从相册 / 文件选择图片」或「选择单话 ZIP / CBZ 压缩包」。同样进入共用确认页，目标书自动锁定。
- 应用内旧入口保持：新建空白话（按同一套编号规则自动取号）、文件夹 / ZIP / CBZ 批量导入、多选 ZIP 追加、单话编辑页「从 ZIP 导入本章」；这些入口不改动。

**一致性与保护**
- 新增章节、页面、目录排序（中间插入会顺移后续章节 `sortOrder`，旧章节 ID / 图片 / 章节封面 / 阅读进度保持不变）与手动改号在同一 Room 事务提交或回滚；提交前在互斥区重读目录，若预览后目录变化则刷新预览并要求重新确认；事务内再次查重。
- 章节编号同书唯一规则统一到 `addChapter`（空白话默认号）、`renameChapter`、插入提交、回收站恢复（恢复会造成重号时阻止并提示先改已有章节序号）与备份恢复（同一本书备份内出现重复编号时阻止恢复并指出冲突）；旧书库已有重号保留原数据、显示冲突，不强制改写，但禁止新产生重复编号。
- Room 3、备份 schema 3 未变，无新增第三方依赖与权限（仍只有 `INTERNET`）。

**测试与验证（如实区分）**
- JVM 单元测试 11 个测试类 / **66 个用例全部通过**（新增 `ChapterNumberingTest` 10 个、`ExternalImportContractTest` 4 个）。
- 真机（联想 TB321FU 平板 `HA2CMD94`，Android 16）已验证：单图 SEND 新建书并手填序号 12 →「第十二话」1 页；多图 SEND_MULTIPLE 3 张默认保持发送顺序、按文件名排序 / 倒序 / 恢复原序、取消返回 `cancelled`；V1 给已有书末尾插入并采用建议序号 13、实际写入 3 张并回传 `imported/count=3/requestId`；V1 重复内容返回 `duplicate`；V1 无 ClipData、多话包、非压缩包返回 `invalid_input`；`ACTION_VIEW` 打开 CBZ 预览 1 包 3 图自然排序；`Mixed.zip` / `Wrapped.zip`（外壳目录跳过）识别；坏图列出并需确认跳过；应用内 ZIP 新建一话、中间插入无可用序号阻止、手动把第3话改第6话后插入第5话并对目录顺序验证、章节行「在此话前插入」锁定位置；读者模式门禁取消 / 切换；杀进程重启后已提交章节仍在。
- 未真机覆盖（代码 / 单测覆盖，详见文档 12.6）：旋转屏幕与重复点击、并发双提交、预览后目录被外部改变、同号不同内容与副标题绕过、多包 SEND_MULTIPLE / 备份包分享、无授权 / 伪造 Uri / 越界 / 超限 / 空间不足、`permission_denied` / `insufficient_space` / `busy` 结果码、提交前失败注入与提交后清理失败、断网 / 移走来源 / 备份恢复、回收站恢复编号冲突、重复编号备份恢复、A04 / A07 / A09（部分）/ A11–A14 / A16–A19 / A21–A30 / A32–A36 等；未在 Android 8 模拟器 / 其他真机复测。

---

## v2.1.1 更新内容（章节级 ZIP 导入）

**单话编辑里从 ZIP 导入（一话一个包）**
- 入口：详情页章节行 ⋮ →「编辑章节与图片」→ 顶部「**从 ZIP 导入**」；空章节页底部还有「**从 ZIP 导入本章**」按钮。每次选一个 ZIP / CBZ，把包内有效图片追加到当前章节草稿末尾。
- 识别规则：包内根目录散图，或单个文件夹（允许其下多层子目录）里的图片全部算这一话；`封面.jpg`、`cover.png` 等命名在这里也是普通页，不会被当成封面排除；按完整路径自然排序（`1.png → 2.png → 10.png`）；隐藏文件、`__MACOSX`、系统文件忽略，不支持的图片格式与坏图跳过并在提示里列出原因。
- 整包拒绝（写入任何图片前，以 `ZIP 导入失败：…` 提示）：包内含**多个顶层文件夹**（可能是多话合集，提示到作品详情页用「批量追加章节 → 从 ZIP / CBZ 追加章节」整包导入）、漫藏备份 ZIP、嵌套压缩包 / 分卷、加密或损坏、路径不安全、重名条目、超过条目 / 单文件上限、无可用图片、存储空间不足、全部图片解码失败。
- 草稿语义：导入的图片先成为草稿里的新图片，**保存前不写数据库**；返回并「放弃」会自动清理本次 ZIP 导入生成的文件；导入过程中退出或切换章节也会清理；保存中 / 正在忙时拒绝再次导入。

**批量追加章节时可一次选多个 ZIP（各成一话）**
- 入口：详情页顶栏 ⋮ →「批量追加章节」→「**从 ZIP / CBZ 追加章节（可多选，每个单话包以包名为话名）**」，系统选择器支持长按进入多选。
- 合并规则：每个压缩包单独按原规则扫描后合并为一份追加预览——单话散图包（根目录散图，或一层同名外壳目录展开后是散图）以**包名（去扩展名）作为话名**，带章节目录的包保留其章节；任一个包损坏 / 加密 / 嵌套 / 是备份包等致命问题会整体拒绝并指明包名（`「xxx」：…`）；多个包出现重复章节名会在预览中提示，可改名或取消勾选；预览里显示「来源：压缩包『包 A、包 B』· 识别 N 话（已勾选 N 话）」，每话的封面候选、查重、顺序调整、排除图片、末尾追加等行为与单包追加一致。
- 任务兼容：导入任务（`job.json`）新增可选字段 `archives` 与每页 `archiveIndex`（默认 0 / 空），多包任务在任务目录保存 `source_0.zip、source_1.zip…`，暂存、断点续传、提交、查重都按页读取对应压缩包；旧版单包任务仍可正常继续。

**测试与验证**
- 新增单测 `ImportRulesTest.chapterZipTopLevelFoldersDetectMultiChapterCollections`，JVM 单元测试共 52 个全部通过；Release APK 2,265,194 字节，已覆盖安装到平板并真机验证单话 ZIP 导入、多文件夹拒绝、放弃清理、多选 ZIP 追加（详见 [`代码说明与功能文档.md`](代码说明与功能文档.md) 第 11 章）。

---

## v2.1.0 更新内容（历史；按 `ProjectPlan/projectplan2.1.txt` 落地）

**批量导入：文件夹 / ZIP / CBZ（作者）**
- 入口：全部漫画右下角「**＋ 新建 / 导入**」→ 新建漫画（手动）/ 从文件夹导入（每章一个文件夹）/ 从 ZIP / CBZ 压缩包导入；详情页顶栏 ⋮ →「批量追加章节（从文件夹 / ZIP / CBZ）」。
- 目录识别：根目录的多个子文件夹各识别为一话；根目录只有一组散图时作为一话；单个 ZIP / CBZ 只有一层同名外壳目录时自动展开；优先识别根目录的 `封面 / cover`、`详情图 / detail` 与 `简介.txt`（UTF-8，保留自然段），候选封面/详情图提供真实缩略图预览；支持 JPG / JPEG / PNG / 静态 WebP，坏图、不支持的格式、空章节逐条列出原因并跳过。
- 排序：章节按文件名自然排序 + 中文话名编号（第一话 / 第2话 / 第10话…）排序；根目录同时有散图和章节目录时，散图列为待确认的一话（默认不勾选）；漫藏备份 ZIP 会被识别并提示改用「从备份恢复」。
- 导入预览：可改书名 / 简介、选择双封面候选、勾选章节、上下移动、改名、反转图片顺序、展开查看并排除单张图片、勾选「同时加入我的书架」；实时显示预计占用与设备可用空间。
- 同名与查重：新建时已有同名 / 相近标题作品 → 先选择「追加到《X》末尾」或「另建新作品」；追加模式下，与现有章节**内容与顺序完全相同**的章节默认跳过并可切换「仍然导入」，**同名但内容不同**的章节必须改名或取消勾选（改名后提示自动变为「已改名：不再与现有「X」冲突」）；全部所选章节都重复时直接提示「导入完成 · 新增 0 话 · 跳过重复 N 话」，不会留下未完成任务；章节内重复图片会标出位置但不自动删除。
- 导入任务：每个任务独立目录（`files/import_jobs/<id>/`，含 `job.json` 检查点、`staged/` 暂存图与缩略图、ZIP 副本），逐话暂存并校验解码；可「暂停并保留任务」或取消；退出重进会提示「发现未完成的导入任务（继续导入 / 丢弃任务）」，全部漫画顶部横幅与「我的 → 数据管理」也能继续或丢弃；提交在互斥锁中完成，先复制并核对文件、再在单个事务写入，失败回滚已写文件，不留半本作品；已提交的章节不会重复写入。

**作者自定义章节封面**
- 入口：详情页章节行 ⋮ →「设置章节封面…」（仅作者）；图片管理页与导入预览页也可以使用当前图片设为章节封面。
- 规则：`自动 · 倒数第二张有效图片`（默认，延续 v2.0.1 缩略图规则，只有 1 张用这张、0 张显示占位）、`自动 · 第一张有效图片`、`从本话选择图片并裁剪`、`从手机选择独立图片并裁剪`。
- 设置页：左侧 3:4 裁剪预览 + 右侧目录行小样；可放大 / 缩小（1×–5×）、拖动、重置；保存后生成独立的 480×640 JPEG（`covers/chapter_*.jpg`），不修改原图；选「恢复默认」即回到自动规则。
- 一致性与回退：自动规则下的封面随排序、替换、删除、恢复后按**当前有效图片顺序**实时重算；自选封面在原页重排 / 替换 / 删除后仍保留；自选封面文件缺失或损坏时回退默认「倒数第二张」并在章节行提示作者重新设置；空章节即使有自选封面仍显示「暂无内容」，不进入阅读。
- 详情页章节目录、编辑页「预览详情页（草稿）」、导入预览共用同一套封面规则（`ui/Common.kt` `chapterCoverFor`）。

**长图阅读百分比与已读**
- 阅读进度统一按图片**实际显示高度**累计（不含话末卡片；v3.1.0 起正文相邻图片之间已无额外缝隙）：`百分比 = 已滚动正文距离 / max(0, 正文总高度 − 阅读视窗高度)`，限制在 0%–100%；正文不足一屏时内容成功显示后直接记为读完。
- 阅读页顶栏显示「第 N / M 张 · XX%」，底部进度条与拖动滑块使用同一比例（拖动滑块按比例反算目标图片 / 长图分区 / 区内偏移）；离开时保存 `chapterPercent`，「继续阅读」卡片、我的书架、我的页阅读记录与详情进度显示百分比，旧记录没有百分比时回退「第 N / M 张」。
- 「上一话 / 下一话」与话末按钮按作者顺序查找最近的非空章节，自动跳过空章节；从阅读返回到详情再返回阅读均保持原来的章节排序、搜索与滚动位置。

**备份恢复（schema 3）与更新检查**
- 「备份整个书架」更名为「**备份全部漫画**」：包含全部有效作品（含未加入个人书架的）、书架封面与详情大图、章节封面与封面规则、原图、书架关系、阅读进度（含 `chapterPercent`）与阅读状态；不包含回收站、未保存草稿与孤立文件。导出前检查全部引用文件，写入后重新打开 ZIP 核对条目数与清单，写入失败会清理未完成的输出文件。
- 恢复前先只读校验并展示「备份版本 / 内容数量 / 预计写入 + 16 MB 安全余量 / 可用空间 / 内容完全相同（默认跳过）/ 同名但内容不同（可选跳过同名或另存副本，不自动覆盖）/ 新增作品」；缺文件、清单声明了自选封面但包内缺失、版本高于 3 时阻止恢复并指出具体作品 / 章节 / 文件，书库不改动。
- 备份格式升级为 schema 3，**继续兼容 1.0 / 2.0 旧备份**：旧格式把书架封面写在 `covers/` 下，恢复时自动回退读取；旧备份的章节封面按默认「倒数第二张」规则恢复，没有百分比的进度回退显示「第 N / M 张」；自选封面恢复时写入新文件名并更新引用。
- 更新检查（v2.1.0 历史行为，v3.1.0 已升级为 Pages 主渠道 + API 备用渠道，见上）：区分断网 / 超时 / 限流 / 服务异常 / 解析失败 / 其它，分别记录「最近尝试」与「最近成功」时间并缓存最新版本；发现新版本时「我的」顶部显示提示，支持「忽略此版本」；检查可在后台继续或取消，同一时刻只执行一次；失败时仍保留官方发布页入口。

**保存保护、页面状态与其它**
- 图片管理页保存保护：区分「正在导入 / 正在保存 / 保存失败」；提交期间禁用重复保存、返回放弃、拖动、替换、删除与预览跳转，并拦截系统返回键；保存前固定本次标题、顺序、图片与删除清单，在单个事务中写入，失败保留原稿与草稿并显示可重试 / 放弃的失败横幅，成功后才清理失去引用的旧文件。
- 页面状态保持：全部漫画保留搜索词、搜索开关与滚动位置（从详情返回后回到原位）；详情页保留章节正倒序、章节搜索、简介展开与目录滚动位置；我的书架保留排序与滚动位置；三栏切换各自保留列表位置。测试：`ui/UiStates.kt`。
- 存储统计改为后台统计并缓存上次结果，进入数据管理先显示旧结果再刷新；导入、恢复、清理后自动失效重算。
- 数据库升级为 Room 3（`MIGRATION_2_3`）：`chapters` 增加 `chapterCoverMode`（默认 0）与 `chapterCoverFileName`，`progress` 增加 `chapterPercent`（可空）；旧数据全部保留，禁止清库重建。

**真机验收修复（v2.1.0 测试期间发现并已修复）**
- ZIP / CBZ 导入时 `简介.txt` 未写入简介 → 已修复并实测预览显示简介。
- ZIP / CBZ 封面 / 详情图候选只显示占位图标 → 解出候选缩略图显示真实预览。
- 新建预览中改选「追加到《X》末尾」后没有重算查重 → 立即切换为追加模式并重新计算重复 / 同名冲突。
- 追加来源全部重复时提示「导入未完成」并留下空任务 → 改为直接成功结束「新增 0 话 · 跳过重复 N 话」，不创建任务、无残留。
- 同名冲突章节改名后行内红字提示不消失 → 按当前章节名实时判断，改名后显示「已改名：不再与现有「X」冲突」。
- 兼容旧版（schema 1/2）备份恢复：旧包的封面 / 详情图位于 `covers/` 目录，恢复校验原先只查 `files/` 导致合法旧备份被拦 → 增加回退查找（`BackupManifest.findEntry`）并补单测，真机用 v2.0.1 导出的备份实测「另存副本」恢复成功。

---

## v2.0.1 更新内容（历史）

- **章节列表缩略图改为取该话「倒数第二张」图片**：详情页章节目录与编辑页「预览详情页（草稿）」里的章节缩略图，由原来固定显示该话第一张图，改为自动取该话**倒数第二张有效图片**并裁切（Crop）成一个竖版小片段显示。
  - 规则：按该话图片顺序（阅读顺序）数，≥2 张取倒数第二张；只有 1 张取这唯一一张；空章节仍显示占位图标与「暂无内容」。
  - 实现：`ChapterDao.observeActiveWithInfo` 的一条 SQL 按 `sortOrder DESC, id DESC LIMIT 1 OFFSET 1` 取倒数第二张（取不到时退回倒序第 1 张）投影为 `thumbPageFile`；`Common.kt` 的 `chapterThumbFile` 优先用导入时生成的 480px 缩略图，缺失时退回原图；`ChapterWithInfo.firstPageFile` 相应更名为 `thumbPageFile`。
  - 不影响漫画书架封面、详情大图与「第一话首图」回退（这些仍按原规则）；无需数据库迁移，覆盖安装后已有章节即按新规则显示。

---

## v2.0.0 更新内容（按 `ProjectPlan/projectplan2.0.txt` 落地）

**界面与导航**
- 底部三栏导航：**全部漫画 / 我的书架 / 我的**；从详情、阅读、设置返回时仍停留在原来的栏。
- 全新「全部漫画」：三列封面网格、书名/简介搜索、作者模式下的「＋ 新建」与长按封面拖动排序。
- 全新「我的书架」：顶部「继续阅读」卡片、三种排序（最近阅读 / 书名 / 作者设定顺序）、「管理」模式移出书架（只取消关联，作品与记录保留）。
- 全新「我的」：读者/作者模式卡片、阅读设置、数据管理、关于与更新、阅读记录列表。

**详情页重构**
- 顶部约 40% 屏高的大图：同一张图「裁切模糊背景 + 完整前景」两层显示并底部渐隐，点击全屏查看；回退顺序 **详情大图 → 书架封面 → 第一话首图 → 占位**。
- 双等宽按钮：「加入书架 / ✓ 已加入书架」（再次点击需确认移出）与「立即阅读 / 继续阅读」（无可读章节置灰）。
- 简介 5 行折叠/展开（保留换行）、最新章节行、带缩略图的章节目录：正倒序、章节名搜索、阅读状态徽标（未读 / 阅读中 / 已读）、定位上次阅读；空章节提示「该话暂无内容」不跳转。
- 作者模式：拖柄 ☰ 拖动章节排序、行尾 ⋮（编辑章节与图片 / 重命名 / 删除）、「＋ 添加话」、顶栏 ⋮（编辑漫画 / 导出这本书 ZIP / 删除漫画进回收站）。

**双封面与作者编辑页**
- 漫画新增「详情大图」字段，与「书架封面」互不影响：编辑页分别预览/更换/移除；不设置详情大图时自动回退到书架封面等。
- 「编辑漫画」页（新建/编辑共用）：封面草稿状态（保留 / 移除 / 已选新图）、名称必填校验、简介、**预览详情页（草稿）**、未保存返回二次确认、保存后详情页自动刷新而书架封面不变。

**读者模式 / 作者模式**
- 默认读者模式：只有搜索、书架、阅读与个人设置，所有编辑入口隐藏。
- 切到作者模式后出现新建、拖动排序、编辑、回收站等入口；切回读者模式时自动退出仅作者可用的页面。
- 权限三层守卫：界面隐藏、导航拦截（`push` 只放行 `authorOnly` 页面）、业务层 `LibraryRepository.requireAuthor()`（含备份导出/恢复）。

**阅读页升级**
- **精确阅读位置恢复**：进度记录到「第几张 + 页内比例」，重进章节回到上次停住的位置（长图分区也能定位）。
- **阅读状态**：打开章节标「阅读中」，读到最后一页或滚到底且最后一页可见时自动标「已读」。
- **长图分区解码**：高度超过宽度 2.5 倍的长图按约 1.5 倍宽高的分段用 `BitmapRegionDecoder` 只解码可见区域，分段之间无缝衔接。
- 按屏幕尺寸加载普通页（不再整张原图解码）；保留 1.0 的双击放大/双指缩放/进度条/目录 Sheet/话末卡片。
- 页与页之间紧密衔接（v2.0.0–v3.0.0 曾保留 4dp 缝隙以露出阅读背景色；v3.1.0 已移除该间距，正文相邻图片 0px 无缝，阅读背景色在图片未覆盖的区域显示，见 v3.1.0 更新内容）。

**我的 · 阅读设置 · 数据管理 · 关于与更新**
- 阅读设置：阅读背景（纯黑 / 深灰 / 暖白）、进入阅读页默认全屏、外观主题（跟随系统 / 浅色 / 深色），即时生效并持久化。
- 数据管理（作者模式，读者模式下显示 🔒 锁定说明）：备份整个书架、从备份恢复、存储统计（原图 / 缩略图 / 封面详情大图 / 合计 / 设备可用空间）、清理孤立文件、回收站（恢复 / 彻底删除 / 清空）。
- 关于与更新：动态读取版本号、自动检查更新开关（默认关，开启后最多每 24 小时检查一次）、立即检查更新（已是最新 / 发现新版本→打开 GitHub 发布页 / 失败原因提示）、隐私说明、开源致谢。
- 更新检查（v2.0.0 历史实现，v3.1.0 已改为双渠道）：当时只读访问 `api.github.com/repos/qyl123665408/mancang/releases/latest`；8 秒超时；404 视为「还没有正式版本」；403/429 一律提示限流；应用内不下载、不安装 APK。

**数据与备份**
- 数据库升级到 version 2，自动迁移 1→2：现有漫画全部加入书架，原有阅读进度映射为「阅读中」；新增 `shelf_members`、`chapter_read_state` 两张表，`comics` 加 `detailCoverFileName`，`progress` 加 `pageOffsetRatio`。
- 备份格式 schema = 2：新增书架/已读状态/详情大图/页内比例等字段；导出前检查每个引用的文件是否存在（缺文件直接失败，不再误报成功）；恢复前先校验 ZIP 内全部清单与引用文件再写入；**兼容导入 v1（schema 1）备份**。

**修复的 v1 遗留缺陷（计划书 P0）**
- 图片管理：替换后的已有图片再被删除时，原图不再被误删，回收站可正常恢复；放弃/退出后仍在跑的异步导入不再改写草稿。
- 恢复备份前先校验，失败不落库；正式发布包禁止回退到调试签名（缺签名直接构建失败）。
- 详情页不再有固定 600ms 等待；单本详情独立查询、章节列表一条 SQL 带出封面与阅读状态；空章节不再错误跳转。
- 设置/关于页版本号动态读取 `BuildConfig.VERSION_NAME`，不再写死。
- 真机测试中额外发现并修复：手动检查更新在主线程发起网络请求会失败（已改到 IO 线程并区分 HTTP 403/429 限流提示）；长图分支下章节「已读」判定、页间背景色不可见、底部栏返回被重置、读者点击数据管理无反应等。

完整变更、代码位置与验证记录见 [`代码说明与功能文档.md`](代码说明与功能文档.md)。

---

## 功能总览（按页面）

| 页面 | 能做什么 |
|---|---|
| 全部漫画 | 浏览所有漫画；搜索书名/简介（进入详情再返回保留搜索词与滚动位置）；作者可点右下角「＋ 新建 / 导入」（新建漫画 / 从文件夹导入 / 从 ZIP / CBZ 导入）、长按封面拖动调整原始顺序；有未完成导入任务时顶部显示「继续 / 丢弃」横幅 |
| 我的书架 | 继续阅读卡片（显示本话百分比进度）；按最近阅读/书名/作者设定顺序排序；管理模式移出书架 |
| 漫画详情 | 详情大图（点击全屏）、加入/移出书架、立即阅读/继续阅读、简介折叠、最新章节、「▶ 全集 · 连续阅读与自动播放」入口、章节目录（搜索/正倒序/状态/定位上次阅读/批量缩略图/拖拽排序/重命名/删除/添加话/章节行 ⋮「设置章节封面…」「在此话前插入…」「在此话后插入…」；章节缩略图按封面规则显示，**v3.4 默认自动·人物优先：从倒数第二张起向前逐张离线检测人物，命中裁剪 3:4 片段，找不到人物回退倒数第二张无裁剪**；**v3.54 章节列表固定 48dp 行高、宽度按原图比例自适应并完整显示，自选 / 外部 V4 缩略图默认原图比例不裁不放大**）、「＋ 添加话」（新建空白话 / 从图片新建一话 / 从单话 ZIP / CBZ 新建一话，后两者可选末尾或中间插入）、顶栏 ⋮ 批量追加章节（从文件夹，或一次多选 ZIP / CBZ；**v3.6 起按每个只解析出一话的压缩包文件名自动填入话号位置，可逐话修改或改回末尾；重复话号直接提示，不再自动顺延已有章节号**，未识别位置的追加末尾）/ **一键导入 ZIP（按话号定位：多选单话 ZIP/CBZ，按包名话号找空位插入，冲突不覆盖不顺延）** / **v3.52 批量设置章节缩略图（多选图片或缩略图 ZIP，自动匹配话号，可逐张更换/移除，匹配全部成功才保存）** / 导出单本 ZIP / 删除漫画 |
| 导入一话（v3.0 / v3.52） | 系统分享（单图 / 多图 / 单话 ZIP / CBZ）、打开方式、专用接口 `IMPORT_CHAPTER_V1`、应用内详情插入共用确认页：缩略图排序/倒序/恢复/拖动/排除/大图、坏图确认跳过、新建漫画或给已有漫画新增一话（搜索、同名抉择、书架勾选；**v3.52 新建时可随请求携带书架封面 + 详情图，确认页显示预览，仅新书写入，已有作品补设走 V4**）、末尾/中间插入、章节序号选填纯数字与范围提示、自动默认号/样式继承、手动改号、内容查重、原子提交、成功结果与「查看新增章节 / 返回来源」 |
| 外部批量追加（v3.2 / v3.3） | 其他 Android 软件通过专用接口 `APPEND_CHAPTERS_V2` 发送 1～200 个 ZIP/CBZ，`BOOK_TITLE` 匹配已有作品（不唯一或不同名时进入仅含已有作品的选择页），预览确认后批量追加；v3.3 起可用可选 `int[]` `CHAPTER_NUMBERS` 为每个包指定插入到第几话（0=末尾，多话合集包从起始号依次分配，已有章节自动顺延），未指定仍追加末尾；返回 `STATUS` / `CHAPTER_COUNT` / `IMAGE_COUNT` / `SKIPPED_CHAPTERS` / `MESSAGE` 汇总回执；读者模式门禁、与 V1 共用互斥锁、应用锁开启时先解锁、允许部分重复自动跳过或全部重复返回 `duplicate` |
| 外部一键定位（v3.5） | 其他 Android 软件通过专用接口 `ONE_CLICK_IMPORT_V3` 发送 1～200 个 ZIP/CBZ 与必填 `BOOK_TITLE`（仅匹配已有作品，不新建），复用一键定位预览：按包名话号找空位插入，冲突项只能移除、不覆盖不顺延，全部重复显示「完成（全部重复 N 项）」并回 `duplicate`；完成后点「返回来源」/「查看作品」回传与 V2 相同字段的回执；读者模式门禁、应用锁锁屏先解锁、与 V1/V2 共用互斥锁 |
| 外部设置封面 / 详情图 / 章节缩略图（v3.52 / v3.54） | 其他 Android 软件通过 `SET_BOOK_ART_V4` 向已入库作品补设：ClipData 顺序 `[可选书架封面][可选详情图][章节缩略图]`，`HAS_COVER` / `HAS_DETAIL` 指定前两项是否存在；`BOOK_TITLE` 自动匹配或 `SELECT_BOOK=true` 选已有作品；`CHAPTER_NUMBERS` 显式指定话号，不传按文件名自动匹配；**v3.54 新增 `CROP_MODE`：`ORIGINAL`（默认，缺省即原图比例不裁不放大，最长边超 1600 等比缩小）或 `COVER`（3:4 居中裁剪 480×640），非法值返回 `invalid_input`；封面 / 详情图始终原比例保存（上限 1200 / 2000）**；预览页逐张显示匹配结果与保存模式，未匹配 / 冲突 / 坏图阻止保存；确认后整体保存，未传入项保持原样，不删书、不重导；回执 `updated` / `cancelled` / `busy` / `invalid_input`（保存失败停留在预览页提示，不结束页面） |
| 批量章节缩略图（作者，v3.52 / v3.54） | 作品详情页 ⋮「批量设置章节缩略图（图片 / ZIP）…」或目录「批量缩略图」：多选图片或选择一个缩略图 ZIP / CBZ，自动按 `第01话.jpg` / `01.png` / `Chapter 1.webp` / 章节名（ZIP 还支持目录名）匹配章节；预览逐张「更换 / 移除」、显示未匹配与重复；**v3.54 新增「原图比例（默认）/ 3:4 裁剪」模式切换，预览框按原图比例显示**；全部匹配成功才可保存，只替换章节缩略图，不改正文 |
| 批量导入（作者） | 从文件夹、ZIP、CBZ 批量建书或追加章节：自动识别章节与封面/详情图/简介、预览确认、查重与同名处理、逐话暂存与断点续传、进度与失败提示 |
| 章节封面（作者） | 自动 · 人物优先（默认，倒数第二张起逐张离线检测人物并裁 3:4 480×640）/ 自动使用第一张有效图片 / 自动 · 倒数第二张（旧规则，不检测人物）/ 从本话选图裁剪 / 从手机选图裁剪；**v3.54 起自选保存默认按原图比例（不裁不放大，最长边超 1600 等比缩小），手动裁剪页仍为可缩放平移的 3:4 COVER 裁剪（复用修复后的居中裁剪矩阵）**；3:4 / 原比例预览 + 目录行小样、缩放拖动重置、恢复默认；显示当前模式说明 |
| 阅读页 | 竖屏连续滚动、话内相邻图片 0 px 无缝（含普通图与超长图分区）、双击放大、双指缩放、进度条（「第 N / M 张 · XX%」）、目录跳转、上一话/下一话（自动跳过空章节）、精确恢复、长图分区、加载失败原位重试、自动标已读；**v3.53 起底部新增单话自动播放（▶ / ⏸、状态文案与「速度：N dp/s」按钮，复用全集 1～1000 dp/s 速度偏好与 `ReaderAutoScroll` 规则；拖动 / 缩放 / 切后台 / 拖动进度条 / 失败页暂停，到本话末尾自动停止）** |
| 全集连续阅读（v3.4 / v3.5 / v3.53） | 详情页独立入口进入 `FullReaderScreen`：全部有效非空章节按目录顺序首尾 0 px 相接；底部紧凑播放条播放/暂停、当前章节与「第 x/y 张 · 全 N 张」、速度按钮「速度：N dp/s」（v3.5 点击弹出「播放速度」框：数字输入 1～1000、1～1000 滑杆、预设 50 / 100 / 160 / 300 / 500 / 1000，非法输入提示「请输入 1～1000 的整数」，确认即时生效并持久化；v3.53 单话阅读共用同一弹窗与偏好）；拖动 / 切后台 / 锁屏 / 宽度变化立即暂停并保存；到末尾提示「已到全集末尾」并禁用播放；顶部「继续上次」跳回上次章节位置；**v3.53 顶部「选话」打开底部面板选择从哪一话开始播放（点选后跳到该话开头并立即自动播放）**；**v3.53 右侧边缘按下 / 推动出现竖轨 + 橙色滑块 + 当前位置标签，可跨全篇按比例大跨度快速下拉，按下滑块立即暂停并保存位置**；按所属章节回写进度与已读，跳读章节不补记；可见失败页暂停等待重试 |
| 编辑漫画（作者） | 设置书架封面与详情大图、名称、简介；保存前可预览详情页草稿（章节封面规则与详情页一致） |
| 图片管理（作者） | 批量导入图片、**从 ZIP / CBZ 导入本章**（一话一个包，多文件夹合集会被拒绝并提示去批量追加）、追加/插入/替换/删除/排序（拖动、按文件名自然排序、反转）、设为书架封面、把某张图设为章节封面（保存时裁剪为 3:4）、整话预览；保存期间防重复提交与防返回放弃；保存前不落库，取消自动清理新导入文件 |
| 我的 | 切换读者/作者模式、发现新版本提示与忽略（缓存结果标明「上次发现」）、进入阅读设置/数据管理/应用锁/关于与更新（副标题同步检查状态与时间）、查看阅读记录（显示百分比或第 N / M 张）并继续阅读 |
| 应用锁（v3.3 / v3.52） | 「我的 → 应用锁」开启 / 修改 / 关闭 4～8 位数字密码；开启后从最近任务划掉或进程被回收后重进必须先解锁，只按 Home 再回来不锁；锁定时主界面、外部单话 V1、外部批量 V2、外部一键定位 V3、外部设置封面 / 详情图 / 章节缩略图 V4 均先显示锁屏，外部请求返回来源按取消回执；密码只保存 PBKDF2 加盐哈希、不随备份导出、忘记无法找回 |
| 阅读设置 | 阅读背景色、默认全屏、外观主题 |
| 数据管理 | 备份全部漫画 / 从备份恢复（预览校验、跳过或另存副本）、存储统计（后台统计并缓存）、清理孤立文件、回收站入口、未完成导入任务（读者模式锁定） |
| 关于与更新 | 版本信息、自动/手动双渠道检查更新（GitHub Pages 版本清单主渠道 + Releases API 备用、严格校验、304 缓存、取消、30 秒防抖、分渠道限流等待与退避、精确中文提示、可展开「查看原因」、旧缓存标注、忽略/取消忽略）、始终可用的官方发布页链接、隐私说明、开源致谢 |
| 回收站 | 已删除漫画/章节/图片保留 30 天：恢复、彻底删除、清空；启动时自动清理过期项；恢复章节时若会造成同书章节序号重复则阻止并提示先修改已有章节序号 |

---

## 数据与隐私

- 数据全部在本机应用私有目录：`databases/mancang.db` + `files/library`（原图）、`files/thumbs`（缩略图；v3.4 人物优先自动章节缩略图在 `files/thumbs/chapter_auto/`，文件名带章节 ID + 页序签名 + 算法版本，无人物时写 `.none` 负缓存标记，均为本地派生缓存、不入备份、可自动重建）、`files/covers`（书架封面 `cover_*`、详情大图 `detail_*`、自选章节封面 `chapter_*`）、`files/import_jobs`（未完成导入任务的清单与暂存文件，不入备份，清理孤立文件时跳过）、`files/incoming`（v3.0 外部导入暂存会话与 `session.json`，不入备份，取消 / 结束即清理，启动时核验恢复）。
- v3.4 人物检测模型 `efficientdet_lite0_int8.tflite` 随 APK 内置在 `assets/models/`，推理完全离线在本机 CPU 完成，不联网、不上传图片、不新增权限、不依赖 Google Play 服务；只检测图里有没有人物及人物框位置，不保存人脸特征或任何识别结果（仅本地保存裁剪后的章节缩略图缓存）。
- 外部文件只通过本次授权读取 `content://` 临时复制到私有暂存，不请求相册全库权限、不长期持有外部授权、不上传任何文件或书库信息。V2 批量追加、V3 一键定位导入同样只读取外部软件本次随请求授权的内容 Uri，使用 `files/import_jobs` 暂存与提交，结束 / 取消后清理，不新增权限或联网行为；`CHAPTER_NUMBERS` 只作为插入位置规则在本地使用；V3 只按包名话号空位规则计算落点，不接收外部指定的书库 ID、章节标题或位置。V4 设置封面 / 详情图 / 章节缩略图与 V1 新书封面 / 详情图同样只读取本次随请求授权的内容 Uri：V4 把图片复制到应用私有缓存 `cacheDir/book_art_sessions/<token>/` 并在保存 / 取消 / 进程恢复后清理，V1 新书封面 / 详情图随会话暂存在 `files/incoming` 并在提交成功或放弃后清理，均不新增权限、不联网。
- 应用锁数据保存在独立 SharedPreferences `app_lock`（`salt`、`hash`、`lock_pending`）：仅存 PBKDF2WithHmacSHA256 迭代 120,000 次的 16 字节随机盐与 256 位哈希（Base64），不保存明文密码，不写入备份、不上传、不参与更新检查；仅在冷启动 / 划掉后台后锁定，只按 Home 再回来不锁。锁屏时外部导入不会创建 ViewModel 或读取待导入文件。
- 不申请存储权限（图片通过系统文档选择器导入），不参与系统云备份；除「检查更新」外没有任何联网行为，也不会上传任何漫画或阅读数据。
- 「检查更新」只访问两个固定 HTTPS 地址：主渠道 `https://qyl123665408.github.io/mancang/version.json`，主渠道不可用或内容异常时访问备用 `https://api.github.com/repos/qyl123665408/mancang/releases/latest`；请求不携带漫画、图片、作者信息、阅读记录或设备唯一标识，不附带令牌，不自动重试。下载由系统浏览器打开官方发布页完成。
- AndroidManifest 只声明 `INTERNET` 一个权限，用于访问上述 GitHub Pages 静态清单与 GitHub Releases 公开接口；不申请安装权限、不静默更新。

## 备份文件（ZIP）格式

```
manifest.json         schema=3：导出时间、漫画（含 inShelf/双封面）、章节（含 readState/coverMode/coverFileName）、图片、进度（含 chapterIndex/pageIndex/pageOffsetRatio/chapterPercent）
files/<文件名>        被引用的原图、书架封面、详情大图与自选章节封面（chapter_ 前缀）
```

- 旧版本（schema 1 / 2）备份把书架封面与详情大图放在 `covers/<文件名>` 下，当前版本恢复时先找 `files/`，找不到再回退 `covers/`，可直接恢复。
- 导出：`BackupManager.export(comicIds: List<Long>?, out)`；`comicIds = null` 表示全部漫画，传入 ID 列表表示单本导出。任一引用文件缺失即失败并列出缺失文件名；写入后重新打开 ZIP 核对条目数。
- 恢复：`BackupManager.inspect(input)` 只读校验并生成预览（版本、数量、重复 / 同名冲突 / 新增、预计空间），确认后 `BackupManager.restore(input, options)` 在单个事务中写入；内容完全相同的作品默认跳过，同名不同内容可选跳过或另存副本，不自动覆盖；缺文件 / 缺自选封面 / 版本高于 3 时阻止恢复且不改书库；v3.0 起若备份内同一本书出现重复章节序号（按数字值比较，含中文数字与补零）也会在恢复前阻止并列出冲突。
- v1 / v2 旧备份兼容：缺少的 `inShelf` 按加入书架处理、`coverMode` 按自动倒数第二张、`chapterPercent` 为空（界面显示「第 N / M 张」）。

## 从旧版本升级

直接覆盖安装 `mancang-v3.54.apk`（同签名，v1.0.0 / v2.0.0 / v2.0.1 / v2.1.0 / v2.1.1 / v3.0.0 / v3.1.0 / v3.2.0 / v3.3.0 / v3.4.0 / v3.5.0 / v3.6.0 / v3.51 / v3.52 / v3.53 均可直接覆盖）：从 v1 / v2.0.x 首次启动自动执行 Room 迁移（1→2→3 或 2→3），从 v2.1.x / v3.0.0 / v3.1.0 / v3.2.0 / v3.3.0 / v3.4.0 升级不涉及数据库结构变化；原有漫画、章节、图片、双封面、书架封面、阅读状态、导入任务与进度全部保留；旧章节的封面规则**在 v3.4 起默认模式 0 解释为「自动·人物优先」**，已有章节缩略图会按新规则在查看时自动生成并在首次打开时略慢；若希望某话继续使用旧版「倒数第二张无裁剪」，可在该话 ⋮「设置章节封面…」选「自动 · 倒数第二张（旧规则，不检测人物）」；旧进度下次打开阅读后补齐百分比。v3.0 新增的系统分享接收入口（`ExternalImportActivity`）与打开方式随安装生效；v3.2.0 新增的批量追加接收组件（`ExternalBatchAppendActivity`）与 `APPEND_CHAPTERS_V2` action 随安装生效，V1 保持兼容；v3.3.0 起 V2 新增可选 `CHAPTER_NUMBERS`、批量追加预览支持逐话指定位置，应用锁默认关闭，需在「我的 → 应用锁」自行开启（升级不会改变已有书库或自动加锁）；旧书库若已有重复章节号会原样保留并在相关界面标注冲突，不强制改写，但新的插入 / 改号 / 空白话 / 重命名 / 恢复 / 批量指定位置操作不会产生新的重复编号。v3.4.0 新增 ZIP 一键定位追加（首页 FAB 第 4 项与详情 ⋮ 均在作者模式显示）、人物优先章节缩略图与全集连续阅读；人物缩略图缓存为本地派生数据，升级不清空，备份仍为 schema 3（`coverMode` 新增显式值 3 = 旧规则倒数第二张，旧备份无 3 仍兼容；备份不含人物缓存文件）。v3.1.0 读取旧版更新偏好与旧缓存时自动兼容（旧缓存按备用 API 来源读取并重新校验，不参与新主渠道 304；旧限流状态没有则从零开始）；旧版（v3.0.0 及更早）不会主动读取 `version.json`，首次升级请从 GitHub Releases v3.5.0 附件下载覆盖安装，此后按双渠道流程检查。v3.5.0 新增外部 V3 一键定位导入组件（`ExternalOneClickImportActivity` 与 `ONE_CLICK_IMPORT_V3` action，随安装生效，V1/V2 协议不变）；全集自动播放速度改用新偏好键 `reader_auto_speed_dps`（1～1000 dp/s，默认 100），升级后首次读取旧键 `reader_auto_speed` 自动迁移（旧档位 0/1/2 → 50/100/160，未知值按 100）；数据库仍为 Room 3、备份仍为 schema 3，不含任何新表或新列。v3.52 新增外部 V4 设置封面 / 详情图 / 章节缩略图组件（`ExternalBookArtActivity` 与 `SET_BOOK_ART_V4` action，随安装生效，V1 新增可选 `COVER_INDEX` / `DETAIL_INDEX`，V2 / V3 协议不变）；应用内批量章节缩略图入口与 V4 均不改变数据库结构（仍为 Room 3）、备份格式（仍为 schema 3）与权限；新书封面 / 详情图仅在 V1 新建作品时写入，已有作品使用 V4 补设。v3.53 仅新增阅读页交互：单话自动播放与全集共用 `reader_auto_speed_dps` 速度偏好，全集新增起始话选择与右侧快速滑块；不改变数据库结构（仍为 Room 3）、备份格式（仍为 schema 3）、权限与 V1～V4 外部协议。新增的批量导入、章节封面设置、章节 ZIP 导入、插入一话、批量追加指定位置、ZIP 一键定位与批量章节缩略图等入口仅在作者模式下显示。v3.54 不改变数据库结构（仍为 Room 3）、备份格式（仍为 schema 3）与权限：自选章节缩略图 / 批量缩略图 / 外部 V4 缩略图默认改为按原图比例保存和显示（V4 需要 3:4 裁剪请传 `CROP_MODE=COVER`）；书架封面 / 详情图（含 V1 新书随带与 V4 补设）改为按原图比例保存（最长边上限 1200 / 2000）；人物自动缩略图缓存版本升为 `person_v3`，旧缓存自动失效并在查看时重建。

---

## 技术栈

Kotlin 2.0.21 · Jetpack Compose（BOM 2024.06.00，Material 3）· Navigation 用轻量自研返回栈 · Room 2.6.1（KSP）· Coil 2.7.0 · Reorderable 2.3.3 · kotlinx-serialization-json 1.7.3 · Coroutines 1.8.1 · Lifecycle 2.7.0 · **MediaPipe Tasks Vision 0.10.14（Object Detector，离线人物检测；内置 EfficientDet-Lite0 int8 模型）** · AGP 8.2.2 · Gradle 8.3 · JDK 17 · compileSdk/targetSdk 34 · minSdk 26。

## 工程结构

```
app/src/main/java/com/mancang/shelf/
├─ MainActivity.kt            单 Activity，setContent { ManCangRoot() }；支持外部导入完成后打开目标作品；v3.3 顶层按应用锁状态先显示锁屏
├─ ExternalImportActivity.kt  v3.0 外部单话导入入口（系统分享 / 打开方式 / V1 / 内部插入共用页面）；v3.3 锁定时先显示锁屏，返回来源回传带 REQUEST_ID 的 cancelled
├─ ExternalBatchAppendActivity.kt v3.2 外部批量追加章节 V2 入口（APPEND_CHAPTERS_V2；解析 → 应用锁 / 互斥 / 作者门禁 → 选择已有作品 → 批量预览 → 回执）；v3.3 透传 CHAPTER_NUMBERS 并在锁定时显示锁屏（取消回传 cancelled）；v3.51 支持 SELECT_BOOK 统一规则与预览页「更换目标作品」，按阶段清理旧结果
├─ ExternalOneClickImportActivity.kt v3.5 外部 ZIP 一键定位导入接口 V3 入口（ONE_CLICK_IMPORT_V3 / 显式组件；解析 → 应用锁 / 互斥 / 作者门禁 → 仅已有作品选择 → 一键定位预览 → 回执，锁屏返回回传 cancelled）；v3.51 支持 SELECT_BOOK 与预览页「更换目标作品」
├─ ExternalBookArtActivity.kt v3.52 外部「设置封面 / 详情图 / 章节缩略图」接口 V4 入口（SET_BOOK_ART_V4 / 显式组件；解析 → 应用锁 / 互斥 / 作者门禁 → 扫描图片与书库 → 目标作品选择（SELECT_BOOK / BOOK_TITLE）→ 预览匹配 → 原子保存 → 回执）
├─ AppContainer.kt            手动依赖容器（db / imageStore / prefs / repo / backup / updateManager / importer / appLock）；v3.3 在 MancangApp 注册 ActivityLifecycleCallbacks，非正常销毁 Activity（划掉后台 / 任务清除）时通知 AppLockManager.onTaskRemoved()
├─ data/
│  ├─ Entities.kt             Room 实体 + 查询投影（ComicCard、ShelfCard、ContinueInfo、HistoryItem、ChapterWithInfo…）+ ChapterCoverMode
│  ├─ Daos.kt                 ComicDao / ChapterDao / PageDao / ProgressDao / ReadStateDao（章节封面 SQL、导入同名查询、自选封面引用查询）
│  ├─ AppDatabase.kt          数据库 version 3 + MIGRATION_1_2 + MIGRATION_2_3
│  ├─ ImageStore.kt           图片导入、缩略图、封面/详情大图/章节封面保存、SHA-256、存储统计、孤立文件清理（排除 import_jobs）；**v3.54 新增 `CropMode { ORIGINAL, COVER }`，`CropSpec` 默认 `ORIGINAL`（不裁不放大、最长边超限等比缩小，章节缩略图上限 1600 / 封面 1200 / 详情图 2000），`COVER` 保留 480×640 3:4 裁剪并通过 `CropGeometry` 修复缩放平移矩阵**
│  ├─ LibraryRepository.kt    全部业务规则（作者守卫、书架、阅读状态、双封面、章节封面、图片保存事务、回收站、进度与百分比）；v3.0 新增 `insertChapterTransactional` 插入 + 手动改号原子事务；v3.52 新增 `saveChapterCoversBatch`（应用内批量缩略图）与 `saveComicArtwork`（V4 封面 / 详情图 / 章节缩略图整体原子保存，新书封面/详情图随 `ChapterInsertRequest` 写入）
│  ├─ ComicImporter.kt        v2.1 批量导入：文件夹/ZIP/CBZ 扫描、预览候选、追加查重、任务 staging 与提交；v2.1.1 新增单话 `extractChapterZip` 与多选 ZIP 合并 `scanZipMultiple`、多压缩包任务 `archives`/`archiveIndex`；v3.2 的 `scanZipMultiple(uris, chapterTitleOverrides)` 支持单话包标题覆盖，`ImportJob.preSkippedDuplicates` 将预览阶段已跳过的重复章节数带入提交结果；v3.3 增加 `ImportJobChapter.targetNumber`、`ImportJob/ImportPlanInput.placementSnapshot`，提交时校验目录快照并按 `BatchPlacement.plan` 在事务内顺延已有章节 + 插入新话
│  ├─ ExternalImportContract.kt  v3.0 外部导入协议：动作 / extras / 格式判断 / 参数清洗 / V1 返回码；v3.52 新增 `EXTRA_COVER_INDEX` / `EXTRA_DETAIL_INDEX` 与 `splitV1Items`，支持新书随请求携带书架封面 + 详情图（仅新书写入）
│  ├─ ExternalBatchAppendContract.kt v3.2 外部批量追加协议：`APPEND_CHAPTERS_V2` 动作与组件常量、`ClipData` / `BOOK_TITLE` / `CHAPTER_TITLES` / `CHAPTER_NUMBERS` / `SELECT_BOOK` / `REQUEST_ID` 解析与校验、回执 extras 构造与消息清洗
│  ├─ ExternalTargetSelection.kt v3.51 新增：V2 / V3 共用的 `SELECT_BOOK × BOOK_TITLE` 六组合目标选择纯规则、外部目标引用与换目标确认模型
│  ├─ ExternalOneClickImportContract.kt v3.5 外部一键定位导入协议 V3：`ONE_CLICK_IMPORT_V3` 动作、`ExternalOneClickImportActivity` 组件、`ClipData`（1～200 个 content Uri）、`BOOK_TITLE` / `SELECT_BOOK`、可选 `REQUEST_ID`、拒绝 `Intent.data` / `Intent.type` / 嵌套 Intent / `file://`、复用 V2 回执构造；单测 `ExternalOneClickImportContractTest` 5 个
│  ├─ ExternalBookArtContract.kt v3.52 外部设置封面 / 详情图 / 章节缩略图协议 V4：`SET_BOOK_ART_V4`、`ExternalBookArtActivity`、`ClipData` 顺序、`HAS_COVER` / `HAS_DETAIL` / `SELECT_BOOK` / `BOOK_TITLE` / `CHAPTER_NUMBERS`、`normalizeChapterNumbers`、结果与回执 extras；**v3.54 新增 `EXTRA_CROP_MODE`（`ORIGINAL` 默认 / `COVER`）与 `normalizeCropMode`，封面 / 详情图始终原比例保存**
│  ├─ ExternalBookArtScanner.kt v3.52 V4 输入扫描：复制到 `cacheDir/book_art_sessions/<token>` 临时目录并逐张解码校验（JPG / PNG / 静态 WebP），单文件 64MB、总 512MB，失败整笔拒绝
│  ├─ ChapterCoverBatch.kt    v3.52 应用内批量缩略图模型与扫描器：`ChapterCoverBatchSource`（Uri / File）、`ChapterCoverBatchItem`、`BatchChapterCoverScanner`（多选图片或 ZIP 安全解压 / 过滤隐藏文件与 `__MACOSX` / 上限 300 张、30MB 单文件、300MB 总量 / 解码校验）
│  ├─ AppLockManager.kt       v3.3 应用锁状态与持久化：`app_lock` SharedPreferences（salt/hash/lock_pending）、`enabled/locked` StateFlow、enable/changePassword/disable/unlock/onTaskRemoved；密码只存加盐哈希
│  ├─ ChapterAutoThumbService.kt v3.4 人物优先章节缩略图服务：从倒数第二张起逐张检测，命中即按 3:4 裁剪输出 480×640 JPEG 到 `files/thumbs/chapter_auto/`，无人物写 `.none` 负缓存；并发 1 + 同键单飞 + 可取消；检测器不可用不写标记；负责失效缓存清理；**v3.54 `renderCrop` 改为与检测同坐标系的 `BitmapFactory` 采样解码 + `Canvas.drawBitmap` 源矩形铺满白底，修复只占右下角 / 白边问题**
│  ├─ PersonDetector.kt      v3.4 离线人物检测薄封装：MediaPipe ObjectDetector + 内置 `assets/models/efficientdet_lite0_int8.tflite`；检测前最长边约 640 px 缩放；把像素框归一化到 0..1；所有加载 / 推理 / 坏图异常返回 null 或空列表，不崩溃
│  ├─ ExternalImporter.kt     v3.0 外部单话接收与预检：私有暂存、坏图与格式检查、单话 ZIP/CBZ 布局、会话清单与启动恢复；v3.52 新增随新书携带的封面 / 详情图预检 `PreparedArtwork`、`finalArtFiles` 恢复核验与 `prepareZip` 封面/详情图参数
│  ├─ ChapterContentDigest.kt v3.0 章节内容摘要（按最终页序的 SHA-256 组合）用于内容与顺序查重
│  ├─ BackupManager.kt        备份导出/只读校验 inspect/恢复（schema 3，兼容 schema 1/2 与旧 covers/ 目录）；v3.0 恢复前检查同书重复章节号
│  ├─ UpdateModels.kt         v3.1 纯 JVM 更新模型与基础规则：固定端点与超时/大小/防抖常量、严格 X.Y.Z 版本解析比较、缓存/渠道状态/验证标记模型、UpdateState 各状态、HTTP 传输接口与错误异常、重试时间格式化
│  ├─ UpdateEngine.kt         v3.1 纯 JVM 双渠道引擎：UpdateProtocol（version.json / GitHub latest 解析、缓存重校验与 URL 重建）、UpdateRetryPolicy（Retry-After / Reset / Date 校时 / 本地退避）、UpdateErrorClassifier（限流与失败分类矩阵）、UpdateEngine.runCheck（主渠道优先、备用切换、冲突/落后/304/等待期/总预算、缓存与成功时间原子写入、恢复旧缓存）
│  ├─ UpdateCheckCoordinator.kt v3.1 纯 JVM 调度器：并发单任务、30 秒手动防抖、自动 24 小时判断、取消断连与 generation 防旧响应覆盖、忽略/取消忽略、日志摘要
│  ├─ UpdateManager.kt        Android 薄封装：HttpUpdateTransport（固定 HTTPS、禁重定向、连接/读取超时、响应上限、严格 UTF-8、可断连取消）与 UpdateManager（委托协调器，保留 maybeAutoCheck/checkNow/cancelCheck/ignoreVersion/unignoreVersion/state/currentVersion）
│  └─ UserPreferences.kt      实现 UpdateStorage：主题/模式/阅读背景/全屏/自动更新/忽略版本，最近尝试与成功时间、有效结果与成功时间同次提交、主备分渠道状态与 ETag/Last-Modified 验证标记、旧缓存兼容读取；v3.5 新增 `reader_auto_speed_dps`（1～1000，默认 100），旧 `reader_auto_speed` 仅作首次迁移读取
├─ util/
│  ├─ ReaderLayout.kt         阅读页布局与进度纯函数：长图分区、初始位置、百分比 readerProgressPoint、滑块反算 readerTargetForPercent、读到末尾判定
│  ├─ ImportRules.kt          v2.1 导入纯规则：文件分类、章节编号与排序、ZIP 路径安全、嵌套压缩包判断；v2.1.1 新增 `topLevelImageFolders`
│  ├─ ChapterNumbering.kt     v3.0 章节编号与插入规则：标题解析（阿拉伯/中文/补零/单位/副标题）、样式继承与渲染、插入范围与默认号、同书唯一、手动改号、单话 ZIP 外壳目录与多话判断
│  ├─ BatchPlacement.kt       v3.3 批量追加指定位置纯规则：外部 V2 的插入与顺延；v3.6 新增严格插入模式，已有章节号不再增加、重复位置报错、不改已有章节标题
│  ├─ BatchArchiveAutoPlacement.kt v3.6 新增：按 ZIP 文件名识别话号并给出建议插入位置（第N话 / Chapter N / 纯数字推断；多话合集与无法识别不猜位置）
│  ├─ BatchChapterCoverMatch.kt v3.52 新增：批量章节缩略图纯 JVM 匹配器（`第01话.jpg` / `01.png` / `Chapter 1.webp` / 章节名 / ZIP 目录回退；同话重号标 DUPLICATE；手动指定覆盖与排除）；单测 `BatchChapterCoverMatchTest` 11 个
│  ├─ ExternalBookArtMatcher.kt v3.52 新增：V4 缩略图匹配器，包装 `BatchChapterCoverMatch`，支持显式 `CHAPTER_NUMBERS` 映射、章节不存在 / 重号 / 重复指出原因；单测 `ExternalBookArtContractTest` 8 个
│  ├─ AppLockHasher.kt        v3.3 应用锁密码纯 JVM 哈希：4～8 位 ASCII 数字校验、PBKDF2WithHmacSHA256 120000 次、16 字节随机盐、256 位输出、Base64 编码、常量时间校验
│  ├─ ChapterArchiveName.kt   v3.4 ZIP 一键定位纯规则：从压缩包文件名识别话号与样式（明确话号 / 纯数字推断 / 无法识别）/ 多话合集拒判 / 生成最终话名与尾部空格折叠
│  ├─ VacantChapterPlacement.kt v3.4 ZIP 一键定位落点规则：在目标书现有章节号中找空位、位置冲突判定、目标书无编号时按未定位追加末尾、最终目录顺序预测
│  ├─ PersonThumbRules.kt     v3.4 人物缩略图纯规则：`ALGO_VERSION = person_v3`（v3.54 升版使旧缓存失效）、框过滤（置信度 / 面积 / 边长）、相邻框合并、主人物选择、3:4 裁剪窗、像素框归一化 `normalizeBox`、候选页顺序（倒数第二张向前、最后一张不参与）、缓存签名与失效清理
│  ├─ FullReaderLayout.kt     v3.4 全集布局纯规则：全部有效非空章节首尾 0 px 拼接项、章节起始下标、当前点定位 `fullReaderPoint`、目标定位 `fullReaderTargetForChapter`、话末判定 `fullChapterReachedEnd`；v3.53 新增 `fullReaderTargetForChapterIndex`、`fullReaderTotalAndScrollablePx`、`fullReaderPercent`、`fullReaderScrubTarget`（右侧快速滑块按全篇显示高度比例反算目标）
│  ├─ ReaderAutoScroll.kt     v3.4/3.5 自动滚动纯规则（单话与全集共用）：v3.5 起 1～1000 dp/s 可调（`MIN_SPEED_DP_PER_SEC=1`、`MAX_SPEED_DP_PER_SEC=1000`、默认 100、预设 50 / 100 / 160 / 300 / 500 / 1000）、`coerceSpeed`、旧档位 `legacySpeedDpPerSec`（0/1/2→50/100/160）、`speedLabel`、按真实帧间隔与单帧上限计算位移并保留不足 1 px 余量；单测 `ReaderAutoScrollTest` 5 个
│  ├─ ImageRatioRules.kt      v3.54 新增：`OriginalImageSizing.fitWithin`（超限才等比缩小、不放大）、`ChapterThumbLayout.widthDpFor`（固定 48dp 行高按原比例算宽度，24～140dp，未知回退 36dp）、`CropGeometry.centerCropTransform`（3:4 居中裁剪 + zoom 1..5 + pan 的 scale/translate 纯规则）
│  ├─ NaturalOrder.kt / ChapterNaming.kt / ProgressResolver.kt / Format.kt   v1 已有工具
└─ ui/
   ├─ AppRoot.kt              Screen 返回栈（含 ChapterCover / Import / v3.0 InternalImport / v3.3 AppLock / v3.52 BatchChapterCover）、authorOnly 拦截、模式切换弹栈、导入状态机根部持有、启动恢复未完成任务与外部暂存恢复
   ├─ AppLockScreen.kt        v3.3 锁屏页：4～8 位数字自动聚焦、在 Dispatchers.Default 校验、错误提示与连续输错次数、忘记密码无法找回提示、返回回调由入口 Activity 决定退后台或回传取消
   ├─ AppLockSettingsScreen.kt v3.3 应用锁设置：开启（两次输入）、修改密码（当前 + 新 + 确认）、验证当前密码并关闭；状态提示
   ├─ ExternalImportScreen.kt v3.0 导入一话确认页 / 模式门禁 / 进度 / 结果页（排序、排除、选书、插入位置、章节序号、手动改号对话框、大图预览）；v3.52 新建作品时显示随请求携带的书架封面（3:4）与详情图（5:4）预览，选已有作品时提示补设请用 V4
   ├─ ExternalImportViewModel.kt v3.0 外部 / 应用内单话导入状态机：会话互斥、预览、确认校验、单事务提交、失败清理与中断恢复；v3.2 修复 confirm 中 progress post 晚到覆盖 Success 终态的竞态；v3.52 保存 `preparedCoverPath/preparedDetailPath`，新书确认时写入正式封面/详情图并随 `createdFiles` / manifest 清理保护
   ├─ ExternalBookArtScreen.kt v3.52 V4 预览页：作者门禁、选已有作品（搜索）、目标卡片与「更换目标」、封面/详情图预览、逐张章节缩略图匹配结果、未匹配/冲突禁用保存、保存失败提示；v3.54 显示保存模式「ORIGINAL 原图比例」/「COVER 3:4 居中裁剪为 480×640」并按原比例显示预览
   ├─ ExternalBookArtViewModel.kt v3.52 V4 状态机：外部互斥锁、作者模式门禁、扫描与校验、BOOK_TITLE 唯一匹配自动选中 / 否则选书、`ExternalBookArtMatcher` 计算预览、`saveComicArtwork` 原子保存与结果/取消/失败回执、会话临时目录清理；v3.54 透传 `CROP_MODE` 到保存（默认 ORIGINAL）
   ├─ BatchChapterCoverScreen.kt v3.52 应用内批量章节缩略图页：多选图片 / 选择缩略图 ZIP、自动匹配预览、逐项更换章节 / 移除 / 清空、冲突与未匹配提示、底部汇总与保存完成对话框；v3.54 新增「原图比例 / 3:4 裁剪」模式切换，预览框按原图比例显示
   ├─ ExternalBatchAppendScreen.kt v3.2 外部批量追加页面：读者模式门禁、选书页（仅已有作品）、Loading、复用外部模式 `ImportPreviewScreen`；v3.51 支持总选书、预览页更换目标与确认弹窗
   ├─ ExternalBatchAppendViewModel.kt v3.2 外部批量追加协调状态机：共用外部互斥锁、`BOOK_TITLE` 精确匹配 / 手选、作者模式门禁、取消与结果消费；v3.51 统一 `SELECT_BOOK` 解析、`beginRetarget` / `backFromTarget` / `confirmRetarget` 换目标重扫，唯一同名直接 Starting 防卡死
   ├─ ExternalOneClickImportViewModel.kt v3.5 外部一键定位协调状态机：无效请求立即失败、共用外部互斥锁（忙时 `busy`）、读者模式门禁、书库为空 `failed`、`BOOK_TITLE` 唯一完全同名自动选中 / 否则进入已有作品选择页、无新建入口、取消与结果消费；v3.51 支持 `SELECT_BOOK` 与预览页换目标重扫
   ├─ ExternalOneClickImportScreen.kt v3.5 外部一键定位页面：复用一键定位预览（`externalMode=true`）、选目标页（提示无同名 / 同名多个，仅列已有作品）、Loading、完成页「返回来源」；v3.51 支持总选书与预览页更换目标
   ├─ UiStates.kt             v2.1 页面状态保持（搜索词 / 排序 / 展开 / 滚动位置）
   ├─ AllComicsScreen.kt      全部漫画（搜索 / 拖动排序 / 「＋ 新建 / 导入」/ 未完成导入横幅）
   ├─ MyShelfScreen.kt        我的书架（继续阅读 / 排序 / 管理移出）
   ├─ DetailScreen.kt         详情页（大图、双按钮、目录、章节封面入口、批量追加菜单可多选 ZIP、单本导出；v3.0 添加话可从图片 / 单话 ZIP 插入、章节菜单在此话前后插入；v3.52 顶栏 ⋮ 与目录操作行新增「批量设置章节缩略图（图片 / ZIP）…」入口）
   ├─ ReaderScreen.kt         阅读页（精确恢复 / 长图分区 / 百分比进度 / 空章节跳过 / 背景色；v3.1 移除页间 4dp Spacer，话内图片 0px 无缝，超长图末段 bottomFraction 与下段 topFraction 同源；v3.4 `ReaderItemView` 增 `reportStateAlways` 供全集页上报每项加载状态，单话默认行为不变；**v3.53 单话阅读新增自动播放**：底部播放/暂停按钮、状态文案与速度按钮，逐项加载状态用于失败页暂停，`atEnd` 到本话末尾停止并保存进度）
   ├─ ReaderPlaybackUi.kt     v3.53 新增：单话与全集共用的「播放速度」弹窗 `SpeedDialog`（1～1000 数字输入、1～1000 滑杆、50 / 100 / 160 / 300 / 500 / 1000 预设与非法输入校验）
   ├─ FullReaderScreen.kt     v3.4 全集连续阅读与自动播放：LazyColumn 首尾相接、底部播放条、继续上次、播放逐帧滚动、拖动 / 切后台 / 宽度变化 / 失败页暂停、进度与已读回写、末尾提示与禁用播放；v3.5 速度按钮弹出 `SpeedDialog`（「播放速度」数字输入 1～1000、Slider、快捷预设、非法输入提示、即时生效并持久化）；v3.53 改用 `ReaderPlaybackUi.kt` 共享弹窗，新增顶栏「选话」底部面板与右侧边缘快速滑块（按下即暂停并保存，拖动按全篇高度比例大跨度定位）
   ├─ OneClickImportScreen.kt v3.4 ZIP 一键定位界面：结果页 / 预览页（每包识别话号与最终话名、定位预览与最终目录顺序、位置冲突 / 多话包 / 重复项提示、移除 / 重新选择压缩包 / 改用批量追加、导入按钮）、完成页；v3.5 增 `externalMode`（隐藏重新选择 / 改用批量追加，冲突只留移除，全部重复「完成（全部重复 N 项）」，外部完成页「返回来源」）
   ├─ OneClickImportViewModel.kt v3.4 ZIP 一键定位状态机：选包扫描、目标作品选择与加载、去重与冲突计算、重新选择 / 移除、改用批量追加跳转、提交与结果；过滤内容重复项，无任务可写时兜底完成；v3.5 增 `completeAllDuplicates()`
   ├─ ProfileScreen.kt        我的（新模式卡片、实时更新提示与失败旧缓存「上次发现」提示、关于与更新副标题同步、应用锁入口与已开启/未开启副标题、阅读记录）
   ├─ MainScreen.kt / MainActivity.kt 底部三栏导航；v3.3 主界面在顶层按应用锁状态先显示 AppLockScreen，锁屏返回 moveTaskToBack(true)
   ├─ ReadingSettingsScreen.kt / DataManageScreen.kt
   ├─ AboutUpdateScreen.kt    v3.1 重写：动态版本、自动检查开关、检查/取消按钮、Idle/Checking/UpToDate/Available/Failed 状态、旧缓存标注、失败原因「查看原因」详情、忽略/取消忽略、官方发布页与受限 openUrl、双渠道隐私说明
   ├─ ImportViewModel.kt + ImportPreviewScreen.kt   v2.1 导入预览、查重、进度与结果页；v3.2 增加 `title` / `externalMode` 外部批量模式、`scanAppendZipsWithTitles`、`discardActiveJob(onDone)`；v3.3 追加模式 `setChapterTarget` 逐话设置第几话、`placementPlan` 与冲突校验；v3.6 应用内批量追加自动识别包名话号填位置并做严格重复校验，位置冲突阻止导入；v3.51 `ImportPreviewScreen` 增加可选 `onChangeTarget` 供外部预览页更换目标作品
   ├─ ChapterCoverScreen.kt   v2.1 章节封面设置页（3:4 裁剪预览 + 目录行小样）；v3.54 单章手动裁剪复用修复后的 `CropGeometry` 矩阵，自选保存默认原比例、手动裁剪走 COVER
   ├─ ComicEditorScreen.kt    编辑/新建漫画 + 详情页草稿预览
   ├─ PageEditScreen.kt + EditorViewModel.kt   图片管理与整话预览（保存保护、设为章节封面、从 ZIP 导入本章）
   ├─ TrashScreen.kt          回收站（恢复 / 彻底删除 / 清空；v3.0 恢复章节编号冲突提示）
   ├─ Common.kt / Widgets.kt  公共弹窗、封面回退、chapterCoverFor（章节封面规则）、progressLabel（百分比文案）、ContinueCard 等；**v3.54 `rememberImageBounds` 改为返回 `State<Pair<Int, Int>?>`，`OriginalRatioImage` 据此按原图比例自适应宽度并 `ContentScale.Fit` 完整显示**
   └─ theme/Theme.kt          Material 3 浅色/深色主题
app/src/test/java/com/mancang/shelf/   **240 个 JVM 单元测试（27 个测试源文件 / 28 个测试类，含嵌套测试类；v3.54 全量通过）**：BackupManifestTest 5、ExternalImportContractTest 4、ExternalBatchAppendContractTest 12、ExternalOneClickImportContractTest 5、ExternalTargetSelectionRuleTest 6、ExternalBookArtContractTest 9、OriginalRatioRulesTest 4、BatchChapterCoverMatchTest 11、UpdateEngineTest 36、UpdateProtocolTest 10、UpdateCheckCoordinatorTest 5、UpdateErrorClassifierTest 9、VersionCompareTest 8、ChapterNamingTest 6、ChapterNumberingTest 10、ImportRulesTest 8、NaturalOrderTest 6、ProgressResolverTest 6、ReaderLayoutTest 9、ReaderProgressTest 6、BatchPlacementTest 16、BatchArchiveAutoPlacementTest 4、AppLockHasherTest 4、ChapterArchiveNameTest 8、VacantChapterPlacementTest 10、PersonThumbRulesTest 9、FullReaderLayoutTest 9、ReaderAutoScrollTest 5；主源码共 84 个 Kotlin 文件
.github/scripts/generate_version.py     v3.1 Pages 版本清单生成/校验脚本（仅标准库：fetch-latest / build / verify-latest，校验 APK 清单与签名指纹、SHA256、附件命名）；v3.51 兼容两段标签 vX.Y 并规范化输出 versionName=X.Y.0 / tag=vX.Y.0
.github/workflows/publish-version.yml   v3.1 Pages 发布工作流（release published / workflow_dispatch、签名校验、串行部署、部署前 verify-latest 防旧任务覆盖）
site/index.html             GitHub Pages 静态介绍页（无外部资源；v3.54 徽章与功能条目）
release/                     APK（v1.0.0 ~ v3.54）与 SHA256SUMS.txt（16 行）
ProjectPlan/                 计划书（projectplan2.0.txt、projectplan2.1.txt、projectplan3.0.txt、projectplan3.1.txt、projectplan3.2.txt、projectplan3.52.txt）
docs/icon.png                应用图标原图
docs/THIRD_PARTY_NOTICES.md  第三方开源组件与模型声明（MediaPipe Tasks Vision 0.10.14 Apache-2.0、EfficientDet-Lite0 int8 模型来源与内置路径）
app/src/main/assets/models/efficientdet_lite0_int8.tflite v3.4 内置离线人物检测模型（4,602,795 字节，随 APK 打包）
app/proguard-rules.pro       Release R8 规则（保留 MediaPipe、Flogger 原始类名与 protobuf 生成类字段，关闭 AutoValue 相关缺失类告警）
docs/icon.png                应用图标原图
docs/漫藏V1接口对接说明.md    V1 单章导入接口对接说明（含 Kotlin 示例、FileProvider、常见问题、v3.3 应用锁取消说明、v3.52 新书封面/详情图索引扩展与示例）
docs/漫藏批量追加章节接口V2对接说明.md  V2 批量追加接口对接说明（v3.3 起含 CHAPTER_NUMBERS 逐包指定第几话与顺延；v3.6/v3.51 SELECT_BOOK 统一规则、预览页更换目标作品、协议、回执、回传时机、Kotlin/Java 示例、真机验证）
docs/漫藏一键定位导入接口V3对接说明.md  v3.5 外部 ZIP 一键定位导入接口 V3 对接说明；v3.51 增 SELECT_BOOK 与预览页更换目标作品（协议、字段、空位规则、回执、门禁、Kotlin/Java 示例、V1/V2/V3 选型、真机验证）
docs/漫藏设置封面详情图与章节缩略图接口V4对接说明.md  v3.52 外部「设置封面 / 详情图 / 章节缩略图」接口 V4 对接说明（协议、ClipData 顺序、CHAPTER_NUMBERS、自动匹配规则、回执、错误状态、Kotlin/Java 示例、V1~V4 选型与真机验证；v3.54 增 `CROP_MODE=ORIGINAL/COVER`、默认 ORIGINAL 与兼容性说明）
docs/漫藏多话与多ZIP导入对接说明.md    应用内多话 / 多 ZIP 与 V1 / V2 / V3 / V4 外部接口选型说明（v3.54 同步）
app/src/main/AndroidManifest.xml  仅 INTERNET 权限；MainActivity + v3.0 ExternalImportActivity（SEND / SEND_MULTIPLE / VIEW / IMPORT_CHAPTER_V1）+ v3.2 ExternalBatchAppendActivity（APPEND_CHAPTERS_V2）+ v3.5 ExternalOneClickImportActivity（ONE_CLICK_IMPORT_V3）+ v3.52 ExternalBookArtActivity（SET_BOOK_ART_V4），不注册 */*
```

## 构建

```powershell
$env:JAVA_HOME = "<JDK 17 路径>"
$env:ANDROID_HOME = "<Android SDK 路径>"   # platform 34 + build-tools
# 单元测试（240 个）
.\gradlew.bat :app:testDebugUnitTest
# 签名 Release APK → app/build/outputs/apk/release/app-release.apk
.\gradlew.bat :app:assembleRelease
```

- 签名密钥只保存在本机：根目录 `keystore.properties` 与 `keystore/mancang-release.jks` 均被 `.gitignore` 忽略，**不在仓库中**；自己构建时请用自己的 keystore 生成 `keystore.properties`（字段 `storeFile / storePassword / keyAlias / keyPassword`，`storeFile` 相对工程根目录）。
- `release` 构建若找不到签名配置会直接失败，不会回退到调试签名。

## 测试与验证

**JVM 单元测试（240 个，全部通过；27 个测试源文件 / 28 个测试类）**：`BackupManifestTest`(5)、`ExternalImportContractTest`(4)、`ExternalBatchAppendContractTest`(12)、`ExternalOneClickImportContractTest`(5)、`ExternalTargetSelectionRuleTest`(6)、`ExternalBookArtContractTest`(9)、`OriginalRatioRulesTest`(4)、`BatchChapterCoverMatchTest`(11)、`UpdateEngineTest`(36)、`UpdateProtocolTest`(10)、`UpdateCheckCoordinatorTest`(5)、`UpdateErrorClassifierTest`(9)、`VersionCompareTest`(8)、`ChapterNamingTest`(6)、`ChapterNumberingTest`(10)、`ImportRulesTest`(8)、`NaturalOrderTest`(6)、`ProgressResolverTest`(6)、`ReaderLayoutTest`(9)、`ReaderProgressTest`(6)、`BatchPlacementTest`(16)、`BatchArchiveAutoPlacementTest`(4)、`AppLockHasherTest`(4)、`ChapterArchiveNameTest`(8)、`VacantChapterPlacementTest`(10)、`PersonThumbRulesTest`(9)、`FullReaderLayoutTest`(9)、`ReaderAutoScrollTest`(5)。

**真机实测**（联想 TB321FU 平板 `HA2CMD94`，Android 16 / API 36，1600×2560 竖屏；v3.54 已回到平板实测；v3.53 时平板未连接，改在华为手机 `FNENW20410010747` 实测）：

*v3.54 原图比例优先与 V4 CROP_MODE（2026-12-26，联想 TB321FU `HA2CMD94` / Android 16 / 1600×2560）*
- **覆盖安装**：`release/mancang-v3.54.apk`（30,252,558 字节，SHA-256 `95e9a3b6acaced09892990cfb3c2281a5341e1f52969a4f96305cf32da5ba7de`）经 `adb install -r` 覆盖安装成功，`dumpsys package` 确认 `versionCode=16 / versionName=3.54`，原 45 本全部保留；应用锁开启时清后台 / 冷启动后进入锁屏需输入 4～8 位数字密码。
- **V4 默认 ORIGINAL**：通过测试发送端 `com.mancang.v32tester` 发 V4（不传 `CROP_MODE`），3 张测试图 535×360 红、260×360 绿、520×180 蓝映射《Beautiful Days》第 1/2/3 话；预览页显示「保存模式：ORIGINAL — 按原图比例保存（不裁不放大，最长边超过 1600 时等比缩小）」，保存回执 `status=updated chapterCoverCount=3`；返回章节列表实测宽度约 71 / 35 / 139dp（红 169px / 绿 83px / 337px），与 `ChapterThumbLayout` 计算一致，三张图按原图比例完整显示。
- **V4 COVER 与裁剪矩阵修复**：发 2000×1000 紫色图映射第 4 话并传 `CROP_MODE=COVER`，预览页显示「保存模式：COVER — 3:4 居中裁剪为 480×640」；修复前保存后缩略图只填上半，修复 `CropGeometry.centerCropTransform` 后重发 `requestId=v354_cover_fix` 回执 `status=updated chapterCoverCount=1`，第 4 话缩略图完整铺满 3:4 框。
- **最终包状态**：最终 APK 覆盖安装后应用停在应用锁锁屏（未猜密码、未清数据）；`person_v3` 人物缩略图 `renderCrop` 修复与裁剪矩阵纯规则重构后的最终截屏视觉复查待解锁后确认。V4 非法 `CROP_MODE`、V4 同时带封面/详情图与章节缩略图、V1 新书封面/详情图原比例、应用内批量缩略图两模式切换与预览、单章手动裁剪 zoom/pan 保存一致性由单测覆盖，本轮尚未逐项真机点测。

*v3.53 单话自动播放、全集选话与侧边快速滑块（2026-12-26，华为 STK-AL00 `FNENW20410010747` / Android 10 / API 29，1080×2340；平板未连接）*
- **覆盖安装**：`release/mancang-v3.53.apk`（30,236,178 字节，SHA-256 `5cd3112b2fe555b60448e4b34098ea81a724f713ee694c8741a952a5f372d232`）经 `adb install -r` 覆盖安装成功，`dumpsys package` 确认 `versionCode=15 / versionName=3.53`，原 45 本全部保留。
- **全集「选话」**：打开《罪爱人妻》详情点「▶ 全集 · 连续阅读与自动播放」→ 全集页顶栏显示「继续上次」「选话」，底部「第 1 / 45 张 · 全 1843 张」「速度：100 dp/s」；点「选话」弹出底部面板「选择从哪一话开始播放 / 点选后跳到该话开头并立即开始自动播放」，列出第 1～38 话与各话张数，第 1 话标「当前」；点第 3 话（47 张）后顶栏与底栏均切到「第3话 让婶婶帮我解决♥」，底部变 `⏸`（自动播放中）、进度为 `第 1 / 47 张 · 全 1843 张`，确认跳话并立即自动播放。
- **全集自动播放滚动**：自动播放中相隔约 2 秒截屏内容区像素发生变化，说明实际滚动生效。
- **全集右侧快速滑块**：在屏幕右边缘由 y=500 滑到 y=1700（3 秒）过程中截屏：出现右侧竖轨、橙色圆角滑块与黑底标签「第16话 因下属的前戏爽翻天 · 全篇 42%」，底栏已变 `▶`（按下即暂停并保存）；松手后停在第 31 话「第 47 / 50 张 · 全 1843 张」，再点 ▶ 从该位置继续，确认可大跨度下拉且不与自动播放打架。
- **单话自动播放与速度**：返回详情点「继续阅读」进入第 31 话单话阅读，底部显示 `▶ / 自动播放 / 速度：100 dp/s`；点「速度：100 dp/s」弹出与全集共用的「播放速度」框（说明「可自定义 1～1000 dp/s（最高 1000）」、当前 100、预设 50 / 100 / 160 / 300 / 500 / 1000），点预设 `300` 后确定，底栏变「速度：300 dp/s」；点 ▶ 后底部变 `⏸ / 自动播放中`，从 48/50 张自动滚到 49/50 张 100%，约 8 秒后到达话末卡片并自动停止，显示「已到本话末尾」、按钮恢复 `▶`，原话末卡片「本话阅读结束 / 上一话 / 目录 / 下一话」保持不变；再次打开速度框切回 `100` 并确认，底栏恢复「速度：100 dp/s」。
- **未真机覆盖**：自动播放中手动拖动、双指缩放或拖动进度条暂停、播放中切后台 / 锁屏自动暂停、失败页加载中自动暂停、连续跨多话播放至全集末尾、选最后一话立即自动停止、全集与单话速度弹窗滑杆拖动与非法输入提示；以上由共享 `SpeedDialog` / `ReaderAutoScroll` 与单测覆盖。平板 `HA2CMD94` 未连接，v3.53 未在平板复测。测试后《罪爱人妻》第 31 话进度停在第 49/50 张（100%），速度已恢复 100 dp/s。
- **并发说明**：真机操作期间同一手机上有另一项目（三合一）的批量导入后台任务在运行，一度弹出其 V4 预览页抢占前台后立即停止操作，待该后台进程结束后补测了单话速度弹窗、切 300 dp/s、自动播至本话末尾并恢复 100 dp/s。

*v3.5.0 可调播放速度与外部一键定位导入接口 V3（2026-12-23，联想平板 HA2CMD94 / Android 16）*
- **覆盖安装**：最终 APK `release/mancang-v3.5.0.apk`（30,154,194 字节，SHA-256 `de9c399a6cc3dbb0d164b1f58123e6e14dc964031895a2a0f9b8b7d1b106b1f5`）覆盖安装成功，`dumpsys package` 确认 `versionCode=11 / versionName=3.5.0`，原 4 本书保留。
- **可调播放速度**：打开测试书 `V35目标` 全集阅读器，首次显示旧偏好迁移值「速度：160 dp/s」；点速度弹出「播放速度」，说明「可自定义 1～1000 dp/s（最高 1000），数值越大滚动越快。」，输入框 `160`，预设 `50 / 100 / 160✓ / 300 / 500 / 1000`；输入 `1001` 提示「请输入 1～1000 的整数」且确定不关闭；改 `250` 确定后底栏「速度：250 dp/s」；点预设 `1000` 确定后「速度：1000 dp/s」，点 ▶ 自动滚动 1.2 s 画面明显下移、暂停仍为 `1000`；强停重启重进全集仍显示 `1000 dp/s`；最后恢复 `100 dp/s`。
- **V3 成功 / 空位插入**：用测试发送端 `com.mancang.v32tester` 经 V1 新建 `V35目标`（第一话 开端，2 图）；V3 发送 `第02话 新章.zip` + `第04话 空位.zip`（`BOOK_TITLE=V35目标`、`requestId=v3ok001`）→ 预览定位第 2 / 4 话空位 → 完成「新增 2 话 · 2 张图片」→ 点「返回来源」→ 发送端收到 `imported resultCode=-1 chapterCount=2 imageCount=2 skipped=0`；详情目录为 第一话 开端 / 第二话 新章 / 第三话 新增 / 第四话 空位，顺序与张数正确。
- **V3 冲突 / 移除**：发送 `第01话 冲突.zip` + `第03话 新增.zip` → 预览「已选 2 个压缩包 · 本次将导入 1 话」，冲突行提示「第1话位置已存在…请重命名压缩包或改用『批量追加章节』」且只有「移除」；移除后 `第03话 新增.zip` 空位插入第 3 话位置（最终目录第 2 位）；导入 1 话 1 图并返回 → `imported chapterCount=1 imageCount=1 skipped=0 requestId=v3conflict02`。
- **V3 全部重复**：发送与第一话同内容的 `第01话 重名重复.zip` → 预览「与现有『第一话 开端』内容完全相同，将自动跳过」，底部「完成（全部重复 1 项）」→ 完成页「新增 0 话 · 0 张图片 · 跳过重复 1 话」→ `duplicate resultCode=1 chapterCount=0 imageCount=0 skipped=1 requestId=v3dup003 message=所选章节均与现有章节内容完全相同，已全部跳过`。
- **V3 取消 / 选目标 / 非法输入 / 启动方式**：预览返回 → `cancelled resultCode=0 requestId=v3cancel04`；`BOOK_TITLE=不存在的目标作品` 进入仅列已有作品的选目标页（无同名提示、搜索框预填、不新建），清空搜索点选 `V35目标` 进入预览，返回 `cancelled requestId=v3pick05`；缺 `BOOK_TITLE` → `invalid_input requestId=v3badbook`；设置 `Intent.data` → `invalid_input`；仅 Action + `setPackage("com.mancang.shelf")` 启动正常进入预览，返回 `cancelled requestId=v3ao01`。
- **V3 并发 / 读者门禁 / 应用锁门禁**：首个 V3 预览持锁时独立任务发送第二个 V3 → `busy resultCode=1 requestId=v3busy06 message=已有另一份外部导入正在处理，请稍后重试`；读者模式发 V3 先显示「需要作者模式」门禁，点取消 → `cancelled requestId=v3cancel04`，重发点「切换到作者模式并继续」进入预览且重启仍为作者模式；开启应用锁 PIN 2468 并强停后发 V3 先停在「漫藏已锁定」锁屏页（未进入预览、未读包），按系统返回后发送端收到 `cancelled resultCode=0 requestId=v3cancel04`，输入 2468 解锁后关闭应用锁恢复未开启。
- **清理与恢复**：`V35目标` 移入回收站并彻底删除（未动回收站历史项）；卸载 `com.mancang.v32tester`；删除 `/data/local/tmp/v35` 等临时样本、脚本与截图；首页恢复原有 4 本（Star Under Sky / StarSea / StarSea_ZIP / 家政姐姐），保持作者模式、应用锁关闭、速度 `100 dp/s`。
- **未真机覆盖**：V3 的 0 包 / 201 包、嵌套 Intent、`file://` / `http(s)` / 本应用私有 authority、非 ZIP 坏包、`permission_denied` / `insufficient_space` / `failed`、`REQUEST_ID` 非法忽略、完成页「查看作品」回执延迟；V2 / V1 在 v3.5.0 上的完整提交回归（协议与提交代码未改，共用互斥锁与预览路径已由 V3 覆盖）；速度滑杆拖动输入与 `1000 dp/s` 下跨超长图分区滚动。锁屏页系统返回在真机上首次按键被输入框焦点 / 转场消费，再按一次才回传 `cancelled`。

*v3.4.0 ZIP 一键定位、人物优先章节缩略图与全集连续阅读（2026-12-23，联想平板 HA2CMD94 / Android 16）*
- **覆盖安装**：最终 APK `release/mancang-v3.4.0.apk`（30,141,818 字节，SHA-256 `3736bce6ed941dd4aeb78ae09977efec641447c2d3ac234c80196fab40340880`）覆盖安装成功，versionCode 10 / versionName 3.4.0，原 4 本书保留。
- **ZIP 一键定位**：首页 FAB 第 4 项与详情 ⋮「一键导入 ZIP（按话号定位）」两个入口均实测通过；建测试书 `一键定位测试`、`无编号测试`；7 包预览「已选 7 个压缩包 · 本次将导入 6 话」，008 识别为第 08 话；多话合集 / 第3-5话 / 第3卷 / 番外 不定位追加；移除、重新选择（第06话）、改用批量追加、位置冲突（第05话 抢占）、内容重复（第05话 跳过）、同批同号（第06话 同名甲 / 乙）、无编号目标书 + 第05话 无编号新章、第09话 三段空位插入第 7 位、追加第12话、第13话 离线空位插入第 13 位均符合预期。
- **人物章节缩略图**：真机先暴露并修复了三个 Release 专有问题（R8 裁剪 Flogger / protobuf 导致检测器创建失败；MediaPipe 返回像素框未归一化导致 `usable=0`），修复后第 01 / 02 / 05 / 06 / 09 / 12 / 13 话目录缩略图显示人物裁剪；第 02 话 3 页中倒数第二张为风景，向前命中第 1 页人物；第 09 话同规则；无人物章节回退旧规则风景。封面设置页显示「自动 · 人物优先（已从倒数第二张起找到人物并裁剪 3:4）」，切「自动 · 倒数第二张（旧规则，不检测人物）」保存后显示「（旧规则，不检测人物；第 2 张）」，切回恢复；飞行模式下导入新章 `第13话 离线` 仍成功生成人物缩略图，离线推理通过。
- **全集连续阅读**：详情页入口「▶ 全集 · 连续阅读与自动播放」位于最新章节与章节目录之间；打开显示「全集 ·《一键定位测试》/ 第01话 开端 / 第 1 / 3 张 · 全 22 张 / ▶ / 速度：标准 · 100 dp/s」，首次打开无「继续上次」；点 ▶ 变 ⏸ 并以 100 dp/s 滚动，出现「继续上次」；切「快 · 160 dp/s」生效且重进沿用；拖动立即暂停，跨第 01 话末页到第 02 话首页时标题切为「第02话 雨夜」且无分隔控件 / 空白；退出再进默认回第 01 话第 1 张，点顶部「继续上次」跳回第 02 话第 1 张；播放中按 Home 再回来自动暂停为 ▶；滚到第 12 话第 3 张显示「已到全集末尾」，点 ▶ 不启动；详情各话状态与进度正确回写（第 01~13 话已读，出现「继续阅读」）；已把速度恢复标准。
- **回归与清理**：单话阅读第 02 话正常（第 1 / 3 张 · 0%）；「我的」应用锁未开启；测试书 `一键定位测试`、`无编号测试` 已移入回收站并彻底删除，回收站仅剩历史项；首页恢复原有 4 本（Star Under Sky / StarSea / StarSea_ZIP / 家政姐姐）；删除 `/sdcard/Download/v34` 及临时截图，关闭飞行模式。
- **未真机覆盖**：人物设置页「自动使用第一张有效图片」保存、从本话 / 手机选图裁剪、自选封面缺失回退提示、清理孤立文件对人物缓存的计数；全集失败页暂停 / 空章节跳过 / 超长图跨分区滚动 / 旋转或分屏宽度变化暂停 / 跳读章节不补记；旧批量追加完整提交、V1 / V2 外部接口在 v3.4.0 上的回归、备份恢复含封面规则模式 3 的往返。

*v3.3.0 批量追加指定位置与应用锁（2026-12-23，联想 TB321FU / Android 16 / 1600×2560）*
- **覆盖安装与版本**：候选 APK（`adb install -r`）覆盖安装成功，`versionCode=9 / versionName=3.3.0`，原 4 本书（Star Under Sky / StarSea / StarSea_ZIP / 家政姐姐）与作者模式保留；最终 APK `release/mancang-v3.3.0.apk` 2,426,014 字节，SHA-256 `05ab19e2ca9471d860b6786e1564a18f8e584631ba1b4ca5a71eaa4fbca168db`，`release/SHA256SUMS.txt` 9 行。
- **外部 V2 `CHAPTER_NUMBERS`**：用 `com.mancang.v32tester`（新增 `int[] CHAPTER_NUMBERS` extra 支持）建立 `V32V1Fix2` 4 话基准（第一话 开篇 / 第二话 基础乙 / 第三话 基础丙 / 第四话 基础丁）；发送 2 包 `[2,0]`（`12_new.zip` 标题 `第2话 插入测试`、`11_new.zip` 无标题）→ 预览显示「已为 1 话设置第2话插入位置…」与顺延预览，完成后目录为 第一话 开篇 / 第2话 插入测试 / 第三话 基础乙 / 第四话 基础丙 / 第五话 基础丁 / 11_new。发送多话合集 `10_multi.zip` + `[3]` → 预览自动分配 第03话 合集甲 / 第04话 合集乙，原第3～5话顺延为第5～7话，完成后目录正确。非法 `[2,2]`（重复起始号）、`[-1]`（负数）、`[2]`（2 包但只给 1 个号）均立即 `invalid_input` 且不打开确认页、不写库；不传 `CHAPTER_NUMBERS` 的 `v2_raw_uris` 请求预览显示「插入位置：末尾追加」，完成后回执 `imported chapterCount=1 imageCount=1 skipped=0 requestId=v33reg01`，新话「第12话 回归追加」位于 12 话目录最后。
- **应用内批量追加指定位置**：系统选择器多选 `06_e.zip` / `07_f.zip` / `08_g.zip`（3 包）→ 预览页逐话「设置第几话」：06_e 输入 2（话名自动变「第二话 06_e」、行显示「插入位置：第2话」、↑↓ 禁用）、07_f 输入 4（「第四话 07_f」）、08_g 留空（末尾）；结果预览显示 第一话 开篇 / 第二话 06_e / 第3话 插入测试 / 第四话 07_f / 第05话 合集甲 / 第06话 合集乙 / 第七~九话…；提交后完成页显示「已按指定位置插入章节到《V32V1Fix2》（已有 6 话序号已顺延）」，详情目录共 12 话与预览一致（后续为 第七话 基础乙、第八话 基础丙、第九话 基础丁、11_new、08_g、第12话 回归追加），原有未编号章节保持相对顺序。
- **应用锁**：从「我的 → 应用锁」开启（连续两次输入 2468）→ 页面显示「应用锁已开启」；按 Home 键后从后台返回仍显示原页面、不锁定；`am force-stop` 冷启动显示「漫藏已锁定」；输入错误密码 1111 → 「密码错误，请重试（已连续输错 1 次）」；锁屏按返回键退到桌面，再次打开仍为锁屏；输入 2468 解锁进入全部漫画；**打开最近任务、上划漫藏卡片移除后重进 → 显示锁屏，输入 2468 解锁成功**（核心「清后台重进要密码」实测通过）；修改密码为 1357 后，强停重开输入 2468 报错、输入 1357 解锁成功；应用锁设置页输入当前密码 1357 关闭 → 提示「应用锁已关闭，打开应用不再需要密码」，强停冷启动直接进入书库不锁；最终状态「我的」显示「未开启」。
- **锁定状态外部接口门禁**：应用锁开启并锁定后，发送 V2 合法请求 → 先显示「漫藏已锁定」锁屏页（`ExternalBatchAppendActivity`，未进入预览/未读包），按返回键（先收输入法、再返回）→ 发送端收到 `status=cancelled resultCode=0 ... requestId=v2single02`；发送 V1 请求 → 先显示锁屏页（`ExternalImportActivity`），返回后发送端收到 `status=cancelled resultCode=0` 且 `REQUEST_ID=v1lock01`，未新建 `LOCKGATE` 书（书库仍 5 本：原 4 本 + 测试书）。
- **本轮发现并修复的缺陷**：V1 接口在应用锁锁定页按返回时首次回执 `requestId=null`（`ExternalImportActivity` 误取解析失败用的 `parse.requestId`，解析成功时 requestId 在 `parse.request?.requestId`）；改为 `val parsedRequestId = parse.request?.requestId ?: parse.requestId` 并重建 Release APK，重新安装后复测同场景回执 `requestId=v1lock01`，锁定页冷启动/解锁/关闭应用锁与书库保留均复测正常。最终 APK 与验证 V2/应用内位置的前一候选包只差这一行；V2/位置核心路径在该候选包验证，修复后 154 个单测全部通过。
- **数据清理与恢复**：卸载 `com.mancang.v32tester`，删除 `/sdcard/Download/v33`、`/data/local/tmp/v33samples`；测试作品 `V32V1Fix2` 移入回收站并从回收站「彻底删除」（未动回收站原有 `ZipImportTest` 与历史章节项）；首页恢复「共 4 本」原有作品，应用锁保持未开启，最终安装版本 `versionCode=9 / versionName=3.3.0`。
- **未单独真机覆盖**：应用内位置对话框的非法输入提示（0 / 超过 999999 / 多话落到同一目标号）、预览后目录变化提交拒绝、全部无编号目标书按目录下标插入、开启后应用进程被系统回收（非划掉）/ 旋转；这些路径由 `BatchPlacementTest` 10 个用例、`AppLockHasherTest` 4 个用例与状态机代码覆盖，详见《代码说明与功能文档》第 15 章。

*v3.2.0 外部批量追加接口 V2 与 V1 回归（2026-12-22，最终 APK `cc08a3cf…` 覆盖安装到平板）*
- **覆盖安装与版本**：`adb install -r release/mancang-v3.2.0.apk` 成功，`versionCode=8 / versionName=3.2.0`，同签名；`release/SHA256SUMS.txt` 8 行；APK 2,403,266 字节，SHA-256 `cc08a3cf161c49e95c77672a8c28bfae47d67ca3ebcbb852766ff3e73a6c138d`；`apksigner` 证书指纹 `603992de…6ff90b` 与旧版一致。
- **V2 成功 / 标题覆盖 / 默认名**：3 包（`02_a.zip`、`03_b.zip`、`04_c.cbz`）+ 标题 `第2话 自定义标题A` / `第3话 应覆盖目录` / `null` → 预览 3 话 5 图；完成新增 3 话 5 图；发送端回执 `status=imported resultCode=-1 chapterCount=3 imageCount=5 skipped=0 requestId=v2ok001`，目标作品目录新话名和顺序正确。单包 `05_d.zip` 覆盖标题 → 1 话 2 图 `imported`；无 `CHAPTER_TITLES` 发 `08_g.zip`、`09_h.cbz` → 默认话名 `08_g` / `09_h`，新增 2 话 3 图 `imported`。
- **V2 多话合集**：`10_multi.zip` 内含两个章节目录（`第06话 合集甲`、`第07话 合集乙`）并传 1 个 `CHAPTER_TITLES` → 预览提示「该压缩包解析出 2 话，已保留包内章节名，未使用 CHAPTER_TITLES 对应标题」，2 话 2 图；完成新增 2 话 2 图；回执 `imported chapterCount=2 imageCount=2 skipped=0 requestId=v2multi01`。
- **V2 重复处理**：重发已导入三包 → 预览逐项标「与现有「…」内容完全相同：导入时跳过（不重复写入）」，完成「新增 0 话 · 0 张图片 / 跳过与现有内容完全相同的章节 3 话」；回执 `status=duplicate resultCode=1 chapterCount=0 imageCount=0 skipped=3 requestId=v2dup003 message=所选章节均与现有章节内容完全相同，已全部跳过`。部分重复（`02_a.zip` 重复 + 新包 `12_new.zip`）：本轮发现完成页未显示跳过数量且 `SKIPPED_CHAPTERS=0`，修复 `preSkippedDuplicates` 后重测：完成页显示「新增 1 话 · 1 张图片 / 跳过与现有内容完全相同的章节 1 话（不重复导入）」，回执 `status=imported resultCode=-1 chapterCount=1 imageCount=1 skipped=1 requestId=v2part02`。
- **V2 取消 / 选择作品 / 非法输入**：预览取消 → `cancelled resultCode=0 chapterCount=0 imageCount=0 skipped=0`；`BOOK_TITLE=不存在的目标作品` → 进入「选择要追加的作品」页，提示无完全同名、搜索框预填、说明只追加已有作品不新建，取消回 `cancelled`；`BOOK_TITLE=V32V1Fi` 仅部分匹配 → 列表显示 `V32V1Fix` / `V32V1Fix2`，点选 `V32V1Fix2` 进入预览后取消 → `cancelled`；缺 `BOOK_TITLE` → 立即 `invalid_input`「批量追加接口 V2 需要提供 BOOK_TITLE 作为目标作品搜索词（只能追加到已有作品）」；2 包 1 标题 → 立即 `invalid_input` 数量不一致；设置 `Intent.data` → 立即 `invalid_input`「批量追加接口 V2 要求只通过 ClipData 传递文件，不要设置 Intent.data 或 Intent.type」；`readme.txt` 非 ZIP → 先显示应用内错误页「无法追加「readme.txt」/ 无法打开压缩包（不是有效的 ZIP / CBZ，或文件已损坏）」，点「返回来源」后回 `invalid_input` 及原因（`requestId=v2badzip`）。
- **V2 启动方式与并发**：仅设置 Action `APPEND_CHAPTERS_V2` + `setPackage("com.mancang.shelf")`（不指定组件）用 `v2_probe` 正常打开预览并取消回 `cancelled`；首个 V2 预览持锁时再启动第二个 tester 实例（`FLAG_ACTIVITY_NEW_TASK|FLAG_ACTIVITY_MULTIPLE_TASK`）发送 `v2_probe` → 第二个请求立即返回 `status=busy resultCode=1 chapterCount=0 imageCount=0 skipped=0 requestId=v2busy06 message=已有另一份外部导入正在处理，请稍后重试`，随后取消首个预览正常回 `cancelled`，证明锁释放正常。
- **V2 读者模式门禁**：在「我的」页切到读者模式（开关 checked=false，重启后仍为读者），发送 `v2_cancel` → 显示「需要作者模式」「收到 1 个压缩包 · 目标搜索词：《V32V1Fix2》」「切换到作者模式并继续 / 取消并返回来源」；点取消 → `cancelled resultCode=0 requestId=v2cancel04` 且不读包不写库；重发点「切换到作者模式并继续」→ 进入《V32V1Fix2》预览（1 话 2 图），预览取消 → `cancelled requestId=v2cancel04`；强停重开应用「我的」页确认为作者模式（开关 checked=true）。
- **V2 查看作品与回执延迟**：完成页点「查看作品」打开目标作品详情，目录顺序正确；漫藏主界面覆盖在发送端上方，返回发送端后才收到 `imported` 回执（已在 V2 文档注明）。
- **V1 竞态修复与回归**：本轮复现 V1「新建漫画并创建一话」提交后界面卡在「正在保存数据…」，但数据库已提交、发送端无回执；阶段日志显示 IO 线程先进入 `Stage.Success`，随后晚到的 `mainHandler.post` 进度把状态覆盖回 `Stage.Committing`。修复 `ExternalImportViewModel.confirm()` 3 处进度 post 守卫并在 Success 前清 `confirming`；修复后新建书 `V32V1Fix2`（`07_f.zip`，话名 `第一话 Ch1Fix2`，req `v1fix02`）显示「已新建漫画并导入一话 / 实际写入 1 张图片」并回 `imported resultCode=-1 imageCount=1 requestId=v1fix02`；最终 APK 上 V1 追加 `V1FinalCheck`（第13话末尾插入，1 张）回执仅含 V1 原字段 `REQUEST_ID/IMAGE_COUNT/STATUS`：`status=imported resultCode=-1 imageCount=1 requestId=v1final1`，无 V2 新增 extras。
- **数据清理与恢复**：删除全部 6 本测试书（`V32BatchTarget`、`V32V1New`、`V32V1Diag`、`V32V1Diag2`、`V32V1Fix`、`V32V1Fix2`）并从回收站彻底删除（未动回收站原有历史项）；首页恢复 4 本原有作品（Star Under Sky / StarSea / StarSea_ZIP / 家政姐姐）；卸载 `com.mancang.v32tester`，删除 `/data/local/tmp` 测试样本与设备 `/sdcard/_dump.xml`、`/sdcard/_diag.png`，执行 `svc power stayon false` 恢复常亮设置；应用保持作者模式。
- **未单独真机覆盖**：200 个压缩包上限、0/201 项、嵌套 Intent、`file://`/`http://`/本应用私有 authority、`CHAPTER_TITLES` 类型错误、`permission_denied` / `insufficient_space`、提交失败与提交后清理、进程回收、旋转、V1 与 V2 同时争锁、Android 8 模拟器 / 其他设备；详见 [`docs/漫藏批量追加章节接口V2对接说明.md`](docs/漫藏批量追加章节接口V2对接说明.md) 第 8 节。

*v3.1.0 双渠道更新与无间隙阅读（2026-12-22，最终 APK `ddfc72e1…` 覆盖安装到平板）*
- **覆盖升级与数据保留**：`adb install -r release/mancang-v3.1.0.apk` 成功，`versionCode=7 / versionName=3.1.0`，同签名；启动后首页 4 本漫画（Star Under Sky / StarSea / StarSea_ZIP / 家政姐姐）、阅读记录与设置保留。
- **关于与更新页面**：显示版本 v3.1.0、自动检查默认关闭说明、动态按钮「重新检查」、Idle 文案「点击「重新检查」查看最新正式版本…」、官方发布页入口、双渠道隐私说明与致谢；旧偏好中的「最近尝试」时间保留。
- **真实失败组合（离线 / 平板网络异常）**：点击检查并清 logcat，日志先 `GET qyl123665408.github.io/mancang/version.json timeout=4000ms conditional=false` 约 4.04 s 超时，随后 `GET api.github.com/.../releases/latest timeout=5959ms conditional=false` 约 5 s 后 SSL 失败；界面显示「暂时无法确认最新版本 / 版本清单请求超时，备用接口安全连接失败。」，未写成功时间或缓存，最近尝试更新，无重复请求。验证主备顺序、4 s / 6 s 时间预算与失败组合文案。
- **话内 0 px 无缝**：StarSea 第2话（2 张 800×1200 测试图）滚动至交界处并隐藏工具栏，原始 1600×2560 截图逐行像素分析：第 1 张等比显示高度 2400 px，第 2 张顶边在 y=1244；交界处从第 1 张底行浅绿背景 (23,184,144) 直接进入第 2 张原图首行（alpha=128，混合为 (12,92,72)），第 2 张内部面板边框在 y=1323–1327（顶边 + 80 px = 原图第 40 行 × 2），无额外背景条；原 4dp 间距会插入约 8 px 背景条，实际不存在。原图自带边距 / 透明首行保留未被改写。
- **真机在线成功路径与发布核对**：GitHub Release v3.1.0（id `492809304`，`published_at=2026-12-22T12:31:59Z`，目标提交 `e0ed80e`）已上传 `mancang-v3.1.0.apk`（2,386,386 字节，asset `921520483`）与 `SHA256SUMS.txt`（602 字节，asset `921521138`），从 APK 直链回下载校验 SHA-256 `ddfc72e1…5223d4` 一致，`/releases/latest` 指向 v3.1.0。GitHub Pages 已启用 workflow 模式，线上 `https://qyl123665408.github.io/mancang/version.json` 已更新为 `versionName=3.1.0 / versionCode=7 / tag=v3.1.0`（HTTP 200、`application/json; charset=utf-8`、3694 字节、`Last-Modified: Tue, 22 Dec 2026 12:47:06 GMT`、字段仅 `schemaVersion/packageName/channel/versionName/versionCode/tag/publishedAt/notes`），站点首页 200。发布工作流实际调试：run `51056165150` 因新版 `apksigner` 输出格式解析失败（已兼容新旧格式与唯一签名者校验）；run `51057253314` 因 Pages artifact 内为 `artifact.tar` 未解包导致 deploy 失败（已先解包到 `dist` 再 verify-latest）；run `51057699444` 首次成功发布 v3.0.0 清单；v3.1.0 Release 触发的 run `51058199963` 首次 deploy job `157647823186` 被 `github-pages` 环境策略拒绝（当时仅允许 `main`，而 release 运行的 ref 是 tag `v3.1.0`），添加 `v*` / `v3.1.0` 标签部署策略并保留 `main` 后重跑成功（job `157648597682`），但因部署的提交 SHA `e0ed80e` 与已部署 v3.0.0 清单的提交相同，线上未刷新；提交工作流注释更新（新 main `ac270ac`）后手动 `workflow_dispatch` run `51059556021` build + deploy 成功，线上清单切换为 v3.1.0；文档最终提交 `49fbf33` 上再次手动触发 run `51061062092` build + deploy 成功，线上复核仍为 3.1.0（`Last-Modified: Tue, 22 Dec 2026 12:47:06 GMT`、ETag `"6b2a714a-e6e"`）。真机在线检查结果见上一条及《代码说明与功能文档》13.10。

- **真机覆盖验收补测（2026-12-22 晚，最终 APK 未改代码 / 未重构建）**：
  - **R01 三背景无缝**：StarSea 第2话在纯黑 / 深灰 / 暖白三背景下采原始 1600×2560 截屏逐行核验，y=1244 均直接由第 1 张底行进入第 2 张原图首行（alpha=128）与当前背景的混合像素：纯黑 (12,92,72)、深灰 (26,106,87)、暖白 (133,210,184)，均无纯背景色间隙行；第 2 张面板边框 y=1323–1327 偏移准确。
  - **R02 / R05 超长图逐像素**：经 ZIP 导入测试书 `V31Long`（800×1200 普通图 + 800×5000 长图 + 800×7200 带 12px 白边长图 + 800×1200 普通图）逐屏采集 20 张原始截屏：普通图→长图、长图 4 条内部分区边界（显示间距 2000 px）、长图→长图、长图 5 条内部分区边界（间距 2400 px）、长图→普通图全部直接相邻，无纯黑背景行；长图按 5 / 6 分区加载；竖屏 2× 下白边保留约 24px、横屏 3.2× 下约 38–40px；左右铺满无黑列、无拉伸。
  - **R03 旋转与双击缩放**：竖屏 64% → 横屏 2560×1600 按宽 3.2× 等比显示，左右白边约 38–40px、横屏接缝青（5 行）→橙（5 行）直接相接无黑行、进度重算 57% 无崩溃；恢复 `accelerometer_rotation=1 / user_rotation=0` 后回到 1600×2560。双击中心（80ms 间隔）1× → 2× 缩放，再次双击还原且与缩放前逐像素一致（diff bbox None）；多指捏合 / 分屏未真机覆盖。
  - **R04 恢复与已读**：话末显示「第 4 / 4 张 · 100%」与话末卡片、下一话提示已是最后一话不自动换话；退出详情「已读」「继续阅读」，重进恢复 100% 话末。中段 64%（第 3 / 4 张）退出重进仍 64%，隐藏工具栏前后原始截屏逐像素一致（SHA-256 前缀 `8a6f3ad0255186b5`，diff bbox None）；末图加载失败重试未真机覆盖。
  - **U08 有缓存失败与重启**：有效缓存 20:42（当前已是最新）时直连失败（`conditional=true` 约 4.01 s 超时 → API 约 5 s SSL 失败）→ 显示「本次检查未成功 / 版本清单请求超时，备用接口安全连接失败。」「上次成功检查为 2026-12-22 20:42…」，展开显示主/备失败原因；强停重启无自动请求，缓存结果、成功时间 20:42、最近尝试 21:22 保留且不误报刚成功；「已有更高新版缓存」场景仅单测。
  - **清理恢复**：测试书 `V31Long` 移入回收站并彻底删除（未动其它历史项），首页恢复原始 4 本、StarSea 第2话 52% 记录保留；阅读背景恢复纯黑，旋转设置、系统代理 `null`、adb reverse 已复原，删除平板 `/sdcard/Download/V31Accept`；详细像素数据与证据路径见 [`代码说明与功能文档.md`](代码说明与功能文档.md) 13.10.6。

*v3.0.0 外部单话导入与章节编号（2026-12-22，最终 APK `98cc4d5f…` 已安装到平板）*
- **系统分享 / 打开方式**：`ACTION_SEND_MULTIPLE` 发 03、01、02 → 确认页 3 张默认保留发送顺序；「按文件名排序」→ 01/02/03；「倒序」→ 02/01/03；「恢复原序」→ 03/01/02；取消回传 `cancelled`。`ACTION_VIEW` 用 `SingleCBZ.cbz`（mime `application/vnd.comicbook+zip`）→ 识别 1 个压缩包、3 张图、自然排序 01、02、10，可取消。单图 `ACTION_SEND` 新建书 `SkyNew`，手填序号 12 → 预览「第十二话」，成功页实际写入 1 张。
- **V1 接口**：给 `StarSea` 末尾插入，建议书名 `StarSea`、建议话名「第13话 V1插入」→ 采用建议序号 13 → 成功页「最终书名：StarSea / 最终话名：第13话 V1插入 / 实际写入：3 张图片」，杀进程重启后该话仍存在；给 `StarSea_ZIP` 插入 3 张并「返回来源」→ helper 收到 `resultCode=-1 status=imported count=3 requestId=req_v1_03`；同内容重复导入 → 确认页立即出现重复卡片与「换一本书 / 返回调整 / 结束本次导入」，点结束 → `resultCode=1 status=duplicate count=0 requestId=req_v1_dup`；无 ClipData → `resultCode=1 status=invalid_input`；多话包 `MultiTalk.zip`、非压缩包 `NotZip.zip` → `invalid_input`；`Mixed.zip`（根散图 + 单话目录）预览 2 张；`Wrapped.zip`（外层 `星空之下/第1话`）自动跳过外壳目录并提示。
- **坏图**：`01.png + BadImage.png` → 第 2 张标「坏」并列出原因，未点「跳过这几张，继续导入其余 1 张」前底部阻止确认；点击后显示已确认跳过且阻止项消失。
- **应用内插入与编号**：详情「＋ 添加话 → 从单话 ZIP / CBZ 新建一话」选 `SingleCBZ.cbz` → 目标锁定 `StarSea_ZIP`、外层 `第01话` 自动跳过、默认话名 `SingleCBZ`、默认自动「第5话」；切「中间插入」选第 3 话前（原目录 1、2、3、4 连续）→ 提示「此位置没有可用序号，请先手动修改已有章节序号或重选位置」并禁用确认；「修改已有章节序号…」把第 3 话改 6 → 再选第 3 话前，展开序号框（键盘自动弹出）提示「可填 3～5，留空默认 3」；输入 6 报「请输入 3～5 的整数」阻止，改 5 显示「手动 · 第5话」；收起后保留手填值，确认成功页「最终书名：StarSea_ZIP / 最终话名：第5话 SingleCBZ / 实际写入：3 张图片」，目录顺序 `第1话、第2话、第5话 SingleCBZ、第6话、第4话 日志测试`，旧第3话被改名为第6话，证明插入 + 改号原子生效。章节行 ⋮「在此话前插入…」→ 选图片进入确认页，位置锁定「第1话与第2话之间」并因无可用序号阻止；取消回详情。
- **读者模式门禁**：读者模式下发 V1 显示「收到 1 个文件 / 导入漫画需要作者模式。当前为读者模式，未读取文件内容或书库。/ 切换到作者模式并继续 / 取消」；取消 → `cancelled`；切作者后正常进入确认页，确认前取消 → `cancelled`。
- **数据清理**：验收后已把测试书 `SkyNew`、`V1新书` 与测试章节「第13话 V1插入」「第5话 SingleCBZ」「第4话 日志测试」逐条彻底删除（未动回收站中不属于本轮的历史项），`StarSea_ZIP` 第6话已改回「第3话」；首页恢复原始 4 本（Star Under Sky / StarSea / StarSea_ZIP / 家政姐姐），卸载测试 helper，删除 `/sdcard/Download/MancangV3` 等测试文件。
- **未真机覆盖**：旋转屏幕、重复点击确认、并发双提交、预览后目录变化、同号不同内容 / 副标题绕过、多包分享 / 备份包分享、无授权 / 伪造 Uri / 越界 / 超限 / 空间不足、`permission_denied` / `insufficient_space` / `busy` 结果码、提交前失败注入与提交后清理失败、断网 / 移走来源 / 备份恢复、回收站恢复编号冲突、重复编号备份恢复、旧批量任务 v2.1.1→v3.0 回归等；详见 [`代码说明与功能文档.md`](代码说明与功能文档.md) 12.6。

*v2.1.1 章节 ZIP 导入与真机补测（2026-12-22）*
- **覆盖升级**：`adb install -r mancang-v2.1.1.apk` 成功，`versionCode=5 / versionName=2.1.1`，同签名、数据保留，启动无崩溃。
- **单话编辑从 ZIP 导入**：空章节「编辑章节与图片」显示「从 ZIP 导入本章」；选根目录散图包 `ZipA-第1话.zip`（包内顺序 1.png、2.png、10.png）→ 草稿 3 张、保存后详情第二话显示「3 张图片」；再选多文件夹合集 `ChapterZipMulti.zip` → 提示多话合集并拒绝，草稿不变；再选 `ChapterZipRoot.zip`（`封面.jpg + page10.png + page2.png`）→ 成功导入 3 张（封面命名的图片也作为普通页），点返回并「放弃」后章节仍为 3 张（草稿未保存、新增文件已清理）。导出备份核对第二话顺序为 `1.png, 2.png, 10.png`（自然排序）。
- **多选 ZIP 追加章节**：已有多话的 `AcceptTest` 详情 → ⋮ → 批量追加章节 →「从 ZIP / CBZ 追加章节（可多选，每个单话包以包名为话名）」→ 多选 `ZipC-第3话.zip`、`ZipD-第4话.zip` → 预览「来源：压缩包『ZipC-第3话.zip、ZipD-第4话.zip』· 识别 2 话（已勾选 2 话）」、两话各有效 2/2、预计占用 57 KB → 导入完成「新增 2 话 · 4 张图片」→ 详情共 5 话，出现 `ZipC-第3话`（2 张）与 `ZipD-第4话`（2 张）；单本导出解包核对：新章节名即 ZIP 包名（去扩展名），页序分别为 `01.png, 02.png` 与 `2.png, 10.png`。
- **导入中断续传 / 丢弃**：用 80 话 × 25 张（2000 页）的 `InterruptTest.zip` 开始追加，0.7 秒后强制停止应用；重启弹出「发现未完成的导入任务：《InterruptTest》上次导入到 5 / 80 话」。先选「丢弃任务」→ 二次确认后回到首页无未完成横幅、`AcceptTest` 仍为 5 话；再次制造中断后选「继续导入」→ 从第 6 话继续暂存，最终「导入完成 · 新增 80 话 · 2000 张图片」（测试书随后清理）。
- **检查更新完整路径**：临时发布 `v9.9.9-test` 期间点「立即检查更新」→ 显示「发现新版本 v9.9.9-test」与更新说明、发布页入口、忽略按钮；点「忽略此版本」→ 变为「发现新版本 v9.9.9-test（已忽略提示）」、按钮变「取消忽略」，返回「我的」不再显示提示条；再点「取消忽略」→ 恢复提示与忽略按钮。验收后已删除临时 Release 与 tag。
- **v2.1 验收补测**：A05 空章节在「上一话/下一话」中自动跳过；A12 覆盖 0 / 1 / 2 / 5 张图章节封面规则；A13 真机验证自选封面后在图片管理中删除原页、反转顺序，封面仍保持，选「恢复默认」后按当前有效图片重算；A14 单本导出（含 `coverMode=2` 与自选封面文件）核对成功；A15 缺页包、缺自选封面包、schema 99 包均在恢复前被阻止并列出原因、书库未改动；A17 压力包 `StressLib.zip`（40 话 × 25 张 = 1000 页，21.2 MB）扫描约 2.4 秒、导入约 2.6 秒内完成，峰值 Heap 约 63.6 MB / Native 约 21.0 MB。
- **仍未真机覆盖**：保存提交期间立即返回 / 重复点保存（A03，有保存保护代码）；章节封面「替换原页」（A13 其余项已验证）；备份写入失败（A15）、更新检查超时 / 断网 / 取消检查（A16 其余已验证）、深色模式与低端机压力测试（A17）；`OpenDocumentTree` 根目录在 Android 16 不可选为系统行为。

*v2.1.0 实测*
- v2.0.1 → v2.1.0 覆盖安装（`adb install -r`，同签名，数据保留）：自动完成 Room 2→3 迁移；原有 3 话「Star Under Sky」的书架关系、封面、章节封面规则（第一话仍为自选裁剪封面）、阅读状态与进度全部保留；关于页显示「版本 v2.1.0」。
- 章节封面设置页：从章节行 ⋮「设置章节封面…」进入 → 3:4 预览 + 目录行小样（「自动 · 倒数第二张（第 4 张）」）→ 选「从本话选择图片并裁剪」→ 选第 3 张 → 放大两次 + 拖动（1.50×）→ 保存 → 详情第一话缩略图变为自选裁剪图。
- 长图百分比：1000×5000 长图 + 宽图章节顶部 0% → 中部 69% → 回滚 61% → 退出重进恢复 61% → 滚到底 100% 并标「已读」。
- 文件夹 / ZIP / CBZ 导入：三种来源各得到 1 本 3 话 6 图，简介来自 `简介.txt`，根目录封面/详情图未混入正文，候选封面显示真实缩略图；同名作品先选择「追加 / 另建」；追加第 4 话后原 4 话阅读状态不变；重复追加同一来源时提示内容完全相同、默认跳过，直接成功「新增 0 话 · 跳过重复 3 话」；坏图 / 不支持格式逐条列出原因，同名异内容改名后提示自动解除。
- 备份与恢复：真机导出 schema 3 整库备份（3 本 · 10 话 · 23 张图，550,824 字节），解包核对 `chapterPercent`、`coverMode=2` 与独立章节封面文件均在包内；用 v2.0.1 导出的旧版备份（schema 2）恢复，预览显示「格式 2 · 同名但内容不同（1 本）」并提示旧版规则，选择「另存副本」恢复成功（新增 1 本 · 3 话 · 8 张图），副本封面与详情大图正常显示，随后删除测试副本。
- 读者模式：关闭作者模式后首页 FAB 消失、详情页无编辑 / 添加话 / ⋮ / 拖柄，进入数据管理被拦截到「读者模式下不可用」说明页；切回作者模式恢复全部入口。
- 搜索与排序状态：全部漫画搜索 `Sea` 得到 2 本，进入详情再返回仍保留搜索词与结果；详情章节目录切「倒序」后顺序变为第4话→第3话→第2话，再切回正序。
- 关于与更新：真机两次点击「立即检查更新」——首次命中 GitHub 匿名接口限流，界面给出限流分类提示「GitHub 接口请求过于频繁（限流），请稍后再试」并记录最近尝试时间；v2.1.0 发布到 GitHub Releases 后额度重置再测，显示「当前已是最新版本（v2.1.0）」，记录「最近尝试：2026-12-22 11:31 / 最近成功：2026-12-22 11:31」。
- 历史版本（v1.0.0 → v2.0.0 → v2.0.1）的迁移与功能实测记录保留在 [`代码说明与功能文档.md`](代码说明与功能文档.md) 第 8 章。

---

## v3.54 发布核对（2026-12-26）

- **源码推送**：`main` 提交 `f7eb41196a8b92127e4f1c516bf8b0eb1780a8c4`（Git Data API 共 171 个 blob：26 个上传、145 个复用；远端树 171 个 blob，大小 / 存在性 0 mismatch，无多余远端文件）包含 v3.54 源码、测试、全部文档、`release/mancang-v3.54.apk`、16 行 `release/SHA256SUMS.txt` 与 Pages 静态页；提交页 <https://github.com/qyl123665408/mancang/commit/f7eb41196a8b92127e4f1c516bf8b0eb1780a8c4>。
- **GitHub Release**：Release id `498242759`，tag `v3.54`，标题「漫藏 v3.54 · 原图比例优先、章节列表自适应与 V4 CROP_MODE」，`draft=false` / `prerelease=false`，`published_at=2026-12-26T09:26:47Z`，目标提交 `f7eb41196a8b92127e4f1c516bf8b0eb1780a8c4`，<https://github.com/qyl123665408/mancang/releases/tag/v3.54>；`/releases/latest` 已指向 v3.54。
- **Release 附件**：`mancang-v3.54.apk`（asset id `945563485`，30,252,558 字节，SHA-256 `95e9a3b6acaced09892990cfb3c2281a5341e1f52969a4f96305cf32da5ba7de`）、`SHA256SUMS.txt`（asset id `945564413`，1372 字节，16 行，SHA-256 `361d0ff8c720faa6a1d4cb977734c293507e3452712247150f2f166d6d76c8a0`）；APK 直链 `https://github.com/qyl123665408/mancang/releases/download/v3.54/mancang-v3.54.apk` 与 `SHA256SUMS.txt` 均已回下载并校验大小、SHA-256 与本地一致。
- **GitHub Pages**：手动 `workflow_dispatch` 运行 `51928183802` 成功（<https://github.com/qyl123665408/mancang/actions/runs/51928183802>）；线上 `https://qyl123665408.github.io/mancang/version.json` 已更新为 `schemaVersion=1 / packageName=com.mancang.shelf / channel=stable / versionName=3.54.0 / versionCode=16 / tag=v3.54.0 / publishedAt=2026-12-26T09:26:47Z`（Pages 生成脚本对两段版本号的规范化结果，与此前版本先例一致）；站点首页 `https://qyl123665408.github.io/mancang/` 已含 v3.54 标识与更新说明。
- **本地文档**：[`README.md`](README.md)、[`代码说明与功能文档.md`](代码说明与功能文档.md)（第 22 章，头部适用版本 v3.54）、[`docs/漫藏设置封面详情图与章节缩略图接口V4对接说明.md`](docs/漫藏设置封面详情图与章节缩略图接口V4对接说明.md)（`CROP_MODE` 与第 12 节）、[`docs/漫藏多话与多ZIP导入对接说明.md`](docs/漫藏多话与多ZIP导入对接说明.md)、[`site/index.html`](site/index.html)、[`release/SHA256SUMS.txt`](release/SHA256SUMS.txt) 均为 v3.54 最终内容；V1～V3 外部接口协议未改。

---

## v3.53 发布核对（2026-12-26）

- **源码推送**：`main` 提交 `75861da2c26bc392a1960d2310e2ee22c7f76e92`（Git Data API 共 168 个 blob：11 个上传、157 个复用；远端树 168 个 blob，大小 / 存在性 0 mismatch，无多余远端文件）包含 v3.53 源码、测试、全部文档、`release/mancang-v3.53.apk`、15 行 `release/SHA256SUMS.txt` 与 Pages 静态页；提交页 <https://github.com/qyl123665408/mancang/commit/75861da2c26bc392a1960d2310e2ee22c7f76e92>。
- **GitHub Release**：Release id `498028023`，tag `v3.53`，标题「漫藏 v3.53 · 单话自动播放、全集选话与侧边快速滑块」，`draft=false` / `prerelease=false`，`published_at=2026-12-26T04:12:27Z`，目标提交 `75861da2c26bc392a1960d2310e2ee22c7f76e92`，<https://github.com/qyl123665408/mancang/releases/tag/v3.53>；`/releases/latest` 已指向 v3.53。
- **Release 附件**：`mancang-v3.53.apk`（asset id `944380090`，30,236,178 字节，SHA-256 `5cd3112b2fe555b60448e4b34098ea81a724f713ee694c8741a952a5f372d232`）、`SHA256SUMS.txt`（asset id `944380869`，1287 字节，15 行，SHA-256 `9aabd5c48c1df55a0c801c5207adbc1c93b99c3aa991bef49a06c9e07313db41`）；APK 直链 `https://github.com/qyl123665408/mancang/releases/download/v3.53/mancang-v3.53.apk` 与 `SHA256SUMS.txt` 均已回下载并校验大小、SHA-256 与本地一致。
- **GitHub Pages**：手动 `workflow_dispatch` 运行 `51895202535` 成功（<https://github.com/qyl123665408/mancang/actions/runs/51895202535>）；线上 `https://qyl123665408.github.io/mancang/version.json` 已更新为 `schemaVersion=1 / packageName=com.mancang.shelf / channel=stable / versionName=3.53.0 / versionCode=15 / tag=v3.53.0 / publishedAt=2026-12-26T04:12:27Z`（Pages 生成脚本对两段版本号的规范化结果，与此前版本先例一致）；站点首页 `https://qyl123665408.github.io/mancang/` 已含 v3.53 标识与更新说明。
- **本地文档**：[`README.md`](README.md)、[`代码说明与功能文档.md`](代码说明与功能文档.md)（第 21 章，头部适用版本 v3.53）、[`site/index.html`](site/index.html)、[`release/SHA256SUMS.txt`](release/SHA256SUMS.txt) 均为 v3.53 最终内容；V1～V4 外部接口协议与对接说明未改。

## v3.5.0 发布核对（2026-12-23）

- **源码推送**：`main` 提交 `cdee6011a838f648aed44bb01b82945c5472746c`（Git Data API 共 146 个 blob：28 个上传、118 个复用；远端树 183 条 / 146 个 blob，大小 / 存在性 0 mismatch，无多余远端文件）包含 v3.5.0 源码、测试、全部文档（含新增 V3 对接说明）、`release/mancang-v3.5.0.apk`、11 行 `release/SHA256SUMS.txt` 与 Pages 静态页；提交页 <https://github.com/qyl123665408/mancang/commit/cdee6011a838f648aed44bb01b82945c5472746c>。
- **GitHub Release**：Release id `494212055`，tag `v3.5.0`，标题「漫藏 v3.5.0 · 可调播放速度与外部 ZIP 一键定位导入 V3」，`draft=false` / `prerelease=false`，`created_at=2026-12-23T07:56:16Z` / `published_at=2026-12-23T07:57:31Z`，目标提交 `cdee6011a838f648aed44bb01b82945c5472746c`，<https://github.com/qyl123665408/mancang/releases/tag/v3.5.0>；`/releases/latest` 已指向 v3.5.0（此前为 v3.4.0 id `494145261`）。
- **Release 附件**：`mancang-v3.5.0.apk`（asset id `926628509`，30,154,194 字节，digest `sha256:de9c399a6cc3dbb0d164b1f58123e6e14dc964031895a2a0f9b8b7d1b106b1f5`）、`SHA256SUMS.txt`（asset id `926630323`，946 字节，11 行，SHA-256 `c7989a9dbff12be1879d5aac71f8ac5c929ca1dde21855cefbb3a357c75633fd`）；APK 直链 `https://github.com/qyl123665408/mancang/releases/download/v3.5.0/mancang-v3.5.0.apk` 实际回下载大小 30,154,194 字节、SHA-256 与本地一致；`SHA256SUMS.txt` 回下载大小 946 字节、SHA-256 与本地一致。
- **GitHub Pages**：Release 发布的自动运行 `51281192177` 失败（`release: published` 触发于 30 MB APK 上传完成前，下载附件竞态，与 v3.4.0 相同）；附件上传完成后手动 `workflow_dispatch` 运行 `51281354269` 成功（build job `158409579140`、deploy job `158409920219` 均 success）；线上 `https://qyl123665408.github.io/mancang/version.json` 已是 `schemaVersion=1 / packageName=com.mancang.shelf / channel=stable / versionName=3.5.0 / versionCode=11 / tag=v3.5.0 / publishedAt=2026-12-23T07:57:31Z`（HTTP 200、`application/json; charset=utf-8`、3439 字节、`Last-Modified: Wed, 23 Dec 2026 07:59:31 GMT`、`ETag: W/"6b2b7f63-d6f"`，notes 截断 2000 字符）；站点首页 `https://qyl123665408.github.io/mancang/` HTTP 200（8236 字节、`Last-Modified: Wed, 23 Dec 2026 07:59:31 GMT`、`ETag: W/"6b2b7f63-202c"`，已含 v3.5.0 条目与 V3 说明）。后续仅文档核对提交不改变 Pages 站点内容。
- **真机在线核对说明**：v3.5.0 未在平板重走应用内「检查更新」UI 路径（更新检查代码自 v3.1.0 起未改；v3.5.0 的线上清单字段由 Pages 工作流与 `generate_version.py verify-latest` 校验通过，且 `version.json` 回读为 3.5.0 / 11）。
- **本地文档**：[`README.md`](README.md)、[`代码说明与功能文档.md`](代码说明与功能文档.md)（第 17 章）、[`docs/漫藏一键定位导入接口V3对接说明.md`](docs/漫藏一键定位导入接口V3对接说明.md)、[`docs/漫藏批量追加章节接口V2对接说明.md`](docs/漫藏批量追加章节接口V2对接说明.md)、[`docs/漫藏V1接口对接说明.md`](docs/漫藏V1接口对接说明.md)、[`site/index.html`](site/index.html) 均为 v3.5.0 最终内容。

## v3.4.0 发布核对（2026-12-23）

- **源码推送**：`main` 提交 `dcb90f3397341b4bd66e804d9aad5a12579ae6d9`（Git Data API 共 139 个 blob：45 个上传、94 个复用；远端树 139 个 blob，大小 / 存在性 0 mismatch，无多余远端文件）包含 v3.4.0 源码、R8 规则、内置模型 `efficientdet_lite0_int8.tflite`、测试、全部文档、`release/mancang-v3.4.0.apk`、10 行 `release/SHA256SUMS.txt` 与 Pages 静态页；提交页 <https://github.com/qyl123665408/mancang/commit/dcb90f3397341b4bd66e804d9aad5a12579ae6d9>。
- **GitHub Release**：Release id `494145261`，tag `v3.4.0`，标题「漫藏 v3.4.0 · ZIP 一键定位、人物优先缩略图与全集连续阅读」，`draft=false` / `prerelease=false`，`created_at=2026-12-23T06:53:27Z` / `published_at=2026-12-23T06:54:41Z`，目标提交 `dcb90f3397341b4bd66e804d9aad5a12579ae6d9`，<https://github.com/qyl123665408/mancang/releases/tag/v3.4.0>；`/releases/latest` 已指向 v3.4.0（此前为 v3.3.0 id `494042213`）。
- **Release 附件**：`mancang-v3.4.0.apk`（asset id `926357094`，30,141,818 字节，digest `sha256:3736bce6ed941dd4aeb78ae09977efec641447c2d3ac234c80196fab40340880`）、`SHA256SUMS.txt`（asset id `926363326`，860 字节，10 行，SHA-256 `779d88748d10e34d1bad6e4d8733fb23ddaa099e05b9903e2874a65b0155876e`）；APK 直链 `https://github.com/qyl123665408/mancang/releases/download/v3.4.0/mancang-v3.4.0.apk` 实际回下载大小 30,141,818 字节、SHA-256 与本地一致；`SHA256SUMS.txt` 回下载大小 860 字节、SHA-256 与本地一致。
- **GitHub Pages**：Release 发布的自动运行 `51270500043` 在下载步骤失败（`release: published` 在 30 MB APK 上传完成前触发，`curl` 拉附件返回 404）；附件上传完成后手动 `workflow_dispatch` 运行 `51270905098` 成功（build job `158375217639`、deploy job `158375419646` 均 success）；线上 `https://qyl123665408.github.io/mancang/version.json` 已是 `schemaVersion=1 / packageName=com.mancang.shelf / channel=stable / versionName=3.4.0 / versionCode=10 / tag=v3.4.0 / publishedAt=2026-12-23T06:54:41Z`（HTTP 200、`application/json; charset=utf-8`、4165 字节、`Last-Modified: Wed, 23 Dec 2026 06:57:57 GMT`、`ETag: W/"6b2b70f5-1045"`，notes 截断 2000 字符）；站点首页 `https://qyl123665408.github.io/mancang/` HTTP 200（7754 字节、`Last-Modified: Wed, 23 Dec 2026 06:57:55 GMT`、`ETag: W/"6b2b70f3-1e4a"`，已含 v3.4.0 条目与隐私说明）。后续仅文档核对提交不改变 Pages 站点内容。
- **真机在线核对说明**：v3.4.0 未在平板重走应用内「检查更新」UI 路径（更新检查代码自 v3.1.0 起未改；v3.4.0 的线上清单字段由 Pages 工作流与 `generate_version.py verify-latest` 校验通过，且 `version.json` 回读为 3.4.0 / 10）。
- **本地文档**：[`README.md`](README.md)、[`代码说明与功能文档.md`](代码说明与功能文档.md)（第 16 章）、[`docs/THIRD_PARTY_NOTICES.md`](docs/THIRD_PARTY_NOTICES.md)、[`site/index.html`](site/index.html) 均为 v3.4.0 最终内容。

## v3.3.0 发布核对（2026-12-23）

- **源码推送**：`main` 提交 `1d7ad1a719adc3afa8986dab157d3bc4d4b1fe2b`（Git Data API 共 122 个 blob：新增/变更 36 个上传、86 个复用；远端树 122 个 blob，大小 / 存在性 0 mismatch、无多余远端文件）包含 v3.3.0 源码、测试、全部文档、`release/mancang-v3.3.0.apk`、9 行 `release/SHA256SUMS.txt` 与 Pages 静态页；提交页 <https://github.com/qyl123665408/mancang/commit/1d7ad1a719adc3afa8986dab157d3bc4d4b1fe2b>。
- **GitHub Release**：Release id `494042213`，tag `v3.3.0`，标题「漫藏 v3.3.0 · 批量追加指定第几话与应用锁」，`draft=false` / `prerelease=false`，`created_at=2026-12-23T05:06:13Z` / `published_at=2026-12-23T05:07:14Z`，目标提交 `1d7ad1a719adc3afa8986dab157d3bc4d4b1fe2b`，<https://github.com/qyl123665408/mancang/releases/tag/v3.3.0>；`/releases/latest` 已指向 v3.3.0（此前为 v3.2.0 id `493021897`）。
- **Release 附件**：`mancang-v3.3.0.apk`（asset id `925905379`，2,426,014 字节）、`SHA256SUMS.txt`（asset id `925905679`，774 字节，9 行）；APK 直链 `https://github.com/qyl123665408/mancang/releases/download/v3.3.0/mancang-v3.3.0.apk` 实际回下载大小 2,426,014 字节、SHA-256 `05ab19e2ca9471d860b6786e1564a18f8e584631ba1b4ca5a71eaa4fbca168db` 与本地一致；`SHA256SUMS.txt` 回下载大小 774 字节、SHA-256 `1c82d7b037c872bbd3ee499e8f4320da0ef11551ac054fd6c4a491ada0e1b168` 与本地一致。
- **GitHub Pages**：Release 触发的 `publish-version.yml` run `51253146410` 成功（build job `158317135161`、deploy job `158317278772` 均 success）；线上 `https://qyl123665408.github.io/mancang/version.json` 已是 `schemaVersion=1 / packageName=com.mancang.shelf / channel=stable / versionName=3.3.0 / versionCode=9 / tag=v3.3.0 / publishedAt=2026-12-23T05:07:14Z`（HTTP 200、`application/json; charset=utf-8`、4078 字节、`Last-Modified: Wed, 23 Dec 2026 05:07:49 GMT`、ETag `"6b2b5725-fee"`，notes 截断 2000 字符）；站点首页 `https://qyl123665408.github.io/mancang/` HTTP 200（6687 字节、`Last-Modified: Wed, 23 Dec 2026 05:07:47 GMT`、ETag `"6b2b5723-1a1f"`，已含 V2 `CHAPTER_NUMBERS` 与应用锁条目）。后续仅文档核对提交不改变 Pages 站点内容。
- **真机在线核对说明**：v3.3.0 未在平板重走应用内「检查更新」UI 路径（更新检查代码自 v3.1.0 起未改；v3.1.0 已实测双渠道在线检查，v3.3.0 的线上清单字段由 Pages 工作流与 `generate_version.py verify-latest` 校验通过）。
- **本地文档**：[`README.md`](README.md)、[`代码说明与功能文档.md`](代码说明与功能文档.md)（第 15 章）、[`docs/漫藏批量追加章节接口V2对接说明.md`](docs/漫藏批量追加章节接口V2对接说明.md)（含 3.5 `CHAPTER_NUMBERS`）、[`docs/漫藏V1接口对接说明.md`](docs/漫藏V1接口对接说明.md)、[`docs/漫藏多话与多ZIP导入对接说明.md`](docs/漫藏多话与多ZIP导入对接说明.md) 均为 v3.3.0 最终内容。

## v3.2.0 发布核对（2026-12-22）

- **源码推送**：`main` 提交 `435606d9ed96a5268377af800c1cf5297d5a0699`（Git Data API 共 113 个 blob，无额外远端文件、大小 / 存在性 0 mismatch）包含 v3.2.0 源码、测试、全部文档、`release/mancang-v3.2.0.apk`、8 行 `release/SHA256SUMS.txt` 与 Pages 静态页；提交页 <https://github.com/qyl123665408/mancang/commit/435606d9ed96a5268377af800c1cf5297d5a0699>。
- **GitHub Release**：Release id `493021897`，tag `v3.2.0`，标题「漫藏 v3.2.0 · 批量追加章节接口 V2 与 V1 兼容」，`draft=false` / `prerelease=false`，`published_at=2026-12-22T14:54:16Z`，目标提交 `435606d9…`，<https://github.com/qyl123665408/mancang/releases/tag/v3.2.0>；`/releases/latest` 已指向 v3.2.0。
- **Release 附件**：`mancang-v3.2.0.apk`（asset id `922204642`，2,403,266 字节）、`SHA256SUMS.txt`（asset id `922204874`，688 字节，8 行）；直链 `https://github.com/qyl123665408/mancang/releases/download/v3.2.0/mancang-v3.2.0.apk` 实际回下载 SHA-256 `cc08a3cf161c49e95c77672a8c28bfae47d67ca3ebcbb852766ff3e73a6c138d` 与本地一致，SHA256SUMS 回下载与本地一致（SHA-256 `9664ec304253f16f5ebea179aa735ce58aba8d386a5351773caad05d8048d4bc`）。
- **GitHub Pages**：Release 触发的 `publish-version.yml` run `51088218794` 成功（build job `157750979693`、deploy job `157751386622` 均 success）；线上 `https://qyl123665408.github.io/mancang/version.json` 已是 `schemaVersion=1 / packageName=com.mancang.shelf / channel=stable / versionName=3.2.0 / versionCode=8 / tag=v3.2.0 / publishedAt=2026-12-22T14:54:16Z`（HTTP 200、`application/json; charset=utf-8`、3408 字节、`Last-Modified: Tue, 22 Dec 2026 14:55:10 GMT`、ETag `"6b2a8f4e-d50"`，notes 截断 2000 字符）；站点首页 `https://qyl123665408.github.io/mancang/` HTTP 200（5987 字节，已含 V2 功能条目）。后续仅文档核对提交不改变 Pages 站点内容。
- **真机在线核对说明**：v3.2.0 未在平板重走代理在线检查 UI（v3.1.0 已实测双渠道在线路径；v3.2.0 未改更新检查代码，线上清单字段由 Pages 工作流与 `generate_version.py verify-latest` 校验通过）。
- **本地文档**：[`README.md`](README.md)、[`代码说明与功能文档.md`](代码说明与功能文档.md)（第 14 章）、[`docs/漫藏批量追加章节接口V2对接说明.md`](docs/漫藏批量追加章节接口V2对接说明.md)、[`docs/漫藏V1接口对接说明.md`](docs/漫藏V1接口对接说明.md)、[`docs/漫藏多话与多ZIP导入对接说明.md`](docs/漫藏多话与多ZIP导入对接说明.md) 均为 v3.2.0 最终内容。

## 开源依赖与许可

| 组件 | 用途 | 许可 |
|---|---|---|
| AndroidX / Jetpack Compose / Material 3 / Lifecycle / Room | 界面、数据库 | Apache-2.0 |
| Coil | 图片加载与缓存 | Apache-2.0 |
| Reorderable（sh.calvin.reorderable） | 书架/章节/图片拖动排序 | Apache-2.0 |
| kotlinx.coroutines / kotlinx.serialization | 协程、JSON | Apache-2.0 |
| MediaPipe Tasks Vision（object-detector 0.10.14） | v3.4 离线人物检测（内置 EfficientDet-Lite0 int8 模型，随 APK 分发） | Apache-2.0 |
| Flogger / protobuf-javalite / Guava 等（MediaPipe 传递依赖） | MediaPipe 运行支撑，Release 以 R8 规则保留必要类 | Apache-2.0 / BSD |
| JUnit 4 | 单元测试 | EPL-1.0 |

第三方组件的许可文本与模型来源见 [`docs/THIRD_PARTY_NOTICES.md`](docs/THIRD_PARTY_NOTICES.md)。

本项目采用 MIT 许可，见 [`LICENSE`](LICENSE)。
