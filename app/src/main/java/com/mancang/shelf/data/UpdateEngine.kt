package com.mancang.shelf.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.IOException
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.time.OffsetDateTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.net.ssl.SSLException
import kotlin.math.ceil

/** GitHub Pages 静态版本清单（schemaVersion = 1）。 */
@Serializable
internal data class VersionManifest(
    val schemaVersion: Int = 0,
    val packageName: String = "",
    val channel: String = "",
    val versionName: String = "",
    val versionCode: Int = 0,
    val tag: String = "",
    val publishedAt: String = "",
    val notes: String = "",
)

/** GitHub Releases latest 返回的字段子集（只读公开版本信息）。 */
@Serializable
internal data class GithubRelease(
    val tag_name: String = "",
    val name: String = "",
    val body: String = "",
    val published_at: String = "",
    val draft: Boolean = false,
    val prerelease: Boolean = false,
    val assets: List<GithubAsset> = emptyList(),
)

@Serializable
internal data class GithubAsset(
    val name: String = "",
    val size: Long = 0L,
    val browser_download_url: String = "",
)

internal class UpdateDataException(message: String) : Exception(message)

/** 纯 JVM 的更新协议解析、错误分类与双渠道检查引擎；Android 层只负责网络读取、偏好存储与界面。 */
object UpdateProtocol {
    const val PACKAGE_NAME = "com.mancang.shelf"
    const val CHANNEL_STABLE = "stable"
    private val json = Json { ignoreUnknownKeys = true }

    sealed interface ManifestParse {
        data class Ok(val candidate: ReleaseCandidate) : ManifestParse
        data class Invalid(val reason: String) : ManifestParse
    }

    sealed interface ApiParse {
        data class Ok(val candidate: ReleaseCandidate) : ApiParse
        data class MissingApk(val versionName: String) : ApiParse
        data class Invalid(val reason: String) : ApiParse
    }

    fun parsePublishedAt(value: String): String? = try {
        val t = value.trim()
        if (t.isEmpty()) null else OffsetDateTime.parse(t).toInstant().toString()
    } catch (e: Exception) {
        null
    }

    fun parseManifest(rawBody: String): ManifestParse {
        val body = rawBody.removePrefix("\uFEFF").trim()
        if (body.isEmpty()) return ManifestParse.Invalid("空内容")
        val m = try {
            json.decodeFromString(VersionManifest.serializer(), body)
        } catch (e: SerializationException) {
            return ManifestParse.Invalid("JSON 解析失败")
        } catch (e: IllegalArgumentException) {
            return ManifestParse.Invalid("JSON 解析失败")
        }
        if (m.schemaVersion != 1) return ManifestParse.Invalid("未知清单结构 schemaVersion=${m.schemaVersion}")
        if (m.packageName != PACKAGE_NAME) return ManifestParse.Invalid("packageName 不匹配")
        if (m.channel != CHANNEL_STABLE) return ManifestParse.Invalid("channel 不是 stable")
        if (!VersionCompare.isValidStableVersion(m.versionName)) return ManifestParse.Invalid("versionName 格式非法")
        if (!VersionCompare.isValidStableTag(m.tag, m.versionName)) return ManifestParse.Invalid("tag 与 versionName 不一致")
        if (m.versionCode <= 0) return ManifestParse.Invalid("versionCode 非正整数")
        val published = parsePublishedAt(m.publishedAt) ?: return ManifestParse.Invalid("publishedAt 不是合法 ISO 8601")
        val notes = sanitizeNotes(m.notes)
        return ManifestParse.Ok(
            ReleaseCandidate(
                versionName = m.versionName,
                versionCode = m.versionCode,
                tag = m.tag,
                publishedAt = published,
                notes = notes,
                source = UpdateSource.PAGES.name,
                releaseName = m.tag,
            ),
        )
    }

    fun parseApi(rawBody: String): ApiParse {
        val body = rawBody.removePrefix("\uFEFF").trim()
        if (body.isEmpty()) return ApiParse.Invalid("空响应")
        val r = try {
            json.decodeFromString(GithubRelease.serializer(), body)
        } catch (e: SerializationException) {
            return ApiParse.Invalid("JSON 解析失败")
        } catch (e: IllegalArgumentException) {
            return ApiParse.Invalid("JSON 解析失败")
        }
        if (r.draft) return ApiParse.Invalid("草稿发布")
        if (r.prerelease) return ApiParse.Invalid("预发布版本")
        val tag = r.tag_name.trim()
        if (!tag.startsWith("v")) return ApiParse.Invalid("非正式标签")
        val versionName = tag.removePrefix("v")
        if (!VersionCompare.isValidStableVersion(versionName)) return ApiParse.Invalid("标签不是稳定版本号")
        if (!VersionCompare.isValidStableTag(tag, versionName)) return ApiParse.Invalid("标签格式非法")
        val published = parsePublishedAt(r.published_at) ?: return ApiParse.Invalid("published_at 不是合法 ISO 8601")
        val expectedAsset = "mancang-v$versionName.apk"
        val asset = r.assets.firstOrNull { it.name == expectedAsset && it.size > 0 }
            ?: return ApiParse.MissingApk(versionName)
        if (asset.name.isBlank()) return ApiParse.MissingApk(versionName)
        return ApiParse.Ok(
            ReleaseCandidate(
                versionName = versionName,
                versionCode = null,
                tag = tag,
                publishedAt = published,
                notes = sanitizeNotes(r.body),
                source = UpdateSource.API.name,
                releaseName = r.name.trim().take(120).ifBlank { tag },
            ),
        )
    }

    private fun sanitizeNotes(raw: String): String =
        raw.trim().filter { it == '\n' || it == '\r' || it == '\t' || it.code >= 0x20 }
            .take(UpdateEndpoints.MAX_NOTES_CHARS)

    /** 恢复缓存时重新校验版本与目标链接；旧偏好缺少新字段也可按旧缓存读取。 */
    fun sanitizeCached(raw: CachedRelease?, lastSuccessAt: Long): CachedRelease? {
        if (raw == null) return null
        val tag = raw.tag.trim()
        if (!tag.startsWith("v")) return null
        val versionName = if (raw.versionName.isBlank()) tag.removePrefix("v") else raw.versionName.trim()
        if (!VersionCompare.isValidStableTag(tag, versionName)) return null
        val source = when (raw.source.trim().uppercase()) {
            UpdateSource.PAGES.name -> UpdateSource.PAGES.name
            UpdateSource.API.name -> UpdateSource.API.name
            UpdateSource.BOTH.name -> UpdateSource.BOTH.name
            else -> UpdateSource.CACHE.name
        }
        val published = if (raw.publishedAt.isBlank()) "" else (parsePublishedAt(raw.publishedAt) ?: "")
        val checked = raw.checkedAt.takeIf { it > 0 } ?: lastSuccessAt
        return CachedRelease(
            tag = tag,
            name = raw.name.trim().take(120).ifBlank { tag },
            notes = sanitizeNotes(raw.notes),
            url = UpdateEndpoints.releaseUrlForTag(tag),
            publishedAt = published,
            versionName = versionName,
            versionCode = raw.versionCode?.takeIf { it > 0 },
            source = source,
            checkedAt = checked,
        )
    }
}

internal fun Map<String, String>.updateHeader(name: String): String? =
    entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value?.trim()

data class ServerWait(val at: Long, val kind: RetryKind, val seconds: Long)

/** Retry-After / X-RateLimit-Reset 解析与本地等待策略（纯函数）。 */
object UpdateRetryPolicy {
    private const val MAX_WAIT_SECONDS = 365L * 24 * 60 * 60
    private const val MAX_WAIT_MS = MAX_WAIT_SECONDS * 1000L

    /** 1、2、4、8、16、30 分钟后封顶（仅用于服务端没有给出有效恢复时间的本地估算）。 */
    fun backoffSeconds(consecutive: Int): Long {
        val table = longArrayOf(60L, 120L, 240L, 480L, 960L, 1800L)
        val idx = (consecutive - 1).coerceIn(0, table.lastIndex)
        return table[idx]
    }

    private fun safeAdd(now: Long, delta: Long): Long? {
        if (delta <= 0) return null
        val r = now + delta
        return if (r < now) null else r
    }

    fun retryAfter(headers: Map<String, String>, now: Long): ServerWait? {
        val raw = headers.updateHeader("retry-after")?.takeIf { it.isNotBlank() } ?: return null
        raw.toLongOrNull()?.let { sec ->
            if (sec <= 0 || sec > MAX_WAIT_SECONDS) return null
            val at = safeAdd(now, sec * 1000L) ?: return null
            return ServerWait(at, RetryKind.RETRY_AFTER, sec)
        }
        val retryMillis = try {
            ZonedDateTime.parse(raw, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli()
        } catch (e: Exception) {
            return null
        }
        val serverMillis = headers.updateHeader("date")?.let {
            try {
                ZonedDateTime.parse(it, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli()
            } catch (e: Exception) {
                null
            }
        }
        val delta = if (serverMillis != null) retryMillis - serverMillis else retryMillis - now
        if (delta <= 0 || delta > MAX_WAIT_MS) return null
        val at = safeAdd(now, delta) ?: return null
        return ServerWait(at, RetryKind.RETRY_AFTER, ceil(delta / 1000.0).toLong())
    }

    fun resetAt(headers: Map<String, String>, now: Long): ServerWait? {
        val raw = headers.updateHeader("x-ratelimit-reset")?.takeIf { it.isNotBlank() } ?: return null
        val sec = raw.toLongOrNull() ?: return null
        if (sec <= 0 || sec > 253_402_300_799L) return null
        val resetMillis = sec * 1000L
        val serverMillis = headers.updateHeader("date")?.let {
            try {
                ZonedDateTime.parse(it, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli()
            } catch (e: Exception) {
                null
            }
        }
        val delta = if (serverMillis != null) resetMillis - serverMillis else resetMillis - now
        if (delta <= 0 || delta > MAX_WAIT_MS) return null
        val at = safeAdd(now, delta) ?: return null
        return ServerWait(at, RetryKind.SERVER_RESET, ceil(delta / 1000.0).toLong())
    }

    fun serverDateMillis(headers: Map<String, String>): Long? = headers.updateHeader("date")?.let {
        try {
            ZonedDateTime.parse(it, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli()
        } catch (e: Exception) {
            null
        }
    }
}

data class HttpErrorInfo(
    val kind: UpdateErrorKind,
    val confirmedLimit: Boolean = false,
    val serverWait: ServerWait? = null,
    val detail: String = "",
    val statusCode: Int? = null,
)

/** 3.1 错误分类：区分主要限流 / 次要限流 / 429 渠道限制 / 普通 403 访问被拒绝。 */
object UpdateErrorClassifier {
    private val RATE_EVIDENCE = Regex(
        "secondary rate limit|api rate limit exceeded|rate limit exceeded|abuse detection",
        RegexOption.IGNORE_CASE,
    )

    fun classifyHttp(
        code: Int,
        headers: Map<String, String>,
        body: String,
        channel: UpdateChannel,
        now: Long,
    ): HttpErrorInfo {
        val safeBody = body.take(4096)
        return when {
            code in 300..399 -> HttpErrorInfo(
                kind = UpdateErrorKind.REDIRECT,
                detail = "HTTP $code · 已停止跟随重定向",
                statusCode = code,
            )
            code == 404 -> HttpErrorInfo(
                kind = if (channel == UpdateChannel.PAGES) UpdateErrorKind.LIST_UNAVAILABLE else UpdateErrorKind.NOT_FOUND,
                detail = if (channel == UpdateChannel.PAGES) "HTTP 404 · 清单不存在" else "HTTP 404 · 没有可用的正式发布",
                statusCode = code,
            )
            code in 500..599 -> HttpErrorInfo(
                kind = UpdateErrorKind.SERVICE,
                detail = "HTTP $code",
                statusCode = code,
            )
            code == 403 || code == 429 -> {
                val remaining = headers.updateHeader("x-ratelimit-remaining")
                val major = remaining == "0"
                val evidence = RATE_EVIDENCE.containsMatchIn(safeBody)
                val confirmed = major || code == 429 || evidence
                if (confirmed) {
                    val label = when {
                        major -> "主要额度已用完"
                        code == 429 -> "渠道请求受到限制"
                        else -> "已确认的次要限流"
                    }
                    val retry = UpdateRetryPolicy.retryAfter(headers, now)
                    val reset = if (major) UpdateRetryPolicy.resetAt(headers, now) else null
                    val chosen = listOfNotNull(retry, reset).maxByOrNull { it.at }
                    val detail = buildString {
                        append("HTTP ").append(code).append(" · ").append(label)
                        if (remaining != null) append(" · X-RateLimit-Remaining=").append(remaining)
                        if (chosen != null) append(" · 等待 ").append(chosen.seconds).append(" 秒（").append(chosen.kind.name).append("）")
                    }
                    HttpErrorInfo(
                        kind = UpdateErrorKind.RATE_LIMIT,
                        confirmedLimit = true,
                        serverWait = chosen,
                        detail = detail,
                        statusCode = code,
                    )
                } else {
                    // 普通 403：无明确限流证据，不推断额度为零；若附有效 Retry-After 仍遵守等待。
                    val retry = UpdateRetryPolicy.retryAfter(headers, now)
                    val detail = buildString {
                        append("HTTP 403 · 无明确限流证据")
                        if (retry != null) append(" · 遵守 Retry-After（").append(retry.seconds).append(" 秒）")
                    }
                    HttpErrorInfo(
                        kind = UpdateErrorKind.FORBIDDEN,
                        confirmedLimit = false,
                        serverWait = retry,
                        detail = detail,
                        statusCode = 403,
                    )
                }
            }
            else -> HttpErrorInfo(
                kind = UpdateErrorKind.SERVICE,
                detail = "HTTP $code",
                statusCode = code,
            )
        }
    }

    fun classifyThrowable(e: Throwable, channel: UpdateChannel, now: Long): HttpErrorInfo {
        if (e is HttpStatusException) {
            return classifyHttp(e.code, e.headers, e.bodySnippet, channel, now)
        }
        if (isCausedBySsl(e)) {
            return HttpErrorInfo(UpdateErrorKind.SECURITY, detail = "TLS/证书校验失败（${e.javaClass.simpleName}）")
        }
        return when (e) {
            is SocketTimeoutException -> HttpErrorInfo(UpdateErrorKind.TIMEOUT, detail = "连接或读取超时")
            is UnknownHostException, is ConnectException, is NoRouteToHostException ->
                HttpErrorInfo(UpdateErrorKind.OFFLINE, detail = "无法连接（${e.javaClass.simpleName}）")
            is UpdateResponseTooLargeException -> HttpErrorInfo(
                kind = if (channel == UpdateChannel.PAGES) UpdateErrorKind.LIST_UNAVAILABLE else UpdateErrorKind.PARSE,
                detail = if (channel == UpdateChannel.PAGES) "清单超过 ${e.limitBytes} 字节上限" else "响应超过 ${e.limitBytes} 字节上限",
            )
            is UpdateDataException, is SerializationException, is IllegalArgumentException ->
                HttpErrorInfo(UpdateErrorKind.PARSE, detail = "数据格式异常（${e.javaClass.simpleName}）")
            is IOException -> HttpErrorInfo(UpdateErrorKind.OFFLINE, detail = "网络连接中断（${e.javaClass.simpleName}）")
            else -> HttpErrorInfo(UpdateErrorKind.OTHER, detail = "未知异常（${e.javaClass.simpleName}）")
        }
    }

    private fun isCausedBySsl(e: Throwable): Boolean {
        var cur: Throwable? = e
        var depth = 0
        while (cur != null && depth < 6) {
            if (cur is SSLException) return true
            cur = cur.cause
            depth++
        }
        return false
    }
}

private enum class PrimaryVerdict { SAME, NEWER, CONFLICT, STALE }

private sealed interface ChannelOutcome {
    data class Candidate(val candidate: ReleaseCandidate) : ChannelOutcome
    data class Failed(val failure: ChannelFailure) : ChannelOutcome
}

private data class FetchResult(val outcome: ChannelOutcome, val state: StoredChannelState)

/**
 * 3.1 双渠道检查状态机（纯 JVM）：
 *  - 每轮最多访问 Pages 与 API 各一次；Pages 成功时 API 请求数为 0；
 *  - 总预算 10 秒（Pages 4 秒、API 6 秒，切换只用剩余时间）；
 *  - 每轮仅在首次真正发出请求时记录一次「最近尝试」；
 *  - 有效结果与成功时间一起写入；失败 / 取消 / 404 / 解析错误 / 冲突不改写；
 *  - 各渠道的 304 验证缓存与限流状态分开持久化。
 */
class UpdateEngine(
    private val transport: UpdateTransport,
    private val storage: UpdateStorage,
    private val clock: UpdateClock = SystemUpdateClock,
) {
    /** 启动或界面重建时从本机缓存恢复（仅用本机已校验内容，不联网）。 */
    fun restore(installed: InstalledVersion): UpdateState {
        val lastTry = storage.lastTryAt
        val lastSuccess = storage.lastSuccessAt
        val cached = UpdateProtocol.sanitizeCached(storage.cachedRelease(), lastSuccess) ?: return UpdateState.Idle(lastTry, lastSuccess)
        return restoredStateFromCached(cached, installed, lastTry, lastSuccess)
    }

    private fun restoredStateFromCached(
        cached: CachedRelease,
        installed: InstalledVersion,
        lastTryAt: Long,
        lastSuccessAt: Long,
    ): UpdateState {
        val checkedAt = cached.checkedAt.takeIf { it > 0 } ?: lastSuccessAt
        val effectiveSuccess = if (lastSuccessAt > 0) lastSuccessAt else checkedAt
        val source = UpdateSource.fromStored(cached.source)
        val cmp = compareVersion(cached.latestVersion, installed.compareName)
        return if (cmp > 0) {
            UpdateState.Available(
                currentVersion = installed.versionName,
                latestVersion = cached.latestVersion,
                latestVersionCode = cached.versionCode,
                releaseName = cached.name.ifBlank { cached.tag },
                notes = cached.notes,
                releaseUrl = UpdateEndpoints.releaseUrlForTag(cached.tag),
                publishedAt = cached.publishedAt,
                source = source,
                checkedAt = checkedAt,
                fromCache = true,
                ignored = cached.latestVersion == storage.ignoredVersion,
                lastTryAt = lastTryAt,
                lastSuccessAt = effectiveSuccess,
            )
        } else {
            UpdateState.UpToDate(
                currentVersion = installed.versionName,
                latestVersion = cached.latestVersion,
                latestVersionCode = cached.versionCode,
                source = source,
                checkedAt = checkedAt,
                fromCache = true,
                note = if (cmp < 0) "已安装版本高于当前公开版本（v${cached.latestVersion}）" else null,
                lastTryAt = lastTryAt,
                lastSuccessAt = effectiveSuccess,
            )
        }
    }

    /** 取消后立即展示的状态：保留上次成功结果，不改写最近成功/缓存，也不触发备用请求。 */
    fun canceledState(): UpdateState {
        val lastTry = storage.lastTryAt
        val lastSuccess = storage.lastSuccessAt
        val cached = UpdateProtocol.sanitizeCached(storage.cachedRelease(), lastSuccess)
        return UpdateState.Failed(
            kind = UpdateErrorKind.CANCELED,
            message = "检查已取消，可重新检查。",
            lastCached = cached,
            lastTryAt = lastTry,
            lastSuccessAt = lastSuccess,
        )
    }

    suspend fun runCheck(installed: InstalledVersion): UpdateState {
        val ctx = currentCoroutineContext()
        ctx.ensureActive()
        val start = clock.now()
        val initialLastSuccess = storage.lastSuccessAt
        val cached = UpdateProtocol.sanitizeCached(storage.cachedRelease(), initialLastSuccess)
        var pagesState = storage.channelState(UpdateChannel.PAGES)
        var apiState = storage.channelState(UpdateChannel.API)
        val pagesAllowed = pagesState.limit.allows(start)
        val apiAllowed = apiState.limit.allows(start)

        if (!pagesAllowed && !apiAllowed) {
            val pFail = waitingFailure(UpdateChannel.PAGES, pagesState.limit, start)
            val aFail = waitingFailure(UpdateChannel.API, apiState.limit, start)
            val earliest = listOf(pagesState.limit.nextAllowedAt, apiState.limit.nextAllowedAt)
                .filter { it > start }.minOrNull()
            val phrase = earliestRetryPhrase(pagesState.limit, apiState.limit, start)
            return UpdateState.Failed(
                kind = UpdateErrorKind.WAITING,
                message = "两个渠道都在等待期内，$phrase。",
                primaryFailure = pFail,
                apiFailure = aFail,
                retryAt = earliest,
                bothWaiting = true,
                lastCached = cached,
                lastTryAt = storage.lastTryAt,
                lastSuccessAt = storage.lastSuccessAt,
            )
        }

        var attemptRecorded = false
        fun markAttempt() {
            if (!attemptRecorded) {
                storage.recordAttempt(clock.now())
                attemptRecorded = true
            }
        }
        val deadline = start + UpdateEndpoints.TOTAL_BUDGET_MS
        fun remainingMs(): Int = (deadline - clock.now()).coerceAtMost(UpdateEndpoints.TOTAL_BUDGET_MS.toLong())
            .coerceAtLeast(0L).toInt()

        // ---------- 主渠道：GitHub Pages 静态版本清单 ----------
        val primaryOutcome: ChannelOutcome
        if (pagesAllowed) {
            val timeout = minOf(UpdateEndpoints.PAGES_TIMEOUT_MS, remainingMs())
            if (timeout <= 0) {
                primaryOutcome = ChannelOutcome.Failed(timeoutFailure(UpdateChannel.PAGES))
            } else {
                val result = fetchChannel(UpdateChannel.PAGES, pagesState, timeout, ::markAttempt)
                ctx.ensureActive()
                pagesState = result.state
                storage.saveChannelState(UpdateChannel.PAGES, pagesState)
                primaryOutcome = result.outcome
            }
        } else {
            primaryOutcome = ChannelOutcome.Failed(waitingFailure(UpdateChannel.PAGES, pagesState.limit, start))
        }

        var primaryCandidate: ReleaseCandidate? = null
        var primaryVerdict: PrimaryVerdict? = null
        if (primaryOutcome is ChannelOutcome.Candidate) {
            primaryCandidate = primaryOutcome.candidate
            val verdict = classifyPrimary(primaryCandidate, installed, cached)
            primaryVerdict = verdict
            if (verdict == PrimaryVerdict.SAME || verdict == PrimaryVerdict.NEWER) {
                ctx.ensureActive()
                return successState(primaryCandidate, installed, clock.now())
            }
        }

        // ---------- 备用渠道：GitHub Releases latest ----------
        val apiOutcome: ChannelOutcome
        if (apiAllowed) {
            val timeout = minOf(UpdateEndpoints.API_TIMEOUT_MS, remainingMs())
            if (timeout <= 0) {
                apiOutcome = ChannelOutcome.Failed(
                    timeoutFailure(UpdateChannel.API, detail = "整轮时间预算已用完，未发出备用请求"),
                )
            } else {
                val result = fetchChannel(UpdateChannel.API, apiState, timeout, ::markAttempt)
                ctx.ensureActive()
                apiState = result.state
                storage.saveChannelState(UpdateChannel.API, apiState)
                apiOutcome = result.outcome
            }
        } else {
            apiOutcome = ChannelOutcome.Failed(waitingFailure(UpdateChannel.API, apiState.limit, start))
        }

        ctx.ensureActive()
        val now = clock.now()
        val apiCandidate = (apiOutcome as? ChannelOutcome.Candidate)?.candidate
        val apiFailure = (apiOutcome as? ChannelOutcome.Failed)?.failure
        val primaryFailure = (primaryOutcome as? ChannelOutcome.Failed)?.failure

        if (apiCandidate != null) {
            when (primaryVerdict) {
                PrimaryVerdict.CONFLICT -> {
                    val primary = primaryCandidate!!
                    if (apiCandidate.tag == primary.tag) {
                        val detail = "备用接口返回同一标签 ${apiCandidate.tag}，但缺少 Android versionCode，无法消除冲突"
                        return UpdateState.Failed(
                            kind = UpdateErrorKind.CONFLICT,
                            message = "版本清单与已安装版本信息不一致，备用接口同一版本（${apiCandidate.tag}）缺少版本号，不能绕过核对；请打开官方发布页人工核对。",
                            primaryFailure = conflictFailure(primary, installed, cached),
                            apiFailure = ChannelFailure(
                                channel = UpdateChannel.API,
                                kind = UpdateErrorKind.CONFLICT,
                                message = "备用接口返回同一版本 ${apiCandidate.tag}",
                                detail = detail,
                            ),
                            lastCached = cached,
                            lastTryAt = storage.lastTryAt,
                            lastSuccessAt = storage.lastSuccessAt,
                        )
                    }
                    return evaluateApiAlone(apiCandidate, installed, cached, conflictFailure(primary, installed, cached), now)
                }
                PrimaryVerdict.STALE -> {
                    val primary = primaryCandidate!!
                    if (apiCandidate.versionName == primary.versionName) {
                        // 两个渠道都返回同一个较低的正式版：停止推荐旧缓存，按公开版本处理，绝不降级。
                        val agreed = primary.copy(
                            source = UpdateSource.BOTH.name,
                            notes = primary.notes.ifBlank { apiCandidate.notes },
                            releaseName = primary.releaseName.ifBlank { apiCandidate.releaseName },
                        )
                        return successState(agreed, installed, now)
                    }
                    return evaluateApiAlone(
                        apiCandidate, installed, cached,
                        stalePrimaryFailure(primary, installed, cached), now,
                    )
                }
                null -> return evaluateApiAlone(apiCandidate, installed, cached, primaryFailure, now)
                else -> Unit // SAME / NEWER 已提前返回
            }
        }

        // ---------- 没有可用的新数据：组合失败 / 冲突 / 拖旧提示 ----------
        if (primaryVerdict == PrimaryVerdict.CONFLICT) {
            val primary = primaryCandidate!!
            val pf = conflictFailure(primary, installed, cached)
            val af = apiFailure ?: genericFailure(UpdateChannel.API, UpdateErrorKind.OTHER, "备用接口未返回可用结果")
            return UpdateState.Failed(
                kind = UpdateErrorKind.CONFLICT,
                message = "版本清单与已安装版本信息不一致；${af.message}，无法通过备用接口核对，请打开官方发布页人工核对。",
                primaryFailure = pf,
                apiFailure = af,
                retryAt = futureRetryAt(af, now),
                lastCached = cached,
                lastTryAt = storage.lastTryAt,
                lastSuccessAt = storage.lastSuccessAt,
            )
        }
        if (primaryVerdict == PrimaryVerdict.STALE) {
            val primary = primaryCandidate!!
            val pf = stalePrimaryFailure(primary, installed, cached)
            val af = apiFailure ?: genericFailure(UpdateChannel.API, UpdateErrorKind.OTHER, "备用接口未返回可用结果")
            return UpdateState.Failed(
                kind = UpdateErrorKind.STALE,
                message = "版本信息可能尚未同步：版本清单查到 v${primary.versionName}，低于已安装或上次确认的版本；${af.message}。已保留上次结果，可打开官方发布页核对。",
                primaryFailure = pf,
                apiFailure = af,
                retryAt = futureRetryAt(af, now),
                lastCached = cached,
                lastTryAt = storage.lastTryAt,
                lastSuccessAt = storage.lastSuccessAt,
            )
        }

        val pf = primaryFailure ?: genericFailure(UpdateChannel.PAGES, UpdateErrorKind.OTHER, "版本清单未返回可用结果")
        val af = apiFailure ?: genericFailure(UpdateChannel.API, UpdateErrorKind.OTHER, "备用接口未返回可用结果")
        return combinedFailure(pf, af, cached, now)
    }

    // ---------- 渠道读取 ----------

    private fun fetchChannel(
        channel: UpdateChannel,
        state: StoredChannelState,
        timeoutMs: Int,
        markAttempt: () -> Unit,
    ): FetchResult {
        val url = if (channel == UpdateChannel.PAGES) UpdateEndpoints.PAGES_URL else UpdateEndpoints.API_URL
        val accept = if (channel == UpdateChannel.PAGES) "application/json" else "application/vnd.github+json"
        val maxBytes = if (channel == UpdateChannel.PAGES) UpdateEndpoints.MAX_MANIFEST_BYTES else UpdateEndpoints.MAX_API_BYTES
        val http = state.http
        val cacheUsable = http.usableFor(url)
        val sendEtag = if (cacheUsable) http.etag.takeIf { it.isNotBlank() } else null
        val sendLastModified = if (cacheUsable) http.lastModified.takeIf { it.isNotBlank() } else null
        val sentValidators = sendEtag != null || sendLastModified != null

        markAttempt()
        val response = try {
            transport.get(url, accept, sendEtag, sendLastModified, timeoutMs, maxBytes)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            val info = UpdateErrorClassifier.classifyThrowable(e, channel, clock.now())
            return failureResult(channel, info, state, clock.now())
        }

        val now = clock.now()
        val code = response.code
        when {
            code == 304 -> {
                if (sentValidators && cacheUsable) {
                    val candidate = http.candidate!!
                    val newHttp = http.copy(
                        etag = response.headers.updateHeader("etag") ?: http.etag,
                        lastModified = response.headers.updateHeader("last-modified") ?: http.lastModified,
                    )
                    val newState = StoredChannelState(newHttp, successLimit(channel, response.headers, now))
                    return FetchResult(ChannelOutcome.Candidate(candidate), newState)
                }
                val kind = if (channel == UpdateChannel.PAGES) UpdateErrorKind.LIST_UNAVAILABLE else UpdateErrorKind.PARSE
                val failure = ChannelFailure(
                    channel = channel,
                    kind = kind,
                    message = if (channel == UpdateChannel.PAGES) "版本清单不可用" else "备用接口返回数据格式异常",
                    detail = "HTTP 304 但没有同渠道、同地址且与本机内容匹配的验证缓存",
                    statusCode = 304,
                )
                return FetchResult(ChannelOutcome.Failed(failure), state)
            }
            code in 200..299 -> {
                val body = response.body
                val bodyBytes = body.toByteArray(Charsets.UTF_8).size
                if (bodyBytes > maxBytes || bodyBytes == 0) {
                    val kind = if (channel == UpdateChannel.PAGES) UpdateErrorKind.LIST_UNAVAILABLE else UpdateErrorKind.PARSE
                    val msg = if (bodyBytes > maxBytes) "超过大小上限" else "空内容"
                    val failure = ChannelFailure(
                        channel = channel,
                        kind = kind,
                        message = if (channel == UpdateChannel.PAGES) "版本清单不可用" else "备用接口返回数据格式异常",
                        detail = if (bodyBytes > maxBytes) "$msg（$bodyBytes / $maxBytes 字节）" else "空内容",
                        statusCode = code,
                    )
                    val newLimit = if (channel == UpdateChannel.API) successLimit(channel, response.headers, now) else state.limit
                    return FetchResult(ChannelOutcome.Failed(failure), state.copy(limit = newLimit))
                }
                if (channel == UpdateChannel.PAGES) {
                    when (val parsed = UpdateProtocol.parseManifest(body)) {
                        is UpdateProtocol.ManifestParse.Ok -> {
                            val newHttp = ChannelHttpCache(
                                url = url,
                                etag = response.headers.updateHeader("etag") ?: "",
                                lastModified = response.headers.updateHeader("last-modified") ?: "",
                                candidate = parsed.candidate,
                            )
                            return FetchResult(
                                ChannelOutcome.Candidate(parsed.candidate),
                                StoredChannelState(newHttp, ChannelLimit()),
                            )
                        }
                        is UpdateProtocol.ManifestParse.Invalid -> {
                            val failure = ChannelFailure(
                                channel = channel,
                                kind = UpdateErrorKind.LIST_UNAVAILABLE,
                                message = "版本清单不可用",
                                detail = "HTTP $code · ${parsed.reason}",
                                statusCode = code,
                            )
                            return FetchResult(ChannelOutcome.Failed(failure), state)
                        }
                    }
                } else {
                    when (val parsed = UpdateProtocol.parseApi(body)) {
                        is UpdateProtocol.ApiParse.Ok -> {
                            val newHttp = ChannelHttpCache(
                                url = url,
                                etag = response.headers.updateHeader("etag") ?: "",
                                lastModified = response.headers.updateHeader("last-modified") ?: "",
                                candidate = parsed.candidate,
                            )
                            val limit = successLimit(channel, response.headers, now)
                            return FetchResult(
                                ChannelOutcome.Candidate(parsed.candidate),
                                StoredChannelState(newHttp, limit),
                            )
                        }
                        is UpdateProtocol.ApiParse.MissingApk -> {
                            val failure = ChannelFailure(
                                channel = channel,
                                kind = UpdateErrorKind.APK_UNAVAILABLE,
                                message = "正式安装包暂不可用，可打开官方发布页核对",
                                detail = "HTTP $code · 缺少匹配的 mancang-v${parsed.versionName}.apk 附件",
                                statusCode = code,
                            )
                            return FetchResult(
                                ChannelOutcome.Failed(failure),
                                state.copy(limit = successLimit(channel, response.headers, now)),
                            )
                        }
                        is UpdateProtocol.ApiParse.Invalid -> {
                            val failure = ChannelFailure(
                                channel = channel,
                                kind = UpdateErrorKind.PARSE,
                                message = "备用接口返回数据格式异常",
                                detail = "HTTP $code · ${parsed.reason}",
                                statusCode = code,
                            )
                            return FetchResult(
                                ChannelOutcome.Failed(failure),
                                state.copy(limit = successLimit(channel, response.headers, now)),
                            )
                        }
                    }
                }
            }
            else -> {
                val info = UpdateErrorClassifier.classifyHttp(code, response.headers, response.body, channel, now)
                return failureResult(channel, info, state, now)
            }
        }
    }

    /** 200/304 的成功响应：清除旧限流计数；API 若恰好用完最后额度则记录下次允许访问时间（先完成本次成功）。 */
    private fun successLimit(channel: UpdateChannel, headers: Map<String, String>, now: Long): ChannelLimit {
        if (channel == UpdateChannel.PAGES) return ChannelLimit()
        val remaining = headers.updateHeader("x-ratelimit-remaining")
        if (remaining == "0") {
            val reset = UpdateRetryPolicy.resetAt(headers, now)
            if (reset != null && reset.at > now) {
                return ChannelLimit(
                    nextAllowedAt = reset.at,
                    consecutive = 0,
                    retryKind = reset.kind,
                    retrySeconds = reset.seconds,
                )
            }
        }
        return ChannelLimit()
    }

    private fun failureResult(
        channel: UpdateChannel,
        info: HttpErrorInfo,
        state: StoredChannelState,
        now: Long,
    ): FetchResult {
        val existing = state.limit
        var newLimit = existing
        var retryAt: Long? = null
        var retryKind = RetryKind.NONE
        var retrySeconds: Long? = null

        if (info.kind == UpdateErrorKind.RATE_LIMIT) {
            val count = existing.consecutive + 1
            val server = info.serverWait?.takeIf { it.at > now }
            if (server != null) {
                retryAt = server.at
                retryKind = server.kind
                retrySeconds = server.seconds
            } else {
                val sec = UpdateRetryPolicy.backoffSeconds(count)
                retryAt = safeAdd(now, sec * 1000L) ?: now
                retryKind = RetryKind.LOCAL_BACKOFF
                retrySeconds = sec
            }
            newLimit = ChannelLimit(
                nextAllowedAt = retryAt,
                consecutive = count,
                retryKind = retryKind,
                retrySeconds = retrySeconds ?: 0L,
            )
        } else if (info.kind == UpdateErrorKind.FORBIDDEN) {
            val server = info.serverWait?.takeIf { it.at > now }
            if (server != null) {
                retryAt = server.at
                retryKind = server.kind
                retrySeconds = server.seconds
                newLimit = existing.copy(
                    nextAllowedAt = server.at,
                    retryKind = server.kind,
                    retrySeconds = server.seconds,
                )
            }
        }

        val message = failureMessage(channel, info.kind, retryAt, retryKind, retrySeconds, now)
        val failure = ChannelFailure(
            channel = channel,
            kind = info.kind,
            message = message,
            detail = info.detail.ifBlank { info.kind.name },
            statusCode = info.statusCode,
            retryAt = retryAt,
            retryKind = retryKind,
            retrySeconds = retrySeconds,
        )
        return FetchResult(ChannelOutcome.Failed(failure), state.copy(limit = newLimit))
    }

    // ---------- 判定与状态构造 ----------

    private fun compareVersion(candidate: String, current: String): Int =
        VersionCompare.compareStable(candidate, current) ?: VersionCompare.compare(candidate, current)

    private fun classifyPrimary(
        candidate: ReleaseCandidate,
        installed: InstalledVersion,
        cached: CachedRelease?,
    ): PrimaryVerdict {
        val code = candidate.versionCode ?: return PrimaryVerdict.CONFLICT
        val nameCmp = compareVersion(candidate.versionName, installed.compareName)
        val codeCmp = code.toLong().compareTo(installed.versionCode)
        val cachedNewer = cached != null && compareVersion(cached.latestVersion, candidate.versionName) > 0
        return when {
            nameCmp == 0 && codeCmp == 0 -> if (cachedNewer) PrimaryVerdict.STALE else PrimaryVerdict.SAME
            nameCmp > 0 && codeCmp > 0 -> if (cachedNewer) PrimaryVerdict.STALE else PrimaryVerdict.NEWER
            nameCmp < 0 && codeCmp < 0 -> PrimaryVerdict.STALE
            else -> PrimaryVerdict.CONFLICT
        }
    }

    private fun evaluateApiAlone(
        api: ReleaseCandidate,
        installed: InstalledVersion,
        cached: CachedRelease?,
        primaryFailure: ChannelFailure?,
        now: Long,
    ): UpdateState {
        val cmpInstalled = compareVersion(api.versionName, installed.compareName)
        val cmpCached = cached?.let { compareVersion(api.versionName, it.latestVersion) }
        if (cmpInstalled > 0) {
            if (cmpCached != null && cmpCached < 0) {
                return staleState(api.versionName, installed, cached, primaryFailure, staleApiFailure(api, installed, cached), now)
            }
            return successState(api, installed, now)
        }
        if (cmpInstalled == 0) {
            if (cmpCached != null && cmpCached < 0) {
                return staleState(api.versionName, installed, cached, primaryFailure, staleApiFailure(api, installed, cached), now)
            }
            return successState(api, installed, now)
        }
        return staleState(api.versionName, installed, cached, primaryFailure, staleApiFailure(api, installed, cached), now)
    }

    private fun successState(candidate: ReleaseCandidate, installed: InstalledVersion, now: Long): UpdateState {
        val cached = candidate.toCached(now)
        storage.saveCheckSuccess(cached, now)
        val lastTry = storage.lastTryAt
        val source = UpdateSource.fromStored(candidate.source)
        val releaseUrl = UpdateEndpoints.releaseUrlForTag(candidate.tag)
        val cmp = compareVersion(candidate.versionName, installed.compareName)
        return if (cmp > 0) {
            UpdateState.Available(
                currentVersion = installed.versionName,
                latestVersion = candidate.versionName,
                latestVersionCode = candidate.versionCode,
                releaseName = candidate.releaseName.ifBlank { candidate.tag },
                notes = candidate.notes,
                releaseUrl = releaseUrl,
                publishedAt = candidate.publishedAt,
                source = source,
                checkedAt = now,
                fromCache = false,
                ignored = candidate.versionName == storage.ignoredVersion,
                lastTryAt = lastTry,
                lastSuccessAt = now,
            )
        } else {
            UpdateState.UpToDate(
                currentVersion = installed.versionName,
                latestVersion = candidate.versionName,
                latestVersionCode = candidate.versionCode,
                source = source,
                checkedAt = now,
                fromCache = false,
                note = if (cmp < 0) "已安装版本高于当前公开版本（v${candidate.versionName}）" else null,
                lastTryAt = lastTry,
                lastSuccessAt = now,
            )
        }
    }

    private fun staleState(
        foundVersion: String,
        installed: InstalledVersion,
        cached: CachedRelease?,
        primaryFailure: ChannelFailure?,
        apiFailure: ChannelFailure?,
        now: Long,
    ): UpdateState {
        val reasons = ArrayList<String>()
        if (compareVersion(foundVersion, installed.compareName) < 0) reasons += "已安装的 v${installed.versionName}"
        if (cached != null && compareVersion(foundVersion, cached.latestVersion) < 0) reasons += "上次确认的 v${cached.latestVersion}"
        val baseline = if (reasons.isEmpty()) "已安装或上次确认的版本" else reasons.joinToString("、")
        return UpdateState.Failed(
            kind = UpdateErrorKind.STALE,
            message = "版本信息可能尚未同步：本次查到 v$foundVersion，低于$baseline，未降级也未覆盖较新结果，请打开官方发布页核对。",
            primaryFailure = primaryFailure,
            apiFailure = apiFailure,
            retryAt = null,
            lastCached = cached,
            lastTryAt = storage.lastTryAt,
            lastSuccessAt = storage.lastSuccessAt,
        )
    }

    private fun combinedFailure(
        primaryFailure: ChannelFailure,
        apiFailure: ChannelFailure,
        cached: CachedRelease?,
        now: Long,
    ): UpdateState {
        val message = if (primaryFailure.skipped) {
            "${apiFailure.message}，${primaryFailure.message}。"
        } else {
            "${primaryFailure.message}，${apiFailure.message}。"
        }
        val retryAt = listOfNotNull(primaryFailure.retryAt, apiFailure.retryAt)
            .filter { it > now }.minOrNull()
        val kind = when {
            !apiFailure.skipped -> apiFailure.kind
            primaryFailure.skipped -> UpdateErrorKind.WAITING
            else -> primaryFailure.kind
        }
        return UpdateState.Failed(
            kind = kind,
            message = message,
            primaryFailure = primaryFailure,
            apiFailure = apiFailure,
            retryAt = retryAt,
            bothWaiting = false,
            lastCached = cached,
            lastTryAt = storage.lastTryAt,
            lastSuccessAt = storage.lastSuccessAt,
        )
    }

    private fun conflictFailure(
        primary: ReleaseCandidate,
        installed: InstalledVersion,
        cached: CachedRelease?,
    ): ChannelFailure {
        val detail = buildString {
            append("版本清单 v${primary.versionName}（versionCode ${primary.versionCode}）")
            append("；已安装 v${installed.compareName}（versionCode ${installed.versionCode}）")
            if (cached != null) append("；上次确认 v${cached.latestVersion}")
        }
        return ChannelFailure(
            channel = UpdateChannel.PAGES,
            kind = UpdateErrorKind.CONFLICT,
            message = "版本清单版本信息与已安装版本不一致",
            detail = detail,
        )
    }

    private fun stalePrimaryFailure(
        primary: ReleaseCandidate,
        installed: InstalledVersion,
        cached: CachedRelease?,
    ): ChannelFailure {
        val detail = buildString {
            append("版本清单 v${primary.versionName}（versionCode ${primary.versionCode}）")
            append("；已安装 v${installed.compareName}（versionCode ${installed.versionCode}）")
            if (cached != null) append("；上次确认 v${cached.latestVersion}")
        }
        return ChannelFailure(
            channel = UpdateChannel.PAGES,
            kind = UpdateErrorKind.STALE,
            message = "版本清单查到 v${primary.versionName}，低于已安装或上次确认的版本",
            detail = detail,
        )
    }

    private fun staleApiFailure(
        api: ReleaseCandidate,
        installed: InstalledVersion,
        cached: CachedRelease?,
    ): ChannelFailure {
        val detail = buildString {
            append("备用接口 v${api.versionName}")
            append("；已安装 v${installed.compareName}")
            if (cached != null) append("；上次确认 v${cached.latestVersion}")
        }
        return ChannelFailure(
            channel = UpdateChannel.API,
            kind = UpdateErrorKind.STALE,
            message = "备用接口查到 v${api.versionName}，低于已安装或上次确认的版本",
            detail = detail,
        )
    }

    private fun genericFailure(channel: UpdateChannel, kind: UpdateErrorKind, message: String): ChannelFailure =
        ChannelFailure(channel, kind, message, detail = kind.name)

    private fun futureRetryAt(failure: ChannelFailure, now: Long): Long? =
        failure.retryAt?.takeIf { it > now }

    // ---------- 提示语 ----------

    private fun retryPhrase(retryAt: Long?, retryKind: RetryKind, retrySeconds: Long?, now: Long): String {
        return if (retryKind == RetryKind.LOCAL_BACKOFF && retryAt != null) {
            val sec = retrySeconds ?: ceil((retryAt - now).coerceAtLeast(1L) / 1000.0).toLong()
            val minutes = ((sec + 59) / 60).coerceAtLeast(1)
            "建议 $minutes 分钟后重试"
        } else if (retryAt != null) {
            "预计${UpdateRetryTime.format(retryAt, now)} 后可重试"
        } else {
            "请稍后重试"
        }
    }

    private fun failureMessage(
        channel: UpdateChannel,
        kind: UpdateErrorKind,
        retryAt: Long?,
        retryKind: RetryKind,
        retrySeconds: Long?,
        now: Long,
    ): String {
        val prefix = if (channel == UpdateChannel.PAGES) "版本清单" else "备用接口"
        return when (kind) {
            UpdateErrorKind.RATE_LIMIT -> {
                val phrase = retryPhrase(retryAt, retryKind, retrySeconds, now)
                if (channel == UpdateChannel.PAGES) "版本清单请求受到限制，$phrase" else "备用接口$phrase"
            }
            UpdateErrorKind.FORBIDDEN -> if (channel == UpdateChannel.PAGES) {
                "版本清单服务拒绝了访问，可打开官方发布页查看"
            } else {
                "备用接口访问被拒绝，可打开官方发布页查看"
            }
            UpdateErrorKind.LIST_UNAVAILABLE -> "版本清单不可用"
            UpdateErrorKind.NOT_FOUND -> "备用接口没有取得可用的正式发布信息（HTTP 404）"
            UpdateErrorKind.APK_UNAVAILABLE -> "正式安装包暂不可用，可打开官方发布页核对"
            UpdateErrorKind.TIMEOUT -> "${prefix}请求超时"
            UpdateErrorKind.OFFLINE -> "${prefix}网络连接失败"
            UpdateErrorKind.SECURITY -> "${prefix}安全连接失败"
            UpdateErrorKind.REDIRECT -> "${prefix}地址发生异常跳转，已停止访问"
            UpdateErrorKind.SERVICE -> "${prefix}服务暂时不可用"
            UpdateErrorKind.PARSE -> if (channel == UpdateChannel.PAGES) "版本清单数据格式异常" else "备用接口返回数据格式异常"
            UpdateErrorKind.CONFLICT -> "${prefix}版本信息不一致"
            UpdateErrorKind.STALE -> "${prefix}返回版本低于已安装或上次确认的版本"
            UpdateErrorKind.CANCELED -> "检查已取消"
            UpdateErrorKind.WAITING -> "${prefix}正在等待重试时间"
            UpdateErrorKind.OTHER -> "${prefix}检查失败，可稍后重试"
        }
    }

    private fun waitingFailure(channel: UpdateChannel, limit: ChannelLimit, now: Long): ChannelFailure {
        val phrase = retryPhrase(
            limit.nextAllowedAt.takeIf { it > now },
            limit.retryKind,
            limit.retrySeconds.takeIf { it > 0 },
            now,
        )
        val message = if (channel == UpdateChannel.PAGES) "版本清单请求受到限制，$phrase" else "备用接口$phrase"
        return ChannelFailure(
            channel = channel,
            kind = UpdateErrorKind.RATE_LIMIT,
            message = message,
            detail = "仍在等待期内，本次未发出请求（连续限流 ${limit.consecutive} 次）",
            retryAt = limit.nextAllowedAt.takeIf { it > now },
            retryKind = limit.retryKind,
            retrySeconds = limit.retrySeconds.takeIf { it > 0 },
            skipped = true,
        )
    }

    private fun earliestRetryPhrase(pLimit: ChannelLimit, aLimit: ChannelLimit, now: Long): String {
        val candidates = listOf(
            UpdateChannel.PAGES to pLimit,
            UpdateChannel.API to aLimit,
        ).filter { it.second.nextAllowedAt > now }.sortedBy { it.second.nextAllowedAt }
        val (_, limit) = candidates.firstOrNull() ?: return "请稍后重试"
        val phrase = retryPhrase(limit.nextAllowedAt, limit.retryKind, limit.retrySeconds, now)
        return if (limit.retryKind == RetryKind.LOCAL_BACKOFF) phrase else "最早$phrase"
    }

    private fun timeoutFailure(channel: UpdateChannel, detail: String = "连接或读取超时"): ChannelFailure {
        val prefix = if (channel == UpdateChannel.PAGES) "版本清单" else "备用接口"
        return ChannelFailure(
            channel = channel,
            kind = UpdateErrorKind.TIMEOUT,
            message = "${prefix}请求超时",
            detail = detail,
        )
    }

    private fun safeAdd(now: Long, delta: Long): Long? {
        if (delta <= 0) return null
        val r = now + delta
        return if (r < now) null else r
    }
}