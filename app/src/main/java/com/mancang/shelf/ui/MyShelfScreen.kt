package com.mancang.shelf.ui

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mancang.shelf.data.ImageStore
import com.mancang.shelf.data.LibraryRepository
import com.mancang.shelf.data.ShelfCard
import kotlinx.coroutines.launch
import java.text.Collator
import java.util.Locale

/** 我的书架排序方式。 */
object ShelfSort {
    const val RECENT = 0
    const val TITLE = 1
    const val AUTHOR_ORDER = 2

    fun label(mode: Int): String = when (mode) {
        TITLE -> "书名"
        AUTHOR_ORDER -> "作者设定顺序"
        else -> "最近阅读"
    }
}

/**
 * 底部导航第二栏「我的书架」：
 *  - 顶部「继续阅读」卡片；
 *  - 下方是已加入个人书架的漫画，可按 最近阅读 / 书名 / 作者设定顺序 排序；
 *  - 「管理」模式下可随时把漫画移出书架（只取消关联，作品与阅读记录保留）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MyShelfScreen(
    repo: LibraryRepository,
    imageStore: ImageStore,
    sortMode: Int,
    onSortModeChange: (Int) -> Unit,
    listStateHolder: SimpleListState,
    onOpenComic: (Long) -> Unit,
    onOpenReader: (comicId: Long, chapterId: Long) -> Unit,
    onBrowseAll: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val cards by repo.observeShelf().collectAsStateWithLifecycle(initialValue = emptyList())
    val continueInfo by repo.observeContinue().collectAsStateWithLifecycle(initialValue = null)
    var manageMode by remember { mutableStateOf(false) }
    var sortMenuOpen by remember { mutableStateOf(false) }
    var removeTarget by remember { mutableStateOf<ShelfCard?>(null) }
    // 2.1：离开「我的书架」再回来时保留滚动位置（排序方式由外层保存）；删除项目后位置失效时列表自动回落
    val gridState = rememberLazyGridState(
        initialFirstVisibleItemIndex = listStateHolder.firstIndex,
        initialFirstVisibleItemScrollOffset = listStateHolder.firstOffset,
    )
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose {
            listStateHolder.firstIndex = gridState.firstVisibleItemIndex
            listStateHolder.firstOffset = gridState.firstVisibleItemScrollOffset
        }
    }

    val sorted = remember(cards, sortMode) {
        when (sortMode) {
            ShelfSort.TITLE -> {
                val collator = Collator.getInstance(Locale.CHINA)
                cards.sortedWith { a, b -> collator.compare(a.comic.title, b.comic.title) }
            }
            ShelfSort.AUTHOR_ORDER -> cards.sortedWith(compareBy({ it.comic.sortOrder }, { it.comic.id }))
            else -> cards.sortedWith(
                compareByDescending<ShelfCard> { it.progressUpdatedAt ?: Long.MIN_VALUE }
                    .thenBy { it.comic.sortOrder }
                    .thenBy { it.comic.id }
            )
        }
    }

    fun openContinue(comicId: Long) {
        scope.launch {
            val target = repo.resolveContinue(comicId)
            if (target != null) onOpenReader(comicId, target.chapterId)
            else snackbarHostState.showSnackbar("这本漫画还没有可阅读的章节")
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("我的书架", fontWeight = FontWeight.Bold) },
                actions = {
                    if (cards.isNotEmpty()) {
                        TextButton(onClick = { manageMode = !manageMode }) {
                            Text(if (manageMode) "完成" else "管理")
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        if (cards.isEmpty()) {
            EmptyShelf(
                modifier = Modifier.padding(padding).fillMaxSize(),
                hasContinue = continueInfo != null,
                continueInfo = continueInfo,
                imageStore = imageStore,
                onContinue = { continueInfo?.let { openContinue(it.progress.comicId) } },
                onBrowseAll = onBrowseAll,
            )
        } else {
            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Fixed(3),
                modifier = Modifier.padding(padding).fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (continueInfo != null && !manageMode) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "continue-card") {
                        ContinueCard(continueInfo!!, imageStore) { openContinue(continueInfo!!.progress.comicId) }
                    }
                }
                item(span = { GridItemSpan(maxLineSpan) }, key = "shelf-header") {
                    Row(
                        Modifier.fillMaxWidth().padding(top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            if (manageMode) "点击漫画可移出书架" else "书架 · ${sorted.size} 本",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.weight(1f))
                        Box {
                            TextButton(onClick = { sortMenuOpen = true }) {
                                Text("排序：${ShelfSort.label(sortMode)} ▾", style = MaterialTheme.typography.labelMedium)
                            }
                            DropdownMenu(expanded = sortMenuOpen, onDismissRequest = { sortMenuOpen = false }) {
                                listOf(
                                    ShelfSort.RECENT to "最近阅读",
                                    ShelfSort.TITLE to "书名",
                                    ShelfSort.AUTHOR_ORDER to "作者设定顺序",
                                ).forEach { (mode, label) ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                (if (mode == sortMode) "✓ " else "    ") + label,
                                                color = if (mode == sortMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                            )
                                        },
                                        onClick = {
                                            sortMenuOpen = false
                                            onSortModeChange(mode)
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
                items(sorted, key = { it.comic.id }) { card ->
                    ShelfCardItem(
                        card = card,
                        imageStore = imageStore,
                        manageMode = manageMode,
                        onClick = {
                            if (manageMode) removeTarget = card else onOpenComic(card.comic.id)
                        },
                    )
                }
            }
        }
    }

    removeTarget?.let { target ->
        ConfirmDialog(
            title = "移出书架",
            text = "把《${target.comic.title}》从我的书架移除？\n只取消书架关联，漫画作品、图片和阅读记录都会保留。",
            confirmText = "移出",
            destructive = true,
            onConfirm = {
                scope.launch {
                    runCatching { repo.removeFromShelf(target.comic.id) }
                        .onSuccess { snackbarHostState.showSnackbar("已从书架移除《${target.comic.title}》") }
                        .onFailure { snackbarHostState.showSnackbar(it.message ?: "移出失败") }
                }
            },
            onDismiss = { removeTarget = null },
        )
    }
}

@Composable
private fun ShelfCardItem(
    card: ShelfCard,
    imageStore: ImageStore,
    manageMode: Boolean,
    onClick: () -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(3.dp),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(0.72f)) {
            CoverImage(coverFileFor(card.comic, card.firstPageFile, imageStore), Modifier.fillMaxSize())
            if (manageMode) {
                Surface(
                    shape = RoundedCornerShape(topEnd = 12.dp, bottomStart = 10.dp),
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.align(Alignment.TopEnd),
                ) {
                    Text(
                        "移出",
                        color = MaterialTheme.colorScheme.onError,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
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
            "共 ${card.chapterCount} 话",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun EmptyShelf(
    modifier: Modifier = Modifier,
    hasContinue: Boolean,
    continueInfo: com.mancang.shelf.data.ContinueInfo?,
    imageStore: ImageStore,
    onContinue: () -> Unit,
    onBrowseAll: () -> Unit,
) {
    Column(modifier.padding(horizontal = 24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        if (hasContinue && continueInfo != null) {
            ContinueCard(continueInfo, imageStore, onContinue = onContinue)
            Spacer(Modifier.height(36.dp))
        }
        Text("📖", style = MaterialTheme.typography.displayMedium)
        Spacer(Modifier.height(12.dp))
        Text("书架还是空的", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        Text(
            "到「全部漫画」挑几本喜欢的，点「加入书架」就会出现在这里",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(18.dp))
        Button(onClick = onBrowseAll) { Text("去全部漫画看看") }
    }
}