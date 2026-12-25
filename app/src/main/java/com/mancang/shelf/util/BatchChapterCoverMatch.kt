package com.mancang.shelf.util

/**
 * v3.52 批量章节缩略图匹配规则（纯 JVM，可单测）：
 *  - 文件名去掉常见图片扩展名后识别话号：复用 [ChapterArchiveName] 的「第N话 / 第N章 / Chapter N / 纯数字」规则；
 *  - ZIP 内的图片可回退使用所在文件夹名（如「第03话/封面.jpg」）识别；
 *  - 文件名或文件夹名恰好等于章节标题时按章节名精确匹配（支持「序章」「番外」等无编号章节）；
 *  - 同一话有多章重号、或一张图片同时指向多章时不猜测，交给用户手动选择；
 *  - 手动指定可以覆盖自动匹配；多张图片指向同一话时全部标为冲突，必须改选或移除到只剩一张才可保存。
 */
object BatchChapterCoverMatch {
    enum class Confidence { EXPLICIT, PURE_NUMBER, FOLDER, TITLE }
    enum class Status { MATCHED, UNMATCHED, DUPLICATE }

    data class Chapter(val id: Long, val title: String) {
        val number: Long? get() = chapterNumberOf(title)
    }

    /** 一张待匹配的缩略图来源；[folderHint] 为 ZIP 内相对目录（可含多级，用 / 分隔）。 */
    data class Source(val key: String, val displayName: String, val folderHint: String? = null)

    data class Result(
        val key: String,
        val parsedNumber: Long?,
        val confidence: Confidence?,
        /** 自动或手动指向的章节；冲突时仍保留便于界面显示，但只有 [Status.MATCHED] 会保存。 */
        val matchedChapterId: Long?,
        val status: Status,
        val message: String,
    ) {
        val matched: Boolean get() = status == Status.MATCHED
    }

    private val IMAGE_EXTS = setOf("jpg", "jpeg", "png", "webp")
    private val LEADING_DIGITS = Regex("^([0-9]{1,6})(?:[\\s._\\-、]|$)")
    private val ENGLISH_CH = Regex("^(?:ch(?:apter)?)[\\s._\\-]*([0-9]{1,6})(?![0-9])", RegexOption.IGNORE_CASE)
    private val SPACES = Regex("\\s+")

    private fun stripImageExt(name: String): String {
        val trimmed = name.trim()
        val dot = trimmed.lastIndexOf('.')
        if (dot <= 0 || dot == trimmed.lastIndex) return trimmed
        val ext = trimmed.substring(dot + 1).lowercase()
        return if (ext in IMAGE_EXTS) trimmed.substring(0, dot).trim() else trimmed
    }

    /** 从章节标题解析话号：优先沿用 ChapterNumbering 的「第N话/章/回」等规则，并兼容「01 标题」「Ch.1」。 */
    fun chapterNumberOf(title: String): Long? {
        ChapterNumbering.numberOrNull(title)?.let { return it }
        val t = title.trim()
        LEADING_DIGITS.find(t)?.groupValues?.getOrNull(1)?.toLongOrNull()?.let { n ->
            if (n in ChapterArchiveName.MIN_NUMBER..ChapterArchiveName.MAX_NUMBER) return n
        }
        ENGLISH_CH.find(t)?.groupValues?.getOrNull(1)?.toLongOrNull()?.let { n ->
            if (n in ChapterArchiveName.MIN_NUMBER..ChapterArchiveName.MAX_NUMBER) return n
        }
        return null
    }

    private fun parseNumberFromText(text: String, confidence: Confidence): Pair<Long, Confidence>? {
        val parsed = ChapterArchiveName.parse(stripImageExt(text))
        val n = parsed.number ?: return null
        if (parsed.ambiguous) return null
        val c = if (confidence == Confidence.FOLDER) Confidence.FOLDER
        else if (parsed.confidence == ChapterArchiveName.Confidence.EXPLICIT) Confidence.EXPLICIT
        else Confidence.PURE_NUMBER
        return n to c
    }

    private fun folderSegments(folderHint: String?): List<String> =
        folderHint.orEmpty().split('/').map { it.trim() }.filter { it.isNotEmpty() }.asReversed()

    private fun normalizeTitle(text: String): String =
        text.trim().replace(SPACES, " ").lowercase()

    /** 按文件名 → ZIP 目录（从最内层向外）依次识别话号；都识别不到返回 null。 */
    fun parseNumber(source: Source): Pair<Long, Confidence>? {
        parseNumberFromText(source.displayName, Confidence.EXPLICIT)?.let { return it }
        for (seg in folderSegments(source.folderHint)) {
            parseNumberFromText(seg, Confidence.FOLDER)?.let { return it }
        }
        return null
    }

    private fun titleCandidates(source: Source): List<String> =
        listOf(stripImageExt(source.displayName)) + folderSegments(source.folderHint).map { stripImageExt(it) }

    fun match(
        chapters: List<Chapter>,
        sources: List<Source>,
        manual: Map<String, Long?> = emptyMap(),
    ): List<Result> {
        val byId = chapters.associateBy { it.id }
        val normalizedTitles = chapters.groupBy { normalizeTitle(it.title) }
        val byNumber = chapters.mapNotNull { ch -> ch.number?.let { it to ch } }.groupBy({ it.first }, { it.second })

        data class Draft(
            val source: Source,
            val parsedNumber: Long?,
            val confidence: Confidence?,
            val chapterId: Long?,
            val matched: Boolean,
            val message: String,
        )

        val drafts = sources.map { source ->
            if (manual.containsKey(source.key)) {
                val manualId = manual[source.key]
                if (manualId == null) {
                    return@map Draft(source, null, null, null, false, "已设为不指定（不会保存这一张）")
                }
                val ch = byId[manualId]
                if (ch == null) {
                    return@map Draft(source, null, null, null, false, "手动指定的章节已不存在，请重新选择")
                }
                return@map Draft(source, null, null, ch.id, true, "手动指定 → ${ch.title}")
            }

            val parsed = parseNumber(source)
            if (parsed != null) {
                val (number, confidence) = parsed
                val matches = byNumber[number].orEmpty()
                val how = when (confidence) {
                    Confidence.PURE_NUMBER -> "纯数字文件名第 $number 话"
                    Confidence.FOLDER -> "文件夹名第 $number 话"
                    else -> "第 $number 话"
                }
                when (matches.size) {
                    1 -> {
                        val ch = matches.single()
                        val msg = if (confidence == Confidence.FOLDER) "按${how}自动匹配 → ${ch.title}" else "自动匹配（$how）→ ${ch.title}"
                        Draft(source, number, confidence, ch.id, true, msg)
                    }
                    0 -> Draft(source, number, confidence, null, false, "本书没有编号为第 $number 话的章节，请手动选择")
                    else -> Draft(source, number, confidence, null, false, "本书有多个第 $number 话，请手动选择章节")
                }
            } else {
                var ambiguousTitle = false
                for (candidate in titleCandidates(source)) {
                    val normalized = normalizeTitle(candidate)
                    if (normalized.isEmpty()) continue
                    val sameTitle = normalizedTitles[normalized].orEmpty()
                    when (sameTitle.size) {
                        1 -> return@map Draft(source, null, Confidence.TITLE, sameTitle.single().id, true, "按章节名自动匹配 → ${sameTitle.single().title}")
                        0 -> Unit
                        else -> {
                            ambiguousTitle = true
                            break
                        }
                    }
                }
                Draft(
                    source,
                    null,
                    null,
                    null,
                    false,
                    if (ambiguousTitle) "章节名在本书中不唯一，请手动选择章节"
                    else "文件名 / 文件夹名未识别出话号或章节名，请手动选择",
                )
            }
        }

        // 统计每话被多少张图片指向：只有唯一一张指向时才算可保存，其余全部标冲突。
        val counts = drafts.filter { it.matched && it.chapterId != null }.groupingBy { it.chapterId!! }.eachCount()
        return drafts.map { d ->
            if (d.matched && d.chapterId != null && (counts[d.chapterId] ?: 0) > 1) {
                val title = byId[d.chapterId]?.title ?: "该话"
                Result(
                    key = d.source.key,
                    parsedNumber = d.parsedNumber,
                    confidence = d.confidence,
                    matchedChapterId = d.chapterId,
                    status = Status.DUPLICATE,
                    message = "多张图片都指向「$title」，请更换目标或移除多余图片",
                )
            } else {
                Result(
                    key = d.source.key,
                    parsedNumber = d.parsedNumber,
                    confidence = d.confidence,
                    matchedChapterId = d.chapterId,
                    status = if (d.matched) Status.MATCHED else Status.UNMATCHED,
                    message = d.message,
                )
            }
        }
    }
}