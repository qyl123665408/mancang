package com.mancang.shelf.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.mancang.shelf.data.ChapterReadStateEntity
import com.mancang.shelf.data.ChapterWithInfo
import com.mancang.shelf.data.CoverEdit
import com.mancang.shelf.data.ImageStore
import com.mancang.shelf.data.LibraryRepository
import com.mancang.shelf.data.ReadState
import kotlinx.coroutines.launch
import java.io.File

/** 作者编辑页里某一类封面的草稿选择。 */
sealed interface CoverDraft {
    data object Keep : CoverDraft
    data object Remove : CoverDraft
    data class Picked(val uri: Uri) : CoverDraft

    fun toCoverEdit(): CoverEdit = when (this) {
        is Keep -> CoverEdit.Keep
        is Remove -> CoverEdit.Remove
        is Picked -> CoverEdit.FromUri(uri)
    }
}

/**
 * 作者编辑页（仅作者模式）：书架封面（3:4）、详情大图（5:4）、漫画名称、简介，
 * 可「预览详情页」查看草稿效果（未保存前不写数据库），保存后回到详情页。
 * comicId = null 表示新建漫画。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ComicEditorScreen(
    comicId: Long?,
    repo: LibraryRepository,
    imageStore: ImageStore,
    onBack: () -> Unit,
    onSaved: (Long) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var inited by remember { mutableStateOf(false) }
    var notFound by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var originalTitle by remember { mutableStateOf("") }
    var originalDesc by remember { mutableStateOf("") }
    var originalShelf by remember { mutableStateOf<String?>(null) }
    var originalDetail by remember { mutableStateOf<String?>(null) }
    var shelfDraft by remember { mutableStateOf<CoverDraft>(CoverDraft.Keep) }
    var detailDraft by remember { mutableStateOf<CoverDraft>(CoverDraft.Keep) }
    var saving by remember { mutableStateOf(false) }
    var showPreview by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }

    LaunchedEffect(comicId) {
        if (comicId != null) {
            val c = runCatching { repo.getComic(comicId) }.getOrNull()
            if (c == null) {
                notFound = true
            } else {
                title = c.title
                description = c.description
                originalTitle = c.title
                originalDesc = c.description
                originalShelf = c.coverFileName
                originalDetail = c.detailCoverFileName
            }
        }
        inited = true
    }

    val dirty = title != originalTitle || description != originalDesc ||
        shelfDraft != CoverDraft.Keep || detailDraft != CoverDraft.Keep

    fun requestBack() {
        if (saving) return
        if (dirty) confirmDiscard = true else onBack()
    }
    BackHandler { requestBack() }

    val shelfPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) shelfDraft = CoverDraft.Picked(uri)
    }
    val detailPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) detailDraft = CoverDraft.Picked(uri)
    }

    val shelfModel: Any? = when (val d = shelfDraft) {
        is CoverDraft.Picked -> d.uri
        is CoverDraft.Keep -> originalShelf?.let { imageStore.coverFile(it) }?.takeIf { it.exists() }
        is CoverDraft.Remove -> null
    }
    val detailOwnModel: Any? = when (val d = detailDraft) {
        is CoverDraft.Picked -> d.uri
        is CoverDraft.Keep -> originalDetail?.let { imageStore.coverFile(it) }?.takeIf { it.exists() }
        is CoverDraft.Remove -> null
    }
    // 详情大图回退：没有独立详情大图时回退书架封面
    val detailModel: Any? = detailOwnModel ?: shelfModel

    fun save() {
        val t = title.trim()
        if (t.isEmpty()) {
            scope.launch { snackbarHostState.showSnackbar("请先填写漫画名称") }
            return
        }
        saving = true
        scope.launch {
            val res = runCatching {
                repo.saveComicEdit(
                    comicId = comicId,
                    title = t,
                    description = description.trim(),
                    shelfCover = shelfDraft.toCoverEdit(),
                    detailCover = detailDraft.toCoverEdit(),
                )
            }
            saving = false
            val id = res.getOrNull()
            when {
                res.isFailure -> snackbarHostState.showSnackbar(
                    "保存失败：${res.exceptionOrNull()?.message ?: "未知错误"}"
                )
                id == null -> snackbarHostState.showSnackbar("保存失败：图片无法读取或存储空间不足，请重新选择图片后再试")
                else -> onSaved(id)
            }
        }
    }

    if (showPreview) {
        DraftDetailPreview(
            title = title.trim().ifBlank { "（未填写漫画名称）" },
            description = description.trim(),
            detailModel = detailModel,
            repo = repo,
            imageStore = imageStore,
            comicIdForChapters = comicId,
            onBack = { showPreview = false },
        )
        return
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(if (comicId == null) "新建漫画" else "编辑漫画") },
                navigationIcon = {
                    IconButton(onClick = { requestBack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") }
                },
                actions = {
                    TextButton(onClick = { showPreview = true }, enabled = inited && !notFound && !saving) { Text("预览") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        when {
            !inited -> Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("正在读取…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            notFound -> Column(
                Modifier.padding(padding).fillMaxSize().padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("这本漫画不存在或已被删除", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(12.dp))
                TextButton(onClick = onBack) { Text("返回") }
            }
            else -> Column(
                Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            ) {
                if (saving) {
                    LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 8.dp))
                }

                // ---------- 书架封面 ----------
                SectionLabel("书架封面（3:4 竖图，用于书架与全部漫画列表）")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    DraftPreviewBox(
                        model = shelfModel,
                        modifier = Modifier.width(118.dp).aspectRatio(0.75f),
                        contentScale = ContentScale.Crop,
                        emptyHint = "未设置\n将使用第一话首图",
                    )
                    Spacer(Modifier.width(16.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(onClick = { shelfPicker.launch(arrayOf("image/*")) }, enabled = !saving) { Text("更换封面") }
                        TextButton(
                            onClick = { shelfDraft = CoverDraft.Remove },
                            enabled = !saving && shelfDraft != CoverDraft.Remove && (shelfDraft is CoverDraft.Picked || originalShelf != null),
                        ) { Text("移除封面") }
                        if (shelfDraft != CoverDraft.Keep) {
                            Text(
                                if (shelfDraft is CoverDraft.Picked) "已选择新封面，保存后生效" else "保存后移除自定义封面",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }

                // ---------- 详情大图 ----------
                SectionLabel("详情大图（5:4 横图，用于详情页顶部大图；不设置则回退书架封面 / 第一话首图）")
                DraftPreviewBox(
                    model = detailModel,
                    modifier = Modifier.fillMaxWidth().aspectRatio(1.25f),
                    contentScale = ContentScale.Crop,
                    emptyHint = "未设置详情大图\n详情页将回退显示书架封面或第一话首图",
                )
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = { detailPicker.launch(arrayOf("image/*")) }, enabled = !saving) { Text("选择详情图片") }
                    Spacer(Modifier.width(8.dp))
                    TextButton(
                        onClick = { detailDraft = CoverDraft.Remove },
                        enabled = !saving && detailDraft != CoverDraft.Remove && (detailDraft is CoverDraft.Picked || originalDetail != null),
                    ) { Text("移除详情大图") }
                }
                if (detailDraft != CoverDraft.Keep) {
                    Text(
                        if (detailDraft is CoverDraft.Picked) "已选择新详情大图，保存后生效；不会影响书架封面"
                        else "保存后移除独立详情大图（回退到书架封面）",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }

                // ---------- 文字信息 ----------
                SectionLabel("漫画信息")
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("漫画名称") },
                    singleLine = true,
                    isError = title.isBlank(),
                    supportingText = if (title.isBlank()) ({ Text("名称不能为空") }) else null,
                    enabled = !saving,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("漫画简介（可留空，保留换行）") },
                    minLines = 4,
                    maxLines = 10,
                    enabled = !saving,
                    modifier = Modifier.fillMaxWidth(),
                )

                Spacer(Modifier.height(18.dp))
                Button(
                    onClick = { save() },
                    enabled = !saving && title.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(if (saving) "正在保存…" else "保存") }
                Text(
                    "保存后立即生效：名称、简介、书架封面与详情大图；被替换或移除的旧封面文件会同时删除。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp, bottom = 32.dp),
                )
            }
        }
    }

    if (confirmDiscard) {
        ConfirmDialog(
            title = "放弃修改？",
            text = "当前有尚未保存的修改，返回后这些修改会丢失。",
            confirmText = "放弃修改",
            destructive = true,
            onConfirm = { confirmDiscard = false; onBack() },
            onDismiss = { confirmDiscard = false },
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 16.dp, bottom = 8.dp),
    )
}

@Composable
private fun DraftPreviewBox(
    model: Any?,
    modifier: Modifier,
    contentScale: ContentScale,
    emptyHint: String,
) {
    val base = modifier.clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
    if (model != null) {
        val context = LocalContext.current
        AsyncImage(
            model = ImageRequest.Builder(context).data(model).crossfade(true).build(),
            contentDescription = "封面预览",
            contentScale = contentScale,
            modifier = base,
        )
    } else {
        Box(base, contentAlignment = Alignment.Center) {
            Text(
                emptyHint,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(8.dp),
            )
        }
    }
}

/**
 * 作者编辑页的「预览详情页」：用未保存的草稿标题、简介、封面按读者视角预览详情页布局。
 * 只做展示，章节来自已保存的数据（新建漫画暂无章节），不会写入任何内容。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DraftDetailPreview(
    title: String,
    description: String,
    detailModel: Any?,
    repo: LibraryRepository,
    imageStore: ImageStore,
    comicIdForChapters: Long?,
    onBack: () -> Unit,
) {
    BackHandler { onBack() }
    val chapters by (if (comicIdForChapters != null) repo.observeChaptersWithInfo(comicIdForChapters) else kotlinx.coroutines.flow.flowOf(emptyList<ChapterWithInfo>()))
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val heroHeight = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.38f).dp

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("预览详情页（草稿）") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回编辑") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        LazyColumn(Modifier.padding(padding).fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
            item(key = "hero") {
                Box(Modifier.fillMaxWidth().height(heroHeight).background(MaterialTheme.colorScheme.surfaceVariant)) {
                    if (detailModel != null) {
                        val context = LocalContext.current
                        AsyncImage(
                            model = ImageRequest.Builder(context).data(detailModel).crossfade(true).build(),
                            contentDescription = "详情大图预览",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.matchParentSize(),
                        )
                    }
                    Box(
                        Modifier.matchParentSize().background(
                            Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f)))
                        )
                    )
                    Text(
                        title,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.align(Alignment.BottomStart).padding(16.dp),
                    )
                }
            }
            item(key = "buttons") {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    OutlinedButton(onClick = {}, enabled = false, modifier = Modifier.weight(1f)) { Text("加入书架") }
                    Button(onClick = {}, enabled = false, modifier = Modifier.weight(1f)) { Text("立即阅读") }
                }
                Text(
                    "预览模式：按钮不可点击；保存后返回详情页即可正常操作。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
            item(key = "desc") {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                    Text("简介", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        description.ifBlank { "暂无简介" },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (description.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            item(key = "chapters-title") {
                Text(
                    "章节目录（共 ${chapters.size} 话）",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 4.dp),
                )
            }
            if (chapters.isEmpty()) {
                item(key = "chapters-empty") {
                    Text(
                        "暂未添加章节",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                }
            } else {
                itemsIndexed(chapters, key = { _, c -> c.chapter.id }) { index, c ->
                    val thumb = c.firstPageFile?.let { imageStore.thumbFile(it) }?.takeIf { it.exists() }
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CoverImage(thumb, Modifier.width(36.dp).aspectRatio(0.75f))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                c.chapter.title,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                if (c.pageCount == 0) "暂无内容" else "${c.pageCount} 张图片",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            when (c.readState) {
                                ReadState.READ -> "已读"
                                ReadState.READING -> "阅读中"
                                else -> "未读"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}