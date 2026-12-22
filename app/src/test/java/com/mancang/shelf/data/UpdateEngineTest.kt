package com.mancang.shelf.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.SocketTimeoutException
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** 3.1 双渠道检查引擎单测：请求次数、提示文案、等待、缓存、304、冲突、排序与总时间预算。 */
class UpdateEngineTest {
    private val now = 1_800_000_000_000L

    private class TestClock(var value: Long) : UpdateClock {
        override fun now(): Long = value
    }

    private data class Req(
        val url: String,
        val accept: String,
        val etag: String?,
        val lastModified: String?,
        val timeoutMs: Int,
        val maxBytes: Int,
    )

    private class FakeTransport(val onRequest: (Req) -> Unit = {}) : UpdateTransport {
        val requests = ArrayList<Req>()
        var handler: (Req) -> RawHttpResponse = { error("unexpected request: ${it.url}") }

        override fun get(
            url: String,
            accept: String,
            etag: String?,
            lastModified: String?,
            timeoutMs: Int,
            maxBytes: Int,
        ): RawHttpResponse {
            val req = Req(url, accept, etag, lastModified, timeoutMs, maxBytes)
            requests.add(req)
            onRequest(req)
            return handler(req)
        }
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

    private class Env(initialNow: Long) {
        val clock = TestClock(initialNow)
        val storage = FakeStorage()
        val transport = FakeTransport()
        val engine = UpdateEngine(transport, storage, clock)
    }

    private fun manifest(
        versionName: String = "3.1.0",
        versionCode: Int = 7,
        tag: String = "v$versionName",
        notes: String = "更新说明",
    ): String =
        """{"schemaVersion":1,"packageName":"com.mancang.shelf","channel":"stable","versionName":"$versionName","versionCode":$versionCode,"tag":"$tag","publishedAt":"2026-12-22T08:26:40Z","notes":"$notes"}"""

    private fun apiJson(
        versionName: String = "3.1.0",
        tag: String = "v$versionName",
        prerelease: Boolean = false,
        draft: Boolean = false,
        assetName: String = "mancang-v$versionName.apk",
        assetExists: Boolean = true,
        body: String = "备用接口说明",
    ): String {
        val assets = if (assetExists) """[{"name":"$assetName","size":12345}]""" else "[]"
        return """{"tag_name":"$tag","name":"漫藏 $tag","body":"$body","published_at":"2026-12-22T08:26:40Z","draft":$draft,"prerelease":$prerelease,"assets":$assets}"""
    }

    private fun httpDate(ms: Long): String =
        DateTimeFormatter.RFC_1123_DATE_TIME.format(Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC))

    private fun preloadCache(
        storage: FakeStorage,
        versionName: String,
        code: Int? = null,
        checkedAt: Long,
        source: String = "PAGES",
    ) {
        storage.cached = CachedRelease(
            tag = "v$versionName",
            name = "漫藏 v$versionName",
            notes = "old notes",
            url = UpdateEndpoints.releaseUrlForTag("v$versionName"),
            publishedAt = "2026-12-20T00:00:00Z",
            versionName = versionName,
            versionCode = code,
            source = source,
            checkedAt = checkedAt,
        )
        storage.lastSuccessAt = checkedAt
        storage.lastTryAt = checkedAt
    }

    @Test
    fun u01_primarySuccess_zeroApiRequestsAndAtomicSuccess() = runBlocking {
        val env = Env(now)
        env.transport.handler = { req ->
            assertEquals(UpdateEndpoints.PAGES_URL, req.url)
            assertEquals("application/json", req.accept)
            RawHttpResponse(
                200,
                mapOf("ETag" to "etag-p", "Last-Modified" to "lm-p"),
                manifest("3.1.0", 7, notes = "新版本说明"),
            )
        }
        val state = env.engine.runCheck(InstalledVersion("3.0.0", 6))
        assertTrue(state is UpdateState.Available)
        val a = state as UpdateState.Available
        assertEquals("3.1.0", a.latestVersion)
        assertEquals(7, a.latestVersionCode)
        assertEquals(UpdateSource.PAGES, a.source)
        assertFalse(a.fromCache)
        assertFalse(a.ignored)
        assertEquals(now, a.checkedAt)
        assertEquals(now, a.lastTryAt)
        assertEquals(now, a.lastSuccessAt)
        assertEquals(UpdateEndpoints.releaseUrlForTag("v3.1.0"), a.releaseUrl)
        assertEquals("新版本说明", a.notes)

        assertEquals("只有主渠道发出一笔请求", 1, env.transport.requests.size)
        assertNull("首次请求不携带验证标记", env.transport.requests[0].etag)
        assertEquals(UpdateEndpoints.PAGES_TIMEOUT_MS, env.transport.requests[0].timeoutMs)
        assertEquals(UpdateEndpoints.MAX_MANIFEST_BYTES, env.transport.requests[0].maxBytes)
        assertEquals("同一轮只记录一次尝试", 1, env.storage.attempts)
        assertEquals(now, env.storage.lastTryAt)
        assertEquals(now, env.storage.lastSuccessAt)
        val cached = env.storage.cached!!
        assertEquals("v3.1.0", cached.tag)
        assertEquals("3.1.0", cached.versionName)
        assertEquals(7, cached.versionCode)
        assertEquals("PAGES", cached.source)
        assertEquals(now, cached.checkedAt)
        val pages = env.storage.channelStates[UpdateChannel.PAGES]!!
        assertEquals("etag-p", pages.http.etag)
        assertEquals("lm-p", pages.http.lastModified)
        assertEquals(UpdateEndpoints.PAGES_URL, pages.http.url)
        assertEquals("3.1.0", pages.http.candidate?.versionName)
        assertTrue(pages.limit.allows(now))
        assertNull("主渠道成功时不保存/触碰 API 渠道状态", env.storage.channelStates[UpdateChannel.API])
    }

    @Test
    fun u02_sameNameAndCodeIsUpToDate() = runBlocking {
        val env = Env(now)
        env.transport.handler = { RawHttpResponse(200, emptyMap(), manifest("3.1.0", 7)) }
        val state = env.engine.runCheck(InstalledVersion("3.1.0", 7))
        assertTrue(state is UpdateState.UpToDate)
        val u = state as UpdateState.UpToDate
        assertEquals("3.1.0", u.latestVersion)
        assertEquals(UpdateSource.PAGES, u.source)
        assertFalse(u.fromCache)
        assertNull(u.note)
        assertEquals(1, env.transport.requests.size)
        assertEquals(now, env.storage.lastSuccessAt)
    }

    @Test
    fun u03_primaryConflict_callsApiOnce_sameTagConflictIsNotBypassed() = runBlocking {
        val env = Env(now)
        env.transport.handler = { req ->
            if (req.url == UpdateEndpoints.PAGES_URL) {
                RawHttpResponse(200, emptyMap(), manifest("3.0.0", 7)) // 同名不同 versionCode
            } else {
                RawHttpResponse(200, emptyMap(), apiJson("3.0.0"))
            }
        }
        val state = env.engine.runCheck(InstalledVersion("3.0.0", 6))
        assertTrue(state is UpdateState.Failed)
        val f = state as UpdateState.Failed
        assertEquals(UpdateErrorKind.CONFLICT, f.kind)
        assertTrue(f.message.contains("不能绕过核对"))
        assertEquals(UpdateErrorKind.CONFLICT, f.primaryFailure?.kind)
        assertEquals(UpdateErrorKind.CONFLICT, f.apiFailure?.kind)
        assertEquals(2, env.transport.requests.size)
        assertEquals(1, env.storage.attempts)
        assertEquals("失败不改写最近成功时间", 0L, env.storage.lastSuccessAt)
        assertNull("失败不写入新缓存", env.storage.cached)
        assertEquals(now, env.storage.lastTryAt)
    }

    @Test
    fun primaryConflict_apiHigherResolvesThroughValidatedTag() = runBlocking {
        val env = Env(now)
        env.transport.handler = { req ->
            if (req.url == UpdateEndpoints.PAGES_URL) {
                RawHttpResponse(200, emptyMap(), manifest("3.1.0", 5)) // 版本名更高但 versionCode 更低
            } else {
                RawHttpResponse(200, emptyMap(), apiJson("3.2.0"))
            }
        }
        val state = env.engine.runCheck(InstalledVersion("3.0.0", 6))
        assertTrue(state is UpdateState.Available)
        val a = state as UpdateState.Available
        assertEquals("3.2.0", a.latestVersion)
        assertEquals(UpdateSource.API, a.source)
        assertEquals(UpdateEndpoints.releaseUrlForTag("v3.2.0"), a.releaseUrl)
        assertNull(a.latestVersionCode)
        assertEquals("API", env.storage.cached?.source)
        assertEquals(2, env.transport.requests.size)
    }

    @Test
    fun u04_pagesTimeout_apiSuccess_savesApiAndSingleAttempt() = runBlocking {
        val env = Env(now)
        env.transport.handler = { req ->
            if (req.url == UpdateEndpoints.PAGES_URL) throw SocketTimeoutException("pages slow")
            RawHttpResponse(200, mapOf("ETag" to "etag-a"), apiJson("3.1.0"))
        }
        val state = env.engine.runCheck(InstalledVersion("3.0.0", 6))
        assertTrue(state is UpdateState.Available)
        val a = state as UpdateState.Available
        assertEquals(UpdateSource.API, a.source)
        assertEquals(null, a.latestVersionCode)
        assertEquals(UpdateEndpoints.releaseUrlForTag("v3.1.0"), a.releaseUrl)
        assertEquals(2, env.transport.requests.size)
        assertEquals(UpdateEndpoints.API_URL, env.transport.requests[1].url)
        assertEquals(UpdateEndpoints.API_TIMEOUT_MS, env.transport.requests[1].timeoutMs)
        assertEquals(UpdateEndpoints.MAX_API_BYTES, env.transport.requests[1].maxBytes)
        assertEquals(1, env.storage.attempts)
        assertEquals(now, env.storage.lastTryAt)
        assertEquals(now, env.storage.lastSuccessAt)
        assertEquals("3.1.0", env.storage.cached?.versionName)
        assertNull(env.storage.cached?.versionCode)
        assertEquals("API", env.storage.cached?.source)
        assertEquals("etag-a", env.storage.channelStates[UpdateChannel.API]?.http?.etag)
    }

    @Test
    fun pagesHtmlOrInvalidContent_switchesToApi() = runBlocking {
        val env = Env(now)
        env.transport.handler = { req ->
            if (req.url == UpdateEndpoints.PAGES_URL) RawHttpResponse(200, emptyMap(), "<html>404</html>")
            else RawHttpResponse(404, emptyMap(), "{}")
        }
        val state = env.engine.runCheck(InstalledVersion("3.0.0", 6))
        assertTrue(state is UpdateState.Failed)
        val f = state as UpdateState.Failed
        assertEquals(UpdateErrorKind.NOT_FOUND, f.kind)
        assertEquals(UpdateErrorKind.LIST_UNAVAILABLE, f.primaryFailure?.kind)
        assertEquals(UpdateErrorKind.NOT_FOUND, f.apiFailure?.kind)
        assertTrue(f.message.contains("版本清单不可用"))
        assertTrue(f.message.contains("备用接口没有取得可用的正式发布信息"))
        assertEquals(2, env.transport.requests.size)
        assertEquals(0L, env.storage.lastSuccessAt)
        assertNull(env.storage.cached)
    }

    @Test
    fun u05_timeoutPlusMajorRateLimit_showsExactRetryTime() = runBlocking {
        val env = Env(now)
        val resetEpoch = now / 1000 + 3600
        env.transport.handler = { req ->
            if (req.url == UpdateEndpoints.PAGES_URL) {
                throw SocketTimeoutException("pages slow")
            } else {
                RawHttpResponse(
                    403,
                    mapOf("X-RateLimit-Remaining" to "0", "X-RateLimit-Reset" to resetEpoch.toString()),
                    """{"message":"API rate limit exceeded"}""",
                )
            }
        }
        val state = env.engine.runCheck(InstalledVersion("3.0.0", 6))
        assertTrue(state is UpdateState.Failed)
        val f = state as UpdateState.Failed
        val retryAt = now + 3600_000L
        assertEquals(UpdateErrorKind.RATE_LIMIT, f.kind)
        assertEquals("版本清单请求超时，备用接口预计${UpdateRetryTime.format(retryAt, now)} 后可重试。", f.message)
        assertEquals(UpdateErrorKind.TIMEOUT, f.primaryFailure?.kind)
        assertEquals(UpdateErrorKind.RATE_LIMIT, f.apiFailure?.kind)
        assertEquals(retryAt, f.retryAt)
        assertEquals(retryAt, f.apiFailure?.retryAt)
        assertEquals(RetryKind.SERVER_RESET, f.apiFailure?.retryKind)
        assertEquals(2, env.transport.requests.size)
        assertEquals(1, env.storage.attempts)
        val apiLimit = env.storage.channelStates[UpdateChannel.API]!!.limit
        assertEquals(retryAt, apiLimit.nextAllowedAt)
        assertEquals(1, apiLimit.consecutive)
        assertEquals(RetryKind.SERVER_RESET, apiLimit.retryKind)
        assertEquals(3600L, apiLimit.retrySeconds)
        assertEquals(0L, env.storage.lastSuccessAt)
        assertNull(env.storage.cached)
    }

    @Test
    fun majorRateLimitWaitsForLaterOfResetAndRetryAfter() = runBlocking {
        val env = Env(now)
        env.transport.handler = { req ->
            if (req.url == UpdateEndpoints.PAGES_URL) {
                throw SocketTimeoutException("pages slow")
            } else {
                RawHttpResponse(
                    403,
                    mapOf(
                        "X-RateLimit-Remaining" to "0",
                        "X-RateLimit-Reset" to (now / 1000 + 3600).toString(),
                        "Retry-After" to "7200",
                    ),
                    "API rate limit exceeded",
                )
            }
        }
        val f = env.engine.runCheck(InstalledVersion("3.0.0", 6)) as UpdateState.Failed
        val expected = now + 7200_000L
        assertEquals(expected, f.apiFailure?.retryAt)
        assertEquals(RetryKind.RETRY_AFTER, f.apiFailure?.retryKind)
        assertEquals(expected, f.retryAt)
        assertEquals(expected, env.storage.channelStates[UpdateChannel.API]?.limit?.nextAllowedAt)
    }

    @Test
    fun resetHeaderUsesServerDateWhenDeviceClockIsSkewed() = runBlocking {
        val env = Env(now)
        val serverNow = now - 3_600_000L // 服务器比设备慢 1 小时
        val resetEpoch = serverNow / 1000 + 600
        env.transport.handler = { req ->
            if (req.url == UpdateEndpoints.PAGES_URL) RawHttpResponse(503, emptyMap(), "down")
            else RawHttpResponse(
                403,
                mapOf(
                    "X-RateLimit-Remaining" to "0",
                    "X-RateLimit-Reset" to resetEpoch.toString(),
                    "Date" to httpDate(serverNow),
                ),
                "API rate limit exceeded",
            )
        }
        val f = env.engine.runCheck(InstalledVersion("3.0.0", 6)) as UpdateState.Failed
        // Reset 秒是 UTC，且按 Date 头校正到设备时钟：600 秒后，而不是 resetEpoch - 设备 now（-3000 秒后）
        assertEquals(now + 600_000L, f.apiFailure?.retryAt)
        assertEquals(now + 600_000L, env.storage.channelStates[UpdateChannel.API]?.limit?.nextAllowedAt)
        assertEquals(UpdateErrorKind.RATE_LIMIT, f.kind)
    }

    @Test
    fun secondaryRateLimitAndOrdinary403AreDistinguished() = runBlocking {
        // 次要限流：优先 Retry-After
        val env1 = Env(now)
        env1.transport.handler = { req ->
            if (req.url == UpdateEndpoints.PAGES_URL) throw SocketTimeoutException("pages slow")
            else RawHttpResponse(403, mapOf("Retry-After" to "120"), "You have exceeded a secondary rate limit.")
        }
        val f1 = env1.engine.runCheck(InstalledVersion("3.0.0", 6)) as UpdateState.Failed
        assertEquals(UpdateErrorKind.RATE_LIMIT, f1.kind)
        assertEquals(now + 120_000L, f1.apiFailure?.retryAt)
        assertEquals(RetryKind.RETRY_AFTER, f1.apiFailure?.retryKind)
        assertEquals(1, env1.storage.channelStates[UpdateChannel.API]?.limit?.consecutive)

        // 普通 403：不显示额度耗尽，不编造恢复时间
        val env2 = Env(now)
        env2.transport.handler = { req ->
            RawHttpResponse(403, mapOf("X-RateLimit-Remaining" to "42"), """{"message":"Resource not accessible"}""")
        }
        val f2 = env2.engine.runCheck(InstalledVersion("3.0.0", 6)) as UpdateState.Failed
        assertEquals(UpdateErrorKind.FORBIDDEN, f2.kind)
        assertTrue(f2.message.contains("版本清单服务拒绝了访问"))
        assertTrue(f2.message.contains("备用接口访问被拒绝"))
        assertFalse(f2.message.contains("额度"))
        assertFalse(f2.message.contains("预计"))
        assertNull(f2.retryAt)
        assertNull(f2.primaryFailure?.retryAt)
        assertNull(f2.apiFailure?.retryAt)
        assertNull(env2.storage.channelStates[UpdateChannel.API]?.limit?.takeIf { it.nextAllowedAt > 0 })
        assertEquals(0, env2.storage.channelStates[UpdateChannel.API]?.limit?.consecutive ?: 0)
    }

    @Test
    fun ordinary403WithRetryAfterIsHonoredWithoutCountingAsRateLimit() = runBlocking {
        val env = Env(now)
        env.transport.handler = { req ->
            if (req.url == UpdateEndpoints.PAGES_URL) {
                RawHttpResponse(403, mapOf("Retry-After" to "45"), "Forbidden")
            } else {
                RawHttpResponse(404, emptyMap(), "{}")
            }
        }
        val f = env.engine.runCheck(InstalledVersion("3.0.0", 6)) as UpdateState.Failed
        val pagesLimit = env.storage.channelStates[UpdateChannel.PAGES]!!.limit
        assertEquals(now + 45_000L, pagesLimit.nextAllowedAt)
        assertEquals(0, pagesLimit.consecutive)
        assertEquals(RetryKind.RETRY_AFTER, pagesLimit.retryKind)
        assertEquals(now + 45_000L, f.retryAt)
        assertEquals(2, env.transport.requests.size)

        // 45 秒内重试：主渠道等待期内跳过（零请求），只请求备用接口一次
        env.clock.value = now + 10_000L
        val f2 = env.engine.runCheck(InstalledVersion("3.0.0", 6)) as UpdateState.Failed
        assertEquals(3, env.transport.requests.size)
        assertEquals(UpdateEndpoints.API_URL, env.transport.requests.last().url)
        assertEquals(true, f2.primaryFailure?.skipped)
        assertEquals(0, env.storage.channelStates[UpdateChannel.PAGES]!!.limit.consecutive)
    }

    @Test
    fun u06_429DoesNotClaimApiQuotaExhausted() = runBlocking {
        val env = Env(now)
        env.transport.handler = { RawHttpResponse(429, emptyMap(), "Too Many Requests") }
        val f = env.engine.runCheck(InstalledVersion("3.0.0", 6)) as UpdateState.Failed
        assertEquals(UpdateErrorKind.RATE_LIMIT, f.kind)
        assertTrue(f.message.contains("版本清单请求受到限制，建议 1 分钟后重试"))
        assertTrue(f.message.contains("备用接口建议 1 分钟后重试"))
        assertFalse(f.message.contains("每小时"))
        assertFalse(f.message.contains("API 额度"))
        assertFalse(f.message.contains("api.github.com"))
        val p = env.storage.channelStates[UpdateChannel.PAGES]!!.limit
        val a = env.storage.channelStates[UpdateChannel.API]!!.limit
        assertEquals(now + 60_000L, p.nextAllowedAt)
        assertEquals(now + 60_000L, a.nextAllowedAt)
        assertEquals(1, p.consecutive)
        assertEquals(1, a.consecutive)
        assertEquals(RetryKind.LOCAL_BACKOFF, p.retryKind)
        assertEquals(60L, p.retrySeconds)
        assertEquals(now + 60_000L, f.retryAt)
    }

    @Test
    fun u07_localBackoffIncrementsCapsAt30MinutesAndSuccessClearsCount() = runBlocking {
        val env = Env(now)
        env.transport.handler = { RawHttpResponse(429, emptyMap(), "Too Many Requests") }
        val expected = listOf(60L, 120L, 240L, 480L, 960L, 1800L, 1800L)
        for ((i, sec) in expected.withIndex()) {
            if (i > 0) env.clock.value = env.storage.channelStates[UpdateChannel.PAGES]!!.limit.nextAllowedAt
            val start = env.clock.value
            val f = env.engine.runCheck(InstalledVersion("3.0.0", 6)) as UpdateState.Failed
            assertEquals("第 ${i + 1} 次连续限流", i + 1, env.storage.channelStates[UpdateChannel.PAGES]!!.limit.consecutive)
            assertEquals(start + sec * 1000L, env.storage.channelStates[UpdateChannel.PAGES]!!.limit.nextAllowedAt)
            assertEquals(sec, f.primaryFailure?.retrySeconds)
            assertEquals("建议 ${sec / 60} 分钟后重试", f.primaryFailure?.message?.substringAfter("版本清单请求受到限制，"))
        }
        // 两渠道等待都被清掉后，成功一次清除该渠道连续限流计数
        env.clock.value = env.storage.channelStates[UpdateChannel.PAGES]!!.limit.nextAllowedAt
        env.transport.handler = { req ->
            if (req.url == UpdateEndpoints.PAGES_URL) RawHttpResponse(404, emptyMap(), "{}")
            else RawHttpResponse(200, emptyMap(), apiJson("3.1.0"))
        }
        val ok = env.engine.runCheck(InstalledVersion("3.0.0", 6))
        assertTrue(ok is UpdateState.Available)
        val apiLimit = env.storage.channelStates[UpdateChannel.API]!!.limit
        assertEquals(0, apiLimit.consecutive)
        assertEquals(0L, apiLimit.nextAllowedAt)
        assertEquals(UpdateSource.API, (ok as UpdateState.Available).source)
    }

    @Test
    fun u08_bothChannelsWaiting_zeroRequestsAndNoAttemptUpdate() = runBlocking {
        val env = Env(now)
        env.storage.lastTryAt = now - 10_000L
        env.storage.lastSuccessAt = now - 999_000L
        env.storage.channelStates[UpdateChannel.PAGES] = StoredChannelState(
            limit = ChannelLimit(now + 600_000L, 2, RetryKind.SERVER_RESET, 600L),
        )
        env.storage.channelStates[UpdateChannel.API] = StoredChannelState(
            limit = ChannelLimit(now + 120_000L, 1, RetryKind.LOCAL_BACKOFF, 120L),
        )
        val f = env.engine.runCheck(InstalledVersion("3.0.0", 6)) as UpdateState.Failed
        assertEquals(UpdateErrorKind.WAITING, f.kind)
        assertTrue(f.bothWaiting)
        assertEquals(0, env.transport.requests.size)
        assertEquals(0, env.storage.attempts)
        assertEquals(now - 10_000L, env.storage.lastTryAt)
        assertEquals(now + 120_000L, f.retryAt)
        assertTrue(f.primaryFailure?.skipped == true)
        assertTrue(f.apiFailure?.skipped == true)
        assertTrue(f.message.contains("两个渠道都在等待期内"))
        assertTrue(f.message.contains("2 分钟后重试"))
    }

    @Test
    fun waitingApiSkippedOnlyPagesRequested() = runBlocking {
        val env = Env(now)
        env.storage.channelStates[UpdateChannel.API] = StoredChannelState(
            limit = ChannelLimit(now + 600_000L, 1, RetryKind.SERVER_RESET, 600L),
        )
        env.transport.handler = { RawHttpResponse(503, emptyMap(), "down") }
        val f = env.engine.runCheck(InstalledVersion("3.0.0", 6)) as UpdateState.Failed
        assertEquals(1, env.transport.requests.size)
        assertEquals(UpdateEndpoints.PAGES_URL, env.transport.requests[0].url)
        assertEquals(true, f.apiFailure?.skipped)
        assertEquals(now + 600_000L, f.retryAt)
        assertEquals(now + 600_000L, env.storage.channelStates[UpdateChannel.API]?.limit?.nextAllowedAt)
        assertEquals(1, env.storage.channelStates[UpdateChannel.API]?.limit?.consecutive)

        // 主渠道成功时：零 API 请求，且不清除 API 未到期限制
        val env2 = Env(now)
        env2.storage.channelStates[UpdateChannel.API] = StoredChannelState(
            limit = ChannelLimit(now + 600_000L, 1, RetryKind.SERVER_RESET, 600L),
        )
        env2.transport.handler = { RawHttpResponse(200, emptyMap(), manifest("3.1.0", 7)) }
        val ok = env2.engine.runCheck(InstalledVersion("3.0.0", 6)) as UpdateState.Available
        assertEquals(1, env2.transport.requests.size)
        assertEquals(UpdateSource.PAGES, ok.source)
        assertEquals(now + 600_000L, env2.storage.channelStates[UpdateChannel.API]?.limit?.nextAllowedAt)
    }

    @Test
    fun u10_singleLowerResponseIsStale_keepsNewerCacheAndSuccessTime() = runBlocking {
        val env = Env(now)
        val old = now - 5_000_000L
        preloadCache(env.storage, "3.2.0", 99, checkedAt = old)
        env.transport.handler = { req ->
            if (req.url == UpdateEndpoints.PAGES_URL) RawHttpResponse(200, emptyMap(), manifest("3.1.0", 7))
            else RawHttpResponse(404, emptyMap(), "{}")
        }
        val f = env.engine.runCheck(InstalledVersion("3.0.0", 6)) as UpdateState.Failed
        assertEquals(UpdateErrorKind.STALE, f.kind)
        assertTrue(f.message.contains("版本信息可能尚未同步"))
        assertEquals("3.2.0", f.lastCached?.versionName)
        assertEquals("保留上次缓存", "3.2.0", env.storage.cached?.versionName)
        assertEquals(old, env.storage.lastSuccessAt)
        assertEquals(now, env.storage.lastTryAt)
        assertEquals(2, env.transport.requests.size)
        assertEquals(1, env.storage.attempts)
    }

    @Test
    fun singleLowerThanInstalledIsStaleWithoutCache() = runBlocking {
        val env = Env(now)
        env.transport.handler = { req ->
            if (req.url == UpdateEndpoints.PAGES_URL) RawHttpResponse(200, emptyMap(), manifest("3.1.0", 7))
            else RawHttpResponse(404, emptyMap(), "{}")
        }
        val f = env.engine.runCheck(InstalledVersion("3.2.0", 9)) as UpdateState.Failed
        assertEquals(UpdateErrorKind.STALE, f.kind)
        assertTrue(f.message.contains("版本信息可能尚未同步"))
        assertTrue(f.primaryFailure?.detail?.contains("已安装 v3.2.0") == true)
        assertNull(env.storage.cached)
        assertEquals(0L, env.storage.lastSuccessAt)
        assertEquals(1, env.storage.attempts)
    }

    @Test
    fun apiLowerThanNewerCacheIsStale() = runBlocking {
        val env = Env(now)
        val old = now - 5_000_000L
        preloadCache(env.storage, "3.2.0", 99, checkedAt = old)
        env.transport.handler = { req ->
            if (req.url == UpdateEndpoints.PAGES_URL) RawHttpResponse(404, emptyMap(), "{}")
            else RawHttpResponse(200, emptyMap(), apiJson("3.1.0"))
        }
        val f = env.engine.runCheck(InstalledVersion("3.0.0", 6)) as UpdateState.Failed
        assertEquals(UpdateErrorKind.STALE, f.kind)
        assertTrue(f.message.contains("上次确认的 v3.2.0"))
        assertEquals("3.2.0", f.lastCached?.versionName)
        assertEquals("3.2.0", env.storage.cached?.versionName)
        assertEquals(old, env.storage.lastSuccessAt)
        assertEquals(2, env.transport.requests.size)
    }

    @Test
    fun u11_bothChannelsSameLowerFormalVersionReplacesOldNewerCacheNoDowngrade() = runBlocking {
        val env = Env(now)
        val old = now - 5_000_000L
        preloadCache(env.storage, "3.2.0", 99, checkedAt = old)
        env.transport.handler = { req ->
            if (req.url == UpdateEndpoints.PAGES_URL) RawHttpResponse(200, emptyMap(), manifest("3.0.0", 6))
            else RawHttpResponse(200, emptyMap(), apiJson("3.0.0"))
        }
        val state = env.engine.runCheck(InstalledVersion("3.0.0", 6))
        assertTrue(state is UpdateState.UpToDate)
        val u = state as UpdateState.UpToDate
        assertEquals("3.0.0", u.latestVersion)
        assertEquals(UpdateSource.BOTH, u.source)
        assertNull("公开版本与本机一致时不再提示升级", u.note)
        assertEquals(now, u.checkedAt)
        assertEquals(now, env.storage.lastSuccessAt)
        assertEquals("3.0.0", env.storage.cached?.versionName)
        assertEquals("BOTH", env.storage.cached?.source)
        assertEquals(6, env.storage.cached?.versionCode)
        assertEquals(2, env.transport.requests.size)
    }

    @Test
    fun bothChannelsSameLowerThanInstalledIsUpToDateWithNote() = runBlocking {
        val env = Env(now)
        env.transport.handler = { req ->
            if (req.url == UpdateEndpoints.PAGES_URL) RawHttpResponse(200, emptyMap(), manifest("3.0.0", 6))
            else RawHttpResponse(200, emptyMap(), apiJson("3.0.0"))
        }
        val u = env.engine.runCheck(InstalledVersion("3.1.0", 7)) as UpdateState.UpToDate
        assertEquals("3.0.0", u.latestVersion)
        assertEquals(UpdateSource.BOTH, u.source)
        assertEquals("已安装版本高于当前公开版本（v3.0.0）", u.note)
        assertEquals(now, env.storage.lastSuccessAt)
        assertEquals("3.0.0", env.storage.cached?.versionName)
    }

    @Test
    fun u12_apiMissingApkIsApkUnavailableAndKeepsCache() = runBlocking {
        val env = Env(now)
        val old = now - 5_000_000L
        preloadCache(env.storage, "3.0.0", 6, checkedAt = old)
        env.transport.handler = { req ->
            if (req.url == UpdateEndpoints.PAGES_URL) RawHttpResponse(503, emptyMap(), "down")
            else RawHttpResponse(200, mapOf("ETag" to "e-bad"), apiJson("3.1.0", assetExists = false))
        }
        val f = env.engine.runCheck(InstalledVersion("3.0.0", 6)) as UpdateState.Failed
        assertEquals(UpdateErrorKind.APK_UNAVAILABLE, f.kind)
        assertTrue(f.message.contains("正式安装包暂不可用"))
        assertEquals("3.0.0", env.storage.cached?.versionName)
        assertEquals(old, env.storage.lastSuccessAt)
        assertNull("无效响应的内容不写入 304 缓存", env.storage.channelStates[UpdateChannel.API]?.http?.candidate)
        assertTrue(
            "无效响应不保存 ETag",
            env.storage.channelStates[UpdateChannel.API]?.http?.etag.isNullOrEmpty(),
        )
        assertEquals(2, env.transport.requests.size)
    }

    @Test
    fun draftPrereleaseAndNonStableApiTagsAreRejected() = runBlocking {
        for (body in listOf(
            apiJson("3.1.0", prerelease = true),
            apiJson("3.1.0", draft = true),
            apiJson("3.1.0", tag = "v3.1.0-beta.1"),
            apiJson("3.1.0", tag = "3.1.0"),
            apiJson("3.1.0", tag = "v3.1"),
        )) {
            val env = Env(now)
            env.transport.handler = { req ->
                if (req.url == UpdateEndpoints.PAGES_URL) RawHttpResponse(404, emptyMap(), "{}")
                else RawHttpResponse(200, emptyMap(), body)
            }
            val f = env.engine.runCheck(InstalledVersion("3.0.0", 6)) as UpdateState.Failed
            assertEquals(UpdateErrorKind.PARSE, f.kind)
            assertEquals("备用接口返回数据格式异常", f.apiFailure?.message)
            assertEquals(2, env.transport.requests.size)
            assertEquals(0L, env.storage.lastSuccessAt)
        }
    }

    @Test
    fun u13_pages304WithMatchingValidatorsReusesSameChannelContent_revalidatesSuccess() = runBlocking {
        val env = Env(now)
        var call = 0
        env.transport.handler = { req ->
            assertEquals(UpdateEndpoints.PAGES_URL, req.url)
            call++
            if (call == 1) {
                assertNull(req.etag)
                assertNull(req.lastModified)
                RawHttpResponse(200, mapOf("ETag" to "etag-p", "Last-Modified" to "lm-p"), manifest("3.1.0", 7))
            } else {
                assertEquals("etag-p", req.etag)
                assertEquals("lm-p", req.lastModified)
                RawHttpResponse(304, mapOf("ETag" to "etag-p2", "Last-Modified" to "lm-p2"), "")
            }
        }
        val first = env.engine.runCheck(InstalledVersion("3.0.0", 6)) as UpdateState.Available
        assertEquals(UpdateSource.PAGES, first.source)
        assertEquals(now, env.storage.lastSuccessAt)

        env.clock.value = now + 100_000L
        val second = env.engine.runCheck(InstalledVersion("3.0.0", 6)) as UpdateState.Available
        assertEquals(UpdateSource.PAGES, second.source)
        assertFalse(second.fromCache)
        assertEquals(now + 100_000L, second.checkedAt)
        assertEquals(now + 100_000L, env.storage.lastSuccessAt)
        assertEquals("3.1.0", env.storage.cached?.versionName)
        assertEquals(7, env.storage.cached?.versionCode)
        assertEquals(2, env.transport.requests.size)
        assertEquals("etag-p2", env.storage.channelStates[UpdateChannel.PAGES]!!.http.etag)
        assertEquals("lm-p2", env.storage.channelStates[UpdateChannel.PAGES]!!.http.lastModified)
    }

    @Test
    fun u13_304WithoutMatchingChannelCacheIsInvalid_switchesToApi() = runBlocking {
        val env = Env(now)
        env.transport.handler = { req ->
            if (req.url == UpdateEndpoints.PAGES_URL) {
                assertNull("没有同渠道缓存时不携带验证标记", req.etag)
                assertNull(req.lastModified)
                RawHttpResponse(304, mapOf("ETag" to "x"), "")
            } else {
                RawHttpResponse(200, emptyMap(), apiJson("3.1.0"))
            }
        }
        val a = env.engine.runCheck(InstalledVersion("3.0.0", 6)) as UpdateState.Available
        assertEquals(UpdateSource.API, a.source)
        assertEquals(2, env.transport.requests.size)
        assertEquals(now, env.storage.lastSuccessAt)
        assertEquals("API", env.storage.cached?.source)
        assertNull("无效 304 不写入主渠道 http 缓存", env.storage.channelStates[UpdateChannel.PAGES]?.http?.candidate)
    }

    @Test
    fun u13_legacyCacheWithoutChannelValidatorsCannotServe304() = runBlocking {
        val env = Env(now)
        val old = now - 5_000_000L
        preloadCache(env.storage, "3.0.0", 6, checkedAt = old, source = "PAGES")
        env.transport.handler = { req ->
            if (req.url == UpdateEndpoints.PAGES_URL) {
                assertNull(req.etag)
                assertNull(req.lastModified)
                RawHttpResponse(304, emptyMap(), "")
            } else {
                RawHttpResponse(200, emptyMap(), apiJson("3.1.0"))
            }
        }
        val a = env.engine.runCheck(InstalledVersion("3.0.0", 6)) as UpdateState.Available
        assertEquals(UpdateSource.API, a.source)
        assertEquals(2, env.transport.requests.size)
        assertEquals(now, env.storage.lastSuccessAt)
        assertEquals("3.1.0", env.storage.cached?.versionName)
    }

    @Test
    fun u13_api304ReusesOnlyApiChannelContent() = runBlocking {
        val env = Env(now)
        var apiCall = 0
        env.transport.handler = { req ->
            if (req.url == UpdateEndpoints.PAGES_URL) {
                RawHttpResponse(503, emptyMap(), "down")
            } else {
                apiCall++
                if (apiCall == 1) {
                    RawHttpResponse(200, mapOf("ETag" to "etag-a", "Last-Modified" to "lm-a"), apiJson("3.1.0"))
                } else {
                    assertEquals("etag-a", req.etag)
                    assertEquals("lm-a", req.lastModified)
                    RawHttpResponse(304, mapOf("ETag" to "etag-a2"), "")
                }
            }
        }
        val first = env.engine.runCheck(InstalledVersion("3.0.0", 6)) as UpdateState.Available
        assertEquals(UpdateSource.API, first.source)
        assertEquals(now, env.storage.lastSuccessAt)

        env.clock.value = now + 200_000L
        val second = env.engine.runCheck(InstalledVersion("3.0.0", 6)) as UpdateState.Available
        assertEquals(UpdateSource.API, second.source)
        assertFalse(second.fromCache)
        assertEquals(now + 200_000L, second.checkedAt)
        assertEquals(now + 200_000L, env.storage.lastSuccessAt)
        assertEquals(4, env.transport.requests.size)
        assertEquals("etag-a2", env.storage.channelStates[UpdateChannel.API]!!.http.etag)
        assertEquals("lm-a", env.storage.channelStates[UpdateChannel.API]!!.http.lastModified)
        assertEquals("3.1.0", env.storage.channelStates[UpdateChannel.API]!!.http.candidate?.versionName)
        assertEquals("API", env.storage.cached?.source)
    }

    @Test
    fun api304WithMismatchedStoredUrlIsInvalid() = runBlocking {
        val env = Env(now)
        val apiCandidate = ReleaseCandidate("3.1.0", null, "v3.1.0", "2026-12-22T08:26:40Z", "", "API")
        env.storage.channelStates[UpdateChannel.API] = StoredChannelState(
            http = ChannelHttpCache(url = UpdateEndpoints.PAGES_URL, etag = "wrong", candidate = apiCandidate),
        )
        env.transport.handler = { req ->
            if (req.url == UpdateEndpoints.PAGES_URL) {
                RawHttpResponse(503, emptyMap(), "down")
            } else {
                assertNull("地址不匹配的验证缓存不能复用", req.etag)
                RawHttpResponse(304, emptyMap(), "")
            }
        }
        val f = env.engine.runCheck(InstalledVersion("3.0.0", 6)) as UpdateState.Failed
        assertEquals(UpdateErrorKind.PARSE, f.kind)
        assertEquals("备用接口返回数据格式异常", f.apiFailure?.message)
        assertEquals(2, env.transport.requests.size)
        assertEquals(0L, env.storage.lastSuccessAt)
    }

    @Test
    fun u14_apiLastQuotaUsedOnSuccess_recordsResetWithoutRevertingSuccess() = runBlocking {
        val env = Env(now)
        val resetEpoch = now / 1000 + 1800
        var apiCall = 0
        env.transport.handler = { req ->
            if (req.url == UpdateEndpoints.PAGES_URL) {
                RawHttpResponse(404, emptyMap(), "{}")
            } else {
                apiCall++
                if (apiCall == 1) {
                    RawHttpResponse(
                        200,
                        mapOf("X-RateLimit-Remaining" to "0", "X-RateLimit-Reset" to resetEpoch.toString(), "ETag" to "e1"),
                        apiJson("3.1.0"),
                    )
                } else {
                    RawHttpResponse(200, mapOf("ETag" to "e2"), apiJson("3.1.0"))
                }
            }
        }
        val first = env.engine.runCheck(InstalledVersion("3.0.0", 6)) as UpdateState.Available
        assertEquals(UpdateSource.API, first.source)
        assertEquals(now, env.storage.lastSuccessAt)
        val limit = env.storage.channelStates[UpdateChannel.API]!!.limit
        assertEquals(now + 1800_000L, limit.nextAllowedAt)
        assertEquals(0, limit.consecutive)
        assertEquals(RetryKind.SERVER_RESET, limit.retryKind)
        assertEquals(2, env.transport.requests.size)

        // 等待期内重试：主渠道 404 请求一次，备用接口跳过（零 API 请求），保留成功结果与时间
        val second = env.engine.runCheck(InstalledVersion("3.0.0", 6)) as UpdateState.Failed
        assertEquals(3, env.transport.requests.size)
        assertEquals(true, second.apiFailure?.skipped)
        assertEquals(UpdateEndpoints.PAGES_URL, env.transport.requests.last().url)
        assertEquals(now, env.storage.lastSuccessAt)
        assertEquals("3.1.0", second.lastCached?.versionName)
        assertEquals(true, env.storage.channelStates[UpdateChannel.API]!!.limit.nextAllowedAt > now)

        // 到达重置时间后，API 重新可请求并成功清除限制
        env.clock.value = now + 1800_000L
        val third = env.engine.runCheck(InstalledVersion("3.0.0", 6)) as UpdateState.Available
        assertEquals(UpdateSource.API, third.source)
        assertEquals("两轮等待后，第三轮再次请求主渠道与备用接口各一次", 5, env.transport.requests.size)
        assertEquals(0L, env.storage.channelStates[UpdateChannel.API]!!.limit.nextAllowedAt)
        assertEquals(0, env.storage.channelStates[UpdateChannel.API]!!.limit.consecutive)
    }

    @Test
    fun totalBudgetCapsFallbackTimeout() = runBlocking {
        val env = Env(now)
        var pagesTimeout = -1
        var apiTimeout = -1
        env.transport.handler = { req ->
            if (req.url == UpdateEndpoints.PAGES_URL) {
                pagesTimeout = req.timeoutMs
                env.clock.value += 9_000L
                throw SocketTimeoutException("pages slow")
            } else {
                apiTimeout = req.timeoutMs
                RawHttpResponse(200, emptyMap(), apiJson("3.1.0"))
            }
        }
        val a = env.engine.runCheck(InstalledVersion("3.0.0", 6)) as UpdateState.Available
        assertEquals(UpdateEndpoints.PAGES_TIMEOUT_MS, pagesTimeout)
        assertEquals(1_000, apiTimeout)
        assertEquals(now + 9_000L, a.checkedAt)
        assertEquals(now, env.storage.lastTryAt)
        assertEquals(now + 9_000L, env.storage.lastSuccessAt)
        assertEquals(2, env.transport.requests.size)
    }

    @Test
    fun exhaustedBudgetDoesNotIssueFallbackRequest() = runBlocking {
        val env = Env(now)
        env.transport.handler = { req ->
            env.clock.value += 10_000L
            RawHttpResponse(503, emptyMap(), "down")
        }
        val f = env.engine.runCheck(InstalledVersion("3.0.0", 6)) as UpdateState.Failed
        assertEquals(1, env.transport.requests.size)
        assertEquals(UpdateEndpoints.PAGES_URL, env.transport.requests[0].url)
        assertEquals(UpdateErrorKind.SERVICE, f.primaryFailure?.kind)
        assertEquals(UpdateErrorKind.TIMEOUT, f.apiFailure?.kind)
        assertTrue(f.apiFailure?.detail?.contains("时间预算") == true)
        assertEquals(1, env.storage.attempts)
        assertEquals(0L, env.storage.lastSuccessAt)
    }

    @Test
    fun restoreFromCache_marksFromCacheAndRevalidatesIgnoredAndUrl() = runBlocking {
        val env = Env(now)
        val old = now - 5_000_000L
        preloadCache(env.storage, "3.1.0", 7, checkedAt = old, source = "PAGES")
        env.storage.cached = env.storage.cached!!.copy(url = "https://evil.example/apk")
        env.storage.lastTryAt = old + 1000L
        env.storage.ignoredVersion = "3.1.0"
        val restored = env.engine.restore(InstalledVersion("3.0.0", 6)) as UpdateState.Available
        assertTrue(restored.fromCache)
        assertTrue(restored.ignored)
        assertEquals(old, restored.checkedAt)
        assertEquals(old + 1000L, restored.lastTryAt)
        assertEquals(old, restored.lastSuccessAt)
        assertEquals(UpdateEndpoints.releaseUrlForTag("v3.1.0"), restored.releaseUrl)
        assertEquals(0, env.transport.requests.size)

        val up = env.engine.restore(InstalledVersion("3.1.0", 7)) as UpdateState.UpToDate
        assertTrue(up.fromCache)
        assertEquals("3.1.0", up.latestVersion)
        assertEquals(old + 1000L, up.lastTryAt)
        assertEquals(old, up.lastSuccessAt)
    }

    @Test
    fun restoreInvalidCacheReturnsIdleAndCanceledStateKeepsSuccess() = runBlocking {
        val env = Env(now)
        val old = now - 5_000_000L
        preloadCache(env.storage, "3.1.0", 7, checkedAt = old)
        env.storage.cached = env.storage.cached!!.copy(tag = "v3.1.0-beta", versionName = "3.1.0-beta")
        env.storage.lastTryAt = now - 100L
        val idle = env.engine.restore(InstalledVersion("3.0.0", 6))
        assertTrue(idle is UpdateState.Idle)
        assertEquals(now - 100L, idle.lastTryAt)
        assertEquals(old, idle.lastSuccessAt)

        // 取消：保留上次成功结果，不改写缓存/成功时间，不发请求
        preloadCache(env.storage, "3.1.0", 7, checkedAt = old)
        env.storage.lastTryAt = now
        val canceled = env.engine.canceledState()
        assertTrue(canceled is UpdateState.Failed)
        val c = canceled as UpdateState.Failed
        assertEquals(UpdateErrorKind.CANCELED, c.kind)
        assertEquals("3.1.0", c.lastCached?.versionName)
        assertEquals(old, env.storage.lastSuccessAt)
        assertEquals("3.1.0", env.storage.cached?.versionName)
        assertEquals(0, env.transport.requests.size)
    }

    @Test
    fun successRespectsIgnoredVersionFlag() = runBlocking {
        val env = Env(now)
        env.storage.ignoredVersion = "3.1.0"
        env.transport.handler = { RawHttpResponse(200, emptyMap(), manifest("3.1.0", 7)) }
        val a = env.engine.runCheck(InstalledVersion("3.0.0", 6)) as UpdateState.Available
        assertTrue(a.ignored)
    }

    @Test
    fun restoreLowerCachedThanInstalledShowsNote() {
        val env = Env(now)
        val old = now - 5_000_000L
        preloadCache(env.storage, "3.0.0", 6, checkedAt = old)
        val up = env.engine.restore(InstalledVersion("3.1.0", 7)) as UpdateState.UpToDate
        assertTrue(up.fromCache)
        assertEquals("已安装版本高于当前公开版本（v3.0.0）", up.note)
        assertEquals(UpdateSource.PAGES, up.source)
    }

    @Test
    fun apiSuccessThenNextRoundPagesSuccessDoesNotClearApiLimit() = runBlocking {
        val env = Env(now)
        val resetEpoch = now / 1000 + 1800
        env.transport.handler = { req ->
            if (req.url == UpdateEndpoints.PAGES_URL) RawHttpResponse(404, emptyMap(), "{}")
            else RawHttpResponse(
                200,
                mapOf("X-RateLimit-Remaining" to "0", "X-RateLimit-Reset" to resetEpoch.toString()),
                apiJson("3.1.0"),
            )
        }
        val first = env.engine.runCheck(InstalledVersion("3.0.0", 6)) as UpdateState.Available
        assertEquals(UpdateSource.API, first.source)
        val apiLimitBefore = env.storage.channelStates[UpdateChannel.API]!!.limit

        // 下一轮主渠道返回 3.1.0/7，成功且零 API 请求；API 未到期限制保持不变
        env.clock.value = now + 1000L
        env.transport.handler = { req ->
            assertEquals(UpdateEndpoints.PAGES_URL, req.url)
            RawHttpResponse(200, emptyMap(), manifest("3.1.0", 7))
        }
        val second = env.engine.runCheck(InstalledVersion("3.0.0", 6)) as UpdateState.Available
        assertEquals(UpdateSource.PAGES, second.source)
        assertEquals(3, env.transport.requests.size)
        assertEquals(apiLimitBefore, env.storage.channelStates[UpdateChannel.API]!!.limit)
        assertEquals(resetEpoch * 1000L, env.storage.channelStates[UpdateChannel.API]!!.limit.nextAllowedAt)
    }

    @Test
    fun apiFailureThenApiSuccessClearsOldLimitCount() = runBlocking {
        val env = Env(now)
        env.transport.handler = { req ->
            if (req.url == UpdateEndpoints.PAGES_URL) RawHttpResponse(503, emptyMap(), "down")
            else RawHttpResponse(429, emptyMap(), "slow down")
        }
        val f1 = env.engine.runCheck(InstalledVersion("3.0.0", 6)) as UpdateState.Failed
        assertEquals(1, env.storage.channelStates[UpdateChannel.API]!!.limit.consecutive)
        assertEquals(now + 60_000L, env.storage.channelStates[UpdateChannel.API]!!.limit.nextAllowedAt)
        assertNotNull(f1.apiFailure?.retryAt)

        env.clock.value = now + 60_000L
        env.transport.handler = { req ->
            if (req.url == UpdateEndpoints.PAGES_URL) RawHttpResponse(404, emptyMap(), "{}")
            else RawHttpResponse(200, emptyMap(), apiJson("3.1.0"))
        }
        val ok = env.engine.runCheck(InstalledVersion("3.0.0", 6)) as UpdateState.Available
        assertEquals(UpdateSource.API, ok.source)
        assertEquals(0, env.storage.channelStates[UpdateChannel.API]!!.limit.consecutive)
        assertEquals(0L, env.storage.channelStates[UpdateChannel.API]!!.limit.nextAllowedAt)
    }
}