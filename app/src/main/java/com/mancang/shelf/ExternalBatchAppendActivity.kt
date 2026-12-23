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
import com.mancang.shelf.data.ImportCommitResult
import com.mancang.shelf.ui.AppLockScreen
import com.mancang.shelf.ui.ExternalBatchAppendScreen
import com.mancang.shelf.ui.ExternalBatchAppendViewModel
import com.mancang.shelf.ui.ImportViewModel
import com.mancang.shelf.ui.theme.ManCangTheme

/**
 * 3.2 外部「批量追加章节」接口 V2 入口：
 *  - 显式 ComponentName 或 action=com.mancang.shelf.action.APPEND_CHAPTERS_V2 启动；
 *  - 解析 Intent → 外部互斥 / 作者模式门禁 → 选择已有目标作品 → 复用批量追加预览（可改名、排序、查重）→
 *    单事务提交 → 通过 Activity Result 回传 STATUS / CHAPTER_COUNT / IMAGE_COUNT / SKIPPED_CHAPTERS 等；
 *  - 不破坏 V1 单章导入：V1 仍由 ExternalImportActivity 处理，两者共用外部导入互斥锁。
 */
class ExternalBatchAppendActivity : ComponentActivity() {
    private var resultSent = false
    private var lastDoneResult: ImportCommitResult? = null
    private var lastScanFatal: String? = null
    private var lastFailedMessage: String? = null
    private var importVmRef: ImportViewModel? = null
    private var coordRef: ExternalBatchAppendViewModel? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val container = (application as MancangApp).container
        val parse = ExternalBatchAppendContract.parseIntent(applicationContext, intent)
        val request = parse.request
        val parseErrorResult = if (request == null) {
            ExternalBatchAppendContract.failure(
                parse.errorStatus ?: ExternalImportContract.STATUS_INVALID_INPUT,
                parse.requestId,
                parse.errorMessage ?: "批量追加请求无效",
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
                    // 3.3：开启应用锁后必须先解锁，未解锁时不创建导入 ViewModel、不读取压缩包；返回来源按取消回执
                    AppLockScreen(
                        appLock = container.appLock,
                        onBack = {
                            deliverResult(ExternalBatchAppendContract.cancelled(request?.requestId), null)
                        },
                    )
                } else {
                    val importFactory = remember {
                        object : ViewModelProvider.Factory {
                            @Suppress("UNCHECKED_CAST")
                            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                                ImportViewModel(container.repo, container.importer) as T
                        }
                    }
                    val coordFactory = remember {
                        object : ViewModelProvider.Factory {
                            @Suppress("UNCHECKED_CAST")
                            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                                ExternalBatchAppendViewModel(
                                    appContext = applicationContext,
                                    repo = container.repo,
                                    prefs = container.prefs,
                                    request = request,
                                    parseError = parseErrorResult,
                                ) as T
                        }
                    }
                    val importVm: ImportViewModel = viewModel(key = "external_batch_import", factory = importFactory)
                    val coord: ExternalBatchAppendViewModel = viewModel(key = "external_batch_coord", factory = coordFactory)
                    importVmRef = importVm
                    coordRef = coord

                    val stage = importVm.stage
                    LaunchedEffect(stage) {
                        when (stage) {
                            is ImportViewModel.Stage.Done -> {
                                lastDoneResult = stage.result
                                lastFailedMessage = null
                                lastScanFatal = null
                            }
                            is ImportViewModel.Stage.Preview -> {
                                lastDoneResult = null
                                lastFailedMessage = null
                                lastScanFatal = stage.scan.fatal ?: if (stage.scan.isMancangBackup) {
                                    "压缩包里是漫藏备份文件，不是可用于追加章节的漫画压缩包"
                                } else {
                                    null
                                }
                            }
                            is ImportViewModel.Stage.Failed -> {
                                lastDoneResult = null
                                lastScanFatal = null
                                lastFailedMessage = stage.message
                            }
                            // 换目标后的重新扫描必须先清掉旧目标的结果/失败记录，避免返回时误回传旧结果。
                            is ImportViewModel.Stage.Scanning, is ImportViewModel.Stage.Working, is ImportViewModel.Stage.Idle -> {
                                lastDoneResult = null
                                lastScanFatal = null
                                lastFailedMessage = null
                            }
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
                                ExternalBatchAppendContract.failure(
                                    statusForMessage(msg, ExternalImportContract.STATUS_FAILED),
                                    request?.requestId,
                                    msg,
                                )
                            }
                            lastScanFatal != null -> {
                                val msg = lastScanFatal.orEmpty()
                                ExternalBatchAppendContract.failure(
                                    statusForMessage(msg, ExternalImportContract.STATUS_INVALID_INPUT),
                                    request?.requestId,
                                    msg,
                                )
                            }
                            else -> ExternalBatchAppendContract.cancelled(request?.requestId)
                        }
                        coord.releaseLock()
                        deliverResult(result, null)
                    }
                    val onPreviewOpenComic: (Long) -> Unit = { comicId ->
                        val done = lastDoneResult
                        val result = if (done != null) {
                            resultFromDone(done, request?.requestId)
                        } else {
                            ExternalBatchAppendContract.cancelled(request?.requestId)
                        }
                        coord.releaseLock()
                        deliverResult(result, comicId)
                    }

                    ExternalBatchAppendScreen(
                        coord = coord,
                        importVm = importVm,
                        repo = container.repo,
                        request = request,
                        onPreviewBack = onPreviewBack,
                        onPreviewOpenComic = onPreviewOpenComic,
                    )
                }
            }
        }
    }

    private fun resultFromDone(done: ImportCommitResult, requestId: String?): ExternalBatchAppendContract.BatchAppendResult = when {
        done.newChapters > 0 -> ExternalBatchAppendContract.imported(
            chapterCount = done.newChapters,
            imageCount = done.newPages,
            skippedChapterCount = done.skippedDuplicates,
            requestId = requestId,
        )
        done.skippedDuplicates > 0 -> ExternalBatchAppendContract.duplicate(done.skippedDuplicates, requestId)
        else -> ExternalBatchAppendContract.failure(ExternalImportContract.STATUS_FAILED, requestId, "没有新增章节")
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
                Intent(this@ExternalBatchAppendActivity, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    putExtra(MainActivity.EXTRA_OPEN_COMIC_ID, openComicId)
                },
            )
        }
        finish()
    }

    override fun onDestroy() {
        if (isFinishing) {
            when (importVmRef?.stage) {
                is ImportViewModel.Stage.Scanning, is ImportViewModel.Stage.Preview -> importVmRef?.resetToIdle()
                else -> {}
            }
            coordRef?.releaseLock()
        }
        super.onDestroy()
    }
}