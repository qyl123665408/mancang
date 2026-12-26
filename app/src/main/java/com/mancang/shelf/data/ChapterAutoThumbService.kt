package com.mancang.shelf.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import com.mancang.shelf.util.CropRectPx
import com.mancang.shelf.util.PersonThumbRules
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.coroutines.coroutineContext
import kotlin.math.roundToInt

/**
 * 3.4 人物优先章节缩略图服务（派生缓存，独立目录 files/thumbs/chapter_auto/，不入备份）：
 *  - 默认模式 0（自动·人物优先）：从倒数第二张有效图向前逐张检测人物，查到第一张可用人物立即停止并裁剪 3:4 480×640 JPEG；
 *    最后一张始终不参与自动查找与回退；整章只有一个有效页时检查该张；
 *    都没找到人物 / 框太小的候选或裁剪失败时返回 null，由 UI 回退旧规则「倒数第二张无裁剪」；
 *  - 缓存文件名 = 章节 ID + 内容签名（有效页文件名序列 + 算法版本）+ .jpg；
 *    无人物 / 全部失败写 `.none` 负缓存标记（签名变化即自动失效）；检测器暂不可用时不写标记，下次进程可重试；
 *  - 并发上限 1（Semaphore），同一缓存键单飞：两个调用者同时请求只生成一次；协程取消立即停止后续候选；
 *  - 只生成派生图，不覆盖 / 不修改原图，不拼别页。
 */
class ChapterAutoThumbService(context: Context, private val imageStore: ImageStore) {
    private val appContext = context.applicationContext
    val cacheDir: File = File(imageStore.thumbDir, "chapter_auto")

    private val gate = Semaphore(1)
    private val detector: PersonDetector by lazy { PersonDetector(appContext) }

    fun cacheFile(chapterId: Long, pageFileNames: List<String>): File {
        val base = PersonThumbRules.cacheBase(chapterId, pageFileNames)
        return File(cacheDir, "$base.jpg")
    }

    private fun markerFile(chapterId: Long, pageFileNames: List<String>): File {
        val base = PersonThumbRules.cacheBase(chapterId, pageFileNames)
        return File(cacheDir, "$base.none")
    }

    /** 同步检查是否已有可用缓存（供 UI 首帧直接显示，避免闪烁）；没有则返回 null（仍需排队生成）。 */
    fun cachedFile(chapterId: Long, pages: List<PageEntity>): File? {
        if (pages.isEmpty()) return null
        val f = cacheFile(chapterId, pages.map { it.fileName })
        return if (f.isFile && f.length() > 0) f else null
    }

    /** 是否已有负缓存（已确认无人物或全部失败，UI 直接用旧规则，不再重复排队）。 */
    fun hasNegativeCache(chapterId: Long, pages: List<PageEntity>): Boolean {
        if (pages.isEmpty()) return true
        return markerFile(chapterId, pages.map { it.fileName }).isFile
    }

    /**
     * 获取或生成人物裁剪缩略图；返回 null 表示应回退旧规则。
     * 可取消：UI 的 LaunchedEffect 随章节行离开屏幕取消时会立即停止剩余候选检测。
     */
    suspend fun loadOrGenerate(chapterId: Long, pages: List<PageEntity>): File? = withContext(Dispatchers.Default) {
        if (pages.isEmpty()) return@withContext null
        val names = pages.map { it.fileName }
        val out = cacheFile(chapterId, names)
        val marker = markerFile(chapterId, names)
        if (out.isFile && out.length() > 0) return@withContext out
        if (marker.isFile) return@withContext null
        gate.withPermit {
            coroutineContext.ensureActive()
            if (out.isFile && out.length() > 0) return@withPermit out
            if (marker.isFile) return@withPermit null
            if (!cacheDir.exists()) cacheDir.mkdirs()
            generate(chapterId, pages, out, marker)
        }
    }

    private suspend fun generate(chapterId: Long, pages: List<PageEntity>, out: File, marker: File): File? {
        val files = pages.map { imageStore.pageFile(it.fileName) }
        val candidates = PersonThumbRules.candidateIndices(files.size)
        for (idx in candidates) {
            coroutineContext.ensureActive()
            val file = files[idx]
            if (!file.isFile || file.length() <= 0L) continue
            val rawBoxes = detector.detectFile(file)
            if (rawBoxes == null) return null // 检测器不可用：回退旧规则，不写负缓存
            coroutineContext.ensureActive()
            val usable = PersonThumbRules.usableBoxes(rawBoxes)
            if (usable.isEmpty()) continue
            val merged = PersonThumbRules.mergeAdjacent(usable)
            val primary = PersonThumbRules.selectPrimary(merged) ?: continue
            val bounds = decodeBounds(file) ?: continue
            val crop = PersonThumbRules.cropRect(primary, bounds.first, bounds.second) ?: continue
            coroutineContext.ensureActive()
            if (renderCrop(file, crop, out)) {
                runCatching { marker.delete() }
                return out
            }
        }
        // 所有候选都没有可用人物 / 裁剪失败：写负缓存标记，UI 回退旧规则（倒数第二张无裁剪）
        runCatching {
            if (!marker.exists()) marker.writeText("none")
        }
        return null
    }

    private fun decodeBounds(file: File): Pair<Int, Int>? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching { BitmapFactory.decodeFile(file.absolutePath, opts) }
        if (opts.outWidth <= 0 || opts.outHeight <= 0) return null
        return opts.outWidth to opts.outHeight
    }

    /**
     * 从原图按区域取图并铺满 480×640 JPEG（质量 88），原子写入 out。
     * 用 BitmapFactory 解码（与人物检测同一坐标系），再按源/目标矩形绘制到白底画布，
     * 避免 BitmapRegionDecoder 在 EXIF 方向 / 越界区域上产生透明补边导致缩略图只剩右下角。
     */
    private fun renderCrop(file: File, crop: CropRectPx, out: File): Boolean {
        val tmp = File(out.parentFile, out.name + ".tmp")
        var decoded: Bitmap? = null
        var output: Bitmap? = null
        return try {
            val bounds = decodeBounds(file) ?: return false
            val maxSide = 1600
            var sample = 1
            var longest = maxOf(bounds.first, bounds.second)
            while (longest / 2 >= maxSide) {
                sample *= 2
                longest /= 2
            }
            decoded = BitmapFactory.decodeFile(
                file.absolutePath,
                BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                },
            ) ?: return false
            val sx = decoded.width.toFloat() / bounds.first
            val sy = decoded.height.toFloat() / bounds.second
            val left = (crop.left * sx).coerceIn(0f, decoded.width - 1f)
            val top = (crop.top * sy).coerceIn(0f, decoded.height - 1f)
            val right = ((crop.left + crop.width) * sx).coerceIn(left + 1f, decoded.width.toFloat())
            val bottom = ((crop.top + crop.height) * sy).coerceIn(top + 1f, decoded.height.toFloat())
            val srcLeft = left.roundToInt().coerceIn(0, decoded.width - 1)
            val srcTop = top.roundToInt().coerceIn(0, decoded.height - 1)
            val srcRight = right.roundToInt().coerceIn(srcLeft + 1, decoded.width)
            val srcBottom = bottom.roundToInt().coerceIn(srcTop + 1, decoded.height)
            val src = Rect(srcLeft, srcTop, srcRight, srcBottom)
            val outBmp = Bitmap.createBitmap(PersonThumbRules.OUTPUT_WIDTH, PersonThumbRules.OUTPUT_HEIGHT, Bitmap.Config.ARGB_8888)
            output = outBmp
            val canvas = Canvas(outBmp)
            canvas.drawColor(Color.WHITE)
            canvas.drawBitmap(
                decoded,
                src,
                Rect(0, 0, PersonThumbRules.OUTPUT_WIDTH, PersonThumbRules.OUTPUT_HEIGHT),
                Paint(Paint.FILTER_BITMAP_FLAG),
            )
            val okWrite = runCatching {
                FileOutputStream(tmp).use { fos ->
                    outBmp.compress(Bitmap.CompressFormat.JPEG, 88, fos)
                    fos.flush()
                }
            }.isSuccess
            if (!okWrite || !tmp.isFile || tmp.length() <= 0L) {
                tmp.delete()
                return false
            }
            if (out.exists()) out.delete()
            if (!tmp.renameTo(out)) {
                tmp.copyTo(out, overwrite = true)
                tmp.delete()
            }
            out.isFile && out.length() > 0
        } catch (_: Throwable) {
            runCatching { tmp.delete() }
            false
        } finally {
            runCatching { output?.recycle() }
            runCatching { decoded?.recycle() }
        }
    }

    /**
     * 清理孤立 / 失效缓存：只保留 expectedBases（由仓库按当前有效章节 + 当前页签名计算）对应的文件；
     * 绝不删除原图 / 普通缩略图 / 自定义封面。
     */
    fun cleanup(expectedBases: Set<String>): Pair<Int, Long> = PersonThumbRules.cleanupCache(cacheDir, expectedBases)

    fun release() {
        runCatching { detector.close() }
    }
}