package com.mancang.shelf.data

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * 3.2 外部「批量追加章节」协议 V2：
 *  - 启动动作：com.mancang.shelf.action.APPEND_CHAPTERS_V2
 *  - 目标组件：com.mancang.shelf.ExternalBatchAppendActivity（显式 ComponentName 或按 action + package）
 *  - 只接收 ClipData 中的 1..MAX_ARCHIVES 个 content:// 压缩包（每个 ZIP / CBZ 作为一章或一章合集），
 *    只允许追加到已有作品，不接收 file://、网页链接、本应用私有目录或 Intent.data/type；
 *  - BOOK_TITLE 必填，作为目标已有作品的搜索词；应用内仍需用户选择/确认，外部软件不能静默写入书库；
 *  - CHAPTER_TITLES 可选，数量必须与 ClipData 项数一致，仅对解析出恰好 1 话的压缩包覆盖话名；
 *  - 与 V1 单章接口共用 STATUS / REQUEST_ID / IMAGE_COUNT 字段，并增加章节数、跳过重复章节数、说明字段。
 */
object ExternalBatchAppendContract {
    const val ACTION_APPEND_V2 = "com.mancang.shelf.action.APPEND_CHAPTERS_V2"
    const val RECEIVER_ACTIVITY = "com.mancang.shelf.ExternalBatchAppendActivity"
    const val PACKAGE_NAME = "com.mancang.shelf"

    const val EXTRA_CHAPTER_TITLES = ExternalImportContract.PREFIX + "CHAPTER_TITLES"
    const val EXTRA_CHAPTER_COUNT = ExternalImportContract.PREFIX + "CHAPTER_COUNT"
    const val EXTRA_SKIPPED_CHAPTERS = ExternalImportContract.PREFIX + "SKIPPED_CHAPTERS"
    const val EXTRA_MESSAGE = ExternalImportContract.PREFIX + "MESSAGE"

    /** 单次批量请求最多接收的压缩包数量，防止一次提交过多文件。 */
    const val MAX_ARCHIVES = 200
    const val MAX_MESSAGE_LENGTH = 500

    data class BatchAppendRequest(
        val uris: List<Uri>,
        /** 必填：目标已有作品的标题 / 搜索词（已清洗，最多 200 字符） */
        val bookTitle: String,
        /** 与 [uris] 等长；null 表示该压缩包使用默认话名；空字符串已归一为 null */
        val chapterTitles: List<String?>,
        val requestId: String?,
    )

    data class ParseResult(
        val request: BatchAppendRequest? = null,
        val errorStatus: String? = null,
        val errorMessage: String? = null,
        val requestId: String? = null,
    )

    data class BatchAppendResult(
        val resultCode: Int,
        val status: String,
        /** 实际新增的章节数（status=imported 时 >= 1） */
        val chapterCount: Int = 0,
        /** 实际新增的图片张数 */
        val imageCount: Int = 0,
        /** 因与目标作品现有章节内容完全相同而自动跳过的章节数 */
        val skippedChapterCount: Int = 0,
        val requestId: String? = null,
        /** 失败 / 提示信息，可展示给用户；成功时可为空 */
        val message: String? = null,
    ) {
        /** 每次都用全新 Intent 回传，只含本协议定义的字段。 */
        fun toIntent(): Intent = Intent().apply {
            putExtra(ExternalImportContract.EXTRA_STATUS, status)
            putExtra(ExternalBatchAppendContract.EXTRA_CHAPTER_COUNT, chapterCount)
            putExtra(ExternalImportContract.EXTRA_IMAGE_COUNT, imageCount)
            putExtra(ExternalBatchAppendContract.EXTRA_SKIPPED_CHAPTERS, skippedChapterCount)
            if (!requestId.isNullOrBlank()) putExtra(ExternalImportContract.EXTRA_REQUEST_ID, requestId)
            if (!message.isNullOrBlank()) putExtra(ExternalBatchAppendContract.EXTRA_MESSAGE, message)
        }
    }

    fun imported(chapterCount: Int, imageCount: Int, skippedChapterCount: Int, requestId: String?): BatchAppendResult =
        BatchAppendResult(
            resultCode = Activity.RESULT_OK,
            status = ExternalImportContract.STATUS_IMPORTED,
            chapterCount = chapterCount,
            imageCount = imageCount,
            skippedChapterCount = skippedChapterCount,
            requestId = requestId,
        )

    fun duplicate(skippedChapterCount: Int, requestId: String?): BatchAppendResult =
        BatchAppendResult(
            resultCode = ExternalImportContract.RESULT_ERROR,
            status = ExternalImportContract.STATUS_DUPLICATE,
            chapterCount = 0,
            imageCount = 0,
            skippedChapterCount = skippedChapterCount,
            requestId = requestId,
            message = "所选章节均与现有章节内容完全相同，已全部跳过",
        )

    fun cancelled(requestId: String?): BatchAppendResult =
        BatchAppendResult(
            resultCode = Activity.RESULT_CANCELED,
            status = ExternalImportContract.STATUS_CANCELLED,
            requestId = requestId,
        )

    fun failure(status: String, requestId: String?, message: String? = null): BatchAppendResult =
        BatchAppendResult(
            resultCode = ExternalImportContract.RESULT_ERROR,
            status = status,
            requestId = requestId,
            message = sanitizeMessage(message),
        )

    fun sanitizeMessage(raw: String?): String? {
        if (raw == null) return null
        val cleaned = raw.filterNot { it.isISOControl() && it != '\n' }.trim()
        if (cleaned.isEmpty()) return null
        return cleaned.take(MAX_MESSAGE_LENGTH).trim().ifEmpty { null }
    }

    /**
     * 清洗并校验 CHAPTER_TITLES：
     *  - 未提供（null）→ 生成与压缩包等长的 null 列表（全部使用包内 / 文件名默认话名）；
     *  - 提供了数组但数量与压缩包数量不一致 → 返回明确错误；
     *  - 每项允许为 null 或空白，表示该包使用默认话名；其余按 V1 规则去控制字符并截到 200 字符。
     */
    fun normalizeChapterTitles(rawTitles: List<String?>?, archiveCount: Int): TitlesParse {
        if (rawTitles == null) return TitlesParse(titles = List(archiveCount) { null })
        if (rawTitles.size != archiveCount) {
            return TitlesParse(
                error = "CHAPTER_TITLES 数量必须与 ClipData 压缩包数量一致（收到 ${rawTitles.size} 个标题 / $archiveCount 个压缩包）",
            )
        }
        return TitlesParse(titles = rawTitles.map { ExternalImportContract.sanitizeSuggestion(it) })
    }

    data class TitlesParse(
        val titles: List<String?>? = null,
        val error: String? = null,
    )

    /** 解析批量追加 Intent；不合法输入给出明确原因与状态，不截取部分文件继续执行。 */
    fun parseIntent(context: Context, intent: Intent?): ParseResult {
        if (intent == null) return ParseResult(
            errorStatus = ExternalImportContract.STATUS_INVALID_INPUT,
            errorMessage = "没有收到批量追加请求",
        )
        val requestId = ExternalImportContract.cleanRequestId(intent.getStringExtra(ExternalImportContract.EXTRA_REQUEST_ID))
        fun bad(msg: String) = ParseResult(
            errorStatus = ExternalImportContract.STATUS_INVALID_INPUT,
            errorMessage = msg,
            requestId = requestId,
        )
        if (intent.action != ACTION_APPEND_V2) {
            return bad("不支持的接口动作：请使用 $ACTION_APPEND_V2 启动批量追加接口")
        }
        if (intent.data != null || !intent.type.isNullOrBlank()) {
            return bad("批量追加接口 V2 要求只通过 ClipData 传递文件，不要设置 Intent.data 或 Intent.type")
        }
        val clip = intent.clipData ?: return bad("批量追加接口 V2 缺少 ClipData 文件列表")
        if (clip.itemCount <= 0) return bad("批量追加接口 V2 的文件列表为空")
        if (clip.itemCount > MAX_ARCHIVES) {
            return bad("一次最多追加 $MAX_ARCHIVES 个压缩包，本次收到 ${clip.itemCount} 个")
        }
        val uris = ArrayList<Uri>()
        for (i in 0 until clip.itemCount) {
            val item = clip.getItemAt(i)
            if (item.intent != null) return bad("文件列表中不能嵌套 Intent")
            val uri = item.uri ?: return bad("ClipData 第 ${i + 1} 项没有文件 Uri")
            ExternalImportContract.validateContentUri(context, uri)?.let { return bad("第 ${i + 1} 个文件：$it") }
            uris.add(uri)
        }
        val bookTitle = ExternalImportContract.sanitizeSuggestion(intent.getStringExtra(ExternalImportContract.EXTRA_BOOK_TITLE))
            ?: return bad("批量追加接口 V2 需要提供 BOOK_TITLE 作为目标作品搜索词（只能追加到已有作品）")
        val rawTitles: List<String?>? = if (intent.hasExtra(EXTRA_CHAPTER_TITLES)) {
            val list = runCatching { intent.getStringArrayListExtra(EXTRA_CHAPTER_TITLES) }.getOrNull()
                ?: runCatching { intent.getStringArrayExtra(EXTRA_CHAPTER_TITLES)?.toList() }.getOrNull()
                ?: return bad("CHAPTER_TITLES 必须是字符串数组（ArrayList<String> 或 String[]），长度与 ClipData 项数一致")
            list
        } else {
            null
        }
        val parsedTitles = normalizeChapterTitles(rawTitles, uris.size)
        if (parsedTitles.error != null) return bad(parsedTitles.error)
        return ParseResult(
            request = BatchAppendRequest(
                uris = uris,
                bookTitle = bookTitle,
                chapterTitles = parsedTitles.titles ?: List(uris.size) { null },
                requestId = requestId,
            ),
        )
    }
}