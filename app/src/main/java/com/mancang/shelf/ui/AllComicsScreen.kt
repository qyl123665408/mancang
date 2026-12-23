package com.mancang.shelf.ui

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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mancang.shelf.data.ComicCard
import com.mancang.shelf.data.ImageStore
import com.mancang.shelf.data.ImportJob
import com.mancang.shelf.data.ImportJobChapter
import com.mancang.shelf.data.LibraryRepository
import kotlinx.coroutines.launch
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyGridState

/**
 * 底部导航第一栏「全部漫画」：展示设备本地所有有效漫画。
 *  - 所有漫画封面都进入漫画详情页；
 *  - 读者：搜索、浏览、进入详情；
 *  - 作者：额外可新建漫画、从文件夹 / ZIP / CBZ 批量导入、长按封面拖动调整作品原始顺序；
 *  - 2.1：搜索词、搜索开关与滚动位置由外层 [AllComicsUiState] 保留，进入详情再返回时回到原来的位置；
 *    存在未完成的导入任务时顶部显示「继续 / 丢弃」横幅。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun AllComicsScreen(
    repo: LibraryRepository,
    imageStore: ImageStore,
    isAuthor: Boolean,
    uiState: AllComicsUiState,
    pendingJob: ImportJob?,
    onOpenComic: (Long) -> Unit,
    onCreateComic: () -> Unit,
    onImportFolder: () -> Unit,
    onImportZip: () -> Unit,
    onImportOneClickZip: () -> Unit = {},
    onResumeImport: () -> Unit,
    onDiscardImport: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val cards by repo.observeCards().collectAsStateWithLifecycle(initialValue = emptyList())

    var localCards by remember { mutableStateOf<List<ComicCard>>(emptyList()) }
    val searchActive = uiState.searchActive
    val query = uiState.query

    val gridState = rememberLazyGridState(
        initialFirstVisibleItemIndex = uiState.firstIndex,
        initialFirstVisibleItemScrollOffset = uiState.firstOffset,
    )
    DisposableEffect(Unit) {
        onDispose {
            uiState.firstIndex = gridState.firstVisibleItemIndex
            uiState.firstOffset = gridState.firstVisibleItemScrollOffset
            uiState.firstComicId = localCards.getOrNull(gridState.firstVisibleItemIndex - 1)?.comic?.id
        }
    }
    // 列表刷新（排序 / 新增 / 删除）后：如果离开前首个可见的作品还在，回到它；已被删除则回落到最近的有效位置
    var restoredOnce by remember { mutableStateOf(false) }
    LaunchedEffect(localCards.size) {
        if (!restoredOnce && localCards.isNotEmpty()) {
            restoredOnce = true
            val key = uiState.firstComicId
            if (key != null) {
                val idx = localCards.indexOfFirst { it.comic.id == key }
                if (idx >= 0 && gridState.firstVisibleItemIndex != idx + 1) {
                    gridState.scrollToItem(idx + 1)
                }
            }
        }
    }

    val reorderState = rememberReorderableLazyGridState(gridState) { from, to ->
        if (!isAuthor) return@rememberReorderableLazyGridState
        val fromId = from.key as? Long
        val toId = to.key as? Long
        if (fromId != null && toId != null) {
            val list = localCards.toMutableList()
            val fi = list.indexOfFirst { it.comic.id == fromId }
            val ti = list.indexOfFirst { it.comic.id == toId }
            if (fi >= 0 && ti >= 0 && fi != ti) {
                list.add(ti, list.removeAt(fi))
                localCards = list
            }
        }
    }
    LaunchedEffect(cards) {
        if (!reorderState.isAnyItemDragging) localCards = cards
    }

    val keyword = query.trim()
    val filtered = if (keyword.isEmpty()) localCards else localCards.filter {
        it.comic.title.contains(keyword, ignoreCase = true) || it.comic.description.contains(keyword, ignoreCase = true)
    }

    fun saveOrder() {
        scope.launch {
            runCatching { repo.saveComicOrder(localCards.map { it.comic.id }) }
                .onFailure { snackbarHostState.showSnackbar(it.message ?: "保存顺序失败") }
        }
    }

    var fabMenuOpen by remember { mutableStateOf(false) }
    if (fabMenuOpen) {
        ActionSheet(
            title = "添加漫画",
            actions = listOf(
                SheetAction("新建漫画（手动添加章节与图片）") { fabMenuOpen = false; onCreateComic() },
                SheetAction("从文件夹导入（每章一个文件夹）") { fabMenuOpen = false; onImportFolder() },
                SheetAction("从 ZIP / CBZ 压缩包导入") { fabMenuOpen = false; onImportZip() },
            SheetAction("一键导入 ZIP（追加到已有漫画，按文件名话号定位空位）") { fabMenuOpen = false; onImportOneClickZip() },
            ),
            onDismiss = { fabMenuOpen = false },
        )
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            if (searchActive) {
                Surface(color = MaterialTheme.colorScheme.surface) {
                    Row(
                        Modifier.fillMaxWidth().statusBarsPadding().padding(start = 4.dp, end = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = { uiState.searchActive = false; uiState.query = "" }) {
                            Icon(Icons.Default.ArrowBack, "关闭搜索")
                        }
                        OutlinedTextField(
                            value = query,
                            onValueChange = { uiState.query = it },
                            placeholder = { Text("搜索书名或简介") },
                            singleLine = true,
                            shape = RoundedCornerShape(24.dp),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            } else {
                TopAppBar(
                    title = { Text("漫藏", fontWeight = FontWeight.Bold) },
                    actions = {
                        IconButton(onClick = { uiState.searchActive = true }) { Icon(Icons.Default.Search, "搜索") }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                )
            }
        },
        floatingActionButton = {
            if (isAuthor && !searchActive) {
                ExtendedFloatingActionButton(
                    onClick = { fabMenuOpen = true },
                    icon = { Icon(Icons.Default.Add, null) },
                    text = { Text("新建 / 导入") },
                )
            }
        },
    ) { padding ->
        if (localCards.isEmpty() && keyword.isEmpty() && !searchActive) {
            EmptyAllComics(
                isAuthor = isAuthor,
                modifier = Modifier.padding(padding).fillMaxSize(),
                onCreate = onCreateComic,
                onImportFolder = onImportFolder,
                onImportZip = onImportZip,
                onImportOneClickZip = onImportOneClickZip,
                pendingJob = pendingJob,
                onResumeImport = onResumeImport,
                onDiscardImport = onDiscardImport,
            )
        } else {
            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Fixed(3),
                modifier = Modifier.padding(padding).fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 112.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (isAuthor && pendingJob != null) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "pending-import") {
                        PendingImportBanner(pendingJob, onResumeImport, onDiscardImport)
                    }
                }
                item(span = { GridItemSpan(maxLineSpan) }, key = "all-header") {
                    Row(
                        Modifier.fillMaxWidth().padding(top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            if (keyword.isEmpty()) "全部漫画" else "搜索结果（${filtered.size}）",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        if (keyword.isEmpty() && isAuthor) {
                            Text(
                                " · 长按封面可拖动排序",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 4.dp),
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        if (keyword.isEmpty()) {
                            Text(
                                "共 ${localCards.size} 本",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                itemsIndexed(filtered, key = { _, card -> card.comic.id }) { _, card ->
                    ReorderableItem(reorderState, key = card.comic.id, enabled = isAuthor && keyword.isEmpty()) { isDragging ->
                        val dragModifier = if (isAuthor && keyword.isEmpty()) {
                            Modifier.longPressDraggableHandle(enabled = !searchActive, onDragStopped = { saveOrder() })
                        } else {
                            Modifier
                        }
                        ComicCardItem(
                            card = card,
                            imageStore = imageStore,
                            isDragging = isDragging,
                            modifier = dragModifier,
                            onClick = { onOpenComic(card.comic.id) },
                        )
                    }
                }
                if (filtered.isEmpty() && keyword.isNotEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Box(Modifier.fillMaxWidth().padding(top = 56.dp), contentAlignment = Alignment.Center) {
                            Text("没有找到包含「$keyword」的漫画", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

/** 未完成的导入任务横幅：继续 / 丢弃。 */
@Composable
private fun PendingImportBanner(job: ImportJob, onResume: () -> Unit, onDiscard: () -> Unit) {
    val done = job.chapters.count { it.status == ImportJobChapter.STATUS_STAGED }
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Text(
                "未完成的导入任务",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            Text(
                "《${job.title.ifBlank { job.sourceName }}》 · 已完成 $done / ${job.chapters.size} 话",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            Row {
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDiscard) { Text("丢弃") }
                TextButton(onClick = onResume) { Text("继续导入") }
            }
        }
    }
}

@Composable
private fun ComicCardItem(
    card: ComicCard,
    imageStore: ImageStore,
    isDragging: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier
            .fillMaxWidth()
            .graphicsLayer {
                if (isDragging) {
                    scaleX = 1.06f
                    scaleY = 1.06f
                    shadowElevation = 14f
                }
            }
            .clip(RoundedCornerShape(14.dp))
            .background(if (isDragging) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(3.dp),
    ) {
        CoverImage(coverFileFor(card, imageStore), Modifier.fillMaxWidth().aspectRatio(0.72f))
        Spacer(Modifier.height(6.dp))
        Text(
            card.comic.title,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            "更新 ${card.effectiveChapterCount} 话",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun EmptyAllComics(
    isAuthor: Boolean,
    modifier: Modifier = Modifier,
    onCreate: () -> Unit,
    onImportFolder: () -> Unit,
    onImportZip: () -> Unit,
    onImportOneClickZip: () -> Unit,
    pendingJob: ImportJob?,
    onResumeImport: () -> Unit,
    onDiscardImport: () -> Unit,
) {
    Column(
        modifier.padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (isAuthor && pendingJob != null) {
            PendingImportBanner(pendingJob, onResumeImport, onDiscardImport)
            Spacer(Modifier.height(20.dp))
        }
        Text("📚", style = MaterialTheme.typography.displayMedium)
        Spacer(Modifier.height(12.dp))
        Text("还没有漫画作品", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        if (isAuthor) {
            Text(
                "点击右下角「新建 / 导入」创建作品，或批量导入已有的漫画文件夹 / ZIP / CBZ",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onCreate) { Text("新建漫画") }
                TextButton(onClick = onImportFolder) { Text("从文件夹导入") }
                TextButton(onClick = onImportZip) { Text("从 ZIP / CBZ 导入") }
                TextButton(onClick = onImportOneClickZip) { Text("一键导入 ZIP 到已有漫画") }
            }
        } else {
            Text(
                "请切换到作者模式后创建漫画作品",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "（「我的」→ 作者 / 读者模式）",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}