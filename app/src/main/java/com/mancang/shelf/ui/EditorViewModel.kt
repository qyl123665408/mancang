package com.mancang.shelf.ui

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mancang.shelf.data.ComicImporter
import com.mancang.shelf.data.ImageStore
import com.mancang.shelf.data.LibraryRepository
import com.mancang.shelf.data.PageDraftItem
import com.mancang.shelf.util.NaturalOrder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 图片管理页里的一张草稿图片。uid 是界面用的稳定 key（已有图片用数据库 ID，新图片用负数）。
 * [originalDbFile] 是这张已有图片在数据库里当前记录的文件名（新图片为 null）；
 * 替换图片只改 [fileName]，保存时据此算出真正该淘汰的旧文件。
 */
data class PageDraft(
    val uid: Long,
    val id: Long,
    val fileName: String,
    val originalName: String,
    val width: Int,
    val height: Int,
    val originalDbFile: String? = null,
) {
    val isNew: Boolean get() = id == 0L
}

/**
 * 图片管理页（编辑某一话）的状态机：
 *  - 导入的新图片立刻复制到 library 目录，但在点「保存」之前不写入数据库；
 *  - 取消修改时删除本次新导入的文件，已有数据完全不受影响；
 *  - 保存时才把顺序、标题、书架封面、章节封面、删除项一次性写进数据库。
 *
 * 2.1 保存保护：
 *  - [saving] 为 true 期间冻结本次提交的快照，拒绝修改标题 / 导入 / 替换 / 删除 / 拖动排序 / 排序 / 反转 /
 *    「设为书架封面」「设为章节封面」/ 放弃修改，界面同时禁用返回、替换、删除、拖动与预览；
 *  - 保存请求在 NonCancellable 中执行：即使页面被系统销毁，已经开始的事务也会完整提交或完整回滚；
 *  - 失败时 [saveError] 给出原因，草稿原样保留，可重试或放弃；成功后才回调 onDone 退出。
 *
 * 一致性要点（2.0 修复，2.1 沿用）：
 *  1. 替换过图片的已有图片如果又被删除，保存时它只是软删除进回收站，数据库记录仍指向它的原始文件，
 *     因此该原始文件不会被当作「被替换掉的旧文件」删除，回收站里的原图可以正常恢复；
 *     本次为它生成的新文件无人引用，保存成功后清理。
 *  2. 所有异步任务（打开章节 / 导入 / 替换 / 保存）开始时记下会话号 [session]，挂起返回后若会话已变化
 *     （放弃了修改、退出重新打开、切换章节），任务不再修改任何草稿状态，并清理自己产生的临时文件。
 */
class EditorViewModel(private val repo: LibraryRepository, private val importer: ComicImporter) : ViewModel() {
    private val store: ImageStore get() = repo.imageStore

    var chapterId by mutableStateOf(0L); private set
    var comicId by mutableStateOf(0L); private set
    var title by mutableStateOf(""); private set
    var loaded by mutableStateOf(false); private set
    var missing by mutableStateOf(false); private set
    var busy by mutableStateOf(false); private set
    var saved by mutableStateOf(false); private set

    /** 2.1：正在保存（提交快照中）。期间所有修改入口都被拒绝。 */
    var saving by mutableStateOf(false); private set

    /** 2.1：上一次保存失败的原因；非空时界面显示失败横幅（重试 / 放弃）。 */
    var saveError by mutableStateOf<String?>(null); private set

    /** 本次编辑中「设为书架封面」选中的图片文件名；保存生效。 */
    var coverSourceFile by mutableStateOf<String?>(null); private set

    /** 2.1：本次编辑中「设为章节封面」选中的图片文件名；保存时生成 480×640 独立封面并生效。 */
    var chapterCoverSourceFile by mutableStateOf<String?>(null); private set

    val drafts = mutableStateListOf<PageDraft>()

    /** 一次性提示消息（Snackbar）。 */
    var message by mutableStateOf<String?>(null); private set

    private var originalTitle = ""
    private var initialSnapshot: List<Triple<Long, String, String>> = emptyList()
    private var initialIds: List<Long> = emptyList()
    /** 本次编辑新导入 / 替换产生的所有文件（放弃时全部删除；保存时由仓库清理未被引用的）。 */
    private val newFiles = ArrayList<String>()
    private var nextNegUid = -1L

    /** 编辑会话号：discard / resetState 时递增，使仍在进行的异步任务失效。 */
    private var session = 0

    fun consumeMessage() {
        message = null
    }

    /** 是否允许修改草稿：保存中或正在导入 / 替换时一律拒绝。 */
    val canEdit: Boolean get() = loaded && !saving && !busy

    fun updateTitle(value: String) {
        if (saving) return
        title = value
    }

    val isDirty: Boolean
        get() = loaded && (
            title != originalTitle ||
                coverSourceFile != null ||
                chapterCoverSourceFile != null ||
                drafts.map { Triple(it.id, it.fileName, it.originalName) } != initialSnapshot
            )

    fun open(chapterId: Long) {
        if (loaded && this.chapterId == chapterId) return
        discardNewFiles()
        resetState()
        this.chapterId = chapterId
        val mySession = session
        viewModelScope.launch {
            val chapter = repo.getChapter(chapterId)
            if (mySession != session) return@launch
            if (chapter == null) {
                missing = true
                loaded = true
                return@launch
            }
            val pages = withContext(Dispatchers.IO) { repo.listPages(chapterId) }
            if (mySession != session) return@launch
            comicId = chapter.comicId
            title = chapter.title
            originalTitle = chapter.title
            drafts.clear()
            pages.forEach {
                drafts.add(
                    PageDraft(
                        uid = it.id,
                        id = it.id,
                        fileName = it.fileName,
                        originalName = it.originalName,
                        width = it.width,
                        height = it.height,
                        originalDbFile = it.fileName,
                    )
                )
            }
            initialIds = pages.map { it.id }
            initialSnapshot = drafts.map { Triple(it.id, it.fileName, it.originalName) }
            loaded = true
        }
    }

    private fun resetState() {
        session++
        drafts.clear()
        title = ""
        originalTitle = ""
        coverSourceFile = null
        chapterCoverSourceFile = null
        loaded = false
        missing = false
        busy = false
        saving = false
        saveError = null
        saved = false
        message = null
        initialSnapshot = emptyList()
        initialIds = emptyList()
        newFiles.clear()
        nextNegUid = -1L
    }

    private fun discardNewFiles() {
        newFiles.forEach { name -> store.deletePageFiles(name) }
        newFiles.clear()
    }

    fun indexOfUid(uid: Long): Int = drafts.indexOfFirst { it.uid == uid }

    /**
     * 导入图片：insertAfterUid 为 null 时追加到末尾，否则插入到指定图片之后；insertAtHead 时插到最前。
     * 导入在 IO 线程完成，失败的图片不会留下任何文件，并汇总提示原因。保存中拒绝导入。
     */
    fun importImages(uris: List<Uri>, insertAfterUid: Long? = null, insertAtHead: Boolean = false) {
        if (uris.isEmpty() || busy || saving) return
        busy = true
        val mySession = session
        viewModelScope.launch {
            val (imported, failed) = withContext(Dispatchers.IO) {
                val ok = ArrayList<ImageStore.ImportedPage>()
                val bad = ArrayList<String>()
                uris.forEach { uri ->
                    when (val r = store.importFromUri(uri)) {
                        is ImageStore.ImportResult.Ok -> ok.add(r.page)
                        is ImageStore.ImportResult.Failed -> bad.add("${r.originalName}（${r.reason}）")
                    }
                }
                ok to bad
            }
            if (mySession != session) {
                // 导入期间用户已放弃修改 / 退出 / 切换了章节：这些文件没人要了，直接清掉
                imported.forEach { store.deletePageFiles(it.fileName) }
                return@launch
            }
            if (imported.isNotEmpty()) {
                val newDrafts = imported.map {
                    PageDraft(uid = nextNegUid--, id = 0L, fileName = it.fileName, originalName = it.originalName, width = it.width, height = it.height)
                }
                newDrafts.forEach { newFiles.add(it.fileName) }
                if (insertAtHead) {
                    drafts.addAll(0, newDrafts)
                } else if (insertAfterUid == null) {
                    drafts.addAll(newDrafts)
                } else {
                    val idx = drafts.indexOfFirst { it.uid == insertAfterUid }
                    var pos = if (idx >= 0) idx + 1 else drafts.size
                    newDrafts.forEach { drafts.add(pos++, it) }
                }
            }
            busy = false
            message = when {
                failed.isNotEmpty() && failed.size <= 3 -> "有 ${failed.size} 张图片未导入：${failed.joinToString("；")}"
                failed.isNotEmpty() -> "有 ${failed.size} 张图片未导入（格式不支持、已损坏或空间不足）"
                imported.isNotEmpty() -> "已导入 ${imported.size} 张图片"
                else -> null
            }
        }
    }

    /**
     * 从 ZIP / CBZ 导入本章图片（一话一个包）：包内有效图片按自然顺序追加到草稿末尾，保存前不写入数据库。
     * 保存中 / 正忙时拒绝；若导入期间已放弃修改或切换章节，产生的文件会立即清理；整包被拒绝时提示原因。
     */
    fun importZip(uri: Uri) {
        if (busy || saving) return
        busy = true
        val mySession = session
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { importer.extractChapterZip(uri) }
            if (mySession != session) {
                // 导入期间已放弃修改 / 退出 / 切换章节：这些文件没人要了，直接清掉
                result.pages.forEach { store.deletePageFiles(it.fileName) }
                return@launch
            }
            busy = false
            if (result.fatal != null) {
                result.pages.forEach { store.deletePageFiles(it.fileName) }
                message = "ZIP 导入失败：${result.fatal}"
                return@launch
            }
            if (result.pages.isEmpty()) {
                message = "压缩包里没有可导入的图片"
                return@launch
            }
            val newDrafts = result.pages.map {
                PageDraft(uid = nextNegUid--, id = 0L, fileName = it.fileName, originalName = it.originalName, width = it.width, height = it.height)
            }
            newDrafts.forEach { newFiles.add(it.fileName) }
            drafts.addAll(newDrafts)
            val missed = result.failed + result.skippedUnsupported
            message = if (missed.isEmpty()) {
                "已从 ZIP 导入 ${result.pages.size} 张图片"
            } else {
                "已从 ZIP 导入 ${result.pages.size} 张图片，跳过 ${missed.size} 项：${missed.take(3).joinToString("；")}${if (missed.size > 3) " 等" else ""}"
            }
        }
    }

    /** 替换某一张图片：保留原位置，只更换图片内容。保存中拒绝。 */
    fun replaceImage(uid: Long, uri: Uri) {
        val idx = drafts.indexOfFirst { it.uid == uid }
        if (idx < 0 || busy || saving) return
        busy = true
        val mySession = session
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { store.importFromUri(uri) }
            if (mySession != session) {
                if (result is ImageStore.ImportResult.Ok) store.deletePageFiles(result.page.fileName)
                return@launch
            }
            busy = false
            if (saving) {
                // 替换期间开始了保存：结果作废，清理新文件
                if (result is ImageStore.ImportResult.Ok) store.deletePageFiles(result.page.fileName)
                return@launch
            }
            when (result) {
                is ImageStore.ImportResult.Ok -> {
                    val at = drafts.indexOfFirst { it.uid == uid }
                    if (at < 0) {
                        // 替换完成前这张图已被移除
                        store.deletePageFiles(result.page.fileName)
                        return@launch
                    }
                    val old = drafts[at]
                    if (old.isNew) {
                        // 旧图也是本次新导入的：直接删掉，不进入保存流程
                        store.deletePageFiles(old.fileName)
                        newFiles.remove(old.fileName)
                    } else if (old.fileName != old.originalDbFile) {
                        // 这张已有图片本次已经被替换过一次：中间产物是本次新导入的文件，直接删掉
                        store.deletePageFiles(old.fileName)
                        newFiles.remove(old.fileName)
                    }
                    // 其余情况（首次替换已有图片）：old.fileName 是数据库正在使用的原始文件，不能现在删；
                    // 保存时如果这张图还在草稿里才会淘汰它；如果被删除，它要留给回收站恢复。
                    newFiles.add(result.page.fileName)
                    if (coverSourceFile == old.fileName) coverSourceFile = result.page.fileName
                    if (chapterCoverSourceFile == old.fileName) chapterCoverSourceFile = result.page.fileName
                    drafts[at] = old.copy(
                        fileName = result.page.fileName,
                        originalName = result.page.originalName,
                        width = result.page.width,
                        height = result.page.height,
                    )
                    message = "已替换图片"
                }
                is ImageStore.ImportResult.Failed -> message = "替换失败：${result.reason}"
            }
        }
    }

    /** 从草稿里移除若干图片。已有图片会在保存时进入回收站；新导入的图片立即删除文件。保存中拒绝。 */
    fun removeDrafts(uids: Collection<Long>) {
        if (saving) return
        val set = uids.toSet()
        val toRemove = drafts.filter { it.uid in set }
        toRemove.forEach { d ->
            if (d.isNew) {
                store.deletePageFiles(d.fileName)
                newFiles.remove(d.fileName)
            }
            if (coverSourceFile == d.fileName) coverSourceFile = null
            if (chapterCoverSourceFile == d.fileName) chapterCoverSourceFile = null
        }
        drafts.removeAll { it.uid in set }
    }

    fun move(from: Int, to: Int) {
        if (saving) return
        if (from == to || from !in drafts.indices || to !in drafts.indices) return
        drafts.add(to, drafts.removeAt(from))
    }

    /** 按原始文件名自然排序（保证 2 排在 10 前面）。 */
    fun sortByFileName() {
        if (saving || drafts.isEmpty()) return
        val sorted = drafts.sortedWith(compareBy(NaturalOrder) { it.originalName.ifBlank { it.fileName } })
        drafts.clear()
        drafts.addAll(sorted)
        message = "已按文件名自然排序"
    }

    fun reverse() {
        if (saving || drafts.size < 2) return
        drafts.reverse()
        message = "已反转图片顺序"
    }

    /** 把某张图片设为「书架封面」（需要作者保存本话后生效；只改作品的书架封面，不影响详情大图与章节封面）。 */
    fun setCover(uid: Long) {
        if (saving) return
        val d = drafts.firstOrNull { it.uid == uid } ?: return
        coverSourceFile = d.fileName
        message = "保存后会把这张图设为书架封面"
    }

    /** 2.1：把某张图片设为「章节封面」（裁剪为 3:4，保存后该话封面规则变为自选）。 */
    fun setChapterCover(uid: Long) {
        if (saving) return
        val d = drafts.firstOrNull { it.uid == uid } ?: return
        chapterCoverSourceFile = d.fileName
        message = "保存后会把这张图设为章节封面"
    }

    fun clearSaveError() {
        if (!saving) saveError = null
    }

    /**
     * 保存（2.1 保护版）：
     *  - 进入保存瞬间冻结全部输入（标题、草稿顺序、删除项、书架封面来源、章节封面来源、待清理文件），
     *    并置 [saving] = true，此后所有修改操作被拒绝；
     *  - 仓库在事务里更新标题/页序/图片记录/删除标记/封面引用，提交成功后才清理旧文件；
     *  - 成功：清理本地新文件记录 → 回调 onDone（只调用一次）；
     *  - 失败：保留草稿与 [saveError]，可重试或放弃；不会重复插入或丢图。
     */
    fun save(onDone: () -> Unit) {
        if (busy || saving || saved) return
        if (chapterId == 0L || !loaded) return
        // ---- 冻结快照 ----
        val idNow = chapterId
        val comicIdNow = comicId
        val titleNow = title
        val items = drafts.map { PageDraftItem(it.id, it.fileName, it.originalName, it.width, it.height) }
        val remainingIds = drafts.map { it.id }.filter { it != 0L }.toSet()
        val removedIds = initialIds.filter { it !in remainingIds }
        val referencedNow = drafts.map { it.fileName }.toSet()
        val cover = coverSourceFile?.takeIf { it in referencedNow }
        val chapterCover = chapterCoverSourceFile?.takeIf { it in referencedNow }
        val obsolete = drafts.mapNotNull { d ->
            val orig = d.originalDbFile
            if (d.id != 0L && orig != null && d.fileName != orig) orig else null
        }
        val unusedNewFiles = newFiles.filter { it !in referencedNow }
        val mySession = session

        saving = true
        saveError = null
        viewModelScope.launch {
            // NonCancellable：页面被系统销毁时也把已经开始的事务做完（完整提交或完整回滚）
            val result = withContext(NonCancellable + Dispatchers.IO) {
                runCatching {
                    repo.saveChapterEdit(
                        chapterId = idNow,
                        title = titleNow,
                        drafts = items,
                        removedIds = removedIds,
                        coverSourceFile = cover,
                        obsoleteFiles = obsolete,
                        unusedNewFiles = unusedNewFiles,
                        chapterCoverSourceFile = chapterCover,
                        expectedComicId = comicIdNow,
                    )
                }
            }
            if (mySession != session) return@launch
            result.fold(
                onSuccess = {
                    newFiles.clear()
                    originalTitle = titleNow.trim()
                    title = titleNow.trim()
                    coverSourceFile = null
                    chapterCoverSourceFile = null
                    initialSnapshot = drafts.map { Triple(it.id, it.fileName, it.originalName) }
                    saving = false
                    saved = true
                    onDone()
                },
                onFailure = { e ->
                    saving = false
                    saveError = e.message?.takeIf { it.isNotBlank() } ?: "保存失败，请重试"
                },
            )
        }
    }

    /** 放弃修改：删除本次新导入的所有文件并清空状态（同时让仍在进行的异步任务失效）。保存中拒绝。 */
    fun discard(): Boolean {
        if (saving) return false
        discardNewFiles()
        resetState()
        return true
    }
}