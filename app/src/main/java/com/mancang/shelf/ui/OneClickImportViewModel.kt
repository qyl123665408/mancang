package com.mancang.shelf.ui

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mancang.shelf.data.ChapterCheck
import com.mancang.shelf.data.ComicImporter
import com.mancang.shelf.data.ImportCommitResult
import com.mancang.shelf.data.ImportJob
import com.mancang.shelf.data.ImportJobChapter
import com.mancang.shelf.data.ImportJobPage
import com.mancang.shelf.data.ImportPlanInput
import com.mancang.shelf.data.ImportProgress
import com.mancang.shelf.data.LibraryRepository
import com.mancang.shelf.data.PlacementSnapshotEntry
import com.mancang.shelf.data.ScanChapter
import com.mancang.shelf.data.ScanResult
import com.mancang.shelf.util.BatchPlacement
import com.mancang.shelf.util.ChapterArchiveName
import com.mancang.shelf.util.ChapterNumbering
import com.mancang.shelf.util.VacantChapterPlacement
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 3.4：ZIP 一键定位预览里的一行（默认一个压缩包一行）。 */
data class OneClickRow(
    val key: Int,
    val displayName: String,
    val pageCount: Int,
    val chapterCount: Int,
    /** 从文件名解析出的原始话号（未定位 / 歧义为 null） */
    val parsedNumber: Long?,
    val parsedAmbiguous: Boolean,
    val confidence: ChapterArchiveName.Confidence?,
    /** 目标书有编号风格时实际用于定位的话号；未定位为 null */
    val effectiveNumber: Long?,
    val finalTitle: String,
    /** 未定位：按末尾追加（含纯数字? 不算；无编号目标书 / 无话号文件名） */
    val unlocated: Boolean,
    val targetHasNumberedChapter: Boolean,
    val contentDuplicateOf: String?,
    val conflict: VacantChapterPlacement.Conflict?,
    /** 多话包 / 不可用 / 同名未编号章节冲突等无法自动定位的原因 */
    val blockedReason: String?,
    /** 最终目录下标（仅可写入行） */
    val finalIndex: Int?,
) {
    val confidenceLabel: String?
        get() = when {
            parsedNumber == null -> null
            confidence == ChapterArchiveName.Confidence.PURE_NUMBER -> "由纯数字文件名推断，请确认"
            confidence == ChapterArchiveName.Confidence.EXPLICIT -> "由文件名明确话号识别"
            else -> null
        }
    val needsAction: Boolean get() = conflict != null || blockedReason != null
}

data class OneClickPreview(
    val targetComicId: Long,
    val targetTitle: String,
    val uris: List<Uri>,
    val scan: ScanResult,
    val existing: List<ExistingChapter>,
    val rows: List<OneClickRow>,
    val plan: VacantChapterPlacement.Plan,
    val removedCount: Int,
    val targetHasNumberedChapter: Boolean,
    val canImport: Boolean,
    val workingCount: Int,
    val skippedDuplicateCount: Int,
) {
    val actionNeededCount: Int get() = rows.count { it.needsAction }
    val conflictCount: Int get() = rows.count { it.conflict != null || (it.blockedReason != null && it.blockedReason.startsWith("这个压缩包包含多话")) }
    val notes: List<String>
        get() = buildList {
            addAll(plan.notices)
            if (!targetHasNumberedChapter) {
                add("目标作品没有可识别的章节序号，所选压缩包按未定位处理，追加到末尾并保留原名；需要指定位置请改用「批量追加章节」。")
            } else if (rows.any { it.effectiveNumber == null && it.blockedReason == null && it.contentDuplicateOf == null }) {
                add("未识别话号的压缩包按「追加到末尾」处理并保留原名。")
            }
            rows.filter { it.contentDuplicateOf != null }.forEach { r ->
                add("「${r.displayName}」与现有「${r.contentDuplicateOf}」内容完全相同，将自动跳过。")
            }
        }
}

sealed interface OneClickStage {
    data object Idle : OneClickStage
    /** 已选好压缩包，等待选择唯一目标作品（来自「全部漫画」入口） */
    data class SelectComic(val uris: List<Uri>) : OneClickStage
    data class Scanning(val message: String) : OneClickStage
    data class Preview(val preview: OneClickPreview) : OneClickStage
    data class Working(val message: String, val progress: Float?) : OneClickStage
    data class Done(val result: ImportCommitResult) : OneClickStage
    data class Failed(val message: String, val hasJob: Boolean) : OneClickStage
}

/** 选择目标作品页需要的轻量信息（有效漫画 + 话数 + 最近一话）。 */
data class OneClickComicOption(
    val id: Long,
    val title: String,
    val chapterCount: Int,
    val latestChapter: String?,
    /** 封面文件绝对路径：书架封面优先，否则第一张有效页缩略图 / 原图 */
    val coverPath: String? = null,
)

private data class Item(
    val key: Int,
    val displayName: String,
    val baseName: String,
    val parsed: ChapterArchiveName.Parsed,
    val chapterIndex: Int?,
    val chapter: ScanChapter?,
    val chapterCount: Int,
    val pageCount: Int,
    val finalTitle: String,
    val effectiveNumber: Long?,
    val contentDuplicateOf: String?,
    val blockedReason: String?,
)

/**
 * 3.4 ZIP 一键定位状态机：
 *  选择压缩包(1..200) → [选择唯一目标作品] → scanZipMultiple 扫描 → 文件名话号识别 → 严格空位规划预览
 *  → 移除冲突 / 重新选择 / 改用批量追加 → 创建任务(stageJob) → 单事务提交(commitJob 严格空位分支) → 结果。
 * 不改动旧 ImportViewModel 的任何批量追加流程；任务 JSON 通过 placementStrategy="vacant" 与本流程绑定。
 */
class OneClickImportViewModel(
    private val repo: LibraryRepository,
    private val importer: ComicImporter,
) : ViewModel() {
    var stage by mutableStateOf<OneClickStage>(OneClickStage.Idle); private set
    var activeJobId by mutableStateOf<String?>(null); private set
    private var workJob: Job? = null
    private var scanJob: Job? = null
    private var items: List<Item> = emptyList()
    private var removedKeys: Set<Int> = emptySet()
    private var targetHasNumbered: Boolean = false
    private var existingSnapshot: List<ExistingChapter> = emptyList()

    /** 全部漫画入口：选完压缩包先进入目标作品选择。 */
    fun startSelecting(uris: List<Uri>) {
        resetInternal(discardScan = false)
        if (uris.isEmpty()) return
        stage = OneClickStage.SelectComic(uris)
    }

    fun discardAndIdle() {
        resetInternal(discardScan = true)
        stage = OneClickStage.Idle
    }

    private fun resetInternal(discardScan: Boolean) {
        scanJob?.cancel(); scanJob = null
        if (discardScan) (stage as? OneClickStage.Preview)?.preview?.scan?.let { importer.discardScan(it) }
        if (workJob?.isActive != true) workJob = null
        items = emptyList()
        removedKeys = emptySet()
        targetHasNumbered = false
        existingSnapshot = emptyList()
        if (stage !is OneClickStage.Working) activeJobId = null
    }

    /** 加载可选目标作品（只列有效漫画：封面/书名/话数/最近一话）。 */
    suspend fun loadComicOptions(): List<OneClickComicOption> = withContext(Dispatchers.IO) {
        runCatching {
            repo.db.comicDao().getActive().map { c ->
                val chapters = repo.db.chapterDao().getActive(c.id)
                var latest: String? = null
                var firstPage: String? = null
                for (ch in chapters) {
                    val pages = repo.db.pageDao().getActive(ch.id)
                    if (pages.isNotEmpty()) {
                        if (firstPage == null) firstPage = pages.first().fileName
                        latest = ch.title
                    }
                }
                val cover = runCatching {
                    c.coverFileName?.takeIf { it.isNotBlank() }?.let { repo.imageStore.coverFile(it) }?.takeIf { it.length() > 0 }
                        ?: firstPage?.let { fn ->
                            repo.imageStore.thumbFile(fn).takeIf { it.length() > 0 } ?: repo.imageStore.pageFile(fn).takeIf { it.length() > 0 }
                        }
                }.getOrNull()
                OneClickComicOption(c.id, c.title, chapters.size, latest ?: chapters.lastOrNull()?.title, cover?.absolutePath)
            }
        }.getOrElse { emptyList() }
    }

    fun scanFor(comicId: Long, uris: List<Uri>) {
        if (workJob?.isActive == true) return
        val oldScan = (stage as? OneClickStage.Preview)?.preview?.scan
        if (oldScan != null) importer.discardScan(oldScan)
        items = emptyList()
        removedKeys = emptySet()
        scanJob?.cancel()
        stage = OneClickStage.Scanning("正在扫描 ${uris.size} 个压缩包并按文件名识别话号…")
        scanJob = viewModelScope.launch {
            try {
                val (comic, existing, scan, checks) = withContext(Dispatchers.IO) {
                    val comic = repo.getComic(comicId)
                    if (comic == null) throw IllegalStateException("目标作品不存在或已被删除")
                    val existing = repo.listChapters(comicId).map { ExistingChapter(it.id, it.title, it.sortOrder) }
                    if (uris.size > 200) throw IllegalStateException("一次最多选择 200 个压缩包，请分批导入")
                    val scan = importer.scanZipMultiple(uris)
                    if (scan.fatal != null) throw IllegalStateException(scan.fatal)
                    val checks = runCatching { importer.analyzeAppend(scan, comicId, scan.chapters) }
                        .getOrElse { scan.chapters.map { ChapterCheck() } }
                    Quad(comic.title, existing, scan, checks)
                }
                val hasNumbered = existing.any { ChapterNumbering.numberOrNull(it.title) != null }
                val style = if (hasNumbered) BatchPlacement.styleFor(existing.map { BatchPlacement.Existing(it.id, it.title) }) else null
                val archiveTotal = maxOf(scan.archiveDisplayNames.size, scan.archives.size, 1)
                val byArchive = LinkedHashMap<Int, MutableList<Int>>()
                scan.chapters.forEachIndexed { idx, ch ->
                    val ai = ch.pages.firstOrNull()?.archiveIndex ?: 0
                    byArchive.getOrPut(ai) { ArrayList() }.add(idx)
                }
                val built = (0 until archiveTotal).map { ai ->
                    val displayName = scan.archiveDisplayNames.getOrNull(ai) ?: scan.sourceName.ifBlank { "压缩包 ${ai + 1}" }
                    val baseName = ChapterArchiveName.baseNameOf(displayName)
                    val parsed = ChapterArchiveName.parse(displayName)
                    val idxs = byArchive[ai].orEmpty()
                    val chapterIdx = idxs.singleOrNull()
                    val chapter = chapterIdx?.let { scan.chapters.getOrNull(it) }
                    val validCount = chapter?.validPages?.size ?: 0
                    val check = chapterIdx?.let { checks.getOrNull(it) }
                    val finalTitle = if (idxs.size == 1) {
                        ChapterArchiveName.finalTitle(parsed, style, hasNumbered)
                    } else parsed.baseName
                    var blocked: String? = when {
                        idxs.isEmpty() -> "压缩包里没有可导入的章节"
                        idxs.size > 1 -> "这个压缩包包含多话，无法一键定位"
                        chapter == null || validCount == 0 -> "压缩包里没有可用图片"
                        else -> null
                    }
                    if (blocked == null && finalTitle.trim().isEmpty()) blocked = "无法生成章节名称"
                    if (blocked == null && hasNumbered && check != null && check.sameNameConflict && check.existingSameName == finalTitle.trim()) {
                        blocked = "已有同名未编号章节「${finalTitle.trim()}」但内容不同"
                    }
                    val effectiveNumber = if (hasNumbered && blocked == null && idxs.size == 1) parsed.number else null
                    Item(
                        key = ai,
                        displayName = displayName,
                        baseName = baseName,
                        parsed = parsed,
                        chapterIndex = chapterIdx,
                        chapter = chapter,
                        chapterCount = idxs.size,
                        pageCount = validCount,
                        finalTitle = finalTitle,
                        effectiveNumber = effectiveNumber,
                        contentDuplicateOf = check?.contentDuplicateOf,
                        blockedReason = blocked,
                    )
                }
                items = built
                removedKeys = emptySet()
                targetHasNumbered = hasNumbered
                existingSnapshot = existing
                val first = recompute(comicId, comic, uris, scan)
                stage = OneClickStage.Preview(first)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                stage = OneClickStage.Failed(e.message?.takeIf { it.isNotBlank() } ?: "扫描失败：无法读取所选压缩包", false)
            }
        }
    }

    private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

    private fun recompute(comicId: Long, targetTitle: String, uris: List<Uri>, scan: ScanResult): OneClickPreview {
        val visibleItems = items.filter { it.key !in removedKeys }
        val eligible = visibleItems.filter {
            it.blockedReason == null && it.contentDuplicateOf == null && it.chapter != null &&
                it.chapterCount == 1 && it.chapter.validPages.isNotEmpty()
        }
        val incoming = eligible.map { VacantChapterPlacement.Incoming(it.key, it.effectiveNumber, it.finalTitle.trim()) }
        val plan = VacantChapterPlacement.plan(
            existingSnapshot.map { VacantChapterPlacement.Existing(it.id, it.title) },
            incoming,
        )
        val conflictByKey = plan.conflicts.associateBy { it.key }
        val placementByKey = plan.placements.associateBy { it.key }
        val rows = visibleItems.map { it ->
            OneClickRow(
                key = it.key,
                displayName = it.displayName,
                pageCount = it.pageCount,
                chapterCount = it.chapterCount,
                parsedNumber = it.parsed.number,
                parsedAmbiguous = it.parsed.ambiguous,
                confidence = it.parsed.confidence,
                effectiveNumber = it.effectiveNumber,
                finalTitle = it.finalTitle,
                unlocated = it.effectiveNumber == null,
                targetHasNumberedChapter = targetHasNumbered,
                contentDuplicateOf = it.contentDuplicateOf,
                conflict = conflictByKey[it.key],
                blockedReason = if (it.contentDuplicateOf != null) null else it.blockedReason,
                finalIndex = placementByKey[it.key]?.finalIndex,
            )
        }
        val actionable = rows.count { it.needsAction }
        val working = rows.count { !it.needsAction && it.contentDuplicateOf == null }
        val dupCount = rows.count { it.contentDuplicateOf != null }
        val canImport = rows.isNotEmpty() && actionable == 0 && plan.errors.isEmpty() && working > 0
        return OneClickPreview(
            targetComicId = comicId,
            targetTitle = targetTitle,
            uris = uris,
            scan = scan,
            existing = existingSnapshot,
            rows = rows,
            plan = plan,
            removedCount = removedKeys.size,
            targetHasNumberedChapter = targetHasNumbered,
            canImport = canImport,
            workingCount = working,
            skippedDuplicateCount = dupCount,
        )
    }

    /** 移除一个需要处理的项（冲突 / 多话包 / 同名等）；移除后其余项按当前目录重新规划。 */
    fun removeItem(key: Int) {
        val cur = (stage as? OneClickStage.Preview)?.preview ?: return
        removedKeys = removedKeys + key
        stage = OneClickStage.Preview(recompute(cur.targetComicId, cur.targetTitle, cur.uris, cur.scan))
    }

    fun continueActiveJob() {
        val jobId = activeJobId ?: return
        if (workJob?.isActive == true) return
        workJob = viewModelScope.launch { runJob(jobId) }
    }

    fun discardActiveJob() {
        val id = activeJobId ?: return
        workJob?.cancel(); workJob = null
        viewModelScope.launch {
            runCatching { importer.discardJob(id) }
            activeJobId = null
            stage = OneClickStage.Idle
        }
    }

    /** 预览页点「导入」：只写入当前无冲突 / 无阻塞的行。 */
    fun startImport() {
        val p = (stage as? OneClickStage.Preview)?.preview ?: return
        if (workJob?.isActive == true) return
        if (!p.canImport) return
        // 与旧批量追加一致：内容重复的包直接跳过、不进入写入集合，只在 preSkippedDuplicates 里计数
        val workingRows = p.rows.filter { !it.needsAction && it.contentDuplicateOf == null }
        val chapters = workingRows.mapNotNull { row ->
            val item = items.firstOrNull { it.key == row.key } ?: return@mapNotNull null
            val ch = item.chapter ?: return@mapNotNull null
            val ordered = ch.validPages
            if (ordered.isEmpty()) return@mapNotNull null
            ImportJobChapter(
                title = row.finalTitle.trim().ifEmpty { "未命名章节" },
                pages = ordered.map { pg ->
                    ImportJobPage(pg.sourceId, pg.name, pg.ext, pg.size, pg.width, pg.height, pg.archiveIndex)
                },
                targetNumber = null,
                sourceNumber = row.effectiveNumber,
                sourceNumberConfidence = when (row.confidence) {
                    ChapterArchiveName.Confidence.EXPLICIT -> ImportJob.CONFIDENCE_EXPLICIT
                    ChapterArchiveName.Confidence.PURE_NUMBER -> ImportJob.CONFIDENCE_PURE_NUMBER
                    null -> null
                },
                sourceName = row.displayName,
            )
        }
        if (chapters.isEmpty()) {
            // 所选包全部与现有章节内容相同：和旧流程一样直接按成功结束，不创建空任务
            if (p.skippedDuplicateCount > 0) {
                resetInternal(discardScan = true)
                stage = OneClickStage.Done(
                    ImportCommitResult(
                        comicId = p.targetComicId,
                        newChapters = 0,
                        newPages = 0,
                        skippedDuplicates = p.skippedDuplicateCount,
                        notes = listOf(
                            "已按 ZIP 一键定位核对《${p.targetTitle}》（所选章节无新增）",
                            "本次没有新增章节：所选章节均与现有章节内容完全相同，已全部跳过",
                        ),
                    )
                )
            }
            return
        }
        val snapshot = p.existing.map { PlacementSnapshotEntry(it.id, it.title, it.sortOrder) }
        val input = ImportPlanInput(
            mode = ImportJob.MODE_APPEND,
            comicId = p.targetComicId,
            title = p.targetTitle,
            description = "",
            shelfCopy = true,
            chapters = chapters,
            preSkippedDuplicates = p.skippedDuplicateCount,
            placementSnapshot = snapshot,
            placementStrategy = ImportJob.STRATEGY_VACANT,
        )
        workJob = viewModelScope.launch {
            stage = OneClickStage.Working("正在创建导入任务…", 0f)
            try {
                val jobId = importer.createJob(p.scan, input)
                activeJobId = jobId
                runJob(jobId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                stage = OneClickStage.Failed(e.message?.takeIf { it.isNotBlank() } ?: "导入失败：未知错误", activeJobId != null)
            }
        }
    }

    /**
     * 3.5 外部 V3：预览里所有剩余候选都与现有章节内容完全相同（无可写入项且无待处理冲突）时，
     * 由用户点「完成（全部重复）」直接给出 Done（skippedDuplicates = 重复数），不创建空任务；
     * 应用内入口不使用该按钮（仍由返回离开）。
     */
    fun completeAllDuplicates(): Boolean {
        val p = (stage as? OneClickStage.Preview)?.preview ?: return false
        if (workJob?.isActive == true) return false
        if (p.actionNeededCount != 0 || p.plan.errors.isNotEmpty() || p.workingCount != 0 || p.skippedDuplicateCount <= 0) return false
        val result = ImportCommitResult(
            comicId = p.targetComicId,
            newChapters = 0,
            newPages = 0,
            skippedDuplicates = p.skippedDuplicateCount,
            notes = listOf(
                "已按 ZIP 一键定位核对《${p.targetTitle}》（所选章节无新增）",
                "本次没有新增章节：所选章节均与现有章节内容完全相同，已全部跳过",
            ),
        )
        resetInternal(discardScan = true)
        stage = OneClickStage.Done(result)
        return true
    }

    private suspend fun runJob(jobId: String) {
        try {
            importer.stageJob(jobId) { prog ->
                when (prog) {
                    is ImportProgress.Staging -> {
                        val itemFrac = if (prog.pageTotal > 0) prog.pageDone.toFloat() / prog.pageTotal * 0.5f else 0f
                        val total = (prog.chapterIndex + itemFrac) / prog.chapterCount.coerceAtLeast(1)
                        stage = OneClickStage.Working(
                            "正在暂存第 ${prog.chapterIndex + 1} / ${prog.chapterCount} 话「${prog.chapterTitle}」：${prog.pageDone} / ${prog.pageTotal} 张",
                            (total * 0.8f).coerceIn(0f, 0.8f),
                        )
                    }
                    is ImportProgress.Committing -> stage = OneClickStage.Working(prog.message, 0.85f)
                }
            }
            stage = OneClickStage.Working("正在校验并写入（严格空位，不改已有章节）…", 0.9f)
            val result = importer.commitJob(jobId) { prog ->
                if (prog is ImportProgress.Committing) stage = OneClickStage.Working(prog.message, 0.92f)
            }
            StorageStatsCache.invalidate()
            activeJobId = null
            stage = OneClickStage.Done(result)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            stage = OneClickStage.Failed(e.message?.takeIf { it.isNotBlank() } ?: "导入失败：未知错误", activeJobId != null)
        }
    }

    override fun onCleared() {
        super.onCleared()
        // 退出应用：保留未完成任务（与 ImportViewModel 一致）
    }

    }