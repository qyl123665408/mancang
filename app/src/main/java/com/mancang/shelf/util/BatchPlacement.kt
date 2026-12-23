package com.mancang.shelf.util

/**
 * 3.3 批量追加时按「目标章节序号（第几话）」编排新章节的纯规则：
 *  - 未指定目标序号的新章节沿用旧行为，按预览顺序追加到作品末尾；
 *  - [strict]=false（外部 V2 旧协议）时，指定目标序号 T 的新章节插入到第 T 话位置：原有带编号且序号 ≥ T 的章节依次顺延；
 *  - [strict]=true（3.6 应用内批量追加）时，不修改任何已有章节的编号：目标号已存在或本批重复直接报错，阻止写入；
 *    新章节只插入空位，已有无编号章节仍保持原名与相对位置；
 *  - 多个指定序号按从小到大依次插入，未指定序号的排在最后；
 *  - 目标作品的已有章节全部没有编号时，第 T 话位置按目录下标 T-1 计算（超过末尾则追加到末尾）；
 *  - 最终目录中章节序号必须唯一，新章节标题开头的编号必须与它指定/采用的序号一致。
 * 只做纯计算，不读写数据库；预览校验与提交事务使用同一份规则，避免两边结果不一致。
 */
object BatchPlacement {
    data class Existing(val id: Long, val title: String)

    data class Incoming(
        /** 调用方用于回指的稳定下标（例如本次导入列表中的下标） */
        val key: Int,
        val title: String,
        /** null 表示按原逻辑追加到末尾 */
        val targetNumber: Long? = null,
    )

    data class Renumbered(
        val id: Long,
        val oldTitle: String,
        val newTitle: String,
        val oldNumber: Long,
        val newNumber: Long,
    )

    data class FinalEntry(
        val existingId: Long?,
        val newKey: Int?,
        val title: String,
        val number: Long?,
    )

    data class NewPlacement(
        val key: Int,
        val title: String,
        val targetNumber: Long?,
        val finalNumber: Long?,
        /** 合并后的完整目录下标（0 起） */
        val finalIndex: Int,
    )

    data class Plan(
        /** 提交后的完整章节目录（已有章节 + 本次新章节） */
        val finalOrder: List<FinalEntry> = emptyList(),
        /** 需要改号的已有章节（按原目录顺序） */
        val existingRenumbers: List<Renumbered> = emptyList(),
        /** 本次每个新章节的落点 */
        val newPlacements: List<NewPlacement> = emptyList(),
        val errors: List<String> = emptyList(),
    ) {
        val hasTarget: Boolean get() = newPlacements.any { it.targetNumber != null }
    }

    /** 目标作品已有章节的编号样式（沿用首个带编号章节，否则用默认「第N话」）。 */
    fun styleFor(existing: List<Existing>): ChapterNumbering.TextStyle {
        val slots = existing.map { ChapterNumbering.ChapterSlot(it.id, it.title, 0) }
        return ChapterNumbering.styleForInsertion(slots, 0)
    }

    /**
     * 把话名改成指定序号：开头已有编号则只替换编号并保留副标题与补零格式；
     * 没有开头编号则按目标作品样式加上「第N话」前缀，原话名作为副标题；空话名只显示「第N话」。
     */
    fun retitleForTarget(currentTitle: String, targetNumber: Long, style: ChapterNumbering.TextStyle): String {
        if (targetNumber <= 0L) return currentTitle.trim()
        val trimmed = currentTitle.trim()
        val replaced = ChapterNumbering.replaceNumber(trimmed, targetNumber)
        if (replaced != null) return replaced.take(200)
        return ChapterNumbering.renderTitle(style, targetNumber, trimmed).take(200)
    }

    private class Node(
        val existingId: Long?,
        val newKey: Int?,
        val originalTitle: String,
        var currentTitle: String,
        val originalNumber: Long?,
        var currentNumber: Long?,
    ) {
        val isExisting: Boolean get() = existingId != null
    }

    fun plan(existing: List<Existing>, incoming: List<Incoming>, strict: Boolean = false): Plan {
        if (strict) return planStrict(existing, incoming)

        val errors = ArrayList<String>()
        val nodes = ArrayList<Node>()
        existing.forEach { e ->
            val n = ChapterNumbering.numberOrNull(e.title)
            nodes.add(Node(e.id, null, e.title, e.title, n, n))
        }

        val targets = incoming.filter { it.targetNumber != null }
        // 相同目标序号：报错且不重复插入
        targets.groupBy { it.targetNumber!! }.filter { it.value.size > 1 }.keys.sorted().forEach { num ->
            errors.add("多个新章节都指定了第${num}话位置，请为每一话设置不同的章节序号")
        }
        for (inc in incoming) {
            val t = inc.targetNumber ?: continue
            val label = inc.title.trim().ifBlank { "未命名章节" }
            if (t <= 0L) {
                errors.add("「$label」的目标章节序号必须是正整数")
                continue
            }
            val parsed = ChapterNumbering.parseTitle(inc.title.trim())
            if (parsed?.number != t) {
                errors.add("「$label」的话名编号与指定位置 第${t}话 不一致，请重新设置位置或修改话名")
            }
        }

        val hasNumberedExisting = existing.any { ChapterNumbering.numberOrNull(it.title) != null }
        val handledTargets = HashSet<Long>()
        val targetedSorted = targets.filter { it.targetNumber != null && it.targetNumber > 0L }.sortedBy { it.targetNumber }
        for (inc in targetedSorted) {
            val t = inc.targetNumber!!
            if (!handledTargets.add(t)) continue // 重复目标已在上面报错，只按第一个插入
            if (hasNumberedExisting) {
                // 已有带编号章节中当前序号 >= T 的全部顺延 1；先插入的新话不参加顺延
                for (n in nodes) {
                    if (!n.isExisting) continue
                    val cur = n.currentNumber ?: continue
                    if (cur >= t) {
                        val next = cur + 1L
                        n.currentNumber = next
                        n.currentTitle = ChapterNumbering.replaceNumber(n.originalTitle, next) ?: n.originalTitle
                    }
                }
                val node = Node(null, inc.key, inc.title, inc.title, t, t)
                val at = nodes.indexOfFirst { n -> n.isExisting && (n.currentNumber ?: Long.MIN_VALUE) > t }
                if (at >= 0) nodes.add(at, node) else nodes.add(node)
            } else {
                val node = Node(null, inc.key, inc.title, inc.title, t, t)
                val rawIndex = if (t <= 1L) 0L else t - 1L
                val at = rawIndex.coerceIn(0L, nodes.size.toLong()).toInt()
                nodes.add(at, node)
            }
        }
        // 未指定位置的按传入顺序追加到末尾
        for (inc in incoming.filter { it.targetNumber == null }) {
            val p = ChapterNumbering.numberOrNull(inc.title.trim())
            nodes.add(Node(null, inc.key, inc.title, inc.title, p, p))
        }

        // 最终目录序号唯一
        val numberGroups = nodes.filter { it.currentNumber != null }.groupBy { it.currentNumber!! }
        for ((num, group) in numberGroups.filter { it.value.size > 1 }.toSortedMap()) {
            val names = group.joinToString("」「") { it.currentTitle.trim().ifBlank { "未命名章节" } }
            errors.add("最终目录中第${num}话重复：「${names}」，请调整插入位置或修改话名")
        }
        // 最终目录不编号章节不能同名
        val dupUnnumbered = nodes.filter { it.currentNumber == null }
            .map { it.currentTitle.trim() }.filter { it.isNotEmpty() }
            .groupingBy { it }.eachCount().filter { it.value > 1 }.keys
        for (name in dupUnnumbered) {
            errors.add("最终目录中存在同名未编号章节「$name」，请修改话名或取消勾选")
        }

        val finalOrder = nodes.map { n ->
            FinalEntry(
                existingId = n.existingId,
                newKey = n.newKey,
                title = n.currentTitle,
                number = n.currentNumber,
            )
        }
        val renumbers = nodes.filter { it.isExisting && it.originalNumber != null && it.currentNumber != null && it.originalNumber != it.currentNumber }
            .map { n ->
                Renumbered(
                    id = n.existingId!!,
                    oldTitle = n.originalTitle,
                    newTitle = n.currentTitle,
                    oldNumber = n.originalNumber!!,
                    newNumber = n.currentNumber!!,
                )
            }
        val finalIndexByNewKey = HashMap<Int, Int>()
        nodes.forEachIndexed { index, n -> if (n.newKey != null) finalIndexByNewKey[n.newKey] = index }
        val placements = incoming.map { inc ->
            val idx = finalIndexByNewKey[inc.key] ?: -1
            NewPlacement(
                key = inc.key,
                title = nodes.firstOrNull { it.newKey == inc.key }?.currentTitle ?: inc.title,
                targetNumber = inc.targetNumber,
                finalNumber = nodes.firstOrNull { it.newKey == inc.key }?.currentNumber,
                finalIndex = idx,
            )
        }
        return Plan(
            finalOrder = finalOrder,
            existingRenumbers = renumbers,
            newPlacements = placements,
            errors = errors.distinct(),
        )
    }

    /**
     * 应用内批量追加的严格模式：
     *  - 不自动增加 / 修改已有章节号，也不覆盖已有章节；
     *  - 目标号已被有效章节占用，或本批多个新章节用了同一个目标号，直接报错；
     *  - 有编号的目标书按空位插入；没有编号的目标书仍保留旧的手动下标规则（T-1），但同样不改旧章节；
     *  - 未指定位置的按传入顺序追加到末尾。
     */
    private fun planStrict(existing: List<Existing>, incoming: List<Incoming>): Plan {
        val errors = ArrayList<String>()
        val nodes = ArrayList<Node>()
        existing.forEach { e ->
            val n = ChapterNumbering.numberOrNull(e.title)
            nodes.add(Node(e.id, null, e.title, e.title, n, n))
        }
        val existingNumbers = existing.map { ChapterNumbering.numberOrNull(it.title) }
        val hasNumberedExisting = existingNumbers.any { it != null }
        val invalidKeys = HashSet<Int>()

        val targets = incoming.filter { it.targetNumber != null }
        targets.groupBy { it.targetNumber!! }.filter { it.value.size > 1 }.toSortedMap().forEach { (num, group) ->
            val names = group.joinToString("、") { "「${it.title.trim().ifBlank { "未命名章节" }}」" }
            errors.add("多个新章节都指定了第${num}话位置（$names），请为每一话设置不同的章节序号")
            group.forEach { invalidKeys.add(it.key) }
        }

        for (inc in targets) {
            val t = inc.targetNumber!!
            val label = inc.title.trim().ifBlank { "未命名章节" }
            if (t <= 0L || t > 999_999L) {
                errors.add("「$label」的目标章节序号必须是 1～999999 的整数")
                invalidKeys.add(inc.key)
                continue
            }
            val parsed = ChapterNumbering.parseTitle(inc.title.trim())
            if (parsed?.number != t) {
                errors.add("「$label」的话名编号与指定位置 第${t}话 不一致，请重新设置位置或修改话名")
                invalidKeys.add(inc.key)
            }
            val existingIndex = existingNumbers.indexOf(t)
            if (existingIndex >= 0) {
                errors.add(
                    "第${t}话位置已存在：已有章节「${existing[existingIndex].title}」。不会自动调整已有章节编号，请修改本次位置或先调整已有章节",
                )
                invalidKeys.add(inc.key)
            }
        }

        val validTargets = targets.filter { it.key !in invalidKeys }.sortedBy { it.targetNumber }
        for (inc in validTargets) {
            val t = inc.targetNumber!!
            val node = Node(null, inc.key, inc.title, inc.title, t, t)
            if (hasNumberedExisting) {
                val at = nodes.indexOfFirst { n ->
                    n.isExisting && (n.currentNumber?.let { it > t } == true)
                }
                if (at >= 0) nodes.add(at, node) else nodes.add(node)
            } else {
                val rawIndex = if (t <= 1L) 0L else t - 1L
                nodes.add(rawIndex.coerceIn(0L, nodes.size.toLong()).toInt(), node)
            }
        }
        // 未指定位置的按传入顺序追加到末尾
        for (inc in incoming.filter { it.targetNumber == null }) {
            val p = ChapterNumbering.numberOrNull(inc.title.trim())
            nodes.add(Node(null, inc.key, inc.title, inc.title, p, p))
        }

        // 最终目录序号必须唯一；已有旧数据中的重复号也会被指出，避免继续扩大冲突
        val numberGroups = nodes.filter { it.currentNumber != null }.groupBy { it.currentNumber!! }
        for ((num, group) in numberGroups.filter { it.value.size > 1 }.toSortedMap()) {
            val names = group.joinToString("」「") { it.currentTitle.trim().ifBlank { "未命名章节" } }
            errors.add("最终目录中第${num}话重复：「${names}」，请调整插入位置或修改话名")
        }
        val dupUnnumbered = nodes.filter { it.currentNumber == null }
            .map { it.currentTitle.trim() }.filter { it.isNotEmpty() }
            .groupingBy { it }.eachCount().filter { it.value > 1 }.keys
        for (name in dupUnnumbered) {
            errors.add("最终目录中存在同名未编号章节「$name」，请修改话名或取消勾选")
        }

        val finalOrder = nodes.map { n ->
            FinalEntry(
                existingId = n.existingId,
                newKey = n.newKey,
                title = n.currentTitle,
                number = n.currentNumber,
            )
        }
        val finalIndexByNewKey = HashMap<Int, Int>()
        nodes.forEachIndexed { index, n -> if (n.newKey != null) finalIndexByNewKey[n.newKey] = index }
        val placements = incoming.map { inc ->
            val node = nodes.firstOrNull { it.newKey == inc.key }
            NewPlacement(
                key = inc.key,
                title = node?.currentTitle ?: inc.title,
                targetNumber = inc.targetNumber,
                finalNumber = node?.currentNumber,
                finalIndex = finalIndexByNewKey[inc.key] ?: -1,
            )
        }
        return Plan(
            finalOrder = finalOrder,
            existingRenumbers = emptyList(),
            newPlacements = placements,
            errors = errors.distinct(),
        )
    }
}
