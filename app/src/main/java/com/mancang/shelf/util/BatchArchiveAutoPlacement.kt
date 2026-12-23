package com.mancang.shelf.util

/**
 * 3.6 应用内批量追加：根据每个压缩包的文件名，为「该包只解析出一话」的章节自动给出目标话号。
 *
 * 规则：
 *  - 只使用系统文件选择器返回的压缩包显示名，不读取包内目录名来决定位置；
 *  - 一个压缩包在扫描结果里对应恰好 1 章时，才用 ChapterArchiveName 识别该包文件名；
 *  - 包内含多话、文件名无法明确识别、或同一个显示名重复出现时，不自动定位，留给预览页手动设置；
 *  - 目标作品没有任何可识别章节序号时返回空：不按目录下标猜位置；
 *  - 返回的 key 是 ScanResult.chapters 的下标。
 */
object BatchArchiveAutoPlacement {
    fun detect(
        archiveDisplayNames: List<String>,
        chapterArchiveIndices: List<Int>,
        targetHasNumberedChapter: Boolean,
    ): Map<Int, ChapterArchiveName.Parsed> {
        if (!targetHasNumberedChapter) return emptyMap()
        val chaptersByArchive = LinkedHashMap<Int, MutableList<Int>>()
        chapterArchiveIndices.forEachIndexed { chapterIndex, archiveIndex ->
            chaptersByArchive.getOrPut(archiveIndex) { ArrayList() }.add(chapterIndex)
        }
        val out = LinkedHashMap<Int, ChapterArchiveName.Parsed>()
        for ((archiveIndex, chapterIndices) in chaptersByArchive) {
            if (chapterIndices.size != 1) continue
            val displayName = archiveDisplayNames.getOrNull(archiveIndex)?.trim().orEmpty()
            if (displayName.isEmpty()) continue
            val parsed = ChapterArchiveName.parse(displayName)
            if (parsed.number != null) out[chapterIndices.single()] = parsed
        }
        return out
    }
}
