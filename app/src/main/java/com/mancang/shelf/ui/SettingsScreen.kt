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
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.semantics.Role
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
 * 设置：主题、整库备份与恢复、回收站入口、存储管理（占用统计 / 清理孤立文件）、关于与开源致谢。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    repo: LibraryRepository,
    backup: BackupManager,
    themeMode: Int,
    onThemeChange: (Int) -> Unit,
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
        topBar = {
            TopAppBar(
                title = { Text("设置") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "返回") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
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

            // ---------- 外观 ----------
            item(key = "h-theme") { SettingsHeader("外观") }
            item(key = "theme") {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        listOf(0 to "跟随系统", 1 to "浅色", 2 to "深色").forEach { (mode, label) ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .selectable(
                                        selected = themeMode == mode,
                                        onClick = { onThemeChange(mode) },
                                        role = Role.RadioButton,
                                    )
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(selected = themeMode == mode, onClick = null)
                                Spacer(Modifier.width(12.dp))
                                Text(label, style = MaterialTheme.typography.bodyLarge)
                            }
                        }
                    }
                }
            }

            // ---------- 数据备份 ----------
            item(key = "h-backup") { SettingsHeader("数据备份") }
            item(key = "backup") {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(Modifier.fillMaxWidth()) {
                        ListItem(
                            headlineContent = { Text("备份整个书架") },
                            supportingContent = { Text("把所有漫画、章节、图片与阅读进度导出为一个 ZIP 文件（.mczip 同 .zip），可存到网盘或别处") },
                            modifier = Modifier.clickable(enabled = working == null) {
                                exportLauncher.launch("漫藏备份-${Format.dateCompact(System.currentTimeMillis())}.zip")
                            },
                        )
                        ListItem(
                            headlineContent = { Text("从备份恢复") },
                            supportingContent = { Text("选择之前导出的备份 ZIP，把其中的漫画追加恢复到当前书架（不会删除现有内容）") },
                            modifier = Modifier.clickable(enabled = working == null) {
                                importLauncher.launch(arrayOf("application/zip", "application/octet-stream", "*/*"))
                            },
                        )
                    }
                }
            }

            // ---------- 存储管理 ----------
            item(key = "h-storage") { SettingsHeader("存储管理") }
            item(key = "storage") {
                val s = stats
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(Modifier.fillMaxWidth()) {
                        if (s != null) {
                            Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                                StatRow("原图", Format.bytes(s.pagesBytes))
                                StatRow("缩略图", Format.bytes(s.thumbsBytes))
                                StatRow("封面", Format.bytes(s.coversBytes))
                                StatRow("已用合计", Format.bytes(s.totalBytes), bold = true)
                                StatRow("设备可用空间", Format.bytes(s.usableBytes))
                            }
                        } else {
                            Text("正在统计…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp))
                        }
                        ListItem(
                            headlineContent = { Text("清理孤立文件") },
                            supportingContent = { Text("删除异常中断残留下的、数据库里已无记录的图片文件，不影响书架与回收站") },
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
                            supportingContent = { Text("查看已删除的漫画、章节和图片，恢复或彻底删除") },
                            modifier = Modifier.clickable { onOpenTrash() },
                        )
                    }
                }
            }

            // ---------- 关于 ----------
            item(key = "h-about") { SettingsHeader("关于") }
            item(key = "about") {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Text("漫藏 · 版本 1.0.0", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "私人离线漫画书架：导入本地图片，按漫画 → 章节 → 图片三级整理，随时拖动排序、条漫阅读、备份恢复。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "隐私：应用未申请网络权限，全部数据只保存在本机。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(12.dp))
                        Text("开源组件与致谢", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "· Jetpack Compose / Room / Lifecycle（Apache-2.0）\n" +
                                "· Coil 图片加载（Apache-2.0）\n" +
                                "· Reorderable 拖动排序（Apache-2.0）\n" +
                                "· kotlinx.serialization（Apache-2.0）\n" +
                                "· 自然排序算法移植自 PComics（MIT）\n" +
                                "· 条漫阅读与书架交互参考自 Mihon（Apache-2.0），仅作设计参考，未复制其代码",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }

    resultDialog?.let { (title, msg) ->
        AlertDialog(
            onDismissRequest = { resultDialog = null },
            title = { Text(title) },
            text = { Text(msg) },
            confirmButton = { TextButton(onClick = { resultDialog = null }) { Text("好的") } },
        )
    }
}

@Composable
private fun SettingsHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 4.dp, top = 14.dp, bottom = 4.dp),
    )
}

@Composable
private fun StatRow(label: String, value: String, bold: Boolean = false) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}