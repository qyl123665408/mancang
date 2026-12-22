package com.mancang.shelf.data

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 核心记录：漫画、章节、图片、阅读进度（1.0 已有）+ 2.0 新增：
 *  - comics.detailCoverFileName   独立详情大图（横版）
 *  - shelf_members                个人书架（作品与用户的关联，移除不影响作品本身）
 *  - chapter_read_state           每话阅读状态（未读 / 阅读中 / 已读；未读不落库）
 *  - progress.pageOffsetRatio     图片内部阅读位置（0..1）
 *
 * 每本漫画、每一话、每张图片都有独立 ID 与排序位置（sortOrder）。
 * deletedAt 不为空表示已被删除并进入回收站（软删除，30 天内可恢复）。
 */

@Entity(tableName = "comics")
data class ComicEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val description: String = "",
    /** 书架封面文件名（竖版，存在于 covers 目录）；为空时回退到第一话第一张图 */
    val coverFileName: String? = null,
    /** 详情大图文件名（横版，存在于 covers 目录）；2.0 新增，为空时依次回退到书架封面、第一话第一张图、占位图 */
    val detailCoverFileName: String? = null,
    val sortOrder: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = createdAt,
    val deletedAt: Long? = null,
)

/** 个人书架：哪些漫画被加入了「我的书架」。删除这一行只取消关联，不触碰漫画作品、图片与阅读记录。 */
@Entity(
    tableName = "shelf_members",
    foreignKeys = [
        ForeignKey(
            entity = ComicEntity::class,
            parentColumns = ["id"],
            childColumns = ["comicId"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
)
data class ShelfMemberEntity(
    @PrimaryKey val comicId: Long,
    val addedAt: Long = System.currentTimeMillis(),
)

/** 章节阅读状态常量：未读没有记录，只有阅读中 / 已读会写入 chapter_read_state。 */
object ReadState {
    const val UNREAD = 0
    const val READING = 1
    const val READ = 2
}

@Entity(
    tableName = "chapter_read_state",
    foreignKeys = [
        ForeignKey(
            entity = ChapterEntity::class,
            parentColumns = ["id"],
            childColumns = ["chapterId"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
    indices = [Index("comicId")],
)
data class ChapterReadStateEntity(
    @PrimaryKey val chapterId: Long,
    val comicId: Long,
    /** [ReadState.READING] 或 [ReadState.READ] */
    val state: Int,
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "chapters",
    foreignKeys = [
        ForeignKey(
            entity = ComicEntity::class,
            parentColumns = ["id"],
            childColumns = ["comicId"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
    indices = [Index("comicId")],
)
data class ChapterEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val comicId: Long,
    val title: String,
    val sortOrder: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = createdAt,
    val deletedAt: Long? = null,
)

@Entity(
    tableName = "pages",
    foreignKeys = [
        ForeignKey(
            entity = ChapterEntity::class,
            parentColumns = ["id"],
            childColumns = ["chapterId"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
    indices = [Index("chapterId")],
)
data class PageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val chapterId: Long,
    /** library 目录下的原图文件名（唯一） */
    val fileName: String,
    /** 导入时的原始文件名，用于「文件名排序」与展示 */
    val originalName: String = "",
    /** 原图像素宽高，用于阅读页提前占位，避免布局跳动 */
    val width: Int = 0,
    val height: Int = 0,
    val sortOrder: Int = 0,
    val deletedAt: Long? = null,
)

@Entity(tableName = "progress")
data class ProgressEntity(
    @PrimaryKey val comicId: Long,
    val chapterId: Long,
    /** 正在阅读的那张图片的 ID；前面插入图片后仍能定位到它 */
    val pageId: Long,
    /** 记录时的图片下标；图片被删除时用它定位到相邻的可用图片 */
    val pageIndexHint: Int = 0,
    /** 2.0 新增：该图片内部的阅读位置（0..1，按图片显示高度计）；恢复时精确定位到此处 */
    @ColumnInfo(defaultValue = "0")
    val pageOffsetRatio: Float = 0f,
    val updatedAt: Long = System.currentTimeMillis(),
)

/** 书库 / 书架网格里的一本漫画：附带章节数、有内容的章节数与第一张图的文件名（用于默认封面）。 */
data class ComicCard(
    @Embedded val comic: ComicEntity,
    val chapterCount: Int,
    /** 至少有一张有效图片的章节数（界面上显示为「更新 N 话」） */
    val effectiveChapterCount: Int,
    val firstPageFile: String?,
)

/** 「我的书架」里的一本漫画：附带加入时间与最近阅读时间（用于「最近阅读」排序）。 */
data class ShelfCard(
    @Embedded val comic: ComicEntity,
    val shelfAddedAt: Long,
    val chapterCount: Int,
    val effectiveChapterCount: Int,
    val firstPageFile: String?,
    val progressUpdatedAt: Long?,
)

/** 首页 / 我的书架「继续阅读」卡片。 */
data class ContinueInfo(
    @Embedded val progress: ProgressEntity,
    val comicTitle: String,
    val chapterTitle: String,
    val pageCount: Int,
    val coverFileName: String?,
    val firstPageFile: String?,
)

/** 「我的」页面阅读记录的一行。 */
data class HistoryItem(
    @Embedded val progress: ProgressEntity,
    val comicTitle: String,
    val chapterTitle: String,
    val pageCount: Int,
    val chapterCount: Int,
    val coverFileName: String?,
    val firstPageFile: String?,
)

/** 章节列表项（旧版投影，保留给回收站 / 备份等仍然只需要张数的位置）。 */
data class ChapterWithCount(
    @Embedded val chapter: ChapterEntity,
    val pageCount: Int,
)

/**
 * 章节列表项：附带该话图片张数、章节缩略图来源文件与阅读状态。一条 SQL 取齐，避免逐话查询。
 *
 * [thumbPageFile] 是该话**倒数第二张**有效图片的文件名（只有 1 张时是这唯一一张，空章节为 null），
 * 章节列表用它生成缩略图并裁剪成一个小片段展示。
 */
data class ChapterWithInfo(
    @Embedded val chapter: ChapterEntity,
    val pageCount: Int,
    val thumbPageFile: String?,
    val readState: Int,
)

// ---------- 回收站展示用的行 ----------

data class DeletedComic(
    val id: Long,
    val title: String,
    val deletedAt: Long,
    val chapterCount: Int,
)

data class DeletedChapter(
    val id: Long,
    val comicId: Long,
    val title: String,
    val deletedAt: Long,
    val comicTitle: String,
)

data class DeletedPage(
    val id: Long,
    val chapterId: Long,
    val fileName: String,
    val originalName: String,
    val deletedAt: Long,
    val chapterTitle: String,
    val comicTitle: String,
)