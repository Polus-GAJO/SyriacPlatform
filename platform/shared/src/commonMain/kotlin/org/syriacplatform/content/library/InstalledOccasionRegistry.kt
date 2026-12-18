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
    val records: List<InstalledOccasionRecord>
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
    private val json = Json { encodeDefaults = true }
    private var committed: List<InstalledOccasionRecord>? = null

    suspend fun snapshot(): List<InstalledOccasionRecord> = mutex.withLock {
        load().toList()
    }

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
     * No interpretation of which revision is newer is performed here.
     */
    suspend fun replace(expected: InstalledOccasionRecord, replacement: InstalledOccasionRecord) {
        require(expected.revision.sameIdentity(replacement.revision)) {
            "Replacement must retain logical package and Occasion identity."
        }
        require(expected.revision != replacement.revision) { "Replacement must change content revision." }
        require(expected.rootToken != replacement.rootToken) { "Replacement must use a new snapshot token." }
        mutate { old ->
            check(expected in old) { "Installed record changed or no longer exists." }
            old.map { if (it == expected) replacement else it }
        }
    }

    /** Remove an exact committed record from the registry only; no file/user-data deletion. */
    suspend fun remove(expected: InstalledOccasionRecord) = mutate { old ->
        check(expected in old) { "Installed record changed or no longer exists." }
        old.filterNot { it == expected }
    }

    private suspend fun load(): List<InstalledOccasionRecord> {
        committed?.let { return it }
        val raw = persistence.read()
        val records = if (raw == null) emptyList() else {
            val document = json.decodeFromString<InstalledOccasionDocument>(raw)
            require(document.schemaVersion == 1) { "Unsupported installed Occasion registry schema." }
            validateInstalledOccasions(document.records)
            document.records.toList()
        }
        committed = records
        return records
    }

    private suspend fun mutate(transform: (List<InstalledOccasionRecord>) -> List<InstalledOccasionRecord>) {
        mutex.withLock {
            val old = load()
            val next = transform(old)
            validateInstalledOccasions(next)
            val encoded = json.encodeToString(InstalledOccasionDocument(1, next))
            // Honor cancellation before starting the commit. Once begun, keep
            // persisted and in-memory state in sync even if the caller cancels.
            currentCoroutineContext().ensureActive()
            withContext(NonCancellable) {
                try {
                    persistence.writeAtomically(encoded)
                    committed = next.toList()
                } catch (error: Throwable) {
                    // Re-read on the next access. A platform I/O failure must
                    // never leave a stale cache authoritative after an
                    // ambiguous atomic-rename outcome.
                    committed = null
                    throw error
                }
            }
        }
    }
}
