package com.mancang.shelf.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed as listItemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.mancang.shelf.data.ImageStore
import kotlinx.coroutines.launch
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyGridState

/**
 * 章节图片管理（编辑某一话）：
 *  - 顶部可修改章节标题，右上角「保存」才真正写入；
 *  - 3 列网格展示本话所有图片，长按拖动调整顺序；
 *  - 「添加图片」从系统选择器多选图片；「从 ZIP 导入本章」直接选一个 ZIP / CBZ（一话一个包）导入整包图片；
 *  - 单击图片弹出操作：预览 / 在前面插入 / 在后面插入 / 替换 / 设为封面 / 删除；
 *  - 支持批量选择删除、按文件名自然排序、反转顺序、整话预览；
 *  - 有未保存修改时返回会先确认，放弃时自动清理本次新导入的文件。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun PageEditScreen(
    chapterId: Long,
    vm: EditorViewModel,
    imageStore: ImageStore,
    onBack: () -> Unit,
    onPreview: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val gridState = rememberLazyGridState()

    LaunchedEffect(chapterId) { vm.open(chapterId) }
    LaunchedEffect(vm.message) {
        vm.message?.let {
            snackbarHostState.showSnackbar(it)
            vm.consumeMessage()
        }
    }

    val drafts = vm.drafts
    val reorderState = rememberReorderableLazyGridState(gridState) { from, to ->
        val fromUid = from.key as? Long
        val toUid = to.key as? Long
        if (fromUid != null && toUid != null) {
            val fi = vm.indexOfUid(fromUid)
            val ti = vm.indexOfUid(toUid)
            if (fi >= 0 && ti >= 0) vm.move(fi, ti)
        }
    }

    var selecting by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var menuUid by remember { mutableStateOf<Long?>(null) }
    var showDiscard by remember { mutableStateOf(false) }

    // 单一的多选图片入口：pendingInsertAfter == null 表示追加到末尾；使用哨兵 -1 表示「在前面插入」的列表头
    var pendingInsert by remember { mutableStateOf<PendingInsert>(PendingInsert.None) }
    val multiPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        val pending = pendingInsert
        pendingInsert = PendingInsert.None
        if (uris.isNotEmpty()) {
            when (pending) {
                PendingInsert.None -> vm.importImages(uris, null)
                is PendingInsert.After -> vm.importImages(uris, pending.uid)
                PendingInsert.AtHead -> vm.importImages(uris, null, insertAtHead = true)
            }
        }
    }
    // 单话 ZIP / CBZ 导入：一话一个包，把整包图片追加到当前草稿
    val zipPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importZip(uri)
    }
    // 单张替换
    var pendingReplaceUid by remember { mutableStateOf<Long?>(null) }
    val replacePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val uid = pendingReplaceUid
        pendingReplaceUid = null
        if (uri != null && uid != null) vm.replaceImage(uid, uri)
    }

    // 有新导入的图片追加在末尾时，滚到末尾让用户看到
    LaunchedEffect(drafts.size) {
        if (drafts.isNotEmpty() && drafts.last().isNew) {
            runCatching { gridState.animateScrollToItem(drafts.size) }
        }
    }

    fun launchPick(pending: PendingInsert) {
        pendingInsert = pending
        multiPicker.launch(arrayOf("image/*"))
    }

    fun launchZipPick() {
        if (vm.saving || vm.busy) return
        zipPicker.launch(arrayOf("application/zip", "application/x-cbz", "application/vnd.comicbook+zip", "application/octet-stream", "*/*"))
    }

    fun exitOrConfirm() {
        // 2.1：保存提交期间禁用返回与放弃
        if (vm.saving) return
        if (vm.isDirty) showDiscard = true else {
            if (!vm.discard()) return
            onBack()
        }
    }

    // 2.1：保存中拦截系统返回键（不退出、不放弃）
    BackHandler(enabled = vm.saving) { /* 保存中禁用返回 */ }
    BackHandler(enabled = !vm.saving) { exitOrConfirm() }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        if (selecting) "已选 ${selected.size} 张" else "图片管理",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    if (selecting) {
                        IconButton(enabled = !vm.saving, onClick = {
                            selecting = false
                            selected = emptySet()
                        }) { Icon(Icons.Default.Close, "退出批量选择") }
                    } else {
                        IconButton(enabled = !vm.saving, onClick = { exitOrConfirm() }) { Icon(Icons.Default.ArrowBack, "返回") }
                    }
                },
                actions = {
                    if (selecting) {
                        TextButton(enabled = !vm.saving, onClick = {
                            selected = if (selected.size == drafts.size) emptySet() else drafts.map { it.uid }.toSet()
                        }) { Text(if (selected.size == drafts.size && drafts.isNotEmpty()) "取消全选" else "全选") }
                        TextButton(
                            enabled = selected.isNotEmpty() && !vm.saving,
                            onClick = {
                                vm.removeDrafts(selected)
                                selected = emptySet()
                                if (drafts.isEmpty()) selecting = false
                            },
                        ) {
                            Text(
                                "删除所选",
                                color = if (selected.isNotEmpty() && !vm.saving) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                            )
                        }
                    } else {
                        TextButton(
                            enabled = vm.loaded && !vm.busy && !vm.missing && !vm.saving && !vm.saved,
                            onClick = { vm.save { vm.discard(); onBack() } },
                        ) { Text(if (vm.saving) "保存中…" else "保存", fontWeight = FontWeight.SemiBold) }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        bottomBar = {
            if (vm.loaded && !vm.missing && !selecting) {
                Surface(tonalElevation = 3.dp, shadowElevation = 8.dp) {
                    Row(
                        Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 8.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedButton(onClick = { vm.sortByFileName() }, enabled = drafts.size > 1 && !vm.saving && !vm.busy, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 4.dp)) {
                            Text("文件名排序", maxLines = 1, fontSize = 13.sp)
                        }
                        OutlinedButton(onClick = { vm.reverse() }, enabled = drafts.size > 1 && !vm.saving && !vm.busy, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 4.dp)) {
                            Text("反转顺序", maxLines = 1, fontSize = 13.sp)
                        }
                        Button(onClick = onPreview, enabled = drafts.isNotEmpty() && !vm.saving && !vm.busy, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 4.dp)) {
                            Text("预览", maxLines = 1, fontSize = 13.sp)
                        }
                    }
                }
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            if (vm.busy || vm.saving) LinearProgressIndicator(Modifier.fillMaxWidth())
            // 2.1：保存失败横幅（原稿与草稿保留，可重试或明确放弃）
            vm.saveError?.let { err ->
                Surface(color = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                        Text("保存失败：$err", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
                        Text(
                            "原稿完整保留，草稿也没有丢失，可以重试或放弃本次修改。",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(onClick = { vm.clearSaveError() }) { Text("关闭") }
                            TextButton(onClick = { if (vm.discard()) onBack() }) { Text("放弃修改") }
                            TextButton(onClick = { vm.clearSaveError(); vm.save { vm.discard(); onBack() } }) { Text("重试保存") }
                        }
                    }
                }
            }
            if (vm.saving) {
                Surface(color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "正在保存…保存完成前不能返回、放弃或修改图片",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
            }

            when {
                vm.missing -> {
                    Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("章节不存在或已被删除", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(16.dp))
                        Button(onClick = { vm.discard(); onBack() }) { Text("返回") }
                    }
                }
                !vm.loaded -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                }
                else -> {
                    OutlinedTextField(
                        value = vm.title,
                        onValueChange = { vm.updateTitle(it) },
                        label = { Text("章节标题") },
                        singleLine = true,
                        enabled = vm.canEdit,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "共 ${drafts.size} 张" +
                                (if (vm.coverSourceFile != null) " · 已指定书架封面" else "") +
                                (if (vm.chapterCoverSourceFile != null) " · 已指定章节封面" else ""),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        if (!selecting) {
                            TextButton(
                                onClick = { launchZipPick() },
                                enabled = !vm.saving && !vm.busy,
                            ) { Text("从 ZIP 导入") }
                            TextButton(
                                onClick = {
                                    selecting = true
                                    selected = emptySet()
                                },
                                enabled = drafts.isNotEmpty() && !vm.saving && !vm.busy,
                            ) { Text("批量选择") }
                        }
                    }

                    if (drafts.isEmpty() && !vm.busy) {
                        Column(
                            Modifier.fillMaxSize().padding(32.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text("这一话还没有图片", style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "点下面的「添加图片」批量选择图片，或「从 ZIP 导入本章」直接导入一话一个包；\n支持多选，导入后可以长按拖动调整顺序",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(20.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Button(onClick = { launchPick(PendingInsert.None) }, enabled = !vm.saving && !vm.busy) {
                                    Icon(Icons.Default.Add, null, Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("添加图片")
                                }
                                OutlinedButton(onClick = { launchZipPick() }, enabled = !vm.saving && !vm.busy) {
                                    Text("从 ZIP 导入本章")
                                }
                            }
                        }
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(3),
                            state = gridState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            gridItemsIndexed(drafts, key = { _, d -> d.uid }) { index, d ->
                                ReorderableItem(reorderState, key = d.uid, enabled = !selecting && !vm.saving && !vm.busy) { isDragging ->
                                    PageTile(
                                        draft = d,
                                        index = index,
                                        thumbFile = imageStore.thumbFile(d.fileName),
                                        isDragging = isDragging,
                                        selecting = selecting,
                                        selected = d.uid in selected,
                                        isCover = vm.coverSourceFile == d.fileName,
                                        isChapterCover = vm.chapterCoverSourceFile == d.fileName,
                                        dragHandle = if (!vm.saving && !vm.busy) Modifier.longPressDraggableHandle() else Modifier,
                                        onClick = {
                                            if (vm.saving || vm.busy) return@PageTile
                                            if (selecting) {
                                                selected = if (d.uid in selected) selected - d.uid else selected + d.uid
                                            } else {
                                                menuUid = d.uid
                                            }
                                        },
                                    )
                                }
                            }
                            item(key = "add-tile") {
                                AddTile(onClick = { launchPick(PendingInsert.None) })
                            }
                            item(key = "grid-tip") {
                                Text(
                                    "长按图片可拖动调整顺序 · 图片顺序即阅读顺序",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 4.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // 单击图片后的操作菜单
    val menuDraft = menuUid?.let { uid -> drafts.firstOrNull { it.uid == uid } }
    if (menuDraft != null) {
        val idx = drafts.indexOfFirst { it.uid == menuDraft.uid }
        ActionSheet(
            title = "第 ${idx + 1} 张 · ${menuDraft.originalName.ifBlank { menuDraft.fileName }}",
            actions = listOf(
                SheetAction("预览") {
                    menuUid = null
                    onPreview()
                },
                SheetAction("在前面插入图片") {
                    menuUid = null
                    if (idx <= 0) launchPick(PendingInsert.AtHead)
                    else launchPick(PendingInsert.After(drafts[idx - 1].uid))
                },
                SheetAction("在后面插入图片") {
                    menuUid = null
                    launchPick(PendingInsert.After(menuDraft.uid))
                },
                SheetAction("替换这张图片") {
                    menuUid = null
                    pendingReplaceUid = menuDraft.uid
                    replacePicker.launch(arrayOf("image/*"))
                },
                SheetAction("设为书架封面") {
                    menuUid = null
                    vm.setCover(menuDraft.uid)
                },
                SheetAction("设为章节封面（使用这张图）") {
                    menuUid = null
                    vm.setChapterCover(menuDraft.uid)
                },
                SheetAction("删除这张图片", destructive = true) {
                    menuUid = null
                    vm.removeDrafts(listOf(menuDraft.uid))
                },
            ),
            onDismiss = { menuUid = null },
        )
    }

    if (showDiscard) {
        ConfirmDialog(
            title = "放弃修改？",
            text = "本次的标题修改、顺序调整、新导入的图片都不会保存。",
            confirmText = "放弃",
            destructive = true,
            onConfirm = {
                vm.discard()
                onBack()
            },
            onDismiss = { showDiscard = false },
        )
    }
}

/** 多选导入时的插入位置。 */
private sealed interface PendingInsert {
    data object None : PendingInsert
    data object AtHead : PendingInsert
    data class After(val uid: Long) : PendingInsert
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PageTile(
    draft: PageDraft,
    index: Int,
    thumbFile: java.io.File,
    isDragging: Boolean,
    selecting: Boolean,
    selected: Boolean,
    isCover: Boolean,
    isChapterCover: Boolean,
    dragHandle: Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(10.dp)
    val borderColor = when {
        selected -> MaterialTheme.colorScheme.primary
        else -> Color.Transparent
    }
    Box(
        Modifier
            .aspectRatio(0.72f)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(if (selected) 2.dp else 0.dp, borderColor, shape)
            .then(dragHandle)
            .clickable(onClick = onClick),
    ) {
        AsyncImage(
            model = ImageRequest.Builder(LocalContext.current).data(thumbFile).crossfade(true).build(),
            contentDescription = "第 ${index + 1} 张",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        // 序号角标
        Box(
            Modifier.align(Alignment.TopStart).padding(4.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)).padding(horizontal = 6.dp, vertical = 2.dp),
        ) {
            Text("${index + 1}", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Medium)
        }
        if (isCover) {
            Box(
                Modifier.align(Alignment.TopEnd).padding(4.dp).clip(RoundedCornerShape(4.dp)).background(MaterialTheme.colorScheme.primary).padding(horizontal = 5.dp, vertical = 2.dp),
            ) {
                Text("书架封面", color = MaterialTheme.colorScheme.onPrimary, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        if (isChapterCover) {
            Box(
                Modifier.align(Alignment.TopStart).padding(start = 4.dp, top = 22.dp).clip(RoundedCornerShape(4.dp)).background(MaterialTheme.colorScheme.tertiary).padding(horizontal = 5.dp, vertical = 2.dp),
            ) {
                Text("章节封面", color = MaterialTheme.colorScheme.onTertiary, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        if (draft.isNew) {
            Box(
                Modifier.align(Alignment.BottomStart).padding(4.dp).clip(RoundedCornerShape(4.dp)).background(Color(0xFF2E7D32)).padding(horizontal = 5.dp, vertical = 2.dp),
            ) {
                Text("新", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        if (selecting) {
            Box(
                Modifier.align(Alignment.BottomEnd).padding(6.dp).size(22.dp).clip(CircleShape)
                    .background(if (selected) MaterialTheme.colorScheme.primary else Color.Black.copy(alpha = 0.35f))
                    .border(1.5.dp, Color.White, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                if (selected) Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(14.dp))
            }
        }
    }
}

@Composable
private fun AddTile(onClick: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Column(
        Modifier
            .aspectRatio(0.72f)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
            .clickable(onClick = onClick),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Default.Add, contentDescription = "添加图片", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(30.dp))
        Spacer(Modifier.height(4.dp))
        Text("添加图片", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
    }
}

/**
 * 整话预览：按当前草稿顺序（尚未保存也会生效）以条漫方式竖向连续滑动查看。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditPreviewScreen(
    vm: EditorViewModel,
    imageStore: ImageStore,
    onBack: () -> Unit,
) {
    BackHandler { onBack() }
    val drafts = vm.drafts
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (drafts.isEmpty()) {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Text("还没有图片可预览", color = Color.White, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(16.dp))
                Button(onClick = onBack) { Text("返回") }
            }
        } else {
            LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                listItemsIndexed(drafts, key = { _, d -> d.uid }) { _, d ->
                    val ratio = if (d.width > 0 && d.height > 0) d.width.toFloat() / d.height.toFloat() else 0.7f
                    Box(Modifier.fillMaxWidth().aspectRatio(ratio).background(Color(0xFF0E0E0E))) {
                        AsyncImage(
                            model = ImageRequest.Builder(LocalContext.current).data(imageStore.pageFile(d.fileName)).crossfade(true).build(),
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
                item(key = "preview-end") {
                    Column(
                        Modifier.fillMaxWidth().background(Color.Black).padding(vertical = 36.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text("预览结束 · 共 ${drafts.size} 张", color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(12.dp))
                        OutlinedButton(
                            onClick = onBack,
                            border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.5f)),
                            colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                        ) { Text("返回编辑") }
                    }
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.72f)).statusBarsPadding().padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "返回编辑", tint = Color.White) }
            Column(Modifier.weight(1f)) {
                Text("整话预览（按草稿顺序）", color = Color.White, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(vm.title, color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.labelSmall, maxLines = 1)
            }
            TextButton(onClick = {
                scope.launch {
                    if (drafts.isNotEmpty()) listState.scrollToItem(drafts.lastIndex)
                }
            }) { Text("到底部", color = Color.White) }
        }
    }
}