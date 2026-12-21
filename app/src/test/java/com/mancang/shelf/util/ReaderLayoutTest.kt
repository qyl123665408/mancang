package com.mancang.shelf.util

import com.mancang.shelf.data.PageEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 阅读页排版与位置换算（超长图分区、精确位置恢复、进度反算）的纯函数测试。 */
class ReaderLayoutTest {

    private fun page(id: Long, w: Int, h: Int) = PageEntity(id = id, chapterId = 1L, fileName = "p$id.jpg", width = w, height = h)

    @Test
    fun normalPageIsSingleItem() {
        val pages = listOf(page(1, 1000, 1500), page(2, 1000, 2500)) // 1.5 与 2.5 都不超过阈值
        val items = buildReaderItems(pages)
        assertEquals(2, items.size)
        items.forEach {
            assertEquals(1, it.tileCount)
            assertEquals(0f, it.topFraction)
            assertEquals(1f, it.heightFraction)
        }
    }

    @Test
    fun longPageIsSplitIntoTilesCoveringWholePage() {
        val pages = listOf(page(1, 1000, 10000)) // 高宽比 10 → ceil(10 / 1.5) = 7 块
        val items = buildReaderItems(pages)
        assertEquals(7, items.size)
        assertEquals(7, items[0].tileCount)
        assertEquals(0f, items.first().topFraction)
        assertEquals(1f, items.last().topFraction + items.last().heightFraction, 1e-5f)
        items.forEachIndexed { i, it ->
            assertEquals(0, it.pageIndex)
            assertEquals(i, it.tileIndex)
        }
        // 相邻分区首尾相接
        for (i in 1 until items.size) {
            assertEquals(items[i - 1].topFraction + items[i - 1].heightFraction, items[i].topFraction, 1e-5f)
        }
    }

    @Test
    fun mixedPagesKeepPageOrderAndPageIndexes() {
        val pages = listOf(page(1, 1000, 1000), page(2, 1000, 8000), page(3, 1000, 1200))
        val items = buildReaderItems(pages)
        assertEquals(1, items.count { it.pageIndex == 0 })
        assertEquals(6, items.count { it.pageIndex == 1 }) // ceil(8/1.5)=6
        assertEquals(1, items.count { it.pageIndex == 2 })
        assertEquals(listOf(0, 1, 1, 1, 1, 1, 1, 2), items.map { it.pageIndex })
    }

    @Test
    fun initialPositionRestoresOffsetInsideNormalPage() {
        val pages = listOf(page(1, 1000, 2000), page(2, 1000, 1000))
        val items = buildReaderItems(pages)
        // 第 0 页显示高度 = 1000 × 2 = 2000px；位置比例 0.5 → 偏移 1000px
        val (idx, off) = initialReaderPosition(items, pages, 0, 0.5f, 1000)
        assertEquals(0, idx)
        assertEquals(1000, off)
    }

    @Test
    fun initialPositionFindsTileForLongPage() {
        val pages = listOf(page(1, 1000, 10000)) // 7 块，每块占 1/7 ≈ 0.142857
        val items = buildReaderItems(pages)
        // 位置比例 0.3 落在第 3 块（下标 2）：top = 2/7 ≈ 0.2857
        val (idx, off) = initialReaderPosition(items, pages, 0, 0.3f, 1000)
        assertEquals(2, idx)
        val tileH = 1000f * 10f / 7f // ≈1428.57px
        val expected = ((0.3f - 2f / 7f) / (1f / 7f)) * tileH
        assertEquals(expected, off.toFloat(), 2f)
    }

    @Test
    fun initialPositionStartingNewChapterIsTopOfFirstPage() {
        val pages = listOf(page(1, 1000, 1500), page(2, 1000, 1500))
        val items = buildReaderItems(pages)
        assertEquals(0 to 0, initialReaderPosition(items, pages, 0, 0f, 1080))
        // 越界参数被夹紧
        val (idx, _) = initialReaderPosition(items, pages, 99, 5f, 1080)
        assertEquals(1, idx)
    }

    @Test
    fun progressRoundTripMatchesInitialPosition() {
        val pages = listOf(page(1, 1000, 2000), page(2, 1000, 10000))
        val items = buildReaderItems(pages)
        val (idx, off) = initialReaderPosition(items, pages, 0, 0.25f, 1000)
        val prog = readerProgressAt(items, pages, idx, off, 1000)
        assertEquals(0, prog?.first)
        assertEquals(0.25f, prog!!.second, 1e-4f)

        // 超长页：第 2 张（下标 1），比例 0.62 → 落在分区 4（0.5714~0.7143）
        val (longIdx, longOff) = initialReaderPosition(items, pages, 1, 0.62f, 1000)
        val longProg = readerProgressAt(items, pages, longIdx, longOff, 1000)
        assertEquals(1, longProg?.first)
        assertEquals(0.62f, longProg!!.second, 1e-3f)
    }

    @Test
    fun reachedLastPageWhenFirstVisibleItemIsOnLastPage() {
        val pages = listOf(page(1, 1000, 1500), page(2, 1000, 1500), page(3, 1000, 9000))
        val items = buildReaderItems(pages)
        val lastPageFirstItem = items.indexOfFirst { it.pageIndex == 2 }
        assertFalse(readerHasReachedLastPage(items, 0, 1, atEnd = false, pageCount = pages.size))
        assertFalse(readerHasReachedLastPage(items, lastPageFirstItem - 1, lastPageFirstItem, atEnd = false, pageCount = pages.size))
        assertTrue(readerHasReachedLastPage(items, lastPageFirstItem, lastPageFirstItem, atEnd = false, pageCount = pages.size))
        assertTrue(readerHasReachedLastPage(items, items.lastIndex, items.lastIndex, atEnd = false, pageCount = pages.size))
        // 空章节
        assertFalse(readerHasReachedLastPage(items, 0, 0, atEnd = false, pageCount = 0))
        assertFalse(readerHasReachedLastPage(emptyList(), 0, 0, atEnd = true, pageCount = 0))
    }

    @Test
    fun reachedLastPageWhenScrolledToEndWithLongPageBeforeShortLastPage() {
        // 复现真机「第三话」：第 1 张是超长图（1000x5000，4 个分区），最后 1 张是宽图（1600x800，1 个分区）
        val pages = listOf(page(1, 1000, 5000), page(2, 1600, 800))
        val items = buildReaderItems(pages)
        val lastTileOfFirstPage = items.indexOfLast { it.pageIndex == 0 }
        // 还没滚到底：第一可见项是超长图的最后一段，最后一页只是部分露出 → 不标已读
        assertFalse(readerHasReachedLastPage(items, lastTileOfFirstPage, lastTileOfFirstPage + 1, atEnd = false, pageCount = pages.size))
        // 滚到底：第一可见项仍是超长图的最后一段，最后可见项是「本话阅读结束」卡片（下标越界 = items.size）→ 已读
        assertTrue(readerHasReachedLastPage(items, lastTileOfFirstPage, items.size, atEnd = true, pageCount = pages.size))
        // 滚到底但最后可见项还停在超长图分区（异常布局）→ 不标已读
        assertFalse(readerHasReachedLastPage(items, lastTileOfFirstPage, lastTileOfFirstPage, atEnd = true, pageCount = pages.size))
    }
}