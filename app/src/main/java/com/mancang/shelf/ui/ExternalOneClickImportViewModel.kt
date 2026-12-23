package com.mancang.shelf.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mancang.shelf.data.AppMode
import com.mancang.shelf.data.ComicCard
import com.mancang.shelf.data.ExternalBatchAppendContract
import com.mancang.shelf.data.ExternalImportContract
import com.mancang.shelf.data.ExternalOneClickImportContract
import com.mancang.shelf.data.ExternalRetargetConfirmation
import com.mancang.shelf.data.ExternalTargetRef
import com.mancang.shelf.data.LibraryRepository
import com.mancang.shelf.data.UserPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * 3.5 外部「ZIP 一键定位导入」接口 V3 的协调状态机：
 *  读者模式门禁 → 读取书库并解析目标作品（BOOK_TITLE 唯一完全匹配自动选中，否则由用户在已有作品中点选）→
 *  交给一键定位状态机 [OneClickImportViewModel] 扫描 / 预览 / 暂存 / 严格空位提交 → Activity 回传结果。
 *  - 与 V1、V2 共用 [ExternalImportSessionRegistry] 全局互斥，忙时立即返回 busy；
 *  - 不接收外部传入的书库 ID、章节名、插入位置或新建作品指令，UI 上必须由用户确认；
 *  - 未取得锁、解析失败或书库为空时直接给出结果，不读取/写入任何用户文件。
 */
class ExternalOneClickImportViewModel(
    @Suppress("UNUSED_PARAMETER") appContext: Context,
    private val repo: LibraryRepository,
    private val prefs: UserPreferences,
    private val request: ExternalOneClickImportContract.OneClickRequest?,
    private val parseError: ExternalBatchAppendContract.BatchAppendResult? = null,
) : ViewModel() {

    sealed interface Stage {
        data object Gate : Stage
        data object Loading : Stage
        data class PickTarget(
            val cards: List<ComicCard>,
            val notice: String?,
            /** 非空表示从预览页进入的“更换目标作品”子流程；返回/取消必须回到原预览而不是结束请求。 */
            val replacing: ExternalTargetRef? = null,
            /** 原目标已不在有效作品列表（被删除/回收站）时为 true：此时不能返回旧预览继续导入，返回即取消请求。 */
            val originalGone: Boolean = false,
        ) : Stage
        data class Starting(val comicId: Long, val title: String) : Stage
        data class Running(val comicId: Long, val title: String) : Stage
    }

    var stage by mutableStateOf<Stage>(Stage.Loading); private set
    var query by mutableStateOf(if (request?.selectBookMode == true) "" else request?.bookTitle.orEmpty()); private set
    var finishResult by mutableStateOf<ExternalBatchAppendContract.BatchAppendResult?>(null); private set
    var pendingRetarget by mutableStateOf<ExternalRetargetConfirmation?>(null); private set
    var retargetFetchError by mutableStateOf<String?>(null); private set
    private var retargetLoading = false

    private val sessionToken = UUID.randomUUID().toString().replace("-", "").take(16)
    private var lockHeld = false

    private val requestId: String? get() = request?.requestId ?: parseError?.requestId

    init {
        if (request == null) {
            finishResult = parseError ?: ExternalOneClickImportContract.failure(
                ExternalImportContract.STATUS_INVALID_INPUT, null, "没有收到一键定位导入请求",
            )
        } else if (!ExternalImportSessionRegistry.tryAcquire(sessionToken)) {
            finishResult = ExternalOneClickImportContract.failure(
                ExternalImportContract.STATUS_BUSY, request.requestId, "已有另一份外部导入正在处理，请稍后重试",
            )
        } else {
            lockHeld = true
            if (prefs.currentMode == AppMode.READER) {
                stage = Stage.Gate
            } else {
                loadTargets(autoSelect = !request.selectBookMode)
            }
        }
    }

    fun switchToAuthorAndContinue() {
        if (stage !is Stage.Gate) return
        prefs.setMode(AppMode.AUTHOR)
        loadTargets(autoSelect = request?.selectBookMode != true)
    }

    fun cancelGate() = finishCancelled()

    /** 首次选择页取消：结束本次外部请求。 */
    fun cancelTarget() = finishCancelled()

    /** 选择页返回：换目标时回原预览（不结束请求、不回传、不释放锁）；首次选择时按取消结束。 */
    fun backFromTarget() {
        val s = stage as? Stage.PickTarget ?: return
        pendingRetarget = null
        val replacing = s.replacing
        if (replacing != null && !s.originalGone) {
            stage = Stage.Running(replacing.comicId, replacing.title)
        } else {
            finishCancelled()
        }
    }

    fun updateQuery(v: String) {
        query = v.take(200)
    }

    private fun loadTargets(autoSelect: Boolean) {
        val req = request ?: return
        stage = Stage.Loading
        viewModelScope.launch {
            val cards = runCatching {
                withContext(Dispatchers.IO) { repo.observeCards().first() }
            }.getOrElse { e ->
                if (finishResult == null) {
                    releaseLock()
                    finishResult = ExternalOneClickImportContract.failure(
                        ExternalImportContract.STATUS_FAILED,
                        req.requestId,
                        "读取书库失败：${e.message ?: "未知错误"}",
                    )
                }
                return@launch
            }
            if (finishResult != null) return@launch
            if (cards.isEmpty()) {
                releaseLock()
                finishResult = ExternalOneClickImportContract.failure(
                    ExternalImportContract.STATUS_FAILED,
                    req.requestId,
                    "书库里还没有作品，无法一键定位导入；请先在漫藏中新建或导入作品",
                )
                return@launch
            }
            if (autoSelect && !req.selectBookMode) {
                val wanted = req.bookTitle.trim()
                val exact = cards.filter { it.comic.title.trim().equals(wanted, ignoreCase = true) }
                if (exact.size == 1) {
                    val target = exact.first()
                    stage = Stage.Starting(target.comic.id, target.comic.title)
                    return@launch
                }
            }
            stage = Stage.PickTarget(
                cards = cards,
                notice = if (req.selectBookMode) {
                    "请选择要一键定位导入的已有作品；外部请求不会新建作品"
                } else {
                    pickNotice(req.bookTitle, cards)
                },
            )
        }
    }

    private fun pickNotice(bookTitle: String, cards: List<ComicCard>): String? {
        val wanted = bookTitle.trim()
        val exact = cards.count { it.comic.title.trim().equals(wanted, ignoreCase = true) }
        return when {
            exact == 1 -> null
            exact > 1 -> "有 $exact 部作品与《$wanted》同名，请选择要一键定位导入的作品"
            else -> "没有与《$wanted》完全同名的作品，请从下方选择要一键定位导入的作品"
        }
    }

    fun selectComic(card: ComicCard) {
        if (finishResult != null) return
        val s = stage as? Stage.PickTarget ?: return
        val replacing = s.replacing
        if (replacing == null) {
            stage = Stage.Starting(card.comic.id, card.comic.title)
            return
        }
        val picked = ExternalTargetRef(card.comic.id, card.comic.title)
        if (picked.comicId == replacing.comicId && picked.title.trim() == replacing.title.trim()) {
            // 选中与原目标相同的作品：直接回原预览，保留原扫描/移除处理，不重新扫描。
            stage = Stage.Running(replacing.comicId, replacing.title)
        } else {
            pendingRetarget = ExternalRetargetConfirmation(replacing, picked)
        }
    }

    /** 预览页点「更换目标作品」：读取最新作品列表后进入换目标选择页，原预览暂存保留。 */
    fun beginRetarget() {
        if (finishResult != null || retargetLoading) return
        val running = stage as? Stage.Running ?: return
        if (request == null) return
        retargetLoading = true
        retargetFetchError = null
        viewModelScope.launch {
            try {
                val cards = withContext(Dispatchers.IO) { repo.observeCards().first() }
                if (finishResult != null || stage != running) return@launch
                val original = ExternalTargetRef(running.comicId, running.title)
                val refreshed = cards.firstOrNull { it.comic.id == running.comicId }
                val originalGone = refreshed == null
                val notice = when {
                    originalGone ->
                        "原目标作品《${running.title}》已不存在（可能已删除或移入回收站），请重新选择目标作品；返回将取消本次请求"
                    refreshed!!.comic.title.trim() != running.title.trim() ->
                        "原目标《${running.title}》已改名为《${refreshed.comic.title}》，请确认目标作品；返回将保留当前预览"
                    else ->
                        "当前目标：《${running.title}》。选择其他作品后会重新扫描和查重；返回将保留当前预览"
                }
                query = ""
                pendingRetarget = null
                stage = Stage.PickTarget(cards = cards, notice = notice, replacing = original, originalGone = originalGone)
            } catch (e: Throwable) {
                if (finishResult == null) {
                    retargetFetchError = "读取作品列表失败：${e.message?.takeIf { it.isNotBlank() } ?: "未知错误"}，请重试"
                }
            } finally {
                retargetLoading = false
            }
        }
    }

    fun dismissRetargetFetchError() {
        retargetFetchError = null
    }

    fun dismissRetargetConfirm() {
        pendingRetarget = null
    }

    /** 确认更换为另一本作品：进入 Starting 触发 UI 按原请求重新扫描，仍停留预览等待用户确认。 */
    fun confirmRetarget() {
        val confirm = pendingRetarget ?: return
        pendingRetarget = null
        if (finishResult != null) return
        stage = Stage.Starting(confirm.target.comicId, confirm.target.title)
    }

    fun markRunning() {
        val s = stage as? Stage.Starting ?: return
        stage = Stage.Running(s.comicId, s.title)
    }

    fun filteredCards(): List<ComicCard> {
        val s = stage as? Stage.PickTarget ?: return emptyList()
        val q = query.trim()
        if (q.isEmpty()) return s.cards
        return s.cards.filter {
            it.comic.title.contains(q, ignoreCase = true) ||
                it.comic.description.contains(q, ignoreCase = true)
        }
    }

    fun finishCancelled() {
        if (finishResult != null) return
        pendingRetarget = null
        releaseLock()
        finishResult = ExternalOneClickImportContract.cancelled(requestId)
    }

    /** 外部 Activity 消费 finishResult 并回传后调用（释放外部互斥）。 */
    fun onResultConsumed() {
        releaseLock()
    }

    fun releaseLock() {
        if (lockHeld) {
            lockHeld = false
            ExternalImportSessionRegistry.release(sessionToken)
        }
    }

    override fun onCleared() {
        releaseLock()
        super.onCleared()
    }
}