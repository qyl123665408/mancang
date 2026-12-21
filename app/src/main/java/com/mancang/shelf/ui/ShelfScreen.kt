package com.mancang.shelf.ui

import android.net.Uri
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.mancang.shelf.data.ComicCard
import com.mancang.shelf.data.ComicEntity
import com.mancang.shelf.data.ContinueInfo
import com.mancang.shelf.data.ImageStore
import com.mancang.shelf.data.LibraryRepository
import com.mancang.shelf.util.ProgressResolver
import kotlinx.coroutines.launch
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyGridState

/**
 * 首页 · 我的书架：继续阅读、漫画网格（长按拖动排序）、搜索、新建、管理（重命名 / 换封面 / 删除）。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ShelfScreen(
    repo: LibraryRepository,
    imageStore: ImageStore,
    onOpenComic: (Long) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenReader: (comicId: Long, chapterId: Long, pageId: Long?) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val cards by repo.observeCards().collectAsStateWithLifecycle(initialValue = emptyList())
    val continueInfo by repo.observeContinue().collectAsStateWithLifecycle(initialValue = null)

    var localCards by remember { mutableStateOf<List<ComicCard>>(emptyList()) }
    var searchActive by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var manageMode by remember { mutableStateOf(false) }

    val gridState = rememberLazyGridState()
    val reorderState = rememberReorderableLazyGridState(gridState) { from, to ->
        // LazyGrid 的 index 包含表头等其他项，这里用漫画 ID（key）来换算列表位置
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
    // 数据库变化时同步到本地列表（拖动过程中不打断手势）
    LaunchedEffect(cards) {
        if (!reorderState.isAnyItemDragging) localCards = cards
    }

    val keyword = query.trim()
    val filtered = if (keyword.isEmpty()) localCards else localCards.filter {
        it.comic.title.contains(keyword, ignoreCase = true) || it.comic.description.contains(keyword, ignoreCase = true)
    }

    var showNewDialog by remember { mutableStateOf(false) }
    var newCoverUri by remember { mutableStateOf<Uri?>(null) }
    var editTarget by remember { mutableStateOf<ComicEntity?>(null) }
    var deleteTarget by remember { mutableStateOf<ComicEntity?>(null) }
    var actionTarget by remember { mutableStateOf<ComicCard?>(null) }

    val coverPickerForNew = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) newCoverUri = uri
    }
    var coverPickerTarget by remember { mutableStateOf<Long?>(null) }
    val coverPickerForComic = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val id = coverPickerTarget
        coverPickerTarget = null
        if (uri != null && id != null) {
            scope.launch {
                val ok = repo.changeCoverFromUri(id, uri)
                if (!ok) snackbarHostState.showSnackbar("封面设置失败：图片无法读取")
            }
        }
    }

    fun openContinue(ci: ContinueInfo) {
        scope.launch {
            val target = repo.resolveContinue(ci.progress.comicId)
            if (target != null) onOpenReader(ci.progress.comicId, target.chapterId, null)
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            if (searchActive) {
                Surface(color = MaterialTheme.colorScheme.surface) {
                    Row(
                        Modifier.fillMaxWidth().statusBarsPadding().padding(start = 4.dp, end = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = { searchActive = false; query = "" }) {
                            Icon(Icons.Default.ArrowBack, "关闭搜索")
                        }
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            placeholder = { Text("搜索书名或简介") },
                            singleLine = true,
                            shape = RoundedCornerShape(24.dp),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            } else {
                TopAppBar(
                    title = { Text("漫藏", fontWeight = FontWeight.Bold) },
                    actions = {
                        IconButton(onClick = { searchActive = true }) { Icon(Icons.Default.Search, "搜索") }
                        IconButton(onClick = onOpenSettings) { Icon(Icons.Default.Settings, "设置") }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                )
            }
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { newCoverUri = null; showNewDialog = true },
                icon = { Icon(Icons.Default.Add, null) },
                text = { Text("新建") },
            )
        },
    ) { padding ->
        if (localCards.isEmpty() && keyword.isEmpty() && !searchActive) {
            EmptyShelf(Modifier.padding(padding).fillMaxSize()) {
                newCoverUri = null
                showNewDialog = true
            }
        } else {
            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Fixed(3),
                modifier = Modifier.padding(padding).fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 112.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (continueInfo != null && keyword.isEmpty() && !manageMode) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "continue-card") {
                        ContinueCard(continueInfo!!, imageStore) { openContinue(continueInfo!!) }
                    }
                }
                item(span = { GridItemSpan(maxLineSpan) }, key = "shelf-header") {
                    Row(
                        Modifier.fillMaxWidth().padding(top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            if (keyword.isEmpty()) "我的漫画" else "搜索结果（${filtered.size}）",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        if (keyword.isEmpty()) {
                            Text(
                                " · 长按封面可拖动排序",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 4.dp),
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        if (keyword.isEmpty()) {
                            TextButton(onClick = { manageMode = !manageMode }) {
                                Text(if (manageMode) "完成" else "管理")
                            }
                        }
                    }
                }
                itemsIndexed(filtered, key = { _, card -> card.comic.id }) { _, card ->
                    ReorderableItem(reorderState, key = card.comic.id, enabled = keyword.isEmpty()) { isDragging ->
                        val dragModifier = if (keyword.isEmpty()) {
                            Modifier.longPressDraggableHandle(
                                enabled = !searchActive,
                                onDragStopped = {
                                    scope.launch { repo.saveComicOrder(localCards.map { it.comic.id }) }
                                },
                            )
                        } else {
                            Modifier
                        }
                        ComicGridItem(
                            card = card,
                            imageStore = imageStore,
                            isDragging = isDragging,
                            manageMode = manageMode,
                            modifier = dragModifier,
                            onClick = {
                                if (manageMode) actionTarget = card else onOpenComic(card.comic.id)
                            },
                        )
                    }
                }
                if (filtered.isEmpty() && keyword.isNotEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Box(
                            Modifier.fillMaxWidth().padding(top = 56.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                "没有找到包含「$keyword」的漫画",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showNewDialog) {
        NewComicDialog(
            coverUri = newCoverUri,
            onPickCover = { coverPickerForNew.launch(arrayOf("image/*")) },
            onClearCover = { newCoverUri = null },
            onDismiss = { showNewDialog = false },
            onConfirm = { t, d ->
                showNewDialog = false
                val cover = newCoverUri
                scope.launch {
                    val id = repo.createComic(t, d, cover)
                    newCoverUri = null
                    onOpenComic(id)
                }
            },
        )
    }

    actionTarget?.let { card ->
        ActionSheet(
            title = card.comic.title,
            actions = listOf(
                SheetAction("重命名 / 编辑简介") { editTarget = card.comic },
                SheetAction("更换封面") {
                    coverPickerTarget = card.comic.id
                    coverPickerForComic.launch(arrayOf("image/*"))
                },
                SheetAction("删除漫画", destructive = true) { deleteTarget = card.comic },
            ),
            onDismiss = { actionTarget = null },
        )
    }

    editTarget?.let { comic ->
        ComicInfoDialog(
            title = "编辑漫画",
            initialTitle = comic.title,
            initialDesc = comic.description,
            confirmText = "保存",
            onConfirm = { t, d -> scope.launch { repo.updateComicInfo(comic.id, t, d) } },
            onDismiss = { editTarget = null },
        )
    }

    deleteTarget?.let { comic ->
        ConfirmDialog(
            title = "删除《${comic.title}》",
            text = "删除后可在回收站保留 30 天，期间可以随时恢复。",
            confirmText = "删除",
            destructive = true,
            onConfirm = { scope.launch { repo.deleteComic(comic.id) } },
            onDismiss = { deleteTarget = null },
        )
    }
}

@Composable
private fun ContinueCard(ci: ContinueInfo, imageStore: ImageStore, onContinue: () -> Unit) {
    val coverFile = coverFileFor(
        ComicEntity(id = ci.progress.comicId, title = ci.comicTitle, coverFileName = ci.coverFileName),
        ci.firstPageFile,
        imageStore,
    )
    val percent = ProgressResolver.percent(ci.progress.pageIndexHint, ci.pageCount)
    Card(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).clickable(onClick = onContinue),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)),
    ) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            CoverImage(coverFile, Modifier.width(62.dp).aspectRatio(0.72f))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("继续阅读", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(2.dp))
                Text(
                    ci.comicTitle,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    "${ci.chapterTitle} · ${percent}%",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(8.dp))
            Button(onClick = onContinue, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)) {
                Text("继续")
                Spacer(Modifier.width(4.dp))
                Icon(Icons.Default.PlayArrow, null, Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun ComicGridItem(
    card: ComicCard,
    imageStore: ImageStore,
    isDragging: Boolean,
    manageMode: Boolean,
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
            .background(
                if (isDragging) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f) else Color.Transparent
            )
            .clickable(onClick = onClick)
            .padding(3.dp),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(0.72f)) {
            CoverImage(coverFileFor(card, imageStore), Modifier.fillMaxSize())
            if (manageMode) {
                Surface(
                    shape = RoundedCornerShape(topEnd = 12.dp, bottomStart = 10.dp),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.align(Alignment.TopEnd),
                ) {
                    Text(
                        "管理",
                        color = MaterialTheme.colorScheme.onPrimary,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
            if (isDragging) {
                Box(Modifier.matchParentSize().background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)))
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            card.comic.title,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            "${card.chapterCount}话",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun EmptyShelf(modifier: Modifier = Modifier, onCreate: () -> Unit) {
    Column(
        modifier,
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("📚", style = MaterialTheme.typography.displayMedium)
        Spacer(Modifier.height(12.dp))
        Text("书架还是空的", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        Text(
            "点击右下角「新建」，创建第一本属于你的漫画",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(18.dp))
        Button(onClick = onCreate) {
            Icon(Icons.Default.Add, null)
            Spacer(Modifier.width(6.dp))
            Text("新建漫画")
        }
    }
}

@Composable
private fun NewComicDialog(
    coverUri: Uri?,
    onPickCover: () -> Unit,
    onClearCover: () -> Unit,
    onDismiss: () -> Unit,
    onConfirm: (String, String) -> Unit,
) {
    var title by remember { mutableStateOf("") }
    var desc by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("新建漫画") },
        text = {
            Column {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("书名") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = desc,
                    onValueChange = { desc = it },
                    label = { Text("简介（可选）") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (coverUri != null) {
                        AsyncImage(
                            model = ImageRequest.Builder(LocalContext.current).data(coverUri).build(),
                            contentDescription = "封面预览",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(48.dp, 66.dp).clip(RoundedCornerShape(8.dp)),
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    OutlinedButton(onClick = onPickCover) { Text(if (coverUri == null) "选择封面（可选）" else "更换封面") }
                    if (coverUri != null) {
                        TextButton(onClick = onClearCover) { Text("移除") }
                    }
                }
                Text(
                    "不选封面时，默认使用第一话的第一张图。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onDismiss(); onConfirm(title, desc) },
                enabled = title.isNotBlank(),
            ) { Text("创建") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}