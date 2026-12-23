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
import com.mancang.shelf.data.ImportKind
import com.mancang.shelf.data.ImportPlanInput
import com.mancang.shelf.data.ImportProgress
import com.mancang.shelf.data.LibraryRepository
import com.mancang.shelf.data.PlacementSnapshotEntry
import com.mancang.shelf.data.ScanChapter
import com.mancang.shelf.data.ScanPage
import com.mancang.shelf.data.ScanResult
import com.mancang.shelf.data.TitleCandidate
import com.mancang.shelf.util.BatchArchiveAutoPlacement
import com.mancang.shelf.util.BatchPlacement
import com.mancang.shelf.util.ChapterArchiveName
import com.mancang.shelf.util.ChapterNumbering
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** 导入预览页里一话的可编辑状态。 */
data class EditableChapter(
    /** 在 ScanResult.chapters 中的下标 */
    val sourceIndex: Int,
    val name: String,
    val pages: List<ScanPage>,
    /** 参与导入的页（pages 下标） */
    val includedPages: Set<Int>,
    val reversed: Boolean,
    val included: Boolean,
    val issues: List<String>,
    val loose: Boolean,
    /** 追加模式的查重结果（新建模式为 null） */
    val check: ChapterCheck? = null,
    /** 与现有章节内容完全相同仍然导入 */
    val forceImport: Boolean = false,
    /** 3.3：批量追加时指定的目标章节序号（第几话位置，null = 追加到末尾） */
    val targetNumber: Long? = null,
    /** 3.6：该目标序号由压缩包文件名自动识别（而非 V2 指定或用户手填）；仅用于预览提示 */
    val targetFromArchiveName: Boolean = false,
) {
    val validIncluded: List<Int>
        get() = pages.indices.filter { it in includedPages && pages[it].valid }.let { l -> if (reversed) l.reversed() else l }

    val effectiveCount: Int get() = pages.indices.count { it in includedPages && pages[it].valid }
}

/** 追加预览时目标作品已有章节的只读快照（用于按第几话位置插入的预览与校验）。 */
data class ExistingChapter(val id: Long, val title: String, val sortOrder: Int)

/** 预览页正在编辑的导入计划。 */
data class ImportEditing(
    val mode: String,
    val comicId: Long,
    val targetTitle: String,
    val title: String,
    val description: String,
    val shelfCopy: Boolean,
    val coverCandidates: List<ScanPage>,
    val detailCandidates: List<ScanPage>,
    val coverChoice: Int,
    val detailChoice: Int,
    val chapters: List<EditableChapter>,
    val issues: List<String>,
    val titleCandidates: List<TitleCandidate>,
    /** ""=尚未选择；"append:<id>"=追加到候选作品；"copy"=另建新作品 */
    val titleDecision: String,
    val estimatedBytes: Long,
    val freeBytes: Long,
    val isMancangBackup: Boolean,
    /** 3.3：追加模式下目标作品的现有有效章节（预览阶段加载；新建模式为空） */
    val existingChapters: List<ExistingChapter> = emptyList(),
    /**
     * 3.6：应用内批量追加的严格定位（不改已有章节号、位置冲突即阻止）。
     * 外部 V2 仍使用旧顺延协议，扫描该入口时显式传 false。
     */
    val placementStrict: Boolean = true,
) {
    val isAppend: Boolean get() = mode == ImportJob.MODE_APPEND
    val includedChapters: List<EditableChapter> get() = chapters.filter { it.included }
    val coverPageBytes: Long
        get() = (coverCandidates.getOrNull(coverChoice)?.size ?: 0L) + (detailCandidates.getOrNull(detailChoice)?.size ?: 0L)
    val totalWriteBytes: Long get() = estimatedBytes + coverPageBytes + (estimatedBytes / 5) + 2L * 1024 * 1024
    val hasSpace: Boolean get() = freeBytes <= 0L || totalWriteBytes <= freeBytes
}

/**
 * 批量导入状态机（2.1）：
 *  扫描（文件夹 / ZIP / CBZ）→ 预览编辑 → 创建任务 → 暂存（逐话检查点，可续传）→ 提交（单事务）→ 结果。
 *  - 暂存 / 提交失败或中途离开时任务保留在磁盘，可「继续」或「丢弃」；
 *  - 已提交的章节不会重复写入（commitJob 幂等）；
 *  - 预览阶段未创建任务时离开会删除 ZIP 扫描临时目录（discardScan）。
 */
class ImportViewModel(
    private val repo: LibraryRepository,
    private val importer: ComicImporter,
) : ViewModel() {

    sealed interface Stage {
        data object Idle : Stage
        data class Scanning(val sourceLabel: String) : Stage
        data class Preview(val scan: ScanResult) : Stage
        data class Working(val message: String, val progress: Float?) : Stage
        data class Done(val result: ImportCommitResult) : Stage
        data class Failed(val message: String, val hasJob: Boolean) : Stage
    }

    var stage by mutableStateOf<Stage>(Stage.Idle); private set
    var editing by mutableStateOf<ImportEditing?>(null); private set
    /** 已创建的任务 id（暂存 / 提交失败后可继续或丢弃） */
    var activeJobId by mutableStateOf<String?>(null); private set

    private var workJob: Job? = null
    private var scanJob: Job? = null
    private var checkJob: Job? = null

    private fun updateEditing(f: (ImportEditing) -> ImportEditing) {
        editing = editing?.let(f)
    }

    // ==================== 扫描 ====================

    fun scanFolder(uri: Uri) {
        cancelWork(keepJob = false)
        discardPreviewScan()
        stage = Stage.Scanning("正在扫描文件夹…")
        editing = null
        scanJob = viewModelScope.launch {
            try {
                val scan = importer.scanFolder(uri)
                preparePreview(scan, ImportJob.MODE_NEW, 0L, "")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                stage = Stage.Failed(scanError(e), false)
            }
        }
    }

    fun scanZip(uri: Uri, displayName: String?) {
        cancelWork(keepJob = false)
        discardPreviewScan()
        stage = Stage.Scanning("正在读取压缩包并扫描…")
        editing = null
        scanJob = viewModelScope.launch {
            try {
                val scan = importer.scanZip(uri, displayName)
                preparePreview(scan, ImportJob.MODE_NEW, 0L, "")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                stage = Stage.Failed(scanError(e), false)
            }
        }
    }

    fun scanAppendFolder(comicId: Long, uri: Uri) = scanAppend(comicId) { importer.scanFolder(uri) }
    fun scanAppendZip(comicId: Long, uri: Uri, displayName: String?) =
        scanAppend(comicId, autoTargetFromArchiveNames = true) { importer.scanZip(uri, displayName) }

    /** 追加章节：一次选多个 ZIP / CBZ，合并成一个追加预览（单话散图包仍以包名作话名）。 */
    fun scanAppendZips(comicId: Long, uris: List<Uri>) =
        scanAppend(comicId, autoTargetFromArchiveNames = true) { importer.scanZipMultiple(uris) }

    /** 外部批量追加接口 V2：多个压缩包 + 与 uris 等长的可选话名覆盖（单话包生效）+ 可选起始章节序号。 */
    fun scanAppendZipsWithTitles(
        comicId: Long,
        uris: List<Uri>,
        chapterTitles: List<String?>,
        chapterNumbers: List<Long?>? = null,
    ) = scanAppend(
        comicId,
        archiveNumbers = chapterNumbers?.takeIf { it.size == uris.size },
        placementStrict = false,
        autoTargetFromArchiveNames = false,
    ) { importer.scanZipMultiple(uris, chapterTitles) }

    private fun scanAppend(
        comicId: Long,
        archiveNumbers: List<Long?>? = null,
        placementStrict: Boolean = true,
        autoTargetFromArchiveNames: Boolean = false,
        block: suspend () -> ScanResult,
    ) {
        cancelWork(keepJob = false)
        discardPreviewScan()
        stage = Stage.Scanning("正在扫描并核对章节…")
        editing = null
        scanJob = viewModelScope.launch {
            try {
                val scan = block()
                val targetTitle = withContext(Dispatchers.IO) { runCatching { repo.getComic(comicId)?.title }.getOrNull() }.orEmpty()
                preparePreview(
                    scan, ImportJob.MODE_APPEND, comicId, targetTitle,
                    archiveNumbers, placementStrict, autoTargetFromArchiveNames,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                stage = Stage.Failed(scanError(e), false)
            }
        }
    }

    private fun scanError(e: Throwable): String = e.message?.takeIf { it.isNotBlank() } ?: "扫描失败：无法读取所选内容"

    private suspend fun preparePreview(
        scan: ScanResult,
        mode: String,
        comicId: Long,
        targetTitle: String,
        archiveNumbers: List<Long?>? = null,
        placementStrict: Boolean = true,
        autoTargetFromArchiveNames: Boolean = false,
    ) {
        checkJob?.cancel()
        val existingChapters: List<ExistingChapter> = if (scan.fatal == null && mode == ImportJob.MODE_APPEND) {
            withContext(Dispatchers.IO) {
                runCatching { repo.listChapters(comicId) }.getOrElse { emptyList() }
            }.map { ExistingChapter(it.id, it.title, it.sortOrder) }
        } else emptyList()
        val checks: List<ChapterCheck> = if (scan.fatal == null && mode == ImportJob.MODE_APPEND) {
            runCatching { importer.analyzeAppend(scan, comicId, scan.chapters) }.getOrElse { scan.chapters.map { ChapterCheck() } }
        } else {
            scan.chapters.map { ChapterCheck() }
        }
        // 3.3：外部 V2 传入的每个压缩包起始章节序号，按压缩包内章节顺序依次分配（单话包即该包所在位置）
        val targetByChapter = HashMap<Int, Long>()
        val archiveIssueNotes = ArrayList<String>()
        if (mode == ImportJob.MODE_APPEND && archiveNumbers != null) {
            val chapterIndicesByArchive = LinkedHashMap<Int, MutableList<Int>>()
            scan.chapters.forEachIndexed { idx, ch ->
                val ai = ch.pages.firstOrNull()?.archiveIndex ?: 0
                chapterIndicesByArchive.getOrPut(ai) { ArrayList() }.add(idx)
            }
            for ((ai, chapterIndices) in chapterIndicesByArchive) {
                val start = archiveNumbers.getOrNull(ai) ?: continue
                if (start <= 0L) continue
                chapterIndices.forEachIndexed { k, chapterIndex -> targetByChapter[chapterIndex] = start + k }
                if (chapterIndices.size > 1) {
                    archiveIssueNotes.add("第 ${ai + 1} 个压缩包包含 ${chapterIndices.size} 话，已从第${start}话起依次指定章节序号")
                }
            }
        }
        val hasNumberedExisting = existingChapters.any { ChapterNumbering.numberOrNull(it.title) != null }
        val style = BatchPlacement.styleFor(existingChapters.map { BatchPlacement.Existing(it.id, it.title) })
        // 3.6 应用内批量追加：按每个 ZIP 的显示名识别位置；只有该包只解析出一话时才自动设置。
        // 外部 V2 以及模板新建流程不走这里；包内含多话时不猜位置，留给预览页手动设置。
        val autoPlacement: Map<Int, ChapterArchiveName.Parsed> =
            if (mode == ImportJob.MODE_APPEND && autoTargetFromArchiveNames && scan.kind == ImportKind.ZIP) {
                val archiveNames = when {
                    scan.archiveDisplayNames.isNotEmpty() -> scan.archiveDisplayNames
                    scan.archives.size <= 1 -> listOf(scan.sourceName)
                    else -> emptyList()
                }
                val chapterArchiveIndices = scan.chapters.map { it.pages.firstOrNull()?.archiveIndex ?: 0 }
                BatchArchiveAutoPlacement.detect(
                    archiveNames,
                    chapterArchiveIndices,
                    hasNumberedExisting,
                )
            } else {
                emptyMap()
            }
        val editChapters = scan.chapters.mapIndexed { i, ch ->
            val includedIdx = ch.pages.indices.filter { ch.pages[it].valid }.toSet()
            val auto = autoPlacement[i]
            val target = auto?.number ?: targetByChapter[i]?.takeIf { it > 0L }
            val name = when {
                auto != null -> {
                    // 保留内部或文件名里已经有的话名；否则用压缩包名生成目标书样式的话名。
                    val existingNumber = ChapterNumbering.numberOrNull(ch.name.trim())
                    if (existingNumber == auto.number) {
                        ch.name
                    } else {
                        ChapterArchiveName.finalTitle(auto, style, hasNumberedExisting)
                    }
                }
                target != null -> BatchPlacement.retitleForTarget(ch.name, target, style)
                else -> ch.name
            }
            EditableChapter(
                sourceIndex = i,
                name = name,
                pages = ch.pages,
                includedPages = includedIdx,
                reversed = false,
                // 根目录散图单独列为「待确认的一话」，默认不勾选，等待作者确认是正文还是忽略
                included = !ch.loose && includedIdx.isNotEmpty(),
                issues = ch.issues,
                loose = ch.loose,
                check = checks.getOrNull(i),
                targetNumber = target,
                targetFromArchiveName = auto != null,
            )
        }
        val candidates = if (scan.fatal == null && mode == ImportJob.MODE_NEW) {
            runCatching { importer.findTitleCandidates(scan.title) }.getOrElse { emptyList() }
        } else emptyList()
        val bytes = editChapters.filter { it.included }.sumOf { c -> c.validIncluded.sumOf { c.pages[it].size } }
        val free = withContext(Dispatchers.IO) { runCatching { repo.imageStore.libraryDir.parentFile?.usableSpace ?: 0L }.getOrDefault(0L) }
        editing = ImportEditing(
            mode = mode,
            comicId = comicId,
            targetTitle = targetTitle,
            title = scan.title,
            description = scan.description.orEmpty(),
            shelfCopy = true,
            coverCandidates = scan.coverCandidates,
            detailCandidates = scan.detailCandidates,
            coverChoice = if (scan.coverCandidates.isNotEmpty()) 0 else -1,
            detailChoice = if (scan.detailCandidates.isNotEmpty()) 0 else -1,
            chapters = editChapters,
            issues = (scan.issues + archiveIssueNotes).distinct(),
            titleCandidates = candidates,
            titleDecision = if (mode == ImportJob.MODE_APPEND) "" else if (candidates.isNotEmpty()) "" else "copy",
            estimatedBytes = bytes,
            freeBytes = free,
            isMancangBackup = scan.isMancangBackup,
            existingChapters = existingChapters,
            placementStrict = placementStrict,
        )
        activeJobId = null
        stage = Stage.Preview(scan)
    }

    // ==================== 编辑操作 ====================

    fun setTitle(v: String) = updateEditing { it.copy(title = v) }
    fun setDescription(v: String) = updateEditing { it.copy(description = v) }
    fun setShelfCopy(v: Boolean) = updateEditing { it.copy(shelfCopy = v) }
    fun setCoverChoice(idx: Int) = updateEditing { it.copy(coverChoice = idx) }
    fun setDetailChoice(idx: Int) = updateEditing { it.copy(detailChoice = idx) }
    fun setTitleDecision(d: String) {
        val cur = editing ?: return
        updateEditing { it.copy(titleDecision = d) }
        if (d.startsWith("append:")) {
            // 新建预览里选择「追加到候选作品末尾」：立即切换到追加模式，并针对该作品重新做查重（内容相同 / 同名不同内容 / 章内重复）
            val id = d.removePrefix("append:").toLongOrNull() ?: return
            val targetTitle = cur.titleCandidates.firstOrNull { it.comic.id == id }?.comic?.title.orEmpty()
            retargetAppend(id, targetTitle)
            analyzeAppendChecks(id)
        } else if (d == "copy" && cur.isAppend) {
            // 切回「另建新作品」：清空针对旧目标的查重标记、插入位置与旧目录快照
            updateEditing { e ->
                e.copy(
                    mode = ImportJob.MODE_NEW,
                    comicId = 0L,
                    targetTitle = "",
                    existingChapters = emptyList(),
                    chapters = e.chapters.map { c ->
                        c.copy(
                            check = null,
                            forceImport = false,
                            targetNumber = null,
                            targetFromArchiveName = false,
                            issues = c.issues.filterNot { it.startsWith("与现有章节同名但内容不同") },
                        )
                    },
                )
            }
        }
    }

    private fun analyzeAppendChecks(comicId: Long) {
        val scan = (stage as? Stage.Preview)?.scan ?: return
        checkJob?.cancel()
        checkJob = viewModelScope.launch {
            val checks = runCatching { importer.analyzeAppend(scan, comicId, scan.chapters) }.getOrElse { scan.chapters.map { ChapterCheck() } }
            val existing = withContext(Dispatchers.IO) {
                runCatching { repo.listChapters(comicId) }.getOrElse { emptyList() }
            }.map { ExistingChapter(it.id, it.title, it.sortOrder) }
            val cur = editing ?: return@launch
            if (!cur.isAppend || cur.comicId != comicId) return@launch
            editing = cur.copy(
                chapters = cur.chapters.mapIndexed { i, c -> c.copy(check = checks.getOrNull(c.sourceIndex) ?: checks.getOrNull(i), forceImport = false) },
                existingChapters = existing,
            )
        }
    }

    /** 新建预览中选择了「追加到候选作品末尾」：把本次导入切换为该作品的追加任务。 */
    fun retargetAppend(comicId: Long, targetTitle: String) = updateEditing {
        it.copy(mode = ImportJob.MODE_APPEND, comicId = comicId, targetTitle = targetTitle)
    }

    fun updateChapter(index: Int, f: (EditableChapter) -> EditableChapter) {
        updateEditing { e ->
            e.copy(chapters = e.chapters.mapIndexed { i, c -> if (i == index) f(c) else c }, estimatedBytes = e.estimatedBytes)
                .let { ne -> ne.copy(estimatedBytes = recomputeBytes(ne)) }
        }
    }

    private fun recomputeBytes(e: ImportEditing): Long =
        e.chapters.filter { it.included }.sumOf { c -> c.validIncluded.sumOf { c.pages[it].size } }

    fun renameChapter(index: Int, name: String) = updateChapter(index) { c ->
        if (c.targetNumber != null) {
            // 已指定位置的话：改了话名开头的序号就同步改目标位置；没写序号则保留目标号，由校验提示补全
            val parsed = ChapterNumbering.numberOrNull(name)
            c.copy(
                name = name,
                targetNumber = parsed ?: c.targetNumber,
                // 用户手动改出了一个新目标号后，不再标记为压缩包文件名自动识别
                targetFromArchiveName = if (parsed != null && parsed != c.targetNumber) false else c.targetFromArchiveName,
            )
        } else {
            c.copy(name = name)
        }
    }

    /** 3.3：为某一话设置/清除插入位置（目标章节序号，null = 追加到末尾）；话名开头同步改成对应「第N话 / 第N章」。 */
    fun setChapterTarget(index: Int, target: Long?) {
        val e = editing ?: return
        val style = BatchPlacement.styleFor(e.existingChapters.map { BatchPlacement.Existing(it.id, it.title) })
        updateChapter(index) { c ->
            if (target == null || target <= 0L) {
                c.copy(targetNumber = null, targetFromArchiveName = false)
            } else {
                c.copy(
                    targetNumber = target,
                    name = BatchPlacement.retitleForTarget(c.name, target, style),
                    targetFromArchiveName = false,
                )
            }
        }
    }

    /**
     * 应用内批量追加：校验某个候选目标号是否与已有章节或本批其他待导入章节重复。
     * 只用于预览提示与位置弹窗的即时校验；最终仍以 placementPlan 为准。
     */
    fun targetConflictMessage(e: ImportEditing, chapterIndex: Int, number: Long?): String? {
        if (!e.isAppend || !e.placementStrict || number == null) return null
        val existing = e.existingChapters.firstOrNull { ChapterNumbering.numberOrNull(it.title) == number }
        if (existing != null) return "第${number}话位置已存在：已有章节「${existing.title}」"
        val other = e.chapters.withIndex().firstOrNull { (i, c) ->
            i != chapterIndex && c.included && c.targetNumber == number &&
                !(c.check?.contentDuplicateOf != null && !c.forceImport)
        }
        if (other != null) {
            val name = other.value.name.trim().ifBlank { "未命名章节" }
            return "本批「$name」也设置为第${number}话"
        }
        return null
    }

    /**
     * 按当前已有目录与各话指定位置，算出最终目录顺序与校验错误（跳过将被自动跳过的重复章节）。
     * 应用内批量追加使用 strict：绝不自动增加已有章节号；外部 V2 预览仍保留旧顺延协议。
     */
    fun placementPlan(e: ImportEditing): BatchPlacement.Plan? {
        if (!e.isAppend) return null
        val incoming = e.chapters.mapIndexedNotNull { i, c ->
            if (!c.included) null
            else if (c.check?.contentDuplicateOf != null && !c.forceImport) null
            else BatchPlacement.Incoming(i, c.name.trim(), c.targetNumber)
        }
        return BatchPlacement.plan(
            e.existingChapters.map { BatchPlacement.Existing(it.id, it.title) },
            incoming,
            strict = e.placementStrict,
        )
    }
    fun toggleChapter(index: Int) = updateChapter(index) { it.copy(included = !it.included) }
    fun setChapterIncluded(index: Int, inc: Boolean) = updateChapter(index) { it.copy(included = inc) }
    fun toggleForceImport(index: Int) = updateChapter(index) { it.copy(forceImport = !it.forceImport) }
    fun togglePage(chapterIndex: Int, pageIndex: Int) = updateChapter(chapterIndex) { c ->
        c.copy(includedPages = if (pageIndex in c.includedPages) c.includedPages - pageIndex else c.includedPages + pageIndex)
    }
    fun reverseChapter(chapterIndex: Int) = updateChapter(chapterIndex) { it.copy(reversed = !it.reversed) }
    fun removeChapter(index: Int) = updateChapter(index) { it.copy(included = false) }
    fun moveChapter(index: Int, delta: Int) {
        updateEditing { e ->
            val to = index + delta
            if (index !in e.chapters.indices || to !in e.chapters.indices) return@updateEditing e
            val list = e.chapters.toMutableList()
            val item = list.removeAt(index)
            list.add(to, item)
            e.copy(chapters = list)
        }
    }

    /** 校验当前编辑：返回阻止开始导入的原因列表（空表示可以开始）。 */
    fun validate(e: ImportEditing, scan: ScanResult): List<String> {
        val errs = ArrayList<String>()
        if (scan.fatal != null) { errs.add(scan.fatal); return errs }
        if (e.isAppend) {
            if (e.comicId <= 0L) errs.add("没有指定要追加章节的作品")
        } else {
            if (e.title.trim().isEmpty()) errs.add("请填写漫画名称")
            if (e.titleCandidates.isNotEmpty() && e.titleDecision.isEmpty()) errs.add("存在标题相近的现有作品：请选择「追加到该作品末尾」或「另建副本」")
        }
        val inc = e.includedChapters
        if (inc.isEmpty()) errs.add("至少勾选一话")
        inc.forEach { c ->
            if (c.name.trim().isEmpty()) errs.add("章节名称不能为空")
            if (c.validIncluded.isEmpty()) errs.add("「${c.name.ifBlank { "未命名" }}」没有可导入的图片")
        }
        val names = inc.map { it.name.trim() }
        val dup = names.groupingBy { it }.eachCount().filter { it.value > 1 }.keys
        if (dup.isNotEmpty()) errs.add("章节名称重复：${dup.joinToString("、")}（请改名或取消勾选其中一话）")
        // 追加模式：同名冲突必须改名或跳过
        if (e.isAppend) {
            inc.forEach { c ->
                val chk = c.check
                if (chk != null && chk.sameNameConflict && c.name.trim() == chk.existingSameName) {
                    errs.add("「${c.name.trim()}」与现有章节同名但内容不同：请改名或取消勾选")
                }
                val dupOf = chk?.contentDuplicateOf
                if (dupOf != null && !c.forceImport) {
                    // 内容完全相同的章节会被自动跳过，不算错误
                }
            }
            // 指定位置的最终目录校验（目标号重复、话名编号不一致、旧目录重复等）
            placementPlan(e)?.errors?.forEach { if (it !in errs) errs.add(it) }
        }
        if (!e.hasSpace) errs.add("存储空间不足：预计需要 ${com.mancang.shelf.data.BackupManager.formatBytes(e.totalWriteBytes)}，可用 ${com.mancang.shelf.data.BackupManager.formatBytes(e.freeBytes)}")
        return errs
    }

    // ==================== 创建任务 → 暂存 → 提交 ====================

    private fun buildPlan(e: ImportEditing): ImportPlanInput {
        val mode = if (e.isAppend) ImportJob.MODE_APPEND else ImportJob.MODE_NEW
        val skippedByDuplicates = if (e.isAppend) {
            e.includedChapters.count { it.check?.contentDuplicateOf != null && !it.forceImport }
        } else 0
        val chapters = e.includedChapters
            .filterNot { c -> e.isAppend && c.check?.contentDuplicateOf != null && !c.forceImport }
            .map { c ->
                val ordered = c.pages.indices.filter { it in c.includedPages && c.pages[it].valid }.let { l -> if (c.reversed) l.reversed() else l }
                ImportJobChapter(
                    title = c.name.trim(),
                    pages = ordered.map { idx ->
                        val p = c.pages[idx]
                        ImportJobPage(p.sourceId, p.name, p.ext, p.size, p.width, p.height, p.archiveIndex)
                    },
                    targetNumber = c.targetNumber,
                )
            }
        val cover = e.coverCandidates.getOrNull(e.coverChoice)
        val detail = e.detailCandidates.getOrNull(e.detailChoice)
        val placementPlan = if (e.isAppend) placementPlan(e) else null
        val placementSnapshot = if (e.isAppend && placementPlan?.hasTarget == true && placementPlan.errors.isEmpty()) {
            e.existingChapters.map { PlacementSnapshotEntry(it.id, it.title, it.sortOrder) }
        } else null
        val placementStrategy = if (e.isAppend && e.placementStrict && placementPlan?.hasTarget == true && placementPlan.errors.isEmpty()) {
            ImportJob.STRATEGY_STRICT
        } else null
        return ImportPlanInput(
            mode = mode,
            comicId = e.comicId,
            title = e.title.trim(),
            description = e.description.trim(),
            shelfCopy = e.shelfCopy,
            coverSourceId = cover?.sourceId,
            coverExt = cover?.ext,
            detailSourceId = detail?.sourceId,
            detailExt = detail?.ext,
            chapters = chapters,
            preSkippedDuplicates = skippedByDuplicates,
            placementSnapshot = placementSnapshot,
            placementStrategy = placementStrategy,
        )
    }

    /** 预览页点「开始导入」：创建任务并立即执行暂存 + 提交。 */
    fun startImport() {
        val e = editing ?: return
        val scan = (stage as? Stage.Preview)?.scan ?: return
        if (workJob?.isActive == true) return
        val plan = buildPlan(e)
        // 追加模式下所选章节全部与现有章节内容相同、且都没有点「仍然导入」：没有需要写入的新内容。
        // 直接按成功结束（新增 0 话 · 跳过重复 N 话），不创建任务，避免留下无法完成的任务。
        if (e.isAppend && plan.chapters.isEmpty()) {
            val dupCount = e.includedChapters.count { it.check?.contentDuplicateOf != null && !it.forceImport }
            if (dupCount > 0) {
                checkJob?.cancel()
                discardPreviewScan()
                editing = null
                stage = Stage.Done(
                    ImportCommitResult(
                        comicId = e.comicId,
                        newChapters = 0,
                        newPages = 0,
                        skippedDuplicates = dupCount,
                        notes = listOf("本次没有新增章节：所选章节均与现有章节内容完全相同，已全部跳过"),
                    )
                )
                return
            }
        }
        workJob = viewModelScope.launch {
            stage = Stage.Working("正在创建导入任务…", 0f)
            try {
                val jobId = importer.createJob(scan, plan)
                activeJobId = jobId
                runJob(jobId)
            } catch (e2: CancellationException) {
                // 用户取消暂存 / 提交：任务保留，可继续
                throw e2
            } catch (e2: Throwable) {
                stage = Stage.Failed(e2.message?.takeIf { it.isNotBlank() } ?: "导入失败：未知错误", activeJobId != null)
            }
        }
    }

    /** 继续当前任务（暂存 + 提交）。 */
    fun continueActiveJob() {
        val jobId = activeJobId ?: return
        if (workJob?.isActive == true) return
        workJob = viewModelScope.launch {
            try {
                runJob(jobId)
            } catch (e2: CancellationException) {
                throw e2
            } catch (e2: Throwable) {
                stage = Stage.Failed(e2.message?.takeIf { it.isNotBlank() } ?: "导入失败：未知错误", true)
            }
        }
    }

    /** 从「未完成任务」进入：直接继续该任务的暂存与提交。 */
    fun resumeJob(jobId: String) {
        cancelWork(keepJob = true)
        discardPreviewScan()
        editing = null
        val job = importer.loadJob(jobId)
        if (job == null) {
            stage = Stage.Failed("导入任务不存在或已被丢弃", false)
            return
        }
        activeJobId = jobId
        if (job.committed) {
            stage = Stage.Done(ImportCommitResult(job.comicId, 0, 0, 0, alreadyCommitted = true))
            return
        }
        stage = Stage.Working("正在继续导入《${job.title.ifBlank { job.sourceName }}》…", 0f)
        workJob = viewModelScope.launch {
            try {
                runJob(jobId)
            } catch (e2: CancellationException) {
                throw e2
            } catch (e2: Throwable) {
                stage = Stage.Failed(e2.message?.takeIf { it.isNotBlank() } ?: "导入失败：未知错误", true)
            }
        }
    }

    private suspend fun runJob(jobId: String) {
        val jobTitle = importer.loadJob(jobId)?.title.orEmpty()
        stage = Stage.Working("准备导入「$jobTitle」…", 0f)
        try {
            importer.stageJob(jobId) { p ->
                when (p) {
                    is ImportProgress.Staging -> {
                        val itemFrac = if (p.pageTotal > 0) (p.pageDone.toFloat() / p.pageTotal) * 0.5f else 0f
                        val total = (p.chapterIndex + itemFrac) / p.chapterCount.coerceAtLeast(1)
                        stage = Stage.Working(
                            "正在暂存第 ${p.chapterIndex + 1} / ${p.chapterCount} 话「${p.chapterTitle}」：${p.pageDone} / ${p.pageTotal} 张",
                            (total * 0.8f).coerceIn(0f, 0.8f),
                        )
                    }
                    is ImportProgress.Committing -> stage = Stage.Working(p.message, 0.85f)
                }
            }
            stage = Stage.Working("正在校验暂存文件…", 0.82f)
            val result = importer.commitJob(jobId) { p ->
                if (p is ImportProgress.Committing) stage = Stage.Working(p.message, 0.9f)
            }
            StorageStatsCache.invalidate()
            activeJobId = null
            stage = Stage.Done(result)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            // 任务仍保留，可继续
            stage = Stage.Failed(e.message?.takeIf { it.isNotBlank() } ?: "导入失败：未知错误", true)
        }
    }

    /** 取消正在进行的暂存 / 提交（任务保留在磁盘，可稍后继续）；提交在 NonCancellable 中执行时会等它完成。 */
    fun cancelWork(keepJob: Boolean = true) {
        val j = workJob
        if (j != null && j.isActive) {
            j.cancel()
        }
        workJob = null
        if (stage is Stage.Working) {
            stage = if (keepJob && activeJobId != null) Stage.Failed("已暂停导入，任务已保存，可继续或丢弃", true) else Stage.Idle
        }
    }

    /** 丢弃当前未完成任务；[onDone] 在任务文件清理完成后回调（外部批量接口用于等清理完成再返回结果）。 */
    fun discardActiveJob(onDone: (() -> Unit)? = null) {
        val id = activeJobId
        if (id == null) {
            onDone?.invoke()
            return
        }
        cancelWork(keepJob = false)
        viewModelScope.launch {
            try {
                importer.discardJob(id)
            } finally {
                if (activeJobId == id) activeJobId = null
                StorageStatsCache.invalidate()
                if (stage !is Stage.Done) stage = Stage.Idle
                onDone?.invoke()
            }
        }
    }

    /** 从「已暂停失败」回到预览页继续修改（任务保留，开始导入时会新建任务覆盖旧任务）。 */
    fun backToPreview() {
        if (workJob?.isActive == true) return
        val scan = (stage as? Stage.Preview)?.scan
        if (scan != null) { stage = Stage.Preview(scan); return }
        // 没有扫描结果（从任务恢复进入）：丢弃当前任务后可重新选择
        val id = activeJobId
        if (id != null) {
            viewModelScope.launch { importer.discardJob(id) }
            activeJobId = null
        }
        editing = null
        stage = Stage.Idle
    }

    private fun discardPreviewScan() {
        val s = stage
        if (s is Stage.Preview) importer.discardScan(s.scan)
    }

    /** 预览阶段放弃 / 离开：删除扫描临时文件并回到空闲。 */
    fun leavePreview() {
        if (workJob?.isActive == true) return
        checkJob?.cancel()
        if (stage is Stage.Preview) {
            discardPreviewScan()
            // 任务若尚未创建，无需清理；若已创建但未提交，保留任务供「数据管理 / 全部漫画」继续
        }
        editing = null
        if (stage !is Stage.Working) stage = Stage.Idle
    }

    fun resetToIdle() {
        scanJob?.cancel()
        checkJob?.cancel()
        discardPreviewScan()
        editing = null
        activeJobId = null
        workJob = null
        stage = Stage.Idle
    }

    override fun onCleared() {
        // 视图销毁（退出应用）：保留未完成任务，不删除
        super.onCleared()
    }

    companion object {
        fun freeBytes(repo: LibraryRepository): Long = runCatching { repo.imageStore.libraryDir.parentFile?.usableSpace ?: 0L }.getOrDefault(0L)

        fun exists(file: File?): Boolean = file != null && file.exists()
    }
}
