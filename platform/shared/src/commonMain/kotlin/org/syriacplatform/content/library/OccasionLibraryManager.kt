package org.syriacplatform.content.library

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.syriacplatform.common.result.Result
import org.syriacplatform.common.types.ErrorCode
import org.syriacplatform.common.types.OccasionId
import org.syriacplatform.common.types.PlatformError

/** Shared user-controlled local installation policy. No implicit seeding or replacement. */
class OccasionLibraryManager(
    private val registry: InstalledOccasionRegistry,
    private val installer: LocalOccasionInstaller,
    private val library: LocalOccasionLibrary,
    catalog: List<OccasionCatalogEntry>,
    private val openSnapshot: suspend (String) -> LocalOccasionSnapshot,
    private val prepare: suspend (OccasionCatalogEntry) -> StagedOccasionSnapshot
) {
    private val mutex = Mutex()
    private val available = catalog.toList()

    init { occasionCatalogRows(available, emptyList()) }

    /** Registry presence and successful live admission remain separate facts. */
    suspend fun rows(): List<OccasionCatalogRow> = mutex.withLock {
        occasionCatalogRows(available, registry.snapshot())
    }

    /** Restore only already committed records. Empty registry stays empty. */
    suspend fun restore(): List<Pair<InstalledOccasionRecord, Result<OccasionLibraryEntry>>> = mutex.withLock {
        val records = registry.snapshot()
        val ordered = available.mapNotNull { entry ->
            records.firstOrNull { it.revision.sameIdentity(entry.revision) }
        } + records.filter { record -> available.none { it.revision.sameIdentity(record.revision) } }
        val results = ordered.map { record ->
            record to library.admitInstalled(installer, record, openSnapshot)
        }
        applyOrder()
        results
    }

    /** A selected exact available revision is the only operation that can install. */
    suspend fun add(revision: OccasionPackageRevision): Result<InstalledOccasionRecord> = mutex.withLock {
        val row = occasionCatalogRows(available, registry.snapshot()).singleOrNull {
            it.available?.revision == revision && it.status == OccasionCatalogStatus.Available
        } ?: return@withLock Result.Failure(PlatformError(
            ErrorCode.INVALID_STATE, "The selected revision is not available for a new installation."
        ))
        val entry = requireNotNull(row.available)
        val record = when (val installed = installer.install(revision) { prepare(entry) }) {
            is Result.Success -> installed.data
            is Result.Failure -> return@withLock installed
        }
        when (val admitted = library.admitInstalled(installer, record, openSnapshot)) {
            is Result.Failure -> admitted
            is Result.Success -> {
                applyOrder()
                Result.Success(record)
            }
        }
    }

    private suspend fun applyOrder() {
        library.preferOrder(available.map { OccasionId(it.revision.occasionId) })
    }
}
