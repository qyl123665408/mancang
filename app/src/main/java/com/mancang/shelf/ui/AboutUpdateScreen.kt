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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mancang.shelf.data.ChannelFailure
import com.mancang.shelf.data.UpdateEndpoints
import com.mancang.shelf.data.UpdateErrorKind
import com.mancang.shelf.data.UpdateManager
import com.mancang.shelf.data.UpdateRetryTime
import com.mancang.shelf.data.UpdateState
import com.mancang.shelf.data.UserPreferences
import com.mancang.shelf.data.VersionCompare
import kotlinx.coroutines.launch

/**
 * 「我的」→ 关于与更新（3.1）：
 *  - 主渠道 GitHub Pages 静态版本清单优先，失败 / 无效 / 冲突 / 拖旧时才尝试一次备用 GitHub Releases API；
 *  - 状态按实际结果展示：版本一致 / 发现新版本 / 本次失败并保留上次成功结果与时间 / 两个渠道等待期；
 *  - 检查中可取消，离开页面继续；「打开官方发布页」始终保留；
 *  - 错误原因与两个渠道的技术细节放在可展开的「查看原因」；普通 403 不显示限流倒计时；
 *  - 支持忽略 / 取消忽略；自动检查开关默认关闭，开启时也走 24 小时判断。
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
    var showDetail by remember { mutableStateOf(false) }
    val lastTry = state.lastTryAt
    val lastSuccess = state.lastSuccessAt
    val checkButtonLabel = when {
        state is UpdateState.Checking -> "取消本次检查"
        lastTry > 0 -> "重新检查"
        else -> "立即检查更新"
    }

    fun openUrl(url: String) {
        // 只允许固定官方发布页或从校验通过的仓库标签构造的发布页；其余一律回退到固定发布页。
        val trusted = url == UpdateEndpoints.RELEASES_PAGE ||
            (url.startsWith("https://github.com/qyl123665408/mancang/releases/tag/v") &&
                VersionCompare.isValidStableTag(url.substringAfter("/tag/")))
        val target = if (trusted) url else UpdateEndpoints.RELEASES_PAGE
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
                        "本地离线的私人漫画书架：把本地图片整理成「漫画 → 章节 → 图片」，支持文件夹 / ZIP / CBZ 批量导入、系统分享或专用接口从其他应用导入一话、应用内末尾或中间插入新话、章节封面、双封面、个人书架、作者 / 读者模式、无间隙条漫阅读与进度百分比、回收站与 ZIP 备份恢复。",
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
                                "默认关闭。开启后启动时最多每 24 小时检查一次；优先读取版本清单，必要时才查询备用接口，不上传任何私人数据",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Switch(
                            checked = autoCheck,
                            onCheckedChange = { checked ->
                                prefs.setUpdateAuto(checked)
                                if (checked) updateManager.maybeAutoCheck()
                            },
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                if (state is UpdateState.Checking) updateManager.cancelCheck() else updateManager.checkNow()
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(checkButtonLabel, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = { openUrl(UpdateEndpoints.RELEASES_PAGE) },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("打开官方发布页", maxLines = 1)
                        }
                    }
                    Text(
                        "当前版本 v$version。离开本页后检查会在后台继续；下载由系统浏览器打开官方发布页后手动确认安装。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                    Spacer(Modifier.height(12.dp))

                    when (val s = state) {
                        is UpdateState.Idle -> Column {
                            Text(
                                "还没有检查记录",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                "点击「${if (lastTry > 0) "重新检查" else "立即检查更新"}」查看最新正式版本。离线阅读、编辑、导入与备份不受影响。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        is UpdateState.Checking -> Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text("正在检查最新正式版本…", style = MaterialTheme.typography.bodySmall)
                        }
                        is UpdateState.UpToDate -> Column {
                            if (s.fromCache) {
                                Text("上次检查结果", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                            }
                            Text(
                                s.note ?: "当前版本与正式版一致（v${s.latestVersion}）",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = if (s.note == null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                (if (s.fromCache) "上次成功检查：" else "检查时间：") + formatTime(s.checkedAt) +
                                    " · 来源：${s.source.label}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (s.note != null && s.fromCache) {
                                Text(
                                    "本次启动后尚未联网核对；可点「重新检查」或打开官方发布页人工查看。",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        is UpdateState.Failed -> Column {
                            val cached = s.lastCached
                            val cachedCmp = if (cached != null) {
                                VersionCompare.compareStable(cached.latestVersion, version.removePrefix("v").substringBefore("-"))
                                    ?: VersionCompare.compare(cached.latestVersion, version)
                            } else 0
                            Text(
                                when {
                                    s.bothWaiting -> "暂时无法确认最新版本"
                                    s.kind == UpdateErrorKind.CANCELED -> "已取消本次检查"
                                    cached != null -> "本次检查未成功"
                                    else -> "暂时无法确认最新版本"
                                },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = if (s.kind == UpdateErrorKind.CANCELED) MaterialTheme.colorScheme.onSurface
                                else if (cached == null || s.bothWaiting) MaterialTheme.colorScheme.error
                                else MaterialTheme.colorScheme.onSurface,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                s.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (s.kind == UpdateErrorKind.CANCELED) MaterialTheme.colorScheme.onSurfaceVariant
                                else MaterialTheme.colorScheme.error,
                            )
                            if (cached != null) {
                                Spacer(Modifier.height(6.dp))
                                val timeText = formatTime(if (s.lastSuccessAt > 0) s.lastSuccessAt else cached.checkedAt)
                                val cachedText = when {
                                    cachedCmp > 0 -> "上次成功检查为 $timeText，当时发现新版本 v${cached.latestVersion}。"
                                    cachedCmp == 0 -> "上次成功检查为 $timeText，当时查到 v${cached.latestVersion}（与当前版本一致）。"
                                    else -> "上次成功检查为 $timeText，当时查到 v${cached.latestVersion}（低于当前已安装版本）。"
                                }
                                Text(
                                    cachedText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            } else if (s.lastSuccessAt == 0L && s.kind != UpdateErrorKind.CANCELED) {
                                Text(
                                    "还没有成功检查记录；可稍后重试，或直接打开官方发布页人工核对。",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        is UpdateState.Available -> Column {
                            if (s.fromCache) {
                                Text("上次检查结果", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                            }
                            Text(
                                if (s.ignored) "发现新版本 v${s.latestVersion}（已忽略提示）" else "发现新版本 v${s.latestVersion}",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                (if (s.fromCache) "上次成功检查：" else "检查时间：") + formatTime(s.checkedAt) +
                                    " · 来源：${s.source.label}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (s.releaseName.isNotBlank() && s.releaseName != s.latestVersion && s.releaseName != "v${s.latestVersion}") {
                                Text(s.releaseName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (s.publishedAt.isNotBlank()) {
                                Text(
                                    "发布时间：${UpdateRetryTime.localDate(s.publishedAt)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (s.notes.isNotBlank()) {
                                Spacer(Modifier.height(6.dp))
                                Text("更新内容", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                                Spacer(Modifier.height(2.dp))
                                Text(s.notes, style = MaterialTheme.typography.bodySmall)
                            }
                            Spacer(Modifier.height(10.dp))
                            Button(onClick = { openUrl(s.releaseUrl) }, modifier = Modifier.fillMaxWidth()) {
                                Text("前往 GitHub 发布页下载")
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                if (s.ignored) {
                                    TextButton(onClick = { updateManager.unignoreVersion() }) { Text("取消忽略") }
                                } else {
                                    TextButton(onClick = { updateManager.ignoreVersion(s.latestVersion) }) { Text("忽略此版本") }
                                }
                            }
                            Text(
                                if (s.ignored) {
                                    "已忽略此版本：「我的」不再提示，手动检查与本页仍可看到，也仍可打开发布页。发现更高版本时会重新提醒。"
                                } else {
                                    "将通过系统浏览器打开官方发布页，下载 APK 后手动安装。忽略仅影响「我的」提示，本页与发布页仍可查看。"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    // ---------- 可展开的技术原因 ----------
                    Spacer(Modifier.height(8.dp))
                    TextButton(onClick = { showDetail = !showDetail }, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
                        Text(if (showDetail) "收起原因 ▴" else "查看原因 ▾")
                    }
                    if (showDetail) {
                        Column(
                            Modifier.fillMaxWidth().padding(top = 2.dp)
                                .padding(horizontal = 2.dp),
                        ) {
                            Text(
                                "最近尝试：" + if (lastTry > 0) formatTime(lastTry) else "尚未检查",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                "最近成功：" + if (lastSuccess > 0) formatTime(lastSuccess) else "暂无成功记录",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            val s = state
                            if (s is UpdateState.Failed) {
                                s.primaryFailure?.let { f -> DetailLine("主渠道（版本清单）", f) }
                                s.apiFailure?.let { f -> DetailLine("备用渠道（Releases API）", f) }
                                if (s.bothWaiting) {
                                    Text(
                                        "两个渠道都在等待期内，本次没有发出网络请求。",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                s.retryAt?.let {
                                    Text(
                                        "最早可重新尝试：${UpdateRetryTime.localDateTime(it)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            } else if (s is UpdateState.UpToDate) {
                                Text(
                                    "检查结果：v${s.latestVersion}（versionCode ${s.latestVersionCode ?: "未知"}）· 来源：${s.source.label}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            } else if (s is UpdateState.Available) {
                                Text(
                                    "检查结果：v${s.latestVersion}（versionCode ${s.latestVersionCode ?: "未知"}）· 来源：${s.source.label}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text(
                                "版本清单：${UpdateEndpoints.PAGES_URL}\n备用接口：${UpdateEndpoints.API_URL}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else {
                        Text(
                            "最近尝试：" + if (lastTry > 0) formatTime(lastTry) else "尚未检查" +
                                " · 最近成功：" + if (lastSuccess > 0) formatTime(lastSuccess) else "暂无成功记录",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            Text(
                "官方发布页：${UpdateEndpoints.RELEASES_PAGE}",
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
                    "联网仅用于检查软件更新：正常优先读取 GitHub Pages 上的静态版本清单（version.json），主渠道不可用或内容异常时才访问 GitHub Releases 公开接口。" +
                    "检查请求不附带漫画、图片、作者信息、阅读记录或设备唯一标识，也不上传任何私人数据；下载由系统浏览器打开官方发布页后手动进行。",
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

@Composable
private fun DetailLine(title: String, failure: ChannelFailure) {
    val stateText = if (failure.skipped) "等待期内未请求" else failure.detail
    Text(
        "$title：${failure.message}（$stateText）",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

private fun formatTime(millis: Long): String =
    if (millis > 0) UpdateRetryTime.localDateTime(millis) else "暂无记录"