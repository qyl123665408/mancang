package com.mancang.shelf.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.mancang.shelf.data.BackupManager
import com.mancang.shelf.data.ChapterAutoThumbService
import com.mancang.shelf.data.ChapterCoverMode
import java.io.File
import com.mancang.shelf.data.ChapterWithInfo
import com.mancang.shelf.data.ComicCard
import com.mancang.shelf.data.ImageStore
import com.mancang.shelf.data.LibraryRepository
import com.mancang.shelf.data.ReadState
import com.mancang.shelf.util.Format
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

private sealed interface CardUi {
    data object Loading : CardUi
    data object Missing : CardUi
    data class Loaded(val card: ComicCard) : CardUi
}

/**
 * 漫画详情页（2.0）：
 *  - 顶栏：返回 / 居中书名 / 目录跳转 / 作者「更多」（编辑漫画、导出 ZIP、删除漫画）；
 *  - 大图：约 40% 屏高的详情大图（回退顺序 detail → shelf → 第一话首图 → 占位），底部渐隐到页面背景，点击全屏放大；
 *  - 双等宽按钮：描边「加入书架 / ✓ 已加入书架」（点已加入需确认移出，只取消关联不动作品）+ 实心「立即阅读 / 继续阅读」（无可读章节置灰）；
 *  - 简介：5 行折叠、保留换行、空时「暂无简介」、作者可点「编辑」；
 *  - 最新章节行 + 带缩略图的章节目录（正倒序、章节名搜索、阅读状态、定位上次阅读、整行进阅读、空章节提示暂无内容、作者可拖拽排序 / 编辑 / 重命名 / 删除 / 添加话）。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun DetailScreen(
    comicId: Long,
    repo: LibraryRepository,
    imageStore: ImageStore,
    backup: BackupManager,
    isAuthor: Boolean,
    uiState: DetailUiState,
    onBack: () -> Unit,
    onOpenReader: (comicId: Long, chapterId: Long) -> Unit,
    onOpenFullReader: (comicId: Long) -> Unit = {},
    onOpenChapter: (chapterId: Long) -> Unit,
    onOpenChapterCover: (chapterId: Long) -> Unit,
    onOpenBatchChapterCover: (comicId: Long) -> Unit = {},
    onAppendFolder: (comicId: Long) -> Unit,
    onAppendZip: (comicId: Long) -> Unit,
    onOneClickZip: (comicId: Long) -> Unit = {},
    onEditComic: (comicId: Long) -> Unit,
    onInsertImages: (comicId: Long, anchor: com.mancang.shelf.util.ChapterNumbering.InsertPoint?, locked: Boolean) -> Unit = { _, _, _ -> },
    onInsertZip: (comicId: Long, anchor: com.mancang.shelf.util.ChapterNumbering.InsertPoint?, locked: Boolean) -> Unit = { _, _, _ -> },
    /** 3.4：人物优先章节缩略图服务（离线人物检测 + 派生缓存） */
    autoThumbs: ChapterAutoThumbService? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    fun toast(msg: String) { scope.launch { snackbarHostState.showSnackbar(msg) } }

    val cardUi by produceState<CardUi>(CardUi.Loading, comicId) {
        repo.observeCard(comicId).collect { c ->
            value = if (c == null) CardUi.Missing else CardUi.Loaded(c)
        }
    }
    val chapters by repo.observeChaptersWithInfo(comicId).collectAsStateWithLifecycle(initialValue = emptyList())
    val progress by repo.observeProgress(comicId).collectAsStateWithLifecycle(initialValue = null)
    val shelfAddedAt by repo.observeShelfAdded(comicId).collectAsStateWithLifecycle(initialValue = null)
    val inShelf = shelfAddedAt != null

    val card = (cardUi as? CardUi.Loaded)?.card
    val effectiveChapters = remember(chapters) { chapters.filter { it.pageCount > 0 } }
    val latestChapter = effectiveChapters.lastOrNull()
    val canRead = effectiveChapters.isNotEmpty()
    val hasProgress = progress != null && chapters.any { it.chapter.id == progress?.chapterId && it.pageCount > 0 }
    val heroFile = detailHeroFileFor(card?.comic, card?.firstPageFile, imageStore)

    // 2.1：展开状态、排序、章节搜索与滚动位置保存在 DetailUiState（由外层按漫画 id 保存），
    // 进入阅读 / 编辑章节 / 设置章节封面再返回时保持离开时的状态
    val descExpanded = uiState.descExpanded
    val orderAsc = uiState.orderAsc
    val searchVisible = uiState.searchActive
    val searchQuery = uiState.query
    var descOverflow by remember { mutableStateOf(false) }
    var localOrder by remember { mutableStateOf<List<ChapterWithInfo>?>(null) }
    var showFullImage by remember { mutableStateOf(false) }
    var topMenuOpen by remember { mutableStateOf(false) }
    var appendMenuOpen by remember { mutableStateOf(false) }
    var addChapterMenuOpen by remember { mutableStateOf(false) }
    var insertSourceAnchor by remember { mutableStateOf<Pair<Long, com.mancang.shelf.util.ChapterNumbering.InsertPoint>?>(null) }
    var chapterMenuFor by remember { mutableStateOf<ChapterWithInfo?>(null) }
    var renameFor by remember { mutableStateOf<ChapterWithInfo?>(null) }
    var deleteChapterFor by remember { mutableStateOf<ChapterWithInfo?>(null) }
    var confirmRemoveShelf by remember { mutableStateOf(false) }
    var confirmDeleteComic by remember { mutableStateOf(false) }
    var exportResult by remember { mutableStateOf<String?>(null) }
    var exportBusy by remember { mutableStateOf(false) }

    // 章节列表（正序 / 倒序 + 章节名筛选）；拖拽中优先使用本地顺序
    val displayed = remember(chapters, orderAsc, searchQuery) {
        val q = searchQuery.trim()
        val filtered = if (q.isEmpty()) chapters else chapters.filter { it.chapter.title.contains(q, ignoreCase = true) }
        if (orderAsc) filtered else filtered.reversed()
    }
    val listForDisplay = localOrder ?: displayed
    val canReorder = isAuthor && orderAsc && searchQuery.isBlank()
    val headerCount = if (searchVisible) 7 else 6
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = uiState.firstIndex,
        initialFirstVisibleItemScrollOffset = uiState.firstOffset,
    )
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose {
            uiState.firstIndex = listState.firstVisibleItemIndex
            uiState.firstOffset = listState.firstVisibleItemScrollOffset
            uiState.firstChapterId = listForDisplay.getOrNull(listState.firstVisibleItemIndex - headerCount)?.chapter?.id
        }
    }

    fun persistOrder() {
        val ord = localOrder ?: return
        localOrder = null
        if (isAuthor && orderAsc && searchQuery.isBlank()) {
            scope.launch {
                runCatching { repo.saveChapterOrder(ord.map { it.chapter.id }) }
                    .onFailure { toast("保存顺序失败：${it.message ?: "未知错误"}") }
            }
        }
    }

    val reorderState = rememberReorderableLazyListState(listState) { from, to ->
        val f = from.index - headerCount
        val t = to.index - headerCount
        val base = (localOrder ?: displayed).toMutableList()
        if (f in base.indices && t in base.indices && f != t) {
            base.add(t, base.removeAt(f))
            localOrder = base
        }
    }

    // 2.1：单个作品导出先写到应用缓存临时文件（带完成的 ZIP 核对），成功后再复制到作者选择的位置
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) {
            exportBusy = true
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    val tmpDir = imageStore.restoreTmpDir.apply { mkdirs() }
                    val tmp = java.io.File(tmpDir, "export_${System.currentTimeMillis()}.zip")
                    try {
                        val summary = backup.export(listOf(comicId), tmp) { }
                        val out = runCatching { context.contentResolver.openOutputStream(uri) }.getOrNull()
                            ?: return@withContext "无法写入所选位置，导出未完成"
                        out.use { o -> tmp.inputStream().use { i -> i.copyTo(o) } }
                        "已导出《${card?.comic?.title ?: ""}》：${summary.comicCount} 本 · ${summary.chapterCount} 话 · ${summary.pageCount} 张图（${BackupManager.formatBytes(summary.fileBytes)}）"
                    } catch (e: Exception) {
                        "导出失败：${e.message ?: "未知错误"}"
                    } finally {
                        runCatching { tmp.delete() }
                    }
                }
                exportBusy = false
                exportResult = result
            }
        }
    }

    fun requestOpenChapter(c: ChapterWithInfo) {
        if (c.pageCount <= 0) {
            toast("该话暂无内容")
        } else {
            onOpenReader(comicId, c.chapter.id)
        }
    }

    fun scrollToLastRead() {
        val targetId = progress?.chapterId ?: run {
            toast("还没有阅读记录")
            return
        }
        val idx = listForDisplay.indexOfFirst { it.chapter.id == targetId }
        if (idx < 0) {
            toast("当前列表中没有上次阅读的章节")
        } else {
            scope.launch { listState.animateScrollToItem(headerCount + idx) }
        }
    }

    if (showFullImage && heroFile != null) {
        FullImagePreview(model = heroFile, onClose = { showFullImage = false })
        return
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        card?.comic?.title ?: "",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = FontWeight.SemiBold,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") }
                },
                actions = {
                    if (card != null) {
                        IconButton(onClick = {
                            scope.launch { listState.animateScrollToItem(4) }
                        }) { Icon(Icons.AutoMirrored.Filled.List, "跳转到目录") }
                    }
                    if (isAuthor && card != null) {
                        IconButton(onClick = { topMenuOpen = true }) { Icon(Icons.Default.MoreVert, "更多") }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        when (val ui = cardUi) {
            CardUi.Loading -> Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            CardUi.Missing -> Column(
                Modifier.padding(padding).fillMaxSize().padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("这本漫画不存在或已被删除", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(12.dp))
                TextButton(onClick = onBack) { Text("返回") }
            }
            is CardUi.Loaded -> {
                val comic = ui.card.comic
                val description = comic.description
                LazyColumn(
                    state = listState,
                    modifier = Modifier.padding(padding).fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 32.dp),
                ) {
                    // ---------- 详情大图 ----------
                    item(key = "hero") {
                        val heroHeight = (LocalConfiguration.current.screenHeightDp * 0.40f).dp
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(heroHeight)
                                .clickable(enabled = heroFile != null) { showFullImage = true },
                        ) {
                            if (heroFile != null) {
                                val model = ImageRequest.Builder(context).data(heroFile).crossfade(true).build()
                                // 背景层：同一张图裁切填满 + 模糊 + 降透明，竖图两侧不再是生硬黑边
                                AsyncImage(
                                    model = model,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.matchParentSize().blur(24.dp),
                                )
                                Box(Modifier.matchParentSize().background(MaterialTheme.colorScheme.background.copy(alpha = 0.35f)))
                                // 前景层：完整展示整张图（Fit 居中）
                                AsyncImage(
                                    model = ImageRequest.Builder(context).data(heroFile).crossfade(true).build(),
                                    contentDescription = "详情大图，点击放大",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.matchParentSize(),
                                )
                            } else {
                                Box(Modifier.matchParentSize().background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
                                    Text("暂无封面", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            // 底部渐隐到页面背景
                            Box(
                                Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(88.dp).background(
                                    Brush.verticalGradient(listOf(Color.Transparent, MaterialTheme.colorScheme.background))
                                )
                            )
                        }
                    }

                    // ---------- 双等宽按钮 ----------
                    item(key = "actions") {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            OutlinedButton(
                                onClick = {
                                    if (inShelf) {
                                        confirmRemoveShelf = true
                                    } else {
                                        scope.launch {
                                            runCatching { repo.addToShelf(comicId) }
                                                .onSuccess { toast("已加入我的书架") }
                                                .onFailure { toast("加入书架失败：${it.message ?: "未知错误"}") }
                                        }
                                    }
                                },
                                modifier = Modifier.weight(1f),
                            ) { Text(if (inShelf) "✓ 已加入书架" else "＋ 加入书架", maxLines = 1) }
                            Button(
                                onClick = {
                                    scope.launch {
                                        val target = runCatching { repo.resolveContinue(comicId) }.getOrNull()
                                        if (target != null) onOpenReader(comicId, target.chapterId) else toast("暂无可阅读的章节")
                                    }
                                },
                                enabled = canRead,
                                modifier = Modifier.weight(1f),
                            ) { Text(if (hasProgress) "继续阅读" else "立即阅读", maxLines = 1) }
                        }
                    }

                    // ---------- 简介 ----------
                    item(key = "desc") {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "简介",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f),
                                )
                                if (isAuthor) {
                                    TextButton(
                                        onClick = { onEditComic(comicId) },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                    ) { Text("编辑") }
                                }
                            }
                            if (description.isBlank()) {
                                Text("暂无简介", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            } else {
                                Text(
                                    description,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = if (descExpanded) Int.MAX_VALUE else 5,
                                    overflow = TextOverflow.Ellipsis,
                                    onTextLayout = { res -> if (!descExpanded) descOverflow = res.hasVisualOverflow },
                                )
                                if (descOverflow || descExpanded) {
                                    TextButton(
                                        onClick = { uiState.descExpanded = !descExpanded },
                                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                                    ) { Text(if (descExpanded) "收起 ∧" else "展开 ∨", style = MaterialTheme.typography.labelMedium) }
                                }
                            }
                        }
                    }

                    // ---------- 最新章节 ----------
                    item(key = "latest") {
                        val latest = latestChapter
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable(enabled = latest != null) { if (latest != null) onOpenReader(comicId, latest.chapter.id) }
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("◷ 最新", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(10.dp))
                            Text(
                                latest?.chapter?.title ?: "暂未更新",
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (latest == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (latest != null) Text("＞", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }

                    // ---------- 3.4 全集连续阅读与自动播放（独立入口，位于最新章节下方、章节目录上方） ----------
                    item(key = "full") {
                        Surface(
                            color = if (canRead) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp)
                                .clickable(enabled = canRead) { onOpenFullReader(comicId) },
                        ) {
                            Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        "▶ 全集 · 连续阅读与自动播放",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (canRead) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(
                                        if (canRead) "全部 ${chapters.count { it.pageCount > 0 }} 话首尾相接，可调速度自动向下滚动" else "暂无可阅读的章节",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (canRead) Text("＞", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    // ---------- 目录头部 ----------
                    item(key = "dir-header") {
                        Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("章节目录", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        "共 ${chapters.size} 话",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                TextButton(onClick = {
                                    uiState.searchActive = !searchVisible
                                    if (!searchVisible) uiState.query = ""
                                }) {
                                    Text(if (searchVisible) "取消搜索" else "搜索章节", style = MaterialTheme.typography.labelMedium)
                                }
                                TextButton(onClick = {
                                    if (localOrder == null) uiState.orderAsc = !orderAsc
                                }, enabled = localOrder == null) {
                                    Text(if (orderAsc) "正序 ⇅" else "倒序 ⇅", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TextButton(onClick = { scrollToLastRead() }, contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)) {
                                    Text("定位上次阅读", style = MaterialTheme.typography.labelMedium)
                                }
                                if (isAuthor) {
                                    Spacer(Modifier.width(4.dp))
                                    TextButton(
                                        onClick = { onOpenBatchChapterCover(comicId) },
                                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                                    ) { Text("批量缩略图", style = MaterialTheme.typography.labelMedium) }
                                    Spacer(Modifier.width(4.dp))
                                    TextButton(
                                        onClick = { addChapterMenuOpen = true },
                                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                                    ) { Text("＋ 添加话", style = MaterialTheme.typography.labelMedium) }
                                }
                            }
                        }
                    }

                    if (searchVisible) {
                        item(key = "dir-search") {
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { uiState.query = it },
                                placeholder = { Text("搜索章节名") },
                                leadingIcon = { Icon(Icons.Default.Search, null) },
                                trailingIcon = {
                                    if (searchQuery.isNotEmpty()) {
                                        IconButton(onClick = { uiState.query = "" }) { Icon(Icons.Default.Close, "清空") }
                                    }
                                },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                            )
                        }
                    }

                    if (listForDisplay.isEmpty()) {
                        item(key = "ch-empty") {
                            Text(
                                if (searchQuery.isNotBlank()) "没有匹配的章节"
                                else if (isAuthor) "还没有章节，点上方「＋ 添加话」开始创建"
                                else "这本漫画还没有可阅读的章节",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 20.dp),
                            )
                        }
                    } else {
                        itemsIndexed(listForDisplay, key = { _, c -> "ch-${c.chapter.id}" }) { _, c ->
                            ReorderableItem(reorderState, key = "ch-${c.chapter.id}", enabled = canReorder) { _ ->
                                ChapterRow(
                                    c = c,
                                    imageStore = imageStore,
                                    repo = repo,
                                    autoThumbs = autoThumbs,
                                    isAuthor = isAuthor,
                                    canReorder = canReorder,
                                    onOpen = { requestOpenChapter(c) },
                                    onMenu = { chapterMenuFor = c },
                                    dragHandleModifier = Modifier.draggableHandle(
                                        enabled = canReorder,
                                        onDragStopped = { persistOrder() },
                                    ),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // ---------- 弹窗：移出书架 ----------
    if (confirmRemoveShelf) {
        ConfirmDialog(
            title = "移出书架？",
            text = "移出后只取消它在「我的书架」里的展示，漫画作品、章节、图片和阅读记录都会保留，仍可在「全部漫画」中查看和阅读。",
            confirmText = "移出",
            onConfirm = {
                confirmRemoveShelf = false
                scope.launch {
                    runCatching { repo.removeFromShelf(comicId) }
                        .onSuccess { toast("已移出书架") }
                        .onFailure { toast("移出失败：${it.message ?: "未知错误"}") }
                }
            },
            onDismiss = { confirmRemoveShelf = false },
        )
    }

    // ---------- 弹窗：删除漫画 ----------
    if (confirmDeleteComic) {
        val title = card?.comic?.title ?: ""
        ConfirmDialog(
            title = "删除《$title》？",
            text = "这本漫画的全部章节和图片会进入回收站，保留 30 天，可在「我的 → 数据管理 → 回收站」恢复或彻底删除。",
            confirmText = "删除",
            destructive = true,
            onConfirm = {
                confirmDeleteComic = false
                scope.launch {
                    runCatching { repo.deleteComic(comicId) }
                        .onSuccess { onBack() }
                        .onFailure { toast("删除失败：${it.message ?: "未知错误"}") }
                }
            },
            onDismiss = { confirmDeleteComic = false },
        )
    }

    // ---------- 重命名章节 ----------
    renameFor?.let { c ->
        TextInputDialog(
            title = "重命名章节",
            label = "章节名称",
            initial = c.chapter.title,
            confirmText = "保存",
            onConfirm = { newTitle ->
                renameFor = null
                scope.launch {
                    runCatching { repo.renameChapter(c.chapter.id, newTitle) }
                        .onFailure { toast("重命名失败：${it.message ?: "未知错误"}") }
                }
            },
            onDismiss = { renameFor = null },
        )
    }

    // ---------- 删除章节 ----------
    deleteChapterFor?.let { c ->
        ConfirmDialog(
            title = "删除「${c.chapter.title}」？",
            text = "这一话及其全部图片会进入回收站，保留 30 天，可在「我的 → 数据管理 → 回收站」恢复。",
            confirmText = "删除",
            destructive = true,
            onConfirm = {
                deleteChapterFor = null
                scope.launch {
                    runCatching { repo.deleteChapter(c.chapter.id) }
                        .onSuccess { toast("已移入回收站") }
                        .onFailure { toast("删除失败：${it.message ?: "未知错误"}") }
                }
            },
            onDismiss = { deleteChapterFor = null },
        )
    }

    // ---------- 作者：顶栏更多菜单 ----------
    if (topMenuOpen && card != null) {
        ActionSheet(
            title = card.comic.title,
            actions = listOf(
                SheetAction("编辑漫画（封面 / 简介）") { onEditComic(comicId) },
                SheetAction("批量设置章节缩略图（图片 / ZIP）…") { topMenuOpen = false; onOpenBatchChapterCover(comicId) },
                SheetAction("批量追加章节（从文件夹 / ZIP / CBZ）") { appendMenuOpen = true },
                SheetAction("一键导入 ZIP（按话号定位）") { topMenuOpen = false; onOneClickZip(comicId) },
                SheetAction("导出这本书（备份 ZIP）") {
                    val safe = card.comic.title.replace(Regex("[\\\\/:*?\"<>|\\s]+"), "_").ifBlank { "漫画" }
                    exportLauncher.launch("$safe-${Format.dateCompact(System.currentTimeMillis())}.zip")
                },
                SheetAction("删除漫画（移入回收站）", destructive = true) { confirmDeleteComic = true },
            ),
            onDismiss = { topMenuOpen = false },
        )
    }
    if (appendMenuOpen && card != null) {
        ActionSheet(
            title = "给《${card.comic.title}》追加章节",
            actions = listOf(
                SheetAction("从文件夹追加（每个文件夹一话，追加到末尾）") { onAppendFolder(comicId) },
                SheetAction("从 ZIP / CBZ 追加章节（可多选，每个单话包以包名为话名）") { onAppendZip(comicId) },
            ),
            onDismiss = { appendMenuOpen = false },
        )
    }

    // ---------- 作者：「＋ 添加话」──────────
    if (addChapterMenuOpen && card != null) {
        ActionSheet(
            title = "添加一话",
            actions = listOf(
                SheetAction("新建空白话（末尾，稍后编辑图片）") {
                    addChapterMenuOpen = false
                    scope.launch {
                        runCatching { repo.addChapter(comicId) }
                            .onSuccess { newId -> onOpenChapter(newId) }
                            .onFailure { toast("添加失败：${it.message ?: "未知错误"}") }
                    }
                },
                SheetAction("从图片新建一话（可选末尾或中间插入）") {
                    addChapterMenuOpen = false
                    onInsertImages(comicId, null, false)
                },
                SheetAction("从单话 ZIP / CBZ 新建一话（可选末尾或中间插入）") {
                    addChapterMenuOpen = false
                    onInsertZip(comicId, null, false)
                },
            ),
            onDismiss = { addChapterMenuOpen = false },
        )
    }

    // ---------- 作者：章节菜单「在此话前 / 后插入」→ 选择图片来源 ----------
    insertSourceAnchor?.let { (chapterId, anchor) ->
        val title = chapterMenuFor?.chapter?.title ?: chapters.firstOrNull { it.chapter.id == chapterId }?.chapter?.title ?: "章节"
        val posText = if (anchor is com.mancang.shelf.util.ChapterNumbering.InsertPoint.Before) "「$title」之前" else "「$title」之后"
        ActionSheet(
            title = "在 $posText 插入新话",
            actions = listOf(
                SheetAction("从相册 / 文件选择图片") {
                    insertSourceAnchor = null
                    onInsertImages(comicId, anchor, true)
                },
                SheetAction("选择单话 ZIP / CBZ 压缩包") {
                    insertSourceAnchor = null
                    onInsertZip(comicId, anchor, true)
                },
            ),
            onDismiss = { insertSourceAnchor = null },
        )
    }

    // ---------- 作者：章节行末菜单 ----------
    chapterMenuFor?.let { c ->
        ActionSheet(
            title = c.chapter.title,
            actions = listOf(
                SheetAction("编辑章节与图片") { onOpenChapter(c.chapter.id) },
                SheetAction("设置章节封面…") { onOpenChapterCover(c.chapter.id) },
                SheetAction("在此话前插入…") {
                    insertSourceAnchor = c.chapter.id to com.mancang.shelf.util.ChapterNumbering.InsertPoint.Before(c.chapter.id)
                    chapterMenuFor = null
                },
                SheetAction("在此话后插入…") {
                    insertSourceAnchor = c.chapter.id to com.mancang.shelf.util.ChapterNumbering.InsertPoint.After(c.chapter.id)
                    chapterMenuFor = null
                },
                SheetAction("重命名") { renameFor = c },
                SheetAction("删除这一话", destructive = true) { deleteChapterFor = c },
            ),
            onDismiss = { chapterMenuFor = null },
        )
    }

    // ---------- 单本导出结果 ----------
    exportResult?.let { msg ->
        AlertDialog(
            onDismissRequest = { exportResult = null },
            title = { Text(if (msg.startsWith("已导出")) "导出成功" else "导出未能完成") },
            text = { Text(msg) },
            confirmButton = { TextButton(onClick = { exportResult = null }) { Text("好的") } },
        )
    }
}

@Composable
private fun ChapterRow(
    c: ChapterWithInfo,
    imageStore: ImageStore,
    repo: LibraryRepository,
    autoThumbs: ChapterAutoThumbService?,
    isAuthor: Boolean,
    canReorder: Boolean,
    onOpen: () -> Unit,
    onMenu: () -> Unit,
    dragHandleModifier: Modifier,
) {
    // 3.4：默认模式=自动·人物优先（从倒数第二张起逐张离线找人物，命中即裁 3:4 480×640）；
    // 自选封面文件缺失时回退新默认；还没生成好 / 无人物时先显示旧规则「倒数第二张无裁剪」占位，再异步替换。
    val mode = c.chapter.chapterCoverMode
    val customMissing = mode == ChapterCoverMode.CUSTOM &&
        (c.chapter.chapterCoverFileName.isNullOrBlank() || !imageStore.coverFile(c.chapter.chapterCoverFileName!!).let { it.exists() && it.length() > 0 })
    val wantAutoPerson = autoThumbs != null && (mode == ChapterCoverMode.AUTO_PERSON || customMissing)
    var autoThumb by remember(c.chapter.id) { mutableStateOf<File?>(null) }
    LaunchedEffect(wantAutoPerson, c.chapter.id, c.pageCount, c.thumbPageFile, c.firstPageFile) {
        if (!wantAutoPerson || autoThumbs == null) {
            autoThumb = null
            return@LaunchedEffect
        }
        // 仅在章节缩略图即将显示（本行进入组合）时排队；行离开屏幕自动取消协程
        val pages = withContext(Dispatchers.IO) {
            runCatching { repo.listPages(c.chapter.id) }.getOrNull().orEmpty().filter { imageStore.pageFile(it.fileName).exists() }
        }
        if (pages.isEmpty()) {
            autoThumb = null
            return@LaunchedEffect
        }
        autoThumb = autoThumbs.loadOrGenerate(c.chapter.id, pages)
    }
    val cover = chapterCoverFor(c, imageStore, if (wantAutoPerson) autoThumb else null)
    val thumb = cover.file
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .padding(start = if (isAuthor) 4.dp else 16.dp, end = if (isAuthor) 4.dp else 16.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (isAuthor) {
            Box(
                Modifier.width(30.dp).height(56.dp).then(dragHandleModifier),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Default.Menu,
                    contentDescription = "拖动排序",
                    tint = if (canReorder) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.outlineVariant,
                )
            }
        }
        CoverImage(thumb, Modifier.width(42.dp).aspectRatio(0.75f))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                c.chapter.title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                if (c.pageCount == 0) "暂无内容" else "${c.pageCount} 张图片",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (isAuthor && cover.fallback) {
                Text(
                    "自选封面缺失，已回退默认",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
        ChapterStateBadge(c.readState)
        if (isAuthor) {
            IconButton(onClick = onMenu) {
                Icon(Icons.Default.MoreVert, "章节菜单", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            Spacer(Modifier.width(4.dp))
        }
    }
}

@Composable
private fun ChapterStateBadge(state: Int) {
    val (label, fg, bg) = when (state) {
        ReadState.READ -> Triple("已读", MaterialTheme.colorScheme.secondary, MaterialTheme.colorScheme.secondaryContainer)
        ReadState.READING -> Triple("阅读中", MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primaryContainer)
        else -> Triple("未读", MaterialTheme.colorScheme.onSurfaceVariant, MaterialTheme.colorScheme.surfaceVariant)
    }
    Surface(shape = RoundedCornerShape(6.dp), color = bg, contentColor = fg) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

/** 点击详情大图后的全屏放大预览：黑底 Fit 居中，点击图片或左上角返回键关闭，返回后仍停留在详情页。 */
@Composable
private fun FullImagePreview(model: Any, onClose: () -> Unit) {
    BackHandler { onClose() }
    val context = LocalContext.current
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AsyncImage(
            model = ImageRequest.Builder(context).data(model).crossfade(true).build(),
            contentDescription = "详情大图全屏预览",
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) { detectTapGestures(onTap = { onClose() }) },
        )
        IconButton(
            onClick = onClose,
            modifier = Modifier.align(Alignment.TopStart).statusBarsPadding().padding(8.dp),
        ) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, "关闭预览", tint = Color.White)
        }
    }
}