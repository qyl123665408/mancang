package com.mancang.shelf.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mancang.shelf.data.BackupManager
import com.mancang.shelf.data.ComicImporter
import com.mancang.shelf.data.ConflictChoice
import com.mancang.shelf.data.ImportJob
import com.mancang.shelf.data.ImportJobChapter
import com.mancang.shelf.data.InspectResult
import com.mancang.shelf.data.LibraryRepository
import com.mancang.shelf.util.Format
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** 2.1：大书库存储统计缓存 —— 进入数据管理先展示上次结果，后台刷新；导入 / 清理 / 恢复后失效重算。 */
object StorageStatsCache {
    @Volatile
    var stats: ImageStoreStats? = null

    fun invalidate() {
        stats = null
    }
}

typealias ImageStoreStats = com.mancang.shelf.data.ImageStore.StorageStats

/** 恢复预览弹窗的确认数据。 */
private data class RestorePreview(
    val tmpFile: File,
    val inspect: InspectResult,
    val conflictChoice: ConflictChoice = ConflictChoice.SKIP,
)

/**
 * 「我的」→ 数据管理（仅作者模式可用，2.1）：
 *  - 备份全部漫画：导出前检查引用文件、写入完成校验 ZIP，不含回收站与草稿；成功后复制到作者选择的位置；
 *  - 从备份恢复：先只读校验并预览版本 / 数量 / 重复项 / 同名冲突 / 预计空间 / 阻止原因，作者确认后再恢复；
 *  - 存储统计：先展示上次结果，后台刷新（导入、清理、恢复后失效）；
 *  - 清理孤立文件：只计实际删除成功的文件，失败项可重新清理；
 *  - 未完成的导入任务：继续或丢弃；
 *  - 回收站入口。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DataManageScreen(
    repo: LibraryRepository,
    imageStore: com.mancang.shelf.data.ImageStore,
    backup: BackupManager,
    importer: ComicImporter,
    isAuthor: Boolean,
    onOpenTrash: () -> Unit,
    onResumeJob: (String) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var working by remember { mutableStateOf<String?>(null) }
    var resultDialog by remember { mutableStateOf<Pair<String, String>?>(null) }
    var stats by remember { mutableStateOf(StorageStatsCache.stats) }
    var preview by remember { mutableStateOf<RestorePreview?>(null) }
    var pendingJobs by remember { mutableStateOf<List<ImportJob>>(emptyList()) }
    var discardJobTarget by remember { mutableStateOf<ImportJob?>(null) }
    var retryCleanup by remember { mutableStateOf(false) }

    fun refreshStats() {
        scope.launch {
            val s = withContext(Dispatchers.IO) { runCatching { repo.storageStats() }.getOrNull() }
            if (s != null) {
                StorageStatsCache.stats = s
                stats = s
            }
        }
    }
    fun refreshJobs() {
        scope.launch {
            pendingJobs = runCatching { importer.listPendingJobs() }.getOrElse { emptyList() }
        }
    }
    LaunchedEffect(Unit) {
        refreshStats()
        refreshJobs()
    }
    BackHandler(enabled = working == null) { onBack() }

    // ---------- 备份全部漫画：CreateDocument 选位置 → 后台导出到临时文件（校验）→ 复制到所选位置 ----------
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) {
            working = "正在准备备份全部漫画…"
            scope.launch {
                val tmpDir = withContext(Dispatchers.IO) {
                    imageStore.restoreTmpDir.apply { mkdirs() }.also { d ->
                        d.listFiles()?.forEach { f -> if (f.name.startsWith("export_all_")) runCatching { f.delete() } }
                    }
                }
                val tmp = File(tmpDir, "export_all_${System.currentTimeMillis()}.zip")
                val result = runCatching {
                    val summary = backup.export(null, tmp) { msg -> working = msg }
                    withContext(Dispatchers.IO) {
                        val out = context.contentResolver.openOutputStream(uri) ?: error("无法写入所选位置")
                        out.use { o -> tmp.inputStream().use { i -> i.copyTo(o) } }
                    }
                    "已导出全部漫画：${summary.comicCount} 本 · ${summary.chapterCount} 话 · ${summary.pageCount} 张图（${BackupManager.formatBytes(summary.fileBytes)}）\n不包含回收站、未保存草稿和孤立文件。"
                }.getOrElse { "备份未能完成：${it.message ?: "未知错误"}" }
                withContext(Dispatchers.IO) { runCatching { tmp.delete() } }
                working = null
                resultDialog = "备份" to result
            }
        }
    }

    // ---------- 从备份恢复：复制到临时文件 → 只读 inspect → 预览确认 ----------
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            working = "正在读取并校验备份…"
            scope.launch {
                val tmpDir = withContext(Dispatchers.IO) {
                    imageStore.restoreTmpDir.apply { mkdirs() }.also { d ->
                        d.listFiles()?.forEach { f -> if (f.name.startsWith("incoming_")) runCatching { f.delete() } }
                    }
                }
                val tmp = File(tmpDir, "incoming_${System.currentTimeMillis()}.zip")
                val copyErr = withContext(Dispatchers.IO) {
                    runCatching {
                        val input = context.contentResolver.openInputStream(uri) ?: error("无法读取所选文件")
                        input.use { i -> tmp.outputStream().use { o -> i.copyTo(o) } }
                    }.exceptionOrNull()
                }
                if (copyErr != null) {
                    withContext(Dispatchers.IO) { runCatching { tmp.delete() } }
                    working = null
                    resultDialog = "恢复" to "无法读取所选文件：${copyErr.message ?: "未知错误"}"
                    return@launch
                }
                val inspect = runCatching { backup.inspect(tmp) }.getOrElse { e ->
                    runCatching { tmp.delete() }
                    working = null
                    resultDialog = "恢复" to "备份校验失败：${e.message ?: "未知错误"}"
                    return@launch
                }
                working = null
                preview = RestorePreview(tmp, inspect)
            }
        }
    }

    fun runCleanup() {
        working = "正在清理孤立文件…"
        scope.launch {
            val outcome = runCatching { repo.cleanupOrphans() }.getOrNull()
            working = null
            StorageStatsCache.invalidate()
            refreshStats()
            when {
                outcome == null -> resultDialog = "清理" to "清理未能完成，请稍后重试"
                outcome.failedFiles > 0 -> {
                    retryCleanup = true
                    resultDialog = "清理" to "已删除 ${outcome.deletedFiles} 个孤立文件，释放 ${Format.bytes(outcome.freedBytes)}；另有 ${outcome.failedFiles} 个文件未能删除，可重新清理重试。"
                }
                outcome.deletedFiles == 0 -> snackbarHostState.showSnackbar("没有需要清理的孤立文件")
                else -> snackbarHostState.showSnackbar("已删除 ${outcome.deletedFiles} 个孤立文件，释放 ${Format.bytes(outcome.freedBytes)}")
            }
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("数据管理") },
                navigationIcon = {
                    IconButton(onClick = onBack, enabled = working == null) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        if (!isAuthor) {
            Column(
                Modifier.padding(padding).fillMaxSize().padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("🔒", style = MaterialTheme.typography.displaySmall)
                Spacer(Modifier.height(12.dp))
                Text("读者模式下不可用", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                Text(
                    "备份、恢复、回收站与存储清理属于作品数据管理，请到「我的」把作者 / 读者模式切换为作者模式后再进入。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.padding(padding).fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (working != null) {
                    item(key = "working") {
                        Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                            Text(working ?: "", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.height(6.dp))
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                        }
                    }
                }

                if (pendingJobs.isNotEmpty()) {
                    item(key = "h-pending") { DataHeader("未完成的导入任务") }
                    item(key = "pending") {
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                            Column(Modifier.fillMaxWidth()) {
                                pendingJobs.forEach { job ->
                                    val done = job.chapters.count { it.status == ImportJobChapter.STATUS_STAGED }
                                    ListItem(
                                        headlineContent = { Text("《${job.title.ifBlank { job.sourceName }}》") },
                                        supportingContent = { Text("已完成 $done / ${job.chapters.size} 话 · ${Format.dateTime(job.createdAt)}") },
                                        trailingContent = {
                                            Row {
                                                TextButton(onClick = { discardJobTarget = job }, enabled = working == null) { Text("丢弃") }
                                                TextButton(onClick = { onResumeJob(job.id) }, enabled = working == null) { Text("继续") }
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }
                }

                item(key = "h-backup") { DataHeader("数据备份") }
                item(key = "backup") {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Column(Modifier.fillMaxWidth()) {
                            ListItem(
                                headlineContent = { Text("备份全部漫画") },
                                supportingContent = {
                                    Text(
                                        "包含全部有效漫画（含未加入个人书架的）、书架封面与详情大图、章节封面与封面规则、原图、个人书架关系、阅读进度与阅读状态。\n" +
                                            "不包含回收站、未保存草稿与孤立文件。导出前会检查引用文件，写入完成后校验压缩包。"
                                    )
                                },
                                modifier = Modifier.clickable(enabled = working == null) {
                                    exportLauncher.launch("漫藏备份-${Format.dateCompact(System.currentTimeMillis())}.zip")
                                },
                            )
                            ListItem(
                                headlineContent = { Text("从备份恢复") },
                                supportingContent = {
                                    Text("选择之前导出的备份 ZIP（兼容 1.0 / 2.0 旧备份）。恢复前先展示版本、数量、重复项与预计空间；相同作品默认跳过，同名不同内容可选跳过或另存副本，不自动覆盖。")
                                },
                                modifier = Modifier.clickable(enabled = working == null) {
                                    importLauncher.launch(arrayOf("application/zip", "application/octet-stream", "*/*"))
                                },
                            )
                        }
                    }
                }

                item(key = "h-storage") { DataHeader("存储管理") }
                item(key = "storage") {
                    val s = stats
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Column(Modifier.fillMaxWidth()) {
                            if (s != null) {
                                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                                    StatRow("原图", Format.bytes(s.pagesBytes))
                                    StatRow("缩略图", Format.bytes(s.thumbsBytes))
                                    StatRow("封面、详情图与章节封面", Format.bytes(s.coversBytes))
                                    StatRow("已用合计", Format.bytes(s.totalBytes), bold = true)
                                    StatRow("设备可用空间", Format.bytes(s.usableBytes))
                                }
                            } else {
                                Text(
                                    "正在后台统计…",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(16.dp),
                                )
                            }
                            ListItem(
                                headlineContent = { Text("清理孤立文件") },
                                supportingContent = { Text("删除异常中断残留下的、数据库里已无记录的图片文件；书架封面、章节封面、回收站图片和未完成导入任务正在使用的文件不会被删除。只把实际删除成功的文件计入释放空间，失败项可重新清理。") },
                                modifier = Modifier.clickable(enabled = working == null) { runCleanup() },
                            )
                            ListItem(
                                headlineContent = { Text("回收站") },
                                supportingContent = { Text("查看已删除的漫画、章节和图片，恢复或彻底删除；删除的内容保留 30 天") },
                                modifier = Modifier.clickable(enabled = working == null) { onOpenTrash() },
                            )
                        }
                    }
                }
            }
        }
    }

    // ---------- 恢复前预览弹窗 ----------
    preview?.let { pv ->
        val ins = pv.inspect
        AlertDialog(
            onDismissRequest = {
                if (working == null) {
                    runCatching { pv.tmpFile.delete() }
                    preview = null
                }
            },
            title = { Text(if (ins.fatal != null) "无法从该备份恢复" else "恢复前确认") },
            text = {
                Column {
                    if (ins.fatal != null) {
                        Text(ins.fatal, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                        if (ins.issues.isNotEmpty()) {
                            Spacer(Modifier.height(8.dp))
                            ins.issues.take(8).forEach { Text("· $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                        }
                    } else {
                        Text("备份版本：格式 ${ins.schema}" + if (ins.exportedAt > 0) " · 导出于 ${Format.dateTime(ins.exportedAt)}" else "")
                        Text("内容：${ins.totalComics} 本漫画 · ${ins.totalChapters} 话 · ${ins.totalPages} 张图（压缩包 ${BackupManager.formatBytes(ins.zipBytes)}）")
                        val free = runCatching { imageStore.libraryDir.parentFile?.usableSpace ?: 0L }.getOrDefault(0L)
                        Text(
                            "预计占用：写入约 ${BackupManager.formatBytes(ins.writeBytes)} + 安全余量 ${BackupManager.formatBytes(ins.safetyBytes)}；设备可用 ${BackupManager.formatBytes(free)}" +
                                if (free in 1 until (ins.writeBytes + ins.safetyBytes)) "（空间不足，请先清理）" else "",
                            color = if (free in 1 until (ins.writeBytes + ins.safetyBytes)) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                        )
                        if (ins.identical.isNotEmpty()) {
                            Spacer(Modifier.height(6.dp))
                            Text("与现有内容完全相同（默认跳过，不重复写入 ${ins.identical.size} 本）：", style = MaterialTheme.typography.labelMedium)
                            ins.identical.take(6).forEach { Text("· ${it.title}", style = MaterialTheme.typography.bodySmall) }
                            if (ins.identical.size > 6) Text("… 等共 ${ins.identical.size} 本", style = MaterialTheme.typography.bodySmall)
                        }
                        if (ins.conflicts.isNotEmpty()) {
                            Spacer(Modifier.height(6.dp))
                            Text("同名但内容不同（${ins.conflicts.size} 本，不会自动覆盖）：", style = MaterialTheme.typography.labelMedium)
                            ins.conflicts.take(6).forEach { Text("· ${it.title}（${it.chapterCount} 话 · ${it.pageCount} 张）", style = MaterialTheme.typography.bodySmall) }
                            if (ins.conflicts.size > 6) Text("… 等共 ${ins.conflicts.size} 本", style = MaterialTheme.typography.bodySmall)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TextButton(onClick = { preview = pv.copy(conflictChoice = ConflictChoice.SKIP) }) {
                                    Text((if (pv.conflictChoice == ConflictChoice.SKIP) "● " else "○ ") + "跳过同名")
                                }
                                TextButton(onClick = { preview = pv.copy(conflictChoice = ConflictChoice.SAVE_AS_COPY) }) {
                                    Text((if (pv.conflictChoice == ConflictChoice.SAVE_AS_COPY) "● " else "○ ") + "另存副本")
                                }
                            }
                        }
                        if (ins.others.isNotEmpty()) {
                            Spacer(Modifier.height(6.dp))
                            Text("将新增恢复 ${ins.others.size} 本：" + ins.others.take(6).joinToString("、") { it.title } + if (ins.others.size > 6) " 等" else "", style = MaterialTheme.typography.bodySmall)
                        }
                        if (ins.issues.isNotEmpty()) {
                            Spacer(Modifier.height(6.dp))
                            Text("提示（${ins.issues.size}）：", style = MaterialTheme.typography.labelMedium)
                            ins.issues.take(6).forEach { Text("· $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                            if (ins.issues.size > 6) Text("… 等共 ${ins.issues.size} 条", style = MaterialTheme.typography.bodySmall)
                        }
                        if (ins.recoverable == 0) {
                            Spacer(Modifier.height(6.dp))
                            Text("备份中的作品都已存在且内容相同，没有需要恢复的内容。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            },
            confirmButton = {
                if (ins.fatal == null && ins.recoverable > 0) {
                    TextButton(
                        enabled = working == null,
                        onClick = {
                            val opts = com.mancang.shelf.data.RestoreOptions(skipIdentical = true, conflictChoice = pv.conflictChoice)
                            working = "正在准备恢复…"
                            scope.launch {
                                val res = runCatching {
                                    backup.restore(pv.tmpFile, opts) { msg -> working = msg }
                                }
                                withContext(Dispatchers.IO) { runCatching { pv.tmpFile.delete() } }
                                preview = null
                                working = null
                                StorageStatsCache.invalidate()
                                refreshStats()
                                refreshJobs()
                                val r = res.getOrNull()
                                if (r == null) {
                                    resultDialog = "恢复" to "恢复失败：${res.exceptionOrNull()?.message ?: "未知错误"}（本次新增已回滚，原书库不受影响）"
                                } else {
                                    val sb = StringBuilder()
                                    sb.append("恢复完成：新增 ${r.restoredComics} 本 · ${r.restoredChapters} 话 · ${r.restoredPages} 张图")
                                    if (r.skippedIdentical > 0) sb.append("；跳过内容相同的 ${r.skippedIdentical} 本")
                                    if (r.skippedConflicts > 0) sb.append("；跳过同名冲突 ${r.skippedConflicts} 本")
                                    if (r.renamedCopies > 0) sb.append("；另存副本 ${r.renamedCopies} 本")
                                    if (r.notes.isNotEmpty()) sb.append("\n").append(r.notes.joinToString("\n"))
                                    resultDialog = "恢复" to sb.toString()
                                }
                            }
                        },
                    ) { Text("确认恢复") }
                }
                TextButton(
                    enabled = working == null,
                    onClick = {
                        runCatching { pv.tmpFile.delete() }
                        preview = null
                    },
                ) { Text(if (ins.fatal != null || ins.recoverable == 0) "关闭" else "取消") }
            },
        )
    }

    discardJobTarget?.let { job ->
        ConfirmDialog(
            title = "丢弃未完成的导入任务？",
            text = "《${job.title.ifBlank { job.sourceName }}》已暂存的图片会被删除；已经导入到书库的内容不受影响。",
            confirmText = "丢弃",
            destructive = true,
            onConfirm = {
                discardJobTarget = null
                scope.launch {
                    importer.discardJob(job.id)
                    StorageStatsCache.invalidate()
                    refreshJobs()
                    refreshStats()
                    snackbarHostState.showSnackbar("已丢弃导入任务")
                }
            },
            onDismiss = { discardJobTarget = null },
        )
    }

    resultDialog?.let { (title, message) ->
        val success = message.startsWith("已导出") || message.startsWith("恢复完成")
        AlertDialog(
            onDismissRequest = { resultDialog = null },
            title = { Text(if (success) "$title 成功" else "$title 未能完成") },
            text = { Text(message) },
            confirmButton = {
                TextButton(onClick = {
                    val retry = retryCleanup
                    retryCleanup = false
                    resultDialog = null
                    if (retry) runCleanup()
                }) { Text(if (retryCleanup) "重新清理" else if (success) "好的" else "知道了") }
            },
            dismissButton = if (retryCleanup) {
                { TextButton(onClick = { retryCleanup = false; resultDialog = null }) { Text("关闭") } }
            } else null,
        )
    }
}

/** 数据管理页的小标题。 */
@Composable
private fun DataHeader(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(start = 4.dp, top = 14.dp, bottom = 6.dp),
    )
}

@Composable
private fun StatRow(label: String, value: String, bold: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            style = if (bold) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodySmall,
            fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
            color = if (bold) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(
            value,
            style = if (bold) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodySmall,
            fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}