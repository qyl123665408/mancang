package com.mancang.shelf.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
}