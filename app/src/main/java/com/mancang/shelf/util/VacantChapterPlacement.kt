package com.mancang.shelf.util

/**
 * 3.4 ZIP 一键定位的「严格空位插入」纯规则（独立于 BatchPlacement；外部 V2 仍用后者保持旧顺延协议）：
 *  - 只读有效章节（调用方只传入未删除章节，按当前目录顺序：sortOrder ASC, id ASC）；
 *  - 已有有效章节解析出的话号 == N → 冲突「位置已存在」，该包不进入写入集合，已有章节绝不被改号 / 覆盖；
 *  - N 未被占用 → 插入到第一个解析话号 > N 的有效章节之前；没有则插到所有有效章节之后；
 *  - 目录里没有编号的章节（序章 / 番外等）保持原位与原名；
 *  - 同一批里多个包话号相同（第05话与第五话）均视为冲突，不合并、不顺延；
 *  - 未定位（number == null）的包按传入顺序追加到末尾，话名保持原名；
 *  - 目标书没有任何可识别话号时，全部按未定位追加到末尾，不按目录下标猜位置；
 *  - 最终只调整已有章节的 sortOrder（0..n-1），不改旧章节标题 / 编号 / ID / 封面 / 进度。
 */
object VacantChapterPlacement {
    data class Existing(val id: Long, val title: String)

    data class Incoming(
        /** 调用方回指下标（本次已选包列表中的下标） */
        val key: Int,
        /** 解析出的话号；null 表示未定位 */
        val number: Long?,
        /** 预览中最终话名 */
        val title: String,
    )

    enum class ConflictReason { POSITION_EXISTS, DUPLICATE_IN_BATCH }

    data class Conflict(
        val key: Int,
        val number: Long,
        val reason: ConflictReason,
        /** 已占用位置的已有章节名（仅 POSITION_EXISTS） */
        val existingTitle: String? = null,
        /** 同批另一个冲突包的名称（仅 DUPLICATE_IN_BATCH） */
        val otherTitle: String? = null,
        /** 冲突说明（完整可读文案） */
        val message: String,
    )

    data class Entry(
        val existingId: Long? = null,
        val newKey: Int? = null,
        val title: String,
        val number: Long?,
        /** 提交后的目录下标，也就是新的 sortOrder */
        val finalIndex: Int,
    ) {
        val isExisting: Boolean get() = existingId != null
    }

    data class Placement(
        val key: Int,
        val number: Long?,
        val title: String,
        /** 定位项最终目录下标；未定位项为追加到的最终目录下标 */
        val finalIndex: Int,
        /** 定位插入点之前紧邻的已有章节下标（-1 表示目录最前） */
        val anchorExistingIndex: Int,
    )

    data class Plan(
        /** 写入的完整目录顺序（只包含未被冲突排除的新章节 + 全部已有章节） */
        val finalOrder: List<Entry> = emptyList(),
        /** 本次可写入的新章节（按最终目录顺序；不含冲突项） */
        val placements: List<Placement> = emptyList(),
        /** 位置冲突的包（不进入写入集合） */
        val conflicts: List<Conflict> = emptyList(),
        /** 其中要按末尾追加的未定位项 key */
        val unlocatedKeys: List<Int> = emptyList(),
        /** 目标书没有任何可识别章节序号（此时全部按未定位处理） */
        val targetHasNoNumberedChapter: Boolean = false,
        /** 提示信息（如目标书无编号说明） */
        val notices: List<String> = emptyList(),
        val errors: List<String> = emptyList(),
    ) {
        val hasConflicts: Boolean get() = conflicts.isNotEmpty()
        val existingSortOrders: Map<Long, Int> get() = finalOrder.mapNotNull { e -> e.existingId?.let { it to e.finalIndex } }.toMap()
        fun isConflict(key: Int): Boolean = conflicts.any { it.key == key }
    }

    fun plan(existing: List<Existing>, incoming: List<Incoming>): Plan {
        val errors = ArrayList<String>()
        val notices = ArrayList<String>()
        val existingNumbers = existing.map { ChapterNumbering.numberOrNull(it.title) }
        val hasNumberedExisting = existingNumbers.any { it != null }

        // 目标书无编号：不猜位置，全部按未定位处理
        if (!hasNumberedExisting && incoming.any { it.number != null }) {
            notices.add("目标作品没有可识别的章节序号，已选的包将按未定位顺序追加到末尾并保留原名；需要指定位置请改用「批量追加章节」。")
        }
        val effective: List<Incoming> = if (hasNumberedExisting) incoming else incoming.map { it.copy(number = null) }

        for (inc in effective) {
            val n = inc.number ?: continue
            if (n !in ChapterArchiveName.MIN_NUMBER..ChapterArchiveName.MAX_NUMBER) {
                errors.add("「${inc.title}」的话号 $n 无效，必须是 1～${ChapterArchiveName.MAX_NUMBER} 的整数")
            }
        }
        val located = effective.filter { it.number != null && it.number in ChapterArchiveName.MIN_NUMBER..ChapterArchiveName.MAX_NUMBER }

        val conflicts = ArrayList<Conflict>()
        val conflictKeys = HashSet<Int>()
        // 1) 与已有有效章节冲突
        for (inc in located) {
            val n = inc.number!!
            val idx = existingNumbers.indexOf(n)
            if (idx >= 0) {
                conflictKeys.add(inc.key)
                conflicts.add(
                    Conflict(
                        key = inc.key,
                        number = n,
                        reason = ConflictReason.POSITION_EXISTS,
                        existingTitle = existing[idx].title,
                        message = "第${n}话位置已存在：已有章节「${existing[idx].title}」，与压缩包「${inc.title}」冲突。请重命名压缩包或改用「批量追加章节」。",
                    )
                )
            }
        }
        // 2) 同批同话号：均冲突，不合并
        val batchGroups = located.groupBy { it.number!! }.filter { it.value.size > 1 }
        for ((n, group) in batchGroups.toSortedMap()) {
            for (inc in group) {
                if (inc.key in conflictKeys) continue // 已因「位置已存在」记录冲突，不再重复提示
                conflictKeys.add(inc.key)
                val others = group.filter { it.key != inc.key }.joinToString("、") { "「${it.title}」" }
                conflicts.add(
                    Conflict(
                        key = inc.key,
                        number = n,
                        reason = ConflictReason.DUPLICATE_IN_BATCH,
                        otherTitle = others,
                        message = "本批有多个压缩包都定位到第${n}话（${others}），无法同时放到同一位置。请移除其中一个或改用「批量追加章节」。",
                    )
                )
            }
        }
        conflicts.sortBy { it.key }

        val validLocated = located.filter { it.key !in conflictKeys }.sortedWith(compareBy<Incoming> { it.number!! }.thenBy { it.key })
        val validUnlocated = effective.filter { it.number == null }
        val unlocatedKeys = validUnlocated.map { it.key }

        val finalOrder = ArrayList<Entry>()
        val placements = ArrayList<Placement>()
        val pending = ArrayDeque<Incoming>()
        pending.addAll(validLocated)

        fun flushBefore(limit: Long?, existingIndex: Int) {
            while (pending.isNotEmpty() && (limit == null || pending.first().number!! < limit)) {
                val inc = pending.removeFirst()
                val idx = finalOrder.size
                finalOrder.add(Entry(newKey = inc.key, title = inc.title, number = inc.number, finalIndex = idx))
                placements.add(Placement(inc.key, inc.number, inc.title, idx, existingIndex - 1))
            }
        }

        existing.forEachIndexed { idx, ex ->
            val n = existingNumbers[idx]
            if (n != null) flushBefore(n, idx)
            finalOrder.add(Entry(existingId = ex.id, title = ex.title, number = n, finalIndex = finalOrder.size))
        }
        flushBefore(null, existing.size)
        for (inc in validUnlocated) {
            val idx = finalOrder.size
            finalOrder.add(Entry(newKey = inc.key, title = inc.title, number = null, finalIndex = idx))
            placements.add(Placement(inc.key, null, inc.title, idx, existing.size - 1))
        }
        placements.sortBy { it.finalIndex }

        return Plan(
            finalOrder = finalOrder,
            placements = placements,
            conflicts = conflicts,
            unlocatedKeys = unlocatedKeys,
            targetHasNoNumberedChapter = !hasNumberedExisting,
            notices = notices,
            errors = errors.distinct(),
        )
    }
}
