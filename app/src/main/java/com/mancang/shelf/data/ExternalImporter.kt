package com.mancang.shelf.data

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import com.mancang.shelf.data.ExternalImportContract.STATUS_FAILED
import com.mancang.shelf.data.ExternalImportContract.STATUS_INSUFFICIENT_SPACE
import com.mancang.shelf.data.ExternalImportContract.STATUS_INVALID_INPUT
import com.mancang.shelf.data.ExternalImportContract.STATUS_PERMISSION_DENIED
import com.mancang.shelf.util.ChapterNumbering
import com.mancang.shelf.util.ImportRules
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.InputStream
import java.util.UUID
import java.util.zip.ZipException
import java.util.zip.ZipFile

/** 3.0 外部导入暂存目录里的一份会话清单（用于进程被终止后的启动恢复；不进入备份）。 */
@Serializable
data class IncomingManifest(
    val sessionId: String,
    /** preview：仅暂存；preparing：已开始向正式目录写文件（记录 finalPageFiles）；committed：事务已提交 */
    val state: String,
    val finalPageFiles: List<String> = emptyList(),
    /** v3.52：随新书一起写入 covers/ 的封面 / 详情图文件名（进程中断恢复时按 DB 引用核验） */
    val finalArtFiles: List<String> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
)

data class RecoveryOutcome(
    /** 有未提交会话，已清理其无引用的正式文件并提示重新分享 */
    val cleanedUncommitted: Boolean = false,
    /** 有已提交但未清理的会话，已保留作品并清理暂存 */
    val committedCleaned: Boolean = false,
    /** 清单损坏或状态不明，保留待核查文件，不自动删除 */
    val unknownKept: Boolean = false,
)

object ExternalImportStore {
    const val ROOT_DIR = "incoming"
    const val MANIFEST_FILE = "session.json"
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = true }

    fun root(context: Context): File = File(context.filesDir, ROOT_DIR)
    fun newSessionDir(context: Context): Pair<String, File> {
        val root = root(context).apply { mkdirs() }
        var id: String
        var dir: File
        do {
            id = UUID.randomUUID().toString().replace("-", "").take(16)
            dir = File(root, id)
        } while (dir.exists())
        dir.mkdirs()
        return id to dir
    }

    /** 写清单；返回是否成功（提交前写 preparing 清单会据此中止，避免落盘失败后留下无记录的正式图片）。 */
    fun writeManifest(dir: File, manifest: IncomingManifest): Boolean =
        runCatching {
            dir.mkdirs()
            File(dir, MANIFEST_FILE).writeText(json.encodeToString(IncomingManifest.serializer(), manifest))
        }.isSuccess

    fun readManifest(dir: File): IncomingManifest? {
        val f = File(dir, MANIFEST_FILE)
        if (!f.exists()) return null
        return runCatching { json.decodeFromString(IncomingManifest.serializer(), f.readText()) }.getOrNull()
    }

    /**
     * App 启动时恢复遗留外部导入会话（只检查 files/incoming）：
     *  - preview：未进入提交，直接清理暂存；
     *  - committed：事务已成功，保留正式文件并清暂存；
     *  - preparing：按清单里的唯一文件名与数据库引用核验——已引用保留，未引用删除；已有引用视为已提交，否则提示重新分享；
     *  - 清单缺失/损坏：状态不明，保留目录不自动删除。
     */
    suspend fun recoverOrphans(
        context: Context,
        db: AppDatabase,
        imageStore: ImageStore,
        skipSessionIds: Set<String> = emptySet(),
    ): RecoveryOutcome {
        val root = root(context)
        val dirs = root.listFiles()?.filter { it.isDirectory && it.name !in skipSessionIds } ?: return RecoveryOutcome()
        if (dirs.isEmpty()) return RecoveryOutcome()
        var cleanedUncommitted = false
        var committedCleaned = false
        var unknownKept = false
        val referenced = runCatching { db.pageDao().getAllFileNames().toSet() }.getOrElse { null }
        val referencedArt = runCatching {
            (db.comicDao().getAllCoverNames() + db.comicDao().getAllDetailCoverNames() +
                db.chapterDao().getAllChapterCoverNames()).toSet()
        }.getOrElse { null }
        for (dir in dirs) {
            val manifestFile = File(dir, MANIFEST_FILE)
            if (!manifestFile.exists()) {
                runCatching { dir.deleteRecursively() }
                continue
            }
            val manifest = readManifest(dir)
            if (manifest == null || referenced == null || referencedArt == null) {
                unknownKept = true
                continue
            }
            when (manifest.state) {
                "preview", "committed" -> {
                    runCatching { dir.deleteRecursively() }
                    if (manifest.state == "committed") committedCleaned = true
                }
                "preparing" -> {
                    var anyReferenced = false
                    for (name in manifest.finalPageFiles) {
                        if (!isSafeFileName(name)) continue
                        if (name in referenced) {
                            anyReferenced = true
                            continue
                        }
                        runCatching { imageStore.pageFile(name).delete() }
                        runCatching { imageStore.thumbFile(name).delete() }
                    }
                    for (name in manifest.finalArtFiles) {
                        if (!isSafeFileName(name)) continue
                        if (name in referencedArt) {
                            anyReferenced = true
                            continue
                        }
                        runCatching { imageStore.deleteCover(name) }
                    }
                    if (anyReferenced) committedCleaned = true else cleanedUncommitted = true
                    runCatching { dir.deleteRecursively() }
                }
                else -> unknownKept = true
            }
        }
        return RecoveryOutcome(cleanedUncommitted, committedCleaned, unknownKept)
    }

    fun isSafeFileName(name: String): Boolean =
        name.isNotBlank() && !name.contains('/') && !name.contains('\\') && !name.contains("..") && !name.contains('\u0000')
}

/** 暂存并校验后的一页（仅存在于外部会话，不持久化进数据库）。 */
data class ExternalPage(
    val id: String,
    val originalIndex: Int,
    val displayName: String,
    val ext: String,
    val size: Long,
    val width: Int,
    val height: Int,
    /** 会话缩略图本地文件（确认页显示） */
    val thumbPath: String?,
    /** 非空表示该页无效（坏图/不支持格式/无法解码），需用户确认跳过后才能继续 */
    val error: String? = null,
    /** file：已复制到会话目录的源文件；zip：压缩包内条目 */
    val sourceKind: String,
    val sourcePath: String? = null,
    val zipEntry: String? = null,
    val sha256: String? = null,
) {
    val valid: Boolean get() = error == null
}

/** v3.52：V1 可选携带并已校验暂存的新书封面 / 详情图（会话内原图副本，提交时再缩放写入 covers/）。 */
data class PreparedArtwork(
    val filePath: String,
    val displayName: String,
    val ext: String,
    val width: Int,
    val height: Int,
    val size: Long,
)

data class PreparedImport(
    val sessionId: String,
    val sessionDir: String,
    val isZip: Boolean,
    val archivePath: String?,
    val pages: List<ExternalPage>,
    /** 单话包去扩展名文件名（作为默认话名候选）；散图为 null */
    val defaultChapterName: String?,
    val warnings: List<String> = emptyList(),
    /** v3.52：仅新建作品时写入；给已有作品导入时忽略 */
    val cover: PreparedArtwork? = null,
    val detail: PreparedArtwork? = null,
)

sealed interface PrepareOutcome {
    data class Ready(val data: PreparedImport) : PrepareOutcome
    data class Failed(val status: String, val message: String, val details: List<String> = emptyList()) : PrepareOutcome
}

private class ExternalFailure(val status: String, message: String, val details: List<String> = emptyList()) : Exception(message)

/**
 * 外部单话导入的接收与预检：
 *  - 只读本次授权的 content://，逐个流式复制到 files/incoming/<会话编号>/（不用外部编号作路径）；
 *  - 校验文件头与可解码性、生成缩略图；坏图/不支持格式逐条列出原因；
 *  - 单个 ZIP / CBZ 按单话规则解析（备份包、嵌套/分卷、加密、不安全路径、多话目录均拒绝）；
 *  - 全部在后台线程执行，可取消；取消时由调用方清理整个会话目录。
 */
class ExternalImporter(
    private val context: Context,
    private val imageStore: ImageStore,
) {
    companion object {
        const val MAX_TOTAL_BYTES = 2L * 1024 * 1024 * 1024
        const val MAX_ENTRY_BYTES = 512L * 1024 * 1024
        const val MAX_ENTRIES = 20000
        const val MARGIN_BYTES = 32L * 1024 * 1024
    }

    suspend fun prepare(
        request: ExternalImportContract.ImportRequest,
        sessionId: String,
        sessionDir: File,
        onProgress: (stage: String, done: Int, total: Int) -> Unit = { _, _, _ -> },
    ): PrepareOutcome {
        val receivedDir = File(sessionDir, "received").apply { mkdirs() }
        val thumbsDir = File(sessionDir, "thumbs").apply { mkdirs() }
        val warnings = ArrayList<String>(request.warnings)
        try {
            var totalBytes = 0L
            val n = request.uris.size
            data class Received(val index: Int, val displayName: String, val file: File, val type: String, val size: Long)
            val received = ArrayList<Received>()
            for ((i, uri) in request.uris.withIndex()) {
                currentCoroutineContext().ensureActive()
                onProgress("正在接收文件 ${i + 1} / $n…", i, n)
                val displayName = queryDisplayName(uri)?.takeIf { it.isNotBlank() } ?: "文件${i + 1}"
                val last = received.lastOrNull()
                val part = File(receivedDir, "part_$i.bin")
                val (size, header) = copyUriToFile(uri, part, sessionDir, totalBytes)
                totalBytes += size
                val type = detectType(header, displayName)
                if ((type == "zip" || type == "bad_zip") && n > 1) {
                    part.delete()
                    throw ExternalFailure(
                        STATUS_INVALID_INPUT,
                        "本次只接收一话：不能一次发送多个压缩包，或把图片与压缩包混在一起。请分开发送，或使用应用内的「批量导入」/「批量追加章节」。",
                    )
                }
                if (type == "zip") {
                    received.add(Received(i, displayName, part, type, size)); last?.let { }
                    continue
                }
                if (type == "bad_zip") {
                    part.delete()
                    received.add(Received(i, displayName, File(receivedDir, "part_$i.bin"), type, size))
                    continue
                }
                received.add(Received(i, displayName, part, type, size))
            }
            val artDir = File(sessionDir, "art").apply { mkdirs() }
            val coverArt = request.coverUri?.let { uri ->
                prepareArtwork(uri, "封面", "cover", artDir, sessionDir, totalBytes).also { totalBytes += it.size }
            }
            val detailArt = request.detailUri?.let { uri ->
                prepareArtwork(uri, "详情图", "detail", artDir, sessionDir, totalBytes).also { totalBytes += it.size }
            }
            val zipItems = received.filter { it.type == "zip" }
            if (zipItems.isNotEmpty()) {
                // n == 1 时才会保留 zip
                val z = zipItems.first()
                val archive = File(sessionDir, "archive.zip")
                if (!z.file.renameTo(archive)) {
                    z.file.copyTo(archive, overwrite = true)
                    z.file.delete()
                }
                return prepareZip(
                    sessionId, sessionDir, thumbsDir, archive, z.displayName, warnings, onProgress,
                    coverArt, detailArt,
                )
            }
            // 散图 / 其他文件
            val pages = ArrayList<ExternalPage>()
            var validBytes = 0L
            for ((pos, r) in received.withIndex()) {
                currentCoroutineContext().ensureActive()
                onProgress("正在检查图片 ${pos + 1} / ${received.size}…", pos, received.size)
                val id = "p$pos"
                val thumb = File(thumbsDir, "$id.jpg")
                val extGuess = if (r.type in setOf("jpg", "png", "webp")) r.type else ImportRules.extOf(r.displayName)
                val base = ExternalPage(
                    id = id,
                    originalIndex = pos,
                    displayName = r.displayName,
                    ext = extGuess,
                    size = r.size,
                    width = 0,
                    height = 0,
                    thumbPath = null,
                    error = null,
                    sourceKind = "file",
                    sourcePath = null,
                )
                if (r.type in setOf("jpg", "png", "webp")) {
                    val bounds = imageStore.readBounds(r.file)
                    val thumbOk = bounds != null && imageStore.generateThumb(r.file, thumb)
                    if (bounds == null || !thumbOk) {
                        thumb.delete()
                        r.file.delete()
                        pages.add(base.copy(error = "图片已损坏或无法解码"))
                    } else {
                        val hash = imageStore.sha256Hex(r.file)
                        validBytes += r.size
                        pages.add(
                            base.copy(
                                ext = r.type,
                                width = bounds.first,
                                height = bounds.second,
                                thumbPath = thumb.absolutePath,
                                sourcePath = r.file.absolutePath,
                                sha256 = hash,
                            )
                        )
                    }
                } else {
                    r.file.delete()
                    val reason = when {
                        r.type.startsWith("unsupported:") ->
                            "不支持的图片格式（${r.type.removePrefix("unsupported:").uppercase()}），仅支持 JPG / PNG / 静态 WebP"
                        r.type == "bad_image" -> "不是有效的图片或已损坏"
                        r.type == "bad_zip" -> "不是有效的 ZIP / CBZ 压缩包"
                        else -> "不支持的文件类型（本次只接收图片或单话 ZIP / CBZ）"
                    }
                    pages.add(base.copy(error = reason))
                }
            }
            val valid = pages.filter { it.valid }
            if (valid.isEmpty()) {
                val details = pages.take(8).map { "${it.displayName}：${it.error ?: "无法读取"}" }
                throw ExternalFailure(
                    STATUS_INVALID_INPUT,
                    if (pages.size == 1) "没有可导入的图片：${details.firstOrNull().orEmpty()}" else "没有可用的图片，整批未导入。",
                    details,
                )
            }
            ensureFreeSpace(sessionDir, validBytes + validBytes / 5 + MARGIN_BYTES, "暂存图片")
            return PrepareOutcome.Ready(
                PreparedImport(
                    sessionId = sessionId,
                    sessionDir = sessionDir.absolutePath,
                    isZip = false,
                    archivePath = null,
                    pages = pages,
                    defaultChapterName = null,
                    warnings = warnings,
                    cover = coverArt,
                    detail = detailArt,
                )
            )
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: ExternalFailure) {
            return PrepareOutcome.Failed(e.status, e.message ?: "导入失败", e.details)
        } catch (e: SecurityException) {
            return PrepareOutcome.Failed(STATUS_PERMISSION_DENIED, "无法读取来源文件：读取授权已失效或未授权，请重新分享。", emptyList())
        } catch (e: Throwable) {
            return PrepareOutcome.Failed(STATUS_FAILED, "读取或暂存文件失败：${e.message ?: "未知错误"}。请重新分享后再试。", emptyList())
        }
    }

    private suspend fun prepareZip(
        sessionId: String,
        sessionDir: File,
        thumbsDir: File,
        archive: File,
        displayName: String,
        warningsIn: List<String>,
        onProgress: (String, Int, Int) -> Unit,
        coverArt: PreparedArtwork?,
        detailArt: PreparedArtwork?,
    ): PrepareOutcome {
        val warnings = ArrayList<String>(warningsIn)
        val zip = try {
            ZipFile(archive)
        } catch (e: Exception) {
            return PrepareOutcome.Failed(STATUS_INVALID_INPUT, "无法打开压缩包（不是有效的 ZIP / CBZ，或文件已损坏）")
        }
        zip.use { z ->
            val rawEntries = try {
                z.entries().toList().filter { !it.isDirectory }
            } catch (e: Exception) {
                return PrepareOutcome.Failed(STATUS_INVALID_INPUT, "压缩包已损坏，无法读取条目列表")
            }
            if (rawEntries.isEmpty()) return PrepareOutcome.Failed(STATUS_INVALID_INPUT, "压缩包里没有文件")
            if (rawEntries.size > MAX_ENTRIES) {
                return PrepareOutcome.Failed(STATUS_INVALID_INPUT, "压缩包文件数量过多（${rawEntries.size} 个，最多 $MAX_ENTRIES 个）")
            }
            val entries = ArrayList<Pair<java.util.zip.ZipEntry, String>>()
            val seen = HashSet<String>()
            for (e in rawEntries) {
                val norm = ImportRules.normalizeZipPath(e.name)
                    ?: return PrepareOutcome.Failed(STATUS_INVALID_INPUT, "压缩包包含不安全的路径（绝对路径或 ..）：${e.name}，已停止导入")
                if (!seen.add(norm)) return PrepareOutcome.Failed(STATUS_INVALID_INPUT, "压缩包中存在重名条目：$norm，请重新打包后再导入")
                if (e.size > MAX_ENTRY_BYTES) return PrepareOutcome.Failed(STATUS_INVALID_INPUT, "压缩包里单个文件过大（$norm，超过 512MB），无法导入")
                entries.add(e to norm)
            }
            // 优先识别漫藏备份清单：只提示，不触发恢复
            val manifestEntry = entries.firstOrNull { it.second == BackupManifest.MANIFEST_NAME }?.first
            if (manifestEntry != null) {
                val isBackup = runCatching {
                    z.getInputStream(manifestEntry).use { input ->
                        val text = input.readNBytes(64 * 1024).toString(Charsets.UTF_8)
                        val obj = kotlinx.serialization.json.Json { isLenient = true }.parseToJsonElement(text) as? kotlinx.serialization.json.JsonObject
                        (obj?.get("app") as? kotlinx.serialization.json.JsonPrimitive)?.content == BackupManifest.APP_ID
                    }
                }.getOrDefault(false)
                if (isBackup) {
                    return PrepareOutcome.Failed(
                        STATUS_INVALID_INPUT,
                        "这是漫藏导出的备份文件，不是单话漫画压缩包。请前往「我的 → 数据管理 → 从备份恢复」恢复它（本次不会自动恢复）。",
                    )
                }
            }
            // 嵌套压缩包 / 分卷
            entries.firstOrNull {
                ImportRules.isNestedArchive(ImportRules.baseNameOf(it.second.substringAfterLast('/'))) ||
                    ImportRules.extOf(it.second) in ImportRules.ARCHIVE_EXTS
            }?.let { (_, path) ->
                return PrepareOutcome.Failed(
                    STATUS_INVALID_INPUT,
                    "压缩包里包含其他压缩包或分卷（$path），不支持嵌套 / 分卷压缩包，请先解压后再导入",
                )
            }
            val supported = ArrayList<Triple<java.util.zip.ZipEntry, String, String>>() // entry, norm, base
            val unsupported = ArrayList<Triple<java.util.zip.ZipEntry, String, String>>()
            for ((entry, norm) in entries) {
                val segs = norm.split('/')
                if (segs.any { ImportRules.isHidden(it) || it == "__MACOSX" }) continue
                val base = segs.last()
                if (ImportRules.isIgnorableSystem(base)) continue
                when (ImportRules.classifyChapterFile(base)) {
                    ImportRules.FileRole.IMAGE -> supported.add(Triple(entry, norm, base))
                    ImportRules.FileRole.UNSUPPORTED_IMAGE -> unsupported.add(Triple(entry, norm, base))
                    else -> {}
                }
            }
            if (supported.isEmpty()) {
                val msg = if (unsupported.isNotEmpty()) "压缩包里没有支持的图片（仅支持 JPG / PNG / 静态 WebP）"
                else "压缩包里没有找到可用的图片（支持 JPG / PNG / 静态 WebP）"
                return PrepareOutcome.Failed(STATUS_INVALID_INPUT, msg)
            }
            // 加密/损坏探测：读取第一张候选图片
            try {
                z.getInputStream(supported.first().first).use { it.read() }
            } catch (e: ZipException) {
                val reason = if ((e.message ?: "").contains("encrypt", true)) "压缩包已加密" else "压缩包条目损坏"
                return PrepareOutcome.Failed(STATUS_INVALID_INPUT, "$reason，无法读取（${supported.first().second}）。请解密或重新打包后再导入")
            } catch (e: Exception) {
                return PrepareOutcome.Failed(STATUS_INVALID_INPUT, "无法读取压缩包条目（${supported.first().second}）：${e.message ?: "未知错误"}")
            }
            // 单话布局：外壳目录、多话目录检测
            val layout = ChapterNumbering.analyzeSingleChapterZip(supported.map { it.second })
            if (layout.fatal != null) return PrepareOutcome.Failed(STATUS_INVALID_INPUT, layout.fatal)
            if (layout.skippedShells.isNotEmpty() && layout.imageFolders.isEmpty()) {
                warnings.add("已自动跳过外层目录：${layout.skippedShells.joinToString(" / ")}")
            }
            val byNorm = supported.associateBy { it.second }
            val ordered = layout.sortedImagePaths.mapNotNull { byNorm[it] }
            val totalBytes = ordered.sumOf { it.first.size.coerceAtLeast(0L) }
            if (totalBytes > MAX_TOTAL_BYTES) {
                return PrepareOutcome.Failed(STATUS_INVALID_INPUT, "压缩包展开后的图片总大小超过 2 GiB 上限，无法导入")
            }
            try {
                ensureFreeSpace(sessionDir, totalBytes + MARGIN_BYTES, "解压图片")
            } catch (e: ExternalFailure) {
                return PrepareOutcome.Failed(e.status, e.message ?: "存储空间不足", e.details)
            }
            val tmpDir = File(sessionDir, "tmp_extract").apply { mkdirs() }
            val pages = ArrayList<ExternalPage>()
            try {
                for ((pos, t) in ordered.withIndex()) {
                    currentCoroutineContext().ensureActive()
                    onProgress("正在检查压缩包图片 ${pos + 1} / ${ordered.size}…", pos, ordered.size)
                    val (entry, norm, base) = t
                    val id = "p$pos"
                    val ext = ImportRules.extOf(base).let { if (it == "jpeg") "jpg" else it }
                    val tmp = File(tmpDir, "$id.$ext")
                    val thumb = File(thumbsDir, "$id.jpg")
                    val basePage = ExternalPage(
                        id = id,
                        originalIndex = pos,
                        displayName = base,
                        ext = ext,
                        size = entry.size.coerceAtLeast(0L),
                        width = 0,
                        height = 0,
                        thumbPath = null,
                        error = null,
                        sourceKind = "zip",
                        zipEntry = norm,
                    )
                    var error: String? = null
                    var bounds: Pair<Int, Int>? = null
                    try {
                        z.getInputStream(entry).use { input -> tmp.outputStream().use { out -> input.copyTo(out) } }
                        bounds = imageStore.readBounds(tmp)
                        if (bounds == null) {
                            error = "图片已损坏或无法解码"
                        } else if (!imageStore.generateThumb(tmp, thumb)) {
                            error = "图片已损坏或无法解码"
                        } else if (tmp.length() > MAX_ENTRY_BYTES) {
                            error = "图片超过 512MB 上限"
                        }
                    } catch (e: ZipException) {
                        error = if ((e.message ?: "").contains("encrypt", true)) "压缩包已加密，无法读取" else "压缩包条目损坏：${e.message ?: ""}"
                    } catch (e: Exception) {
                        error = "无法读取：${e.message ?: "未知错误"}"
                    }
                    val size = if (entry.size >= 0) entry.size else tmp.length()
                    if (error == null && bounds != null) {
                        val hash = imageStore.sha256Hex(tmp)
                        pages.add(basePage.copy(size = size, width = bounds.first, height = bounds.second, thumbPath = thumb.absolutePath, sha256 = hash))
                    } else {
                        thumb.delete()
                        pages.add(basePage.copy(size = size, error = error ?: "图片不可用"))
                    }
                    tmp.delete()
                }
                // 不支持的图片逐条列出（用户确认后才跳过）
                for ((idx, t) in unsupported.withIndex()) {
                    val (entry, norm, base) = t
                    val ext = ImportRules.extOf(base)
                    pages.add(
                        ExternalPage(
                            id = "u$idx",
                            originalIndex = pages.size,
                            displayName = norm,
                            ext = ext,
                            size = entry.size.coerceAtLeast(0L),
                            width = 0,
                            height = 0,
                            thumbPath = null,
                            error = "不支持的图片格式（${ext.uppercase()}），仅支持 JPG / PNG / 静态 WebP",
                            sourceKind = "zip",
                            zipEntry = norm,
                        )
                    )
                }
            } finally {
                runCatching { tmpDir.deleteRecursively() }
            }
            val valid = pages.filter { it.valid }
            if (valid.isEmpty()) {
                val details = pages.take(8).map { "${it.displayName}：${it.error ?: "无法读取"}" }
                return PrepareOutcome.Failed(STATUS_INVALID_INPUT, "压缩包里没有可读取的图片，整批未导入。", details)
            }
            val stem = ImportRules.stripExt(displayName).trim().ifBlank { null }
            onProgress("压缩包检查完成", ordered.size, ordered.size)
            return PrepareOutcome.Ready(
                PreparedImport(
                    sessionId = sessionId,
                    sessionDir = sessionDir.absolutePath,
                    isZip = true,
                    archivePath = archive.absolutePath,
                    pages = pages,
                    defaultChapterName = stem,
                    warnings = warnings,
                    cover = coverArt,
                    detail = detailArt,
                )
            )
        }
    }

    /**
     * v3.52：V1 可选封面 / 详情图：按与正文相同的 2GiB 总上限与 512MB 单项上限复制进会话，校验为 JPG / PNG / 静态 WebP 且可解码。
     * 任一失败都以明确原因整笔拒绝（不会出现“书导入了但封面悄悄丢失”）。
     */
    private suspend fun prepareArtwork(
        uri: Uri,
        label: String,
        filePrefix: String,
        artDir: File,
        sessionDir: File,
        alreadyBytes: Long,
    ): PreparedArtwork {
        val displayName = queryDisplayName(uri)?.takeIf { it.isNotBlank() } ?: "$label.jpg"
        val part = File(artDir, "$filePrefix.bin")
        val (size, header) = copyUriToFile(uri, part, sessionDir, alreadyBytes)
        val type = detectType(header, displayName)
        if (type !in setOf("jpg", "png", "webp")) {
            runCatching { part.delete() }
            throw ExternalFailure(STATUS_INVALID_INPUT, "${label}图片无法识别或格式不支持（$displayName）：仅支持 JPG / PNG / 静态 WebP")
        }
        val dst = File(artDir, "$filePrefix.$type")
        if (!part.renameTo(dst)) {
            runCatching { part.copyTo(dst, overwrite = true) }
            runCatching { part.delete() }
        }
        if (!dst.exists() || dst.length() <= 0L) {
            runCatching { dst.delete() }
            throw ExternalFailure(STATUS_FAILED, "${label}图片暂存失败，请重试")
        }
        val bounds = imageStore.readBounds(dst)
        if (bounds == null) {
            runCatching { dst.delete() }
            throw ExternalFailure(STATUS_INVALID_INPUT, "${label}图片已损坏或无法解码（$displayName）")
        }
        return PreparedArtwork(
            filePath = dst.absolutePath,
            displayName = displayName,
            ext = type,
            width = bounds.first,
            height = bounds.second,
            size = dst.length(),
        )
    }

    private suspend fun copyUriToFile(uri: Uri, dest: File, sessionDir: File, alreadyBytes: Long): Pair<Long, ByteArray> {
        val input = try {
            context.contentResolver.openInputStream(uri)
        } catch (e: SecurityException) {
            throw ExternalFailure(STATUS_PERMISSION_DENIED, "无法读取来源文件：读取授权已失效或未授权，请重新分享。")
        } catch (e: Exception) {
            throw ExternalFailure(STATUS_FAILED, "无法读取来源文件（可能已被移动或删除）：${e.message ?: "未知错误"}")
        } ?: throw ExternalFailure(STATUS_FAILED, "无法读取来源文件（可能已被移动或删除），请重新分享。")
        val header = ByteArray(16)
        var headerLen = 0
        var total = alreadyBytes
        try {
            input.use { ins ->
                dest.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = ins.read(buf)
                        if (n <= 0) break
                        if (headerLen < header.size) {
                            val take = minOf(n, header.size - headerLen)
                            System.arraycopy(buf, 0, header, headerLen, take)
                            headerLen += take
                        }
                        total += n
                        if (total > MAX_TOTAL_BYTES) {
                            throw ExternalFailure(STATUS_INVALID_INPUT, "文件总大小超过 2 GiB 上限，请压缩为单话 ZIP 后重试。")
                        }
                        if (dest.length() + n > MAX_ENTRY_BYTES) {
                            throw ExternalFailure(STATUS_INVALID_INPUT, "单个文件过大（超过 512MB），无法导入。")
                        }
                        if (dest.usableSpace in 0 until MARGIN_BYTES) {
                            throw ExternalFailure(STATUS_INSUFFICIENT_SPACE, "存储空间不足：至少需要预留 32MB 临时空间，请清理后重试。")
                        }
                        out.write(buf, 0, n)
                    }
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            runCatching { dest.delete() }
            throw e
        } catch (e: ExternalFailure) {
            runCatching { dest.delete() }
            throw e
        } catch (e: SecurityException) {
            runCatching { dest.delete() }
            throw ExternalFailure(STATUS_PERMISSION_DENIED, "读取来源文件时授权失效，请重新分享。")
        } catch (e: Exception) {
            runCatching { dest.delete() }
            throw ExternalFailure(STATUS_FAILED, "复制来源文件失败：${e.message ?: "未知错误"}，请重新分享。")
        }
        if (dest.length() <= 0L) {
            runCatching { dest.delete() }
            throw ExternalFailure(STATUS_INVALID_INPUT, "收到的是空文件，无法导入。")
        }
        return dest.length() to header.copyOf(headerLen)
    }

    private suspend fun ensureFreeSpace(dir: File, needed: Long, label: String) {
        currentCoroutineContext().ensureActive()
        val usable = dir.usableSpace
        if (usable in 0 until needed) {
            throw ExternalFailure(
                STATUS_INSUFFICIENT_SPACE,
                "存储空间不足：$label 还需要约 ${BackupManager.formatBytes(needed)}，当前可用 ${BackupManager.formatBytes(usable)}（已预留至少 32MB 峰值余量）。",
            )
        }
    }

    private fun detectType(header: ByteArray, displayName: String): String {
        fun b(i: Int): Int = if (i < header.size) header[i].toInt() and 0xFF else -1
        if (header.size >= 3 && b(0) == 0xFF && b(1) == 0xD8 && b(2) == 0xFF) return "jpg"
        if (header.size >= 8 && b(0) == 0x89 && b(1) == 0x50 && b(2) == 0x4E && b(3) == 0x47 &&
            b(4) == 0x0D && b(5) == 0x0A && b(6) == 0x1A && b(7) == 0x0A
        ) return "png"
        if (header.size >= 12 && b(0) == 'R'.code && b(1) == 'I'.code && b(2) == 'F'.code && b(3) == 'F'.code &&
            b(8) == 'W'.code && b(9) == 'E'.code && b(10) == 'B'.code && b(11) == 'P'.code
        ) return "webp"
        if (header.size >= 4 && b(0) == 0x50 && b(1) == 0x4B && (b(2) == 0x03 || b(2) == 0x05 || b(2) == 0x07)) {
            return if (b(2) == 0x03 && (b(3) == 0x04 || b(3) == 0x06) || b(2) == 0x05 && b(3) == 0x06) "zip" else "bad_zip"
        }
        val ext = ImportRules.extOf(displayName)
        if (ext == "zip" || ext == "cbz") return "bad_zip"
        if (ext in ImportRules.UNSUPPORTED_IMAGE_EXTS) return "unsupported:$ext"
        if (ext in setOf("jpg", "jpeg", "png", "webp")) return "bad_image"
        if (ext in ImportRules.ARCHIVE_EXTS) return "unsupported_archive:$ext"
        return "unknown"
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
}