package com.mancang.shelf.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ExternalImportContractTest {

    @Test
    fun sanitizeSuggestionTrimsControlsAndLimitsLength() {
        assertEquals("星空之下", ExternalImportContract.sanitizeSuggestion("  星空\u0000之下 \n"))
        assertNull(ExternalImportContract.sanitizeSuggestion(null))
        assertNull(ExternalImportContract.sanitizeSuggestion(" \t\n "))
        val long = "漫".repeat(260)
        assertEquals(200, ExternalImportContract.sanitizeSuggestion(long)!!.length)
    }

    @Test
    fun requestIdOnlyAllowsSafeAscii() {
        assertEquals("req_01-A", ExternalImportContract.cleanRequestId("req_01-A"))
        assertEquals(64, ExternalImportContract.cleanRequestId("a".repeat(64))!!.length)
        assertNull(ExternalImportContract.cleanRequestId("a".repeat(65)))
        assertNull(ExternalImportContract.cleanRequestId("中文"))
        assertNull(ExternalImportContract.cleanRequestId("a b"))
        assertNull(ExternalImportContract.cleanRequestId(null))
        assertNull(ExternalImportContract.cleanRequestId(""))
    }

    @Test
    fun resultCodesAndStatusesFollowV1() {
        val ok = ExternalImportContract.imported(3, "req1")
        assertEquals("imported", ok.status)
        assertEquals(3, ok.imageCount)
        assertEquals("req1", ok.requestId)

        val cancelled = ExternalImportContract.cancelled("req1")
        assertEquals("cancelled", cancelled.status)
        assertEquals(0, cancelled.imageCount)

        val dup = ExternalImportContract.failure(ExternalImportContract.STATUS_DUPLICATE, "req1")
        assertEquals("duplicate", dup.status)
        assertEquals(0, dup.imageCount)
    }

    @Test
    fun contentDigestCombinesFileHashesInOrder() {
        val a = ChapterContentDigest.combine(listOf("aa", "bb"))
        val b = ChapterContentDigest.combine(listOf("bb", "aa"))
        org.junit.Assert.assertNotEquals(a, b) // 顺序不同，内容顺序摘要必须不同（内容查重依赖顺序）
        assertEquals(ChapterContentDigest.combine(emptyList()), ChapterContentDigest.combine(emptyList()))
    }
}