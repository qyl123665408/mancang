package com.mancang.shelf.data

import android.content.Context
import android.content.pm.PackageManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.IOException
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException

/** 版本号比较（语义化版本 major.minor.patch，忽略前缀 v 与 -beta 之类的后缀）。纯函数，便于单元测试。 */
object VersionCompare {
    fun parts(version: String): List<Int> =
        version.trim().removePrefix("v").removePrefix("V").substringBefore('-').substringBefore('+')
            .split('.').map { it.toIntOrNull() ?: 0 }

    /** 返回负数 / 0 / 正数，分别表示 a 比 b 旧 / 相同 / 新。 */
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

/** GitHub Releases API「最新正式版」返回的字段子集。 */
@Serializable
data class GithubRelease(
    val tag_name: String = "",
    val name: String = "",
    val body: String = "",
    val html_url: String = "",
    val published_at: String = "",
    val draft: Boolean = false,
    val prerelease: Boolean = false,
)

/** GitHub 接口返回了非 2xx/404 的状态码（例如 403 匿名限流、5xx）。 */
class HttpStatusException(val code: Int) : Exception("HTTP $code")

/** 2.1：检查更新失败的分类，界面据此给出不同提示（断网 / 超时 / 限流 / 服务异常 / 解析失败 / 其它）。 */
enum class UpdateErrorKind { OFFLINE, TIMEOUT, RATE_LIMIT, SERVICE, PARSE, OTHER }

data class UpdateFailure(val kind: UpdateErrorKind, val message: String)

/** 把异常归类成用户可读的失败原因（纯函数，便于单元测试）。 */
object UpdateErrorClassifier {
    fun classify(e: Throwable): UpdateFailure = when (e) {
        is HttpStatusException -> when {
            e.code == 403 || e.code == 429 -> UpdateFailure(
                UpdateErrorKind.RATE_LIMIT,
                "检查更新失败：GitHub 接口请求过于频繁（限流），请稍后再试",
            )
            e.code in 500..599 -> UpdateFailure(
                UpdateErrorKind.SERVICE,
                "检查更新失败：GitHub 服务暂时不可用（HTTP ${e.code}），请稍后再试",
            )
            else -> UpdateFailure(
                UpdateErrorKind.SERVICE,
                "检查更新失败：服务器返回错误（HTTP ${e.code}），请稍后再试",
            )
        }
        is SocketTimeoutException -> UpdateFailure(UpdateErrorKind.TIMEOUT, "检查更新失败：请求超时，请检查网络后重试")
        is UnknownHostException, is ConnectException, is NoRouteToHostException ->
            UpdateFailure(UpdateErrorKind.OFFLINE, "检查更新失败：网络不可用，请检查网络连接后重试")
        is SerializationException, is IllegalArgumentException ->
            UpdateFailure(UpdateErrorKind.PARSE, "检查更新失败：返回数据格式异常，无法解析")
        is IOException -> UpdateFailure(UpdateErrorKind.OFFLINE, "检查更新失败：网络不可用或连接中断，请稍后重试")
        else -> UpdateFailure(UpdateErrorKind.OTHER, "检查更新失败：${e.message ?: "未知错误"}")
    }
}

sealed interface UpdateState {
    /** 还没有检查过，也没有缓存结果（本次安装内）。 */
    data object Idle : UpdateState

    /** 正在检查（任何一次检查结束时一定会离开该状态，允许重试）。 */
    data object Checking : UpdateState

    /** 已是最新（note 非空时说明特殊原因，例如仓库还没有正式 Release）。 */
    data class UpToDate(
        val currentVersion: String,
        val note: String? = null,
        val lastSuccessAt: Long? = null,
    ) : UpdateState

    data class Available(
        val currentVersion: String,
        val latestVersion: String,
        val releaseName: String,
        val notes: String,
        val releaseUrl: String,
        val publishedAt: String,
        /** 用户是否已忽略该版本（「我的」不再提示，但发布页仍可访问） */
        val ignored: Boolean = false,
    ) : UpdateState

    data class Failed(
        val kind: UpdateErrorKind,
        val message: String,
        val lastSuccessAt: Long? = null,
    ) : UpdateState
}

/**
 * 软件版本更新检查（2.1）：
 *  - 只访问 GitHub Releases 的公开只读接口，不上传任何私人漫画或阅读数据；
 *  - 手动检查：任何时候可用（读者模式也可以），离开页面后检查继续，同一时刻只执行一次，
 *    结束（成功 / 失败 / 异常）一定退出「正在检查」状态，允许重试；
 *  - 自动检查：默认关闭，自动触发至少间隔 24 小时（按最近一次尝试时间计）；
 *  - 分别记录最近尝试时间与最近成功时间，并缓存最新正式版；失败时保留上次成功的结果与发布页入口；
 *  - 有新版本时「我的」显示提示，可忽略该版本；下载只把官方发布页交给系统浏览器打开。
 */
class UpdateManager(private val context: Context, private val prefs: UserPreferences) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true }
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()
    private val inFlight = java.util.concurrent.atomic.AtomicBoolean(false)
    private var checkJob: kotlinx.coroutines.Job? = null

    init {
        _state.value = restoredState()
    }

    /** 从 PackageManager 动态读取当前安装包的版本名（不写死版本号）。 */
    fun currentVersion(): String = currentVersionName(context)

    /** 根据本地缓存（上次成功结果）还原初始状态，离线也能看到发现的新版本。 */
    private fun restoredState(): UpdateState {
        val current = currentVersion()
        val cached = prefs.cachedRelease()
        val lastSuccess = prefs.updateLastSuccessAt.takeIf { it > 0 }
        if (cached.valid) {
            if (VersionCompare.isNewer(cached.tag, current)) {
                return UpdateState.Available(
                    currentVersion = current,
                    latestVersion = cached.latestVersion,
                    releaseName = cached.name.ifBlank { cached.tag },
                    notes = cached.notes,
                    releaseUrl = cached.url,
                    publishedAt = cached.publishedAt,
                    ignored = cached.latestVersion == prefs.updateIgnoredVersion,
                )
            }
            if (lastSuccess != null) return UpdateState.UpToDate(current, lastSuccessAt = lastSuccess)
        }
        return UpdateState.Idle
    }

    /** 应用启动时调用：仅在用户开启自动检查且距上次尝试满 24 小时时发起一次检查（默认关闭）。 */
    fun maybeAutoCheck() {
        if (!prefs.updateAuto.value) return
        val last = prefs.updateLastTryAt
        if (last > 0 && System.currentTimeMillis() - last < UserPreferences.AUTO_UPDATE_INTERVAL_MS) return
        if (inFlight.get()) return
        checkJob = scope.launch { runCheck() }
    }

    /** 手动检查更新：立即返回，检查在后台继续；已有检查在进行时不重复发起。 */
    fun checkNow() {
        if (inFlight.get()) return
        checkJob = scope.launch { runCheck() }
    }

    /**
     * 取消正在进行的检查：协程取消后 runCheck 的 finally 会把状态置为「已取消（失败）」，退出「正在检查」并允许重试。
     */
    fun cancelCheck() {
        checkJob?.cancel()
        checkJob = null
    }

    /** 忽略某个版本（不再在「我的」提示）。 */
    fun ignoreVersion(version: String) {
        prefs.updateIgnoredVersion = version
        val s = _state.value
        if (s is UpdateState.Available && s.latestVersion == version) _state.value = s.copy(ignored = true)
    }

    /** 取消忽略（例如用户希望重新看到提示）。 */
    fun unignoreVersion() {
        prefs.updateIgnoredVersion = ""
        val s = _state.value
        if (s is UpdateState.Available) _state.value = s.copy(ignored = false)
    }

    private suspend fun runCheck() {
        if (!inFlight.compareAndSet(false, true)) return
        _state.value = UpdateState.Checking
        var finalState: UpdateState = UpdateState.Failed(UpdateErrorKind.OTHER, "检查更新失败：未知错误")
        try {
            finalState = withContext(Dispatchers.IO) { fetchAndEvaluate() }
        } catch (e: kotlinx.coroutines.CancellationException) {
            finalState = UpdateState.Failed(UpdateErrorKind.OTHER, "检查已取消，可重新检查")
            throw e
        } catch (e: Throwable) {
            val f = UpdateErrorClassifier.classify(e)
            finalState = UpdateState.Failed(f.kind, f.message, prefs.updateLastSuccessAt.takeIf { it > 0 })
        } finally {
            val now = System.currentTimeMillis()
            prefs.updateLastTryAt = now
            // 无论成功、失败还是异常，都一定退出「正在检查」状态，允许重试
            _state.value = finalState
            inFlight.set(false)
        }
    }

    private fun fetchAndEvaluate(): UpdateState {
        val current = currentVersion()
        val now = System.currentTimeMillis()
        val release = try {
            fetchLatest()
        } catch (e: Throwable) {
            val f = UpdateErrorClassifier.classify(e)
            android.util.Log.w("MancangUpdate", "检查更新失败[${f.kind}]: ${e.javaClass.simpleName}: ${e.message}")
            return UpdateState.Failed(f.kind, f.message, prefs.updateLastSuccessAt.takeIf { it > 0 })
        }
        // 成功拿到响应：记录成功时间并缓存最新正式版（404 表示仓库还没有正式 Release，缓存清空）
        prefs.updateLastSuccessAt = now
        if (release == null) {
            prefs.saveCachedRelease(CachedRelease())
            return UpdateState.UpToDate(current, note = "仓库还没有已发布的正式版本", lastSuccessAt = now)
        }
        if (release.tag_name.isBlank()) {
            return UpdateState.Failed(UpdateErrorKind.PARSE, "检查更新失败：返回数据格式不正确", lastSuccessAt = now)
        }
        val cached = CachedRelease(
            tag = release.tag_name,
            name = release.name,
            notes = release.body.trim(),
            url = release.html_url,
            publishedAt = release.published_at,
        )
        prefs.saveCachedRelease(cached)
        return if (VersionCompare.isNewer(release.tag_name, current)) {
            UpdateState.Available(
                currentVersion = current,
                latestVersion = cached.latestVersion,
                releaseName = release.name.ifBlank { release.tag_name },
                notes = cached.notes,
                releaseUrl = release.html_url,
                publishedAt = release.published_at,
                ignored = cached.latestVersion == prefs.updateIgnoredVersion,
            )
        } else {
            UpdateState.UpToDate(current, lastSuccessAt = now)
        }
    }

    /** 返回 null 表示仓库还没有正式 Release（HTTP 404）。 */
    private fun fetchLatest(): GithubRelease? {
        val conn = (URL(API_URL).openConnection() as HttpURLConnection).apply {
            connectTimeout = 8000
            readTimeout = 8000
            requestMethod = "GET"
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "Mancang-Android")
        }
        try {
            val code = conn.responseCode
            if (code == 404) return null
            if (code !in 200..299) throw HttpStatusException(code)
            val text = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            return json.decodeFromString(GithubRelease.serializer(), text)
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        const val API_URL = "https://api.github.com/repos/qyl123665408/mancang/releases/latest"
        const val RELEASES_PAGE = "https://github.com/qyl123665408/mancang/releases"

        fun currentVersionName(context: Context): String = try {
            val pm = context.packageManager
            @Suppress("DEPRECATION")
            pm.getPackageInfo(context.packageName, 0).versionName ?: "0.0.0"
        } catch (e: PackageManager.NameNotFoundException) {
            "0.0.0"
        }
    }
}