package com.mancang.shelf.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mancang.shelf.data.ComicEntity
import com.mancang.shelf.data.ContinueInfo
import com.mancang.shelf.data.ImageStore
import com.mancang.shelf.data.UserPreferences
import com.mancang.shelf.util.ProgressResolver
import java.io.File

/** 「继续阅读」卡片：首页「我的书架」与阅读记录共用。 */
@Composable
fun ContinueCard(ci: ContinueInfo, imageStore: ImageStore, modifier: Modifier = Modifier, onContinue: () -> Unit) {
    val coverFile = coverFileFor(
        ComicEntity(id = ci.progress.comicId, title = ci.comicTitle, coverFileName = ci.coverFileName),
        ci.firstPageFile,
        imageStore,
    )
    // 2.1：优先显示退出时保存的本话阅读百分比；旧记录没有百分比时回退「第 N / M 张」
    val progressText = progressLabel(ci.progress.chapterPercent, ci.progress.pageIndexHint, ci.pageCount)
    Card(
        modifier = modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).clickable(onClick = onContinue),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)),
    ) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            CoverImage(coverFile, Modifier.width(62.dp).aspectRatio(0.72f))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("继续阅读", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(2.dp))
                Text(
                    ci.comicTitle,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    "${ci.chapterTitle} · $progressText",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(8.dp))
            Button(onClick = onContinue, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)) {
                Text("继续")
                Spacer(Modifier.width(4.dp))
                Icon(Icons.Default.PlayArrow, null, Modifier.size(16.dp))
            }
        }
    }
}

/**
 * 详情页大图的回退顺序（2.0）：
 * 独立详情大图 → 书架封面 → 第一话的有效原图（原图优先，其次缩略图）→ null（默认占位图）。
 * 已有 1.0 漫画没有独立详情大图，会自动回退到原来的书架封面 / 首图，无需重新上传。
 */
fun detailHeroFileFor(comic: ComicEntity?, firstPageFile: String?, imageStore: ImageStore): File? {
    if (comic == null) return null
    val detail = comic.detailCoverFileName
    if (!detail.isNullOrEmpty()) {
        val f = imageStore.coverFile(detail)
        if (f.exists()) return f
    }
    val shelf = comic.coverFileName
    if (!shelf.isNullOrEmpty()) {
        val f = imageStore.coverFile(shelf)
        if (f.exists()) return f
    }
    if (!firstPageFile.isNullOrEmpty()) {
        val p = imageStore.pageFile(firstPageFile)
        if (p.exists()) return p
        val t = imageStore.thumbFile(firstPageFile)
        if (t.exists()) return t
    }
    return null
}

/** 阅读页背景色（阅读设置里的三种选择）。 */
fun readerBgColor(value: Int): Color = when (value) {
    UserPreferences.BG_DARK_GRAY -> Color(0xFF1C1C1E)
    UserPreferences.BG_WARM_WHITE -> Color(0xFFF2ECE1)
    else -> Color.Black
}

/** 阅读记录 / 继续阅读里的进度百分比（图内位置忽略，按第几张图算）。 */
@Composable
fun ProgressBadge(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier,
    )
}