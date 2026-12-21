package com.mancang.shelf.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mancang.shelf.data.BackupManager
import com.mancang.shelf.data.BackupResult
import com.mancang.shelf.data.ImageStore
import com.mancang.shelf.data.LibraryRepository
import com.mancang.shelf.util.Format
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 「我的」→ 数据管理（仅作者模式可用）：
 * 备份整个书架、从备份恢复、存储统计、清理孤立文件、回收站入口。
 * 读者模式打开时只显示锁定说明，不展示任何可操作的入口。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DataManageScreen(
    repo: LibraryRepository,
    backup: BackupManager,
    isAuthor: Boolean,
    onOpenTrash: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var working by remember { mutableStateOf<String?>(null) }
    var resultDialog by remember { mutableStateOf<Pair<String, String>?>(null) }
    var stats by remember { mutableStateOf<ImageStore.StorageStats?>(null) }

    fun refreshStats() {
        stats = runCatching { repo.storageStats() }.getOrNull()
    }
    LaunchedEffect(Unit) { refreshStats() }
    BackHandler { onBack() }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) {
            working = "正在备份整个书架…"
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    val out = runCatching { context.contentResolver.openOutputStream(uri) }.getOrNull()
                    if (out == null) BackupResult(false, "无法写入所选位置") else backup.export(null, out)
                }
                working = null
                resultDialog = "备份" to result.message
            }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            working = "正在恢复备份…"
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    val input = runCatching { context.contentResolver.openInputStream(uri) }.getOrNull()
                    if (input == null) BackupResult(false, "无法读取所选文件") else backup.restore(input)
                }
                working = null
                refreshStats()
                resultDialog = "恢复" to result.message
            }
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("数据管理") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        if (!isAuthor) {
            Column(
                Modifier.padding(padding).fillMaxSize().padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("🔒", style = MaterialTheme.typography.displaySmall)
                Spacer(Modifier.height(12.dp))
                Text("读者模式下不可用", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                Text(
                    "备份、恢复、回收站与存储清理属于作品数据管理，请到「我的」把作者 / 读者模式切换为作者模式后再进入。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.padding(padding).fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (working != null) {
                    item(key = "working") {
                        Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                            Text(working ?: "", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.height(6.dp))
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                        }
                    }
                }

                item(key = "h-backup") { DataHeader("数据备份") }
                item(key = "backup") {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Column(Modifier.fillMaxWidth()) {
                            ListItem(
                                headlineContent = { Text("备份整个书架") },
                                supportingContent = { Text("把所有漫画（含书架封面与详情大图）、章节、图片、阅读进度、个人书架与阅读状态导出为一个 ZIP 文件，可存到网盘或别处") },
                                modifier = Modifier.clickable(enabled = working == null) {
                                    exportLauncher.launch("漫藏备份-${Format.dateCompact(System.currentTimeMillis())}.zip")
                                },
                            )
                            ListItem(
                                headlineContent = { Text("从备份恢复") },
                                supportingContent = { Text("选择之前导出的备份 ZIP（兼容 1.0 旧备份），校验完整后把其中的漫画追加恢复到当前书架，不会删除现有内容") },
                                modifier = Modifier.clickable(enabled = working == null) {
                                    importLauncher.launch(arrayOf("application/zip", "application/octet-stream", "*/*"))
                                },
                            )
                        }
                    }
                }

                item(key = "h-storage") { DataHeader("存储管理") }
                item(key = "storage") {
                    val s = stats
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Column(Modifier.fillMaxWidth()) {
                            if (s != null) {
                                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                                    StatRow("原图", Format.bytes(s.pagesBytes))
                                    StatRow("缩略图", Format.bytes(s.thumbsBytes))
                                    StatRow("封面与详情大图", Format.bytes(s.coversBytes))
                                    StatRow("已用合计", Format.bytes(s.totalBytes), bold = true)
                                    StatRow("设备可用空间", Format.bytes(s.usableBytes))
                                }
                            } else {
                                Text(
                                    "正在统计…",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(16.dp),
                                )
                            }
                            ListItem(
                                headlineContent = { Text("清理孤立文件") },
                                supportingContent = { Text("删除异常中断残留下的、数据库里已无记录的图片文件；书架封面与详情大图正在使用中的文件不会被误删，回收站里的图片也不受影响") },
                                modifier = Modifier.clickable(enabled = working == null) {
                                    working = "正在清理…"
                                    scope.launch {
                                        val freed = runCatching { repo.cleanupOrphans() }.getOrElse { -1L }
                                        working = null
                                        refreshStats()
                                        snackbarHostState.showSnackbar(if (freed < 0) "清理失败" else "已清理，释放 ${Format.bytes(freed)}")
                                    }
                                },
                            )
                            ListItem(
                                headlineContent = { Text("回收站") },
                                supportingContent = { Text("查看已删除的漫画、章节和图片，恢复或彻底删除；删除的内容保留 30 天") },
                                modifier = Modifier.clickable { onOpenTrash() },
                            )
                        }
                    }
                }
            }
        }
    }

    resultDialog?.let { (title, message) ->
        val success = message.startsWith("已导出") || message.startsWith("恢复完成")
        AlertDialog(
            onDismissRequest = { resultDialog = null },
            title = { Text(if (success) "$title 成功" else "$title 未能完成") },
            text = { Text(message) },
            confirmButton = {
                TextButton(onClick = { resultDialog = null }) { Text(if (success) "好的" else "知道了") }
            },
        )
    }
}

@Composable
private fun DataHeader(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(start = 4.dp, top = 14.dp, bottom = 6.dp),
    )
}

@Composable
private fun StatRow(label: String, value: String, bold: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            style = if (bold) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodySmall,
            fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
            color = if (bold) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(
            value,
            style = if (bold) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodySmall,
            fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}