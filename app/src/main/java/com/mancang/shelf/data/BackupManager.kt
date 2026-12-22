package com.mancang.shelf.data

import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** 备份 / 恢复的业务异常：message 直接展示给作者。 */
class BackupException(message: String) : Exception(message)

/** 备份清单（manifest.json，ZIP 内根目录，固定名 manifest.json，格式版本 3）。 */
@Serializable
data class BackupManifest(
    val app: String = APP_ID,
    val schema: Int = CURRENT_SCHEMA,
    val exportedAt: Long = 0L,
    val comics: List<BackupComic> = emptyList(),
) {
    companion object {
        const val APP_ID = "mancang"
        const val CURRENT_SCHEMA = 3
        const val MANIFEST_NAME = "manifest.json"
        const val FILES_PREFIX = "files/"
        /** 1.0 / 2.0 备份把书架封面与详情大图放在 covers/ 下；2.1 起统一放到 files/ 下，恢复时兼容读取 */
        const val LEGACY_COVERS_PREFIX = "covers/"

        /**
         * 2.1：在备份 ZIP 里查找逻辑文件名对应的条目。
         * 先找 files/<name>（当前格式），找不到且是封面类文件时回退到旧格式的 covers/<name>。
         */
        fun findEntry(z: ZipFile, name: String, cover: Boolean): ZipEntry? =
            z.getEntry(FILES_PREFIX + name) ?: if (cover) z.getEntry(LEGACY_COVERS_PREFIX + name) else null
    }
}

/**
 * 一部漫画的备份描述（书库记录 + 章节 + 图片 + 阅读状态 + 进度）。
 * 2.1（schema 3）新增：章节封面规则 coverMode / coverFileName；阅读进度 chapterPercent。
 */
@Serializable
data class BackupComic(
    val title: String,
    val description: String = "",
    val coverFileName: String? = null,
    /** 2.0 新增：详情大图（书架封面与详情大图分别保存、互不替代） */
    val detailCoverFileName: String? = null,
    val createdAt: Long = 0L,
    /** 2.0 新增：是否在个人书架；null（1.0 备份没有此字段）按升级规则视为已加入书架 */
    val inShelf: Boolean? = null,
    /** 2.0 新增：加入书架的时间 */
    val shelfAddedAt: Long? = null,
    val chapters: List<BackupChapter> = emptyList(),
    val progress: BackupProgress? = null,
)

@Serializable
data class BackupChapter(
    val title: String,
    val createdAt: Long = 0L,
    /** 2.0 新增：阅读状态（UNREAD / READING / READ）；1.0 备份没有此字段，按未读处理 */
    val readState: Int = ReadState.UNREAD,
    /** 2.1 新增（schema 3）：章节封面规则 0 倒数第二张 / 1 首张 / 2 自选；旧备份缺省为 0 */
    val coverMode: Int = ChapterCoverMode.AUTO_SECOND_LAST,
    /** 2.1 新增（schema 3）：自选章节封面在 ZIP 内的文件名（files/ 下，chapter_ 前缀）；非自选为 null */
    val coverFileName: String? = null,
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
    /** 2.0 新增：该图片内部的阅读位置（0..1）；1.0 备份没有此字段按 0 处理 */
    val pageOffsetRatio: Float = 0f,
    /** 2.1 新增（schema 3）：退出时本话阅读百分比（0..1）；旧备份为 null（界面回退显示第 N / M 张） */
    val chapterPercent: Float? = null,
)

/** 2.1：备份写入结果。 */
data class ExportSummary(
    val comicCount: Int,
    val chapterCount: Int,
    val pageCount: Int,
    val fileBytes: Long,
)

/** 恢复前预览里的一部作品。 */
data class RestoreComicInfo(
    val title: String,
    val chapterCount: Int,
    val pageCount: Int,
    /** 与书库中现有作品内容完全相同 / 同名不同内容时，对应的现有漫画 id */
    val existingId: Long? = null,
)

/**
 * 2.1：恢复前只读校验与大小核算的结果（不改动书库）。
 * [fatal] 非空表示不能继续恢复（版本过高 / 清单损坏 / 缺文件等），并指出具体对象。
 */
data class InspectResult(
    val schema: Int,
    val exportedAt: Long,
    val zipBytes: Long,
    /** 备份包解压后全部文件条目的总大小（预估，条目大小未知时偏小） */
    val extractedBytes: Long,
    /** 恢复到书库预计占用：原图 + 封面 + 章节封面 + 缩略图估算 */
    val writeBytes: Long,
    /** 写入前需要预留的余量 */
    val safetyBytes: Long,
    val totalComics: Int,
    val totalChapters: Int,
    val totalPages: Int,
    val identical: List<RestoreComicInfo>,
    val conflicts: List<RestoreComicInfo>,
    val others: List<RestoreComicInfo>,
    val issues: List<String>,
    val fatal: String? = null,
) {
    val recoverable: Int get() = identical.size + conflicts.size + others.size
}

/** 同名但内容不同时的处理方式。 */
enum class ConflictChoice { SKIP, SAVE_AS_COPY }

data class RestoreOptions(
    /** 与现有内容完全相同的作品：默认跳过 */
    val skipIdentical: Boolean = true,
    /** 同名但内容不同：跳过或另存副本（不自动覆盖） */
    val conflictChoice: ConflictChoice = ConflictChoice.SKIP,
)

data class RestoreResult(
    val restoredComics: Int,
    val restoredChapters: Int,
    val restoredPages: Int,
    val skippedIdentical: Int,
    val skippedConflicts: Int,
    val renamedCopies: Int,
    val notes: List<String> = emptyList(),
)

/**
 * 备份与恢复（2.1）：
 *
 * 备份：把漫画记录、章节（含封面规则 / 自选封面）、图片原图与封面写成一个 ZIP（manifest.json + files/）。
 *  - 全量备份不包含回收站、草稿与孤立文件；导出前先检查所有引用文件存在（缺失则指出具体文件并取消）；
 *  - 导出完成后重新打开 ZIP 核对条目数与清单，确认为完整可读的压缩包才算成功。
 *
 * 恢复：先只读 [inspect]（版本、清单完整性、缺文件、重复项与同名冲突、预计空间），作者确认后再 [restore]。
 *  - 兼容格式 1、2、3；格式高于 3 时阻止并提示先升级应用；
 *  - 与现有作品标题与章节内容完全相同 → 默认跳过，不重复写入；同名但内容不同 → 跳过或另存副本，不自动覆盖；
 *  - 缺文件、自选封面缺失、校验失败时阻止恢复并指出具体作品 / 章节 / 文件；
 *  - 写入前与写入中持续检查可用空间；任一本失败时回滚本次新增的全部文件（不破坏原书库）；
 *  - 与备份、导入提交、清理互斥执行（[LibraryRepository.runExclusive]）。
 */
class BackupManager(private val repo: LibraryRepository) {
    private val db = repo.db
    private val imageStore = repo.imageStore
    private val comicDao = db.comicDao()
    private val chapterDao = db.chapterDao()
    private val pageDao = db.pageDao()
    private val progressDao = db.progressDao()
    private val readStateDao = db.readStateDao()

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val lenientJson = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    // ==================== 导出 ====================

    /**
     * 导出备份：[comicIds] 为 null 表示备份全部漫画，否则只备份指定的有效漫画。
     * 文件缺失 / 空间不足 / 写入中断时抛出 [BackupException]，并删除未完成的输出文件。
     */
    suspend fun export(comicIds: List<Long>?, outFile: File, onProgress: (String) -> Unit = {}): ExportSummary =
        repo.runExclusive {
            repo.requireAuthor()
            withContext(Dispatchers.IO) { exportInternal(comicIds, outFile, onProgress) }
        }

    private fun exportInternal(comicIds: List<Long>?, outFile: File, onProgress: (String) -> Unit): ExportSummary {
        val comics = if (comicIds == null) {
            kotlinx.coroutines.runBlocking { comicDao.getAllActive() }
        } else {
            kotlinx.coroutines.runBlocking { comicIds.mapNotNull { comicDao.getActiveById(it) } }
        }
        if (comics.isEmpty()) throw BackupException("没有可备份的漫画")

        onProgress("正在检查要备份的文件…")
        // 1) 前检：列出所有需要打包的文件，确认全部存在
        data class PlanComic(val comic: ComicEntity, val chapters: List<ChapterEntity>, val pages: List<List<PageEntity>>)
        val plans = comics.map { comic ->
            val chapters = kotlinx.coroutines.runBlocking { chapterDao.getActive(comic.id) }
            val pages = chapters.map { ch -> kotlinx.coroutines.runBlocking { pageDao.getActive(ch.id) } }
            PlanComic(comic, chapters, pages)
        }
        val entryNames = LinkedHashSet<String>()
        val missing = ArrayList<String>()
        val totalBytes = ArrayList<Long>()
        fun checkCover(name: String?, owner: String) {
            if (name.isNullOrEmpty()) return
            val f = imageStore.coverFile(name)
            if (!f.exists() || f.length() <= 0) {
                missing.add("封面：$name（$owner）")
            } else {
                entryNames.add(name)
                totalBytes.add(f.length())
            }
        }
        for (p in plans) {
            checkCover(p.comic.coverFileName, "作品《${p.comic.title}》")
            checkCover(p.comic.detailCoverFileName, "作品《${p.comic.title}》详情大图")
            p.chapters.forEachIndexed { ci, ch ->
                checkCover(ch.chapterCoverFileName, "作品《${p.comic.title}》章节「${ch.title}」自定义封面")
                p.pages[ci].forEach { pg ->
                    val f = imageStore.pageFile(pg.fileName)
                    if (!f.exists() || f.length() <= 0) {
                        missing.add("图片：${pg.fileName}（《${p.comic.title}》·「${ch.title}」${pg.originalName.ifBlank { "" }}）")
                    } else {
                        entryNames.add(pg.fileName)
                        totalBytes.add(f.length())
                    }
                }
            }
        }
        if (missing.isNotEmpty()) {
            throw BackupException("以下文件缺失，无法完成备份，请先清理或修复后再试：\n" + missing.take(12).joinToString("\n") +
                if (missing.size > 12) "\n… 共 ${missing.size} 个" else "")
        }
        val estimated = totalBytes.sum() + 64 * 1024
        val parent = outFile.parentFile
        if (parent != null && !parent.exists()) parent.mkdirs()
        if ((parent ?: outFile).usableSpace < estimated + SAFETY_MARGIN_BYTES) {
            throw BackupException("存储空间不足，无法完成备份（约需 ${formatBytes(estimated)}，可用 ${formatBytes((parent ?: outFile).usableSpace)}）")
        }

        // 2) 组装清单
        val manifest = BackupManifest(
            exportedAt = System.currentTimeMillis(),
            comics = plans.map { p ->
                BackupComic(
                    title = p.comic.title,
                    description = p.comic.description,
                    coverFileName = p.comic.coverFileName,
                    detailCoverFileName = p.comic.detailCoverFileName,
                    createdAt = p.comic.createdAt,
                    inShelf = kotlinx.coroutines.runBlocking { comicDao.getShelfMember(p.comic.id) } != null,
                    shelfAddedAt = kotlinx.coroutines.runBlocking { comicDao.getShelfMember(p.comic.id) }?.addedAt,
                    chapters = p.chapters.mapIndexed { ci, ch ->
                        BackupChapter(
                            title = ch.title,
                            createdAt = ch.createdAt,
                            readState = readStateOf(kotlinx.coroutines.runBlocking { readStateDao.get(ch.id) }?.state),
                            coverMode = ch.chapterCoverMode,
                            coverFileName = if (ch.chapterCoverMode == ChapterCoverMode.CUSTOM) ch.chapterCoverFileName else null,
                            pages = p.pages[ci].map { pg ->
                                BackupPage(pg.fileName, pg.originalName, pg.width, pg.height)
                            },
                        )
                    },
                    progress = kotlinx.coroutines.runBlocking { progressDao.get(p.comic.id) }?.let { pr ->
                        BackupProgress(
                            chapterIndex = p.chapters.indexOfFirst { it.id == pr.chapterId }.coerceAtLeast(0),
                            pageIndex = p.pages.getOrNull(p.chapters.indexOfFirst { it.id == pr.chapterId }.coerceAtLeast(0))
                                ?.indexOfFirst { it.id == pr.pageId }?.coerceAtLeast(0) ?: 0,
                            updatedAt = pr.updatedAt,
                            pageOffsetRatio = pr.pageOffsetRatio,
                            chapterPercent = pr.chapterPercent,
                        )
                    },
                )
            },
        )

        // 3) 写入 ZIP
        var writtenFiles = 0
        var writtenPages = 0
        var writtenChapters = 0
        try {
            ZipOutputStream(outFile.outputStream().buffered()).use { zos ->
                zos.putNextEntry(ZipEntry(BackupManifest.MANIFEST_NAME))
                zos.write(json.encodeToString(BackupManifest.serializer(), manifest).toByteArray(Charsets.UTF_8))
                zos.closeEntry()

                fun putFile(file: File, entryName: String) {
                    zos.putNextEntry(ZipEntry(BackupManifest.FILES_PREFIX + entryName))
                    file.inputStream().use { input -> input.copyTo(zos) }
                    zos.closeEntry()
                }
                for (p in plans) {
                    writtenChapters += p.chapters.size
                    fun addCover(name: String?) {
                        if (name.isNullOrEmpty() || name !in entryNames) return
                        putFile(imageStore.coverFile(name), name)
                        entryNames.remove(name)
                        writtenFiles++
                    }
                    addCover(p.comic.coverFileName)
                    addCover(p.comic.detailCoverFileName)
                    p.chapters.forEachIndexed { ci, ch ->
                        onProgress("正在写入《${p.comic.title}》「${ch.title}」…")
                        if (ch.chapterCoverMode == ChapterCoverMode.CUSTOM) addCover(ch.chapterCoverFileName)
                        p.pages[ci].forEach { pg ->
                            if (pg.fileName in entryNames) {
                                putFile(imageStore.pageFile(pg.fileName), pg.fileName)
                                entryNames.remove(pg.fileName)
                                writtenFiles++
                                writtenPages++
                            }
                        }
                    }
                }
                zos.finish()
                zos.flush()
            }
        } catch (e: IOException) {
            outFile.delete()
            throw BackupException("写入备份文件失败（存储空间不足或存储不可用）：${e.message ?: "未知错误"}，未生成备份")
        } catch (e: Throwable) {
            outFile.delete()
            throw e
        }

        // 4) 写入完成后重新打开核对：清单可读、条目数与写入记录一致
        onProgress("正在核对备份文件…")
        try {
            ZipFile(outFile).use { zip ->
                val entries = zip.entries().toList()
                val manifestEntry = zip.getEntry(BackupManifest.MANIFEST_NAME)
                    ?: throw BackupException("备份文件核对失败：缺少清单")
                val parsed = zip.getInputStream(manifestEntry).use { lenientJson.decodeFromString(BackupManifest.serializer(), it.readBytes().toString(Charsets.UTF_8)) }
                if (parsed.comics.size != plans.size) throw BackupException("备份文件核对失败：作品数量不一致")
                if (entries.size != writtenFiles + 1) throw BackupException("备份文件核对失败：文件条目数不一致（可能存储空间不足）")
            }
        } catch (e: BackupException) {
            outFile.delete()
            throw BackupException((e.message ?: "备份文件核对失败") + "，未生成备份")
        } catch (e: Throwable) {
            outFile.delete()
            throw BackupException("备份文件核对失败：${e.message ?: "ZIP 损坏"}，未生成备份")
        }
        return ExportSummary(
            comicCount = plans.size,
            chapterCount = writtenChapters,
            pageCount = writtenPages,
            fileBytes = outFile.length(),
        )
    }

    // ==================== 只读校验 / 核算 ====================

    /** 只读检查备份文件：不改动任何数据。可能抛出 IOException（无法打开文件）。 */
    suspend fun inspect(file: File): InspectResult = withContext(Dispatchers.IO) {
        val zipBytes = file.length()
        val zip = try {
            ZipFile(file)
        } catch (e: Throwable) {
            return@withContext InspectResult(
                schema = 0, exportedAt = 0, zipBytes = zipBytes, extractedBytes = 0, writeBytes = 0, safetyBytes = SAFETY_MARGIN_BYTES,
                totalComics = 0, totalChapters = 0, totalPages = 0, identical = emptyList(), conflicts = emptyList(), others = emptyList(),
                issues = emptyList(), fatal = "不是有效的漫藏备份：无法读取 ZIP 文件（文件可能已损坏）",
            )
        }
        zip.use { z ->
            val manifestEntry = z.getEntry(BackupManifest.MANIFEST_NAME)
                ?: return@use InspectResult(
                    schema = 0, exportedAt = 0, zipBytes = zipBytes, extractedBytes = 0, writeBytes = 0, safetyBytes = SAFETY_MARGIN_BYTES,
                    totalComics = 0, totalChapters = 0, totalPages = 0, identical = emptyList(), conflicts = emptyList(), others = emptyList(),
                    issues = emptyList(), fatal = "不是有效的漫藏备份：压缩包里缺少 manifest.json",
                )
            val manifest = try {
                z.getInputStream(manifestEntry).use {
                    lenientJson.decodeFromString(BackupManifest.serializer(), it.readBytes().toString(Charsets.UTF_8))
                }
            } catch (e: Throwable) {
                return@use InspectResult(
                    schema = 0, exportedAt = 0, zipBytes = zipBytes, extractedBytes = 0, writeBytes = 0, safetyBytes = SAFETY_MARGIN_BYTES,
                    totalComics = 0, totalChapters = 0, totalPages = 0, identical = emptyList(), conflicts = emptyList(), others = emptyList(),
                    issues = emptyList(), fatal = "备份清单损坏，无法解析（manifest.json）",
                )
            }
            val schema = manifest.schema
            val issues = ArrayList<String>()
            if (manifest.app != BackupManifest.APP_ID) {
                return@use InspectResult(
                    schema = schema, exportedAt = manifest.exportedAt, zipBytes = zipBytes, extractedBytes = 0, writeBytes = 0, safetyBytes = SAFETY_MARGIN_BYTES,
                    totalComics = 0, totalChapters = 0, totalPages = 0, identical = emptyList(), conflicts = emptyList(), others = emptyList(),
                    issues = emptyList(), fatal = "这不是漫藏导出的备份（清单标识为「${manifest.app}」）",
                )
            }
            if (schema > BackupManifest.CURRENT_SCHEMA) {
                return@use InspectResult(
                    schema = schema, exportedAt = manifest.exportedAt, zipBytes = zipBytes, extractedBytes = 0, writeBytes = 0, safetyBytes = SAFETY_MARGIN_BYTES,
                    totalComics = manifest.comics.size, totalChapters = 0, totalPages = 0, identical = emptyList(), conflicts = emptyList(), others = emptyList(),
                    issues = emptyList(),
                    fatal = "该备份由更高版本的漫藏创建（备份格式 v$schema，当前最高支持 v${BackupManifest.CURRENT_SCHEMA}），请先升级应用后再恢复",
                )
            }
            if (schema < 1) {
                return@use InspectResult(
                    schema = schema, exportedAt = manifest.exportedAt, zipBytes = zipBytes, extractedBytes = 0, writeBytes = 0, safetyBytes = SAFETY_MARGIN_BYTES,
                    totalComics = manifest.comics.size, totalChapters = 0, totalPages = 0, identical = emptyList(), conflicts = emptyList(), others = emptyList(),
                    issues = emptyList(), fatal = "备份清单版本号无效（schema = $schema）",
                )
            }
            if (schema < 3) {
                issues.add("旧版备份（格式 v$schema）：章节封面按默认「倒数第二张」规则恢复；没有阅读百分比的进度将显示为「第 N / M 张」")
            }

            val missing = ArrayList<String>()
            var extracted = 0L
            var pagesBytes = 0L
            var coverBytes = 0L
            val entryNames = HashSet<String>()
            fun entryOf(name: String, cover: Boolean = false): ZipEntry? = BackupManifest.findEntry(z, name, cover)
            fun requireEntry(name: String, owner: String, cover: Boolean = false) {
                if (name in entryNames) return
                val e = entryOf(name, cover)
                if (e == null || e.isDirectory) {
                    missing.add("$name（$owner）")
                } else {
                    entryNames.add(name)
                    extracted += e.size.coerceAtLeast(0)
                }
            }

            var totalChapters = 0
            var totalPages = 0
            for (c in manifest.comics) {
                val owner = "《${c.title}》"
                c.coverFileName?.takeIf { it.isNotBlank() }?.let { name ->
                    requireEntry(name, "$owner 书架封面", cover = true)
                    entryOf(name, cover = true)?.let { coverBytes += it.size.coerceAtLeast(0) }
                }
                c.detailCoverFileName?.takeIf { it.isNotBlank() }?.let { name ->
                    requireEntry(name, "$owner 详情大图", cover = true)
                    entryOf(name, cover = true)?.let { coverBytes += it.size.coerceAtLeast(0) }
                }
                for (ch in c.chapters) {
                    totalChapters++
                    if (ch.coverMode == ChapterCoverMode.CUSTOM) {
                        val name = ch.coverFileName
                        if (name.isNullOrBlank()) {
                            missing.add("（$owner 章节「${ch.title}」声明为自选封面但没有封面文件名）")
                        } else {
                            requireEntry(name, "$owner 章节「${ch.title}」自选封面", cover = true)
                            entryOf(name, cover = true)?.let { coverBytes += it.size.coerceAtLeast(0) }
                        }
                    }
                    for (pg in ch.pages) {
                        totalPages++
                        requireEntry(pg.fileName, "$owner 章节「${ch.title}」图片 ${pg.originalName.ifBlank { pg.fileName }}")
                        entryOf(pg.fileName)?.let { pagesBytes += it.size.coerceAtLeast(0) }
                    }
                }
            }
            val thumbsEstimate = pagesBytes / 5
            val writeBytes = pagesBytes + coverBytes + thumbsEstimate
            // 3.0：恢复后同一本书不能出现重复章节序号（按数字值比较，含不同格式/补零/中文数字）
            val numberConflicts = ArrayList<String>()
            for (c in manifest.comics) {
                val seenNumbers = HashMap<Long, String>()
                for (ch in c.chapters) {
                    val parsed = com.mancang.shelf.util.ChapterNumbering.parseTitle(ch.title) ?: continue
                    val prev = seenNumbers[parsed.number]
                    if (prev != null) {
                        numberConflicts.add(
                            "《${c.title}》：原来的「$prev」与「${ch.title}」都是" +
                                com.mancang.shelf.util.ChapterNumbering.duplicateMessage(parsed.number, parsed.unit, prev)
                        )
                    } else {
                        seenNumbers[parsed.number] = ch.title
                    }
                }
            }
            val base = InspectResult(
                schema = schema, exportedAt = manifest.exportedAt, zipBytes = zipBytes, extractedBytes = extracted,
                writeBytes = writeBytes, safetyBytes = SAFETY_MARGIN_BYTES,
                totalComics = manifest.comics.size, totalChapters = totalChapters, totalPages = totalPages,
                identical = emptyList(), conflicts = emptyList(), others = emptyList(), issues = issues, fatal = null,
            )
            if (missing.isNotEmpty()) {
                return@use base.copy(
                    fatal = "备份包缺少以下文件，已阻止恢复（书库没有改动）：\n" + missing.take(8).joinToString("\n") +
                        if (missing.size > 8) "\n… 共 ${missing.size} 项" else "",
                )
            }
            if (numberConflicts.isNotEmpty()) {
                return@use base.copy(
                    fatal = "备份包中存在同一本书的重复章节序号，已阻止恢复（书库没有改动）。请先在来源书库改正章节序号并重新导出备份：\n" +
                        numberConflicts.take(8).joinToString("\n") + if (numberConflicts.size > 8) "\n… 共 ${numberConflicts.size} 项" else "",
                )
            }

            // 重复项 / 同名冲突：先按标题筛选，再在后台计算内容摘要（SHA-256）
            val libraryDigest = HashMap<String, String>()
            val backupDigest = HashMap<String, String>()
            fun fileDigest(f: File): String = libraryDigest.getOrPut(f.name) { imageStore.sha256Hex(f) ?: "missing:${f.name}" }
            fun chapterDigest(pages: List<String>, digestOf: (String) -> String): String {
                val md = MessageDigest.getInstance("SHA-256")
                for (p in pages) {
                    md.update(digestOf(p).toByteArray(Charsets.UTF_8))
                    md.update('\n'.code.toByte())
                }
                return md.digest().joinToString("") { "%02x".format(it) }
            }
            fun zipDigest(name: String): String = backupDigest.getOrPut(name) {
                try {
                    val md = MessageDigest.getInstance("SHA-256")
                    z.getInputStream(z.getEntry(BackupManifest.FILES_PREFIX + name)!!).use { i ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val n = i.read(buf)
                            if (n <= 0) break
                            md.update(buf, 0, n)
                        }
                    }
                    md.digest().joinToString("") { "%02x".format(it) }
                } catch (_: Throwable) {
                    "missing:$name"
                }
            }
            // 现有漫画签名缓存
            val librarySigCache = HashMap<Long, List<Pair<String, String>>>()
            fun librarySignature(comicId: Long): List<Pair<String, String>> = librarySigCache.getOrPut(comicId) {
                val chapters = kotlinx.coroutines.runBlocking { chapterDao.getActive(comicId) }
                chapters.map { ch ->
                    val pages = kotlinx.coroutines.runBlocking { pageDao.getActive(ch.id) }
                    ch.title to chapterDigest(pages.map { it.fileName }) { fn -> fileDigest(imageStore.pageFile(fn)) }
                }
            }
            fun backupSignature(c: BackupComic): List<Pair<String, String>> =
                c.chapters.map { ch -> ch.title to chapterDigest(ch.pages.map { it.fileName }) { fn -> zipDigest(fn) } }

            val identical = ArrayList<RestoreComicInfo>()
            val conflicts = ArrayList<RestoreComicInfo>()
            val others = ArrayList<RestoreComicInfo>()
            for (c in manifest.comics) {
                val info = RestoreComicInfo(c.title, c.chapters.size, c.chapters.sumOf { it.pages.size })
                val sameTitle = kotlinx.coroutines.runBlocking { comicDao.getActiveByTitle(c.title) }
                if (sameTitle.isEmpty()) {
                    others.add(info)
                } else {
                    val sig = backupSignature(c)
                    val match = sameTitle.firstOrNull { librarySignature(it.id) == sig }
                    if (match != null) identical.add(info.copy(existingId = match.id))
                    else conflicts.add(info.copy(existingId = sameTitle.first().id))
                }
            }
            base.copy(identical = identical, conflicts = conflicts, others = others)
        }
    }

    // ==================== 恢复 ====================

    /**
     * 按 [options] 恢复备份（作者模式）。恢复内容全部写入成功后才在一个事务中提交数据库；
     * 失败时删除本次新写入的所有文件、数据库不变，并抛出 [BackupException]。
     */
    suspend fun restore(file: File, options: RestoreOptions, onProgress: (String) -> Unit = {}): RestoreResult =
        repo.runExclusive {
            repo.requireAuthor()
            withContext(Dispatchers.IO) { restoreInternal(file, options, onProgress) }
        }

    private fun restoreInternal(file: File, options: RestoreOptions, onProgress: (String) -> Unit): RestoreResult {
        val inspect = kotlinx.coroutines.runBlocking { inspect(file) }
        inspect.fatal?.let { throw BackupException(it) }

        val zip = try { ZipFile(file) } catch (e: Throwable) { throw BackupException("无法读取备份文件：${e.message ?: "ZIP 损坏"}") }
        zip.use { z ->
            val manifest = try {
                z.getInputStream(z.getEntry(BackupManifest.MANIFEST_NAME)!!).use {
                    lenientJson.decodeFromString(BackupManifest.serializer(), it.readBytes().toString(Charsets.UTF_8))
                }
            } catch (e: Throwable) {
                throw BackupException("备份清单损坏，无法解析")
            }

            // ---- 可用空间检查（原图 + 封面 + 缩略图估算 + 余量）----
            val need = inspect.writeBytes + SAFETY_MARGIN_BYTES
            if (repo.imageStore.libraryDir.usableSpace < need) {
                throw BackupException(
                    "存储空间不足，无法恢复：预计需要 ${formatBytes(need)}，当前可用 ${formatBytes(repo.imageStore.libraryDir.usableSpace)}"
                )
            }

            // ---- 决定每本作品的处理方式（重新计算，避免预览后书库变化）----
            val notes = ArrayList<String>()
            val toRestore = ArrayList<Pair<BackupComic, String>>() // (备份作品, 最终书名)
            var skippedIdentical = 0
            var skippedConflicts = 0
            var renamed = 0
            for (c in manifest.comics) {
                val sameTitle = kotlinx.coroutines.runBlocking { comicDao.getActiveByTitle(c.title) }
                if (sameTitle.isEmpty()) {
                    toRestore.add(c to c.title)
                    continue
                }
                // 先算备份签名
                val sig = runCatching { backupSignatureOf(z, c) }.getOrNull()
                val match = if (sig != null) {
                    sameTitle.firstOrNull { existing ->
                        val chapters = kotlinx.coroutines.runBlocking { chapterDao.getActive(existing.id) }
                        val libSig = chapters.map { ch ->
                            val pages = kotlinx.coroutines.runBlocking { pageDao.getActive(ch.id) }
                            ch.title to chapterDigestOf(pages.map { pg -> runCatching { imageStore.sha256Hex(imageStore.pageFile(pg.fileName)) ?: "" }.getOrDefault("") })
                        }
                        libSig == sig
                    }
                } else null
                if (match != null) {
                    if (options.skipIdentical) {
                        skippedIdentical++
                        notes.add("与现有《${c.title}》内容完全相同，已跳过")
                    } else {
                        val newTitle = uniqueTitle(c.title)
                        toRestore.add(c to newTitle)
                        renamed++
                        notes.add("《${c.title}》内容相同，已另存为《$newTitle》")
                    }
                } else if (options.conflictChoice == ConflictChoice.SKIP) {
                    skippedConflicts++
                    notes.add("《${c.title}》与现有作品同名但内容不同，已跳过（未覆盖）")
                } else {
                    val newTitle = uniqueTitle(c.title)
                    toRestore.add(c to newTitle)
                    renamed++
                    notes.add("《${c.title}》与现有作品同名但内容不同，已另存为《$newTitle》")
                }
            }

            // ---- 第一阶段：只写文件，不动数据库；记录所有新写入的文件以便失败回滚 ----
            val createdFiles = ArrayList<File>()
            val pending = ArrayList<PreparedComic>()
            try {
                onProgress("正在校验备份内容…")
                var comicIdx = 0
                for ((backup, finalTitle) in toRestore) {
                    comicIdx++
                    onProgress("正在写入第 $comicIdx / ${toRestore.size} 本：《$finalTitle》")
                    if (repo.imageStore.libraryDir.usableSpace < need.coerceAtMost(64L * 1024 * 1024) + inspect.writeBytes / 2) {
                        // 持续检查：空间明显不足时提前终止
                        if (repo.imageStore.libraryDir.usableSpace < SAFETY_MARGIN_BYTES) {
                            throw BackupException("存储空间不足，恢复已中止（已回滚，书库没有改动）")
                        }
                    }
                    fun copyCover(name: String?, prefix: String, owner: String): String? {
                        if (name.isNullOrBlank()) return null
                        val entry = BackupManifest.findEntry(z, name, cover = true)
                            ?: throw BackupException("备份缺少文件：$name（$owner）")
                        val newName = try {
                            z.getInputStream(entry).use { input -> imageStore.importCoverFromStream(input, prefix) }
                        } catch (e: Throwable) {
                            null
                        } ?: throw BackupException("封面无法解码或写入失败：$name（$owner），恢复已中止")
                        createdFiles.add(imageStore.coverFile(newName))
                        return newName
                    }

                    val newCover = copyCover(backup.coverFileName, "cover_", "《$finalTitle》书架封面")
                    val newDetail = copyCover(backup.detailCoverFileName, "detail_", "《$finalTitle》详情大图")
                    val preparedChapters = ArrayList<PreparedChapter>()
                    for (ch in backup.chapters) {
                        val newChapterCover = if (ch.coverMode == ChapterCoverMode.CUSTOM) {
                            copyCover(ch.coverFileName, "chapter_", "《$finalTitle》章节「${ch.title}」自选封面")
                        } else null
                        val newPages = ArrayList<PageEntity>()
                        for ((pi, pg) in ch.pages.withIndex()) {
                            if (repo.imageStore.libraryDir.usableSpace < SAFETY_MARGIN_BYTES) {
                                throw BackupException("存储空间不足，恢复已中止（已回滚，书库没有改动）")
                            }
                            val entry = z.getEntry(BackupManifest.FILES_PREFIX + pg.fileName)
                                ?: throw BackupException("备份缺少文件：${pg.fileName}（《$finalTitle》章节「${ch.title}」）")
                            val ext = pg.fileName.substringAfterLast('.', "jpg")
                            val imported = try {
                                z.getInputStream(entry).use { input -> imageStore.importFromStream(input, ext, pg.originalName) }
                            } catch (e: Throwable) {
                                null
                            } ?: throw BackupException(
                                "图片损坏或无法解码：${pg.fileName}（《$finalTitle》章节「${ch.title}」），恢复已中止，书库没有改动"
                            )
                            createdFiles.add(repo.imageStore.pageFile(imported.fileName))
                            createdFiles.add(repo.imageStore.thumbFile(imported.fileName))
                            newPages.add(
                                PageEntity(
                                    chapterId = -1,
                                    fileName = imported.fileName,
                                    originalName = pg.originalName.ifBlank { pg.fileName },
                                    width = if (pg.width > 0) pg.width else imported.width,
                                    height = if (pg.height > 0) pg.height else imported.height,
                                    sortOrder = pi,
                                )
                            )
                        }
                        preparedChapters.add(
                            PreparedChapter(
                                title = ch.title,
                                createdAt = ch.createdAt.takeIf { it > 0 } ?: System.currentTimeMillis(),
                                readState = ch.readState,
                                coverMode = ch.coverMode.takeIf { it in 0..2 } ?: ChapterCoverMode.AUTO_SECOND_LAST,
                                newCover = newChapterCover,
                                pages = newPages,
                            )
                        )
                    }
                    pending.add(
                        PreparedComic(
                            title = finalTitle,
                            description = backup.description,
                            createdAt = backup.createdAt.takeIf { it > 0 } ?: System.currentTimeMillis(),
                            inShelf = backup.inShelf ?: true,
                            shelfAddedAt = backup.shelfAddedAt,
                            newCover = newCover,
                            newDetail = newDetail,
                            chapters = preparedChapters,
                            progress = backup.progress,
                        )
                    )
                }

                // ---- 第二阶段：短事务写入全部记录（任何异常整体回滚）----
                onProgress("正在保存数据…")
                var restoredChapters = 0
                var restoredPages = 0
                val now = System.currentTimeMillis()
                try {
                    kotlinx.coroutines.runBlocking {
                        db.withTransaction {
                            var comicSort = comicDao.maxSortOrder()
                            for (pc in pending) {
                                comicSort += 1
                                val comicId = comicDao.insert(
                                    ComicEntity(
                                        title = pc.title,
                                        description = pc.description,
                                        coverFileName = pc.newCover,
                                        detailCoverFileName = pc.newDetail,
                                        sortOrder = comicSort,
                                        createdAt = pc.createdAt,
                                        updatedAt = now,
                                    )
                                )
                                if (pc.inShelf) {
                                    comicDao.insertShelf(ShelfMemberEntity(comicId = comicId, addedAt = pc.shelfAddedAt ?: now))
                                }
                                val chapterIds = ArrayList<Long>()
                                val pageIdLists = ArrayList<List<Long>>()
                                pc.chapters.forEachIndexed { ci, ch ->
                                    val customCover = if (ch.coverMode == ChapterCoverMode.CUSTOM) ch.newCover else null
                                    val chapterId = chapterDao.insert(
                                        ChapterEntity(
                                            comicId = comicId,
                                            title = ch.title,
                                            sortOrder = ci,
                                            createdAt = ch.createdAt,
                                            updatedAt = ch.createdAt,
                                            chapterCoverMode = ch.coverMode,
                                            chapterCoverFileName = customCover,
                                        )
                                    )
                                    chapterIds.add(chapterId)
                                    val ids = ArrayList<Long>()
                                    for (pg in ch.pages) {
                                        ids.add(pageDao.insert(pg.copy(id = 0, chapterId = chapterId)))
                                    }
                                    pageIdLists.add(ids)
                                    restoredChapters++
                                    restoredPages += ch.pages.size
                                    if (ch.readState != ReadState.UNREAD) {
                                        readStateDao.upsert(
                                            ChapterReadStateEntity(
                                                chapterId = chapterId,
                                                comicId = comicId,
                                                state = if (ch.readState == ReadState.READ) ReadState.READ else ReadState.READING,
                                                updatedAt = now,
                                            )
                                        )
                                    }
                                }
                                val pr = pc.progress
                                if (pr != null && pr.chapterIndex in chapterIds.indices) {
                                    val pids = pageIdLists[pr.chapterIndex]
                                    if (pids.isNotEmpty()) {
                                        val pi = pr.pageIndex.coerceIn(0, pids.lastIndex)
                                        progressDao.upsert(
                                            ProgressEntity(
                                                comicId = comicId,
                                                chapterId = chapterIds[pr.chapterIndex],
                                                pageId = pids[pi],
                                                pageIndexHint = pi,
                                                pageOffsetRatio = pr.pageOffsetRatio.coerceIn(0f, 1f),
                                                chapterPercent = pr.chapterPercent?.coerceIn(0f, 1f),
                                                updatedAt = pr.updatedAt.takeIf { it > 0 } ?: now,
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    }
                } catch (e: Throwable) {
                    createdFiles.forEach { runCatching { if (it.exists()) it.delete() } }
                    throw BackupException("恢复失败：写入书库数据时出错（${e.message ?: "未知错误"}），已回滚，书库没有改动")
                }
                return RestoreResult(
                    restoredComics = pending.size,
                    restoredChapters = restoredChapters,
                    restoredPages = restoredPages,
                    skippedIdentical = skippedIdentical,
                    skippedConflicts = skippedConflicts,
                    renamedCopies = renamed,
                    notes = notes,
                )
            } catch (e: Throwable) {
                createdFiles.forEach { runCatching { if (it.exists()) it.delete() } }
                throw if (e is BackupException) e else BackupException("恢复失败：${e.message ?: "未知错误"}（已回滚，书库没有改动）")
            }
        }
    }

    private data class PreparedChapter(
        val title: String,
        val createdAt: Long,
        val readState: Int,
        val coverMode: Int,
        val newCover: String?,
        val pages: List<PageEntity>,
    )

    private data class PreparedComic(
        val title: String,
        val description: String,
        val createdAt: Long,
        val inShelf: Boolean,
        val shelfAddedAt: Long?,
        val newCover: String?,
        val newDetail: String?,
        val chapters: List<PreparedChapter>,
        val progress: BackupProgress?,
    )

    private fun backupSignatureOf(z: ZipFile, c: BackupComic): List<Pair<String, String>> {
        val digests = HashMap<String, String>()
        fun zipDigest(name: String): String = digests.getOrPut(name) {
            val md = MessageDigest.getInstance("SHA-256")
            z.getInputStream(z.getEntry(BackupManifest.FILES_PREFIX + name)!!).use { i ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = i.read(buf)
                    if (n <= 0) break
                    md.update(buf, 0, n)
                }
            }
            md.digest().joinToString("") { "%02x".format(it) }
        }
        return c.chapters.map { ch ->
            ch.title to chapterDigestOf(ch.pages.map { zipDigest(it.fileName) })
        }
    }

    private fun chapterDigestOf(pageDigests: List<String>): String {
        val md = MessageDigest.getInstance("SHA-256")
        for (p in pageDigests) {
            md.update(p.toByteArray(Charsets.UTF_8))
            md.update('\n'.code.toByte())
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    /** 同名作品另存副本时生成不冲突的新书名："标题（副本）"、"标题（副本 2）"… */
    private fun uniqueTitle(title: String): String {
        val existingTitles = kotlinx.coroutines.runBlocking { comicDao.getAllActive().map { it.title } }.toSet()
        var candidate = "$title（副本）"
        var n = 2
        while (candidate in existingTitles) {
            candidate = "$title（副本 $n）"
            n++
        }
        return candidate
    }

    private fun readStateOf(state: Int?): Int = when (state) {
        ReadState.READING -> ReadState.READING
        ReadState.READ -> ReadState.READ
        else -> ReadState.UNREAD
    }

    companion object {
        /** 写文件 / 恢复前额外预留的安全余量 */
        const val SAFETY_MARGIN_BYTES = 16L * 1024 * 1024

        fun formatBytes(bytes: Long): String = when {
            bytes >= 1024L * 1024 * 1024 -> String.format("%.2f GB", bytes / 1024.0 / 1024 / 1024)
            bytes >= 1024L * 1024 -> String.format("%.1f MB", bytes / 1024.0 / 1024)
            bytes >= 1024 -> String.format("%.0f KB", bytes / 1024.0)
            else -> "$bytes B"
        }
    }
}