package org.syriacplatform.search.benchmark

import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.assertSame
import kotlinx.coroutines.*
import org.syriacplatform.common.result.Result
import org.syriacplatform.content.repository.ApplicationPackageContentRepository
import org.syriacplatform.packageformat.loading.*
import org.syriacplatform.packagevalidation.compatibility.CoreCompatibilityDefaults

class ShhimoConcurrentContentLoadTest {
    @Test fun concurrentRequestsShareValidatedContent() = runBlocking {
        val path = System.getProperty("syriacplatform.search.benchmark.package") ?: return@runBlocking
        val root = File(path)
        fun repository(reads: ConcurrentHashMap<String, AtomicInteger>) =
            ApplicationPackageContentRepository(
                ApplicationPackageLoader(object : PackageSource {
                    override suspend fun readBytesOrNull(path: String): ByteArray? {
                        reads.computeIfAbsent(path) { AtomicInteger() }.incrementAndGet()
                        delay(5)
                        return root.resolve(path).takeIf { it.isFile }?.readBytes()
                    }
                }), CoreCompatibilityDefaults.CURRENT
            )
        val baselineReads = ConcurrentHashMap<String, AtomicInteger>()
        val baseline = repository(baselineReads).loadAllQolos()
        check(baseline is Result.Success)
        assertTrue(baseline.data.isNotEmpty())
        val concurrentReads = ConcurrentHashMap<String, AtomicInteger>()
        val shared = repository(concurrentReads)
        val gate = CompletableDeferred<Unit>()
        val jobs = List(16) {
            async(Dispatchers.Default) {
                gate.await()
                shared.loadAllQolos()
            }
        }
        gate.complete(Unit)
        val results = jobs.awaitAll().map {
            check(it is Result.Success)
            it.data
        }
        results.forEach { assertSame(results.first(), it) }
        assertEquals(baseline.data, results.first())
        val expected = baselineReads.mapValues { it.value.get() }
        assertEquals(expected, concurrentReads.mapValues { it.value.get() })
        val later = shared.loadAllQolos()
        check(later is Result.Success)
        assertSame(results.first(), later.data)
        assertEquals(expected, concurrentReads.mapValues { it.value.get() })
        println("CONTENT_CONCURRENCY requests=16 uniquePaths=${expected.size} reads=${expected.values.sum()} sharedIdentity=true cachedRead=true")
    }
}
