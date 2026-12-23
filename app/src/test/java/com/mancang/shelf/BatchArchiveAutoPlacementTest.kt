package com.mancang.shelf

import com.mancang.shelf.util.BatchArchiveAutoPlacement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BatchArchiveAutoPlacementTest {
    @Test fun singleChapterArchivesUseTheirDisplayNames() {
        val targets = BatchArchiveAutoPlacement.detect(
            archiveDisplayNames = listOf("第02话 新章.zip", "003.cbz", "番外.zip", "第3卷.zip"),
            chapterArchiveIndices = listOf(0, 1, 2, 3),
            targetHasNumberedChapter = true,
        )
        assertEquals(setOf(0, 1), targets.keys)
        assertEquals(2L, targets.getValue(0).number)
        assertEquals(3L, targets.getValue(1).number)
    }

    @Test fun multiChapterArchiveIsNotGuessedFromOneFileName() {
        val targets = BatchArchiveAutoPlacement.detect(
            archiveDisplayNames = listOf("第05话.zip", "第06话.zip"),
            // 第 0 个包拆出两话；第 1 个包只解析出一话
            chapterArchiveIndices = listOf(0, 0, 1),
            targetHasNumberedChapter = true,
        )
        assertEquals(setOf(2), targets.keys)
        assertEquals(6L, targets.getValue(2).number)
    }

    @Test fun unnumberedTargetBookDoesNotGuessPositions() {
        val targets = BatchArchiveAutoPlacement.detect(
            archiveDisplayNames = listOf("第05话.zip"),
            chapterArchiveIndices = listOf(0),
            targetHasNumberedChapter = false,
        )
        assertTrue(targets.isEmpty())
    }

    @Test fun ambiguousRangeAndVolumeNamesAreNotTargets() {
        val targets = BatchArchiveAutoPlacement.detect(
            archiveDisplayNames = listOf("第5-6话.zip", "3.5话.zip", "第5卷.zip", "第3话 第4话.zip"),
            chapterArchiveIndices = listOf(0, 1, 2, 3),
            targetHasNumberedChapter = true,
        )
        assertTrue(targets.isEmpty())
    }
}
