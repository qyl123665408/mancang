package com.mancang.shelf.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.mancang.shelf.data.BatchChapterCoverScanner
import com.mancang.shelf.data.ChapterCoverBatchItem
import com.mancang.shelf.data.ChapterCoverBatchSource
import com.mancang.shelf.data.ChapterEntity
import com.mancang.shelf.data.ImageStore
import com.mancang.shelf.data.LibraryRepository
import com.mancang.shelf.data.ScannedChapterCover
import com.mancang.shelf.util.BatchChapterCoverMatch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private data class BatchCoverUiItem(
    val key: String,
    val scanned: ScannedChapterCover,
    val previewModel: Any,
)

private fun ScannedChapterCover.previewModel(): Any = when (val s = source) {
    is ChapterCoverBatchSource.FromUri -> s.uri
    is ChapterCoverBatchSource.FromFile -> s.file
}

/**
 * v3.52 批量设置章节缩略图（仅作者）：
 *  - 入口：作品详情顶栏 ⋮ →「批量设置章节缩略图（图片 / ZIP）…」，或目录区「批量缩略图」；
 *  - 支持一次多选图片（JPG / PNG / 静态 WebP）或选择一个缩略图 ZIP/CBZ；
 *  - 按文件名 / ZIP 内文件夹名 / 章节名自动匹配话号，可逐张「更换」手动指定或移除；
 *  - 同一话被多张图片指向时标为冲突且不会保存；未匹配项不会保存；
 *  - v3.54：默认「原图比例」保存（不裁剪、不放大，超过 1600px 才等比缩小），可切换「3:4 裁剪」（480×640）；
 *    整批单事务提交，失败不改任何章节。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BatchChapterCoverScreen(
    comicId: Long,
    repo: LibraryRepository,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scanner = remember { BatchChapterCoverScanner(context.applicationContext) }
    val tempRoot = remember(comicId) { File(context.cacheDir, "batch_covers_${System.currentTimeMillis()}") }

    var comicTitle by remember { mutableStateOf("") }
    var chapters by remember { mutableStateOf<List<ChapterEntity>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var busyLabel by remember { mutableStateOf("") }
    var sources by remember { mutableStateOf<List<BatchCoverUiItem>>(emptyList()) }
    var manual by remember { mutableStateOf<Map<String, Long?>>(emptyMap()) }
    var pickerFor by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var savedCount by remember { mutableStateOf<Int?>(null) }
    var cropMode by remember { mutableStateOf(ImageStore.CropMode.ORIGINAL) }

    fun clearTemp() {
        runCatching { tempRoot.deleteRecursively() }
    }

    DisposableEffect(Unit) {
        onDispose { clearTemp() }
    }

    LaunchedEffect(comicId) {
        val loaded = withContext(Dispatchers.IO) {
            runCatching {
                val comic = repo.getComic(comicId)
                comic?.title.orEmpty() to repo.listChapters(comicId)
            }
        }
        loaded.onSuccess { (t, chs) ->
            comicTitle = t
            chapters = chs
        }.onFailure {
            error = "读取作品失败：${it.message ?: "未知错误"}"
        }
        loading = false
        withContext(Dispatchers.IO) {
            runCatching {
                context.cacheDir.listFiles()
                    ?.filter { it.isDirectory && it.name.startsWith("batch_covers_") && it.absolutePath != tempRoot.absolutePath }
                    ?.forEach { runCatching { it.deleteRecursively() } }
            }
        }
    }

    val matchChapters = remember(chapters) { chapters.map { BatchChapterCoverMatch.Chapter(it.id, it.title) } }
    val matchSources = remember(sources) {
        sources.map { BatchChapterCoverMatch.Source(it.key, it.scanned.displayName, it.scanned.folderHint) }
    }
    val results = remember(matchChapters, matchSources, manual) {
        BatchChapterCoverMatch.match(matchChapters, matchSources, manual)
    }
    val resultByKey = remember(results) { results.associateBy { it.key } }
    val matchedResults = results.filter { it.status == BatchChapterCoverMatch.Status.MATCHED }
    val conflictCount = results.count { it.status == BatchChapterCoverMatch.Status.DUPLICATE }
    val unmatchedCount = results.count { it.status == BatchChapterCoverMatch.Status.UNMATCHED }

    fun replaceSources(newSources: List<BatchCoverUiItem>, newNotice: String) {
        sources = newSources
        manual = emptyMap()
        error = null
        notice = newNotice
    }

    fun pickImages(uris: List<android.net.Uri>) {
        if (busy || uris.isEmpty()) return
        scope.launch {
            busy = true
            busyLabel = "正在读取所选图片…"
            error = null
            val res = withContext(Dispatchers.IO) { scanner.scanImageUris(uris) }
            if (res.error != null) {
                error = res.error
            } else {
                clearTemp()
                val items = res.covers.mapIndexed { index, c ->
                    BatchCoverUiItem("img-$index-${c.displayName}", c, c.previewModel())
                }
                replaceSources(
                    items,
                    if (res.skipped > 0) "已读取 ${res.covers.size} 张图片，跳过 ${res.skipped} 个无法读取或不支持的文件"
                    else "已读取 ${res.covers.size} 张图片，请核对自动匹配结果",
                )
            }
            busy = false
            busyLabel = ""
        }
    }

    fun pickZip(uri: android.net.Uri) {
        if (busy) return
        scope.launch {
            busy = true
            busyLabel = "正在读取缩略图压缩包…"
            error = null
            val dir = File(tempRoot, "zip_${System.currentTimeMillis()}")
            val res = withContext(Dispatchers.IO) { scanner.scanZipUri(uri, dir) }
            if (res.error != null) {
                runCatching { dir.deleteRecursively() }
                error = res.error
            } else {
                runCatching {
                    tempRoot.listFiles()?.filter { it.absolutePath != dir.absolutePath }?.forEach { it.deleteRecursively() }
                }
                val items = res.covers.mapIndexed { index, c ->
                    BatchCoverUiItem("zip-$index-${c.relativePath ?: c.displayName}", c, c.previewModel())
                }
                replaceSources(
                    items,
                    if (res.skipped > 0) "已从压缩包读取 ${res.covers.size} 张图片，跳过 ${res.skipped} 个不支持或损坏的条目"
                    else "已从压缩包读取 ${res.covers.size} 张图片，请核对自动匹配结果",
                )
            }
            busy = false
            busyLabel = ""
        }
    }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        pickImages(uris)
    }
    val zipPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) pickZip(uri)
    }

    fun clearAll() {
        if (busy) return
        sources = emptyList()
        manual = emptyMap()
        pickerFor = null
        error = null
        notice = null
        clearTemp()
    }

    fun removeSource(key: String) {
        if (busy) return
        sources = sources.filterNot { it.key == key }
        manual = manual - key
        if (pickerFor == key) pickerFor = null
        if (sources.isEmpty()) {
            notice = null
            clearTemp()
        }
    }

    fun saveAll() {
        if (busy || matchedResults.isEmpty()) return
        val items = matchedResults.mapNotNull { r ->
            val src = sources.firstOrNull { it.key == r.key } ?: return@mapNotNull null
            val cid = r.matchedChapterId ?: return@mapNotNull null
            ChapterCoverBatchItem(cid, src.scanned.source)
        }
        if (items.isEmpty()) return
        scope.launch {
            busy = true
            busyLabel = "正在保存 ${items.size} 章缩略图…"
            error = null
            val res = runCatching {
                repo.saveChapterCoversBatch(
                    comicId,
                    items,
                    crop = ImageStore.CropSpec(mode = cropMode),
                )
            }
            busy = false
            busyLabel = ""
            res.onSuccess { savedCount = it }
                .onFailure { error = "保存失败：${it.message ?: "未知错误"}（本次未修改任何章节）" }
        }
    }

    BackHandler(enabled = !busy && pickerFor == null && savedCount == null) { onBack() }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("批量章节缩略图", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (comicTitle.isNotBlank()) {
                            Text(
                                comicTitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, enabled = !busy) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        bottomBar = {
            if (sources.isNotEmpty()) {
                Surface(tonalElevation = 3.dp, shadowElevation = 8.dp) {
                    Column(
                        Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val summary = buildString {
                                append("已匹配 ${matchedResults.size} 章")
                                if (conflictCount > 0) append(" · 冲突 $conflictCount 张")
                                if (unmatchedCount > 0) append(" · 未匹配 $unmatchedCount 张")
                            }
                            Text(
                                summary,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = { clearAll() }, enabled = !busy) { Text("清空") }
                        }
                        Button(
                            onClick = { saveAll() },
                            enabled = !busy && matchedResults.isNotEmpty(),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(if (busy) (busyLabel.ifBlank { "处理中…" }) else "保存 ${matchedResults.size} 章缩略图")
                        }
                    }
                }
            }
        },
    ) { padding ->
        when {
            loading -> Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            chapters.isEmpty() -> Column(
                Modifier.padding(padding).fillMaxSize().padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("这本漫画还没有章节，无法批量设置缩略图", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(12.dp))
                TextButton(onClick = onBack) { Text("返回") }
            }
            else -> LazyColumn(
                Modifier.padding(padding).fillMaxSize(),
                contentPadding = PaddingValues(bottom = 16.dp),
            ) {
                if (busy) {
                    item(key = "busy") {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                            Text(
                                busyLabel.ifBlank { "处理中…" },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                    }
                }
                error?.let { msg ->
                    item(key = "error") {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                        ) {
                            Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    msg,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(onClick = { error = null }) { Text("知道了") }
                            }
                        }
                    }
                }
                notice?.let { msg ->
                    item(key = "notice") {
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                        ) {
                            Text(
                                msg,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            )
                        }
                    }
                }

                item(key = "intro") {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Text("自动按话号 / 章节名匹配", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "支持「第01话.jpg」「01.png」「Chapter 1.webp」等文件名；ZIP 还可以用目录匹配（如「第01话/封面.jpg」）。" +
                                    "不能识别或同一话冲突的条目不会保存，可逐张点「更换」手动指定章节。\n" +
                                    "只替换章节缩略图，不改正文图片；作品已存在的章数 ${chapters.size} 话。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(8.dp))
                            Text("保存模式", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                FilterChip(
                                    selected = cropMode == ImageStore.CropMode.ORIGINAL,
                                    onClick = { cropMode = ImageStore.CropMode.ORIGINAL },
                                    enabled = !busy,
                                    label = { Text("原图比例（默认）") },
                                )
                                FilterChip(
                                    selected = cropMode == ImageStore.CropMode.COVER,
                                    onClick = { cropMode = ImageStore.CropMode.COVER },
                                    enabled = !busy,
                                    label = { Text("3:4 裁剪") },
                                )
                            }
                            Text(
                                if (cropMode == ImageStore.CropMode.ORIGINAL) {
                                    "原图比例：不裁剪、不拉伸、不放大；535×360 / 260×360 / 520×180 等按原尺寸保存，仅最长边超过 1600px 时等比缩小。"
                                } else {
                                    "3:4 裁剪：居中裁剪为 480×640（手动单章裁剪页可继续缩放 / 平移调整）。"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }

                item(key = "pick") {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { imagePicker.launch(arrayOf("image/*")) },
                                enabled = !busy,
                                modifier = Modifier.weight(1f),
                            ) { Text("选择多张图片", maxLines = 1) }
                            OutlinedButton(
                                onClick = {
                                    zipPicker.launch(
                                        arrayOf(
                                            "application/zip",
                                            "application/x-cbz",
                                            "application/vnd.comicbook+zip",
                                            "application/octet-stream",
                                            "*/*",
                                        )
                                    )
                                },
                                enabled = !busy,
                                modifier = Modifier.weight(1f),
                            ) { Text("选择缩略图 ZIP", maxLines = 1) }
                        }
                        if (sources.isNotEmpty()) {
                            Text(
                                "当前待保存列表共 ${sources.size} 张；重新选择会替换当前列表。",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                    }
                }

                if (sources.isEmpty()) {
                    item(key = "empty") {
                        Box(Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) {
                            Text(
                                "还没有选择缩略图\n可以多选图片，或选择一个 ZIP / CBZ 缩略图包",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            )
                        }
                    }
                } else {
                    items(sources, key = { it.key }) { src ->
                        val res = resultByKey[src.key]
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(12.dp),
                            tonalElevation = 1.dp,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                        ) {
                            Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                if (cropMode == ImageStore.CropMode.COVER) {
                                    Box(
                                        Modifier.width(48.dp).aspectRatio(0.75f).clip(RoundedCornerShape(6.dp))
                                            .background(MaterialTheme.colorScheme.surfaceVariant),
                                    ) {
                                        AsyncImage(
                                            model = ImageRequest.Builder(context).data(src.previewModel).crossfade(true).build(),
                                            contentDescription = "缩略图预览",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    }
                                } else {
                                    OriginalRatioImage(
                                        model = src.previewModel,
                                        height = 48.dp,
                                        maxWidth = 140.dp,
                                        minWidth = 24.dp,
                                        knownSize = src.scanned.width.takeIf { it > 0 }?.let { it to src.scanned.height },
                                        contentDescription = "缩略图预览",
                                    )
                                }
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        src.scanned.displayName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val rel = src.scanned.relativePath
                                    if (!rel.isNullOrBlank() && rel != src.scanned.displayName) {
                                        Text(
                                            "ZIP: $rel",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        res?.message ?: "",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = when (res?.status) {
                                            BatchChapterCoverMatch.Status.MATCHED -> MaterialTheme.colorScheme.primary
                                            BatchChapterCoverMatch.Status.DUPLICATE -> MaterialTheme.colorScheme.error
                                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    TextButton(
                                        onClick = { pickerFor = src.key },
                                        enabled = !busy,
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                        modifier = Modifier.height(32.dp),
                                    ) { Text("更换", style = MaterialTheme.typography.labelMedium) }
                                    TextButton(
                                        onClick = { removeSource(src.key) },
                                        enabled = !busy,
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                        modifier = Modifier.height(32.dp),
                                    ) { Text("移除", style = MaterialTheme.typography.labelMedium) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // ---------- 单张缩略图：手动选择 / 更换目标章节 ----------
    pickerFor?.let { key ->
        val src = sources.firstOrNull { it.key == key }
        if (src == null) {
            pickerFor = null
        } else {
            val res = resultByKey[key]
            AlertDialog(
                onDismissRequest = { pickerFor = null },
                title = { Text("选择目标章节", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                text = {
                    Column {
                        Text(
                            src.scanned.displayName,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(6.dp))
                        LazyColumn(Modifier.heightIn(max = 380.dp)) {
                            item(key = "auto") {
                                Row(
                                    Modifier.fillMaxWidth().clickable {
                                        manual = manual - key
                                        pickerFor = null
                                    }.padding(vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    RadioButton(selected = !manual.containsKey(key), onClick = null)
                                    Text("恢复自动匹配", style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                            item(key = "none") {
                                Row(
                                    Modifier.fillMaxWidth().clickable {
                                        manual = manual + (key to null)
                                        pickerFor = null
                                    }.padding(vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    RadioButton(
                                        selected = manual.containsKey(key) && manual[key] == null,
                                        onClick = null,
                                    )
                                    Text("不指定（不保存这一张）", style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                            items(chapters, key = { "ch-${it.id}" }) { ch ->
                                val selected = if (manual.containsKey(key)) {
                                    manual[key] == ch.id
                                } else {
                                    res?.matchedChapterId == ch.id
                                }
                                Row(
                                    Modifier.fillMaxWidth().clickable {
                                        manual = manual + (key to ch.id)
                                        pickerFor = null
                                    }.padding(vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    RadioButton(selected = selected, onClick = null)
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            ch.title,
                                            style = MaterialTheme.typography.bodyMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        BatchChapterCoverMatch.chapterNumberOf(ch.title)?.let { n ->
                                            Text(
                                                "编号 $n",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { pickerFor = null }) { Text("关闭") } },
            )
        }
    }

    savedCount?.let { count ->
        AlertDialog(
            onDismissRequest = {},
            title = { Text("保存完成") },
            text = { Text("已为 $count 章保存自定义缩略图。返回详情页即可看到新的目录缩略图；打开单章封面页也可以继续调整或改为 3:4 手动裁剪。") },
            confirmButton = {
                TextButton(onClick = {
                    savedCount = null
                    onBack()
                }) { Text("返回详情") }
            },
        )
    }
}