package com.mancang.shelf.data

import android.content.Context
import com.mancang.shelf.util.AppLockHasher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 3.3 应用锁状态机：
 *  - 开启后密码只保存加盐哈希（SharedPreferences: app_lock，不进入书库备份）；
 *  - 只要本进程还没有成功解锁过（冷启动 / 进程被系统回收后重建），[locked] 初始为 true；
 *  - 正常按 Home 切到后台再回来不会改变进程状态，保持已解锁；
 *  - 应用从最近任务划掉时（Activity 非配置变更、非主动 finish 销毁）调用 [onTaskRemoved]：
 *    立即置为锁定并同步写入待锁定标记，即使进程暂时存活，下次打开也先显示密码页；
 *  - 解锁成功后清除待锁定标记并把本次进程会话标记为已解锁。
 */
class AppLockManager(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _enabled = MutableStateFlow(readEnabled())
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    @Volatile
    private var unlockedInProcess: Boolean = false

    private val _locked = MutableStateFlow(_enabled.value)
    val locked: StateFlow<Boolean> = _locked.asStateFlow()

    private fun readEnabled(): Boolean {
        if (!prefs.contains(KEY_HASH) || !prefs.contains(KEY_SALT)) return false
        val salt = prefs.getString(KEY_SALT, null)
        val hash = prefs.getString(KEY_HASH, null)
        return !salt.isNullOrBlank() && !hash.isNullOrBlank() && AppLockHasher.decode(salt) != null && AppLockHasher.decode(hash) != null
    }

    /** 开启应用锁（要求 4～8 位数字）；当前会话保持已解锁，划掉后台后再打开才要求密码。 */
    fun enable(password: String): Boolean {
        if (!AppLockHasher.isValidPassword(password)) return false
        val (salt, hash) = AppLockHasher.createRecord(password)
        val ok = prefs.edit()
            .putString(KEY_SALT, salt)
            .putString(KEY_HASH, hash)
            .putBoolean(KEY_LOCK_PENDING, false)
            .commit()
        if (!ok) return false
        unlockedInProcess = true
        _enabled.value = true
        _locked.value = false
        return true
    }

    fun verify(password: String): Boolean {
        if (!_enabled.value) return true
        val salt = prefs.getString(KEY_SALT, null) ?: return false
        val hash = prefs.getString(KEY_HASH, null) ?: return false
        return AppLockHasher.verify(password, salt, hash)
    }

    /** 修改密码；当前密码错误或新密码不合规时不做任何修改。 */
    fun changePassword(currentPassword: String, newPassword: String): Boolean {
        if (!_enabled.value) return false
        if (!AppLockHasher.isValidPassword(newPassword)) return false
        if (!verify(currentPassword)) return false
        val (salt, hash) = AppLockHasher.createRecord(newPassword)
        val ok = prefs.edit()
            .putString(KEY_SALT, salt)
            .putString(KEY_HASH, hash)
            .putBoolean(KEY_LOCK_PENDING, false)
            .commit()
        if (!ok) return false
        unlockedInProcess = true
        _locked.value = false
        return true
    }

    /** 关闭应用锁；必须先验证当前密码。 */
    fun disable(currentPassword: String): Boolean {
        if (!_enabled.value) {
            _locked.value = false
            return true
        }
        if (!verify(currentPassword)) return false
        val ok = prefs.edit().clear().commit()
        if (!ok) return false
        unlockedInProcess = true
        _enabled.value = false
        _locked.value = false
        return true
    }

    /** 锁定页提交密码；成功才解除锁定。 */
    fun unlock(password: String): Boolean {
        if (!_enabled.value) {
            _locked.value = false
            return true
        }
        if (!verify(password)) return false
        prefs.edit().putBoolean(KEY_LOCK_PENDING, false).apply()
        unlockedInProcess = true
        _locked.value = false
        return true
    }

    /** 最近任务被划掉 / 任务被系统销毁：要求下次进入先输入密码。 */
    fun onTaskRemoved() {
        if (!_enabled.value) return
        unlockedInProcess = false
        // 同步写入，避免随后进程被回收时丢失「已清后台」标记
        prefs.edit().putBoolean(KEY_LOCK_PENDING, true).commit()
        _locked.value = true
    }

    companion object {
        const val PREFS_NAME = "app_lock"
        private const val KEY_SALT = "salt"
        private const val KEY_HASH = "hash"
        private const val KEY_LOCK_PENDING = "lock_pending"
    }
}