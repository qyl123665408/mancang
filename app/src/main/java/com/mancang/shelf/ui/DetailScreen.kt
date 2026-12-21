package com.mancang.shelf.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mancang.shelf.data.BackupManager
import com.mancang.shelf.data.BackupResult
import com.mancang.shelf.data.ChapterWithCount
import com.mancang.shelf.data.ComicEntity
import com.mancang.shelf.data.ImageStore
import com.mancang.shelf.data.LibraryRepository
import com.mancang.shelf.util.Format
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyColumnState

/**
 * 漫画详情 · 章节管理：封面信息、继续阅读、章节目录（拖动排序、正序/倒序、添加话、重命名、删除）、
 * 编辑漫画信息 / 更换封面 / 导出本漫画 / 删除漫画。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun DetailScreen(
    comicId: Long,
    repo: LibraryRepository,
    imageStore: ImageStore,
    backup: BackupManager,
    onBack: () -> Unit,
    onOpenChapter: (chapterId: Long) -> Unit,
    onOpenReader: (chapterId: Long) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val comic by repo.observeComic(comicId).collectAsStateWithLifecycle(initialValue = null)
    val chapters by repo.observeChaptersWithCount(comicId).collectAsStateWithLifecycle(initialValue = emptyList())
    val progress by repo.observeProgress(comicId).collectAsStateWithLifecycle(initialValue = null)
    val cards by repo.observeCards().collectAsStateWithLifecycle(initialValue = emptyList())

    var gone by remember { mutableStateOf(false) }
    LaunchedEffect(comic) {
        if (comic == null) {
            delay(600)
            if (comic == null) gone = true
        } else {
            gone = false
        }
    }
    if (gone) {
        LaunchedEffect(Unit) { onBack() }
        return
    }

    var localChapters by remember { mutableStateOf<List<ChapterWithCount>>(emptyList()) }
    var reverse by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val reorderState = rememberReorderableLazyColumnState(listState) { from, to ->
        val fromId = from.key as? Long
        val toId = to.key as? Long
        if (fromId != null && toId != null) {
            val list = localChapters.toMutableList()
            val fi = list.indexOfFirst { it.chapter.id == fromId }
            val ti = list.indexOfFirst { it.chapter.id == toId }
            if (fi >= 0 && ti >= 0 && fi != ti) {
                list.add(ti, list.removeAt(fi))
                localChapters = list
            }
        }
    }
    LaunchedEffect(chapters) {
        if (!reorderState.isAnyItemDragging) localChapters = chapters
    }
    val displayChapters = if (reverse) localChapters.reversed() else localChapters

    var showEditSheet by remember { mutableStateOf(false) }
    var showInfoDialog by remember { mutableStateOf(false) }
    var showRenameChapter by remember { mutableStateOf<ChapterWithCount?>(null) }
    var showDeleteChapter by remember { mutableStateOf<ChapterWithCount?>(null) }
    var showDeleteComic by remember { mutableStateOf(false) }
    var menuChapterId by remember { mutableStateOf<Long?>(null) }
    var exportComicId by remember { mutableStateOf<Long?>(null) }

    val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val ok = repo.changeCoverFromUri(comicId, uri)
                if (!ok) snackbarHostState.showSnackbar("封面设置失败：图片无法读取")
                else snackbarHostState.showSnackbar("已更换封面")
            }
        }
    }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        val id = exportComicId
        exportComicId = null
        if (uri != null && id != null) {
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    val out = runCatching { context.contentResolver.openOutputStream(uri) }.getOrNull()
                    if (out == null) {
                        BackupResult(false, "无法写入所选位置")
                    } else {
                        backup.export(listOf(id), out)
                    }
                }
                snackbarHostState.showSnackbar(result.message)
            }
        }
    }

    fun continueReading() {
        scope.launch {
            val target = repo.resolveContinue(comicId)
            if (target != null) onOpenReader(target.chapterId)
        }
    }

    fun addChapter() {
        scope.launch {
            val id = repo.addChapter(comicId)
            onOpenChapter(id)
        }
    }

    BackHandler { onBack() }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(comic?.title ?: "漫画详情", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "返回") }
                },
                actions = {
                    TextButton(onClick = { showEditSheet = true }) { Text("编辑") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        val c = comic
        if (c == null) {
            Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("正在打开…", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            return@Scaffold
        }
        val coverCard = cards.firstOrNull { it.comic.id == comicId }
        val lastChapter = localChapters.maxByOrNull { it.chapter.sortOrder }?.chapter
        val progressChapter = progress?.let { p -> localChapters.firstOrNull { it.chapter.id == p.chapterId }?.chapter }
        val firstChapterWithPages = localChapters.firstOrNull { it.pageCount > 0 }?.chapter

        LazyColumn(
            state = listState,
            modifier = Modifier.padding(padding).fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            // ---- 漫画信息头 ----
            item(key = "detail-header") {
                Row(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                    CoverImage(
                        coverFileFor(c, coverCard?.firstPageFile, imageStore),
                        Modifier.width(112.dp).aspectRatio(0.72f),
                    )
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(c.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(4.dp))
                        Text("共 ${localChapters.size} 话", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (lastChapter != null) {
                            Text("更新至${lastChapter.title}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (c.description.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(c.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        }
                        Spacer(Modifier.height(10.dp))
                        if (firstChapterWithPages != null) {
                            Button(onClick = { continueReading() }) {
                                Text(
                                    when {
                                        progressChapter != null -> "继续阅读 · ${progressChapter.title}"
                                        else -> "开始阅读"
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        } else {
                            Button(onClick = { if (localChapters.isEmpty()) addChapter() else localChapters.firstOrNull()?.let { onOpenChapter(it.chapter.id) } }) {
                                Text(if (localChapters.isEmpty()) "添加第一话" else "去添加图片")
                            }
                        }
                    }
                }
            }

            // ---- 章节目录标题 ----
            item(key = "chapter-header") {
                Row(
                    Modifier.fillMaxWidth().padding(top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("章节目录", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.weight(1f))
                    if (localChapters.size >= 2) {
                        TextButton(onClick = { reverse = !reverse }) {
                            Text(if (reverse) "倒序 ↓（点击切回正序）" else "正序 ↑（点击切换倒序）", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    TextButton(onClick = { addChapter() }) {
                        Icon(Icons.Default.Add, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(2.dp))
                        Text("添加话")
                    }
                }
            }

            if (localChapters.isEmpty()) {
                item(key = "chapter-empty") {
                    Column(
                        Modifier.fillMaxWidth().padding(vertical = 40.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text("还没有章节", style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "点击上方「添加话」创建第一话，然后批量导入图片",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                items(displayChapters, key = { it.chapter.id }) { item ->
                    ReorderableItem(reorderState, key = item.chapter.id, enabled = !reverse) { isDragging ->
                        ChapterRow(
                            item = item,
                            isDragging = isDragging,
                            dragEnabled = !reverse,
                            dragHandle = Modifier.draggableHandle(
                                onDragStopped = {
                                    scope.launch { repo.saveChapterOrder(localChapters.map { it.chapter.id }) }
                                },
                            ),
                            menuExpanded = menuChapterId == item.chapter.id,
                            onMenuClick = { menuChapterId = if (menuChapterId == item.chapter.id) null else item.chapter.id },
                            onDismissMenu = { menuChapterId = null },
                            onOpen = {
                                // 还没有图片的章节直接进入图片管理；有图片的进入阅读页
                                if (item.pageCount == 0) onOpenChapter(item.chapter.id) else onOpenReader(item.chapter.id)
                            },
                            onEdit = { menuChapterId = null; onOpenChapter(item.chapter.id) },
                            onRename = { menuChapterId = null; showRenameChapter = item },
                            onDelete = { menuChapterId = null; showDeleteChapter = item },
                        )
                    }
                }
                item(key = "chapter-tip") {
                    Text(
                        if (reverse) "倒序查看中，切换回正序后可拖动排序" else "按住左侧 ☰ 可拖动调整章节顺序",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
        }
    }

    if (showEditSheet) {
        ActionSheet(
            title = comic?.title,
            actions = listOf(
                SheetAction("编辑书名 / 简介") { showInfoDialog = true },
                SheetAction("更换封面") { coverPicker.launch(arrayOf("image/*")) },
                SheetAction("导出本漫画（ZIP 备份）") {
                    val c = comic
                    if (c != null) {
                        exportComicId = c.id
                        val safeTitle = c.title.replace(Regex("[\\\\/:*?\"<>|\\s]+"), "_").take(30).ifBlank { "漫画" }
                        exportLauncher.launch("$safeTitle-${Format.dateCompact(System.currentTimeMillis())}.zip")
                    }
                },
                SheetAction("删除漫画", destructive = true) { showDeleteComic = true },
            ),
            onDismiss = { showEditSheet = false },
        )
    }

    comic?.let { c ->
        if (showInfoDialog) {
            ComicInfoDialog(
                title = "编辑漫画",
                initialTitle = c.title,
                initialDesc = c.description,
                confirmText = "保存",
                onConfirm = { t, d -> scope.launch { repo.updateComicInfo(c.id, t, d) } },
                onDismiss = { showInfoDialog = false },
            )
        }
    }

    showRenameChapter?.let { item ->
        TextInputDialog(
            title = "重命名章节",
            label = "章节标题",
            initial = item.chapter.title,
            confirmText = "保存",
            onConfirm = { t -> scope.launch { repo.renameChapter(item.chapter.id, t) } },
            onDismiss = { showRenameChapter = null },
        )
    }

    showDeleteChapter?.let { item ->
        ConfirmDialog(
            title = "删除「${item.chapter.title}」",
            text = "该话的 ${item.pageCount} 张图片会一起进入回收站，保留 30 天，期间可以恢复。",
            confirmText = "删除",
            destructive = true,
            onConfirm = { scope.launch { repo.deleteChapter(item.chapter.id) } },
            onDismiss = { showDeleteChapter = null },
        )
    }

    if (showDeleteComic) {
        comic?.let { c ->
            ConfirmDialog(
                title = "删除《${c.title}》",
                text = "整本漫画（${localChapters.size} 话）会进入回收站，保留 30 天，期间可以恢复。",
                confirmText = "删除",
                destructive = true,
                onConfirm = {
                    scope.launch {
                        repo.deleteComic(c.id)
                        onBack()
                    }
                },
                onDismiss = { showDeleteComic = false },
            )
        }
    }
}

@Composable
private fun ChapterRow(
    item: ChapterWithCount,
    isDragging: Boolean,
    dragEnabled: Boolean,
    dragHandle: Modifier,
    menuExpanded: Boolean,
    onMenuClick: () -> Unit,
    onDismissMenu: () -> Unit,
    onOpen: () -> Unit,
    onEdit: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (isDragging) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surface,
        tonalElevation = if (isDragging) 6.dp else 0.dp,
        shadowElevation = if (isDragging) 8.dp else 0.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = dragHandle
                    .size(44.dp)
                    .then(if (!dragEnabled) Modifier else Modifier),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Default.Menu,
                    contentDescription = "拖动排序",
                    tint = if (dragEnabled) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.outlineVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(
                Modifier
                    .weight(1f)
                    .clickable(onClick = onOpen)
                    .padding(vertical = 10.dp),
            ) {
                Text(
                    item.chapter.title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "${item.pageCount}张",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Box {
                IconButton(onClick = onMenuClick) {
                    Icon(Icons.Default.MoreVert, "更多操作", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                DropdownMenu(expanded = menuExpanded, onDismissRequest = onDismissMenu) {
                    DropdownMenuItem(text = { Text("编辑图片与标题") }, onClick = onEdit)
                    DropdownMenuItem(text = { Text("重命名") }, onClick = onRename)
                    DropdownMenuItem(text = { Text("删除", color = MaterialTheme.colorScheme.error) }, onClick = onDelete)
                }
            }
        }
    }
}