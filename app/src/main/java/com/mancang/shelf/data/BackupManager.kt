package com.mancang.shelf.data

import androidx.room.withTransaction
import com.mancang.shelf.util.Format
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * 备份文件（ZIP）结构（2.0，schema = 2）：
 *   manifest.json     书库清单：漫画（含书架封面 + 详情大图）、章节、图片顺序、阅读进度（含图内位置）、
 *                     个人书架成员关系（inShelf / shelfAddedAt）、每话阅读状态（readState）
 *   files/{fileName}  每张漫画原图
 *   covers/{name}     书架封面与详情大图
 * 缩略图不进入备份，恢复时由原图重新生成。
 *
 * 兼容性：仍可恢复 1.0 导出的 schema = 1 备份（缺少的字段取默认值：
 * detailCoverFileName = null、inShelf = null → 视为已加入书架、readState = 0、pageOffsetRatio = 0）。
 */
@Serializable
data class BackupManifest(
    val app: String = "mancang",
    val schema: Int = 2,
    val exportedAt: Long = 0L,
    val comics: List<BackupComic> = emptyList(),
)

@Serializable
data class BackupComic(
    val title: String,
    val description: String = "",
    /** 书架封面（竖版） */
    val coverFileName: String? = null,
    /** 2.0：详情大图（横版） */
    val detailCoverFileName: String? = null,
    val createdAt: Long = 0L,
    /** 2.0：是否在个人书架中。null 表示 1.0 备份没有该字段 → 恢复时按升级规则加入书架 */
    val inShelf: Boolean? = null,
    val shelfAddedAt: Long? = null,
    val chapters: List<BackupChapter> = emptyList(),
    val progress: BackupProgress? = null,
)

@Serializable
data class BackupChapter(
    val title: String,
    val createdAt: Long = 0L,
    /** 2.0：0 未读 / 1 阅读中 / 2 已读 */
    val readState: Int = 0,
    val pages: List<BackupPage> = emptyList(),
)

@Serializable
data class BackupPage(
    val fileName: String,
    val originalName: String = "",
    val width: Int = 0,
    val height: Int = 0,
)

@Serializable
data class BackupProgress(
    val chapterIndex: Int,
    val pageIndex: Int,
    val updatedAt: Long = 0L,
    /** 2.0：图片内部阅读位置（0..1） */
    val pageOffsetRatio: Float = 0f,
)

data class BackupResult(
    val success: Boolean,
    val message: String,
    val comics: Int = 0,
    val chapters: Int = 0,
    val pages: Int = 0,
)

class BackupManager(db: AppDatabase, private val imageStore: ImageStore, private val prefs: UserPreferences) {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val db = db
    private val comicDao = db.comicDao()
    private val chapterDao = db.chapterDao()
    private val pageDao = db.pageDao()
    private val progressDao = db.progressDao()
    private val readStateDao = db.readStateDao()

    private fun authorOnly(): BackupResult? =
        if (prefs.currentMode != AppMode.AUTHOR) BackupResult(false, "当前为读者模式，请先切换到作者模式") else null

    /**
     * 导出指定漫画（comicIds 为 null 时导出整个书架）。
     * 导出前先核对清单引用的每个原图与封面文件都真实存在：只要有缺失就整体失败，
     * 不会生成一份「看起来成功但缺图」的备份。
     */
    suspend fun export(comicIds: List<Long>?, out: OutputStream): BackupResult = withContext(Dispatchers.IO) {
        authorOnly()?.let { return@withContext it }
        try {
            val comics = if (comicIds == null) comicDao.getActive() else comicIds.mapNotNull { comicDao.getActiveById(it) }
            val shelfMembers = comicDao.getAllShelfMembers().associateBy { it.comicId }
            val readStates = readStateDao.getAll().associateBy { it.chapterId }
            val manifestComics = ArrayList<BackupComic>()
            val pageFiles = LinkedHashSet<String>()
            val coverFiles = LinkedHashSet<String>()
            for (c in comics) {
                val chapters = chapterDao.getActive(c.id)
                val chapterIdToIndex = HashMap<Long, Int>()
                val backupChapters = ArrayList<BackupChapter>()
                for ((ci, ch) in chapters.withIndex()) {
                    chapterIdToIndex[ch.id] = ci
                    val pages = pageDao.getActive(ch.id)
                    pages.forEach { pageFiles.add(it.fileName) }
                    backupChapters.add(
                        BackupChapter(
                            title = ch.title,
                            createdAt = ch.createdAt,
                            readState = readStates[ch.id]?.state ?: ReadState.UNREAD,
                            pages = pages.map { BackupPage(it.fileName, it.originalName, it.width, it.height) },
                        )
                    )
                }
                var progress: BackupProgress? = null
                val pr = progressDao.get(c.id)
                if (pr != null) {
                    val ci = chapterIdToIndex[pr.chapterId]
                    if (ci != null) {
                        val pages = pageDao.getActive(pr.chapterId)
                        val pi = pages.indexOfFirst { it.id == pr.pageId }
                        if (pi >= 0) {
                            progress = BackupProgress(
                                chapterIndex = ci,
                                pageIndex = pi,
                                updatedAt = pr.updatedAt,
                                pageOffsetRatio = pr.pageOffsetRatio,
                            )
                        }
                    }
                }
                c.coverFileName?.let { coverFiles.add(it) }
                c.detailCoverFileName?.let { coverFiles.add(it) }
                val member = shelfMembers[c.id]
                manifestComics.add(
                    BackupComic(
                        title = c.title,
                        description = c.description,
                        coverFileName = c.coverFileName,
                        detailCoverFileName = c.detailCoverFileName,
                        createdAt = c.createdAt,
                        inShelf = member != null,
                        shelfAddedAt = member?.addedAt,
                        chapters = backupChapters,
                        progress = progress,
                    )
                )
            }

            // 完整性检查：缺少任何被引用的文件都直接失败，避免提示「导出成功」却丢了图片
            val missing = ArrayList<String>()
            pageFiles.forEach { if (!imageStore.pageFile(it).exists()) missing.add("原图 $it") }
            coverFiles.forEach { if (!imageStore.coverFile(it).exists()) missing.add("封面 $it") }
            if (missing.isNotEmpty()) {
                return@withContext BackupResult(
                    false,
                    "导出失败：有 ${missing.size} 个图片文件缺失，无法生成完整备份（如 ${missing.first()}）",
                )
            }

            val manifest = BackupManifest(exportedAt = System.currentTimeMillis(), comics = manifestComics)
            ZipOutputStream(out.buffered()).use { zos ->
                zos.putNextEntry(ZipEntry("manifest.json"))
                zos.write(json.encodeToString(manifest).toByteArray(Charsets.UTF_8))
                zos.closeEntry()
                for (name in pageFiles) {
                    val f = imageStore.pageFile(name)
                    zos.putNextEntry(ZipEntry("files/$name"))
                    f.inputStream().use { it.copyTo(zos) }
                    zos.closeEntry()
                }
                for (name in coverFiles) {
                    val f = imageStore.coverFile(name)
                    zos.putNextEntry(ZipEntry("covers/$name"))
                    f.inputStream().use { it.copyTo(zos) }
                    zos.closeEntry()
                }
            }
            BackupResult(
                success = true,
                message = "已导出 ${manifestComics.size} 本漫画",
                comics = manifestComics.size,
                chapters = manifestComics.sumOf { it.chapters.size },
                pages = manifestComics.sumOf { c -> c.chapters.sumOf { it.pages.size } },
            )
        } catch (e: Exception) {
            BackupResult(false, "导出失败：${e.message ?: "未知错误"}")
        }
    }

    /**
     * 从备份 ZIP 恢复：备份内容追加到现有书架末尾，不覆盖已有漫画。
     * 步骤：读清单 → 校验清单引用的所有原图 / 封面都存在于 ZIP 中 → 解压到临时目录 →
     * 检查剩余空间 → 数据库事务写入（漫画、双封面、书架成员、章节、阅读状态、图片、进度）→
     * 任一步失败都会回滚数据库并清理已经复制进来的文件。
     */
    suspend fun restore(input: InputStream): BackupResult = withContext(Dispatchers.IO) {
        authorOnly()?.let { return@withContext it }
        val tmp = File(imageStore.restoreTmpDir, "work_" + System.currentTimeMillis())
        try {
            if (tmp.exists()) tmp.deleteRecursively()
            val extractDir = File(tmp, "extract")
            extractDir.mkdirs()
            val zipFile = File(tmp, "backup.zip")
            input.use { inp -> zipFile.outputStream().use { inp.copyTo(it) } }

            // 1) 读取清单，同时记下 ZIP 里实际存在的条目名
            var manifest: BackupManifest? = null
            val zipEntries = HashSet<String>()
            ZipInputStream(zipFile.inputStream().buffered()).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory) {
                        val name = entry.name
                        zipEntries.add(name)
                        if (name == "manifest.json") {
                            val text = zis.readBytes().toString(Charsets.UTF_8)
                            manifest = json.decodeFromString(BackupManifest.serializer(), text)
                        }
                    }
                    entry = zis.nextEntry
                }
            }
            val m = manifest ?: return@withContext BackupResult(false, "备份文件无效：缺少清单 manifest.json")
            if (m.app != "mancang") return@withContext BackupResult(false, "这不是漫藏导出的备份文件")
            if (m.schema > 2) return@withContext BackupResult(false, "备份由更新版本的应用导出（schema ${m.schema}），请升级后再恢复")

            // 2) 校验清单引用的每一个文件都在 ZIP 里（恢复前验证，避免恢复到一半才发现缺图）
            val missing = ArrayList<String>()
            for (bc in m.comics) {
                bc.coverFileName?.let { if ("covers/${File(it).name}" !in zipEntries) missing.add(it) }
                bc.detailCoverFileName?.let { if ("covers/${File(it).name}" !in zipEntries) missing.add(it) }
                for (ch in bc.chapters) {
                    for (pg in ch.pages) {
                        if ("files/${File(pg.fileName).name}" !in zipEntries) missing.add(pg.fileName)
                    }
                }
            }
            if (missing.isNotEmpty()) {
                return@withContext BackupResult(
                    false,
                    "备份文件不完整：清单引用了 ${missing.size} 个文件，但 ZIP 中缺少（如 ${missing.first()}），已取消恢复",
                )
            }

            // 3) 解压 files/ 与 covers/（只取文件名部分，防止路径穿越）
            ZipInputStream(zipFile.inputStream().buffered()).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    val name = entry.name
                    if (!entry.isDirectory && (name.startsWith("files/") || name.startsWith("covers/"))) {
                        val safe = name.substringAfter('/').substringAfterLast('/')
                        if (safe.isNotEmpty() && safe != "." && safe != "..") {
                            val dir = if (name.startsWith("files/")) "files" else "covers"
                            val dst = File(extractDir, "$dir/$safe")
                            dst.parentFile?.mkdirs()
                            dst.outputStream().use { zis.copyTo(it) }
                        }
                    }
                    entry = zis.nextEntry
                }
            }

            // 4) 检查剩余空间：原图 + 缩略图余量（约 50%）+ 20MB 安全余量
            val extractedBytes = File(extractDir, "files").listFiles()?.sumOf { it.length() } ?: 0L
            if (imageStore.pageFile("").parentFile.let { it?.usableSpace ?: 0L } < extractedBytes + extractedBytes / 2 + 20L * 1024 * 1024) {
                return@withContext BackupResult(false, "存储空间不足，无法恢复（需要约 ${Format.bytes(extractedBytes)}）")
            }

            // 5) 写入数据库并移动文件
            val movedPageFiles = ArrayList<String>()
            val movedCovers = ArrayList<File>()
            var comicCount = 0
            var chapterCount = 0
            var pageCount = 0
            try {
                val now = System.currentTimeMillis()
                var sort = comicDao.maxSortOrder() + 1
                db.withTransaction {
                    for (bc in m.comics) {
                        val comicId = comicDao.insert(
                            ComicEntity(
                                title = bc.title.ifBlank { "未命名漫画" },
                                description = bc.description,
                                sortOrder = sort++,
                                createdAt = if (bc.createdAt > 0) bc.createdAt else now,
                                updatedAt = now,
                            )
                        )
                        comicCount++
                        // 书架封面
                        if (bc.coverFileName != null) {
                            val src = File(extractDir, "covers/${File(bc.coverFileName).name}")
                            if (src.exists()) {
                                val newCover = imageStore.newCoverName("cover_")
                                val dst = File(imageStore.coverDir, newCover)
                                if (!imageStore.copyFile(src, dst)) throw IOException("封面写入失败")
                                comicDao.updateCover(comicId, newCover, now)
                                movedCovers.add(dst)
                            }
                        }
                        // 详情大图（2.0）
                        if (bc.detailCoverFileName != null) {
                            val src = File(extractDir, "covers/${File(bc.detailCoverFileName).name}")
                            if (src.exists()) {
                                val newDetail = imageStore.newCoverName("detail_")
                                val dst = File(imageStore.coverDir, newDetail)
                                if (!imageStore.copyFile(src, dst)) throw IOException("详情大图写入失败")
                                comicDao.updateDetailCover(comicId, newDetail, now)
                                movedCovers.add(dst)
                            }
                        }
                        // 个人书架成员关系：1.0 备份没有 inShelf 字段 → 按升级规则加入书架
                        if (bc.inShelf != false) {
                            comicDao.insertShelf(
                                ShelfMemberEntity(
                                    comicId = comicId,
                                    addedAt = bc.shelfAddedAt ?: now,
                                )
                            )
                        }
                        val chapterIds = ArrayList<Long>()
                        for (bch in bc.chapters) {
                            val chId = chapterDao.insert(
                                ChapterEntity(
                                    comicId = comicId,
                                    title = bch.title.ifBlank { "未命名" },
                                    sortOrder = chapterIds.size,
                                    createdAt = if (bch.createdAt > 0) bch.createdAt else now,
                                    updatedAt = now,
                                )
                            )
                            chapterIds.add(chId)
                            chapterCount++
                            if (bch.readState == ReadState.READING || bch.readState == ReadState.READ) {
                                readStateDao.upsert(
                                    ChapterReadStateEntity(
                                        chapterId = chId,
                                        comicId = comicId,
                                        state = bch.readState,
                                        updatedAt = now,
                                    )
                                )
                            }
                            var pageOrder = 0
                            for (bp in bch.pages) {
                                val src = File(extractDir, "files/${File(bp.fileName).name}")
                                if (!src.exists()) throw IOException("缺少原图 ${bp.fileName}")
                                var newName = File(bp.fileName).name
                                if (imageStore.pageFile(newName).exists()) {
                                    newName = java.util.UUID.randomUUID().toString().replace("-", "").take(16) +
                                        "." + newName.substringAfterLast('.', "jpg")
                                }
                                val dst = imageStore.pageFile(newName)
                                if (!imageStore.copyFile(src, dst)) throw IOException("原图写入失败 $newName")
                                movedPageFiles.add(newName)
                                val bounds = imageStore.readBounds(dst)
                                if (!imageStore.generateThumb(dst, imageStore.thumbFile(newName))) {
                                    throw IOException("图片已损坏，无法生成缩略图：$newName")
                                }
                                pageDao.insert(
                                    PageEntity(
                                        chapterId = chId,
                                        fileName = newName,
                                        originalName = bp.originalName,
                                        width = bounds?.first ?: bp.width,
                                        height = bounds?.second ?: bp.height,
                                        sortOrder = pageOrder++,
                                    )
                                )
                                pageCount++
                            }
                        }
                        // 阅读进度：按清单里的章节下标 / 图片下标映射到新 ID，并恢复图内位置
                        val bp = bc.progress
                        if (bp != null) {
                            val chId = chapterIds.getOrNull(bp.chapterIndex)
                            if (chId != null) {
                                val pages = pageDao.getActive(chId)
                                val page = pages.getOrNull(bp.pageIndex)
                                if (page != null) {
                                    progressDao.upsert(
                                        ProgressEntity(
                                            comicId = comicId,
                                            chapterId = chId,
                                            pageId = page.id,
                                            pageIndexHint = bp.pageIndex,
                                            pageOffsetRatio = bp.pageOffsetRatio.coerceIn(0f, 1f),
                                            updatedAt = if (bp.updatedAt > 0) bp.updatedAt else now,
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                // 事务已回滚数据库，清理已经复制进来的文件，确保不破坏原有书架
                movedPageFiles.forEach { imageStore.deletePageFiles(it) }
                movedCovers.forEach { runCatching { it.delete() } }
                return@withContext BackupResult(false, "恢复失败，已保留原有数据（${e.message ?: "未知错误"}）")
            }
            BackupResult(
                success = true,
                message = "恢复完成：$comicCount 本漫画 · $chapterCount 话 · $pageCount 张图片",
                comics = comicCount,
                chapters = chapterCount,
                pages = pageCount,
            )
        } catch (e: Exception) {
            BackupResult(false, "恢复失败：文件已损坏或不是有效的备份（${e.message ?: "未知错误"}）")
        } finally {
            runCatching { tmp.deleteRecursively() }
        }
    }
}