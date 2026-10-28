package com.qihe.clipflow.ui.history

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.qihe.clipflow.data.local.AppDatabase
import com.qihe.clipflow.data.local.HistoryEntity
import com.qihe.clipflow.data.repository.HistoryRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** 历史分栏：视频解析与音乐解析各自独立。 */
/** 音乐历史在 history 表里的 platform 标记，与 MusicViewModel 写入时保持一致。 */
const val MUSIC_PLATFORM = "music"

enum class HistoryTab(val key: String, val label: String) {
    VIDEO("video", "视频"),
    MUSIC("music", "音乐"),
}

data class HistoryUiState(
    val items: List<HistoryEntity> = emptyList(),
    val tab: HistoryTab = HistoryTab.VIDEO,
    val isSelectionMode: Boolean = false,
    val selectedIds: Set<Long> = emptySet(),
    val searchQuery: String = "",
    val showDeleteConfirm: Boolean = false,
    val toastMessage: String? = null
)

@kotlin.OptIn(kotlinx.coroutines.FlowPreview::class)
class HistoryViewModel(
    application: Application,
    initialTab: HistoryTab = HistoryTab.VIDEO,
) : AndroidViewModel(application) {

    private val app = application
    private val historyRepository = HistoryRepository(
        AppDatabase.getInstance(application).historyDao()
    )

    private val _uiState = MutableStateFlow(HistoryUiState(tab = initialTab))
    val uiState: StateFlow<HistoryUiState> = _uiState

    private val _searchQuery = MutableStateFlow("")
    private val _tab = MutableStateFlow(initialTab)

    init {
        viewModelScope.launch {
            combine(_searchQuery.debounce(250), _tab) { query, tab -> query to tab }
                .flatMapLatest { (query, tab) ->
                    val source = if (query.isBlank()) historyRepository.getAll()
                    else historyRepository.search(query)
                    source.map { items ->
                        // 音乐记录用 platform = "music" 标记，与视频平台互斥。
                        items.filter { item ->
                            val isMusic = item.platform == MUSIC_PLATFORM || item.platform == "netease"
                            if (tab == HistoryTab.MUSIC) isMusic else !isMusic
                        }
                    }
                }
                .collect { items ->
                    _uiState.value = _uiState.value.copy(items = items)
                }
        }
    }

    fun selectTab(tab: HistoryTab) {
        if (_tab.value == tab) return
        _tab.value = tab
        // 切栏后原来的选择没有意义了。
        _uiState.value = _uiState.value.copy(
            tab = tab,
            selectedIds = emptySet(),
            isSelectionMode = false,
        )
    }

    fun toggleSelectionMode() {
        val current = _uiState.value
        _uiState.value = current.copy(
            isSelectionMode = !current.isSelectionMode,
            selectedIds = emptySet()
        )
    }

    fun toggleItemSelection(id: Long) {
        val current = _uiState.value
        val newSelected = if (id in current.selectedIds) current.selectedIds - id
        else current.selectedIds + id
        _uiState.value = current.copy(selectedIds = newSelected)
    }

    fun selectAll() {
        val current = _uiState.value
        _uiState.value = current.copy(selectedIds = current.items.map { it.id }.toSet())
    }

    fun clearSelection() {
        _uiState.value = _uiState.value.copy(selectedIds = emptySet())
    }

    fun requestDelete() {
        if (_uiState.value.selectedIds.isNotEmpty())
            _uiState.value = _uiState.value.copy(showDeleteConfirm = true)
    }

    fun confirmDelete() {
        viewModelScope.launch {
            historyRepository.deleteByIds(_uiState.value.selectedIds.toList())
            _uiState.value = _uiState.value.copy(
                showDeleteConfirm = false, isSelectionMode = false, selectedIds = emptySet()
            )
        }
    }

    fun cancelDelete() {
        _uiState.value = _uiState.value.copy(showDeleteConfirm = false)
    }

    fun onSearch(query: String) {
        // LIKE 通配符需要转义，否则输入 % 或 _ 会命中全部/任意字符。
        _searchQuery.value = query
            .replace("\\", "\\\\")
            .replace("%", "\\%")
            .replace("_", "\\_")
        _uiState.value = _uiState.value.copy(searchQuery = query)
    }
    fun clearToast() {
        _uiState.value = _uiState.value.copy(toastMessage = null)
    }

    // ========== 导出 ==========

    fun exportSelected(exportUri: Uri) {
        viewModelScope.launch {
            try {
                val selected = _uiState.value.items.filter { it.id in _uiState.value.selectedIds }
                withContext(Dispatchers.IO) {
                    val jsonArray = JSONArray()
                    selected.forEach { item ->
                        jsonArray.put(JSONObject().apply {
                            put("url", item.url)
                            put("title", item.title)
                            put("platform", item.platform)
                            put("coverUrl", item.coverUrl ?: "")
                            put("authorName", item.authorName ?: "")
                            put("contentType", item.contentType ?: "")
                            put("timestamp", item.timestamp)
                        })
                    }
                    app.contentResolver.openOutputStream(exportUri)?.use { output ->
                        output.write(jsonArray.toString(2).toByteArray())
                    } ?: throw IllegalStateException("无法写入导出文件")
                }
                _uiState.value = _uiState.value.copy(
                    toastMessage = "已导出 ${selected.size} 条记录",
                    isSelectionMode = false,
                    selectedIds = emptySet()
                )
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(toastMessage = "导出失败: ${e.message}")
            }
        }
    }

    fun importFromUri(importUri: Uri) {
        viewModelScope.launch {
            try {
                val (imported, skipped) = withContext(Dispatchers.IO) {
                    val jsonText = app.contentResolver.openInputStream(importUri)
                        ?.bufferedReader()
                        ?.use { it.readText() }
                        ?: throw IllegalStateException("无法读取文件")
                    val jsonArray = JSONArray(jsonText)
                    val knownUrls = historyRepository.getAllUrls().toHashSet()
                    var importedCount = 0
                    var skippedCount = 0
                    for (i in 0 until jsonArray.length()) {
                        val obj = jsonArray.getJSONObject(i)
                        val url = obj.getString("url")
                        if (url.isBlank() || !knownUrls.add(url)) {
                            skippedCount++
                            continue
                        }
                        historyRepository.insert(
                            HistoryEntity(
                                url = url,
                                title = obj.optString("title", ""),
                                platform = obj.getString("platform"),
                                coverUrl = obj.optString("coverUrl", "").ifEmpty { null },
                                authorName = obj.optString("authorName", "").ifEmpty { null },
                                contentType = obj.optString("contentType", "").ifEmpty { null },
                                timestamp = obj.optLong("timestamp", System.currentTimeMillis())
                            )
                        )
                        importedCount++
                    }
                    importedCount to skippedCount
                }
                _uiState.value = _uiState.value.copy(
                    toastMessage = if (skipped > 0) {
                        "已导入 $imported 条，跳过重复 $skipped 条"
                    } else {
                        "已导入 $imported 条记录"
                    }
                )
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(toastMessage = "导入失败: ${e.message}")
            }
        }
    }
}
