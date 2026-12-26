package com.mancang.shelf.data

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * v3.52 外部「设置封面 / 详情图 / 章节缩略图」协议 V4：
 *  - 启动动作：com.mancang.shelf.action.SET_BOOK_ART_V4
 *  - 目标组件：com.mancang.shelf.ExternalBookArtActivity（显式 ComponentName 或按 action + package）
 *  - 只操作已有作品：不新建、不删除、不重导章节，只替换传入的封面 / 详情图 / 章节缩略图；
 *  - ClipData 只接收 content:// 文件（由系统授予临时读取权限），不接受 Intent.data / type、file://、网页链接或本应用私有目录；
 *  - ClipData 顺序：若 HAS_COVER=true 第 0 项为书架封面；若 HAS_DETAIL=true 下一项为详情图；其余项全部为章节缩略图；
 *  - HAS_COVER / HAS_DETAIL 默认 false；至少需要 1 项（封面 / 详情图 / 章节缩略图之一）；
 *  - SELECT_BOOK / BOOK_TITLE 与 V2 / V3 完全同规则：BOOK_TITLE 唯一完全同名时自动选中，否则在漫藏内选择；
 *    SELECT_BOOK=true 时不接受非空 BOOK_TITLE 并直接进入选择页；
 *  - 章节缩略图默认按图片文件名（第01话.jpg / 01.png / Chapter 1.webp / 章节名.jpg）匹配目标作品章节；
 *    也可传 CHAPTER_NUMBERS（int[]，数量必须等于章节缩略图数量，每项为正整数话号且不能重复），显式映射到目标作品对应话号；
 *  - CROP_MODE（String，可选）：ORIGINAL（默认）原图比例保存，不裁不放大、仅最长边超过 1600px 等比缩小；
 *    COVER 居中裁剪为 3:4（480×640）。书架封面 / 详情图始终按原图比例保存（仅超过 1200px / 2000px 等比缩小）；
 *  - 任一章节缩略图未匹配 / 冲突 / 图片损坏都会整笔拒绝，不做部分写入；应用内必须由用户确认后才调用同一原子保存方法；
 *  - 回执：STATUS / COVER_UPDATED / DETAIL_UPDATED / CHAPTER_COVER_COUNT / REQUEST_ID / MESSAGE。
 */
object ExternalBookArtContract {
    const val ACTION_SET_ART_V4 = "com.mancang.shelf.action.SET_BOOK_ART_V4"
    const val RECEIVER_ACTIVITY = "com.mancang.shelf.ExternalBookArtActivity"
    const val PACKAGE_NAME = ExternalBatchAppendContract.PACKAGE_NAME
    const val STATUS_UPDATED = "updated"

    const val EXTRA_HAS_COVER = ExternalImportContract.PREFIX + "HAS_COVER"
    const val EXTRA_HAS_DETAIL = ExternalImportContract.PREFIX + "HAS_DETAIL"
    const val EXTRA_SELECT_BOOK = ExternalImportContract.PREFIX + "SELECT_BOOK"
    const val EXTRA_BOOK_TITLE = ExternalImportContract.EXTRA_BOOK_TITLE
    const val EXTRA_CHAPTER_NUMBERS = ExternalBatchAppendContract.EXTRA_CHAPTER_NUMBERS
    const val EXTRA_CROP_MODE = ExternalImportContract.PREFIX + "CROP_MODE"
    const val EXTRA_REQUEST_ID = ExternalImportContract.EXTRA_REQUEST_ID

    const val CROP_MODE_ORIGINAL = "ORIGINAL"
    const val CROP_MODE_COVER = "COVER"

    const val EXTRA_COVER_UPDATED = ExternalImportContract.PREFIX + "COVER_UPDATED"
    const val EXTRA_DETAIL_UPDATED = ExternalImportContract.PREFIX + "DETAIL_UPDATED"
    const val EXTRA_CHAPTER_COVER_COUNT = ExternalImportContract.PREFIX + "CHAPTER_COVER_COUNT"
    const val EXTRA_MESSAGE = ExternalImportContract.PREFIX + "MESSAGE"

    const val MAX_THUMBNAILS = BatchChapterCoverScanner.MAX_COVERS
    const val MAX_CHAPTER_NUMBER = ExternalBatchAppendContract.MAX_CHAPTER_NUMBER

    data class Request(
        val coverUri: Uri? = null,
        val detailUri: Uri? = null,
        val thumbUris: List<Uri> = emptyList(),
        /** 与 [thumbUris] 等长；null 表示按文件名自动匹配 */
        val chapterNumbers: List<Long>? = null,
        val bookTitle: String = "",
        val selectBookMode: Boolean = false,
        val requestId: String? = null,
        /** 章节缩略图保存模式：缺省 ORIGINAL（原图比例）；COVER 为 3:4 居中裁剪（480×640） */
        val cropMode: ImageStore.CropMode = ImageStore.CropMode.ORIGINAL,
    )

    data class ParseResult(
        val request: Request? = null,
        val errorStatus: String? = null,
        val errorMessage: String? = null,
        val requestId: String? = null,
    )

    data class NumbersParse(
        val numbers: List<Long>? = null,
        val error: String? = null,
    )

    data class CropModeParse(
        val mode: ImageStore.CropMode = ImageStore.CropMode.ORIGINAL,
        val error: String? = null,
    )

    /** 解析可选 CROP_MODE：未提供默认 ORIGINAL；提供时仅接受字符串 ORIGINAL / COVER（忽略大小写和首尾空白）。 */
    fun normalizeCropMode(present: Boolean, raw: Any?): CropModeParse {
        if (!present) return CropModeParse(mode = ImageStore.CropMode.ORIGINAL)
        if (raw !is String) return CropModeParse(error = "CROP_MODE 必须是字符串 ORIGINAL 或 COVER")
        return when (raw.trim().uppercase()) {
            CROP_MODE_ORIGINAL -> CropModeParse(mode = ImageStore.CropMode.ORIGINAL)
            CROP_MODE_COVER -> CropModeParse(mode = ImageStore.CropMode.COVER)
            else -> CropModeParse(
                error = "CROP_MODE 仅支持 ORIGINAL（原图比例，默认）或 COVER（3:4 裁剪 480×640），收到：${raw.take(32)}",
            )
        }
    }

    data class BookArtResult(
        val resultCode: Int,
        val status: String,
        val coverUpdated: Boolean = false,
        val detailUpdated: Boolean = false,
        val chapterCoverCount: Int = 0,
        val requestId: String? = null,
        val message: String? = null,
    ) {
        fun toIntent(): Intent = Intent().apply {
            putExtra(ExternalImportContract.EXTRA_STATUS, status)
            putExtra(EXTRA_COVER_UPDATED, coverUpdated)
            putExtra(EXTRA_DETAIL_UPDATED, detailUpdated)
            putExtra(EXTRA_CHAPTER_COVER_COUNT, chapterCoverCount)
            if (!requestId.isNullOrBlank()) putExtra(EXTRA_REQUEST_ID, requestId)
            if (!message.isNullOrBlank()) putExtra(EXTRA_MESSAGE, message)
        }
    }

    fun updated(
        coverUpdated: Boolean,
        detailUpdated: Boolean,
        chapterCoverCount: Int,
        requestId: String?,
    ): BookArtResult = BookArtResult(
        resultCode = Activity.RESULT_OK,
        status = STATUS_UPDATED,
        coverUpdated = coverUpdated,
        detailUpdated = detailUpdated,
        chapterCoverCount = chapterCoverCount,
        requestId = requestId,
    )

    fun cancelled(requestId: String?): BookArtResult =
        BookArtResult(Activity.RESULT_CANCELED, ExternalImportContract.STATUS_CANCELLED, requestId = requestId)

    fun failure(status: String, requestId: String?, message: String? = null): BookArtResult =
        BookArtResult(
            resultCode = ExternalImportContract.RESULT_ERROR,
            status = status,
            requestId = requestId,
            message = ExternalBatchAppendContract.sanitizeMessage(message),
        )

    /** 校验并清洗 CHAPTER_NUMBERS：未提供返回 null；提供时必须与章节缩略图数量一致，每项为 1..999999 且不能重复。 */
    fun normalizeChapterNumbers(raw: IntArray?, thumbnailCount: Int): NumbersParse {
        if (raw == null) return NumbersParse(numbers = null)
        if (thumbnailCount <= 0) {
            return NumbersParse(error = "提供了 CHAPTER_NUMBERS 但没有章节缩略图（章节缩略图是封面 / 详情图之后的 ClipData 项）")
        }
        if (raw.size != thumbnailCount) {
            return NumbersParse(error = "CHAPTER_NUMBERS 数量必须与章节缩略图数量一致（收到 ${raw.size} 个序号 / $thumbnailCount 张章节缩略图）")
        }
        val out = ArrayList<Long>(raw.size)
        val seen = HashMap<Long, Int>()
        raw.forEachIndexed { index, n ->
            when {
                n <= 0 -> return NumbersParse(error = "CHAPTER_NUMBERS 第 ${index + 1} 项必须是正整数话号（收到 $n）")
                n.toLong() > MAX_CHAPTER_NUMBER ->
                    return NumbersParse(error = "CHAPTER_NUMBERS 第 ${index + 1} 项超过上限 $MAX_CHAPTER_NUMBER")
                else -> {
                    val num = n.toLong()
                    val prev = seen.put(num, index)
                    if (prev != null) {
                        return NumbersParse(error = "CHAPTER_NUMBERS 第 ${prev + 1} 项与第 ${index + 1} 项都指定了第 $num 话，不能重复")
                    }
                    out.add(num)
                }
            }
        }
        return NumbersParse(numbers = out)
    }

    fun parseIntent(context: Context, intent: Intent?): ParseResult {
        if (intent == null) {
            return ParseResult(
                errorStatus = ExternalImportContract.STATUS_INVALID_INPUT,
                errorMessage = "没有收到设置封面 / 详情图请求",
            )
        }
        val requestId = ExternalImportContract.cleanRequestId(intent.getStringExtra(EXTRA_REQUEST_ID))
        fun bad(msg: String) = ParseResult(
            errorStatus = ExternalImportContract.STATUS_INVALID_INPUT,
            errorMessage = msg,
            requestId = requestId,
        )
        if (intent.action != ACTION_SET_ART_V4) {
            return bad("不支持的接口动作：请使用 $ACTION_SET_ART_V4 启动设置封面 / 详情图接口 V4")
        }
        if (intent.data != null || !intent.type.isNullOrBlank()) {
            return bad("设置封面接口 V4 要求只通过 ClipData 传递文件，不要设置 Intent.data 或 Intent.type")
        }
        val clip = intent.clipData ?: return bad("设置封面接口 V4 缺少 ClipData 文件列表")
        if (clip.itemCount <= 0) return bad("设置封面接口 V4 的文件列表为空")
        val uris = ArrayList<Uri>(clip.itemCount)
        for (i in 0 until clip.itemCount) {
            val item = clip.getItemAt(i)
            if (item.intent != null) return bad("文件列表中不能嵌套 Intent")
            val uri = item.uri ?: return bad("ClipData 第 ${i + 1} 项没有文件 Uri")
            ExternalImportContract.validateContentUri(context, uri)?.let { return bad("第 ${i + 1} 个文件：$it") }
            uris.add(uri)
        }

        fun optionalBool(key: String, label: String): Result<Boolean> {
            if (!intent.hasExtra(key)) return Result.success(false)
            val raw = intent.extras?.get(key)
            if (raw !is Boolean) return Result.failure(IllegalArgumentException("$label 必须是 Boolean"))
            return Result.success(raw)
        }
        val hasCover = optionalBool(EXTRA_HAS_COVER, "HAS_COVER").getOrElse { return bad(it.message ?: "HAS_COVER 必须是 Boolean") }
        val hasDetail = optionalBool(EXTRA_HAS_DETAIL, "HAS_DETAIL").getOrElse { return bad(it.message ?: "HAS_DETAIL 必须是 Boolean") }

        val selectBookPresent = intent.hasExtra(EXTRA_SELECT_BOOK)
        val selectBookRaw = if (selectBookPresent) intent.extras?.get(EXTRA_SELECT_BOOK) else null
        val bookTitleRaw = if (intent.hasExtra(EXTRA_BOOK_TITLE)) intent.extras?.get(EXTRA_BOOK_TITLE) else null
        val targetDecision = ExternalTargetSelectionRule.resolve(selectBookPresent, selectBookRaw, bookTitleRaw)
        if (targetDecision.error != null) return bad(targetDecision.error)

        var idx = 0
        val coverUri = if (hasCover) {
            if (idx >= uris.size) return bad("HAS_COVER=true 但 ClipData 中没有封面文件")
            uris[idx++]
        } else null
        val detailUri = if (hasDetail) {
            if (idx >= uris.size) return bad("HAS_DETAIL=true 但 ClipData 中没有详情图文件")
            uris[idx++]
        } else null
        val thumbs = uris.subList(idx, uris.size).toList()
        if (thumbs.size > MAX_THUMBNAILS) {
            return bad("章节缩略图一次最多 $MAX_THUMBNAILS 张，本次收到 ${thumbs.size} 张")
        }
        if (coverUri == null && detailUri == null && thumbs.isEmpty()) {
            return bad("没有传入任何要设置的文件：至少提供书架封面、详情图或章节缩略图之一")
        }

        val rawNumbers: IntArray? = if (intent.hasExtra(EXTRA_CHAPTER_NUMBERS)) {
            val raw = intent.extras?.get(EXTRA_CHAPTER_NUMBERS)
            if (raw !is IntArray) return bad("CHAPTER_NUMBERS 必须是 int[]")
            raw
        } else null
        val numbers = normalizeChapterNumbers(rawNumbers, thumbs.size)
        if (numbers.error != null) return bad(numbers.error)

        val cropModePresent = intent.hasExtra(EXTRA_CROP_MODE)
        val cropModeRaw = if (cropModePresent) intent.extras?.get(EXTRA_CROP_MODE) else null
        val cropMode = normalizeCropMode(cropModePresent, cropModeRaw)
        if (cropMode.error != null) return bad(cropMode.error)

        return ParseResult(
            request = Request(
                coverUri = coverUri,
                detailUri = detailUri,
                thumbUris = thumbs,
                chapterNumbers = numbers.numbers,
                bookTitle = targetDecision.bookTitle,
                selectBookMode = targetDecision.mode == ExternalTargetSelectionMode.PICK_ONLY,
                requestId = requestId,
                cropMode = cropMode.mode,
            )
        )
    }
}