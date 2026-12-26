package com.mancang.shelf.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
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
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImagePainter
import coil.compose.rememberAsyncImagePainter
import coil.request.ImageRequest
import com.mancang.shelf.data.ChapterWithInfo
import com.mancang.shelf.data.ImageStore
import com.mancang.shelf.data.LibraryRepository
import com.mancang.shelf.data.PageEntity
import com.mancang.shelf.data.ReadState
import com.mancang.shelf.data.StartPosition
import com.mancang.shelf.util.ReaderAutoScroll
import com.mancang.shelf.util.ReaderItem
import com.mancang.shelf.util.ReaderProgressPoint
import com.mancang.shelf.util.buildReaderItems
import com.mancang.shelf.util.initialReaderPosition
import com.mancang.shelf.util.pageHeightRatio
import com.mancang.shelf.util.readerProgressPoint
import com.mancang.shelf.util.readerReachedContentEnd
import com.mancang.shelf.util.readerTargetForPercent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

/** 图片加载状态（只关心最后一页是否成功解码，决定能否自动标记「已读」）。 */
internal enum class PageLoadState { LOADING, OK, FAILED }

/**
 * 阅读页（2.1）· 沉浸式条漫阅读：
 *  - 背景色跟随「阅读设置」（纯黑 / 深灰 / 暖白），可选择进入时默认全屏；
 *  - 位置与已读分开：首次进入有内容的章节且内容加载成功后记「阅读中」；最后一张图的底边进入可读区（或正文不足一屏且成功显示）才记「已读」；
 *  - 进度百分比按显示高度统一计算：已滚动正文距离 /（正文总高度 − 视窗高度），排除话末卡片；话内图片之间 0px 无缝，短于一屏显示后即读完；
 *  - 拖动滑块按相同比例反算目标图片、长图分区及区内偏移（readerTargetForPercent）；
 *  - 保存 图片 ID + 页内比例 + chapterPercent；恢复仍按图片 ID 与页内比例，旧记录没有百分比不影响恢复；
 *  - 上一话 / 下一话 / 话末按钮跳过空章节；空章节提示并返回目录，不会记为阅读中；
 *  - 换话立即清空上一话的页面状态；异步进度写入按序号提交，较早发起的写入不覆盖最后一次位置；
 *  - 图片解码失败在原位置显示提示与「重试」，保持版面高度。
 */
@Composable
fun ReaderScreen(
    comicId: Long,
    initialChapterId: Long,
    repo: LibraryRepository,
    onBack: () -> Unit,
) {
    val imageStore = repo.imageStore
    val prefs = repo.prefs
    val bgValue by prefs.readerBackground.collectAsStateWithLifecycle()
    val bgColor = readerBgColor(bgValue)
    val speedDpPerSec by prefs.autoReadSpeed.collectAsStateWithLifecycle()
    val initialUiVisible = remember { !prefs.readerStartImmersive.value }

    var chapterId by remember { mutableStateOf(initialChapterId) }
    val chapters by repo.observeChaptersWithInfo(comicId).collectAsStateWithLifecycle(initialValue = emptyList())
    // 换话时 produceState 以 chapterId 为 key 重建，旧话的图片列表立即清空（不沿用上一话内容）
    val pagesState by produceState<List<PageEntity>?>(initialValue = null, chapterId) {
        repo.observePages(chapterId).collect { value = it }
    }
    var start by remember(chapterId) { mutableStateOf<StartPosition?>(null) }
    LaunchedEffect(chapterId) {
        start = runCatching { repo.resolveStartPosition(comicId, chapterId) }.getOrNull()
    }
    val pages = pagesState
    val startPos = start
    val chapterKnown = chapters.isEmpty() || chapters.any { it.chapter.id == chapterId }

    // 首次加载到有内容的章节且归属本作品 → 记「阅读中」（已读的章节不会被改回阅读中；空章节不记）
    LaunchedEffect(chapterId, pages, chapterKnown) {
        if (pages != null && pages.isNotEmpty() && chapterKnown && chapters.isNotEmpty()) {
            runCatching { repo.markChapterReading(comicId, chapterId) }
        }
    }

    BackHandler { onBack() }

    when {
        startPos == null || pages == null -> {
            Box(Modifier.fillMaxSize().background(bgColor), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Color(0xFFE0E0E0))
            }
        }
        pages.isEmpty() || !chapterKnown -> {
            EmptyChapter(
                chapterTitle = chapters.firstOrNull { it.chapter.id == chapterId }?.chapter?.title ?: "本话",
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
                    start = startPos,
                    initialUiVisible = initialUiVisible,
                    bgColor = bgColor,
                    imageStore = imageStore,
                    repo = repo,
                    onBack = onBack,
                    onSwitchChapter = { chapterId = it },
                    speedDpPerSec = speedDpPerSec,
                    onSpeedChange = { prefs.setAutoReadSpeed(it) },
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
    chapters: List<ChapterWithInfo>,
    pages: List<PageEntity>,
    start: StartPosition,
    initialUiVisible: Boolean,
    bgColor: Color,
    imageStore: ImageStore,
    repo: LibraryRepository,
    onBack: () -> Unit,
    onSwitchChapter: (Long) -> Unit,
    speedDpPerSec: Int,
    onSpeedChange: (Int) -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    val screenWidthPx = remember(density, screenWidthDp) {
        with(density) { screenWidthDp.dp.toPx() }.roundToInt().coerceAtLeast(1)
    }
    val items = remember(pages) { buildReaderItems(pages) }
    val initial = remember(items, pages, start, screenWidthPx) {
        initialReaderPosition(items, pages, start.pageIndex, start.pageOffsetRatio, screenWidthPx)
    }
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = initial.first,
        initialFirstVisibleItemScrollOffset = initial.second,
    )

    var uiVisible by remember { mutableStateOf(initialUiVisible) }
    var showCatalog by remember { mutableStateOf(false) }
    // -1 表示没有在拖动滑块；否则为 0..1 的预览比例
    var sliderValue by remember { mutableFloatStateOf(-1f) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var lastPageState by remember { mutableStateOf(PageLoadState.LOADING) }
    // 3.53：单话自动播放（与全集阅读共用同一个速度偏好 1～1000 dp/s）
    var autoPlaying by remember { mutableStateOf(false) }
    var showSpeedDialog by remember { mutableStateOf(false) }
    val pageStatesByKey = remember { mutableStateMapOf<String, PageLoadState>() }
    val dragged by listState.interactionSource.collectIsDraggedAsState()
    val atEnd by remember(listState, items) { derivedStateOf { !listState.canScrollForward } }
    val viewportPx = boxSize.height.toFloat()

    fun itemKeyFor(it: ReaderItem): String = "${pages[it.pageIndex].id}-${it.tileIndex}"

    // 2.1：上一话 / 下一话按作者顺序查找最近的非空章节（跳过空章节）
    val chapterIdx = chapters.indexOfFirst { it.chapter.id == chapterId }
    val chapter = chapters.getOrNull(chapterIdx)?.chapter
    val prevChapter = if (chapterIdx > 0) chapters.subList(0, chapterIdx).lastOrNull { it.pageCount > 0 }?.chapter else null
    val nextChapter = if (chapterIdx >= 0 && chapterIdx < chapters.lastIndex) {
        chapters.subList(chapterIdx + 1, chapters.size).firstOrNull { it.pageCount > 0 }?.chapter
    } else null

    // 进入阅读页时系统栏是可见的，记下此时的状态栏/导航栏高度。
    val statusBarInsets = WindowInsets.statusBars
    val navBarInsets = WindowInsets.navigationBars
    val barTopInset = remember { statusBarInsets.getTop(density) }
    val barBottomInset = remember { navBarInsets.getBottom(density) }

    // 沉浸式：操作栏显示时显示系统栏，隐藏时进入全屏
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

    fun currentPoint(): ReaderProgressPoint? {
        if (viewportPx <= 0f) return null
        return readerProgressPoint(items, pages, listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset, screenWidthPx, viewportPx)
    }

    fun savePoint(pt: ReaderProgressPoint?) {
        if (pt == null) return
        val p = pages.getOrNull(pt.pageIndex) ?: return
        repo.saveProgressAsync(comicId, chapterId, p.id, pt.pageIndex, pt.pageOffsetRatio, pt.percent)
    }

    // 阅读进度：滚动停下 250ms 后保存（图片 ID + 图片下标 + 图内比例 + 本话百分比）
    LaunchedEffect(listState, items, pages, viewportPx) {
        if (viewportPx <= 0f) return@LaunchedEffect
        snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
            .distinctUntilChanged()
            .collectLatest {
                delay(250)
                savePoint(currentPoint())
            }
    }
    // 离开阅读页 / 切换到别的话时立即再保存一次（使用当前最新的滚动位置）
    val latestListState = listState
    DisposableEffect(listState, items, pages, viewportPx) {
        onDispose {
            if (viewportPx > 0f) {
                val pt = readerProgressPoint(
                    items, pages,
                    latestListState.firstVisibleItemIndex, latestListState.firstVisibleItemScrollOffset, screenWidthPx, viewportPx,
                )
                savePoint(pt)
            }
        }
    }

    // 3.53：用户拖动列表 / 双指缩放 / 窗口宽度变化 / 切后台时立即暂停自动播放并保存位置
    LaunchedEffect(dragged) {
        if (dragged && autoPlaying) {
            autoPlaying = false
            savePoint(currentPoint())
        }
    }
    LaunchedEffect(zoom) {
        if (zoom > 1f && autoPlaying) {
            autoPlaying = false
            savePoint(currentPoint())
        }
    }
    LaunchedEffect(screenWidthPx) {
        if (autoPlaying) {
            autoPlaying = false
            savePoint(currentPoint())
        }
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, items, pages, viewportPx) {
        val obs = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && autoPlaying) {
                autoPlaying = false
                savePoint(currentPoint())
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    // 自动播放期间限频约每 1 秒保存一次进度；停下 250ms 的普通保存会被连续滚动不断重置
    LaunchedEffect(autoPlaying, items, pages, viewportPx) {
        if (!autoPlaying) return@LaunchedEffect
        while (autoPlaying) {
            delay(1000)
            savePoint(currentPoint())
        }
    }

    // 3.53：单话自动滚动循环——与全集相同，固定速度向下，逐帧按真实经过时间并截断单帧上限、保留不足 1px 余量
    LaunchedEffect(autoPlaying, speedDpPerSec, items, pages, screenWidthPx) {
        if (!autoPlaying) return@LaunchedEffect
        var lastFrame = 0L
        var remainder = 0.0
        while (autoPlaying) {
            val now = withFrameNanos { it }
            if (lastFrame == 0L) {
                lastFrame = now
                continue
            }
            val elapsedMs = (now - lastFrame) / 1_000_000L
            lastFrame = now
            val adv = ReaderAutoScroll.advance(remainder, elapsedMs, speedDpPerSec, density.density)
            remainder = adv.remainderPx
            if (adv.pixels > 0) {
                if (!listState.canScrollForward) {
                    autoPlaying = false
                    savePoint(currentPoint())
                    break
                }
                val consumed = listState.scrollBy(adv.pixels.toFloat())
                if (consumed < adv.pixels.toFloat() && !listState.canScrollForward) {
                    autoPlaying = false
                    savePoint(currentPoint())
                    break
                }
            }
        }
    }

    // 3.53：自动播放遇到可见失败页（占位 + 重试）立即暂停停在原位，不快速滚过错误页
    LaunchedEffect(autoPlaying, items, pages) {
        if (!autoPlaying) return@LaunchedEffect
        snapshotFlow {
            val info = listState.layoutInfo
            val first = info.visibleItemsInfo.firstOrNull()?.index ?: -1
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            if (first < 0 || last < first) false else (first..last).any { idx ->
                val it = items.getOrNull(idx) ?: return@any false
                pageStatesByKey[itemKeyFor(it)] == PageLoadState.FAILED
            }
        }.distinctUntilChanged().collect { hasFailed ->
            if (hasFailed && autoPlaying) {
                autoPlaying = false
                savePoint(currentPoint())
            }
        }
    }

    // 「已读」：最后一张图加载正常，且（可滚动距离内已滚到底 或 正文不足一屏已成功显示）
    LaunchedEffect(listState, items, pages, viewportPx, lastPageState) {
        if (viewportPx <= 0f) return@LaunchedEffect
        snapshotFlow {
            val pt = readerProgressPoint(items, pages, listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset, screenWidthPx, viewportPx)
            val laidOut = listState.layoutInfo.totalItemsCount >= items.size
            Triple(pt, laidOut, lastPageState)
        }
            .distinctUntilChanged()
            .collect { (pt, laidOut, last) ->
                if (pt == null || last != PageLoadState.OK) return@collect
                val reached = readerReachedContentEnd(pt) || (pt.scrollablePx <= 0f && laidOut)
                if (reached) runCatching { repo.markChapterRead(comicId, chapterId) }
            }
    }

    val livePoint = if (viewportPx <= 0f) null else readerProgressPoint(
        items, pages, listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset, screenWidthPx, viewportPx,
    )
    val currentIndex = items.getOrNull(listState.firstVisibleItemIndex.coerceIn(0, items.lastIndex))?.pageIndex ?: 0
    val displayPercent = (if (sliderValue >= 0f) sliderValue else (livePoint?.percent ?: 0f)).coerceIn(0f, 1f)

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

    fun togglePlay() {
        if (autoPlaying) {
            autoPlaying = false
            savePoint(currentPoint())
        } else {
            if (atEnd) return
            autoPlaying = true
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(bgColor)
            .onSizeChanged { boxSize = it }
            .pointerInput(chapterId) {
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
            itemsIndexed(items, key = { _, it -> itemKeyFor(it) }) { _, item ->
                // 3.1：话内所有图片（含超长图分区与相邻页）直接首尾相接，不插入任何间距，做到 0px 无缝衔接。
                val isLastItem = item.pageIndex == pages.lastIndex && item.tileIndex == item.tileCount - 1
                ReaderItemView(
                    page = pages[item.pageIndex],
                    item = item,
                    screenWidthPx = screenWidthPx,
                    bgColor = bgColor,
                    imageStore = imageStore,
                    isLastPage = item.pageIndex == pages.lastIndex,
                    // 3.53：单话自动播放需要监听所有可见项加载状态（失败页立即暂停）
                    reportStateAlways = true,
                    onLastPageState = { st ->
                        pageStatesByKey[itemKeyFor(item)] = st
                        if (isLastItem) lastPageState = st
                    },
                )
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
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回", tint = Color.White) }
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
                        "第 ${(currentIndex + 1).coerceAtMost(pages.size)} / ${pages.size} 张 · ${(displayPercent * 100).roundToInt()}%",
                        color = Color.White.copy(alpha = 0.75f),
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
                IconButton(onClick = { showCatalog = true }) { Icon(Icons.AutoMirrored.Filled.List, "目录", tint = Color.White) }
            }
        }

        // 底部进度条（0%..100%，与书架百分比、滑块反算共用同一规则）+ 3.53 单话自动播放控制
        AnimatedVisibility(visible = uiVisible, modifier = Modifier.align(Alignment.BottomCenter), enter = fadeIn(), exit = fadeOut()) {
            Column(
                Modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.72f)).padding(bottom = with(density) { barBottomInset.toDp() }).padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { togglePlay() }, enabled = !(atEnd && !autoPlaying)) {
                        Text(
                            if (autoPlaying) "⏸" else "▶",
                            fontSize = 20.sp,
                            color = if (atEnd && !autoPlaying) Color.White.copy(alpha = 0.3f) else Color.White,
                        )
                    }
                    Text(
                        when {
                            autoPlaying -> "自动播放中"
                            atEnd -> "已到本话末尾"
                            else -> "自动播放"
                        },
                        color = if (atEnd && !autoPlaying) Color(0xFFFFB74D) else Color.White.copy(alpha = 0.85f),
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { showSpeedDialog = true }) {
                        Text(
                            "速度：" + ReaderAutoScroll.speedLabel(speedDpPerSec),
                            color = Color.White,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("进度", color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.labelSmall)
                    Slider(
                        value = displayPercent,
                        onValueChange = {
                            if (autoPlaying) {
                                autoPlaying = false
                                savePoint(currentPoint())
                            }
                            sliderValue = it.coerceIn(0f, 1f)
                        },
                        onValueChangeFinished = {
                            val pct = sliderValue.coerceIn(0f, 1f)
                            sliderValue = -1f
                            val target = if (viewportPx > 0f) readerTargetForPercent(items, pages, pct, screenWidthPx, viewportPx) else null
                            if (target != null) {
                                scope.launch { listState.scrollToItem(target.first, target.second) }
                            }
                        },
                        valueRange = 0f..1f,
                        colors = SliderDefaults.colors(
                            thumbColor = Color.White,
                            activeTrackColor = MaterialTheme.colorScheme.primary,
                            inactiveTrackColor = Color.White.copy(alpha = 0.25f),
                        ),
                        modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                    )
                    Text(
                        "${(displayPercent * 100).roundToInt()}% · ${displayPercentText(displayPercent, currentIndex, pages.size)}",
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
        }
    }

    if (showSpeedDialog) {
        SpeedDialog(
            current = speedDpPerSec,
            onDismiss = { showSpeedDialog = false },
            onConfirm = {
                onSpeedChange(it)
                showSpeedDialog = false
            },
        )
    }

    if (showCatalog) {
        var catalogHint by remember { mutableStateOf<String?>(null) }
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
            catalogHint?.let { hint ->
                Text(
                    hint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 2.dp),
                )
            }
            LazyColumn(Modifier.navigationBarsPadding().padding(bottom = 12.dp)) {
                itemsIndexed(chapters, key = { _, c -> c.chapter.id }) { _, c ->
                    val active = c.chapter.id == chapterId
                    ListItem(
                        headlineContent = {
                            Text(
                                c.chapter.title,
                                color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        },
                        supportingContent = {
                            Text(
                                if (c.pageCount == 0) "暂无内容" else "${c.pageCount} 张图片",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                        trailingContent = {
                            when {
                                active -> Text("正在看", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                c.readState == ReadState.READ -> Text("已读", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                c.readState == ReadState.READING -> Text("阅读中", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                else -> Text("未读", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        },
                        modifier = Modifier.clickable {
                            if (c.pageCount == 0) {
                                catalogHint = "「${c.chapter.title}」暂无内容，无法打开"
                                return@clickable
                            }
                            catalogHint = null
                            showCatalog = false
                            if (active) {
                                scope.launch { listState.scrollToItem(0, 0) }
                            } else {
                                onSwitchChapter(c.chapter.id)
                            }
                        },
                    )
                }
            }
        }
    }
}

private fun displayPercentText(percent: Float, pageIndex: Int, pageCount: Int): String {
    val p = (percent * 100).roundToInt().coerceIn(0, 100)
    val page = (pageIndex + 1).coerceIn(1, pageCount.coerceAtLeast(1))
    return "第 $page / $pageCount 张"
}

/** 阅读页的一项：普通页按「屏宽 × 显示高度」解码；超长图的分区用 BitmapRegionDecoder 只解码该段。解码失败原位提示并可重试。 */
@Composable
internal fun ReaderItemView(
    page: PageEntity,
    item: ReaderItem,
    screenWidthPx: Int,
    bgColor: Color,
    imageStore: ImageStore,
    isLastPage: Boolean,
    onLastPageState: (PageLoadState) -> Unit,
    /** 3.4：全集阅读需要知道每个可见项的加载状态（失败页暂停自动播放）；单话阅读保持 false */
    reportStateAlways: Boolean = false,
) {
    val file = imageStore.pageFile(page.fileName)
    val pageRatio = pageHeightRatio(page)
    val aspect = 1f / (pageRatio * item.heightFraction) // 宽 / 高
    Box(Modifier.fillMaxWidth().aspectRatio(aspect).background(bgColor)) {
        if (item.tileCount > 1) {
            LongTileImage(
                file = file,
                topFraction = item.topFraction,
                // 与下一块 top = (tileIndex + 1) / tileCount 同源，避免浮点边界差异造成接缝或重叠
                bottomFraction = ((item.tileIndex + 1).toFloat() / item.tileCount).coerceAtMost(1f),
                displayWidthPx = screenWidthPx,
                reportState = reportStateAlways || (isLastPage && item.tileIndex == item.tileCount - 1),
                onState = onLastPageState,
            )
        } else {
            NormalPageImage(
                file = file,
                screenWidthPx = screenWidthPx,
                displayHeightPx = (screenWidthPx * pageRatio).roundToInt().coerceIn(1, 16384),
                reportState = reportStateAlways || isLastPage,
                onState = onLastPageState,
            )
        }
    }
}

/** 普通页：Coil 按显示尺寸解码；失败时保持原高度，居中显示提示与重试按钮。 */
@Composable
internal fun NormalPageImage(
    file: File,
    screenWidthPx: Int,
    displayHeightPx: Int,
    reportState: Boolean,
    onState: (PageLoadState) -> Unit,
) {
    val context = LocalContext.current
    var retry by remember { mutableIntStateOf(0) }
    key(retry) {
        val request = remember(file.absolutePath, retry) {
            ImageRequest.Builder(context)
                .data(file)
                .size(screenWidthPx, displayHeightPx)
                .crossfade(false)
                .build()
        }
        val painter = rememberAsyncImagePainter(request)
        val st = painter.state
        if (st is AsyncImagePainter.State.Error) {
            ReaderImageError(compact = displayHeightPx < 420, onRetry = {
                if (reportState) onState(PageLoadState.LOADING)
                retry++
            })
        } else {
            Image(
                painter = painter,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (reportState) {
            LaunchedEffect(st) {
                when (st) {
                    is AsyncImagePainter.State.Success -> onState(PageLoadState.OK)
                    is AsyncImagePainter.State.Error -> onState(PageLoadState.FAILED)
                    else -> Unit
                }
            }
        }
    }
}

internal sealed interface TileDecode {
    data object Loading : TileDecode
    data class Ok(val bitmap: Bitmap) : TileDecode
    data object Failed : TileDecode
}

/** 超长图分区解码：只解当前分区，离开屏幕后位图引用释放、交给 GC 回收；失败可重试。 */
@Composable
internal fun LongTileImage(
    file: File,
    topFraction: Float,
    bottomFraction: Float,
    displayWidthPx: Int,
    reportState: Boolean,
    onState: (PageLoadState) -> Unit,
) {
    var retry by remember { mutableIntStateOf(0) }
    key(retry) {
        val result by produceState<TileDecode>(
            initialValue = TileDecode.Loading,
            file.absolutePath, topFraction, bottomFraction, displayWidthPx,
        ) {
            value = withContext(Dispatchers.IO) {
                val b = decodeRegion(file, topFraction, bottomFraction, displayWidthPx)
                if (b != null) TileDecode.Ok(b) else TileDecode.Failed
            }
        }
        when (val r = result) {
            TileDecode.Loading -> Unit
            is TileDecode.Ok -> Image(
                bitmap = r.bitmap.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
            TileDecode.Failed -> ReaderImageError(compact = false, onRetry = {
                if (reportState) onState(PageLoadState.LOADING)
                retry++
            })
        }
        if (reportState) {
            LaunchedEffect(result) {
                when (result) {
                    is TileDecode.Ok -> onState(PageLoadState.OK)
                    TileDecode.Failed -> onState(PageLoadState.FAILED)
                    else -> Unit
                }
            }
        }
    }
}

/** 图片解码失败占位：占满原有高度（由外层 aspectRatio 决定），居中显示提示与重试。 */
@Composable
internal fun ReaderImageError(compact: Boolean, onRetry: () -> Unit) {
    Box(
        Modifier.fillMaxSize().background(Color(0xFF2A2A2A)),
        contentAlignment = Alignment.Center,
    ) {
        if (compact) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("图片加载失败", color = Color(0xFFE57373), style = MaterialTheme.typography.labelSmall)
                TextButton(onClick = onRetry) { Text("重试", color = Color.White, style = MaterialTheme.typography.labelSmall) }
            }
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("图片加载失败", color = Color(0xFFE57373), style = MaterialTheme.typography.bodyMedium)
                Text("文件可能缺失或已损坏", color = Color.White.copy(alpha = 0.55f), style = MaterialTheme.typography.labelSmall)
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = onRetry,
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.6f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                ) { Text("重试") }
            }
        }
    }
}

@Suppress("DEPRECATION")
internal fun decodeRegion(file: File, topFraction: Float, bottomFraction: Float, displayWidthPx: Int): Bitmap? {
    if (!file.exists()) return null
    return try {
        val decoder = BitmapRegionDecoder.newInstance(file.absolutePath, false)
        try {
            val w = decoder.width
            val h = decoder.height
            if (w <= 0 || h <= 0) return null
            val top = (h * topFraction).toInt().coerceIn(0, h - 1)
            val bottom = (h * bottomFraction).toInt().coerceIn(top + 1, h)
            val rect = Rect(0, top, w, bottom)
            var sample = 1
            while (w / (sample * 2) >= displayWidthPx) sample *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            decoder.decodeRegion(rect, opts)
        } finally {
            decoder.recycle()
        }
    } catch (e: Exception) {
        null
    } catch (e: OutOfMemoryError) {
        null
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
            "该话暂无内容，已保留原来的阅读状态；返回章节目录查看其他章节",
            color = Color.White.copy(alpha = 0.65f),
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(20.dp))
        Button(onClick = onBack) { Text("返回目录") }
    }
}