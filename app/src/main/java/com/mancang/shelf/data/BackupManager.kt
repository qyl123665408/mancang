package com.mancang.shelf.data

import androidx.room.withTransaction
import com.mancang.shelf.util.Format
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * 备份文件（ZIP）结构：
 *   manifest.json     书架清单：漫画、章节、图片顺序、阅读进度
 *   files/{fileName}  每张漫画原图
 *   covers/{name}     封面
 * 缩略图不进入备份，恢复时由原图重新生成。
 */
@Serializable
data class BackupManifest(
    val app: String = "mancang",
    val schema: Int = 1,
    val exportedAt: Long = 0L,
    val comics: List<BackupComic> = emptyList(),
)

@Serializable
data class BackupComic(
    val title: String,
    val description: String = "",
    val coverFileName: String? = null,
    val createdAt: Long = 0L,
    val chapters: List<BackupChapter> = emptyList(),
    val progress: BackupProgress? = null,
)

@Serializable
data class BackupChapter(
    val title: String,
    val createdAt: Long = 0L,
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
)

data class BackupResult(
    val success: Boolean,
    val message: String,
    val comics: Int = 0,
    val chapters: Int = 0,
    val pages: Int = 0,
)

class BackupManager(db: AppDatabase, private val imageStore: ImageStore) {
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

    /** 导出指定漫画（comicIds 为 null 时导出整个书架）。 */
    suspend fun export(comicIds: List<Long>?, out: OutputStream): BackupResult = withContext(Dispatchers.IO) {
        try {
            val comics = if (comicIds == null) comicDao.getActive() else comicIds.mapNotNull { comicDao.getActiveById(it) }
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
                        if (pi >= 0) progress = BackupProgress(ci, pi, pr.updatedAt)
                    }
                }
                c.coverFileName?.let { coverFiles.add(it) }
                manifestComics.add(
                    BackupComic(
                        title = c.title,
                        description = c.description,
                        coverFileName = c.coverFileName,
                        createdAt = c.createdAt,
                        chapters = backupChapters,
                        progress = progress,
                    )
                )
            }
            val manifest = BackupManifest(exportedAt = System.currentTimeMillis(), comics = manifestComics)
            ZipOutputStream(out.buffered()).use { zos ->
                zos.putNextEntry(ZipEntry("manifest.json"))
                zos.write(json.encodeToString(manifest).toByteArray(Charsets.UTF_8))
                zos.closeEntry()
                for (name in pageFiles) {
                    val f = imageStore.pageFile(name)
                    if (f.exists()) {
                        zos.putNextEntry(ZipEntry("files/$name"))
                        f.inputStream().use { it.copyTo(zos) }
                        zos.closeEntry()
                    }
                }
                for (name in coverFiles) {
                    val f = imageStore.coverFile(name)
                    if (f.exists()) {
                        zos.putNextEntry(ZipEntry("covers/$name"))
                        f.inputStream().use { it.copyTo(zos) }
                        zos.closeEntry()
                    }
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
     * 先校验格式与剩余空间，再解压到临时目录；数据库写入放在事务里，
     * 任何一步失败都会回滚数据库并清理已经复制进来的文件。
     */
    suspend fun restore(input: InputStream): BackupResult = withContext(Dispatchers.IO) {
        val tmp = File(imageStore.restoreTmpDir, "work_" + System.currentTimeMillis())
        try {
            if (tmp.exists()) tmp.deleteRecursively()
            val extractDir = File(tmp, "extract")
            extractDir.mkdirs()
            val zipFile = File(tmp, "backup.zip")
            input.use { inp -> zipFile.outputStream().use { inp.copyTo(it) } }

            // 1) 读取清单
            var manifest: BackupManifest? = null
            ZipInputStream(zipFile.inputStream().buffered()).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory && entry.name == "manifest.json") {
                        val text = zis.readBytes().toString(Charsets.UTF_8)
                        manifest = json.decodeFromString(BackupManifest.serializer(), text)
                    }
                    entry = zis.nextEntry
                }
            }
            val m = manifest ?: return@withContext BackupResult(false, "备份文件无效：缺少清单 manifest.json")
            if (m.app != "mancang") return@withContext BackupResult(false, "这不是漫藏导出的备份文件")
            if (m.schema > 1) return@withContext BackupResult(false, "备份由更新版本的应用导出（schema ${m.schema}），请升级后再恢复")

            // 2) 解压 files/ 与 covers/（只取文件名部分，防止路径穿越）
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

            // 3) 检查剩余空间：原图 + 缩略图余量（约 50%）+ 20MB 安全余量
            val extractedBytes = File(extractDir, "files").listFiles()?.sumOf { it.length() } ?: 0L
            if (imageStore.pageFile("").parentFile.let { it?.usableSpace ?: 0L } < extractedBytes + extractedBytes / 2 + 20L * 1024 * 1024) {
                return@withContext BackupResult(false, "存储空间不足，无法恢复（需要约 ${Format.bytes(extractedBytes)}）")
            }

            // 4) 写入数据库并移动文件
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
                        // 封面
                        if (bc.coverFileName != null) {
                            val src = File(extractDir, "covers/${File(bc.coverFileName).name}")
                            if (src.exists()) {
                                val newCover = "cover_" + java.util.UUID.randomUUID().toString().replace("-", "").take(12) + ".jpg"
                                val dst = File(imageStore.coverDir, newCover)
                                if (imageStore.copyFile(src, dst)) {
                                    comicDao.updateCover(comicId, newCover, now)
                                    movedCovers.add(dst)
                                }
                            }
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
                            var pageOrder = 0
                            for (bp in bch.pages) {
                                val src = File(extractDir, "files/${File(bp.fileName).name}")
                                if (!src.exists()) continue
                                var newName = File(bp.fileName).name
                                if (imageStore.pageFile(newName).exists()) {
                                    newName = java.util.UUID.randomUUID().toString().replace("-", "").take(16) +
                                        "." + newName.substringAfterLast('.', "jpg")
                                }
                                val dst = imageStore.pageFile(newName)
                                if (!imageStore.copyFile(src, dst)) continue
                                movedPageFiles.add(newName)
                                val bounds = imageStore.readBounds(dst)
                                if (!imageStore.generateThumb(dst, imageStore.thumbFile(newName))) {
                                    dst.delete()
                                    movedPageFiles.remove(newName)
                                    continue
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
                        // 阅读进度：按清单里的章节下标 / 图片下标映射到新 ID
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