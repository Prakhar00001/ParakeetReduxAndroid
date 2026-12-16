package com.parakeetredux.asr.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.parakeetredux.asr.data.SettingsRepository
import com.parakeetredux.asr.data.TranscriptDao
import com.parakeetredux.asr.data.TranscriptEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SearchMatchRange(val start: Int, val end: Int)

data class TranscriptReaderState(
    val entity: TranscriptEntity? = null,
    val fontSizeSp: Int = 18,
    val isSearchActive: Boolean = false,
    val searchQuery: String = "",
    val matches: List<SearchMatchRange> = emptyList(),
    val activeMatchIndex: Int = 0
)

class TranscriptViewModel(
    private val transcriptId: Long,
    private val transcriptDao: TranscriptDao,
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    private val _searchState = MutableStateFlow(Triple(false, "", 0))

    val uiState: StateFlow<TranscriptReaderState> = combine(
        transcriptDao.observeById(transcriptId),
        settingsRepository.settingsFlow,
        _searchState
    ) { entity, settings, (searchActive, query, activeIdx) ->
        val matches = if (searchActive && query.isNotBlank() && entity != null) {
            findMatches(entity.transcript, query)
        } else {
            emptyList()
        }
        val clampedIdx = if (matches.isEmpty()) 0 else activeIdx.coerceIn(0, matches.lastIndex)
        TranscriptReaderState(
            entity = entity,
            fontSizeSp = settings.transcriptFontSizeSp,
            isSearchActive = searchActive,
            searchQuery = query,
            matches = matches,
            activeMatchIndex = clampedIdx
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = TranscriptReaderState()
    )

    fun increaseFontSize() {
        val current = uiState.value.fontSizeSp
        viewModelScope.launch {
            settingsRepository.setTranscriptFontSize((current + 2).coerceAtMost(28))
        }
    }

    fun decreaseFontSize() {
        val current = uiState.value.fontSizeSp
        viewModelScope.launch {
            settingsRepository.setTranscriptFontSize((current - 2).coerceAtLeast(16))
        }
    }

    fun toggleSearch() {
        _searchState.update { (active, q, idx) ->
            if (active) Triple(false, "", 0) else Triple(true, q, idx)
        }
    }

    fun updateSearchQuery(query: String) {
        _searchState.update { (active, _, _) -> Triple(active, query, 0) }
    }

    fun nextMatch() {
        val count = uiState.value.matches.size
        if (count == 0) return
        _searchState.update { (active, q, idx) -> Triple(active, q, (idx + 1) % count) }
    }

    fun previousMatch() {
        val count = uiState.value.matches.size
        if (count == 0) return
        _searchState.update { (active, q, idx) -> Triple(active, q, if (idx - 1 < 0) count - 1 else idx - 1) }
    }

    fun renameTitle(newTitle: String) {
        val trimmed = newTitle.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            transcriptDao.updateTitle(transcriptId, trimmed)
        }
    }

    fun deleteTranscript(onDeleted: () -> Unit) {
        viewModelScope.launch {
            transcriptDao.deleteById(transcriptId)
            onDeleted()
        }
    }

    companion object {
        fun findMatches(text: String, query: String): List<SearchMatchRange> {
            if (query.isBlank() || text.isEmpty()) return emptyList()
            val results = ArrayList<SearchMatchRange>()
            var idx = text.indexOf(query, startIndex = 0, ignoreCase = true)
            while (idx >= 0) {
                results.add(SearchMatchRange(idx, idx + query.length))
                idx = text.indexOf(query, startIndex = idx + query.length.coerceAtLeast(1), ignoreCase = true)
            }
            return results
        }
    }

    class Factory(
        private val transcriptId: Long,
        private val transcriptDao: TranscriptDao,
        private val settingsRepository: SettingsRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return TranscriptViewModel(transcriptId, transcriptDao, settingsRepository) as T
        }
    }
}
