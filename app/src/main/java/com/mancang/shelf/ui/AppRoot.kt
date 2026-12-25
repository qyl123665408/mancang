package com.mancang.shelf.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.ui.Modifier
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.mancang.shelf.data.AppMode
import com.mancang.shelf.data.ExternalImportContract
import com.mancang.shelf.data.ExternalImportStore
import com.mancang.shelf.data.ImportJob
import com.mancang.shelf.data.ImportJobChapter
import com.mancang.shelf.ui.theme.ManCangTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

/** 应用内的页面。使用轻量的返回栈管理，不依赖第三方导航库。 */
sealed interface Screen {
    /** 主界面：底部三栏「全部漫画 / 我的书架 / 我的」 */
    data object Main : Screen
    data class Detail(val comicId: Long) : Screen
    data class Editor(val chapterId: Long) : Screen
    data class EditPreview(val chapterId: Long) : Screen
    data class Reader(val comicId: Long, val chapterId: Long) : Screen
    /** 3.4：全集连续阅读与自动播放（独立页面，不改普通单话阅读） */
    data class FullReader(val comicId: Long) : Screen
    data object Trash : Screen
    data object DataManage : Screen
    data object ReadingSettings : Screen
    data object AboutUpdate : Screen
    /** 3.3：应用锁设置（开启 / 修改密码 / 关闭） */
    data object AppLock : Screen

    /** 作者编辑页：comicId = null 表示新建漫画 */
    data class ComicEditor(val comicId: Long? = null) : Screen

    /** 2.1：章节封面设置页（仅作者） */
    data class ChapterCover(val chapterId: Long) : Screen
    /** v3.52：批量设置章节缩略图（多选图片 / 缩略图 ZIP，仅作者） */
    data class BatchChapterCover(val comicId: Long) : Screen

    /** 2.1：批量导入预览 / 进度页（仅作者） */
    data object Import : Screen
    /** 3.4：ZIP 一键定位追加（选包 → [选书] → 预览 → 严格空位写入） */
    data object OneClickImport : Screen

    /** 3.0：应用内插入一话（图片 / 单话 ZIP，共用外部导入确认页） */
    data object InternalImport : Screen
}

private data class InternalImportRequest(
    val key: String,
    val uris: List<android.net.Uri>,
    val comicId: Long,
    val initialAnchor: com.mancang.shelf.util.ChapterNumbering.InsertPoint?,
    val positionLocked: Boolean,
)

/**
 * 只有作者模式才能进入的页面（界面层导航拦截；业务层还有 requireAuthor 守卫）。
 * 注意：「数据管理」不在此列 —— 读者模式可以打开它，但页面只显示「读者模式下不可用」的锁定说明，
 * 不展示备份 / 恢复 / 回收站 / 清理入口（备份与仓库层同样有作者守卫）。
 */
private fun Screen.authorOnly(): Boolean = when (this) {
    is Screen.Editor, is Screen.EditPreview, is Screen.ComicEditor, Screen.Trash, is Screen.ChapterCover, is Screen.BatchChapterCover, Screen.Import, Screen.OneClickImport, Screen.InternalImport -> true
    else -> false
}

@Composable
fun ManCangRoot(
    openAfterImport: Pair<Long, Long>? = null,
    onOpenAfterImportConsumed: () -> Unit = {},
) {
    val container = currentContainer()
    val repo = container.repo
    val imageStore = container.imageStore
    val prefs = container.prefs
    val backup = container.backup
    val importer = container.importer
    val updateManager = container.updateManager
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    val themeMode by prefs.themeMode.collectAsStateWithLifecycle()
    val mode by prefs.mode.collectAsStateWithLifecycle()
    val appLockEnabled by container.appLock.enabled.collectAsStateWithLifecycle()
    val isAuthor = mode == AppMode.AUTHOR
    val darkTheme = when (themeMode) {
        1 -> false
        2 -> true
        else -> isSystemInDarkTheme()
    }

    // 图片管理页的 ViewModel 在根部创建，编辑页与整话预览共用同一份草稿状态
    val editorVm: EditorViewModel = viewModel(
        key = "chapter_editor",
        factory = viewModelFactory { initializer { EditorViewModel(repo, importer) } },
    )
    // 2.1：批量导入状态机在根部创建，离开预览 / 进度页后任务与进度仍保留
    val importVm: ImportViewModel = viewModel(
        key = "bulk_import",
        factory = viewModelFactory { initializer { ImportViewModel(repo, importer) } },
    )
    // 3.4：ZIP 一键定位导入状态机（与旧批量追加流程隔离）
    val oneClickVm: OneClickImportViewModel = viewModel(
        key = "one_click_import",
        factory = viewModelFactory { initializer { OneClickImportViewModel(repo, importer) } },
    )
    var oneClickTargetComicId by remember { mutableStateOf<Long?>(null) }

    // 底部导航当前栏、书架排序方式与三栏的列表 / 搜索状态提升到根部保存：进入详情 / 阅读 / 设置再返回时不会丢失
    var mainTab by rememberSaveable { mutableIntStateOf(0) }
    var shelfSort by rememberSaveable { mutableIntStateOf(ShelfSort.RECENT) }
    val uiState = remember { MainUiState() }

    // 未完成的导入任务（顶部横幅 + 启动时弹窗）
    var pendingJob by remember { mutableStateOf<ImportJob?>(null) }
    var showPendingDialog by remember { mutableStateOf(false) }
    var discardTarget by remember { mutableStateOf<ImportJob?>(null) }

    // 追加章节的目标作品：选完文件夹 / 压缩包后按目标作品扫描查重
    var appendComicId by remember { mutableStateOf<Long?>(null) }

    // 3.0：应用内插入一话的图片 / ZIP 选择目标（作品 + 预选位置 + 是否锁定位置）
    var pendingInsert by remember { mutableStateOf<Triple<Long, com.mancang.shelf.util.ChapterNumbering.InsertPoint?, Boolean>?>(null) }
    var internalImportRequest by remember { mutableStateOf<InternalImportRequest?>(null) }

    val stack = remember { mutableStateListOf<Screen>(Screen.Main) }
    fun push(screen: Screen) {
        // 界面 / 导航层限制：读者模式不能进入作者编辑、导入、章节封面、备份恢复与回收站页面
        if (screen.authorOnly() && !isAuthor) return
        stack.add(screen)
    }
    fun pop() {
        if (stack.size > 1) stack.removeAt(stack.lastIndex)
    }

    // 3.4：一键定位压缩包选择器（详情入口带目标作品；全部漫画入口先选包再选书；预览里「重新选择」沿用当前目标）
    val oneClickZipPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        val target = oneClickTargetComicId
        oneClickTargetComicId = null
        if (uris.isNotEmpty()) {
            if (target != null) oneClickVm.scanFor(target, uris) else oneClickVm.startSelecting(uris)
            if (stack.lastOrNull() != Screen.OneClickImport) push(Screen.OneClickImport)
        }
    }

    fun refreshPending() {
        scope.launch {
            val jobs = withContext(Dispatchers.IO) { runCatching { importer.listPendingJobs() }.getOrElse { emptyList() } }
            pendingJob = jobs.firstOrNull()
        }
    }

    // 文件夹选择器：新建导入（追加目标为空）或追加到指定作品
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            val target = appendComicId
            appendComicId = null
            if (target != null) importVm.scanAppendFolder(target, uri) else importVm.scanFolder(uri)
            push(Screen.Import)
        } else {
            appendComicId = null
        }
    }
    // 追加章节：可一次选择多个 ZIP / CBZ（每个单话包以包名为话名，合并成一个追加任务）
    val multiZipPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        val target = appendComicId
        appendComicId = null
        if (uris.isNotEmpty() && target != null) {
            importVm.scanAppendZips(target, uris)
            push(Screen.Import)
        }
    }
    // ZIP / CBZ 选择器（从「全部漫画」新建导入）
    val zipPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val target = appendComicId
            appendComicId = null
            if (target != null) importVm.scanAppendZip(target, uri, null) else importVm.scanZip(uri, null)
            push(Screen.Import)
        } else {
            appendComicId = null
        }
    }
    // 3.0：应用内插入一话——多张图片 / 单话 ZIP
    val insertImagePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        val p = pendingInsert
        pendingInsert = null
        if (p != null && uris.isNotEmpty()) {
            internalImportRequest = InternalImportRequest(
                key = UUID.randomUUID().toString().take(8),
                uris = uris,
                comicId = p.first,
                initialAnchor = p.second,
                positionLocked = p.third,
            )
            push(Screen.InternalImport)
        }
    }
    val insertZipPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val p = pendingInsert
        pendingInsert = null
        if (p != null && uri != null) {
            internalImportRequest = InternalImportRequest(
                key = UUID.randomUUID().toString().take(8),
                uris = listOf(uri),
                comicId = p.first,
                initialAnchor = p.second,
                positionLocked = p.third,
            )
            push(Screen.InternalImport)
        }
    }

    // 启动时自动清理回收站里超过 30 天的内容；发现未完成的导入任务时提示「继续 / 丢弃」。
    // 3.1：自动检查更新只保留 MancangApp.onCreate 一处启动触发，这里不再重复调用。
    LaunchedEffect(Unit) {
        // 3.0：启动恢复上次未完成的外部导入暂存（跳过当前进程内正在预览的会话）
        val rec = withContext(Dispatchers.IO) {
            runCatching {
                ExternalImportStore.recoverOrphans(
                    context.applicationContext,
                    repo.db,
                    imageStore,
                    ExternalImportSessionRegistry.activeImportSessionIds(),
                )
            }.getOrNull()
        }
        if (rec != null && (rec.cleanedUncommitted || rec.unknownKept)) {
            val msg = buildString {
                append("已自动处理上次未完成的外部导入暂存")
                if (rec.cleanedUncommitted) append("：未提交的暂存已清理，请重新分享导入")
                if (rec.unknownKept) append("；有无法识别的暂存目录已保留")
            }
            android.widget.Toast.makeText(context.applicationContext, msg, android.widget.Toast.LENGTH_LONG).show()
        }
        withContext(Dispatchers.IO) { runCatching { repo.purgeExpired() } }
        val jobs = withContext(Dispatchers.IO) { runCatching { importer.listPendingJobs() }.getOrElse { emptyList() } }
        if (jobs.isNotEmpty()) {
            pendingJob = jobs.first()
            showPendingDialog = true
        }
    }
    // 外部导入完成后「查看新增章节」：直接打开目标作品详情
    LaunchedEffect(openAfterImport) {
        val target = openAfterImport
        if (target != null) {
            while (stack.size > 1) stack.removeAt(stack.lastIndex)
            stack.add(Screen.Detail(target.first))
            onOpenAfterImportConsumed()
        }
    }
    // 从导入页 / 数据管理返回后刷新未完成任务横幅
    LaunchedEffect(stack.lastOrNull()) {
        val jobs = withContext(Dispatchers.IO) { runCatching { importer.listPendingJobs() }.getOrElse { emptyList() } }
        pendingJob = jobs.firstOrNull()
    }

    ManCangTheme(darkTheme = darkTheme) {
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
                updateManager = updateManager,
                tab = mainTab,
                onTabChange = { mainTab = it },
                shelfSort = shelfSort,
                onShelfSortChange = { shelfSort = it },
                uiState = uiState,
                pendingJob = if (isAuthor) pendingJob else null,
                onOpenComic = { push(Screen.Detail(it)) },
                onCreateComic = { push(Screen.ComicEditor(null)) },
                onImportFolder = {
                    appendComicId = null
                    folderPicker.launch(null)
                },
                onImportZip = {
                    appendComicId = null
                    zipPicker.launch(arrayOf("application/zip", "application/x-cbz", "application/vnd.comicbook+zip", "application/octet-stream", "*/*"))
                },
                onImportOneClickZip = {
                    oneClickTargetComicId = null
                    oneClickZipPicker.launch(arrayOf("application/zip", "application/x-cbz", "application/vnd.comicbook+zip", "application/octet-stream", "*/*"))
                },
                onResumeImport = {
                    pendingJob?.let { job ->
                        importVm.resumeJob(job.id)
                        push(Screen.Import)
                    }
                },
                onDiscardImport = { discardTarget = pendingJob },
                onOpenReader = { comicId, chapterId -> push(Screen.Reader(comicId, chapterId)) },
                onOpenReadingSettings = { push(Screen.ReadingSettings) },
                onOpenDataManage = { push(Screen.DataManage) },
                onOpenAbout = { push(Screen.AboutUpdate) },
                appLockEnabled = appLockEnabled,
                onOpenAppLock = { push(Screen.AppLock) },
            )

            is Screen.Detail -> DetailScreen(
                comicId = current.comicId,
                repo = repo,
                imageStore = imageStore,
                backup = backup,
                isAuthor = isAuthor,
                uiState = uiState.detail(current.comicId),
                autoThumbs = container.chapterAutoThumb,
                onBack = { pop() },
                onOpenReader = { comicId, chapterId -> push(Screen.Reader(comicId, chapterId)) },
                onOpenFullReader = { comicId -> push(Screen.FullReader(comicId)) },
                onOpenChapter = { push(Screen.Editor(it)) },
                onOpenChapterCover = { push(Screen.ChapterCover(it)) },
                onOpenBatchChapterCover = { push(Screen.BatchChapterCover(it)) },
                onAppendFolder = { comicId ->
                    appendComicId = comicId
                    folderPicker.launch(null)
                },
                onAppendZip = { comicId ->
                    appendComicId = comicId
                    multiZipPicker.launch(arrayOf("application/zip", "application/x-cbz", "application/vnd.comicbook+zip", "application/octet-stream", "*/*"))
                },
                onOneClickZip = { comicId ->
                    oneClickTargetComicId = comicId
                    oneClickZipPicker.launch(arrayOf("application/zip", "application/x-cbz", "application/vnd.comicbook+zip", "application/octet-stream", "*/*"))
                },
                onEditComic = { push(Screen.ComicEditor(it)) },
                onInsertImages = { comicId, anchor, locked ->
                    pendingInsert = Triple(comicId, anchor, locked)
                    insertImagePicker.launch(arrayOf("image/*"))
                },
                onInsertZip = { comicId, anchor, locked ->
                    pendingInsert = Triple(comicId, anchor, locked)
                    insertZipPicker.launch(arrayOf("application/zip", "application/x-cbz", "application/vnd.comicbook+zip", "application/octet-stream", "*/*"))
                },
            )

            is Screen.Editor -> PageEditScreen(
                chapterId = current.chapterId,
                vm = editorVm,
                imageStore = imageStore,
                onBack = { pop() },
                onPreview = { if (!editorVm.saving) push(Screen.EditPreview(current.chapterId)) },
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

            is Screen.ChapterCover -> ChapterCoverScreen(
                chapterId = current.chapterId,
                repo = repo,
                imageStore = imageStore,
                autoThumbs = container.chapterAutoThumb,
                onBack = { pop() },
            )

            is Screen.BatchChapterCover -> BatchChapterCoverScreen(
                comicId = current.comicId,
                repo = repo,
                onBack = { pop() },
            )

            Screen.Import -> ImportPreviewScreen(
                vm = importVm,
                repo = repo,
                onBack = { pop() },
                onOpenComic = { id ->
                    // 用作品详情替换导入页
                    if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex)
                    push(Screen.Detail(id))
                },
                onOpenRestore = {
                    pop()
                    push(Screen.DataManage)
                },
            )

            is Screen.FullReader -> FullReaderScreen(
                comicId = current.comicId,
                repo = repo,
                onBack = { pop() },
            )

            Screen.OneClickImport -> OneClickImportScreen(
                vm = oneClickVm,
                repo = repo,
                imageStore = imageStore,
                onBack = {
                    oneClickVm.discardAndIdle()
                    pop()
                },
                onOpenComic = { id ->
                    oneClickVm.discardAndIdle()
                    if (stack.isNotEmpty() && stack.last() == Screen.OneClickImport) stack.removeAt(stack.lastIndex)
                    push(Screen.Detail(id))
                },
                onReselect = {
                    val p = oneClickVm.stage as? OneClickStage.Preview
                    if (p != null) {
                        oneClickTargetComicId = p.preview.targetComicId
                        oneClickZipPicker.launch(arrayOf("application/zip", "application/x-cbz", "application/vnd.comicbook+zip", "application/octet-stream", "*/*"))
                    }
                },
                onUseBatchAppend = { targetId, uris ->
                    oneClickVm.discardAndIdle()
                    importVm.scanAppendZips(targetId, uris)
                    if (stack.isNotEmpty() && stack.last() == Screen.OneClickImport) stack.removeAt(stack.lastIndex)
                    push(Screen.Import)
                },
            )

            Screen.InternalImport -> {
                val req = internalImportRequest
                if (req == null) {
                    LaunchedEffect(Unit) { pop() }
                    Box(Modifier.fillMaxSize())
                } else {
                    val internalVm: ExternalImportViewModel = viewModel(
                        key = "internal_import_${req.key}",
                        factory = viewModelFactory {
                            initializer {
                                ExternalImportViewModel(
                                    appContext = context.applicationContext,
                                    repo = repo,
                                    prefs = prefs,
                                    request = ExternalImportContract.ImportRequest(
                                        entry = ExternalImportContract.EntryKind.INTERNAL,
                                        uris = req.uris,
                                        fixedComicId = req.comicId,
                                        initialAnchor = req.initialAnchor,
                                        positionLocked = req.positionLocked,
                                    ),
                                    acquireExternalLock = false,
                                )
                            }
                        },
                    )
                    ExternalImportScreen(
                        vm = internalVm,
                        imageStore = imageStore,
                        prefs = prefs,
                        isInternal = true,
                        onViewComic = { internalVm.finishSuccess() },
                        onFinishSuccess = { internalVm.finishSuccess() },
                        onInternalFinished = {
                            internalImportRequest = null
                            pop()
                        },
                    )
                }
            }

            Screen.Trash -> TrashScreen(repo = repo, onBack = { pop() })

            Screen.DataManage -> DataManageScreen(
                repo = repo,
                imageStore = imageStore,
                backup = backup,
                importer = importer,
                isAuthor = isAuthor,
                onOpenTrash = { push(Screen.Trash) },
                onResumeJob = { jobId ->
                    importVm.resumeJob(jobId)
                    push(Screen.Import)
                },
                onBack = { pop() },
            )

            Screen.ReadingSettings -> ReadingSettingsScreen(prefs = prefs, onBack = { pop() })

            Screen.AboutUpdate -> AboutUpdateScreen(prefs = prefs, updateManager = updateManager, onBack = { pop() })

            Screen.AppLock -> AppLockSettingsScreen(appLock = container.appLock, onBack = { pop() })

            is Screen.ComicEditor -> ComicEditorScreen(
                comicId = current.comicId,
                repo = repo,
                imageStore = imageStore,
                onBack = { pop() },
                onSaved = { id -> onComicEditSaved(stack, current.comicId, id, ::pop, ::push) },
            )
        }

        // 启动时发现未完成的导入任务：提示继续或丢弃
        val job = pendingJob
        if (showPendingDialog && job != null && stack.last() == Screen.Main) {
            val done = job.chapters.count { it.status == ImportJobChapter.STATUS_STAGED }
            val total = job.chapters.size
            AlertDialog(
                onDismissRequest = { showPendingDialog = false },
                title = { Text("发现未完成的导入任务") },
                text = {
                    Text("《${job.title.ifBlank { job.sourceName }}》上次导入到 $done / $total 话。可以继续导入（已提交的章节不会重复写入），或丢弃该任务。")
                },
                confirmButton = {
                    TextButton(onClick = {
                        showPendingDialog = false
                        importVm.resumeJob(job.id)
                        push(Screen.Import)
                    }) { Text("继续导入") }
                },
                dismissButton = {
                    TextButton(onClick = {
                        showPendingDialog = false
                        discardTarget = job
                    }) { Text("丢弃任务") }
                },
            )
        }
        discardTarget?.let { job ->
            ConfirmDialog(
                title = "丢弃未完成的导入任务？",
                text = "《${job.title.ifBlank { job.sourceName }}》已暂存的图片会被删除；已经导入到书库的内容不受影响。",
                confirmText = "丢弃",
                destructive = true,
                onConfirm = {
                    discardTarget = null
                    scope.launch {
                        withContext(Dispatchers.IO) { runCatching { importer.discardJob(job.id) } }
                        refreshPending()
                    }
                },
                onDismiss = { discardTarget = null },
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