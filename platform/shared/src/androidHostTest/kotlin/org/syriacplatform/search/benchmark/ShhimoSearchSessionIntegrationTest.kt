package org.syriacplatform.search.benchmark

import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.syriacplatform.bootstrap.PlatformBootstrap
import org.syriacplatform.bootstrap.PlatformDependencies
import org.syriacplatform.common.result.Result
import org.syriacplatform.content.repository.ApplicationPackageContentRepository
import org.syriacplatform.packageformat.loading.*
import org.syriacplatform.packagevalidation.compatibility.CoreCompatibilityDefaults
import org.syriacplatform.search.models.*
import org.syriacplatform.search.session.*

class ShhimoSearchSessionIntegrationTest {
    @Test fun realPackageSessionUsesSharedStore() = runBlocking {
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
        val platform = PlatformBootstrap.create(PlatformDependencies(contentRepository = repository))
        val service = assertNotNull(platform.search)
        val controller = SearchSessionController(service, this)
        try {
            assertEquals(0, reads.get())
            val blank = service.searchPresentation(SearchQuery(""))
            assertTrue(blank is Result.Success && blank.data.results.isEmpty())
            assertEquals(0, reads.get())
            assertTrue(platform.content.loadAllQolos() is Result.Success)
            val store = (repository.loadRuntimeStore() as Result.Success).data
            val loadedReads = reads.get()
            val query = SearchQuery("ܐ", languages = setOf("syr"),
                fields = setOf(SearchField.TEXT), matchMode = SearchMatchMode.SUBSTRING)
            val raw = (service.search(query) as Result.Success).data
            assertEquals(50, raw.hits.size)
            controller.updateDraft(query)
            controller.submit()
            val first = withTimeout(30000) {
                controller.state.first { it.status == SearchSessionStatus.READY || it.status == SearchSessionStatus.FAILED }
            }
            assertEquals(SearchSessionStatus.READY, first.status, first.error.toString())
            assertEquals(raw.hits, first.results.map { it.hit })
            assertEquals(raw.nextOffset, first.nextOffset)
            assertTrue(first.results.all { result ->
                val ref = result.hit.match.content as SearchContentRef.Text
                result.originalText == store.index.textsById.getValue(ref.id).syriac &&
                    result.labels != null && result.matchedTexts.any { it.highlights.isNotEmpty() }
            })
            controller.saveScroll(4, 20)
            val offset = assertNotNull(first.nextOffset)
            val rawNext = (service.search(query.copy(offset = offset)) as Result.Success).data
            controller.loadMore()
            val second = withTimeout(30000) {
                controller.state.first { it.status == SearchSessionStatus.READY || it.status == SearchSessionStatus.FAILED }
            }
            assertEquals(SearchSessionStatus.READY, second.status, second.error.toString())
            assertEquals(raw.hits + rawNext.hits, second.results.map { it.hit })
            assertEquals(4, second.scrollIndex)
            assertEquals(20, second.scrollOffset)
            assertSame(store, (repository.loadRuntimeStore() as Result.Success).data)
            assertEquals(loadedReads, reads.get())
            println("SEARCH_SESSION reads=$loadedReads first=${first.results.size} total=${second.results.size} sharedStore=true highlights=true scrollRetained=true")
        } finally {
            controller.close()
            platform.shutdown()
        }
        assertEquals(SearchSessionState(), controller.state.value)
        assertFailsWith<CancellationException> { service.searchPresentation(SearchQuery("test")) }
    }

    @Test fun presentationPreservesPackageFailure() = runBlocking {
        val repository = ApplicationPackageContentRepository(
            ApplicationPackageLoader(object : PackageSource {
                override suspend fun readBytesOrNull(path: String): ByteArray? = null
            }), CoreCompatibilityDefaults.CURRENT
        )
        val platform = PlatformBootstrap.create(PlatformDependencies(contentRepository = repository))
        try {
            val service = assertNotNull(platform.search)
            val query = SearchQuery("ܐ")
            val raw = assertIs<Result.Failure>(service.search(query))
            val presented = assertIs<Result.Failure>(service.searchPresentation(query))
            assertEquals(raw.error.code, presented.error.code)
        } finally {
            platform.shutdown()
        }
    }
}
