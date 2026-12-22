package com.mancang.shelf.util

/**
 * 批量导入（2.1）的纯规则：文件分类、章节编号与排序、压缩包路径安全与层级判断。
 * 不依赖 Android，便于 JVM 单元测试；实际的目录 / ZIP 读取在 ComicImporter 里。
 */
object ImportRules {
    val SUPPORTED_EXTS = setOf("jpg", "jpeg", "png", "webp")
    val UNSUPPORTED_IMAGE_EXTS = setOf("gif", "bmp", "heic", "heif", "avif", "tif", "tiff", "svg", "ico", "psd")
    val ARCHIVE_EXTS = setOf("zip", "cbz", "cbr", "rar", "7z", "tar", "gz", "bz2", "xz", "z01", "z02", "z03")
    private val IGNORABLE_NAMES = setOf("thumbs.db", "desktop.ini", ".nomedia", ".ds_store", "icon\r")

    enum class FileRole { IMAGE, COVER_CANDIDATE, DETAIL_CANDIDATE, DESCRIPTION, UNSUPPORTED_IMAGE, ARCHIVE, HIDDEN, IGNORE }

    fun extOf(name: String): String = name.substringAfterLast('.', "").lowercase()
    fun baseNameOf(name: String): String = if (name.contains('.')) name.substringBeforeLast('.') else name
    fun stripExt(name: String): String = baseNameOf(name)

    fun isHidden(name: String): Boolean = name.startsWith(".")
    fun isIgnorableSystem(name: String): Boolean = name.lowercase() in IGNORABLE_NAMES

    /** 只对「作品根目录」下的文件调用：区分封面候选 / 详情大图候选 / 简介 / 普通图片 / 不支持 / 忽略。 */
    fun classifyRootFile(name: String): FileRole {
        if (isHidden(name)) return FileRole.HIDDEN
        if (isIgnorableSystem(name)) return FileRole.IGNORE
        val ext = extOf(name)
        val base = baseNameOf(name).trim().lowercase()
        if (ext == "txt" && (base == "简介" || base == "description" || base == "desc")) return FileRole.DESCRIPTION
        if (ext in SUPPORTED_EXTS) {
            if (base == "封面" || base == "cover") return FileRole.COVER_CANDIDATE
            if (base == "详情图" || base == "详情" || base == "detail") return FileRole.DETAIL_CANDIDATE
            return FileRole.IMAGE
        }
        if (ext in UNSUPPORTED_IMAGE_EXTS) return FileRole.UNSUPPORTED_IMAGE
        if (ext in ARCHIVE_EXTS) return FileRole.ARCHIVE
        return FileRole.IGNORE
    }

    /** 章节文件夹 / 压缩包章节目录里的文件分类：只分图片、不支持的图片、嵌套压缩包、忽略。 */
    fun classifyChapterFile(name: String): FileRole {
        if (isHidden(name) || name.startsWith("__MACOSX")) return FileRole.HIDDEN
        if (isIgnorableSystem(name)) return FileRole.IGNORE
        val ext = extOf(name)
        if (ext in SUPPORTED_EXTS) return FileRole.IMAGE
        if (ext in UNSUPPORTED_IMAGE_EXTS) return FileRole.UNSUPPORTED_IMAGE
        if (ext in ARCHIVE_EXTS) return FileRole.ARCHIVE
        return FileRole.IGNORE
    }

    // ---------- 章节名 → 章节编号 ----------

    private val CN_DIGITS = mapOf(
        '零' to 0, '〇' to 0, '一' to 1, '二' to 2, '两' to 2, '三' to 3, '四' to 4,
        '五' to 5, '六' to 6, '七' to 7, '八' to 8, '九' to 9,
    )
    private val CHAPTER_PREFIX = Regex("^第\\s*([0-9]+|[零〇一二两三四五六七八九十百千]+)\\s*[话話章回集卷节節篇部]")
    private val LEADING_DIGITS = Regex("^([0-9]+)(?:[\\s._\\-、]|$)")
    private val ENGLISH_CH = Regex("^(?:ch(?:apter)?|chapter)[\\s._\\-]*([0-9]+)", RegexOption.IGNORE_CASE)

    /** 解析中文数字（支持到 9999，例如 十=10、十二=12、二十=20、一百零一=101）。非法返回 null。 */
    fun parseChineseNumber(text: String): Int? {
        if (text.isEmpty()) return null
        if (text.all { it.isDigit() }) return text.toIntOrNull()
        var total = 0
        var current = 0
        var sawAny = false
        for (ch in text) {
            val d = CN_DIGITS[ch]
            when {
                d != null -> { current = d; sawAny = true }
                ch == '十' -> { total += (if (current == 0) 1 else current) * 10; current = 0; sawAny = true }
                ch == '百' -> { total += (if (current == 0) 1 else current) * 100; current = 0; sawAny = true }
                ch == '千' -> { total += (if (current == 0) 1 else current) * 1000; current = 0; sawAny = true }
                else -> return null
            }
        }
        return if (sawAny) total + current else null
    }

    /**
     * 从章节名中识别可排序的章节编号：优先「第N话 / 第N章 / 第N回 / 第N集 / 第N卷」（阿拉伯或中文数字），
     * 其次「第N话 上」之类前面的「第N话」已匹配；再其次名字开头的阿拉伯数字（如 "01 xxx"）或 "Ch.12"。
     * 无法识别（序章、番外、后记等）返回 null（保留原名、排在已编号章节之后）。
     */
    fun chapterNumber(name: String): Int? {
        val trimmed = name.trim()
        CHAPTER_PREFIX.find(trimmed)?.groupValues?.getOrNull(1)?.let { token ->
            return token.toIntOrNull() ?: parseChineseNumber(token)
        }
        LEADING_DIGITS.find(trimmed)?.groupValues?.getOrNull(1)?.let { return it.toIntOrNull() }
        ENGLISH_CH.find(trimmed)?.groupValues?.getOrNull(1)?.let { return it.toIntOrNull() }
        return null
    }

    /** 章节文件夹 / 章节名排序：有编号的按编号升序在前，无编号的按自然顺序排在后面；编号相同按自然顺序。 */
    fun compareChapterNames(a: String, b: String): Int {
        val na = chapterNumber(a)
        val nb = chapterNumber(b)
        if (na != null && nb != null) {
            if (na != nb) return na.compareTo(nb)
            return NaturalOrder.compare(a, b)
        }
        if (na != null) return -1
        if (nb != null) return 1
        return NaturalOrder.compare(a, b)
    }

    /** 重复编号的章节名（例如「第二话」与「第2话」同时存在，或多个「番外」同名）：返回这些名字，供预览提示核对。 */
    fun duplicateChapterNames(names: List<String>): List<String> {
        val out = ArrayList<String>()
        val byNumber = names.mapNotNull { n -> chapterNumber(n)?.let { it to n } }.groupBy({ it.first }, { it.second })
        byNumber.values.filter { it.size > 1 }.forEach { out.addAll(it) }
        val byName = names.groupBy { it.trim() }.values.filter { it.size > 1 }
        byName.forEach { out.addAll(it) }
        return out.distinct()
    }

    // ---------- 压缩包 ----------

    /** 规范化 ZIP 条目路径：反斜杠转换、去掉空段；返回 null 表示路径不安全（绝对路径、盘符、..、NUL）。 */
    fun normalizeZipPath(raw: String): String? {
        if (raw.contains('\u0000')) return null
        val replaced = raw.replace('\\', '/')
        if (replaced.isBlank()) return null
        if (replaced.startsWith("/")) return null
        if (Regex("^[A-Za-z]:").containsMatchIn(replaced)) return null
        val parts = replaced.split('/').map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.any { it == ".." }) return null
        if (parts.isEmpty()) return null
        return parts.joinToString("/")
    }

    /** 压缩包里是否出现嵌套压缩包或分卷（例如 a.zip / b.z01 / c.rar）。 */
    fun isNestedArchive(name: String): Boolean {
        val n = name.lowercase()
        if (n.contains(".part") && (n.endsWith(".rar") || n.endsWith(".zip") || n.endsWith(".7z"))) return true
        return extOf(name) in ARCHIVE_EXTS
    }

    /** 统计夹在 ZIP 各条目路径里的层级：1 = 根目录文件，2 = 章节目录里的文件，>2 = 多层目录。 */
    fun depthOf(normalizedPath: String): Int = normalizedPath.count { it == '/' } + 1

    /**
     * 单话 ZIP 导入时统计包含图片的顶层文件夹名（根目录散图不计；隐藏目录与 __MACOSX 忽略）。
     * 结果超过 1 个说明压缩包里像是多话合集，单话导入应拒绝并提示走批量追加。
     */
    fun topLevelImageFolders(normalizedPaths: List<String>): List<String> =
        normalizedPaths.map { it.split('/') }
            .filter { parts -> parts.size >= 2 && parts.none { isHidden(it) || it == "__MACOSX" } }
            .map { it[0] }
            .distinct()
}