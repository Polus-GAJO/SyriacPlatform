package org.syriacplatform.content.library

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class InstalledOccasionRegistryTest {
    private class MemoryPersistence : InstalledOccasionRegistryPersistence {
        var content: String? = null
        var fail = false
        var writes = 0
        val started = CompletableDeferred<Unit>()
        var permit: CompletableDeferred<Unit>? = null

        override suspend fun read() = content

        override suspend fun writeAtomically(content: String) {
            started.complete(Unit)
            permit?.await()
            check(!fail) { "Simulated write failure before commit." }
            this.content = content
            writes++
        }
    }

    private fun record(id: Long, version: String = "revision-a", token: Int = id.toInt(),
                       packageId: String = "occasion-$id") =
        InstalledOccasionRecord(OccasionPackageRevision(packageId, id, version),
            token.toString(16).padStart(32, '0'), "Occasion $id")

    private fun available(record: InstalledOccasionRecord, sort: Long? = null) =
        OccasionCatalogEntry(record.revision, record.displayTitle, authoredSort = sort)

    @Test
    fun durableInstallReplaceRemoveAndExplicitOrder() = runTest {
        val persistence = MemoryPersistence()
        val registry = InstalledOccasionRegistry(persistence)
        val a = record(370)
        val b = record(378)
        val c = record(379)
        assertTrue(registry.snapshot().isEmpty())
        assertNull(persistence.content)
        registry.install(a)
        registry.install(b)
        registry.install(c)
        assertEquals(listOf(a, b, c), InstalledOccasionRegistry(persistence).snapshot())

        val a2 = record(370, "revision-b", 1000)
        registry.replace(a, a2)
        assertEquals(listOf(a2, b, c), registry.snapshot())
        registry.remove(b)
        assertEquals(listOf(a2, c), InstalledOccasionRegistry(persistence).snapshot())
        assertEquals(listOf(a.rootToken), InstalledOccasionRegistry(persistence).pendingRemovals())
        assertEquals(5, persistence.writes)
    }

    @Test
    fun removalIntentCommitsWithExactRecordAndSurvivesRestart() = runTest {
        val persistence = MemoryPersistence()
        val registry = InstalledOccasionRegistry(persistence)
        val a = record(370)
        val b = record(379)
        registry.install(a)
        registry.install(b)
        val before = persistence.content
        persistence.fail = true
        assertFailsWith<IllegalStateException> { registry.removeAndScheduleCleanup(a) }
        assertEquals(before, persistence.content)
        assertEquals(listOf(a, b), registry.snapshot())
        assertTrue(registry.pendingRemovals().isEmpty())

        persistence.fail = false
        registry.removeAndScheduleCleanup(a)
        val restarted = InstalledOccasionRegistry(persistence)
        assertEquals(listOf(b), restarted.snapshot())
        assertEquals(listOf(a.rootToken), restarted.pendingRemovals())
        assertFailsWith<IllegalStateException> { restarted.removeAndScheduleCleanup(a) }
        assertFailsWith<IllegalArgumentException> { restarted.install(a) }
        val newA = record(370, token = 1000)
        restarted.install(newA)
        persistence.fail = true
        assertFailsWith<IllegalStateException> { restarted.acknowledgeRemoval(a.rootToken) }
        assertEquals(listOf(a.rootToken), restarted.pendingRemovals())
        persistence.fail = false
        restarted.acknowledgeRemoval(a.rootToken)
        val finalRegistry = InstalledOccasionRegistry(persistence)
        assertEquals(listOf(b, newA), finalRegistry.snapshot())
        assertTrue(finalRegistry.pendingRemovals().isEmpty())
        assertTrue("pendingRemovals" !in requireNotNull(persistence.content))
    }

    @Test
    fun successiveReplacementsAtomicallyQueueOnlyPreviouslyCommittedRoots() = runTest {
        val p = MemoryPersistence()
        val registry = InstalledOccasionRegistry(p)
        val a = record(370)
        val b = record(379)
        val a2 = record(370, "revision-b", 1000)
        val a3 = record(370, "revision-c", 1001)
        registry.install(a)
        registry.install(b)
        val initialDocument = p.content

        p.fail = true
        assertFailsWith<IllegalStateException> { registry.replace(a, a2) }
        assertEquals(initialDocument, p.content)
        assertEquals(listOf(a, b), registry.snapshot())
        assertTrue(registry.pendingRemovals().isEmpty())
        p.fail = false
        registry.replace(a, a2)
        assertEquals(listOf(a.rootToken), registry.pendingRemovals())

        // The old token remains reserved until cleanup. A failed replacement
        // neither changes the active record nor adds another retired token.
        assertFailsWith<IllegalArgumentException> {
            registry.replace(a2, a3.copy(rootToken = a.rootToken))
        }
        assertFailsWith<IllegalStateException> { registry.replace(a, a3) }
        assertEquals(listOf(a2, b), registry.snapshot())
        assertEquals(listOf(a.rootToken), registry.pendingRemovals())
        registry.replace(a2, a3)

        val restarted = InstalledOccasionRegistry(p)
        assertEquals(listOf(a3, b), restarted.snapshot())
        assertEquals(listOf(a.rootToken, a2.rootToken), restarted.pendingRemovals())
        assertFailsWith<IllegalStateException> { restarted.acknowledgeRemoval(a3.rootToken) }
        restarted.acknowledgeRemoval(a.rootToken)
        assertEquals(listOf(a2.rootToken), restarted.pendingRemovals())
        restarted.acknowledgeRemoval(a2.rootToken)
        assertTrue(restarted.pendingRemovals().isEmpty())
        assertEquals(listOf(a3, b), InstalledOccasionRegistry(p).snapshot())
    }

    @Test
    fun noImplicitOverwriteOrCrossIdentityReplacement() = runTest {
        val p = MemoryPersistence()
        val registry = InstalledOccasionRegistry(p)
        val a = record(370)
        val b = record(378)
        registry.install(a)
        registry.install(b)
        val before = p.content
        assertFailsWith<IllegalStateException> { registry.install(a) }
        assertFailsWith<IllegalStateException> {
            registry.install(record(370, "revision-b", 111, "other-package"))
        }
        assertFailsWith<IllegalStateException> {
            registry.install(record(999, token = 999, packageId = a.revision.packageId))
        }
        assertFailsWith<IllegalArgumentException> {
            registry.install(record(379, token = 370))
        }
        assertFailsWith<IllegalArgumentException> { registry.replace(a, b) }
        assertFailsWith<IllegalArgumentException> { registry.replace(a, a.copy(rootToken = b.rootToken)) }
        assertFailsWith<IllegalArgumentException> {
            registry.replace(a, a.copy(revision = a.revision.copy(contentVersion = "revision-b")))
        }
        assertEquals(before, p.content)
        assertEquals(listOf(a, b), registry.snapshot())

        val a2 = record(370, "revision-b", 1000)
        registry.replace(a, a2)
        val after = p.content
        assertFailsWith<IllegalStateException> { registry.remove(a) }
        assertFailsWith<IllegalStateException> { registry.replace(a, record(370, "revision-c", 1001)) }
        assertEquals(after, p.content)
        assertEquals(listOf(a2, b), registry.snapshot())
    }

    @Test
    fun failedInstallReplacementAndRemovalRetainLastCommittedDocument() = runTest {
        val persistence = MemoryPersistence()
        val registry = InstalledOccasionRegistry(persistence)
        val a = record(370)
        registry.install(a)
        val before = persistence.content
        persistence.fail = true
        assertFailsWith<IllegalStateException> { registry.install(record(378)) }
        assertFailsWith<IllegalStateException> { registry.replace(a, record(370, "revision-b", 1000)) }
        assertFailsWith<IllegalStateException> { registry.remove(a) }
        assertEquals(before, persistence.content)
        assertEquals(listOf(a), registry.snapshot())
        assertEquals(listOf(a), InstalledOccasionRegistry(persistence).snapshot())
        assertEquals(1, persistence.writes)
    }

    @Test
    fun malformedUnsupportedOrDuplicateRecordsNeverSilentlyReset() = runTest {
        val invalid = listOf(
            "not-json",
            """{"schemaVersion":2,"records":[]}""",
            """{"schemaVersion":1,"records":[],"pendingRemovals":["../unsafe"]}""",
            """{"schemaVersion":1,"records":[],"pendingRemovals":["00000000000000000000000000000001","00000000000000000000000000000001"]}""",
            """{"schemaVersion":1,"records":[{"revision":{"packageId":"a","occasionId":370,"contentVersion":"v"},"rootToken":"00000000000000000000000000000001","displayTitle":"A"}],"pendingRemovals":["00000000000000000000000000000001"]}""",
            """{"schemaVersion":1,"records":[{"revision":{"packageId":"a","occasionId":370,"contentVersion":"v"},"rootToken":"../unsafe","displayTitle":"A"}]}""",
            """{"schemaVersion":1,"records":[{"revision":{"packageId":"a","occasionId":0,"contentVersion":"v"},"rootToken":"00000000000000000000000000000001","displayTitle":"A"}]}""",
            """{"schemaVersion":1,"records":[{"revision":{"packageId":"a","occasionId":370,"contentVersion":"v"},"rootToken":"00000000000000000000000000000001","displayTitle":"A"},{"revision":{"packageId":"b","occasionId":370,"contentVersion":"v"},"rootToken":"00000000000000000000000000000002","displayTitle":"B"}]}"""
        )
        invalid.forEach { document ->
            val p = MemoryPersistence().apply { content = document }
            val registry = InstalledOccasionRegistry(p)
            assertFails { registry.snapshot() }
            assertFails { registry.install(record(379)) }
            assertEquals(document, p.content)
            assertEquals(0, p.writes)
        }
        assertFailsWith<IllegalArgumentException> { record(370).copy(rootToken = "C:/other") }
        assertFailsWith<IllegalArgumentException> { record(370).copy(rootToken = "../unsafe") }
    }

    @Test
    fun concurrentInstallsAreSerialized() = runTest {
        val p = MemoryPersistence()
        val registry = InstalledOccasionRegistry(p)
        coroutineScope {
            repeat(20) { index -> launch { registry.install(record(index.toLong() + 1)) } }
        }
        assertEquals(20, registry.snapshot().size)
        assertEquals(20, p.writes)
        assertEquals(registry.snapshot(), InstalledOccasionRegistry(p).snapshot())
    }

    @Test
    fun cancellationDuringAtomicCommitDoesNotDesynchronizeMemoryAndDisk() = runTest {
        val p = MemoryPersistence().apply { permit = CompletableDeferred() }
        val registry = InstalledOccasionRegistry(p)
        val a = record(370)
        val job = launch { registry.install(a) }
        p.started.await()
        job.cancel()
        requireNotNull(p.permit).complete(Unit)
        job.join()
        assertEquals(listOf(a), registry.snapshot())
        assertEquals(listOf(a), InstalledOccasionRegistry(p).snapshot())
    }

    @Test
    fun catalogSeparatesAvailableInstalledDifferentRevisionConflictAndOffline() {
        val a = record(370)
        val b = record(378)
        val c = record(379)
        val offline = record(380)
        val catalog = listOf(
            available(a, 84),
            available(b.copy(revision = b.revision.copy(contentVersion = "other-hash")), 74),
            available(c, 85),
            OccasionCatalogEntry(OccasionPackageRevision("conflicting", 380, "v2"), "Conflict")
        )
        val rows = occasionCatalogRows(catalog, listOf(a, b, offline))
        assertEquals(listOf(OccasionCatalogStatus.Installed, OccasionCatalogStatus.DifferentRevision,
            OccasionCatalogStatus.Available, OccasionCatalogStatus.IdentityConflict,
            OccasionCatalogStatus.InstalledNotListed), rows.map { it.status })
        assertEquals(listOf(370L, 378L, 379L, 380L), rows.mapNotNull { it.available?.revision?.occasionId })
        assertEquals(listOf(offline), rows[3].conflictingInstallations)
        assertEquals(offline, rows[4].installed)
        assertEquals(listOf(a, b, offline), occasionCatalogRows(emptyList(), listOf(a, b, offline))
            .map { it.installed })
        assertFailsWith<IllegalArgumentException> { occasionCatalogRows(listOf(available(a), available(a)), emptyList()) }
        assertFailsWith<IllegalArgumentException> {
            occasionCatalogRows(listOf(available(a), OccasionCatalogEntry(
                OccasionPackageRevision("other", a.revision.occasionId, "v"), "Other")
            ), emptyList())
        }
    }
}
