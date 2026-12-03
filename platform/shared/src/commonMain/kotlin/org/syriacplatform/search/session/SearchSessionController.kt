package org.syriacplatform.search.session

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.syriacplatform.common.result.Result
import org.syriacplatform.common.types.PlatformError
import org.syriacplatform.search.models.SearchQuery
import org.syriacplatform.search.service.PlatformSearchService
import org.syriacplatform.search.presentation.SearchPresentationSource
import org.syriacplatform.search.presentation.SearchResultPresentation

enum class SearchSessionStatus { IDLE, LOADING, READY, LOADING_MORE, FAILED }

data class SearchSessionState(
    val draft: SearchQuery = SearchQuery("", matchMode = org.syriacplatform.search.models.SearchMatchMode.SUBSTRING),
    val submitted: SearchQuery? = null,
    val results: List<SearchResultPresentation> = emptyList(),
    val nextOffset: Int? = null,
    val status: SearchSessionStatus = SearchSessionStatus.IDLE,
    val error: PlatformError? = null,
    val unexpectedFailure: Boolean = false,
    val scrollIndex: Int = 0,
    val scrollOffset: Int = 0
)

/** UI-thread confined controller. The owning application supplies its session scope. */
class SearchSessionController(
    private val source: SearchPresentationSource,
    private val scope: CoroutineScope
) {
    constructor(service: PlatformSearchService, scope: CoroutineScope) :
        this(SearchPresentationSource { query -> service.searchPresentation(query) }, scope)

    private val mutableState = MutableStateFlow(SearchSessionState())
    val state: StateFlow<SearchSessionState> = mutableState.asStateFlow()
    private var request: Job? = null
    private var generation = 0L
    private var closed = false

    fun updateDraft(query: SearchQuery) {
        check(!closed)
        mutableState.value = mutableState.value.copy(draft = query.copy(offset = 0))
    }

    fun submit() {
        check(!closed)
        val query = mutableState.value.draft.copy(offset = 0)
        generation++
        request?.cancel()
        mutableState.value = SearchSessionState(draft = query, submitted = query)
        if (query.text.isBlank() || query.fields.isEmpty()) return
        load(query, append = false)
    }

    fun loadMore() {
        check(!closed)
        val current = mutableState.value
        if (current.status != SearchSessionStatus.READY && current.status != SearchSessionStatus.FAILED) return
        val query = current.submitted ?: return
        val offset = current.nextOffset ?: return
        load(query.copy(offset = offset), append = true)
    }

    /** Retry the submitted query, not the potentially edited draft. */
    fun retry() {
        check(!closed)
        val current = mutableState.value
        if (current.status != SearchSessionStatus.FAILED) return
        val query = current.submitted ?: return
        val offset = current.nextOffset
        load(query.copy(offset = offset ?: 0), append = offset != null)
    }

    fun saveScroll(index: Int, offset: Int) {
        check(!closed)
        require(index >= 0 && offset >= 0)
        mutableState.value = mutableState.value.copy(scrollIndex = index, scrollOffset = offset)
    }

    private fun load(query: SearchQuery, append: Boolean) {
        val token = ++generation
        mutableState.value = mutableState.value.copy(
            status = if (append) SearchSessionStatus.LOADING_MORE else SearchSessionStatus.LOADING,
            error = null, unexpectedFailure = false
        )
        request = scope.launch {
            try {
                val result = source.search(query)
                ensureActive()
                if (token != generation || closed) return@launch
                val current = mutableState.value
                mutableState.value = when (result) {
                    is Result.Success -> current.copy(
                        results = if (append) current.results + result.data.results else result.data.results,
                        nextOffset = result.data.nextOffset,
                        status = SearchSessionStatus.READY
                    )
                    is Result.Failure -> current.copy(status = SearchSessionStatus.FAILED, error = result.error)
                }
            } catch (cancelled: CancellationException) {
                if (token == generation && !closed) {
                    mutableState.value = mutableState.value.copy(
                        status = if (append) SearchSessionStatus.READY else SearchSessionStatus.IDLE
                    )
                }
                throw cancelled
            } catch (error: Exception) {
                if (token == generation && !closed) {
                    mutableState.value = mutableState.value.copy(
                        status = SearchSessionStatus.FAILED, unexpectedFailure = true
                    )
                }
            }
        }
    }

    fun close() {
        if (closed) return
        closed = true
        generation++
        request?.cancel()
        request = null
        mutableState.value = SearchSessionState()
    }
}
