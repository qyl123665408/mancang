package com.mancang.shelf.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mancang.shelf.data.LibraryRepository
import com.mancang.shelf.data.ImportJob
import java.io.File

/**
 * 3.4 ZIP 一键定位导入页：
 *  - 全部漫画入口先选唯一目标作品（封面/书名/话数/最近一话/搜索/顶部回显包数），详情页入口跳过选书；
 *  - 预览展示每包来源名、页数、识别话号与置信来源、最终话名、是否冲突、最终目录顺序；
 *  - 冲突 / 多话包可「移除」「重新选择压缩包」或「改用批量追加章节」；仍有需要处理的项时不能导入；
 *  - 不提供改话号/改书名/拖拽排序（需要时改用原批量追加流程）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OneClickImportScreen(
    vm: OneClickImportViewModel,
    repo: LibraryRepository,
    imageStore: com.mancang.shelf.data.ImageStore,
    onBack: () -> Unit,
    onOpenComic: (Long) -> Unit,
    onReselect: () -> Unit,
    onUseBatchAppend: (comicId: Long, uris: List<android.net.Uri>) -> Unit,
    /** 3.5：外部接口 V3 模式——隐藏重新选择 / 改用批量追加等会偏离调用方请求的入口，只保留移除与导入 / 返回 */
    externalMode: Boolean = false,
    /** 3.51：仅外部 V3 预览页提供“更换目标作品”入口；扫描/暂存/提交/完成阶段不显示。 */
    onChangeTarget: (() -> Unit)? = null,
) {
    val stage = vm.stage
    BackHandler(enabled = stage !is OneClickStage.Working) { onBack() }

    val title = when (stage) {
        is OneClickStage.SelectComic -> "选择目标作品"
        is OneClickStage.Preview -> "一键导入 ZIP"
        else -> "一键导入 ZIP"
    }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack, enabled = stage !is OneClickStage.Working) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when (stage) {
                OneClickStage.Idle -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    if (externalMode) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("当前没有进行中的一键定位导入", style = MaterialTheme.typography.bodyMedium)
                            Spacer(Modifier.height(12.dp))
                            OutlinedButton(onClick = onBack) { Text("返回来源") }
                        }
                    } else {
                        Text("请选择要导入的 ZIP / CBZ 压缩包", style = MaterialTheme.typography.bodyMedium)
                    }
                }
                is OneClickStage.SelectComic -> SelectComicContent(vm, repo, imageStore, stage.uris)
                is OneClickStage.Scanning -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                        Spacer(Modifier.height(12.dp))
                        Text(stage.message, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                is OneClickStage.Preview -> PreviewContent(
                    stage.preview,
                    vm,
                    onReselect,
                    onUseBatchAppend,
                    externalMode = externalMode,
                    onChangeTarget = onChangeTarget,
                )
                is OneClickStage.Working -> Column(
                    Modifier.fillMaxSize().padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(stage.message, style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(12.dp))
                    if (stage.progress != null) {
                        LinearProgressIndicator(progress = { stage.progress.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }
                is OneClickStage.Done -> DoneContent(stage.result, onOpenComic, onBack, externalMode = externalMode)
                is OneClickStage.Failed -> FailedContent(
                    stage.message,
                    stage.hasJob,
                    vm,
                    onReselect,
                    onBack,
                    externalMode = externalMode,
                    onChangeTarget = onChangeTarget,
                )
            }
        }
    }
}

@Composable
private fun SelectComicContent(vm: OneClickImportViewModel, repo: LibraryRepository, imageStore: com.mancang.shelf.data.ImageStore, uris: List<android.net.Uri>) {
    var options by remember(uris) { mutableStateOf<List<OneClickComicOption>?>(null) }
    var query by remember { mutableStateOf("") }
    LaunchedEffect(uris) { options = vm.loadComicOptions() }
    Column(Modifier.fillMaxSize()) {
        Surface(color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), shape = RoundedCornerShape(10.dp)) {
            Text(
                "已选 ${uris.size} 个压缩包 · 请选择唯一的目标作品（追加到已有漫画）",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            )
        }
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("搜索作品名") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        )
        val list = options?.filter { query.isBlank() || it.title.contains(query.trim(), ignoreCase = true) }
        when {
            list == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            list.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("没有可追加的有效作品（请先在「新建 / 导入」创建漫画）", style = MaterialTheme.typography.bodyMedium)
            }
            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 6.dp)) {
                items(list, key = { it.id }) { opt ->
                    Row(
                        Modifier.fillMaxWidth().clickable { vm.scanFor(opt.id, uris) }.padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CoverImage(file = opt.coverPath?.let { File(it) }, modifier = Modifier.width(48.dp).aspectRatio(0.75f))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(opt.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("共 ${opt.chapterCount} 话 · 最近一话：${opt.latestChapter ?: "暂无"}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Text("选择 →", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                }
            }
        }
    }
}

@Composable
private fun PreviewContent(
    preview: OneClickPreview,
    vm: OneClickImportViewModel,
    onReselect: () -> Unit,
    onUseBatchAppend: (Long, List<android.net.Uri>) -> Unit,
    externalMode: Boolean = false,
    onChangeTarget: (() -> Unit)? = null,
) {
    Column(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
            item(key = "head") {
                Surface(color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f), shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "追加到《${preview.targetTitle}》",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f),
                            )
                            if (externalMode && onChangeTarget != null) {
                                TextButton(onClick = onChangeTarget) { Text("更换目标作品", maxLines = 1) }
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "已选 ${preview.uris.size} 个压缩包 · 本次将导入 ${preview.workingCount} 话" +
                                if (preview.removedCount > 0) "，已移除 ${preview.removedCount} 项" else "",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (preview.skippedDuplicateCount > 0) {
                            Text("内容重复将跳过 ${preview.skippedDuplicateCount} 项", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
            if (preview.actionNeededCount > 0) {
                item(key = "action-banner") {
                    Surface(color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                        Text(
                            if (externalMode) {
                                "有 ${preview.actionNeededCount} 个压缩包需要处理：位置冲突、多话包或无法自动定位的项不会写入，请点「移除」排除这些压缩包，或返回来源取消本次请求。"
                            } else {
                                "有 ${preview.actionNeededCount} 个压缩包需要处理：位置冲突、多话包或无法自动定位的项不会写入，请移除、重新选择压缩包，或改用批量追加章节。"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }
            }
            preview.notes.forEachIndexed { idx, rawNote ->
                item(key = "note-$idx") {
                    val note = if (externalMode) {
                        rawNote.replace("；需要指定位置请改用「批量追加章节」。", "。")
                            .replace("需要指定位置请改用「批量追加章节」。", "")
                    } else rawNote
                    Text(
                        "· $note",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 6.dp),
                    )
                }
            }
            preview.plan.errors.forEachIndexed { idx, err ->
                item(key = "err-$idx") {
                    Text("错误：$err", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(bottom = 4.dp))
                }
            }
            items(preview.rows, key = { "row-${it.key}" }) { row ->
                OneClickRowCard(row, preview, vm, onReselect, onUseBatchAppend, externalMode = externalMode)
                Spacer(Modifier.height(8.dp))
            }
            item(key = "final-title") {
                Text("最终目录顺序", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp, bottom = 6.dp))
            }
            items(preview.plan.finalOrder, key = { e -> "order-${e.existingId ?: "new-${e.newKey}"}" }) { entry ->
                Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${entry.finalIndex + 1}.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(30.dp))
                    Text(entry.title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (entry.existingId == null) {
                        Surface(shape = RoundedCornerShape(4.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                            Text("新增", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp))
                        }
                    } else if (entry.number == null) {
                        Text("无编号", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
            }
            item(key = "bottom-space") { Spacer(Modifier.height(16.dp)) }
        }
        Surface(tonalElevation = 3.dp, shadowElevation = 8.dp) {
            if (externalMode) {
                val allDuplicates = preview.actionNeededCount == 0 && preview.plan.errors.isEmpty() &&
                    preview.workingCount == 0 && preview.skippedDuplicateCount > 0
                val rowModifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp)
                if (allDuplicates) {
                    Button(
                        onClick = { vm.completeAllDuplicates() },
                        modifier = rowModifier,
                    ) { Text("完成（全部重复 ${preview.skippedDuplicateCount} 项）", maxLines = 1) }
                } else {
                    Button(
                        onClick = { vm.startImport() },
                        enabled = preview.canImport && preview.workingCount > 0,
                        modifier = rowModifier,
                    ) { Text(if (preview.workingCount > 0) "导入 ${preview.workingCount} 话" else "没有可导入的章节", maxLines = 1) }
                }
            } else {
                Row(
                    Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(onClick = onReselect, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 4.dp)) { Text("重新选择", maxLines = 1) }
                    OutlinedButton(onClick = { onUseBatchAppend(preview.targetComicId, preview.uris) }, modifier = Modifier.weight(1.2f), contentPadding = PaddingValues(horizontal = 4.dp)) { Text("改用批量追加", maxLines = 1) }
                    Button(
                        onClick = { vm.startImport() },
                        enabled = preview.canImport && preview.workingCount > 0,
                        modifier = Modifier.weight(1.1f),
                        contentPadding = PaddingValues(horizontal = 6.dp),
                    ) { Text("导入 ${preview.workingCount} 话", maxLines = 1) }
                }
            }
        }
    }
}

@Composable
private fun OneClickRowCard(
    row: OneClickRow,
    preview: OneClickPreview,
    vm: OneClickImportViewModel,
    onReselect: () -> Unit,
    onUseBatchAppend: (Long, List<android.net.Uri>) -> Unit,
    externalMode: Boolean = false,
) {
    val borderColor = when {
        row.needsAction -> MaterialTheme.colorScheme.error
        row.contentDuplicateOf != null -> MaterialTheme.colorScheme.outlineVariant
        else -> MaterialTheme.colorScheme.outlineVariant
    }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, borderColor),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(row.displayName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            Text("页数：${row.pageCount} 张" + if (row.chapterCount > 1) " · 包内 ${row.chapterCount} 话" else "", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val numberText = when {
                row.parsedNumber != null -> "识别话号：第${row.parsedNumber}话"
                row.parsedAmbiguous -> "识别话号：未识别（文件名中有多个不同话号）"
                else -> "识别话号：未识别"
            }
            Text(numberText, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            row.confidenceLabel?.let { label ->
                Text(
                    label,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (row.confidence == com.mancang.shelf.util.ChapterArchiveName.Confidence.PURE_NUMBER) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text("最终话名：${row.finalTitle.ifBlank { "（未命名）" }}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 2.dp))
            val conflict = row.conflict
            when {
                conflict != null -> {
                    Spacer(Modifier.height(4.dp))
                    Surface(color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(8.dp)) {
                            Text(
                                when (conflict.reason) {
                                    com.mancang.shelf.util.VacantChapterPlacement.ConflictReason.POSITION_EXISTS -> "第${conflict.number}话位置已存在"
                                    com.mancang.shelf.util.VacantChapterPlacement.ConflictReason.DUPLICATE_IN_BATCH -> "第${conflict.number}话位置重复"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                            Text(conflict.message, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onErrorContainer)
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { vm.removeItem(row.key) }) { Text("移除") }
                        if (!externalMode) {
                            TextButton(onClick = onReselect) { Text("重新选择压缩包") }
                            TextButton(onClick = { onUseBatchAppend(preview.targetComicId, preview.uris) }) { Text("改用批量追加", maxLines = 1) }
                        }
                    }
                }
                row.blockedReason != null -> {
                    Spacer(Modifier.height(4.dp))
                    Text(row.blockedReason, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { vm.removeItem(row.key) }) { Text("移除") }
                        if (!externalMode) {
                            TextButton(onClick = onReselect) { Text("重新选择压缩包") }
                            TextButton(onClick = { onUseBatchAppend(preview.targetComicId, preview.uris) }) { Text("改用批量追加", maxLines = 1) }
                        }
                    }
                }
                row.contentDuplicateOf != null -> {
                    Spacer(Modifier.height(4.dp))
                    Text("内容与现有章节「${row.contentDuplicateOf}」完全相同，将自动跳过", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                else -> {
                    Spacer(Modifier.height(4.dp))
                    val pos = if (row.unlocated) {
                        if (!row.targetHasNumberedChapter && row.parsedNumber != null) "目标作品没有可识别章节序号 → 未定位，按末尾追加并保留原名"
                        else "未定位 → 按末尾追加并保留原名"
                    } else {
                        "定位：空位插入到第${row.effectiveNumber}话位置（已有章节不改号、不顺延）"
                    }
                    Text(pos, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    row.finalIndex?.let { idx ->
                        Text("最终目录第 ${idx + 1} 位", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun DoneContent(result: com.mancang.shelf.data.ImportCommitResult, onOpenComic: (Long) -> Unit, onBack: () -> Unit, externalMode: Boolean = false) {
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("导入完成", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        Text(
            if (result.alreadyCommitted) "该任务此前已经提交过，无需重复写入" else "新增 ${result.newChapters} 话 · ${result.newPages} 张图片" + if (result.skippedDuplicates > 0) " · 跳过重复 ${result.skippedDuplicates} 话" else "",
            style = MaterialTheme.typography.bodyMedium,
        )
        result.notes.forEach { note ->
            Spacer(Modifier.height(6.dp))
            Text("· $note", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(20.dp))
        if (result.comicId > 0L) {
            Button(onClick = { onOpenComic(result.comicId) }, modifier = Modifier.fillMaxWidth()) { Text("查看作品") }
            Spacer(Modifier.height(8.dp))
        }
        OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text(if (externalMode) "返回来源" else "返回") }
    }
}

@Composable
private fun FailedContent(
    message: String,
    hasJob: Boolean,
    vm: OneClickImportViewModel,
    onReselect: () -> Unit,
    onBack: () -> Unit,
    externalMode: Boolean = false,
    onChangeTarget: (() -> Unit)? = null,
) {
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("导入未完成", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.error)
        Spacer(Modifier.height(8.dp))
        Text(message, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(20.dp))
        if (hasJob) {
            Button(onClick = { vm.continueActiveJob() }, modifier = Modifier.fillMaxWidth()) { Text("继续导入") }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = { vm.discardActiveJob() },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("丢弃任务") }
            Spacer(Modifier.height(8.dp))
        } else if (externalMode) {
            if (onChangeTarget != null) {
                OutlinedButton(onClick = onChangeTarget, modifier = Modifier.fillMaxWidth()) { Text("重新选择目标") }
                Spacer(Modifier.height(8.dp))
            }
        } else {
            OutlinedButton(onClick = onReselect, modifier = Modifier.fillMaxWidth()) { Text("重新选择压缩包") }
            Spacer(Modifier.height(8.dp))
        }
        TextButton(onClick = onBack) { Text(if (externalMode) "返回来源" else "返回") }
    }
}