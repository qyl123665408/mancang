package com.mancang.shelf.data

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.io.IOException

data class ScannedExternalArtFile(
    val displayName: String,
    val file: File,
    val width: Int = 0,
    val height: Int = 0,
)

data class ExternalBookArtScanOutcome(
    val cover: ScannedExternalArtFile? = null,
    val detail: ScannedExternalArtFile? = null,
    val thumbs: List<ScannedExternalArtFile> = emptyList(),
    val error: String? = null,
)

/**
 * v3.52 外部 V4 文件接收：把本次 ClipData 授权的封面 / 详情图 / 章节缩略图复制到缓存会话目录并校验可解码。
 * 任一文件读取失败、为空、格式不支持或无法解码都整笔拒绝（不做部分设置）。
 */
class ExternalBookArtScanner(private val context: Context) {
    companion object {
        const val MAX_FILE_BYTES = 64L * 1024 * 1024
        const val MAX_TOTAL_BYTES = 512L * 1024 * 1024
        private val SUPPORTED_MIMES = setOf("image/jpeg", "image/jpg", "image/png", "image/webp")
    }

    fun scan(request: ExternalBookArtContract.Request, sessionDir: File): ExternalBookArtScanOutcome {
        if (!sessionDir.exists() && !sessionDir.mkdirs()) {
            return ExternalBookArtScanOutcome(error = "无法创建临时目录")
        }
        var totalBytes = 0L
        fun copyOne(uri: Uri, dstName: String, label: String): ScannedExternalArtFile {
            val displayName = queryDisplayName(uri)?.takeIf { it.isNotBlank() } ?: dstName
            val dst = File(sessionDir, dstName)
            val input = try {
                context.contentResolver.openInputStream(uri)
            } catch (_: SecurityException) {
                throw ArtScanFailure("无法读取${label}「$displayName」：读取授权已失效或未授权")
            } catch (e: Exception) {
                throw ArtScanFailure("无法读取${label}「$displayName」：${e.message ?: "未知错误"}")
            } ?: throw ArtScanFailure("无法读取${label}「$displayName」：文件不存在或已被移动")
            try {
                var size = 0L
                input.use { ins ->
                    dst.outputStream().use { out ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val n = ins.read(buf)
                            if (n <= 0) break
                            size += n
                            if (size > MAX_FILE_BYTES) throw ArtScanFailure("${label}「$displayName」超过 64MB 上限")
                            if (totalBytes + size > MAX_TOTAL_BYTES) throw ArtScanFailure("本次图片总大小超过 512MB 上限")
                            out.write(buf, 0, n)
                        }
                    }
                }
                if (size <= 0L) throw ArtScanFailure("${label}「$displayName」是空文件")
                totalBytes += size
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(dst.absolutePath, opts)
                if (opts.outWidth <= 0 || opts.outHeight <= 0) {
                    throw ArtScanFailure("${label}「$displayName」不是有效图片或已损坏")
                }
                val mime = opts.outMimeType?.lowercase()
                if (mime != null && mime !in SUPPORTED_MIMES) {
                    throw ArtScanFailure("${label}「$displayName」格式不支持（${opts.outMimeType}），仅支持 JPG / PNG / 静态 WebP")
                }
                return ScannedExternalArtFile(displayName, dst, opts.outWidth, opts.outHeight)
            } catch (e: ArtScanFailure) {
                runCatching { dst.delete() }
                throw e
            } catch (e: IOException) {
                runCatching { dst.delete() }
                throw ArtScanFailure("读取${label}「$displayName」失败：${e.message ?: "未知错误"}")
            } catch (e: Throwable) {
                runCatching { dst.delete() }
                throw ArtScanFailure("读取${label}「$displayName」失败：${e.message ?: "未知错误"}")
            }
        }
        return try {
            val cover = request.coverUri?.let { copyOne(it, "cover.bin", "书架封面") }
            val detail = request.detailUri?.let { copyOne(it, "detail.bin", "详情图") }
            val thumbs = request.thumbUris.mapIndexed { index, uri ->
                copyOne(uri, "thumb_$index.bin", "第 ${index + 1} 张章节缩略图")
            }
            ExternalBookArtScanOutcome(cover = cover, detail = detail, thumbs = thumbs)
        } catch (e: ArtScanFailure) {
            ExternalBookArtScanOutcome(error = e.message)
        }
    }

    private class ArtScanFailure(message: String) : Exception(message)

    private fun queryDisplayName(uri: Uri): String? {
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
}