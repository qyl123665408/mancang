package com.mancang.shelf.util

import com.mancang.shelf.data.PageEntity
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * 阅读页排版与位置换算（2.0 纯函数，便于单元测试）。
 *
 * 普通页（高宽比 ≤ 2.5）：整张图作为一个列表项，按屏宽 × 高宽比占位，Coil 按显示尺寸解码。
 * 超长图（高宽比 > 2.5）：按约 1.5 倍屏宽的块高切成多段（tile），
 * 每个 tile 单独解码（BitmapRegionDecoder 只解当前可见区域），避免整张超长图一次解码占满内存。
 */

/** 切分超长图的高宽比阈值：超过它就分区解码。 */
const val LONG_PAGE_RATIO = 2.5f

/** 超长图每个分区的高度（相对屏宽的倍数）。 */
const val LONG_PAGE_TILE_RATIO = 1.5f

/** 未记录原始宽高时的默认高宽比。 */
const val DEFAULT_PAGE_RATIO = 1.4f

/** 阅读页列表里的一项：整张普通页，或超长页的其中一个分区。 */
data class ReaderItem(
    /** 属于第几张图（pages 下标） */
    val pageIndex: Int,
    /** 第几个分区（普通页恒为 0） */
    val tileIndex: Int,
    /** 这一页一共被切成几个分区（普通页恒为 1） */
    val tileCount: Int,
    /** 本分区顶部在整页高度中的比例（0..1） */
    val topFraction: Float,
    /** 本分区高度占整页高度的比例（>0，所有分区之和为 1） */
    val heightFraction: Float,
)

/** 一张图的高度 / 宽度；宽高缺失或非法时用默认比例。 */
fun pageHeightRatio(page: PageEntity): Float =
    if (page.width > 0 && page.height > 0) page.height.toFloat() / page.width.toFloat() else DEFAULT_PAGE_RATIO

/** 是否属于需要分区解码的超长图。 */
fun isLongPage(page: PageEntity): Boolean = pageHeightRatio(page) > LONG_PAGE_RATIO

/** 把一话的图片列表展开为阅读页列表项（普通页 1 项，超长图 N 项）。 */
fun buildReaderItems(pages: List<PageEntity>): List<ReaderItem> {
    val out = ArrayList<ReaderItem>(pages.size)
    pages.forEachIndexed { pageIndex, page ->
        val ratio = pageHeightRatio(page)
        val tileCount = if (ratio > LONG_PAGE_RATIO) {
            ceil(ratio / LONG_PAGE_TILE_RATIO).toInt().coerceAtLeast(1)
        } else {
            1
        }
        for (t in 0 until tileCount) {
            val top = t.toFloat() / tileCount
            val bottom = (t + 1).toFloat() / tileCount
            out += ReaderItem(
                pageIndex = pageIndex,
                tileIndex = t,
                tileCount = tileCount,
                topFraction = top,
                heightFraction = bottom - top,
            )
        }
    }
    return out
}

/**
 * 打开某一话时恢复到精确位置：返回（列表项下标, 该项内的像素偏移）。
 *  - 普通页：偏移 = 图内比例 × 该图显示高度；
 *  - 超长页：先找到包含该比例的分区，再算分区内偏移；
 *  - 比例超出范围时夹紧到 [0,1]，越界的页码夹紧到最后一页。
 */
fun initialReaderPosition(
    items: List<ReaderItem>,
    pages: List<PageEntity>,
    startPageIndex: Int,
    startOffsetRatio: Float,
    screenWidthPx: Int,
): Pair<Int, Int> {
    if (items.isEmpty() || pages.isEmpty()) return 0 to 0
    val lastPageIndex = pages.lastIndex
    val pageIdx = startPageIndex.coerceIn(0, lastPageIndex)
    val ratio = startOffsetRatio.coerceIn(0f, 1f)
    val candidates = items.withIndex().filter { it.value.pageIndex == pageIdx }
    if (candidates.isEmpty()) return 0 to 0
    val target = if (candidates.size == 1) {
        candidates.first()
    } else {
        candidates.firstOrNull { (_, it) -> ratio < it.topFraction + it.heightFraction } ?: candidates.last()
    }
    val item = target.value
    val pageRatio = pageHeightRatio(pages[pageIdx])
    val itemHeightPx = screenWidthPx * pageRatio * item.heightFraction
    val within = if (item.tileCount <= 1) ratio else ((ratio - item.topFraction) / item.heightFraction).coerceIn(0f, 1f)
    val offset = (within * itemHeightPx).roundToInt().coerceAtLeast(0)
    return target.index to offset
}

/** 当前滚动位置 → （所在图片下标, 图内位置比例 0..1）。 */
fun readerProgressAt(
    items: List<ReaderItem>,
    pages: List<PageEntity>,
    firstVisibleItemIndex: Int,
    firstVisibleItemScrollOffset: Int,
    screenWidthPx: Int,
): Pair<Int, Float>? {
    if (items.isEmpty() || pages.isEmpty()) return null
    val item = items[firstVisibleItemIndex.coerceIn(0, items.lastIndex)]
    val page = pages.getOrNull(item.pageIndex) ?: return null
    val pageRatio = pageHeightRatio(page)
    val itemHeightPx = (screenWidthPx * pageRatio * item.heightFraction).coerceAtLeast(1f)
    val withinItem = (firstVisibleItemScrollOffset / itemHeightPx).coerceIn(0f, 1f)
    val ratio = (item.topFraction + withinItem * item.heightFraction).coerceIn(0f, 1f)
    return item.pageIndex to ratio
}

/**
 * 3.1 阅读进度（按显示高度统一计算，进度条与书架百分比共用同一规则）：
 *  - 话内所有图片与长图分区之间 0px 无缝，正文高度 = 各图片显示高度之和（显示高度 = 屏宽 × 图片高宽比），不含话末卡片；
 *  - 可滚动距离 = max(0, 正文高度 − 阅读视窗高度)；
 *  - 当前位置百分比 = 已滚动正文距离 / 可滚动距离，限制在 0%..100%；
 *  - 正文不足一屏（可滚动距离为 0）：内容成功显示后直接记为读完（由界面在布局完成后判定）。
 */
data class ReaderProgressPoint(
    val pageIndex: Int,
    /** 当前图片内部的阅读比例（0..1，按图片显示高度计），用于精确恢复 */
    val pageOffsetRatio: Float,
    /** 当前话的阅读百分比（0..1） */
    val percent: Float,
    /** 已滚动正文距离（像素） */
    val scrolledPx: Float,
    /** 可滚动距离（像素）；为 0 表示正文不足一屏 */
    val scrollablePx: Float,
)

/** 每张图片在屏宽 screenWidthPx 下的显示高度（像素）。 */
fun pageDisplayHeights(pages: List<PageEntity>, screenWidthPx: Int): FloatArray =
    FloatArray(pages.size) { i -> (screenWidthPx.coerceAtLeast(1) * pageHeightRatio(pages[i])).coerceAtLeast(1f) }

/** 正文总高度（像素，不含话末卡片；话内图片之间 0px 无缝）。 */
fun readerContentHeight(pages: List<PageEntity>, screenWidthPx: Int): Float {
    var total = 0f
    for (p in pages) total += (screenWidthPx.coerceAtLeast(1) * pageHeightRatio(p)).coerceAtLeast(1f)
    return total
}

/** 可滚动距离 = max(0, 正文总高度 − 视窗高度)。 */
fun readerScrollableDistance(totalContentPx: Float, viewportPx: Float): Float =
    (totalContentPx - viewportPx).coerceAtLeast(0f)

/**
 * 当前滚动位置 → 阅读进度点。
 * [firstVisibleItemIndex] / [firstVisibleItemScrollOffset] 取自 LazyListState。
 * 当首项已是话末卡片（下标 ≥ items.size）时，视为正文已全部滚过：百分比 100%，定位到最后一张图末尾。
 */
fun readerProgressPoint(
    items: List<ReaderItem>,
    pages: List<PageEntity>,
    firstVisibleItemIndex: Int,
    firstVisibleItemScrollOffset: Int,
    screenWidthPx: Int,
    viewportPx: Float,
): ReaderProgressPoint? {
    if (items.isEmpty() || pages.isEmpty()) return null
    val widths = screenWidthPx.coerceAtLeast(1)
    val heights = pageDisplayHeights(pages, widths)
    var total = 0f
    for (h in heights) total += h
    val scrollable = readerScrollableDistance(total, viewportPx)

    if (firstVisibleItemIndex >= items.size) {
        val last = pages.lastIndex
        return ReaderProgressPoint(
            pageIndex = last,
            pageOffsetRatio = 1f,
            percent = 1f,
            scrolledPx = total,
            scrollablePx = scrollable,
        )
    }
    val item = items[firstVisibleItemIndex.coerceAtLeast(0)]
    val pageIdx = item.pageIndex.coerceIn(0, pages.lastIndex)
    val pageH = heights[pageIdx]
    var pageTop = 0f
    for (i in 0 until pageIdx) pageTop += heights[i]
    val tileH = pageH * item.heightFraction
    // 3.1 起列表项内不再有页间缝隙，项内偏移直接按本块显示高度截断
    val withinTile = firstVisibleItemScrollOffset.coerceIn(0, tileH.toInt().coerceAtLeast(0)).toFloat()
    val withinPage = (item.topFraction * pageH + withinTile).coerceIn(0f, pageH)
    val scrolled = (pageTop + withinPage).coerceIn(0f, total)
    val percent = if (scrollable <= 0f) 1f else (scrolled / scrollable).coerceIn(0f, 1f)
    val ratio = if (pageH <= 0f) 0f else (withinPage / pageH).coerceIn(0f, 1f)
    return ReaderProgressPoint(pageIdx, ratio, percent, scrolled, scrollable)
}

/**
 * 拖动进度滑块后，按相同比例反算目标位置：返回 (LazyColumn 列表项下标, 项内像素偏移)，直接交给 scrollToItem。
 * [percent] 为 0..1；可滚动距离为 0 时回到顶部。
 */
fun readerTargetForPercent(
    items: List<ReaderItem>,
    pages: List<PageEntity>,
    percent: Float,
    screenWidthPx: Int,
    viewportPx: Float,
): Pair<Int, Int>? {
    if (items.isEmpty() || pages.isEmpty()) return null
    val widths = screenWidthPx.coerceAtLeast(1)
    val heights = pageDisplayHeights(pages, widths)
    var total = 0f
    for (h in heights) total += h
    val scrollable = readerScrollableDistance(total, viewportPx)
    if (scrollable <= 0f) return 0 to 0
    val target = (percent.coerceIn(0f, 1f) * scrollable).coerceIn(0f, total)
    var acc = 0f
    var pageIdx = pages.lastIndex
    for (i in pages.indices) {
        if (target < acc + heights[i] || i == pages.lastIndex) {
            pageIdx = i
            break
        }
        acc += heights[i]
    }
    val within = (target - acc).coerceIn(0f, heights[pageIdx])
    val ratio = if (heights[pageIdx] <= 0f) 0f else within / heights[pageIdx]
    return initialReaderPosition(items, pages, pageIdx, ratio, widths)
}

/**
 * 是否已经读到末尾（最后一张图的底边进入可读区域）：
 *  - 可滚动距离 > 0：已滚动正文距离不小于可滚动距离（容差 1px，避免浮点误差）；
 *  - 可滚动距离 = 0（正文不足一屏）：由界面在内容成功显示后直接判定为读完（本函数返回 false，调用方另行处理）。
 */
fun readerReachedContentEnd(point: ReaderProgressPoint): Boolean {
    if (point.scrollablePx <= 0f) return false
    return point.scrolledPx >= point.scrollablePx - 1f
}

/** 是否已经读到最后一页（用于标记「已读」）。
 *  - 第一可见项就在最后一页：普通页滚到最后一页顶部即算读到；
 *  - 或者已经滚到底（atEnd，不能再往下滚）且最后一个可见项在最后一页：
 *    前面是超长图、最后一页较短时，滚到底后第一可见项仍可能是上一张超长图的分区，
 *    此时最后一页其实已经完整显示在屏幕下方。
 * 可见项下标越界（例如末尾的「本话阅读结束」卡片，下标 = items.size）按最后一个分区处理。
 */
fun readerHasReachedLastPage(
    items: List<ReaderItem>,
    firstVisibleItemIndex: Int,
    lastVisibleItemIndex: Int,
    atEnd: Boolean,
    pageCount: Int,
): Boolean {
    if (items.isEmpty() || pageCount <= 0) return false
    val lastPage = pageCount - 1
    val first = items[firstVisibleItemIndex.coerceIn(0, items.lastIndex)]
    if (first.pageIndex >= lastPage) return true
    if (!atEnd) return false
    val last = items[lastVisibleItemIndex.coerceIn(0, items.lastIndex)]
    return last.pageIndex >= lastPage
}