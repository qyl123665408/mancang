package com.mancang.shelf.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.mancang.shelf.data.BackupManager
import com.mancang.shelf.data.ChapterCheck
import com.mancang.shelf.data.ImportJob
import com.mancang.shelf.data.ImportKind
import com.mancang.shelf.data.ScanPage
import com.mancang.shelf.data.ScanResult
import com.mancang.shelf.util.Format

/**
 * 批量导入预览与进度页（2.1）：
 *  - 扫描中 → 预览（书名 / 简介 / 封面候选 / 章节勾选改名排序 / 页排除与反转 / 查重标记 / 预计空间 / 校验阻止原因）
 *            → 暂存与提交进度 → 结果；
 *  - 新建时按书名查找候选作品：可「追加到该作品末尾」或「另建副本」；
 *  - 追加时标出：与现有内容完全相同（默认跳过并标明对应话名，可切换仍然导入）、同名不同内容（需改名或跳过）、章内重复图；
 *  - 漫藏备份 ZIP 引导去「数据管理 → 从备份恢复」；
 *  - 暂存 / 提交失败或暂停后任务保留，可「继续」或「丢弃」。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImportPreviewScreen(
    vm: ImportViewModel,
    repo: com.mancang.shelf.data.LibraryRepository,
    onBack: () -> Unit,
    onOpenComic: (Long) -> Unit,
    onOpenRestore: () -> Unit,
    title: String = "批量导入",
    externalMode: Boolean = false,
    /** 3.51：仅外部 V2/V3 预览页提供“更换目标作品”入口；扫描/暂存/提交/完成阶段不显示。 */
    onChangeTarget: (() -> Unit)? = null,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val stage = vm.stage

    BackHandler(enabled = externalMode || stage !is ImportViewModel.Stage.Working) {
        if (stage is ImportViewModel.Stage.Working) return@BackHandler
        if (externalMode && stage is ImportViewModel.Stage.Failed && stage.hasJob) return@BackHandler
        when (stage) {
            is ImportViewModel.Stage.Done -> { vm.resetToIdle(); onBack() }
            is ImportViewModel.Stage.Preview -> { vm.leavePreview(); onBack() }
            else -> { vm.resetToIdle(); onBack() }
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    if (stage !is ImportViewModel.Stage.Working && stage !is ImportViewModel.Stage.Done) {
                        IconButton(onClick = {
                            when (stage) {
                                is ImportViewModel.Stage.Preview -> { vm.leavePreview(); onBack() }
                                else -> { vm.resetToIdle(); onBack() }
                            }
                        }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            when (stage) {
                is ImportViewModel.Stage.Idle -> Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Text("请从「全部漫画」或作品详情重新选择要导入的文件夹 / ZIP / CBZ", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                is ImportViewModel.Stage.Scanning -> Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator()
                    Spacer(Modifier.height(14.dp))
                    Text(stage.sourceLabel, style = MaterialTheme.typography.bodyMedium)
                }
                is ImportViewModel.Stage.Preview -> PreviewBody(
                    stage.scan, vm, repo, onOpenRestore, onBack, externalMode,
                    onChangeTarget = onChangeTarget,
                )
                is ImportViewModel.Stage.Working -> WorkingBody(
                    stage,
                    onPause = if (externalMode) null else ({ vm.cancelWork(keepJob = true) }),
                    externalMode = externalMode,
                )
                is ImportViewModel.Stage.Failed -> FailedBody(stage, vm, onBack, externalMode, onChangeTarget = onChangeTarget)
                is ImportViewModel.Stage.Done -> DoneBody(stage, onBack = onBack, onOpenComic = {
                    vm.resetToIdle()
                    onOpenComic(it)
                }, externalMode = externalMode)
            }
        }
    }
}

@Composable
private fun WorkingBody(stage: ImportViewModel.Stage.Working, onPause: (() -> Unit)?, externalMode: Boolean = false) {
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(if (externalMode) "正在批量追加章节" else "正在导入", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(14.dp))
        if (stage.progress != null) {
            LinearProgressIndicator(progress = { stage.progress.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            Text("${(stage.progress * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        } else {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
        Spacer(Modifier.height(12.dp))
        Text(stage.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(20.dp))
        if (externalMode) {
            Text(
                "正在写入章节，请保持应用在前台；完成后会返回调用方。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Text(
                "导入完成前请不要退出应用。也可点下面「暂停」：已暂存的话会保留，之后可在「全部漫画」顶部横幅或「我的 → 数据管理」继续或丢弃。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (onPause != null) {
                Spacer(Modifier.height(12.dp))
                OutlinedButton(onClick = onPause) { Text("暂停并保留任务") }
            }
        }
    }
}

@Composable
private fun FailedBody(
    stage: ImportViewModel.Stage.Failed,
    vm: ImportViewModel,
    onBack: () -> Unit,
    externalMode: Boolean = false,
    onChangeTarget: (() -> Unit)? = null,
) {
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(if (externalMode) "追加未完成" else "导入未完成", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.error)
        Spacer(Modifier.height(10.dp))
        Text(stage.message, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(8.dp))
        if (stage.hasJob) {
            Text(
                if (externalMode) {
                    "任务已保存在本机，已暂存的章节不会重复写入；可以继续或丢弃任务后返回来源。"
                } else {
                    "任务已保存在本机，已导入到书库的章节不会重复写入；可以继续、丢弃或返回。"
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(18.dp))
        if (stage.hasJob) {
            Button(onClick = { vm.continueActiveJob() }) { Text("继续导入") }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    if (externalMode) vm.discardActiveJob(onDone = onBack)
                    else { vm.discardActiveJob(); onBack() }
                }) { Text(if (externalMode) "丢弃任务并返回" else "丢弃任务") }
                if (!externalMode) {
                    OutlinedButton(onClick = { vm.resetToIdle(); onBack() }) { Text("稍后再处理") }
                }
            }
        } else {
            if (externalMode && onChangeTarget != null) {
                OutlinedButton(onClick = onChangeTarget) { Text("重新选择目标") }
                Spacer(Modifier.height(8.dp))
            }
            Button(onClick = { vm.resetToIdle(); onBack() }) { Text(if (externalMode) "返回来源" else "返回重新选择") }
        }
    }
}

@Composable
private fun DoneBody(stage: ImportViewModel.Stage.Done, onBack: () -> Unit, onOpenComic: (Long) -> Unit, externalMode: Boolean = false) {
    val r = stage.result
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            when {
                r.alreadyCommitted -> "该任务此前已导入完成"
                externalMode -> "批量追加完成"
                else -> "导入完成"
            },
            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.height(12.dp))
        if (r.alreadyCommitted) {
            Text("已提交过的任务不会重复写入；可以返回查看作品。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    Text("新增 ${r.newChapters} 话 · ${r.newPages} 张图片", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    if (r.skippedDuplicates > 0) Text("跳过与现有内容完全相同的章节 ${r.skippedDuplicates} 话（不重复导入）", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (r.failedPages.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        Text("以下图片暂存失败，未导入：", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
                        r.failedPages.take(12).forEach { Text("· $it", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error) }
                        if (r.failedPages.size > 12) Text("… 等共 ${r.failedPages.size} 张", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                    }
                    if (r.notes.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        r.notes.forEach { Text("· $it", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
            }
        }
        Spacer(Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (r.comicId > 0L) Button(onClick = { onOpenComic(r.comicId) }) { Text("查看作品") }
            OutlinedButton(onClick = onBack) { Text(if (externalMode) "返回来源" else "返回") }
        }
    }
}

@Composable
private fun PreviewBody(
    scan: ScanResult,
    vm: ImportViewModel,
    repo: com.mancang.shelf.data.LibraryRepository,
    onOpenRestore: () -> Unit,
    onBack: () -> Unit,
    externalMode: Boolean = false,
    onChangeTarget: (() -> Unit)? = null,
) {
    // 致命错误：只显示原因与返回 / 重新选择
    if (scan.fatal != null) {
        Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                if (externalMode) "无法追加「${scan.sourceName}」" else "无法导入「${scan.sourceName}」",
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.error,
            )
            Spacer(Modifier.height(10.dp))
            Text(scan.fatal, style = MaterialTheme.typography.bodyMedium)
            if (scan.issues.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                scan.issues.take(12).forEach { Text("· $it", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            Spacer(Modifier.height(20.dp))
            if (externalMode && onChangeTarget != null) {
                OutlinedButton(onClick = onChangeTarget) { Text("重新选择目标") }
                Spacer(Modifier.height(8.dp))
            }
            Button(onClick = { vm.leavePreview(); onBack() }) { Text(if (externalMode) "返回来源" else "重新选择") }
        }
        return
    }
    // 漫藏备份 ZIP
    if (scan.isMancangBackup) {
        Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Text("这是「漫藏」的备份文件", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(10.dp))
            if (externalMode) {
                Text(
                    "「${scan.sourceName}」里包含漫藏的备份清单，不是可用于追加章节的漫画压缩包。请让发送方改为发送章节 ZIP / CBZ。",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(20.dp))
                Button(onClick = { vm.leavePreview(); onBack() }) { Text("返回来源") }
            } else {
                Text(
                    "「${scan.sourceName}」里包含漫藏的备份清单，不是漫画文件夹。请到「我的 → 数据管理 → 从备份恢复」恢复它，那里会先校验版本、重复项与空间再写入。",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(20.dp))
                Button(onClick = { vm.leavePreview(); onOpenRestore() }) { Text("前往从备份恢复") }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { vm.leavePreview(); onBack() }) { Text("取消") }
            }
        }
        return
    }
    val e = vm.editing
    if (e == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    val errors = vm.validate(e, scan)
    var expanded by remember { mutableStateOf<Int?>(null) }
    var placementDialog by remember { mutableStateOf<Int?>(null) }
    val placementPlan = if (e.isAppend) vm.placementPlan(e) else null
    val targetedCount = e.includedChapters.count { it.targetNumber != null }
    val autoTargetedCount = e.includedChapters.count { it.targetNumber != null && it.targetFromArchiveName }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 120.dp),
        ) {
            // ---------- 概要 ----------
            item(key = "summary") {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))) {
                    Column(Modifier.fillMaxWidth().padding(12.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                if (e.isAppend) "追加章节到《${e.targetTitle}》" else "新建漫画",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f),
                            )
                            if (externalMode && onChangeTarget != null) {
                                TextButton(onClick = onChangeTarget) { Text("更换目标作品", maxLines = 1) }
                            }
                        }
                        Text(
                            "来源：${if (scan.kind == ImportKind.ZIP) "压缩包" else "文件夹"}「${scan.sourceName}」 · 识别 ${e.chapters.size} 话（已勾选 ${e.includedChapters.size} 话）",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (e.isAppend) {
                            Text(
                                when {
                                    e.placementStrict && autoTargetedCount > 0 ->
                                        "已根据压缩包文件名识别 $autoTargetedCount 话并安排位置，可逐话修改；已有章节序号不会自动改变，重复话号会阻止导入。"
                                    e.placementStrict && targetedCount > 0 ->
                                        "已为 $targetedCount 话设置插入位置，可逐话修改；已有章节序号不会自动改变，重复话号会阻止导入。"
                                    e.placementStrict ->
                                        "可逐话点「设置第几话」指定插入位置；已有章节序号不会自动改变，重复话号会阻止导入。未设置的仍追加到末尾。"
                                    targetedCount > 0 ->
                                        "已为 $targetedCount 话设置插入位置：原有带编号章节按下方预览顺延，确认后生效；原书架关系保持不变。"
                                    else ->
                                        "可逐话点「设置第几话」指定插入位置；未设置的仍追加到作品末尾，原书架关系保持不变。"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
            }
            if (e.issues.isNotEmpty()) {
                item(key = "scan-issues") {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.5f)), modifier = Modifier.padding(vertical = 4.dp)) {
                        Column(Modifier.fillMaxWidth().padding(12.dp)) {
                            Text("扫描提示（${e.issues.size}）", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                            e.issues.forEach { Text("· $it", style = MaterialTheme.typography.labelSmall) }
                        }
                    }
                }
            }

            // ---------- 标题候选（新建时） ----------
            if (!e.isAppend && e.titleCandidates.isNotEmpty()) {
                item(key = "candidates") {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f)), modifier = Modifier.padding(vertical = 4.dp)) {
                        Column(Modifier.fillMaxWidth().padding(12.dp)) {
                            Text("已有标题相近的作品", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text("请先选择：把这次导入的章节追加到现有作品末尾，或另建一部新作品（不会覆盖现有作品）。", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            e.titleCandidates.forEach { c ->
                                val key = "append:${c.comic.id}"
                                Row(
                                    Modifier.fillMaxWidth().clickable { vm.setTitleDecision(key) }.padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    RadioButton(selected = e.titleDecision == key, onClick = { vm.setTitleDecision(key) })
                                    Column(Modifier.weight(1f)) {
                                        Text("追加到《${c.comic.title}》末尾", style = MaterialTheme.typography.bodyMedium)
                                        Text("现有 ${c.chapterCount} 话" + if (c.exact) " · 标题完全相同" else "", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                            Row(
                                Modifier.fillMaxWidth().clickable { vm.setTitleDecision("copy") }.padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(selected = e.titleDecision == "copy", onClick = { vm.setTitleDecision("copy") })
                                Text("另建新作品《${e.title.trim().ifBlank { "未命名" }}》", style = MaterialTheme.typography.bodyMedium)
                            }
                            if (e.titleDecision.isEmpty()) {
                                Text("尚未选择：不选择无法开始导入", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }

            // ---------- 新作品信息 ----------
            if (!e.isAppend) {
                item(key = "meta") {
                    Column(Modifier.padding(top = 6.dp)) {
                        OutlinedTextField(
                            value = e.title,
                            onValueChange = { vm.setTitle(it) },
                            label = { Text("漫画名称（来自文件夹名，可修改）") },
                            singleLine = true,
                            isError = e.title.trim().isEmpty(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(6.dp))
                        OutlinedTextField(
                            value = e.description,
                            onValueChange = { vm.setDescription(it) },
                            label = { Text("简介（来自 简介.txt，可修改，可留空）") },
                            minLines = 2,
                            maxLines = 6,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("同时加入我的书架", style = MaterialTheme.typography.bodyMedium)
                                Text("不勾选则只进入「全部漫画」", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(checked = e.shelfCopy, onCheckedChange = { vm.setShelfCopy(it) })
                        }
                    }
                }
                if (e.coverCandidates.isNotEmpty() || e.detailCandidates.isNotEmpty()) {
                    item(key = "covers") {
                        Column(Modifier.padding(top = 8.dp)) {
                            if (e.coverCandidates.isNotEmpty()) {
                                Text("书架封面（3:4，来自根目录封面 / cover 候选，单选）", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                                Spacer(Modifier.height(4.dp))
                                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    CandidateChip(label = "不使用", page = null, kind = scan.kind, selected = e.coverChoice < 0, onClick = { vm.setCoverChoice(-1) })
                                    e.coverCandidates.forEachIndexed { i, p ->
                                        CandidateChip(label = p.name, page = p, kind = scan.kind, selected = e.coverChoice == i, onClick = { vm.setCoverChoice(i) })
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                            }
                            if (e.detailCandidates.isNotEmpty()) {
                                Text("详情大图（5:4，来自根目录详情图 / detail 候选，单选）", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                                Spacer(Modifier.height(4.dp))
                                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    CandidateChip(label = "不使用", page = null, kind = scan.kind, selected = e.detailChoice < 0, onClick = { vm.setDetailChoice(-1) })
                                    e.detailCandidates.forEachIndexed { i, p ->
                                        CandidateChip(label = p.name, page = p, kind = scan.kind, selected = e.detailChoice == i, onClick = { vm.setDetailChoice(i) })
                                    }
                                }
                            }
                            Text("封面候选也可在导入后通过「编辑漫画 / 设置章节封面」调整。", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                        }
                    }
                }
            }

            // ---------- 章节列表 ----------
            item(key = "chapters-title") {
                Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("章节（${e.includedChapters.size} / ${e.chapters.size} 已勾选）", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Text(
                        when {
                            e.isAppend && e.placementStrict && autoTargetedCount > 0 -> "已按文件名识别位置，可逐话修改"
                            e.isAppend && e.placementStrict -> "可逐话设置位置"
                            e.isAppend -> "可逐话设置第几话位置"
                            else -> "顺序即导入后的章节顺序"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            itemsIndexed(e.chapters, key = { i, c -> "ch-$i-${c.sourceIndex}" }) { index, c ->
                ChapterEditCard(
                    index = index,
                    c = c,
                    isAppend = e.isAppend,
                    strictPlacement = e.placementStrict,
                    targetConflict = if (e.isAppend) vm.targetConflictMessage(e, index, c.targetNumber) else null,
                    expanded = expanded == index,
                    onToggleExpand = { expanded = if (expanded == index) null else index },
                    onEditPlacement = { placementDialog = index },
                    vm = vm,
                )
            }
            if (e.isAppend && placementPlan != null && placementPlan.hasTarget) {
                item(key = "placement-preview") {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)),
                        modifier = Modifier.padding(vertical = 6.dp),
                    ) {
                        Column(Modifier.fillMaxWidth().padding(12.dp)) {
                            Text("插入位置结果预览", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                            placementPlan.newPlacements
                                .filter { it.targetNumber != null }
                                .forEach { p ->
                                    Text(
                                        if (p.finalIndex >= 0) {
                                            "· 新「${p.title.ifBlank { "未命名章节" }}」→ 第${p.targetNumber}话（确认后位于目录第 ${p.finalIndex + 1} 位）"
                                        } else {
                                            "· 新「${p.title.ifBlank { "未命名章节" }}」→ 第${p.targetNumber}话（位置冲突，修正后才能导入）"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (p.finalIndex >= 0) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.error,
                                    )
                                }
                            if (e.placementStrict) {
                                Text(
                                    "· 已有章节序号保持不变；不会自动顺延或覆盖已有章节。",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                            } else {
                                val shifts = placementPlan.existingRenumbers
                                if (shifts.isEmpty()) {
                                    Text("· 已有章节序号无需调整", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
                                } else {
                                    Text("· 已有章节顺延（${shifts.size} 话）：", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
                                    val shown = shifts.take(8).joinToString("；") { "「${it.oldTitle}」→「${it.newTitle}」" }
                                    Text(
                                        "  $shown" + if (shifts.size > 8) " 等共 ${shifts.size} 话" else "",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // ---------- 空间与校验 ----------
            item(key = "space") {
                Column(Modifier.padding(top = 12.dp)) {
                    val total = e.totalWriteBytes
                    Text("预计占用", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        "图片原图 ${BackupManager.formatBytes(e.estimatedBytes)} + 封面候选 ${BackupManager.formatBytes(e.coverPageBytes)} + 缩略图与封面估算 ≈ ${BackupManager.formatBytes(total)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        "设备可用空间 ${BackupManager.formatBytes(e.freeBytes)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (e.hasSpace) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                    )
                    if (!e.hasSpace) {
                        Text("空间不足，请先清理或减少勾选的章节。", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                    }
                }
            }
            if (errors.isNotEmpty()) {
                item(key = "errors") {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer), modifier = Modifier.padding(top = 8.dp)) {
                        Column(Modifier.fillMaxWidth().padding(12.dp)) {
                            Text("开始导入前需要先处理以下问题：", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onErrorContainer)
                            errors.forEach { Text("· $it", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onErrorContainer) }
                        }
                    }
                }
            }
        }

        // 底部「开始导入」栏
        Surface(
            tonalElevation = 3.dp,
            shadowElevation = 8.dp,
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Row(
                Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(onClick = { vm.leavePreview(); onBack() }, modifier = Modifier.weight(1f)) { Text("取消", maxLines = 1) }
                Button(
                    onClick = {
                        // 新建模式下选择了「追加到候选作品末尾」：切换为追加模式后开始
                        val decision = e.titleDecision
                        if (!e.isAppend && decision.startsWith("append:")) {
                            val targetId = decision.removePrefix("append:").toLongOrNull() ?: -1L
                            val target = e.titleCandidates.firstOrNull { it.comic.id == targetId }
                            if (target != null) {
                                // 目标作品作为追加对象：复用 updateEditing 不可改 mode，这里直接重建编辑状态
                                vm.retargetAppend(targetId, target.comic.title)
                            }
                        }
                        vm.startImport()
                    },
                    enabled = errors.isEmpty(),
                    modifier = Modifier.weight(2f),
                ) { Text("开始导入（${e.includedChapters.sumOf { it.effectiveCount }} 张）", maxLines = 1) }
            }
        }
    }
    placementDialog?.let { dlgIndex ->
        val chapter = e.chapters.getOrNull(dlgIndex)
        if (chapter != null) {
            PlacementDialog(
                chapter = chapter,
                targetTitle = e.targetTitle,
                strictPlacement = e.placementStrict,
                validateTarget = { proposed -> vm.targetConflictMessage(e, dlgIndex, proposed) },
                onDismiss = { placementDialog = null },
                onConfirm = { number ->
                    vm.setChapterTarget(dlgIndex, number)
                    placementDialog = null
                },
            )
        }
    }
}

@Composable
private fun PlacementDialog(
    chapter: EditableChapter,
    targetTitle: String,
    strictPlacement: Boolean,
    validateTarget: (Long?) -> String?,
    onDismiss: () -> Unit,
    onConfirm: (Long?) -> Unit,
) {
    var input by remember(chapter.sourceIndex, chapter.targetNumber) {
        mutableStateOf(chapter.targetNumber?.toString().orEmpty())
    }
    var error by remember(chapter.sourceIndex) { mutableStateOf<String?>(null) }
    val trimmed = input.trim()
    val parsed = trimmed.toLongOrNull()
    val rangeOk = parsed != null && parsed in 1L..999_999L
    val conflict = if (!strictPlacement || trimmed.isEmpty() || !rangeOk) null else validateTarget(parsed)
    val displayedError = error ?: conflict ?: if (trimmed.isNotEmpty() && !rangeOk) "请输入 1～999999 之间的章节序号" else null
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("设置插入位置") },
        text = {
            Column {
                Text(
                    "把《${targetTitle}》的「${chapter.name.ifBlank { "未命名章节" }}」放到第几话位置？",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = input,
                    onValueChange = { raw ->
                        input = raw.filter { it.isDigit() }.take(6)
                        error = null
                    },
                    label = { Text("第几话（留空 = 追加到末尾）") },
                    singleLine = true,
                    isError = displayedError != null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    supportingText = {
                        Text(
                            displayedError ?: when {
                                trimmed.isEmpty() -> "追加到作品末尾，不改变已有章节序号"
                                strictPlacement -> "不会更改任何已有章节序号；话名开头会同步改为「第${trimmed}话」"
                                else -> "原第${trimmed}话及之后的带编号章节会依次顺延 1 话；话名开头也会改为「第${trimmed}话」"
                            },
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    "目录中没有编号的「序章 / 番外」等章节保持原名和相对位置不变。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val raw = input.trim()
                if (raw.isEmpty()) {
                    onConfirm(null)
                } else {
                    val n = raw.toLongOrNull()
                    if (n == null || n <= 0L || n > 999_999L) {
                        error = "请输入 1～999999 之间的章节序号"
                    } else if (strictPlacement && validateTarget(n) != null) {
                        error = validateTarget(n)
                    } else {
                        onConfirm(n)
                    }
                }
            }) { Text("确定") }
        },
        dismissButton = {
            Row {
                if (chapter.targetNumber != null) {
                    TextButton(onClick = { onConfirm(null) }) { Text("改回末尾追加") }
                }
                TextButton(onClick = onDismiss) { Text("取消") }
            }
        },
    )
}

@Composable
private fun CandidateChip(label: String, page: ScanPage?, kind: ImportKind, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Column(
        Modifier.width(78.dp).clip(shape).clickable(onClick = onClick).padding(2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(0.75f).clip(shape)
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .border(if (selected) 2.5.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, shape),
            contentAlignment = Alignment.Center,
        ) {
            if (page == null) {
                Text("无", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                // FOLDER 候选直接读文档 Uri；ZIP / CBZ 候选显示扫描时解出的本地预览文件；都没有时才显示占位图标
                val model: Any? = when {
                    page.previewPath != null -> java.io.File(page.previewPath)
                    kind == ImportKind.FOLDER -> Uri.parse(page.sourceId)
                    else -> null
                }
                if (model != null) {
                    AsyncImage(
                        model = ImageRequest.Builder(LocalContext.current).data(model).crossfade(true).build(),
                        contentDescription = label,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().clip(shape),
                    )
                } else {
                    Text("🖼", style = MaterialTheme.typography.titleMedium)
                }
            }
        }
        Spacer(Modifier.height(2.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ChapterEditCard(
    index: Int,
    c: EditableChapter,
    isAppend: Boolean,
    strictPlacement: Boolean,
    targetConflict: String?,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onEditPlacement: () -> Unit,
    vm: ImportViewModel,
) {
    val valid = c.effectiveCount
    val total = c.pages.size
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = c.included, onCheckedChange = { vm.setChapterIncluded(index, it) })
                OutlinedTextField(
                    value = c.name,
                    onValueChange = { vm.renameChapter(index, it) },
                    singleLine = true,
                    enabled = c.included,
                    textStyle = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { vm.moveChapter(index, -1) }, enabled = index > 0 && c.targetNumber == null, contentPadding = PaddingValues(horizontal = 4.dp)) { Text("↑") }
                TextButton(onClick = { vm.moveChapter(index, 1) }, enabled = c.targetNumber == null, contentPadding = PaddingValues(horizontal = 4.dp)) { Text("↓") }
                IconButton(onClick = { vm.removeChapter(index) }, enabled = c.included) { Icon(Icons.Default.Close, "移出本次导入", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            Text(
                "有效 $valid / 共 $total 张" + if (!c.reversed) " · 顺序：原顺序" else " · 顺序：已反转" + (if (c.loose) " · 根目录散图（待确认）" else ""),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 12.dp),
            )
            if (c.loose && !c.included) {
                Text("· 根目录的散图被单列为一话：确认要作为正文请勾选左侧复选框，否则保持不勾选即忽略", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.tertiary, modifier = Modifier.padding(start = 12.dp))
            }
            if (isAppend) {
                val target = c.targetNumber
                Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        when {
                            target == null -> "插入位置：末尾追加"
                            strictPlacement && c.targetFromArchiveName -> "插入位置：第${target}话（由压缩包文件名识别，可修改）"
                            strictPlacement -> "插入位置：第${target}话（不会改动已有章节序号）"
                            else -> "插入位置：第${target}话（确认后按指定序号插入，已有章节按预览顺延）"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = when {
                            targetConflict != null -> MaterialTheme.colorScheme.error
                            target != null -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onEditPlacement, enabled = c.included, contentPadding = PaddingValues(horizontal = 4.dp)) {
                        Text(if (target == null) "设置第几话" else "改位置", fontSize = 12.sp)
                    }
                }
                if (targetConflict != null) {
                    Text(
                        "⚠ $targetConflict",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(start = 12.dp, top = 2.dp),
                    )
                }
            }
            c.issues.forEach { Text("· $it", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(start = 12.dp)) }
            // 追加模式查重标记
            val chk = c.check
            if (isAppend && chk != null) {
                if (chk.contentDuplicateOf != null) {
                    Row(Modifier.padding(start = 12.dp, top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "与现有「${chk.contentDuplicateOf}」内容完全相同：" + if (c.forceImport) "仍然导入" else "导入时跳过（不重复写入）",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (c.forceImport) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { vm.toggleForceImport(index) }, contentPadding = PaddingValues(horizontal = 4.dp)) {
                            Text(if (c.forceImport) "改回跳过" else "仍然导入", fontSize = 12.sp)
                        }
                    }
                }
                if (chk.sameNameConflict) {
                    val stillConflict = c.name.trim() == chk.existingSameName
                    Text(
                        if (stillConflict) "⚠ 与现有章节「${chk.existingSameName}」同名但内容不同：请改名或取消勾选"
                        else "已改名：不再与现有「${chk.existingSameName}」冲突",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (stillConflict) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 12.dp, top = 2.dp),
                    )
                }
                if (chk.duplicatePages.isNotEmpty()) {
                    val desc = chk.duplicatePages.entries.sortedBy { it.key }.joinToString("；") { (i, prev) -> "第 ${i + 1} 张与第 ${prev + 1} 张内容相同" }
                    Text("本章内重复：$desc（保留原位置）", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.tertiary, modifier = Modifier.padding(start = 12.dp, top = 2.dp))
                }
            }
            Row(Modifier.padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onToggleExpand, contentPadding = PaddingValues(horizontal = 6.dp)) {
                    Text(if (expanded) "收起图片 ▲" else "查看 / 排除图片（$total 张）▼", style = MaterialTheme.typography.labelSmall)
                }
            }
            if (expanded) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 8.dp)) {
                    TextButton(onClick = { vm.reverseChapter(index) }, enabled = total > 1) { Text("反转本话顺序", style = MaterialTheme.typography.labelSmall) }
                    TextButton(onClick = { c.pages.indices.forEach { if (it !in c.includedPages) vm.togglePage(index, it) } }) { Text("全选有效图", style = MaterialTheme.typography.labelSmall) }
                }
                val order = if (c.reversed) c.pages.indices.reversed() else c.pages.indices.toList()
                order.forEach { pi ->
                    val p = c.pages[pi]
                    Row(
                        Modifier.fillMaxWidth().padding(start = 8.dp, end = 4.dp, top = 1.dp, bottom = 1.dp).clickable(enabled = p.valid) { vm.togglePage(index, pi) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = pi in c.includedPages, enabled = p.valid, onCheckedChange = { vm.togglePage(index, pi) })
                        Text(
                            "${pi + 1}. ${p.name}",
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            (if (p.size > 0) Format.bytes(p.size) else "") + (if (p.width > 0 && p.height > 0) " · ${p.width}×${p.height}" else "") + (if (!p.valid) " · ${p.error ?: "无法读取"}" else ""),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (p.valid) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
            }
        }
    }
}
