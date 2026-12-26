package com.mancang.shelf

import com.mancang.shelf.data.PageEntity
import com.mancang.shelf.util.FullChapter
import com.mancang.shelf.util.ReaderAutoScroll
import com.mancang.shelf.util.buildFullReaderLayout
import com.mancang.shelf.util.fullChapterReachedEnd
import com.mancang.shelf.util.fullReaderPercent
import com.mancang.shelf.util.fullReaderPoint
import com.mancang.shelf.util.fullReaderScrubTarget
import com.mancang.shelf.util.fullReaderTargetForChapter
import com.mancang.shelf.util.fullReaderTargetForChapterIndex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FullReaderLayoutTest {
    private fun page(id: Long, w: Int, h: Int, order: Int = 0) =
        PageEntity(id = id, chapterId = 0, fileName = "p$id.jpg", originalName = "p$id.jpg", width = w, height = h, sortOrder = order)

    private fun chapters() = listOf(
        FullChapter(11L, "第1话", listOf(page(1, 800, 1200), page(2, 800, 1600))),
        FullChapter(12L, "第2话 空", emptyList()),
        FullChapter(13L, "第3话", listOf(page(3, 800, 1200))),
    )

    @Test fun flattensAllValidChaptersWithZeroGapAndNoSeparatorItems() {
        val layout = buildFullReaderLayout(chapters())
        // 空章节被过滤
        assertEquals(listOf(11L, 13L), layout.chapters.map { it.chapterId })
        // 3 张普通图 = 3 项，没有话末卡片 / 下一章按钮 / 分隔线
        assertEquals(3, layout.items.size)
        assertEquals(3, layout.totalPages)
        assertEquals(listOf(0, 2), layout.chapterItemStart)
        assertEquals(listOf(0, 2), layout.chapterPageStart)
        assertEquals(listOf(11L, 11L, 13L), layout.items.map { it.chapterId })
        assertEquals(listOf(0, 1, 2), layout.items.map { it.globalPageIndex })
        assertTrue(layout.items[1].isLastPageOfChapter)
        assertTrue(layout.items[2].isLastPageOfChapter)
        assertFalse(layout.items[0].isLastPageOfChapter)
        // 不同章节的项 key 唯一
        assertEquals(layout.items.size, layout.items.map { it.key }.toSet().size)
    }

    @Test fun longPageTilesKeepChapterContinuity() {
        val ch = listOf(
            FullChapter(1L, "第1话", listOf(page(1, 800, 4000))), // 比例 5.0 → 4 个分区
            FullChapter(2L, "第2话", listOf(page(2, 800, 1200))),
        )
        val layout = buildFullReaderLayout(ch)
        assertEquals(5, layout.items.size)
        // 超长页的 4 个分区都属于同一张（第 1 张），下一话那 1 张是第 2 张
        assertEquals(listOf(0, 0, 0, 0, 1), layout.items.map { it.globalPageIndex })
        assertTrue(layout.items[3].isLastPageOfChapter)
        assertTrue(layout.items[4].isLastPageOfChapter) // 第 2 话只 1 张，它是该话最后一页
        assertEquals(2L, layout.items[4].chapterId)
        assertEquals(0, layout.items[4].pageIndex)
    }

    @Test fun currentPointMapsToGlobalListItemAndChapterLocalProgress() {
        val layout = buildFullReaderLayout(chapters())
        // 第 2 项（第 3 话第 1 页）顶部
        val pt = fullReaderPoint(layout, 2, 0, 800, 1200f)!!
        assertEquals(13L, pt.chapterId)
        assertEquals(3, pt.globalPageOneBased)
        assertEquals(3, pt.totalPages)
        assertEquals(0, pt.local.pageIndex)
        // 第 1 项（第 1 话第 2 页）中间偏移：章内 pct 按该章单独算
        val pt2 = fullReaderPoint(layout, 1, 300, 800, 1200f)!!
        assertEquals(11L, pt2.chapterId)
        assertEquals(2, pt2.globalPageOneBased)
        assertEquals(1, pt2.local.pageIndex)
        assertNull(fullReaderPoint(layout, 0, 0, 800, 0f))
    }

    @Test fun continueTargetMapsChapterPositionIntoFullList() {
        val layout = buildFullReaderLayout(chapters())
        val target = fullReaderTargetForChapter(layout, 13L, 0, 0f, 800)!!
        assertEquals(2, target.first)
        assertEquals(0, target.second)
        val target2 = fullReaderTargetForChapter(layout, 11L, 1, 0.5f, 800)!!
        assertEquals(1, target2.first)
        assertTrue(target2.second > 0)
        assertNull(fullReaderTargetForChapter(layout, 999L, 0, 0f, 800))
    }

    @Test fun shortChapterReachedEndOnlyAfterLaidOutAndLastPage() {
        val one = listOf(FullChapter(1L, "短章", listOf(page(1, 800, 600))), FullChapter(2L, "下一话", listOf(page(2, 800, 1200))))
        val layout = buildFullReaderLayout(one)
        val pt = fullReaderPoint(layout, 0, 0, 800, 1200f)!!
        assertTrue(pt.local.scrollablePx <= 0f)
        assertFalse(fullChapterReachedEnd(pt, chapterLaidOut = false))
        assertTrue(fullChapterReachedEnd(pt, chapterLaidOut = true))
    }

    @Test fun longChapterReachedEndNeedsScrolledToBottom() {
        val long = listOf(FullChapter(1L, "长章", (1..4).map { page(it.toLong(), 800, 1600, it) }))
        val layout = buildFullReaderLayout(long)
        // 顶部未读到底
        val top = fullReaderPoint(layout, 0, 0, 800, 1200f)!!
        assertFalse(fullChapterReachedEnd(top, true))
        // 最后一项靠近底部：滚动偏移设为最后一项底部（项高 1600，视窗 1200 → 项内 1600-...）
        val last = layout.items.lastIndex
        val bottom = fullReaderPoint(layout, last, 400, 800, 1200f)!!
        // 第 4 页顶部在 4800，项内偏移 400 → scrolled=5200，viewport=1200，scrollable=5200 → 已到末尾
        assertTrue(fullChapterReachedEnd(bottom, true))
    }

    @Test fun chapterIndexStartTargetMapsToFirstItemOfThatChapter() {
        val layout = buildFullReaderLayout(chapters())
        assertEquals(0 to 0, fullReaderTargetForChapterIndex(layout, 0))
        assertEquals(2 to 0, fullReaderTargetForChapterIndex(layout, 1))
        assertNull(fullReaderTargetForChapterIndex(layout, -1))
        assertNull(fullReaderTargetForChapterIndex(layout, 2))
    }

    @Test fun sideScrubberMapsFractionToGlobalHeightAndPercentRoundTrips() {
        // 三张图高度：1200 / 1600 / 1200 = 4000；视窗 1000 → 可滚动 3000
        val layout = buildFullReaderLayout(chapters())
        val top = fullReaderScrubTarget(layout, 0f, 800, 1000f)!!
        assertEquals(0, top.itemIndex)
        assertEquals(0, top.offsetPx)
        assertEquals(0, top.chapterIndex)
        assertEquals("第1话", top.chapterTitle)
        assertEquals(0f, fullReaderPercent(layout, 0, 0, 800, 1000f), 1e-4f)

        val mid = fullReaderScrubTarget(layout, 0.5f, 800, 1000f)!!
        assertEquals(1, mid.itemIndex) // 1500px 落在第 2 项（1200..2800）
        assertEquals(300, mid.offsetPx)
        assertEquals(0, mid.chapterIndex)
        assertEquals("第1话", mid.chapterTitle)
        assertEquals(0.5f, fullReaderPercent(layout, mid.itemIndex, mid.offsetPx, 800, 1000f), 1e-3f)

        val end = fullReaderScrubTarget(layout, 1f, 800, 1000f)!!
        assertEquals(2, end.itemIndex) // 3000px 落在第 3 话第 1 页，项内 200
        assertEquals(200, end.offsetPx)
        assertEquals(1, end.chapterIndex)
        assertEquals("第3话", end.chapterTitle)
        assertEquals(1f, fullReaderPercent(layout, end.itemIndex, end.offsetPx, 800, 1000f), 1e-3f)
    }

    @Test fun sideScrubberClampsAndHandlesShortOrEmptyLayout() {
        val layout = buildFullReaderLayout(chapters())
        // 越界比例夹紧到 0..1
        val down = fullReaderScrubTarget(layout, 2f, 800, 1000f)!!
        val up = fullReaderScrubTarget(layout, -1f, 800, 1000f)!!
        assertEquals(2, down.itemIndex)
        assertEquals(0, up.itemIndex)
        assertNull(fullReaderScrubTarget(layout, 0.5f, 800, 0f))
        assertNull(fullReaderScrubTarget(buildFullReaderLayout(emptyList()), 0.5f, 800, 1000f))

        // 正文不足一屏：不能滚动，滑块停在顶部
        val short = buildFullReaderLayout(listOf(FullChapter(1L, "短章", listOf(page(1, 800, 600)))))
        val t = fullReaderScrubTarget(short, 0.8f, 800, 1200f)!!
        assertEquals(0, t.itemIndex)
        assertEquals(0, t.offsetPx)
        assertEquals(0f, fullReaderPercent(short, 0, 0, 800, 1200f), 1e-6f)
    }
}

class ReaderAutoScrollTest {
    @Test fun speedIsCustomizableUpToOneThousandWithStandardDefault() {
        assertEquals(1, ReaderAutoScroll.MIN_SPEED_DP_PER_SEC)
        assertEquals(1000, ReaderAutoScroll.MAX_SPEED_DP_PER_SEC)
        assertEquals(100, ReaderAutoScroll.DEFAULT_SPEED_DP_PER_SEC)
        assertEquals(1, ReaderAutoScroll.coerceSpeed(0))
        assertEquals(1, ReaderAutoScroll.coerceSpeed(-5))
        assertEquals(1000, ReaderAutoScroll.coerceSpeed(1000))
        assertEquals(1000, ReaderAutoScroll.coerceSpeed(1001))
        assertEquals(1000, ReaderAutoScroll.coerceSpeed(Int.MAX_VALUE))
        assertEquals(777, ReaderAutoScroll.coerceSpeed(777))
        assertEquals(1000, ReaderAutoScroll.PRESET_SPEEDS.last())
        assertTrue(ReaderAutoScroll.PRESET_SPEEDS.all { it in 1..1000 })
        assertEquals("100 dp/s", ReaderAutoScroll.speedLabel(100))
        assertEquals("1000 dp/s", ReaderAutoScroll.speedLabel(1000))
        assertEquals("1000 dp/s", ReaderAutoScroll.speedLabel(5000))
    }

    @Test fun legacySpeedIndexesMigrateToDpPerSec() {
        assertEquals(50, ReaderAutoScroll.legacySpeedDpPerSec(0))
        assertEquals(100, ReaderAutoScroll.legacySpeedDpPerSec(1))
        assertEquals(160, ReaderAutoScroll.legacySpeedDpPerSec(2))
        assertEquals(100, ReaderAutoScroll.legacySpeedDpPerSec(99))
    }

    @Test fun customSpeedUpToMaxIsAppliedAndHigherValuesAreCapped() {
        // 1000 dp/s @1x 密度、100ms（单帧上限）：100px
        val fast = ReaderAutoScroll.advance(0.0, 100, 1000, 1f)
        assertEquals(100, fast.pixels)
        // 传入超过 1000 仍按 1000 封顶，避免越界速度
        assertEquals(100, ReaderAutoScroll.advance(0.0, 100, 5000, 1f).pixels)
        // 自定义非预设值 250 dp/s @2x 密度、16ms = 8px
        val custom = ReaderAutoScroll.advance(0.0, 16, 250, 2f)
        assertEquals(8, custom.pixels)
        assertEquals(0.0, custom.remainderPx, 1e-6)
        // 0 / 负数速度不滚动
        assertEquals(0, ReaderAutoScroll.advance(0.0, 16, 0, 1f).pixels)
    }

    @Test fun advanceUsesElapsedTimeDensityAndCarriesSubPixelRemainder() {
        // 1x 密度，100 dp/s ≈ 1.6667 px/帧 @60fps(16ms)
        val a = ReaderAutoScroll.advance(0.0, 16, 100, 1f)
        assertEquals(1, a.pixels)
        assertEquals(0.6, a.remainderPx, 1e-3)
        val b = ReaderAutoScroll.advance(a.remainderPx, 16, 100, 1f)
        assertEquals(2, b.pixels) // 1.6 + 0.6 = 2.2px
        assertEquals(0.2, b.remainderPx, 1e-3)
        // 慢速 50 dp/s @2x 密度：50*2*0.016=1.6px/帧
        assertEquals(1, ReaderAutoScroll.advance(0.0, 16, 50, 2f).pixels)
        // 不足 1px 余量可累积成 1px（即使每帧增量 <1px）
        var rem = 0.0
        var total = 0
        repeat(30) {
            val r = ReaderAutoScroll.advance(rem, 8, 50, 1f) // 每帧 0.4px
            rem = r.remainderPx
            total += r.pixels
        }
        assertEquals(12, total) // 30 * 0.4 = 12px
    }

    @Test fun frameTimeIsCappedToAvoidJumpAfterStutter() {
        val a = ReaderAutoScroll.advance(0.0, 5000, 100, 1f)
        // 单帧最多按 100ms 计：100dp/s * 1 * 0.1s = 10px
        assertEquals(10, a.pixels)
        val zero = ReaderAutoScroll.advance(0.5, 0, 100, 1f)
        assertEquals(0, zero.pixels)
        assertEquals(0.5, zero.remainderPx, 1e-6)
    }
}