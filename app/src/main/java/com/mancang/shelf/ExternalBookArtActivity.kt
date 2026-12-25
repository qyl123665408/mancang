package com.mancang.shelf

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mancang.shelf.data.ExternalBookArtContract
import com.mancang.shelf.data.ExternalImportContract
import com.mancang.shelf.ui.AppLockScreen
import com.mancang.shelf.ui.ExternalBookArtScreen
import com.mancang.shelf.ui.ExternalBookArtViewModel
import com.mancang.shelf.ui.theme.ManCangTheme

/**
 * v3.52 外部「设置封面 / 详情图 / 章节缩略图」接口 V4 入口：
 *  - 显式 ComponentName = com.mancang.shelf / com.mancang.shelf.ExternalBookArtActivity，
 *    或 action = com.mancang.shelf.action.SET_BOOK_ART_V4 + setPackage("com.mancang.shelf")；
 *  - 只操作已有作品，不删除、不重导；应用锁 / 作者模式门禁 / 外部导入互斥锁与 V1~V3 共用；
 *  - 用户确认后通过 Activity Result 回传 STATUS / COVER_UPDATED / DETAIL_UPDATED / CHAPTER_COVER_COUNT / REQUEST_ID / MESSAGE。
 */
class ExternalBookArtActivity : ComponentActivity() {
    private var delivered = false
    private var vmRef: ExternalBookArtViewModel? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val container = (application as MancangApp).container
        val parse = ExternalBookArtContract.parseIntent(applicationContext, intent)
        val request = parse.request
        if (request == null) {
            val bad = ExternalBookArtContract.failure(
                parse.errorStatus ?: ExternalImportContract.STATUS_INVALID_INPUT,
                parse.requestId,
                parse.errorMessage ?: "设置封面 / 详情图请求无效",
            )
            deliver(bad)
            return
        }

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
                    AppLockScreen(
                        appLock = container.appLock,
                        onBack = { deliver(ExternalBookArtContract.cancelled(request.requestId)) },
                    )
                } else {
                    val factory = remember {
                        object : ViewModelProvider.Factory {
                            @Suppress("UNCHECKED_CAST")
                            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                                ExternalBookArtViewModel(
                                    appContext = applicationContext,
                                    repo = container.repo,
                                    prefs = container.prefs,
                                    request = request,
                                ) as T
                        }
                    }
                    val vm: ExternalBookArtViewModel = viewModel(key = "external_book_art", factory = factory)
                    vmRef = vm
                    val finish = vm.finishResult
                    LaunchedEffect(finish) {
                        val r = finish ?: return@LaunchedEffect
                        deliver(r)
                    }
                    ExternalBookArtScreen(vm = vm, imageStore = container.imageStore)
                }
            }
        }
    }

    private fun deliver(result: ExternalBookArtContract.BookArtResult) {
        if (delivered) return
        delivered = true
        vmRef?.releaseLock()
        setResult(result.resultCode, result.toIntent())
        finish()
    }

    override fun onDestroy() {
        if (isFinishing) vmRef?.releaseLock()
        super.onDestroy()
    }
}