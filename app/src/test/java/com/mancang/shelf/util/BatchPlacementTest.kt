package com.mancang.shelf.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BatchPlacementTest {
    private val style = ChapterNumbering.TextStyle(ChapterNumbering.NumberStyle.CHINESE, "话", 0)

    private fun existing(vararg titles: String) = titles.mapIndexed { i, t -> BatchPlacement.Existing(i + 1L, t) }

    @Test
    fun legacyIncomingWithoutTargetAppendsAtEndAndKeepsExisting() {
        val plan = BatchPlacement.plan(
            existing("第1话 起", "第2话 承"),
            listOf(BatchPlacement.Incoming(0, "第3话 转"), BatchPlacement.Incoming(1, "番外 日常")),
        )
        assertTrue(plan.errors.isEmpty())
        assertFalse(plan.hasTarget)
        assertEquals(listOf("第1话 起", "第2话 承", "第3话 转", "番外 日常"), plan.finalOrder.map { it.title })
        assertTrue(plan.existingRenumbers.isEmpty())
        assertEquals(listOf(2, 3), plan.newPlacements.map { it.finalIndex })
    }

    @Test
    fun insertIntoMiddleShiftsExistingNumberedChaptersOnly() {
        val plan = BatchPlacement.plan(
            existing("第1话 起", "第2话 承", "序章", "第3话 转", "第4话 合"),
            listOf(BatchPlacement.Incoming(7, "第3话 新章", 3L)),
        )
        assertTrue(plan.errors.toString(), plan.errors.isEmpty())
        assertTrue(plan.hasTarget)
        assertEquals(
            listOf("第1话 起", "第2话 承", "序章", "第3话 新章", "第4话 转", "第5话 合"),
            plan.finalOrder.map { it.title },
        )
        assertEquals(listOf(3L to 4L, 4L to 5L), plan.existingRenumbers.map { it.oldNumber to it.newNumber })
        assertEquals(3, plan.newPlacements.single { it.key == 7 }.finalIndex)
    }

    @Test
    fun multipleTargetsAreInsertedInAscendingTargetOrder() {
        val plan = BatchPlacement.plan(
            existing("第1话", "第2话", "第3话", "第4话", "第5话"),
            listOf(
                BatchPlacement.Incoming(0, "第5话 B", 5L),
                BatchPlacement.Incoming(1, "第3话 A", 3L),
            ),
        )
        assertTrue(plan.errors.toString(), plan.errors.isEmpty())
        assertEquals(
            listOf("第1话", "第2话", "第3话 A", "第4话", "第5话 B", "第6话", "第7话"),
            plan.finalOrder.map { it.title },
        )
        assertEquals(listOf(0 to 4, 1 to 2), plan.newPlacements.map { it.key to it.finalIndex })
        assertEquals(listOf("第3话" to "第4话", "第4话" to "第6话", "第5话" to "第7话"), plan.existingRenumbers.map { it.oldTitle to it.newTitle })
    }

    @Test
    fun targetBeyondMaxAppendsWithRequestedNumber() {
        val plan = BatchPlacement.plan(
            existing("第01话 起", "第02话 承"),
            listOf(BatchPlacement.Incoming(0, "第07话 远", 7L)),
        )
        assertTrue(plan.errors.toString(), plan.errors.isEmpty())
        assertEquals(listOf("第01话 起", "第02话 承", "第07话 远"), plan.finalOrder.map { it.title })
        assertTrue(plan.existingRenumbers.isEmpty())
    }

    @Test
    fun unnumberedBookUsesDirectorySlot() {
        val plan = BatchPlacement.plan(
            existing("A", "B", "C"),
            listOf(BatchPlacement.Incoming(0, "第2话 新", 2L)),
        )
        assertTrue(plan.errors.toString(), plan.errors.isEmpty())
        assertEquals(listOf("A", "第2话 新", "B", "C"), plan.finalOrder.map { it.title })
        assertTrue(plan.existingRenumbers.isEmpty())
    }

    @Test
    fun retitlePreservesExistingNumberFormatAndPrependsBookStyle() {
        val zh = ChapterNumbering.TextStyle(ChapterNumbering.NumberStyle.CHINESE, "话", 0)
        assertEquals("第05话 重逢", BatchPlacement.retitleForTarget("第03话 重逢", 5L, zh))
        assertEquals("第七话 番外篇", BatchPlacement.retitleForTarget("番外篇", 7L, zh))
        assertEquals("第七话", BatchPlacement.retitleForTarget("   ", 7L, zh))
        val padded = ChapterNumbering.TextStyle(ChapterNumbering.NumberStyle.ARABIC, "章", 2)
        assertEquals("第07章 新章", BatchPlacement.retitleForTarget("新章", 7L, padded))
        assertEquals("第01章 起", BatchPlacement.retitleForTarget("第01章 起", 1L, padded))
    }

    @Test
    fun duplicateTargetsAndMismatchedTitleAreRejected() {
        val plan = BatchPlacement.plan(
            existing("第1话"),
            listOf(
                BatchPlacement.Incoming(0, "第2话 A", 2L),
                BatchPlacement.Incoming(1, "第4话 B", 2L),
                BatchPlacement.Incoming(2, "第9话 C", 3L),
            ),
        )
        assertTrue(plan.errors.any { it.contains("都指定了第2话位置") })
        assertTrue(plan.errors.any { it.contains("话名编号与指定位置 第3话 不一致") })
    }

    @Test
    fun untargetedExplicitNumberRejectsCollisionWithShiftedExisting() {
        val plan = BatchPlacement.plan(
            existing("第1话", "第2话", "第3话"),
            listOf(
                BatchPlacement.Incoming(0, "第2话 新", 2L),
                BatchPlacement.Incoming(1, "第4话 末尾"),
            ),
        )
        assertTrue(plan.errors.any { it.contains("最终目录中第4话重复") })
    }

    @Test
    fun duplicateUnnumberedTitlesAreRejected() {
        val plan = BatchPlacement.plan(
            existing("序章"),
            listOf(BatchPlacement.Incoming(0, "序章")),
        )
        assertTrue(plan.errors.any { it.contains("同名未编号章节") })
    }

    @Test
    fun newChapterTitleIsNormalizedToParseableTargetNumber() {
        val arabic = ChapterNumbering.TextStyle(ChapterNumbering.NumberStyle.ARABIC, "话", 0)
        val retitled = BatchPlacement.retitleForTarget("zip_003", 3L, arabic)
        assertEquals("第3话 zip_003", retitled)
        val plan = BatchPlacement.plan(existing("第1话"), listOf(BatchPlacement.Incoming(0, retitled, 3L)))
        assertTrue(plan.errors.toString(), plan.errors.isEmpty())
        assertEquals(listOf("第1话", "第3话 zip_003"), plan.finalOrder.map { it.title })
    }

    @Test
    fun strictInsertionIntoVacantPositionNeverChangesExistingNumbers() {
        val plan = BatchPlacement.plan(
            existing("第1话 起", "第2话 承", "第10话 后"),
            listOf(BatchPlacement.Incoming(0, "第5话 空位", 5L)),
            strict = true,
        )
        assertTrue(plan.errors.toString(), plan.errors.isEmpty())
        assertEquals(listOf("第1话 起", "第2话 承", "第5话 空位", "第10话 后"), plan.finalOrder.map { it.title })
        assertTrue(plan.existingRenumbers.isEmpty())
        assertEquals(2, plan.newPlacements.single { it.key == 0 }.finalIndex)
    }

    @Test
    fun strictExistingTargetIsRejectedInsteadOfIncrementingLaterChapters() {
        val plan = BatchPlacement.plan(
            existing("第1话", "第5话 原有", "第10话 后"),
            listOf(BatchPlacement.Incoming(0, "第5话 新内容", 5L)),
            strict = true,
        )
        assertTrue(plan.errors.any { it.contains("第5话位置已存在") })
        assertEquals(listOf("第1话", "第5话 原有", "第10话 后"), plan.finalOrder.map { it.title })
        assertTrue(plan.existingRenumbers.isEmpty())
        assertEquals(-1, plan.newPlacements.single { it.key == 0 }.finalIndex)
    }

    @Test
    fun strictMultipleVacantTargetsInsertInAscendingOrderWithoutRenumbering() {
        val plan = BatchPlacement.plan(
            existing("第1话", "第2话", "第5话", "第10话"),
            listOf(
                BatchPlacement.Incoming(0, "第9话", 9L),
                BatchPlacement.Incoming(1, "第3话", 3L),
                BatchPlacement.Incoming(2, "第7话", 7L),
            ),
            strict = true,
        )
        assertTrue(plan.errors.toString(), plan.errors.isEmpty())
        assertEquals(
            listOf("第1话", "第2话", "第3话", "第5话", "第7话", "第9话", "第10话"),
            plan.finalOrder.map { it.title },
        )
        assertTrue(plan.existingRenumbers.isEmpty())
        assertEquals(listOf(2, 4, 5), plan.newPlacements.sortedBy { it.targetNumber }.map { it.finalIndex })
    }

    @Test
    fun strictDuplicateTargetsInBatchAreRejectedTogether() {
        val plan = BatchPlacement.plan(
            existing("第1话", "第2话"),
            listOf(
                BatchPlacement.Incoming(0, "第4话 A", 4L),
                BatchPlacement.Incoming(1, "第4话 B", 4L),
                BatchPlacement.Incoming(2, "第5话 正常", 5L),
            ),
            strict = true,
        )
        assertTrue(plan.errors.any { it.contains("多个新章节都指定了第4话位置") })
        assertTrue(plan.existingRenumbers.isEmpty())
        val inserted = plan.newPlacements.filter { it.finalIndex >= 0 }.map { it.key }
        assertEquals(listOf(2), inserted)
    }

    @Test
    fun strictWithoutNumberedExistingKeepsManualSlotBehaviorButNeverRenumbers() {
        val plan = BatchPlacement.plan(
            existing("A", "B", "C"),
            listOf(BatchPlacement.Incoming(0, "第2话 新", 2L)),
            strict = true,
        )
        assertTrue(plan.errors.toString(), plan.errors.isEmpty())
        assertEquals(listOf("A", "第2话 新", "B", "C"), plan.finalOrder.map { it.title })
        assertTrue(plan.existingRenumbers.isEmpty())
    }

    @Test
    fun strictUntargetedExplicitNumberIsRejectedInsteadOfRenumberingExisting() {
        val plan = BatchPlacement.plan(
            existing("第1话", "第2话", "第3话"),
            listOf(
                BatchPlacement.Incoming(0, "第2话 空位", 2L),
                BatchPlacement.Incoming(1, "第4话 末尾"),
            ),
            strict = true,
        )
        assertTrue(plan.errors.any { it.contains("第2话位置已存在") || it.contains("第2话重复") })
        assertTrue(plan.existingRenumbers.isEmpty())
        assertEquals(listOf("第1话", "第2话", "第3话", "第4话 末尾"), plan.finalOrder.map { it.title })
    }
}
