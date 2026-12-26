package com.mancang.shelf.ui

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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Menu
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.mancang.shelf.data.AppMode
import com.mancang.shelf.data.ChapterEntity
import com.mancang.shelf.data.ExternalImportContract
import com.mancang.shelf.data.ExternalPage
import com.mancang.shelf.data.ImageStore
import com.mancang.shelf.data.UserPreferences
import com.mancang.shelf.util.ChapterNumbering
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import java.io.File

/**
 * 3.0 单话导入确认页（系统分享 / 打开方式 / V1 / 应用内插入共用）：
 * 收到文件 → 作者模式门禁 → 接收预检 → 确认（排序/排除/去向/选书/插入位置/章节序号/副标题/改号/查重）→ 提交 → 结果。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExternalImportScreen(
    vm: ExternalImportViewModel,
    imageStore: ImageStore,
    prefs: UserPreferences,
    isInternal: Boolean = false,
    onViewComic: (ImportSuccessSummary) -> Unit,
    onFinishSuccess: () -> Unit,
    onInternalFinished: () -> Unit = {},
) {
    val mode by prefs.mode.collectAsStateWithLifecycle()
    val stage = vm.stage
    val context = LocalContext.current

    if (isInternal) {
        LaunchedEffect(vm.finishRequest) {
            if (vm.finishRequest != null) {
                vm.onResultConsumed()
                onInternalFinished()
            }
        }
    }

    BackHandler(enabled = stage !is ExternalImportViewModel.Stage.Committing) {
        when (stage) {
            is ExternalImportViewModel.Stage.Success -> vm.finishSuccess()
            else -> vm.cancelByUser()
        }
    }

    if (mode != AppMode.AUTHOR && (stage is ExternalImportViewModel.Stage.ModeGate || stage is ExternalImportViewModel.Stage.Confirm)) {
        ModeGateBody(
            fileCount = if (stage is ExternalImportViewModel.Stage.ModeGate) (stage as ExternalImportViewModel.Stage.ModeGate).fileCount else vm.pages.size,
            onCancel = { vm.cancelByUser() },
            onSwitch = { vm.switchToAuthorAndContinue() },
        )
        return
    }

    when (stage) {
        is ExternalImportViewModel.Stage.Idle -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("没有正在进行的导入", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        is ExternalImportViewModel.Stage.ModeGate -> ModeGateBody(
            fileCount = stage.fileCount,
            onCancel = { vm.cancelFromModeGate() },
            onSwitch = { vm.switchToAuthorAndContinue() },
        )
        is ExternalImportViewModel.Stage.Processing -> ProcessingBody(stage.message, stage.done, stage.total, onCancel = { vm.cancelByUser() })
        is ExternalImportViewModel.Stage.Error -> ErrorBody(stage, onClose = { vm.closeError() })
        is ExternalImportViewModel.Stage.Committing -> CommittingBody(stage)
        is ExternalImportViewModel.Stage.Success -> SuccessBody(
            summary = stage.summary,
            onView = { onViewComic(stage.summary) },
            onBack = { onFinishSuccess() },
        )
        is ExternalImportViewModel.Stage.Confirm -> ConfirmBody(
            vm = vm,
            imageStore = imageStore,
            isInternal = isInternal || vm.requestEntry == ExternalImportContract.EntryKind.INTERNAL,
            onViewComic = onViewComic,
            onFinishSuccess = onFinishSuccess,
            onInternalFinished = onInternalFinished,
        )
    }
}

@Composable
private fun ModeGateBody(fileCount: Int, onCancel: () -> Unit, onSwitch: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("收到 $fileCount 个文件", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(10.dp))
        Text("导入漫画需要作者模式。当前为读者模式，未读取文件内容或书库。", style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(24.dp))
        Button(onClick = onSwitch, modifier = Modifier.fillMaxWidth()) { Text("切换到作者模式并继续") }
        Spacer(Modifier.height(10.dp))
        OutlinedButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) { Text("取消") }
    }
}

@Composable
private fun ProcessingBody(message: String, done: Int, total: Int, onCancel: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("正在准备导入", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(16.dp))
        if (total > 0) {
            LinearProgressIndicator(progress = { (done.toFloat() / total).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
        } else {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
        Spacer(Modifier.height(12.dp))
        Text(message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(20.dp))
        OutlinedButton(onClick = onCancel) { Text("取消并清理本次暂存") }
    }
}

@Composable
private fun CommittingBody(stage: ExternalImportViewModel.Stage.Committing) {
    Column(
        Modifier.fillMaxSize().padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("正在保存", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(14.dp))
        if (stage.progress != null) {
            LinearProgressIndicator(progress = { stage.progress.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
        } else {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
        Spacer(Modifier.height(12.dp))
        Text(stage.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(10.dp))
        Text("提交中，请勿关闭或重复点击。", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ErrorBody(stage: ExternalImportViewModel.Stage.Error, onClose: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("无法导入", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.error)
        Spacer(Modifier.height(12.dp))
        Text(stage.message, style = MaterialTheme.typography.bodyMedium)
        if (stage.details.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            stage.details.take(12).forEach { Text("· $it", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        if (stage.status == ExternalImportContract.STATUS_PERMISSION_DENIED) {
            Spacer(Modifier.height(10.dp))
            Text("请回到来源应用或文件管理器，重新选择文件并分享给漫藏。", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(24.dp))
        Button(onClick = onClose) { Text("关闭") }
    }
}

@Composable
private fun SuccessBody(summary: ImportSuccessSummary, onView: () -> Unit, onBack: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(if (summary.newComic) "已新建漫画并导入一话" else "已新增一话", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(16.dp))
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.fillMaxWidth().padding(18.dp)) {
                Text("最终书名：${summary.comicTitle}", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(6.dp))
                Text("最终话名：${summary.chapterTitle}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                Text("实际写入：${summary.pageCount} 张图片", style = MaterialTheme.typography.bodyMedium)
            }
        }
        Spacer(Modifier.height(22.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(onClick = onView) { Text("查看新增章节") }
            OutlinedButton(onClick = onBack) { Text("返回来源") }
        }
    }
}

private fun stylePrefix(style: ChapterNumbering.TextStyle, number: Long?): String {
    if (number == null) return "不可用"
    return "第${ChapterNumbering.formatNumber(style, number)}${style.unit}"
}

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun ConfirmBody(
    vm: ExternalImportViewModel,
    imageStore: ImageStore,
    isInternal: Boolean,
    onViewComic: (ImportSuccessSummary) -> Unit,
    onFinishSuccess: () -> Unit,
    onInternalFinished: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val numberFocus = remember { FocusRequester() }
    var showPagesDialog by remember { mutableStateOf(false) }
    var showRenumberDialog by remember { mutableStateOf(false) }
    var previewPage by remember { mutableStateOf<ExternalPage?>(null) }
    var positionQuery by remember { mutableStateOf("") }

    val errors = vm.confirmErrors()
    val allPages = vm.orderedAllPages()
    val included = vm.includedOrderedPages()
    val style = vm.currentStyle()
    val range = vm.currentRange()
    val chosen = vm.currentChosenNumber()
    val finalTitle = vm.currentFinalTitle()
    val dupOf = vm.currentDuplicateOf()
    val invalidCount = vm.pages.count { !it.valid }
    val dest = vm.destination

    // 点「▼」展开后聚焦数字输入框并弹出数字键盘；收起时隐藏键盘，数值仍由 VM 保留
    LaunchedEffect(vm.chapterNumberExpanded) {
        if (vm.chapterNumberExpanded) {
            delay(120)
            runCatching { numberFocus.requestFocus() }
            keyboardController?.show()
        } else {
            keyboardController?.hide()
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("导入一话", fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = { vm.cancelByUser() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") }
                },
                actions = {
                    TextButton(onClick = { vm.cancelByUser() }) { Text("取消") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 140.dp),
            ) {
                // ---------- 收到的文件与缩略图 ----------
                item(key = "received") {
                    Column {
                        Text(
                            if (vm.sourceIsZip) "已收到 1 个压缩包（本次仅新增一话）" else "已收到 ${vm.pages.size} 张图片",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            if (vm.sourceIsZip) "按压缩包内完整相对路径自然排序，可调整、排除或点开大图核对" else "顺序按发送方提供（相册实际发送顺序可能与点选顺序不同，请核对序号）",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            allPages.forEachIndexed { idx, p ->
                                val excluded = !p.valid || p.id !in vm.includedIds
                                Column(
                                    Modifier.width(74.dp).clickable { previewPage = p },
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Box(
                                        Modifier.fillMaxWidth().aspectRatio(0.75f)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(MaterialTheme.colorScheme.surfaceVariant)
                                            .border(
                                                if (!excluded) 1.5.dp else 1.dp,
                                                if (!excluded) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                                RoundedCornerShape(8.dp),
                                            ),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (p.valid && p.thumbPath != null) {
                                            AsyncImage(
                                                model = ImageRequest.Builder(context).data(File(p.thumbPath)).crossfade(true).build(),
                                                contentDescription = p.displayName,
                                                contentScale = ContentScale.Crop,
                                                alpha = if (excluded) 0.35f else 1f,
                                                modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp)),
                                            )
                                        } else {
                                            Text("坏", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                                        }
                                        Text(
                                            "%02d".format(idx + 1),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White,
                                            modifier = Modifier.align(Alignment.TopStart)
                                                .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(topStart = 8.dp, bottomEnd = 6.dp))
                                                .padding(horizontal = 4.dp, vertical = 1.dp),
                                        )
                                    }
                                    Text(
                                        p.displayName,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        color = if (excluded) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = { showPagesDialog = true }, contentPadding = PaddingValues(horizontal = 6.dp)) {
                                Text("查看全部 / 调整顺序（${allPages.size}）", style = MaterialTheme.typography.labelMedium)
                            }
                            Spacer(Modifier.weight(1f))
                            TextButton(onClick = { vm.sortByFileName() }, contentPadding = PaddingValues(horizontal = 6.dp)) { Text("按文件名排序", style = MaterialTheme.typography.labelMedium) }
                            TextButton(onClick = { vm.reverseOrder() }, contentPadding = PaddingValues(horizontal = 6.dp)) { Text("倒序", style = MaterialTheme.typography.labelMedium) }
                            TextButton(onClick = { vm.restoreOriginalOrder() }, contentPadding = PaddingValues(horizontal = 6.dp)) { Text("恢复原序", style = MaterialTheme.typography.labelMedium) }
                        }
                        if (invalidCount > 0 && !vm.skipInvalidConfirmed) {
                            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer), modifier = Modifier.padding(top = 6.dp)) {
                                Column(Modifier.fillMaxWidth().padding(12.dp)) {
                                    Text("有 $invalidCount 张图片损坏或格式不支持，未计入导入：", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onErrorContainer)
                                    vm.pages.filter { !it.valid }.take(8).forEach {
                                        Text("· ${it.displayName}：${it.error ?: "无法读取"}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onErrorContainer)
                                    }
                                    Spacer(Modifier.height(6.dp))
                                    Button(onClick = { vm.confirmSkipInvalid() }) { Text("跳过这几张，继续导入其余 ${included.size} 张") }
                                }
                            }
                        } else if (invalidCount > 0) {
                            Text("已确认跳过 $invalidCount 张无法读取的图片。", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.tertiary)
                        }
                        if (vm.warnings.isNotEmpty()) {
                            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.5f)), modifier = Modifier.padding(top = 6.dp)) {
                                Column(Modifier.fillMaxWidth().padding(10.dp)) {
                                    vm.warnings.forEach { Text("· $it", style = MaterialTheme.typography.labelSmall) }
                                }
                            }
                        }
                    }
                }

                // ---------- 去向 ----------
                item(key = "destination") {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), modifier = Modifier.padding(top = 10.dp)) {
                        Column(Modifier.fillMaxWidth().padding(12.dp)) {
                            if (!isInternal) {
                                Text("导入到哪里？", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Row(
                                    Modifier.fillMaxWidth().clickable { vm.chooseDestination(ExternalImportViewModel.Destination.NEW) }.padding(vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    RadioButton(selected = dest == ExternalImportViewModel.Destination.NEW, onClick = { vm.chooseDestination(ExternalImportViewModel.Destination.NEW) })
                                    Text("新建漫画并创建一话", style = MaterialTheme.typography.bodyMedium)
                                }
                                Row(
                                    Modifier.fillMaxWidth().clickable { vm.chooseDestination(ExternalImportViewModel.Destination.EXISTING) }.padding(vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    RadioButton(selected = dest == ExternalImportViewModel.Destination.EXISTING, onClick = { vm.chooseDestination(ExternalImportViewModel.Destination.EXISTING) })
                                    Text("给已有漫画新增一话", style = MaterialTheme.typography.bodyMedium)
                                }
                            } else {
                                Text("给已有漫画新增一话", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            }

                            if (dest == ExternalImportViewModel.Destination.NEW) {
                                Spacer(Modifier.height(8.dp))
                                OutlinedTextField(
                                    value = vm.newBookTitle,
                                    onValueChange = { vm.updateNewBookTitle(it) },
                                    label = { Text("漫画名称") },
                                    singleLine = true,
                                    isError = vm.newBookTitle.trim().isEmpty(),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                if (vm.preparedCoverPath != null || vm.preparedDetailPath != null) {
                                    Spacer(Modifier.height(8.dp))
                                    Surface(
                                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                                        shape = RoundedCornerShape(10.dp),
                                    ) {
                                        Column(Modifier.fillMaxWidth().padding(10.dp)) {
                                            Text("随新书一起保存的自定义图片", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                                            Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                                vm.preparedCoverPath?.let { path ->
                                                    Column {
                                                        CoverImage(File(path), Modifier.width(58.dp).aspectRatio(0.75f))
                                                        Text("书架封面（原图比例）", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                    }
                                                }
                                                vm.preparedDetailPath?.let { path ->
                                                    Column {
                                                        CoverImage(File(path), Modifier.width(96.dp).aspectRatio(1.25f))
                                                        Text("详情图（原图比例）", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                                val same = vm.sameTitleCandidates()
                                if (same.isNotEmpty()) {
                                    Spacer(Modifier.height(8.dp))
                                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f))) {
                                        Column(Modifier.fillMaxWidth().padding(10.dp)) {
                                            Text("已有同名漫画《${same.first().card.comic.title}》", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                                            Text("请明确选择：改为给已有漫画新增一话，或继续新建同名漫画（避免误建副本）。", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            same.take(4).forEach { opt ->
                                                Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                                    CoverImage(coverFileFor(opt.card.comic, opt.card.firstPageFile, imageStore), Modifier.width(34.dp).aspectRatio(0.75f))
                                                    Spacer(Modifier.width(8.dp))
                                                    Column(Modifier.weight(1f)) {
                                                        Text(opt.card.comic.title, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                        Text("已有 ${opt.card.chapterCount} 话 · 最近：${opt.latestTitle}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                    }
                                                    TextButton(onClick = { vm.chooseSameTitleExisting(opt.card.comic.id) }) { Text("改为给已有漫画新增一话", fontSize = 11.sp) }
                                                }
                                            }
                                            Row(Modifier.fillMaxWidth().clickable { vm.chooseNewDuplicate() }.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                                RadioButton(selected = vm.sameTitleDecision == "new_duplicate", onClick = { vm.chooseNewDuplicate() })
                                                Text("继续新建同名漫画", style = MaterialTheme.typography.bodyMedium)
                                            }
                                            if (vm.sameTitleDecision == null) {
                                                Text("尚未选择：不选择无法确认", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                                            }
                                        }
                                    }
                                }
                                Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text("同时加入我的书架", style = MaterialTheme.typography.bodyMedium)
                                        Text("不勾选则只进入「全部漫画」；封面沿用现有回退规则", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Switch(checked = vm.shelfCopy, onCheckedChange = { vm.updateShelfCopy(it) })
                                }
                            }

                            if (dest == ExternalImportViewModel.Destination.EXISTING) {
                                Spacer(Modifier.height(8.dp))
                                if (vm.preparedCoverPath != null || vm.preparedDetailPath != null) {
                                    Text(
                                        "本次携带的封面 / 详情图只会在「新建漫画」时写入；给已有作品补设封面或详情图请使用外部 V4 接口。",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(bottom = 6.dp),
                                    )
                                }
                                if (!isInternal) {
                                    OutlinedTextField(
                                        value = vm.bookQuery,
                                        onValueChange = { vm.updateBookQuery(it) },
                                        label = { Text("搜索漫画") },
                                        placeholder = { Text("输入书名筛选；留空显示全部有效漫画") },
                                        singleLine = true,
                                        trailingIcon = {
                                            if (vm.bookQuery.isNotEmpty()) {
                                                IconButton(onClick = { vm.updateBookQuery("") }) { Icon(Icons.Default.Close, "清空搜索") }
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    val filtered = vm.filteredComicOptions()
                                    if (filtered.isEmpty()) {
                                        Text("没有可选作品（回收站里的漫画不参与）。", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
                                        OutlinedButton(onClick = { vm.chooseDestination(ExternalImportViewModel.Destination.NEW) }, modifier = Modifier.padding(top = 4.dp)) { Text("改为新建漫画并创建一话") }
                                    } else {
                                        Column(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                                            filtered.take(12).forEach { opt ->
                                                val selected = vm.targetComicId == opt.card.comic.id
                                                val pick = {
                                                    keyboardController?.hide()
                                                    focusManager.clearFocus()
                                                    vm.selectComic(opt.card.comic.id)
                                                }
                                                Row(
                                                    Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                                                        .background(if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f) else Color.Transparent)
                                                        .clickable { pick() }
                                                        .padding(vertical = 4.dp, horizontal = 4.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                ) {
                                                    RadioButton(selected = selected, onClick = { pick() })
                                                    CoverImage(coverFileFor(opt.card.comic, opt.card.firstPageFile, imageStore), Modifier.width(38.dp).aspectRatio(0.75f))
                                                    Spacer(Modifier.width(8.dp))
                                                    Column(Modifier.weight(1f)) {
                                                        Text(opt.card.comic.title, style = MaterialTheme.typography.bodyMedium, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                        Text("已有 ${opt.card.chapterCount} 话 · 最近：${opt.latestTitle}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    }
                                                }
                                            }
                                            if (filtered.size > 12) {
                                                Text("还有 ${filtered.size - 12} 本未显示，请输入书名关键词缩小范围。", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                        }
                                    }
                                }
                                if (vm.targetComicId != null) {
                                    val targetLabel = if (vm.targetLoading) "正在读取《${vm.targetComicTitle.ifBlank { "…" }}》…"
                                    else if (vm.targetMissing) "目标漫画已不存在或已移入回收站，请重新选择"
                                    else "目标：《${vm.targetComicTitle.ifBlank { "…" }}》 · 现有 ${vm.targetChapters.size} 话 · 新话初始未读"
                                    Text(targetLabel, style = MaterialTheme.typography.labelSmall, color = if (vm.targetMissing) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 4.dp))
                                }
                                if (!vm.targetLoading && !vm.targetMissing && vm.targetChapters.isEmpty() && vm.targetComicId != null) {
                                    Text("这本漫画还没有章节：新话会直接成为第一话。", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }

                                // 插入方式与位置
                                if (vm.targetComicId != null && !vm.targetMissing && !vm.targetLoading) {
                                    Spacer(Modifier.height(8.dp))
                                    if (!vm.positionLocked) {
                                        Text("插入方式", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Row(Modifier.clickable { vm.setInsertionModeEnd() }.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                                                RadioButton(selected = !vm.insertionModeMiddle, onClick = { vm.setInsertionModeEnd() })
                                                Text("末尾插入", style = MaterialTheme.typography.bodyMedium)
                                            }
                                            Spacer(Modifier.width(12.dp))
                                            Row(Modifier.clickable { vm.setInsertionModeMiddle() }.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                                                RadioButton(selected = vm.insertionModeMiddle, onClick = { vm.setInsertionModeMiddle() })
                                                Text("中间插入", style = MaterialTheme.typography.bodyMedium)
                                            }
                                        }
                                    } else {
                                        Text("插入位置（由章节菜单选定）", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                                    }
                                    Text("插入位置：${vm.insertPositionLabel()}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Medium)

                                    if (vm.insertionModeMiddle && vm.targetChapters.isNotEmpty()) {
                                        OutlinedTextField(
                                            value = positionQuery,
                                            onValueChange = { positionQuery = it },
                                            label = { Text("搜索章节（筛选不影响真实前后关系）") },
                                            singleLine = true,
                                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                                        )
                                        val slots = vm.effectiveSlots()
                                        val q = positionQuery.trim()
                                        val shown = if (q.isEmpty()) slots else slots.filter { it.title.contains(q, ignoreCase = true) }
                                        Text("按作者完整阅读顺序选择插入点：", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Column(Modifier.fillMaxWidth()) {
                                            shown.take(30).forEach { slot ->
                                                Row(
                                                    Modifier.fillMaxWidth().padding(vertical = 2.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                ) {
                                                    Text(slot.title, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    TextButton(onClick = { vm.pickBefore(slot.id) }, contentPadding = PaddingValues(horizontal = 4.dp)) { Text("在此话前", fontSize = 11.sp) }
                                                    TextButton(onClick = { vm.pickAfter(slot.id) }, contentPadding = PaddingValues(horizontal = 4.dp)) { Text("在此话后", fontSize = 11.sp) }
                                                }
                                            }
                                            if (shown.isEmpty()) Text("没有匹配的章节；清空搜索可查看完整目录。", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            if (shown.size > 30) Text("仅显示前 30 话，请输入关键词筛选。", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                    val rowsForButton = vm.renumberRows()
                                    if (rowsForButton.isNotEmpty()) {
                                        OutlinedButton(onClick = { showRenumberDialog = true }, modifier = Modifier.padding(top = 6.dp)) {
                                            Text(if (vm.renumberInputs.isEmpty()) "修改已有章节序号…" else "修改已有章节序号（已改 ${vm.renumberRows().count { it.modified }} 话）…")
                                        }
                                        val blocking = vm.confirmErrors().firstOrNull { it.startsWith("改号") }
                                        if (blocking != null) {
                                            Text(blocking, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // ---------- 章节序号 / 副标题 / 预览 ----------
                if (dest != null) {
                    item(key = "chapter-meta") {
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), modifier = Modifier.padding(top = 10.dp)) {
                            Column(Modifier.fillMaxWidth().padding(12.dp)) {
                                OutlinedTextField(
                                    value = vm.subtitle,
                                    onValueChange = { vm.updateSubtitle(it) },
                                    label = { Text(if (dest == ExternalImportViewModel.Destination.NEW) "副标题（可选，与序号分开填写）" else "副标题（可选）") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                val suggested = vm.suggestedNumber
                                if (suggested != null) {
                                    val (canAdopt, reason) = vm.adoptSuggestionState()
                                    Spacer(Modifier.height(6.dp))
                                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f))) {
                                        Column(Modifier.fillMaxWidth().padding(10.dp)) {
                                            Text("来源建议话名：${vm.suggestedChapterRaw}", style = MaterialTheme.typography.labelMedium)
                                            Text("建议序号 $suggested 与副标题分开处理：留空按当前插入位置自动编号，只有点选「采用建议序号」或手动输入才使用 $suggested。", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                                                OutlinedButton(onClick = { vm.adoptSuggestedNumber() }, enabled = canAdopt) {
                                                    Text(if (vm.chapterNumberInput == suggested.toString()) "已采用建议序号 $suggested" else "采用建议序号 $suggested")
                                                }
                                                if (!canAdopt && reason != null) {
                                                    Spacer(Modifier.width(8.dp))
                                                    Text(reason, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.weight(1f))
                                                }
                                            }
                                        }
                                    }
                                }
                                Spacer(Modifier.height(10.dp))
                                // 章节序号：可展开的纯数字输入框
                                Row(
                                    Modifier.fillMaxWidth().clickable { vm.toggleChapterNumberExpanded() }.padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text("章节序号", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                                        val auto = vm.chapterNumberInput.isEmpty()
                                        val prefix = stylePrefix(style, chosen)
                                        Text(
                                            (if (auto) "自动 · " else "手动 · ") + prefix,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = if (range?.hasAvailableNumber == false) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                    Text(if (vm.chapterNumberExpanded) "▲" else "▼", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                                }
                                if (vm.chapterNumberExpanded) {
                                    Column(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text("第", style = MaterialTheme.typography.bodyMedium)
                                            Spacer(Modifier.width(4.dp))
                                            OutlinedTextField(
                                                value = vm.chapterNumberInput,
                                                onValueChange = { vm.inputChapterNumber(it) },
                                                singleLine = true,
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                                placeholder = { Text("自动") },
                                                isError = vm.chapterNumberInputError != null || (vm.chapterNumberInput.isNotEmpty() && range?.hasAvailableNumber == false),
                                                textStyle = MaterialTheme.typography.bodyMedium,
                                                modifier = Modifier.width(130.dp).focusRequester(numberFocus),
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text(style.unit, style = MaterialTheme.typography.bodyMedium)
                                        }
                                        if (range != null) {
                                            Text(
                                                range.hint(style),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (range.hasAvailableNumber) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                                            )
                                        } else {
                                            Text("请先选择目标漫画与插入位置", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        if (range != null && !range.hasAvailableNumber) {
                                            Text(ChapterNumbering.NO_AVAILABLE_MSG, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                                            Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                OutlinedButton(onClick = { showRenumberDialog = true }) { Text("修改章节序号") }
                                                OutlinedButton(onClick = { if (!vm.positionLocked) vm.setInsertionModeMiddle() }) { Text("重选位置") }
                                            }
                                        }
                                        if (vm.chapterNumberInputError != null) {
                                            Text(vm.chapterNumberInputError!!, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                                        } else if (range != null && vm.chapterNumberInput.isNotEmpty()) {
                                            val err = vm.manualNumberOrError().second ?: chosen?.let { ChapterNumbering.validateNumberInRange(it, range) }
                                            if (err != null) Text(err, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                                        }
                                        TextButton(onClick = { vm.clearChapterNumberToAuto() }, contentPadding = PaddingValues(horizontal = 2.dp)) {
                                            Text("清空并恢复自动编号", style = MaterialTheme.typography.labelMedium)
                                        }
                                    }
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    "预览：${finalTitle ?: "（请先确定有效序号）"} · 共 ${included.size} 张",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (finalTitle != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                                )
                                val targetNote = when (dest) {
                                    ExternalImportViewModel.Destination.NEW -> "将在新漫画《${vm.newBookTitle.trim().ifBlank { "未命名" }}》中创建 ${finalTitle ?: "新话"}"
                                    else -> "将在《${vm.targetComicTitle.ifBlank { "…" }}》${vm.insertPositionLabel()}插入${finalTitle ?: "新话"}"
                                }
                                Text(targetNote, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                if (vm.renumberInputs.isNotEmpty() && dest == ExternalImportViewModel.Destination.EXISTING) {
                                    val changed = vm.renumberRows().filter { it.input.isNotEmpty() }
                                    if (changed.isNotEmpty()) {
                                        Spacer(Modifier.height(4.dp))
                                        Text("本次改号（确认后与原目录一起原子保存）：", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                                        changed.forEach { row ->
                                            Text("· ${row.originalTitle} → ${row.previewTitle}", style = MaterialTheme.typography.labelSmall, color = if (row.error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // ---------- 内容重复提示 ----------
                if (dupOf != null) {
                    item(key = "duplicate") {
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer), modifier = Modifier.padding(top = 10.dp)) {
                            Column(Modifier.fillMaxWidth().padding(12.dp)) {
                                Text("这组图片已在本书中", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text("与「$dupOf」的图片内容与顺序完全相同，不会重复写入。改章节号也不能绕过内容查重。", style = MaterialTheme.typography.bodySmall)
                                Spacer(Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    OutlinedButton(onClick = { vm.switchToAnotherBook() }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("换一本书", fontSize = 12.sp) }
                                    OutlinedButton(onClick = { showPagesDialog = true }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("返回调整", fontSize = 12.sp) }
                                    Button(onClick = { vm.endAsDuplicate() }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("结束本次导入", fontSize = 12.sp) }
                                }
                            }
                        }
                    }
                }

                // ---------- 阻止原因 ----------
                if (errors.isNotEmpty()) {
                    item(key = "errors") {
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer), modifier = Modifier.padding(top = 10.dp)) {
                            Column(Modifier.fillMaxWidth().padding(12.dp)) {
                                Text("确认前需要先处理：", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onErrorContainer)
                                errors.forEach { Text("· $it", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onErrorContainer) }
                            }
                        }
                    }
                }
            }

            // 底部固定确认栏
            Surface(
                tonalElevation = 3.dp,
                shadowElevation = 8.dp,
                modifier = Modifier.align(Alignment.BottomCenter),
            ) {
                Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp)) {
                    val targetLine = when (dest) {
                        ExternalImportViewModel.Destination.NEW -> "确认后新建《${vm.newBookTitle.trim().ifBlank { "未命名" }}》并创建 ${finalTitle ?: "一话"} · ${included.size} 张"
                        ExternalImportViewModel.Destination.EXISTING -> "确认后在《${vm.targetComicTitle.ifBlank { "…" }}》${vm.insertPositionLabel()}插入 ${finalTitle ?: "一话"} · ${included.size} 张"
                        null -> "请先选择导入去向"
                    }
                    Text(targetLine, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(6.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { vm.cancelByUser() }, modifier = Modifier.weight(1f)) { Text("取消") }
                        Button(
                            onClick = { vm.confirm() },
                            enabled = errors.isEmpty(),
                            modifier = Modifier.weight(2f),
                        ) {
                            Text(
                                if (dest == ExternalImportViewModel.Destination.NEW) "确认新建并导入" else "确认插入一话",
                                maxLines = 1,
                            )
                        }
                    }
                    if (errors.isNotEmpty()) {
                        Text(errors.first(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }

    if (showPagesDialog) {
        PageOrderDialog(
            vm = vm,
            onPreview = { previewPage = it },
            onDismiss = { showPagesDialog = false },
        )
    }
    if (showRenumberDialog) {
        RenumberDialog(vm = vm, onDismiss = { showRenumberDialog = false })
    }
    previewPage?.let { p ->
        FullPagePreviewDialog(page = p, onClose = { previewPage = null })
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun PageOrderDialog(
    vm: ExternalImportViewModel,
    onPreview: (ExternalPage) -> Unit,
    onDismiss: () -> Unit,
) {
    val pages = vm.orderedAllPages()
    val listState = rememberLazyListState()
    val reorderState = rememberReorderableLazyListState(listState) { from, to ->
        val id = vm.orderedAllPages().getOrNull(from.index)?.id ?: return@rememberReorderableLazyListState
        vm.movePageTo(id, to.index)
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("页面顺序（长按左侧图标拖动）", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    TextButton(onClick = onDismiss) { Text("完成") }
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { vm.sortByFileName() }, contentPadding = PaddingValues(horizontal = 4.dp)) { Text("按文件名排序", fontSize = 12.sp) }
                    TextButton(onClick = { vm.reverseOrder() }, contentPadding = PaddingValues(horizontal = 4.dp)) { Text("倒序", fontSize = 12.sp) }
                    TextButton(onClick = { vm.restoreOriginalOrder() }, contentPadding = PaddingValues(horizontal = 4.dp)) { Text("恢复原序", fontSize = 12.sp) }
                    Spacer(Modifier.weight(1f))
                    Text("${vm.includedOrderedPages().size} / ${pages.size} 张", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                    itemsIndexed(pages, key = { _, p -> "ext-${p.id}" }) { index, p ->
                        ReorderableItem(reorderState, key = "ext-${p.id}", enabled = true) { _ ->
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    Icons.Default.Menu,
                                    contentDescription = "长按拖动排序",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.width(32.dp).height(48.dp).draggableHandle(),
                                )
                                Text("${index + 1}", style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(22.dp))
                                Box(
                                    Modifier.width(42.dp).aspectRatio(0.75f).clip(RoundedCornerShape(6.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant)
                                        .clickable { onPreview(p) },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (p.valid && p.thumbPath != null) {
                                        AsyncImage(
                                            model = ImageRequest.Builder(LocalContext.current).data(File(p.thumbPath)).crossfade(true).build(),
                                            contentDescription = p.displayName,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(6.dp)),
                                        )
                                    } else {
                                        Text("坏", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                                Spacer(Modifier.width(8.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(p.displayName, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        if (!p.valid) (p.error ?: "无法读取")
                                        else (if (p.width > 0) "${p.width}×${p.height}" else "有效图片") + if (p.id in vm.includedIds) " · 参与导入" else " · 已排除",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (!p.valid) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                TextButton(onClick = { vm.movePageBy(p.id, -1) }, enabled = index > 0, contentPadding = PaddingValues(horizontal = 2.dp)) { Text("↑") }
                                TextButton(onClick = { vm.movePageBy(p.id, 1) }, enabled = index < pages.lastIndex, contentPadding = PaddingValues(horizontal = 2.dp)) { Text("↓") }
                                Checkbox(
                                    checked = p.valid && p.id in vm.includedIds,
                                    enabled = p.valid,
                                    onCheckedChange = { vm.togglePageIncluded(p.id) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RenumberDialog(vm: ExternalImportViewModel, onDismiss: () -> Unit) {
    val rows = vm.renumberRows()
    val hasBlocking = rows.any { it.input.isNotEmpty() && it.error != null }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("修改已有章节序号") },
        text = {
            Column(Modifier.fillMaxWidth()) {
                Text(
                    "只能修改带明确编号的章节（保留副标题与补零格式）；同一本书章节序号不能重复。修改会在确认新增一话时一起保存，取消或失败时不改旧章节。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                LazyColumn(Modifier.fillMaxWidth().height(380.dp)) {
                    items(rows, key = { it.chapterId }) { row ->
                        Column(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                            Text(row.originalTitle, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(
                                    value = row.input,
                                    onValueChange = { vm.setRenumberInput(row.chapterId, it) },
                                    singleLine = true,
                                    placeholder = { Text(row.originalTitle) },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    isError = row.error != null,
                                    textStyle = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.width(140.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    if (row.modified) "→ ${row.previewTitle}" else "留空 = 不改",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (row.modified) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            if (row.error != null) {
                                Text(
                                    if (row.input.isEmpty()) "旧数据冲突：${row.error}" else row.error,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, enabled = !hasBlocking) { Text("完成") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { vm.clearRenumbers() }) { Text("清空改号") }
                TextButton(onClick = onDismiss) { Text("关闭") }
            }
        },
    )
}

@Composable
private fun FullPagePreviewDialog(page: ExternalPage, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            if (page.valid && page.thumbPath != null) {
                AsyncImage(
                    model = ImageRequest.Builder(LocalContext.current).data(File(page.thumbPath)).crossfade(true).build(),
                    contentDescription = page.displayName,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("无法预览这一页", color = Color.White, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    Text(page.error ?: "图片不可用", color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.bodySmall)
                }
            }
            Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "关闭预览", tint = Color.White) }
                Text(page.displayName, color = Color.White, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                if (page.valid) {
                    TextButton(onClick = onClose) { Text("关闭", color = Color.White) }
                }
            }
        }
    }
}