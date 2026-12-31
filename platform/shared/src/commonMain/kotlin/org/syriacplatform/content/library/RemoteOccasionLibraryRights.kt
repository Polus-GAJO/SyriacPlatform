package org.syriacplatform.content.library

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Only a trusted local policy can admit previously installed remote content. */
internal fun interface InstalledOccasionAccessGate {
    suspend fun permits(revision: OccasionPackageRevision): Boolean
}

/** Dedicated, expiring local test rights. Implementations must not acquire the
 * catalog lock or use the ordinary entitlement coordinator. */
internal interface IsolatedOccasionPaidAccess {
    fun supports(scope: PaidOccasionInstallationScope, target: RemoteOccasionDownloadTarget): Boolean
    fun evaluate(scope: PaidOccasionInstallationScope, target: RemoteOccasionDownloadTarget): RemoteOccasionReadAccess
    fun permitsArchive(selection: RemoteOccasionArchiveSelection, scope: PaidOccasionInstallationScope): Boolean
}

internal enum class RemoteOccasionReadAccess {
    FREE, OWNED, UNKNOWN, SUSPENDED, REVALIDATION_REQUIRED
}

/**
 * Shared catalog/right owner for a single remote library. Classification uses
 * authenticated exact-revision history, never the installed registry or a
 * cached UI access flag. Restore accepted history before opening disk content.
 * A missing history/key/coordinator fails closed, including for unknown
 * supposedly free revisions. Ordinary verified ownership has no time limit;
 * the separately wired isolated test can expire. No network or download permission.
 */
internal class RemoteOccasionLibraryRights(
    private val channel: DistributionChannel,
    private val store: CommerceStore,
    private val storeAppId: String,
    private val installationKeyFingerprint: String,
    private val isolatedPaidAccess: IsolatedOccasionPaidAccess?,
    private val coordinatorFor: (PaidOccasionInstallationScope) -> OccasionEntitlementCoordinator?
) : InstalledOccasionAccessGate {
    constructor(channel: DistributionChannel, store: CommerceStore, storeAppId: String,
                installationKeyFingerprint: String,
                coordinatorFor: (PaidOccasionInstallationScope) -> OccasionEntitlementCoordinator?) :
        this(channel, store, storeAppId, installationKeyFingerprint, null, coordinatorFor)

    private val catalogMutex = Mutex()
    private val catalog = AuthenticatedCatalogSession(channel)
    private var disabled = false
    // Identity token, not a cached entitlement: invalidates outstanding
    // synchronous isolated-paid media checks on catalog changes or disable.
    private val isolatedMediaEpoch = MutableStateFlow(Any())

    /** Retire this owner after ambiguous durable catalog publication. */
    suspend fun disable() = catalogMutex.withLock {
        isolatedMediaEpoch.value = Any()
        disabled = true
    }

    init {
        require(isolatedPaidAccess == null || channel == DistributionChannel.PRODUCTION)
        require(isDistributionIdentifier(storeAppId))
        require(isTraceableRevision(installationKeyFingerprint))
        require(channel != DistributionChannel.PRODUCTION ||
            storeAppId != "org.syriacplatform.commerce.fixture")
    }

    suspend fun accept(candidate: AuthenticatedRemoteCatalog): RemoteOccasionCatalog =
        catalogMutex.withLock {
            check(!disabled)
            isolatedMediaEpoch.value = Any()
            catalog.accept(candidate)
        }

    /** All candidates were prevalidated against exact durable history by the
     * serialized owner. Readers cannot observe an intermediate catalog. */
    suspend fun acceptExtension(candidates: List<AuthenticatedRemoteCatalog>): RemoteOccasionCatalog =
        catalogMutex.withLock {
            check(!disabled && candidates.isNotEmpty())
            isolatedMediaEpoch.value = Any()
            try {
                candidates.forEach { catalog.accept(it) }
                requireNotNull(catalog.current())
            } catch (failure: Throwable) {
                disabled = true
                throw failure
            }
        }

    suspend fun current(): RemoteOccasionCatalog? = catalogMutex.withLock { if (disabled) null else catalog.current() }

    /** Metadata only; the actual store offer and price must come from the store. */
    suspend fun purchaseMetadata(revision: OccasionPackageRevision): OccasionPurchaseMetadata? =
        catalogMutex.withLock {
            if (disabled) return@withLock null
            val accepted = catalog.current() ?: return@withLock null
            val entry = accepted.entries.singleOrNull { it.revision == revision } ?: return@withLock null
            if (entry.availability != RemoteOccasionAvailability.AVAILABLE) return@withLock null
            paidOccasionPurchaseMetadata(accepted, revision.occasionId, store, storeAppId)
        }

    private fun scope(entry: RemoteOccasionEntry): PaidOccasionInstallationScope? {
        if (entry.accessType != OccasionAccessType.PAID) return null
        val product = when (store) {
            CommerceStore.GOOGLE_PLAY -> entry.androidProductId
            CommerceStore.APPLE_APP_STORE -> entry.iosProductId
        } ?: return null
        return PaidOccasionInstallationScope(
            OccasionPurchaseBinding(
                CommerceStoreProduct(channel, store, storeAppId, product, StorePurchaseKind.NON_CONSUMABLE),
                entry.revision.packageId, entry.revision.occasionId, entry.entitlementId
            ), installationKeyFingerprint
        )
    }

    /** For a retained exact identity, not a new checkout permission. */
    suspend fun coordinator(revision: OccasionPackageRevision): OccasionEntitlementCoordinator? {
        if (isolatedPaidAccess != null) return null
        val expected = catalogMutex.withLock { if (disabled) null else catalog.retainedIdentity(revision)?.let(::scope) } ?: return null
        return coordinatorFor(expected)?.takeIf { it.scope == expected }
    }

    suspend fun canReconcile(revision: OccasionPackageRevision): Boolean {
        val test = isolatedPaidAccess ?: return coordinator(revision) != null
        return catalogMutex.withLock {
            if (disabled) return@withLock false
            val scope = catalog.retainedIdentity(revision)?.let(::scope) ?: return@withLock false
            val target = catalog.current()?.downloadTarget(revision) ?: return@withLock false
            test.supports(scope, target)
        }
    }

    private suspend fun evaluateIsolated(revision: OccasionPackageRevision,
                                         test: IsolatedOccasionPaidAccess): RemoteOccasionReadAccess =
        catalogMutex.withLock {
            if (disabled) return@withLock RemoteOccasionReadAccess.UNKNOWN
            val entry = catalog.retainedIdentity(revision) ?: return@withLock RemoteOccasionReadAccess.UNKNOWN
            if (entry.accessType == OccasionAccessType.FREE) return@withLock RemoteOccasionReadAccess.FREE
            val scope = scope(entry) ?: return@withLock RemoteOccasionReadAccess.REVALIDATION_REQUIRED
            val target = catalog.current()?.downloadTarget(revision)
                ?: return@withLock RemoteOccasionReadAccess.REVALIDATION_REQUIRED
            if (!test.supports(scope, target)) return@withLock RemoteOccasionReadAccess.REVALIDATION_REQUIRED
            test.evaluate(scope, target).takeUnless { it == RemoteOccasionReadAccess.FREE }
                ?: RemoteOccasionReadAccess.REVALIDATION_REQUIRED
        }

    /**
     * The media resolver is synchronous. Capture only the verified exact
     * catalog binding under its lock; check the CURRENT isolated receipt and
     * installation at every resolution without blocking on a coroutine or
     * re-entering the catalog lock. The runtime still retires media leases
     * before registry/right mutations. Any catalog mutation fences this
     * captured paid target even if the owner hasn't retired the lease yet.
     * Ordinary readers and authenticated free entries retain their existing
     * lifetime-only media lease semantics.
     */
    suspend fun mediaResolutionFence(revision: OccasionPackageRevision): () -> Boolean {
        val test = isolatedPaidAccess ?: return { true }
        return catalogMutex.withLock {
            if (disabled) return@withLock ({ false })
            val entry = catalog.retainedIdentity(revision) ?: return@withLock ({ false })
            if (entry.accessType == OccasionAccessType.FREE) return@withLock ({ true })
            val scope = scope(entry) ?: return@withLock ({ false })
            val target = catalog.current()?.downloadTarget(revision) ?: return@withLock ({ false })
            val epoch = isolatedMediaEpoch.value
            val fence: () -> Boolean = {
                try {
                    isolatedMediaEpoch.value === epoch &&
                        test.supports(scope, target) &&
                        test.evaluate(scope, target) == RemoteOccasionReadAccess.OWNED &&
                        isolatedMediaEpoch.value === epoch
                } catch (_: Exception) {
                    false
                }
            }
            fence
        }
    }

    suspend fun evaluate(revision: OccasionPackageRevision): RemoteOccasionReadAccess = try {
        val test = isolatedPaidAccess
        if (test != null) evaluateIsolated(revision, test) else {
            val entry = catalogMutex.withLock { if (disabled) null else catalog.retainedIdentity(revision) }
            if (entry == null) RemoteOccasionReadAccess.UNKNOWN
            else if (entry.accessType == OccasionAccessType.FREE) RemoteOccasionReadAccess.FREE
            else {
                val expected = scope(entry)
                val owner = expected?.let(coordinatorFor)?.takeIf { it.scope == expected }
                if (owner == null) RemoteOccasionReadAccess.REVALIDATION_REQUIRED
                else {
                    val result = owner.evaluateInstalled(revision)
                    when (result.status) {
                        StoredOccasionRightStatus.UNKNOWN -> RemoteOccasionReadAccess.UNKNOWN
                        StoredOccasionRightStatus.SUSPENDED -> RemoteOccasionReadAccess.SUSPENDED
                        StoredOccasionRightStatus.REVALIDATION_REQUIRED -> RemoteOccasionReadAccess.REVALIDATION_REQUIRED
                        StoredOccasionRightStatus.OWNED -> if (result.canReadInstalled) RemoteOccasionReadAccess.OWNED
                            else RemoteOccasionReadAccess.REVALIDATION_REQUIRED
                    }
                }
            }
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        RemoteOccasionReadAccess.REVALIDATION_REQUIRED
    }

    override suspend fun permits(revision: OccasionPackageRevision): Boolean =
        evaluate(revision) in setOf(RemoteOccasionReadAccess.FREE, RemoteOccasionReadAccess.OWNED)

    /** Free and paid acquisition are intentionally separate. */
    private fun selectFree(target: RemoteOccasionDownloadTarget): RemoteOccasionArchiveSelection {
        check(!disabled)
        val selection = RemoteOccasionArchiveSelection.select(catalog, target)
        val entry = requireNotNull(catalog.current()).entries.single { it.revision == target.revision }
        require(entry.accessType == OccasionAccessType.FREE) { "A fresh paid download grant is required." }
        return selection
    }

    suspend fun freeSelection(target: RemoteOccasionDownloadTarget): RemoteOccasionArchiveSelection =
        catalogMutex.withLock { selectFree(target) }

    private suspend fun selectPaid(target: RemoteOccasionDownloadTarget): Pair<RemoteOccasionArchiveSelection, PaidOccasionInstallationScope> {
        check(!disabled)
        val selection = RemoteOccasionArchiveSelection.select(catalog, target)
        val entry = requireNotNull(catalog.current()).entries.single { it.revision == target.revision }
        val expected = requireNotNull(scope(entry))
        val test = isolatedPaidAccess
        if (test != null) {
            require(test.supports(expected, target) &&
                test.evaluate(expected, target) == RemoteOccasionReadAccess.OWNED &&
                test.permitsArchive(selection, expected))
        } else {
            val owner = requireNotNull(coordinatorFor(expected)?.takeIf { it.scope == expected })
            val result = owner.evaluateInstalled(target.revision)
            require(result.status == StoredOccasionRightStatus.OWNED && result.canReadInstalled)
        }
        return selection to expected
    }

    /** Local ownership is necessary, never sufficient for a paid archive. */
    suspend fun paidSelection(target: RemoteOccasionDownloadTarget): Pair<RemoteOccasionArchiveSelection, PaidOccasionInstallationScope> =
        catalogMutex.withLock { selectPaid(target) }

    suspend fun commitPaid(selection: RemoteOccasionArchiveSelection, expected: PaidOccasionInstallationScope,
                           publish: suspend () -> Unit) = catalogMutex.withLock {
        val (current, scope) = selectPaid(selection.target)
        check(current.artifact == selection.artifact && scope == expected)
        publish()
    }

    suspend fun commitFree(selection: RemoteOccasionArchiveSelection, publish: suspend () -> Unit) =
        catalogMutex.withLock {
            check(selectFree(selection.target).artifact == selection.artifact) { "Archive selection changed." }
            publish()
        }
}
