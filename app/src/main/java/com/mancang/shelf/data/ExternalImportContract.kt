package com.mancang.shelf.data

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Parcelable
import com.mancang.shelf.util.ChapterNumbering

/**
 * 3.0 外部单话导入协议（系统分享 / 打开方式 + 专用接口 V1）：
 * 集中维护动作名、字段前缀、格式判断、参数清洗与结果码。
 * 普通分享与 V1 共用同一个确认页与保存流程；外部传入的目标书、插入位置、改号等字段一律不采纳。
 */
object ExternalImportContract {
    const val ACTION_IMPORT_V1 = "com.mancang.shelf.action.IMPORT_CHAPTER_V1"
    const val PREFIX = "com.mancang.shelf.extra."
    const val EXTRA_STATUS = PREFIX + "STATUS"
    const val EXTRA_IMAGE_COUNT = PREFIX + "IMAGE_COUNT"
    const val EXTRA_REQUEST_ID = PREFIX + "REQUEST_ID"
    const val EXTRA_BOOK_TITLE = PREFIX + "BOOK_TITLE"
    const val EXTRA_CHAPTER_TITLE = PREFIX + "CHAPTER_TITLE"

    /**
     * v3.52 可选扩展：V1 通过 ClipData 传正文图片时，可用 0 起始下标把其中一张标记为新书封面 /
     * 新书详情图（两者不能指向同一项，剩余项仍按原顺序作为正文图片）。不传时所有项都是正文图片，旧调用完全不变。
     */
    const val EXTRA_COVER_INDEX = PREFIX + "COVER_INDEX"
    const val EXTRA_DETAIL_INDEX = PREFIX + "DETAIL_INDEX"

    // V1 返回状态（与计划书 4.2 一致）
    const val STATUS_IMPORTED = "imported"
    const val STATUS_CANCELLED = "cancelled"
    const val STATUS_DUPLICATE = "duplicate"
    const val STATUS_INVALID_INPUT = "invalid_input"
    const val STATUS_PERMISSION_DENIED = "permission_denied"
    const val STATUS_INSUFFICIENT_SPACE = "insufficient_space"
    const val STATUS_BUSY = "busy"
    const val STATUS_FAILED = "failed"

    const val RESULT_ERROR = Activity.RESULT_FIRST_USER

    // 系统过滤器登记的类型（不注册 */* 或通用二进制）
    val SHARE_IMAGE_TYPES = arrayOf("image/*")
    val SHARE_ZIP_TYPES = arrayOf(
        "application/zip",
        "application/x-zip-compressed",
        "application/x-zip",
        "application/vnd.comicbook+zip",
        "application/x-cbz",
    )
    val VIEW_TYPES = arrayOf(
        "image/jpeg", "image/png", "image/webp",
        "application/zip", "application/x-zip-compressed", "application/x-zip",
        "application/vnd.comicbook+zip", "application/x-cbz",
    )

    enum class EntryKind { SHARE, VIEW, V1, INTERNAL }

    data class ImportRequest(
        val entry: EntryKind,
        val uris: List<Uri>,
        val bookTitle: String? = null,
        val chapterTitle: String? = null,
        val requestId: String? = null,
        /** v3.52：V1 可选的新书封面 / 详情图来源（已从 ClipData 中按下标拆出，不再作为正文页） */
        val coverUri: Uri? = null,
        val detailUri: Uri? = null,
        val warnings: List<String> = emptyList(),
        /** 应用内插入时固定的目标漫画（不展示选书） */
        val fixedComicId: Long? = null,
        /** 应用内章节菜单「在此话前/后插入」预选的插入位置 */
        val initialAnchor: ChapterNumbering.InsertPoint? = null,
        val positionLocked: Boolean = false,
    ) {
        val isV1: Boolean get() = entry == EntryKind.V1
        val isInternal: Boolean get() = entry == EntryKind.INTERNAL
    }

    data class ParseResult(
        val request: ImportRequest? = null,
        val errorStatus: String? = null,
        val errorMessage: String? = null,
        val requestId: String? = null,
    )

    data class ImportResult(
        val resultCode: Int,
        val status: String,
        val imageCount: Int,
        val requestId: String?,
    ) {
        /** 每次都用全新 Intent 回传，只含 STATUS / IMAGE_COUNT / 有效 REQUEST_ID。 */
        fun toIntent(): Intent = Intent().apply {
            putExtra(EXTRA_STATUS, status)
            putExtra(EXTRA_IMAGE_COUNT, imageCount)
            if (!requestId.isNullOrBlank()) putExtra(EXTRA_REQUEST_ID, requestId)
        }
    }

    fun imported(count: Int, requestId: String?): ImportResult =
        ImportResult(Activity.RESULT_OK, STATUS_IMPORTED, count, requestId)

    fun cancelled(requestId: String?): ImportResult =
        ImportResult(Activity.RESULT_CANCELED, STATUS_CANCELLED, 0, requestId)

    fun failure(status: String, requestId: String?): ImportResult =
        ImportResult(RESULT_ERROR, status, 0, requestId)

    /** 建议书名 / 话名：去掉前后空白和控制字符，空视为未提供；最多取 200 个字符，超长可在确认页修订。 */
    fun sanitizeSuggestion(raw: String?): String? {
        if (raw == null) return null
        val cleaned = raw.filterNot { it.isISOControl() }.trim()
        if (cleaned.isEmpty()) return null
        return cleaned.take(200).trim().ifEmpty { null }
    }

    private val REQUEST_ID_REGEX = Regex("^[A-Za-z0-9_-]{1,64}$")

    /** REQUEST_ID 限 1–64 位英文字母、数字、短横线或下划线；非法时忽略。 */
    fun cleanRequestId(raw: String?): String? = raw?.takeIf { REQUEST_ID_REGEX.matches(it) }

    /** 解析外部 Intent；任何不合法输入都给出明确原因与 V1 状态，不截取第一项冒充成功。 */
    fun parseIntent(context: Context, intent: Intent?): ParseResult {
        if (intent == null) return ParseResult(errorStatus = STATUS_INVALID_INPUT, errorMessage = "没有收到导入请求")
        val action = intent.action
        return when (action) {
            ACTION_IMPORT_V1 -> parseV1(context, intent)
            Intent.ACTION_SEND -> parseShare(context, intent, multiple = false)
            Intent.ACTION_SEND_MULTIPLE -> parseShare(context, intent, multiple = true)
            Intent.ACTION_VIEW -> parseView(context, intent)
            else -> ParseResult(errorStatus = STATUS_INVALID_INPUT, errorMessage = "不支持的打开方式，请从相册或文件管理器分享图片 / 单话压缩包")
        }
    }

    private fun parseV1(context: Context, intent: Intent): ParseResult {
        val requestId = cleanRequestId(intent.getStringExtra(EXTRA_REQUEST_ID))
        fun bad(msg: String) = ParseResult(errorStatus = STATUS_INVALID_INPUT, errorMessage = msg, requestId = requestId)
        if (intent.data != null || !intent.type.isNullOrBlank()) {
            return bad("导入接口 V1 要求只通过 ClipData 传递文件，不要设置 Intent.data 或 Intent.type")
        }
        val clip = intent.clipData ?: return bad("导入接口 V1 缺少 ClipData 文件列表")
        if (clip.itemCount <= 0) return bad("导入接口 V1 的文件列表为空")
        val uris = ArrayList<Uri>()
        for (i in 0 until clip.itemCount) {
            val item = clip.getItemAt(i)
            if (item.intent != null) return bad("文件列表中不能嵌套 Intent")
            val uri = item.uri ?: return bad("ClipData 第 ${i + 1} 项没有文件 Uri")
            validateContentUri(context, uri)?.let { return bad(it) }
            uris.add(uri)
        }
        var coverIndex: Int? = null
        var detailIndex: Int? = null
        for ((key, label) in listOf(EXTRA_COVER_INDEX to "COVER_INDEX", EXTRA_DETAIL_INDEX to "DETAIL_INDEX")) {
            if (!intent.hasExtra(key)) continue
            val raw = intent.extras?.get(key)
            if (raw !is Int) return bad("$label 必须是整数（0 起始的 ClipData 项下标）")
            if (key == EXTRA_COVER_INDEX) coverIndex = raw else detailIndex = raw
        }
        val split = splitV1Items(uris.size, coverIndex, detailIndex)
        if (split.error != null) return bad(split.error)
        val pageUris = split.pageIndexes.map { uris[it] }
        return ParseResult(
            request = ImportRequest(
                entry = EntryKind.V1,
                uris = pageUris,
                bookTitle = sanitizeSuggestion(intent.getStringExtra(EXTRA_BOOK_TITLE)),
                chapterTitle = sanitizeSuggestion(intent.getStringExtra(EXTRA_CHAPTER_TITLE)),
                requestId = requestId,
                coverUri = split.coverIndex?.let { uris[it] },
                detailUri = split.detailIndex?.let { uris[it] },
            )
        )
    }

    data class V1Split(
        val pageIndexes: List<Int> = emptyList(),
        val coverIndex: Int? = null,
        val detailIndex: Int? = null,
        val error: String? = null,
    )

    /** 把 V1 ClipData 下标拆成正文页 / 可选封面 / 可选详情图；下标越界、重复或没有正文页时报错。 */
    fun splitV1Items(itemCount: Int, coverIndex: Int?, detailIndex: Int?): V1Split {
        if (itemCount <= 0) return V1Split(error = "导入接口 V1 的文件列表为空")
        fun check(idx: Int?, label: String): String? =
            if (idx != null && idx !in 0 until itemCount) "$label 超出范围（收到 $idx，合法范围 0..${itemCount - 1}）" else null
        check(coverIndex, "COVER_INDEX")?.let { return V1Split(error = it) }
        check(detailIndex, "DETAIL_INDEX")?.let { return V1Split(error = it) }
        if (coverIndex != null && coverIndex == detailIndex) {
            return V1Split(error = "COVER_INDEX 与 DETAIL_INDEX 不能指向同一个文件")
        }
        val pages = (0 until itemCount).filter { it != coverIndex && it != detailIndex }
        if (pages.isEmpty()) {
            return V1Split(error = "导入接口 V1 至少需要一张正文图片（COVER_INDEX / DETAIL_INDEX 只能标记附加图片）")
        }
        return V1Split(pageIndexes = pages, coverIndex = coverIndex, detailIndex = detailIndex)
    }

    private fun parseShare(context: Context, intent: Intent, multiple: Boolean): ParseResult {
        fun bad(msg: String) = ParseResult(errorStatus = STATUS_INVALID_INPUT, errorMessage = msg)
        val hasExtra = intent.hasExtra(Intent.EXTRA_STREAM)
        val rawUris: List<Uri> = if (hasExtra) {
            // 两处同时有附件时只采用 EXTRA_STREAM 一份，不把同一批图片导入两遍
            val single = runCatching { @Suppress("DEPRECATION") intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM) }.getOrNull()
            val list = runCatching {
                @Suppress("DEPRECATION")
                intent.getParcelableArrayListExtra<Parcelable>(Intent.EXTRA_STREAM)?.mapNotNull { it as? Uri }
            }.getOrNull()
            val arr = runCatching {
                @Suppress("DEPRECATION")
                intent.getParcelableArrayExtra(Intent.EXTRA_STREAM)?.mapNotNull { it as? Uri }
            }.getOrNull()
            when {
                single != null -> listOf(single)
                list != null -> list
                arr != null -> arr
                else -> emptyList()
            }
        } else {
            val clip = intent.clipData ?: return bad("没有收到可导入的文件（缺少 EXTRA_STREAM 或 ClipData）")
            val out = ArrayList<Uri>()
            for (i in 0 until clip.itemCount) {
                val item = clip.getItemAt(i)
                if (item.intent != null) return bad("文件列表中不能嵌套 Intent")
                val uri = item.uri ?: continue
                out.add(uri)
            }
            out
        }
        if (rawUris.isEmpty()) return bad("没有收到可导入的文件")
        if (!multiple && rawUris.size != 1) {
            return bad("分享方式与文件数量不符：一次单文件分享只能包含 1 个文件，请重新发送或改用「分享多张图片」")
        }
        for ((i, uri) in rawUris.withIndex()) {
            validateContentUri(context, uri)?.let { return bad("第 ${i + 1} 个文件：$it") }
        }
        val dupCount = rawUris.groupingBy { it.toString() }.eachCount().values.sumOf { if (it > 1) it - 1 else 0 }
        val warnings = if (dupCount > 0) listOf("发送列表中有 $dupCount 个重复项，已保留在原位置，请检查并排除多余图片") else emptyList()
        return ParseResult(
            request = ImportRequest(
                entry = EntryKind.SHARE,
                uris = rawUris,
                warnings = warnings,
            )
        )
    }

    private fun parseView(context: Context, intent: Intent): ParseResult {
        fun bad(msg: String) = ParseResult(errorStatus = STATUS_INVALID_INPUT, errorMessage = msg)
        val uri = intent.data ?: return bad("没有指定要打开的文件")
        validateContentUri(context, uri)?.let { return bad(it) }
        return ParseResult(
            request = ImportRequest(
                entry = EntryKind.VIEW,
                uris = listOf(uri),
            )
        )
    }

    /** 只接受本次授权的 content://；拒绝 file://、网络地址、本应用私有资源 Uri。 */
    fun validateContentUri(context: Context, uri: Uri): String? {
        val scheme = uri.scheme?.lowercase()
        if (scheme != "content") {
            return when (scheme) {
                "file" -> "不支持 file:// 本机路径，请分享实际图片或单话压缩包"
                "http", "https" -> "不支持网页链接，请分享已保存的实际图片或单话压缩包"
                null -> "文件地址无效，请重新分享实际图片或单话压缩包"
                else -> "不支持的地址类型（$scheme），请分享实际图片或单话压缩包"
            }
        }
        val authority = uri.authority.orEmpty()
        if (authority.isBlank()) return "文件地址无效"
        val pkg = context.packageName
        if (authority == pkg || authority.startsWith("$pkg.")) {
            return "不能导入本应用私有目录中的文件，请分享外部图片或单话压缩包"
        }
        return null
    }
}