package com.mancang.shelf.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mancang.shelf.data.AppLockManager
import com.mancang.shelf.util.AppLockHasher

/**
 * 3.3 应用锁设置页：
 *  - 未开启：输入两次 4～8 位数字密码开启；
 *  - 已开启：验证当前密码后修改密码或关闭应用锁；
 *  - 说明锁定时机：从最近任务划掉（清后台）或进程重建后再次打开需要密码；仅按 Home 切后台不锁定。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppLockSettingsScreen(
    appLock: AppLockManager,
    onBack: () -> Unit,
) {
    val enabled by appLock.enabled.collectAsStateWithLifecycle()
    var current by remember { mutableStateOf("") }
    var newPw by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    fun clearAll() { current = ""; newPw = ""; confirm = "" }
    fun digits(raw: String) = raw.filter { it.isDigit() }.take(AppLockHasher.MAX_LENGTH)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("应用锁", fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))) {
                Column(Modifier.fillMaxWidth().padding(14.dp)) {
                    Text(
                        if (enabled) "应用锁已开启" else "应用锁未开启",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "开启后：在最近任务里划掉「漫藏」（清后台）或应用进程被系统回收后，再次打开必须先输入 4～8 位数字密码。只按 Home 键切到后台再回来不会锁定。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "密码只以加盐哈希保存在本机，不会随备份导出；请牢记密码，忘记后无法找回。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (!enabled) {
                Text("开启应用锁", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp))
                OutlinedTextField(
                    value = newPw,
                    onValueChange = { newPw = digits(it); error = null; message = null },
                    label = { Text("设置新密码（4～8 位数字）") },
                    singleLine = true,
                    isError = error != null && !AppLockHasher.isValidPassword(newPw),
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = confirm,
                    onValueChange = { confirm = digits(it); error = null; message = null },
                    label = { Text("再次输入密码") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    onClick = {
                        when {
                            !AppLockHasher.isValidPassword(newPw) -> { message = null; error = "密码需为 4～8 位数字" }
                            newPw != confirm -> { message = null; error = "两次输入的密码不一致，请重新输入" }
                            appLock.enable(newPw) -> {
                                clearAll(); error = null; message = "应用锁已开启：从最近任务划掉漫藏后再打开，需要输入刚才设置的密码"
                            }
                            else -> { message = null; error = "保存应用锁失败，请重试" }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                ) { Text("开启应用锁") }
            } else {
                Text("修改密码", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp))
                OutlinedTextField(
                    value = current,
                    onValueChange = { current = digits(it); error = null; message = null },
                    label = { Text("当前密码") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = newPw,
                    onValueChange = { newPw = digits(it); error = null; message = null },
                    label = { Text("新密码（4～8 位数字）") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = confirm,
                    onValueChange = { confirm = digits(it); error = null; message = null },
                    label = { Text("再次输入新密码") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    onClick = {
                        when {
                            current.isEmpty() -> { message = null; error = "请输入当前密码" }
                            !AppLockHasher.isValidPassword(newPw) -> { message = null; error = "新密码需为 4～8 位数字" }
                            newPw != confirm -> { message = null; error = "两次输入的新密码不一致，请重新输入" }
                            appLock.changePassword(current, newPw) -> {
                                clearAll(); error = null; message = "密码已修改，下次锁定后请使用新密码"
                            }
                            else -> { message = null; error = "当前密码不正确，密码未修改" }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("修改密码") }

                HorizontalDivider(Modifier.padding(vertical = 6.dp))
                Text("关闭应用锁", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(
                    "关闭前需要在上面的「当前密码」里填写正确的密码。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(
                    onClick = {
                        when {
                            current.isEmpty() -> { message = null; error = "关闭应用锁需要先输入当前密码" }
                            appLock.disable(current) -> {
                                clearAll(); error = null; message = "应用锁已关闭，打开应用不再需要密码"
                            }
                            else -> { message = null; error = "当前密码不正确，无法关闭应用锁" }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("验证当前密码并关闭应用锁") }
            }

            error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
            message?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
            Spacer(Modifier.height(20.dp))
        }
    }
}