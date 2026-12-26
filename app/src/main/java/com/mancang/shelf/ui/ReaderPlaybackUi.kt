package com.mancang.shelf.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.mancang.shelf.util.ReaderAutoScroll
import kotlin.math.roundToInt

/**
 * 3.5：自动播放速度设置对话框——可拖动滑杆、输入 1～1000 的任意整数（最高 1000 dp/s）或选择快捷预设。
 * 3.53 起单话阅读与全集阅读共用同一份速度偏好与同一个对话框。
 */
@Composable
internal fun SpeedDialog(
    current: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit,
) {
    var text by remember(current) { mutableStateOf(current.toString()) }
    val parsed = text.trim().toIntOrNull()
    val valid = parsed != null && parsed in ReaderAutoScroll.MIN_SPEED_DP_PER_SEC..ReaderAutoScroll.MAX_SPEED_DP_PER_SEC
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("播放速度") },
        text = {
            Column(Modifier.fillMaxWidth()) {
                Text(
                    "可自定义 ${ReaderAutoScroll.MIN_SPEED_DP_PER_SEC}～${ReaderAutoScroll.MAX_SPEED_DP_PER_SEC} dp/s（最高 1000），数值越大滚动越快。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { raw -> text = raw.filter { it.isDigit() }.take(4) },
                    label = { Text("速度（dp/s）") },
                    singleLine = true,
                    isError = !valid,
                    supportingText = {
                        Text(if (valid) "当前设置：$parsed dp/s" else "请输入 1～1000 的整数")
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                Slider(
                    value = (parsed?.takeIf { valid } ?: current).toFloat().coerceIn(
                        ReaderAutoScroll.MIN_SPEED_DP_PER_SEC.toFloat(),
                        ReaderAutoScroll.MAX_SPEED_DP_PER_SEC.toFloat(),
                    ),
                    onValueChange = { v -> text = v.roundToInt().coerceIn(ReaderAutoScroll.MIN_SPEED_DP_PER_SEC, ReaderAutoScroll.MAX_SPEED_DP_PER_SEC).toString() },
                    valueRange = ReaderAutoScroll.MIN_SPEED_DP_PER_SEC.toFloat()..ReaderAutoScroll.MAX_SPEED_DP_PER_SEC.toFloat(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(4.dp))
                Text("快捷预设", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(4.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(ReaderAutoScroll.PRESET_SPEEDS) { preset ->
                        val selected = valid && parsed == preset
                        OutlinedButton(
                            onClick = { text = preset.toString() },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                        ) {
                            Text("$preset" + if (selected) " ✓" else "", maxLines = 1)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { parsed?.takeIf { valid }?.let { onConfirm(it) } },
                enabled = valid,
            ) { Text("确定") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}