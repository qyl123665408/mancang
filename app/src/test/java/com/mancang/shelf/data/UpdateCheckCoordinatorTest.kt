package com.mancang.shelf.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/** 3.1 调度与并发单测：自动检查 24 小时、手动 30 秒防抖、并发点击、取消后立即重试、迟到响应、忽略。 */
class UpdateCheckCoordinatorTest {
    private val now = 1_800_000_000_000L

    private class TestClock(var value: Long) : UpdateClock {
        override fun now(): Long = value
    }

    private class FakeStorage : UpdateStorage {
        override var lastTryAt: Long = 0L
        override var lastSuccessAt: Long = 0L
        override var ignoredVersion: String = ""
        var cached: CachedRelease? = null
        var attempts: Int = 0
        val channelStates = HashMap<UpdateChannel, StoredChannelState>()

        override fun cachedRelease(): CachedRelease = cached ?: CachedRelease()
        override fun saveCheckSuccess(release: CachedRelease, at: Long) {
            cached = release.copy(checkedAt = at)
            lastSuccessAt = at
        }
        override fun channelState(channel: UpdateChannel): StoredChannelState =
            channelStates[channel] ?: StoredChannelState()
        override fun saveChannelState(channel: UpdateChannel, state: StoredChannelState) {
            channelStates[channel] = state
        }
        override fun recordAttempt(at: Long) {
            attempts++
            lastTryAt = at
        }
    }

    private class FakeTransport : UpdateTransport {
        val requests = CopyOnWriteArrayList<String>()
        @Volatile
        var handler: (String) -> RawHttpResponse = { error("unexpected") }

        override fun get(
            url: String,
            accept: String,
            etag: String?,
            lastModified: String?,
            timeoutMs: Int,
            maxBytes: Int,
        ): RawHttpResponse {
            requests.add(url)
            return handler(url)
        }
    }

    private fun manifest(versionName: String, versionCode: Int): String =
        """{"schemaVersion":1,"packageName":"com.mancang.shelf","channel":"stable","versionName":"$versionName","versionCode":$versionCode,"tag":"v$versionName","publishedAt":"2026-12-22T08:26:40Z","notes":"n"}"""

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private fun coordinator(
        storage: FakeStorage,
        transport: FakeTransport,
        clock: TestClock,
        installed: InstalledVersion = InstalledVersion("3.0.0", 6),
        autoEnabled: AtomicBoolean = AtomicBoolean(false),
        onCancel: () -> Unit = {},
    ): UpdateCheckCoordinator = UpdateCheckCoordinator(
        storage = storage,
        engine = UpdateEngine(transport, storage, clock),
        installed = installed,
        autoCheckEnabled = { autoEnabled.get() },
        clock = clock,
        scope = scope,
        onCancelTransport = onCancel,
    )

    private fun await(timeoutMs: Long = 3000, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (condition()) return
            Thread.sleep(5)
        }
        assertTrue("condition not met within ${timeoutMs}ms", condition())
    }

    @Test
    fun policyManualDebounceAutoIntervalAndClockRollback() {
        assertFalse(UpdateCheckPolicy.shouldAutoCheck(false, 0L, now))
        assertTrue(UpdateCheckPolicy.shouldAutoCheck(true, 0L, now))
        assertFalse(UpdateCheckPolicy.shouldAutoCheck(true, now - 24 * 3600_000L + 1, now))
        assertTrue(UpdateCheckPolicy.shouldAutoCheck(true, now - 24 * 3600_000L, now))

        assertFalse(UpdateCheckPolicy.shouldDebounceManual(0L, now, false))
        assertTrue(UpdateCheckPolicy.shouldDebounceManual(now - 29_999L, now, false))
        assertFalse(UpdateCheckPolicy.shouldDebounceManual(now - 30_000L, now, false))
        assertFalse("取消后允许立即重试", UpdateCheckPolicy.shouldDebounceManual(now - 1000L, now, true))
        assertFalse("时钟回拨不拦手动重试", UpdateCheckPolicy.shouldDebounceManual(now + 5000L, now, false))
    }

    @Test
    fun autoCheckDefaultOff_thenIntervalAtLeast24hAndEnabledSwitchUsesSameRule() {
        val storage = FakeStorage()
        val transport = FakeTransport()
        val clock = TestClock(now)
        val auto = AtomicBoolean(false)
        transport.handler = { RawHttpResponse(200, emptyMap(), manifest("3.1.0", 7)) }
        val c = coordinator(storage, transport, clock, autoEnabled = auto)

        c.maybeAutoCheck()
        Thread.sleep(60)
        assertEquals("默认关闭时不发请求", 0, transport.requests.size)
        assertTrue(c.state.value is UpdateState.Idle)

        auto.set(true)
        c.maybeAutoCheck()
        await { c.state.value is UpdateState.Available && (c.state.value as UpdateState.Available).checkedAt == now }
        assertEquals(1, transport.requests.size)
        assertEquals(1, storage.attempts)

        // 23 小时后：不满足 24 小时，不发请求
        clock.value = now + 23 * 3600_000L
        c.maybeAutoCheck()
        Thread.sleep(60)
        assertEquals(1, transport.requests.size)

        // 满 24 小时：再次自动检查一次
        clock.value = now + 24 * 3600_000L
        c.maybeAutoCheck()
        await { c.state.value is UpdateState.Available && (c.state.value as UpdateState.Available).checkedAt == clock.value }
        assertEquals(2, transport.requests.size)
        assertEquals(2, storage.attempts)
        assertEquals(clock.value, storage.lastTryAt)

        // 打开开关时也走同一 24 小时判断：最近尝试在 2 小时前，不立即请求
        val storage2 = FakeStorage().apply {
            lastTryAt = now - 2 * 3600_000L
            lastSuccessAt = now - 2 * 3600_000L
            cached = CachedRelease(
                tag = "v3.1.0", name = "v3.1.0", url = UpdateEndpoints.releaseUrlForTag("v3.1.0"),
                publishedAt = "2026-12-22T08:26:40Z", versionName = "3.1.0", versionCode = 7, source = "PAGES",
                checkedAt = now - 2 * 3600_000L,
            )
        }
        val transport2 = FakeTransport()
        transport2.handler = { RawHttpResponse(200, emptyMap(), manifest("3.1.0", 7)) }
        val c2 = coordinator(storage2, transport2, TestClock(now), autoEnabled = AtomicBoolean(true))
        c2.maybeAutoCheck()
        Thread.sleep(60)
        assertEquals("开关打开时距上次尝试仅 2 小时，不重复检查", 0, transport2.requests.size)
        assertTrue(c2.state.value is UpdateState.Available)
        assertTrue((c2.state.value as UpdateState.Available).fromCache)
    }

    @Test
    fun manualDebounce30s_thenAllowsAgain_andClockRollbackDoesNotBlock() {
        val storage = FakeStorage()
        val transport = FakeTransport()
        val clock = TestClock(now)
        transport.handler = { RawHttpResponse(200, emptyMap(), manifest("3.1.0", 7)) }
        val c = coordinator(storage, transport, clock)

        c.checkNow()
        await { c.state.value is UpdateState.Available && (c.state.value as UpdateState.Available).checkedAt == now }
        assertEquals(1, transport.requests.size)
        assertEquals(1, storage.attempts)
        assertEquals(now, storage.lastTryAt)

        // 30 秒内重复点击：复用当前状态，不发请求，也不刷新最近尝试
        c.checkNow()
        Thread.sleep(60)
        assertEquals(1, transport.requests.size)
        assertEquals(1, storage.attempts)
        assertEquals(now, storage.lastTryAt)

        clock.value = now + 29_999L
        c.checkNow()
        Thread.sleep(60)
        assertEquals(1, transport.requests.size)

        // 满 30 秒后可重新请求
        clock.value = now + 30_000L
        c.checkNow()
        await { c.state.value is UpdateState.Available && (c.state.value as UpdateState.Available).checkedAt == clock.value }
        assertEquals(2, transport.requests.size)
        assertEquals(2, storage.attempts)

        // 设备时钟回拨（now < lastTryAt）不拦手动重试
        clock.value = now - 100_000L
        c.checkNow()
        await { c.state.value is UpdateState.Available && (c.state.value as UpdateState.Available).checkedAt == clock.value }
        assertEquals(3, transport.requests.size)
        assertEquals(clock.value, storage.lastTryAt)
    }

    @Test
    fun concurrentClicksShareOneTask_andCancelImmediateRetryLateResponseCannotOverwrite() {
        val storage = FakeStorage()
        val transport = FakeTransport()
        val clock = TestClock(now)
        val firstStarted = CountDownLatch(1)
        val releaseFirst = CountDownLatch(1)
        val secondStarted = CountDownLatch(1)
        val releaseSecond = CountDownLatch(1)
        val callCount = AtomicInteger(0)
        val cancelCallbacks = AtomicInteger(0)
        transport.handler = { _ ->
            if (callCount.incrementAndGet() == 1) {
                firstStarted.countDown()
                releaseFirst.await(5, TimeUnit.SECONDS)
                RawHttpResponse(200, emptyMap(), manifest("3.0.0", 6)) // 迟到的旧响应
            } else {
                secondStarted.countDown()
                releaseSecond.await(5, TimeUnit.SECONDS)
                RawHttpResponse(200, emptyMap(), manifest("3.1.0", 7))
            }
        }
        val c = coordinator(storage, transport, clock, onCancel = { cancelCallbacks.incrementAndGet() })

        // 连点三次：只启动一个任务、只发一笔请求
        c.checkNow()
        assertTrue(firstStarted.await(2, TimeUnit.SECONDS))
        await { c.state.value is UpdateState.Checking }
        c.checkNow()
        c.checkNow()
        Thread.sleep(50)
        assertEquals(1, transport.requests.size)
        assertEquals("同一轮只记录一次尝试", 1, storage.attempts)
        assertEquals(1, callCount.get())

        // 取消：立刻回到可重试状态、断连回调触发、不发备用请求、不刷新成功时间
        c.cancelCheck()
        val canceled = c.state.value as UpdateState.Failed
        assertEquals(UpdateErrorKind.CANCELED, canceled.kind)
        assertEquals(1, cancelCallbacks.get())
        assertEquals(1, transport.requests.size)
        assertEquals(0L, storage.lastSuccessAt)
        assertNull(storage.cached)

        // 取消后允许立即重试（距上次请求不足 30 秒也放行）
        clock.value = now + 1000L
        c.checkNow()
        assertTrue(secondStarted.await(2, TimeUnit.SECONDS))
        await { c.state.value is UpdateState.Checking }
        assertEquals(2, transport.requests.size)
        assertEquals(2, storage.attempts)
        assertEquals(clock.value, storage.lastTryAt)

        // 此时旧的第一次请求迟到返回：不能覆盖新的「检查中」，也不能写成功时间或缓存
        releaseFirst.countDown()
        Thread.sleep(150)
        assertTrue("迟到旧响应不得覆盖新的检查状态", c.state.value is UpdateState.Checking)
        assertEquals(0L, storage.lastSuccessAt)
        assertNull(storage.cached)
        assertEquals(2, storage.attempts)

        // 新请求完成后得到新结果
        releaseSecond.countDown()
        await { c.state.value is UpdateState.Available }
        val a = c.state.value as UpdateState.Available
        assertEquals("3.1.0", a.latestVersion)
        assertEquals(clock.value, a.checkedAt)
        assertEquals(clock.value, storage.lastSuccessAt)
        assertEquals("3.1.0", storage.cached?.versionName)
        assertEquals(clock.value, storage.lastTryAt)
        assertEquals("旧响应迟到后仍不覆盖新结果", "3.1.0", storage.cached?.versionName)

        // 完成后 30 秒内再次点击：复用当前结果
        clock.value += 1000L
        c.checkNow()
        Thread.sleep(60)
        assertEquals(2, transport.requests.size)
    }

    @Test
    fun ignoreOnlyAffectsHint_andManualCheckStillShowsVersion() {
        val storage = FakeStorage()
        val transport = FakeTransport()
        val clock = TestClock(now)
        transport.handler = { RawHttpResponse(200, emptyMap(), manifest("3.1.0", 7)) }
        val c = coordinator(storage, transport, clock)
        c.checkNow()
        await { c.state.value is UpdateState.Available }
        assertFalse((c.state.value as UpdateState.Available).ignored)

        c.ignoreVersion("3.1.0")
        assertEquals("3.1.0", storage.ignoredVersion)
        assertTrue((c.state.value as UpdateState.Available).ignored)

        c.unignoreVersion()
        assertEquals("", storage.ignoredVersion)
        assertFalse((c.state.value as UpdateState.Available).ignored)

        // 重新加载时沿用忽略标记；手动检查仍能看到新版本
        c.ignoreVersion("3.1.0")
        val restored = coordinator(storage, transport, TestClock(now + 100_000L))
        val cached = restored.state.value as UpdateState.Available
        assertTrue(cached.fromCache)
        assertTrue(cached.ignored)
        clock.value = now + 31_000L
        restored.checkNow()
        await { restored.state.value is UpdateState.Available && !(restored.state.value as UpdateState.Available).fromCache }
        assertTrue((restored.state.value as UpdateState.Available).ignored)
        assertEquals("3.1.0", (restored.state.value as UpdateState.Available).latestVersion)
    }
}