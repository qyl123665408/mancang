package com.mancang.shelf.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mancang.shelf.data.ExternalBatchAppendContract
import com.mancang.shelf.data.LibraryRepository

/**
 * 外部批量追加章节接口 V2 的入口界面：
 *  - 读者模式门禁；目标作品只会从已有作品中选；
 *  - 目标确定后直接复用应用内批量追加预览页（外部模式，隐藏内部恢复 / 暂停入口）；
 *  - V2 不提供新建作品、插入中间位置、外部指定书库 ID 等入口。
 */
@Composable
fun ExternalBatchAppendScreen(
    coord: ExternalBatchAppendViewModel,
    importVm: ImportViewModel,
    repo: LibraryRepository,
    request: ExternalBatchAppendContract.BatchAppendRequest?,
    onPreviewBack: () -> Unit,
    onPreviewOpenComic: (Long) -> Unit,
) {
    val stage = coord.stage
    LaunchedEffect(stage) {
        if (stage is ExternalBatchAppendViewModel.Stage.Starting && request != null && coord.finishResult == null) {
            importVm.scanAppendZipsWithTitles(stage.comicId, request.uris, request.chapterTitles, request.chapterNumbers)
            coord.markRunning()
        }
    }
    when (stage) {
        ExternalBatchAppendViewModel.Stage.Gate -> BatchGateBody(
            request = request,
            onSwitch = { coord.switchToAuthorAndContinue() },
            onCancel = { coord.cancelGate() },
        )
        ExternalBatchAppendViewModel.Stage.Loading -> BatchLoadingBody(
            title = "批量追加章节",
            message = "正在读取书库并查找目标作品…",
            onCancel = { coord.cancelGate() },
        )
        is ExternalBatchAppendViewModel.Stage.PickTarget -> BatchTargetBody(
            stage = stage,
            request = request,
            query = coord.query,
            onQueryChange = { coord.updateQuery(it) },
            filteredCards = coord.filteredCards(),
            onPick = { coord.selectComic(it) },
            onCancel = { coord.cancelTarget() },
        )
        is ExternalBatchAppendViewModel.Stage.Starting -> BatchLoadingBody(
            title = "批量追加章节",
            message = "正在准备扫描《${stage.title}》的新章节…",
            onCancel = { coord.cancelTarget() },
        )
        ExternalBatchAppendViewModel.Stage.Running -> ImportPreviewScreen(
            vm = importVm,
            repo = repo,
            onBack = onPreviewBack,
            onOpenComic = onPreviewOpenComic,
            onOpenRestore = {},
            title = "批量追加章节",
            externalMode = true,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BatchGateBody(
    request: ExternalBatchAppendContract.BatchAppendRequest?,
    onSwitch: () -> Unit,
    onCancel: () -> Unit,
) {
    BackHandler(onBack = onCancel)
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("批量追加章节", fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("需要作者模式", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(12.dp))
            Text(
                "外部软件请求批量追加章节，这会修改书库。当前是读者模式，请先切换到作者模式后继续；取消不会读取压缩包内容，也不会写入任何数据。",
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(10.dp))
            if (request != null) {
                Text(
                    "收到 ${request.uris.size} 个压缩包 · 目标搜索词：《${request.bookTitle}》",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(24.dp))
            Button(onClick = onSwitch, modifier = Modifier.fillMaxWidth()) { Text("切换到作者模式并继续") }
            Spacer(Modifier.height(10.dp))
            OutlinedButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) { Text("取消并返回来源") }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BatchLoadingBody(
    title: String,
    message: String,
    onCancel: () -> Unit,
) {
    BackHandler(onBack = onCancel)
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onCancel) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "取消") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            CircularProgressIndicator()
            Spacer(Modifier.height(14.dp))
            Text(message, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BatchTargetBody(
    stage: ExternalBatchAppendViewModel.Stage.PickTarget,
    request: ExternalBatchAppendContract.BatchAppendRequest?,
    query: String,
    onQueryChange: (String) -> Unit,
    filteredCards: List<com.mancang.shelf.data.ComicCard>,
    onPick: (com.mancang.shelf.data.ComicCard) -> Unit,
    onCancel: () -> Unit,
) {
    BackHandler(onBack = onCancel)
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("选择要追加的作品", fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onCancel) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "取消") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().padding(horizontal = 16.dp)) {
            if (stage.notice != null) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 4.dp),
                ) {
                    Text(stage.notice, modifier = Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall)
                }
            }
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                label = { Text("搜索已有作品标题") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "外部软件请求追加 ${request?.uris?.size ?: 0} 个压缩包；只会追加到所选已有作品的末尾，不会新建作品。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            if (filteredCards.isEmpty()) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text("没有匹配的作品，请清空或修改搜索词", style = MaterialTheme.typography.bodyMedium)
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(filteredCards, key = { it.comic.id }) { card ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            modifier = Modifier.fillMaxWidth().clickable { onPick(card) },
                        ) {
                            Column(Modifier.fillMaxWidth().padding(14.dp)) {
                                Text(
                                    card.comic.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    "现有 ${card.chapterCount} 话 · 点击选择并进入预览",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
            OutlinedButton(
                onClick = onCancel,
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            ) { Text("取消并返回来源") }
        }
    }
}