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
import androidx.compose.material3.TextButton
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
import com.mancang.shelf.data.UpdateErrorKind
import com.mancang.shelf.data.UpdateManager
import com.mancang.shelf.data.UpdateState
import com.mancang.shelf.data.UserPreferences
import com.mancang.shelf.util.Format
import kotlinx.coroutines.launch

/**
 * 「我的」→ 关于与更新（2.1）：
 *  - 手动检查立即在后台发起：离开页面检查继续，检查中可「取消本次检查」；无论成功 / 失败 / 取消，结束后都会退出「正在检查」并允许重试；
 *  - 分别展示最近尝试时间与最近成功时间；缓存的最新正式版离线也能看到；
 *  - 区分断网 / 超时 / 限流 / 服务异常 / 解析失败；失败时仍提供「打开官方发布页」入口；
 *  - 有新版本时可「忽略此版本」（「我的」不再提示）/「取消忽略」；
 *  - 自动检查开关（默认关闭，开启后至少间隔 24 小时一次）。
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
    val lastTry = prefs.updateLastTryAt
    val lastSuccess = prefs.updateLastSuccessAt

    fun openUrl(url: String) {
        val target = url.ifBlank { UpdateManager.RELEASES_PAGE }
        scope.launch {
            try {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(target)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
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
                        "本地离线的私人漫画书架：把本地图片整理成「漫画 → 章节 → 图片」，支持文件夹 / ZIP / CBZ 批量导入、章节封面、双封面、个人书架、作者 / 读者模式、条漫阅读进度百分比、回收站与 ZIP 备份恢复。",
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
                                if (checked) updateManager.checkNow()
                            },
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (state == UpdateState.Checking) {
                            OutlinedButton(onClick = { updateManager.cancelCheck() }) { Text("取消本次检查") }
                        } else {
                            OutlinedButton(onClick = { updateManager.checkNow() }) { Text("立即检查更新") }
                        }
                        Spacer(Modifier.width(12.dp))
                        Text("当前版本 v$version", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(
                        "离开本页后检查会在后台继续，结果保留在「我的」和本页。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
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
                                when (s.kind) {
                                    UpdateErrorKind.OFFLINE -> "离线阅读、编辑、备份等功能不受影响；联网后可重试，或直接打开发布页查看。"
                                    UpdateErrorKind.TIMEOUT -> "网络较慢或请求超时，可稍后重试，或直接打开发布页查看。"
                                    UpdateErrorKind.RATE_LIMIT -> "GitHub 接口对匿名请求限流（每小时 60 次），通常过一段时间后自动恢复。"
                                    UpdateErrorKind.SERVICE -> "GitHub 服务暂时异常，通常稍后自动恢复。"
                                    UpdateErrorKind.PARSE -> "返回内容无法解析，可稍后重试或到发布页手动查看。"
                                    UpdateErrorKind.OTHER -> "可稍后重试，离线阅读、编辑、备份等功能不受影响。"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(8.dp))
                            OutlinedButton(onClick = { openUrl(UpdateManager.RELEASES_PAGE) }) { Text("打开官方发布页") }
                        }
                        is UpdateState.Available -> Column {
                            Text(
                                if (s.ignored) "发现新版本 v${s.latestVersion}（已忽略提示）" else "发现新版本 v${s.latestVersion}",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            if (s.releaseName.isNotBlank() && s.releaseName != "v${s.latestVersion}") {
                                Text(s.releaseName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (s.publishedAt.isNotBlank()) {
                                Text("发布时间：${s.publishedAt.take(10)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (s.notes.isNotBlank()) {
                                Spacer(Modifier.height(6.dp))
                                Text("更新内容", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                                Spacer(Modifier.height(2.dp))
                                Text(s.notes, style = MaterialTheme.typography.bodySmall)
                            }
                            Spacer(Modifier.height(10.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Button(onClick = { openUrl(s.releaseUrl) }) { Text("前往 GitHub 发布页下载") }
                                Spacer(Modifier.width(8.dp))
                                if (s.ignored) {
                                    TextButton(onClick = { updateManager.unignoreVersion() }) { Text("取消忽略") }
                                } else {
                                    TextButton(onClick = { updateManager.ignoreVersion(s.latestVersion) }) { Text("忽略此版本") }
                                }
                            }
                            Text(
                                "将通过系统浏览器打开官方发布页，下载 APK 后手动安装。忽略后「我的」不再提示该版本，本页和发布页仍可查看。",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "最近尝试：" + if (lastTry > 0) Format.dateTime(lastTry) else "尚未检查",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        "最近成功：" + if (lastSuccess > 0) Format.dateTime(lastSuccess) else "暂无成功记录",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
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