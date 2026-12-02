package org.syriacplatform.search.benchmark

import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.*
import kotlinx.coroutines.*
import org.syriacplatform.common.result.Result
import org.syriacplatform.content.repository.ApplicationPackageContentRepository
import org.syriacplatform.packageformat.loading.*
import org.syriacplatform.packagevalidation.compatibility.CoreCompatibilityDefaults
import org.syriacplatform.search.models.*
import org.syriacplatform.search.service.RepositorySearchService

class ShhimoRepositorySearchIntegrationTest {
    @Test fun searchReusesValidatedContent() = runBlocking {
        val path = System.getProperty("syriacplatform.search.benchmark.package") ?: return@runBlocking
        val root = File(path)
        val reads = AtomicInteger()
        val repository = ApplicationPackageContentRepository(
            ApplicationPackageLoader(object : PackageSource {
                override suspend fun readBytesOrNull(path: String): ByteArray? {
                    reads.incrementAndGet()
                    return root.resolve(path).takeIf { it.isFile }?.readBytes()
                }
            }), CoreCompatibilityDefaults.CURRENT
        )
        val search = RepositorySearchService(repository)
        assertEquals(0, reads.get())
        assertEquals(Result.Success(SearchPage(emptyList())), search.search(SearchQuery(" ")))
        assertEquals(0, reads.get())
        val original = repository.loadRuntimeContent()
        check(original is Result.Success)
        val initialReads = reads.get()
        assertTrue(initialReads > 0)
        val query = SearchQuery("ܐ", matchMode = SearchMatchMode.SUBSTRING)
        val pages = List(8) { async(Dispatchers.Default) { search.search(query) } }.awaitAll()
        val first = pages.first()
        check(first is Result.Success)
        assertTrue(first.data.hits.isNotEmpty())
        pages.forEach { assertEquals(first, it) }
        assertEquals(initialReads, reads.get())
        search.clearPreparedContent()
        assertEquals(first, search.search(query))
        assertEquals(initialReads, reads.get())
        val after = repository.loadRuntimeContent()
        check(after is Result.Success)
        assertSame(original.data, after.data)
        assertEquals(initialReads, reads.get())
        println("SEARCH_BRIDGE reads=$initialReads concurrentQueries=8 hits=${first.data.hits.size} sharedSnapshot=true clearAndReuse=true")
    }

    @Test fun packageFailureIsNotAnEmptySearchResult() = runBlocking {
        val repository = ApplicationPackageContentRepository(
            ApplicationPackageLoader(object : PackageSource {
                override suspend fun readBytesOrNull(path: String): ByteArray? = null
            }), CoreCompatibilityDefaults.CURRENT
        )
        val expected = repository.loadRuntimeContent()
        check(expected is Result.Failure)
        assertEquals(expected, RepositorySearchService(repository).search(SearchQuery("test")))
    }
}
