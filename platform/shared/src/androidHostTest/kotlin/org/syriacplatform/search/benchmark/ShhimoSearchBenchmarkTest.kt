package org.syriacplatform.search.benchmark

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.syriacplatform.content.runtime.RuntimeContent
import org.syriacplatform.packageformat.loading.*
import org.syriacplatform.packagevalidation.compatibility.CoreCompatibilityDefaults
import org.syriacplatform.search.models.*
import org.syriacplatform.search.service.DefaultSearchService
import org.syriacplatform.search.normalization.TextNormalizer

class ShhimoSearchBenchmarkTest {
    @Test fun measureRealPackage() = runBlocking {
        val configured = System.getProperty("syriacplatform.search.benchmark.package")
            ?: return@runBlocking
        val root = File(configured).canonicalFile
        require(root.isDirectory) { "Package directory missing: $root" }
        val source = object : PackageSource {
            override suspend fun readBytesOrNull(path: String): ByteArray? =
                root.resolve(path).takeIf { it.isFile }?.readBytes()
        }
        val loaded = ApplicationPackageLoader(source).load(CoreCompatibilityDefaults.CURRENT)
        check(loaded is PackageLoadResult.Success) { "Package loading failed: $loaded" }
        val content = RuntimeContent.from(loaded.packageData)
        check(content.texts.isNotEmpty())
        val words = content.texts.flatMap {
            TextNormalizer.normalize(it.syriac, "syr").split(' ')
        }.filter { it.length >= 2 && it.all { ch -> ch.isLetter() } }
        val frequencies = words.groupingBy { it }.eachCount()
        val common = frequencies.maxByOrNull { it.value }!!.key
        val rare = frequencies.entries.firstOrNull { it.value == 1 }?.key ?: common
        val precise = content.texts.first { it.syriac.isNotBlank() }.syriac
        val service = DefaultSearchService(content)
        val queries = listOf(
            "common" to SearchQuery(common, languages = setOf("syr"), matchMode = SearchMatchMode.WHOLE_WORD),
            "rare" to SearchQuery(rare, languages = setOf("syr"), matchMode = SearchMatchMode.WHOLE_WORD),
            "absent" to SearchQuery("zzzzbenchmarknomatch", languages = setOf("syr")),
            "substring" to SearchQuery(common.take(2), languages = setOf("syr"), matchMode = SearchMatchMode.SUBSTRING),
            "canonical" to SearchQuery(common, languages = setOf("syr"), resultMode = SearchResultMode.CANONICAL),
            "precise" to SearchQuery(precise, languages = setOf("syr"), precision = SearchPrecision.PRECISE,
                resultMode = SearchResultMode.CANONICAL)
        )
        println("SEARCH_BENCHMARK texts=${content.texts.size} petgomos=${content.petgomos.size} items=${content.liturgicalItems.size} sequences=${content.prayerSequences.size}")
        fun elapsed(start: Long) = (System.nanoTime() - start) / 1_000_000.0
        for ((label, query) in queries) {
            val start = System.nanoTime()
            val first = service.search(query)
            val firstMs = elapsed(start)
            if (label == "absent") assertTrue(first.hits.isEmpty())
            if (label == "canonical" || label == "precise") assertTrue(first.hits.isNotEmpty())
            repeat(10) { service.search(query) }
            val samples = (1..50).map {
                val t = System.nanoTime()
                val page = service.search(query)
                val ms = elapsed(t)
                check(page == first)
                ms
            }.sorted()
            println("SEARCH_BENCHMARK case=$label firstMs=$firstMs p50Ms=${samples[24]} p95Ms=${samples[47]} maxMs=${samples.last()} pageHits=${first.hits.size} nextOffset=${first.nextOffset}")
        }
        service.clearPreparedContent()
    }
}
