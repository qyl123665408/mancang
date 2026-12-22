package com.mancang.shelf.util

/**
 * 3.0 章节编号与插入位置规则（纯 JVM，可单测）：
 *  - 识别标题开头的「第N话 / 第N話 / 第N章 / 第N回…」编号（阿拉伯数字、中文数字、补零、带副标题）；
 *  - 格式化新章节标题时沿用一个样式（中文 / 阿拉伯、单位、补零宽度）；
 *  - 按阅读目录顺序计算插入位置的可填范围与默认序号；
 *  - 同书唯一性校验（比较数字值，不受格式、单位、副标题影响）；
 *  - 单话压缩包的外壳目录识别与多话判断。
 */
object ChapterNumbering {
    enum class NumberStyle { ARABIC, CHINESE }

    data class TextStyle(
        val style: NumberStyle,
        val unit: String,
        /** 阿拉伯数字原样宽度（用于沿用补零格式，例如 02 → 宽度 2） */
        val width: Int = 0,
    )

    /** 标题开头的明确编号；[rest] 为编号与单位之后的原样内容（如 " 夜行 2026" / "·约定"）。 */
    data class ParsedTitle(
        val number: Long,
        val style: NumberStyle,
        val width: Int,
        val unit: String,
        val rest: String,
        val rawNumber: String,
        val matchStart: Int,
        val matchEnd: Int,
        val rawPrefix: String,
        val rawBetween: String,
    ) {
        /** 去掉前导分隔符后的副标题 */
        val subtitle: String get() = cleanSubtitle(rest)
        val textStyle: TextStyle get() = TextStyle(style, unit, width)
    }

    data class ChapterSlot(
        val id: Long,
        val title: String,
        val sortOrder: Int = 0,
    ) {
        val parsed: ParsedTitle? get() = parseTitle(title)
        val number: Long? get() = parsed?.number
    }

    sealed interface InsertPoint {
        data object AppendEnd : InsertPoint
        data class Before(val chapterId: Long) : InsertPoint
        data class After(val chapterId: Long) : InsertPoint
    }

    data class RangeInfo(
        val index: Int,
        val previousNumber: Long?,
        val nextNumber: Long?,
        val allowedMin: Long,
        val allowedMax: Long?,
        val defaultNumber: Long?,
        val hasAvailableNumber: Boolean,
        val reason: String?,
    ) {
        /** 范围提示文案（如「可填 3～9，留空默认 3」） */
        fun hint(style: TextStyle): String {
            if (!hasAvailableNumber) return reason ?: "此位置没有可用序号，请先手动修改已有章节序号或重选位置"
            val def = defaultNumber
            return when {
                allowedMax == null -> "请输入大于 ${allowedMin - 1} 的整数，留空默认 ${def ?: allowedMin}"
                allowedMin == allowedMax -> "请输入 $allowedMin，留空默认 ${def ?: allowedMin}"
                else -> "可填 $allowedMin～$allowedMax，留空默认 ${def ?: allowedMin}"
            }
        }

        fun rangeError(): String? {
            if (!hasAvailableNumber) return reason ?: "此位置没有可用序号，请先手动修改已有章节序号或重选位置"
            return when {
                allowedMax == null -> "请输入大于 ${allowedMin - 1} 的整数"
                allowedMin == allowedMax -> "请输入 $allowedMin"
                else -> "请输入 $allowedMin～$allowedMax 的整数"
            }
        }
    }

    private val TITLE_REGEX = Regex(
        "^(第\\s*)([0-9]+|[零〇一二两三四五六七八九十百千万亿]+)(\\s*)([话話章回集卷节節篇部])(.*)$"
    )
    private val SUBTITLE_SEPARATORS = Regex("^[\\s·•.．、:：\\-—–]+")
    private val CN_DIGITS = mapOf(
        '零' to 0, '〇' to 0, '一' to 1, '二' to 2, '两' to 2, '三' to 3, '四' to 4,
        '五' to 5, '六' to 6, '七' to 7, '八' to 8, '九' to 9,
    )
    private val CN_UNITS = mapOf('十' to 10L, '百' to 100L, '千' to 1000L)
    private val CN_SECTIONS = mapOf('万' to 10_000L, '亿' to 100_000_000L)

    fun defaultNewBookStyle(): TextStyle = TextStyle(NumberStyle.CHINESE, "话", 0)

    /** 去掉副标题前导的空白和分隔符（·、-、: 等），保留中间与尾部原样。 */
    fun cleanSubtitle(text: String): String = text.trim().replace(SUBTITLE_SEPARATORS, "").trim()

    fun parseTitle(title: String): ParsedTitle? {
        val m = TITLE_REGEX.matchEntire(title.trim()) ?: return null
        val rawNumber = m.groupValues[2]
        val style = if (rawNumber.all { it.isDigit() }) NumberStyle.ARABIC else NumberStyle.CHINESE
        val value = if (style == NumberStyle.ARABIC) {
            rawNumber.toLongOrNull() ?: return null
        } else {
            parseChineseLong(rawNumber) ?: return null
        }
        if (value <= 0L) return null
        // matchEntire 作用在 trim 后的字符串上；调用方需要原位置时（replaceNumber）使用原串匹配
        val numberRange = m.groups[2]?.range ?: return null
        return ParsedTitle(
            number = value,
            style = style,
            width = if (style == NumberStyle.ARABIC) rawNumber.length else 0,
            unit = m.groupValues[4],
            rest = m.groupValues[5],
            rawNumber = rawNumber,
            matchStart = 0,
            matchEnd = m.value.length,
            rawPrefix = m.groupValues[1],
            rawBetween = m.groupValues[3],
        ).also { /* numberRange 仅用于下面的 exact 解析 */ }
    }

    /** 在保留原字符串首尾空白的前提下解析，用于 replaceNumber 与原样回写。 */
    private fun parseTitleWithOffsets(title: String): ParsedTitle? {
        val base = title.trim()
        val p = parseTitle(base) ?: return null
        // TITLE_REGEX 的组 2 起始位置
        val m = TITLE_REGEX.matchEntire(base) ?: return null
        val r = m.groups[2]?.range ?: return null
        return p.copy(matchStart = r.first, matchEnd = r.last + 1)
    }

    fun numberOrNull(title: String): Long? = parseTitle(title)?.number

    /** 解析中文数字（支持 十百千万亿，避免溢出）；非法返回 null。 */
    fun parseChineseLong(text: String): Long? {
        if (text.isEmpty()) return null
        // 纯数字串按逐位拼接（例如 二零二六 → 2026）
        if (text.all { CN_DIGITS.containsKey(it) }) {
            var v = 0L
            for (c in text) {
                v = safeAdd(safeMul(v, 10L) ?: return null, (CN_DIGITS[c] ?: return null).toLong()) ?: return null
            }
            return v
        }
        var total = 0L
        var section = 0L
        var number = 0L
        var sawAny = false
        for (ch in text) {
            val d = CN_DIGITS[ch]
            when {
                d != null -> {
                    number = d.toLong()
                    sawAny = true
                }
                CN_UNITS[ch] != null -> {
                    val unit = CN_UNITS[ch]!!
                    val n = if (number == 0L) 1L else number
                    val part = safeMul(n, unit) ?: return null
                    section = safeAdd(section, part) ?: return null
                    number = 0L
                    sawAny = true
                }
                CN_SECTIONS[ch] != null -> {
                    val base = CN_SECTIONS[ch]!!
                    val part = if (number == 0L && section == 0L) base else safeMul(safeAdd(section, number) ?: return null, base) ?: return null
                    total = safeAdd(total, part) ?: return null
                    section = 0L
                    number = 0L
                    sawAny = true
                }
                else -> return null
            }
        }
        if (!sawAny) return null
        val result = safeAdd(total, safeAdd(section, number) ?: return null) ?: return null
        return result.takeIf { it > 0L }
    }

    /** 中文数字格式化（1 → 一，12 → 十二，10001 → 一万零一）；超出支持范围时回退阿拉伯数字。 */
    fun chineseNumber(n: Long): String {
        if (n <= 0L) return n.toString()
        if (n >= 1_0000_0000_0000L) return n.toString()
        val digits = "零一二三四五六七八九"
        fun below10000(v: Int): String {
            if (v == 0) return ""
            var x = v
            val sb = StringBuilder()
            val thousands = x / 1000; x %= 1000
            val hundreds = x / 100; x %= 100
            val tens = x / 10; x %= 10
            val ones = x
            if (thousands > 0) sb.append(digits[thousands]).append('千')
            if (hundreds > 0) {
                sb.append(digits[hundreds]).append('百')
            } else if (thousands > 0 && (tens > 0 || ones > 0)) {
                sb.append('零')
            }
            if (tens > 0) {
                if (tens == 1 && thousands == 0 && hundreds == 0) sb.append('十') else sb.append(digits[tens]).append('十')
            } else if ((thousands > 0 || hundreds > 0) && ones > 0) {
                sb.append('零')
            }
            if (ones > 0) sb.append(digits[ones])
            return sb.toString()
        }
        val yi = (n / 100_000_000L).toInt()
        val wan = ((n % 100_000_000L) / 10_000L).toInt()
        val rest = (n % 10_000L).toInt()
        val sb = StringBuilder()
        if (yi > 0) {
            sb.append(chineseNumber(yi.toLong())).append('亿')
            if (wan > 0) {
                // 亿后万位不足四位时补零
                if (wan < 1000) sb.append('零')
                sb.append(below10000(wan)).append('万')
            } else if (rest > 0) {
                sb.append('零')
            }
        } else if (wan > 0) {
            sb.append(below10000(wan)).append('万')
            if (rest > 0 && rest < 1000) sb.append('零')
        }
        if (rest > 0) sb.append(below10000(rest))
        return sb.toString()
    }

    fun formatNumber(style: TextStyle, number: Long): String = when (style.style) {
        NumberStyle.ARABIC -> {
            val s = number.toString()
            if (style.width > s.length) s.padStart(style.width, '0') else s
        }
        NumberStyle.CHINESE -> chineseNumber(number)
    }

    /** 生成最终章节标题：第{编号}{单位} + 可选空格副标题。 */
    fun renderTitle(style: TextStyle, number: Long, subtitle: String): String {
        val base = "第${formatNumber(style, number)}${style.unit}"
        val sub = cleanSubtitle(subtitle)
        return if (sub.isEmpty()) base else "$base $sub"
    }

    /** 只替换标题开头的明确编号，保留分隔符、副标题与补零宽度；没有明确编号返回 null。 */
    fun replaceNumber(title: String, newNumber: Long): String? {
        if (newNumber <= 0L) return null
        val leading = title.takeWhile { it == ' ' || it == '\t' }
        val base = title.trim()
        val m = TITLE_REGEX.matchEntire(base) ?: return null
        val token = m.groups[2] ?: return null
        val raw = token.value
        val newToken = if (raw.all { it.isDigit() }) {
            val s = newNumber.toString()
            if (raw.length > s.length) s.padStart(raw.length, '0') else s
        } else {
            chineseNumber(newNumber)
        }
        val replaced = base.substring(0, token.range.first) + newToken + base.substring(token.range.last + 1)
        return leading + replaced
    }

    /** 把章节标题拆成（副标题，编号或 null）。用于文件名/建议话名预填。 */
    fun splitSubtitleAndNumber(title: String): Pair<String, Long?> {
        val p = parseTitle(title)
        return if (p != null) p.subtitle to p.number else cleanSubtitle(title) to null
    }

    // ---------- 位置与范围 ----------

    /** 把插入点解析为完整阅读顺序中的下标（0..slots.size）；锚点章节不存在返回 null。 */
    fun resolveInsertIndex(slots: List<ChapterSlot>, point: InsertPoint): Int? = when (point) {
        is InsertPoint.AppendEnd -> slots.size
        is InsertPoint.Before -> slots.indexOfFirst { it.id == point.chapterId }.takeIf { it >= 0 }
        is InsertPoint.After -> slots.indexOfFirst { it.id == point.chapterId }.takeIf { it >= 0 }?.plus(1)
    }

    /**
     * 按插入位置计算可填范围与默认号：
     *  - 中间（两侧 A、B）：min+1 .. max-1，默认前一章 A+1；
     *  - 末尾：> 原末编号，默认原末编号+1；
     *  - 第一章之前：1 .. 首编号-1，默认 1；
     *  - 全书无编号：目录位置 index + 1；
     *  - 范围为空或默认号越界时 [RangeInfo.hasAvailableNumber] 为 false 或 default 本身需要再按范围校验。
     */
    fun computeRange(slots: List<ChapterSlot>, index: Int): RangeInfo {
        val idx = index.coerceIn(0, slots.size)
        val numbers = slots.map { it.number }
        val prevNum = (idx - 1 downTo 0).firstNotNullOfOrNull { numbers[it] }
        val nextNum = (idx until slots.size).firstNotNullOfOrNull { numbers[it] }
        val anyNumbered = numbers.any { it != null }
        if (!anyNumbered) {
            val def = idx.toLong() + 1L
            return RangeInfo(idx, null, null, 1L, null, def, true, null)
        }
        val def = if (prevNum != null) safeAdd(prevNum, 1L) else 1L
        if (prevNum == null && nextNum != null) {
            val max = safeSub(nextNum, 1L)
            if (max == null || max < 1L) {
                return RangeInfo(idx, prevNum, nextNum, 1L, max, def, false, NO_AVAILABLE_MSG)
            }
            return RangeInfo(idx, prevNum, nextNum, 1L, max, def, true, null)
        }
        if (nextNum == null && prevNum != null) {
            val min = safeAdd(prevNum, 1L)
            if (min == null) {
                return RangeInfo(idx, prevNum, nextNum, Long.MAX_VALUE, null, null, false, NO_AVAILABLE_MSG)
            }
            return RangeInfo(idx, prevNum, nextNum, min, null, def, true, null)
        }
        if (prevNum != null && nextNum != null) {
            val lo = minOf(prevNum, nextNum)
            val hi = maxOf(prevNum, nextNum)
            val minAllowed = safeAdd(lo, 1L)
            val maxAllowed = safeSub(hi, 1L)
            if (minAllowed == null || maxAllowed == null || minAllowed > maxAllowed) {
                return RangeInfo(idx, prevNum, nextNum, Long.MAX_VALUE, null, def, false, NO_AVAILABLE_MSG)
            }
            return RangeInfo(idx, prevNum, nextNum, minAllowed, maxAllowed, def, true, null)
        }
        // 不可达：anyNumbered 为 true 时至少有一侧有编号
        return RangeInfo(idx, prevNum, nextNum, 1L, null, def, true, null)
    }

    /** 校验手填或默认序号是否在范围内；返回 null 表示通过。 */
    fun validateNumberInRange(number: Long, range: RangeInfo): String? {
        if (number <= 0L) return "序号必须是正整数"
        if (!range.hasAvailableNumber) return range.reason ?: NO_AVAILABLE_MSG
        val max = range.allowedMax
        if (number < range.allowedMin || (max != null && number > max)) return range.rangeError()
        return null
    }

    /** 默认号是否可用（没有可用范围或默认号越界时返回原因）。 */
    fun validateDefaultNumber(range: RangeInfo): String? {
        if (!range.hasAvailableNumber) return range.reason ?: NO_AVAILABLE_MSG
        val def = range.defaultNumber ?: return NO_AVAILABLE_MSG
        val err = validateNumberInRange(def, range)
        return if (err != null) "默认序号 $def 不符合当前范围，请手动填写序号或重选位置" else null
    }

    /** 沿用原书格式：优先插入点之后首个带编号章节，其次之前最近带编号章节，最后新书默认样式。 */
    fun styleForInsertion(slots: List<ChapterSlot>, index: Int): TextStyle {
        val idx = index.coerceIn(0, slots.size)
        for (i in idx until slots.size) {
            slots[i].parsed?.let { return it.textStyle }
        }
        for (i in idx - 1 downTo 0) {
            slots[i].parsed?.let { return it.textStyle }
        }
        return defaultNewBookStyle()
    }

    /** 同一本书内按数字值查重；返回编号 → 章节标题列表（保留旧书库可能已有的重复）。 */
    fun numberGroups(slots: List<ChapterSlot>): Map<Long, List<ChapterSlot>> =
        slots.mapNotNull { s -> s.number?.let { it to s } }.groupBy({ it.first }, { it.second })

    fun firstDuplicateFor(number: Long, slots: List<ChapterSlot>, excludeId: Long? = null): ChapterSlot? =
        slots.firstOrNull { it.id != excludeId && it.number == number }

    fun duplicateMessage(number: Long, unit: String, existingTitle: String): String {
        val u = unit.ifBlank { "话" }
        return "第${number}${u}已存在「$existingTitle」"
    }

    /** 把草稿改号应用到目录（只替换开头明确编号，保留副标题）；改号只对可解析编号的章节生效。 */
    fun applyRenumbers(slots: List<ChapterSlot>, renumbers: Map<Long, Long>): List<ChapterSlot> =
        slots.map { slot ->
            val n = renumbers[slot.id]
            if (n == null) slot else slot.copy(title = replaceNumber(slot.title, n) ?: slot.title)
        }

    /** 校验一组修改后的章节编号是否互相重复；返回冲突消息列表。 */
    fun validateUniqueSlots(slots: List<ChapterSlot>, unit: String, excludeId: Long? = null): List<String> {
        val out = ArrayList<String>()
        val groups = numberGroups(slots.filter { it.id != excludeId })
        for ((number, list) in groups) {
            if (list.size > 1) {
                out.add(duplicateMessage(number, unit, list[1].title))
            }
        }
        return out.distinct()
    }

    const val NO_AVAILABLE_MSG = "此位置没有可用序号，请先手动修改已有章节序号或重选位置"

    private fun safeAdd(a: Long, b: Long): Long? {
        val r = a + b
        return if (((a xor r) and (b xor r)) < 0) null else r
    }

    private fun safeSub(a: Long, b: Long): Long? {
        val r = a - b
        return if (((a xor b) and (a xor r)) < 0) null else r
    }

    private fun safeMul(a: Long, b: Long): Long? {
        if (a == 0L || b == 0L) return 0L
        if (a > Long.MAX_VALUE / b) return null
        return a * b
    }

    // ---------- 单话压缩包布局 ----------

    data class ZipLayout(
        val sortedImagePaths: List<String>,
        /** 展开外层单目录后仍存在的含图顶层目录 */
        val imageFolders: List<String>,
        /** 被逐层跳过的外壳目录（从外到内） */
        val skippedShells: List<String>,
        val fatal: String? = null,
    )

    /**
     * 单话 ZIP 图片路径规则：
     *  - 逐层跳过「没有直接图片且只有一个有效子目录」的外壳目录（书名/第01话/… 合集也能识别出多话）；
     *  - 展开后若仍有多个含图顶层目录，禁止拼成一话并返回 fatal；
     *  - 根目录散图、单一图片目录、根散图 + 一个图片目录可作为一话；
     *  - 其余按完整相对路径自然排序，返回原始（未裁剪）路径顺序。
     */
    fun analyzeSingleChapterZip(normalizedImagePaths: List<String>): ZipLayout {
        if (normalizedImagePaths.isEmpty()) return ZipLayout(emptyList(), emptyList(), emptyList())
        data class Item(val original: String, var segs: List<String>)
        var items = normalizedImagePaths.map { Item(it, it.split('/')) }
        val shells = ArrayList<String>()
        var guard = 0
        while (guard++ < 32) {
            val direct = items.any { it.segs.size <= 1 }
            val subdirs = items.filter { it.segs.size > 1 }.map { it.segs[0] }.distinct()
            if (!direct && subdirs.size == 1) {
                val shell = subdirs[0]
                shells.add(shell)
                items = items.map { Item(it.original, it.segs.drop(1)) }
            } else break
        }
        val folders = items.filter { it.segs.size > 1 }.map { it.segs[0] }.distinct()
        if (folders.size > 1) {
            val shown = folders.take(5).joinToString("、") + if (folders.size > 5) " 等" else ""
            return ZipLayout(
                sortedImagePaths = emptyList(),
                imageFolders = folders,
                skippedShells = shells,
                fatal = "这个压缩包看起来包含多话（识别到目录：$shown）。本次只接收一话，请改用应用内的「批量导入」或作品详情的「批量追加章节」。",
            )
        }
        val indexed = items.withIndex().sortedWith { a, b ->
            NaturalOrder.compare(a.value.segs.joinToString("/"), b.value.segs.joinToString("/"))
        }.map { it.value.original }
        return ZipLayout(sortedImagePaths = indexed, imageFolders = folders, skippedShells = shells)
    }
}