package com.mancang.shelf.data

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.room.withTransaction
import com.mancang.shelf.util.BatchPlacement
import com.mancang.shelf.util.ChapterNumbering
import com.mancang.shelf.util.ImportRules
import com.mancang.shelf.util.NaturalOrder
import com.mancang.shelf.util.VacantChapterPlacement
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.charset.CodingErrorAction
import java.util.UUID
import java.util.zip.ZipFile

/** 批量导入的业务异常：message 直接展示给作者。 */
class ImportException(message: String) : Exception(message)

// ==================== 扫描结果（预览页使用，不持久化） ====================

enum class ImportKind { FOLDER, ZIP }

data class ScanPage(
    /** FOLDER：文档 Uri 字符串；ZIP：压缩包内原始条目名（归一化后） */
    val sourceId: String,
    val name: String,
    val ext: String,
    val size: Long = 0L,
    val width: Int = 0,
    val height: Int = 0,
    val error: String? = null,
    /** ZIP 候选封面 / 详情图在扫描时解出的本地预览文件（仅用于预览界面显示，取消预览或导入完成后随临时目录删除） */
    val previewPath: String? = null,
    /** 多压缩包合并追加时本页所属压缩包在 ScanResult.archives 中的下标；单来源扫描始终为 0 */
    val archiveIndex: Int = 0,
) {
    val valid: Boolean get() = error == null
}

data class ScanChapter(
    val name: String,
    val pages: List<ScanPage>,
    val issues: List<String> = emptyList(),
    /** 根目录散图单独列出的一话（需要作者确认是正文还是忽略） */
    val loose: Boolean = false,
) {
    val validPages: List<ScanPage> get() = pages.filter { it.valid }
}

data class ScanResult(
    val kind: ImportKind,
    /** FOLDER：tree Uri 字符串；ZIP：复制出的临时压缩包绝对路径 */
    val sourceRef: String,
    val sourceName: String,
    val title: String,
    val chapters: List<ScanChapter> = emptyList(),
    val coverCandidates: List<ScanPage> = emptyList(),
    val detailCandidates: List<ScanPage> = emptyList(),
    val description: String? = null,
    val issues: List<String> = emptyList(),
    val isMancangBackup: Boolean = false,
    /** 非空表示无法导入（目录层级过多、压缩包损坏/加密/嵌套/路径不安全等），内容为提示 */
    val fatal: String? = null,
    /** ZIP 扫描时创建的临时目录（取消预览时删除） */
    val scanDir: String? = null,
    /** 多 ZIP 合并扫描（追加章节时一次选多个压缩包）时各个临时压缩包的绝对路径，按 ScanPage.archiveIndex 索引；空表示单来源（见 sourceRef） */
    val archives: List<String> = emptyList(),
    /** 3.4：多 ZIP 扫描时各压缩包来自系统文件选择器的原始显示名（与 archiveIndex 对齐），用于一键定位识别话号 */
    val archiveDisplayNames: List<String> = emptyList(),
)

/** 单话编辑页「从 ZIP 导入本章」的提取结果：pages 已写入 library 并生成缩略图；fatal 非空表示整包被拒绝。 */
data class ChapterZipExtractResult(
    val pages: List<ImageStore.ImportedPage> = emptyList(),
    val failed: List<String> = emptyList(),
    val skippedUnsupported: List<String> = emptyList(),
    val fatal: String? = null,
)

// ==================== 导入任务（可中断、可续、可丢弃） ====================

@Serializable
data class ImportJobPage(
    val sourceId: String,
    val name: String,
    val ext: String,
    val size: Long = 0L,
    val width: Int = 0,
    val height: Int = 0,
    /** 多 ZIP 合并追加时本页所属压缩包在 ImportJob.archives 中的下标；旧任务缺省为 0 */
    val archiveIndex: Int = 0,
)

/** 3.3：追加预览时目标作品已有章节快照（提交时用于确认目录未变化） */
@Serializable
data class PlacementSnapshotEntry(
    val id: Long,
    val title: String,
    val sortOrder: Int = 0,
)

@Serializable
data class ImportJobChapter(
    val title: String,
    val pages: List<ImportJobPage>,
    /** pending：未暂存；staged：已暂存（含逐页失败记录） */
    val status: String = STATUS_PENDING,
    /** 与 pages 对齐的暂存文件名；失败页为空串 */
    val staged: List<String> = emptyList(),
    /** 暂存失败的页："原始文件名：原因" */
    val failedPages: List<String> = emptyList(),
    /** 3.3：追加时指定的目标章节序号（第几话位置）；null 表示按原逻辑追加到末尾 */
    val targetNumber: Long? = null,
    /** 3.4：ZIP 一键定位时从压缩包文件名识别出的话号（未定位为 null） */
    val sourceNumber: Long? = null,
    /** 3.4：话号来源：explicit=明确第N话/Chapter N；pure_number=纯数字文件名候选；null=未定位/旧任务 */
    val sourceNumberConfidence: String? = null,
    /** 3.4：原压缩包显示名（任务恢复与结果说明用） */
    val sourceName: String? = null,
) {
    companion object {
        const val STATUS_PENDING = "pending"
        const val STATUS_STAGED = "staged"
    }
}

@Serializable
data class ImportJob(
    val id: String,
    val kind: String,
    /** FOLDER：tree Uri 字符串；ZIP：任务目录内 source.zip（或多 ZIP 合并追加时 archives 的第一个）的文件名 */
    val sourceRef: String,
    val sourceName: String,
    /** new：新建漫画；append：追加到已有漫画 */
    val mode: String,
    val comicId: Long = 0L,
    val title: String = "",
    val description: String = "",
    val shelfCopy: Boolean = true,
    /** 多 ZIP 合并追加：任务目录内各个压缩包的相对文件名（按页 archiveIndex 索引）；空表示单压缩包（见 sourceRef） */
    val archives: List<String> = emptyList(),
    val coverSourceId: String? = null,
    val coverExt: String? = null,
    val detailSourceId: String? = null,
    val detailExt: String? = null,
    val chapters: List<ImportJobChapter> = emptyList(),
    /** 追加预览阶段已判为与现有章节内容完全相同、未写入任务的章节数（用于如实汇报跳过数量） */
    val preSkippedDuplicates: Int = 0,
    /** 使用按第几话位置插入时的目标作品目录快照；null 表示沿用旧版末尾追加 */
    val placementSnapshot: List<PlacementSnapshotEntry>? = null,
    /** "vacant"=ZIP 一键定位严格空位；"strict"=应用内批量追加不自动改旧章节号；null=旧逻辑（外部 V2 顺延） */
    val placementStrategy: String? = null,
    val createdAt: Long = 0L,
    val committed: Boolean = false,
) {
    val isAppend: Boolean get() = mode == MODE_APPEND

    companion object {
        const val MODE_NEW = "new"
        const val MODE_APPEND = "append"
        const val KIND_FOLDER = "folder"
        const val KIND_ZIP = "zip"
        const val STRATEGY_VACANT = "vacant"
        /** 3.6 应用内批量追加：按目标话号插入空位，不自动修改已有章节号；冲突 / 重复即阻止提交 */
        const val STRATEGY_STRICT = "strict"
        const val CONFIDENCE_EXPLICIT = "explicit"
        const val CONFIDENCE_PURE_NUMBER = "pure_number"
    }
}

sealed interface ImportProgress {
    data class Staging(
        val chapterIndex: Int,
        val chapterCount: Int,
        val chapterTitle: String,
        val pageDone: Int,
        val pageTotal: Int,
    ) : ImportProgress

    data class Committing(val message: String) : ImportProgress
}

/** 提交导入后的结果。 */
data class ImportCommitResult(
    val comicId: Long,
    val newChapters: Int,
    val newPages: Int,
    val skippedDuplicates: Int,
    val failedPages: List<String> = emptyList(),
    val notes: List<String> = emptyList(),
    val alreadyCommitted: Boolean = false,
)

/** 追加章节预览时的查重信息。 */
data class ChapterCheck(
    val contentDuplicateOf: String? = null,
    val sameNameConflict: Boolean = false,
    val existingSameName: String? = null,
    /** 页下标 → 本章内更早出现的相同内容页下标 */
    val duplicatePages: Map<Int, Int> = emptyMap(),
)

/** 新建漫画时按名称查找的候选作品（同编号 / 标题接近，不直接判重，由作者选择）。 */
data class TitleCandidate(
    val comic: ComicEntity,
    val chapterCount: Int,
    val exact: Boolean,
)

/** 预览页确认后提交给任务的内容。 */
data class ImportPlanInput(
    val mode: String,
    val comicId: Long = 0L,
    val title: String = "",
    val description: String = "",
    val shelfCopy: Boolean = true,
    val coverSourceId: String? = null,
    val coverExt: String? = null,
    val detailSourceId: String? = null,
    val detailExt: String? = null,
    val chapters: List<ImportJobChapter> = emptyList(),
    val preSkippedDuplicates: Int = 0,
    /** 非空表示本次使用了「指定第几话位置」插入，提交时按快照核对目录；是否顺延由 placementStrategy 决定 */
    val placementSnapshot: List<PlacementSnapshotEntry>? = null,
    /** STRATEGY_VACANT=一键定位严格空位；STRATEGY_STRICT=应用内批量追加不自动改旧章节号 */
    val placementStrategy: String? = null,
)

/**
 * 批量导入（2.1）：文件夹 / ZIP / CBZ → 预检 → 预览确认 → 暂存校验 → 提交。
 *
 * 识别规则：
 *  - 根目录有章节文件夹：书名取根目录名，每个文件夹一话，按可识别的章节编号排序（番外 / 序章保留原名并提示核对）；
 *  - 只有一组散图：新建一话（ZIP 用包名作为话名，追加时同样优先用包名）；根目录同时有散图和章节目录时，散图单列为「待确认的一话」；
 *  - 根目录的 封面 / cover、详情图 / detail 作为封面候选，简介.txt（或 description.txt）作为简介；多个候选时由作者在预览页选择；
 *  - 数字文件名自然排序；不支持的图片格式、损坏图片、空章节逐项列出；
 *  - 压缩包：只有一层与包同名的外壳目录会展开；多层目录、嵌套压缩包、分卷、加密、路径不安全（..、绝对路径、盘符）都会阻止并提示；
 *  - 漫藏自己的备份 ZIP（含 manifest.json）提示前往「从备份恢复」，不当作漫画导入。
 */
class ComicImporter(private val context: Context, private val repo: LibraryRepository) {
    private val db = repo.db
    private val imageStore = repo.imageStore
    private val comicDao = db.comicDao()
    private val chapterDao = db.chapterDao()
    private val pageDao = db.pageDao()
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = true }
    private val lenient = Json { ignoreUnknownKeys = true; isLenient = true }

    // ==================================================================================
    // 扫描：文件夹
    // ==================================================================================

    private data class FolderEntry(val docId: String, val name: String, val isDir: Boolean, val size: Long)

    suspend fun scanFolder(treeUri: Uri): ScanResult = withContext(Dispatchers.IO) {
        try {
            context.contentResolver.takePersistableUriPermission(treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: Exception) {
        }
        scanFolderInternal(treeUri)
    }

    private fun queryChildren(treeUri: Uri, parentDocId: String): List<FolderEntry> {
        val resolver = context.contentResolver
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val out = ArrayList<FolderEntry>()
        resolver.query(
            childrenUri,
            arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE,
            ),
            null, null, null,
        )?.use { c ->
            while (c.moveToNext()) {
                val id = c.getString(0) ?: continue
                val name = c.getString(1) ?: continue
                val mime = c.getString(2) ?: ""
                val size = if (c.isNull(3)) 0L else c.getLong(3)
                out.add(FolderEntry(id, name, mime == DocumentsContract.Document.MIME_TYPE_DIR, size))
            }
        }
        return out
    }

    private fun queryDocName(treeUri: Uri, docId: String): String? {
        val uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
        context.contentResolver.query(uri, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) return c.getString(0)
        }
        return null
    }

    private fun docUriString(treeUri: Uri, docId: String): String =
        DocumentsContract.buildDocumentUriUsingTree(treeUri, docId).toString()

    private fun probeDoc(treeUri: Uri, entry: FolderEntry): ScanPage {
        val ext = ImportRules.extOf(entry.name).let { if (it == "jpeg") "jpg" else it }
        var w = 0
        var h = 0
        var error: String? = null
        try {
            val uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, entry.docId)
            context.contentResolver.openInputStream(uri)?.use { input ->
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeStream(input, null, opts)
                w = opts.outWidth
                h = opts.outHeight
            } ?: run { error = "无法打开文件（无读取权限）" }
            if (error == null && (w <= 0 || h <= 0)) error = "无法解码或不是有效的图片"
        } catch (e: Exception) {
            error = "无法读取：${e.message ?: "未知错误"}"
        }
        return ScanPage(
            sourceId = docUriString(treeUri, entry.docId),
            name = entry.name,
            ext = ext,
            size = entry.size,
            width = w,
            height = h,
            error = error,
        )
    }

    private fun readDescriptionFolder(treeUri: Uri, entry: FolderEntry, issues: MutableList<String>): String? {
        return try {
            val uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, entry.docId)
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readNBytes(64 * 1024) } ?: return null
            decodeUtf8Strict(bytes) ?: run {
                issues.add("简介.txt 不是有效的 UTF-8 文本，请手动填写简介")
                null
            }
        } catch (e: Exception) {
            issues.add("无法读取简介.txt：${e.message ?: "未知错误"}")
            null
        }
    }

    private fun scanFolderInternal(treeUri: Uri): ScanResult {
        val issues = ArrayList<String>()
        val rootId = DocumentsContract.getTreeDocumentId(treeUri)
        val rootName = queryDocName(treeUri, rootId)?.ifBlank { null } ?: "未命名"
        var currentId = rootId
        var children = try {
            queryChildren(treeUri, currentId)
        } catch (e: Exception) {
            return ScanResult(ImportKind.FOLDER, treeUri.toString(), rootName, rootName, fatal = "无法读取所选文件夹：${e.message ?: "没有访问权限"}")
        }
        // 只有一层与作品文件夹同名的外壳目录时先展开（例如 漫画A/漫画A/第1话/…）
        var unwrap = 0
        while (unwrap < 3) {
            val dirs = children.filter { it.isDir && !ImportRules.isHidden(it.name) }
            val files = children.filter { !it.isDir && !ImportRules.isHidden(it.name) && !ImportRules.isIgnorableSystem(it.name) }
            if (dirs.size == 1 && files.isEmpty() && dirs[0].name == rootName) {
                currentId = dirs[0].docId
                children = queryChildren(treeUri, currentId)
                unwrap++
            } else break
        }

        val dirs = children.filter { it.isDir && !ImportRules.isHidden(it.name) }.sortedWith { a, b -> ImportRules.compareChapterNames(a.name, b.name) }
        val rootFiles = children.filter { !it.isDir && !ImportRules.isHidden(it.name) }

        val coverCandidates = ArrayList<ScanPage>()
        val detailCandidates = ArrayList<ScanPage>()
        val looseImages = ArrayList<ScanPage>()
        var description: String? = null
        for (f in rootFiles) {
            val role = ImportRules.classifyRootFile(f.name)
            when (role) {
                ImportRules.FileRole.COVER_CANDIDATE -> coverCandidates.add(probeDoc(treeUri, f))
                ImportRules.FileRole.DETAIL_CANDIDATE -> detailCandidates.add(probeDoc(treeUri, f))
                ImportRules.FileRole.DESCRIPTION -> if (description == null) description = readDescriptionFolder(treeUri, f, issues)
                ImportRules.FileRole.UNSUPPORTED_IMAGE -> issues.add("不支持的图片格式：${f.name}（已忽略，仅支持 JPG / PNG / 静态 WebP）")
                ImportRules.FileRole.ARCHIVE -> issues.add("根目录下的压缩包 ${f.name} 已忽略（批量导入请单独选择压缩包）")
                ImportRules.FileRole.IMAGE -> looseImages.add(probeDoc(treeUri, f))
                else -> {}
            }
        }
        looseImages.sortWith { a, b -> NaturalOrder.compare(a.name, b.name) }

        fun scanChapterDir(dir: FolderEntry): ScanChapter? {
            val kids = queryChildren(treeUri, dir.docId)
            val subDirs = kids.filter { it.isDir && !ImportRules.isHidden(it.name) && it.name != "__MACOSX" }
            if (subDirs.isNotEmpty()) {
                // 只在子目录里确实有文件时才算多层目录
                val subHasFiles = subDirs.any { sd -> queryChildren(treeUri, sd.docId).any { !it.isDir && !ImportRules.isHidden(it.name) } }
                if (subHasFiles) throw ImportException("目录层级过多：在「${dir.name}」里发现子目录「${subDirs[0].name}」。请选择作品根目录（每个章节文件夹直接包含图片，例如 作品/第1话/01.jpg）后重试")
            }
            val chIssues = ArrayList<String>()
            val pages = ArrayList<ScanPage>()
            for (k in kids.sortedWith { a, b -> NaturalOrder.compare(a.name, b.name) }) {
                if (k.isDir) continue
                when (ImportRules.classifyChapterFile(k.name)) {
                    ImportRules.FileRole.IMAGE -> pages.add(probeDoc(treeUri, k))
                    ImportRules.FileRole.UNSUPPORTED_IMAGE -> chIssues.add("不支持的图片格式：${k.name}（已跳过）")
                    ImportRules.FileRole.ARCHIVE -> chIssues.add("章节内的压缩包 ${k.name} 已忽略")
                    else -> {}
                }
            }
            val valid = pages.count { it.valid }
            if (valid == 0) {
                issues.add("空章节（已忽略）：${dir.name}" + if (pages.isNotEmpty()) "（${pages.size} 个文件均无法读取）" else "")
                return null
            }
            pages.filter { !it.valid }.forEach { issues.add("「${dir.name}」中的 ${it.name} 无法读取：${it.error}") }
            issues.addAll(chIssues.map { "「${dir.name}」$it" })
            return ScanChapter(name = dir.name, pages = pages.filter { it.valid }, issues = chIssues)
        }

        val chapters = ArrayList<ScanChapter>()
        if (dirs.isNotEmpty()) {
            for (d in dirs) {
                val ch = try {
                    scanChapterDir(d)
                } catch (e: ImportException) {
                    return ScanResult(ImportKind.FOLDER, treeUri.toString(), rootName, rootName, fatal = e.message)
                } ?: continue
                chapters.add(ch)
            }
            if (looseImages.isNotEmpty()) {
                val validLoose = looseImages.filter { it.valid }
                looseImages.filter { !it.valid }.forEach { issues.add("根目录散图 ${it.name} 无法读取：${it.error}") }
                if (validLoose.isNotEmpty()) {
                    chapters.add(0, ScanChapter(name = "根目录散图（待确认）", pages = validLoose, loose = true, issues = listOf("根目录同时有散图和章节目录，请确认这组散图是否作为一话导入")))
                    issues.add("根目录同时有散图和章节目录：散图已单列为「根目录散图（待确认）」，请核对是否导入")
                }
            }
        } else {
            val validLoose = looseImages.filter { it.valid }
            looseImages.filter { !it.valid }.forEach { issues.add("图片 ${it.name} 无法读取：${it.error}") }
            if (validLoose.isEmpty()) {
                return ScanResult(ImportKind.FOLDER, treeUri.toString(), rootName, rootName, issues = issues, fatal = "所选文件夹里没有找到可用的图片（支持 JPG / PNG / 静态 WebP）")
            }
            chapters.add(ScanChapter(name = "第1话", pages = validLoose))
        }
        if (chapters.isEmpty()) {
            return ScanResult(ImportKind.FOLDER, treeUri.toString(), rootName, rootName, issues = issues, fatal = "没有可导入的章节（所有章节都是空的或没有支持的图片）")
        }
        val dupNames = ImportRules.duplicateChapterNames(chapters.map { it.name })
        if (dupNames.isNotEmpty()) issues.add("以下章节编号或名称重复，请核对顺序与名称：${dupNames.joinToString("、")}")
        coverCandidates.filter { !it.valid }.forEach { issues.add("封面候选 ${it.name} 无法读取：${it.error}") }
        return ScanResult(
            kind = ImportKind.FOLDER,
            sourceRef = treeUri.toString(),
            sourceName = rootName,
            title = rootName,
            chapters = chapters,
            coverCandidates = coverCandidates.filter { it.valid },
            detailCandidates = detailCandidates.filter { it.valid },
            description = description,
            issues = issues,
        )
    }

    // ==================================================================================
    // 扫描：ZIP / CBZ
    // ==================================================================================

    suspend fun scanZip(uri: Uri, displayNameIn: String?): ScanResult = withContext(Dispatchers.IO) {
        val displayName = displayNameIn ?: queryDisplayName(uri) ?: "漫画.zip"
        val stem = ImportRules.stripExt(displayName).ifBlank { "漫画" }
        val scanDir = File(imageStore.importJobsDir, "scan_" + uuid16())
        scanDir.mkdirs()
        val zipFile = File(scanDir, "source.zip")
        try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                zipFile.outputStream().use { out -> input.copyTo(out) }
            } ?: return@withContext ScanResult(ImportKind.ZIP, zipFile.absolutePath, stem, stem, fatal = "无法读取所选压缩包", scanDir = scanDir.absolutePath)
        } catch (e: Exception) {
            scanDir.deleteRecursively()
            return@withContext ScanResult(ImportKind.ZIP, zipFile.absolutePath, stem, stem, fatal = "无法读取所选压缩包：${e.message ?: "未知错误"}", scanDir = scanDir.absolutePath)
        }
        if (zipFile.length() <= 0L) {
            scanDir.deleteRecursively()
            return@withContext ScanResult(ImportKind.ZIP, zipFile.absolutePath, stem, stem, fatal = "所选压缩包是空文件", scanDir = scanDir.absolutePath)
        }
        scanZipFile(zipFile, stem, displayName, scanDir)
    }

    private fun queryDisplayName(uri: Uri): String? {
        try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) return c.getString(0)
            }
        } catch (_: Exception) {
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { null }
    }

    private fun scanZipFile(zipFile: File, stem: String, displayName: String, scanDir: File): ScanResult {
        fun fatal(msg: String, issues: List<String> = emptyList()) =
            ScanResult(ImportKind.ZIP, zipFile.absolutePath, displayName, stem, issues = issues, fatal = msg, scanDir = scanDir.absolutePath)

        val zip = try {
            ZipFile(zipFile)
        } catch (e: Exception) {
            return fatal("无法打开压缩包（不是有效的 ZIP / CBZ，或文件已损坏）")
        }
        zip.use { z ->
            val rawEntries = try {
                z.entries().toList().filter { !it.isDirectory }
            } catch (e: Exception) {
                return fatal("压缩包已损坏，无法读取条目列表")
            }
            if (rawEntries.isEmpty()) return fatal("压缩包里没有文件")
            if (rawEntries.size > MAX_ENTRIES) return fatal("压缩包文件数量过多（${rawEntries.size} 个，最多 $MAX_ENTRIES 个）")

            // 1) 路径安全与重名
            val entries = ArrayList<Pair<java.util.zip.ZipEntry, String>>() // (entry, 归一化原始路径)
            val seen = HashSet<String>()
            for (e in rawEntries) {
                val norm = ImportRules.normalizeZipPath(e.name) ?: return fatal("压缩包包含不安全的路径（绝对路径或 ..）：${e.name}，已停止导入")
                if (!seen.add(norm)) return fatal("压缩包中存在重名条目：$norm，请重新打包后再导入")
                if (e.size > MAX_ENTRY_BYTES) return fatal("压缩包里单个文件过大（$norm），无法导入")
                entries.add(e to norm)
            }
            // 2) 漫藏备份识别
            if (z.getEntry(BackupManifest.MANIFEST_NAME) != null) {
                val isBackup = runCatching {
                    z.getInputStream(z.getEntry(BackupManifest.MANIFEST_NAME)!!).use { input ->
                        val text = input.readNBytes(64 * 1024).toString(Charsets.UTF_8)
                        lenient.parseToJsonElement(text).let { el ->
                            val obj = el as? kotlinx.serialization.json.JsonObject
                            (obj?.get("app") as? kotlinx.serialization.json.JsonPrimitive)?.content == BackupManifest.APP_ID
                        }
                    }
                }.getOrDefault(false)
                if (isBackup) {
                    return ScanResult(
                        kind = ImportKind.ZIP, sourceRef = zipFile.absolutePath, sourceName = displayName, title = stem,
                        isMancangBackup = true, scanDir = scanDir.absolutePath,
                        issues = listOf("这是漫藏导出的备份文件，不是漫画压缩包。请前往「我的 → 数据管理 → 从备份恢复」"),
                    )
                }
            }
            // 3) 嵌套压缩包 / 分卷
            entries.firstOrNull { ImportRules.isNestedArchive(ImportRules.baseNameOf(it.second.substringAfterLast('/'))) || ImportRules.extOf(it.second) in ImportRules.ARCHIVE_EXTS }?.let {
                return fatal("压缩包里包含其他压缩包或分卷（${it.second}），不支持嵌套 / 分卷压缩包，请先解压后再导入")
            }
            // 4) 展开一层与包同名的外壳目录
            var items = entries.map { Triple(it.first, it.second, it.second.split('/')) }
            val firstSegs = items.map { it.third[0] }.distinct()
            if (firstSegs.size == 1 && items.all { it.third.size >= 2 } && firstSegs[0] == stem) {
                items = items.map { Triple(it.first, it.second, it.third.drop(1)) }
            }
            // 5) 层级检查：最多 作品 / 章节 / 图片
            val tooDeep = items.firstOrNull { it.third.size > 2 }
            if (tooDeep != null) {
                return fatal("压缩包内目录层级过多（${tooDeep.second}）：请解压后选择「作品根目录」按 作品 / 章节文件夹 / 图片 的结构导入，或重新打包后再试")
            }

            val issues = ArrayList<String>()
            val rootItems = items.filter { it.third.size == 1 }
            val dirItems = items.filter { it.third.size >= 2 }.groupBy { it.third[0] }

            fun probeZip(entry: java.util.zip.ZipEntry, originalPath: String, displayName: String): ScanPage {
                val ext = ImportRules.extOf(displayName).let { if (it == "jpeg") "jpg" else it }
                var w = 0
                var h = 0
                var error: String? = null
                try {
                    z.getInputStream(entry).use { input ->
                        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeStream(input, null, opts)
                        w = opts.outWidth
                        h = opts.outHeight
                    }
                    if (w <= 0 || h <= 0) {
                        error = "无法解码或不是有效的图片"
                        if (displayName.lowercase().endsWith(".webp")) error = "无法解码（可能是动态 WebP 或已损坏）"
                    }
                } catch (e: java.util.zip.ZipException) {
                    error = if ((e.message ?: "").contains("encrypt", true)) "压缩包已加密，无法读取" else "压缩包条目损坏：${e.message ?: ""}"
                } catch (e: Exception) {
                    error = "无法读取：${e.message ?: "未知错误"}"
                }
                return ScanPage(sourceId = originalPath, name = displayName, ext = ext, size = entry.size.coerceAtLeast(0), width = w, height = h, error = error)
            }

            // 加密探测：读取第一个图片条目的前几个字节
            val firstImg = entries.firstOrNull { ImportRules.classifyChapterFile(it.second.substringAfterLast('/')) == ImportRules.FileRole.IMAGE }
            if (firstImg != null) {
                try {
                    z.getInputStream(firstImg.first).use { it.read() }
                } catch (e: java.util.zip.ZipException) {
                    return fatal("压缩包已加密或已损坏，无法读取（${firstImg.second}）。请解密或重新打包后再导入")
                }
            }

            fun extractZipCandidate(entry: java.util.zip.ZipEntry, name: String): String? = try {
                val dir = File(scanDir, "covers").apply { mkdirs() }
                val safe = name.replace(Regex("[\\\\/:*?\"<>|]"), "_")
                val out = File(dir, safe)
                z.getInputStream(entry).use { input -> out.outputStream().use { input.copyTo(it) } }
                out.absolutePath
            } catch (_: Exception) {
                null
            }

            val coverCandidates = ArrayList<ScanPage>()
            val detailCandidates = ArrayList<ScanPage>()
            val looseImages = ArrayList<ScanPage>()
            var description: String? = null
            for ((entry, orig, parts) in rootItems) {
                val name = parts[0]
                when (ImportRules.classifyRootFile(name)) {
                    ImportRules.FileRole.COVER_CANDIDATE -> coverCandidates.add(probeZip(entry, orig, name).let { p -> if (p.valid) p.copy(previewPath = extractZipCandidate(entry, name)) else p })
                    ImportRules.FileRole.DETAIL_CANDIDATE -> detailCandidates.add(probeZip(entry, orig, name).let { p -> if (p.valid) p.copy(previewPath = extractZipCandidate(entry, name)) else p })
                    ImportRules.FileRole.DESCRIPTION -> if (description == null) {
                        val bytes = try { z.getInputStream(entry).use { it.readNBytes(64 * 1024) } } catch (_: Exception) { null }
                        if (bytes != null) {
                            description = decodeUtf8Strict(bytes) ?: run {
                                issues.add("${name} 不是有效的 UTF-8 文本，请手动填写简介")
                                null
                            }
                        }
                    }
                    ImportRules.FileRole.UNSUPPORTED_IMAGE -> issues.add("不支持的图片格式：$name（已忽略，仅支持 JPG / PNG / 静态 WebP）")
                    ImportRules.FileRole.IMAGE -> looseImages.add(probeZip(entry, orig, name))
                    else -> {}
                }
            }
            looseImages.sortWith { a, b -> NaturalOrder.compare(a.name, b.name) }

            val chapters = ArrayList<ScanChapter>()
            val dirNames = dirItems.keys.sortedWith { a, b -> ImportRules.compareChapterNames(a, b) }
            if (dirNames.isNotEmpty()) {
                for (dir in dirNames) {
                    val kids = dirItems[dir]!!.map { it.third[1] to it }.sortedWith { a, b -> NaturalOrder.compare(a.first, b.first) }
                    val pages = ArrayList<ScanPage>()
                    for ((name, triple) in kids) {
                        when (ImportRules.classifyChapterFile(name)) {
                            ImportRules.FileRole.IMAGE -> pages.add(probeZip(triple.first, triple.second, name))
                            ImportRules.FileRole.UNSUPPORTED_IMAGE -> issues.add("「$dir」中的 $name 格式不支持，已跳过")
                            ImportRules.FileRole.ARCHIVE -> issues.add("「$dir」中的压缩包 $name 已忽略")
                            else -> {}
                        }
                    }
                    pages.filter { !it.valid }.forEach { issues.add("「$dir」中的 ${it.name} 无法读取：${it.error}") }
                    val valid = pages.filter { it.valid }
                    if (valid.isEmpty()) {
                        issues.add("空章节（已忽略）：$dir")
                        continue
                    }
                    chapters.add(ScanChapter(name = dir, pages = valid))
                }
                if (looseImages.isNotEmpty()) {
                    val validLoose = looseImages.filter { it.valid }
                    looseImages.filter { !it.valid }.forEach { issues.add("根目录散图 ${it.name} 无法读取：${it.error}") }
                    if (validLoose.isNotEmpty()) {
                        chapters.add(0, ScanChapter(name = "根目录散图（待确认）", pages = validLoose, loose = true, issues = listOf("根目录同时有散图和章节目录，请确认这组散图是否作为一话导入")))
                        issues.add("根目录同时有散图和章节目录：散图已单列为「根目录散图（待确认）」，请核对是否导入")
                    }
                }
            } else {
                val validLoose = looseImages.filter { it.valid }
                looseImages.filter { !it.valid }.forEach { issues.add("图片 ${it.name} 无法读取：${it.error}") }
                if (validLoose.isEmpty()) {
                    return fatal("压缩包里没有找到可用的图片（支持 JPG / PNG / 静态 WebP）", issues)
                }
                // 只有一组散图：默认一包一话，话名用包名（追加时同样优先用包名）
                chapters.add(ScanChapter(name = stem, pages = validLoose))
            }
            if (chapters.isEmpty()) return fatal("没有可导入的章节（所有章节都是空的或没有支持的图片）", issues)
            val dupNames = ImportRules.duplicateChapterNames(chapters.map { it.name })
            if (dupNames.isNotEmpty()) issues.add("以下章节编号或名称重复，请核对顺序与名称：${dupNames.joinToString("、")}")
            coverCandidates.filter { !it.valid }.forEach { issues.add("封面候选 ${it.name} 无法读取：${it.error}") }
            return ScanResult(
                kind = ImportKind.ZIP,
                sourceRef = zipFile.absolutePath,
                sourceName = displayName,
                title = stem,
                chapters = chapters,
                coverCandidates = coverCandidates.filter { it.valid },
                detailCandidates = detailCandidates.filter { it.valid },
                description = description,
                issues = issues,
                scanDir = scanDir.absolutePath,
            )
        }
    }

    /**
     * 单话编辑页：从 ZIP / CBZ 提取图片到当前章节草稿（写入 library 并生成缩略图，不写数据库）。
     *  - 允许包内根目录散图或单一文件夹（含多层子目录）下的图片，按完整路径自然排序后全部导入；
     *  - 图片分布在多个顶层文件夹时视为多话合集，拒绝并提示到作品详情页用「批量追加章节」；
     *  - 损坏 / 加密 / 嵌套压缩包 / 不安全路径 / 备份包 / 超限 / 空间不足都在写入任何图片前返回 fatal。
     */
    suspend fun extractChapterZip(uri: Uri, displayNameIn: String? = null): ChapterZipExtractResult = withContext(Dispatchers.IO) {
        val tmpDir = File(imageStore.importJobsDir, "chapter_" + uuid16()).apply { mkdirs() }
        val zipFile = File(tmpDir, "source.zip")
        try {
            try {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    zipFile.outputStream().use { out -> input.copyTo(out) }
                } ?: return@withContext ChapterZipExtractResult(fatal = "无法读取所选压缩包")
            } catch (e: Exception) {
                return@withContext ChapterZipExtractResult(fatal = "无法读取所选压缩包：${e.message ?: "未知错误"}")
            }
            if (zipFile.length() <= 0L) return@withContext ChapterZipExtractResult(fatal = "所选压缩包是空文件")
            val zip = try {
                ZipFile(zipFile)
            } catch (e: Exception) {
                return@withContext ChapterZipExtractResult(fatal = "无法打开压缩包（不是有效的 ZIP / CBZ，或文件已损坏）")
            }
            zip.use { z ->
                val rawEntries = try {
                    z.entries().toList().filter { !it.isDirectory }
                } catch (e: Exception) {
                    return@withContext ChapterZipExtractResult(fatal = "压缩包已损坏，无法读取条目列表")
                }
                if (rawEntries.isEmpty()) return@withContext ChapterZipExtractResult(fatal = "压缩包里没有文件")
                if (rawEntries.size > MAX_ENTRIES) {
                    return@withContext ChapterZipExtractResult(fatal = "压缩包文件数量过多（${rawEntries.size} 个，最多 $MAX_ENTRIES 个）")
                }
                val entries = ArrayList<Pair<java.util.zip.ZipEntry, String>>()
                val seen = HashSet<String>()
                for (e in rawEntries) {
                    val norm = ImportRules.normalizeZipPath(e.name)
                        ?: return@withContext ChapterZipExtractResult(fatal = "压缩包包含不安全的路径（绝对路径或 ..）：${e.name}，已停止导入")
                    if (!seen.add(norm)) return@withContext ChapterZipExtractResult(fatal = "压缩包中存在重名条目：$norm，请重新打包后再导入")
                    if (e.size > MAX_ENTRY_BYTES) return@withContext ChapterZipExtractResult(fatal = "压缩包里单个文件过大（$norm），无法导入")
                    entries.add(e to norm)
                }
                // 漫藏备份识别
                if (z.getEntry(BackupManifest.MANIFEST_NAME) != null) {
                    val isBackup = runCatching {
                        z.getInputStream(z.getEntry(BackupManifest.MANIFEST_NAME)!!).use { input ->
                            val text = input.readNBytes(64 * 1024).toString(Charsets.UTF_8)
                            lenient.parseToJsonElement(text).let { el ->
                                val obj = el as? kotlinx.serialization.json.JsonObject
                                (obj?.get("app") as? kotlinx.serialization.json.JsonPrimitive)?.content == BackupManifest.APP_ID
                            }
                        }
                    }.getOrDefault(false)
                    if (isBackup) {
                        return@withContext ChapterZipExtractResult(fatal = "这是漫藏导出的备份文件，不是漫画压缩包。请前往「我的 → 数据管理 → 从备份恢复」")
                    }
                }
                entries.firstOrNull {
                    ImportRules.isNestedArchive(ImportRules.baseNameOf(it.second.substringAfterLast('/'))) ||
                        ImportRules.extOf(it.second) in ImportRules.ARCHIVE_EXTS
                }?.let {
                    return@withContext ChapterZipExtractResult(fatal = "压缩包里包含其他压缩包或分卷（${it.second}），不支持嵌套 / 分卷压缩包，请先解压后再导入")
                }
                // 章节视角：包内所有支持的图片都算本话候选（封面.jpg 等命名在这里也是普通图片）
                val images = ArrayList<Pair<java.util.zip.ZipEntry, String>>()
                val skippedUnsupported = ArrayList<String>()
                for ((entry, norm) in entries) {
                    val segs = norm.split('/')
                    if (segs.any { ImportRules.isHidden(it) || it == "__MACOSX" }) continue
                    val base = segs.last()
                    if (ImportRules.isIgnorableSystem(base)) continue
                    when (ImportRules.classifyChapterFile(base)) {
                        ImportRules.FileRole.IMAGE -> images.add(entry to norm)
                        ImportRules.FileRole.UNSUPPORTED_IMAGE -> skippedUnsupported.add(base)
                        else -> {}
                    }
                }
                val folders = ImportRules.topLevelImageFolders(images.map { it.second })
                if (folders.size > 1) {
                    return@withContext ChapterZipExtractResult(
                        fatal = "这个压缩包里包含多个文件夹（${folders.take(3).joinToString("、")}${if (folders.size > 3) " 等" else ""}），可能是多话合集；请到作品详情页用「批量追加章节 → 从 ZIP / CBZ 追加章节」整包导入"
                    )
                }
                if (images.isEmpty()) {
                    return@withContext ChapterZipExtractResult(fatal = "压缩包里没有找到可用的图片（支持 JPG / PNG / 静态 WebP）")
                }
                // 加密探测：读取第一张图片的第一个字节
                try {
                    z.getInputStream(images.first().first).use { it.read() }
                } catch (e: java.util.zip.ZipException) {
                    return@withContext ChapterZipExtractResult(fatal = "压缩包已加密或已损坏，无法读取（${images.first().second}）。请解密或重新打包后再导入")
                }
                val totalBytes = images.sumOf { it.first.size.coerceAtLeast(0L) }
                val usable = imageStore.libraryDir.parentFile?.usableSpace ?: 0L
                if (usable > 0L && usable < totalBytes + 32L * 1024 * 1024) {
                    return@withContext ChapterZipExtractResult(
                        fatal = "存储空间不足，无法导入这个压缩包（需要约 ${BackupManager.formatBytes(totalBytes)}，可用 ${BackupManager.formatBytes(usable)}）"
                    )
                }
                images.sortWith { a, b -> NaturalOrder.compare(a.second, b.second) }
                val imported = ArrayList<ImageStore.ImportedPage>()
                val failed = ArrayList<String>()
                for ((entry, norm) in images) {
                    val base = norm.substringAfterLast('/')
                    val ext = ImportRules.extOf(base).let { if (it == "jpeg") "jpg" else it }
                    val page = try {
                        z.getInputStream(entry).use { input -> imageStore.importFromStream(input, ext, base) }
                    } catch (e: Exception) {
                        null
                    }
                    if (page != null) imported.add(page) else failed.add("$base（无法解码或不是有效的图片）")
                }
                if (imported.isEmpty()) {
                    return@withContext ChapterZipExtractResult(
                        fatal = "没有导入任何图片：" + failed.take(5).joinToString("；")
                    )
                }
                ChapterZipExtractResult(pages = imported, failed = failed, skippedUnsupported = skippedUnsupported)
            }
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    /**
     * 追加章节时一次选择多个 ZIP / CBZ：逐个按 [scanZipFile] 的规则扫描后合并成一份追加预览。
     *  - 单话散图压缩包仍以包名作为话名（每个包一话）；带章节文件夹的压缩包保留其章节；
     *  - 任一压缩包损坏 / 加密 / 嵌套 / 路径不安全等致命问题会整体拒绝，并指出具体是哪个包；
     *  - 合并后的临时目录含 source_0.zip、source_1.zip…，提交任务时随目录一起保留。
     *  - [chapterTitleOverrides] 为可选的外部批量追加标题覆盖（长度须与 [uris] 一致）：
     *    仅对解析出恰好 1 话的压缩包覆盖其默认话名；多话合集保留包内章节目录名并追加提示。
     */
    suspend fun scanZipMultiple(
        uris: List<Uri>,
        chapterTitleOverrides: List<String?>? = null,
    ): ScanResult = withContext(Dispatchers.IO) {
        if (uris.isEmpty()) return@withContext ScanResult(ImportKind.ZIP, "", "多个压缩包", "", fatal = "没有选择压缩包")
        val overrides = chapterTitleOverrides?.takeIf { it.size == uris.size }
        fun overrideFor(index: Int): String? = overrides?.getOrNull(index)?.trim()?.takeIf { it.isNotEmpty() }
        if (uris.size == 1) {
            val singleName = queryDisplayName(uris[0])?.takeIf { it.isNotBlank() } ?: "漫画1.zip"
            return@withContext applySingleArchiveTitleOverride(scanZip(uris[0], null), overrideFor(0))
                .copy(archiveDisplayNames = listOf(singleName))
        }
        val scanDir = File(imageStore.importJobsDir, "scan_" + uuid16()).apply { mkdirs() }
        fun fail(msg: String): ScanResult {
            scanDir.deleteRecursively()
            return ScanResult(ImportKind.ZIP, "", "多个压缩包", "", fatal = msg)
        }
        val archives = ArrayList<String>()
        val names = ArrayList<String>()
        val chapters = ArrayList<ScanChapter>()
        val issues = ArrayList<String>()
        for ((i, uri) in uris.withIndex()) {
            val displayName = queryDisplayName(uri)?.takeIf { it.isNotBlank() } ?: "漫画${i + 1}.zip"
            val stem = ImportRules.stripExt(displayName).ifBlank { "漫画${i + 1}" }
            val dest = File(scanDir, "source_$i.zip")
            try {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    dest.outputStream().use { out -> input.copyTo(out) }
                } ?: return@withContext fail("无法读取压缩包「$displayName」")
            } catch (e: Exception) {
                return@withContext fail("无法读取压缩包「$displayName」：${e.message ?: "未知错误"}")
            }
            if (dest.length() <= 0L) return@withContext fail("压缩包「$displayName」是空文件")
            val one = scanZipFile(dest, stem, displayName, scanDir)
            if (one.isMancangBackup) {
                return@withContext fail("「$displayName」是漫藏导出的备份文件，不是漫画压缩包。请前往「我的 → 数据管理 → 从备份恢复」")
            }
            if (one.fatal != null) return@withContext fail("「$displayName」：${one.fatal}")
            if (one.chapters.isEmpty()) return@withContext fail("「$displayName」里没有可导入的章节")
            archives.add(dest.absolutePath)
            names.add(displayName)
            one.issues.forEach { issues.add("「$displayName」$it") }
            val overrideTitle = overrideFor(i)
            val scannedChapters = when {
                overrideTitle != null && one.chapters.size == 1 ->
                    listOf(one.chapters[0].copy(name = overrideTitle))
                overrideTitle != null -> {
                    issues.add("「$displayName」解析出 ${one.chapters.size} 话，已保留包内章节名，未使用 CHAPTER_TITLES 对应标题")
                    one.chapters
                }
                else -> one.chapters
            }
            for (ch in scannedChapters) {
                chapters.add(ch.copy(pages = ch.pages.map { p -> p.copy(archiveIndex = i) }))
            }
        }
        val dupNames = ImportRules.duplicateChapterNames(chapters.map { it.name })
        if (dupNames.isNotEmpty()) {
            issues.add("所选压缩包里存在重复章节名：${dupNames.joinToString("、")}，请在预览里改名或取消勾选其中一话")
        }
        val label = if (names.size <= 3) names.joinToString("、") else names.take(3).joinToString("、") + " 等 ${names.size} 个压缩包"
        ScanResult(
            kind = ImportKind.ZIP,
            sourceRef = archives.first(),
            sourceName = label,
            title = label,
            chapters = chapters,
            issues = issues,
            scanDir = scanDir.absolutePath,
            archives = archives,
            archiveDisplayNames = names,
        )
    }

    /** 单包追加（外部批量接口只送 1 个压缩包也走这里）：仅单话包可被自定义标题覆盖。 */
    private fun applySingleArchiveTitleOverride(one: ScanResult, overrideTitle: String?): ScanResult {
        if (overrideTitle == null) return one
        if (one.fatal != null || one.isMancangBackup || one.chapters.isEmpty()) return one
        if (one.chapters.size == 1) {
            return one.copy(chapters = listOf(one.chapters[0].copy(name = overrideTitle)))
        }
        return one.copy(
            issues = one.issues + "该压缩包解析出 ${one.chapters.size} 话，已保留包内章节名，未使用 CHAPTER_TITLES 对应标题",
        )
    }

    private fun decodeUtf8Strict(bytes: ByteArray): String? = try {
        val decoder = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        // 去掉 UTF-8 BOM
        val start = if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) 3 else 0
        decoder.decode(java.nio.ByteBuffer.wrap(bytes, start, bytes.size - start)).toString().trim().take(4000)
    } catch (_: Throwable) {
        null
    }

    /** 取消预览（未开始导入）：删除 ZIP 扫描时创建的临时文件。 */
    fun discardScan(scan: ScanResult) {
        scan.scanDir?.let { runCatching { File(it).deleteRecursively() } }
    }

    // ==================================================================================
    // 追问：同名候选 / 查重
    // ==================================================================================

    /** 新建漫画时按名称查找可能相关的现有作品（标题相同或互相包含），只作候选，不直接判重。 */
    suspend fun findTitleCandidates(title: String): List<TitleCandidate> = withContext(Dispatchers.IO) {
        val q = title.trim()
        if (q.length < 2) return@withContext emptyList()
        val all = try {
            comicDao.getAllActive()
        } catch (e: Exception) {
            return@withContext emptyList()
        }
        val related = all.filter { it.title == q || it.title.contains(q, ignoreCase = true) || q.contains(it.title, ignoreCase = true) }
        related.map { c ->
            TitleCandidate(c, chapterDao.getActive(c.id).size, exact = c.title == q)
        }
    }

    suspend fun existingTitles(): Set<String> = withContext(Dispatchers.IO) { comicDao.getAllActive().map { it.title }.toSet() }

    /**
     * 追加章节前的查重（FOLDER 直接读 Uri；ZIP 打开 [ScanResult.sourceRef] 指定的临时压缩包）：
     *  - contentDuplicateOf：与目标作品的某一话（图片内容与顺序完全一致）相同 → 默认跳过并标明对应话名；
     *  - sameNameConflict：与现有章节同名但内容不同 → 标为冲突，等待改名或跳过；
     *  - duplicatePages：本章内与前面某张内容相同的页 → 标明位置（保留顺序）。
     */
    suspend fun analyzeAppend(scan: ScanResult, comicId: Long, chapters: List<ScanChapter>): List<ChapterCheck> = withContext(Dispatchers.IO) {
        val target = comicDao.getActiveById(comicId) ?: return@withContext chapters.map { ChapterCheck() }
        val existing = chapterDao.getActive(comicId).map { ch ->
            val pages = pageDao.getActive(ch.id)
            Triple(ch.title, pages.map { it.fileName }, pages.map { imageStore.pageFile(it.fileName).length() })
        }
        val libDigest = HashMap<String, String>()
        fun libHash(fileName: String): String = libDigest.getOrPut(fileName) {
            imageStore.sha256Hex(imageStore.pageFile(fileName)) ?: "missing:$fileName"
        }
        val srcDigest = HashMap<String, String>()
        val openZips = HashMap<Int, ZipFile?>()
        fun zipFor(archiveIndex: Int): ZipFile? = openZips.getOrPut(archiveIndex) {
            if (scan.kind != ImportKind.ZIP) null
            else runCatching {
                val path = if (scan.archives.isNotEmpty()) scan.archives.getOrNull(archiveIndex) else scan.sourceRef
                if (path == null) null else ZipFile(path)
            }.getOrNull()
        }
        fun sourceHash(page: ScanPage): String {
            val idx = if (scan.kind == ImportKind.ZIP && scan.archives.isNotEmpty()) page.archiveIndex else 0
            return srcDigest.getOrPut("$idx\u0000${page.sourceId}") {
                try {
                    when (scan.kind) {
                        ImportKind.FOLDER -> context.contentResolver.openInputStream(Uri.parse(page.sourceId))?.use { sha256Of(it) } ?: "unreadable"
                        ImportKind.ZIP -> {
                            val z = zipFor(idx)
                            val e = z?.getEntry(page.sourceId)
                            if (z == null || e == null) "missing" else z.getInputStream(e).use { sha256Of(it) }
                        }
                    }
                } catch (_: Throwable) {
                    "unreadable"
                }
            }
        }
        try {
            val checks = ArrayList<ChapterCheck>()
            for (ch in chapters) {
                val pages = ch.pages.filter { it.valid }
                // 1) 与现有章节内容比对（先按张数与每张大小筛选，再算摘要）
                var dupOf: String? = null
                for ((title, fileNames, sizes) in existing) {
                    if (fileNames.size != pages.size || pages.isEmpty()) continue
                    var same = true
                    for (i in pages.indices) {
                        val s = pages[i].size
                        if (s > 0 && sizes[i] > 0 && s != sizes[i]) { same = false; break }
                    }
                    if (!same) continue
                    for (i in pages.indices) {
                        val a = sourceHash(pages[i])
                        val b = libHash(fileNames[i])
                        if (a != b || a == "unreadable" || a == "missing") { same = false; break }
                    }
                    if (same) { dupOf = title; break }
                }
                val sameName = existing.firstOrNull { it.first == ch.name.trim() }?.first
                // 2) 本章内重复图片：只在大小相同的组里计算摘要
                val dupPages = HashMap<Int, Int>()
                val bySize = pages.indices.filter { pages[it].size > 0 }.groupBy { pages[it].size }
                for (group in bySize.values) {
                    if (group.size < 2) continue
                    val firstByHash = HashMap<String, Int>()
                    for (idx in group) {
                        val h = sourceHash(pages[idx])
                        if (h == "unreadable" || h == "missing") continue
                        val prev = firstByHash[h]
                        if (prev != null) dupPages[idx] = prev else firstByHash[h] = idx
                    }
                }
                checks.add(
                    ChapterCheck(
                        contentDuplicateOf = dupOf,
                        sameNameConflict = sameName != null && dupOf == null,
                        existingSameName = sameName,
                        duplicatePages = dupPages,
                    )
                )
            }
            checks
        } finally {
            openZips.values.forEach { z -> runCatching { z?.close() } }
        }
    }

    private fun sha256Of(input: InputStream): String {
        val md = java.security.MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(64 * 1024)
        while (true) {
            val n = input.read(buf)
            if (n <= 0) break
            md.update(buf, 0, n)
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    // ==================================================================================
    // 任务：创建 / 读取 / 丢弃 / 暂存 / 提交
    // ==================================================================================

    private fun uuid16(): String = UUID.randomUUID().toString().replace("-", "").take(16)

    fun jobDir(jobId: String): File = File(imageStore.importJobsDir, jobId)

    private fun writeJob(job: ImportJob) {
        val dir = jobDir(job.id)
        if (!dir.exists()) dir.mkdirs()
        File(dir, JOB_FILE).writeText(json.encodeToString(ImportJob.serializer(), job))
    }

    fun loadJob(jobId: String): ImportJob? {
        val f = File(jobDir(jobId), JOB_FILE)
        if (!f.exists()) return null
        return runCatching { json.decodeFromString(ImportJob.serializer(), f.readText()) }.getOrNull()
    }

    /** 创建导入任务：ZIP 把扫描临时目录改名为正式任务目录（不再重复复制）；写入 job.json。 */
    suspend fun createJob(scan: ScanResult, input: ImportPlanInput): String = withContext(Dispatchers.IO) {
        val jobId = uuid16()
        val dir = jobDir(jobId)
        val sourceRef: String
        var archives: List<String> = emptyList()
        if (scan.kind == ImportKind.ZIP) {
            val scanDir = scan.scanDir?.let { File(it) }
            val moved = scanDir != null && scanDir.exists() && scanDir.renameTo(dir)
            if (scan.archives.isNotEmpty()) {
                // 多 ZIP 合并追加：scanDir 里是 source_0.zip、source_1.zip…
                if (moved) {
                    archives = scan.archives.map { File(it).name }
                } else {
                    dir.mkdirs()
                    archives = scan.archives.mapIndexed { i, abs ->
                        val name = "source_$i.zip"
                        File(abs).copyTo(File(dir, name), overwrite = true)
                        name
                    }
                    scanDir?.deleteRecursively()
                }
                sourceRef = archives.first()
            } else {
                val scanZipFile = File(scan.sourceRef)
                if (!moved) {
                    dir.mkdirs()
                    val dst = File(dir, "source.zip")
                    scanZipFile.copyTo(dst, overwrite = true)
                    scanDir?.deleteRecursively()
                    scanZipFile.delete()
                }
                sourceRef = "source.zip"
            }
        } else {
            dir.mkdirs()
            sourceRef = scan.sourceRef
            try {
                context.contentResolver.takePersistableUriPermission(Uri.parse(sourceRef), Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: Exception) {
            }
        }
        val job = ImportJob(
            id = jobId,
            kind = if (scan.kind == ImportKind.ZIP) ImportJob.KIND_ZIP else ImportJob.KIND_FOLDER,
            sourceRef = sourceRef,
            sourceName = scan.sourceName,
            mode = input.mode,
            comicId = input.comicId,
            title = input.title.trim(),
            description = input.description.trim(),
            shelfCopy = input.shelfCopy,
            archives = archives,
            coverSourceId = input.coverSourceId,
            coverExt = input.coverExt,
            detailSourceId = input.detailSourceId,
            detailExt = input.detailExt,
            chapters = input.chapters.filter { it.pages.isNotEmpty() },
            preSkippedDuplicates = input.preSkippedDuplicates,
            placementSnapshot = input.placementSnapshot,
            placementStrategy = input.placementStrategy,
            createdAt = System.currentTimeMillis(),
        )
        writeJob(job)
        jobId
    }

    /** 丢弃任务：删除任务目录（含暂存文件与压缩包副本）。 */
    suspend fun discardJob(jobId: String) = withContext(Dispatchers.IO) {
        runCatching { jobDir(jobId).deleteRecursively() }
        Unit
    }

    /**
     * 列出未完成的导入任务（启动 / 进入导入入口时调用）。
     * 已完成提交但目录残留的任务会在这里被安全清理（依据提交幂等性判断）。
     */
    suspend fun listPendingJobs(): List<ImportJob> = withContext(Dispatchers.IO) {
        val dirs = imageStore.importJobsDir.listFiles()?.filter { it.isDirectory } ?: emptyList()
        val result = ArrayList<ImportJob>()
        for (d in dirs) {
            if (d.name.startsWith("scan_")) continue
            val job = loadJob(d.name)
            if (job == null) {
                d.deleteRecursively()
                continue
            }
            if (job.committed) {
                d.deleteRecursively()
                continue
            }
            if (isJobAlreadyCommitted(job)) {
                d.deleteRecursively()
                continue
            }
            result.add(job)
        }
        result.sortedBy { it.createdAt }
    }

    /** 提交幂等性：用「章节标题 + 页面文件名列表」判断某任务是否已写入数据库（用于崩溃恢复后避免重复导入）。 */
    private fun isJobAlreadyCommitted(job: ImportJob): Boolean {
        val nonEmpty = job.chapters.filter { it.status == ImportJobChapter.STATUS_STAGED && it.staged.any { s -> s.isNotEmpty() } }
        if (nonEmpty.isEmpty()) return false
        return kotlinx.coroutines.runBlocking {
            if (job.isAppend) {
                val existing = chapterDao.getActive(job.comicId)
                val existingSig = existing.map { ch -> ch.title to pageDao.getActive(ch.id).map { it.fileName } }.toSet()
                nonEmpty.all { ch -> (ch.title to ch.staged.filter { it.isNotEmpty() }) in existingSig }
            } else {
                comicDao.getAllActive().filter { it.title == job.title }.any { comic ->
                    val existing = chapterDao.getActive(comic.id)
                    val existingSig = existing.map { ch -> ch.title to pageDao.getActive(ch.id).map { it.fileName } }.toSet()
                    nonEmpty.all { ch -> (ch.title to ch.staged.filter { it.isNotEmpty() }) in existingSig }
                }
            }
        }
    }

    private fun <T> readSource(job: ImportJob, page: ImportJobPage, block: (InputStream) -> T): T {
        return if (job.kind == ImportJob.KIND_ZIP) {
            val zipName = if (job.archives.isNotEmpty()) {
                job.archives.getOrNull(page.archiveIndex) ?: job.archives.first()
            } else {
                job.sourceRef
            }
            val zipFile = File(jobDir(job.id), zipName)
            if (!zipFile.exists()) throw ImportException("压缩包副本丢失，请丢弃任务后重新选择压缩包")
            ZipFile(zipFile).use { z ->
                val entry = z.getEntry(page.sourceId) ?: throw ImportException("压缩包里找不到条目：${page.sourceId}")
                z.getInputStream(entry).use { block(it) }
            }
        } else {
            val uri = Uri.parse(page.sourceId)
            val input = try {
                context.contentResolver.openInputStream(uri)
            } catch (e: SecurityException) {
                throw ImportException("读取授权已失效，请丢弃任务后重新从文件夹导入")
            } ?: throw ImportException("无法读取文件（可能已被移动或删除）")
            input.use { block(it) }
        }
    }

    private fun <T> readSource(job: ImportJob, sourceId: String, block: (InputStream) -> T): T =
        readSource(job, ImportJobPage(sourceId = sourceId, name = "", ext = ""), block)

    /**
     * 暂存：逐话把图片读取到任务目录 `staged/`，逐页解码并生成缩略图；每完成一话写一次 job.json 检查点。
     * 可被取消（协程取消 / 来源失效 / 空间不足）后再次调用本函数续传：已暂存的话不会重复处理。
     */
    suspend fun stageJob(jobId: String, onProgress: (ImportProgress) -> Unit = {}): ImportJob = withContext(Dispatchers.IO) {
        var job = loadJob(jobId) ?: throw ImportException("导入任务不存在或已被丢弃")
        val dir = jobDir(jobId)
        val stagedDir = File(dir, "staged").apply { mkdirs() }
        if (job.kind == ImportJob.KIND_ZIP) {
            val zips = job.archives.ifEmpty { listOf(job.sourceRef) }
            if (zips.any { !File(dir, it).exists() }) {
                throw ImportException("压缩包副本丢失，请丢弃任务后重新选择压缩包")
            }
        }
        val chapters = job.chapters.toMutableList()
        for (ci in chapters.indices) {
            val ch = chapters[ci]
            if (ch.status == ImportJobChapter.STATUS_STAGED) continue
            onProgress(ImportProgress.Staging(ci, chapters.size, ch.title, 0, ch.pages.size))
            val stagedNames = ArrayList<String>()
            val failed = ArrayList<String>()
            ch.pages.forEachIndexed { pi, pg ->
                kotlinx.coroutines.currentCoroutineContext().ensureActiveCompat()
                if (stagedDir.usableSpace < STAGING_MARGIN_BYTES) {
                    throw ImportException("存储空间不足，导入已暂停（已完成 ${chapters.count { it.status == ImportJobChapter.STATUS_STAGED }} / ${chapters.size} 话，可清理空间后继续）")
                }
                val ext = pg.ext.lowercase().let { if (it == "jpeg") "jpg" else it }.takeIf { it in ImportRules.SUPPORTED_EXTS } ?: "jpg"
                val stagedName = uuid16() + "." + ext
                val tmpFile = File(stagedDir, stagedName)
                val tmpThumb = File(stagedDir, stagedName.substringBeforeLast('.') + THUMB_SUFFIX)
                var ok = false
                var reason = ""
                try {
                    readSource(job, pg) { input ->
                        var copied = 0L
                        tmpFile.outputStream().use { out ->
                            val buf = ByteArray(64 * 1024)
                            while (true) {
                                val n = input.read(buf)
                                if (n <= 0) break
                                copied += n
                                if (copied > MAX_ENTRY_BYTES) throw ImportException("文件过大（超过 ${MAX_ENTRY_BYTES / 1024 / 1024}MB）")
                                out.write(buf, 0, n)
                            }
                        }
                        if (copied <= 0L) throw ImportException("读取到空文件")
                    }
                    if (!imageStore.generateThumb(tmpFile, tmpThumb)) throw ImportException("图片已损坏或无法解码")
                    ok = true
                } catch (e: kotlinx.coroutines.CancellationException) {
                    tmpFile.delete(); tmpThumb.delete()
                    throw e
                } catch (e: ImportException) {
                    reason = e.message ?: "读取失败"
                } catch (e: Exception) {
                    reason = e.message ?: "读取失败"
                }
                if (ok) {
                    stagedNames.add(stagedName)
                } else {
                    tmpFile.delete(); tmpThumb.delete()
                    stagedNames.add("")
                    failed.add("${pg.name}：$reason")
                }
                onProgress(ImportProgress.Staging(ci, chapters.size, ch.title, pi + 1, ch.pages.size))
            }
            chapters[ci] = ch.copy(status = ImportJobChapter.STATUS_STAGED, staged = stagedNames, failedPages = failed)
            job = job.copy(chapters = chapters.toList())
            writeJob(job) // 每完成一话写检查点
        }
        job
    }

    /** 提交：把暂存文件复制到书库目录并在一个事务内写入数据库；任一步失败回滚本次新增文件，任务保留可重试。 */
    suspend fun commitJob(jobId: String, onProgress: (ImportProgress) -> Unit = {}): ImportCommitResult = repo.runExclusive {
        repo.requireAuthor()
        withContext(Dispatchers.IO) { commitInternal(jobId, onProgress) }
    }

    private suspend fun commitInternal(jobId: String, onProgress: (ImportProgress) -> Unit): ImportCommitResult {
        val job = loadJob(jobId) ?: throw ImportException("导入任务不存在或已被丢弃")
        val dir = jobDir(jobId)
        val stagedDir = File(dir, "staged")
        val notes = ArrayList<String>()
        onProgress(ImportProgress.Committing("正在核对导入内容…"))

        // 1) 所有章节必须已暂存
        if (job.chapters.any { it.status != ImportJobChapter.STATUS_STAGED }) {
            throw ImportException("导入任务还没有完成，请先继续导入")
        }
        val failedPages = job.chapters.flatMap { ch -> ch.failedPages.map { "「${ch.title}」$it" } }
        val title = job.title.trim().ifEmpty { job.sourceName.ifBlank { "未命名漫画" } }
        var targetComicId = job.comicId

        // 2) 目标校验
        val existingComic = if (job.isAppend) {
            val c = kotlinx.coroutines.runBlocking { comicDao.getActiveById(job.comicId) }
                ?: throw ImportException("要追加章节的漫画已不存在，无法继续导入")
            c
        } else null

        // 3) 现有章节签名（用于识别「已提交过的章节」和「内容重复的章节」）
        val existingComicForNew = if (!job.isAppend) {
            kotlinx.coroutines.runBlocking { comicDao.getAllActive() }.filter { it.title == title }
        } else emptyList()
        val sigSourceChapters = if (job.isAppend) {
            kotlinx.coroutines.runBlocking { chapterDao.getActive(job.comicId) }
        } else {
            existingComicForNew.flatMap { c -> kotlinx.coroutines.runBlocking { chapterDao.getActive(c.id) } }
        }
        val sigByComic = HashMap<Long, MutableList<Triple<Long, String, List<String>>>>()
        for (ch in sigSourceChapters) {
            val names = kotlinx.coroutines.runBlocking { pageDao.getActive(ch.id) }.map { it.fileName }
            sigByComic.getOrPut(ch.comicId) { ArrayList() }.add(Triple(ch.id, ch.title, names))
        }

        // 4) 决定每话：跳过（已提交过 / 内容重复）或导入
        data class PlanChapter(val index: Int, val jobChapter: ImportJobChapter, val pages: List<Pair<Int, ImportJobPage>>, val fileNames: List<String>)
        val plans = ArrayList<PlanChapter>()
        var skipped = 0
        /** 其中因「已提交过 / 与现有章节内容完全相同」而跳过的章节数（不含暂存失败的空章节） */
        var dupSkipped = 0
        // 内容摘要缓存（暂存文件与书库文件）
        val digestCache = HashMap<String, String>()
        fun stagedDigest(name: String): String = digestCache.getOrPut("staged:$name") {
            imageStore.sha256Hex(File(stagedDir, name)) ?: "missing"
        }
        fun libDigest(name: String): String = digestCache.getOrPut("lib:$name") {
            imageStore.sha256Hex(imageStore.pageFile(name)) ?: "missing"
        }
        fun chapterContentDigest(names: List<String>, digest: (String) -> String): String {
            val md = java.security.MessageDigest.getInstance("SHA-256")
            for (n in names) { md.update(digest(n).toByteArray(Charsets.UTF_8)); md.update('\n'.code.toByte()) }
            return md.digest().joinToString("") { "%02x".format(it) }
        }
        val existingDigests = HashMap<Long, MutableSet<String>>() // comicId -> set of content digests
        for ((cid, list) in sigByComic) {
            val set = HashSet<String>()
            list.forEach { (_, _, names) -> set.add(chapterContentDigest(names) { libDigest(it) }) }
            existingDigests[cid] = set
        }

        for ((idx, ch) in job.chapters.withIndex()) {
            val pages = ch.pages.mapIndexed { pi, pg -> pi to pg }.filter { ch.staged.getOrNull(it.first)?.isNotEmpty() == true }
            if (pages.isEmpty()) { skipped++; continue }
            val fileNames = pages.map { ch.staged[it.first] }
            // (a) 崩溃恢复：完全相同标题 + 文件名的章节已存在 → 已提交过，跳过
            val already = if (job.isAppend) {
                sigByComic[job.comicId]?.any { it.second == ch.title && it.third == fileNames } == true
            } else {
                existingComicForNew.any { comic -> sigByComic[comic.id]?.any { it.second == ch.title && it.third == fileNames } == true }
            }
            if (already) { skipped++; dupSkipped++; continue }
            // (b) 与现有章节内容相同（图片内容与顺序一致）→ 跳过并提示
            val digest = chapterContentDigest(fileNames) { stagedDigest(it) }
            val dupTarget = if (job.isAppend) {
                if (existingDigests[job.comicId]?.contains(digest) == true) sigByComic[job.comicId]?.firstOrNull { tc -> chapterContentDigest(tc.third) { libDigest(it) } == digest }?.second else null
            } else null
            if (dupTarget != null) {
                skipped++
                dupSkipped++
                notes.add("「${ch.title}」与现有「$dupTarget」内容完全相同，已跳过")
                continue
            }
            plans.add(PlanChapter(idx, ch, pages, fileNames))
        }
        if (plans.isEmpty()) {
            // 没有任何新章节：新书且已有同名同内容作品 → 视为已提交（清理任务）
            if (!job.isAppend && existingComicForNew.isNotEmpty() && skipped > 0) {
                dir.deleteRecursively()
                return ImportCommitResult(existingComicForNew.first().id, 0, 0, skipped, failedPages, notes + "该导入任务已经提交过，无需重复导入", alreadyCommitted = true)
            }
            // 追加模式下所选章节全部与现有章节重复 / 已提交过：属于成功结束（没有新增内容），标记完成并清理任务，不留「未完成任务」
            if (dupSkipped > 0) {
                runCatching { writeJob(job.copy(committed = true)) }
                runCatching { dir.deleteRecursively() }
                if (existingComic != null) {
                    notes.add(
                        0,
                        when (job.placementStrategy) {
                            ImportJob.STRATEGY_VACANT -> "已按 ZIP 一键定位核对《${existingComic.title}》（所选章节无新增）"
                            ImportJob.STRATEGY_STRICT -> "已按指定位置核对《${existingComic.title}》（所选章节无新增）"
                            else -> "已追加到《${existingComic.title}》末尾"
                        },
                    )
                }
                notes.add("本次没有新增章节：所选章节均与现有章节重复，已全部跳过")
                return ImportCommitResult(
                    comicId = if (job.isAppend) job.comicId else existingComicForNew.firstOrNull()?.id ?: 0L,
                    newChapters = 0,
                    newPages = 0,
                    skippedDuplicates = job.preSkippedDuplicates + dupSkipped,
                    failedPages = failedPages,
                    notes = notes,
                )
            }
            throw ImportException("没有可导入的新章节（全部为空、失败或与现有章节重复）")
        }
        if (!job.isAppend && existingComicForNew.any { c -> sigByComic[c.id]?.any { tc -> plans.any { p -> p.jobChapter.title == tc.second && p.fileNames == tc.third } } == true }) {
            val c = existingComicForNew.first { c -> sigByComic[c.id]?.any { tc -> plans.any { p -> p.jobChapter.title == tc.second && p.fileNames == tc.third } } == true }
            dir.deleteRecursively()
            return ImportCommitResult(c.id, 0, 0, skipped, failedPages, notes + "该导入任务已经提交过，无需重复导入", alreadyCommitted = true)
        }

        // 4.4) 按目标话号插入 —— 应用内批量追加（strict）只找空位、绝不改已有章节号；
        //      外部 V2（placementStrategy 为空）仍沿用旧顺延协议。一键定位（vacant）由 4.4b 单独处理。
        var placementPlan: BatchPlacement.Plan? = null
        if (job.isAppend && job.placementSnapshot != null && job.placementStrategy != ImportJob.STRATEGY_VACANT) {
            val fresh = chapterDao.getActive(job.comicId)
            val freshSnapshot = fresh.map { PlacementSnapshotEntry(it.id, it.title, it.sortOrder) }
            if (freshSnapshot != job.placementSnapshot) {
                throw ImportException("目标作品的章节目录在预览后发生了变化，请丢弃该任务后重新导入")
            }
            val computed = BatchPlacement.plan(
                existing = fresh.map { BatchPlacement.Existing(it.id, it.title) },
                incoming = plans.mapIndexed { planIndex, p ->
                    BatchPlacement.Incoming(planIndex, p.jobChapter.title.trim(), p.jobChapter.targetNumber)
                },
                strict = job.placementStrategy == ImportJob.STRATEGY_STRICT,
            )
            if (computed.errors.isNotEmpty()) throw ImportException(computed.errors.joinToString("；"))
            // 指定位置的新章节全部因重复被跳过时，按旧逻辑处理剩余未指定位置章节
            if (computed.hasTarget) placementPlan = computed
        }

        // 4.4b) 3.4：ZIP 一键定位 —— 严格空位插入：重读目标书，核对快照并按最新目录重新规划；有冲突 / 错误立即停止（尚未复制任何文件）
        var vacantPlan: VacantChapterPlacement.Plan? = null
        if (job.isAppend && job.placementStrategy == ImportJob.STRATEGY_VACANT) {
            val fresh = chapterDao.getActive(job.comicId)
            val freshSnapshot = fresh.map { PlacementSnapshotEntry(it.id, it.title, it.sortOrder) }
            val expected = job.placementSnapshot ?: throw ImportException("一键定位任务缺少目标目录快照，请丢弃该任务后重新选择压缩包")
            if (freshSnapshot != expected) {
                throw ImportException("目标作品的章节目录在预览后发生了变化，请丢弃该任务后重新导入")
            }
            val computed = VacantChapterPlacement.plan(
                existing = fresh.map { VacantChapterPlacement.Existing(it.id, it.title) },
                incoming = plans.mapIndexed { planIndex, p ->
                    VacantChapterPlacement.Incoming(planIndex, p.jobChapter.sourceNumber, p.jobChapter.title.trim())
                },
            )
            if (computed.conflicts.isNotEmpty()) throw ImportException(computed.conflicts.joinToString("；") { it.message })
            if (computed.errors.isNotEmpty()) throw ImportException(computed.errors.joinToString("；"))
            vacantPlan = computed
        }

        // 4.5) 3.0：批量导入/追加同样检查章节编号唯一（目标书内 + 本批次重号），避免绕过编号规则
        if (vacantPlan == null && placementPlan == null) run {
            val existingSlots = if (job.isAppend) {
                chapterDao.getActive(job.comicId).map { ChapterNumbering.ChapterSlot(it.id, it.title, it.sortOrder) }
            } else emptyList()
            val batchSeen = HashMap<Long, String>()
            for (p in plans) {
                val title = p.jobChapter.title.trim().ifEmpty { "未命名章节" }
                val parsed = ChapterNumbering.parseTitle(title) ?: continue
                val existing = existingSlots.firstOrNull { it.number == parsed.number }
                if (existing != null) {
                    throw ImportException(
                        "章节序号重复：" + ChapterNumbering.duplicateMessage(parsed.number, parsed.unit, existing.title) +
                            "。请在预览里改名或调整已有章节序号后再导入"
                    )
                }
                val prev = batchSeen[parsed.number]
                if (prev != null) {
                    throw ImportException(
                        "本批次章节序号重复：「$prev」与「$title」使用同一序号 ${parsed.number}，请改名或调整后再导入"
                    )
                }
                batchSeen[parsed.number] = title
            }
        }

        // 5) 核对暂存文件与缩略图完整
        var pagesTotalBytes = 0L
        for (p in plans) {
            for (name in p.fileNames) {
                val f = File(stagedDir, name)
                val t = File(stagedDir, name.substringBeforeLast('.') + THUMB_SUFFIX)
                if (!f.exists() || f.length() <= 0L) throw ImportException("暂存文件缺失（${p.jobChapter.title} / ${p.jobChapter.pages.getOrNull(p.pages.first().first)?.name ?: name}），请丢弃任务后重新导入")
                if (!t.exists() || t.length() <= 0L) {
                    if (!imageStore.generateThumb(f, t)) throw ImportException("图片无法解码（${p.jobChapter.title} / $name），请丢弃任务后重新导入")
                }
                pagesTotalBytes += f.length()
            }
        }
        if (repo.imageStore.libraryDir.usableSpace < pagesTotalBytes + COMMIT_MARGIN_BYTES) {
            throw ImportException("存储空间不足，无法保存导入（需要约 ${BackupManager.formatBytes(pagesTotalBytes)}，可用 ${BackupManager.formatBytes(repo.imageStore.libraryDir.usableSpace)}）")
        }

        // 6) 复制文件到书库（先记下所有新文件，提交前失败时全部删除）；本步骤可重复执行（覆盖同名）
        val createdFiles = ArrayList<File>()
        var newChapters = 0
        var newPages = 0
        var dbCommitted = false
        try {
            onProgress(ImportProgress.Committing("正在写入图片文件…"))
            for (p in plans) {
                for (name in p.fileNames) {
                    val src = File(stagedDir, name)
                    val dst = imageStore.pageFile(name)
                    src.copyTo(dst, overwrite = true)
                    createdFiles.add(dst)
                    val thumbSrc = File(stagedDir, name.substringBeforeLast('.') + THUMB_SUFFIX)
                    val thumbDst = imageStore.thumbFile(name)
                    thumbSrc.copyTo(thumbDst, overwrite = true)
                    createdFiles.add(thumbDst)
                }
            }
            // 新书封面 / 详情大图：从来源读取并保存（失败则跳过并提示，不阻止导入）
            var newCover: String? = null
            var newDetail: String? = null
            if (!job.isAppend) {
                onProgress(ImportProgress.Committing("正在生成书架封面…"))
                fun buildCover(sourceId: String?, ext: String?, prefix: String, coverHandler: String): String? {
                    if (sourceId.isNullOrBlank()) return null
                    val tmp = File(dir, "cover_src.${ext ?: "jpg"}")
                    return try {
                        readSource(job, sourceId) { input -> tmp.outputStream().use { input.copyTo(it) } }
                        val n = imageStore.saveCoverFromFile(tmp, maxSize = if (prefix == "detail_") 2000 else 1200, prefix = prefix)
                        if (n == null) notes.add("$coverHandler 无法解码，已跳过（使用默认封面）") else createdFiles.add(imageStore.coverFile(n))
                        n
                    } catch (e: Exception) {
                        notes.add("$coverHandler 读取失败，已跳过（使用默认封面）")
                        null
                    } finally {
                        tmp.delete()
                    }
                }
                newCover = buildCover(job.coverSourceId, job.coverExt, "cover_", "书架封面")
                newDetail = buildCover(job.detailSourceId, job.detailExt, "detail_", "详情大图")
            }

            // 7) 短事务写数据库
            onProgress(ImportProgress.Committing("正在保存数据…"))
            val now = System.currentTimeMillis()
            kotlinx.coroutines.runBlocking {
                db.withTransaction {
                    if (vacantPlan != null) {
                        // 3.4：严格空位插入 —— 只调整 sortOrder 并插入新章节；绝不改已有章节标题 / 编号 / ID / 封面 / 进度
                        for (entry in vacantPlan.finalOrder) {
                            val existingId = entry.existingId
                            if (existingId != null) {
                                chapterDao.updateSortOrder(existingId, entry.finalIndex)
                                continue
                            }
                            val p = plans[entry.newKey!!]
                            val chapterId = chapterDao.insert(
                                ChapterEntity(
                                    comicId = targetComicId,
                                    title = entry.title.trim().ifEmpty { "未命名章节" },
                                    sortOrder = entry.finalIndex,
                                    createdAt = now,
                                    updatedAt = now,
                                )
                            )
                            p.pages.forEachIndexed { order, (pi, pg) ->
                                pageDao.insert(
                                    PageEntity(
                                        chapterId = chapterId,
                                        fileName = p.fileNames[order],
                                        originalName = pg.name,
                                        width = if (pg.width > 0) pg.width else 1,
                                        height = if (pg.height > 0) pg.height else 1,
                                        sortOrder = order,
                                    )
                                )
                                newPages++
                            }
                            newChapters++
                        }
                    } else if (placementPlan != null) {
                        // 3.3：按规划好的最终目录写库（已有章节改号/移动，新章节插到对应位置）
                        for (r in placementPlan.existingRenumbers) {
                            chapterDao.updateTitle(r.id, r.newTitle, now)
                        }
                        for ((finalIndex, entry) in placementPlan.finalOrder.withIndex()) {
                            val existingId = entry.existingId
                            if (existingId != null) {
                                chapterDao.updateSortOrder(existingId, finalIndex)
                                continue
                            }
                            val p = plans[entry.newKey!!]
                            val chapterId = chapterDao.insert(
                                ChapterEntity(
                                    comicId = targetComicId,
                                    title = entry.title.trim().ifEmpty { "未命名章节" },
                                    sortOrder = finalIndex,
                                    createdAt = now,
                                    updatedAt = now,
                                )
                            )
                            p.pages.forEachIndexed { order, (pi, pg) ->
                                pageDao.insert(
                                    PageEntity(
                                        chapterId = chapterId,
                                        fileName = p.fileNames[order],
                                        originalName = pg.name,
                                        width = if (pg.width > 0) pg.width else 1,
                                        height = if (pg.height > 0) pg.height else 1,
                                        sortOrder = order,
                                    )
                                )
                                newPages++
                            }
                            newChapters++
                        }
                    } else {
                        var sort = if (job.isAppend) chapterDao.maxSortOrder(job.comicId) + 1 else 0
                        if (!job.isAppend) {
                            val comicId = comicDao.insert(
                                ComicEntity(
                                    title = title,
                                    description = job.description,
                                    coverFileName = newCover,
                                    detailCoverFileName = newDetail,
                                    sortOrder = comicDao.maxSortOrder() + 1,
                                    createdAt = now,
                                    updatedAt = now,
                                )
                            )
                            targetComicId = comicId
                            if (job.shelfCopy) comicDao.insertShelf(ShelfMemberEntity(comicId = comicId, addedAt = now))
                        }
                        for (p in plans) {
                            val chapterId = chapterDao.insert(
                                ChapterEntity(
                                    comicId = targetComicId,
                                    title = p.jobChapter.title.trim().ifEmpty { "未命名章节" },
                                    sortOrder = sort++,
                                    createdAt = now,
                                    updatedAt = now,
                                )
                            )
                            p.pages.forEachIndexed { order, (pi, pg) ->
                                pageDao.insert(
                                    PageEntity(
                                        chapterId = chapterId,
                                        fileName = p.fileNames[order],
                                        originalName = pg.name,
                                        width = if (pg.width > 0) pg.width else 1,
                                        height = if (pg.height > 0) pg.height else 1,
                                        sortOrder = order,
                                    )
                                )
                                newPages++
                            }
                            newChapters++
                        }
                    }
                }
            }
            dbCommitted = true
        } catch (e: Throwable) {
            // 提交前失败：数据库事务已回滚或未开始，只清理本次新增且未被引用的文件
            if (!dbCommitted) createdFiles.forEach { runCatching { if (it.exists()) it.delete() } }
            if (e is ImportException) throw e
            throw ImportException("保存导入结果失败（${e.message ?: "未知错误"}），已回滚，书库没有改动；可重试")
        }
        // 8) 提交成功后的清理与完成标记独立处理：即使失败也绝不进入删除正式文件的分支
        runCatching { writeJob(job.copy(committed = true)) }
        runCatching { dir.deleteRecursively() }
        if (existingComic != null) {
            val vp = vacantPlan
            val plan = placementPlan
            if (vp != null) {
                val unlocated = vp.placements.count { it.number == null }
                val located = vp.placements.count { it.number != null }
                val parts = ArrayList<String>()
                if (located > 0) parts.add("按话号空位插入 $located 话")
                if (unlocated > 0) parts.add("未定位按末尾追加 $unlocated 话")
                notes.add(0, "已按 ZIP 一键定位写入《${existingComic.title}》（${parts.joinToString("，")}；已有章节序号与标题保持不变）")
            } else if (plan != null && plan.hasTarget) {
                val shift = plan.existingRenumbers.size
                notes.add(
                    0,
                    when {
                        job.placementStrategy == ImportJob.STRATEGY_STRICT ->
                            "已按指定位置插入章节到《${existingComic.title}》（已有章节序号保持不变）"
                        shift > 0 -> "已按指定位置插入章节到《${existingComic.title}》（已有 $shift 话序号已顺延）"
                        else -> "已按指定位置插入章节到《${existingComic.title}》"
                    },
                )
            } else {
                notes.add(0, "已追加到《${existingComic.title}》末尾")
            }
        }
        return ImportCommitResult(
            comicId = targetComicId,
            newChapters = newChapters,
            newPages = newPages,
            skippedDuplicates = job.preSkippedDuplicates + dupSkipped,
            failedPages = failedPages,
            notes = notes,
        )
    }

    companion object {
        const val JOB_FILE = "job.json"
        const val THUMB_SUFFIX = ".thumb.jpg"
        const val MAX_ENTRIES = 20000
        const val MAX_ENTRY_BYTES = 512L * 1024 * 1024
        const val STAGING_MARGIN_BYTES = 24L * 1024 * 1024
        const val COMMIT_MARGIN_BYTES = 24L * 1024 * 1024
    }
}

/** 协程取消检查的小工具：避免直接依赖 kotlinx.coroutines.currentCoroutineContext 的导入冲突。 */
private fun kotlin.coroutines.CoroutineContext.ensureActiveCompat() {
    val job = this[kotlinx.coroutines.Job]
    if (job != null && !job.isActive) throw kotlinx.coroutines.CancellationException("cancelled")
}
