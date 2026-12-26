package com.mancang.shelf.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.mancang.shelf.AppContainer
import com.mancang.shelf.MancangApp
import com.mancang.shelf.data.ChapterCoverMode
import com.mancang.shelf.data.ChapterWithInfo
import com.mancang.shelf.data.ComicCard
import com.mancang.shelf.data.ComicEntity
import com.mancang.shelf.data.ImageStore
import com.mancang.shelf.util.ChapterThumbLayout
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 取全局依赖容器。 */
@Composable
fun currentContainer(): AppContainer {
    val context = LocalContext.current
    return remember(context) { (context.applicationContext as MancangApp).container }
}

fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

/** 底部操作菜单里的一项。 */
data class SheetAction(val label: String, val destructive: Boolean = false, val onClick: () -> Unit)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActionSheet(title: String? = null, actions: List<SheetAction>, onDismiss: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 12.dp)) {
            if (title != null) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                )
            }
            actions.forEach { action ->
                ListItem(
                    headlineContent = {
                        Text(
                            action.label,
                            color = if (action.destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                        )
                    },
                    modifier = Modifier.clickable { onDismiss(); action.onClick() },
                )
            }
        }
    }
}

@Composable
fun ConfirmDialog(
    title: String,
    text: String,
    confirmText: String = "确定",
    destructive: Boolean = false,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            TextButton(onClick = { onDismiss(); onConfirm() }) {
                Text(
                    confirmText,
                    color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                )
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
fun TextInputDialog(
    title: String,
    label: String,
    initial: String,
    confirmText: String = "确定",
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var value by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                label = { Text(label) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onDismiss(); onConfirm(value) },
                enabled = value.isNotBlank(),
            ) { Text(confirmText) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
fun ComicInfoDialog(
    title: String,
    initialTitle: String,
    initialDesc: String,
    confirmText: String,
    onConfirm: (String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var t by remember { mutableStateOf(initialTitle) }
    var d by remember { mutableStateOf(initialDesc) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(
                    value = t,
                    onValueChange = { t = it },
                    label = { Text("书名") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = d,
                    onValueChange = { d = it },
                    label = { Text("简介（可选）") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onDismiss(); onConfirm(t, d) },
                enabled = t.isNotBlank(),
            ) { Text(confirmText) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

/** 封面图：优先自定义封面，其次第一话第一张图的缩略图。v3.54 默认 ContentScale.Fit，完整显示原图不裁切。 */
@Composable
fun CoverImage(
    file: File?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Fit,
) {
    val shape = RoundedCornerShape(12.dp)
    val base = modifier.clip(shape).background(MaterialTheme.colorScheme.surfaceVariant)
    if (file != null && file.exists()) {
        AsyncImage(
            model = ImageRequest.Builder(LocalContext.current).data(file).crossfade(true).build(),
            contentDescription = "封面",
            contentScale = contentScale,
            modifier = base,
        )
    } else {
        Box(base, contentAlignment = Alignment.Center) {
            Icon(
                Icons.Default.Menu,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                modifier = Modifier.size(36.dp),
            )
        }
    }
}

/** 读取图片宽高（仅解码头信息）；[knownSize] 已提供时直接使用，不再读文件。 */
@Composable
private fun rememberImageBounds(model: Any?, knownSize: Pair<Int, Int>?): State<Pair<Int, Int>?> {
    val initial = knownSize?.takeIf { it.first > 0 && it.second > 0 }
    val context = LocalContext.current
    val key = when (model) {
        is File -> "${model.absolutePath}|${model.length()}|${model.lastModified()}"
        is Uri -> model.toString()
        else -> null
    }
    val state = produceState<Pair<Int, Int>?>(initialValue = initial, key1 = key, key2 = initial) {
        if (value != null || model == null) return@produceState
        value = withContext(Dispatchers.IO) {
            try {
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                when (model) {
                    is File -> if (model.exists()) BitmapFactory.decodeFile(model.absolutePath, opts)
                    is Uri -> context.contentResolver.openInputStream(model)?.use { BitmapFactory.decodeStream(it, null, opts) }
                }
                if (opts.outWidth > 0 && opts.outHeight > 0) opts.outWidth to opts.outHeight else null
            } catch (_: Throwable) {
                null
            }
        }
    }
    return state
}

/**
 * v3.54 原图比例图片：固定高度 [height]，宽度按原图宽高比自适应（限制在 [minWidth]..[maxWidth]），
 * 内容使用 ContentScale.Fit 完整显示，不裁剪、不拉伸。宽高未知时按旧 3:4 竖图宽度占位，读取头部尺寸后自动调整。
 */
@Composable
fun OriginalRatioImage(
    model: Any?,
    modifier: Modifier = Modifier,
    height: Dp = 48.dp,
    maxWidth: Dp = 140.dp,
    minWidth: Dp = 24.dp,
    knownSize: Pair<Int, Int>? = null,
    contentDescription: String? = null,
    shape: RoundedCornerShape = RoundedCornerShape(6.dp),
) {
    val bounds by rememberImageBounds(model, knownSize)
    val measured = bounds
    val maxW = maxWidth.value.coerceAtLeast(minWidth.value.coerceAtLeast(1f))
    val widthDp = if (measured != null && measured.first > 0 && measured.second > 0) {
        ChapterThumbLayout.widthDpFor(measured.first, measured.second, height.value, minWidth.value, maxW)
    } else {
        (height.value * ChapterThumbLayout.FALLBACK_ASPECT).coerceIn(minWidth.value.coerceAtLeast(1f), maxW)
    }
    val base = modifier.height(height).width(widthDp.dp).clip(shape).background(MaterialTheme.colorScheme.surfaceVariant)
    if (model != null) {
        AsyncImage(
            model = ImageRequest.Builder(LocalContext.current).data(model).crossfade(true).build(),
            contentDescription = contentDescription,
            contentScale = ContentScale.Fit,
            modifier = base,
        )
    } else {
        Box(base, contentAlignment = Alignment.Center) {
            Icon(
                Icons.Default.Menu,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/** 章节列表缩略图：固定 48dp 行高，宽度随原图比例自适应，完整显示竖图 / 横图 / 双页跨页。 */
@Composable
fun ChapterThumbnail(
    file: File?,
    height: Dp = ChapterThumbLayout.ROW_HEIGHT_DP.dp,
    contentDescription: String? = "章节缩略图",
) {
    OriginalRatioImage(
        model = file,
        height = height,
        maxWidth = ChapterThumbLayout.MAX_WIDTH_DP.dp,
        minWidth = ChapterThumbLayout.MIN_WIDTH_DP.dp,
        contentDescription = contentDescription,
    )
}

fun coverFileFor(card: ComicCard, imageStore: ImageStore): File? =
    coverFileFor(card.comic, card.firstPageFile, imageStore)

/** 章节列表缩略图展示结果：[fallback] 为 true 表示章节设置了自选封面但文件缺失或无法读取，已回退到默认规则（作者可见修复提示）。 */
data class ChapterCover(val file: File?, val fallback: Boolean = false, val custom: Boolean = false)

/** 取某张有效图片的展示文件：优先 480px 缩略图，缩略图缺失时退回原图（Coil 会按控件尺寸降采样）。 */
fun pageThumbOrOriginal(pageFile: String?, imageStore: ImageStore): File? {
    if (pageFile.isNullOrEmpty()) return null
    val t = imageStore.thumbFile(pageFile)
    if (t.exists() && t.length() > 0) return t
    val p = imageStore.pageFile(pageFile)
    return if (p.exists() && p.length() > 0) p else null
}

/** 旧接口（v2.0.1 名称）：按倒数第二张图片文件名取缩略图文件。 */
fun chapterThumbFile(thumbPageFile: String?, imageStore: ImageStore): File? = pageThumbOrOriginal(thumbPageFile, imageStore)

/**
 * 2.1 章节封面规则（详情页目录、编辑页草稿预览共用）：
 *  - 自选模式（CUSTOM）：使用 chapters.chapterCoverFileName 指向的 covers/chapter_xxx.jpg；
 *    文件缺失或为空时回退到默认「倒数第二张」规则，并标记 fallback = true（作者界面提示修复/重新设置）；
 *  - 自动首张（AUTO_FIRST）：该话第一张有效图片；
 *  - 自动倒数第二张（AUTO_SECOND_LAST，默认）：该话倒数第二张有效图片（只有 1 张时即这唯一一张）。
 * 排序、替换、删除或恢复备份后，图片张数与顺序变化会在下次查询时自动按规则重新计算。
 */
fun chapterCoverFor(c: ChapterWithInfo, imageStore: ImageStore, autoPersonThumb: File? = null): ChapterCover {
    val mode = c.chapter.chapterCoverMode
    if (mode == ChapterCoverMode.CUSTOM) {
        val name = c.chapter.chapterCoverFileName
        if (!name.isNullOrEmpty()) {
            val f = imageStore.coverFile(name)
            if (f.exists() && f.length() > 0) return ChapterCover(f, fallback = false, custom = true)
        }
        // 自选文件缺失 / 坏图：回退 3.4 新默认（人物优先），没有人物缓存时再回退旧规则；
        // UI 仍以 fallback=true 保留作者修复提示
        if (autoPersonThumb != null && autoPersonThumb.exists() && autoPersonThumb.length() > 0) {
            return ChapterCover(autoPersonThumb, fallback = true)
        }
        return ChapterCover(pageThumbOrOriginal(c.thumbPageFile, imageStore), fallback = true)
    }
    if (mode == ChapterCoverMode.AUTO_FIRST) {
        return ChapterCover(pageThumbOrOriginal(c.firstPageFile, imageStore))
    }
    if (mode == ChapterCoverMode.AUTO_LEGACY_SECOND_LAST) {
        return ChapterCover(pageThumbOrOriginal(c.thumbPageFile, imageStore))
    }
    // 3.4 默认（AUTO_PERSON=0）：人物裁剪缓存命中时用 3:4 480×640 派生图，否则先显示旧规则「倒数第二张无裁剪」占位
    if (autoPersonThumb != null && autoPersonThumb.exists() && autoPersonThumb.length() > 0) {
        return ChapterCover(autoPersonThumb)
    }
    return ChapterCover(pageThumbOrOriginal(c.thumbPageFile, imageStore))
}

/**
 * 2.1 书架 / 继续阅读 / 阅读记录的进度文案：优先显示本话阅读百分比（退出时保存的那一次）；
 * 旧记录没有百分比（null）时回退显示「第 N / M 张」。
 */
fun progressLabel(chapterPercent: Float?, pageIndexHint: Int, pageCount: Int): String {
    if (chapterPercent != null) return "${(chapterPercent * 100f).roundToInt().coerceIn(0, 100)}%"
    return if (pageCount > 0) {
        "第 ${(pageIndexHint + 1).coerceIn(1, pageCount)} / $pageCount 张"
    } else {
        "第 ${pageIndexHint + 1} 张"
    }
}

fun coverFileFor(comic: ComicEntity?, firstPageFile: String?, imageStore: ImageStore): File? {
    if (comic == null) return null
    val cover = comic.coverFileName
    if (!cover.isNullOrEmpty()) {
        val f = imageStore.coverFile(cover)
        if (f.exists()) return f
    }
    if (!firstPageFile.isNullOrEmpty()) {
        val t = imageStore.thumbFile(firstPageFile)
        if (t.exists()) return t
        val p = imageStore.pageFile(firstPageFile)
        if (p.exists()) return p
    }
    return null
}