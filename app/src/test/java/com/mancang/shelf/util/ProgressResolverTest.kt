package com.mancang.shelf.util

import org.junit.Assert.assertEquals
import org.junit.Test

class ProgressResolverTest {

    private val pages = listOf(
        PageRef(id = 101, sortOrder = 0),
        PageRef(id = 102, sortOrder = 1),
        PageRef(id = 103, sortOrder = 2),
    )

    @Test
    fun returnsIndexByIdWhenPageStillExists() {
        assertEquals(1, ProgressResolver.resolveIndex(pages, pageId = 102, indexHint = 0))
    }

    @Test
    fun insertedPagesBeforeTheRecordedOneDoNotShiftThePosition() {
        // 读者读到 102（index 1）后，在前面插入了 3 张新图：仍然定位到 102 本身（index 4）
        val afterInsert = listOf(
            PageRef(201, 0), PageRef(202, 1), PageRef(203, 2),
            PageRef(101, 3), PageRef(102, 4), PageRef(103, 5),
        )
        assertEquals(4, ProgressResolver.resolveIndex(afterInsert, pageId = 102, indexHint = 1))
    }

    @Test
    fun fallsBackToIndexHintWhenRecordedPageWasDeleted() {
        // 102 被删除：用记录时的位置提示（1）落到相邻图片 103 上（现在 index 1）
        val afterDelete = listOf(PageRef(101, 0), PageRef(103, 1))
        assertEquals(1, ProgressResolver.resolveIndex(afterDelete, pageId = 102, indexHint = 1))
    }

    @Test
    fun hintIsClampedToAvailableRange() {
        val two = listOf(PageRef(101, 0), PageRef(103, 1))
        assertEquals(1, ProgressResolver.resolveIndex(two, pageId = 999, indexHint = 5))
        assertEquals(0, ProgressResolver.resolveIndex(two, pageId = 999, indexHint = -3))
    }

    @Test
    fun nullProgressStartsFromFirstPage() {
        assertEquals(0, ProgressResolver.resolveIndex(pages, pageId = null, indexHint = null))
        assertEquals(0, ProgressResolver.resolveIndex(emptyList(), pageId = 101, indexHint = 2))
    }

    @Test
    fun percentCalculation() {
        assertEquals(0, ProgressResolver.percent(0, 10))
        assertEquals(50, ProgressResolver.percent(5, 10))
        assertEquals(100, ProgressResolver.percent(10, 10))
        assertEquals(0, ProgressResolver.percent(3, 0))
        assertEquals(33, ProgressResolver.percent(1, 3))
        // 越界输入被收敛
        assertEquals(100, ProgressResolver.percent(99, 10))
        assertEquals(0, ProgressResolver.percent(-5, 10))
    }
}