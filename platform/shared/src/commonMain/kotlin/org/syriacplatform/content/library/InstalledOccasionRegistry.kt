package org.syriacplatform.content.library

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Platform adapter contract for one app-private registry document.
 *
 * Null means absent, not unreadable. A successful atomic write publishes
 * the entire document; a failed write must leave the previous committed
 * document authoritative. An adapter must resolve ambiguous commit outcomes
 * before returning. All accesses must go through one registry owner.
 *
 * This contract stores metadata only. It never copies or deletes packages.
 */
interface InstalledOccasionRegistryPersistence {
    suspend fun read(): String?
    suspend fun writeAtomically(content: String)
}

@Serializable
private data class InstalledOccasionDocument(
    val schemaVersion: Int,
    val records: List<InstalledOccasionRecord>,
    val pendingRemovals: List<String> = emptyList()
)

/**
 * Serialized, versioned local-installation registry; not an installer.
 * Mutations require validated, immutable app-owned snapshots from a future
 * package lifecycle manager. A registry record does not itself prove files
 * exist or are valid. Consumers must revalidate the referenced source.
 *
 * Storage errors and invalid documents are surfaced, never silently reset.
 * One owner per persisted document; single-process mutex, no cross-process
 * semantics. After cancellation during a commit, the caller must re-read the
 * registry to learn its outcome. Do not delete or overwrite old snapshot files on replacement
 * or removal: lifetime/lease handling belongs to the package manager.
 */
class InstalledOccasionRegistry(
    private val persistence: InstalledOccasionRegistryPersistence
) {
    private val mutex = Mutex()
    // Keep the existing document shape when the optional cleanup queue is empty.
    private val json = Json { encodeDefaults = false }
    private var committed: InstalledOccasionDocument? = null

    suspend fun snapshot(): List<InstalledOccasionRecord> = mutex.withLock {
        load().records.toList()
    }

    suspend fun pendingRemovals(): List<String> = mutex.withLock { load().pendingRemovals.toList() }

    /** Only adds a new logical identity. A duplicate cannot replace an installation. */
    suspend fun install(record: InstalledOccasionRecord) = mutate { old ->
        check(old.none { it.revision.overlapsIdentity(record.revision) }) {
            "Occasion or package already installed."
        }
        old + record
    }

    /**
     * Compare-and-replace the particular committed record, preserving order.
     * The new revision must refer to a distinct validated immutable root.
     * Atomically queue the exact previously committed root for deferred cleanup.
     * No interpretation of which revision is newer is performed here.
     */
    suspend fun replace(expected: InstalledOccasionRecord, replacement: InstalledOccasionRecord) {
        require(expected.revision.sameIdentity(replacement.revision)) {
            "Replacement must retain logical package and Occasion identity."
        }
        require(expected.revision != replacement.revision) { "Replacement must change content revision." }
        require(expected.rootToken != replacement.rootToken) { "Replacement must use a new snapshot token." }
        mutateDocument { old ->
            check(expected in old.records) { "Installed record changed or no longer exists." }
            old.copy(
                records = old.records.map { if (it == expected) replacement else it },
                pendingRemovals = old.pendingRemovals + expected.rootToken
            )
        }
    }

    /** Remove an exact committed record from the registry only; no file/user-data deletion. */
    suspend fun remove(expected: InstalledOccasionRecord) = mutate { old ->
        check(expected in old) { "Installed record changed or no longer exists." }
        old.filterNot { it == expected }
    }

    /**
     * Atomically withdraw a confirmed exact record and queue ONLY its root.
     * The queue is additive optional metadata, never an arbitrary path.
     */
    suspend fun removeAndScheduleCleanup(expected: InstalledOccasionRecord) = mutateDocument { old ->
        check(expected in old.records) { "Installed record changed or no longer exists." }
        old.copy(records = old.records.filterNot { it == expected },
            pendingRemovals = old.pendingRemovals + expected.rootToken)
    }

    /** Acknowledge only a queued token, after the platform confirms its root is absent. */
    suspend fun acknowledgeRemoval(token: String) = mutateDocument { old ->
        check(token in old.pendingRemovals) { "Snapshot is not scheduled for removal." }
        old.copy(pendingRemovals = old.pendingRemovals.filterNot { it == token })
    }

    private fun validateDocument(document: InstalledOccasionDocument) {
        require(document.schemaVersion == 1) { "Unsupported installed Occasion registry schema." }
        validateInstalledOccasions(document.records)
        require(document.pendingRemovals.all(::isOccasionSnapshotToken) &&
            document.pendingRemovals.distinct().size == document.pendingRemovals.size &&
            document.records.none { it.rootToken in document.pendingRemovals }) {
            "Invalid pending snapshot removal queue."
        }
    }

    private suspend fun load(): InstalledOccasionDocument {
        committed?.let { return it }
        val raw = persistence.read()
        val document = if (raw == null) InstalledOccasionDocument(1, emptyList())
            else json.decodeFromString<InstalledOccasionDocument>(raw)
        validateDocument(document)
        committed = document
        return document
    }

    private suspend fun mutate(transform: (List<InstalledOccasionRecord>) -> List<InstalledOccasionRecord>) =
        mutateDocument { old -> old.copy(records = transform(old.records)) }

    private suspend fun mutateDocument(
        transform: (InstalledOccasionDocument) -> InstalledOccasionDocument
    ) {
        mutex.withLock {
            val old = load()
            val next = transform(old)
            validateDocument(next)
            val encoded = json.encodeToString(next)
            // Commit the whole document, including deletion intent, atomically.
            currentCoroutineContext().ensureActive()
            withContext(NonCancellable) {
                try {
                    persistence.writeAtomically(encoded)
                    committed = next
                } catch (error: Throwable) {
                    committed = null
                    throw error
                }
            }
        }
    }
}
