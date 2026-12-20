package org.syriacplatform.content.library

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.syriacplatform.common.result.Result
import org.syriacplatform.common.types.ErrorCode
import org.syriacplatform.common.types.OccasionId
import org.syriacplatform.common.types.PlatformError

/** Shared user-controlled installation/replacement/removal policy. No implicit seeding or replacement. */
class OccasionLibraryManager internal constructor(
    private val registry: InstalledOccasionRegistry,
    private val installer: LocalOccasionInstaller,
    private val library: LocalOccasionLibrary,
    catalog: List<OccasionCatalogEntry>,
    private val openSnapshot: suspend (String) -> LocalOccasionSnapshot,
    private val installSelected: suspend (OccasionCatalogEntry) -> Result<InstalledOccasionRecord>,
    private val replaceSelected: suspend (InstalledOccasionRecord, OccasionCatalogEntry) -> Result<InstalledOccasionRecord>
) {
    /** Existing bundled/local acquisition policy. Remote callers use the guarded strategy. */
    constructor(
        registry: InstalledOccasionRegistry,
        installer: LocalOccasionInstaller,
        library: LocalOccasionLibrary,
        catalog: List<OccasionCatalogEntry>,
        openSnapshot: suspend (String) -> LocalOccasionSnapshot,
        prepare: suspend (OccasionCatalogEntry) -> StagedOccasionSnapshot
    ) : this(registry, installer, library, catalog, openSnapshot,
        { entry -> installer.install(entry.revision) { prepare(entry) } },
        { previous, entry -> library.replaceInstalled(installer, previous, entry.revision,
            { prepare(entry) }, openSnapshot) })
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
        val record = when (val installed = installSelected(entry)) {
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

    /** Replace only the exact installed record with the explicitly selected different catalog revision. */
    suspend fun replace(
        previous: InstalledOccasionRecord,
        revision: OccasionPackageRevision
    ): Result<InstalledOccasionRecord> = mutex.withLock {
        val row = occasionCatalogRows(available, registry.snapshot()).singleOrNull {
            it.status == OccasionCatalogStatus.DifferentRevision &&
                it.installed == previous && it.available?.revision == revision
        } ?: return@withLock Result.Failure(PlatformError(
            ErrorCode.INVALID_STATE, "The installed record or selected replacement has changed."
        ))
        val entry = requireNotNull(row.available)
        currentCoroutineContext().ensureActive()
        // This confirmed operation has no cancel button. Complete the registry
        // and live membership transition together even if the UI owner is
        // cancelled; process death restores the authoritative committed root.
        withContext(NonCancellable) {
            when (val replacement = replaceSelected(previous, entry)) {
                is Result.Failure -> replacement
                is Result.Success -> {
                    applyOrder()
                    replacement
                }
            }
        }
    }

    /** Explicit removal of the exact selected installed row, even if unavailable/offline. */
    suspend fun remove(previous: InstalledOccasionRecord): Result<InstalledOccasionRecord> = mutex.withLock {
        if (occasionCatalogRows(available, registry.snapshot()).none { it.installed == previous }) {
            return@withLock Result.Failure(PlatformError(
                ErrorCode.INVALID_STATE, "The installed record no longer matches the selected row."
            ))
        }
        currentCoroutineContext().ensureActive()
        withContext(NonCancellable) {
            library.removeInstalled(installer, previous)
        }
    }

    private suspend fun applyOrder() {
        library.preferOrder(available.map { OccasionId(it.revision.occasionId) })
    }
}
