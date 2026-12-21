package com.mancang.shelf.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChapterNamingTest {

    @Test
    fun chineseNumbers() {
        assertEquals("一", ChapterNaming.chineseNumber(1))
        assertEquals("九", ChapterNaming.chineseNumber(9))
        assertEquals("十", ChapterNaming.chineseNumber(10))
        assertEquals("十一", ChapterNaming.chineseNumber(11))
        assertEquals("二十", ChapterNaming.chineseNumber(20))
        assertEquals("二十一", ChapterNaming.chineseNumber(21))
        assertEquals("一百", ChapterNaming.chineseNumber(100))
        assertEquals("一百零一", ChapterNaming.chineseNumber(101))
        assertEquals("一百一十", ChapterNaming.chineseNumber(110))
        assertEquals("一百二十三", ChapterNaming.chineseNumber(123))
        assertEquals("九百九十九", ChapterNaming.chineseNumber(999))
        assertEquals("1000", ChapterNaming.chineseNumber(1000))
    }

    @Test
    fun defaultTitleAndParseRoundTrip() {
        for (n in listOf(1, 2, 9, 10, 11, 20, 21, 99, 100, 101, 110, 123, 999)) {
            val title = ChapterNaming.defaultTitle(n)
            assertEquals("round trip $n ($title)", n, ChapterNaming.parseDefaultNumber(title))
        }
        assertEquals("第一话", ChapterNaming.defaultTitle(1))
        assertEquals("第十二话", ChapterNaming.defaultTitle(12))
    }

    @Test
    fun nonDefaultTitlesParseToNull() {
        assertNull(ChapterNaming.parseDefaultNumber("序章"))
        assertNull(ChapterNaming.parseDefaultNumber("第1话"))
        assertNull(ChapterNaming.parseDefaultNumber("番外·特别篇"))
        assertNull(ChapterNaming.parseDefaultNumber("第十二话 上"))
        assertNull(ChapterNaming.parseDefaultNumber(""))
    }

    @Test
    fun nextDefaultTitleStartsFromOneAndIncrements() {
        assertEquals("第一话", ChapterNaming.nextDefaultTitle(emptyList()))
        assertEquals("第四话", ChapterNaming.nextDefaultTitle(listOf("第一话", "第二话", "第三话")))
        // 自定义标题不影响计数：数量兜底
        assertEquals("第三话", ChapterNaming.nextDefaultTitle(listOf("序章", "后记")))
    }

    @Test
    fun nextDefaultTitleSkipsDeletedMiddleNumbers() {
        // 删掉第三话后再添加：取最大已存在话数 + 1，不与现有重名
        assertEquals("第五话", ChapterNaming.nextDefaultTitle(listOf("第一话", "第二话", "第四话")))
    }

    @Test
    fun nextDefaultTitleUsesParseableMaximum() {
        // 存在比数量更大的默认标题（例如中间有自定义标题）时，按最大话数 + 1
        assertEquals("第十一话", ChapterNaming.nextDefaultTitle(listOf("第一话", "第十话", "番外")))
    }
}