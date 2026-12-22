package com.mancang.shelf.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/** 3.1 更新检查触发规则（纯函数，可单测）：默认关闭自动检查、24 小时间隔、手动 30 秒防抖、时钟回拨不拦手动重试。 */
object UpdateCheckPolicy {
    fun shouldDebounceManual(lastTryAt: Long, now: Long, lastCanceled: Boolean): Boolean =
        !lastCanceled && lastTryAt > 0 && now >= lastTryAt && now - lastTryAt < UpdateEndpoints.MANUAL_DEBOUNCE_MS

    fun shouldAutoCheck(enabled: Boolean, lastTryAt: Long, now: Long): Boolean {
        if (!enabled) return false
        if (lastTryAt <= 0) return true
        return now - lastTryAt >= UserPreferences.AUTO_UPDATE_INTERVAL_MS
    }
}

/**
 * 3.1 更新检查调度器（纯 JVM，无 Android 依赖）：
 *  - 并发点击共用当前任务（原子 inFlight）；
 *  - 手动检查 30 秒内复用当前状态，取消后允许立即重发；
 *  - 自动检查仅在开启且距最近一次实际请求满 24 小时时触发一次；
 *  - 取消时递增 generation、取消协程并断开当前连接，立即展示可重试状态；
 *  - 迟到的旧响应因 generation 不匹配（且协程已取消无法写回）不得覆盖新结果；
 *  - 忽略/取消忽略只影响提示，不影响手动检查结果。
 */
class UpdateCheckCoordinator(
    private val storage: UpdateStorage,
    private val engine: UpdateEngine,
    private val installed: InstalledVersion,
    private val autoCheckEnabled: () -> Boolean,
    private val clock: UpdateClock = SystemUpdateClock,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val onCancelTransport: () -> Unit = {},
    private val log: (String) -> Unit = {},
) {
    private val _state = MutableStateFlow(engine.restore(installed))
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    private val inFlight = AtomicBoolean(false)
    @Volatile
    private var generation: Long = 0L
    private var checkJob: Job? = null

    fun currentVersion(): String = installed.versionName

    /** 应用启动时调用：只在开启自动检查且距最近一次实际请求满 24 小时时发起一次检查。 */
    fun maybeAutoCheck() {
        if (!UpdateCheckPolicy.shouldAutoCheck(autoCheckEnabled(), storage.lastTryAt, clock.now())) return
        if (inFlight.get()) return
        startCheck()
    }

    /** 手动检查：进行中或 30 秒内刚发出请求时复用当前状态；取消后允许立即重试（服务端限制仍有效）。 */
    fun checkNow() {
        if (inFlight.get()) return
        val lastCanceled = (_state.value as? UpdateState.Failed)?.kind == UpdateErrorKind.CANCELED
        if (UpdateCheckPolicy.shouldDebounceManual(storage.lastTryAt, clock.now(), lastCanceled)) return
        startCheck()
    }

    private fun startCheck() {
        if (!inFlight.compareAndSet(false, true)) return
        val gen = ++generation
        _state.value = UpdateState.Checking(storage.lastTryAt, storage.lastSuccessAt)
        checkJob = scope.launch {
            var finalState: UpdateState? = null
            try {
                finalState = engine.runCheck(installed)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                val info = UpdateErrorClassifier.classifyThrowable(e, UpdateChannel.PAGES, clock.now())
                val cached = UpdateProtocol.sanitizeCached(storage.cachedRelease(), storage.lastSuccessAt)
                finalState = UpdateState.Failed(
                    kind = info.kind,
                    message = "检查更新失败，可稍后重试。",
                    lastCached = cached,
                    lastTryAt = storage.lastTryAt,
                    lastSuccessAt = storage.lastSuccessAt,
                )
            } finally {
                if (gen == generation) {
                    val result = finalState ?: engine.canceledState()
                    _state.value = result
                    logState(result)
                    inFlight.set(false)
                    checkJob = null
                }
            }
        }
    }

    /** 取消当前检查：立即中断连接、停止后续请求；已记录的服务端限制保持有效。 */
    fun cancelCheck() {
        if (!inFlight.get()) return
        generation++
        inFlight.set(false)
        val job = checkJob
        checkJob = null
        job?.cancel()
        onCancelTransport()
        _state.value = engine.canceledState()
        log("用户取消检查")
    }

    fun ignoreVersion(version: String) {
        storage.ignoredVersion = version
        val s = _state.value
        if (s is UpdateState.Available && s.latestVersion == version) _state.value = s.copy(ignored = true)
    }

    fun unignoreVersion() {
        storage.ignoredVersion = ""
        val s = _state.value
        if (s is UpdateState.Available) _state.value = s.copy(ignored = false)
    }

    private fun logState(s: UpdateState) {
        when (s) {
            is UpdateState.Available -> log(
                "检查成功 state=Available current=${s.currentVersion} latest=${s.latestVersion} latestCode=${s.latestVersionCode} source=${s.source} checkedAt=${s.checkedAt}",
            )
            is UpdateState.UpToDate -> log(
                "检查成功 state=UpToDate current=${s.currentVersion} latest=${s.latestVersion} latestCode=${s.latestVersionCode} source=${s.source} checkedAt=${s.checkedAt} note=${s.note}",
            )
            is UpdateState.Failed -> log(
                "检查结束 state=Failed kind=${s.kind} bothWaiting=${s.bothWaiting} message=${s.message} " +
                    "primary=${s.primaryFailure?.kind}/${s.primaryFailure?.statusCode}/skipped=${s.primaryFailure?.skipped} " +
                    "api=${s.apiFailure?.kind}/${s.apiFailure?.statusCode}/skipped=${s.apiFailure?.skipped} retryAt=${s.retryAt}",
            )
            is UpdateState.Checking, is UpdateState.Idle -> Unit
        }
    }
}