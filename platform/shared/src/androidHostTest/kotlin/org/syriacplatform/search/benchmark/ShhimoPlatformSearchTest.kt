package org.syriacplatform.search.benchmark

import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.syriacplatform.bootstrap.PlatformBootstrap
import org.syriacplatform.bootstrap.PlatformDependencies
import org.syriacplatform.common.result.Result
import org.syriacplatform.common.types.RuntimeState
import org.syriacplatform.content.repository.ApplicationPackageContentRepository
import org.syriacplatform.packageformat.loading.*
import org.syriacplatform.packagevalidation.compatibility.CoreCompatibilityDefaults
import org.syriacplatform.search.models.*

class ShhimoPlatformSearchTest {
    @Test fun platformOwnsSearchService() = runBlocking {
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
        val search = assertNotNull(platform.search)
        try {
            assertEquals(RuntimeState.Ready, search.runtimeState)
            assertEquals(0, reads.get())
            assertTrue(platform.content.loadAllQolos() is Result.Success)
            val loadedReads = reads.get()
            assertTrue(loadedReads > 0)
            val result = search.search(SearchQuery("ܐ", matchMode = SearchMatchMode.SUBSTRING))
            check(result is Result.Success)
            assertTrue(result.data.hits.isNotEmpty())
            assertEquals(loadedReads, reads.get())
            println("PLATFORM_SEARCH reads=$loadedReads hits=${result.data.hits.size} lazyStartup=true")
        } finally {
            platform.shutdown()
        }
        assertEquals(RuntimeState.NotInitialized, search.runtimeState)
        assertFailsWith<CancellationException> { search.search(SearchQuery("test")) }
        println("PLATFORM_SEARCH shutdown=true")
    }
}
