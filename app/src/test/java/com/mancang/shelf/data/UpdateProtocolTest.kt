package com.mancang.shelf.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

/** 3.1 version.json / GitHub Releases latest 协议解析与缓存校验单测。 */
class UpdateProtocolTest {

    private fun manifest(
        schema: Int = 1,
        pkg: String = "com.mancang.shelf",
        channel: String = "stable",
        versionName: String = "3.1.0",
        versionCode: Int = 7,
        tag: String = "v3.1.0",
        publishedAt: String = "2026-12-22T08:26:40Z",
        notes: String = "修复更新检查\n优化无缝阅读",
    ): String = """{"schemaVersion":$schema,"packageName":"$pkg","channel":"$channel","versionName":"$versionName","versionCode":$versionCode,"tag":"$tag","publishedAt":"$publishedAt","notes":"${notes.replace("\n", "\\n")}"}"""

    @Test
    fun validManifestParses() {
        val parsed = UpdateProtocol.parseManifest(manifest())
        assertTrue(parsed is UpdateProtocol.ManifestParse.Ok)
        val c = (parsed as UpdateProtocol.ManifestParse.Ok).candidate
        assertEquals("3.1.0", c.versionName)
        assertEquals(7, c.versionCode)
        assertEquals("v3.1.0", c.tag)
        assertEquals("2026-12-22T08:26:40Z", c.publishedAt)
        assertEquals("PAGES", c.source)
        assertEquals("修复更新检查\n优化无缝阅读", c.notes)
    }

    @Test
    fun manifestRejectsInvalidSchemaFields() {
        val cases = listOf(
            manifest(schema = 2),
            manifest(pkg = "com.evil.app"),
            manifest(channel = "beta"),
            manifest(versionName = "3.1"),
            manifest(versionName = "03.1.0"),
            manifest(versionName = "3.1.0-beta"),
            manifest(tag = "v3.0.0"),
            manifest(versionCode = 0),
            manifest(versionCode = -1),
            manifest(publishedAt = "2026-12-22 08:26:40"),
            manifest(publishedAt = ""),
            "",
            "   ",
            "<html>not json</html>",
            "[]",
            "{}",
            """{"schemaVersion":1,"packageName":"com.mancang.shelf","channel":"stable","versionName":"3.1.0","versionCode":7,"tag":"v3.1.0"}""",
        )
        for (body in cases) {
            assertTrue("should reject: $body", UpdateProtocol.parseManifest(body) is UpdateProtocol.ManifestParse.Invalid)
        }
    }

    @Test
    fun manifestNotesArePlainTextAndBounded() {
        val longNotes = "a".repeat(2500)
        val parsed = UpdateProtocol.parseManifest(manifest(notes = longNotes))
        assertTrue(parsed is UpdateProtocol.ManifestParse.Ok)
        assertEquals(UpdateEndpoints.MAX_NOTES_CHARS, (parsed as UpdateProtocol.ManifestParse.Ok).candidate.notes.length)
    }

    @Test
    fun manifestBomAndOptionalNotesAccepted() {
        val body = "\uFEFF" + """{"schemaVersion":1,"packageName":"com.mancang.shelf","channel":"stable","versionName":"3.0.0","versionCode":6,"tag":"v3.0.0","publishedAt":"2026-12-22T08:26:40Z"}"""
        val parsed = UpdateProtocol.parseManifest(body)
        assertTrue(parsed is UpdateProtocol.ManifestParse.Ok)
        assertEquals("", (parsed as UpdateProtocol.ManifestParse.Ok).candidate.notes)
    }

    private fun api(
        tag: String = "v3.1.0",
        publishedAt: String = "2026-12-22T08:26:40Z",
        body: String = "说明",
        draft: Boolean = false,
        prerelease: Boolean = false,
        assets: String = """[{"name":"mancang-v3.1.0.apk","size":100,"browser_download_url":"https://github.com/qyl123665408/mancang/releases/download/v3.1.0/mancang-v3.1.0.apk"}]""",
    ): String = """{"tag_name":"$tag","name":"漫藏 $tag","body":"${body.replace("\n", "\\n")}","published_at":"$publishedAt","draft":$draft,"prerelease":$prerelease,"assets":$assets}"""

    @Test
    fun validApiReleaseParsesWithNullVersionCode() {
        val parsed = UpdateProtocol.parseApi(api())
        assertTrue(parsed is UpdateProtocol.ApiParse.Ok)
        val c = (parsed as UpdateProtocol.ApiParse.Ok).candidate
        assertEquals("3.1.0", c.versionName)
        assertNull(c.versionCode)
        assertEquals("v3.1.0", c.tag)
        assertEquals("API", c.source)
        assertEquals("漫藏 v3.1.0", c.releaseName)
        assertEquals("说明", c.notes)
    }

    @Test
    fun apiRejectsDraftPrereleaseNonStableAndBadDate() {
        val cases = listOf(
            api(draft = true),
            api(prerelease = true),
            api(tag = "3.1.0"),
            api(tag = "v3.1.0-beta.1"),
            api(tag = "v3.1"),
            api(tag = "release-3.1.0"),
            api(publishedAt = "yesterday"),
            "",
            "[]",
            "{}",
        )
        for (body in cases) {
            assertTrue("should reject: $body", UpdateProtocol.parseApi(body) is UpdateProtocol.ApiParse.Invalid)
        }
    }

    @Test
    fun apiRequiresMatchingApkAssetWithPositiveSize() {
        val wrongName = api(assets = """[{"name":"mancang-v3.0.0.apk","size":100}]""")
        assertTrue(UpdateProtocol.parseApi(wrongName) is UpdateProtocol.ApiParse.MissingApk)
        val zeroSize = api(assets = """[{"name":"mancang-v3.1.0.apk","size":0}]""")
        assertTrue(UpdateProtocol.parseApi(zeroSize) is UpdateProtocol.ApiParse.MissingApk)
        val empty = api(assets = "[]")
        assertTrue(UpdateProtocol.parseApi(empty) is UpdateProtocol.ApiParse.MissingApk)
    }

    @Test
    fun cachedReleaseIsSanitizedAndUrlRebuilt() {
        val raw = CachedRelease(
            tag = "v3.1.0",
            name = "漫藏 v3.1.0",
            notes = "x".repeat(3000),
            url = "https://evil.example/download",
            publishedAt = "2026-12-22T08:26:40Z",
            versionName = "3.1.0",
            versionCode = 7,
            source = "PAGES",
            checkedAt = 123L,
        )
        val c = UpdateProtocol.sanitizeCached(raw, 999L)!!
        assertEquals(UpdateEndpoints.releaseUrlForTag("v3.1.0"), c.url)
        assertEquals("PAGES", c.source)
        assertEquals(2000, c.notes.length)
        assertEquals(123L, c.checkedAt)

        // 旧偏好缺少 versionName/versionCode/source/checkedAt 时按旧缓存读取
        val legacy = CachedRelease(tag = "v3.0.0", name = "v3.0.0", url = "https://evil.example")
        val lc = UpdateProtocol.sanitizeCached(legacy, 555L)!!
        assertEquals("3.0.0", lc.versionName)
        assertNull(lc.versionCode)
        assertEquals("CACHE", lc.source)
        assertEquals(555L, lc.checkedAt)
        assertEquals(UpdateEndpoints.releaseUrlForTag("v3.0.0"), lc.url)

        assertNull(UpdateProtocol.sanitizeCached(null, 1L))
        assertNull(UpdateProtocol.sanitizeCached(CachedRelease(tag = "v3.1.0-beta", versionName = "3.1.0-beta"), 1L))
        assertNull(UpdateProtocol.sanitizeCached(CachedRelease(tag = "v3.1.0", versionName = "3.2.0"), 1L))
    }

    @Test
    fun channelHttpCacheOnlyUsableForSameUrlWithValidCandidate() {
        val candidate = ReleaseCandidate("3.1.0", 7, "v3.1.0", "2026-12-22T08:26:40Z", "", "PAGES")
        val cache = ChannelHttpCache(UpdateEndpoints.PAGES_URL, "etag", "lm", candidate)
        assertTrue(cache.usableFor(UpdateEndpoints.PAGES_URL))
        assertFalse(cache.usableFor(UpdateEndpoints.API_URL))
        assertFalse(cache.copy(candidate = null).usableFor(UpdateEndpoints.PAGES_URL))
        assertFalse(cache.copy(candidate = candidate.copy(tag = "v3.0.0")).usableFor(UpdateEndpoints.PAGES_URL))
    }

    @Test
    fun retryTimeFormatKeepsSameDayCompact() {
        val tz = TimeZone.getTimeZone("Asia/Tokyo")
        val cal = java.util.Calendar.getInstance(tz).apply {
            set(2026, java.util.Calendar.DECEMBER, 22, 10, 0, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }
        val now = cal.timeInMillis
        assertEquals("今天 15:00", UpdateRetryTime.format(now + 5 * 3600_000L, now, tz))
        assertEquals("12月23日 06:00", UpdateRetryTime.format(now + 20 * 3600_000L, now, tz))
        assertEquals("2027年1月1日 09:00", UpdateRetryTime.format(now + 10L * 24 * 3600_000L - 3600_000L, now, tz))
    }
}