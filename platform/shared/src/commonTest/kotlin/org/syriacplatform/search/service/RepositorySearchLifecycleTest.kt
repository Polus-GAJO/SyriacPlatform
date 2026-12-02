package org.syriacplatform.search.service

import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import kotlin.test.*
import org.syriacplatform.common.result.Result
import org.syriacplatform.content.runtime.RuntimeContent
import org.syriacplatform.content.runtime.RuntimeContentSource
import org.syriacplatform.search.models.SearchQuery

@OptIn(ExperimentalCoroutinesApi::class)
class RepositorySearchLifecycleTest {
    @Test fun shutdownCancelsActiveAndQueuedRequests() = runTest {
        val started = CompletableDeferred<Unit>()
        val stopped = CompletableDeferred<Unit>()
        var loads = 0
        val source = object : RuntimeContentSource {
            override suspend fun loadRuntimeContent(): Result<RuntimeContent> {
                loads++
                started.complete(Unit)
                try { awaitCancellation() } finally { stopped.complete(Unit) }
            }
        }
        val service = RepositorySearchService(source, StandardTestDispatcher(testScheduler))
        val first = async { service.search(SearchQuery("test")) }
        started.await()
        val second = async { service.search(SearchQuery("other")) }
        runCurrent()
        service.shutdown()
        service.shutdown()
        assertFailsWith<CancellationException> { first.await() }
        assertFailsWith<CancellationException> { second.await() }
        stopped.await()
        assertFailsWith<CancellationException> { service.search(SearchQuery("test")) }
        assertEquals(1, loads)
    }

    @Test fun callerCancellationDoesNotCloseService() = runTest {
        var loads = 0
        val source = object : RuntimeContentSource {
            override suspend fun loadRuntimeContent(): Result<RuntimeContent> {
                loads++
                awaitCancellation()
            }
        }
        val service = RepositorySearchService(source, StandardTestDispatcher(testScheduler))
        try {
            val first = launch { service.search(SearchQuery("test")) }
            runCurrent()
            first.cancelAndJoin()
            runCurrent()
            val second = launch { service.search(SearchQuery("other")) }
            runCurrent()
            assertEquals(2, loads)
            second.cancelAndJoin()
        } finally {
            service.shutdown()
        }
    }
}
