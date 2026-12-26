package com.mancang.shelf.data

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import com.mancang.shelf.util.ImportRules
import com.mancang.shelf.util.NaturalOrder
import java.io.File
import java.io.IOException
import java.util.zip.ZipFile

/** v3.52 批量章节缩略图的单个保存来源。 */
sealed interface ChapterCoverBatchSource {
    data class FromUri(val uri: Uri) : ChapterCoverBatchSource
    data class FromFile(val file: File) : ChapterCoverBatchSource
}

/** 批量保存的一项：章节 + 缩略图来源（v3.54 起默认按原图比例保存，也可显式传入 COVER 做 3:4 裁剪）。 */
data class ChapterCoverBatchItem(
    val chapterId: Long,
    val source: ChapterCoverBatchSource,
)

/** 扫描结果中的一张待匹配缩略图（width/height 为解码头得到原图宽高，用于按原图比例预览）。 */
data class ScannedChapterCover(
    val displayName: String,
    /** ZIP 内的相对路径（多选图片为 null） */
    val relativePath: String?,
    /** ZIP 内所在目录，用于按文件夹名匹配话号（如「第03话」）；根目录图片为 null */
    val folderHint: String?,
    val source: ChapterCoverBatchSource,
    val width: Int = 0,
    val height: Int = 0,
)

data class ChapterCoverScanResult(
    val covers: List<ScannedChapterCover> = emptyList(),
    val skipped: Int = 0,
    val error: String? = null,
)

/**
 * v3.52 批量章节缩略图来源扫描：
 *  - 多选图片：逐个查询显示名、校验 JPG / PNG / WebP 且可解码，跳过坏图；
 *  - 缩略图 ZIP：只接受安全的相对路径，跳过隐藏文件 / __MACOSX / 非图片，图片按自然顺序提取到缓存临时目录并验证可解码。
 * 任何失败只返回错误，不修改书库。
 */
class BatchChapterCoverScanner(private val context: Context) {
    companion object {
        const val MAX_COVERS = 300
        const val MAX_ZIP_ENTRIES = 4000
        const val MAX_ENTRY_BYTES = 30L * 1024 * 1024
        const val MAX_TOTAL_BYTES = 300L * 1024 * 1024
        private val SUPPORTED_MIMES = setOf("image/jpeg", "image/jpg", "image/png", "image/webp")
    }

    fun scanImageUris(uris: List<Uri>): ChapterCoverScanResult {
        if (uris.isEmpty()) return ChapterCoverScanResult(error = "没有选择图片")
        if (uris.size > MAX_COVERS) return ChapterCoverScanResult(error = "一次最多选择 $MAX_COVERS 张缩略图")
        var skipped = 0
        val out = ArrayList<ScannedChapterCover>()
        uris.forEachIndexed { index, uri ->
            val name = displayNameOf(uri) ?: "图片${index + 1}"
            val meta = validateImageUri(uri)
            if (meta == null) {
                skipped++
            } else {
                out.add(
                    ScannedChapterCover(
                        displayName = name,
                        relativePath = null,
                        folderHint = null,
                        source = ChapterCoverBatchSource.FromUri(uri),
                        width = meta.width,
                        height = meta.height,
                    )
                )
            }
        }
        if (out.isEmpty()) {
            return ChapterCoverScanResult(skipped = skipped, error = "所选文件不是可读取的 JPG / PNG / 静态 WebP 图片")
        }
        out.sortWith { a, b -> NaturalOrder.compare(a.displayName, b.displayName) }
        return ChapterCoverScanResult(out, skipped, null)
    }

    fun scanZipUri(uri: Uri, outDir: File): ChapterCoverScanResult {
        if (!outDir.exists() && !outDir.mkdirs()) return ChapterCoverScanResult(error = "无法创建临时目录")
        val tempZip = File(outDir, "source.zip")
        try {
            val input = context.contentResolver.openInputStream(uri)
                ?: return ChapterCoverScanResult(error = "无法读取所选压缩包")
            input.use { i -> tempZip.outputStream().use { o -> i.copyTo(o) } }
            if (tempZip.length() <= 0L) return ChapterCoverScanResult(error = "所选压缩包是空文件")
            return scanZipFile(tempZip, File(outDir, "images"))
        } catch (e: Exception) {
            return ChapterCoverScanResult(error = "无法读取所选压缩包：${e.message ?: "文件已损坏"}")
        } finally {
            runCatching { tempZip.delete() }
        }
    }

    private fun scanZipFile(zipFile: File, imageDir: File): ChapterCoverScanResult {
        val zip = try {
            ZipFile(zipFile)
        } catch (e: Exception) {
            return ChapterCoverScanResult(error = "无法打开压缩包（不是有效的 ZIP / CBZ，或文件已损坏）")
        }
        zip.use { z ->
            val rawEntries = try {
                z.entries().toList().filter { !it.isDirectory }
            } catch (e: Exception) {
                return ChapterCoverScanResult(error = "压缩包已损坏，无法读取条目列表")
            }
            if (rawEntries.isEmpty()) return ChapterCoverScanResult(error = "压缩包里没有文件")
            if (rawEntries.size > MAX_ZIP_ENTRIES) {
                return ChapterCoverScanResult(error = "压缩包文件数量过多（${rawEntries.size} 个，最多 $MAX_ZIP_ENTRIES 个）")
            }
            var skipped = 0
            val picked = ArrayList<Pair<java.util.zip.ZipEntry, String>>()
            val seen = HashSet<String>()
            for (e in rawEntries) {
                val norm = ImportRules.normalizeZipPath(e.name)
                    ?: return ChapterCoverScanResult(error = "压缩包包含不安全的路径（绝对路径或 ..）：${e.name}")
                if (!seen.add(norm)) return ChapterCoverScanResult(error = "压缩包中存在重名条目：$norm")
                val parts = norm.split('/')
                if (parts.any { ImportRules.isHidden(it) || it == "__MACOSX" }) continue
                val base = parts.last()
                if (ImportRules.isIgnorableSystem(base)) continue
                val ext = ImportRules.extOf(base)
                when {
                    ext in ImportRules.SUPPORTED_EXTS -> {
                        if (e.size > MAX_ENTRY_BYTES) {
                            skipped++
                        } else {
                            if (picked.size >= MAX_COVERS) {
                                return ChapterCoverScanResult(error = "压缩包内图片过多，最多支持 $MAX_COVERS 张缩略图")
                            }
                            picked.add(e to norm)
                        }
                    }
                    ext in ImportRules.UNSUPPORTED_IMAGE_EXTS -> skipped++
                    else -> Unit
                }
            }
            if (picked.isEmpty()) {
                return ChapterCoverScanResult(
                    skipped = skipped,
                    error = if (skipped > 0) "压缩包里没有可用的 JPG / PNG / 静态 WebP 图片" else "压缩包里没有图片",
                )
            }
            if (!imageDir.exists() && !imageDir.mkdirs()) return ChapterCoverScanResult(error = "无法创建临时图片目录")
            picked.sortWith { a, b -> NaturalOrder.compare(a.second, b.second) }

            val out = ArrayList<ScannedChapterCover>()
            var totalBytes = 0L
            picked.forEachIndexed { index, (entry, norm) ->
                val base = norm.substringAfterLast('/')
                val ext = ImportRules.extOf(base).let { if (it == "jpeg") "jpg" else it }
                val dst = File(imageDir, "cover_${index}.$ext")
                try {
                    var bytes = 0L
                    z.getInputStream(entry).use { input ->
                        dst.outputStream().use { output ->
                            val buf = ByteArray(64 * 1024)
                            while (true) {
                                val n = input.read(buf)
                                if (n <= 0) break
                                bytes += n
                                if (bytes > MAX_ENTRY_BYTES || totalBytes + bytes > MAX_TOTAL_BYTES) {
                                    throw IOException("图片过大")
                                }
                                output.write(buf, 0, n)
                            }
                        }
                    }
                    val size = decodeBoundsFile(dst)
                    if (bytes <= 0L || size == null) {
                        dst.delete()
                        skipped++
                        return@forEachIndexed
                    }
                    totalBytes += bytes
                    val parent = norm.substringBeforeLast('/', "")
                    out.add(
                        ScannedChapterCover(
                            displayName = base,
                            relativePath = norm,
                            folderHint = parent.ifEmpty { null },
                            source = ChapterCoverBatchSource.FromFile(dst),
                            width = size.first,
                            height = size.second,
                        )
                    )
                } catch (_: Throwable) {
                    dst.delete()
                    skipped++
                }
            }
            if (out.isEmpty()) {
                return ChapterCoverScanResult(
                    skipped = skipped,
                    error = "压缩包内的图片都无法读取（已损坏、格式不支持或文件过大）",
                )
            }
            return ChapterCoverScanResult(out, skipped, null)
        }
    }

    private fun displayNameOf(uri: Uri): String? {
        try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) c.getString(idx)?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
                }
            }
        } catch (_: Exception) {
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
    }

    /** 校验可解码并返回 MIME 与原图宽高；不支持 / 损坏返回 null。 */
    private fun validateImageUri(uri: Uri): ImageMeta? {
        return try {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) } ?: return null
            if (opts.outWidth <= 0 || opts.outHeight <= 0) return null
            val mime = opts.outMimeType?.lowercase()
                ?: context.contentResolver.getType(uri)?.lowercase()
                ?: return null
            if (mime in SUPPORTED_MIMES) ImageMeta(mime, opts.outWidth, opts.outHeight) else null
        } catch (_: Throwable) {
            null
        }
    }

    private fun decodeBoundsFile(file: File): Pair<Int, Int>? {
        return try {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, opts)
            if (opts.outWidth > 0 && opts.outHeight > 0) opts.outWidth to opts.outHeight else null
        } catch (_: Throwable) {
            null
        }
    }

    private data class ImageMeta(val mime: String, val width: Int, val height: Int)
}