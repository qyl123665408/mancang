package com.mancang.shelf

import com.mancang.shelf.util.VacantChapterPlacement
import com.mancang.shelf.util.VacantChapterPlacement.ConflictReason
import com.mancang.shelf.util.VacantChapterPlacement.Existing
import com.mancang.shelf.util.VacantChapterPlacement.Incoming
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VacantChapterPlacementTest {
    private fun existing(vararg t: Pair<Long, String>) = t.map { Existing(it.first, it.second) }
    private fun titles(p: VacantChapterPlacement.Plan) = p.finalOrder.map { it.title }
    private fun newTitles(p: VacantChapterPlacement.Plan) = p.placements.map { it.title }

    @Test fun vacantPositionInsertsBeforeFirstGreaterWithoutRenumberOrShift() {
        val ex = existing(1L to "第1话 开场", 2L to "第5话 重逢", 3L to "第8话 终章")
        val p = VacantChapterPlacement.plan(ex, listOf(Incoming(0, 3L, "第3话 初雪")))
        assertEquals(listOf("第1话 开场", "第3话 初雪", "第5话 重逢", "第8话 终章"), titles(p))
        assertEquals(mapOf(1L to 0, 2L to 2, 3L to 3), p.existingSortOrders)
        assertEquals(1, p.placements.single().finalIndex)
        assertFalse(p.hasConflicts)
    }

    @Test fun insertsAfterAllActiveWhenNoGreaterNumber() {
        val ex = existing(1L to "第1话", 2L to "第3话", 3L to "番外 日常")
        val p = VacantChapterPlacement.plan(ex, listOf(Incoming(0, 5L, "第5话")))
        // 无序号的已有章节保持原位；新话排在所有有效章节之后
        assertEquals(listOf("第1话", "第3话", "番外 日常", "第5话"), titles(p))
        assertEquals(3, p.placements.single().finalIndex)
    }

    @Test fun occupiedPositionIsConflictAndNeverTouchesExisting() {
        val ex = existing(1L to "第1话", 2L to "第5话 旧标题")
        val p = VacantChapterPlacement.plan(ex, listOf(Incoming(0, 5L, "第5话 新内容"), Incoming(1, 6L, "第6话")))
        assertTrue(p.hasConflicts)
        val c = p.conflicts.single()
        assertEquals(0, c.key)
        assertEquals(ConflictReason.POSITION_EXISTS, c.reason)
        assertEquals("第5话 旧标题", c.existingTitle)
        // 冲突包不进入写入集合；已有章节题名/位置不变
        assertEquals(listOf("第1话", "第5话 旧标题", "第6话"), titles(p))
        assertEquals(listOf("第6话"), newTitles(p))
        assertEquals(mapOf(1L to 0, 2L to 1), p.existingSortOrders)
    }

    @Test fun sameNumberInBatchBothConflictNotMerged() {
        val ex = existing(1L to "第1话", 2L to "第3话")
        val p = VacantChapterPlacement.plan(ex, listOf(Incoming(0, 2L, "第2话 上"), Incoming(1, 2L, "第2话 下"), Incoming(2, 4L, "第4话")))
        assertEquals(setOf(0, 1), p.conflicts.map { it.key }.toSet())
        assertTrue(p.conflicts.all { it.reason == ConflictReason.DUPLICATE_IN_BATCH })
        assertEquals(listOf("第1话", "第3话", "第4话"), titles(p))
        assertEquals(listOf("第4话"), newTitles(p))
    }

    @Test fun removeOneDuplicateMakesRemainingWritable() {
        val ex = existing(2L to "第5话")
        // 移除冲突项 0 后重新规划：只剩 1（第4话）和 2（第6话）可写
        val p = VacantChapterPlacement.plan(
            ex,
            listOf(Incoming(1, 4L, "第4话"), Incoming(2, 6L, "第6话")),
        )
        assertFalse(p.hasConflicts)
        assertEquals(listOf("第4话", "第5话", "第6话"), titles(p))
    }

    @Test fun multipleVacantBatchPlannedTogetherAscending() {
        val ex = existing(1L to "第1话", 2L to "第10话")
        val p = VacantChapterPlacement.plan(
            ex,
            listOf(Incoming(0, 8L, "第8话"), Incoming(1, 3L, "第3话"), Incoming(2, 5L, "第5话")),
        )
        assertEquals(listOf("第1话", "第3话", "第5话", "第8话", "第10话"), titles(p))
        assertEquals(listOf(1, 2, 3), p.placements.map { it.finalIndex })
        assertEquals(mapOf(1L to 0, 2L to 4), p.existingSortOrders)
    }

    @Test fun unlocatedAppendsAtEndInInputOrderKeepingName() {
        val ex = existing(1L to "第1话", 2L to "第2话")
        val p = VacantChapterPlacement.plan(
            ex,
            listOf(Incoming(0, null, "番外 一"), Incoming(1, 5L, "第5话"), Incoming(2, null, "后记"), Incoming(3, 3L, "第3话")),
        )
        assertEquals(listOf("第1话", "第2话", "第3话", "第5话", "番外 一", "后记"), titles(p))
        assertEquals(setOf(0, 2), p.unlocatedKeys.toSet())
        assertEquals(listOf(2, 3, 4, 5), p.placements.map { it.finalIndex })
    }

    @Test fun targetWithoutAnyNumberedChapterDoesNotGuessByIndex() {
        val ex = existing(10L to "序章", 11L to "日常篇", 12L to "终幕")
        val p = VacantChapterPlacement.plan(ex, listOf(Incoming(0, 3L, "第3话 初雪"), Incoming(1, 4L, "第4话")))
        assertTrue(p.targetHasNoNumberedChapter)
        assertTrue(p.notices.isNotEmpty())
        assertTrue(p.conflicts.isEmpty())
        // 全部按未定位追加末尾，不改已有标题与顺序
        assertEquals(listOf("序章", "日常篇", "终幕", "第3话 初雪", "第4话"), titles(p))
        assertEquals(listOf(0, 1), p.unlocatedKeys.sorted())
        assertEquals(mapOf(10L to 0, 11L to 1, 12L to 2), p.existingSortOrders)
    }

    @Test fun trashChaptersNotIncludedSoPositionIsVacant() {
        // 调用方只传入有效章节：回收站里的「第3话」不占用位置
        val ex = existing(1L to "第1话", 2L to "第5话")
        val p = VacantChapterPlacement.plan(ex, listOf(Incoming(0, 3L, "第3话 归来")))
        assertFalse(p.hasConflicts)
        assertEquals(listOf("第1话", "第3话 归来", "第5话"), titles(p))
    }

    @Test fun unnumberedExistingKeepsRelativePositionWhenInserting() {
        val ex = existing(1L to "第1话", 2L to "番外 一", 3L to "第5话")
        val p = VacantChapterPlacement.plan(ex, listOf(Incoming(0, 3L, "第3话"), Incoming(1, 6L, "第6话")))
        // 插到第一个编号 >3 的已有章节（第5话）之前，无序号的「番外 一」保持原位
        assertEquals(listOf("第1话", "番外 一", "第3话", "第5话", "第6话"), titles(p))
    }
}