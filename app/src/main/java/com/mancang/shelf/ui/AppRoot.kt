package com.mancang.shelf.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.mancang.shelf.data.AppMode
import com.mancang.shelf.ui.theme.ManCangTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 应用内的页面。使用轻量的返回栈管理，不依赖第三方导航库。 */
sealed interface Screen {
    /** 主界面：底部三栏「全部漫画 / 我的书架 / 我的」 */
    data object Main : Screen
    data class Detail(val comicId: Long) : Screen
    data class Editor(val chapterId: Long) : Screen
    data class EditPreview(val chapterId: Long) : Screen
    data class Reader(val comicId: Long, val chapterId: Long) : Screen
    data object Trash : Screen
    data object DataManage : Screen
    data object ReadingSettings : Screen
    data object AboutUpdate : Screen

    /** 作者编辑页：comicId = null 表示新建漫画 */
    data class ComicEditor(val comicId: Long? = null) : Screen
}

/**
 * 只有作者模式才能进入的页面（界面层导航拦截；业务层还有 requireAuthor 守卫）。
 * 注意：「数据管理」不在此列 —— 读者模式可以打开它，但页面只显示「读者模式下不可用」的锁定说明，
 * 不展示备份 / 恢复 / 回收站 / 清理入口（备份与仓库层同样有作者守卫）。
 */
private fun Screen.authorOnly(): Boolean = when (this) {
    is Screen.Editor, is Screen.EditPreview, is Screen.ComicEditor, Screen.Trash -> true
    else -> false
}

@Composable
fun ManCangRoot() {
    val container = currentContainer()
    val repo = container.repo
    val imageStore = container.imageStore
    val prefs = container.prefs
    val backup = container.backup
    val updateManager = container.updateManager
    val context = LocalContext.current

    val themeMode by prefs.themeMode.collectAsStateWithLifecycle()
    val mode by prefs.mode.collectAsStateWithLifecycle()
    val isAuthor = mode == AppMode.AUTHOR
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

    // 底部导航当前栏与书架排序方式提升到根部保存：进入详情 / 阅读 / 设置再返回时不会跳回第一栏
    var mainTab by rememberSaveable { mutableIntStateOf(0) }
    var shelfSort by rememberSaveable { mutableIntStateOf(ShelfSort.RECENT) }

    // 启动时自动清理回收站里超过 30 天的内容；开启了自动检查更新时按 24 小时间隔检查一次
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { runCatching { repo.purgeExpired() } }
        runCatching { updateManager.maybeAutoCheck() }
    }

    ManCangTheme(darkTheme = darkTheme) {
        val stack = remember { mutableStateListOf<Screen>(Screen.Main) }
        fun push(screen: Screen) {
            // 界面 / 导航层限制：读者模式不能进入作者编辑、备份恢复与回收站页面
            if (screen.authorOnly() && !isAuthor) return
            stack.add(screen)
        }
        fun pop() {
            if (stack.size > 1) stack.removeAt(stack.lastIndex)
        }
        // 如果模式被切回读者，自动退出所有仅作者可用的页面（双重保险）
        LaunchedEffect(isAuthor) {
            if (!isAuthor) {
                while (stack.size > 1 && stack.last().authorOnly()) stack.removeAt(stack.lastIndex)
            }
        }
        BackHandler(enabled = stack.size > 1) { pop() }

        when (val current = stack.last()) {
            Screen.Main -> MainScreen(
                repo = repo,
                imageStore = imageStore,
                prefs = prefs,
                tab = mainTab,
                onTabChange = { mainTab = it },
                shelfSort = shelfSort,
                onShelfSortChange = { shelfSort = it },
                onOpenComic = { push(Screen.Detail(it)) },
                onCreateComic = { push(Screen.ComicEditor(null)) },
                onOpenReader = { comicId, chapterId -> push(Screen.Reader(comicId, chapterId)) },
                onOpenReadingSettings = { push(Screen.ReadingSettings) },
                onOpenDataManage = { push(Screen.DataManage) },
                onOpenAbout = { push(Screen.AboutUpdate) },
            )

            is Screen.Detail -> DetailScreen(
                comicId = current.comicId,
                repo = repo,
                imageStore = imageStore,
                backup = backup,
                isAuthor = isAuthor,
                onBack = { pop() },
                onOpenReader = { comicId, chapterId -> push(Screen.Reader(comicId, chapterId)) },
                onOpenChapter = { push(Screen.Editor(it)) },
                onEditComic = { push(Screen.ComicEditor(it)) },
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

            Screen.DataManage -> DataManageScreen(
                repo = repo,
                backup = backup,
                isAuthor = isAuthor,
                onOpenTrash = { push(Screen.Trash) },
                onBack = { pop() },
            )

            Screen.ReadingSettings -> ReadingSettingsScreen(prefs = prefs, onBack = { pop() })

            Screen.AboutUpdate -> AboutUpdateScreen(prefs = prefs, updateManager = updateManager, onBack = { pop() })

            is Screen.ComicEditor -> ComicEditorScreen(
                comicId = current.comicId,
                repo = repo,
                imageStore = imageStore,
                onBack = { pop() },
                onSaved = { id -> onComicEditSaved(stack, current.comicId, id, ::pop, ::push) },
            )
        }
    }
}

/**
 * 作者编辑页保存成功后的页面衔接：
 *  - 编辑已有漫画且上一页就是它的详情页：直接退回详情页（详情页通过 Flow 自动刷新）；
 *  - 新建漫画，或从其它位置进入编辑：退掉编辑页并打开该漫画的详情页。
 */
private fun onComicEditSaved(
    stack: SnapshotStateList<Screen>,
    editedComicId: Long?,
    savedId: Long,
    pop: () -> Unit,
    push: (Screen) -> Unit,
) {
    pop()
    val below = stack.lastOrNull()
    val staysOnDetail = editedComicId != null && below is Screen.Detail && below.comicId == savedId
    if (!staysOnDetail) {
        if (below is Screen.Detail && below.comicId == savedId) return
        push(Screen.Detail(savedId))
    }
}