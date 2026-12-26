package com.mancang.shelf.ui

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.mancang.shelf.data.ChapterCoverMode
import com.mancang.shelf.data.ChapterEntity
import com.mancang.shelf.data.ImageStore
import com.mancang.shelf.data.LibraryRepository
import com.mancang.shelf.data.PageEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** 章节封面设置页的选择状态。 */
private sealed interface CoverChoice {
    /** 3.4 默认：自动 · 人物优先（倒数第二张起逐张找人物，命中即裁 3:4；无人物回退倒数第二张无裁剪） */
    data object AutoPerson : CoverChoice
    /** 3.4 显式旧规则：自动 · 倒数第二张（不检测人物、不裁剪） */
    data object AutoSecond : CoverChoice
    data object AutoFirst : CoverChoice
    data class Page(val fileName: String) : CoverChoice
    data class UriImg(val uri: Uri) : CoverChoice
    /** 当前已保存的自选封面（未改动）。 */
    data object SavedCustom : CoverChoice
}

private fun CoverChoice.supportsCrop(): Boolean = this is CoverChoice.Page || this is CoverChoice.UriImg

/**
 * 章节封面设置页（2.1，仅作者）：
 *  - 自动规则与已保存自选封面按原图比例预览（不裁剪）；从本话选图 / 手机选图进入手动裁剪（COVER）：
 *    3:4 预览框内双指缩放 / 拖动平移（限制不露白边）、放大 / 缩小 / 重置按钮，保存 480×640 独立封面文件；
 *  - 「恢复默认」= 选择自动人物优先（保存后生效）；「取消」直接返回不写入；
 *  - 保存失败给出原因并保留当前选择，可重试。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChapterCoverScreen(
    chapterId: Long,
    repo: LibraryRepository,
    imageStore: ImageStore,
    autoThumbs: com.mancang.shelf.data.ChapterAutoThumbService? = null,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var chapter by remember { mutableStateOf<ChapterEntity?>(null) }
    var pages by remember { mutableStateOf<List<PageEntity>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var choice by remember { mutableStateOf<CoverChoice>(CoverChoice.AutoPerson) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var panX by remember { mutableFloatStateOf(0f) }
    var panY by remember { mutableFloatStateOf(0f) }
    var aspect by remember { mutableFloatStateOf(1f) }
    var saving by remember { mutableStateOf(false) }
    var saveError by remember { mutableStateOf<String?>(null) }
    var showPagePicker by remember { mutableStateOf(false) }

    LaunchedEffect(chapterId) {
        val ch = runCatching { repo.getChapter(chapterId) }.getOrNull()
        val pg = runCatching { repo.listPages(chapterId) }.getOrElse { emptyList() }
        chapter = ch
        pages = pg
        if (ch != null) {
            choice = when (ch.chapterCoverMode) {
                ChapterCoverMode.AUTO_FIRST -> CoverChoice.AutoFirst
                ChapterCoverMode.AUTO_LEGACY_SECOND_LAST -> CoverChoice.AutoSecond
                ChapterCoverMode.CUSTOM -> if (!ch.chapterCoverFileName.isNullOrBlank() && imageStore.coverFile(ch.chapterCoverFileName!!).exists()) CoverChoice.SavedCustom else CoverChoice.AutoPerson
                else -> CoverChoice.AutoPerson // 0 = 3.4 默认人物优先；未知值同样按新默认
            }
        }
        loading = false
    }

    // 裁剪来源的宽高比（只有进入裁剪模式才需要）
    LaunchedEffect(choice) {
        if (!choice.supportsCrop()) return@LaunchedEffect
        zoom = 1f
        panX = 0f
        panY = 0f
        aspect = withContext(Dispatchers.IO) {
            when (val c = choice) {
                is CoverChoice.Page -> {
                    val p = pages.firstOrNull { it.fileName == c.fileName }
                    if (p != null && p.width > 0 && p.height > 0) p.width.toFloat() / p.height.toFloat()
                    else decodeAspect(imageStore.pageFile(c.fileName))
                }
                is CoverChoice.UriImg -> decodeAspectUri(context, c.uri)
                else -> 1f
            }
        }.coerceAtLeast(0.05f)
    }

    val customPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) choice = CoverChoice.UriImg(uri)
    }

    // 裁剪平移范围（相对预览框宽高的比例）：3:4 框内 zoom 倍时 image 覆盖框后多余的宽度 / 2
    fun maxPanXFor(z: Float): Float = ((z * maxOf(1f, aspect * (4f / 3f))) - 1f).coerceAtLeast(0f) / 2f
    fun maxPanYFor(z: Float): Float = ((z * maxOf(1f, 0.75f / aspect)) - 1f).coerceAtLeast(0f) / 2f
    fun setZoom(z: Float) {
        val nz = z.coerceIn(1f, 5f)
        zoom = nz
        panX = panX.coerceIn(-maxPanXFor(nz), maxPanXFor(nz))
        panY = panY.coerceIn(-maxPanYFor(nz), maxPanYFor(nz))
    }

    fun cropSpec() = ImageStore.CropSpec(
        zoom = zoom.coerceIn(1f, 5f),
        panX = panX.coerceIn(-maxPanXFor(zoom), maxPanXFor(zoom)),
        panY = panY.coerceIn(-maxPanYFor(zoom), maxPanYFor(zoom)),
        mode = ImageStore.CropMode.COVER,
    )

    fun save() {
        if (saving) return
        val c = choice
        if (c is CoverChoice.SavedCustom) { onBack(); return }
        saving = true
        saveError = null
        scope.launch {
            val ok = runCatching {
                repo.saveChapterCover(
                    chapterId,
                    when (c) {
                        is CoverChoice.AutoPerson -> com.mancang.shelf.data.ChapterCoverEdit.AutoPerson
                        is CoverChoice.AutoSecond -> com.mancang.shelf.data.ChapterCoverEdit.AutoLegacySecondLast
                        is CoverChoice.AutoFirst -> com.mancang.shelf.data.ChapterCoverEdit.AutoFirst
                        is CoverChoice.Page -> com.mancang.shelf.data.ChapterCoverEdit.FromPage(c.fileName, cropSpec())
                        is CoverChoice.UriImg -> com.mancang.shelf.data.ChapterCoverEdit.FromUri(c.uri, cropSpec())
                        is CoverChoice.SavedCustom -> com.mancang.shelf.data.ChapterCoverEdit.AutoPerson
                    },
                )
            }
            saving = false
            when {
                ok.isFailure -> saveError = "保存失败：${ok.exceptionOrNull()?.message ?: "未知错误"}"
                ok.getOrNull() == true -> onBack()
                else -> saveError = "保存失败：图片无法读取、章节已不存在或存储空间不足"
            }
        }
    }

    BackHandler(enabled = !saving) {
        if (showPagePicker) showPagePicker = false else onBack()
    }

    // 自动规则的预览文件与说明
    val validPages = remember(pages) { pages.filter { imageStore.pageFile(it.fileName).exists() } }
    val autoSecondPage: PageEntity? = if (validPages.size >= 2) validPages[validPages.size - 2] else validPages.firstOrNull()
    val autoFirstPage: PageEntity? = validPages.firstOrNull()
    // 3.4：选择「自动 · 人物优先」时异步生成 / 读取人物裁剪预览（离线，不阻塞界面）
    var autoPersonFile by remember(chapterId) { mutableStateOf<File?>(null) }
    var autoPersonChecked by remember(chapterId) { mutableStateOf(false) }
    LaunchedEffect(choice, validPages, autoThumbs) {
        if (choice is CoverChoice.AutoPerson) {
            if (validPages.isEmpty() || autoThumbs == null) {
                autoPersonFile = null
                autoPersonChecked = true
            } else {
                autoPersonChecked = false
                autoPersonFile = autoThumbs.loadOrGenerate(chapterId, validPages)
                autoPersonChecked = true
            }
        } else {
            autoPersonFile = null
            autoPersonChecked = false
        }
    }
    val previewFile: File? = when (val c = choice) {
        is CoverChoice.AutoPerson -> autoPersonFile ?: autoSecondPage?.let { imageStore.pageFile(it.fileName) }
        is CoverChoice.AutoSecond -> autoSecondPage?.let { imageStore.pageFile(it.fileName) }
        is CoverChoice.AutoFirst -> autoFirstPage?.let { imageStore.pageFile(it.fileName) }
        is CoverChoice.Page -> imageStore.pageFile(c.fileName)
        is CoverChoice.UriImg -> null
        is CoverChoice.SavedCustom -> chapter?.chapterCoverFileName?.let { imageStore.coverFile(it) }?.takeIf { it.exists() }
    }
    val previewModel: Any? = when (val c = choice) {
        is CoverChoice.UriImg -> c.uri
        is CoverChoice.Page -> imageStore.pageFile(c.fileName)
        is CoverChoice.AutoPerson -> autoPersonFile ?: autoSecondPage?.let { imageStore.pageFile(it.fileName) }
        is CoverChoice.AutoSecond -> autoSecondPage?.let { imageStore.pageFile(it.fileName) }
        is CoverChoice.AutoFirst -> autoFirstPage?.let { imageStore.pageFile(it.fileName) }
        is CoverChoice.SavedCustom -> chapter?.chapterCoverFileName?.let { imageStore.coverFile(it) }?.takeIf { it.exists() }
    }
    val ruleLabel = when (val c = choice) {
        is CoverChoice.AutoPerson -> when {
            validPages.isEmpty() -> "暂无图片（占位）"
            autoPersonFile != null -> "自动 · 人物优先（已从倒数第二张起找到人物并裁剪 3:4）"
            !autoPersonChecked -> "自动 · 人物优先（正在从倒数第二张起逐张查找人物…）"
            else -> "自动 · 人物优先（未找到合适人物，回退倒数第二张无裁剪）"
        }
        is CoverChoice.AutoSecond -> if (autoSecondPage == null) "暂无图片（占位）" else "自动 · 倒数第二张（旧规则，不检测人物，原图比例显示；第 ${validPages.indexOf(autoSecondPage) + 1} 张）"
        is CoverChoice.AutoFirst -> if (autoFirstPage == null) "暂无图片（占位）" else "自动 · 第一张（原图比例显示）"
        is CoverChoice.Page -> "自选 · 本话第 ${pages.indexOfFirst { it.fileName == c.fileName } + 1} 张（3:4 手动裁剪）"
        is CoverChoice.UriImg -> "自选 · 手机图片（3:4 手动裁剪）"
        is CoverChoice.SavedCustom -> "自选封面（已保存，原图比例）"
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("章节封面", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack, enabled = !saving) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "取消") }
                },
                actions = {
                    TextButton(onClick = { save() }, enabled = !loading && !saving && chapter != null) {
                        Text(if (saving) "保存中…" else "保存", fontWeight = FontWeight.SemiBold)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        bottomBar = {
            if (!loading && chapter != null) {
                Surface(tonalElevation = 3.dp, shadowElevation = 8.dp) {
                    Row(
                        Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedButton(
                            onClick = { choice = CoverChoice.AutoPerson },
                            enabled = !saving,
                            modifier = Modifier.weight(1f),
                        ) { Text("恢复默认", maxLines = 1) }
                        OutlinedButton(onClick = onBack, enabled = !saving, modifier = Modifier.weight(1f)) { Text("取消", maxLines = 1) }
                        Button(onClick = { save() }, enabled = !saving, modifier = Modifier.weight(1f)) { Text(if (saving) "保存中…" else "保存", maxLines = 1) }
                    }
                }
            }
        },
    ) { padding ->
        when {
            loading -> Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            chapter == null -> Column(
                Modifier.padding(padding).fillMaxSize().padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("章节不存在或已被删除", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(12.dp))
                TextButton(onClick = onBack) { Text("返回") }
            }
            showPagePicker -> {
                // 从本话选图
                Column(Modifier.padding(padding).fillMaxSize()) {
                    Text(
                        "选择本话的一张图片作为章节封面（下一步可裁剪）",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                    if (pages.isEmpty()) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("这一话还没有图片，可从手机选择独立图片", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(3),
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            itemsIndexed(pages, key = { _, p -> "pg-${p.fileName}" }) { index, p ->
                                Box(
                                    Modifier
                                        .aspectRatio(0.75f)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant)
                                        .clickable {
                                            showPagePicker = false
                                            choice = CoverChoice.Page(p.fileName)
                                        },
                                ) {
                                    AsyncImage(
                                        model = ImageRequest.Builder(context).data(imageStore.thumbFile(p.fileName)).crossfade(true).build(),
                                        contentDescription = "第 ${index + 1} 张",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                    Box(
                                        Modifier.align(Alignment.TopStart).padding(4.dp).clip(RoundedCornerShape(4.dp)).background(Color.Black.copy(alpha = 0.55f)).padding(horizontal = 5.dp, vertical = 1.dp),
                                    ) { Text("${index + 1}", color = Color.White, fontSize = 11.sp) }
                                }
                            }
                        }
                    }
                }
            }
            else -> {
                val ch = chapter!!
                Column(
                    Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                ) {
                    if (saving) LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 6.dp))
                    saveError?.let { err ->
                        Surface(color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
                            Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.weight(1f))
                                TextButton(onClick = { saveError = null }) { Text("知道了") }
                            }
                        }
                    }
                    if (ch.chapterCoverMode == ChapterCoverMode.CUSTOM && (ch.chapterCoverFileName.isNullOrBlank() || !imageStore.coverFile(ch.chapterCoverFileName!!).exists())) {
                        Surface(color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                            Text(
                                "已保存的自选封面文件缺失，目录和详情页已回退显示默认封面。可重新选择封面，或点「恢复默认」。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(12.dp),
                            )
                        }
                    }

                    // ---------- 预览：手动裁剪为 3:4；自动 / 已保存自选按原图比例 ----------
                    val cropping = choice.supportsCrop()
                    Text(
                        if (cropping) "预览（3:4 手动裁剪）" else "预览（原图比例）",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 12.dp, bottom = 6.dp),
                    )
                    Row(verticalAlignment = Alignment.Top) {
                        if (cropping) {
                            BoxWithConstraints(
                                Modifier.width(170.dp).aspectRatio(0.75f).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
                            ) {
                                if (previewModel == null) {
                                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        Text("暂无图片\n显示占位图", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                } else {
                                    val wPx = with(LocalDensity.current) { maxWidth.toPx() }.coerceAtLeast(1f)
                                    val hPx = with(LocalDensity.current) { maxHeight.toPx() }.coerceAtLeast(1f)
                                    Box(
                                        Modifier.fillMaxSize().pointerInput(wPx, hPx, aspect) {
                                            detectTransformGestures { centroid, pan, zoomChange, _ ->
                                                val oldZoom = zoom
                                                val newZoom = (oldZoom * zoomChange).coerceIn(1f, 5f)
                                                val ratio = newZoom / oldZoom
                                                val rcX = centroid.x - wPx / 2f
                                                val rcY = centroid.y - hPx / 2f
                                                var pX = (rcX - ratio * (rcX - panX * wPx)) / wPx + pan.x / wPx
                                                var pY = (rcY - ratio * (rcY - panY * hPx)) / hPx + pan.y / hPx
                                                zoom = newZoom
                                                pX = pX.coerceIn(-maxPanXFor(newZoom), maxPanXFor(newZoom))
                                                pY = pY.coerceIn(-maxPanYFor(newZoom), maxPanYFor(newZoom))
                                                panX = pX
                                                panY = pY
                                            }
                                        },
                                    )
                                    AsyncImage(
                                        model = ImageRequest.Builder(context).data(previewModel).crossfade(false).build(),
                                        contentDescription = "章节封面预览",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize().graphicsLayer {
                                            val maxPanX = maxPanXFor(zoom)
                                            val maxPanY = maxPanYFor(zoom)
                                            scaleX = zoom
                                            scaleY = zoom
                                            translationX = panX.coerceIn(-maxPanX, maxPanX) * wPx
                                            translationY = panY.coerceIn(-maxPanY, maxPanY) * hPx
                                            transformOrigin = TransformOrigin(0.5f, 0.5f)
                                            clip = true
                                        },
                                    )
                                }
                            }
                        } else {
                            OriginalRatioImage(
                                model = previewFile,
                                height = 170.dp,
                                maxWidth = 190.dp,
                                minWidth = 80.dp,
                                contentDescription = "章节封面预览",
                                shape = RoundedCornerShape(10.dp),
                            )
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text("目录行小样", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(6.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (cropping) {
                                    Box(Modifier.width(42.dp).aspectRatio(0.75f).clip(RoundedCornerShape(4.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
                                        if (previewModel != null) {
                                            AsyncImage(
                                                model = ImageRequest.Builder(context).data(previewModel).crossfade(false).build(),
                                                contentDescription = null,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize().graphicsLayer {
                                                    scaleX = zoom
                                                    scaleY = zoom
                                                    transformOrigin = TransformOrigin(0.5f, 0.5f)
                                                    clip = true
                                                },
                                            )
                                        }
                                    }
                                } else {
                                    OriginalRatioImage(
                                        model = previewFile,
                                        height = 48.dp,
                                        maxWidth = 140.dp,
                                        minWidth = 24.dp,
                                        contentDescription = null,
                                        shape = RoundedCornerShape(4.dp),
                                    )
                                }
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(ch.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${pages.size} 张图片", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Surface(shape = RoundedCornerShape(6.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                                    Text("未读", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            Text(ruleLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            if (cropping) {
                                Spacer(Modifier.height(8.dp))
                                Text("双指缩放 / 单指拖动调整裁剪位置（不会露出白边）", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Spacer(Modifier.height(6.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    OutlinedButton(onClick = { setZoom(zoom - 0.25f) }, contentPadding = PaddingValues(horizontal = 8.dp), modifier = Modifier.height(34.dp)) { Text("缩小", fontSize = 12.sp) }
                                    OutlinedButton(onClick = { setZoom(zoom + 0.25f) }, contentPadding = PaddingValues(horizontal = 8.dp), modifier = Modifier.height(34.dp)) { Text("放大", fontSize = 12.sp) }
                                    OutlinedButton(onClick = { setZoom(1f); panX = 0f; panY = 0f }, contentPadding = PaddingValues(horizontal = 8.dp), modifier = Modifier.height(34.dp)) { Text("重置", fontSize = 12.sp) }
                                }
                                Text("缩放 ${"%.2f".format(zoom)}×", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                            } else {
                                Spacer(Modifier.height(6.dp))
                                Text("按原图比例完整显示，不裁剪、不拉伸", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }

                    // ---------- 封面规则 ----------
                    Text(
                        "选择章节封面",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 16.dp, bottom = 4.dp),
                    )
                    ChoiceRow(
                        title = "自动 · 人物优先（倒数第二张起，默认）",
                        subtitle = "从倒数第二张有效图向前逐张离线检测人物，查到第一张可用人物立即裁剪为 3:4（480×640）；都没有人物时回退倒数第二张无裁剪；最后一张不参与查找",
                        selected = choice is CoverChoice.AutoPerson,
                        enabled = !saving,
                        onClick = { choice = CoverChoice.AutoPerson },
                    )
                    ChoiceRow(
                        title = "自动使用第一张有效图片",
                        subtitle = "适合希望目录封面始终是第一张的作品（不裁剪，按原图比例显示）",
                        selected = choice is CoverChoice.AutoFirst,
                        enabled = !saving,
                        onClick = { choice = CoverChoice.AutoFirst },
                    )
                    ChoiceRow(
                        title = "自动 · 倒数第二张（旧规则）",
                        subtitle = "旧版本默认：直接使用倒数第二张有效图片，不检测人物、不裁剪；只有一张时用这一张",
                        selected = choice is CoverChoice.AutoSecond,
                        enabled = !saving,
                        onClick = { choice = CoverChoice.AutoSecond },
                    )
                    ChoiceRow(
                        title = "从本话选择图片并裁剪（3:4 手动模式）",
                        subtitle = if (pages.isEmpty()) "这一话还没有图片" else "共 ${pages.size} 张可选，可缩放与移动裁剪为 3:4（480×640）",
                        selected = choice is CoverChoice.Page,
                        enabled = !saving && pages.isNotEmpty(),
                        onClick = { showPagePicker = true },
                    )
                    ChoiceRow(
                        title = "从手机选择独立图片并裁剪（3:4 手动模式）",
                        subtitle = "导入一份独立的 3:4 封面（480×640），不影响本话正文",
                        selected = choice is CoverChoice.UriImg,
                        enabled = !saving,
                        onClick = { customPicker.launch(arrayOf("image/*")) },
                    )
                    if (choice is CoverChoice.SavedCustom) {
                        ChoiceRow(
                            title = "当前：已保存的自选封面",
                            subtitle = "选择其他方式后保存才会替换当前自选封面",
                            selected = true,
                            enabled = false,
                            onClick = {},
                        )
                    }
                    Text(
                        "保存后立即生效：详情页目录与章节目录行会按原图比例完整显示新的章节封面；手动 3:4 裁剪模式仍生成 480×640。备份只包含封面规则与自选封面文件（人物裁剪图是本地派生缓存，不入备份，可按当前图片自动重建）。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp, bottom = 24.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ChoiceRow(title: String, subtitle: String, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (selected) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f) else MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .then(if (selected) Modifier.border(1.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(12.dp)) else Modifier)
            .clickable(enabled = enabled, onClick = onClick),
    ) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            RadioButton(selected = selected, onClick = if (enabled) onClick else null, enabled = enabled)
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
                Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** 文件图片的宽高比（读头部尺寸，不解码整图）；失败按 1:1。 */
private fun decodeAspect(file: File): Float {
    if (!file.exists()) return 1f
    return try {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, o)
        if (o.outWidth > 0 && o.outHeight > 0) o.outWidth.toFloat() / o.outHeight.toFloat() else 1f
    } catch (_: Throwable) {
        1f
    }
}

private fun decodeAspectUri(context: android.content.Context, uri: Uri): Float {
    return try {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
        if (o.outWidth > 0 && o.outHeight > 0) o.outWidth.toFloat() / o.outHeight.toFloat() else 1f
    } catch (_: Throwable) {
        1f
    }
}