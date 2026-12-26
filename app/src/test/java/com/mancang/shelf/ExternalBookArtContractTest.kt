package com.mancang.shelf

import com.mancang.shelf.data.ExternalBookArtContract
import com.mancang.shelf.data.ExternalImportContract
import com.mancang.shelf.data.ImageStore
import com.mancang.shelf.util.BatchChapterCoverMatch.Chapter
import com.mancang.shelf.util.BatchChapterCoverMatch.Status
import com.mancang.shelf.util.ExternalBookArtMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExternalBookArtContractTest {
    @Test
    fun contractConstantsAndResultFactories() {
        assertEquals("com.mancang.shelf.action.SET_BOOK_ART_V4", ExternalBookArtContract.ACTION_SET_ART_V4)
        assertEquals("com.mancang.shelf.ExternalBookArtActivity", ExternalBookArtContract.RECEIVER_ACTIVITY)
        assertEquals("com.mancang.shelf.extra.HAS_COVER", ExternalBookArtContract.EXTRA_HAS_COVER)
        assertEquals("com.mancang.shelf.extra.HAS_DETAIL", ExternalBookArtContract.EXTRA_HAS_DETAIL)
        assertEquals(ExternalImportContract.PREFIX + "SELECT_BOOK", ExternalBookArtContract.EXTRA_SELECT_BOOK)
        assertEquals(ExternalImportContract.PREFIX + "CHAPTER_NUMBERS", ExternalBookArtContract.EXTRA_CHAPTER_NUMBERS)
        assertEquals(ExternalImportContract.PREFIX + "CROP_MODE", ExternalBookArtContract.EXTRA_CROP_MODE)
        assertEquals("ORIGINAL", ExternalBookArtContract.CROP_MODE_ORIGINAL)
        assertEquals("COVER", ExternalBookArtContract.CROP_MODE_COVER)
        assertTrue(ExternalBookArtContract.ACTION_SET_ART_V4 != ExternalImportContract.ACTION_IMPORT_V1)

        val ok = ExternalBookArtContract.updated(true, true, 3, "req_1")
        assertEquals(android.app.Activity.RESULT_OK, ok.resultCode)
        assertEquals(ExternalBookArtContract.STATUS_UPDATED, ok.status)
        assertTrue(ok.coverUpdated && ok.detailUpdated)
        assertEquals(3, ok.chapterCoverCount)
        assertEquals("req_1", ok.requestId)

        val cancel = ExternalBookArtContract.cancelled("req_2")
        assertEquals(android.app.Activity.RESULT_CANCELED, cancel.resultCode)
        assertEquals(ExternalImportContract.STATUS_CANCELLED, cancel.status)

        val fail = ExternalBookArtContract.failure(ExternalImportContract.STATUS_BUSY, "req_3", "请稍后重试")
        assertEquals(ExternalImportContract.RESULT_ERROR, fail.resultCode)
        assertEquals(ExternalImportContract.STATUS_BUSY, fail.status)
        assertEquals("请稍后重试", fail.message)
    }

    @Test
    fun chapterNumbersNormalization() {
        assertNull(ExternalBookArtContract.normalizeChapterNumbers(null, 3).numbers)
        assertNull(ExternalBookArtContract.normalizeChapterNumbers(null, 3).error)

        val ok = ExternalBookArtContract.normalizeChapterNumbers(intArrayOf(1, 2, 10), 3)
        assertEquals(listOf(1L, 2L, 10L), ok.numbers)
        assertNull(ok.error)

        assertNotNull(ExternalBookArtContract.normalizeChapterNumbers(intArrayOf(1, 2), 3).error)
        assertNotNull(ExternalBookArtContract.normalizeChapterNumbers(intArrayOf(1, 0), 2).error)
        assertNotNull(ExternalBookArtContract.normalizeChapterNumbers(intArrayOf(-1, 2), 2).error)
        assertNotNull(ExternalBookArtContract.normalizeChapterNumbers(intArrayOf(1, 1), 2).error)
        assertNotNull(ExternalBookArtContract.normalizeChapterNumbers(intArrayOf(1), 0).error)
        assertNotNull(ExternalBookArtContract.normalizeChapterNumbers(intArrayOf(Int.MAX_VALUE), 1).error)
    }

    @Test
    fun v1SplitIndexesBackwardCompatible() {
        val old = ExternalImportContract.splitV1Items(3, null, null)
        assertNull(old.error)
        assertEquals(listOf(0, 1, 2), old.pageIndexes)
        assertNull(old.coverIndex)
        assertNull(old.detailIndex)

        val withArt = ExternalImportContract.splitV1Items(4, coverIndex = 3, detailIndex = 1)
        assertNull(withArt.error)
        assertEquals(listOf(0, 2), withArt.pageIndexes)
        assertEquals(3, withArt.coverIndex)
        assertEquals(1, withArt.detailIndex)

        assertNotNull(ExternalImportContract.splitV1Items(2, coverIndex = 2, detailIndex = null).error)
        assertNotNull(ExternalImportContract.splitV1Items(2, coverIndex = 1, detailIndex = 1).error)
        assertNotNull(ExternalImportContract.splitV1Items(1, coverIndex = 0, detailIndex = null).error)
        assertNotNull(ExternalImportContract.splitV1Items(0, null, null).error)
    }

    private val chapters = listOf(
        Chapter(1L, "第01话 开端"),
        Chapter(2L, "第02话 雨夜"),
        Chapter(3L, "第03话 归来"),
        Chapter(4L, "序章"),
    )

    @Test
    fun autoMatchByFileNameAndChapterTitle() {
        val items = listOf(
            ExternalBookArtMatcher.Item("t0", "01.jpg"),
            ExternalBookArtMatcher.Item("t1", "第02话 备用.png"),
            ExternalBookArtMatcher.Item("t2", "序章.webp"),
        )
        val matches = ExternalBookArtMatcher.match(chapters, items)
        assertEquals(listOf(Status.MATCHED, Status.MATCHED, Status.MATCHED), matches.map { it.status })
        assertEquals(1L, matches[0].chapterId)
        assertEquals(2L, matches[1].chapterId)
        assertEquals(4L, matches[2].chapterId)
    }

    @Test
    fun explicitChapterNumbersMapWithoutFileNames() {
        val items = listOf(
            ExternalBookArtMatcher.Item("t0", "cover_a.jpg"),
            ExternalBookArtMatcher.Item("t1", "cover_b.jpg"),
        )
        val matches = ExternalBookArtMatcher.match(chapters, items, numbers = listOf(3L, 1L))
        assertEquals(Status.MATCHED, matches[0].status)
        assertEquals(3L, matches[0].chapterId)
        assertEquals(Status.MATCHED, matches[1].status)
        assertEquals(1L, matches[1].chapterId)
    }

    @Test
    fun explicitNumbersReportMissingAndAmbiguousChapters() {
        val dup = chapters + Chapter(5L, "第02话 雨夜（重号）")
        val m1 = ExternalBookArtMatcher.match(chapters, listOf(ExternalBookArtMatcher.Item("t0", "x.jpg")), listOf(9L))
        assertEquals(Status.UNMATCHED, m1.single().status)
        assertTrue(m1.single().message.contains("没有编号为第 9 话"))

        val m2 = ExternalBookArtMatcher.match(dup, listOf(ExternalBookArtMatcher.Item("t0", "x.jpg")), listOf(2L))
        assertEquals(Status.UNMATCHED, m2.single().status)
        assertTrue(m2.single().message.contains("多个第 2 话"))
    }

    @Test
    fun autoDuplicateTargetIsConflictAndBlocksSave() {
        val items = listOf(
            ExternalBookArtMatcher.Item("t0", "第01话.jpg"),
            ExternalBookArtMatcher.Item("t1", "01.png"),
            ExternalBookArtMatcher.Item("t2", "第03话.jpg"),
        )
        val matches = ExternalBookArtMatcher.match(chapters, items)
        assertEquals(Status.DUPLICATE, matches[0].status)
        assertEquals(Status.DUPLICATE, matches[1].status)
        assertEquals(Status.MATCHED, matches[2].status)
        assertFalse(matches.all { it.status == Status.MATCHED })
    }

    @Test
    fun cropModeDefaultsToOriginalAndAcceptsBothModes() {
        assertEquals(ImageStore.CropMode.ORIGINAL, ExternalBookArtContract.Request().cropMode)

        val absent = ExternalBookArtContract.normalizeCropMode(false, null)
        assertNull(absent.error)
        assertEquals(ImageStore.CropMode.ORIGINAL, absent.mode)

        val original = ExternalBookArtContract.normalizeCropMode(true, " original ")
        assertNull(original.error)
        assertEquals(ImageStore.CropMode.ORIGINAL, original.mode)

        val cover = ExternalBookArtContract.normalizeCropMode(true, "Cover")
        assertNull(cover.error)
        assertEquals(ImageStore.CropMode.COVER, cover.mode)

        val bad = ExternalBookArtContract.normalizeCropMode(true, "STRETCH")
        assertTrue(bad.error?.contains("ORIGINAL") == true)
        assertTrue(bad.error?.contains("COVER") == true)

        val nonString = ExternalBookArtContract.normalizeCropMode(true, 1)
        assertNotNull(nonString.error)
        val nullValue = ExternalBookArtContract.normalizeCropMode(true, null)
        assertNotNull(nullValue.error)
    }

    @Test
    fun numbersCountMismatchMarksAllUnmatched() {
        val items = listOf(ExternalBookArtMatcher.Item("t0", "01.jpg"), ExternalBookArtMatcher.Item("t1", "02.jpg"))
        val matches = ExternalBookArtMatcher.match(chapters, items, numbers = listOf(1L))
        assertTrue(matches.all { it.status == Status.UNMATCHED })
        assertTrue(matches.all { it.message.contains("不一致") })
    }
}