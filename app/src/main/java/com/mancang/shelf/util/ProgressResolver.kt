package com.mancang.shelf.util

import kotlin.math.roundToInt

/** 阅读定位用的最小页面信息。 */
data class PageRef(val id: Long, val sortOrder: Int)

/**
 * 阅读进度定位规则（纯逻辑，便于单元测试）：
 *  - 记录的目标图片仍存在：直接定位到它（前面插入图片也不会读偏）；
 *  - 目标图片已被删除：用记录时的位置提示定位到相邻的可用图片；
 *  - 没有记录：回到第一张。
 */
object ProgressResolver {
    fun resolveIndex(pages: List<PageRef>, pageId: Long?, indexHint: Int?): Int {
        if (pages.isEmpty()) return 0
        if (pageId != null) {
            val idx = pages.indexOfFirst { it.id == pageId }
            if (idx >= 0) return idx
        }
        val hint = indexHint ?: 0
        return hint.coerceIn(0, pages.lastIndex)
    }

    /** 阅读进度百分比：当前是第 index 张（从 0 开始），共 total 张。 */
    fun percent(index: Int, total: Int): Int {
        if (total <= 0) return 0
        return ((index.coerceIn(0, total) * 100f) / total).roundToInt().coerceIn(0, 100)
    }
}