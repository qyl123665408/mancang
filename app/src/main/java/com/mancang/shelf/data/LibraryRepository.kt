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

/** 打开某一话时的精确起始位置：第几张图 + 图内位置比例。 */
data class StartPosition(val pageIndex: Int, val pageOffsetRatio: Float = 0f)

data class TrashData(
    val comics: List<DeletedComic> = emptyList(),
    val chapters: List<DeletedChapter> = emptyList(),
    val pages: List<DeletedPage> = emptyList(),
) {
    val total: Int get() = comics.size + chapters.size + pages.size
}

/** 作者编辑页对某一类封面的修改意图。 */
sealed interface CoverEdit {
    data object Keep : CoverEdit
    data object Remove : CoverEdit
    data class FromUri(val uri: Uri) : CoverEdit
}

/**
 * 漫画的全部业务操作：书库 / 个人书架、漫画 / 章节 / 图片管理、阅读进度与阅读状态、回收站与存储清理。
 *
 * 双模式权限（见 [UserPreferences.mode]）：
 *  - 读者模式：只能加入/移出个人书架、阅读并记录阅读进度与阅读状态、保存进度；
 *  - 作者模式：才能创建/修改漫画、章节、图片、作品顺序、双封面、删除、回收站、备份恢复与清理。
 * 作品内容的写操作在业务层统一用 [requireAuthor] 守卫（抛出 [SecurityException]），
 * 界面隐藏入口、导航拦截只是体验层的第一道防线。
 *
 * 所有删除都是软删除（deletedAt），进入回收站保留 30 天；彻底删除时才移除文件。
 */
class LibraryRepository(val db: AppDatabase, val imageStore: ImageStore, val prefs: UserPreferences) {
    private val comicDao = db.comicDao()
    private val chapterDao = db.chapterDao()
    private val pageDao = db.pageDao()
    private val progressDao = db.progressDao()
    private val readStateDao = db.readStateDao()

    /** 不随界面销毁的后台作用域：用于离开阅读页时把进度落盘。 */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** 业务层作者权限守卫：读者模式下任何修改作品内容 / 备份恢复 / 回收站的调用都会被拒绝。 */
    private fun requireAuthor() {
        if (prefs.currentMode != AppMode.AUTHOR) {
            throw SecurityException("当前为读者模式，请先切换到作者模式")
        }
    }

    // ---------- 观察 ----------
    fun observeCards(): Flow<List<ComicCard>> = comicDao.observeCards()
    fun observeCard(comicId: Long): Flow<ComicCard?> = comicDao.observeCard(comicId)
    fun observeComic(id: Long): Flow<ComicEntity?> = comicDao.observeById(id)
    fun observeShelf(): Flow<List<ShelfCard>> = comicDao.observeShelf()
    fun observeShelfAdded(comicId: Long): Flow<Long?> = comicDao.observeShelfAdded(comicId)
    fun observeChapters(comicId: Long): Flow<List<ChapterEntity>> = chapterDao.observeActive(comicId)
    fun observeChaptersWithCount(comicId: Long): Flow<List<ChapterWithCount>> = chapterDao.observeActiveWithCount(comicId)
    fun observeChaptersWithInfo(comicId: Long): Flow<List<ChapterWithInfo>> = chapterDao.observeActiveWithInfo(comicId)
    fun observePages(chapterId: Long): Flow<List<PageEntity>> = pageDao.observeActive(chapterId)
    fun observeProgress(comicId: Long): Flow<ProgressEntity?> = progressDao.observe(comicId)
    fun observeContinue(): Flow<ContinueInfo?> = progressDao.observeLatest()
    fun observeHistory(): Flow<List<HistoryItem>> = progressDao.observeHistory()
    fun observeTrash(): Flow<TrashData> = combine(
        comicDao.observeDeleted(),
        chapterDao.observeDeleted(),
        pageDao.observeDeleted(),
    ) { comics, chapters, pages -> TrashData(comics, chapters, pages) }

    // ---------- 漫画（作者） ----------
    suspend fun getComic(id: Long): ComicEntity? = comicDao.getActiveById(id)

    /**
     * 作者编辑页保存（comicId = null 表示新建）：
     * 先按草稿把新选的书架封面 / 详情大图存成 JPEG（失败则整体返回 null，不改数据库），
     * 再写入名称、简介与封面字段，最后删除被替换或移除的旧封面文件。
     */
    suspend fun saveComicEdit(
        comicId: Long?,
        title: String,
        description: String,
        shelfCover: CoverEdit,
        detailCover: CoverEdit,
    ): Long? {
        requireAuthor()
        val t = title.trim()
        if (t.isEmpty()) return null
        val d = description.trim()
        val now = System.currentTimeMillis()
        val existing = if (comicId != null) comicDao.getActiveById(comicId) else null
        if (comicId != null && existing == null) return null

        var newShelf: String? = existing?.coverFileName
        var newDetail: String? = existing?.detailCoverFileName
        when (shelfCover) {
            is CoverEdit.Keep -> {}
            is CoverEdit.Remove -> newShelf = null
            is CoverEdit.FromUri -> {
                val n = withContext(Dispatchers.IO) {
                    imageStore.saveCoverFromUri(shelfCover.uri, maxSize = 1200, prefix = "cover_")
                } ?: return null
                newShelf = n
            }
        }
        when (detailCover) {
            is CoverEdit.Keep -> {}
            is CoverEdit.Remove -> newDetail = null
            is CoverEdit.FromUri -> {
                val n = withContext(Dispatchers.IO) {
                    imageStore.saveCoverFromUri(detailCover.uri, maxSize = 2000, prefix = "detail_")
                }
                if (n == null) {
                    // 详情大图保存失败：清理本轮已经生成的书架封面，保持数据库不变
                    if (newShelf != existing?.coverFileName) imageStore.deleteCover(newShelf)
                    return null
                }
                newDetail = n
            }
        }

        val id = if (existing == null) {
            comicDao.insert(
                ComicEntity(
                    title = t,
                    description = d,
                    coverFileName = newShelf,
                    detailCoverFileName = newDetail,
                    sortOrder = comicDao.maxSortOrder() + 1,
                    createdAt = now,
                    updatedAt = now,
                )
            )
        } else {
            comicDao.updateInfo(existing.id, t, d, now)
            if (newShelf != existing.coverFileName) comicDao.updateCover(existing.id, newShelf, now)
            if (newDetail != existing.detailCoverFileName) comicDao.updateDetailCover(existing.id, newDetail, now)
            existing.id
        }
        withContext(Dispatchers.IO) {
            val oldShelf = existing?.coverFileName
            if (oldShelf != null && oldShelf != newShelf) imageStore.deleteCover(oldShelf)
            val oldDetail = existing?.detailCoverFileName
            if (oldDetail != null && oldDetail != newDetail) imageStore.deleteCover(oldDetail)
        }
        return id
    }

    suspend fun saveComicOrder(orderedIds: List<Long>) {
        requireAuthor()
        db.withTransaction {
            orderedIds.forEachIndexed { index, id -> comicDao.updateSortOrder(id, index) }
        }
    }

    /** 删除漫画 → 进回收站，保留 30 天。 */
    suspend fun deleteComic(comicId: Long) {
        requireAuthor()
        comicDao.softDelete(comicId, System.currentTimeMillis())
    }

    // ---------- 个人书架（读者 / 作者都可操作，只改关联不动作品） ----------
    suspend fun addToShelf(comicId: Long) {
        if (comicDao.getActiveById(comicId) == null) return
        if (comicDao.getShelfMember(comicId) == null) {
            comicDao.insertShelf(ShelfMemberEntity(comicId, System.currentTimeMillis()))
        }
    }

    /** 从个人书架移除：只删除 shelf_members 关联，漫画作品、图片、章节与阅读记录全部保留。 */
    suspend fun removeFromShelf(comicId: Long) {
        comicDao.deleteShelf(comicId)
    }

    // ---------- 章节（作者） ----------
    suspend fun getChapter(id: Long): ChapterEntity? = chapterDao.getActiveById(id)
    suspend fun listChapters(comicId: Long): List<ChapterEntity> = chapterDao.getActive(comicId)

    /** 添加一话：自动生成 "第 N 话" 标题，排在该漫画最后。 */
    suspend fun addChapter(comicId: Long): Long {
        requireAuthor()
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
        requireAuthor()
        val t = title.trim()
        if (t.isNotEmpty()) chapterDao.updateTitle(id, t, System.currentTimeMillis())
    }

    suspend fun deleteChapter(id: Long) {
        requireAuthor()
        chapterDao.softDelete(id, System.currentTimeMillis())
    }

    suspend fun saveChapterOrder(orderedIds: List<Long>) {
        requireAuthor()
        db.withTransaction {
            orderedIds.forEachIndexed { index, id -> chapterDao.updateSortOrder(id, index) }
        }
    }

    // ---------- 图片（编辑页，作者） ----------
    suspend fun listPages(chapterId: Long): List<PageEntity> = pageDao.getActive(chapterId)

    /**
     * 保存一话的编辑结果：
     *  - 更新章节标题；
     *  - 新导入的图片按顺序插入（id = 0）；
     *  - 已有图片更新排序位置、原文件名（替换后的文件名也会更新）；
     *  - 被移除的已有图片进入回收站（软删除，文件保留以便恢复）；
     *  - 被替换掉的旧文件（obsoleteFiles，仅包含仍留在草稿里的图片）在保存成功后物理删除；
     *  - coverSourceFile 不为空时，把这张图复制为书架封面。
     */
    suspend fun saveChapterEdit(
        chapterId: Long,
        title: String,
        drafts: List<PageDraftItem>,
        removedIds: List<Long>,
        coverSourceFile: String?,
        obsoleteFiles: List<String>,
    ) {
        requireAuthor()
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

    // ---------- 阅读进度 / 阅读状态（个人使用数据，读者与作者都可写） ----------
    suspend fun saveProgress(
        comicId: Long,
        chapterId: Long,
        pageId: Long,
        pageIndexHint: Int,
        pageOffsetRatio: Float = 0f,
    ) {
        progressDao.upsert(
            ProgressEntity(
                comicId = comicId,
                chapterId = chapterId,
                pageId = pageId,
                pageIndexHint = pageIndexHint,
                pageOffsetRatio = pageOffsetRatio.coerceIn(0f, 1f),
                updatedAt = System.currentTimeMillis(),
            )
        )
    }

    /** 异步落盘进度（离开阅读页时调用，不阻塞界面返回）。 */
    fun saveProgressAsync(
        comicId: Long,
        chapterId: Long,
        pageId: Long,
        pageIndexHint: Int,
        pageOffsetRatio: Float = 0f,
    ) {
        appScope.launch {
            runCatching { saveProgress(comicId, chapterId, pageId, pageIndexHint, pageOffsetRatio) }
        }
    }

    /** 打开某一话：该话还没有阅读状态时记为「阅读中」（已经是「已读」的保持不变）。 */
    suspend fun markChapterReading(comicId: Long, chapterId: Long) {
        val current = readStateDao.get(chapterId)
        if (current?.state == ReadState.READ) return
        if (current?.state == ReadState.READING) return
        readStateDao.upsert(
            ChapterReadStateEntity(
                chapterId = chapterId,
                comicId = comicId,
                state = ReadState.READING,
                updatedAt = System.currentTimeMillis(),
            )
        )
    }

    /** 读到本话末尾：标记为「已读」。 */
    suspend fun markChapterRead(comicId: Long, chapterId: Long) {
        val current = readStateDao.get(chapterId)
        if (current?.state == ReadState.READ) return
        readStateDao.upsert(
            ChapterReadStateEntity(
                chapterId = chapterId,
                comicId = comicId,
                state = ReadState.READ,
                updatedAt = System.currentTimeMillis(),
            )
        )
    }

    /**
     * 打开某一话时的精确起始位置：
     *  - 指定了 explicitPageId（如目录跳转）：定位到那张图，图内从顶部开始；
     *  - 该话正是上次读到的章节：精确定位到记录的那张图，并恢复图内位置比例（pageOffsetRatio）；
     *    那张图被删了则定位到相邻可用图（图内从顶部开始）；
     *  - 否则从第一张开始。
     */
    suspend fun resolveStartPosition(comicId: Long, chapterId: Long, explicitPageId: Long? = null): StartPosition {
        val pages = pageDao.getActive(chapterId)
        if (pages.isEmpty()) return StartPosition(0, 0f)
        val refs = pages.map { PageRef(it.id, it.sortOrder) }
        if (explicitPageId != null) return StartPosition(ProgressResolver.resolveIndex(refs, explicitPageId, null), 0f)
        val progress = progressDao.get(comicId)
        if (progress != null && progress.chapterId == chapterId) {
            val index = ProgressResolver.resolveIndex(refs, progress.pageId, progress.pageIndexHint)
            val ratio = if (pages.getOrNull(index)?.id == progress.pageId) progress.pageOffsetRatio.coerceIn(0f, 1f) else 0f
            return StartPosition(index, ratio)
        }
        return StartPosition(0, 0f)
    }

    suspend fun resolveStartIndex(comicId: Long, chapterId: Long, explicitPageId: Long? = null): Int =
        resolveStartPosition(comicId, chapterId, explicitPageId).pageIndex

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

    // ---------- 回收站（作者） ----------
    suspend fun restoreComic(id: Long) {
        requireAuthor()
        comicDao.restore(id)
    }

    suspend fun restoreChapter(id: Long) {
        requireAuthor()
        chapterDao.restore(id)
    }

    suspend fun restorePage(id: Long) {
        requireAuthor()
        pageDao.restore(id)
    }

    private suspend fun purgeComicInternal(id: Long) {
        val comic = comicDao.getAnyById(id) ?: return
        val files = pageDao.getAllFileNamesByComic(id)
        val cover = comic.coverFileName
        val detailCover = comic.detailCoverFileName
        db.withTransaction {
            progressDao.delete(id)
            comicDao.hardDelete(id)
        }
        withContext(Dispatchers.IO) {
            files.forEach { imageStore.deletePageFiles(it) }
            imageStore.deleteCover(cover)
            imageStore.deleteCover(detailCover)
        }
    }

    private suspend fun purgeChapterInternal(id: Long) {
        val ch = chapterDao.getAnyById(id) ?: return
        val files = pageDao.getAllByChapter(id).map { it.fileName }
        db.withTransaction {
            val p = progressDao.get(ch.comicId)
            if (p != null && p.chapterId == id) progressDao.delete(ch.comicId)
            chapterDao.hardDelete(id)
        }
        withContext(Dispatchers.IO) { files.forEach { imageStore.deletePageFiles(it) } }
    }

    private suspend fun purgePageInternal(id: Long) {
        val page = pageDao.getAnyById(id) ?: return
        db.withTransaction { pageDao.hardDelete(id) }
        withContext(Dispatchers.IO) { imageStore.deletePageFiles(page.fileName) }
    }

    /** 彻底删除一本漫画及其所有文件（数据库级联删除章节、图片记录、阅读状态与书架关联）。 */
    suspend fun purgeComic(id: Long) {
        requireAuthor()
        purgeComicInternal(id)
    }

    suspend fun purgeChapter(id: Long) {
        requireAuthor()
        purgeChapterInternal(id)
    }

    suspend fun purgePage(id: Long) {
        requireAuthor()
        purgePageInternal(id)
    }

    suspend fun emptyTrash() {
        requireAuthor()
        comicDao.getAllDeleted().forEach { purgeComicInternal(it.id) }
        chapterDao.getAllDeleted().forEach { purgeChapterInternal(it.id) }
        pageDao.getAllDeleted().forEach { purgePageInternal(it.id) }
    }

    /** 清理回收站里超过 30 天的内容（应用启动时自动执行，不属于作者编辑操作，不做模式限制）。 */
    suspend fun purgeExpired(now: Long = System.currentTimeMillis()) {
        val cutoff = now - Format.TRASH_KEEP_DAYS * 24L * 3600 * 1000
        comicDao.getExpiredDeleted(cutoff).forEach { purgeComicInternal(it.id) }
        chapterDao.getExpiredDeleted(cutoff).forEach { purgeChapterInternal(it.id) }
        pageDao.getExpiredDeleted(cutoff).forEach { purgePageInternal(it.id) }
    }

    // ---------- 存储（作者） ----------
    fun storageStats(): ImageStore.StorageStats = imageStore.stats()

    /** 清理没有数据库记录引用的孤立文件，返回释放的字节数（白名单同时包含书架封面与详情大图）。 */
    suspend fun cleanupOrphans(): Long {
        requireAuthor()
        return withContext(Dispatchers.IO) {
            val referencedPages = pageDao.getAllFileNames().toSet()
            val referencedCovers = (comicDao.getAllCoverNames() + comicDao.getAllDetailCoverNames()).toSet()
            imageStore.cleanupOrphans(referencedPages, referencedCovers)
        }
    }
}