package com.mancang.shelf.ui

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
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
import com.mancang.shelf.data.ImageStore
import com.mancang.shelf.util.BatchChapterCoverMatch
import java.io.File

/**
 * v3.52 外部 V4 预览页：
 *  - 未指定 SELECT_BOOK 且 BOOK_TITLE 未唯一命中时，先在已有作品中选择目标；
 *  - 预览将写入的书架封面、详情图、章节缩略图及其匹配结果；
 *  - 存在未匹配 / 冲突 / 图片异常时禁止保存；用户确认后才由 ViewModel 调统一原子保存。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExternalBookArtScreen(
    vm: ExternalBookArtViewModel,
    imageStore: ImageStore,
) {
    BackHandler(enabled = !vm.saving && vm.finishResult == null) { vm.cancel() }

    if (vm.needsAuthor) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                TopAppBar(
                    title = { Text("需要作者模式") },
                    navigationIcon = {
                        IconButton(onClick = { vm.cancel() }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回")
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                )
            },
        ) { padding ->
            Column(
                Modifier.padding(padding).fillMaxSize().padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    "外部请求要设置作品封面 / 详情图 / 章节缩略图，需要先切换到作者模式。",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "切换到作者模式后才会读取传入的图片和书库；取消将回传 cancelled。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(onClick = { vm.cancel() }) { Text("取消") }
                    Button(onClick = { vm.switchToAuthorAndContinue() }) { Text("切换到作者模式并继续") }
                }
            }
        }
        return
    }

    if (vm.loading) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                TopAppBar(
                    title = { Text("外部设置封面 / 缩略图") },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                )
            },
        ) { padding ->
            Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator()
                    Spacer(Modifier.height(10.dp))
                    Text("正在读取传入的图片与作品列表…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        return
    }

    if (vm.selectingBook || vm.selectedComicId == null) {
        val filtered = vm.filteredBooks()
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text("选择目标作品", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "只设置封面 / 详情图 / 章节缩略图，不删书、不重导章节",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = { vm.cancel() }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, "取消")
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                )
            },
        ) { padding ->
            Column(Modifier.padding(padding).fillMaxSize()) {
                val summary = buildString {
                    append("本次传入：")
                    val parts = ArrayList<String>()
                    if (vm.cover != null) parts.add("书架封面")
                    if (vm.detail != null) parts.add("详情图")
                    if (vm.thumbs.isNotEmpty()) parts.add("章节缩略图 ${vm.thumbs.size} 张")
                    append(parts.joinToString(" + ").ifBlank { "无" })
                }
                Text(
                    summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
                OutlinedTextField(
                    value = vm.bookQuery,
                    onValueChange = { vm.updateBookQuery(it) },
                    label = { Text("搜索已有作品") },
                    placeholder = { Text("输入书名筛选；留空显示全部有效作品") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                )
                if (filtered.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("没有匹配的已有作品", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } else {
                    LazyColumn(
                        Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(vertical = 6.dp, horizontal = 12.dp),
                    ) {
                        items(filtered, key = { it.comic.id }) { card ->
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                shape = RoundedCornerShape(12.dp),
                                tonalElevation = 1.dp,
                                onClick = { vm.selectComic(card.comic.id) },
                                modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                            ) {
                                Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                    CoverImage(
                                        coverFileFor(card.comic, card.firstPageFile, imageStore),
                                        Modifier.width(42.dp).aspectRatio(0.75f),
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            card.comic.title,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            "${card.chapterCount} 话" + if (card.comic.coverFileName != null) " · 已有封面" else " · 无封面",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        return
    }

    val matches = vm.thumbMatches()
    val blocking = matches.any { it.status != BatchChapterCoverMatch.Status.MATCHED }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("外部设置封面 / 缩略图", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "确认后只更新下面列出的内容",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = { vm.cancel() }, enabled = !vm.saving) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "取消")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        bottomBar = {
            Surface(tonalElevation = 3.dp, shadowElevation = 8.dp) {
                Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp)) {
                    if (vm.saving) {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        Spacer(Modifier.height(4.dp))
                        Text("正在保存…", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Button(
                        onClick = { vm.save() },
                        enabled = !vm.saving && !vm.chaptersLoading && !blocking,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (vm.saving) "正在保存…" else "确认保存")
                    }
                    if (blocking && !vm.chaptersLoading) {
                        Text(
                            "章节缩略图存在未匹配或冲突，修正前无法保存",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
            }
        },
    ) { padding ->
        LazyColumn(
            Modifier.padding(padding).fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        ) {
            item(key = "target") {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("目标作品", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                "《${vm.selectedTitle}》",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                "共 ${vm.chapters.size} 话；不删除作品、不改章节正文与顺序",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(onClick = { vm.changeBook() }, enabled = !vm.saving) { Text("更换目标") }
                    }
                }
            }

            vm.cover?.let { art ->
                item(key = "cover") {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(12.dp),
                        tonalElevation = 1.dp,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Text("书架封面（将替换）", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(
                                art.displayName + " · 将按原图比例保存（最长边超过 1200px 时等比缩小，不裁剪）",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(8.dp))
                            OriginalRatioImage(
                                model = File(art.file.absolutePath),
                                height = 150.dp,
                                maxWidth = 260.dp,
                                minWidth = 60.dp,
                                knownSize = art.width.takeIf { it > 0 }?.let { it to art.height },
                                contentDescription = "书架封面预览",
                                shape = RoundedCornerShape(8.dp),
                            )
                        }
                    }
                }
            }

            vm.detail?.let { art ->
                item(key = "detail") {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(12.dp),
                        tonalElevation = 1.dp,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Text("详情图（将替换）", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(
                                art.displayName + " · 将按原图比例保存（最长边超过 2000px 时等比缩小，不裁剪）",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(8.dp))
                            OriginalRatioImage(
                                model = File(art.file.absolutePath),
                                height = 130.dp,
                                maxWidth = 280.dp,
                                minWidth = 60.dp,
                                knownSize = art.width.takeIf { it > 0 }?.let { it to art.height },
                                contentDescription = "详情图预览",
                                shape = RoundedCornerShape(8.dp),
                            )
                        }
                    }
                }
            }

            if (vm.thumbs.isNotEmpty()) {
                item(key = "thumbs-header") {
                    Column(Modifier.padding(top = 12.dp, bottom = 2.dp)) {
                        Text(
                            "章节缩略图（${vm.thumbs.size} 张，将替换对应章节）",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            if (vm.request.chapterNumbers == null) {
                                "按图片文件名自动匹配话号 / 章节名；所有图片必须唯一匹配才可保存"
                            } else {
                                "按请求提供的 CHAPTER_NUMBERS 显式映射话号；所有序号必须存在且唯一才可保存"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            if (vm.request.cropMode == ImageStore.CropMode.COVER) {
                                "保存模式：COVER — 3:4 居中裁剪为 480×640"
                            } else {
                                "保存模式：ORIGINAL（默认）— 原图比例不裁剪、不放大，最长边超过 1600px 才等比缩小"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                if (vm.chaptersLoading) {
                    item(key = "chapters-loading") {
                        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.width(18.dp).height(18.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text("正在读取目标作品章节…", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                } else {
                    itemsIndexed(vm.thumbs, key = { index, _ -> "thumb-$index" }) { index, art ->
                        val m = matches.getOrNull(index)
                        val targetTitle = m?.chapterId?.let { id -> vm.chapters.firstOrNull { it.id == id }?.title }
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(10.dp),
                            tonalElevation = 1.dp,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                        ) {
                            Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                if (vm.request.cropMode == ImageStore.CropMode.COVER) {
                                    Box(
                                        Modifier.width(48.dp).aspectRatio(0.75f).clip(RoundedCornerShape(6.dp))
                                            .background(MaterialTheme.colorScheme.surfaceVariant),
                                    ) {
                                        AsyncImage(
                                            model = ImageRequest.Builder(LocalContext.current).data(File(art.file.absolutePath)).crossfade(true).build(),
                                            contentDescription = "章节缩略图预览",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    }
                                } else {
                                    OriginalRatioImage(
                                        model = File(art.file.absolutePath),
                                        height = 48.dp,
                                        maxWidth = 140.dp,
                                        minWidth = 24.dp,
                                        knownSize = art.width.takeIf { it > 0 }?.let { it to art.height },
                                        contentDescription = "章节缩略图预览",
                                    )
                                }
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        art.displayName,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (targetTitle != null) {
                                        Text(
                                            "→ $targetTitle",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Text(
                                        m?.message ?: "",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = when (m?.status) {
                                            BatchChapterCoverMatch.Status.MATCHED -> MaterialTheme.colorScheme.primary
                                            BatchChapterCoverMatch.Status.DUPLICATE -> MaterialTheme.colorScheme.error
                                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            vm.saveError?.let { msg ->
                item(key = "save-error") {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                    ) {
                        Text(
                            msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }
            }

            item(key = "note") {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                ) {
                    Text(
                        "未传入的封面 / 详情图 / 章节缩略图会保持原样，不会被清空或恢复默认。" +
                            "保存时所有图片与数据库更新作为一个整体提交，任一失败则本次全部不生效。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(10.dp),
                    )
                }
            }
        }
    }
}