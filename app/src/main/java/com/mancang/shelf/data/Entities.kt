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

/**
 * 章节封面规则常量（2.1 新增，chapters.chapterCoverMode）：
 *  - [AUTO_SECOND_LAST] 自动使用该话倒数第二张有效图片（只有 1 张用这一张；默认，延续 v2.0.1 规则）
 *  - [AUTO_FIRST] 自动使用第一张有效图片
 *  - [CUSTOM] 使用作者选定的独立封面（chapters.chapterCoverFileName 指向 covers/chapter_xxx.jpg）
 * 排序、替换、删除和恢复后都按当前有效图片顺序重新计算；自选封面缺失 / 解码失败时回退到 [AUTO_SECOND_LAST]。
 */
object ChapterCoverMode {
    /**
     * 3.4 起 0 的语义改为「自动 · 人物优先（默认）」：从倒数第二张有效图向前逐张离线检测人物，
     * 查到第一张可用人物就裁剪 3:4 480×640 作为章节缩略图；都没找到时回退旧的「倒数第二张无裁剪」。
     * 旧备份里缺省 / 0 的值不需要迁移，直接按此默认解释。
     */
    const val AUTO_SECOND_LAST = 0

    /** 3.4 新默认值别名：自动 · 人物优先（倒数第二张起） */
    const val AUTO_PERSON = 0

    const val AUTO_FIRST = 1
    const val CUSTOM = 2

    /** 3.4 新增显式选项：自动 · 倒数第二张（旧规则，不检测人物、不裁剪） */
    const val AUTO_LEGACY_SECOND_LAST = 3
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
    /** 2.1 新增：章节封面规则，默认 [ChapterCoverMode.AUTO_SECOND_LAST]（迁移时旧章节全部取 0） */
    @ColumnInfo(defaultValue = "0")
    val chapterCoverMode: Int = ChapterCoverMode.AUTO_SECOND_LAST,
    /** 2.1 新增：自选章节封面文件名（covers 目录下的 chapter_xxx.jpg）；仅自选模式使用，可空 */
    val chapterCoverFileName: String? = null,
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
    /**
     * 2.1 新增：退出时本话的阅读百分比（0..1，按正文显示高度累计、可滚动距离归一；仅用于书架 / 继续阅读 / 阅读记录展示）。
     * 为空表示旧记录或尚未计算（界面回退显示「第 N / M 张」）。页内定位仍以 pageId + pageIndexHint + pageOffsetRatio 为准。
     */
    val chapterPercent: Float? = null,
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
 * 章节列表项：附带该话图片张数、两种自动规则所需的图片文件名与阅读状态。一条 SQL 取齐，避免逐话查询。
 *
 * [thumbPageFile] 是该话**倒数第二张**有效图片的文件名（只有 1 张时是这唯一一张，空章节为 null）；
 * [firstPageFile] 是该话**第一张**有效图片的文件名（空章节为 null）。
 * 章节封面规则（2.1）见 [ChapterCoverMode]：默认用 [thumbPageFile]，自动首张用 [firstPageFile]，
 * 自选用 chapter.chapterCoverFileName。
 */
data class ChapterWithInfo(
    @Embedded val chapter: ChapterEntity,
    val pageCount: Int,
    val thumbPageFile: String?,
    val firstPageFile: String?,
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