package com.mancang.shelf.util

import java.security.MessageDigest
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * 3.4 人物章节缩略图纯规则（可 JVM 单测）：
 *  - 过滤低置信 / 小框 / 非法框；
 *  - 紧邻或高度重叠的框合并；
 *  - 主人物 = 置信度 + 框面积 + 靠中心 加权（多人物时优先更可信、更大、更靠中心的一个）；
 *  - 3:4 裁剪窗：以主人物框为基准留余量并至少覆盖全框；人物偏长时向上偏、优先保留头 / 脸上半身；
 *    裁剪窗夹在原图边界内、不拉伸、不拼别页；输出固定 480×640 JPEG 派生图（不覆盖原图）。
 */
data class PersonBox(
    /** 归一化坐标 0..1（相对所检测的原图，比例与缩放后的位图一致） */
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val confidence: Float,
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)
    val area: Float get() = width * height
    val cx: Float get() = (left + right) / 2f
    val cy: Float get() = (top + bottom) / 2f
    val valid: Boolean get() = right > left && bottom > top && left >= -0.01f && top >= -0.01f && right <= 1.01f && bottom <= 1.01f
}

data class CropRectPx(val left: Int, val top: Int, val width: Int, val height: Int)

object PersonThumbRules {
    const val ALGO_VERSION = "person_v3"
    const val OUTPUT_WIDTH = 480
    const val OUTPUT_HEIGHT = 640
    const val OUTPUT_RATIO = OUTPUT_WIDTH.toFloat() / OUTPUT_HEIGHT.toFloat() // 0.75 = 3:4

    /** 低于该置信度的检测框视为不可用 */
    const val MIN_SCORE = 0.35f
    /** 检测框面积至少占整页的 1.2% */
    const val MIN_AREA_FRAC = 0.012f
    /** 检测框宽 / 高至少占整页对应边的 6% */
    const val MIN_SIDE_FRAC = 0.06f

    private fun clamp01(v: Float) = v.coerceIn(0f, 1f)

    /** 把检测器返回的像素坐标框归一化到 0..1（相对所检测位图宽高）；尺寸非法返回 null。 */
    fun normalizeBox(left: Float, top: Float, right: Float, bottom: Float, confidence: Float, bitmapWidth: Int, bitmapHeight: Int): PersonBox? {
        if (bitmapWidth <= 0 || bitmapHeight <= 0) return null
        val w = bitmapWidth.toFloat()
        val h = bitmapHeight.toFloat()
        return PersonBox(left / w, top / h, right / w, bottom / h, confidence)
    }

    /** 过滤坏框、低置信、过小的框（框小 / 低置信时继续向前一张找）。 */
    fun usableBoxes(raw: List<PersonBox>): List<PersonBox> = raw.mapNotNull { b ->
        if (!b.valid) return@mapNotNull null
        val l = clamp01(b.left); val t = clamp01(b.top); val r = clamp01(b.right); val bo = clamp01(b.bottom)
        val nb = PersonBox(l, t, r, bo, b.confidence)
        when {
            !nb.confidence.isFinite() || nb.confidence < MIN_SCORE -> null
            nb.width < MIN_SIDE_FRAC || nb.height < MIN_SIDE_FRAC -> null
            nb.area < MIN_AREA_FRAC -> null
            else -> nb
        }
    }

    private fun intersection(a: PersonBox, b: PersonBox): Float {
        val w = min(a.right, b.right) - max(a.left, b.left)
        val h = min(a.bottom, b.bottom) - max(a.top, b.top)
        return if (w > 0f && h > 0f) w * h else 0f
    }

    private fun shouldMerge(a: PersonBox, b: PersonBox): Boolean {
        val inter = intersection(a, b)
        if (inter > 0f) {
            val minArea = min(a.area, b.area).coerceAtLeast(1e-6f)
            val union = a.area + b.area - inter
            if (inter / union >= 0.35f) return true
            if (inter / minArea >= 0.7f) return true
            val hOverlap = (min(a.right, b.right) - max(a.left, b.left)).coerceAtLeast(0f)
            val hMin = min(a.width, b.width).coerceAtLeast(1e-6f)
            val vGap = max(0f, max(a.top, b.top) - min(a.bottom, b.bottom))
            if (hOverlap / hMin >= 0.5f && vGap <= 0.06f) return true
        }
        return false
    }

    private fun union(a: PersonBox, b: PersonBox): PersonBox = PersonBox(
        min(a.left, b.left), min(a.top, b.top), max(a.right, b.right), max(a.bottom, b.bottom), max(a.confidence, b.confidence),
    )

    /** 紧邻可合并（同一人物的多个重叠 / 相邻检测框合并为一个）。 */
    fun mergeAdjacent(raw: List<PersonBox>): List<PersonBox> {
        val list = raw.map { it.copy() }.toMutableList()
        var changed = true
        while (changed) {
            changed = false
            outer@ for (i in 0 until list.size) {
                for (j in i + 1 until list.size) {
                    if (shouldMerge(list[i], list[j])) {
                        val merged = union(list[i], list[j])
                        list.removeAt(j)
                        list.removeAt(i)
                        // 合并结果若覆盖正常范围则继续参与合并；分数取最高保留
                        list.add(PersonBox(clamp01(merged.left), clamp01(merged.top), clamp01(merged.right), clamp01(merged.bottom), merged.confidence))
                        changed = true
                        break@outer
                    }
                }
            }
        }
        return list
    }

    /** 主人物：置信度 0.55 + 相对面积 0.30 + 靠中心 0.15。 */
    fun selectPrimary(merged: List<PersonBox>): PersonBox? {
        if (merged.isEmpty()) return null
        val maxArea = merged.maxOf { it.area }.coerceAtLeast(1e-6f)
        return merged.maxByOrNull { b ->
            val centerDist = sqrt((b.cx - 0.5f) * (b.cx - 0.5f) + (b.cy - 0.5f) * (b.cy - 0.5f))
            val centerWeight = (1f - (centerDist / sqrt(0.5f))).coerceIn(0f, 1f)
            val areaShare = (b.area / maxArea).coerceIn(0f, 1f)
            b.confidence.coerceIn(0f, 1f) * 0.55f + areaShare * 0.30f + centerWeight * 0.15f
        }
    }

    /**
     * 计算 3:4 裁剪窗（原图像素）。返回 null 表示原图尺寸非法。
     * 规则：以主人物框为基准留余量并至少覆盖全框；人物偏长（高 > 宽 × 1.1）时上半身优先、裁剪窗向上偏；
     * 裁剪窗长宽比固定 3:4，夹在原图边界内，不拉伸。
     */
    fun cropRect(primary: PersonBox, srcWidth: Int, srcHeight: Int): CropRectPx? {
        if (srcWidth <= 0 || srcHeight <= 0) return null
        val w = srcWidth.toFloat()
        val h = srcHeight.toFloat()
        val boxW = (primary.width * w).coerceAtLeast(1f)
        val boxH = (primary.height * h).coerceAtLeast(1f)
        val tall = boxH > boxW * 1.1f
        // 留余量：宽度至少为人物框的 1.25 倍，高度至少为 1.32 倍（偏长人物 1.42 倍）
        val desiredH = max(boxH * (if (tall) 1.42f else 1.32f), (boxW * 1.25f) / OUTPUT_RATIO)
        val maxH = min(h, w / OUTPUT_RATIO).coerceAtLeast(1f)
        var cropH = min(desiredH, maxH).coerceAtLeast(1f)
        var cropW = cropH * OUTPUT_RATIO
        if (cropW > w) {
            cropW = w
            cropH = cropW / OUTPUT_RATIO
        }
        val boxCx = ((primary.left + primary.right) / 2f) * w
        // 偏长人物：锚点放在人物框自上而下 40% 处（给头部更多余量）；普通框 45%
        val anchorY = (primary.top + primary.height * (if (tall) 0.40f else 0.45f)) * h
        val maxLeft = (w - cropW).coerceAtLeast(0f)
        val maxTop = (h - cropH).coerceAtLeast(0f)
        var left = (boxCx - cropW / 2f).coerceIn(0f, maxLeft)
        var top = (anchorY - cropH / 2f).coerceIn(0f, maxTop)
        var width = cropW.roundToInt().coerceIn(1, srcWidth)
        var height = cropH.roundToInt().coerceIn(1, srcHeight)
        // 取整后再夹紧边界
        left = left.roundToInt().toFloat().coerceIn(0f, (srcWidth - width).coerceAtLeast(0).toFloat())
        top = top.roundToInt().toFloat().coerceIn(0f, (srcHeight - height).coerceAtLeast(0).toFloat())
        if (left.toInt() + width > srcWidth) width = srcWidth - left.toInt()
        if (top.toInt() + height > srcHeight) height = srcHeight - top.toInt()
        if (width <= 0 || height <= 0) return null
        return CropRectPx(left.toInt(), top.toInt(), width, height)
    }

    /** 内容签名：有效页文件名序列（顺序敏感）+ 算法 / 模型版本，任一变化使缓存失效。 */
    fun contentSignature(pageFileNames: List<String>): String {
        val md = MessageDigest.getInstance("SHA-256")
        md.update((pageFileNames.joinToString("\u001f") + "|" + ALGO_VERSION + "|efficientdet_lite0_int8").toByteArray(Charsets.UTF_8))
        return md.digest().joinToString("") { "%02x".format(it) }.take(16)
    }

    /** 缓存文件基名（不含 .jpg / .none）：章节 ID + 内容签名 + 算法版本。 */
    fun cacheBase(chapterId: Long, pageFileNames: List<String>): String =
        "ch${chapterId}_${contentSignature(pageFileNames)}_$ALGO_VERSION"

    /**
     * 候选检查顺序：>1 张时从倒数第二张（下标 n-2）向前逐张（n-3 … 0），最后一张始终不参与；
     * 只有 1 张时检查该张。
     */
    fun candidateIndices(pageCount: Int): List<Int> = when {
        pageCount <= 0 -> emptyList()
        pageCount == 1 -> listOf(0)
        else -> (pageCount - 2 downTo 0).toList()
    }

    /** 清理自动缩略图缓存目录：只删除基名不在 expectedBases 的文件（不匹配当前签名的缓存 / 孤立文件）。 */
    fun cleanupCache(cacheDir: java.io.File, expectedBases: Set<String>): Pair<Int, Long> {
        if (!cacheDir.isDirectory) return 0 to 0L
        var count = 0
        var freed = 0L
        cacheDir.listFiles()?.forEach { f ->
            if (!f.isFile) return@forEach
            val base = f.name.removeSuffix(".jpg").removeSuffix(".none").removeSuffix(".tmp")
            if (base !in expectedBases) {
                val len = f.length()
                if (f.delete()) {
                    count++
                    freed += len
                }
            }
        }
        return count to freed
    }
}