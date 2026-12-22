package com.mancang.shelf.data

import kotlinx.serialization.Serializable

/** 更新检查使用的固定入口与限制。全部为 HTTPS，不接受运行时拼接的来源。 */
object UpdateEndpoints {
    const val PAGES_URL = "https://qyl123665408.github.io/mancang/version.json"
    const val API_URL = "https://api.github.com/repos/qyl123665408/mancang/releases/latest"
    const val RELEASES_PAGE = "https://github.com/qyl123665408/mancang/releases"
    private const val RELEASE_TAG_BASE = "https://github.com/qyl123665408/mancang/releases/tag/"
    const val MAX_MANIFEST_BYTES = 64 * 1024
    const val MAX_API_BYTES = 1024 * 1024
    const val PAGES_TIMEOUT_MS = 4_000
    const val API_TIMEOUT_MS = 6_000
    const val TOTAL_BUDGET_MS = 10_000
    const val MANUAL_DEBOUNCE_MS = 30_000L
    const val MAX_NOTES_CHARS = 2_000

    /** 只从校验通过的稳定标签构造正式发布页地址；其他情况退回固定发布页。 */
    fun releaseUrlForTag(tag: String): String =
        if (VersionCompare.isValidStableTag(tag)) RELEASE_TAG_BASE + tag else RELEASES_PAGE

    fun allowedUrls(): Set<String> = setOf(PAGES_URL, API_URL)
}

/** 严格稳定版本号：三个不带前导零、最多 9 位的十进制整数（防止溢出与超大数字）。 */
data class StableVersion(val major: Int, val minor: Int, val patch: Int) : Comparable<StableVersion> {
    override fun compareTo(other: StableVersion): Int {
        if (major != other.major) return if (major > other.major) 1 else -1
        if (minor != other.minor) return if (minor > other.minor) 1 else -1
        if (patch != other.patch) return if (patch > other.patch) 1 else -1
        return 0
    }

    override fun toString(): String = "$major.$minor.$patch"
}

object VersionCompare {
    private val STABLE_VERSION = Regex("^(0|[1-9][0-9]{0,8})\\.(0|[1-9][0-9]{0,8})\\.(0|[1-9][0-9]{0,8})$")

    /** 宽松解析：供旧测试与兼容旧缓存使用（去掉 v 前缀与预发布后缀，非法段按 0）。 */
    fun parts(version: String): List<Int> =
        version.trim().removePrefix("v").removePrefix("V").substringBefore('-').substringBefore('+')
            .split('.').map { it.toIntOrNull() ?: 0 }

    /** 严格解析稳定版本号（X.Y.Z，每段 0..999999999 且无前导零）；非法返回 null。 */
    fun parseStable(version: String): StableVersion? {
        val m = STABLE_VERSION.matchEntire(version) ?: return null
        val major = m.groupValues[1].toIntOrNull() ?: return null
        val minor = m.groupValues[2].toIntOrNull() ?: return null
        val patch = m.groupValues[3].toIntOrNull() ?: return null
        return StableVersion(major, minor, patch)
    }

    fun isValidStableVersion(version: String): Boolean = parseStable(version) != null

    fun isValidStableTag(tag: String): Boolean =
        tag.startsWith("v") && isValidStableVersion(tag.removePrefix("v"))

    /** 标签与版本名必须同时合法且一致（tag == "v" + versionName）。 */
    fun isValidStableTag(tag: String, versionName: String): Boolean =
        isValidStableVersion(versionName) && tag == "v$versionName"

    /** 严格要求两段都是合法稳定版本；任一非法返回 null。 */
    fun compareStable(a: String, b: String): Int? {
        val x = parseStable(a) ?: return null
        val y = parseStable(b) ?: return null
        return x.compareTo(y)
    }

    /** 宽松比较（兼容旧调用）：返回负数 / 0 / 正数，分别表示 a 比 b 旧 / 相同 / 新。 */
    fun compare(a: String, b: String): Int {
        val x = parts(a)
        val y = parts(b)
        val n = maxOf(x.size, y.size)
        for (i in 0 until n) {
            val d = x.getOrElse(i) { 0 } - y.getOrElse(i) { 0 }
            if (d != 0) return if (d > 0) 1 else -1
        }
        return 0
    }

    fun isNewer(candidate: String, current: String): Boolean = compare(candidate, current) > 0
}

/** 本机实际安装版本（从 PackageManager 读取，不写死）。versionCode 为 Android 的 longVersionCode。 */
data class InstalledVersion(val versionName: String, val versionCode: Long) {
    /** 用于版本名比较的稳定名：本机正式版为 X.Y.Z；调试包后缀等按 '-' 前部分宽松取。 */
    val compareName: String get() = versionName.trim().removePrefix("v").substringBefore('-').substringBefore('+')
}

enum class UpdateChannel(val label: String) {
    PAGES("版本清单"),
    API("备用接口"),
}

enum class UpdateSource(val label: String) {
    PAGES("版本清单"),
    API("备用接口"),
    BOTH("版本清单 + 备用接口"),
    CACHE("上次检查结果");

    companion object {
        fun fromStored(value: String): UpdateSource = when (value.uppercase()) {
            "PAGES" -> PAGES
            "API" -> API
            "BOTH" -> BOTH
            else -> CACHE
        }
    }
}

enum class UpdateErrorKind {
    OFFLINE,
    TIMEOUT,
    RATE_LIMIT,
    FORBIDDEN,
    LIST_UNAVAILABLE,
    NOT_FOUND,
    SERVICE,
    PARSE,
    SECURITY,
    REDIRECT,
    CONFLICT,
    APK_UNAVAILABLE,
    STALE,
    CANCELED,
    WAITING,
    OTHER,
}

@Serializable
enum class RetryKind { NONE, SERVER_RESET, RETRY_AFTER, LOCAL_BACKOFF }

/** 备用 API 返回的正式版候选（versionCode 为空，因为 Releases latest 不提供 Android versionCode）。 */
@Serializable
data class ReleaseCandidate(
    val versionName: String,
    val versionCode: Int? = null,
    val tag: String,
    val publishedAt: String,
    val notes: String = "",
    val source: String = "API",
    val releaseName: String = "",
) {
    fun toCached(checkedAt: Long): CachedRelease = CachedRelease(
        tag = tag,
        name = releaseName,
        notes = notes.take(UpdateEndpoints.MAX_NOTES_CHARS),
        url = UpdateEndpoints.releaseUrlForTag(tag),
        publishedAt = publishedAt,
        versionName = versionName,
        versionCode = versionCode,
        source = source,
        checkedAt = checkedAt,
    )
}

/** 最近一次有效检查结果（标签、名称、摘要、校验过的来源与版本号一起保存）。 */
@Serializable
data class CachedRelease(
    val tag: String = "",
    val name: String = "",
    val notes: String = "",
    val url: String = "",
    val publishedAt: String = "",
    val versionName: String = "",
    val versionCode: Int? = null,
    val source: String = "",
    val checkedAt: Long = 0L,
) {
    val latestVersion: String get() = versionName.ifBlank { tag.removePrefix("v").removePrefix("V") }
    val valid: Boolean get() = VersionCompare.isValidStableTag(tag, latestVersion)
}

/** 每个渠道独立保存的最后一次可复用校验标记与已校验内容（仅同渠道、同地址、带对应验证标记的 304 才能复用）。 */
@Serializable
data class ChannelHttpCache(
    val url: String = "",
    val etag: String = "",
    val lastModified: String = "",
    val candidate: ReleaseCandidate? = null,
) {
    fun usableFor(url: String): Boolean =
        url == this.url && candidate != null && VersionCompare.isValidStableTag(candidate.tag, candidate.versionName)
}

/** 每个渠道独立保存的下次可请求时间与连续限流次数（应用重启仍生效）。 */
@Serializable
data class ChannelLimit(
    val nextAllowedAt: Long = 0L,
    val consecutive: Int = 0,
    val retryKind: RetryKind = RetryKind.NONE,
    val retrySeconds: Long = 0L,
) {
    fun allows(now: Long): Boolean = nextAllowedAt <= now
}

@Serializable
data class StoredChannelState(
    val http: ChannelHttpCache = ChannelHttpCache(),
    val limit: ChannelLimit = ChannelLimit(),
)

/** 失败渠道的用户可见说明 + 技术细节（不保存或展示原始响应正文/网页源码）。 */
data class ChannelFailure(
    val channel: UpdateChannel,
    val kind: UpdateErrorKind,
    /** 用户可读短句，例如「版本清单请求超时」「备用接口预计今天 14:23 后可重试」。 */
    val message: String,
    /** 查看原因里的技术细节，例如「HTTP 403 · X-RateLimit-Remaining=0」。 */
    val detail: String = "",
    val statusCode: Int? = null,
    val retryAt: Long? = null,
    val retryKind: RetryKind = RetryKind.NONE,
    val retrySeconds: Long? = null,
    /** 因仍在等待期而跳过，本次未发出网络请求。 */
    val skipped: Boolean = false,
)

sealed interface UpdateState {
    val lastTryAt: Long
    val lastSuccessAt: Long

    data class Idle(
        override val lastTryAt: Long = 0L,
        override val lastSuccessAt: Long = 0L,
    ) : UpdateState

    data class Checking(
        override val lastTryAt: Long = 0L,
        override val lastSuccessAt: Long = 0L,
    ) : UpdateState

    data class UpToDate(
        val currentVersion: String,
        val latestVersion: String,
        val latestVersionCode: Int? = null,
        val source: UpdateSource = UpdateSource.CACHE,
        val checkedAt: Long = 0L,
        /** true 表示本次启动后仅从本机缓存恢复，尚未联网检查。 */
        val fromCache: Boolean = false,
        val note: String? = null,
        override val lastTryAt: Long = checkedAt,
        override val lastSuccessAt: Long = checkedAt,
    ) : UpdateState

    data class Available(
        val currentVersion: String,
        val latestVersion: String,
        val latestVersionCode: Int? = null,
        val releaseName: String = "",
        val notes: String = "",
        val releaseUrl: String,
        val publishedAt: String = "",
        val source: UpdateSource = UpdateSource.CACHE,
        val checkedAt: Long = 0L,
        val fromCache: Boolean = false,
        /** 用户是否已忽略该版本（「我的」不再提示，本页和发布页仍可查看） */
        val ignored: Boolean = false,
        override val lastTryAt: Long = checkedAt,
        override val lastSuccessAt: Long = checkedAt,
    ) : UpdateState

    data class Failed(
        val kind: UpdateErrorKind,
        val message: String,
        val primaryFailure: ChannelFailure? = null,
        val apiFailure: ChannelFailure? = null,
        /** 最早可以重新尝试任一可用渠道的时间（用于界面提示与检查）。 */
        val retryAt: Long? = null,
        /** 两个渠道都在等待期，本次没有发出任何网络请求。 */
        val bothWaiting: Boolean = false,
        /** 最近一次有效结果（失败时保留，界面标明「上次成功检查」）。 */
        val lastCached: CachedRelease? = null,
        override val lastTryAt: Long = 0L,
        override val lastSuccessAt: Long = 0L,
    ) : UpdateState
}

class HttpStatusException(
    val code: Int,
    val headers: Map<String, String> = emptyMap(),
    val bodySnippet: String = "",
) : Exception("HTTP $code")

class UpdateResponseTooLargeException(val limitBytes: Int) : Exception("response exceeds $limitBytes bytes")

/** 一次网络读取的原始响应；3xx 也作为普通响应返回，由引擎拒绝重定向。 */
data class RawHttpResponse(
    val code: Int,
    val headers: Map<String, String> = emptyMap(),
    val body: String = "",
)

interface UpdateTransport {
    /**
     * 同步 GET；只允许 UpdateEndpoints 中的 HTTPS 地址。超时同时约束连接与读取。
     * 由真实实现负责禁止自动重定向、按上限读取并关闭连接。
     */
    fun get(
        url: String,
        accept: String,
        etag: String?,
        lastModified: String?,
        timeoutMs: Int,
        maxBytes: Int,
    ): RawHttpResponse
}

interface UpdateClock {
    fun now(): Long
}

object SystemUpdateClock : UpdateClock {
    override fun now(): Long = System.currentTimeMillis()
}

/** SharedPreferences 适配与测试内存实现都遵守的持久化边界。 */
interface UpdateStorage {
    var lastTryAt: Long
    var lastSuccessAt: Long
    var ignoredVersion: String

    fun cachedRelease(): CachedRelease
    /** 有效结果与成功时间一起写入（同一编辑器提交）。 */
    fun saveCheckSuccess(release: CachedRelease, at: Long)

    fun channelState(channel: UpdateChannel): StoredChannelState
    fun saveChannelState(channel: UpdateChannel, state: StoredChannelState)

    /** 仅在真正开始网络请求时写入最近尝试时间（同一轮只写一次）。 */
    fun recordAttempt(at: Long)
}

/** 将时间格式化为用户可读的可重试提示（同一天只显示时间，跨天显示完整日期与时间）。 */
object UpdateRetryTime {
    fun format(retryAt: Long, now: Long, timeZone: java.util.TimeZone = java.util.TimeZone.getDefault()): String {
        val a = java.util.Calendar.getInstance(timeZone).apply { timeInMillis = retryAt }
        val b = java.util.Calendar.getInstance(timeZone).apply { timeInMillis = now }
        val sameYear = a.get(java.util.Calendar.YEAR) == b.get(java.util.Calendar.YEAR)
        val sameDay = sameYear && a.get(java.util.Calendar.DAY_OF_YEAR) == b.get(java.util.Calendar.DAY_OF_YEAR)
        val hh = a.get(java.util.Calendar.HOUR_OF_DAY)
        val mm = a.get(java.util.Calendar.MINUTE)
        val hhmm = String.format(java.util.Locale.US, "%02d:%02d", hh, mm)
        return when {
            sameDay -> "今天 $hhmm"
            sameYear -> "${a.get(java.util.Calendar.MONTH) + 1}月${a.get(java.util.Calendar.DAY_OF_MONTH)}日 $hhmm"
            else -> "${a.get(java.util.Calendar.YEAR)}年${a.get(java.util.Calendar.MONTH) + 1}月${a.get(java.util.Calendar.DAY_OF_MONTH)}日 $hhmm"
        }
    }

    fun localDateTime(millis: Long): String {
        val c = java.util.Calendar.getInstance().apply { timeInMillis = millis }
        return String.format(
            java.util.Locale.US, "%04d-%02d-%02d %02d:%02d",
            c.get(java.util.Calendar.YEAR), c.get(java.util.Calendar.MONTH) + 1, c.get(java.util.Calendar.DAY_OF_MONTH),
            c.get(java.util.Calendar.HOUR_OF_DAY), c.get(java.util.Calendar.MINUTE),
        )
    }

    fun localDate(iso: String): String = try {
        val d = java.time.OffsetDateTime.parse(iso).atZoneSameInstant(java.time.ZoneId.systemDefault())
        "%04d-%02d-%02d".format(d.year, d.monthValue, d.dayOfMonth)
    } catch (e: Exception) {
        iso.take(10)
    }
}