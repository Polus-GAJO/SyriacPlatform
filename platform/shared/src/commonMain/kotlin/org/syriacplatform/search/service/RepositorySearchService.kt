package org.syriacplatform.search.service

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.syriacplatform.common.result.Result
import org.syriacplatform.content.runtime.RuntimeContentSource
import org.syriacplatform.search.models.SearchPage
import org.syriacplatform.search.models.SearchQuery

/** Lazy bridge to the shared immutable package snapshot.
 * The owning platform will manage shutdown in a subsequent integration step.
 */
class RepositorySearchService(
    private val source: RuntimeContentSource,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default
) {
    private val mutex = Mutex()
    private var delegate: DefaultSearchService? = null

    suspend fun search(query: SearchQuery): Result<SearchPage> = withContext(dispatcher) {
        if (query.text.isBlank() || query.fields.isEmpty()) {
            return@withContext Result.Success(SearchPage(emptyList()))
        }
        mutex.withLock {
            val service = delegate ?: when (val loaded = source.loadRuntimeContent()) {
                is Result.Success -> DefaultSearchService(loaded.data, dispatcher)
                    .also { delegate = it }
                is Result.Failure -> return@withLock loaded
            }
            Result.Success(service.search(query))
        }
    }

    /** Release search-owned caches, not the repository's original content. */
    suspend fun clearPreparedContent() {
        mutex.withLock {
            delegate = null
        }
    }
}
