package com.mancang.shelf

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.mancang.shelf.ui.ManCangRoot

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
        setContent {
            val req = openRequest
            ManCangRoot(
                openAfterImport = req,
                onOpenAfterImportConsumed = { openRequest = null },
            )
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