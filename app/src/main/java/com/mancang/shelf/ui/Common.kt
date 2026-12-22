package com.mancang.shelf.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.mancang.shelf.AppContainer
import com.mancang.shelf.MancangApp
import com.mancang.shelf.data.ComicCard
import com.mancang.shelf.data.ComicEntity
import com.mancang.shelf.data.ImageStore
import java.io.File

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

/** 封面图：优先自定义封面，其次第一话第一张图的缩略图。 */
@Composable
fun CoverImage(
    file: File?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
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

fun coverFileFor(card: ComicCard, imageStore: ImageStore): File? =
    coverFileFor(card.comic, card.firstPageFile, imageStore)

/**
 * 章节列表缩略图文件：传章节的 [ChapterWithInfo.thumbPageFile]（该话倒数第二张有效图片）。
 * 优先用导入时生成的 480px 缩略图；缩略图缺失时退回原图（Coil 会按控件尺寸降采样）。
 */
fun chapterThumbFile(thumbPageFile: String?, imageStore: ImageStore): File? {
    if (thumbPageFile.isNullOrEmpty()) return null
    val t = imageStore.thumbFile(thumbPageFile)
    if (t.exists()) return t
    val p = imageStore.pageFile(thumbPageFile)
    return if (p.exists()) p else null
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