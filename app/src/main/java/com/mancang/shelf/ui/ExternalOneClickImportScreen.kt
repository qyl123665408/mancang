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
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mancang.shelf.data.ComicCard
import com.mancang.shelf.data.ExternalOneClickImportContract
import com.mancang.shelf.data.ExternalTargetRef
import com.mancang.shelf.data.ImageStore
import com.mancang.shelf.data.LibraryRepository

/**
 * 3.5 外部「ZIP 一键定位导入」接口 V3 的入口界面：
 *  - 读者模式门禁；目标作品只会从已有作品中选（完全同名且唯一时自动选中）；
 *  - 目标确定后复用应用内一键定位页面（外部模式：隐藏重新选择 / 改用批量追加，仅保留移除、导入与返回）；
 *  - 不提供新建作品、指定章节名 / 章节号 / 插入位置等入口；写入前必须由用户在预览页确认。
 */
@Composable
fun ExternalOneClickImportScreen(
    coord: ExternalOneClickImportViewModel,
    oneClickVm: OneClickImportViewModel,
    repo: LibraryRepository,
    imageStore: ImageStore,
    request: ExternalOneClickImportContract.OneClickRequest?,
    onPreviewBack: () -> Unit,
    onPreviewOpenComic: (Long) -> Unit,
) {
    val stage = coord.stage
    LaunchedEffect(stage) {
        if (stage is ExternalOneClickImportViewModel.Stage.Starting && request != null && coord.finishResult == null) {
            // 首次进入或从预览更换目标后都走同一入口：OneClickImportViewModel 会先清理旧预览/扫描临时文件再按原请求重扫。
            oneClickVm.scanFor(stage.comicId, request.uris)
            coord.markRunning()
        }
    }
    coord.retargetFetchError?.let { message ->
        AlertDialog(
            onDismissRequest = { coord.dismissRetargetFetchError() },
            title = { Text("无法打开作品列表") },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = { coord.dismissRetargetFetchError() }) { Text("知道了") } },
        )
    }
    coord.pendingRetarget?.let { confirm ->
        AlertDialog(
            onDismissRequest = { coord.dismissRetargetConfirm() },
            title = { Text("更换目标作品？") },
            text = {
                Text(
                    "更换目标会按新作品重新扫描和查重，当前预览中未提交的调整会失效；不会写入任何图片或章节。\n\n" +
                        "当前目标：《${confirm.current.title}》\n新目标：《${confirm.target.title}》",
                )
            },
            confirmButton = { TextButton(onClick = { coord.confirmRetarget() }) { Text("确认更换") } },
            dismissButton = { TextButton(onClick = { coord.dismissRetargetConfirm() }) { Text("取消") } },
        )
    }
    when (stage) {
        ExternalOneClickImportViewModel.Stage.Gate -> OneClickGateBody(
            request = request,
            onSwitch = { coord.switchToAuthorAndContinue() },
            onCancel = { coord.cancelGate() },
        )
        ExternalOneClickImportViewModel.Stage.Loading -> OneClickLoadingBody(
            title = "一键定位导入",
            message = "正在读取书库并查找目标作品…",
            onCancel = { coord.cancelGate() },
        )
        is ExternalOneClickImportViewModel.Stage.PickTarget -> OneClickTargetBody(
            stage = stage,
            request = request,
            query = coord.query,
            onQueryChange = { coord.updateQuery(it) },
            filteredCards = coord.filteredCards(),
            onPick = { coord.selectComic(it) },
            onBack = { coord.backFromTarget() },
        )
        is ExternalOneClickImportViewModel.Stage.Starting -> OneClickLoadingBody(
            title = "一键定位导入",
            message = "正在扫描并识别《${stage.title}》的压缩包话号…",
            onCancel = { coord.cancelTarget() },
        )
        is ExternalOneClickImportViewModel.Stage.Running -> OneClickImportScreen(
            vm = oneClickVm,
            repo = repo,
            imageStore = imageStore,
            onBack = onPreviewBack,
            onOpenComic = onPreviewOpenComic,
            onReselect = {},
            onUseBatchAppend = { _, _ -> },
            externalMode = true,
            onChangeTarget = { coord.beginRetarget() },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OneClickGateBody(
    request: ExternalOneClickImportContract.OneClickRequest?,
    onSwitch: () -> Unit,
    onCancel: () -> Unit,
) {
    BackHandler(onBack = onCancel)
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("一键定位导入", fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis) },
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
                "外部软件请求 ZIP 一键定位导入，这会修改书库。当前是读者模式，请先切换到作者模式后继续；取消不会读取压缩包内容，也不会写入任何数据。",
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(10.dp))
            if (request != null) {
                Text(
                    if (request.selectBookMode) {
                        "收到 ${request.uris.size} 个压缩包 · 下一步由你在漫藏内选择目标作品"
                    } else {
                        "收到 ${request.uris.size} 个压缩包 · 目标搜索词：《${request.bookTitle}》"
                    },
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
private fun OneClickLoadingBody(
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
private fun OneClickTargetBody(
    stage: ExternalOneClickImportViewModel.Stage.PickTarget,
    request: ExternalOneClickImportContract.OneClickRequest?,
    query: String,
    onQueryChange: (String) -> Unit,
    filteredCards: List<ComicCard>,
    onPick: (ComicCard) -> Unit,
    onBack: () -> Unit,
) {
    val replacing: ExternalTargetRef? = stage.replacing
    val canReturnToPreview = replacing != null && !stage.originalGone
    BackHandler(onBack = onBack)
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        if (replacing != null) "更换目标作品" else "选择一键定位的作品",
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, if (canReturnToPreview) "返回当前预览" else "取消")
                    }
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
                if (replacing != null) {
                    "外部软件请求一键定位导入 ${request?.uris?.size ?: 0} 个压缩包；更换目标会按新作品重新扫描和查重，当前未提交的调整会失效，不会写入任何图片或章节。"
                } else {
                    "外部软件请求一键定位导入 ${request?.uris?.size ?: 0} 个压缩包；只会按包名话号在所选已有作品中找空位，不覆盖已有章节、不顺延已有章节，也不会新建作品。"
                },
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
                onClick = onBack,
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            ) { Text(if (canReturnToPreview) "返回当前预览" else "取消并返回来源") }
        }
    }
}