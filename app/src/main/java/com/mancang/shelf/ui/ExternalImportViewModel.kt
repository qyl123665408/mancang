package com.mancang.shelf.ui

import android.app.Activity
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mancang.shelf.data.ChapterContentDigest
import com.mancang.shelf.data.ChapterDirectoryChangedException
import com.mancang.shelf.data.ChapterDuplicateContentException
import com.mancang.shelf.data.ChapterEntity
import com.mancang.shelf.data.ChapterInsertRequest
import com.mancang.shelf.data.ChapterInsertResult
import com.mancang.shelf.data.ChapterValidationException
import com.mancang.shelf.data.ComicCard
import com.mancang.shelf.data.ExternalImportContract
import com.mancang.shelf.data.ExternalImportStore
import com.mancang.shelf.data.ExternalImporter
import com.mancang.shelf.data.ExternalPage
import com.mancang.shelf.data.IncomingManifest
import com.mancang.shelf.data.LibraryRepository
import com.mancang.shelf.data.NewChapterPage
import com.mancang.shelf.data.PrepareOutcome
import com.mancang.shelf.data.PreparedImport
import com.mancang.shelf.data.UserPreferences
import com.mancang.shelf.util.ChapterNumbering
import com.mancang.shelf.util.NaturalOrder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import java.util.zip.ZipFile

/** 外部单话导入的全局互斥：同一时间只处理一份外部请求。 */
object ExternalImportSessionRegistry {
    @Volatile
    private var activeRequestToken: String? = null

    @Volatile
    private var activeImportSessionId: String? = null

    @Synchronized
    fun tryAcquire(sessionId: String): Boolean {
        val cur = activeRequestToken
        if (cur == null || cur == sessionId) {
            activeRequestToken = sessionId
            return true
        }
        return false
    }

    @Synchronized
    fun release(sessionId: String) {
        if (activeRequestToken == sessionId) activeRequestToken = null
    }

    /** 记录进行中的外部导入暂存会话，启动恢复时跳过，避免误删正在预览的暂存文件。 */
    @Synchronized
    fun markActiveImportSession(id: String) {
        activeImportSessionId = id
    }

    @Synchronized
    fun clearActiveImportSession(id: String) {
        if (activeImportSessionId == id) activeImportSessionId = null
    }

    fun activeImportSessionIds(): Set<String> = activeImportSessionId?.let { setOf(it) } ?: emptySet()
}

data class ExternalComicOption(
    val card: ComicCard,
    val latestTitle: String,
)

data class RenumberRow(
    val chapterId: Long,
    val originalTitle: String,
    val input: String,
    val previewTitle: String,
    /** 格式 / 改号后重号错误（没有改号的历史重号也会标明，供作者逐项改正） */
    val error: String?,
    val modified: Boolean,
)

data class ImportSuccessSummary(
    val comicId: Long,
    val chapterId: Long,
    val comicTitle: String,
    val chapterTitle: String,
    val pageCount: Int,
    val newComic: Boolean,
)

/**
 * 3.0 外部单话导入状态机（系统分享 / 打开方式 / V1 / 应用内插入共用确认页与保存逻辑）：
 *  读者模式门禁 → 私有暂存与预检 → 确认页（去向/选书/位置/章节序号/副标题/改号/查重）→ 单事务提交 → 结果。
 * 独立于批量导入 ImportViewModel 与章节编辑 EditorViewModel，不覆盖任何内部草稿。
 */
class ExternalImportViewModel(
    private val appContext: Context,
    private val repo: LibraryRepository,
    private val prefs: UserPreferences,
    private val request: ExternalImportContract.ImportRequest?,
    private val parseErrorStatus: String? = null,
    private val parseErrorMessage: String? = null,
    private val parseRequestId: String? = null,
    private val parseFromV1: Boolean = false,
    private val acquireExternalLock: Boolean = false,
    /** 外部请求解析失败时用于回传 V1 请求编号 */
    private val acquiredSessionToken: String = UUID.randomUUID().toString().replace("-", "").take(16),
) : ViewModel() {

    enum class Destination { NEW, EXISTING }

    sealed interface Stage {
        data object Idle : Stage
        data class ModeGate(val fileCount: Int) : Stage
        data class Processing(val message: String, val done: Int, val total: Int) : Stage
        data class Confirm(val notice: String? = null) : Stage
        data class Committing(val message: String, val progress: Float?) : Stage
        data class Error(val status: String, val message: String, val details: List<String> = emptyList()) : Stage
        data class Success(val summary: ImportSuccessSummary) : Stage
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val externalImporter = ExternalImporter(appContext, repo.imageStore)

    var stage by mutableStateOf<Stage>(Stage.Idle); private set
    /** Activity / 内部页面观察：非空表示应立刻结束当前会话并回传结果 */
    var finishRequest by mutableStateOf<ExternalImportContract.ImportResult?>(null); private set

    // ---------- 确认页状态 ----------
    var pages by mutableStateOf<List<ExternalPage>>(emptyList()); private set
    var orderIds by mutableStateOf<List<String>>(emptyList()); private set
    var includedIds by mutableStateOf<Set<String>>(emptySet()); private set
    var skipInvalidConfirmed by mutableStateOf(false); private set
    var warnings by mutableStateOf<List<String>>(emptyList()); private set
    var sourceIsZip by mutableStateOf(false); private set
    var destination by mutableStateOf<Destination?>(null); private set
    var targetComicId by mutableStateOf<Long?>(null); private set
    var targetComicTitle by mutableStateOf(""); private set
    var bookQuery by mutableStateOf(""); private set
    var comicOptions by mutableStateOf<List<ExternalComicOption>>(emptyList()); private set
    var targetChapters by mutableStateOf<List<ChapterEntity>>(emptyList()); private set
    var targetMissing by mutableStateOf(false); private set
    var targetLoading by mutableStateOf(false); private set
    private var targetDigests by mutableStateOf<List<Pair<String, String>>>(emptyList())

    var newBookTitle by mutableStateOf(""); private set
    var subtitle by mutableStateOf(""); private set
    private var subtitleEdited = false
    var chapterNumberInput by mutableStateOf(""); private set
    var chapterNumberInputError by mutableStateOf<String?>(null); private set
    var chapterNumberExpanded by mutableStateOf(false); private set
    var shelfCopy by mutableStateOf(true); private set
    var sameTitleDecision by mutableStateOf<String?>(null)
    /** v3.52：V1 随请求携带的新书封面 / 详情图本地预览副本（仅新建作品时写入） */
    var preparedCoverPath by mutableStateOf<String?>(null); private set
    var preparedDetailPath by mutableStateOf<String?>(null); private set

    var insertionModeMiddle by mutableStateOf(false); private set
    var anchor by mutableStateOf<ChapterNumbering.InsertPoint?>(ChapterNumbering.InsertPoint.AppendEnd); private set
    var positionLocked by mutableStateOf(false); private set

    var renumberInputs by mutableStateOf<Map<Long, String>>(emptyMap()); private set
    var confirming by mutableStateOf(false); private set
    var saveError by mutableStateOf<String?>(null); private set

    var suggestedBookTitle by mutableStateOf<String?>(null); private set
    var suggestedChapterRaw by mutableStateOf<String?>(null); private set
    var suggestedNumber by mutableStateOf<Long?>(null); private set

    private var prepared: PreparedImport? = null
    private var sessionId: String = acquiredSessionToken
    private var sessionDir: File? = null
    private var generation = 0
    private var workJob: Job? = null
    private var commitJob: Job? = null
    private var targetJob: Job? = null
    private var lockHeld = false
    private var finishedCleanupDone = false
    private var pendingInitialAnchor: ChapterNumbering.InsertPoint? = null

    private val isV1: Boolean get() = request?.isV1 == true || (request == null && parseFromV1)
    private val isInternal: Boolean get() = request?.isInternal == true
    val requestEntry: ExternalImportContract.EntryKind get() = request?.entry ?: ExternalImportContract.EntryKind.SHARE
    private val requestId: String? get() = request?.requestId ?: parseRequestId

    init {
        val req = request
        if (req == null) {
            val status = parseErrorStatus ?: ExternalImportContract.STATUS_INVALID_INPUT
            val msg = parseErrorMessage ?: "没有收到可导入的内容"
            if (parseFromV1) {
                finishRequest = ExternalImportContract.failure(status, parseRequestId)
            } else {
                stage = Stage.Error(status, msg, emptyList())
            }
        } else {
            if (acquireExternalLock) {
                lockHeld = ExternalImportSessionRegistry.tryAcquire(acquiredSessionToken)
                if (!lockHeld) {
                    if (isV1) {
                        finishRequest = ExternalImportContract.failure(ExternalImportContract.STATUS_BUSY, requestId)
                    } else {
                        stage = Stage.Error(ExternalImportContract.STATUS_BUSY, "已有另一份外部导入正在处理，请稍后重试。", emptyList())
                    }
                }
            }
            if (!acquireExternalLock || lockHeld) {
                if (prefs.currentMode == com.mancang.shelf.data.AppMode.READER) {
                    stage = Stage.ModeGate(req.uris.size)
                } else {
                    startProcessing()
                }
            }
        }
    }

    // ==================== 读者模式门禁 ====================

    fun switchToAuthorAndContinue() {
        prefs.setMode(com.mancang.shelf.data.AppMode.AUTHOR)
        val s = stage
        if (s is Stage.ModeGate) startProcessing()
    }

    fun cancelFromModeGate() {
        cleanupSessionAndFinish(ExternalImportContract.cancelled(requestId), releaseLock = true)
    }

    // ==================== 接收与预检 ====================

    private fun startProcessing() {
        val req = request ?: return
        if (stage is Stage.Processing) return
        val gen = ++generation
        val (sid, dir) = ExternalImportStore.newSessionDir(appContext)
        sessionId = sid
        sessionDir = dir
        ExternalImportSessionRegistry.markActiveImportSession(sid)
        ExternalImportStore.writeManifest(dir, IncomingManifest(sid, "preview"))
        stage = Stage.Processing("正在接收文件…", 0, req.uris.size)
        workJob = viewModelScope.launch {
            val outcome = withContext(Dispatchers.IO) {
                externalImporter.prepare(req, sid, dir) { label, done, total ->
                    mainHandler.post {
                        if (gen == generation && stage is Stage.Processing) {
                            stage = Stage.Processing(label, done, total)
                        }
                    }
                }
            }
            if (gen != generation) return@launch
            when (outcome) {
                is PrepareOutcome.Ready -> onPrepared(outcome.data, req)
                is PrepareOutcome.Failed -> {
                    runCatching { dir.deleteRecursively() }
                    ExternalImportSessionRegistry.clearActiveImportSession(sid)
                    if (isV1) {
                        finishRequest = ExternalImportContract.failure(outcome.status, requestId)
                    } else {
                        stage = Stage.Error(outcome.status, outcome.message, outcome.details)
                    }
                }
            }
        }
    }

    private suspend fun onPrepared(data: PreparedImport, req: ExternalImportContract.ImportRequest) {
        prepared = data
        warnings = data.warnings
        sourceIsZip = data.isZip
        pages = data.pages
        orderIds = data.pages.sortedBy { it.originalIndex }.map { it.id }
        includedIds = data.pages.filter { it.valid }.map { it.id }.toSet()
        skipInvalidConfirmed = false
        destination = null
        targetComicId = null
        targetComicTitle = ""
        targetChapters = emptyList()
        targetDigests = emptyList()
        targetMissing = false
        targetLoading = false
        bookQuery = req.bookTitle.orEmpty()
        suggestedBookTitle = req.bookTitle
        newBookTitle = req.bookTitle.orEmpty()
        val rawChapter = req.chapterTitle ?: data.defaultChapterName
        suggestedChapterRaw = rawChapter
        val (sub, num) = if (rawChapter != null) {
            ChapterNumbering.splitSubtitleAndNumber(rawChapter)
        } else "" to null
        subtitle = sub
        subtitleEdited = false
        suggestedNumber = num
        chapterNumberInput = ""
        chapterNumberInputError = null
        chapterNumberExpanded = false
        shelfCopy = true
        sameTitleDecision = null
        preparedCoverPath = data.cover?.filePath
        preparedDetailPath = data.detail?.filePath
        insertionModeMiddle = false
        anchor = ChapterNumbering.InsertPoint.AppendEnd
        renumberInputs = emptyMap()
        info("正在读取书库…")
        // 只有作者确认后才读取书库 / 作品列表
        if (req.isInternal && req.fixedComicId != null) {
            destination = Destination.EXISTING
            positionLocked = req.positionLocked
            pendingInitialAnchor = req.initialAnchor
            targetComicId = req.fixedComicId
            bookQuery = ""
            refreshTarget(clearRenumbers = false)
        }
        loadComicOptions()
        stage = Stage.Confirm()
    }

    private fun info(msg: String) {
        // 预留：不改变页面状态，仅用于未来日志
    }

    private fun loadComicOptions() {
        viewModelScope.launch {
            val opts = withContext(Dispatchers.IO) {
                runCatching {
                    val cards = repo.observeCards().first()
                    cards.map { card ->
                        val chs = repo.listChapters(card.comic.id)
                        ExternalComicOption(card, chs.lastOrNull()?.title ?: "暂无章节")
                    }
                }.getOrDefault(emptyList())
            }
            comicOptions = opts
        }
    }

    private fun refreshTarget(clearRenumbers: Boolean = false, onDone: (() -> Unit)? = null) {
        val id = targetComicId
        if (id == null) {
            targetLoading = false
            targetChapters = emptyList()
            targetDigests = emptyList()
            targetComicTitle = ""
            targetMissing = false
            return
        }
        targetLoading = true
        targetJob?.cancel()
        targetJob = viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                runCatching {
                    val comic = repo.getComic(id) ?: return@runCatching null
                    val chs = repo.listChapters(id)
                    val digs = targetDigestsFor(chs)
                    Triple(comic.title, chs, digs)
                }.getOrNull()
            }
            if (targetComicId != id) return@launch
            if (loaded == null) {
                targetMissing = true
                targetComicTitle = ""
                targetChapters = emptyList()
                targetDigests = emptyList()
                targetLoading = false
            } else {
                targetMissing = false
                targetComicTitle = loaded.first
                targetChapters = loaded.second
                targetDigests = loaded.third
                targetLoading = false
                if (clearRenumbers) renumberInputs = emptyMap()
                applyPendingInitialAnchor()
            }
            onDone?.invoke()
        }
    }

    private suspend fun targetDigestsFor(chs: List<ChapterEntity>): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        for (ch in chs) {
            val ps = repo.listPages(ch.id)
            if (ps.isEmpty()) continue
            val hashes = ps.map { p -> repo.imageStore.sha256Hex(repo.imageStore.pageFile(p.fileName)) ?: "missing:${p.fileName}" }
            out.add(ch.title to ChapterContentDigest.combine(hashes))
        }
        return out
    }

    private fun applyPendingInitialAnchor() {
        val ia = pendingInitialAnchor ?: return
        pendingInitialAnchor = null
        val slots = effectiveSlots()
        val idx = ChapterNumbering.resolveInsertIndex(slots, ia) ?: return
        if (ia is ChapterNumbering.InsertPoint.After && idx >= slots.size) {
            insertionModeMiddle = false
            anchor = ChapterNumbering.InsertPoint.AppendEnd
        } else {
            insertionModeMiddle = true
            anchor = ia
        }
    }

    // ==================== 确认页编辑操作 ====================

    fun chooseDestination(dest: Destination) {
        if (confirming) return
        destination = dest
        saveError = null
        sameTitleDecision = null
        if (dest == Destination.NEW) {
            // 新书：本章节位置固定为唯一一话，不改目标书已选状态；清除旧插入位置避免误用
            insertionModeMiddle = false
            anchor = ChapterNumbering.InsertPoint.AppendEnd
        } else {
            if (targetComicId == null) {
                val prefill = suggestedBookTitle ?: newBookTitle.trim().ifEmpty { null }
                if (!bookQuery.isNotBlank() && prefill != null) bookQuery = prefill
                if (bookQuery.isBlank()) bookQuery = prefill.orEmpty()
            }
            insertionModeMiddle = false
            anchor = ChapterNumbering.InsertPoint.AppendEnd
            renumberInputs = emptyMap()
            if (targetComicId != null) refreshTarget(clearRenumbers = true)
        }
    }

    fun updateBookQuery(v: String) {
        bookQuery = v
    }

    /** 内容重复时选「换一本书」：清除当前目标书与位置，回到选书列表重新选择（不自动改为新建）。 */
    fun switchToAnotherBook() {
        if (confirming) return
        targetComicId = null
        targetComicTitle = ""
        targetChapters = emptyList()
        targetDigests = emptyList()
        targetMissing = false
        targetLoading = false
        insertionModeMiddle = false
        anchor = ChapterNumbering.InsertPoint.AppendEnd
        renumberInputs = emptyMap()
        destination = Destination.EXISTING
        saveError = null
    }

    fun selectComic(id: Long) {
        if (confirming) return
        saveError = null
        destination = Destination.EXISTING
        sameTitleDecision = null
        val opt = comicOptions.firstOrNull { it.card.comic.id == id }
        targetComicId = id
        targetComicTitle = opt?.card?.comic?.title.orEmpty()
        // 选目标书后清除原插入位置，需要重新选择（默认末尾插入）
        insertionModeMiddle = false
        anchor = ChapterNumbering.InsertPoint.AppendEnd
        renumberInputs = emptyMap()
        targetMissing = false
        refreshTarget(clearRenumbers = true)
    }

    fun updateNewBookTitle(v: String) {
        if (newBookTitle != v) {
            newBookTitle = v
            sameTitleDecision = null
            saveError = null
        }
    }

    fun chooseSameTitleExisting(id: Long) {
        updateNewBookTitle(comicOptions.firstOrNull { it.card.comic.id == id }?.card?.comic?.title ?: newBookTitle)
        bookQuery = comicOptions.firstOrNull { it.card.comic.id == id }?.card?.comic?.title ?: bookQuery
        selectComic(id)
    }

    fun chooseNewDuplicate() {
        sameTitleDecision = "new_duplicate"
        destination = Destination.NEW
        saveError = null
    }

    fun updateSubtitle(v: String) {
        subtitle = v
        subtitleEdited = true
        saveError = null
    }

    fun inputChapterNumber(raw: String) {
        if (confirming) return
        saveError = null
        if (raw.isEmpty()) {
            chapterNumberInput = ""
            chapterNumberInputError = null
            return
        }
        if (!raw.all { it in '0'..'9' }) {
            // 输入或粘贴非数字：不静默截取，保留原值并提示
            chapterNumberInputError = "只能输入数字 0～9（例如 6）"
            return
        }
        chapterNumberInputError = null
        chapterNumberInput = raw
    }

    fun toggleChapterNumberExpanded() {
        chapterNumberExpanded = !chapterNumberExpanded
    }

    fun clearChapterNumberToAuto() {
        chapterNumberInput = ""
        chapterNumberInputError = null
    }

    fun updateShelfCopy(v: Boolean) {
        shelfCopy = v
    }

    fun setInsertionModeEnd() {
        if (positionLocked || confirming) return
        insertionModeMiddle = false
        anchor = ChapterNumbering.InsertPoint.AppendEnd
        saveError = null
    }

    fun setInsertionModeMiddle() {
        if (positionLocked || confirming) return
        insertionModeMiddle = true
        if (targetChapters.isEmpty()) {
            anchor = ChapterNumbering.InsertPoint.AppendEnd
        } else {
            anchor = null
        }
        saveError = null
    }

    fun pickBefore(chapterId: Long) {
        if (positionLocked || confirming) return
        insertionModeMiddle = true
        anchor = ChapterNumbering.InsertPoint.Before(chapterId)
        saveError = null
    }

    fun pickAfter(chapterId: Long) {
        if (positionLocked || confirming) return
        val order = effectiveSlots()
        val idx = order.indexOfFirst { it.id == chapterId }
        if (idx >= 0 && idx == order.lastIndex) {
            // 在最后一话之后等同末尾追加
            insertionModeMiddle = false
            anchor = ChapterNumbering.InsertPoint.AppendEnd
        } else {
            insertionModeMiddle = true
            anchor = ChapterNumbering.InsertPoint.After(chapterId)
        }
        saveError = null
    }

    // ---------- 图片顺序 / 排除 ----------

    private fun pageById(id: String): ExternalPage? = pages.firstOrNull { it.id == id }

    fun orderedAllPages(): List<ExternalPage> = orderIds.mapNotNull { pageById(it) }

    fun includedOrderedPages(): List<ExternalPage> =
        orderedAllPages().filter { it.valid && it.id in includedIds }

    fun togglePageIncluded(id: String) {
        val p = pageById(id) ?: return
        if (!p.valid || confirming) return
        includedIds = if (id in includedIds) includedIds - id else includedIds + id
        saveError = null
    }

    fun confirmSkipInvalid() {
        skipInvalidConfirmed = true
    }

    fun sortByFileName() {
        if (confirming) return
        orderIds = orderIds.map { it to (pageById(it)?.displayName ?: "") }
            .sortedWith { a, b ->
                val c = NaturalOrder.compare(a.second, b.second)
                if (c != 0) c else (pageById(a.first)?.originalIndex ?: 0).compareTo(pageById(b.first)?.originalIndex ?: 0)
            }.map { it.first }
    }

    fun reverseOrder() {
        if (confirming) return
        orderIds = orderIds.reversed()
    }

    fun restoreOriginalOrder() {
        if (confirming) return
        orderIds = pages.sortedBy { it.originalIndex }.map { it.id }
    }

    /** 长按拖动或上移/下移：把某页移动到新的下标位置（所有页一起参与，保持其余相对顺序）。 */
    fun movePageTo(id: String, toIndex: Int) {
        if (confirming) return
        val from = orderIds.indexOf(id)
        if (from < 0) return
        val target = toIndex.coerceIn(0, orderIds.size - 1)
        if (target == from) return
        val list = orderIds.toMutableList()
        list.add(target, list.removeAt(from))
        orderIds = list
    }

    fun movePageBy(id: String, delta: Int) {
        val from = orderIds.indexOf(id)
        if (from >= 0) movePageTo(id, from + delta)
    }

    // ---------- 已有章节改号草稿 ----------

    fun setRenumberInput(chapterId: Long, raw: String) {
        if (confirming) return
        val map = renumberInputs.toMutableMap()
        if (raw.isEmpty()) map.remove(chapterId) else map[chapterId] = raw
        renumberInputs = map
        saveError = null
    }

    fun clearRenumbers() {
        renumberInputs = emptyMap()
    }

    fun renumberRows(): List<RenumberRow> {
        val base = targetChapters
        val parsed = base.mapNotNull { ch ->
            val p = ChapterNumbering.parseTitle(ch.title) ?: return@mapNotNull null
            Triple(ch, p, renumberInputs[ch.id].orEmpty())
        }
        val previews = HashMap<Long, String>()
        val prelimErrors = HashMap<Long, String>()
        for ((ch, _, input) in parsed) {
            if (input.isEmpty()) {
                previews[ch.id] = ch.title
                continue
            }
            if (!input.all { it in '0'..'9' }) {
                prelimErrors[ch.id] = "只能输入数字 0～9"
                previews[ch.id] = ch.title
                continue
            }
            val n = input.toLongOrNull()
            if (n == null) {
                prelimErrors[ch.id] = "序号超出允许范围"
                previews[ch.id] = ch.title
                continue
            }
            if (n <= 0L) {
                prelimErrors[ch.id] = "序号必须是正整数"
                previews[ch.id] = ch.title
                continue
            }
            val nt = ChapterNumbering.replaceNumber(ch.title, n)
            if (nt == null) {
                prelimErrors[ch.id] = "该章节没有明确编号，无法改号"
                previews[ch.id] = ch.title
            } else {
                previews[ch.id] = nt
            }
        }
        // 互相重号：标明冲突；是否阻止确认见 blockingRenumberErrors
        val groups = parsed.map { (ch, _, _) -> ch to ChapterNumbering.numberOrNull(previews[ch.id] ?: ch.title) }
            .filter { it.second != null }.groupBy({ it.second!! }, { it.first })
        val dupErrors = HashMap<Long, String>()
        for ((num, list) in groups) {
            if (list.size <= 1) continue
            for (ch in list) {
                val other = list.first { it.id != ch.id }
                val unit = ChapterNumbering.parseTitle(ch.title)?.unit ?: "话"
                dupErrors[ch.id] = ChapterNumbering.duplicateMessage(num, unit, previews[other.id] ?: other.title)
            }
        }
        return parsed.map { (ch, _, input) ->
            val err = prelimErrors[ch.id] ?: dupErrors[ch.id]
            RenumberRow(
                chapterId = ch.id,
                originalTitle = ch.title,
                input = input,
                previewTitle = previews[ch.id] ?: ch.title,
                error = err,
                modified = input.isNotEmpty() && previews[ch.id] != null && previews[ch.id] != ch.title,
            )
        }
    }

    /** 只有本次真正改过号、且格式错误或造成重号的条目才阻止确认；旧书库原有重号只提示不扩大阻止。 */
    private fun blockingRenumberErrors(rows: List<RenumberRow>): List<String> {
        val modifiedIds = rows.filter { it.input.isNotEmpty() }.map { it.chapterId }.toSet()
        if (modifiedIds.isEmpty()) return emptyList()
        val previewNums = rows.associate { it.chapterId to ChapterNumbering.numberOrNull(it.previewTitle) }
        val groups = previewNums.filterValues { it != null }.entries.groupBy({ it.value!! }, { it.key })
        val out = LinkedHashSet<String>()
        for (row in rows) {
            if (row.chapterId !in modifiedIds) continue
            if (row.error != null) out.add("改号「${row.originalTitle}」：${row.error}")
            val num = previewNums[row.chapterId]
            if (num != null && (groups[num]?.size ?: 0) > 1) {
                val otherRow = rows.firstOrNull { it.chapterId != row.chapterId && previewNums[it.chapterId] == num }
                if (otherRow != null) {
                    val unit = ChapterNumbering.parseTitle(row.originalTitle)?.unit ?: "话"
                    out.add("改号「${row.originalTitle}」：" + ChapterNumbering.duplicateMessage(num, unit, otherRow.previewTitle))
                }
            }
        }
        return out.toList()
    }

    // ==================== 派生预览 ====================

    private fun effectiveTitleFor(ch: ChapterEntity): String {
        val input = renumberInputs[ch.id].orEmpty()
        if (input.isEmpty()) return ch.title
        if (!input.all { it in '0'..'9' }) return ch.title
        val n = input.toLongOrNull()?.takeIf { it > 0 } ?: return ch.title
        return ChapterNumbering.replaceNumber(ch.title, n) ?: ch.title
    }

    fun effectiveSlots(): List<ChapterNumbering.ChapterSlot> {
        if (destination == Destination.NEW) return emptyList()
        return targetChapters.mapIndexed { i, ch ->
            ChapterNumbering.ChapterSlot(ch.id, effectiveTitleFor(ch), i)
        }
    }

    fun currentInsertionIndex(): Int? {
        if (destination == Destination.NEW) return 0
        if (destination != Destination.EXISTING) return 0
        val slots = effectiveSlots()
        if (slots.isEmpty()) return 0
        val a = anchor ?: return null
        return ChapterNumbering.resolveInsertIndex(slots, a)
    }

    fun currentStyle(): ChapterNumbering.TextStyle {
        if (destination != Destination.EXISTING) return ChapterNumbering.defaultNewBookStyle()
        val idx = currentInsertionIndex() ?: 0
        return ChapterNumbering.styleForInsertion(effectiveSlots(), idx)
    }

    fun currentRange(): ChapterNumbering.RangeInfo? {
        if (destination == null) return null
        if (destination == Destination.NEW) return ChapterNumbering.computeRange(emptyList(), 0)
        if (destination != Destination.EXISTING) return null
        val idx = currentInsertionIndex() ?: return null
        return ChapterNumbering.computeRange(effectiveSlots(), idx)
    }

    /** 手填序号解析：返回 null 表示留空自动；失败原因通过 [chapterNumberInputError] 与 confirmErrors 展示。 */
    fun manualNumberOrError(): Pair<Long?, String?> {
        val raw = chapterNumberInput
        if (raw.isEmpty()) return null to null
        if (!raw.all { it in '0'..'9' }) return null to "序号只能输入数字 0～9"
        val n = raw.toLongOrNull() ?: return null to "序号超出允许范围"
        if (n <= 0L) return null to "序号必须是正整数"
        return n to null
    }

    fun currentChosenNumber(): Long? {
        val (manual, err) = manualNumberOrError()
        if (err != null) return null
        if (manual != null) return manual
        return currentRange()?.defaultNumber
    }

    fun currentFinalTitle(): String? {
        val n = currentChosenNumber() ?: return null
        val style = currentStyle()
        return ChapterNumbering.renderTitle(style, n, subtitle)
    }

    fun currentDuplicateOf(): String? {
        if (destination != Destination.EXISTING) return null
        if (targetComicId == null || targetLoading) return null
        val inc = includedOrderedPages()
        if (inc.isEmpty()) return null
        if (inc.any { it.sha256 == null }) return null
        val digest = ChapterContentDigest.combine(inc.map { it.sha256!! })
        return targetDigests.firstOrNull { it.second == digest }?.first
    }

    /** 建议序号是否可采用：返回（是否可用，不可用原因） */
    fun adoptSuggestionState(): Pair<Boolean, String?> {
        val n = suggestedNumber ?: return false to null
        if (destination == null) return false to "请先选择导入去向"
        if (destination == Destination.NEW) {
            val r = ChapterNumbering.computeRange(emptyList(), 0)
            ChapterNumbering.validateNumberInRange(n, r)?.let { return false to it }
            return true to null
        }
        if (destination == Destination.EXISTING) {
            if (targetComicId == null) return false to "请先选择目标漫画"
            if (targetLoading) return false to "正在读取目标书…"
            val idx = currentInsertionIndex() ?: return false to "请先选择插入位置"
            val range = ChapterNumbering.computeRange(effectiveSlots(), idx) ?: return false to "请先选择插入位置"
            ChapterNumbering.validateNumberInRange(n, range)?.let { return false to it }
            val style = currentStyle()
            ChapterNumbering.firstDuplicateFor(n, effectiveSlots())?.let { dup ->
                return false to ChapterNumbering.duplicateMessage(n, style.unit, dup.title)
            }
            return true to null
        }
        return false to null
    }

    fun adoptSuggestedNumber() {
        val n = suggestedNumber ?: return
        val (ok, _) = adoptSuggestionState()
        if (!ok) return
        chapterNumberInput = n.toString()
        chapterNumberInputError = null
        saveError = null
    }

    fun sameTitleCandidates(): List<ExternalComicOption> {
        val q = newBookTitle.trim()
        if (q.isEmpty()) return emptyList()
        return comicOptions.filter { it.card.comic.title == q }
    }

    fun filteredComicOptions(): List<ExternalComicOption> {
        val q = bookQuery.trim()
        val list = if (q.isEmpty()) comicOptions else comicOptions.filter { it.card.comic.title.contains(q, ignoreCase = true) }
        return list.sortedWith { a, b ->
            val ae = a.card.comic.title.equals(q, ignoreCase = true)
            val be = b.card.comic.title.equals(q, ignoreCase = true)
            if (ae != be) (if (ae) -1 else 1) else NaturalOrder.compare(a.card.comic.title, b.card.comic.title)
        }
    }

    fun insertPositionLabel(): String {
        if (destination == Destination.NEW) return "作为新书的第一话"
        if (destination != Destination.EXISTING) return "未选择"
        val slots = effectiveSlots()
        if (slots.isEmpty()) return "空书：将作为第一话"
        val idx = currentInsertionIndex() ?: return "请选择插入位置"
        if (anchor is ChapterNumbering.InsertPoint.AppendEnd || idx >= slots.size) {
            val last = slots.lastOrNull()
            return "全书末尾" + (if (last != null) " · 「${last.title}」之后" else "")
        }
        val before = slots.getOrNull(idx)
        val prev = slots.getOrNull(idx - 1)
        return when {
            prev != null && before != null -> "「${prev.title}」与「${before.title}」之间"
            before != null -> "「${before.title}」之前"
            else -> "全书末尾"
        }
    }

    /** 当前阻止确认的全部原因（空表示可确认）。 */
    fun confirmErrors(): List<String> {
        val errs = ArrayList<String>()
        if (confirming) {
            errs.add("正在保存，请稍候…")
            return errs
        }
        val st = stage
        if (st !is Stage.Confirm) return errs
        if (prefs.currentMode != com.mancang.shelf.data.AppMode.AUTHOR) {
            errs.add("当前为读者模式，请切换到作者模式后继续")
        }
        val badPages = pages.count { !it.valid }
        if (badPages > 0 && !skipInvalidConfirmed) {
            errs.add("有 $badPages 张图片损坏或格式不支持，请先确认「跳过这几张」")
        }
        val inc = includedOrderedPages()
        if (inc.isEmpty()) errs.add("至少需要保留一张可导入的图片")
        val dest = destination
        if (dest == null) {
            errs.add("请选择导入去向")
            return errs
        }
        if (dest == Destination.NEW) {
            if (newBookTitle.trim().isEmpty()) errs.add("请填写漫画名称")
            val same = sameTitleCandidates()
            if (same.isNotEmpty() && sameTitleDecision == null) {
                errs.add("已存在同名漫画《${same.first().card.comic.title}》：请选择「改为给已有漫画新增一话」或「继续新建同名漫画」")
            }
        } else {
            if (targetComicId == null) {
                errs.add("请选择要新增一话的漫画")
            } else if (targetLoading) {
                errs.add("正在核对目标书章节内容…")
            } else if (targetMissing) {
                errs.add("目标漫画已不存在或已移入回收站，请重新选择目标书")
            } else if (insertionModeMiddle && targetChapters.isNotEmpty() && anchor == null) {
                errs.add("请选择插入位置")
            } else if (targetChapters.isNotEmpty() && anchor != null && currentInsertionIndex() == null) {
                errs.add("插入位置对应的章节已不存在，请重新选择插入位置")
            }
            if (bookQuery.isBlank() && targetChapters.isEmpty() && !targetLoading && targetComicId != null && !targetMissing) {
                // 空书是合法目标（新话作为第一话），不报错
            }
        }
        // 改号草稿错误
        val rows = if (dest == Destination.EXISTING) renumberRows() else emptyList()
        errs.addAll(blockingRenumberErrors(rows))
        // 插入位置 / 章节序号 / 重号
        val idx = currentInsertionIndex()
        if (idx != null && (dest == Destination.NEW || targetComicId != null)) {
            val range = currentRange()
            if (range != null) {
                if (!range.hasAvailableNumber) {
                    errs.add(ChapterNumbering.NO_AVAILABLE_MSG)
                } else {
                    val (manual, manualErr) = manualNumberOrError()
                    if (chapterNumberInputError != null) {
                        errs.add(chapterNumberInputError!!)
                    } else if (manualErr != null) {
                        errs.add(manualErr)
                    } else if (manual != null) {
                        ChapterNumbering.validateNumberInRange(manual, range)?.let { errs.add(it) }
                    } else {
                        ChapterNumbering.validateDefaultNumber(range)?.let { errs.add(it) }
                    }
                    val chosen = currentChosenNumber()
                    if (chosen != null && manualErr == null && chapterNumberInputError == null) {
                        val slots = if (dest == Destination.EXISTING) effectiveSlots() else emptyList()
                        val style = currentStyle()
                        ChapterNumbering.firstDuplicateFor(chosen, slots)?.let { dup ->
                            errs.add(ChapterNumbering.duplicateMessage(chosen, style.unit, dup.title))
                        }
                    }
                }
            }
        }
        if (inc.isNotEmpty()) {
            val dup = currentDuplicateOf()
            if (dup != null) {
                errs.add("这组图片已在本书中：与「$dup」的图片内容与顺序完全相同，不会重复写入")
            }
            if (dest == Destination.EXISTING && !targetLoading && targetComicId != null) {
                val finalTitle = currentFinalTitle()
                if (finalTitle != null && ChapterNumbering.numberOrNull(finalTitle) == null) {
                    val cur = targetChapters
                    val same = cur.firstOrNull { it.title == finalTitle && ChapterNumbering.numberOrNull(it.title) == null }
                    if (same != null && dup == null) {
                        errs.add("已存在同名章节「$finalTitle」但内容不同，请修改话名")
                    }
                }
            }
        }
        if (saveError != null) errs.add(saveError!!)
        return errs.distinct()
    }

    fun canConfirm(): Boolean = confirmErrors().isEmpty()

    // ==================== 结束 / 取消 ====================

    fun cancelByUser() {
        when (stage) {
            is Stage.Committing -> return // 提交中禁止误报取消
            is Stage.Success -> {
                finishSuccess()
                return
            }
            else -> {}
        }
        cleanupSessionAndFinish(ExternalImportContract.cancelled(requestId), releaseLock = true)
    }

    fun closeError() {
        val st = stage as? Stage.Error
        cleanupSessionAndFinish(
            ExternalImportContract.failure(st?.status ?: ExternalImportContract.STATUS_FAILED, requestId),
            releaseLock = true,
        )
    }

    fun endAsDuplicate() {
        // 只有用户看过重复提示并主动选择「结束本次导入」才回传 duplicate
        cleanupSessionAndFinish(ExternalImportContract.failure(ExternalImportContract.STATUS_DUPLICATE, requestId), releaseLock = true)
    }

    fun finishSuccess() {
        val s = stage as? Stage.Success ?: return
        releaseExternalLockAndCleanup()
        finishRequest = ExternalImportContract.imported(s.summary.pageCount, requestId)
    }

    private fun cleanupSessionAndFinish(result: ExternalImportContract.ImportResult, releaseLock: Boolean) {
        generation++
        workJob?.cancel()
        commitJob?.cancel()
        targetJob?.cancel()
        confirming = false
        val dir = sessionDir
        sessionDir = null
        ExternalImportSessionRegistry.clearActiveImportSession(sessionId)
        if (dir != null) {
            viewModelScope.launch(Dispatchers.IO) { runCatching { dir.deleteRecursively() } }
        }
        if (releaseLock) releaseExternalLockAndCleanup()
        finishRequest = result
    }

    private fun releaseExternalLockAndCleanup() {
        if (lockHeld) {
            lockHeld = false
            ExternalImportSessionRegistry.release(acquiredSessionToken)
        }
        finishedCleanupDone = true
    }

    /** Activity / 内部页面在消费 finishRequest 后调用（释放外部互斥）。 */
    fun onResultConsumed() {
        releaseExternalLockAndCleanup()
    }

    // ==================== 确认提交 ====================

    fun confirm() {
        if (confirming) return
        val st = stage
        if (st !is Stage.Confirm) return
        val errs = confirmErrors()
        if (errs.isNotEmpty()) {
            saveError = errs.firstOrNull()
            return
        }
        val req = request ?: return
        val dest = destination ?: return
        val preparedNow = prepared ?: return
        val pagesNow = includedOrderedPages()
        if (pagesNow.isEmpty()) return
        val idx = currentInsertionIndex() ?: return
        val range = currentRange() ?: return
        val chosen = currentChosenNumber() ?: return
        val titleNow = currentFinalTitle() ?: return
        val styleNow = currentStyle()
        val manualNow = manualNumberOrError().first != null
        val anchorNow: ChapterNumbering.InsertPoint = when {
            dest == Destination.NEW -> ChapterNumbering.InsertPoint.AppendEnd
            targetChapters.isEmpty() -> ChapterNumbering.InsertPoint.AppendEnd
            insertionModeMiddle && anchor != null -> anchor!!
            else -> ChapterNumbering.InsertPoint.AppendEnd
        }
        val renumbersNow = if (dest == Destination.EXISTING) {
            renumberRows().mapNotNull { row ->
                if (row.input.isEmpty() || row.error != null) return@mapNotNull null
                val orig = ChapterNumbering.numberOrNull(row.originalTitle) ?: return@mapNotNull null
                val n = row.input.toLongOrNull() ?: return@mapNotNull null
                if (n <= 0L) null else if (n == orig) null else row.chapterId to (orig to n)
            }.toMap()
        } else emptyMap()
        val expected = if (dest == Destination.EXISTING) targetChapters.map { it.id to it.title } else emptyList()
        val targetId = if (dest == Destination.NEW) 0L else targetComicId ?: return
        val newTitle = newBookTitle.trim()
        val digest = ChapterContentDigest.combine(pagesNow.map { it.sha256 ?: "missing" })
        val gen = generation

        confirming = true
        saveError = null
        stage = Stage.Committing("正在准备保存…", 0.05f)
        commitJob = viewModelScope.launch {
            var createdFiles = ArrayList<File>()
            var dbCommitted = false
            val sessionDirNow = sessionDir
            try {
                val result: ChapterInsertResult = repo.runExclusive {
                    repo.requireAuthor()
                    withContext(Dispatchers.IO) {
                        mainHandler.post {
                            if (gen == generation && confirming && stage is Stage.Committing) {
                                stage = Stage.Committing("正在核对目标书与重复内容…", 0.15f)
                            }
                        }
                        // 提交前在互斥区再次查重（换书/目录变化也能拦住）
                        if (targetId > 0L) {
                            val comic = repo.getComic(targetId)
                                ?: throw ChapterDirectoryChangedException("要导入的目标漫画已不存在或已移入回收站，请重新选择")
                            val freshChapters = repo.listChapters(targetId)
                            if (freshChapters.map { it.id to it.title } != expected) {
                                throw ChapterDirectoryChangedException("目标书目录在预览后发生了变化，请核对最新目录后重新确认")
                            }
                            val digs = targetDigestsFor(freshChapters)
                            digs.firstOrNull { it.second == digest }?.let { dup ->
                                throw ChapterDuplicateContentException(dup.first)
                            }
                        }
                        val libDir = repo.imageStore.libraryDir
                        val totalBytes = pagesNow.sumOf { it.size.coerceAtLeast(0L) }
                        val usable = libDir.usableSpace
                        if (usable in 0 until totalBytes + ExternalImporter.MARGIN_BYTES) {
                            throw ChapterValidationException(
                                "存储空间不足：保存图片还需要约 ${com.mancang.shelf.data.BackupManager.formatBytes(totalBytes)}，" +
                                    "当前可用 ${com.mancang.shelf.data.BackupManager.formatBytes(usable)}（需预留 32MB 余量）"
                            )
                        }
                        // 记录最终唯一文件名清单（进程中断后按此核验 DB 引用）
                        val finalNames = pagesNow.map { p ->
                            var name: String
                            do {
                                val ext = p.ext.lowercase().let { if (it == "jpeg") "jpg" else it }.takeIf { it in setOf("jpg", "png", "webp") } ?: "jpg"
                                name = UUID.randomUUID().toString().replace("-", "").take(16) + "." + ext
                            } while (repo.imageStore.pageFile(name).exists())
                            name
                        }
                        // v3.52：仅新建作品时，把 V1 随请求携带的封面 / 详情图写入 covers/（与正文图片同一提交保护）
                        val finalArtNames = ArrayList<String>()
                        var newCoverName: String? = null
                        var newDetailName: String? = null
                        if (targetId == 0L) {
                            preparedNow.cover?.let { art ->
                                val name = repo.imageStore.saveCoverFromFile(File(art.filePath), maxSize = 1200, prefix = "cover_")
                                    ?: throw IllegalStateException("新书封面保存失败（${art.displayName}）")
                                newCoverName = name
                                finalArtNames.add(name)
                                createdFiles.add(repo.imageStore.coverFile(name))
                            }
                            preparedNow.detail?.let { art ->
                                val name = repo.imageStore.saveCoverFromFile(File(art.filePath), maxSize = 2000, prefix = "detail_")
                                    ?: throw IllegalStateException("新书详情图保存失败（${art.displayName}）")
                                newDetailName = name
                                finalArtNames.add(name)
                                createdFiles.add(repo.imageStore.coverFile(name))
                            }
                        }
                        // 提交前落盘 preparing 清单（含最终唯一文件名）；写失败时尚未复制任何正文图片，直接终止可安全回滚
                        if (sessionDirNow != null) {
                            val wrote = ExternalImportStore.writeManifest(
                                sessionDirNow,
                                IncomingManifest(
                                    sessionId = sessionId,
                                    state = "preparing",
                                    finalPageFiles = finalNames,
                                    finalArtFiles = finalArtNames,
                                    createdAt = System.currentTimeMillis(),
                                ),
                            )
                            if (!wrote) throw IllegalStateException("无法写入导入清单，已停止保存")
                        }

                        var zip: ZipFile? = null
                        try {
                            if (preparedNow.isZip) {
                                zip = ZipFile(File(preparedNow.archivePath ?: throw IllegalStateException("压缩包副本丢失")))
                            }
                            pagesNow.forEachIndexed { i, p ->
                                mainHandler.post {
                                    if (gen == generation && confirming && stage is Stage.Committing) {
                                        stage = Stage.Committing("正在写入图片 ${i + 1} / ${pagesNow.size}…", 0.2f + 0.5f * (i.toFloat() / pagesNow.size))
                                    }
                                }
                                val dst = repo.imageStore.pageFile(finalNames[i])
                                if (p.sourceKind == "zip") {
                                    val e = zip?.getEntry(p.zipEntry ?: "") ?: throw IllegalStateException("压缩包条目丢失：${p.displayName}")
                                    zip!!.getInputStream(e).use { input -> dst.outputStream().use { out -> input.copyTo(out) } }
                                } else {
                                    val src = File(p.sourcePath ?: throw IllegalStateException("暂存图片丢失：${p.displayName}"))
                                    if (!src.exists()) throw IllegalStateException("暂存图片丢失：${p.displayName}")
                                    src.inputStream().use { input -> dst.outputStream().use { out -> input.copyTo(out) } }
                                }
                                createdFiles.add(dst)
                                val thumbDst = repo.imageStore.thumbFile(finalNames[i])
                                val thumbSrc = p.thumbPath?.let { File(it) }
                                val thumbOk = if (thumbSrc != null && thumbSrc.exists()) {
                                    runCatching { thumbSrc.copyTo(thumbDst, overwrite = true); true }.getOrDefault(false)
                                } else repo.imageStore.generateThumb(dst, thumbDst)
                                if (!thumbOk) throw IllegalStateException("生成缩略图失败：${p.displayName}")
                                createdFiles.add(thumbDst)
                            }
                            val insertReq = ChapterInsertRequest(
                                comicId = targetId,
                                comicTitle = newTitle,
                                shelfCopy = shelfCopy,
                                anchor = anchorNow,
                                title = titleNow,
                                number = chosen,
                                pages = pagesNow.mapIndexed { i, p -> NewChapterPage(finalNames[i], p.displayName, p.width, p.height) },
                                renumbers = renumbersNow,
                                expectedChapters = expected,
                                contentDigest = digest,
                                newCoverFileName = newCoverName,
                                newDetailFileName = newDetailName,
                            )
                            mainHandler.post {
                                if (gen == generation && confirming && stage is Stage.Committing) {
                                    stage = Stage.Committing("正在保存数据…", 0.8f)
                                }
                            }
                            val res = repo.insertChapterTransactional(insertReq)
                            dbCommitted = true
                            res
                        } finally {
                            runCatching { zip?.close() }
                        }.let { res ->
                            // 事务已提交：写完成标记 / 清理临时目录独立处理，即使失败也不删除正式图片
                            try {
                                sessionDirNow?.let {
                                    ExternalImportStore.writeManifest(
                                        it,
                                        IncomingManifest(
                                            sessionId = sessionId,
                                            state = "committed",
                                            finalPageFiles = finalNames,
                                            finalArtFiles = finalArtNames,
                                            createdAt = System.currentTimeMillis(),
                                        ),
                                    )
                                }
                            } catch (_: Throwable) {
                            }
                            try {
                                sessionDirNow?.deleteRecursively()
                            } catch (_: Throwable) {
                            }
                            ExternalImportSessionRegistry.clearActiveImportSession(sessionId)
                            res
                        }
                    }
                }
                if (gen != generation) return@launch
                confirming = false
                val summary = ImportSuccessSummary(
                    comicId = result.comicId,
                    chapterId = result.chapterId,
                    comicTitle = result.comicTitle,
                    chapterTitle = result.chapterTitle,
                    pageCount = result.pageCount,
                    newComic = targetId == 0L,
                )
                stage = Stage.Success(summary)
            } catch (e: CancellationException) {
                if (!dbCommitted) {
                    createdFiles.forEach { runCatching { it.delete() } }
                }
                throw e
            } catch (e: Throwable) {
                if (!dbCommitted) {
                    createdFiles.forEach { runCatching { if (it.exists()) it.delete() } }
                    sessionDirNow?.let {
                        runCatching { ExternalImportStore.writeManifest(it, IncomingManifest(sessionId, "preview", createdAt = System.currentTimeMillis())) }
                    }
                }
                if (gen != generation) return@launch
                confirming = false
                when (e) {
                    is SecurityException -> {
                        saveError = "已退出作者模式：请先切换到作者模式，再点确认保存。"
                        stage = Stage.Confirm()
                    }
                    is ChapterDuplicateContentException -> {
                        refreshTarget(clearRenumbers = false)
                        saveError = null
                        stage = Stage.Confirm("这组图片已在本书中：与「${e.existingTitle}」内容完全相同且顺序一致")
                    }
                    is ChapterDirectoryChangedException -> {
                        refreshTarget(clearRenumbers = true) {
                            stage = Stage.Confirm(e.message ?: "目标书目录已变化，已刷新预览，请重新确认")
                        }
                    }
                    is ChapterValidationException -> {
                        refreshTarget(clearRenumbers = false)
                        saveError = e.message
                        stage = Stage.Confirm()
                    }
                    else -> {
                        saveError = "保存失败：${e.message ?: "未知错误"}。书库没有改动，可重试或取消。"
                        stage = Stage.Confirm()
                    }
                }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        generation++
        workJob?.cancel()
        commitJob?.cancel()
        targetJob?.cancel()
        // 未提交的会话交给启动恢复按清单与 DB 引用核验；已提交的文件绝不在这里删除
        releaseExternalLockAndCleanup()
    }
}