package com.mancang.shelf.data

import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * 3.5 外部「ZIP 一键定位导入」协议 V3：
 *  - 启动动作：com.mancang.shelf.action.ONE_CLICK_IMPORT_V3
 *  - 目标组件：com.mancang.shelf.ExternalOneClickImportActivity（显式 ComponentName 或按 action + package）
 *  - 只接收 ClipData 中的 1..MAX_ARCHIVES 个 content:// 压缩包（ZIP / CBZ），不接受 Intent.data / type、
 *    file://、网页链接或本应用私有目录；
 *  - SELECT_BOOK 可选 Boolean（与 V2 同名字段、同含义）：true 时不接受 BOOK_TITLE，直接进入漫藏内的选择页；
 *    不传 SELECT_BOOK 且 BOOK_TITLE 为空时也进入选择页；false 时 BOOK_TITLE 必填；
 *  - BOOK_TITLE 作为目标已有作品的搜索词（去控制字符、截 200 字符）；唯一完全同名时自动选中，否则由用户在已有作品中点选；
 *  - 不接收 BOOK_ID / CHAPTER_TITLES / CHAPTER_NUMBERS 等越权字段：章节名与插入位置只由应用内一键定位规则
 *    （按压缩包文件名话号找空位，冲突不覆盖、不顺延）计算，且必须经用户在预览页确认后才会写入书库；
 *  - 回执字段与 V2 相同（复用 BatchAppendResult）：STATUS / CHAPTER_COUNT / IMAGE_COUNT / SKIPPED_CHAPTERS /
 *    REQUEST_ID / MESSAGE；与 V1、V2 共用 [ExternalImportSessionRegistry] 外部导入互斥锁。
 */
object ExternalOneClickImportContract {
    const val ACTION_ONE_CLICK_V3 = "com.mancang.shelf.action.ONE_CLICK_IMPORT_V3"
    const val RECEIVER_ACTIVITY = "com.mancang.shelf.ExternalOneClickImportActivity"
    const val PACKAGE_NAME = ExternalBatchAppendContract.PACKAGE_NAME
    const val MAX_ARCHIVES = ExternalBatchAppendContract.MAX_ARCHIVES

    const val EXTRA_BOOK_TITLE = ExternalImportContract.EXTRA_BOOK_TITLE
    const val EXTRA_SELECT_BOOK = ExternalImportContract.PREFIX + "SELECT_BOOK"
    const val EXTRA_REQUEST_ID = ExternalImportContract.EXTRA_REQUEST_ID
    const val EXTRA_CHAPTER_COUNT = ExternalBatchAppendContract.EXTRA_CHAPTER_COUNT
    const val EXTRA_SKIPPED_CHAPTERS = ExternalBatchAppendContract.EXTRA_SKIPPED_CHAPTERS
    const val EXTRA_MESSAGE = ExternalBatchAppendContract.EXTRA_MESSAGE

    data class OneClickRequest(
        val uris: List<Uri>,
        /** 目标已有作品的标题 / 搜索词（已清洗，最多 200 字符）；选择模式下为空字符串 */
        val bookTitle: String,
        val requestId: String?,
        /** true 时跳过同名自动匹配，直接进入空搜索的全部已有作品选书页（无书名且未传 SELECT_BOOK 也归入选择模式） */
        val selectBookMode: Boolean = false,
    )

    data class ParseResult(
        val request: OneClickRequest? = null,
        val errorStatus: String? = null,
        val errorMessage: String? = null,
        val requestId: String? = null,
    )

    /** 清洗 BOOK_TITLE：去控制字符与首尾空白，空视为未提供；最多 200 字符。 */
    fun sanitizeBookTitle(raw: String?): String? = ExternalImportContract.sanitizeSuggestion(raw)

    /** 校验 ClipData 项数：必须 1..MAX_ARCHIVES；合法返回 null，否则返回可展示的原因。 */
    fun validateArchiveCount(count: Int): String? = when {
        count <= 0 -> "一键定位导入接口 V3 的文件列表为空"
        count > MAX_ARCHIVES -> "一次最多一键定位导入 $MAX_ARCHIVES 个压缩包，本次收到 $count 个"
        else -> null
    }

    fun cleanRequestId(raw: String?): String? = ExternalImportContract.cleanRequestId(raw)

    // 回执结构与 V2 完全一致，避免调用方写两套解析逻辑。
    fun imported(chapterCount: Int, imageCount: Int, skippedChapterCount: Int, requestId: String?) =
        ExternalBatchAppendContract.imported(chapterCount, imageCount, skippedChapterCount, requestId)

    fun duplicate(skippedChapterCount: Int, requestId: String?) =
        ExternalBatchAppendContract.duplicate(skippedChapterCount, requestId)

    fun cancelled(requestId: String?) = ExternalBatchAppendContract.cancelled(requestId)

    fun failure(status: String, requestId: String?, message: String? = null) =
        ExternalBatchAppendContract.failure(status, requestId, message)

    /** 解析一键定位导入 Intent；任何不合法输入都整批拒绝并返回明确原因，不截取部分文件执行。 */
    fun parseIntent(context: Context, intent: Intent?): ParseResult {
        if (intent == null) return ParseResult(
            errorStatus = ExternalImportContract.STATUS_INVALID_INPUT,
            errorMessage = "没有收到一键定位导入请求",
        )
        val requestId = cleanRequestId(intent.getStringExtra(EXTRA_REQUEST_ID))
        fun bad(msg: String) = ParseResult(
            errorStatus = ExternalImportContract.STATUS_INVALID_INPUT,
            errorMessage = msg,
            requestId = requestId,
        )
        if (intent.action != ACTION_ONE_CLICK_V3) {
            return bad("不支持的接口动作：请使用 $ACTION_ONE_CLICK_V3 启动一键定位导入接口 V3")
        }
        if (intent.data != null || !intent.type.isNullOrBlank()) {
            return bad("一键定位导入接口 V3 要求只通过 ClipData 传递文件，不要设置 Intent.data 或 Intent.type")
        }
        val clip = intent.clipData ?: return bad("一键定位导入接口 V3 缺少 ClipData 文件列表")
        validateArchiveCount(clip.itemCount)?.let { return bad(it) }
        val uris = ArrayList<Uri>()
        for (i in 0 until clip.itemCount) {
            val item = clip.getItemAt(i)
            if (item.intent != null) return bad("文件列表中不能嵌套 Intent")
            val uri = item.uri ?: return bad("ClipData 第 ${i + 1} 项没有文件 Uri")
            ExternalImportContract.validateContentUri(context, uri)?.let { return bad("第 ${i + 1} 个文件：$it") }
            uris.add(uri)
        }
        val hasSelectBook = intent.hasExtra(EXTRA_SELECT_BOOK)
        val selectBookRaw = if (hasSelectBook) intent.extras?.get(EXTRA_SELECT_BOOK) else null
        val rawBookTitle = if (intent.hasExtra(EXTRA_BOOK_TITLE)) intent.extras?.get(EXTRA_BOOK_TITLE) else null
        val targetDecision = ExternalTargetSelectionRule.resolve(hasSelectBook, selectBookRaw, rawBookTitle)
        if (targetDecision.error != null) return bad(targetDecision.error)
        return ParseResult(
            request = OneClickRequest(
                uris = uris,
                bookTitle = targetDecision.bookTitle,
                requestId = requestId,
                selectBookMode = targetDecision.mode == ExternalTargetSelectionMode.PICK_ONLY,
            ),
        )
    }
}