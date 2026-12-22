package com.mancang.shelf.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChapterNumberingTest {

    @Test
    fun parsesArabicChinesePaddedAndSubtitle() {
        val a = ChapterNumbering.parseTitle("第09话 夜行 2026")!!
        assertEquals(9L, a.number)
        assertEquals(ChapterNumbering.NumberStyle.ARABIC, a.style)
        assertEquals(2, a.width)
        assertEquals("话", a.unit)
        assertEquals("夜行 2026", a.subtitle)

        val b = ChapterNumbering.parseTitle("第十二话·约定")!!
        assertEquals(12L, b.number)
        assertEquals(ChapterNumbering.NumberStyle.CHINESE, b.style)
        assertEquals("约定", b.subtitle)

        val c = ChapterNumbering.parseTitle("第2章 与 第10章 之间")!!
        assertEquals(2L, c.number)
        assertEquals("章", c.unit)

        assertNull(ChapterNumbering.parseTitle("序章"))
        assertNull(ChapterNumbering.parseTitle("夏天的第3次相遇"))
        assertNull(ChapterNumbering.parseTitle("番外"))
        assertNull(ChapterNumbering.parseTitle("第0话"))
    }

    @Test
    fun replacesNumberKeepingFormatAndSubtitle() {
        assertEquals("第10话 夜行 2026", ChapterNumbering.replaceNumber("第09话 夜行 2026", 10))
        assertEquals("第十三话·约定", ChapterNumbering.replaceNumber("第十二话·约定", 13))
        assertEquals("第06章 重逢", ChapterNumbering.replaceNumber("第02章 重逢", 6))
        assertEquals("第100章", ChapterNumbering.replaceNumber("第09章", 100))
        assertNull(ChapterNumbering.replaceNumber("番外", 3))
    }

    @Test
    fun rendersStyledTitle() {
        val zh = ChapterNumbering.TextStyle(ChapterNumbering.NumberStyle.CHINESE, "话")
        assertEquals("第十二话 重逢", ChapterNumbering.renderTitle(zh, 12, "重逢"))
        assertEquals("第一话", ChapterNumbering.renderTitle(zh, 1, "  "))
        val ar = ChapterNumbering.TextStyle(ChapterNumbering.NumberStyle.ARABIC, "章", 2)
        assertEquals("第06章 重逢", ChapterNumbering.renderTitle(ar, 6, "重逢"))
        assertEquals("第100章 重逢", ChapterNumbering.renderTitle(ar, 100, "重逢"))
    }

    private fun slots(vararg titles: String) = titles.mapIndexed { i, t -> ChapterNumbering.ChapterSlot(i + 1L, t, i) }

    @Test
    fun rangeBetweenAppendBeforeAndEmptyBook() {
        val list = slots("第2章", "第10章")
        val between = ChapterNumbering.computeRange(list, 1)
        assertTrue(between.hasAvailableNumber)
        assertEquals(3L, between.allowedMin)
        assertEquals(9L, between.allowedMax)
        assertEquals(3L, between.defaultNumber)
        assertEquals("可填 3～9，留空默认 3", between.hint(ChapterNumbering.defaultNewBookStyle()))
        assertNull(ChapterNumbering.validateNumberInRange(3, between))
        assertNull(ChapterNumbering.validateNumberInRange(9, between))
        assertNotNull(ChapterNumbering.validateNumberInRange(2, between))
        assertNotNull(ChapterNumbering.validateNumberInRange(10, between))
        assertEquals("请输入 3～9 的整数", between.rangeError())

        val append = ChapterNumbering.computeRange(list, 2)
        assertEquals(11L, append.allowedMin)
        assertNull(append.allowedMax)
        assertEquals(11L, append.defaultNumber)
        assertEquals("请输入大于 10 的整数，留空默认 11", append.hint(ChapterNumbering.defaultNewBookStyle()))
        assertNotNull(ChapterNumbering.validateNumberInRange(10, append))
        assertNull(ChapterNumbering.validateNumberInRange(100, append))

        val beforeFirst = ChapterNumbering.computeRange(list, 0)
        assertEquals(1L, beforeFirst.allowedMin)
        assertEquals(1L, beforeFirst.allowedMax)
        assertEquals(1L, beforeFirst.defaultNumber)
        assertNull(ChapterNumbering.validateNumberInRange(1, beforeFirst))
        assertNotNull(ChapterNumbering.validateNumberInRange(2, beforeFirst))

        val empty = ChapterNumbering.computeRange(emptyList(), 0)
        assertTrue(empty.hasAvailableNumber)
        assertEquals(1L, empty.allowedMin)
        assertNull(empty.allowedMax)
        assertEquals(1L, empty.defaultNumber)
    }

    @Test
    fun adjacentNumbersMakeInsertionUnavailable() {
        for (list in listOf(slots("第1章", "第2章"), slots("第3章", "第2章"))) {
            val r = ChapterNumbering.computeRange(list, 1)
            assertFalse(r.hasAvailableNumber)
            assertEquals(ChapterNumbering.NO_AVAILABLE_MSG, r.reason)
            assertNotNull(ChapterNumbering.validateNumberInRange(3, r))
            assertNotNull(ChapterNumbering.validateDefaultNumber(r))
        }
        val firstOne = ChapterNumbering.computeRange(slots("第1章", "第3章"), 0)
        assertFalse(firstOne.hasAvailableNumber)
    }

    @Test
    fun unnumberedChaptersAreSkippedWhenFindingNeighbours() {
        val list = slots("第七章 夜行", "番外", "第十章 归来")
        val afterExtra = ChapterNumbering.computeRange(list, 2)
        assertEquals(8L, afterExtra.defaultNumber)
        assertEquals(8L, afterExtra.allowedMin)
        assertEquals(9L, afterExtra.allowedMax)

        val noNumbers = slots("序章", "番外")
        val r = ChapterNumbering.computeRange(noNumbers, 2)
        assertEquals(3L, r.defaultNumber)
        assertEquals(1L, r.allowedMin)
        assertNull(r.allowedMax)
    }

    @Test
    fun styleForInsertionInheritsFollowingThenPreviousThenDefault() {
        val list = slots("第1话", "第02章 雨夜", "第十二话·约定")
        val style = ChapterNumbering.styleForInsertion(list, 1)
        assertEquals(ChapterNumbering.NumberStyle.ARABIC, style.style)
        assertEquals("章", style.unit)
        assertEquals(2, style.width)

        val append = ChapterNumbering.styleForInsertion(list, 3)
        assertEquals(ChapterNumbering.NumberStyle.CHINESE, append.style)
        assertEquals("话", append.unit)

        val noNum = ChapterNumbering.styleForInsertion(slots("序章"), 1)
        assertEquals(ChapterNumbering.NumberStyle.CHINESE, noNum.style)
        assertEquals("话", noNum.unit)
    }

    @Test
    fun uniquenessUsesNumericValueAcrossFormatsAndSubtitle() {
        val list = slots("第09话 夜行 2026", "第十二话·约定")
        assertEquals(1L, ChapterNumbering.firstDuplicateFor(9, list)?.id)
        assertEquals(2L, ChapterNumbering.firstDuplicateFor(12, list)?.id)
        assertNull(ChapterNumbering.firstDuplicateFor(10, list))
        assertNull(ChapterNumbering.firstDuplicateFor(9, list, excludeId = 1L))
        assertTrue(ChapterNumbering.validateUniqueSlots(list, "话").isEmpty())

        val renumbered = ChapterNumbering.applyRenumbers(list, mapOf(2L to 9L))
        assertEquals("第九话·约定", renumbered[1].title)
        assertEquals(1, ChapterNumbering.validateUniqueSlots(renumbered, "话").size)
    }

    @Test
    fun singleChapterZipLayoutSkipsShellsAndDetectsMultiChapter() {
        val single = ChapterNumbering.analyzeSingleChapterZip(listOf("第01话/10.jpg", "第01话/2.jpg", "封面.jpg"))
        assertNull(single.fatal)
        assertEquals(listOf("封面.jpg", "第01话/2.jpg", "第01话/10.jpg"), single.sortedImagePaths)
        assertEquals(listOf("第01话"), single.imageFolders)

        val wrappedSingle = ChapterNumbering.analyzeSingleChapterZip(listOf("星空之下/第01话/01.jpg", "星空之下/第01话/02.jpg"))
        assertNull(wrappedSingle.fatal)
        assertEquals(listOf("星空之下", "第01话"), wrappedSingle.skippedShells)

        val collection = ChapterNumbering.analyzeSingleChapterZip(listOf("星空之下/第01话/01.jpg", "星空之下/第02话/01.jpg"))
        assertNotNull(collection.fatal)
        assertEquals(listOf("第01话", "第02话"), collection.imageFolders)
        assertTrue(collection.sortedImagePaths.isEmpty())

        val topMulti = ChapterNumbering.analyzeSingleChapterZip(listOf("第1话/01.jpg", "第2话/01.jpg"))
        assertNotNull(topMulti.fatal)

        val rootAndOne = ChapterNumbering.analyzeSingleChapterZip(listOf("01.jpg", "第1话/02.jpg"))
        assertNull(rootAndOne.fatal)
        assertEquals(listOf("第1话"), rootAndOne.imageFolders)
    }

    @Test
    fun chineseNumberLongSupportsLargeValues() {
        assertEquals("一万零一", ChapterNumbering.chineseNumber(10001))
        assertEquals("十万零十", ChapterNumbering.chineseNumber(100010))
        assertEquals(2026L, ChapterNumbering.parseChineseLong("二零二六"))
        assertEquals(10001L, ChapterNumbering.parseChineseLong("一万零一"))
        assertEquals("一万零一", ChapterNumbering.chineseNumber(10001))
    }
}