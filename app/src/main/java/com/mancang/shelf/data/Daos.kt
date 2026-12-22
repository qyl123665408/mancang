package com.mancang.shelf.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ComicDao {
    @Query("SELECT * FROM comics WHERE deletedAt IS NULL ORDER BY sortOrder ASC, id ASC")
    fun observeActive(): Flow<List<ComicEntity>>

    @Query("SELECT * FROM comics WHERE deletedAt IS NULL ORDER BY sortOrder ASC, id ASC")
    suspend fun getActive(): List<ComicEntity>

    @Query("SELECT * FROM comics WHERE deletedAt IS NULL ORDER BY sortOrder ASC, id ASC")
    suspend fun getAllActive(): List<ComicEntity>

    @Query(
        "SELECT c.*, " +
            "(SELECT COUNT(*) FROM chapters ch WHERE ch.comicId = c.id AND ch.deletedAt IS NULL) AS chapterCount, " +
            "(SELECT COUNT(*) FROM chapters ch WHERE ch.comicId = c.id AND ch.deletedAt IS NULL AND EXISTS " +
            " (SELECT 1 FROM pages p WHERE p.chapterId = ch.id AND p.deletedAt IS NULL)) AS effectiveChapterCount, " +
            "(SELECT p.fileName FROM chapters ch JOIN pages p ON p.chapterId = ch.id " +
            " WHERE ch.comicId = c.id AND ch.deletedAt IS NULL AND p.deletedAt IS NULL " +
            " ORDER BY ch.sortOrder ASC, ch.id ASC, p.sortOrder ASC, p.id ASC LIMIT 1) AS firstPageFile " +
            "FROM comics c WHERE c.deletedAt IS NULL ORDER BY c.sortOrder ASC, c.id ASC"
    )
    fun observeCards(): Flow<List<ComicCard>>

    /** 单本漫画详情卡片（独立查询，不再拉整个书库再过滤）。 */
    @Query(
        "SELECT c.*, " +
            "(SELECT COUNT(*) FROM chapters ch WHERE ch.comicId = c.id AND ch.deletedAt IS NULL) AS chapterCount, " +
            "(SELECT COUNT(*) FROM chapters ch WHERE ch.comicId = c.id AND ch.deletedAt IS NULL AND EXISTS " +
            " (SELECT 1 FROM pages p WHERE p.chapterId = ch.id AND p.deletedAt IS NULL)) AS effectiveChapterCount, " +
            "(SELECT p.fileName FROM chapters ch JOIN pages p ON p.chapterId = ch.id " +
            " WHERE ch.comicId = c.id AND ch.deletedAt IS NULL AND p.deletedAt IS NULL " +
            " ORDER BY ch.sortOrder ASC, ch.id ASC, p.sortOrder ASC, p.id ASC LIMIT 1) AS firstPageFile " +
            "FROM comics c WHERE c.id = :id AND c.deletedAt IS NULL"
    )
    fun observeCard(id: Long): Flow<ComicCard?>

    /** 我的书架：个人书架关联 + 作品信息 + 最近阅读时间（用于「最近阅读」排序）。 */
    @Query(
        "SELECT c.*, sm.addedAt AS shelfAddedAt, " +
            "(SELECT COUNT(*) FROM chapters ch WHERE ch.comicId = c.id AND ch.deletedAt IS NULL) AS chapterCount, " +
            "(SELECT COUNT(*) FROM chapters ch WHERE ch.comicId = c.id AND ch.deletedAt IS NULL AND EXISTS " +
            " (SELECT 1 FROM pages p WHERE p.chapterId = ch.id AND p.deletedAt IS NULL)) AS effectiveChapterCount, " +
            "(SELECT p.fileName FROM chapters ch JOIN pages p ON p.chapterId = ch.id " +
            " WHERE ch.comicId = c.id AND ch.deletedAt IS NULL AND p.deletedAt IS NULL " +
            " ORDER BY ch.sortOrder ASC, ch.id ASC, p.sortOrder ASC, p.id ASC LIMIT 1) AS firstPageFile, " +
            "(SELECT pr.updatedAt FROM progress pr WHERE pr.comicId = c.id) AS progressUpdatedAt " +
            "FROM shelf_members sm JOIN comics c ON c.id = sm.comicId " +
            "WHERE c.deletedAt IS NULL ORDER BY c.sortOrder ASC, c.id ASC"
    )
    fun observeShelf(): Flow<List<ShelfCard>>

    @Query("SELECT addedAt FROM shelf_members WHERE comicId = :comicId")
    fun observeShelfAdded(comicId: Long): Flow<Long?>

    @Query("SELECT * FROM shelf_members WHERE comicId = :comicId")
    suspend fun getShelfMember(comicId: Long): ShelfMemberEntity?

    @Query("SELECT * FROM shelf_members")
    suspend fun getAllShelfMembers(): List<ShelfMemberEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertShelf(member: ShelfMemberEntity)

    @Query("DELETE FROM shelf_members WHERE comicId = :comicId")
    suspend fun deleteShelf(comicId: Long)

    @Query("SELECT * FROM comics WHERE id = :id AND deletedAt IS NULL")
    fun observeById(id: Long): Flow<ComicEntity?>

    @Query("SELECT * FROM comics WHERE id = :id AND deletedAt IS NULL")
    suspend fun getActiveById(id: Long): ComicEntity?

    /** 2.1：按书名查找有效漫画（导入时提示同名作品候选）。 */
    @Query("SELECT * FROM comics WHERE deletedAt IS NULL AND title = :title ORDER BY sortOrder ASC, id ASC")
    suspend fun getActiveByTitle(title: String): List<ComicEntity>

    @Query("SELECT * FROM comics WHERE id = :id")
    suspend fun getAnyById(id: Long): ComicEntity?

    @Query("SELECT COALESCE(MAX(sortOrder), -1) FROM comics WHERE deletedAt IS NULL")
    suspend fun maxSortOrder(): Int

    @Query("SELECT DISTINCT coverFileName FROM comics WHERE coverFileName IS NOT NULL")
    suspend fun getAllCoverNames(): List<String>

    @Query("SELECT DISTINCT detailCoverFileName FROM comics WHERE detailCoverFileName IS NOT NULL")
    suspend fun getAllDetailCoverNames(): List<String>

    @Insert
    suspend fun insert(comic: ComicEntity): Long

    @Update
    suspend fun update(comic: ComicEntity)

    @Query("UPDATE comics SET sortOrder = :sortOrder WHERE id = :id")
    suspend fun updateSortOrder(id: Long, sortOrder: Int)

    @Query("UPDATE comics SET coverFileName = :cover, updatedAt = :now WHERE id = :id")
    suspend fun updateCover(id: Long, cover: String?, now: Long)

    @Query("UPDATE comics SET detailCoverFileName = :detail, updatedAt = :now WHERE id = :id")
    suspend fun updateDetailCover(id: Long, detail: String?, now: Long)

    @Query("UPDATE comics SET title = :title, description = :description, updatedAt = :now WHERE id = :id")
    suspend fun updateInfo(id: Long, title: String, description: String, now: Long)

    @Query("UPDATE comics SET deletedAt = :now WHERE id = :id AND deletedAt IS NULL")
    suspend fun softDelete(id: Long, now: Long)

    @Query("UPDATE comics SET deletedAt = NULL WHERE id = :id")
    suspend fun restore(id: Long)

    @Query("DELETE FROM comics WHERE id = :id")
    suspend fun hardDelete(id: Long)

    @Query("DELETE FROM shelf_members WHERE comicId = :comicId")
    suspend fun hardDeleteShelf(comicId: Long)

    // ---- 回收站 ----
    @Query(
        "SELECT c.id, c.title, c.deletedAt, " +
            "(SELECT COUNT(*) FROM chapters ch WHERE ch.comicId = c.id) AS chapterCount " +
            "FROM comics c WHERE c.deletedAt IS NOT NULL ORDER BY c.deletedAt DESC"
    )
    fun observeDeleted(): Flow<List<DeletedComic>>

    @Query("SELECT * FROM comics WHERE deletedAt IS NOT NULL AND deletedAt < :cutoff")
    suspend fun getExpiredDeleted(cutoff: Long): List<ComicEntity>

    @Query("SELECT * FROM comics WHERE deletedAt IS NOT NULL")
    suspend fun getAllDeleted(): List<ComicEntity>
}

@Dao
interface ChapterDao {
    @Query("SELECT * FROM chapters WHERE comicId = :comicId AND deletedAt IS NULL ORDER BY sortOrder ASC, id ASC")
    fun observeActive(comicId: Long): Flow<List<ChapterEntity>>

    @Query(
        "SELECT ch.*, (SELECT COUNT(*) FROM pages p WHERE p.chapterId = ch.id AND p.deletedAt IS NULL) AS pageCount " +
            "FROM chapters ch WHERE ch.comicId = :comicId AND ch.deletedAt IS NULL ORDER BY ch.sortOrder ASC, ch.id ASC"
    )
    fun observeActiveWithCount(comicId: Long): Flow<List<ChapterWithCount>>

    /**
     * 详情页章节目录：一条 SQL 同时取出图片张数、两种自动规则所需的图片文件名与阅读状态，不再对每一话单独查询数据库。
     *
     * 章节缩略图默认取该话的**倒数第二张**有效图片（按 sortOrder、id 升序数）；只有 1 张时取这唯一一张，
     * 空章节为 NULL。实现：按倒序取「第 2 条」（OFFSET 1），没有（即只有 0~1 张）再退回「第 1 条」。
     * firstPageFile 为该话第一张有效图片（2.1 章节封面「自动首张」规则使用）。
     */
    @Query(
        "SELECT ch.*, " +
            "(SELECT COUNT(*) FROM pages p WHERE p.chapterId = ch.id AND p.deletedAt IS NULL) AS pageCount, " +
            "COALESCE(" +
            "(SELECT p.fileName FROM pages p WHERE p.chapterId = ch.id AND p.deletedAt IS NULL " +
            " ORDER BY p.sortOrder DESC, p.id DESC LIMIT 1 OFFSET 1), " +
            "(SELECT p.fileName FROM pages p WHERE p.chapterId = ch.id AND p.deletedAt IS NULL " +
            " ORDER BY p.sortOrder DESC, p.id DESC LIMIT 1)" +
            ") AS thumbPageFile, " +
            "(SELECT p.fileName FROM pages p WHERE p.chapterId = ch.id AND p.deletedAt IS NULL " +
            " ORDER BY p.sortOrder ASC, p.id ASC LIMIT 1) AS firstPageFile, " +
            "COALESCE((SELECT rs.state FROM chapter_read_state rs WHERE rs.chapterId = ch.id), 0) AS readState " +
            "FROM chapters ch WHERE ch.comicId = :comicId AND ch.deletedAt IS NULL ORDER BY ch.sortOrder ASC, ch.id ASC"
    )
    fun observeActiveWithInfo(comicId: Long): Flow<List<ChapterWithInfo>>

    @Query("SELECT * FROM chapters WHERE comicId = :comicId AND deletedAt IS NULL ORDER BY sortOrder ASC, id ASC")
    suspend fun getActive(comicId: Long): List<ChapterEntity>

    /** 2.1：全部章节（含回收站）引用的自选封面文件名，用于清理孤立文件白名单。 */
    @Query("SELECT DISTINCT chapterCoverFileName FROM chapters WHERE chapterCoverFileName IS NOT NULL")
    suspend fun getAllChapterCoverNames(): List<String>

    @Query("SELECT * FROM chapters WHERE deletedAt IS NULL ORDER BY comicId ASC, sortOrder ASC, id ASC")
    suspend fun getAllActive(): List<ChapterEntity>

    @Query("SELECT * FROM chapters WHERE comicId = :comicId")
    suspend fun getAllByComic(comicId: Long): List<ChapterEntity>

    @Query("SELECT * FROM chapters WHERE id = :id AND deletedAt IS NULL")
    suspend fun getActiveById(id: Long): ChapterEntity?

    @Query("SELECT * FROM chapters WHERE id = :id")
    suspend fun getAnyById(id: Long): ChapterEntity?

    @Query("SELECT COALESCE(MAX(sortOrder), -1) FROM chapters WHERE comicId = :comicId AND deletedAt IS NULL")
    suspend fun maxSortOrder(comicId: Long): Int

    @Query("SELECT COUNT(*) FROM chapters WHERE comicId = :comicId AND deletedAt IS NULL")
    suspend fun countActive(comicId: Long): Int

    @Insert
    suspend fun insert(chapter: ChapterEntity): Long

    @Update
    suspend fun update(chapter: ChapterEntity)

    @Query("UPDATE chapters SET title = :title, updatedAt = :now WHERE id = :id")
    suspend fun updateTitle(id: Long, title: String, now: Long)

    /** 2.1：保存章节封面规则与自选封面文件名（mode = CUSTOM 时 fileName 非空；其它模式为 NULL）。 */
    @Query("UPDATE chapters SET chapterCoverMode = :mode, chapterCoverFileName = :fileName, updatedAt = :now WHERE id = :id")
    suspend fun updateChapterCover(id: Long, mode: Int, fileName: String?, now: Long)

    @Query("UPDATE chapters SET sortOrder = :sortOrder WHERE id = :id")
    suspend fun updateSortOrder(id: Long, sortOrder: Int)

    @Query("UPDATE chapters SET deletedAt = :now WHERE id = :id AND deletedAt IS NULL")
    suspend fun softDelete(id: Long, now: Long)

    @Query("UPDATE chapters SET deletedAt = NULL WHERE id = :id")
    suspend fun restore(id: Long)

    @Query("DELETE FROM chapters WHERE id = :id")
    suspend fun hardDelete(id: Long)

    // ---- 回收站 ----
    @Query(
        "SELECT ch.id AS id, ch.comicId AS comicId, ch.title AS title, ch.deletedAt AS deletedAt, c.title AS comicTitle " +
            "FROM chapters ch JOIN comics c ON c.id = ch.comicId " +
            "WHERE ch.deletedAt IS NOT NULL AND c.deletedAt IS NULL ORDER BY ch.deletedAt DESC"
    )
    fun observeDeleted(): Flow<List<DeletedChapter>>

    @Query(
        "SELECT ch.* FROM chapters ch JOIN comics c ON c.id = ch.comicId " +
            "WHERE ch.deletedAt IS NOT NULL AND ch.deletedAt < :cutoff AND c.deletedAt IS NULL"
    )
    suspend fun getExpiredDeleted(cutoff: Long): List<ChapterEntity>

    @Query(
        "SELECT ch.* FROM chapters ch JOIN comics c ON c.id = ch.comicId " +
            "WHERE ch.deletedAt IS NOT NULL AND c.deletedAt IS NULL"
    )
    suspend fun getAllDeleted(): List<ChapterEntity>
}

@Dao
interface PageDao {
    @Query("SELECT * FROM pages WHERE chapterId = :chapterId AND deletedAt IS NULL ORDER BY sortOrder ASC, id ASC")
    fun observeActive(chapterId: Long): Flow<List<PageEntity>>

    @Query("SELECT * FROM pages WHERE chapterId = :chapterId AND deletedAt IS NULL ORDER BY sortOrder ASC, id ASC")
    suspend fun getActive(chapterId: Long): List<PageEntity>

    @Query("SELECT * FROM pages WHERE deletedAt IS NULL ORDER BY chapterId ASC, sortOrder ASC, id ASC")
    suspend fun getAllActive(): List<PageEntity>

    @Query("SELECT * FROM pages WHERE id = :id AND deletedAt IS NULL")
    suspend fun getActiveById(id: Long): PageEntity?

    @Query("SELECT * FROM pages WHERE id = :id")
    suspend fun getAnyById(id: Long): PageEntity?

    @Query("SELECT COALESCE(MAX(sortOrder), -1) FROM pages WHERE chapterId = :chapterId AND deletedAt IS NULL")
    suspend fun maxSortOrder(chapterId: Long): Int

    @Insert
    suspend fun insert(page: PageEntity): Long

    @Insert
    suspend fun insertAll(pages: List<PageEntity>)

    @Update
    suspend fun update(page: PageEntity)

    /** 编辑页保存：更新已有图片的位置、文件名（替换后）与原始文件名。 */
    @Query("UPDATE pages SET sortOrder = :sortOrder, fileName = :fileName, originalName = :originalName, width = :width, height = :height WHERE id = :id")
    suspend fun updateForEdit(id: Long, fileName: String, originalName: String, width: Int, height: Int, sortOrder: Int)

    @Query("UPDATE pages SET sortOrder = :sortOrder WHERE id = :id")
    suspend fun updateSortOrder(id: Long, sortOrder: Int)

    @Query("UPDATE pages SET deletedAt = :now WHERE id IN (:ids) AND deletedAt IS NULL")
    suspend fun softDelete(ids: List<Long>, now: Long)

    @Query("UPDATE pages SET deletedAt = NULL WHERE id = :id")
    suspend fun restore(id: Long)

    @Query("DELETE FROM pages WHERE id = :id")
    suspend fun hardDelete(id: Long)

    @Query("SELECT * FROM pages WHERE chapterId = :chapterId")
    suspend fun getAllByChapter(chapterId: Long): List<PageEntity>

    @Query("SELECT p.fileName FROM pages p JOIN chapters ch ON ch.id = p.chapterId WHERE ch.comicId = :comicId")
    suspend fun getAllFileNamesByComic(comicId: Long): List<String>

    @Query("SELECT fileName FROM pages")
    suspend fun getAllFileNames(): List<String>

    // ---- 回收站 ----
    @Query(
        "SELECT p.id AS id, p.chapterId AS chapterId, p.fileName AS fileName, p.originalName AS originalName, " +
            "p.deletedAt AS deletedAt, ch.title AS chapterTitle, c.title AS comicTitle " +
            "FROM pages p JOIN chapters ch ON ch.id = p.chapterId JOIN comics c ON c.id = ch.comicId " +
            "WHERE p.deletedAt IS NOT NULL AND ch.deletedAt IS NULL AND c.deletedAt IS NULL ORDER BY p.deletedAt DESC"
    )
    fun observeDeleted(): Flow<List<DeletedPage>>

    @Query(
        "SELECT p.* FROM pages p JOIN chapters ch ON ch.id = p.chapterId JOIN comics c ON c.id = ch.comicId " +
            "WHERE p.deletedAt IS NOT NULL AND p.deletedAt < :cutoff AND ch.deletedAt IS NULL AND c.deletedAt IS NULL"
    )
    suspend fun getExpiredDeleted(cutoff: Long): List<PageEntity>

    @Query(
        "SELECT p.* FROM pages p JOIN chapters ch ON ch.id = p.chapterId JOIN comics c ON c.id = ch.comicId " +
            "WHERE p.deletedAt IS NOT NULL AND ch.deletedAt IS NULL AND c.deletedAt IS NULL"
    )
    suspend fun getAllDeleted(): List<PageEntity>
}

@Dao
interface ProgressDao {
    @Query("SELECT * FROM progress WHERE comicId = :comicId")
    fun observe(comicId: Long): Flow<ProgressEntity?>

    @Query("SELECT * FROM progress WHERE comicId = :comicId")
    suspend fun get(comicId: Long): ProgressEntity?

    @Query("SELECT * FROM progress")
    suspend fun getAll(): List<ProgressEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(progress: ProgressEntity)

    @Query("DELETE FROM progress WHERE comicId = :comicId")
    suspend fun delete(comicId: Long)

    @Query("DELETE FROM progress WHERE chapterId = :chapterId")
    suspend fun deleteByChapter(chapterId: Long)

    @Query(
        "SELECT p.*, c.title AS comicTitle, ch.title AS chapterTitle, " +
            "(SELECT COUNT(*) FROM pages pg WHERE pg.chapterId = p.chapterId AND pg.deletedAt IS NULL) AS pageCount, " +
            "c.coverFileName AS coverFileName, " +
            "(SELECT p2.fileName FROM pages p2 WHERE p2.chapterId = p.chapterId AND p2.deletedAt IS NULL " +
            " ORDER BY p2.sortOrder ASC, p2.id ASC LIMIT 1) AS firstPageFile " +
            "FROM progress p JOIN comics c ON c.id = p.comicId JOIN chapters ch ON ch.id = p.chapterId " +
            "WHERE c.deletedAt IS NULL AND ch.deletedAt IS NULL ORDER BY p.updatedAt DESC LIMIT 1"
    )
    fun observeLatest(): Flow<ContinueInfo?>

    /** 「我的」页面的全部阅读记录（按最近阅读时间倒序）。 */
    @Query(
        "SELECT p.*, c.title AS comicTitle, ch.title AS chapterTitle, " +
            "(SELECT COUNT(*) FROM pages pg WHERE pg.chapterId = p.chapterId AND pg.deletedAt IS NULL) AS pageCount, " +
            "(SELECT COUNT(*) FROM chapters ch2 WHERE ch2.comicId = p.comicId AND ch2.deletedAt IS NULL) AS chapterCount, " +
            "c.coverFileName AS coverFileName, " +
            "(SELECT p2.fileName FROM pages p2 WHERE p2.chapterId = p.chapterId AND p2.deletedAt IS NULL " +
            " ORDER BY p2.sortOrder ASC, p2.id ASC LIMIT 1) AS firstPageFile " +
            "FROM progress p JOIN comics c ON c.id = p.comicId JOIN chapters ch ON ch.id = p.chapterId " +
            "WHERE c.deletedAt IS NULL AND ch.deletedAt IS NULL ORDER BY p.updatedAt DESC"
    )
    fun observeHistory(): Flow<List<HistoryItem>>
}

@Dao
interface ReadStateDao {
    @Query("SELECT * FROM chapter_read_state WHERE chapterId = :chapterId")
    suspend fun get(chapterId: Long): ChapterReadStateEntity?

    @Query("SELECT * FROM chapter_read_state")
    suspend fun getAll(): List<ChapterReadStateEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(state: ChapterReadStateEntity)

    @Query("DELETE FROM chapter_read_state WHERE chapterId = :chapterId")
    suspend fun deleteByChapter(chapterId: Long)
}