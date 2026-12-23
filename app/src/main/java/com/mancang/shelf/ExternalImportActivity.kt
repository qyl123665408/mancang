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
import com.mancang.shelf.data.ExternalImportContract
import com.mancang.shelf.ui.AppLockScreen
import com.mancang.shelf.ui.ExternalImportScreen
import com.mancang.shelf.ui.ExternalImportViewModel
import com.mancang.shelf.ui.ImportSuccessSummary
import com.mancang.shelf.ui.theme.ManCangTheme

/**
 * 3.0 外部单话导入 Activity：系统分享（散图 / 单话 ZIP / CBZ）、打开方式、专用接口 IMPORT_CHAPTER_V1
 * 都从标准启动实例进入本页；普通分享与 V1 共用确认页与保存逻辑。
 */
class ExternalImportActivity : ComponentActivity() {
    private var pendingOpenAfterFinish: ImportSuccessSummary? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val container = (application as MancangApp).container
        val parse = ExternalImportContract.parseIntent(applicationContext, intent)
        val fromV1 = intent?.action == ExternalImportContract.ACTION_IMPORT_V1
        // 解析成功时 requestId 保存在 request 内；解析失败时在 ParseResult.requestId；锁屏取消时都要原样回传
        val parsedRequestId = parse.request?.requestId ?: parse.requestId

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
                    // 3.3：开启应用锁后必须先解锁，未解锁时不创建导入 ViewModel、不读取待导入文件；
                    // 返回来源时按取消处理（V1 回传 cancelled 协议结果）
                    AppLockScreen(
                        appLock = container.appLock,
                        onBack = {
                            if (fromV1) {
                                setResult(android.app.Activity.RESULT_CANCELED, ExternalImportContract.cancelled(parsedRequestId).toIntent())
                            } else {
                                setResult(android.app.Activity.RESULT_CANCELED)
                            }
                            finish()
                        },
                    )
                } else {
                    val factory = remember {
                        object : ViewModelProvider.Factory {
                            @Suppress("UNCHECKED_CAST")
                            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                                ExternalImportViewModel(
                                    appContext = applicationContext,
                                    repo = container.repo,
                                    prefs = container.prefs,
                                    request = parse.request,
                                    parseErrorStatus = parse.errorStatus,
                                    parseErrorMessage = parse.errorMessage,
                                    parseRequestId = parse.requestId,
                                    parseFromV1 = fromV1,
                                    acquireExternalLock = true,
                                ) as T
                        }
                    }
                    val vm: ExternalImportViewModel = viewModel(factory = factory)
                    val finish = vm.finishRequest
                    LaunchedEffect(finish) {
                        val r = finish ?: return@LaunchedEffect
                        vm.onResultConsumed()
                        setResult(r.resultCode, r.toIntent())
                        val open = pendingOpenAfterFinish
                        pendingOpenAfterFinish = null
                        if (open != null) {
                            startActivity(
                                Intent(this@ExternalImportActivity, MainActivity::class.java).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                                    putExtra(MainActivity.EXTRA_OPEN_COMIC_ID, open.comicId)
                                    putExtra(MainActivity.EXTRA_OPEN_CHAPTER_ID, open.chapterId)
                                }
                            )
                        }
                        finish()
                    }
                    ExternalImportScreen(
                        vm = vm,
                        imageStore = container.imageStore,
                        prefs = container.prefs,
                        isInternal = false,
                        onViewComic = { summary ->
                            pendingOpenAfterFinish = summary
                            vm.finishSuccess()
                        },
                        onFinishSuccess = { vm.finishSuccess() },
                    )
                }
            }
        }
    }
}