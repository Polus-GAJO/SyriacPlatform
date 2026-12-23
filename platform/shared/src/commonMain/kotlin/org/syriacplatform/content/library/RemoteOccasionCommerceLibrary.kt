package org.syriacplatform.content.library

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.syriacplatform.common.result.Result
import org.syriacplatform.common.types.ErrorCode
import org.syriacplatform.common.types.OccasionId
import org.syriacplatform.common.types.PlatformError

/** Catalog/registry row plus verified local access; never a price or download grant. */
internal data class RemoteOccasionCommerceRow(
    val row: OccasionCatalogRow,
    val access: RemoteOccasionReadAccess,
    val purchaseMetadata: OccasionPurchaseMetadata?
)

/**
 * Remote-library composition candidate. Reuses the same library, installer,
 * ordered management rows, search and favorites. Only validated registered
 * content enters the guarded library. The trusted platform supplies
 * freeStage (fresh server-authorized target, private archive and exact stager).
 * Paid acquisition deliberately remains disabled until its own grant protocol.
 *
 * One owner per registry and rights store. The application must retain this
 * owner, restore authenticated catalog history on cold start, and withdraw
 * active reader/audio/search UI after a rights refresh. No production app
 * startup, native-store UI or network configuration is added here.
 */
internal class RemoteOccasionCommerceLibrary(
    private val registry: InstalledOccasionRegistry,
    private val installer: LocalOccasionInstaller,
    private val rights: RemoteOccasionLibraryRights,
    private val openSnapshot: suspend (String) -> LocalOccasionSnapshot,
    private val freeStage: suspend (RemoteOccasionArchiveSelection) -> StagedOccasionSnapshot
) {
    val library = LocalOccasionLibrary(rights)
    private val operations = Mutex()
    private val catalogUpdates = Mutex()

    suspend fun accept(candidate: AuthenticatedRemoteCatalog): RemoteOccasionCatalog = catalogUpdates.withLock {
        val accepted = rights.accept(candidate)
        library.preferOrder(accepted.orderedAvailableEntries().map { OccasionId(it.revision.occasionId) })
        accepted
    }

    suspend fun rows(): List<RemoteOccasionCommerceRow> = operations.withLock {
        val catalog = rights.current()
        occasionCatalogRows(catalog?.orderedAvailableEntries()?.map { it.toLocalCatalogEntry() } ?: emptyList(),
            registry.snapshot()).map { row ->
            val revision = requireNotNull(row.installed?.revision ?: row.available?.revision)
            RemoteOccasionCommerceRow(row, rights.evaluate(revision),
                row.available?.revision?.let { rights.purchaseMetadata(it) })
        }
    }

    /**
     * Cold start and post-reconciliation: independently re-open only eligible
     * registered roots that are not already readable. Never seed, download,
     * or remove a locked row. A revoked paid session is excluded on every
     * membership/open query; if a right returns, the existing files can reopen.
     */
    suspend fun refreshInstalled(): List<Pair<InstalledOccasionRecord, Result<OccasionLibraryEntry>>> =
        operations.withLock {
            val records = registry.snapshot()
            val current = rights.current()?.orderedAvailableEntries() ?: emptyList()
            val ordered = current.mapNotNull { entry ->
                records.firstOrNull { it.revision.sameIdentity(entry.revision) }
            } + records.filter { record -> current.none { it.revision.sameIdentity(record.revision) } }
            val results = ordered.map { record ->
                val opened = library.open(OccasionId(record.revision.occasionId))
                val live = when (opened) {
                    is Result.Success -> opened.data
                    is Result.Failure -> null
                }
                record to if (live != null && live.entry.packageId == record.revision.packageId &&
                    live.entry.contentVersion == record.revision.contentVersion) Result.Success(live.entry)
                else library.admitInstalled(installer, record, openSnapshot)
            }
            library.preferOrder(current.map { OccasionId(it.revision.occasionId) })
            results
        }

    suspend fun add(target: RemoteOccasionDownloadTarget): Result<InstalledOccasionRecord> =
        operations.withLock { withCurrentFree(target) { manager -> manager.add(target.revision) } }

    suspend fun replace(previous: InstalledOccasionRecord, target: RemoteOccasionDownloadTarget): Result<InstalledOccasionRecord> =
        operations.withLock { withCurrentFree(target) { manager -> manager.replace(previous, target.revision) } }

    suspend fun remove(previous: InstalledOccasionRecord): Result<InstalledOccasionRecord> =
        operations.withLock {
            // Explicit remove is allowed even when ownership/catalog is unavailable.
            library.removeInstalled(installer, previous)
        }

    private suspend fun withCurrentFree(
        target: RemoteOccasionDownloadTarget,
        execute: suspend (OccasionLibraryManager) -> Result<InstalledOccasionRecord>
    ): Result<InstalledOccasionRecord> = try {
        val selection = rights.freeSelection(target)
        val catalog = requireNotNull(rights.current())
        require(catalog.downloadTarget(target.revision) == target) { "Selected target changed." }
        suspend fun stage(): StagedOccasionSnapshot {
            rights.freeSelection(target) // A refresh during staging must also pass the commit guard.
            return freeStage(selection)
        }
        val manager = OccasionLibraryManager(registry, installer, library,
            catalog.orderedAvailableEntries().map { it.toLocalCatalogEntry() }, openSnapshot,
            { entry ->
                require(entry.revision == target.revision)
                installer.installGuarded(target.revision, { stage() }, openSnapshot) { publish ->
                    rights.commitFree(selection, publish)
                }
            },
            { previous, entry ->
                require(entry.revision == target.revision)
                library.replaceInstalledWith(previous, target.revision) {
                    installer.replaceGuarded(previous, target.revision, { stage() }, openSnapshot) { publish ->
                        rights.commitFree(selection, publish)
                    }
                }
            })
        execute(manager)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        Result.Failure(PlatformError(ErrorCode.RESOURCE_UNAVAILABLE, "Selected archive is not authorized."))
    }
}
