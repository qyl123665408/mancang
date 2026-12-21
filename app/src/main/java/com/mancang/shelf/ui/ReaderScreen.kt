package com.mancang.shelf.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.List
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.mancang.shelf.data.ChapterEntity
import com.mancang.shelf.data.ImageStore
import com.mancang.shelf.data.LibraryRepository
import com.mancang.shelf.data.PageEntity
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * 阅读页 · 沉浸式条漫阅读：
 *  - 图片按屏幕宽度自适应、同一话内无间隙连续滚动；
 *  - 点击屏幕显示 / 隐藏操作栏（同时切换系统状态栏），双指缩放、双击放大；
 *  - 顶部/底部进度条可拖动快速定位；
 *  - 滑到本话末尾自动停留，必须手动点击「下一话」才切换；
 *  - 自动记忆阅读位置（图片 ID + 位置提示），退出或切换章节时立即落盘。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderScreen(
    comicId: Long,
    initialChapterId: Long,
    repo: LibraryRepository,
    onBack: () -> Unit,
) {
    val imageStore = repo.imageStore
    var chapterId by remember { mutableStateOf(initialChapterId) }
    val chapters by produceState<List<ChapterEntity>>(initialValue = emptyList(), comicId) {
        repo.observeChapters(comicId).collect { value = it }
    }
    val pagesState by produceState<List<PageEntity>?>(initialValue = null, chapterId) {
        repo.observePages(chapterId).collect { value = it }
    }
    var startIndex by remember(chapterId) { mutableStateOf<Int?>(null) }
    LaunchedEffect(chapterId) {
        startIndex = repo.resolveStartIndex(comicId, chapterId)
    }

    BackHandler { onBack() }

    val pages = pagesState
    val idx = startIndex
    when {
        idx == null || pages == null -> {
            Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Color(0xFFE0E0E0))
            }
        }
        pages.isEmpty() -> {
            EmptyChapter(
                chapterTitle = chapters.firstOrNull { it.id == chapterId }?.title ?: "本话",
                onBack = onBack,
            )
        }
        else -> {
            key(chapterId) {
                ReaderContent(
                    comicId = comicId,
                    chapterId = chapterId,
                    chapters = chapters,
                    pages = pages,
                    startIndex = idx.coerceIn(0, pages.lastIndex),
                    imageStore = imageStore,
                    repo = repo,
                    onBack = onBack,
                    onSwitchChapter = { chapterId = it },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReaderContent(
    comicId: Long,
    chapterId: Long,
    chapters: List<ChapterEntity>,
    pages: List<PageEntity>,
    startIndex: Int,
    imageStore: ImageStore,
    repo: LibraryRepository,
    onBack: () -> Unit,
    onSwitchChapter: (Long) -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = startIndex)

    var uiVisible by remember { mutableStateOf(true) }
    var showCatalog by remember { mutableStateOf(false) }
    var sliderValue by remember { mutableFloatStateOf(-1f) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }

    val chapter = chapters.firstOrNull { it.id == chapterId }
    val chapterIdx = chapters.indexOfFirst { it.id == chapterId }
    val prevChapter = chapters.getOrNull(chapterIdx - 1)
    val nextChapter = chapters.getOrNull(chapterIdx + 1)

    // 进入阅读页时系统栏是可见的，记下此时的状态栏/导航栏高度。
    // 之后切换沉浸模式时（隐藏再显示系统栏）部分系统不会重新上报 inset，
    // 操作栏使用这里记下的固定内边距，保证不会和状态栏/导航栏重叠。
    val density = LocalDensity.current
    val statusBarInsets = WindowInsets.statusBars
    val navBarInsets = WindowInsets.navigationBars
    val barTopInset = remember { statusBarInsets.getTop(density) }
    val barBottomInset = remember { navBarInsets.getBottom(density) }

    // 沉浸式：操作栏显示时显示系统栏，隐藏时进入全屏（从边缘滑动可临时呼出）
    DisposableEffect(uiVisible) {
        val window = context.findActivity()?.window
        if (window != null) {
            val controller = WindowCompat.getInsetsController(window, view)
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (uiVisible) {
                controller.show(WindowInsetsCompat.Type.systemBars())
            } else {
                controller.hide(WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose {
            context.findActivity()?.window?.let { w ->
                WindowCompat.getInsetsController(w, view).show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    // 阅读进度：滚动停下 250ms 后保存
    LaunchedEffect(listState, pages) {
        snapshotFlow { listState.firstVisibleItemIndex }
            .distinctUntilChanged()
            .collectLatest { raw ->
                val i = raw.coerceIn(0, pages.lastIndex)
                delay(250)
                pages.getOrNull(i)?.let { p -> repo.saveProgressAsync(comicId, chapterId, p.id, i) }
            }
    }
    // 离开阅读页 / 切换到别的话时立即再保存一次
    DisposableEffect(listState, pages) {
        onDispose {
            val i = listState.firstVisibleItemIndex.coerceIn(0, pages.lastIndex)
            pages.getOrNull(i)?.let { p -> repo.saveProgressAsync(comicId, chapterId, p.id, i) }
        }
    }

    val currentIndex = listState.firstVisibleItemIndex.coerceIn(0, pages.lastIndex)

    fun toggleDoubleTap(pos: Offset) {
        if (zoom > 1f) {
            zoom = 1f
            pan = Offset.Zero
        } else {
            val s = 2f
            val w = boxSize.width.toFloat()
            val h = boxSize.height.toFloat()
            if (w <= 0f || h <= 0f) return
            val tx = (w / 2f - pos.x * s).coerceIn(w - w * s, 0f)
            val ty = (h / 2f - pos.y * s).coerceIn(h - h * s, 0f)
            zoom = s
            pan = Offset(tx, ty)
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onSizeChanged { boxSize = it }
            .pointerInput(chapterId) {
                // 双指缩放 / 放大后平移：在 Initial 阶段先于 LazyColumn 处理。
                // 只有出现双指、已放大且手指确实在移动时才消费事件，单指滑动正常交给列表滚动。
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val pressedCount = event.changes.count { it.pressed }
                        if (pressedCount >= 2 || zoom > 1f) {
                            val zoomChange = event.calculateZoom()
                            val panChange = event.calculatePan()
                            val centroid = event.calculateCentroid(useCurrent = false)
                            val w = boxSize.width.toFloat()
                            val h = boxSize.height.toFloat()
                            if (w > 0f && h > 0f) {
                                var newZoom = (zoom * zoomChange).coerceIn(1f, 4f)
                                if (newZoom <= 1.001f) newZoom = 1f
                                val changed = zoomChange != 1f || panChange != Offset.Zero
                                if (zoomChange != 1f) {
                                    // 以双指中心为焦点缩放：屏幕坐标 = 内容坐标 × zoom + pan
                                    val c = if (centroid.x.isNaN()) Offset(w / 2f, h / 2f) else centroid
                                    var tx = c.x * (1f - zoomChange) + pan.x * zoomChange + panChange.x
                                    var ty = c.y * (1f - zoomChange) + pan.y * zoomChange + panChange.y
                                    if (newZoom > 1f) {
                                        tx = tx.coerceIn(w - w * newZoom, 0f)
                                        ty = ty.coerceIn(h - h * newZoom, 0f)
                                    } else {
                                        tx = 0f
                                        ty = 0f
                                    }
                                    zoom = newZoom
                                    pan = Offset(tx, ty)
                                } else if (newZoom > 1f && panChange != Offset.Zero) {
                                    val tx = (pan.x + panChange.x).coerceIn(w - w * newZoom, 0f)
                                    val ty = (pan.y + panChange.y).coerceIn(h - h * newZoom, 0f)
                                    pan = Offset(tx, ty)
                                }
                                if (changed) {
                                    event.changes.forEach { if (it.pressed) it.consume() }
                                }
                            }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
            .pointerInput(chapterId) {
                detectTapGestures(
                    onTap = { uiVisible = !uiVisible },
                    onDoubleTap = { pos -> toggleDoubleTap(pos) },
                )
            }
    ) {
        LazyColumn(
            state = listState,
            userScrollEnabled = zoom == 1f,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = zoom
                    scaleY = zoom
                    translationX = pan.x
                    translationY = pan.y
                    transformOrigin = TransformOrigin(0f, 0f)
                    clip = true
                },
        ) {
            itemsIndexed(pages, key = { _, p -> p.id }) { _, page ->
                ReaderPage(page, imageStore)
            }
            item(key = "reader-end") {
                EndOfChapterCard(
                    chapterTitle = chapter?.title ?: "",
                    pageCount = pages.size,
                    hasPrev = prevChapter != null,
                    hasNext = nextChapter != null,
                    onPrev = { prevChapter?.let { onSwitchChapter(it.id) } },
                    onCatalog = { showCatalog = true },
                    onNext = { nextChapter?.let { onSwitchChapter(it.id) } },
                )
            }
        }

        // 顶部操作栏
        AnimatedVisibility(visible = uiVisible, modifier = Modifier.align(Alignment.TopCenter), enter = fadeIn(), exit = fadeOut()) {
            Row(
                Modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.72f)).padding(top = with(density) { barTopInset.toDp() }).padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "返回", tint = Color.White) }
                Column(Modifier.weight(1f)) {
                    Text(
                        chapter?.title ?: "",
                        color = Color.White,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "${(currentIndex + 1).coerceAtMost(pages.size)} / ${pages.size}",
                        color = Color.White.copy(alpha = 0.75f),
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
                IconButton(onClick = { showCatalog = true }) { Icon(Icons.Default.List, "目录", tint = Color.White) }
            }
        }

        // 底部进度条
        AnimatedVisibility(visible = uiVisible, modifier = Modifier.align(Alignment.BottomCenter), enter = fadeIn(), exit = fadeOut()) {
            Column(
                Modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.72f)).padding(bottom = with(density) { barBottomInset.toDp() }).padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                val sliderPos = if (sliderValue >= 0f) sliderValue else currentIndex.toFloat()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("进度", color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.labelSmall)
                    Slider(
                        value = sliderPos.coerceIn(0f, pages.lastIndex.coerceAtLeast(1).toFloat()),
                        onValueChange = { sliderValue = it },
                        onValueChangeFinished = {
                            val target = sliderValue.roundToInt().coerceIn(0, pages.lastIndex)
                            sliderValue = -1f
                            scope.launch { listState.scrollToItem(target) }
                        },
                        valueRange = 0f..pages.lastIndex.coerceAtLeast(1).toFloat(),
                        colors = SliderDefaults.colors(
                            thumbColor = Color.White,
                            activeTrackColor = MaterialTheme.colorScheme.primary,
                            inactiveTrackColor = Color.White.copy(alpha = 0.25f),
                        ),
                        modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                    )
                    Text(
                        "${sliderPos.roundToInt().coerceIn(0, pages.lastIndex) + 1}/${pages.size}",
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
        }
    }

    if (showCatalog) {
        ModalBottomSheet(
            onDismissRequest = { showCatalog = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            Text(
                "章节目录",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )
            LazyColumn(Modifier.navigationBarsPadding().padding(bottom = 12.dp)) {
                itemsIndexed(chapters, key = { _, c -> c.id }) { _, c ->
                    val active = c.id == chapterId
                    ListItem(
                        headlineContent = {
                            Text(
                                c.title,
                                color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        },
                        trailingContent = {
                            if (active) {
                                Text("阅读中", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            }
                        },
                        modifier = Modifier.clickable {
                            showCatalog = false
                            if (c.id == chapterId) {
                                scope.launch { listState.scrollToItem(0) }
                            } else {
                                onSwitchChapter(c.id)
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun ReaderPage(page: PageEntity, imageStore: ImageStore) {
    val file = imageStore.pageFile(page.fileName)
    val ratio = if (page.width > 0 && page.height > 0) page.width.toFloat() / page.height.toFloat() else 0.7f
    // 用已知的原始宽高提前占位，图片加载完成前也不会出现布局跳动
    Box(Modifier.fillMaxWidth().aspectRatio(ratio).background(Color(0xFF0E0E0E))) {
        AsyncImage(
            model = ImageRequest.Builder(LocalContext.current).data(file).crossfade(false).build(),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
private fun EndOfChapterCard(
    chapterTitle: String,
    pageCount: Int,
    hasPrev: Boolean,
    hasNext: Boolean,
    onPrev: () -> Unit,
    onCatalog: () -> Unit,
    onNext: () -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().background(Color.Black).padding(horizontal = 24.dp, vertical = 44.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("本话阅读结束", color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        Text(
            "$chapterTitle · 共 $pageCount 张",
            color = Color.White.copy(alpha = 0.65f),
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(
                onClick = onPrev,
                enabled = hasPrev,
                border = BorderStroke(1.dp, if (hasPrev) Color.White.copy(alpha = 0.6f) else Color.White.copy(alpha = 0.2f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White, disabledContentColor = Color.White.copy(alpha = 0.3f)),
            ) { Text("上一话") }
            OutlinedButton(
                onClick = onCatalog,
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.6f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
            ) { Text("目录") }
            Button(
                onClick = onNext,
                enabled = hasNext,
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFFE08A55),
                    contentColor = Color.Black,
                    disabledContainerColor = Color.White.copy(alpha = 0.12f),
                    disabledContentColor = Color.White.copy(alpha = 0.3f),
                ),
            ) { Text("下一话") }
        }
        Spacer(Modifier.height(12.dp))
        Text(
            if (hasNext) "读完本话后点击「下一话」继续" else "已经是最后一话了",
            color = Color.White.copy(alpha = 0.5f),
            style = MaterialTheme.typography.labelSmall,
        )
    }
}

@Composable
private fun EmptyChapter(chapterTitle: String, onBack: () -> Unit) {
    Column(
        Modifier.fillMaxSize().background(Color.Black).padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("「$chapterTitle」还没有图片", color = Color.White, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))
        Text(
            "返回章节列表，进入图片管理即可添加图片",
            color = Color.White.copy(alpha = 0.65f),
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(20.dp))
        Button(onClick = onBack) { Text("返回") }
    }
}