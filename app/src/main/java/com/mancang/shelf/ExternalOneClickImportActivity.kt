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
import com.mancang.shelf.data.ExternalBatchAppendContract
import com.mancang.shelf.data.ExternalImportContract
import com.mancang.shelf.data.ExternalOneClickImportContract
import com.mancang.shelf.data.ImportCommitResult
import com.mancang.shelf.ui.AppLockScreen
import com.mancang.shelf.ui.ExternalOneClickImportScreen
import com.mancang.shelf.ui.ExternalOneClickImportViewModel
import com.mancang.shelf.ui.OneClickImportViewModel
import com.mancang.shelf.ui.OneClickStage
import com.mancang.shelf.ui.theme.ManCangTheme

/**
 * 3.5 外部「ZIP 一键定位导入」接口 V3 入口：
 *  - 显式 ComponentName 或 action=com.mancang.shelf.action.ONE_CLICK_IMPORT_V3 启动；
 *  - 解析 Intent → 外部互斥 / 作者模式门禁 → 选择已有目标作品（BOOK_TITLE 唯一完全匹配自动选中）→
 *    复用一键定位页面（隐藏重新选择与改用批量追加，仅保留移除 / 导入）→ 用户确认后严格空位提交 →
 *    通过 Activity Result 回传 STATUS / CHAPTER_COUNT / IMAGE_COUNT / SKIPPED_CHAPTERS 等（与 V2 相同）；
 *  - 不破坏 V1 / V2：仍由各自 Activity 处理，三者共用外部导入互斥锁。
 */
class ExternalOneClickImportActivity : ComponentActivity() {
    private var resultSent = false
    private var lastDoneResult: ImportCommitResult? = null
    private var lastFailedMessage: String? = null
    private var oneClickVmRef: OneClickImportViewModel? = null
    private var coordRef: ExternalOneClickImportViewModel? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val container = (application as MancangApp).container
        val parse = ExternalOneClickImportContract.parseIntent(applicationContext, intent)
        val request = parse.request
        val parseErrorResult = if (request == null) {
            ExternalOneClickImportContract.failure(
                parse.errorStatus ?: ExternalImportContract.STATUS_INVALID_INPUT,
                parse.requestId,
                parse.errorMessage ?: "一键定位导入请求无效",
            )
        } else {
            null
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
                    // 应用锁开启且未解锁时不创建导入 ViewModel、不读取压缩包；返回来源按取消回执
                    AppLockScreen(
                        appLock = container.appLock,
                        onBack = {
                            deliverResult(ExternalOneClickImportContract.cancelled(request?.requestId), null)
                        },
                    )
                } else {
                    val oneClickFactory = remember {
                        object : ViewModelProvider.Factory {
                            @Suppress("UNCHECKED_CAST")
                            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                                OneClickImportViewModel(container.repo, container.importer) as T
                        }
                    }
                    val coordFactory = remember {
                        object : ViewModelProvider.Factory {
                            @Suppress("UNCHECKED_CAST")
                            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                                ExternalOneClickImportViewModel(
                                    appContext = applicationContext,
                                    repo = container.repo,
                                    prefs = container.prefs,
                                    request = request,
                                    parseError = parseErrorResult,
                                ) as T
                        }
                    }
                    val oneClickVm: OneClickImportViewModel = viewModel(key = "external_oneclick_import", factory = oneClickFactory)
                    val coord: ExternalOneClickImportViewModel = viewModel(key = "external_oneclick_coord", factory = coordFactory)
                    oneClickVmRef = oneClickVm
                    coordRef = coord

                    val stage = oneClickVm.stage
                    LaunchedEffect(stage) {
                        when (stage) {
                            is OneClickStage.Done -> {
                                lastDoneResult = stage.result
                                lastFailedMessage = null
                            }
                            is OneClickStage.Failed -> {
                                lastDoneResult = null
                                lastFailedMessage = stage.message
                            }
                            // 换目标后的重新扫描必须先清掉旧目标的结果/失败记录，避免返回时误回传旧结果。
                            is OneClickStage.Scanning, is OneClickStage.Preview, is OneClickStage.Working, is OneClickStage.Idle -> {
                                lastDoneResult = null
                                lastFailedMessage = null
                            }
                            is OneClickStage.SelectComic -> {}
                        }
                    }
                    val coordResult = coord.finishResult
                    LaunchedEffect(coordResult) {
                        val r = coordResult ?: return@LaunchedEffect
                        coord.onResultConsumed()
                        deliverResult(r, null)
                    }

                    val onPreviewBack: () -> Unit = {
                        val done = lastDoneResult
                        val result = when {
                            done != null -> resultFromDone(done, request?.requestId)
                            lastFailedMessage != null -> {
                                val msg = lastFailedMessage.orEmpty()
                                ExternalOneClickImportContract.failure(
                                    statusForMessage(msg, ExternalImportContract.STATUS_FAILED),
                                    request?.requestId,
                                    msg,
                                )
                            }
                            else -> ExternalOneClickImportContract.cancelled(request?.requestId)
                        }
                        coord.releaseLock()
                        deliverResult(result, null)
                    }
                    val onPreviewOpenComic: (Long) -> Unit = { comicId ->
                        val done = lastDoneResult
                        val result = if (done != null) {
                            resultFromDone(done, request?.requestId)
                        } else {
                            ExternalOneClickImportContract.cancelled(request?.requestId)
                        }
                        coord.releaseLock()
                        deliverResult(result, comicId)
                    }

                    ExternalOneClickImportScreen(
                        coord = coord,
                        oneClickVm = oneClickVm,
                        repo = container.repo,
                        imageStore = container.imageStore,
                        request = request,
                        onPreviewBack = onPreviewBack,
                        onPreviewOpenComic = onPreviewOpenComic,
                    )
                }
            }
        }
    }

    private fun resultFromDone(done: ImportCommitResult, requestId: String?): ExternalBatchAppendContract.BatchAppendResult = when {
        done.newChapters > 0 -> ExternalOneClickImportContract.imported(
            chapterCount = done.newChapters,
            imageCount = done.newPages,
            skippedChapterCount = done.skippedDuplicates,
            requestId = requestId,
        )
        done.skippedDuplicates > 0 -> ExternalOneClickImportContract.duplicate(done.skippedDuplicates, requestId)
        else -> ExternalOneClickImportContract.failure(ExternalImportContract.STATUS_FAILED, requestId, "没有新增章节")
    }

    private fun statusForMessage(message: String, fallback: String): String = when {
        message.contains("存储空间不足") || message.contains("空间不足") ->
            ExternalImportContract.STATUS_INSUFFICIENT_SPACE
        message.contains("Permission Denial", ignoreCase = true) ||
            message.contains("SecurityException", ignoreCase = true) ||
            message.contains("权限") -> ExternalImportContract.STATUS_PERMISSION_DENIED
        else -> fallback
    }

    private fun deliverResult(result: ExternalBatchAppendContract.BatchAppendResult, openComicId: Long?) {
        if (resultSent) return
        resultSent = true
        coordRef?.releaseLock()
        setResult(result.resultCode, result.toIntent())
        if (openComicId != null && openComicId > 0L) {
            startActivity(
                Intent(this@ExternalOneClickImportActivity, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    putExtra(MainActivity.EXTRA_OPEN_COMIC_ID, openComicId)
                },
            )
        }
        finish()
    }

    override fun onDestroy() {
        if (isFinishing) {
            when (oneClickVmRef?.stage) {
                is OneClickStage.Scanning, is OneClickStage.Preview -> oneClickVmRef?.discardAndIdle()
                else -> {}
            }
            coordRef?.releaseLock()
        }
        super.onDestroy()
    }
}