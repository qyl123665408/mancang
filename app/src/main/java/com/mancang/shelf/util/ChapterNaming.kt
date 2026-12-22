package com.mancang.shelf.util

/**
 * 中文话数命名：自动生成 "第一话"、"第十二话"、"第二十三话" 这样的默认章节标题，
 * 也能从默认标题里解析出数字，保证插入/删除章节后新加的话数不重复。
 */
object ChapterNaming {
    private const val DIGITS = "零一二三四五六七八九"
    private val DEFAULT_TITLE = Regex("^第([零一二三四五六七八九十百]+)话$")

    /** 把 1..999 转成中文数字（如 12 → 十二，105 → 一百零五）；超出范围退回阿拉伯数字。 */
    fun chineseNumber(n: Int): String {
        if (n <= 0) return n.toString()
        if (n > 999) return n.toString()
        if (n < 10) return DIGITS[n].toString()
        if (n < 20) {
            val ones = n % 10
            return "十" + if (ones == 0) "" else DIGITS[ones].toString()
        }
        if (n < 100) {
            val tens = n / 10
            val ones = n % 10
            return DIGITS[tens].toString() + "十" + if (ones == 0) "" else DIGITS[ones].toString()
        }
        val hundreds = n / 100
        val rem = n % 100
        val sb = StringBuilder()
        sb.append(DIGITS[hundreds]).append("百")
        if (rem == 0) return sb.toString()
        return when {
            rem < 10 -> sb.append("零").append(DIGITS[rem]).toString()
            rem < 20 -> sb.append("一").append(chineseNumber(rem)).toString()
            else -> sb.append(chineseNumber(rem)).toString()
        }
    }

    /** 默认章节标题：第 N 话。 */
    fun defaultTitle(number: Int): String = "第${chineseNumber(number)}话"

    /** 解析形如 "第十二话" 的默认标题，返回数字；不是默认标题则返回 null。 */
    fun parseDefaultNumber(title: String): Int? {
        val m = DEFAULT_TITLE.matchEntire(title.trim()) ?: return null
        return parseChineseNumber(m.groupValues[1])
    }

    fun parseChineseNumber(s: String): Int? {
        if (s.isEmpty()) return null
        var total = 0
        var current = 0
        var seenAny = false
        for (c in s) {
            val d = DIGITS.indexOf(c)
            when {
                d >= 0 -> {
                    current = d
                    seenAny = true
                }
                c == '十' -> {
                    total += (if (current == 0) 1 else current) * 10
                    current = 0
                    seenAny = true
                }
                c == '百' -> {
                    total += (if (current == 0) 1 else current) * 100
                    current = 0
                    seenAny = true
                }
                else -> return null
            }
        }
        if (!seenAny) return null
        return total + current
    }

    /**
     * 为下一次「添加话」生成默认标题：取已有默认标题的最大话数与当前章节数中的较大者 + 1，
     * 这样删掉中间几话后再添加也不会和现有话数重名。
     */
    fun nextDefaultTitle(existingTitles: Collection<String>): String {
        // 3.0：除默认「第N话」外，也识别带样式 / 副标题的明确编号（如「第09话 夜行」「第十二话·约定」），
        // 避免新加话与旧编号重复；仍保留「章节数兜底」的历史行为。
        val maxParsed = existingTitles.mapNotNull { title ->
            parseDefaultNumber(title) ?: ChapterNumbering.numberOrNull(title)?.takeIf { it in 1..Int.MAX_VALUE }?.toInt()
        }.maxOrNull() ?: 0
        val base = maxOf(maxParsed, existingTitles.size)
        val number = if (base < Int.MAX_VALUE) base + 1 else base
        return defaultTitle(number)
    }
}