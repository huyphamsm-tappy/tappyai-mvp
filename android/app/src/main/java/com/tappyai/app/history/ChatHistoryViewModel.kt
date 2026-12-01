package com.tappyai.app.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tappyai.app.history.data.ChatHistoryErrorMessages
import com.tappyai.app.history.data.ChatHistoryRepository
import com.tappyai.core.common.ClockProvider
import com.tappyai.core.common.UiState
import com.tappyai.core.logging.LoggerProvider
import com.tappyai.core.network.NetworkResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * State for the Chat History list, backed by `/api/conversations` (web chat workspace + iOS `ChatHistoryView`): the first page of 40,
 * "load more" for older pages (`?before=<updated_at of the last row>`), pin / archive / restore (PUT with only the flag, optimistic,
 * put back when the server refuses), the title search and the all / pinned / archived tabs (both on the rows already held).
 * A failed load shows the real error + a retry button; a failed delete has no toast (as on the web).
 */
@HiltViewModel
class ChatHistoryViewModel @Inject constructor(
    clock: ClockProvider,
    private val repository: ChatHistoryRepository,
    private val errorMessages: ChatHistoryErrorMessages,
    private val logger: LoggerProvider,
) : ViewModel() {

    val now: Long = clock.nowMillis()

    private val _uiState = MutableStateFlow<UiState<List<Conversation>>>(UiState.Loading)
    val uiState: StateFlow<UiState<List<Conversation>>> = _uiState.asStateFlow()

    /** The `updated_at` to ask the next, older page from; null when there is nothing older. */
    private val _nextCursor = MutableStateFlow<String?>(null)
    val nextCursor: StateFlow<String?> = _nextCursor.asStateFlow()

    private val _loadingMore = MutableStateFlow(false)
    val loadingMore: StateFlow<Boolean> = _loadingMore.asStateFlow()

    private val _segment = MutableStateFlow(HistorySegment.ALL)
    val segment: StateFlow<HistorySegment> = _segment.asStateFlow()

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    /** Groups the person folded shut. */
    private val _collapsed = MutableStateFlow<Set<HistoryGroupKey>>(emptySet())
    val collapsed: StateFlow<Set<HistoryGroupKey>> = _collapsed.asStateFlow()

    private var loadJob: Job? = null

    init {
        load()
    }

    fun retry() = load()

    fun setSegment(value: HistorySegment) { _segment.value = value }

    fun setQuery(value: String) { _query.value = value }

    fun toggleGroup(key: HistoryGroupKey) = _collapsed.update { if (key in it) it - key else it + key }

    private fun load() {
        loadJob?.cancel()
        _uiState.value = UiState.Loading
        loadJob = viewModelScope.launch {
            _uiState.value = when (val result = repository.getConversations()) {
                is NetworkResult.Success -> {
                    _nextCursor.value = HistoryFilter.nextCursor(result.data)
                    if (result.data.isEmpty()) UiState.Empty else UiState.Success(result.data)
                }
                is NetworkResult.Error -> {
                    logger.e(TAG, "Conversations load failed: ${result.error}")
                    UiState.Error(errorMessages.toUserMessage(result.error))
                }
            }
        }
    }

    /** The older page; a failure keeps what is shown and leaves the button to try again. */
    fun loadMore() {
        val cursor = _nextCursor.value ?: return
        if (_loadingMore.value) return
        val held = (_uiState.value as? UiState.Success)?.data ?: return
        _loadingMore.value = true
        viewModelScope.launch {
            when (val result = repository.getConversations(before = cursor)) {
                is NetworkResult.Success -> {
                    val all = HistoryFilter.appendPage(held = (_uiState.value as? UiState.Success)?.data ?: held, page = result.data)
                    _uiState.value = UiState.Success(all)
                    _nextCursor.value = HistoryFilter.nextCursor(result.data)
                }
                is NetworkResult.Error -> logger.e(TAG, "Older conversations load failed: ${result.error}")
            }
            _loadingMore.value = false
        }
    }

    /** Pin / unpin (only on a live row) and archive / restore. Optimistic: the list changes at once and goes back if the server refuses. */
    fun setFlags(id: String, pinned: Boolean? = null, archived: Boolean? = null) {
        val snapshot = (_uiState.value as? UiState.Success)?.data ?: return
        val before = snapshot.firstOrNull { it.id == id } ?: return
        replaceRow(before.copy(isPinned = pinned ?: before.isPinned, isArchived = archived ?: before.isArchived))
        viewModelScope.launch {
            val result = repository.setConversationFlags(id, pinned = pinned, archived = archived)
            if (result is NetworkResult.Error) {
                logger.e(TAG, "Pin/archive failed: ${result.error}")
                replaceRow(before)
            }
        }
    }

    private fun replaceRow(row: Conversation) {
        val data = (_uiState.value as? UiState.Success)?.data ?: return
        _uiState.value = UiState.Success(data.map { if (it.id == row.id) row else it })
    }

    /** No-ops outside [UiState.Success] — nothing to delete from a Loading/Error/Empty list. */
    fun delete(id: String) {
        val snapshot = (_uiState.value as? UiState.Success)?.data ?: return
        val updated = snapshot.filterNot { it.id == id }
        _uiState.value = if (updated.isEmpty()) UiState.Empty else UiState.Success(updated)
        viewModelScope.launch {
            val result = repository.deleteConversation(id)
            if (result is NetworkResult.Error) {
                logger.e(TAG, "Delete conversation failed: ${result.error}")
                _uiState.value = UiState.Success(snapshot)
            }
        }
    }

    private companion object {
        const val TAG = "ChatHistoryViewModel"
    }
}
