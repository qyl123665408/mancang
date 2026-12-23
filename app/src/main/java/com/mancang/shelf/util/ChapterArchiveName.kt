package com.mancang.shelf.util

/**
 * 3.4 ZIP 一键定位：只根据系统文件选择器返回的压缩包显示名识别话号（不读压缩包内部目录、不看内容）。
 *
 * 规则摘要：
 *  - 去掉 .zip / .cbz 后识别；
 *  - 高可信：`第5话 / 第5話 / 第5章 / 第5回 / 第5集`、中文数字、`Chapter 5 / Chapter05 / Ch.5 / Ch 5 / Episode 5 / EP05`（英文不区分大小写）；
 *  - 纯 1～3 位数字（005 / 5 / 003）为候选话号，UI 必须标注「由纯数字文件名推断」；
 *  - 卷/册/部/篇（第5卷、Vol.5 等）不是话号；范围（第5-6话、Ch.5-6、05-06）、小数（3.5话）、日期/年份（2026-12-22、2026）不定位；
 *  - 有唯一明确标记时只取它（`第2季 第3话`、`Vol.2 Ch.3` → 3）；多个不同明确话号视为歧义，不取第一个数字碰运气；
 *  - 全角数字/字母先做等价归一（只用于匹配，保留原文字下标），话号范围 1..999999。
 */
object ChapterArchiveName {
    const val MIN_NUMBER = 1L
    const val MAX_NUMBER = 999_999L

    enum class Confidence { EXPLICIT, PURE_NUMBER }

    data class Parsed(
        /** 去掉扩展名并 trim 后的原始文件名（保留原字符，用于未定位时作话名） */
        val baseName: String,
        /** 识别出的话号；null 表示未定位（含歧义） */
        val number: Long?,
        val confidence: Confidence? = null,
        /** 话号标记在原文件名中的结束下标（其后为副标题/标签）；纯数字候选为 baseName.length */
        val markerEnd: Int = 0,
        /** 存在多个不同明确话号标记，无法唯一判断 */
        val ambiguous: Boolean = false,
        val rawNumberToken: String? = null,
    ) {
        val located: Boolean get() = number != null
    }

    private const val CN_NUM = "[零〇一二两三四五六七八九十百千万亿]+"
    private val ZH_REGEX = Regex("第\\s*([0-9]+|$CN_NUM)\\s*(话|話|章|回|集)")
    private val EN_REGEX = Regex("(?i)(?<![A-Za-z])(chapter|ch\\.?|episode|ep\\.?)\\s*([0-9]{1,6})(?![0-9])")
    private val PURE_NUMBER = Regex("^[0-9]{1,3}$")
    private val RANGE_SUFFIX = Regex("^\\s*[-~～–—]\\s*[0-9]")
    private val DECIMAL_SUFFIX = Regex("^\\s*[.．]\\s*[0-9]")

    /** 仅去掉末尾的 .zip / .cbz（忽略大小写与首尾空白）。 */
    fun baseNameOf(displayName: String): String {
        val trimmed = displayName.trim()
        val lower = trimmed.lowercase()
        return when {
            lower.endsWith(".zip") -> trimmed.dropLast(4).trim()
            lower.endsWith(".cbz") -> trimmed.dropLast(4).trim()
            else -> trimmed
        }
    }

    /** 全角数字 / 字母 / 部分符号归一为半角，长度保持不变（与原文下标一一对应）。 */
    internal fun normalizeWidth(text: String): String {
        val sb = StringBuilder(text.length)
        for (c in text) {
            val mapped = when (c) {
                in '０'..'９' -> ('0' + (c - '０'))
                in 'Ａ'..'Ｚ' -> ('A' + (c - 'Ａ'))
                in 'ａ'..'ｚ' -> ('a' + (c - 'ａ'))
                '．' -> '.'
                '－' -> '-'
                '～' -> '~'
                else -> c
            }
            sb.append(mapped)
        }
        return sb.toString()
    }

    fun parse(displayName: String): Parsed {
        val base = baseNameOf(displayName)
        if (base.isEmpty()) return Parsed(base, null)
        val norm = normalizeWidth(base)

        data class Hit(val number: Long, val end: Int, val token: String)
        val hits = ArrayList<Hit>()

        for (m in ZH_REGEX.findAll(norm)) {
            val token = m.groupValues[1]
            val end = m.range.last + 1
            if (isRangeOrDecimal(norm, end)) continue
            val value = if (token.all { it in '0'..'9' }) token.toLongOrNull() else ChapterNumbering.parseChineseLong(token)
            if (value != null && value in MIN_NUMBER..MAX_NUMBER) hits.add(Hit(value, end, token))
        }
        for (m in EN_REGEX.findAll(norm)) {
            val token = m.groupValues[2]
            val end = m.range.last + 1
            if (isRangeOrDecimal(norm, end)) continue
            val value = token.toLongOrNull() ?: continue
            if (value in MIN_NUMBER..MAX_NUMBER) hits.add(Hit(value, end, token))
        }

        val distinct = hits.map { it.number }.distinct()
        if (distinct.size > 1) {
            return Parsed(base, null, ambiguous = true)
        }
        if (distinct.size == 1) {
            // 同一话号重复出现时取第一个标记作为前缀截断点
            val first = hits.first()
            return Parsed(base, first.number, Confidence.EXPLICIT, first.end, rawNumberToken = first.token)
        }

        // 没有明确标记：只接受整个文件名就是 1～3 位纯数字的候选
        val trimmedNorm = norm.trim()
        if (PURE_NUMBER.matches(trimmedNorm)) {
            val value = trimmedNorm.toLongOrNull()
            if (value != null && value in MIN_NUMBER..MAX_NUMBER) {
                return Parsed(base, value, Confidence.PURE_NUMBER, base.length, rawNumberToken = trimmedNorm)
            }
        }
        return Parsed(base, null)
    }

    private fun isRangeOrDecimal(norm: String, end: Int): Boolean {
        if (end >= norm.length) return false
        val tail = norm.substring(end)
        return RANGE_SUFFIX.containsMatchIn(tail) || DECIMAL_SUFFIX.containsMatchIn(tail)
    }

    /**
     * 3.4 最终话名：
     *  - 未识别话号 / 有歧义 / 目标书没有任何可识别章节序号 → 保留原文件名（去扩展名）作为话名；
     *  - 已识别且目标书有编号样式 → 目标样式的话号 + 原文件名话号标记之后的部分（去掉前导分隔符），
     *    标记前的书名 / 汉化组 / 方括号标签不进入新话名；纯数字候选不把数字重复写进副标题。
     */
    fun finalTitle(parsed: Parsed, targetStyle: ChapterNumbering.TextStyle?, targetHasNumberedChapter: Boolean): String {
        val number = parsed.number
        if (number == null || parsed.ambiguous || targetStyle == null || !targetHasNumberedChapter) return parsed.baseName.take(200)
        val suffix = parsed.baseName.substring(parsed.markerEnd.coerceIn(0, parsed.baseName.length))
        // 保留副标题与 [v2] 等标签，只把多余连续空白折成单空格
        val cleanSuffix = suffix.replace(Regex("\\s+"), " ").trim()
        return ChapterNumbering.renderTitle(targetStyle, number, cleanSuffix).take(200)
    }
}