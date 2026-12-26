package com.mancang.shelf

import com.mancang.shelf.data.ImageStore
import com.mancang.shelf.util.ChapterThumbLayout
import com.mancang.shelf.util.CropGeometry
import com.mancang.shelf.util.OriginalImageSizing
import org.junit.Assert.assertEquals
import org.junit.Test

class OriginalRatioRulesTest {
    @Test
    fun cropSpecDefaultsToOriginalMode() {
        val spec = ImageStore.CropSpec()
        assertEquals(ImageStore.CropMode.ORIGINAL, spec.mode)
        assertEquals(1f, spec.zoom)
        assertEquals(0f, spec.panX)
        assertEquals(0f, spec.panY)

        val cover = ImageStore.CropSpec(zoom = 2f, panX = 0.1f, panY = -0.2f, mode = ImageStore.CropMode.COVER)
        assertEquals(ImageStore.CropMode.COVER, cover.mode)
    }

    @Test
    fun originalSizingKeepsSmallImagesAndShrinksOnlyOversized() {
        assertEquals(535 to 360, OriginalImageSizing.fitWithin(535, 360, 1600))
        assertEquals(260 to 360, OriginalImageSizing.fitWithin(260, 360, 1600))
        assertEquals(520 to 180, OriginalImageSizing.fitWithin(520, 180, 1600))
        assertEquals(1200 to 900, OriginalImageSizing.fitWithin(1200, 900, 1600))
        assertEquals(1600 to 1200, OriginalImageSizing.fitWithin(4000, 3000, 1600))
        assertEquals(1600 to 800, OriginalImageSizing.fitWithin(2000, 1000, 1600))
        assertEquals(533 to 1600, OriginalImageSizing.fitWithin(1000, 3000, 1600))
        assertEquals(0 to 0, OriginalImageSizing.fitWithin(0, 100, 1600))
    }

    @Test
    fun chapterThumbnailWidthFollowsOriginalAspectWithinBounds() {
        // 高 48dp：竖图 260×360 ≈ 34.7dp；横图 535×360 ≈ 71.3dp；扁条 520×180 ≈ 138.7dp（不超过 140dp 上限）
        assertEquals(34.67f, ChapterThumbLayout.widthDpFor(260, 360), 0.02f)
        assertEquals(71.33f, ChapterThumbLayout.widthDpFor(535, 360), 0.02f)
        assertEquals(138.67f, ChapterThumbLayout.widthDpFor(520, 180), 0.02f)
        // 极端比例限制在上下限内；未知尺寸回退旧 3:4 宽度（48 × 0.75 = 36dp）
        assertEquals(140f, ChapterThumbLayout.widthDpFor(2000, 100, 48f), 0.001f)
        assertEquals(24f, ChapterThumbLayout.widthDpFor(100, 2000, 48f), 0.001f)
        assertEquals(36f, ChapterThumbLayout.widthDpFor(0, 0, 48f), 0.001f)
    }

    @Test
    fun coverCropCentersSourceAndAppliesZoomPan() {
        // 2000×1000 横图铺满 480×640：缩放 0.64，原图中心 (1000,500) 必须落在输出中心 (240,320)。
        val base = CropGeometry.centerCropTransform(2000, 1000, 480, 640)
        assertEquals(0.64f, base.scale, 0.0001f)
        assertEquals(-400f, base.translateX, 0.0001f)
        assertEquals(0f, base.translateY, 0.0001f)
        assertEquals(240f, base.scale * 1000f + base.translateX, 0.01f)
        assertEquals(320f, base.scale * 500f + base.translateY, 0.01f)

        // zoom=2 居中放大；pan 以输出宽高为比例平移中心点。
        val zoomed = CropGeometry.centerCropTransform(2000, 1000, 480, 640, zoom = 2f, panX = 0.1f, panY = -0.2f)
        assertEquals(1.28f, zoomed.scale, 0.0001f)
        assertEquals(288f, zoomed.scale * 1000f + zoomed.translateX, 0.01f)
        assertEquals(192f, zoomed.scale * 500f + zoomed.translateY, 0.01f)

        // 竖图 260×360 铺满 480×640 同样以中心对齐；zoom 被限制在 1..5。
        val portrait = CropGeometry.centerCropTransform(260, 360, 480, 640, zoom = 9f)
        assertEquals(maxOf(480f / 260f, 640f / 360f) * 5f, portrait.scale, 0.001f)
        assertEquals(240f, portrait.scale * 130f + portrait.translateX, 0.01f)
        assertEquals(320f, portrait.scale * 180f + portrait.translateY, 0.01f)
    }
}