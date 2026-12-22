package com.mancang.shelf.data

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import kotlinx.coroutines.flow.StateFlow
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

/**
 * 真实网络读取：只访问 UpdateEndpoints 的固定 HTTPS 地址，禁止自动重定向，保留系统证书校验；
 * 响应体按上限读取（版本清单 64 KiB、API 1 MiB），错误响应只截取前 64 KiB 供限流证据分类。
 */
class HttpUpdateTransport : UpdateTransport {
    @Volatile
    private var active: HttpURLConnection? = null

    /** 用户取消时中断当前阻塞读取，避免等待超时。 */
    fun disconnectActive() {
        runCatching { active?.disconnect() }
    }

    override fun get(
        url: String,
        accept: String,
        etag: String?,
        lastModified: String?,
        timeoutMs: Int,
        maxBytes: Int,
    ): RawHttpResponse {
        if (url !in UpdateEndpoints.allowedUrls()) throw UpdateDataException("不允许的更新地址")
        val parsed = URL(url)
        if (parsed.protocol != "https") throw UpdateDataException("更新地址必须使用 HTTPS")
        val timeout = timeoutMs.coerceAtLeast(1)
        val conn = (parsed.openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = false
            useCaches = false
            connectTimeout = timeout
            readTimeout = timeout
            requestMethod = "GET"
            setRequestProperty("Accept", accept)
            setRequestProperty("User-Agent", "Mancang-Android")
            setRequestProperty("Cache-Control", "no-cache")
            if (!etag.isNullOrBlank()) setRequestProperty("If-None-Match", etag)
            if (!lastModified.isNullOrBlank()) setRequestProperty("If-Modified-Since", lastModified)
        }
        active = conn
        runCatching {
            Log.i("MancangUpdate", "GET ${parsed.host}${parsed.path} timeout=${timeout}ms conditional=${!etag.isNullOrBlank() || !lastModified.isNullOrBlank()}")
        }
        try {
            val code = conn.responseCode
            val headers = HashMap<String, String>()
            conn.headerFields.forEach { (k, values) ->
                if (k != null && values != null) headers[k.lowercase()] = values.joinToString(",")
            }
            if (code == 304) return RawHttpResponse(code, headers, "")
            val stream: InputStream? = if (code in 200..299) conn.inputStream else conn.errorStream
            val bytes = if (stream == null) {
                ByteArray(0)
            } else {
                stream.use { input ->
                    if (code in 200..299) readBounded(input, maxBytes)
                    else readBoundedLenient(input, 64 * 1024)
                }
            }
            val body = decodeUtf8Strict(bytes)
            return RawHttpResponse(code, headers, body)
        } finally {
            if (active === conn) active = null
            runCatching { conn.disconnect() }
        }
    }

    private fun readBounded(input: InputStream, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            total += n
            if (total > maxBytes) throw UpdateResponseTooLargeException(maxBytes)
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    private fun readBoundedLenient(input: InputStream, limit: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(4096)
        var total = 0
        while (total < limit) {
            val n = input.read(buf, 0, minOf(buf.size, limit - total))
            if (n < 0) break
            out.write(buf, 0, n)
            total += n
        }
        return out.toByteArray()
    }

    private fun decodeUtf8Strict(bytes: ByteArray): String {
        return try {
            val decoder = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            decoder.decode(ByteBuffer.wrap(bytes)).toString()
        } catch (e: CharacterCodingException) {
            throw UpdateDataException("响应不是合法 UTF-8")
        }
    }
}

/**
 * 软件版本更新检查（3.1 双渠道，Android 入口）：
 *  - 正常优先读取 GitHub Pages 静态版本清单（不消耗 GitHub REST API 匿名额度）；主渠道失败 / 无效 / 冲突 / 拖旧时，
 *    若备用渠道不在等待期，再查询一次 GitHub Releases latest；
 *  - 渠道失败原因、限流等待时间（Retry-After / X-RateLimit-Reset / 本地逐次退避）与 304 验证缓存分开持久化；
 *  - 手动检查后台执行、离开页面继续、可取消且取消后允许立即重试；30 秒内重复点击复用当前状态；
 *  - 自动检查默认关闭，启动与开启开关共用同一 24 小时判断；启动触发只保留在 MancangApp.onCreate；
 *  - 有效结果与成功时间一起保存；失败 / 取消 / 404 / 解析失败 / 冲突不改写最近成功时间与缓存；
 *  - 下载只把从校验通过的标签构造的官方发布页交给系统浏览器打开。
 * 具体并发/取消/防抖逻辑在纯 JVM 的 UpdateCheckCoordinator 中实现并单测。
 */
class UpdateManager(private val context: Context, private val prefs: UserPreferences) {
    private val transport = HttpUpdateTransport()
    private val engine = UpdateEngine(transport, prefs, SystemUpdateClock)
    private val installed: InstalledVersion = readInstalledVersion(context)
    private val coordinator = UpdateCheckCoordinator(
        storage = prefs,
        engine = engine,
        installed = installed,
        autoCheckEnabled = { prefs.updateAuto.value },
        clock = SystemUpdateClock,
        onCancelTransport = { transport.disconnectActive() },
        log = { message -> runCatching { Log.i("MancangUpdate", message) } },
    )

    val state: StateFlow<UpdateState> = coordinator.state

    /** 从 PackageManager 动态读取当前安装包的版本名（不写死版本号）。 */
    fun currentVersion(): String = installed.versionName

    /** 应用启动时调用：仅在开启自动检查且距上次真正发出请求满 24 小时时发起一次检查（默认关闭）。 */
    fun maybeAutoCheck() = coordinator.maybeAutoCheck()

    /** 手动检查：后台继续；已有检查进行中或 30 秒内刚发出过请求时复用当前状态。取消后允许立即重试。 */
    fun checkNow() = coordinator.checkNow()

    /** 取消当前检查：立即中断连接、不启动备用请求；已记录的服务端限制仍然有效。 */
    fun cancelCheck() = coordinator.cancelCheck()

    /** 忽略某个版本（不再在「我的」提示；本页与发布页仍可查看）。 */
    fun ignoreVersion(version: String) = coordinator.ignoreVersion(version)

    /** 取消忽略（例如用户希望重新看到提示）。 */
    fun unignoreVersion() = coordinator.unignoreVersion()

    companion object {
        const val PAGES_URL = UpdateEndpoints.PAGES_URL
        const val API_URL = UpdateEndpoints.API_URL
        const val RELEASES_PAGE = UpdateEndpoints.RELEASES_PAGE

        fun currentVersionName(context: Context): String = readInstalledVersion(context).versionName

        fun readInstalledVersion(context: Context): InstalledVersion = try {
            val pm = context.packageManager
            @Suppress("DEPRECATION")
            val info = pm.getPackageInfo(context.packageName, 0)
            val code = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else {
                @Suppress("DEPRECATION")
                info.versionCode.toLong()
            }
            InstalledVersion(info.versionName ?: "0.0.0", code)
        } catch (e: PackageManager.NameNotFoundException) {
            InstalledVersion("0.0.0", 0L)
        }
    }
}