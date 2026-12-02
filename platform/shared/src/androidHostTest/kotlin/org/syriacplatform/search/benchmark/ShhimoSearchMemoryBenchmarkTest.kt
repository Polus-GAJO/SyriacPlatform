package org.syriacplatform.search.benchmark

import java.io.File
import kotlin.test.Test
import kotlinx.coroutines.runBlocking
import org.syriacplatform.content.runtime.RuntimeContent
import org.syriacplatform.packageformat.loading.*
import org.syriacplatform.packagevalidation.compatibility.CoreCompatibilityDefaults
import org.syriacplatform.search.models.*
import org.syriacplatform.search.service.DefaultSearchService

class ShhimoSearchMemoryBenchmarkTest {
    // Approximate process-wide live heap, not allocation volume or peak heap.
    private fun heapBytes(): Long {
        val runtime = Runtime.getRuntime()
        return List(5) {
            System.gc()
            Thread.sleep(100)
            runtime.totalMemory() - runtime.freeMemory()
        }.sorted()[2]
    }

    private fun measure(label: String, content: RuntimeContent, word: String) {
        val service = DefaultSearchService(content)
        val canonical = SearchQuery(word, resultMode = SearchResultMode.CANONICAL,
            matchMode = SearchMatchMode.SUBSTRING)
        val contextual = canonical.copy(resultMode = SearchResultMode.LITURGICAL)
        val precise = canonical.copy(precision = SearchPrecision.PRECISE)
        val a = heapBytes()
        check(runBlocking { service.search(canonical) }.hits.isNotEmpty())
        val b = heapBytes()
        check(runBlocking { service.search(contextual) }.hits.isNotEmpty())
        val c = heapBytes()
        runBlocking { service.search(precise) }
        val d = heapBytes()
        runBlocking { service.clearPreparedContent() }
        val e = heapBytes()
        // Keep the original content and service live through the final measurement.
        java.lang.ref.Reference.reachabilityFence(content)
        java.lang.ref.Reference.reachabilityFence(service)
        println("SEARCH_MEMORY scenario=$label baselineBytes=$a normalBytes=$b relationshipsBytes=$c preciseBytes=$d clearedBytes=$e")
        println("SEARCH_MEMORY scenario=$label normalDelta=${b-a} relationshipDelta=${c-b} preciseDelta=${d-c} totalDelta=${d-a} clearedDelta=${e-a}")
    }

    @Test fun measureRetainedHeap() {
        val path = System.getProperty("syriacplatform.search.benchmark.package") ?: return
        val root = File(path)
        val loaded = runBlocking { ApplicationPackageLoader(object : PackageSource {
            override suspend fun readBytesOrNull(path: String): ByteArray? =
                root.resolve(path).takeIf { it.isFile }?.readBytes()
        }).load(CoreCompatibilityDefaults.CURRENT) }
        check(loaded is PackageLoadResult.Success) { "Package loading failed: $loaded" }
        val base = RuntimeContent.from(loaded.packageData)
        val word = "ܐ"
        // Warm the code paths before taking any heap baseline.
        val warm = DefaultSearchService(base)
        runBlocking { warm.search(SearchQuery(word, matchMode = SearchMatchMode.SUBSTRING)) }
        runBlocking { warm.search(SearchQuery(word, precision = SearchPrecision.PRECISE,
            matchMode = SearchMatchMode.SUBSTRING)) }
        runBlocking { warm.clearPreparedContent() }
        val generator = ShhimoScalabilityBenchmarkTest()
        repeat(3) { trial ->
            measure("real-trial-${trial+1}", base, word)
            for (factor in listOf(1, 2, 5, 10)) {
                measure("synthetic-${factor}x-trial-${trial+1}", generator.scaled(base, factor), "peace")
            }
        }
    }
}
