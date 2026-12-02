package org.syriacplatform.search.service

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.cancel
import org.syriacplatform.common.result.Result
import org.syriacplatform.common.types.RuntimeState
import org.syriacplatform.kernel.ServiceMetadata
import org.syriacplatform.content.runtime.RuntimeContentSource
import org.syriacplatform.search.models.SearchPage
import org.syriacplatform.search.models.SearchQuery

/** Lazy bridge with a terminal, non-blocking shutdown. */
class RepositorySearchService(
    private val source: RuntimeContentSource,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default
) : PlatformSearchService {
    override val metadata = ServiceMetadata("Search Service", "1.0")
    private val initialized = kotlinx.coroutines.flow.MutableStateFlow(false)
    override val runtimeState: RuntimeState
        get() = if (initialized.value && lifetime.isActive) RuntimeState.Ready
                else RuntimeState.NotInitialized

    override fun initialize() {
        check(lifetime.isActive) { "Search service is closed" }
        initialized.value = true
    }

    private val mutex = Mutex()
    private var delegate: DefaultSearchService? = null

    private val lifetime = SupervisorJob()
    private val scope = CoroutineScope(lifetime + dispatcher)

    init {
        // Completion runs only after all owned operations have finished.
        lifetime.invokeOnCompletion { delegate = null }
    }

    private suspend fun <T> ownedOperation(block: suspend () -> T): T {
        currentCoroutineContext().ensureActive()
        val operation = scope.async { block() }
        try {
            return operation.await()
        } finally {
            operation.cancel()
        }
    }

    override suspend fun search(query: SearchQuery): Result<SearchPage> = ownedOperation {
        if (query.text.isBlank() || query.fields.isEmpty()) {
            return@ownedOperation Result.Success(SearchPage(emptyList()))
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
    override suspend fun clearPreparedContent() = ownedOperation {
        mutex.withLock {
            delegate = null
        }
    }

    /** Cancel active and queued operations without blocking the caller. */
    override fun shutdown() {
        lifetime.cancel()
    }

}
