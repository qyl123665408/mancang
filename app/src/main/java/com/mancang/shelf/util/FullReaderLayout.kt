package com.mancang.shelf.util

import com.mancang.shelf.data.PageEntity

/**
 * 3.4 全集连续阅读排版（纯 JVM，可单测）：
 *  - 按 sortOrder（相同再 id）取全部有效章节，过滤空章节（0 张有效图）；
 *  - 每章内延用单话排版（普通页 1 项、超长图分区）；
 *  - 章节之间与页之间都直接首尾相接：不插入话末卡片、下一章按钮、分隔线或额外空白（0px）；
 *  - 提供当前滚动位置 → 所属章节 + 单话进度点（写回原 progress / chapter_read_state 用）。
 */
data class FullChapter(
    val chapterId: Long,
    val title: String,
    val pages: List<PageEntity>,
)

data class FullReaderItem(
    val chapterIndex: Int,
    val chapterId: Long,
    val chapterTitle: String,
    /** 在所属章节内的页下标 */
    val pageIndex: Int,
    val item: ReaderItem,
    /** 全集的第几张（0 起，跨章节累计） */
    val globalPageIndex: Int,
    /** 是否是所属章节最后一页的最后一个分区（用于判断该章已读） */
    val isLastPageOfChapter: Boolean,
    val key: String,
)

data class FullReaderPoint(
    val chapterIndex: Int,
    val chapterId: Long,
    val chapterTitle: String,
    /** 当前全局第几张（1 起） */
    val globalPageOneBased: Int,
    val totalPages: Int,
    /** 当前章内部的进度点（pageIndex 为章内下标） */
    val local: ReaderProgressPoint,
)

data class FullReaderLayout(
    val chapters: List<FullChapter>,
    val chapterItems: List<List<ReaderItem>>,
    /** 每章第一项在全集列表中的下标 */
    val chapterItemStart: List<Int>,
    /** 每章第一张在全集图片序号中的累计（0 起） */
    val chapterPageStart: List<Int>,
    val items: List<FullReaderItem>,
    val totalPages: Int,
) {
    val isEmpty: Boolean get() = items.isEmpty()
}

fun buildFullReaderLayout(allChapters: List<FullChapter>): FullReaderLayout {
    val chapters = allChapters.filter { it.pages.isNotEmpty() }
    val chapterItems = ArrayList<List<ReaderItem>>(chapters.size)
    val starts = ArrayList<Int>(chapters.size)
    val pageStarts = ArrayList<Int>(chapters.size)
    val items = ArrayList<FullReaderItem>()
    var pageAcc = 0
    chapters.forEachIndexed { ci, ch ->
        val its = buildReaderItems(ch.pages)
        chapterItems.add(its)
        starts.add(items.size)
        pageStarts.add(pageAcc)
        its.forEachIndexed { localIdx, item ->
            val isLast = item.pageIndex == ch.pages.lastIndex && item.tileIndex == item.tileCount - 1
            val page = ch.pages[item.pageIndex]
            items.add(
                FullReaderItem(
                    chapterIndex = ci,
                    chapterId = ch.chapterId,
                    chapterTitle = ch.title,
                    pageIndex = item.pageIndex,
                    item = item,
                    globalPageIndex = pageAcc + item.pageIndex,
                    isLastPageOfChapter = isLast,
                    key = "full-$ci-${page.id}-${item.pageIndex}-${item.tileIndex}",
                )
            )
        }
        pageAcc += ch.pages.size
    }
    return FullReaderLayout(chapters, chapterItems, starts, pageStarts, items, pageAcc)
}

/** 当前滚动位置 → 所属章节与单话进度点（与单话阅读共用 readerProgressPoint）。 */
fun fullReaderPoint(
    layout: FullReaderLayout,
    firstVisibleItemIndex: Int,
    firstVisibleItemScrollOffset: Int,
    screenWidthPx: Int,
    viewportPx: Float,
): FullReaderPoint? {
    if (layout.isEmpty || viewportPx <= 0f) return null
    val idx = firstVisibleItemIndex.coerceIn(0, layout.items.lastIndex)
    val fi = layout.items[idx]
    val ci = fi.chapterIndex
    val ch = layout.chapters[ci]
    val items = layout.chapterItems[ci]
    val localIdx = (idx - layout.chapterItemStart[ci]).coerceIn(0, items.lastIndex)
    val local = readerProgressPoint(items, ch.pages, localIdx, firstVisibleItemScrollOffset, screenWidthPx, viewportPx) ?: return null
    return FullReaderPoint(
        chapterIndex = ci,
        chapterId = ch.chapterId,
        chapterTitle = ch.title,
        globalPageOneBased = (layout.chapterPageStart[ci] + local.pageIndex + 1).coerceIn(1, layout.totalPages.coerceAtLeast(1)),
        totalPages = layout.totalPages,
        local = local,
    )
}

/** 「继续上次」：把某章的单话位置换算成全集列表的（全局列表项下标, 项内像素偏移）。 */
fun fullReaderTargetForChapter(
    layout: FullReaderLayout,
    chapterId: Long,
    pageIndex: Int,
    pageOffsetRatio: Float,
    screenWidthPx: Int,
): Pair<Int, Int>? {
    val ci = layout.chapters.indexOfFirst { it.chapterId == chapterId }
    if (ci < 0) return null
    val (localIdx, offset) = initialReaderPosition(
        layout.chapterItems[ci], layout.chapters[ci].pages, pageIndex, pageOffsetRatio, screenWidthPx,
    )
    return (layout.chapterItemStart[ci] + localIdx) to offset
}

/** 某章是否已在该章内读到话末（末页底边进入可读区，或该章不足一屏且已成功显示）。 */
fun fullChapterReachedEnd(point: FullReaderPoint, chapterLaidOut: Boolean): Boolean {
    val local = point.local
    if (local.scrollablePx <= 0f) return chapterLaidOut
    return readerReachedContentEnd(local)
}