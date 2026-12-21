package com.mancang.shelf.ui

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.mancang.shelf.ui.theme.ManCangTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 应用内的页面。使用轻量的返回栈管理，不依赖第三方导航库。 */
sealed interface Screen {
    data object Shelf : Screen
    data class Detail(val comicId: Long) : Screen
    data class Editor(val chapterId: Long) : Screen
    data class EditPreview(val chapterId: Long) : Screen
    data class Reader(val comicId: Long, val chapterId: Long) : Screen
    data object Trash : Screen
    data object Settings : Screen
}

@Composable
fun ManCangRoot() {
    val container = currentContainer()
    val repo = container.repo
    val imageStore = container.imageStore
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("settings", Context.MODE_PRIVATE) }
    var themeMode by remember { mutableIntStateOf(prefs.getInt("theme_mode", 0)) }
    val darkTheme = when (themeMode) {
        1 -> false
        2 -> true
        else -> isSystemInDarkTheme()
    }

    // 图片管理页的 ViewModel 在根部创建，编辑页与整话预览共用同一份草稿状态
    val editorVm: EditorViewModel = viewModel(
        key = "chapter_editor",
        factory = viewModelFactory { initializer { EditorViewModel(repo) } },
    )

    // 启动时自动清理回收站里超过 30 天的内容
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { runCatching { repo.purgeExpired() } }
    }

    ManCangTheme(darkTheme = darkTheme) {
        val stack = remember { mutableStateListOf<Screen>(Screen.Shelf) }
        fun push(screen: Screen) {
            stack.add(screen)
        }
        fun pop() {
            if (stack.size > 1) stack.removeAt(stack.lastIndex)
        }
        BackHandler(enabled = stack.size > 1) { pop() }

        when (val current = stack.last()) {
            Screen.Shelf -> ShelfScreen(
                repo = repo,
                imageStore = imageStore,
                onOpenComic = { push(Screen.Detail(it)) },
                onOpenSettings = { push(Screen.Settings) },
                onOpenReader = { comicId, chapterId, _ -> push(Screen.Reader(comicId, chapterId)) },
            )

            is Screen.Detail -> DetailScreen(
                comicId = current.comicId,
                repo = repo,
                imageStore = imageStore,
                backup = container.backup,
                onBack = { pop() },
                onOpenChapter = { push(Screen.Editor(it)) },
                onOpenReader = { chapterId -> push(Screen.Reader(current.comicId, chapterId)) },
            )

            is Screen.Editor -> PageEditScreen(
                chapterId = current.chapterId,
                vm = editorVm,
                imageStore = imageStore,
                onBack = { pop() },
                onPreview = { push(Screen.EditPreview(current.chapterId)) },
            )

            is Screen.EditPreview -> EditPreviewScreen(
                vm = editorVm,
                imageStore = imageStore,
                onBack = { pop() },
            )

            is Screen.Reader -> ReaderScreen(
                comicId = current.comicId,
                initialChapterId = current.chapterId,
                repo = repo,
                onBack = { pop() },
            )

            Screen.Trash -> TrashScreen(repo = repo, onBack = { pop() })

            Screen.Settings -> SettingsScreen(
                repo = repo,
                backup = container.backup,
                themeMode = themeMode,
                onThemeChange = { mode ->
                    prefs.edit().putInt("theme_mode", mode).apply()
                    themeMode = mode
                },
                onOpenTrash = { push(Screen.Trash) },
                onBack = { pop() },
            )
        }
    }
}