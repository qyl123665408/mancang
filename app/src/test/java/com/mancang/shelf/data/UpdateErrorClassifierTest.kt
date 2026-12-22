package com.mancang.shelf.data

import kotlinx.serialization.SerializationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import javax.net.ssl.SSLHandshakeException

/** 3.1 更新错误分类与限流等待解析单测（纯 JVM）。 */
class UpdateErrorClassifierTest {
    private val now = 1_800_000_000_000L
    private val dateHeader: String = DateTimeFormatter.RFC_1123_DATE_TIME.format(
        Instant.ofEpochMilli(now).atZone(ZoneOffset.UTC),
    )

    @Test
    fun statusMappingDistinguishesChannelsAndRateLimitEvidence() {
        assertEquals(
            UpdateErrorKind.LIST_UNAVAILABLE,
            UpdateErrorClassifier.classifyHttp(404, emptyMap(), "", UpdateChannel.PAGES, now).kind,
        )
        assertEquals(
            UpdateErrorKind.NOT_FOUND,
            UpdateErrorClassifier.classifyHttp(404, emptyMap(), "", UpdateChannel.API, now).kind,
        )
        assertEquals(
            UpdateErrorKind.REDIRECT,
            UpdateErrorClassifier.classifyHttp(302, mapOf("Location" to "https://evil.example"), "", UpdateChannel.API, now).kind,
        )
        assertEquals(
            UpdateErrorKind.SERVICE,
            UpdateErrorClassifier.classifyHttp(500, emptyMap(), "", UpdateChannel.API, now).kind,
        )
        assertEquals(
            UpdateErrorKind.SERVICE,
            UpdateErrorClassifier.classifyHttp(503, emptyMap(), "", UpdateChannel.PAGES, now).kind,
        )
    }

    @Test
    fun majorRateLimitUsesLaterOfResetAndRetryAfter() {
        val resetEpoch = now / 1000 + 3600
        val info = UpdateErrorClassifier.classifyHttp(
            403,
            mapOf(
                "X-RateLimit-Remaining" to "0",
                "X-RateLimit-Reset" to resetEpoch.toString(),
                "Retry-After" to "60",
            ),
            "",
            UpdateChannel.API,
            now,
        )
        assertEquals(UpdateErrorKind.RATE_LIMIT, info.kind)
        assertTrue(info.confirmedLimit)
        assertEquals(RetryKind.SERVER_RESET, info.serverWait?.kind)
        assertEquals(now + 3600_000L, info.serverWait?.at)

        // Retry-After 更晚时取 Retry-After
        val info2 = UpdateErrorClassifier.classifyHttp(
            403,
            mapOf(
                "X-RateLimit-Remaining" to "0",
                "X-RateLimit-Reset" to resetEpoch.toString(),
                "Retry-After" to "7200",
            ),
            "",
            UpdateChannel.API,
            now,
        )
        assertEquals(RetryKind.RETRY_AFTER, info2.serverWait?.kind)
        assertEquals(now + 7200_000L, info2.serverWait?.at)
    }

    @Test
    fun secondaryRateLimitUsesRetryAfter() {
        val info = UpdateErrorClassifier.classifyHttp(
            403,
            mapOf("Retry-After" to "120"),
            """{"message":"You have exceeded a secondary rate limit. Please wait a few minutes before you try again."}""",
            UpdateChannel.API,
            now,
        )
        assertEquals(UpdateErrorKind.RATE_LIMIT, info.kind)
        assertTrue(info.confirmedLimit)
        assertEquals(RetryKind.RETRY_AFTER, info.serverWait?.kind)
        assertEquals(now + 120_000L, info.serverWait?.at)
    }

    @Test
    fun ordinary403IsForbiddenWithoutQuotaClaims() {
        val info = UpdateErrorClassifier.classifyHttp(
            403,
            mapOf("X-RateLimit-Remaining" to "42"),
            """{"message":"Resource not accessible"}""",
            UpdateChannel.API,
            now,
        )
        assertEquals(UpdateErrorKind.FORBIDDEN, info.kind)
        assertFalse(info.confirmedLimit)
        assertNull(info.serverWait)
        assertFalse(info.detail.contains("额度耗尽"))
        assertFalse(info.detail.contains("每小时"))
    }

    @Test
    fun ordinary403StillHonorsExplicitRetryAfter() {
        val info = UpdateErrorClassifier.classifyHttp(
            403,
            mapOf("Retry-After" to "45"),
            "Forbidden",
            UpdateChannel.PAGES,
            now,
        )
        assertEquals(UpdateErrorKind.FORBIDDEN, info.kind)
        assertEquals(now + 45_000L, info.serverWait?.at)
    }

    @Test
    fun any429IsChannelRateLimitEvenWithoutRemaining() {
        val info = UpdateErrorClassifier.classifyHttp(429, emptyMap(), "Too Many Requests", UpdateChannel.PAGES, now)
        assertEquals(UpdateErrorKind.RATE_LIMIT, info.kind)
        assertTrue(info.confirmedLimit)
        assertNull(info.serverWait)
    }

    @Test
    fun retryPolicyParsesSecondsHttpDateAndResetSkew() {
        assertEquals(now + 30_000L, UpdateRetryPolicy.retryAfter(mapOf("Retry-After" to "30"), now)?.at)
        assertNull(UpdateRetryPolicy.retryAfter(mapOf("Retry-After" to "-5"), now))
        assertNull(UpdateRetryPolicy.retryAfter(mapOf("Retry-After" to "99999999999999999999"), now))
        assertNull(UpdateRetryPolicy.retryAfter(mapOf("Retry-After" to "0"), now))
        assertNull(UpdateRetryPolicy.retryAfter(mapOf("Retry-After" to "not-a-date"), now))

        val dateStr = DateTimeFormatter.RFC_1123_DATE_TIME.format(
            Instant.ofEpochMilli(now + 90_000L).atZone(ZoneOffset.UTC),
        )
        val dateWait = UpdateRetryPolicy.retryAfter(mapOf("Retry-After" to dateStr, "Date" to dateHeader), now)
        assertEquals(RetryKind.RETRY_AFTER, dateWait?.kind)
        assertEquals(now + 90_000L, dateWait?.at)
        assertEquals(90L, dateWait?.seconds)

        // 设备时钟比服务器日期快 10 分钟：Reset 用 Date 校正
        val serverNow = now - 600_000L
        val serverDate = DateTimeFormatter.RFC_1123_DATE_TIME.format(
            Instant.ofEpochMilli(serverNow).atZone(ZoneOffset.UTC),
        )
        val resetEpoch = serverNow / 1000 + 300
        val reset = UpdateRetryPolicy.resetAt(
            mapOf("X-RateLimit-Reset" to resetEpoch.toString(), "Date" to serverDate),
            now,
        )
        assertEquals(RetryKind.SERVER_RESET, reset?.kind)
        assertEquals(now + 300_000L, reset?.at)

        assertNull(UpdateRetryPolicy.resetAt(mapOf("X-RateLimit-Reset" to (now / 1000 - 10).toString()), now))
        assertNull(UpdateRetryPolicy.resetAt(mapOf("X-RateLimit-Reset" to "-1"), now))
        assertNull(UpdateRetryPolicy.resetAt(mapOf("X-RateLimit-Reset" to "abc"), now))
    }

    @Test
    fun localBackoffSequenceCapsAt30Minutes() {
        val expected = listOf(60L, 120L, 240L, 480L, 960L, 1800L, 1800L, 1800L)
        for ((i, sec) in expected.withIndex()) {
            assertEquals(sec, UpdateRetryPolicy.backoffSeconds(i + 1))
        }
    }

    @Test
    fun networkAndParseMapping() {
        assertEquals(UpdateErrorKind.TIMEOUT, UpdateErrorClassifier.classifyThrowable(SocketTimeoutException("slow"), UpdateChannel.API, now).kind)
        assertEquals(UpdateErrorKind.OFFLINE, UpdateErrorClassifier.classifyThrowable(UnknownHostException("api.github.com"), UpdateChannel.API, now).kind)
        assertEquals(UpdateErrorKind.OFFLINE, UpdateErrorClassifier.classifyThrowable(ConnectException("refused"), UpdateChannel.PAGES, now).kind)
        assertEquals(UpdateErrorKind.OFFLINE, UpdateErrorClassifier.classifyThrowable(IOException("reset"), UpdateChannel.PAGES, now).kind)
        assertEquals(UpdateErrorKind.SECURITY, UpdateErrorClassifier.classifyThrowable(SSLHandshakeException("cert"), UpdateChannel.API, now).kind)
        assertEquals(UpdateErrorKind.PARSE, UpdateErrorClassifier.classifyThrowable(SerializationException("bad json"), UpdateChannel.API, now).kind)
        assertEquals(UpdateErrorKind.PARSE, UpdateErrorClassifier.classifyThrowable(IllegalArgumentException("bad"), UpdateChannel.API, now).kind)
        assertEquals(UpdateErrorKind.PARSE, UpdateErrorClassifier.classifyThrowable(UpdateDataException("bad utf8"), UpdateChannel.API, now).kind)
        assertEquals(UpdateErrorKind.OTHER, UpdateErrorClassifier.classifyThrowable(RuntimeException("boom"), UpdateChannel.PAGES, now).kind)
        assertEquals(
            UpdateErrorKind.LIST_UNAVAILABLE,
            UpdateErrorClassifier.classifyThrowable(UpdateResponseTooLargeException(65536), UpdateChannel.PAGES, now).kind,
        )
        assertEquals(
            UpdateErrorKind.PARSE,
            UpdateErrorClassifier.classifyThrowable(UpdateResponseTooLargeException(1048576), UpdateChannel.API, now).kind,
        )
        // HttpStatusException 走同一分类表
        assertEquals(
            UpdateErrorKind.RATE_LIMIT,
            UpdateErrorClassifier.classifyThrowable(
                HttpStatusException(403, mapOf("X-RateLimit-Remaining" to "0"), ""),
                UpdateChannel.API,
                now,
            ).kind,
        )
    }
}