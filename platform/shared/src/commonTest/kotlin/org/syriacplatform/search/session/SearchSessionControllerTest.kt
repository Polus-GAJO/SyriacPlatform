package org.syriacplatform.search.session

import kotlin.test.*
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.syriacplatform.common.result.Result
import org.syriacplatform.common.types.*
import org.syriacplatform.search.models.*
import org.syriacplatform.search.presentation.*

@OptIn(ExperimentalCoroutinesApi::class)
class SearchSessionControllerTest {
    private fun row(id: Long) = SearchResultPresentation(
        SearchHit(SearchMatch(SearchContentRef.Text(TextId(id)), SearchField.TEXT, "syr")),
        "text $id", emptyList(), null
    )
    private fun page(id: Long, next: Int? = null) =
        Result.Success(SearchPresentationPage(listOf(row(id)), next))

    @Test fun blankSubmissionDoesNotCallSource() = runTest {
        var calls = 0
        val controller = SearchSessionController(SearchPresentationSource { calls++; page(1) }, this)
        controller.updateDraft(SearchQuery("  "))
        controller.submit()
        runCurrent()
        assertEquals(0, calls)
        assertEquals(SearchSessionStatus.IDLE, controller.state.value.status)
        controller.close()
    }

    @Test fun paginationUsesSubmittedFiltersAndPreservesScroll() = runTest {
        val queries = mutableListOf<SearchQuery>()
        val controller = SearchSessionController(SearchPresentationSource {
            queries.add(it)
            delay(10)
            if (it.offset == 0) page(1, 1) else page(2)
        }, this)
        val original = SearchQuery("peace", languages = setOf("en"))
        controller.updateDraft(original)
        controller.submit()
        assertEquals(SearchSessionStatus.LOADING, controller.state.value.status)
        advanceUntilIdle()
        controller.saveScroll(0, 24)
        controller.updateDraft(SearchQuery("hope", languages = setOf("fr")))
        controller.loadMore()
        controller.loadMore()
        assertEquals(SearchSessionStatus.LOADING_MORE, controller.state.value.status)
        assertEquals(listOf(row(1)), controller.state.value.results)
        advanceUntilIdle()
        assertEquals(listOf(original, original.copy(offset = 1)), queries)
        assertEquals(listOf(row(1), row(2)), controller.state.value.results)
        assertEquals(24, controller.state.value.scrollOffset)
        assertEquals("hope", controller.state.value.draft.text)
        assertNull(controller.state.value.nextOffset)
        controller.loadMore()
        advanceUntilIdle()
        assertEquals(2, queries.size)
        controller.close()
    }

    @Test fun newSearchCancelsOldAndRejectsLateResult() = runTest {
        var oldCancelled = false
        val controller = SearchSessionController(SearchPresentationSource {
            if (it.text == "old") {
                try { delay(1000) } catch (cancelled: CancellationException) {
                    oldCancelled = true
                    withContext(NonCancellable) { delay(100) }
                }
                page(1)
            } else page(2)
        }, this)
        controller.updateDraft(SearchQuery("old"))
        controller.submit()
        runCurrent()
        controller.updateDraft(SearchQuery("new"))
        controller.submit()
        advanceUntilIdle()
        assertTrue(oldCancelled)
        assertEquals(listOf(row(2)), controller.state.value.results)
        assertEquals("new", controller.state.value.submitted?.text)
        assertEquals(SearchSessionStatus.READY, controller.state.value.status)
        controller.close()
    }

    @Test fun failedFirstPageCanRetrySubmittedQuery() = runTest {
        val failure = PlatformError(ErrorCode.LOADING_FAILED)
        var calls = 0
        val queries = mutableListOf<SearchQuery>()
        val controller = SearchSessionController(SearchPresentationSource {
            queries.add(it)
            if (++calls == 1) Result.Failure(failure) else page(1)
        }, this)
        controller.updateDraft(SearchQuery("old"))
        controller.submit()
        advanceUntilIdle()
        assertEquals(SearchSessionStatus.FAILED, controller.state.value.status)
        assertEquals(failure, controller.state.value.error)
        controller.updateDraft(SearchQuery("new"))
        controller.retry()
        advanceUntilIdle()
        assertEquals(listOf("old", "old"), queries.map { it.text })
        assertEquals(listOf(row(1)), controller.state.value.results)
        assertNull(controller.state.value.error)
        controller.close()
    }

    @Test fun failedNextPagePreservesResultsAndRetriesOffset() = runTest {
        var attempts = 0
        val controller = SearchSessionController(SearchPresentationSource {
            if (it.offset == 0) page(1, 1)
            else if (++attempts == 1) Result.Failure(PlatformError(ErrorCode.LOADING_FAILED))
            else page(2)
        }, this)
        controller.updateDraft(SearchQuery("peace"))
        controller.submit()
        advanceUntilIdle()
        controller.saveScroll(0, 12)
        controller.loadMore()
        advanceUntilIdle()
        assertEquals(SearchSessionStatus.FAILED, controller.state.value.status)
        assertEquals(listOf(row(1)), controller.state.value.results)
        assertEquals(1, controller.state.value.nextOffset)
        controller.retry()
        advanceUntilIdle()
        assertEquals(listOf(row(1), row(2)), controller.state.value.results)
        assertEquals(12, controller.state.value.scrollOffset)
        assertEquals(SearchSessionStatus.READY, controller.state.value.status)
        controller.close()
    }

    @Test fun unexpectedFailureIsDistinctFromEmptyResults() = runTest {
        var fail = true
        val controller = SearchSessionController(SearchPresentationSource {
            if (fail) error("test failure")
            Result.Success(SearchPresentationPage(emptyList(), null))
        }, this)
        controller.updateDraft(SearchQuery("peace"))
        controller.submit()
        advanceUntilIdle()
        assertTrue(controller.state.value.unexpectedFailure)
        assertEquals(SearchSessionStatus.FAILED, controller.state.value.status)
        fail = false
        controller.retry()
        advanceUntilIdle()
        assertFalse(controller.state.value.unexpectedFailure)
        assertEquals(SearchSessionStatus.READY, controller.state.value.status)
        assertTrue(controller.state.value.results.isEmpty())
        controller.close()
    }

    @Test fun closeCancelsRequestAndClearsState() = runTest {
        var cancelled = false
        val controller = SearchSessionController(SearchPresentationSource {
            try { delay(1000); page(1) } finally { cancelled = true }
        }, this)
        controller.updateDraft(SearchQuery("peace"))
        controller.submit()
        runCurrent()
        controller.close()
        controller.close()
        advanceUntilIdle()
        assertTrue(cancelled)
        assertEquals(SearchSessionState(), controller.state.value)
        assertFailsWith<IllegalStateException> { controller.submit() }
    }

    @Test fun sourceCancellationDoesNotLeaveLoadingState() = runTest {
        val controller = SearchSessionController(SearchPresentationSource {
            throw CancellationException("source cancelled")
        }, this)
        controller.updateDraft(SearchQuery("peace"))
        controller.submit()
        advanceUntilIdle()
        assertEquals(SearchSessionStatus.IDLE, controller.state.value.status)
        controller.close()
    }
}
