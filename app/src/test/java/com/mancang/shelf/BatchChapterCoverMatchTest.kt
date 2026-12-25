package com.mancang.shelf

import com.mancang.shelf.util.BatchChapterCoverMatch
import com.mancang.shelf.util.BatchChapterCoverMatch.Chapter
import com.mancang.shelf.util.BatchChapterCoverMatch.Confidence
import com.mancang.shelf.util.BatchChapterCoverMatch.Source
import com.mancang.shelf.util.BatchChapterCoverMatch.Status
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BatchChapterCoverMatchTest {
    private val chapters = listOf(
        Chapter(1L, "第01话 开端"),
        Chapter(2L, "第02话 雨夜"),
        Chapter(3L, "第03话 归来"),
        Chapter(4L, "序章"),
        Chapter(5L, "番外 日常"),
    )

    private fun matchOne(name: String, folder: String? = null, manual: Map<String, Long?> = emptyMap(), chs: List<Chapter> = chapters): BatchChapterCoverMatch.Result =
        BatchChapterCoverMatch.match(chs, listOf(Source("k", name, folder)), manual).single()

    @Test
    fun explicitChineseNumberAndEnglishChapterMatchByNumber() {
        val a = matchOne("第02话 雨夜.jpg")
        assertEquals(2L, a.matchedChapterId)
        assertEquals(Confidence.EXPLICIT, a.confidence)
        assertEquals(Status.MATCHED, a.status)

        val b = matchOne("Chapter 03.png")
        assertEquals(3L, b.matchedChapterId)
        assertEquals(Confidence.EXPLICIT, b.confidence)

        val c = matchOne("第1章 新的开始.WEBP")
        assertEquals(1L, c.matchedChapterId)
        assertEquals(Confidence.EXPLICIT, c.confidence)
    }

    @Test
    fun pureNumericImageNameMatchesChapterNumber() {
        val a = matchOne("02.jpg")
        assertEquals(2L, a.matchedChapterId)
        assertEquals(Confidence.PURE_NUMBER, a.confidence)
        assertTrue(a.message.contains("纯数字"))

        val b = matchOne("001.png")
        assertEquals(1L, b.matchedChapterId)
        assertEquals(Confidence.PURE_NUMBER, b.confidence)
    }

    @Test
    fun zipFolderNameUsedWhenFileHasNoNumber() {
        val a = matchOne("封面.jpg", folder = "缩略图/第03话 归来")
        assertEquals(3L, a.matchedChapterId)
        assertEquals(Confidence.FOLDER, a.confidence)

        val b = matchOne("cover.png", folder = "第02话")
        assertEquals(2L, b.matchedChapterId)
        assertEquals(Confidence.FOLDER, b.confidence)
    }

    @Test
    fun fileNameNumberTakesPrecedenceOverFolderNumber() {
        val r = matchOne("第02话.jpg", folder = "第03话")
        assertEquals(2L, r.matchedChapterId)
        assertEquals(Confidence.EXPLICIT, r.confidence)
    }

    @Test
    fun exactChapterTitleMatchesUnnumberedChapters() {
        val a = matchOne("序章.jpg")
        assertEquals(4L, a.matchedChapterId)
        assertEquals(Confidence.TITLE, a.confidence)

        val b = matchOne("封面.png", folder = "番外 日常")
        assertEquals(5L, b.matchedChapterId)
        assertEquals(Confidence.TITLE, b.confidence)
    }

    @Test
    fun unknownOrUnparseableFileIsUnmatchedWithReason() {
        val a = matchOne("第09话.jpg")
        assertEquals(Status.UNMATCHED, a.status)
        assertEquals(9L, a.parsedNumber)
        assertNull(a.matchedChapterId)
        assertTrue(a.message.contains("没有编号为第 9 话"))

        val b = matchOne("美丽封面.jpg")
        assertEquals(Status.UNMATCHED, b.status)
        assertNull(b.parsedNumber)
        assertTrue(b.message.contains("未识别"))

        val c = matchOne("第1-2话.jpg")
        assertEquals(Status.UNMATCHED, c.status)
        assertNull(c.parsedNumber)
    }

    @Test
    fun duplicateChapterNumbersAreNotGuessed() {
        val dup = listOf(Chapter(1L, "第1话 甲"), Chapter(2L, "第1话 乙"))
        val r = matchOne("第01话.jpg", chs = dup)
        assertEquals(Status.UNMATCHED, r.status)
        assertNull(r.matchedChapterId)
        assertTrue(r.message.contains("多个第 1 话"))
    }

    @Test
    fun manualAssignmentOverridesAutoAndNullExcludes() {
        val r = matchOne("第02话.jpg", manual = mapOf("k" to 5L))
        assertEquals(5L, r.matchedChapterId)
        assertEquals(Status.MATCHED, r.status)
        assertTrue(r.message.contains("手动指定"))

        val excluded = matchOne("第02话.jpg", manual = mapOf("k" to null))
        assertEquals(Status.UNMATCHED, excluded.status)
        assertNull(excluded.matchedChapterId)
        assertTrue(excluded.message.contains("不指定"))
        assertFalse(excluded.matched)
    }

    @Test
    fun manualAssignmentToMissingChapterIsRejected() {
        val r = matchOne("第02话.jpg", manual = mapOf("k" to 999L))
        assertEquals(Status.UNMATCHED, r.status)
        assertNull(r.matchedChapterId)
        assertTrue(r.message.contains("已不存在"))
    }

    @Test
    fun twoImagesForSameChapterAreBothDuplicateUntilResolved() {
        val sources = listOf(
            Source("a", "第01话.jpg"),
            Source("b", "01.png"),
            Source("c", "第03话.jpg"),
        )
        val auto = BatchChapterCoverMatch.match(chapters, sources)
        assertEquals(Status.DUPLICATE, auto.first { it.key == "a" }.status)
        assertEquals(Status.DUPLICATE, auto.first { it.key == "b" }.status)
        assertEquals(Status.MATCHED, auto.first { it.key == "c" }.status)
        assertFalse(auto.first { it.key == "a" }.matched)

        val fixed = BatchChapterCoverMatch.match(chapters, sources, manual = mapOf("b" to 2L))
        assertEquals(Status.MATCHED, fixed.first { it.key == "a" }.status)
        assertEquals(2L, fixed.first { it.key == "b" }.matchedChapterId)
        assertEquals(Status.MATCHED, fixed.first { it.key == "b" }.status)
        assertEquals(1L, fixed.first { it.key == "a" }.matchedChapterId)
    }

    @Test
    fun leadingNumberChapterTitleCanBeMatched() {
        val chs = listOf(Chapter(10L, "01 开端"), Chapter(11L, "02 雨夜"))
        val r = matchOne("第2话.jpg", chs = chs)
        assertEquals(11L, r.matchedChapterId)
        assertEquals(Status.MATCHED, r.status)
    }
}