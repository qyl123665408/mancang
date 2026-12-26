package com.mancang.shelf.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mancang.shelf.data.AppMode
import com.mancang.shelf.data.ChapterCoverBatchItem
import com.mancang.shelf.data.ChapterCoverBatchSource
import com.mancang.shelf.data.ChapterEntity
import com.mancang.shelf.data.ComicCard
import com.mancang.shelf.data.ExternalBookArtContract
import com.mancang.shelf.data.ExternalBookArtScanner
import com.mancang.shelf.data.ExternalImportContract
import com.mancang.shelf.data.ImageStore
import com.mancang.shelf.data.LibraryRepository
import com.mancang.shelf.data.ScannedExternalArtFile
import com.mancang.shelf.data.UserPreferences
import com.mancang.shelf.util.BatchChapterCoverMatch
import com.mancang.shelf.util.ExternalBookArtMatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/**
 * v3.52 外部「设置封面 / 详情图 / 章节缩略图」接口 V4 状态机：
 *  外部互斥 → 作者模式门禁 → 接收并校验传入图片 → 按 BOOK_TITLE / SELECT_BOOK 选已有作品 →
 *  匹配章节缩略图 → 用户确认 → LibraryRepository.saveComicArtwork 原子保存 → 回传 BookArtResult。
 * 不新建、不删除、不重导章节；未传入的图片保持原样；任一章节缩略图未匹配或冲突时禁止保存。
 */
class ExternalBookArtViewModel(
    private val appContext: Context,
    private val repo: LibraryRepository,
    private val prefs: UserPreferences,
    val request: ExternalBookArtContract.Request,
    private val token: String = UUID.randomUUID().toString().replace("-", "").take(16),
) : ViewModel() {

    private data class ScanBundle(
        val scan: com.mancang.shelf.data.ExternalBookArtScanOutcome,
        val cards: List<ComicCard> = emptyList(),
        val autoComicId: Long? = null,
        val autoChapters: List<ChapterEntity> = emptyList(),
    )

    var needsAuthor by mutableStateOf(false); private set
    var loading by mutableStateOf(true); private set
    var chaptersLoading by mutableStateOf(false); private set
    var selectingBook by mutableStateOf(true); private set
    var books by mutableStateOf<List<ComicCard>>(emptyList()); private set
    var bookQuery by mutableStateOf(""); private set
    var selectedComicId by mutableStateOf<Long?>(null); private set
    var selectedTitle by mutableStateOf(""); private set
    var chapters by mutableStateOf<List<ChapterEntity>>(emptyList()); private set

    var cover by mutableStateOf<ScannedExternalArtFile?>(null); private set
    var detail by mutableStateOf<ScannedExternalArtFile?>(null); private set
    var thumbs by mutableStateOf<List<ScannedExternalArtFile>>(emptyList()); private set

    var saving by mutableStateOf(false); private set
    var saveError by mutableStateOf<String?>(null); private set
    var finishResult by mutableStateOf<ExternalBookArtContract.BookArtResult?>(null); private set

    private var lockHeld = false
    private val sessionDir: File = File(appContext.cacheDir, "book_art_sessions/$token")

    init {
        lockHeld = ExternalImportSessionRegistry.tryAcquire(token)
        when {
            !lockHeld -> {
                loading = false
                finishResult = ExternalBookArtContract.failure(
                    ExternalImportContract.STATUS_BUSY,
                    request.requestId,
                    "已有另一份外部导入 / 设置请求正在处理，请稍后重试",
                )
            }
            prefs.currentMode == AppMode.READER -> {
                loading = false
                needsAuthor = true
            }
            else -> startScan()
        }
    }

    fun switchToAuthorAndContinue() {
        prefs.setMode(AppMode.AUTHOR)
        needsAuthor = false
        startScan()
    }

    private fun normalizeTitle(text: String): String =
        text.trim().replace(Regex("\\s+"), " ").lowercase()

    private fun startScan() {
        loading = true
        saveError = null
        viewModelScope.launch {
            val bundle = withContext(Dispatchers.IO) {
                val scan = ExternalBookArtScanner(appContext).scan(request, sessionDir)
                if (scan.error != null) return@withContext ScanBundle(scan)
                val cards = runCatching { repo.observeCards().first() }.getOrDefault(emptyList())
                val autoId = if (!request.selectBookMode) {
                    val norm = normalizeTitle(request.bookTitle)
                    val exact = cards.filter { normalizeTitle(it.comic.title) == norm }
                    if (exact.size == 1) exact.single().comic.id else null
                } else null
                val autoChapters = if (autoId != null) {
                    runCatching { repo.listChapters(autoId) }.getOrDefault(emptyList())
                } else emptyList()
                ScanBundle(scan, cards, autoId, autoChapters)
            }
            loading = false
            val scan = bundle.scan
            if (scan.error != null) {
                finishResult = ExternalBookArtContract.failure(
                    ExternalImportContract.STATUS_INVALID_INPUT,
                    request.requestId,
                    scan.error,
                )
                return@launch
            }
            cover = scan.cover
            detail = scan.detail
            thumbs = scan.thumbs
            books = bundle.cards
            if (books.isEmpty()) {
                finishResult = ExternalBookArtContract.failure(
                    ExternalImportContract.STATUS_INVALID_INPUT,
                    request.requestId,
                    "书库为空：没有可设置封面 / 详情图 / 章节缩略图的已有作品",
                )
                return@launch
            }
            val autoId = bundle.autoComicId
            if (autoId != null) {
                val card = books.firstOrNull { it.comic.id == autoId }
                selectedComicId = autoId
                selectedTitle = card?.comic?.title.orEmpty()
                chapters = bundle.autoChapters
                selectingBook = false
                chaptersLoading = false
            } else {
                selectedComicId = null
                selectedTitle = ""
                chapters = emptyList()
                selectingBook = true
                chaptersLoading = false
                bookQuery = if (request.selectBookMode) "" else request.bookTitle
            }
        }
    }

    fun updateBookQuery(value: String) {
        bookQuery = value
    }

    fun filteredBooks(): List<ComicCard> {
        val q = normalizeTitle(bookQuery)
        if (q.isEmpty()) return books
        return books.filter { normalizeTitle(it.comic.title).contains(q) }
    }

    fun selectComic(comicId: Long) {
        val card = books.firstOrNull { it.comic.id == comicId } ?: return
        selectedComicId = comicId
        selectedTitle = card.comic.title
        selectingBook = false
        chapters = emptyList()
        chaptersLoading = true
        saveError = null
        viewModelScope.launch {
            val chs = withContext(Dispatchers.IO) { runCatching { repo.listChapters(comicId) }.getOrDefault(emptyList()) }
            if (selectedComicId != comicId) return@launch
            chapters = chs
            chaptersLoading = false
        }
    }

    fun changeBook() {
        if (saving) return
        selectingBook = true
        selectedComicId = null
        selectedTitle = ""
        chapters = emptyList()
        chaptersLoading = false
        saveError = null
        bookQuery = if (request.selectBookMode) "" else request.bookTitle
    }

    /** 逐张章节缩略图的匹配结果（与 [thumbs] 按下标一一对应）。 */
    fun thumbMatches(): List<ExternalBookArtMatcher.Match> {
        if (thumbs.isEmpty()) return emptyList()
        val chapterModels = chapters.map { BatchChapterCoverMatch.Chapter(it.id, it.title) }
        val items = thumbs.mapIndexed { index, file -> ExternalBookArtMatcher.Item("t$index", file.displayName) }
        return ExternalBookArtMatcher.match(chapterModels, items, request.chapterNumbers)
    }

    fun matchedChapterIdFor(index: Int): Long? = thumbMatches().getOrNull(index)?.chapterId

    fun hasBlockingThumbIssues(): Boolean = thumbMatches().any { it.status != BatchChapterCoverMatch.Status.MATCHED }

    fun cancel() {
        if (finishResult != null) return
        finishResult = ExternalBookArtContract.cancelled(request.requestId)
    }

    fun save() {
        if (saving || selectedComicId == null || chaptersLoading) return
        val comicId = selectedComicId ?: return
        val matches = thumbMatches()
        if (matches.any { it.status != BatchChapterCoverMatch.Status.MATCHED }) {
            saveError = "章节缩略图存在未匹配或冲突，请修正文件名或 CHAPTER_NUMBERS 后重试；本次未保存任何内容"
            return
        }
        val items = thumbs.mapIndexed { index, file ->
            val chapterId = matches.getOrNull(index)?.chapterId
                ?: throw IllegalStateException("章节缩略图匹配状态异常")
            ChapterCoverBatchItem(chapterId, ChapterCoverBatchSource.FromFile(file.file))
        }
        saving = true
        saveError = null
        viewModelScope.launch {
            val res = runCatching {
                repo.saveComicArtwork(
                    comicId = comicId,
                    cover = cover?.let { ChapterCoverBatchSource.FromFile(it.file) },
                    detail = detail?.let { ChapterCoverBatchSource.FromFile(it.file) },
                    chapterCovers = items,
                    chapterCrop = ImageStore.CropSpec(mode = request.cropMode),
                )
            }
            saving = false
            res.onSuccess { r ->
                finishResult = ExternalBookArtContract.updated(
                    coverUpdated = r.coverUpdated,
                    detailUpdated = r.detailUpdated,
                    chapterCoverCount = r.chapterCoversUpdated,
                    requestId = request.requestId,
                )
            }.onFailure { e ->
                saveError = when (e) {
                    is SecurityException -> "已退出作者模式：请先切回作者模式，再重新打开设置封面请求"
                    else -> "保存失败：${e.message ?: "未知错误"}（本次未修改任何内容）"
                }
            }
        }
    }

    fun releaseLock() {
        if (lockHeld) {
            lockHeld = false
            ExternalImportSessionRegistry.release(token)
        }
    }

    private fun cleanupSession() {
        runCatching { sessionDir.deleteRecursively() }
    }

    override fun onCleared() {
        super.onCleared()
        releaseLock()
        cleanupSession()
    }
}