package com.mancang.shelf.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json

/** 2.0 的两种使用模式：读者（默认）与作者。作者与读者共用同一套漫画数据。 */
enum class AppMode(val value: Int) {
    READER(0),
    AUTHOR(1);

    companion object {
        fun fromValue(value: Int): AppMode = if (value == AUTHOR.value) AUTHOR else READER
    }
}

/**
 * 用户本地偏好（SharedPreferences 文件 "settings"，沿用 1.0 的主题 key，升级不丢设置）：
 *  - theme_mode            主题：0 跟随系统 / 1 浅色 / 2 深色
 *  - app_mode              模式：0 读者（首次安装与升级默认）/ 1 作者
 *  - reader_bg             阅读背景：0 纯黑 / 1 深灰 / 2 暖白
 *  - reader_immersive      进入阅读页时默认隐藏操作栏（全屏）
 *  - update_auto           自动检查更新：默认关闭
 *  - update_last_try       最近一次真正发出更新请求的时间
 *  - update_last_success   最近一次有效检查成功的时间
 *  - update_cache_*        最近一次有效版本结果（旧键保留，3.1 增补 versionName/versionCode/source/checkedAt）
 *  - update_channel_*      主渠道（Pages 清单）与备用渠道（Releases API）各自的 304 验证缓存与限流等待状态
 */
class UserPreferences(context: Context) : UpdateStorage {
    private val prefs = context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    private val _themeMode = MutableStateFlow(prefs.getInt(KEY_THEME_MODE, 0))
    val themeMode: StateFlow<Int> = _themeMode.asStateFlow()
    fun setThemeMode(value: Int) {
        prefs.edit().putInt(KEY_THEME_MODE, value).apply()
        _themeMode.value = value
    }

    private val _mode = MutableStateFlow(AppMode.fromValue(prefs.getInt(KEY_APP_MODE, AppMode.READER.value)))
    val mode: StateFlow<AppMode> = _mode.asStateFlow()
    val currentMode: AppMode get() = _mode.value
    val isAuthor: Boolean get() = _mode.value == AppMode.AUTHOR
    fun setMode(mode: AppMode) {
        prefs.edit().putInt(KEY_APP_MODE, mode.value).apply()
        _mode.value = mode
    }

    private val _readerBackground = MutableStateFlow(prefs.getInt(KEY_READER_BG, 0))
    val readerBackground: StateFlow<Int> = _readerBackground.asStateFlow()
    fun setReaderBackground(value: Int) {
        prefs.edit().putInt(KEY_READER_BG, value).apply()
        _readerBackground.value = value
    }

    private val _readerStartImmersive = MutableStateFlow(prefs.getBoolean(KEY_READER_IMMERSIVE, false))
    val readerStartImmersive: StateFlow<Boolean> = _readerStartImmersive.asStateFlow()
    fun setReaderStartImmersive(value: Boolean) {
        prefs.edit().putBoolean(KEY_READER_IMMERSIVE, value).apply()
        _readerStartImmersive.value = value
    }

    /**
     * 3.4：全集自动播放速度；3.5 起改为自定义 dp/s（1～1000，最高 1000，默认 100）。
     * 旧版 KEY_AUTO_READ_SPEED 存的是 0/1/2 档位索引：没有新键时迁移为 50/100/160 dp/s。
     */
    private val _autoReadSpeed = MutableStateFlow(loadAutoReadSpeed())
    val autoReadSpeed: StateFlow<Int> = _autoReadSpeed.asStateFlow()
    fun setAutoReadSpeed(dpPerSec: Int) {
        val v = com.mancang.shelf.util.ReaderAutoScroll.coerceSpeed(dpPerSec)
        prefs.edit().putInt(KEY_AUTO_READ_SPEED_DPS, v).apply()
        _autoReadSpeed.value = v
    }
    private fun loadAutoReadSpeed(): Int {
        if (prefs.contains(KEY_AUTO_READ_SPEED_DPS)) {
            return com.mancang.shelf.util.ReaderAutoScroll.coerceSpeed(
                prefs.getInt(KEY_AUTO_READ_SPEED_DPS, com.mancang.shelf.util.ReaderAutoScroll.DEFAULT_SPEED_DP_PER_SEC),
            )
        }
        if (prefs.contains(KEY_AUTO_READ_SPEED)) {
            return com.mancang.shelf.util.ReaderAutoScroll.legacySpeedDpPerSec(prefs.getInt(KEY_AUTO_READ_SPEED, 1))
        }
        return com.mancang.shelf.util.ReaderAutoScroll.DEFAULT_SPEED_DP_PER_SEC
    }

    private val _updateAuto = MutableStateFlow(prefs.getBoolean(KEY_UPDATE_AUTO, false))
    val updateAuto: StateFlow<Boolean> = _updateAuto.asStateFlow()
    fun setUpdateAuto(value: Boolean) {
        prefs.edit().putBoolean(KEY_UPDATE_AUTO, value).apply()
        _updateAuto.value = value
    }

    /** 兼容旧字段：最近一次检查尝试（实际发出请求）的时间。 */
    var lastUpdateCheckAt: Long
        get() = prefs.getLong(KEY_UPDATE_LAST_TRY, prefs.getLong(KEY_LAST_UPDATE_CHECK, 0L))
        set(value) {
            prefs.edit().putLong(KEY_UPDATE_LAST_TRY, value).putLong(KEY_LAST_UPDATE_CHECK, value).apply()
        }

    override var lastTryAt: Long
        get() = lastUpdateCheckAt
        set(value) { lastUpdateCheckAt = value }

    var updateLastTryAt: Long
        get() = lastTryAt
        set(value) { lastTryAt = value }

    override var lastSuccessAt: Long
        get() = prefs.getLong(KEY_UPDATE_LAST_SUCCESS, 0L)
        set(value) { prefs.edit().putLong(KEY_UPDATE_LAST_SUCCESS, value).apply() }

    var updateLastSuccessAt: Long
        get() = lastSuccessAt
        set(value) { lastSuccessAt = value }

    /** 2.1 兼容方法：缓存的最新正式版；旧偏好缺少新字段时按旧缓存读取（不借用旧缓存处理新渠道 304）。 */
    override fun cachedRelease(): CachedRelease {
        val tag = prefs.getString(KEY_CACHE_TAG, "") ?: ""
        val versionCode = if (prefs.contains(KEY_CACHE_VERSION_CODE)) {
            prefs.getInt(KEY_CACHE_VERSION_CODE, -1).takeIf { it > 0 }
        } else {
            null
        }
        val storedChecked = prefs.getLong(KEY_CACHE_CHECKED_AT, 0L)
        val versionName = prefs.getString(KEY_CACHE_VERSION_NAME, "") ?: ""
        return CachedRelease(
            tag = tag,
            name = prefs.getString(KEY_CACHE_NAME, "") ?: "",
            notes = prefs.getString(KEY_CACHE_NOTES, "") ?: "",
            url = prefs.getString(KEY_CACHE_URL, "") ?: "",
            publishedAt = prefs.getString(KEY_CACHE_PUBLISHED, "") ?: "",
            versionName = versionName.ifBlank { tag.removePrefix("v").removePrefix("V") },
            versionCode = versionCode,
            source = prefs.getString(KEY_CACHE_SOURCE, "") ?: "",
            checkedAt = if (storedChecked > 0) storedChecked else lastSuccessAt,
        )
    }

    /** 兼容旧调用：只写缓存字段；3.1 的有效路径使用 saveCheckSuccess 把成功时间一并写入。 */
    fun saveCachedRelease(r: CachedRelease) {
        val e = prefs.edit()
            .putString(KEY_CACHE_TAG, r.tag)
            .putString(KEY_CACHE_NAME, r.name)
            .putString(KEY_CACHE_NOTES, r.notes)
            .putString(KEY_CACHE_URL, r.url)
            .putString(KEY_CACHE_PUBLISHED, r.publishedAt)
            .putString(KEY_CACHE_VERSION_NAME, r.versionName)
            .putString(KEY_CACHE_SOURCE, r.source)
            .putLong(KEY_CACHE_CHECKED_AT, r.checkedAt)
        if (r.versionCode != null) e.putInt(KEY_CACHE_VERSION_CODE, r.versionCode) else e.remove(KEY_CACHE_VERSION_CODE)
        e.apply()
    }

    /** 有效版本结果与成功时间在同一次 SharedPreferences 提交里写入。 */
    override fun saveCheckSuccess(release: CachedRelease, at: Long) {
        val r = release.copy(checkedAt = at)
        val e = prefs.edit()
            .putString(KEY_CACHE_TAG, r.tag)
            .putString(KEY_CACHE_NAME, r.name)
            .putString(KEY_CACHE_NOTES, r.notes)
            .putString(KEY_CACHE_URL, r.url)
            .putString(KEY_CACHE_PUBLISHED, r.publishedAt)
            .putString(KEY_CACHE_VERSION_NAME, r.versionName)
            .putString(KEY_CACHE_SOURCE, r.source)
            .putLong(KEY_CACHE_CHECKED_AT, at)
            .putLong(KEY_UPDATE_LAST_SUCCESS, at)
        if (r.versionCode != null) e.putInt(KEY_CACHE_VERSION_CODE, r.versionCode) else e.remove(KEY_CACHE_VERSION_CODE)
        e.apply()
    }

    override var ignoredVersion: String
        get() = prefs.getString(KEY_UPDATE_IGNORED, "") ?: ""
        set(value) {
            prefs.edit().putString(KEY_UPDATE_IGNORED, value).apply()
            _updateIgnored.value = value
        }

    private val _updateIgnored = MutableStateFlow(prefs.getString(KEY_UPDATE_IGNORED, "") ?: "")
    /** 忽略版本号的响应式副本，供「我的」与「关于与更新」同步刷新。 */
    val ignoredVersionFlow: StateFlow<String> = _updateIgnored.asStateFlow()

    /** 2.1 兼容字段名。 */
    var updateIgnoredVersion: String
        get() = ignoredVersion
        set(value) { ignoredVersion = value }

    override fun recordAttempt(at: Long) {
        lastUpdateCheckAt = at
    }

    override fun channelState(channel: UpdateChannel): StoredChannelState {
        val key = channelKey(channel)
        val raw = prefs.getString(key, "") ?: ""
        if (raw.isBlank()) return StoredChannelState()
        return try {
            json.decodeFromString(StoredChannelState.serializer(), raw)
        } catch (e: Exception) {
            StoredChannelState()
        }
    }

    override fun saveChannelState(channel: UpdateChannel, state: StoredChannelState) {
        val raw = json.encodeToString(StoredChannelState.serializer(), state)
        prefs.edit().putString(channelKey(channel), raw).apply()
    }

    private fun channelKey(channel: UpdateChannel): String = when (channel) {
        UpdateChannel.PAGES -> KEY_CHANNEL_PAGES
        UpdateChannel.API -> KEY_CHANNEL_API
    }

    companion object {
        const val KEY_THEME_MODE = "theme_mode"
        const val KEY_APP_MODE = "app_mode"
        const val KEY_READER_BG = "reader_bg"
        const val KEY_READER_IMMERSIVE = "reader_immersive"
        /** 3.4 旧版速度档位索引（0 慢 / 1 标准 / 2 快），仅用于 3.5 迁移读取 */
        const val KEY_AUTO_READ_SPEED = "reader_auto_speed"
        /** 3.5 自定义自动播放速度（dp/s，1～1000） */
        const val KEY_AUTO_READ_SPEED_DPS = "reader_auto_speed_dps"
        const val KEY_UPDATE_AUTO = "update_auto"
        const val KEY_LAST_UPDATE_CHECK = "update_last_check"
        const val KEY_UPDATE_LAST_TRY = "update_last_try"
        const val KEY_UPDATE_LAST_SUCCESS = "update_last_success"
        const val KEY_CACHE_TAG = "update_cache_tag"
        const val KEY_CACHE_NAME = "update_cache_name"
        const val KEY_CACHE_NOTES = "update_cache_notes"
        const val KEY_CACHE_URL = "update_cache_url"
        const val KEY_CACHE_PUBLISHED = "update_cache_published"
        const val KEY_CACHE_VERSION_NAME = "update_cache_version_name"
        const val KEY_CACHE_VERSION_CODE = "update_cache_version_code"
        const val KEY_CACHE_SOURCE = "update_cache_source"
        const val KEY_CACHE_CHECKED_AT = "update_cache_checked_at"
        const val KEY_UPDATE_IGNORED = "update_ignored_version"
        const val KEY_CHANNEL_PAGES = "update_channel_pages"
        const val KEY_CHANNEL_API = "update_channel_api"

        /** 自动检查更新的最小间隔：24 小时。 */
        const val AUTO_UPDATE_INTERVAL_MS = 24L * 60 * 60 * 1000

        const val BG_BLACK = 0
        const val BG_DARK_GRAY = 1
        const val BG_WARM_WHITE = 2
    }
}