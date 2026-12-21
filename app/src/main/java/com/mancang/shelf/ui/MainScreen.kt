package com.mancang.shelf.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mancang.shelf.data.AppMode
import com.mancang.shelf.data.ImageStore
import com.mancang.shelf.data.LibraryRepository
import com.mancang.shelf.data.UserPreferences

/**
 * 主界面：底部三栏导航「全部漫画 / 我的书架 / 我的」。
 * 在「我的」切到作者模式后，全部漫画与详情页会自动出现作者入口（新建、拖动排序、编辑等）。
 * 当前栏（tab）与书架排序方式由外层 ManCangRoot 提升保存：进入详情 / 阅读 / 设置再返回时仍停留在原来的栏。
 */
@Composable
fun MainScreen(
    repo: LibraryRepository,
    imageStore: ImageStore,
    prefs: UserPreferences,
    tab: Int,
    onTabChange: (Int) -> Unit,
    shelfSort: Int,
    onShelfSortChange: (Int) -> Unit,
    onOpenComic: (Long) -> Unit,
    onCreateComic: () -> Unit,
    onOpenReader: (comicId: Long, chapterId: Long) -> Unit,
    onOpenReadingSettings: () -> Unit,
    onOpenDataManage: () -> Unit,
    onOpenAbout: () -> Unit,
) {
    val mode by prefs.mode.collectAsStateWithLifecycle()
    val isAuthor = mode == AppMode.AUTHOR

    // 非首页时按系统返回键先回到「全部漫画」，首页再按才退出应用
    BackHandler(enabled = tab != 0) { onTabChange(0) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = tab == 0,
                    onClick = { onTabChange(0) },
                    icon = { Icon(Icons.Default.Home, contentDescription = null) },
                    label = { Text("全部漫画") },
                )
                NavigationBarItem(
                    selected = tab == 1,
                    onClick = { onTabChange(1) },
                    icon = { Icon(Icons.Default.Favorite, contentDescription = null) },
                    label = { Text("我的书架") },
                )
                NavigationBarItem(
                    selected = tab == 2,
                    onClick = { onTabChange(2) },
                    icon = { Icon(Icons.Default.Person, contentDescription = null) },
                    label = { Text("我的") },
                )
            }
        },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when (tab) {
                0 -> AllComicsScreen(
                    repo = repo,
                    imageStore = imageStore,
                    isAuthor = isAuthor,
                    onOpenComic = onOpenComic,
                    onCreateComic = onCreateComic,
                )
                1 -> MyShelfScreen(
                    repo = repo,
                    imageStore = imageStore,
                    sortMode = shelfSort,
                    onSortModeChange = onShelfSortChange,
                    onOpenComic = onOpenComic,
                    onOpenReader = onOpenReader,
                    onBrowseAll = { onTabChange(0) },
                )
                else -> ProfileScreen(
                    repo = repo,
                    imageStore = imageStore,
                    prefs = prefs,
                    isAuthor = isAuthor,
                    onOpenReadingSettings = onOpenReadingSettings,
                    onOpenDataManage = onOpenDataManage,
                    onOpenAbout = onOpenAbout,
                    onOpenReader = onOpenReader,
                )
            }
        }
    }
}