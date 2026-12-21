package com.mancang.shelf.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mancang.shelf.data.UpdateManager
import com.mancang.shelf.data.UpdateState
import com.mancang.shelf.data.UserPreferences
import kotlinx.coroutines.launch

/**
 * 「我的」→ 关于与更新：动态读取实际版本号、手动检查更新、自动检查开关（默认关闭，开启后至少间隔 24 小时）、
 * 展示新版本号 / 更新内容，并通过系统浏览器打开 GitHub Release 页面下载。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutUpdateScreen(
    prefs: UserPreferences,
    updateManager: UpdateManager,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val state by updateManager.state.collectAsStateWithLifecycle()
    val autoCheck by prefs.updateAuto.collectAsStateWithLifecycle()
    val version = remember { updateManager.currentVersion() }

    fun openUrl(url: String) {
        if (url.isBlank()) return
        scope.launch {
            try {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e: ActivityNotFoundException) {
                snackbarHostState.showSnackbar("没有可用的系统浏览器，无法打开链接")
            } catch (e: Exception) {
                snackbarHostState.showSnackbar("无法打开链接：${e.message ?: "未知错误"}")
            }
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("关于与更新") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        ) {
            // ---------- 应用信息 ----------
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)),
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            ) {
                Column(Modifier.fillMaxWidth().padding(18.dp)) {
                    Text("漫藏", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(2.dp))
                    Text("版本 v$version", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "本地离线的私人漫画书架：把本地图片整理成「漫画 → 章节 → 图片」，支持双封面、个人书架、作者 / 读者模式、条漫阅读、回收站与 ZIP 备份恢复。",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }

            // ---------- 软件更新 ----------
            Text(
                "软件更新",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 18.dp, bottom = 6.dp),
            )
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("自动检查更新", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "默认关闭。开启后每次启动最多每 24 小时检查一次；只访问 GitHub Releases 公开接口，不上传任何私人数据",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Switch(
                            checked = autoCheck,
                            onCheckedChange = { checked ->
                                prefs.setUpdateAuto(checked)
                                if (checked) scope.launch { updateManager.checkNow() }
                            },
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(
                            onClick = { scope.launch { updateManager.checkNow() } },
                            enabled = state != UpdateState.Checking,
                        ) { Text(if (state == UpdateState.Checking) "正在检查…" else "立即检查更新") }
                        Spacer(Modifier.width(12.dp))
                        Text("当前版本 v$version", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.height(10.dp))
                    when (val s = state) {
                        UpdateState.Idle -> Text(
                            "点击「立即检查更新」查看是否有新版本。断网不影响阅读与管理。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        UpdateState.Checking -> Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text("正在从 GitHub 检查最新版本…", style = MaterialTheme.typography.bodySmall)
                        }
                        is UpdateState.UpToDate -> Text(
                            s.note ?: "当前已是最新版本（v${s.currentVersion}）",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        is UpdateState.Failed -> Column {
                            Text(s.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                            Text(
                                "离线阅读、编辑、备份等功能不受影响，可稍后再试。",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        is UpdateState.Available -> Column {
                            Text(
                                "发现新版本 v${s.latestVersion}",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            if (s.releaseName.isNotBlank() && s.releaseName != "v${s.latestVersion}") {
                                Text(s.releaseName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (s.notes.isNotBlank()) {
                                Spacer(Modifier.height(6.dp))
                                Text("更新内容", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                                Spacer(Modifier.height(2.dp))
                                Text(s.notes, style = MaterialTheme.typography.bodySmall)
                            }
                            Spacer(Modifier.height(10.dp))
                            Button(onClick = { openUrl(s.releaseUrl) }) { Text("前往 GitHub 发布页下载") }
                            Text(
                                "将通过系统浏览器打开官方发布页，下载 APK 后手动安装。",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                    }
                }
            }
            Text(
                "发布页：${UpdateManager.RELEASES_PAGE}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp, start = 4.dp),
            )

            // ---------- 隐私说明 ----------
            Text(
                "隐私说明",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 18.dp, bottom = 6.dp),
            )
            Text(
                "漫画、图片、封面、阅读进度、个人书架与阅读状态全部保存在本机应用私有目录（mancang.db 与 files/ 目录），不参与系统云备份。" +
                    "唯一的联网行为是检查软件更新时访问 GitHub Releases 公开接口；不会上传任何私人漫画或阅读数据。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            // ---------- 开源致谢 ----------
            Text(
                "开源组件与致谢",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 18.dp, bottom = 6.dp),
            )
            Text(
                "Jetpack Compose · Material 3 · Room · Lifecycle · Activity · Coil · Reorderable · kotlinx.serialization · kotlinx.coroutines（均为 Apache-2.0）。\n" +
                    "自然排序算法移植自 PComics / ComicReader（MIT）。\n" +
                    "条漫阅读交互参考 Mihon（Apache-2.0），未复制其代码。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(32.dp))
        }
    }
}