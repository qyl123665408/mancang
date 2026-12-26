package com.mancang.shelf.data

import android.net.Uri
import androidx.room.withTransaction
import com.mancang.shelf.util.ChapterNaming
import com.mancang.shelf.util.ChapterNumbering
import com.mancang.shelf.util.Format
import com.mancang.shelf.util.PageRef
import com.mancang.shelf.util.PersonThumbRules
import com.mancang.shelf.util.ProgressResolver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicLong

/** 图片管理页要提交的一张图片（id = 0 表示本次新导入）。 */
data class PageDraftItem(
    val id: Long,
    val fileName: String,
    val originalName: String,
    val width: Int,
    val height: Int,
)

/** 保存图片管理草稿的结果：ok 为 true 时 cleanupPending 是提交成功后清理失败、待稍后重试的文件。 */
data class SaveChapterResult(
    val ok: Boolean,
    val cleanupPending: List<String> = emptyList(),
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

/** v3.52：设置封面 / 详情图 / 章节缩略图的结果统计。 */
data class ArtworkSaveResult(
    val coverUpdated: Boolean,
    val detailUpdated: Boolean,
    val chapterCoversUpdated: Int,
)

/** 2.1 章节封面设置页的保存意图。 */
sealed interface ChapterCoverEdit {
    /** 3.4 默认规则：自动 · 人物优先（倒数第二张起逐张检测，命中即裁剪 3:4；无人物回退倒数第二张无裁剪） */
    data object AutoPerson : ChapterCoverEdit
    /** 3.4 显式旧规则：自动使用倒数第二张有效图片（不检测人物、不裁剪） */
    data object AutoLegacySecondLast : ChapterCoverEdit
    /** 自动使用第一张有效图片 */
    data object AutoFirst : ChapterCoverEdit
    /** 从本话某张图片保存为章节缩略图（v3.54 默认原图比例；单章手动裁剪页会显式传 COVER CropSpec） */
    data class FromPage(val fileName: String, val crop: ImageStore.CropSpec = ImageStore.CropSpec()) : ChapterCoverEdit
    /** 从手机选择独立图片保存为章节缩略图（默认原图比例；手动裁剪页显式传 COVER CropSpec） */
    data class FromUri(val uri: Uri, val crop: ImageStore.CropSpec = ImageStore.CropSpec()) : ChapterCoverEdit
}

/** 3.0：待插入的一页（fileName 已是 library 目录下的唯一文件名，缩略图已由调用方生成）。 */
data class NewChapterPage(
    val fileName: String,
    val originalName: String,
    val width: Int = 1,
    val height: Int = 1,
)

/** 3.0：插入/新建一话的提交请求（预览校验与事务内校验共用同一套规则）。 */
data class ChapterInsertRequest(
    /** 0 表示新建漫画 */
    val comicId: Long,
    val comicTitle: String = "",
    val shelfCopy: Boolean = true,
    val anchor: ChapterNumbering.InsertPoint = ChapterNumbering.InsertPoint.AppendEnd,
    /** 最终章节标题（例如「第06章 重逢」） */
    val title: String,
    /** 最终使用的章节数字序号 */
    val number: Long,
    val pages: List<NewChapterPage>,
    /** 手动改号：章节 ID → (原编号, 新编号) */
    val renumbers: Map<Long, Pair<Long, Long>> = emptyMap(),
    /** 预览时的有效目录快照（按 sortOrder,id 升序）：章节 ID + 原标题；事务内不一致则拒绝并要求重新确认 */
    val expectedChapters: List<Pair<Long, String>> = emptyList(),
    /** 本次最终页序的内容摘要（同 [ChapterContentDigest]）；用于事务内再次查重 */
    val contentDigest: String = "",
    /** v3.52：新建作品时随书写入的封面 / 详情图文件名（已写入 covers/）；仅 comicId=0 时使用 */
    val newCoverFileName: String? = null,
    val newDetailFileName: String? = null,
)

data class ChapterInsertResult(
    val comicId: Long,
    val chapterId: Long,
    val insertedIndex: Int,
    val chapterTitle: String,
    val comicTitle: String,
    val pageCount: Int,
)

/** 预览后目标书目录发生变化（章节增删、改号/改名、顺序变化、目标失效）：停止写入并刷新预览。 */
class ChapterDirectoryChangedException(message: String) : Exception(message)

/** 章节编号范围/重复/同名等可展示给作者的校验失败。 */
class ChapterValidationException(message: String) : Exception(message)

/** 事务内再次查重发现图片内容与顺序与现有章节完全相同。 */
class ChapterDuplicateContentException(val existingTitle: String) :
    Exception("这组图片已在本书中：与「$existingTitle」的图片内容与顺序完全相同")

/**
 * 漫画的全部业务操作：书库 / 个人书架、漫画 / 章节 / 图片管理、章节封面、阅读进度与阅读状态、回收站与存储清理。
 *
 * 双模式权限（见 [UserPreferences.mode]）：
 *  - 读者模式：只能加入/移出个人书架、阅读并记录阅读进度与阅读状态、保存进度；
 *  - 作者模式：才能创建/修改漫画、章节、图片、作品顺序、双封面、章节封面、导入、删除、回收站、备份恢复与清理。
 * 作品内容的写操作在业务层统一用 [requireAuthor] 守卫（抛出 [SecurityException]），
 * 界面隐藏入口、导航拦截只是体验层的第一道防线。
 *
 * 所有删除都是软删除（deletedAt），进入回收站保留 30 天；彻底删除时才移除文件。
 *
 * 2.1 一致性增强：
 *  - [saveChapterEdit]：保存前冻结并校验草稿（章节归属、图片记录、文件存在），全部改动在一个事务内提交；
 *    任一步失败都保留原稿与原图；提交成功后才清理失去引用的旧文件，清理失败进入 [pendingDeleteFiles] 等待重试；
 *  - [taskLock]：备份、恢复、导入提交与清理互斥执行，避免清理正在使用的文件；
 *  - [saveProgressAsync]：带序号，较早发起的异步写入不会覆盖最后一次阅读位置。
 */
class LibraryRepository(val db: AppDatabase, val imageStore: ImageStore, val prefs: UserPreferences) {
    private val comicDao = db.comicDao()
    private val chapterDao = db.chapterDao()
    private val pageDao = db.pageDao()
    private val progressDao = db.progressDao()
    private val readStateDao = db.readStateDao()

    /** 不随界面销毁的后台作用域：用于离开阅读页时把进度落盘。 */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** 备份 / 恢复 / 导入提交 / 清理之间互斥，避免清理正在使用的文件。 */
    private val taskLock = Mutex()

    suspend fun <T> runExclusive(block: suspend () -> T): T = taskLock.withLock { block() }

    /** 提交成功但物理删除失败的文件（图片文件名 / 封面文件名），下次清理时重试。 */
    private val pendingDeletePageFiles = LinkedHashSet<String>()
    private val pendingDeleteCoverFiles = LinkedHashSet<String>()

    /** 业务层作者权限守卫：读者模式下任何修改作品内容 / 备份恢复 / 回收站的调用都会被拒绝。 */
    fun requireAuthor() {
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
            if (oldShelf != null && oldShelf != newShelf && !imageStore.deleteCover(oldShelf)) pendingDeleteCoverFiles.add(oldShelf)
            val oldDetail = existing?.detailCoverFileName
            if (oldDetail != null && oldDetail != newDetail && !imageStore.deleteCover(oldDetail)) pendingDeleteCoverFiles.add(oldDetail)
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

    /** 3.4 全集阅读：一次性取该作品全部有效章节（sortOrder, id）及各自的有效页（sortOrder, id），空章节由调用方过滤。 */
    suspend fun listChaptersWithPages(comicId: Long): List<Pair<ChapterEntity, List<PageEntity>>> {
        val chapters = chapterDao.getActive(comicId)
        return chapters.map { ch -> ch to pageDao.getActive(ch.id) }
    }

    /**
     * 添加一话（原「＋ 添加话 → 空白话」）：排在末尾，序号沿用原书格式与 2.4 节默认规则
     * （插入位置前一章序号 + 1；全书无编号按目录位置生成），并保证同书编号不重复。
     */
    suspend fun addChapter(comicId: Long): Long {
        requireAuthor()
        val existing = chapterDao.getActive(comicId)
        val slots = existing.map { ChapterNumbering.ChapterSlot(it.id, it.title, it.sortOrder) }
        val style = ChapterNumbering.styleForInsertion(slots, slots.size)
        val range = ChapterNumbering.computeRange(slots, slots.size)
        ChapterNumbering.validateDefaultNumber(range)?.let { throw IllegalStateException(it) }
        val number = range.defaultNumber ?: throw IllegalStateException(ChapterNumbering.NO_AVAILABLE_MSG)
        ChapterNumbering.firstDuplicateFor(number, slots)?.let { dup ->
            throw IllegalStateException(ChapterNumbering.duplicateMessage(number, style.unit, dup.title))
        }
        val title = ChapterNumbering.renderTitle(style, number, "")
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

    /** 统一校验：带明确编号的章节标题不能与同书其他有效章节的数字编号重复（格式/单位/副标题不能绕过）。 */
    private suspend fun requireUniqueChapterNumber(comicId: Long, title: String, excludeChapterId: Long?) {
        val parsed = ChapterNumbering.parseTitle(title) ?: return
        val dup = chapterDao.getActive(comicId).firstOrNull {
            it.id != excludeChapterId && ChapterNumbering.numberOrNull(it.title) == parsed.number
        }
        if (dup != null) {
            throw IllegalStateException(ChapterNumbering.duplicateMessage(parsed.number, parsed.unit, dup.title))
        }
    }

    suspend fun renameChapter(id: Long, title: String) {
        requireAuthor()
        val t = title.trim()
        if (t.isEmpty()) return
        val ch = chapterDao.getActiveById(id) ?: return
        requireUniqueChapterNumber(ch.comicId, t, excludeChapterId = id)
        chapterDao.updateTitle(id, t, System.currentTimeMillis())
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

    /**
     * 3.0：按插入位置保存一话（新建漫画 / 末尾追加 / 中间插入），并在同一事务里应用手动改号。
     *  - 事务内按 sortOrder,id 重读有效目录，与 [ChapterInsertRequest.expectedChapters] 快照比对；
     *    目录变化抛 [ChapterDirectoryChangedException]（整笔回滚，调用方刷新预览后重新确认）；
     *  - 复用 [ChapterNumbering] 校验范围、默认/手填序号、同书唯一与未编号章节同名冲突；
     *  - 末尾追加 new.sortOrder = 当前最大 sortOrder + 1；中间插入只更新发生位移的章节 sortOrder，
     *    保留旧章节 ID、页面、封面与阅读状态；
     *  - 新章节、页面、排序、手动改号全部在同一 Room 事务中提交或回滚；
     *  - 已写入的正式图片文件由调用方在事务失败时清理（本方法不删除任何图片文件）。
     */
    suspend fun insertChapterTransactional(req: ChapterInsertRequest): ChapterInsertResult {
        requireAuthor()
        if (req.pages.isEmpty()) throw ChapterValidationException("没有可导入的图片")
        if (req.pages.map { it.fileName }.toSet().size != req.pages.size) {
            throw ChapterValidationException("待写入的图片文件名重复")
        }
        if (req.number <= 0L) throw ChapterValidationException("章节序号必须是正整数")
        return db.withTransaction {
            if (prefs.currentMode != AppMode.AUTHOR) {
                throw SecurityException("当前为读者模式，请先切换到作者模式")
            }
            for (p in req.pages) {
                val f = imageStore.pageFile(p.fileName)
                if (!f.exists() || f.length() <= 0L) {
                    throw ChapterValidationException("待写入的图片文件缺失：${p.originalName.ifBlank { p.fileName }}")
                }
            }
            if (req.comicId == 0L) {
                req.newCoverFileName?.let { name ->
                    if (!imageStore.coverFile(name).isFile) throw ChapterValidationException("新书封面文件缺失或写入失败")
                }
                req.newDetailFileName?.let { name ->
                    if (!imageStore.coverFile(name).isFile) throw ChapterValidationException("新书详情图文件缺失或写入失败")
                }
            }
            val now = System.currentTimeMillis()
            val titleTrim = req.title.trim()
            if (titleTrim.isEmpty()) throw ChapterValidationException("章节名称不能为空")

            if (req.comicId == 0L) {
                val comicTitle = req.comicTitle.trim()
                if (comicTitle.isEmpty()) throw ChapterValidationException("请填写漫画名称")
                val titleNum = ChapterNumbering.numberOrNull(titleTrim)
                if (titleNum != null && titleNum != req.number) {
                    throw ChapterValidationException("章节标题与序号不一致，请重新核对")
                }
                val comicId = comicDao.insert(
                    ComicEntity(
                        title = comicTitle,
                        sortOrder = comicDao.maxSortOrder() + 1,
                        createdAt = now,
                        updatedAt = now,
                        coverFileName = req.newCoverFileName,
                        detailCoverFileName = req.newDetailFileName,
                    )
                )
                if (req.shelfCopy) comicDao.insertShelf(ShelfMemberEntity(comicId = comicId, addedAt = now))
                val chapterId = chapterDao.insert(
                    ChapterEntity(
                        comicId = comicId,
                        title = titleTrim,
                        sortOrder = 0,
                        createdAt = now,
                        updatedAt = now,
                    )
                )
                req.pages.forEachIndexed { order, p ->
                    pageDao.insert(
                        PageEntity(
                            chapterId = chapterId,
                            fileName = p.fileName,
                            originalName = p.originalName,
                            width = p.width.coerceAtLeast(1),
                            height = p.height.coerceAtLeast(1),
                            sortOrder = order,
                        )
                    )
                }
                return@withTransaction ChapterInsertResult(
                    comicId = comicId,
                    chapterId = chapterId,
                    insertedIndex = 0,
                    chapterTitle = titleTrim,
                    comicTitle = comicTitle,
                    pageCount = req.pages.size,
                )
            }

            val comic = comicDao.getActiveById(req.comicId)
                ?: throw ChapterDirectoryChangedException("要导入的目标漫画已不存在或已移入回收站，请重新选择")
            val fresh = chapterDao.getActive(req.comicId)
            val actualSnapshot = fresh.map { it.id to it.title }
            if (actualSnapshot != req.expectedChapters) {
                throw ChapterDirectoryChangedException("目标书目录在预览后发生了变化，请核对最新目录后重新确认")
            }
            val index = ChapterNumbering.resolveInsertIndex(
                fresh.map { ChapterNumbering.ChapterSlot(it.id, it.title, it.sortOrder) },
                req.anchor,
            ) ?: throw ChapterDirectoryChangedException("插入位置对应的章节已不存在，请重新选择插入位置")

            // 模拟应用作者的手动改号（只替换开头明确编号，保留副标题；不改其它记录）
            val effectiveTitles = LinkedHashMap<Long, String>()
            fresh.forEach { effectiveTitles[it.id] = it.title }
            for ((id, pair) in req.renumbers) {
                val (orig, newNum) = pair
                val ch = fresh.firstOrNull { it.id == id }
                    ?: throw ChapterDirectoryChangedException("要改号的章节已不存在，请重新确认")
                val curParsed = ChapterNumbering.parseTitle(ch.title)
                    ?: throw ChapterValidationException("章节「${ch.title}」没有明确编号，无法改号")
                if (curParsed.number != orig) {
                    throw ChapterDirectoryChangedException("章节「${ch.title}」的编号已变化，请重新确认")
                }
                if (newNum <= 0L) throw ChapterValidationException("章节序号必须是正整数")
                val nt = ChapterNumbering.replaceNumber(ch.title, newNum)
                    ?: throw ChapterValidationException("章节「${ch.title}」无法改号")
                effectiveTitles[id] = nt
            }
            val slots = fresh.map { ChapterNumbering.ChapterSlot(it.id, effectiveTitles[it.id] ?: it.title, it.sortOrder) }
            val style = ChapterNumbering.styleForInsertion(slots, index)

            // 手动改号后的编号不能与其他有效章节（含未改号章节）重复
            for (id in req.renumbers.keys) {
                val slot = slots.first { it.id == id }
                val num = slot.number ?: continue
                val other = slots.firstOrNull { it.id != id && it.number == num }
                if (other != null) {
                    throw ChapterValidationException(ChapterNumbering.duplicateMessage(num, style.unit, other.title))
                }
            }
            // 新章节序号：范围 + 同书唯一
            val range = ChapterNumbering.computeRange(slots, index)
            ChapterNumbering.validateNumberInRange(req.number, range)?.let { throw ChapterValidationException(it) }
            ChapterNumbering.firstDuplicateFor(req.number, slots)?.let { dup ->
                throw ChapterValidationException(ChapterNumbering.duplicateMessage(req.number, style.unit, dup.title))
            }
            val titleNum = ChapterNumbering.numberOrNull(titleTrim)
            if (titleNum != null && titleNum != req.number) {
                throw ChapterValidationException("章节标题与序号不一致，请重新核对")
            }

            // 事务内再次查重：内容与顺序完全相同 → 不重复写入
            if (req.contentDigest.isNotEmpty()) {
                for (ch in fresh) {
                    val oldPages = pageDao.getActive(ch.id)
                    if (oldPages.size != req.pages.size || oldPages.isEmpty()) continue
                    val hashes = oldPages.map { p ->
                        imageStore.sha256Hex(imageStore.pageFile(p.fileName)) ?: "missing:${p.fileName}"
                    }
                    if (ChapterContentDigest.combine(hashes) == req.contentDigest) {
                        throw ChapterDuplicateContentException(ch.title)
                    }
                }
            }
            // 未编号章节同名但内容不同：要求修改话名
            if (titleNum == null) {
                val sameName = slots.firstOrNull { it.title == titleTrim && it.number == null && it.id != -1L }
                if (sameName != null) {
                    throw ChapterValidationException("已存在同名章节「${titleTrim}」但内容不同，请修改话名")
                }
            }

            // 目录排序：末尾追加取 max+1；中间插入只更新发生位移的章节
            val isAppend = req.anchor is ChapterNumbering.InsertPoint.AppendEnd || index == slots.size
            val insertedIndex: Int
            val newSort: Int
            if (isAppend) {
                val maxSort = fresh.maxOfOrNull { it.sortOrder } ?: -1
                newSort = if (maxSort == Int.MAX_VALUE) Int.MAX_VALUE else maxSort + 1
                insertedIndex = slots.size
            } else {
                fresh.forEachIndexed { i, ch ->
                    val target = if (i < index) i else i + 1
                    if (ch.sortOrder != target) chapterDao.updateSortOrder(ch.id, target)
                }
                newSort = index
                insertedIndex = index
            }
            // 只更新明确改号的记录（标题已变化）
            fresh.forEach { ch ->
                val nt = effectiveTitles[ch.id] ?: ch.title
                if (nt != ch.title) chapterDao.updateTitle(ch.id, nt, now)
            }
            val chapterId = chapterDao.insert(
                ChapterEntity(
                    comicId = req.comicId,
                    title = titleTrim,
                    sortOrder = newSort,
                    createdAt = now,
                    updatedAt = now,
                )
            )
            req.pages.forEachIndexed { order, p ->
                pageDao.insert(
                    PageEntity(
                        chapterId = chapterId,
                        fileName = p.fileName,
                        originalName = p.originalName,
                        width = p.width.coerceAtLeast(1),
                        height = p.height.coerceAtLeast(1),
                        sortOrder = order,
                    )
                )
            }
            return@withTransaction ChapterInsertResult(
                comicId = req.comicId,
                chapterId = chapterId,
                insertedIndex = insertedIndex,
                chapterTitle = titleTrim,
                comicTitle = comic.title,
                pageCount = req.pages.size,
            )
        }
    }

    // ---------- 章节封面（作者） ----------
    /**
     * 保存章节封面规则（2.1）：
     *  - 自动规则只写 chapterCoverMode，并把自选封面文件名清空；
     *  - 自选规则先按 edit.crop 写成 covers/chapter_xxx.jpg（默认 ORIGINAL 原图比例；手动裁剪 COVER 为 480×640），再在一个事务里更新规则与文件名；
     *  - 新设置提交成功后，才清理不再被引用的旧自选封面文件（清理失败进入待重试队列）。
     * 返回 false 表示章节不存在或图片无法读取/写入。
     */
    suspend fun saveChapterCover(chapterId: Long, edit: ChapterCoverEdit): Boolean {
        requireAuthor()
        val ch = chapterDao.getActiveById(chapterId) ?: return false
        val mode: Int
        var newFile: String? = null
        when (edit) {
            is ChapterCoverEdit.AutoPerson -> mode = ChapterCoverMode.AUTO_PERSON
            is ChapterCoverEdit.AutoLegacySecondLast -> mode = ChapterCoverMode.AUTO_LEGACY_SECOND_LAST
            is ChapterCoverEdit.AutoFirst -> mode = ChapterCoverMode.AUTO_FIRST
            is ChapterCoverEdit.FromPage -> {
                mode = ChapterCoverMode.CUSTOM
                newFile = withContext(Dispatchers.IO) {
                    imageStore.saveChapterCoverFromFile(imageStore.pageFile(edit.fileName), edit.crop)
                } ?: return false
            }
            is ChapterCoverEdit.FromUri -> {
                mode = ChapterCoverMode.CUSTOM
                newFile = withContext(Dispatchers.IO) {
                    imageStore.saveChapterCoverFromUri(edit.uri, edit.crop)
                } ?: return false
            }
        }
        val old = ch.chapterCoverFileName
        try {
            db.withTransaction {
                val cur = chapterDao.getActiveById(chapterId) ?: throw IllegalStateException("章节不存在或已被删除")
                chapterDao.updateChapterCover(cur.id, mode, newFile, System.currentTimeMillis())
            }
        } catch (e: Exception) {
            newFile?.let { withContext(Dispatchers.IO) { imageStore.deleteCover(it) } }
            throw e
        }
        if (!old.isNullOrEmpty() && old != newFile) {
            withContext(Dispatchers.IO) {
                if (!imageStore.deleteCover(old)) pendingDeleteCoverFiles.add(old)
            }
        }
        return true
    }

    /**
     * v3.52 批量保存章节自定义缩略图（作者）：
     *  - 所有目标章节必须属于 [comicId]，同一话不能在一批里出现两次；
     *  - 先按 [crop] 把每张来源写成 covers/chapter_xxx.jpg（默认 CropSpec() = ORIGINAL 原图比例、不裁不放大，仅超 1600px 等比缩小；
     *    显式传 COVER 时居中裁剪成 480×640）；失败立即清理本次已写文件，不改数据库；
     *  - 再在同一事务里重新校验章节仍有效且属于该作品，统一把 chapterCoverMode 更新为 CUSTOM；
     *  - 事务失败删除本次全部新封面；提交成功后才清理被替换的旧自选封面（清理失败进入待重试队列）。
     * 返回实际保存的章节数。空列表直接返回 0。
     */
    suspend fun saveChapterCoversBatch(
        comicId: Long,
        items: List<ChapterCoverBatchItem>,
        crop: ImageStore.CropSpec = ImageStore.CropSpec(),
    ): Int {
        requireAuthor()
        if (items.isEmpty()) return 0
        if (items.map { it.chapterId }.toSet().size != items.size) {
            throw IllegalArgumentException("同一话不能同时保存多张缩略图")
        }
        val active = chapterDao.getActive(comicId)
        val activeIds = active.map { it.id }.toSet()
        if (items.any { it.chapterId !in activeIds }) {
            throw IllegalStateException("有章节不存在或不属于当前作品，本次未保存任何缩略图")
        }

        val newFiles = LinkedHashMap<Long, String>()
        val oldFiles = LinkedHashMap<Long, String?>()
        try {
            for (item in items) {
                val saved = withContext(Dispatchers.IO) {
                    when (val src = item.source) {
                        is ChapterCoverBatchSource.FromUri -> imageStore.saveChapterCoverFromUri(src.uri, crop)
                        is ChapterCoverBatchSource.FromFile -> imageStore.saveChapterCoverFromFile(src.file, crop)
                    }
                } ?: throw IllegalStateException("有图片无法读取或保存，本次未修改任何章节")
                newFiles[item.chapterId] = saved
            }
            db.withTransaction {
                val now = System.currentTimeMillis()
                for (item in items) {
                    val cur = chapterDao.getActiveById(item.chapterId)
                    if (cur == null || cur.comicId != comicId) {
                        throw IllegalStateException("章节已不存在或不属于当前作品，本次未修改任何章节")
                    }
                    oldFiles[cur.id] = cur.chapterCoverFileName
                    val fileName = newFiles[cur.id]
                        ?: throw IllegalStateException("缩略图写入状态异常，本次未修改任何章节")
                    chapterDao.updateChapterCover(cur.id, ChapterCoverMode.CUSTOM, fileName, now)
                }
            }
        } catch (e: Throwable) {
            withContext(Dispatchers.IO) {
                newFiles.values.forEach { runCatching { imageStore.deleteCover(it) } }
            }
            throw e
        }

        // 已提交：清理被替换的旧自选封面；清理失败只进入重试队列，不影响本次成功结果。
        withContext(Dispatchers.IO) {
            for ((chapterId, old) in oldFiles) {
                val newFile = newFiles[chapterId]
                if (!old.isNullOrEmpty() && old != newFile) {
                    val ok = runCatching { imageStore.deleteCover(old) }.getOrDefault(false)
                    if (!ok) pendingDeleteCoverFiles.add(old)
                }
            }
        }
        return newFiles.size
    }

    private suspend fun saveCoverSource(
        source: ChapterCoverBatchSource,
        maxSize: Int,
        prefix: String,
    ): String? = withContext(Dispatchers.IO) {
        when (source) {
            is ChapterCoverBatchSource.FromUri -> imageStore.saveCoverFromUri(source.uri, maxSize = maxSize, prefix = prefix)
            is ChapterCoverBatchSource.FromFile -> imageStore.saveCoverFromFile(source.file, maxSize = maxSize, prefix = prefix)
        }
    }

    /**
     * v3.52 外部 V4 / 设置封面详情图缩略图：只替换传入的作品封面、详情图和/或章节缩略图，不动章节正文与章节顺序。
     *  - 未传入的封面 / 详情图 / 章节缩略图保持原样；
     *  - v3.54：[chapterCrop] 默认 CropSpec() = ORIGINAL，章节缩略图按原图比例保存、不裁不放大，仅最长边超过 1600px 等比缩小；
     *    显式传 COVER 时才按 3:4（480×640）居中裁剪；书架封面 / 详情图始终按原图比例，最长边上限分别为 1200px / 2000px；
     *  - 新文件全部写入成功后才进入同一个 Room 事务更新引用，失败清理本次新文件、数据库不变；
     *  - 事务提交成功后再删除被替换的旧文件（失败进入待清理队列）。
     */
    suspend fun saveComicArtwork(
        comicId: Long,
        cover: ChapterCoverBatchSource? = null,
        detail: ChapterCoverBatchSource? = null,
        chapterCovers: List<ChapterCoverBatchItem> = emptyList(),
        chapterCrop: ImageStore.CropSpec = ImageStore.CropSpec(),
    ): ArtworkSaveResult {
        requireAuthor()
        if (cover == null && detail == null && chapterCovers.isEmpty()) {
            throw IllegalArgumentException("没有需要保存的封面 / 详情图 / 章节缩略图")
        }
        if (chapterCovers.map { it.chapterId }.toSet().size != chapterCovers.size) {
            throw IllegalArgumentException("同一话不能同时保存多张缩略图")
        }
        val activeComic = comicDao.getActiveById(comicId)
            ?: throw IllegalStateException("目标作品不存在或已移入回收站，本次未保存任何内容")
        if (chapterCovers.isNotEmpty()) {
            val activeChapterIds = chapterDao.getActive(comicId).map { it.id }.toSet()
            if (chapterCovers.any { it.chapterId !in activeChapterIds }) {
                throw IllegalStateException("有章节不存在或不属于当前作品，本次未保存任何内容")
            }
        }

        val newFiles = ArrayList<String>()
        val oldFilesToDelete = ArrayList<String>()
        try {
            val newCover = if (cover != null) {
                val saved = saveCoverSource(cover, maxSize = 1200, prefix = "cover_")
                    ?: throw IllegalStateException("书架封面无法读取或保存，本次未修改任何内容")
                newFiles.add(saved)
                saved
            } else null
            val newDetail = if (detail != null) {
                val saved = saveCoverSource(detail, maxSize = 2000, prefix = "detail_")
                    ?: throw IllegalStateException("详情图无法读取或保存，本次未修改任何内容")
                newFiles.add(saved)
                saved
            } else null
            val newChapterFiles = LinkedHashMap<Long, String>()
            for (item in chapterCovers) {
                val saved = withContext(Dispatchers.IO) {
                    when (val src = item.source) {
                        is ChapterCoverBatchSource.FromUri -> imageStore.saveChapterCoverFromUri(src.uri, chapterCrop)
                        is ChapterCoverBatchSource.FromFile -> imageStore.saveChapterCoverFromFile(src.file, chapterCrop)
                    }
                } ?: throw IllegalStateException("有章节缩略图无法读取或保存，本次未修改任何内容")
                newFiles.add(saved)
                newChapterFiles[item.chapterId] = saved
            }

            db.withTransaction {
                val comic = comicDao.getActiveById(comicId)
                    ?: throw IllegalStateException("目标作品不存在或已移入回收站，本次未修改任何内容")
                val now = System.currentTimeMillis()
                if (newCover != null) {
                    comic.coverFileName?.takeIf { it != newCover }?.let { oldFilesToDelete.add(it) }
                    comicDao.updateCover(comicId, newCover, now)
                }
                if (newDetail != null) {
                    comic.detailCoverFileName?.takeIf { it != newDetail }?.let { oldFilesToDelete.add(it) }
                    comicDao.updateDetailCover(comicId, newDetail, now)
                }
                for (item in chapterCovers) {
                    val ch = chapterDao.getActiveById(item.chapterId)
                    if (ch == null || ch.comicId != comicId) {
                        throw IllegalStateException("章节已不存在或不属于当前作品，本次未修改任何内容")
                    }
                    val fileName = newChapterFiles[ch.id]
                        ?: throw IllegalStateException("章节缩略图写入状态异常，本次未修改任何内容")
                    ch.chapterCoverFileName?.takeIf { it != fileName }?.let { oldFilesToDelete.add(it) }
                    chapterDao.updateChapterCover(ch.id, ChapterCoverMode.CUSTOM, fileName, now)
                }
            }
        } catch (e: Throwable) {
            withContext(Dispatchers.IO) {
                newFiles.forEach { runCatching { imageStore.deleteCover(it) } }
            }
            throw e
        }

        withContext(Dispatchers.IO) {
            oldFilesToDelete.distinct().forEach { old ->
                val ok = runCatching { imageStore.deleteCover(old) }.getOrDefault(false)
                if (!ok) pendingDeleteCoverFiles.add(old)
            }
        }
        return ArtworkSaveResult(
            coverUpdated = cover != null,
            detailUpdated = detail != null,
            chapterCoversUpdated = chapterCovers.size,
        )
    }

    // ---------- 图片（编辑页，作者） ----------
    suspend fun listPages(chapterId: Long): List<PageEntity> = pageDao.getActive(chapterId)

    /**
     * 保存一话的编辑结果（2.1 保护版）：
     *  1. 校验章节仍存在且属于当前作品（调用方传 expectedComicId 时）、草稿没有重复记录 / 重复文件、
     *     每个待保存文件都真实存在且非空；
     *  2. 需要时先根据草稿生成新的书架封面 / 章节封面（失败直接返回 ok = false，不改数据库）；
     *  3. 在一个事务中更新标题、页序、图片记录、删除标记、书架封面与章节封面引用；任何一步失败整体回滚，
     *     原稿与原图保持不变，并把本次新生成的封面文件清理掉；
     *  4. 提交成功后才清理失去引用的旧文件（被替换的旧图、未使用的新文件、旧封面），
     *     清理失败的文件进入待重试队列，不会因为清理失败而重复插入图片。
     */
    suspend fun saveChapterEdit(
        chapterId: Long,
        title: String,
        drafts: List<PageDraftItem>,
        removedIds: List<Long>,
        coverSourceFile: String?,
        obsoleteFiles: List<String>,
        unusedNewFiles: List<String> = emptyList(),
        chapterCoverSourceFile: String? = null,
        expectedComicId: Long? = null,
    ): SaveChapterResult {
        requireAuthor()
        val chapter = chapterDao.getActiveById(chapterId)
            ?: throw IllegalStateException("章节不存在或已被删除，无法保存")
        if (expectedComicId != null && chapter.comicId != expectedComicId) {
            throw IllegalStateException("章节不属于当前作品，无法保存")
        }
        val existingPages = pageDao.getActive(chapterId)
        val existingById = existingPages.associateBy { it.id }

        // ---- 保存前固定并校验本次提交的快照 ----
        val items = drafts.map { it.copy() }
        val seenIds = HashSet<Long>()
        val seenFiles = HashSet<String>()
        for (d in items) {
            if (!seenFiles.add(d.fileName)) {
                throw IllegalStateException("图片列表中有重复的文件：${d.originalName.ifBlank { d.fileName }}")
            }
            val f = imageStore.pageFile(d.fileName)
            if (!f.exists() || f.length() <= 0L) {
                throw IllegalStateException("待保存的图片文件缺失：${d.originalName.ifBlank { d.fileName }}")
            }
            if (d.id == 0L) continue
            if (d.id !in existingById) {
                throw IllegalStateException("图片记录已变化，请返回重新打开本章节后再试")
            }
            if (!seenIds.add(d.id)) {
                throw IllegalStateException("图片列表中有重复的记录")
            }
        }
        val validRemoved = removedIds.filter { it in existingById.keys && it !in seenIds }
        val trimmedTitle = title.trim()
        if (trimmedTitle.isNotEmpty()) {
            requireUniqueChapterNumber(chapter.comicId, trimmedTitle, excludeChapterId = chapterId)
        }

        // ---- 提交前生成新封面文件（失败不影响数据库） ----
        var newShelfCover: String? = null
        var newChapterCover: String? = null
        try {
            if (coverSourceFile != null) {
                if (coverSourceFile !in seenFiles) throw IllegalStateException("指定的书架封面图片不在本次保存的列表中")
                newShelfCover = withContext(Dispatchers.IO) {
                    imageStore.saveCoverFromFile(imageStore.pageFile(coverSourceFile), maxSize = 1200, prefix = "cover_")
                } ?: throw IllegalStateException("书架封面生成失败：图片无法读取或存储空间不足")
            }
            if (chapterCoverSourceFile != null) {
                if (chapterCoverSourceFile !in seenFiles) throw IllegalStateException("指定的章节封面图片不在本次保存的列表中")
                newChapterCover = withContext(Dispatchers.IO) {
                    imageStore.saveChapterCoverFromFile(imageStore.pageFile(chapterCoverSourceFile))
                } ?: throw IllegalStateException("章节封面生成失败：图片无法读取或存储空间不足")
            }
        } catch (e: Exception) {
            withContext(Dispatchers.IO) {
                newShelfCover?.let { imageStore.deleteCover(it) }
                newChapterCover?.let { imageStore.deleteCover(it) }
            }
            throw e
        }

        var oldShelf: String? = null
        var oldChapterCover: String? = null
        try {
            db.withTransaction {
                // 事务内再次确认章节仍存在、属于同一作品
                val ch = chapterDao.getActiveById(chapterId)
                    ?: throw IllegalStateException("章节不存在或已被删除，无法保存")
                if (ch.comicId != chapter.comicId) throw IllegalStateException("章节归属已变化，无法保存")
                val now = System.currentTimeMillis()
                if (trimmedTitle.isNotEmpty()) {
                    requireUniqueChapterNumber(ch.comicId, trimmedTitle, excludeChapterId = chapterId)
                    chapterDao.updateTitle(chapterId, trimmedTitle, now)
                }
                items.forEachIndexed { index, d ->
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
                if (validRemoved.isNotEmpty()) pageDao.softDelete(validRemoved, now)
                if (newShelfCover != null) {
                    val comic = comicDao.getActiveById(ch.comicId)
                        ?: throw IllegalStateException("所属漫画不存在或已被删除")
                    oldShelf = comic.coverFileName
                    comicDao.updateCover(ch.comicId, newShelfCover, now)
                }
                if (newChapterCover != null) {
                    oldChapterCover = ch.chapterCoverFileName
                    chapterDao.updateChapterCover(chapterId, ChapterCoverMode.CUSTOM, newChapterCover, now)
                }
            }
        } catch (e: Exception) {
            // 事务已回滚：清理本次新生成的封面文件，原稿与原图保持不变
            withContext(Dispatchers.IO) {
                newShelfCover?.let { imageStore.deleteCover(it) }
                newChapterCover?.let { imageStore.deleteCover(it) }
            }
            throw e
        }

        // ---- 提交成功后才清理失去引用的旧文件 ----
        val pending = ArrayList<String>()
        withContext(Dispatchers.IO) {
            val pageDeletes = LinkedHashSet<String>().apply {
                addAll(obsoleteFiles)
                addAll(unusedNewFiles)
            }
            // 本次新保存的图片文件、仍留在草稿里的文件、被删除但进入回收站的原始文件都不能删
            val keep = HashSet<String>()
            items.forEach { keep.add(it.fileName) }
            removedIds.forEach { id -> existingById[id]?.fileName?.let { keep.add(it) } }
            pageDeletes.removeAll(keep)
            pageDeletes.forEach { name ->
                imageStore.deletePageFiles(name)
                if (imageStore.pageFile(name).exists()) {
                    pendingDeletePageFiles.add(name)
                    pending.add(name)
                }
            }
            val coverDeletes = LinkedHashSet<String>().apply {
                if (oldShelf != null && oldShelf != newShelfCover) add(oldShelf!!)
                if (oldChapterCover != null && oldChapterCover != newChapterCover) add(oldChapterCover!!)
            }
            coverDeletes.forEach { name ->
                if (!imageStore.deleteCover(name)) {
                    pendingDeleteCoverFiles.add(name)
                    pending.add(name)
                }
            }
        }
        return SaveChapterResult(ok = true, cleanupPending = pending)
    }

    // ---------- 阅读进度 / 阅读状态（个人使用数据，读者与作者都可写） ----------
    private val progressSeq = AtomicLong(0)
    private val progressWriteLock = Mutex()
    private val lastWrittenSeq = HashMap<Long, Long>()

    /**
     * 保存阅读进度：写入前确认章节仍有效且该页仍属于这一话（快速切换章节 / 陈旧任务不得写入错误位置）。
     * [chapterPercent] 为本次退出时的阅读百分比（0..1，展示用；可为空）。
     */
    suspend fun saveProgress(
        comicId: Long,
        chapterId: Long,
        pageId: Long,
        pageIndexHint: Int,
        pageOffsetRatio: Float = 0f,
        chapterPercent: Float? = null,
    ) {
        val ch = chapterDao.getActiveById(chapterId) ?: return
        if (ch.comicId != comicId) return
        val page = pageDao.getActiveById(pageId) ?: return
        if (page.chapterId != chapterId) return
        progressDao.upsert(
            ProgressEntity(
                comicId = comicId,
                chapterId = chapterId,
                pageId = pageId,
                pageIndexHint = pageIndexHint,
                pageOffsetRatio = pageOffsetRatio.coerceIn(0f, 1f),
                chapterPercent = chapterPercent?.coerceIn(0f, 1f),
                updatedAt = System.currentTimeMillis(),
            )
        )
    }

    /**
     * 异步落盘进度（离开阅读页时调用，不阻塞界面返回）。
     * 每次调用分配递增序号，串行写入；如果某个较早发起的写入在较晚发起的写入之后才执行，会被丢弃，
     * 保证「较早发起的异步写入不得覆盖最后一次阅读位置」。
     */
    fun saveProgressAsync(
        comicId: Long,
        chapterId: Long,
        pageId: Long,
        pageIndexHint: Int,
        pageOffsetRatio: Float = 0f,
        chapterPercent: Float? = null,
    ) {
        val seq = progressSeq.incrementAndGet()
        appScope.launch {
            runCatching {
                progressWriteLock.withLock {
                    val last = lastWrittenSeq[comicId] ?: 0L
                    if (seq < last) return@withLock
                    saveProgress(comicId, chapterId, pageId, pageIndexHint, pageOffsetRatio, chapterPercent)
                    lastWrittenSeq[comicId] = seq
                }
            }
        }
    }

    /** 打开某一话：该话有内容且还没有阅读状态时记为「阅读中」（已经是「已读」/「阅读中」的保持不变）。 */
    suspend fun markChapterReading(comicId: Long, chapterId: Long) {
        val ch = chapterDao.getActiveById(chapterId) ?: return
        if (ch.comicId != comicId) return
        if (pageDao.getActive(chapterId).isEmpty()) return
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

    /** 读到本话末尾（最后一张图底边进入可读区域）：标记为「已读」。空章节 / 不存在的章节不会被标记。 */
    suspend fun markChapterRead(comicId: Long, chapterId: Long) {
        val ch = chapterDao.getActiveById(chapterId) ?: return
        if (ch.comicId != comicId) return
        if (pageDao.getActive(chapterId).isEmpty()) return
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
        val ch = chapterDao.getAnyById(id) ?: return
        // 回收站章节恢复时重新检查编号冲突，避免恢复后同书出现重号
        if (ch.deletedAt != null) {
            val parsed = ChapterNumbering.parseTitle(ch.title)
            if (parsed != null) {
                val dup = chapterDao.getActive(ch.comicId).firstOrNull {
                    it.id != id && ChapterNumbering.numberOrNull(it.title) == parsed.number
                }
                if (dup != null) {
                    throw IllegalStateException(
                        "恢复「${ch.title}」会造成章节序号重复：" +
                            ChapterNumbering.duplicateMessage(parsed.number, parsed.unit, dup.title) +
                            "。请先修改已有章节序号再恢复。"
                    )
                }
            }
        }
        chapterDao.restore(id)
    }

    suspend fun restorePage(id: Long) {
        requireAuthor()
        pageDao.restore(id)
    }

    private suspend fun purgeComicInternal(id: Long) {
        val comic = comicDao.getAnyById(id) ?: return
        val files = pageDao.getAllFileNamesByComic(id)
        val chapterCovers = chapterDao.getAllByComic(id).mapNotNull { it.chapterCoverFileName }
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
            chapterCovers.forEach { imageStore.deleteCover(it) }
        }
    }

    private suspend fun purgeChapterInternal(id: Long) {
        val ch = chapterDao.getAnyById(id) ?: return
        val files = pageDao.getAllByChapter(id).map { it.fileName }
        val chapterCover = ch.chapterCoverFileName
        db.withTransaction {
            val p = progressDao.get(ch.comicId)
            if (p != null && p.chapterId == id) progressDao.delete(ch.comicId)
            chapterDao.hardDelete(id)
        }
        withContext(Dispatchers.IO) {
            files.forEach { imageStore.deletePageFiles(it) }
            imageStore.deleteCover(chapterCover)
        }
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

    /**
     * 清理没有数据库记录引用的孤立文件（与备份 / 恢复 / 导入提交互斥执行）。
     * 白名单包含：全部页图（含回收站）、书架封面、详情大图、章节自选封面（含回收站里的章节）；
     * 同时重试之前提交成功后删除失败的待清理文件。只把实际删除成功的文件计入释放空间。
     */
    suspend fun cleanupOrphans(): ImageStore.CleanupOutcome {
        requireAuthor()
        return runExclusive {
            withContext(Dispatchers.IO) {
                pendingDeletePageFiles.toList().forEach { name ->
                    imageStore.deletePageFiles(name)
                    if (!imageStore.pageFile(name).exists()) pendingDeletePageFiles.remove(name)
                }
                pendingDeleteCoverFiles.toList().forEach { name ->
                    if (imageStore.deleteCover(name)) pendingDeleteCoverFiles.remove(name)
                }
                val referencedPages = pageDao.getAllFileNames().toSet()
                val referencedCovers = (
                    comicDao.getAllCoverNames() + comicDao.getAllDetailCoverNames() + chapterDao.getAllChapterCoverNames()
                    ).toSet()
                val base = imageStore.cleanupOrphans(referencedPages, referencedCovers)
                // 3.4：人物缩略图缓存只保留「当前有效章节 + 当前有效页签名」的条目，其他孤立 / 失效缓存删除（不影响原图与普通缩略图）
                val expectedAuto = HashSet<String>()
                for (comic in comicDao.getActive()) {
                    for (ch in chapterDao.getActive(comic.id)) {
                        if (ch.chapterCoverMode == ChapterCoverMode.AUTO_PERSON) {
                            val pages = pageDao.getActive(ch.id)
                            if (pages.isNotEmpty()) expectedAuto.add(PersonThumbRules.cacheBase(ch.id, pages.map { it.fileName }))
                        }
                    }
                }
                val (autoCount, autoFreed) = PersonThumbRules.cleanupCache(File(imageStore.thumbDir, "chapter_auto"), expectedAuto)
                base.copy(freedBytes = base.freedBytes + autoFreed, deletedFiles = base.deletedFiles + autoCount)
            }
        }
    }
}