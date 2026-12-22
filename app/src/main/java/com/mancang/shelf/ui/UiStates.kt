package com.mancang.shelf.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * 2.1 页面状态保留：全部漫画 / 我的书架 / 我的 / 漫画详情 的搜索词、排序、展开状态与滚动位置
 * 提升保存在 ManCangRoot 中，进入详情、阅读、设置再返回时保持离开时的位置；
 * 删除项目导致位置失效时由列表自动回落到最近的有效位置。
 */
class AllComicsUiState {
    var searchActive by mutableStateOf(false)
    var query by mutableStateOf("")
    var firstIndex by mutableStateOf(0)
    var firstOffset by mutableStateOf(0)
    /** 首个可见作品 id，用于列表刷新（排序 / 增删）后尽量回到同一作品 */
    var firstComicId by mutableStateOf<Long?>(null)
}

class DetailUiState {
    var orderAsc by mutableStateOf(true)
    var searchActive by mutableStateOf(false)
    var query by mutableStateOf("")
    var descExpanded by mutableStateOf(false)
    var firstIndex by mutableStateOf(0)
    var firstOffset by mutableStateOf(0)
    var firstChapterId by mutableStateOf<Long?>(null)
}

class SimpleListState {
    var firstIndex by mutableStateOf(0)
    var firstOffset by mutableStateOf(0)
    var firstKey by mutableStateOf<Any?>(null)
}

class MainUiState {
    val allComics = AllComicsUiState()
    val shelf = SimpleListState()
    val profile = SimpleListState()
    private val details = HashMap<Long, DetailUiState>()
    fun detail(comicId: Long): DetailUiState = details.getOrPut(comicId) { DetailUiState() }
}