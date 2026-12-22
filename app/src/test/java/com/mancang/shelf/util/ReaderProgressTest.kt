package com.mancang.shelf.util

import com.mancang.shelf.data.PageEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 2.1 长图阅读百分比与已读判定单测（纯函数）。 */
class ReaderProgressTest {

    private fun page(id: Long, w: Int, h: Int) = PageEntity(
        id = id, chapterId = 1L, fileName = "p$id.png", originalName = "p$id.png",
        width = w, height = h, sortOrder = id.toInt(), deletedAt = null,
    )

    private fun near(actual: Float, expected: Float) {
        assertTrue("expected $expected but was $actual", kotlin.math.abs(actual - expected) < 0.001f)
    }

    @Test
    fun longPagePercentByScrolledContentDistance() {
        val pages = listOf(page(1, 1000, 10000))
        val items = buildReaderItems(pages)
        // 屏宽 1000 → 显示高度 10000；视窗 2000 → 可滚动 8000
        val top = readerProgressPoint(items, pages, 0, 0, 1000, 2000f)!!
        assertEquals(0, top.pageIndex)
        near(top.percent, 0f)
        near(top.scrollablePx, 8000f)

        // 滚到正文 4000px 处 → 50%
        val tileH = 10000f / items.size
        val itemAt4000 = (4000f / tileH).toInt()
        val offsetAt4000 = (4000f - itemAt4000 * tileH).toInt()
        val mid = readerProgressPoint(items, pages, itemAt4000, offsetAt4000, 1000, 2000f)!!
        near(mid.percent, 0.5f)
        assertFalse(readerReachedContentEnd(mid))

        // 滚到底（正文 8000px）→ 100% 且记已读
        val itemAt8000 = (8000f / tileH).toInt()
        val offsetAt8000 = (8000f - itemAt8000 * tileH).toInt()
        val end = readerProgressPoint(items, pages, itemAt8000, offsetAt8000, 1000, 2000f)!!
        near(end.percent, 1f)
        assertTrue(readerReachedContentEnd(end))
    }

    @Test
    fun endCardMeansFullyRead() {
        val pages = listOf(page(1, 1000, 3000), page(2, 1000, 2000))
        val items = buildReaderItems(pages)
        // 首项已是话末卡片（下标 == items.size）→ 100%，定位最后一张图末尾
        val end = readerProgressPoint(items, pages, items.size, 0, 1000, 2000f)!!
        assertEquals(1, end.pageIndex)
        near(end.pageOffsetRatio, 1f)
        near(end.percent, 1f)
        assertTrue(readerReachedContentEnd(end))
    }

    @Test
    fun shortChapterIsFullPercentButNotEndByScroll() {
        val pages = listOf(page(1, 1000, 1000))
        val p = readerProgressPoint(buildReaderItems(pages), pages, 0, 0, 1000, 2000f)!!
        near(p.scrollablePx, 0f)
        near(p.percent, 1f)
        // 不足一屏时 readerReachedContentEnd 返回 false，由界面在内容成功显示后直接判定已读
        assertFalse(readerReachedContentEnd(p))
    }

    @Test
    fun multiPagePercentCountsOnlyPageHeights() {
        val pages = listOf(page(1, 1000, 2000), page(2, 1000, 2000))
        val items = buildReaderItems(pages)
        // 正文 4000，视窗 2000 → 可滚动 2000；第二张顶部 = 滚动 2000 → 100%
        val first = readerProgressPoint(items, pages, 0, 1000, 1000, 2000f)!!
        near(first.percent, 0.5f)
        assertEquals(0, first.pageIndex)
        near(first.pageOffsetRatio, 0.5f)
        val second = readerProgressPoint(items, pages, 1, 0, 1000, 2000f)!!
        near(second.percent, 1f)
        assertTrue(readerReachedContentEnd(second))
    }

    @Test
    fun targetForPercentRoundTrips() {
        val pages = listOf(page(1, 1000, 10000))
        val items = buildReaderItems(pages)
        for (percent in listOf(0f, 0.25f, 0.5f, 0.9f, 1f)) {
            val target = readerTargetForPercent(items, pages, percent, 1000, 2000f)
            assertNotNull(target)
            val (idx, off) = target!!
            val back = readerProgressPoint(items, pages, idx, off, 1000, 2000f)!!
            near(back.percent, percent)
        }
        // 不足一屏：回到顶部
        val shortPages = listOf(page(1, 1000, 1000))
        assertEquals(0 to 0, readerTargetForPercent(buildReaderItems(shortPages), shortPages, 0.7f, 1000, 2000f))
    }

    @Test
    fun longPageSplitIntoTiles() {
        val items = buildReaderItems(listOf(page(1, 1000, 10000)))
        assertEquals(7, items.size)
        assertTrue(items.all { it.pageIndex == 0 && it.tileCount == 7 })
        near(items[0].topFraction, 0f)
        near(items.last().topFraction + items.last().heightFraction, 1f)
    }
}