package com.mancang.shelf.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ExternalBatchAppendContractTest {

    @Test
    fun protocolNamesAreStableAndDistinctFromV1() {
        assertEquals("com.mancang.shelf.action.APPEND_CHAPTERS_V2", ExternalBatchAppendContract.ACTION_APPEND_V2)
        assertEquals("com.mancang.shelf.ExternalBatchAppendActivity", ExternalBatchAppendContract.RECEIVER_ACTIVITY)
        assertEquals("com.mancang.shelf.extra.CHAPTER_TITLES", ExternalBatchAppendContract.EXTRA_CHAPTER_TITLES)
        assertEquals("com.mancang.shelf.extra.CHAPTER_NUMBERS", ExternalBatchAppendContract.EXTRA_CHAPTER_NUMBERS)
        assertEquals("com.mancang.shelf.extra.SELECT_BOOK", ExternalBatchAppendContract.EXTRA_SELECT_BOOK)
        assertEquals("com.mancang.shelf.extra.CHAPTER_COUNT", ExternalBatchAppendContract.EXTRA_CHAPTER_COUNT)
        assertEquals("com.mancang.shelf.extra.SKIPPED_CHAPTERS", ExternalBatchAppendContract.EXTRA_SKIPPED_CHAPTERS)
        assertEquals("com.mancang.shelf.extra.MESSAGE", ExternalBatchAppendContract.EXTRA_MESSAGE)
        assertEquals(200, ExternalBatchAppendContract.MAX_ARCHIVES)
        assertNotNull(ExternalBatchAppendContract.ACTION_APPEND_V2)
        assertEquals(false, ExternalBatchAppendContract.ACTION_APPEND_V2 == ExternalImportContract.ACTION_IMPORT_V1)
    }

    @Test
    fun missingTitlesBecomeAllNullOfSameLength() {
        val parsed = ExternalBatchAppendContract.normalizeChapterTitles(null, 3)
        assertNull(parsed.error)
        assertEquals(listOf<String?>(null, null, null), parsed.titles)
    }

    @Test
    fun titlesMustMatchArchiveCount() {
        val parsed = ExternalBatchAppendContract.normalizeChapterTitles(listOf("第一话", null), 3)
        assertNull(parsed.titles)
        assertNotNull(parsed.error)
        assertEquals(true, parsed.error!!.contains("数量必须与 ClipData 压缩包数量一致"))
        assertEquals(true, parsed.error!!.contains("2 个标题"))
        assertEquals(true, parsed.error!!.contains("3 个压缩包"))
    }

    @Test
    fun chapterTitlesSanitizeBlankControlsAndLength() {
        val long = "章".repeat(240)
        val parsed = ExternalBatchAppendContract.normalizeChapterTitles(
            listOf("  第 3 话\u0000 初雪 \n", "   \t", null, long),
            4,
        )
        assertNull(parsed.error)
        assertEquals("第 3 话 初雪", parsed.titles!![0])
        assertNull(parsed.titles!![1])
        assertNull(parsed.titles!![2])
        assertEquals(200, parsed.titles!![3]!!.length)
    }

    @Test
    fun importedResultCarriesChapterImageAndSkippedCounts() {
        val r = ExternalBatchAppendContract.imported(
            chapterCount = 2,
            imageCount = 5,
            skippedChapterCount = 1,
            requestId = "req_032",
        )
        assertEquals(android.app.Activity.RESULT_OK, r.resultCode)
        assertEquals(ExternalImportContract.STATUS_IMPORTED, r.status)
        assertEquals(2, r.chapterCount)
        assertEquals(5, r.imageCount)
        assertEquals(1, r.skippedChapterCount)
        assertEquals("req_032", r.requestId)
        assertNull(r.message)
    }

    @Test
    fun duplicateAndCancelledResultsUseExpectedCodes() {
        val dup = ExternalBatchAppendContract.duplicate(3, "req1")
        assertEquals(ExternalImportContract.RESULT_ERROR, dup.resultCode)
        assertEquals(ExternalImportContract.STATUS_DUPLICATE, dup.status)
        assertEquals(0, dup.chapterCount)
        assertEquals(0, dup.imageCount)
        assertEquals(3, dup.skippedChapterCount)
        assertEquals("req1", dup.requestId)
        assertNotNull(dup.message)

        val cancelled = ExternalBatchAppendContract.cancelled("req2")
        assertEquals(android.app.Activity.RESULT_CANCELED, cancelled.resultCode)
        assertEquals(ExternalImportContract.STATUS_CANCELLED, cancelled.status)
        assertEquals(0, cancelled.chapterCount)
        assertEquals(0, cancelled.imageCount)
        assertEquals("req2", cancelled.requestId)
    }

    @Test
    fun failureSanitizesMessageAndKeepsRequestId() {
        val r = ExternalBatchAppendContract.failure(
            ExternalImportContract.STATUS_BUSY,
            "req_busy",
            "  已有\u0000另一份请求\n请稍后重试  ",
        )
        assertEquals(ExternalImportContract.RESULT_ERROR, r.resultCode)
        assertEquals(ExternalImportContract.STATUS_BUSY, r.status)
        assertEquals("req_busy", r.requestId)
        assertEquals("已有另一份请求\n请稍后重试", r.message)
        assertNull(ExternalBatchAppendContract.failure(ExternalImportContract.STATUS_FAILED, null, " \n ").message)
    }

    @Test
    fun failureMessageIsLimitedTo500Chars() {
        val r = ExternalBatchAppendContract.failure(
            ExternalImportContract.STATUS_FAILED,
            null,
            "错".repeat(800),
        )
        assertEquals(ExternalBatchAppendContract.MAX_MESSAGE_LENGTH, r.message!!.length)
    }

    @Test
    fun missingChapterNumbersBecomeAllNullOfSameLength() {
        val parsed = ExternalBatchAppendContract.normalizeChapterNumbers(null, 3)
        assertNull(parsed.error)
        assertEquals(listOf<Long?>(null, null, null), parsed.numbers)
    }

    @Test
    fun chapterNumbersZeroMeansAppendAndPositiveMeansTarget() {
        val parsed = ExternalBatchAppendContract.normalizeChapterNumbers(listOf(3, 0, 7), 3)
        assertNull(parsed.error)
        assertEquals(listOf(3L, null, 7L), parsed.numbers)
    }

    @Test
    fun chapterNumbersMustMatchArchiveCount() {
        val parsed = ExternalBatchAppendContract.normalizeChapterNumbers(listOf(2, 3), 3)
        assertNull(parsed.numbers)
        assertNotNull(parsed.error)
        assertEquals(true, parsed.error!!.contains("CHAPTER_NUMBERS 数量必须与 ClipData 压缩包数量一致"))
        assertEquals(true, parsed.error!!.contains("2 个序号"))
        assertEquals(true, parsed.error!!.contains("3 个压缩包"))
    }

    @Test
    fun chapterNumbersRejectNegativeDuplicateAndTooLarge() {
        val neg = ExternalBatchAppendContract.normalizeChapterNumbers(listOf(-1, 2), 2)
        assertNotNull(neg.error)
        assertEquals(true, neg.error!!.contains("第 1 项不能为负数"))

        val dup = ExternalBatchAppendContract.normalizeChapterNumbers(listOf(4, 0, 4), 3)
        assertNotNull(dup.error)
        assertEquals(true, dup.error!!.contains("第 1 个与第 3 个压缩包都指定了第4话"))

        val huge = ExternalBatchAppendContract.normalizeChapterNumbers(listOf(1_000_000), 1)
        assertNotNull(huge.error)
        assertEquals(true, huge.error!!.contains("超过上限"))
    }
}