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
 *  - SELECT_BOOK 可选 Boolean：true 时不接受 BOOK_TITLE，直接进入漫藏内的选择页；
 *    不传 SELECT_BOOK 且 BOOK_TITLE 为空时也进入选择页（旧调用仍按书名匹配）；false 时 BOOK_TITLE 必填；
 *  - BOOK_TITLE 作为目标已有作品的搜索词（去控制字符、截 200 字符）；应用内仍需用户选择/确认；
 *  - CHAPTER_TITLES 可选，数量必须与 ClipData 项数一致，仅对解析出恰好 1 话的压缩包覆盖话名；
 *  - CHAPTER_NUMBERS 可选（3.3），int[]，数量必须与 ClipData 项数一致：0 表示该包按旧行为追加到末尾，
 *    正整数表示该包（多话包则从该号起依次）插入到目标作品的第几话位置，原有带编号章节会顺延；应用内预览页仍可逐话修改或取消；
 *  - 与 V1 单章接口共用 STATUS / REQUEST_ID / IMAGE_COUNT 字段，并增加章节数、跳过重复章节数、说明字段。
 */
object ExternalBatchAppendContract {
    const val ACTION_APPEND_V2 = "com.mancang.shelf.action.APPEND_CHAPTERS_V2"
    const val RECEIVER_ACTIVITY = "com.mancang.shelf.ExternalBatchAppendActivity"
    const val PACKAGE_NAME = "com.mancang.shelf"

    const val EXTRA_CHAPTER_TITLES = ExternalImportContract.PREFIX + "CHAPTER_TITLES"
    const val EXTRA_CHAPTER_NUMBERS = ExternalImportContract.PREFIX + "CHAPTER_NUMBERS"
    const val EXTRA_SELECT_BOOK = ExternalImportContract.PREFIX + "SELECT_BOOK"
    const val EXTRA_CHAPTER_COUNT = ExternalImportContract.PREFIX + "CHAPTER_COUNT"
    const val EXTRA_SKIPPED_CHAPTERS = ExternalImportContract.PREFIX + "SKIPPED_CHAPTERS"
    const val EXTRA_MESSAGE = ExternalImportContract.PREFIX + "MESSAGE"

    /** 单次批量请求最多接收的压缩包数量，防止一次提交过多文件。 */
    const val MAX_ARCHIVES = 200
    const val MAX_MESSAGE_LENGTH = 500
    const val MAX_CHAPTER_NUMBER = 999_999L

    data class BatchAppendRequest(
        val uris: List<Uri>,
        /** 目标搜索词；选择模式（SELECT_BOOK=true 或未传标志且书名为空）下为空字符串，不参与匹配 */
        val bookTitle: String,
        /** 与 [uris] 等长；null 表示该压缩包使用默认话名；空字符串已归一为 null */
        val chapterTitles: List<String?>,
        val requestId: String?,
        /** 与 [uris] 等长；null 表示该包按原逻辑追加到末尾；正整数表示该包起始章节序号（多话包依次顺延） */
        val chapterNumbers: List<Long?> = List(uris.size) { null },
        /** true 时跳过同名自动匹配，直接进入空搜索的全部已有作品选书页（无书名且未传 SELECT_BOOK 也归入选择模式） */
        val selectBookMode: Boolean = false,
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

    /**
     * 清洗并校验 CHAPTER_NUMBERS（3.3）：
     *  - 未提供（null）→ 生成与压缩包等长的 null 列表（全部追加到末尾，与 3.2 行为一致）；
     *  - 数量与压缩包数量不一致 / 出现负数 / 超过上限 / 多个包使用同一序号 → 返回明确错误，整批拒绝；
     *  - 0 表示该压缩包未指定位置（追加到末尾）；正整数表示该压缩包从第 N 话起依次插入。
     */
    fun normalizeChapterNumbers(rawNumbers: List<Int>?, archiveCount: Int): NumbersParse {
        if (rawNumbers == null) return NumbersParse(numbers = List(archiveCount) { null })
        if (rawNumbers.size != archiveCount) {
            return NumbersParse(
                error = "CHAPTER_NUMBERS 数量必须与 ClipData 压缩包数量一致（收到 ${rawNumbers.size} 个序号 / $archiveCount 个压缩包）",
            )
        }
        val seen = HashMap<Long, Int>()
        val out = ArrayList<Long?>(rawNumbers.size)
        rawNumbers.forEachIndexed { i, raw ->
            val n = raw.toLong()
            when {
                n < 0L -> return NumbersParse(error = "CHAPTER_NUMBERS 第 ${i + 1} 项不能为负数（0 表示未指定，正整数表示第几话）")
                n == 0L -> out.add(null)
                n > MAX_CHAPTER_NUMBER -> return NumbersParse(error = "CHAPTER_NUMBERS 第 ${i + 1} 项超过上限 $MAX_CHAPTER_NUMBER")
                else -> {
                    val prev = seen.put(n, i)
                    if (prev != null) {
                        return NumbersParse(error = "CHAPTER_NUMBERS 第 ${prev + 1} 个与第 ${i + 1} 个压缩包都指定了第${n}话，每个压缩包的起始序号必须不同")
                    }
                    out.add(n)
                }
            }
        }
        return NumbersParse(numbers = out)
    }

    data class NumbersParse(
        val numbers: List<Long?>? = null,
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
        val hasSelectBook = intent.hasExtra(EXTRA_SELECT_BOOK)
        val selectBookRaw = if (hasSelectBook) intent.extras?.get(EXTRA_SELECT_BOOK) else null
        val rawBookTitle = if (intent.hasExtra(ExternalImportContract.EXTRA_BOOK_TITLE)) {
            intent.extras?.get(ExternalImportContract.EXTRA_BOOK_TITLE)
        } else {
            null
        }
        val targetDecision = ExternalTargetSelectionRule.resolve(hasSelectBook, selectBookRaw, rawBookTitle)
        if (targetDecision.error != null) return bad(targetDecision.error)
        val bookTitle = targetDecision.bookTitle
        val selectBookMode = targetDecision.mode == ExternalTargetSelectionMode.PICK_ONLY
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
        val rawNumbers: List<Int>? = if (intent.hasExtra(EXTRA_CHAPTER_NUMBERS)) {
            val arr = runCatching { intent.getIntArrayExtra(EXTRA_CHAPTER_NUMBERS) }.getOrNull()
                ?: return bad("CHAPTER_NUMBERS 必须是 int[]（IntArray），每个压缩包对应一个起始章节序号，0 表示追加到末尾")
            arr.toList()
        } else {
            null
        }
        val parsedNumbers = normalizeChapterNumbers(rawNumbers, uris.size)
        if (parsedNumbers.error != null) return bad(parsedNumbers.error)
        return ParseResult(
            request = BatchAppendRequest(
                uris = uris,
                bookTitle = bookTitle,
                chapterTitles = parsedTitles.titles ?: List(uris.size) { null },
                requestId = requestId,
                chapterNumbers = parsedNumbers.numbers ?: List(uris.size) { null },
                selectBookMode = selectBookMode,
            ),
        )
    }
}