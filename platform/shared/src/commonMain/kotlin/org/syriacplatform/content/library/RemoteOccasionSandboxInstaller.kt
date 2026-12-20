package org.syriacplatform.content.library

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.syriacplatform.common.result.Result
import org.syriacplatform.common.types.ErrorCode
import org.syriacplatform.common.types.PlatformError

/**
 * MO.6.2C isolated sandbox, free fixtures only. Owns the authenticated
 * catalog session; no store rights, server grants or production trust.
 * The platform supplies the verified archive stager and final snapshot
 * reader for the SAME private storage as the existing installer.
 *
 * A refresh can invalidate a selected target during staging/validation.
 * Publication and catalog acceptance are serialized by catalogMutex;
 * no refresh can slip between the final exact-target check and commit.
 * Not a live library manager: no UI, favorites, or resolver mutation.
 */
internal class RemoteOccasionSandboxInstaller(
    private val installer: LocalOccasionInstaller,
    private val openSnapshot: suspend (String) -> LocalOccasionSnapshot
) {
    private val catalogMutex = Mutex()
    private val catalog = AuthenticatedCatalogSession(DistributionChannel.SANDBOX)

    suspend fun accept(candidate: AuthenticatedRemoteCatalog): RemoteOccasionCatalog =
        catalogMutex.withLock { catalog.accept(candidate) }

    suspend fun install(
        target: RemoteOccasionDownloadTarget,
        stage: suspend (RemoteOccasionArchiveSelection) -> StagedOccasionSnapshot
    ): Result<InstalledOccasionRecord> = acquire(target) { selection ->
        installer.installGuarded(target.revision, { stageIfCurrent(selection, stage) }, openSnapshot) { publish ->
            commitIfCurrent(selection, publish)
        }
    }

    suspend fun replace(
        previous: InstalledOccasionRecord,
        target: RemoteOccasionDownloadTarget,
        stage: suspend (RemoteOccasionArchiveSelection) -> StagedOccasionSnapshot
    ): Result<InstalledOccasionRecord> = acquire(target) { selection ->
        when (val result = installer.replaceGuarded(previous, target.revision,
            { stageIfCurrent(selection, stage) }, openSnapshot) { publish -> commitIfCurrent(selection, publish) }) {
            is Result.Success -> Result.Success(result.data.record)
            is Result.Failure -> result
        }
    }

    /** Bind an authenticated catalog to the same shared explicit-selection
     * manager as local packages. Paid/withdrawn entries cannot become Add/Update
     * actions in this free-only sandbox. The coordinator still checks the exact
     * current target again at staging and registry publication.
     */
    suspend fun manager(
        candidate: AuthenticatedRemoteCatalog,
        registry: InstalledOccasionRegistry,
        library: LocalOccasionLibrary,
        stage: suspend (RemoteOccasionArchiveSelection) -> StagedOccasionSnapshot
    ): OccasionLibraryManager {
        val accepted = accept(candidate)
        val available = accepted.orderedAvailableEntries().filter { it.accessType == OccasionAccessType.FREE }
        return OccasionLibraryManager(registry, installer, library,
            available.map { it.toLocalCatalogEntry() }, openSnapshot,
            { entry -> install(requireNotNull(accepted.downloadTarget(entry.revision)), stage) },
            { previous, entry -> replaceInLibrary(library, previous,
                requireNotNull(accepted.downloadTarget(entry.revision)), stage) })
    }

    private suspend fun replaceInLibrary(
        library: LocalOccasionLibrary,
        previous: InstalledOccasionRecord,
        target: RemoteOccasionDownloadTarget,
        stage: suspend (RemoteOccasionArchiveSelection) -> StagedOccasionSnapshot
    ): Result<InstalledOccasionRecord> = acquire(target) { selection ->
        library.replaceInstalledWith(previous, target.revision) {
            installer.replaceGuarded(previous, target.revision,
                { stageIfCurrent(selection, stage) }, openSnapshot) { publish ->
                commitIfCurrent(selection, publish)
            }
        }
    }

    private suspend fun acquire(
        target: RemoteOccasionDownloadTarget,
        operation: suspend (RemoteOccasionArchiveSelection) -> Result<InstalledOccasionRecord>
    ): Result<InstalledOccasionRecord> = try {
        val selection = catalogMutex.withLock { selectFree(target) }
        operation(selection)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        Result.Failure(PlatformError(ErrorCode.INVALID_STATE, "Sandbox acquisition rejected: ${error.message}", error))
    }

    // Must be called under catalogMutex.
    private fun selectFree(target: RemoteOccasionDownloadTarget): RemoteOccasionArchiveSelection {
        require(target.channel == DistributionChannel.SANDBOX) { "Sandbox channel only." }
        val selection = RemoteOccasionArchiveSelection.select(catalog, target)
        val entry = requireNotNull(catalog.current()).entries.single { it.revision == target.revision }
        require(entry.accessType == OccasionAccessType.FREE) { "Paid content requires verified store/server rights." }
        return selection
    }

    private suspend fun stageIfCurrent(
        selection: RemoteOccasionArchiveSelection,
        stage: suspend (RemoteOccasionArchiveSelection) -> StagedOccasionSnapshot
    ): StagedOccasionSnapshot {
        catalogMutex.withLock { selectFree(selection.target) }
        return stage(selection)
    }

    private suspend fun commitIfCurrent(
        selection: RemoteOccasionArchiveSelection,
        publish: suspend () -> Unit
    ) = catalogMutex.withLock {
        val current = selectFree(selection.target)
        check(current.artifact == selection.artifact) { "Selected artifact changed." }
        publish()
    }
}
