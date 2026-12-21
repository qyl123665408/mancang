package com.mancang.shelf.data

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 四类核心记录：漫画、章节、图片、阅读进度。
 * 每本漫画、每一话、每张图片都有独立 ID 与排序位置（sortOrder）。
 * deletedAt 不为空表示已被删除并进入回收站（软删除，30 天内可恢复）。
 */

@Entity(tableName = "comics")
data class ComicEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val description: String = "",
    /** 用户指定或设置的封面文件名（存在于 covers 目录）；为空时使用第一话第一张图 */
    val coverFileName: String? = null,
    val sortOrder: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = createdAt,
    val deletedAt: Long? = null,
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
    val updatedAt: Long = System.currentTimeMillis(),
)

/** 书架网格里的一本漫画：附带章节数与第一张图的文件名（用于默认封面）。 */
data class ComicCard(
    @Embedded val comic: ComicEntity,
    val chapterCount: Int,
    val firstPageFile: String?,
)

/** 首页「继续阅读」卡片。 */
data class ContinueInfo(
    @Embedded val progress: ProgressEntity,
    val comicTitle: String,
    val chapterTitle: String,
    val pageCount: Int,
    val coverFileName: String?,
    val firstPageFile: String?,
)

/** 章节列表项：附带该话的图片张数。 */
data class ChapterWithCount(
    @Embedded val chapter: ChapterEntity,
    val pageCount: Int,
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