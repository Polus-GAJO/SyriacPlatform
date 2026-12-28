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
    val purchaseMetadata: OccasionPurchaseMetadata?,
    val availableAccess: RemoteOccasionReadAccess?,
    val target: RemoteOccasionDownloadTarget?,
    val reconciliationRevision: OccasionPackageRevision?
)

/**
 * Remote-library composition candidate. Reuses the same library, installer,
 * ordered management rows, search and favorites. Only validated registered
 * content enters the guarded library. The trusted platform supplies
 * freeStage (fresh server-authorized target, private archive and exact stager).
 * Paid acquisition requires an optional trusted adapter that obtains a fresh
 * grant, then verifies/stages the exact archive. It remains disabled by default.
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
    private val paidStage: PaidOccasionArchiveAcquirer? = null,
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

    suspend fun acceptExtension(candidates: List<AuthenticatedRemoteCatalog>): RemoteOccasionCatalog =
        catalogUpdates.withLock {
            val accepted = rights.acceptExtension(candidates)
            library.preferOrder(accepted.orderedAvailableEntries().map { OccasionId(it.revision.occasionId) })
            accepted
        }

    suspend fun rows(): List<RemoteOccasionCommerceRow> = operations.withLock {
        val catalog = rights.current()
        occasionCatalogRows(catalog?.orderedAvailableEntries()?.map { it.toLocalCatalogEntry() } ?: emptyList(),
            registry.snapshot()).map { row ->
            val revision = requireNotNull(row.installed?.revision ?: row.available?.revision)
            val available = row.available?.revision
            val currentAccess = rights.evaluate(revision)
            val conflict = row.status == OccasionCatalogStatus.IdentityConflict
            val canReconcile = if (conflict || currentAccess == RemoteOccasionReadAccess.FREE) false else try {
                rights.coordinator(revision) != null
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                false
            }
            RemoteOccasionCommerceRow(row, currentAccess,
                available?.let { rights.purchaseMetadata(it) },
                available?.let { if (it == revision) currentAccess else rights.evaluate(it) },
                available?.let { catalog?.downloadTarget(it) },
                revision.takeIf { canReconcile })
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
        operations.withLock { withCurrentTarget(target) { manager -> manager.add(target.revision) } }

    suspend fun replace(previous: InstalledOccasionRecord, target: RemoteOccasionDownloadTarget): Result<InstalledOccasionRecord> =
        operations.withLock { withCurrentTarget(target) { manager -> manager.replace(previous, target.revision) } }

    suspend fun remove(previous: InstalledOccasionRecord): Result<InstalledOccasionRecord> =
        operations.withLock {
            // Explicit remove is allowed even when ownership/catalog is unavailable.
            library.removeInstalled(installer, previous)
        }

    private suspend fun withCurrentTarget(
        target: RemoteOccasionDownloadTarget,
        execute: suspend (OccasionLibraryManager) -> Result<InstalledOccasionRecord>
    ): Result<InstalledOccasionRecord> = try {
        val catalog = requireNotNull(rights.current())
        require(catalog.downloadTarget(target.revision) == target) { "Selected target changed." }
        val paid = catalog.entries.single { it.revision == target.revision }.accessType == OccasionAccessType.PAID
        val paidAdapter = if (paid) requireNotNull(paidStage) else null
        val paidSelection = if (paid) rights.paidSelection(target) else null
        val selection = paidSelection?.first ?: rights.freeSelection(target)
        val scope = paidSelection?.second
        suspend fun stage(): StagedOccasionSnapshot {
            if (scope != null) {
                val (current, expected) = rights.paidSelection(target)
                require(current.artifact == selection.artifact && expected == scope)
                return requireNotNull(paidAdapter).stage(selection, scope)
            }
            rights.freeSelection(target)
            return freeStage(selection)
        }
        suspend fun commit(publish: suspend () -> Unit) {
            if (scope == null) rights.commitFree(selection, publish)
            else rights.commitPaid(selection, scope, publish)
        }
        val manager = OccasionLibraryManager(registry, installer, library,
            catalog.orderedAvailableEntries().map { it.toLocalCatalogEntry() }, openSnapshot,
            { entry ->
                require(entry.revision == target.revision)
                installer.installGuarded(target.revision, { stage() }, openSnapshot) { publish ->
                    commit(publish)
                }
            },
            { previous, entry ->
                require(entry.revision == target.revision)
                library.replaceInstalledWith(previous, target.revision) {
                    installer.replaceGuarded(previous, target.revision, { stage() }, openSnapshot) { publish ->
                        commit(publish)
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
