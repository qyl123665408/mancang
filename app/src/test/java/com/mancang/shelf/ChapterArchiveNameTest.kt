package com.mancang.shelf

import com.mancang.shelf.util.ChapterArchiveName
import com.mancang.shelf.util.ChapterNumbering
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChapterArchiveNameTest {
    private val arabic = ChapterNumbering.TextStyle(ChapterNumbering.NumberStyle.ARABIC, "话", 0)
    private val padded = ChapterNumbering.TextStyle(ChapterNumbering.NumberStyle.ARABIC, "话", 2)
    private val chinese = ChapterNumbering.TextStyle(ChapterNumbering.NumberStyle.CHINESE, "话", 0)

    private fun num(name: String): Long? = ChapterArchiveName.parse(name).number

    @Test fun explicitChineseMarkers() {
        assertEquals(5L, num("第05话.zip"))
        assertEquals(5L, num("第5話.cbz"))
        assertEquals(5L, num("第5章.zip"))
        assertEquals(5L, num("第5回.zip"))
        assertEquals(5L, num("第5集.zip"))
        assertEquals(5L, num("第五话.zip"))
        assertEquals(12L, num("第十二话.zip"))
        assertEquals(12L, num("第12話 [v2].zip"))
        assertEquals(ChapterArchiveName.Confidence.EXPLICIT, ChapterArchiveName.parse("第05话.zip").confidence)
    }

    @Test fun explicitEnglishMarkersCaseInsensitive() {
        assertEquals(5L, num("Chapter 5.zip"))
        assertEquals(5L, num("chapter05.zip"))
        assertEquals(5L, num("Ch.5.zip"))
        assertEquals(5L, num("Ch 5.cbz"))
        assertEquals(5L, num("Episode 5.zip"))
        assertEquals(5L, num("EP05.zip"))
        assertEquals(3L, num("Vol.2 Ch.3.zip"))
        assertEquals(3L, num("第2季 第3话.zip"))
    }

    @Test fun pureNumberIsOnlyCandidateAndLowConfidence() {
        val p = ChapterArchiveName.parse("005.zip")
        assertEquals(5L, p.number)
        assertEquals(ChapterArchiveName.Confidence.PURE_NUMBER, p.confidence)
        assertEquals("5", ChapterArchiveName.parse("5.zip").number.toString())
        assertEquals("3", ChapterArchiveName.parse("003.cbz").number.toString())
        // 4 位年份 / 带副标题的纯数字不是候选
        assertNull(num("2026.zip"))
        assertNull(num("05-06.zip"))
        assertNull(num("005 初雪.zip"))
    }

    @Test fun nonChapterUnitsRangesDecimalsDatesDoNotLocate() {
        assertNull(num("第5卷.zip"))
        assertNull(num("Vol.5.zip"))
        assertNull(num("第5册.zip"))
        assertNull(num("第5部.zip"))
        assertNull(num("第5篇.zip"))
        assertNull(num("第5-6话.zip"))
        assertNull(num("Ch.5-6.zip"))
        assertNull(num("05-06.zip"))
        assertNull(num("3.5话.zip"))
        assertNull(num("2026-12-22.zip"))
        assertNull(num("2026.zip"))
        assertNull(num("番外.zip"))
        assertNull(num("后记 设定集.zip"))
    }

    @Test fun uniqueExplicitBeatsRangeDecimalDateAndFullWidth() {
        assertEquals(3L, num("第5-6话 第3话.zip"))
        assertEquals(3L, num("3.5话 第3话.zip"))
        assertEquals(3L, num("2026-12-22 第3话.zip"))
        assertEquals(5L, num("第０５话 初雪.zip"))
        // 多个不同明确标记：歧义，不取第一个数字
        val amb = ChapterArchiveName.parse("第3话 第5话.zip")
        assertNull(amb.number)
        assertTrue(amb.ambiguous)
    }

    @Test fun ambiguityDoesNotFallBackToPureNumbers() {
        val p = ChapterArchiveName.parse("05 第3话 第4话.zip")
        assertNull(p.number)
        assertTrue(p.ambiguous)
        assertFalse(p.located)
    }

    @Test fun finalTitleFollowsTargetStyleAndKeepsSubtitle() {
        val p1 = ChapterArchiveName.parse("[汉化组] 星空之下 第03话 初雪 [v2].zip")
        assertEquals(3L, p1.number)
        assertEquals("第3话 初雪 [v2]", ChapterArchiveName.finalTitle(p1, arabic, true))

        assertEquals("第5话", ChapterArchiveName.finalTitle(ChapterArchiveName.parse("第05话.zip"), arabic, true))
        assertEquals("第05话", ChapterArchiveName.finalTitle(ChapterArchiveName.parse("第05话.zip"), padded, true))
        assertEquals("第五话", ChapterArchiveName.finalTitle(ChapterArchiveName.parse("005.zip"), chinese, true))
        assertEquals("第5话", ChapterArchiveName.finalTitle(ChapterArchiveName.parse("005.zip"), arabic, true))
        assertEquals("番外", ChapterArchiveName.finalTitle(ChapterArchiveName.parse("番外.zip"), arabic, true))
        // 去掉标记前书名 / 标签与前导分隔符
        assertEquals("第3话 初雪 [v2]", ChapterArchiveName.finalTitle(ChapterArchiveName.parse("[组][作者] 第3话 - 初雪  [v2].zip"), arabic, true))
    }

    @Test fun unlocatedOrTargetWithoutNumbersKeepsOriginalBaseName() {
        assertEquals("[组] 星空 番外", ChapterArchiveName.finalTitle(ChapterArchiveName.parse("[组] 星空 番外.zip"), arabic, true))
        // 目标书没有任何可识别序号：不猜位置，保留原名（去扩展名）
        assertEquals("[汉化组] 星空之下 第03话", ChapterArchiveName.finalTitle(ChapterArchiveName.parse("[汉化组] 星空之下 第03话.zip"), null, false))
        assertEquals("005", ChapterArchiveName.finalTitle(ChapterArchiveName.parse("005.zip"), null, false))
    }
}