package com.mancang.shelf.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mancang.shelf.data.LibraryRepository
import com.mancang.shelf.data.UserPreferences
import com.mancang.shelf.util.FullChapter
import com.mancang.shelf.util.FullReaderLayout
import com.mancang.shelf.util.FullReaderPoint
import com.mancang.shelf.util.ReaderAutoScroll
import com.mancang.shelf.util.buildFullReaderLayout
import com.mancang.shelf.util.fullChapterReachedEnd
import com.mancang.shelf.util.fullReaderPoint
import com.mancang.shelf.util.fullReaderScrubTarget
import com.mancang.shelf.util.fullReaderTargetForChapter
import com.mancang.shelf.util.fullReaderTargetForChapterIndex
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * 3.4 全集连续阅读与自动播放（独立 FullReaderScreen，不影响普通单话 ReaderScreen）：
 *  - 按 sortOrder（相同再 id）把全部有效非空章节的有效页首尾直接相接：无话末卡片 / 下一章按钮 / 分隔线 / 额外空白，相邻项 0px；
 *  - 默认从第一话第一张开始；有阅读记录时顶部提供「继续上次」；单纯打开直接返回不写进度；
 *  - 底部紧凑播放条始终显示：播放/暂停、当前章节、「第 x/y 张 · 全 N 张」、速度（3.5 起可自定义 1～1000 dp/s，默认 100 dp/s，存偏好）；
 *  - 自动播放只做固定速度向下滚动：逐帧按真实经过时间并截断单帧上限、保留不足 1px 余量；拖动立即暂停；到末尾自动停止并提示「已到全集末尾」；
 *  - 离开页面 / 切后台 / 锁屏 / 宽度变化立即暂停并保存位置；图片加载失败暂停在原位等待重试；
 *  - 阅读进度按所属章节写回原 progress / chapter_read_state：仅当前章节实际进入视口后记阅读中，连续读到话末且末页加载成功才记已读；跳过的中间章不补记。
 */
@Composable
fun FullReaderScreen(
    comicId: Long,
    repo: LibraryRepository,
    onBack: () -> Unit,
) {
    val imageStore = repo.imageStore
    val prefs = repo.prefs
    val bgValue by prefs.readerBackground.collectAsStateWithLifecycle()
    val bgColor = readerBgColor(bgValue)
    val speedDpPerSec by prefs.autoReadSpeed.collectAsStateWithLifecycle()
    val progress by repo.observeProgress(comicId).collectAsStateWithLifecycle(initialValue = null)
    val density = LocalDensity.current
    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    val screenWidthPx = remember(density, screenWidthDp) { with(density) { screenWidthDp.dp.toPx() }.roundToInt().coerceAtLeast(1) }

    var layout by remember { mutableStateOf<FullReaderLayout?>(null) }
    var comicTitle by remember { mutableStateOf("") }
    var loadError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(comicId) {
        val res = withContext(Dispatchers.IO) {
            runCatching {
                val comic = repo.getComic(comicId)
                val chs = repo.listChaptersWithPages(comicId).map { (ch, pages) -> FullChapter(ch.id, ch.title, pages) }
                (comic?.title.orEmpty()) to buildFullReaderLayout(chs)
            }
        }
        res.onSuccess { (title, l) ->
            comicTitle = title.ifBlank { "未命名作品" }
            layout = l
        }.onFailure { loadError = it.message ?: "加载失败" }
    }

    val l = layout
    when {
        loadError != null -> Box(Modifier.fillMaxSize().background(bgColor), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("加载全集失败：$loadError", color = Color.White, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(12.dp))
                Button(onClick = onBack) { Text("返回") }
            }
        }
        l == null -> Box(Modifier.fillMaxSize().background(bgColor), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = Color(0xFFE0E0E0))
        }
        l.isEmpty -> Box(Modifier.fillMaxSize().background(bgColor), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("《$comicTitle》还没有可阅读的章节", color = Color.White, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(12.dp))
                Button(onClick = onBack) { Text("返回") }
            }
        }
        else -> FullReaderContent(
            comicId = comicId,
            comicTitle = comicTitle,
            layout = l,
            repo = repo,
            imageStore = imageStore,
            prefs = prefs,
            bgColor = bgColor,
            speedDpPerSec = speedDpPerSec,
            screenWidthPx = screenWidthPx,
            progress = progress,
            onBack = onBack,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FullReaderContent(
    comicId: Long,
    comicTitle: String,
    layout: FullReaderLayout,
    repo: LibraryRepository,
    imageStore: com.mancang.shelf.data.ImageStore,
    prefs: UserPreferences,
    bgColor: Color,
    speedDpPerSec: Int,
    screenWidthPx: Int,
    progress: com.mancang.shelf.data.ProgressEntity?,
    onBack: () -> Unit,
) {
    val hasProgress = progress != null && layout.chapters.any { it.chapterId == progress.chapterId }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val listState = rememberLazyListState()
    var viewportPx by remember { mutableStateOf(0) }
    var autoPlaying by remember { mutableStateOf(false) }
    var interacted by remember { mutableStateOf(false) }
    var showSpeedDialog by remember { mutableStateOf(false) }
    // 3.53：选择从哪一话开始播放；右侧快速滑块（手指按住/推动才出现）
    var showChapterPicker by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableStateOf<Float?>(null) }
    var scrubLabel by remember { mutableStateOf("") }
    var scrubJob by remember { mutableStateOf<Job?>(null) }
    val lastPageStates = remember { mutableStateMapOf<Long, PageLoadState>() }
    // 每个可见列表项（含非末页、长图分区）的加载状态：播放遇到失败页立即暂停
    val pageStatesByKey = remember { mutableStateMapOf<String, PageLoadState>() }
    val readingMarked = remember { mutableSetOf<Long>() }
    val readMarked = remember { mutableSetOf<Long>() }
    val reachedChapters = remember { mutableSetOf<Long>() }
    val dragged by listState.interactionSource.collectIsDraggedAsState()

    val point: FullReaderPoint? = if (viewportPx > 0) {
        fullReaderPoint(layout, listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset, screenWidthPx, viewportPx.toFloat())
    } else null
    val currentItem = layout.items.getOrNull(listState.firstVisibleItemIndex.coerceIn(0, layout.items.lastIndex))
    val currentChapterTitle = point?.chapterTitle ?: currentItem?.chapterTitle ?: ""
    val currentChapter = point?.let { layout.chapters.getOrNull(it.chapterIndex) } ?: layout.chapters.getOrNull(currentItem?.chapterIndex ?: 0)
    val localPageOneBased = ((point?.local?.pageIndex ?: currentItem?.pageIndex ?: 0) + 1).coerceIn(1, currentChapter?.pages?.size?.coerceAtLeast(1) ?: 1)
    val atEnd by remember(layout, listState) { derivedStateOf { !listState.canScrollForward } }

    fun currentPoint(): FullReaderPoint? =
        if (viewportPx <= 0) null else fullReaderPoint(layout, listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset, screenWidthPx, viewportPx.toFloat())

    fun savePoint(pt: FullReaderPoint?) {
        if (pt == null) return
        val ch = layout.chapters.getOrNull(pt.chapterIndex) ?: return
        val pg = ch.pages.getOrNull(pt.local.pageIndex) ?: return
        repo.saveProgressAsync(comicId, pt.chapterId, pg.id, pt.local.pageIndex, pt.local.pageOffsetRatio, pt.local.percent)
    }

    fun stopAndSave() {
        if (autoPlaying) autoPlaying = false
        if (interacted) savePoint(currentPoint())
    }

    fun leave() {
        stopAndSave()
        onBack()
    }

    // 3.53：侧边快速滑块按全篇显示高度比例定位；拖动开始即暂停自动播放，避免与固定速度滚动打架
    fun scrubToFraction(rawFraction: Float) {
        val f = rawFraction.coerceIn(0f, 1f)
        scrubFraction = f
        val target = fullReaderScrubTarget(layout, f, screenWidthPx, viewportPx.toFloat()) ?: return
        scrubLabel = "${target.chapterTitle} · 全篇 ${(f * 100).roundToInt()}%"
        scrubJob?.cancel()
        scrubJob = scope.launch { listState.scrollToItem(target.itemIndex, target.offsetPx) }
    }

    BackHandler { leave() }

    // 用户开始拖动：立即暂停自动播放并交还手势，松手后由用户再次点播放
    LaunchedEffect(dragged) {
        if (dragged) {
            interacted = true
            if (autoPlaying) {
                autoPlaying = false
                savePoint(currentPoint())
            }
        }
    }

    // 开始自动播放等同用户开始阅读当前章节
    LaunchedEffect(autoPlaying) {
        if (autoPlaying) interacted = true
    }

    // 窗口宽度变化（分屏 / 旋转 / 字体缩放等）：立即暂停并保存
    LaunchedEffect(screenWidthPx) {
        if (autoPlaying) stopAndSave()
    }

    // 切后台 / 锁屏：立即暂停并保存
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) stopAndSave()
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    // 离开页面：保存当前位置（仅打开未交互过则不写任何进度）
    DisposableEffect(Unit) {
        onDispose {
            if (interacted) {
                if (viewportPx > 0) {
                    savePoint(fullReaderPoint(layout, listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset, screenWidthPx, viewportPx.toFloat()))
                }
            }
        }
    }

    // 手动滚动：停下 250ms 后保存当前章节位置（与单话阅读一致的写入表）
    LaunchedEffect(interacted, layout, viewportPx, screenWidthPx) {
        if (!interacted || viewportPx <= 0) return@LaunchedEffect
        snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
            .distinctUntilChanged()
            .collectLatest {
                delay(250)
                if (!autoPlaying) savePoint(currentPoint())
            }
    }

    // 连续自动播放：限频约每 1 秒保存一次（saveProgressAsync 自带序号，较早写入不会覆盖最后一次位置）
    LaunchedEffect(autoPlaying, layout, viewportPx, screenWidthPx) {
        if (!autoPlaying) return@LaunchedEffect
        while (autoPlaying) {
            delay(1000)
            if (interacted) savePoint(currentPoint())
        }
    }

    // 自动滚动循环：固定速度向下，逐帧按真实经过时间并截断单帧上限、保留不足 1px 余量；到最后一张底部停止不循环
    LaunchedEffect(autoPlaying, speedDpPerSec, layout, screenWidthPx) {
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

    // 自动播放遇到可见失败页（占位 + 重试）：暂停停在原位，不快速滚过错误页
    LaunchedEffect(autoPlaying, layout) {
        if (!autoPlaying) return@LaunchedEffect
        snapshotFlow {
            val info = listState.layoutInfo
            val first = info.visibleItemsInfo.firstOrNull()?.index ?: -1
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            if (first < 0 || last < first) false else (first..last).any { idx ->
                val k = layout.items.getOrNull(idx)?.key
                k != null && pageStatesByKey[k] == PageLoadState.FAILED
            }
        }.distinctUntilChanged().collect { hasFailed ->
            if (hasFailed && autoPlaying) {
                autoPlaying = false
                savePoint(currentPoint())
            }
        }
    }

    // 进度 / 已读：只记录实际进入视口的当前章节；连续读到话末且末页加载成功才标已读；被跳过的章节不补记
    LaunchedEffect(layout, viewportPx, screenWidthPx, interacted) {
        if (viewportPx <= 0) return@LaunchedEffect
        var trackedChapterId: Long? = null
        snapshotFlow {
            val pt = fullReaderPoint(layout, listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset, screenWidthPx, viewportPx.toFloat())
            val lastState = pt?.let { lastPageStates[it.chapterId] } ?: PageLoadState.LOADING
            val lastVisibleIdx = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            Triple(pt, lastState, lastVisibleIdx)
        }.distinctUntilChanged().collect { (pt, lastState, lastVisibleIdx) ->
            if (!interacted || pt == null) return@collect
            val cur = pt.chapterId
            val prev = trackedChapterId
            if (prev != null && prev != cur) {
                // 跨章：仅当上一章在本轮确实连续读到话末时才写末尾进度 / 标已读
                if (reachedChapters.remove(prev)) {
                    val pch = layout.chapters.firstOrNull { it.chapterId == prev }
                    if (pch != null) {
                        val lp = pch.pages.last()
                        repo.saveProgressAsync(comicId, prev, lp.id, pch.pages.lastIndex, 1f, 1f)
                        if (lastPageStates[prev] == PageLoadState.OK && readMarked.add(prev)) {
                            scope.launch { runCatching { repo.markChapterRead(comicId, prev) } }
                        }
                    }
                }
            }
            trackedChapterId = cur
            if (readingMarked.add(cur)) {
                scope.launch { runCatching { repo.markChapterReading(comicId, cur) } }
            }
            val ci = pt.chapterIndex
            val chapterItems = layout.chapterItems[ci]
            val chapterLastItemIndex = layout.chapterItemStart[ci] + chapterItems.lastIndex
            val chapterLaidOut = lastVisibleIdx >= chapterLastItemIndex
            if (fullChapterReachedEnd(pt, chapterLaidOut)) {
                reachedChapters.add(cur)
                if (lastState == PageLoadState.OK && readMarked.add(cur)) {
                    scope.launch { runCatching { repo.markChapterRead(comicId, cur) } }
                }
            }
        }
    }

    fun togglePlay() {
        if (autoPlaying) {
            stopAndSave()
        } else {
            if (atEnd) return
            interacted = true
            autoPlaying = true
        }
    }

    Scaffold(
        containerColor = bgColor,
        topBar = {
            Surface(color = Color.Black.copy(alpha = 0.92f)) {
                Row(
                    Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 2.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = { leave() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回", tint = Color.White) }
                    Column(Modifier.weight(1f)) {
                        Text(
                            "全集 · 《$comicTitle》",
                            color = Color.White,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            currentChapterTitle,
                            color = Color.White.copy(alpha = 0.72f),
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (hasProgress) {
                        TextButton(onClick = {
                            scope.launch {
                                val prog = progress ?: return@launch
                                val start = runCatching { repo.resolveStartPosition(comicId, prog.chapterId, prog.pageId) }.getOrNull() ?: return@launch
                                val target = fullReaderTargetForChapter(layout, prog.chapterId, start.pageIndex, start.pageOffsetRatio, screenWidthPx) ?: return@launch
                                autoPlaying = false
                                interacted = true
                                scrubJob?.cancel()
                                listState.scrollToItem(target.first, target.second)
                                savePoint(currentPoint())
                            }
                        }) { Text("继续上次", color = Color(0xFFFFB74D), fontWeight = FontWeight.SemiBold) }
                    }
                    TextButton(
                        onClick = {
                            stopAndSave()
                            showChapterPicker = true
                        },
                    ) { Text("选话", color = Color.White, fontWeight = FontWeight.SemiBold) }
                }
            }
        },
        bottomBar = {
            Surface(color = Color.Black.copy(alpha = 0.94f)) {
                Row(
                    Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box {
                        IconButton(onClick = { togglePlay() }, enabled = !(atEnd && !autoPlaying)) {
                            Text(
                                if (autoPlaying) "⏸" else "▶",
                                fontSize = 22.sp,
                                color = if (atEnd && !autoPlaying) Color.White.copy(alpha = 0.3f) else Color.White,
                            )
                        }
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            currentChapterTitle,
                            color = Color.White,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            "第 $localPageOneBased / ${currentChapter?.pages?.size?.coerceAtLeast(1) ?: 1} 张 · 全 ${layout.totalPages} 张",
                            color = Color.White.copy(alpha = 0.75f),
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                        )
                    }
                    if (atEnd && !autoPlaying) {
                        Text("已到全集末尾", color = Color(0xFFFFB74D), style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 4.dp))
                    }
                    Box {
                        TextButton(onClick = { showSpeedDialog = true }) {
                            Text("速度：" + ReaderAutoScroll.speedLabel(speedDpPerSec), color = Color.White, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                        }
                    }
                }
            }
        },
    ) { padding ->
        Box(
            Modifier.padding(padding).fillMaxSize().background(bgColor).onSizeChanged { viewportPx = it.height },
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
            ) {
                itemsIndexed(layout.items, key = { _, it -> it.key }) { _, fi ->
                    val ch = layout.chapters[fi.chapterIndex]
                    // 全部章节与页之间 0px 直接首尾相接：无话末卡片 / 下一章按钮 / 分隔线 / 额外空白
                    ReaderItemView(
                        page = ch.pages[fi.pageIndex],
                        item = fi.item,
                        screenWidthPx = screenWidthPx,
                        bgColor = bgColor,
                        imageStore = imageStore,
                        isLastPage = fi.isLastPageOfChapter,
                        reportStateAlways = true,
                        onLastPageState = { st ->
                            pageStatesByKey[fi.key] = st
                            if (fi.isLastPageOfChapter) lastPageStates[fi.chapterId] = st
                        },
                    )
                }
            }

            // 3.53：右侧快速滑块——手指在右边缘按住/推动时出现滑块，按全篇显示高度比例大跨度定位
            val sf = scrubFraction
            if (sf != null) {
                val vh = viewportPx.toFloat().coerceAtLeast(1f)
                val padPx = with(density) { 24.dp.toPx() }
                val usable = (vh - padPx * 2f).coerceAtLeast(1f)
                val thumbHPx = with(density) { 44.dp.toPx() }
                val thumbTop = (padPx + usable * sf - thumbHPx / 2f).coerceIn(0f, (vh - thumbHPx).coerceAtLeast(0f))
                Box(
                    Modifier.align(Alignment.CenterEnd).fillMaxHeight()
                        .padding(top = 24.dp, bottom = 24.dp, end = 13.dp)
                        .width(4.dp)
                        .background(Color.White.copy(alpha = 0.32f), RoundedCornerShape(2.dp)),
                )
                Surface(
                    modifier = Modifier.align(Alignment.TopEnd)
                        .offset { IntOffset(0, (thumbTop - 8.dp.toPx()).roundToInt().coerceAtLeast(0)) }
                        .padding(end = 40.dp),
                    color = Color.Black.copy(alpha = 0.84f),
                    shape = RoundedCornerShape(8.dp),
                ) {
                    Text(
                        scrubLabel,
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 240.dp).padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
                Box(
                    Modifier.align(Alignment.TopEnd)
                        .offset { IntOffset(0, thumbTop.roundToInt()) }
                        .padding(end = 4.dp)
                        .width(22.dp)
                        .height(44.dp)
                        .background(Color(0xFFFFB74D), RoundedCornerShape(11.dp)),
                ) {
                    Box(
                        Modifier.align(Alignment.Center).width(2.dp).height(18.dp)
                            .background(Color.Black.copy(alpha = 0.35f), RoundedCornerShape(1.dp)),
                    )
                }
            }
            Box(
                Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(34.dp)
                    .pointerInput(layout, screenWidthPx, viewportPx) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            down.consume()
                            if (autoPlaying) {
                                autoPlaying = false
                                savePoint(currentPoint())
                            }
                            interacted = true
                            val pad = 24.dp.toPx()
                            val usable = (size.height - pad * 2f).coerceAtLeast(1f)
                            fun fractionAt(y: Float): Float = ((y - pad) / usable).coerceIn(0f, 1f)
                            scrubToFraction(fractionAt(down.position.y))
                            val pointerId = down.id
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                                change.consume()
                                if (!change.pressed) break
                                scrubToFraction(fractionAt(change.position.y))
                            }
                            scrubFraction = null
                        }
                    },
            )
        }
    }

    if (showChapterPicker) {
        val currentChapterIndex = if (currentChapter == null) -1 else layout.chapters.indexOfFirst { it.chapterId == currentChapter.chapterId }
        ModalBottomSheet(
            onDismissRequest = { showChapterPicker = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            Text(
                "选择从哪一话开始播放",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
            )
            Text(
                "点选后跳到该话开头并立即开始自动播放",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
            )
            LazyColumn(Modifier.navigationBarsPadding().padding(top = 4.dp, bottom = 12.dp)) {
                itemsIndexed(layout.chapters, key = { _, ch -> ch.chapterId }) { idx, ch ->
                    ListItem(
                        headlineContent = {
                            Text(
                                ch.title,
                                fontWeight = if (idx == currentChapterIndex) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        supportingContent = {
                            Text(
                                "第 ${idx + 1} / ${layout.chapters.size} 话 · ${ch.pages.size} 张",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                        trailingContent = {
                            if (idx == currentChapterIndex) {
                                Text("当前", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            }
                        },
                        modifier = Modifier.clickable {
                            val target = fullReaderTargetForChapterIndex(layout, idx) ?: return@clickable
                            showChapterPicker = false
                            autoPlaying = false
                            interacted = true
                            scrubFraction = null
                            scrubJob?.cancel()
                            scope.launch {
                                listState.scrollToItem(target.first, target.second)
                                savePoint(currentPoint())
                                // 无条件进入播放：首帧布局刷新后若已在全集末尾，自动滚动循环会自行停止
                                autoPlaying = true
                            }
                        },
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
                prefs.setAutoReadSpeed(it)
                showSpeedDialog = false
            },
        )
    }
}