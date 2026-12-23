package com.mancang.shelf.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExternalOneClickImportContractTest {

    @Test
    fun protocolNamesAreStableAndDistinctFromV1AndV2() {
        assertEquals("com.mancang.shelf.action.ONE_CLICK_IMPORT_V3", ExternalOneClickImportContract.ACTION_ONE_CLICK_V3)
        assertEquals("com.mancang.shelf.ExternalOneClickImportActivity", ExternalOneClickImportContract.RECEIVER_ACTIVITY)
        assertEquals("com.mancang.shelf", ExternalOneClickImportContract.PACKAGE_NAME)
        assertEquals(200, ExternalOneClickImportContract.MAX_ARCHIVES)
        assertEquals("com.mancang.shelf.extra.BOOK_TITLE", ExternalOneClickImportContract.EXTRA_BOOK_TITLE)
        assertEquals("com.mancang.shelf.extra.SELECT_BOOK", ExternalOneClickImportContract.EXTRA_SELECT_BOOK)
        assertEquals(ExternalBatchAppendContract.EXTRA_SELECT_BOOK, ExternalOneClickImportContract.EXTRA_SELECT_BOOK)
        assertEquals("com.mancang.shelf.extra.REQUEST_ID", ExternalOneClickImportContract.EXTRA_REQUEST_ID)
        assertEquals("com.mancang.shelf.extra.CHAPTER_COUNT", ExternalOneClickImportContract.EXTRA_CHAPTER_COUNT)
        assertEquals("com.mancang.shelf.extra.SKIPPED_CHAPTERS", ExternalOneClickImportContract.EXTRA_SKIPPED_CHAPTERS)
        assertEquals("com.mancang.shelf.extra.MESSAGE", ExternalOneClickImportContract.EXTRA_MESSAGE)
        assertTrue(ExternalOneClickImportContract.ACTION_ONE_CLICK_V3 != ExternalImportContract.ACTION_IMPORT_V1)
        assertTrue(ExternalOneClickImportContract.ACTION_ONE_CLICK_V3 != ExternalBatchAppendContract.ACTION_APPEND_V2)
        assertTrue(ExternalOneClickImportContract.RECEIVER_ACTIVITY != ExternalBatchAppendContract.RECEIVER_ACTIVITY)
    }

    @Test
    fun archiveCountMustBeBetweenOneAndTwoHundred() {
        assertNotNull(ExternalOneClickImportContract.validateArchiveCount(0))
        assertNotNull(ExternalOneClickImportContract.validateArchiveCount(-1))
        assertNull(ExternalOneClickImportContract.validateArchiveCount(1))
        assertNull(ExternalOneClickImportContract.validateArchiveCount(200))
        val tooMany = ExternalOneClickImportContract.validateArchiveCount(201)
        assertNotNull(tooMany)
        assertTrue(tooMany!!.contains("200"))
        assertTrue(tooMany.contains("201"))
    }

    @Test
    fun bookTitleIsSanitizedAndCappedAtTwoHundredChars() {
        assertNull(ExternalOneClickImportContract.sanitizeBookTitle(null))
        assertNull(ExternalOneClickImportContract.sanitizeBookTitle("  \n\t\u0000 "))
        assertEquals("星空之下", ExternalOneClickImportContract.sanitizeBookTitle("  星空\u0000之下 \n"))
        val long = "书".repeat(240)
        assertEquals(200, ExternalOneClickImportContract.sanitizeBookTitle(long)!!.length)
    }

    @Test
    fun requestIdOnlyAcceptsSafeAsciiWithinSixtyFourChars() {
        assertEquals("req_035-A", ExternalOneClickImportContract.cleanRequestId("req_035-A"))
        assertNull(ExternalOneClickImportContract.cleanRequestId("中文id"))
        assertNull(ExternalOneClickImportContract.cleanRequestId("a b"))
        assertNull(ExternalOneClickImportContract.cleanRequestId("x".repeat(65)))
        assertEquals(64, ExternalOneClickImportContract.cleanRequestId("x".repeat(64))!!.length)
    }

    @Test
    fun resultsReuseV2ReceiptContract() {
        val ok = ExternalOneClickImportContract.imported(
            chapterCount = 2,
            imageCount = 7,
            skippedChapterCount = 1,
            requestId = "req_035",
        )
        assertEquals(ExternalBatchAppendContract.imported(2, 7, 1, "req_035"), ok)
        val dup = ExternalOneClickImportContract.duplicate(3, "req_dup")
        assertEquals(ExternalImportContract.STATUS_DUPLICATE, dup.status)
        assertEquals(3, dup.skippedChapterCount)
        assertEquals(0, dup.chapterCount)
        val cancelled = ExternalOneClickImportContract.cancelled("req_cancel")
        assertEquals(ExternalImportContract.STATUS_CANCELLED, cancelled.status)
        assertEquals(android.app.Activity.RESULT_CANCELED, cancelled.resultCode)
        val failed = ExternalOneClickImportContract.failure(ExternalImportContract.STATUS_BUSY, "req_busy", "已有另一份外部导入正在处理，请稍后重试")
        assertEquals(ExternalImportContract.RESULT_ERROR, failed.resultCode)
        assertEquals(ExternalImportContract.STATUS_BUSY, failed.status)
        assertNotNull(failed.message)
        // 成功回执：resultCode / counts / requestId 与 V2 完全一致
        assertEquals(android.app.Activity.RESULT_OK, ok.resultCode)
        assertEquals(2, ok.chapterCount)
        assertEquals(7, ok.imageCount)
        assertEquals(1, ok.skippedChapterCount)
        assertEquals("req_035", ok.requestId)
    }
}