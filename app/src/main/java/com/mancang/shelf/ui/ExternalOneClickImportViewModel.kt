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
        data class PickTarget(val cards: List<ComicCard>, val notice: String?) : Stage
        data class Starting(val comicId: Long, val title: String) : Stage
        data object Running : Stage
    }

    var stage by mutableStateOf<Stage>(Stage.Loading); private set
    var query by mutableStateOf(request?.bookTitle.orEmpty()); private set
    var finishResult by mutableStateOf<ExternalBatchAppendContract.BatchAppendResult?>(null); private set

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
                loadTargets(autoSelect = true)
            }
        }
    }

    fun switchToAuthorAndContinue() {
        if (stage !is Stage.Gate) return
        prefs.setMode(AppMode.AUTHOR)
        loadTargets(autoSelect = true)
    }

    fun cancelGate() = finishCancelled()

    fun cancelTarget() = finishCancelled()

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
            if (autoSelect) {
                val wanted = req.bookTitle.trim()
                val exact = cards.filter { it.comic.title.trim().equals(wanted, ignoreCase = true) }
                if (exact.size == 1) {
                    selectComic(exact.first())
                    return@launch
                }
            }
            stage = Stage.PickTarget(cards = cards, notice = pickNotice(req.bookTitle, cards))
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
        if (stage is Stage.Starting || stage is Stage.Running) return
        stage = Stage.Starting(card.comic.id, card.comic.title)
    }

    fun markRunning() {
        if (stage is Stage.Starting) stage = Stage.Running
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