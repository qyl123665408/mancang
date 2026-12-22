package com.mancang.shelf.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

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
 *  - update_last_check     上次检查更新的时间戳（开启自动检查后至少间隔 24 小时）
 */
/** 2.1：最近一次检查更新的结果缓存（成功获取到的最新正式版），用于「我的」提示与离线查看。 */
data class CachedRelease(
    val tag: String = "",
    val name: String = "",
    val notes: String = "",
    val url: String = "",
    val publishedAt: String = "",
) {
    val latestVersion: String get() = tag.removePrefix("v").removePrefix("V")
    val valid: Boolean get() = tag.isNotBlank()
}

class UserPreferences(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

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

    private val _updateAuto = MutableStateFlow(prefs.getBoolean(KEY_UPDATE_AUTO, false))
    val updateAuto: StateFlow<Boolean> = _updateAuto.asStateFlow()
    fun setUpdateAuto(value: Boolean) {
        prefs.edit().putBoolean(KEY_UPDATE_AUTO, value).apply()
        _updateAuto.value = value
    }

    var lastUpdateCheckAt: Long
        get() = prefs.getLong(KEY_UPDATE_LAST_TRY, prefs.getLong(KEY_LAST_UPDATE_CHECK, 0L))
        set(value) {
            prefs.edit().putLong(KEY_UPDATE_LAST_TRY, value).putLong(KEY_LAST_UPDATE_CHECK, value).apply()
        }

    /** 2.1：最近一次检查尝试的时间（无论成功失败）。 */
    var updateLastTryAt: Long
        get() = lastUpdateCheckAt
        set(value) { lastUpdateCheckAt = value }

    /** 2.1：最近一次成功检查的时间（0 表示从未成功）。 */
    var updateLastSuccessAt: Long
        get() = prefs.getLong(KEY_UPDATE_LAST_SUCCESS, 0L)
        set(value) { prefs.edit().putLong(KEY_UPDATE_LAST_SUCCESS, value).apply() }

    /** 2.1：缓存的最新正式版（成功检查后写入）。 */
    fun cachedRelease(): CachedRelease = CachedRelease(
        tag = prefs.getString(KEY_CACHE_TAG, "") ?: "",
        name = prefs.getString(KEY_CACHE_NAME, "") ?: "",
        notes = prefs.getString(KEY_CACHE_NOTES, "") ?: "",
        url = prefs.getString(KEY_CACHE_URL, "") ?: "",
        publishedAt = prefs.getString(KEY_CACHE_PUBLISHED, "") ?: "",
    )

    fun saveCachedRelease(r: CachedRelease) {
        prefs.edit()
            .putString(KEY_CACHE_TAG, r.tag)
            .putString(KEY_CACHE_NAME, r.name)
            .putString(KEY_CACHE_NOTES, r.notes)
            .putString(KEY_CACHE_URL, r.url)
            .putString(KEY_CACHE_PUBLISHED, r.publishedAt)
            .apply()
    }

    /** 2.1：用户选择忽略的新版本号（去掉 v 前缀，如 "2.1.0"）；空串表示没有忽略。 */
    var updateIgnoredVersion: String
        get() = prefs.getString(KEY_UPDATE_IGNORED, "") ?: ""
        set(value) { prefs.edit().putString(KEY_UPDATE_IGNORED, value).apply() }

    companion object {
        const val KEY_THEME_MODE = "theme_mode"
        const val KEY_APP_MODE = "app_mode"
        const val KEY_READER_BG = "reader_bg"
        const val KEY_READER_IMMERSIVE = "reader_immersive"
        const val KEY_UPDATE_AUTO = "update_auto"
        const val KEY_LAST_UPDATE_CHECK = "update_last_check"
        const val KEY_UPDATE_LAST_TRY = "update_last_try"
        const val KEY_UPDATE_LAST_SUCCESS = "update_last_success"
        const val KEY_CACHE_TAG = "update_cache_tag"
        const val KEY_CACHE_NAME = "update_cache_name"
        const val KEY_CACHE_NOTES = "update_cache_notes"
        const val KEY_CACHE_URL = "update_cache_url"
        const val KEY_CACHE_PUBLISHED = "update_cache_published"
        const val KEY_UPDATE_IGNORED = "update_ignored_version"

        /** 自动检查更新的最小间隔：24 小时。 */
        const val AUTO_UPDATE_INTERVAL_MS = 24L * 60 * 60 * 1000

        const val BG_BLACK = 0
        const val BG_DARK_GRAY = 1
        const val BG_WARM_WHITE = 2
    }
}