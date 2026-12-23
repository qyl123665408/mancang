package com.mancang.shelf

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mancang.shelf.ui.AppLockScreen
import com.mancang.shelf.ui.ManCangRoot
import com.mancang.shelf.ui.theme.ManCangTheme

class MainActivity : ComponentActivity() {
    companion object {
        const val EXTRA_OPEN_COMIC_ID = "com.mancang.shelf.extra.OPEN_COMIC_ID"
        const val EXTRA_OPEN_CHAPTER_ID = "com.mancang.shelf.extra.OPEN_CHAPTER_ID"
    }

    private var openRequest by mutableStateOf<Pair<Long, Long>?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        readOpenExtras(intent)
        val container = (application as MancangApp).container
        setContent {
            val themeMode by container.prefs.themeMode.collectAsStateWithLifecycle()
            val darkTheme = when (themeMode) {
                1 -> false
                2 -> true
                else -> isSystemInDarkTheme()
            }
            val locked by container.appLock.locked.collectAsStateWithLifecycle()
            ManCangTheme(darkTheme = darkTheme) {
                if (locked) {
                    // 3.3：应用锁锁定页；按返回键只把任务退到后台，不清除锁定状态
                    AppLockScreen(appLock = container.appLock, onBack = { moveTaskToBack(true) })
                } else {
                    val req = openRequest
                    ManCangRoot(
                        openAfterImport = req,
                        onOpenAfterImportConsumed = { openRequest = null },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readOpenExtras(intent)
    }

    private fun readOpenExtras(intent: Intent?) {
        val comicId = intent?.getLongExtra(EXTRA_OPEN_COMIC_ID, -1L) ?: -1L
        if (comicId > 0L) {
            val chapterId = intent?.getLongExtra(EXTRA_OPEN_CHAPTER_ID, -1L) ?: -1L
            openRequest = comicId to chapterId
        }
    }
}