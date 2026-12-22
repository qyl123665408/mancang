package com.mancang.shelf.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mancang.shelf.data.LibraryRepository
import com.mancang.shelf.data.TrashData
import com.mancang.shelf.util.Format
import kotlinx.coroutines.launch

private sealed interface TrashTarget {
    data class Comic(val id: Long, val title: String) : TrashTarget
    data class Chapter(val id: Long, val title: String) : TrashTarget
    data class Page(val id: Long, val title: String) : TrashTarget
}

/**
 * 回收站：被删除的漫画 / 章节 / 图片在这里保留 30 天，可随时恢复或彻底删除；过期内容自动清理。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrashScreen(
    repo: LibraryRepository,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val data by repo.observeTrash().collectAsStateWithLifecycle(initialValue = TrashData())

    var purgeTarget by remember { mutableStateOf<TrashTarget?>(null) }
    var showEmptyConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        runCatching { repo.purgeExpired() }
    }
    BackHandler { onBack() }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("回收站") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "返回") } },
                actions = {
                    TextButton(onClick = { showEmptyConfirm = true }, enabled = data.total > 0) {
                        Text("清空", color = if (data.total > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        if (data.total == 0) {
            Column(
                Modifier.padding(padding).fillMaxSize().padding(32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("回收站是空的", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Text(
                    "删除的漫画、章节和图片会在这里保留 ${Format.TRASH_KEEP_DAYS} 天，\n到期自动彻底删除，之前可以随时恢复。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            return@Scaffold
        }
        LazyColumn(
            modifier = Modifier.padding(padding).fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "trash-tip") {
                Text(
                    "以下内容保留 ${Format.TRASH_KEEP_DAYS} 天，到期自动彻底删除",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            }
            if (data.comics.isNotEmpty()) {
                item(key = "h-comics") { SectionTitle("漫画（${data.comics.size}）") }
                items(data.comics, key = { "c-${it.id}" }) { c ->
                    TrashRow(
                        title = c.title,
                        subtitle = "共 ${c.chapterCount} 话 · 删除于 ${Format.dateTime(c.deletedAt)} · 剩余 ${Format.trashDaysLeft(c.deletedAt)} 天",
                        onRestore = {
                            scope.launch {
                                repo.restoreComic(c.id)
                                snackbarHostState.showSnackbar("已恢复《${c.title}》")
                            }
                        },
                        onPurge = { purgeTarget = TrashTarget.Comic(c.id, "《${c.title}》") },
                    )
                }
            }
            if (data.chapters.isNotEmpty()) {
                item(key = "h-chapters") { SectionTitle("章节（${data.chapters.size}）") }
                items(data.chapters, key = { "ch-${it.id}" }) { ch ->
                    TrashRow(
                        title = ch.title,
                        subtitle = "《${ch.comicTitle}》 · 删除于 ${Format.dateTime(ch.deletedAt)} · 剩余 ${Format.trashDaysLeft(ch.deletedAt)} 天",
                        onRestore = {
                            scope.launch {
                                runCatching { repo.restoreChapter(ch.id) }
                                    .onSuccess { snackbarHostState.showSnackbar("已恢复章节「${ch.title}」") }
                                    .onFailure { snackbarHostState.showSnackbar("无法恢复：${it.message ?: "章节序号冲突"}") }
                            }
                        },
                        onPurge = { purgeTarget = TrashTarget.Chapter(ch.id, "「${ch.title}」") },
                    )
                }
            }
            if (data.pages.isNotEmpty()) {
                item(key = "h-pages") { SectionTitle("图片（${data.pages.size}）") }
                items(data.pages, key = { "p-${it.id}" }) { p ->
                    TrashRow(
                        title = p.originalName.ifBlank { p.fileName },
                        subtitle = "《${p.comicTitle}》/「${p.chapterTitle}」 · 删除于 ${Format.dateTime(p.deletedAt)} · 剩余 ${Format.trashDaysLeft(p.deletedAt)} 天",
                        onRestore = {
                            scope.launch {
                                repo.restorePage(p.id)
                                snackbarHostState.showSnackbar("已恢复图片「${p.originalName.ifBlank { p.fileName }}」")
                            }
                        },
                        onPurge = { purgeTarget = TrashTarget.Page(p.id, "图片「${p.originalName.ifBlank { p.fileName }}」") },
                    )
                }
            }
        }
    }

    purgeTarget?.let { target ->
        val (title, text) = when (target) {
            is TrashTarget.Comic -> "彻底删除${target.title}？" to "这部漫画的所有章节、图片与阅读记录将被永久删除，无法恢复。"
            is TrashTarget.Chapter -> "彻底删除${target.title}？" to "这一话的所有图片将被永久删除，无法恢复。"
            is TrashTarget.Page -> "彻底删除${target.title}？" to "这张图片将被永久删除，无法恢复。"
        }
        ConfirmDialog(
            title = title,
            text = text,
            confirmText = "彻底删除",
            destructive = true,
            onConfirm = {
                scope.launch {
                    when (target) {
                        is TrashTarget.Comic -> repo.purgeComic(target.id)
                        is TrashTarget.Chapter -> repo.purgeChapter(target.id)
                        is TrashTarget.Page -> repo.purgePage(target.id)
                    }
                    snackbarHostState.showSnackbar("已彻底删除")
                }
            },
            onDismiss = { purgeTarget = null },
        )
    }

    if (showEmptyConfirm) {
        ConfirmDialog(
            title = "清空回收站？",
            text = "回收站里的 ${data.total} 项内容（含 ${data.comics.size} 本漫画）将被永久删除，无法恢复。",
            confirmText = "清空",
            destructive = true,
            onConfirm = {
                scope.launch {
                    repo.emptyTrash()
                    snackbarHostState.showSnackbar("回收站已清空")
                }
            },
            onDismiss = { showEmptyConfirm = false },
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
    )
}

@Composable
private fun TrashRow(
    title: String,
    subtitle: String,
    onRestore: () -> Unit,
    onPurge: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 4.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onRestore) { Text("恢复") }
                TextButton(onClick = onPurge) { Text("彻底删除", color = MaterialTheme.colorScheme.error) }
            }
        }
    }
}