package com.mancang.shelf.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 更新检查的版本号比较（语义化版本，忽略 v 前缀与预发布后缀）。 */
class VersionCompareTest {

    @Test
    fun partsStripPrefixAndSuffix() {
        assertEquals(listOf(2, 0, 0), VersionCompare.parts("v2.0.0"))
        assertEquals(listOf(1, 2, 3), VersionCompare.parts("V1.2.3-beta.1"))
        assertEquals(listOf(3, 1), VersionCompare.parts("3.1"))
        assertEquals(listOf(0), VersionCompare.parts(""))
    }

    @Test
    fun comparesMajorMinorPatch() {
        assertTrue(VersionCompare.compare("2.0.0", "1.9.9") > 0)
        assertTrue(VersionCompare.compare("1.9.9", "2.0.0") < 0)
        assertTrue(VersionCompare.compare("2.0.1", "2.0.0") > 0)
        assertTrue(VersionCompare.compare("10.0.0", "9.9.9") > 0)
        assertEquals(0, VersionCompare.compare("2.0", "2.0.0"))
        assertEquals(0, VersionCompare.compare("v2.0.0", "2.0.0"))
    }

    @Test
    fun isNewerMatchesUpgradeRule() {
        assertTrue(VersionCompare.isNewer("v2.0.0", "1.0.0"))
        assertTrue(VersionCompare.isNewer("2.0.1", "v2.0.0"))
        assertFalse(VersionCompare.isNewer("2.0.0", "2.0.0"))
        assertFalse(VersionCompare.isNewer("1.0.0", "2.0.0"))
        assertFalse(VersionCompare.isNewer("v2.0.0-beta", "2.0.0"))
    }

    @Test
    fun brokenNumbersFallBackToZero() {
        assertEquals(listOf(1, 0), VersionCompare.parts("1.x"))
        assertFalse(VersionCompare.isNewer("", "1.0.0"))
        assertTrue(VersionCompare.isNewer("1.0.0", ""))
    }

    @Test
    fun strictStableVersionParsing() {
        assertNotNull(VersionCompare.parseStable("3.1.0"))
        assertNotNull(VersionCompare.parseStable("0.0.0"))
        assertNotNull(VersionCompare.parseStable("999999999.0.1"))
        assertNull(VersionCompare.parseStable("v3.1.0"))
        assertNull(VersionCompare.parseStable("3.1"))
        assertNull(VersionCompare.parseStable("3.1.0-beta"))
        assertNull(VersionCompare.parseStable("03.1.0"))
        assertNull(VersionCompare.parseStable("3.01.0"))
        assertNull(VersionCompare.parseStable("3.1.0.1"))
        assertNull(VersionCompare.parseStable("3..0"))
        assertNull(VersionCompare.parseStable("3.a.0"))
        assertNull(VersionCompare.parseStable(""))
        assertNull(VersionCompare.parseStable("1234567890.0.0"))
        assertNull(VersionCompare.parseStable(" 3.1.0 "))
    }

    @Test
    fun strictTagMustMatchVersionName() {
        assertTrue(VersionCompare.isValidStableTag("v3.1.0", "3.1.0"))
        assertFalse(VersionCompare.isValidStableTag("v3.1.0", "3.1.1"))
        assertFalse(VersionCompare.isValidStableTag("3.1.0", "3.1.0"))
        assertFalse(VersionCompare.isValidStableTag("v3.1.0-beta", "3.1.0-beta"))
        assertTrue(VersionCompare.isValidStableTag("v0.0.1"))
        assertFalse(VersionCompare.isValidStableTag("v3.1"))
    }

    @Test
    fun strictComparisonComparesEachSegmentAsInteger() {
        assertTrue((VersionCompare.compareStable("3.10.0", "3.9.0") ?: 0) > 0)
        assertTrue((VersionCompare.compareStable("3.9.0", "3.10.0") ?: 0) < 0)
        assertTrue((VersionCompare.compareStable("10.0.0", "9.99.99") ?: 0) > 0)
        assertTrue((VersionCompare.compareStable("3.1.10", "3.1.9") ?: 0) > 0)
        assertEquals(0, VersionCompare.compareStable("3.1.0", "3.1.0"))
        assertNull(VersionCompare.compareStable("3.1.0-beta", "3.1.0"))
        assertNull(VersionCompare.compareStable("3.1.0", "3.1"))
    }

    @Test
    fun releaseUrlOnlyBuiltFromVerifiedTag() {
        assertEquals(
            "https://github.com/qyl123665408/mancang/releases/tag/v3.1.0",
            UpdateEndpoints.releaseUrlForTag("v3.1.0"),
        )
        assertEquals(UpdateEndpoints.RELEASES_PAGE, UpdateEndpoints.releaseUrlForTag("v3.1.0-beta"))
        assertEquals(UpdateEndpoints.RELEASES_PAGE, UpdateEndpoints.releaseUrlForTag("https://evil.example"))
        assertEquals(UpdateEndpoints.RELEASES_PAGE, UpdateEndpoints.releaseUrlForTag("v01.0.0"))
    }
}