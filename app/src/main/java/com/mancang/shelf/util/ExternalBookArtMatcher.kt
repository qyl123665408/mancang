package com.mancang.shelf.util

import com.mancang.shelf.util.BatchChapterCoverMatch.Chapter
import com.mancang.shelf.util.BatchChapterCoverMatch.Source
import com.mancang.shelf.util.BatchChapterCoverMatch.Status

/**
 * v3.52 外部 V4 章节缩略图匹配：
 *  - 未传 CHAPTER_NUMBERS：复用 [BatchChapterCoverMatch] 按文件名（话号 / 章节名）自动匹配；
 *  - 传了 CHAPTER_NUMBERS：按显式话号查找目标作品中编号唯一的章节；找不到或重号时给出明确原因；
 *  - 多张缩略图指向同一话时由 [BatchChapterCoverMatch] 统一标为 DUPLICATE，必须全部 MATCHED 才允许写入。
 */
object ExternalBookArtMatcher {
    data class Item(val key: String, val displayName: String)

    data class Match(
        val key: String,
        val displayName: String,
        val status: Status,
        val chapterId: Long?,
        val message: String,
    )

    fun match(
        chapters: List<Chapter>,
        items: List<Item>,
        numbers: List<Long>? = null,
    ): List<Match> {
        if (items.isEmpty()) return emptyList()
        if (numbers != null && numbers.size != items.size) {
            return items.map { item ->
                Match(item.key, item.displayName, Status.UNMATCHED, null, "CHAPTER_NUMBERS 数量与章节缩略图数量不一致")
            }
        }
        if (numbers == null) {
            val sources = items.map { Source(it.key, it.displayName, null) }
            val results = BatchChapterCoverMatch.match(chapters, sources).associateBy { it.key }
            return items.map { item ->
                val r = results.getValue(item.key)
                Match(item.key, item.displayName, r.status, r.matchedChapterId, r.message)
            }
        }

        val manual = HashMap<String, Long?>()
        val preErrors = HashMap<String, String>()
        val resolvedItems = ArrayList<Item>()
        val byNumber = chapters.mapNotNull { ch -> ch.number?.let { it to ch } }.groupBy({ it.first }, { it.second })
        items.forEachIndexed { index, item ->
            val num = numbers[index]
            val matches = byNumber[num].orEmpty()
            when (matches.size) {
                1 -> {
                    manual[item.key] = matches.single().id
                    resolvedItems.add(item)
                }
                0 -> preErrors[item.key] = "本章节作品没有编号为第 $num 话的章节，请核对 CHAPTER_NUMBERS"
                else -> preErrors[item.key] = "目标作品有多个第 $num 话，无法按 CHAPTER_NUMBERS 确定目标，请先在作品内消除重号"
            }
        }
        val resolvedResults = if (resolvedItems.isEmpty()) emptyMap() else {
            BatchChapterCoverMatch.match(
                chapters = chapters,
                sources = resolvedItems.map { Source(it.key, it.displayName, null) },
                manual = manual,
            ).associateBy { it.key }
        }
        return items.map { item ->
            val pre = preErrors[item.key]
            if (pre != null) {
                Match(item.key, item.displayName, Status.UNMATCHED, null, pre)
            } else {
                val r = resolvedResults.getValue(item.key)
                Match(item.key, item.displayName, r.status, r.matchedChapterId, r.message)
            }
        }
    }
}