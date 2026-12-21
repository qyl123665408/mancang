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
import kotlinx.serialization.json.Json
import java.net.HttpURLConnection
import java.net.URL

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

sealed interface UpdateState {
    /** 还没有检查过（本次启动内）。 */
    data object Idle : UpdateState
    data object Checking : UpdateState
    /** 已是最新（note 非空时说明特殊原因，例如仓库还没有正式 Release）。 */
    data class UpToDate(val currentVersion: String, val note: String? = null) : UpdateState
    data class Available(
        val currentVersion: String,
        val latestVersion: String,
        val releaseName: String,
        val notes: String,
        val releaseUrl: String,
        val publishedAt: String,
    ) : UpdateState
    data class Failed(val message: String) : UpdateState
}

/**
 * 软件版本更新检查：只访问 GitHub Releases 的公开只读接口，不上传任何私人漫画或阅读数据。
 *  - 手动检查：任何时候可用（读者模式也可以）；
 *  - 自动检查：默认关闭，开启后每次启动最多每 24 小时检查一次；
 *  - 下载：只把官方发布页地址交给系统浏览器打开，应用内不下载、不安装 APK。
 */
class UpdateManager(private val context: Context, private val prefs: UserPreferences) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true }
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    /** 从 PackageManager 动态读取当前安装包的版本名（不写死版本号）。 */
    fun currentVersion(): String = currentVersionName(context)

    /** 应用启动时调用：仅在用户开启自动检查且距上次检查满 24 小时时发起检查。 */
    fun maybeAutoCheck() {
        if (!prefs.updateAuto.value) return
        val last = prefs.lastUpdateCheckAt
        if (System.currentTimeMillis() - last < UserPreferences.AUTO_UPDATE_INTERVAL_MS) return
        scope.launch { runCheck() }
    }

    /** 手动检查更新（在 IO 线程执行，结果写入 [state]）。 */
    suspend fun checkNow() {
        runCheck()
    }

    private suspend fun runCheck() {
        if (_state.value == UpdateState.Checking) return
        _state.value = UpdateState.Checking
        val current = currentVersion()
        // 网络请求必须在 IO 线程：手动检查是从界面的主线程协程调用进来的，
        // 直接在主线程序列化/发起 HttpURLConnection 会抛 NetworkOnMainThreadException。
        val result = withContext(Dispatchers.IO) {
            try {
                val release = fetchLatest()
                if (release == null) {
                    UpdateState.UpToDate(current, note = "仓库还没有已发布的正式版本")
                } else if (release.tag_name.isBlank()) {
                    UpdateState.Failed("检查更新失败：返回数据格式不正确")
                } else if (VersionCompare.isNewer(release.tag_name, current)) {
                    UpdateState.Available(
                        currentVersion = current,
                        latestVersion = release.tag_name.removePrefix("v").removePrefix("V"),
                        releaseName = release.name.ifBlank { release.tag_name },
                        notes = release.body.trim(),
                        releaseUrl = release.html_url,
                        publishedAt = release.published_at,
                    )
                } else {
                    UpdateState.UpToDate(current)
                }
            } catch (e: HttpStatusException) {
                android.util.Log.w("MancangUpdate", "检查更新失败: HTTP ${e.code}")
                if (e.code == 403 || e.code == 429) {
                    // GitHub 公开接口对匿名请求按出口 IP 限流（每小时 60 次），共享网络/代理下常见
                    UpdateState.Failed("检查更新失败：GitHub 接口请求过于频繁（限流），请稍后再试")
                } else {
                    UpdateState.Failed("检查更新失败：服务器返回错误（HTTP ${e.code}），请稍后再试")
                }
            } catch (e: Exception) {
                android.util.Log.w("MancangUpdate", "检查更新失败: ${e.javaClass.simpleName}: ${e.message}")
                UpdateState.Failed("检查更新失败：网络不可用或请求超时，请稍后再试")
            }
        }
        prefs.lastUpdateCheckAt = System.currentTimeMillis()
        _state.value = result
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