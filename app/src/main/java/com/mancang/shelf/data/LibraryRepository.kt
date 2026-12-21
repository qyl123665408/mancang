package com.mancang.shelf.data

import android.net.Uri
import androidx.room.withTransaction
import com.mancang.shelf.util.ChapterNaming
import com.mancang.shelf.util.Format
import com.mancang.shelf.util.PageRef
import com.mancang.shelf.util.ProgressResolver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 图片管理页要提交的一张图片（id = 0 表示本次新导入）。 */
data class PageDraftItem(
    val id: Long,
    val fileName: String,
    val originalName: String,
    val width: Int,
    val height: Int,
)

data class ContinueTarget(val chapterId: Long, val chapterIndex: Int, val pageIndex: Int)

data class TrashData(
    val comics: List<DeletedComic> = emptyList(),
    val chapters: List<DeletedChapter> = emptyList(),
    val pages: List<DeletedPage> = emptyList(),
) {
    val total: Int get() = comics.size + chapters.size + pages.size
}

/**
 * 书架的全部业务操作：漫画 / 章节 / 图片三级管理、阅读进度、回收站与存储清理。
 * 所有删除都是软删除（deletedAt），进入回收站保留 30 天；彻底删除时才移除文件。
 */
class LibraryRepository(val db: AppDatabase, val imageStore: ImageStore) {
    private val comicDao = db.comicDao()
    private val chapterDao = db.chapterDao()
    private val pageDao = db.pageDao()
    private val progressDao = db.progressDao()

    /** 不随界面销毁的后台作用域：用于离开阅读页时把进度落盘。 */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // ---------- 观察 ----------
    fun observeCards(): Flow<List<ComicCard>> = comicDao.observeCards()
    fun observeComic(id: Long): Flow<ComicEntity?> = comicDao.observeById(id)
    fun observeChapters(comicId: Long): Flow<List<ChapterEntity>> = chapterDao.observeActive(comicId)
    fun observeChaptersWithCount(comicId: Long): Flow<List<ChapterWithCount>> = chapterDao.observeActiveWithCount(comicId)
    fun observePages(chapterId: Long): Flow<List<PageEntity>> = pageDao.observeActive(chapterId)
    fun observeProgress(comicId: Long): Flow<ProgressEntity?> = progressDao.observe(comicId)
    fun observeContinue(): Flow<ContinueInfo?> = progressDao.observeLatest()
    fun observeTrash(): Flow<TrashData> = combine(
        comicDao.observeDeleted(),
        chapterDao.observeDeleted(),
        pageDao.observeDeleted(),
    ) { comics, chapters, pages -> TrashData(comics, chapters, pages) }

    // ---------- 漫画 ----------
    suspend fun getComic(id: Long): ComicEntity? = comicDao.getActiveById(id)

    suspend fun createComic(title: String, description: String, coverUri: Uri?): Long {
        val cover = if (coverUri != null) {
            withContext(Dispatchers.IO) { imageStore.saveCoverFromUri(coverUri) }
        } else null
        val now = System.currentTimeMillis()
        return comicDao.insert(
            ComicEntity(
                title = title.trim(),
                description = description.trim(),
                coverFileName = cover,
                sortOrder = comicDao.maxSortOrder() + 1,
                createdAt = now,
                updatedAt = now,
            )
        )
    }

    suspend fun updateComicInfo(id: Long, title: String, description: String) {
        val c = comicDao.getActiveById(id) ?: return
        val newTitle = title.trim().ifBlank { c.title }
        comicDao.update(c.copy(title = newTitle, description = description.trim(), updatedAt = System.currentTimeMillis()))
    }

    suspend fun changeCoverFromUri(comicId: Long, uri: Uri): Boolean {
        val c = comicDao.getActiveById(comicId) ?: return false
        val newName = withContext(Dispatchers.IO) { imageStore.saveCoverFromUri(uri) } ?: return false
        val old = c.coverFileName
        comicDao.updateCover(comicId, newName, System.currentTimeMillis())
        if (old != null && old != newName) imageStore.deleteCover(old)
        return true
    }

    suspend fun saveComicOrder(orderedIds: List<Long>) {
        db.withTransaction {
            orderedIds.forEachIndexed { index, id -> comicDao.updateSortOrder(id, index) }
        }
    }

    /** 删除漫画 → 进回收站，保留 30 天。 */
    suspend fun deleteComic(comicId: Long) {
        comicDao.softDelete(comicId, System.currentTimeMillis())
    }

    // ---------- 章节 ----------
    suspend fun getChapter(id: Long): ChapterEntity? = chapterDao.getActiveById(id)
    suspend fun listChapters(comicId: Long): List<ChapterEntity> = chapterDao.getActive(comicId)

    /** 添加一话：自动生成 "第 N 话" 标题，排在该漫画最后。 */
    suspend fun addChapter(comicId: Long): Long {
        val existing = chapterDao.getActive(comicId)
        val title = ChapterNaming.nextDefaultTitle(existing.map { it.title })
        val now = System.currentTimeMillis()
        return chapterDao.insert(
            ChapterEntity(
                comicId = comicId,
                title = title,
                sortOrder = chapterDao.maxSortOrder(comicId) + 1,
                createdAt = now,
                updatedAt = now,
            )
        )
    }

    suspend fun renameChapter(id: Long, title: String) {
        val t = title.trim()
        if (t.isNotEmpty()) chapterDao.updateTitle(id, t, System.currentTimeMillis())
    }

    suspend fun deleteChapter(id: Long) {
        chapterDao.softDelete(id, System.currentTimeMillis())
    }

    suspend fun saveChapterOrder(orderedIds: List<Long>) {
        db.withTransaction {
            orderedIds.forEachIndexed { index, id -> chapterDao.updateSortOrder(id, index) }
        }
    }

    // ---------- 图片（编辑页） ----------
    suspend fun listPages(chapterId: Long): List<PageEntity> = pageDao.getActive(chapterId)

    /**
     * 保存一话的编辑结果：
     *  - 更新章节标题；
     *  - 新导入的图片按顺序插入（id = 0）；
     *  - 已有图片更新排序位置、原文件名（替换后的文件名也会更新）；
     *  - 被移除的已有图片进入回收站（软删除，文件保留以便恢复）；
     *  - 被替换掉的旧文件（obsoleteFiles）立即物理删除；
     *  - coverSourceFile 不为空时，把这张图复制为漫画封面。
     */
    suspend fun saveChapterEdit(
        chapterId: Long,
        title: String,
        drafts: List<PageDraftItem>,
        removedIds: List<Long>,
        coverSourceFile: String?,
        obsoleteFiles: List<String>,
    ) {
        val chapter = chapterDao.getActiveById(chapterId) ?: return
        val now = System.currentTimeMillis()
        db.withTransaction {
            if (title.trim().isNotEmpty()) chapterDao.updateTitle(chapterId, title.trim(), now)
            drafts.forEachIndexed { index, d ->
                if (d.id == 0L) {
                    pageDao.insert(
                        PageEntity(
                            chapterId = chapterId,
                            fileName = d.fileName,
                            originalName = d.originalName,
                            width = d.width,
                            height = d.height,
                            sortOrder = index,
                        )
                    )
                } else {
                    pageDao.updateForEdit(d.id, d.fileName, d.originalName, d.width, d.height, index)
                }
            }
            if (removedIds.isNotEmpty()) pageDao.softDelete(removedIds, now)
        }
        withContext(Dispatchers.IO) {
            obsoleteFiles.forEach { imageStore.deletePageFiles(it) }
            if (coverSourceFile != null) {
                val newCover = imageStore.saveCoverFromFile(imageStore.pageFile(coverSourceFile))
                if (newCover != null) {
                    val old = comicDao.getActiveById(chapter.comicId)?.coverFileName
                    comicDao.updateCover(chapter.comicId, newCover, System.currentTimeMillis())
                    if (old != null && old != newCover) imageStore.deleteCover(old)
                }
            }
        }
    }

    // ---------- 阅读进度 ----------
    suspend fun saveProgress(comicId: Long, chapterId: Long, pageId: Long, pageIndexHint: Int) {
        progressDao.upsert(ProgressEntity(comicId, chapterId, pageId, pageIndexHint, System.currentTimeMillis()))
    }

    /** 异步落盘进度（离开阅读页时调用，不阻塞界面返回）。 */
    fun saveProgressAsync(comicId: Long, chapterId: Long, pageId: Long, pageIndexHint: Int) {
        appScope.launch {
            runCatching { saveProgress(comicId, chapterId, pageId, pageIndexHint) }
        }
    }

    /**
     * 打开某一话时的起始图片下标：
     *  - 指定了 explicitPageId（如目录跳转）：定位到那张图；
     *  - 该话正是上次读到的章节：精确定位到记录的那张图；那张图被删了则定位到相邻可用图；
     *  - 否则从第一张开始。
     */
    suspend fun resolveStartIndex(comicId: Long, chapterId: Long, explicitPageId: Long? = null): Int {
        val pages = pageDao.getActive(chapterId)
        if (pages.isEmpty()) return 0
        val refs = pages.map { PageRef(it.id, it.sortOrder) }
        if (explicitPageId != null) return ProgressResolver.resolveIndex(refs, explicitPageId, null)
        val progress = progressDao.get(comicId)
        return if (progress != null && progress.chapterId == chapterId) {
            ProgressResolver.resolveIndex(refs, progress.pageId, progress.pageIndexHint)
        } else {
            0
        }
    }

    /** 「继续阅读」入口：回到上次读的章节与图片；否则第一话第一张；没有可用章节时返回 null。 */
    suspend fun resolveContinue(comicId: Long): ContinueTarget? {
        val chapters = chapterDao.getActive(comicId)
        if (chapters.isEmpty()) return null
        val progress = progressDao.get(comicId)
        if (progress != null) {
            val index = chapters.indexOfFirst { it.id == progress.chapterId }
            if (index >= 0) {
                val pages = pageDao.getActive(progress.chapterId)
                if (pages.isNotEmpty()) {
                    val pageIndex = ProgressResolver.resolveIndex(
                        pages.map { PageRef(it.id, it.sortOrder) },
                        progress.pageId,
                        progress.pageIndexHint,
                    )
                    return ContinueTarget(progress.chapterId, index, pageIndex)
                }
            }
        }
        for ((i, ch) in chapters.withIndex()) {
            if (pageDao.getActive(ch.id).isNotEmpty()) return ContinueTarget(ch.id, i, 0)
        }
        return null
    }

    // ---------- 回收站 ----------
    suspend fun restoreComic(id: Long) = comicDao.restore(id)
    suspend fun restoreChapter(id: Long) = chapterDao.restore(id)
    suspend fun restorePage(id: Long) = pageDao.restore(id)

    /** 彻底删除一本漫画及其所有文件（数据库级联删除章节与图片记录）。 */
    suspend fun purgeComic(id: Long) {
        val comic = comicDao.getAnyById(id) ?: return
        val files = pageDao.getAllFileNamesByComic(id)
        val cover = comic.coverFileName
        db.withTransaction {
            progressDao.delete(id)
            comicDao.hardDelete(id)
        }
        withContext(Dispatchers.IO) {
            files.forEach { imageStore.deletePageFiles(it) }
            imageStore.deleteCover(cover)
        }
    }

    suspend fun purgeChapter(id: Long) {
        val ch = chapterDao.getAnyById(id) ?: return
        val files = pageDao.getAllByChapter(id).map { it.fileName }
        db.withTransaction {
            val p = progressDao.get(ch.comicId)
            if (p != null && p.chapterId == id) progressDao.delete(ch.comicId)
            chapterDao.hardDelete(id)
        }
        withContext(Dispatchers.IO) { files.forEach { imageStore.deletePageFiles(it) } }
    }

    suspend fun purgePage(id: Long) {
        val page = pageDao.getAnyById(id) ?: return
        db.withTransaction { pageDao.hardDelete(id) }
        withContext(Dispatchers.IO) { imageStore.deletePageFiles(page.fileName) }
    }

    suspend fun emptyTrash() {
        comicDao.getAllDeleted().forEach { purgeComic(it.id) }
        chapterDao.getAllDeleted().forEach { purgeChapter(it.id) }
        pageDao.getAllDeleted().forEach { purgePage(it.id) }
    }

    /** 清理回收站里超过 30 天的内容。 */
    suspend fun purgeExpired(now: Long = System.currentTimeMillis()) {
        val cutoff = now - Format.TRASH_KEEP_DAYS * 24L * 3600 * 1000
        comicDao.getExpiredDeleted(cutoff).forEach { purgeComic(it.id) }
        chapterDao.getExpiredDeleted(cutoff).forEach { purgeChapter(it.id) }
        pageDao.getExpiredDeleted(cutoff).forEach { purgePage(it.id) }
    }

    // ---------- 存储 ----------
    fun storageStats(): ImageStore.StorageStats = imageStore.stats()

    /** 清理没有数据库记录引用的孤立文件，返回释放的字节数。 */
    suspend fun cleanupOrphans(): Long = withContext(Dispatchers.IO) {
        val referencedPages = pageDao.getAllFileNames().toSet()
        val referencedCovers = comicDao.getAllCoverNames().toSet()
        imageStore.cleanupOrphans(referencedPages, referencedCovers)
    }
}