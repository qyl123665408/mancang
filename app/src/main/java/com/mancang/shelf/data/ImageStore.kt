package com.mancang.shelf.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import android.provider.OpenableColumns
import com.mancang.shelf.util.CropGeometry
import com.mancang.shelf.util.OriginalImageSizing
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.UUID

/**
 * 图片文件存储：导入时把原图复制到应用独立存储（filesDir/library），另外生成轻量缩略图
 * （filesDir/thumbs）和自定义封面（filesDir/covers）。删除相册原图不影响应用内阅读。
 *
 * 目录结构：
 *   files/library/{uuid}.{jpg|png|webp}   原图
 *   files/thumbs/{uuid}.jpg               缩略图（最长边 480px）
 *   files/covers/cover_{id}.jpg           书架封面（最长边上限 1200px；不超过上限保持原比例原尺寸，不裁剪不放大）
 *   files/covers/detail_{id}.jpg          详情大图（最长边上限 2000px；不超过上限保持原比例原尺寸，不裁剪不放大）
 *   files/covers/chapter_{id}.jpg         自选章节封面（默认 ORIGINAL：不裁剪，最长边上限 1600px 等比缩小；手动裁剪 COVER：480×640）
 */
class ImageStore(private val context: Context) {
    val libraryDir = File(context.filesDir, "library")
    val thumbDir = File(context.filesDir, "thumbs")
    val coverDir = File(context.filesDir, "covers")
    val restoreTmpDir = File(context.filesDir, "restore_tmp")
    /** 2.1：批量导入任务目录（每个任务一个独立子目录：清单 job.json、暂存图片 staged/、压缩包副本）。 */
    val importJobsDir = File(context.filesDir, "import_jobs")

    init {
        listOf(libraryDir, thumbDir, coverDir, importJobsDir).forEach { if (!it.exists()) it.mkdirs() }
    }

    /** 章节封面保存模式：ORIGINAL = 原图比例（不裁剪、不放大、超上限才等比缩小）；COVER = 3:4 手动裁剪（480×640）。 */
    enum class CropMode { ORIGINAL, COVER }

    /**
     * 章节封面参数（v3.54 起默认 ORIGINAL）：
     *  - ORIGINAL：忽略 zoom / panX / panY，完全保留原图比例与像素，最长边超过上限才等比缩小；
     *  - COVER：3:4 预览框内的缩放倍数（1..5）与相对预览框宽高的平移比例（-0.5..0.5），输出 outW × outH。
     */
    data class CropSpec(
        val zoom: Float = 1f,
        val panX: Float = 0f,
        val panY: Float = 0f,
        val mode: CropMode = CropMode.ORIGINAL,
    )

    fun pageFile(fileName: String): File = File(libraryDir, fileName)

    fun thumbFile(fileName: String): File = File(thumbDir, thumbKey(fileName) + ".jpg")

    fun coverFile(coverFileName: String): File = File(coverDir, coverFileName)

    private fun thumbKey(fileName: String): String = fileName.substringBeforeLast('.')

    private fun newName(prefix: String, ext: String): String =
        prefix + UUID.randomUUID().toString().replace("-", "").take(16) + "." + ext

    data class ImportedPage(val fileName: String, val originalName: String, val width: Int, val height: Int)

    sealed interface ImportResult {
        data class Ok(val page: ImportedPage) : ImportResult
        data class Failed(val originalName: String, val reason: String) : ImportResult
    }

    private fun displayNameOf(uri: Uri): String {
        try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) c.getString(idx)?.let { if (it.isNotBlank()) return it }
                }
            }
        } catch (_: Exception) {
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { "image" } ?: "image"
    }

    private fun extForMime(mime: String?): String? = when (mime?.lowercase()) {
        "image/jpeg", "image/jpg" -> "jpg"
        "image/png" -> "png"
        "image/webp" -> "webp"
        else -> null
    }

    /**
     * 从系统照片/文件选择器返回的 Uri 导入一张原图：
     * 校验格式与可解码 → 检查剩余空间 → 复制到 library → 生成缩略图。
     * 任何一步失败都会清理临时文件并返回失败原因，不会留下一半的数据。
     */
    fun importFromUri(uri: Uri): ImportResult {
        val originalName = displayNameOf(uri)
        var dest: File? = null
        try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                return ImportResult.Failed(originalName, "不是有效的图片")
            }
            val ext = extForMime(bounds.outMimeType)
                ?: return ImportResult.Failed(originalName, "不支持的格式（仅支持 JPG / PNG / 静态 WebP）")

            val estimated = try {
                context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: 0L
            } catch (_: Exception) {
                0L
            }
            // 预留 20MB 余量；空间不足时直接拒绝本次导入，不破坏已有漫画
            if (context.filesDir.usableSpace < estimated + 20L * 1024 * 1024) {
                return ImportResult.Failed(originalName, "存储空间不足")
            }

            val name = newName("", ext)
            val file = File(libraryDir, name)
            var copied = 0L
            val input = context.contentResolver.openInputStream(uri)
                ?: return ImportResult.Failed(originalName, "无法读取图片")
            input.use { i -> file.outputStream().use { o -> copied = i.copyTo(o) } }
            dest = file
            if (copied <= 0L) {
                file.delete()
                return ImportResult.Failed(originalName, "读取到空文件")
            }
            // 生成缩略图的同时验证整张图片可以解码：损坏图片不会进入书架
            if (!generateThumb(file, thumbFile(name))) {
                file.delete()
                return ImportResult.Failed(originalName, "图片已损坏或无法解码")
            }
            return ImportResult.Ok(ImportedPage(name, originalName, bounds.outWidth, bounds.outHeight))
        } catch (e: Exception) {
            dest?.delete()
            return ImportResult.Failed(originalName, "导入失败：${e.message ?: "未知错误"}")
        }
    }

    /** 读取图片宽高（仅解码头信息，不占内存）。 */
    fun readBounds(file: File): Pair<Int, Int>? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth > 0 && bounds.outHeight > 0) bounds.outWidth to bounds.outHeight else null
        } catch (_: Throwable) {
            null
        }
    }

    /** 生成最长边不超过 maxSize 的 JPEG 缩略图（透明 PNG 铺白底）。 */
    fun generateThumb(src: File, dst: File, maxSize: Int = 480): Boolean {
        var decoded: Bitmap? = null
        var scaled: Bitmap? = null
        var rgb: Bitmap? = null
        return try {
            val bounds = readBounds(src) ?: return false
            val sample = calcSampleSize(bounds.first, bounds.second, maxSize)
            decoded = BitmapFactory.decodeFile(
                src.absolutePath,
                BitmapFactory.Options().apply { inSampleSize = sample },
            ) ?: return false
            val scale = minOf(1f, maxSize.toFloat() / maxOf(decoded.width, decoded.height))
            val w = (decoded.width * scale).toInt().coerceAtLeast(1)
            val h = (decoded.height * scale).toInt().coerceAtLeast(1)
            scaled = if (w != decoded.width || h != decoded.height) {
                Bitmap.createScaledBitmap(decoded, w, h, true)
            } else {
                decoded
            }
            rgb = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(rgb)
            canvas.drawColor(Color.WHITE)
            canvas.drawBitmap(scaled, 0f, 0f, null)
            dst.parentFile?.mkdirs()
            dst.outputStream().use { out -> rgb.compress(Bitmap.CompressFormat.JPEG, 80, out) }
            true
        } catch (_: Throwable) {
            dst.delete()
            false
        } finally {
            runCatching { rgb?.recycle() }
            if (scaled != null && scaled !== decoded) runCatching { scaled?.recycle() }
            runCatching { decoded?.recycle() }
        }
    }

    private fun calcSampleSize(w: Int, h: Int, maxSize: Int): Int {
        var sample = 1
        var longest = maxOf(w, h)
        while (longest / 2 >= maxSize) {
            sample *= 2
            longest /= 2
        }
        return sample
    }

    /**
     * 从选择器返回的 Uri 保存自定义封面（书架封面最长边上限 1200px；详情大图传 maxSize = 2000、prefix = "detail_"）。
     * v3.54：按原图比例保存，不裁剪、不拉伸、不放大；只有最长边超过 maxSize 时才等比缩小到 maxSize。
     */
    fun saveCoverFromUri(uri: Uri, maxSize: Int = 1200, prefix: String = "cover_"): String? {
        val dst = File(coverDir, newName(prefix, "jpg"))
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            val sample = calcSampleSize(bounds.outWidth, bounds.outHeight, maxSize)
            val bmp = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
            } ?: return null
            val ok = writeCoverBitmap(bmp, dst, maxSize)
            bmp.recycle()
            if (ok) dst.name else {
                dst.delete()
                null
            }
        } catch (_: Throwable) {
            dst.delete()
            null
        }
    }

    /** 把 library 里的某张漫画图片复制一份作为封面（原图之后被删除也不影响封面）；v3.54 按原图比例保存，仅超上限等比缩小。 */
    fun saveCoverFromFile(src: File, maxSize: Int = 1200, prefix: String = "cover_"): String? {
        if (!src.exists()) return null
        val dst = File(coverDir, newName(prefix, "jpg"))
        var bmp: Bitmap? = null
        return try {
            val bounds = readBounds(src) ?: return null
            val sample = calcSampleSize(bounds.first, bounds.second, maxSize)
            bmp = BitmapFactory.decodeFile(
                src.absolutePath,
                BitmapFactory.Options().apply { inSampleSize = sample },
            ) ?: return null
            val ok = writeCoverBitmap(bmp, dst, maxSize)
            if (ok) dst.name else {
                dst.delete()
                null
            }
        } catch (_: Throwable) {
            dst.delete()
            null
        } finally {
            runCatching { bmp?.recycle() }
        }
    }

    /** 生成一个 covers 目录下不会重名的封面文件名（恢复备份、作者编辑保存时使用）。 */
    fun newCoverName(prefix: String = "cover_"): String = newName(prefix, "jpg")

    /**
     * 2.1：从输入流导入一张原图（备份恢复 / 批量导入提交时使用）：
     * 写入 library → 仅解码头校验 → 生成缩略图；任一步失败删除已写入的文件并返回 null。
     */
    fun importFromStream(input: InputStream, ext: String, originalName: String = ""): ImportedPage? {
        val safeExt = ext.lowercase().let { if (it == "jpeg") "jpg" else it }.takeIf { it in setOf("jpg", "png", "webp") } ?: "jpg"
        val name = newName("", safeExt)
        val file = File(libraryDir, name)
        return try {
            input.use { i -> file.outputStream().use { o -> i.copyTo(o) } }
            val bounds = readBounds(file) ?: run { file.delete(); return null }
            if (file.length() <= 0L || !generateThumb(file, thumbFile(name))) {
                file.delete()
                return null
            }
            ImportedPage(name, originalName.ifBlank { name }, bounds.first, bounds.second)
        } catch (_: Throwable) {
            file.delete()
            null
        }
    }

    /** 2.1：把输入流作为封面 JPEG 存入 covers/（恢复备份时沿用备份里的封面字节，不重新压缩）；无法解码则返回 null。 */
    fun importCoverFromStream(input: InputStream, prefix: String): String? {
        val name = newName(prefix, "jpg")
        val dst = File(coverDir, name)
        return try {
            input.use { i -> dst.outputStream().use { o -> i.copyTo(o) } }
            val bmp = BitmapFactory.decodeFile(dst.absolutePath)
            if (bmp == null) {
                dst.delete()
                null
            } else {
                bmp.recycle()
                name
            }
        } catch (_: Throwable) {
            dst.delete()
            null
        }
    }

    /** 2.1：重新生成某张原图的缩略图（缩略图缺失或损坏时由图片加载层调用）；成功返回 true。 */
    fun rebuildThumb(fileName: String): Boolean = generateThumb(pageFile(fileName), thumbFile(fileName))

    /** 2.1：SHA-256 十六进制摘要（备份重复判断、导入查重用）。 */
    fun sha256Hex(file: File): String? = try {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { i ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = i.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        md.digest().joinToString("") { "%02x".format(it) }
    } catch (_: Throwable) {
        null
    }

    /**
     * 章节封面保存（v3.54）：
     *  - [CropMode.ORIGINAL]（默认）：原图比例优先，不裁剪、不拉伸、不放大；535×360 / 260×360 / 520×180 等按原尺寸保存，
     *    只有最长边超过 [maxOriginalSide]（默认 1600px）时才等比缩小到 1600px；
     *  - [CropMode.COVER]：按 3:4 预览框（宽 [outW] × 高 [outH]，默认 480×640）裁剪，支持 zoom / panX / panY。
     * 返回新文件名；源图无法解码或写入失败返回 null。
     */
    fun saveChapterCoverFromFile(
        src: File,
        crop: CropSpec = CropSpec(),
        outW: Int = 480,
        outH: Int = 640,
        maxOriginalSide: Int = 1600,
    ): String? {
        if (!src.exists()) return null
        return when (crop.mode) {
            CropMode.COVER -> writeCropped({ decodeSampledFile(src, 1600) }, crop, outW, outH)
            CropMode.ORIGINAL -> writeOriginal({ decodeSampledFile(src, maxOriginalSide) }, maxOriginalSide)
        }
    }

    fun saveChapterCoverFromUri(
        uri: Uri,
        crop: CropSpec = CropSpec(),
        outW: Int = 480,
        outH: Int = 640,
        maxOriginalSide: Int = 1600,
    ): String? = when (crop.mode) {
        CropMode.COVER -> writeCropped({ decodeSampledUri(uri, 1600) }, crop, outW, outH)
        CropMode.ORIGINAL -> writeOriginal({ decodeSampledUri(uri, maxOriginalSide) }, maxOriginalSide)
    }

    private fun decodeSampledFile(file: File, maxDim: Int): Bitmap? {
        val bounds = readBounds(file) ?: return null
        val sample = calcSampleSize(bounds.first, bounds.second, maxDim)
        return BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    private fun decodeSampledUri(uri: Uri, maxDim: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val sample = calcSampleSize(bounds.outWidth, bounds.outHeight, maxDim)
        return context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        }
    }

    /** 原图模式：只有超过 [maxSide] 才等比缩小，绝不放大、不裁剪；JPEG 95 尽量保留清晰度。 */
    private fun writeOriginal(loader: () -> Bitmap?, maxSide: Int): String? {
        val dst = File(coverDir, newName("chapter_", "jpg"))
        var src: Bitmap? = null
        var scaled: Bitmap? = null
        var out: Bitmap? = null
        return try {
            src = loader() ?: return null
            val (w, h) = OriginalImageSizing.fitWithin(src.width, src.height, maxSide)
            if (w <= 0 || h <= 0) return null
            val draw = if (w == src.width && h == src.height) {
                src
            } else {
                Bitmap.createScaledBitmap(src, w, h, true).also { scaled = it }
            }
            val outBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            out = outBmp
            val canvas = Canvas(outBmp)
            canvas.drawColor(Color.WHITE)
            canvas.drawBitmap(draw, 0f, 0f, android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
            dst.parentFile?.mkdirs()
            dst.outputStream().use { o -> outBmp.compress(Bitmap.CompressFormat.JPEG, 95, o) }
            dst.name
        } catch (_: Throwable) {
            dst.delete()
            null
        } finally {
            runCatching { out?.recycle() }
            runCatching { scaled?.recycle() }
            runCatching { src?.recycle() }
        }
    }

    private fun writeCropped(loader: () -> Bitmap?, crop: CropSpec, outW: Int, outH: Int): String? {
        val dst = File(coverDir, newName("chapter_", "jpg"))
        var src: Bitmap? = null
        var out: Bitmap? = null
        return try {
            src = loader() ?: return null
            val outBmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
            out = outBmp
            val canvas = Canvas(outBmp)
            canvas.drawColor(Color.WHITE)
            val t = CropGeometry.centerCropTransform(src.width, src.height, outW, outH, crop.zoom, crop.panX, crop.panY)
            val m = android.graphics.Matrix()
            m.setScale(t.scale, t.scale)
            m.postTranslate(t.translateX, t.translateY)
            canvas.drawBitmap(src, m, android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
            dst.parentFile?.mkdirs()
            dst.outputStream().use { o -> outBmp.compress(Bitmap.CompressFormat.JPEG, 88, o) }
            dst.name
        } catch (_: Throwable) {
            dst.delete()
            null
        } finally {
            runCatching { out?.recycle() }
            runCatching { src?.recycle() }
        }
    }

    /** 按原图比例写封面 JPEG：不放大；只有最长边超过 [maxSize] 才等比缩小。 */
    private fun writeCoverBitmap(bmp: Bitmap, dst: File, maxSize: Int): Boolean {
        val (w, h) = OriginalImageSizing.fitWithin(bmp.width, bmp.height, maxSize)
        if (w <= 0 || h <= 0) return false
        var scaled: Bitmap? = null
        val rgb = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        return try {
            val draw = if (w == bmp.width && h == bmp.height) {
                bmp
            } else {
                Bitmap.createScaledBitmap(bmp, w, h, true).also { scaled = it }
            }
            val canvas = Canvas(rgb)
            canvas.drawColor(Color.WHITE)
            canvas.drawBitmap(draw, 0f, 0f, android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
            dst.parentFile?.mkdirs()
            dst.outputStream().use { out -> rgb.compress(Bitmap.CompressFormat.JPEG, 92, out) }
        } catch (_: Throwable) {
            false
        } finally {
            runCatching { rgb.recycle() }
            runCatching { scaled?.recycle() }
        }
    }

    fun copyFile(src: File, dst: File): Boolean {
        return try {
            dst.parentFile?.mkdirs()
            src.inputStream().use { i -> dst.outputStream().use { o -> i.copyTo(o) } }
            true
        } catch (_: Exception) {
            dst.delete()
            false
        }
    }

    fun deleteCover(name: String?): Boolean {
        if (name.isNullOrEmpty()) return true
        val f = File(coverDir, name)
        if (!f.exists()) return true
        return f.delete()
    }

    fun deletePageFiles(fileName: String) {
        pageFile(fileName).delete()
        thumbFile(fileName).delete()
    }

    data class StorageStats(
        val pagesBytes: Long,
        val thumbsBytes: Long,
        val coversBytes: Long,
        val usableBytes: Long,
    ) {
        val totalBytes: Long get() = pagesBytes + thumbsBytes + coversBytes
    }

    fun stats(): StorageStats = StorageStats(
        pagesBytes = libraryDir.listFiles()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L,
        thumbsBytes = (thumbDir.listFiles()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L) +
            (File(thumbDir, "chapter_auto").listFiles()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L),
        coversBytes = coverDir.listFiles()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L,
        usableBytes = context.filesDir.usableSpace,
    )

    data class CleanupOutcome(val freedBytes: Long, val deletedFiles: Int, val failedFiles: Int)

    /**
     * 清理数据库里已经没有记录的文件（异常中断可能留下孤立的导入文件）。
     * referencedPages 包含回收站里尚未彻底删除的图片，所以回收站内容不受影响；
     * 只把实际删除成功的文件计入释放空间，删除失败的文件计入 failedFiles（可稍后重试）。
     */
    fun cleanupOrphans(referencedPages: Set<String>, referencedCovers: Set<String>): CleanupOutcome {
        var freed = 0L
        var deleted = 0
        var failed = 0
        fun tryDelete(f: File) {
            val len = f.length()
            if (f.delete()) {
                freed += len
                deleted++
            } else if (f.exists()) {
                failed++
            }
        }
        libraryDir.listFiles()?.forEach { f ->
            if (f.isFile && f.name !in referencedPages) tryDelete(f)
        }
        val pageKeys = referencedPages.map { thumbKey(it) }.toSet()
        thumbDir.listFiles()?.forEach { f ->
            if (f.isFile && f.nameWithoutExtension !in pageKeys) tryDelete(f)
        }
        coverDir.listFiles()?.forEach { f ->
            if (f.isFile && f.name !in referencedCovers) tryDelete(f)
        }
        return CleanupOutcome(freed, deleted, failed)
    }
}