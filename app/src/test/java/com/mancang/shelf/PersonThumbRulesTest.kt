package com.mancang.shelf

import com.mancang.shelf.util.PersonBox
import com.mancang.shelf.util.PersonThumbRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PersonThumbRulesTest {
    @Test fun filtersLowConfidenceSmallAndInvalidBoxes() {
        val good = PersonBox(0.2f, 0.1f, 0.8f, 0.9f, 0.9f)
        val lowScore = PersonBox(0.2f, 0.1f, 0.8f, 0.9f, 0.1f)
        val tiny = PersonBox(0.4f, 0.4f, 0.45f, 0.45f, 0.9f)
        val inverted = PersonBox(0.8f, 0.1f, 0.2f, 0.9f, 0.9f)
        val usable = PersonThumbRules.usableBoxes(listOf(good, lowScore, tiny, inverted))
        assertEquals(listOf(good), usable)
    }

    @Test fun mergesAdjacentButKeepsSeparatePeople() {
        val a = PersonBox(0.1f, 0.2f, 0.4f, 0.8f, 0.8f)
        val b = PersonBox(0.12f, 0.22f, 0.42f, 0.78f, 0.9f) // 高度重叠同一人
        val c = PersonBox(0.7f, 0.3f, 0.9f, 0.9f, 0.7f) // 远处另一个人
        val merged = PersonThumbRules.mergeAdjacent(PersonThumbRules.usableBoxes(listOf(a, b, c)))
        assertEquals(2, merged.size)
        val group = merged.first { it.left < 0.5f }
        assertEquals(0.1f, group.left, 0.001f)
        assertEquals(0.42f, group.right, 0.001f)
        assertEquals(0.9f, group.confidence, 0.001f)
    }

    @Test fun primaryPrefersHigherConfidenceLargerAndCentered() {
        val bigOffCenter = PersonBox(0.02f, 0.05f, 0.28f, 0.75f, 0.8f)
        val centeredMedium = PersonBox(0.3f, 0.2f, 0.7f, 0.85f, 0.85f)
        val primary = PersonThumbRules.selectPrimary(listOf(bigOffCenter, centeredMedium))
        assertEquals(centeredMedium, primary)
        // 同一位置同大小时置信度高者胜
        val low = PersonBox(0.3f, 0.2f, 0.7f, 0.85f, 0.4f)
        assertEquals(centeredMedium, PersonThumbRules.selectPrimary(listOf(low, centeredMedium)))
    }

    @Test fun cropRectIs3by4CoversFullBoxAndClampsInsideImage() {
        val box = PersonBox(0.35f, 0.30f, 0.65f, 0.75f, 0.9f) // 竖长人物
        val crop = PersonThumbRules.cropRect(box, 1000, 1500)
        assertNotNull(crop)
        val c = crop!!
        assertTrue(c.left >= 0 && c.top >= 0)
        assertTrue(c.left + c.width <= 1000)
        assertTrue(c.top + c.height <= 1500)
        val ratio = c.width.toFloat() / c.height.toFloat()
        assertEquals(0.75f, ratio, 0.02f)
        // 至少覆盖人物全框
        assertTrue(c.left <= box.left * 1000 + 1)
        assertTrue(c.top <= box.top * 1500 + 1)
        assertTrue(c.left + c.width >= box.right * 1000 - 1)
        assertTrue(c.top + c.height >= box.bottom * 1500 - 1)
        // 竖长人物向上偏：框上留白大于框下留白
        val topMargin = box.top * 1500 - c.top
        val bottomMargin = (c.top + c.height) - box.bottom * 1500
        assertTrue(topMargin > bottomMargin)
    }

    @Test fun cropRectClampsToImageEdgesWithoutStretch() {
        val nearCorner = PersonBox(0.02f, 0.02f, 0.25f, 0.30f, 0.9f)
        val c = PersonThumbRules.cropRect(nearCorner, 800, 1200)!!
        assertEquals(0, c.left)
        assertEquals(0, c.top)
        assertTrue(c.left + c.width <= 800)
        assertTrue(c.top + c.height <= 1200)
        assertTrue(c.width <= 800 && c.height <= 1200)
        assertEquals(0.75f, c.width.toFloat() / c.height.toFloat(), 0.02f)
    }

    @Test fun candidateIndicesSkipsLastPageAndStartsFromSecondLast() {
        assertEquals(listOf(3, 2, 1, 0), PersonThumbRules.candidateIndices(5))
        assertEquals(listOf(0), PersonThumbRules.candidateIndices(2))
        assertEquals(listOf(0), PersonThumbRules.candidateIndices(1))
        assertTrue(PersonThumbRules.candidateIndices(0).isEmpty())
        // 最后一张（下标 4）永远不在候选中
        assertFalse(4 in PersonThumbRules.candidateIndices(5))
    }

    @Test fun cacheSignatureChangesWithPagesOrOrderAndCleanupOnlyRemovesStale() {
        val s1 = PersonThumbRules.contentSignature(listOf("a.jpg", "b.jpg", "c.jpg"))
        val s2 = PersonThumbRules.contentSignature(listOf("a.jpg", "b.jpg", "d.jpg"))
        val s3 = PersonThumbRules.contentSignature(listOf("b.jpg", "a.jpg", "c.jpg"))
        assertTrue(s1 != s2)
        assertTrue(s1 != s3)
        val base = PersonThumbRules.cacheBase(12L, listOf("a.jpg", "b.jpg"))
        assertTrue(base.startsWith("ch12_"))
        assertTrue(base.contains(PersonThumbRules.ALGO_VERSION))

        val dir = File(System.getProperty("java.io.tmpdir"), "mancang_thumb_test_${System.nanoTime()}").apply { mkdirs() }
        try {
            File(dir, "$base.jpg").writeText("x")
            File(dir, "$base.none").writeText("none")
            File(dir, "ch12_stale_${PersonThumbRules.ALGO_VERSION}.jpg").writeText("old")
            File(dir, "orphan.jpg").writeText("old")
            val (count, freed) = PersonThumbRules.cleanupCache(dir, setOf(base))
            assertEquals(2, count)
            assertTrue(freed > 0)
            assertTrue(File(dir, "$base.jpg").exists())
            assertTrue(File(dir, "$base.none").exists())
            assertFalse(File(dir, "ch12_stale_${PersonThumbRules.ALGO_VERSION}.jpg").exists())
            assertFalse(File(dir, "orphan.jpg").exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun normalizeBoxConvertsDetectorPixelBoxIntoUsableNormalizedBox() {
        // 真机回归：MediaPipe 返回 400×600 位图上的像素框，必须归一化后才能通过 usableBoxes
        val b = PersonThumbRules.normalizeBox(138f, 54f, 262f, 543f, 0.89f, 400, 600)
        assertNotNull(b)
        assertEquals(0.345f, b!!.left, 0.001f)
        assertEquals(0.09f, b.top, 0.001f)
        assertEquals(0.655f, b.right, 0.001f)
        assertEquals(0.905f, b.bottom, 0.001f)
        assertEquals(listOf(b), PersonThumbRules.usableBoxes(listOf(b)))
        assertNull(PersonThumbRules.normalizeBox(1f, 1f, 2f, 2f, 0.9f, 0, 600))
    }

    @Test fun cropRectRejectsInvalidDimensions() {
        val b = PersonBox(0.1f, 0.1f, 0.2f, 0.2f, 1f)
        assertNull(PersonThumbRules.cropRect(b, 0, 100))
        assertNull(PersonThumbRules.cropRect(b, 100, -1))
    }
}