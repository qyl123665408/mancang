package com.mancang.shelf.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mancang.shelf.data.AppMode
import com.mancang.shelf.data.HistoryItem
import com.mancang.shelf.data.ImageStore
import com.mancang.shelf.data.LibraryRepository
import com.mancang.shelf.data.UpdateErrorKind
import com.mancang.shelf.data.UpdateManager
import com.mancang.shelf.data.UpdateRetryTime
import com.mancang.shelf.data.UpdateState
import com.mancang.shelf.data.UserPreferences
import com.mancang.shelf.data.VersionCompare
import com.mancang.shelf.util.Format

/**
 * 底部导航第三栏「我的」：阅读记录、作者 / 读者模式、阅读设置、数据管理、关于与更新。
 * 3.1：发现新版本（未忽略）显示实时提示；只有失败并保留旧缓存可用时，才以「上次发现」单独提示，不包装成本次成功；
 * 更新状态与最后有效结果随检查状态和时间同步刷新。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(
    repo: LibraryRepository,
    imageStore: ImageStore,
    prefs: UserPreferences,
    isAuthor: Boolean,
    updateManager: UpdateManager,
    listStateHolder: SimpleListState,
    onOpenReadingSettings: () -> Unit,
    onOpenDataManage: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenReader: (comicId: Long, chapterId: Long) -> Unit,
    appLockEnabled: Boolean = false,
    onOpenAppLock: () -> Unit = {},
) {
    val history by repo.observeHistory().collectAsStateWithLifecycle(initialValue = emptyList())
    val updateState by updateManager.state.collectAsStateWithLifecycle()
    val ignoredVersion by prefs.ignoredVersionFlow.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current
    val version = remember { UpdateManager.currentVersionName(context) }
    val currentStable = remember(version) { version.trim().removePrefix("v").substringBefore('-').substringBefore('+') }
    val available = (updateState as? UpdateState.Available)
        ?.takeIf { !it.ignored && it.latestVersion != ignoredVersion }
    val failedCached = (updateState as? UpdateState.Failed)?.lastCached
        ?.takeIf {
            it.latestVersion != ignoredVersion &&
                ((VersionCompare.compareStable(it.latestVersion, currentStable) ?: VersionCompare.compare(it.latestVersion, currentStable)) > 0)
        }
    val aboutSubtitle = when (val s = updateState) {
        is UpdateState.Checking -> "漫藏 v$version · 正在检查更新…"
        is UpdateState.Available -> if (available != null) {
            "漫藏 v$version · 发现新版本 v${s.latestVersion}，点击查看"
        } else {
            "漫藏 v$version · 已忽略 v${s.latestVersion} 的提示"
        }
        is UpdateState.UpToDate -> "漫藏 v$version · 当前已是最新版本（${UpdateRetryTime.localDateTime(s.checkedAt)}）"
        is UpdateState.Failed -> when {
            s.bothWaiting -> "漫藏 v$version · 暂时无法确认最新版本，点击查看"
            s.kind == UpdateErrorKind.CANCELED -> "漫藏 v$version · 检查已取消，点击重新检查"
            s.lastSuccessAt > 0 -> "漫藏 v$version · 上次检查未成功（上次成功 ${UpdateRetryTime.localDateTime(s.lastSuccessAt)}）"
            else -> "漫藏 v$version · 暂时无法确认最新版本，点击查看"
        }
        is UpdateState.Idle -> "漫藏 v$version · 检查软件更新"
    }

    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = listStateHolder.firstIndex,
        initialFirstVisibleItemScrollOffset = listStateHolder.firstOffset,
    )
    DisposableEffect(Unit) {
        onDispose {
            listStateHolder.firstIndex = listState.firstVisibleItemIndex
            listStateHolder.firstOffset = listState.firstVisibleItemScrollOffset
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("我的", fontWeight = FontWeight.Bold) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        LazyColumn(
            state = listState,
            modifier = Modifier.padding(padding).fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (available != null) {
                item(key = "update-hint") {
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                        modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenAbout),
                    ) {
                        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    if (available.fromCache) "上次发现新版本 v${available.latestVersion}"
                                    else "发现新版本 v${available.latestVersion}",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                                Text(
                                    if (available.fromCache) {
                                        "当前 v${available.currentVersion} · 上次成功检查 ${UpdateRetryTime.localDateTime(available.checkedAt)} · 点击查看"
                                    } else {
                                        "当前 v${available.currentVersion} · 检查于 ${UpdateRetryTime.localDateTime(available.checkedAt)} · 点击查看"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                                )
                            }
                            Text("查看 ›", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        }
                    }
                }
            } else if (failedCached != null) {
                item(key = "update-cached-hint") {
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)),
                        modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenAbout),
                    ) {
                        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "上次发现新版本 v${failedCached.latestVersion}",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    "当前 v$version · 本次检查未成功，上次成功检查 ${UpdateRetryTime.localDateTime(failedCached.checkedAt)} · 点击查看",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text("查看 ›", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
            item(key = "mode-card") {
                ModeCard(prefs = prefs, isAuthor = isAuthor)
            }
            item(key = "entry-reading") {
                ListItem(
                    headlineContent = { Text("阅读设置") },
                    supportingContent = { Text("阅读背景色、进入阅读页时的显示方式") },
                    modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onOpenReadingSettings),
                )
            }
            item(key = "entry-data") {
                ListItem(
                    headlineContent = { Text("数据管理") },
                    supportingContent = {
                        Text(
                            if (isAuthor) "备份与恢复、存储统计、清理孤立文件、回收站"
                            else "备份、恢复、回收站与清理仅作者模式可用"
                        )
                    },
                    modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onOpenDataManage),
                )
            }
            item(key = "entry-app-lock") {
                ListItem(
                    headlineContent = { Text("应用锁") },
                    supportingContent = {
                        Text(
                            if (appLockEnabled) "已开启 · 从最近任务划掉（清后台）后重进需要密码"
                            else "未开启 · 设置密码后，清后台重进需要解锁"
                        )
                    },
                    modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onOpenAppLock),
                )
            }
            item(key = "entry-about") {
                ListItem(
                    headlineContent = { Text("关于与更新") },
                    supportingContent = { Text(aboutSubtitle) },
                    modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onOpenAbout),
                )
            }
            item(key = "history-title") {
                Column {
                    HorizontalDivider(Modifier.padding(vertical = 6.dp))
                    Text(
                        "阅读记录（${history.size}）",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 4.dp, bottom = 2.dp),
                    )
                    Text(
                        "按最近阅读时间排序，点击任意一条回到上次读到的位置",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (history.isEmpty()) {
                item(key = "history-empty") {
                    Text(
                        "还没有阅读记录，去读一本漫画吧",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 20.dp),
                    )
                }
            } else {
                items(history, key = { "${it.progress.comicId}" }) { item ->
                    HistoryRow(item = item, imageStore = imageStore) {
                        onOpenReader(item.progress.comicId, item.progress.chapterId)
                    }
                }
            }
        }
    }
}

@Composable
private fun ModeCard(prefs: UserPreferences, isAuthor: Boolean) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isAuthor) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        ),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    if (isAuthor) "作者模式" else "读者模式",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    if (isAuthor) "可以创建与编辑漫画、章节、图片、双封面、章节封面与批量导入，管理作品顺序，备份恢复与回收站"
                    else "可以浏览全部漫画、加入或移出我的书架、阅读与记录进度；作品内容由作者模式管理",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Switch(
                    checked = isAuthor,
                    onCheckedChange = { checked ->
                        prefs.setMode(if (checked) AppMode.AUTHOR else AppMode.READER)
                    },
                )
                Text(
                    if (isAuthor) "作者" else "读者",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun HistoryRow(item: HistoryItem, imageStore: ImageStore, onClick: () -> Unit) {
    val cover = coverFileFor(
        comic = com.mancang.shelf.data.ComicEntity(
            id = item.progress.comicId,
            title = item.comicTitle,
            coverFileName = item.coverFileName,
        ),
        firstPageFile = item.firstPageFile,
        imageStore = imageStore,
    )
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(vertical = 6.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CoverImage(cover, Modifier.width(48.dp).aspectRatio(0.72f))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                item.comicTitle,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "${item.chapterTitle} · ${progressLabel(item.progress.chapterPercent, item.progress.pageIndexHint, item.pageCount)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                Format.dateTime(item.progress.updatedAt),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            "继续 ›",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}