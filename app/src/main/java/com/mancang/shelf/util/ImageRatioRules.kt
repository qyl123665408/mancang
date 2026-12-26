package com.mancang.shelf.util

import kotlin.math.roundToInt

/**
 * v3.54 原图比例规则：
 *  - 不超过上限时保持原始像素尺寸，绝不放大；
 *  - 超过上限时按最长边等比缩小到上限，不裁剪、不拉伸；
 *  - 圆整后至少为 1px，避免极端细长图出现 0 尺寸。
 */
object OriginalImageSizing {
    fun fitWithin(width: Int, height: Int, maxSide: Int): Pair<Int, Int> {
        if (width <= 0 || height <= 0) return 0 to 0
        val limit = maxSide.coerceAtLeast(1)
        val longest = maxOf(width, height)
        if (longest <= limit) return width to height
        val scale = limit.toDouble() / longest.toDouble()
        val w = (width * scale).roundToInt().coerceIn(1, limit)
        val h = (height * scale).roundToInt().coerceIn(1, limit)
        return w to h
    }
}

/**
 * 3:4 居中裁剪（COVER）几何规则（纯函数，可 JVM 单测）：
 * 先按 max(outW/srcW, outH/srcH) 铺满输出画布，再乘 zoom（限制 1..5），
 * 最后把原图中心映射到输出中心 + (panX*outW, panY*outH)。返回 x' = scale*x + translateX 形式。
 */
object CropGeometry {
    data class Transform(val scale: Float, val translateX: Float, val translateY: Float)

    fun centerCropTransform(
        srcWidth: Int,
        srcHeight: Int,
        outWidth: Int,
        outHeight: Int,
        zoom: Float = 1f,
        panX: Float = 0f,
        panY: Float = 0f,
    ): Transform {
        val w = srcWidth.coerceAtLeast(1)
        val h = srcHeight.coerceAtLeast(1)
        val ow = outWidth.coerceAtLeast(1)
        val oh = outHeight.coerceAtLeast(1)
        val z = zoom.coerceIn(1f, 5f)
        val base = maxOf(ow.toFloat() / w, oh.toFloat() / h)
        val scale = base * z
        val centerX = ow / 2f + panX * ow
        val centerY = oh / 2f + panY * oh
        return Transform(
            scale = scale,
            translateX = centerX - scale * w / 2f,
            translateY = centerY - scale * h / 2f,
        )
    }
}

/**
 * 3.54 章节列表缩略图尺寸（纯函数，便于单测）：
 *  - 固定行高（默认 48dp），宽度由原图宽高比自适应；
 *  - 竖图更窄、横图/跨页更宽，极端比例限制在 [MIN_WIDTH_DP, MAX_WIDTH_DP]，配合 ContentScale.Fit 完整显示不裁切；
 *  - 宽高未知时回退旧 3:4 竖图宽度。
 */
object ChapterThumbLayout {
    const val ROW_HEIGHT_DP = 48f
    const val MIN_WIDTH_DP = 24f
    const val MAX_WIDTH_DP = 140f
    const val FALLBACK_ASPECT = 0.75f

    fun widthDpFor(
        width: Int,
        height: Int,
        rowHeightDp: Float = ROW_HEIGHT_DP,
        minWidthDp: Float = MIN_WIDTH_DP,
        maxWidthDp: Float = MAX_WIDTH_DP,
    ): Float {
        val aspect = if (width > 0 && height > 0) width.toFloat() / height.toFloat() else FALLBACK_ASPECT
        val minW = minWidthDp.coerceAtLeast(1f)
        val maxW = maxWidthDp.coerceAtLeast(minW)
        return (rowHeightDp.coerceAtLeast(1f) * aspect).coerceIn(minW, maxW)
    }
}