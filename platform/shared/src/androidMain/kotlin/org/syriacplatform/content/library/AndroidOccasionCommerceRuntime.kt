package org.syriacplatform.content.library

import android.content.Context
import android.content.pm.ApplicationInfo
import android.net.Uri
import org.syriacplatform.audio.contracts.MediaResourceResolver
import org.syriacplatform.audio.models.MediaResource
import org.syriacplatform.common.types.ErrorCode
import org.syriacplatform.common.types.PlatformError
import org.syriacplatform.content.models.MediaAsset
import java.nio.file.Path
import java.security.MessageDigest
import java.security.SecureRandom
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.syriacplatform.common.result.Result

internal const val OCCASION_COMMERCE_OFFLINE_APP = "org.syriacplatform.commerceoffline"
internal const val OCCASION_COMMERCE_NETWORK_TEST_APP = "org.syriacplatform.sandbox.commerce"
internal const val OCCASION_COMMERCE_READER_TEST_APP = "org.syriacplatform.commerceintegration"

/** Two isolated no-network debug hosts only. No regular or Play app. */
internal fun permitsOfflineCommerceHost(appId: String, debuggable: Boolean,
                                       hasInternet: Boolean, hasBilling: Boolean): Boolean =
    appId in setOf(OCCASION_COMMERCE_OFFLINE_APP, OCCASION_COMMERCE_READER_TEST_APP) &&
        debuggable && !hasInternet && !hasBilling

internal fun isOfflineCommerceFixtureHost(app: Context): Boolean =
    permitsOfflineCommerceHost(app.packageName,
        app.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0,
        app.checkSelfPermission(android.Manifest.permission.INTERNET) == android.content.pm.PackageManager.PERMISSION_GRANTED,
        app.checkSelfPermission("com.android.vending.BILLING") == android.content.pm.PackageManager.PERMISSION_GRANTED)

/** Trusted network configuration; absent only for the separately built,
 * no-INTERNET/no-BILLING offline management sandbox. */
internal data class AndroidOccasionCommerceNetwork(
    val authorityHost: String,
    val r2Host: String,
    val bucket: String,
    val fenceFor: (PaidOccasionInstallationScope) -> OccasionDecisionFence,
    val inventory: suspend (PaidOccasionInstallationScope) -> GooglePlayOccasionVerificationCandidate?,
    val checkout: AndroidOccasionCheckoutPort? = null,
    // Existing accepted network fixture deliberately keeps its bundled FREE ZIP.
    // A separately reviewed sandbox host may opt in; never fall back on refusal.
    val usePrivateFreeArchiveDelivery: Boolean = false,
    // No current host supplies this provider. Restore remains off by default.
    val restoreIntegrityProvider: OccasionRestoreIntegrityTokenProvider? = null
)

/**
 * Single Android commerce composition owner, sandbox-only and opt-in.
 * App startup/UI must retain ONE instance and provide the reviewed independent
 * decision fence, store inventory port, publisher pins, authority host and
 * private R2 configuration. No default credentials, new key enrollment,
 * default checkout port or automatic app startup. Never use LegacyDiagnosticOnly here.
 */
internal class AndroidOccasionCommerceRuntime(
    context: Context,
    private val storeAppId: String,
    publisher: CatalogSignatureVerifier,
    decisionVerifier: EntitlementDecisionSignatureVerifier,
    initialCatalogSequence: Long,
    minimumCurrentSequence: Long,
    private val network: AndroidOccasionCommerceNetwork?,
    correctedNetworkFixture: Boolean = false,
    freeStage: suspend (RemoteOccasionArchiveSelection, RemoteOccasionArchiveStager) -> StagedOccasionSnapshot
) {
    private val app = requireNotNull(context.applicationContext)
    private val channel = DistributionChannel.SANDBOX
    private val lock = Mutex()
    private var started = false
    private var poisoned = false
    private var pendingCheckout: OccasionCommerceCheckoutQuote? = null
    private var envelopes: List<OccasionCatalogEnvelope> = emptyList()
    private val history = OccasionCatalogHistory(channel, publisher, initialCatalogSequence, minimumCurrentSequence)
    private val historyStore = AndroidOccasionCatalogHistoryStore(app, channel, correctedNetworkFixture)
    private val crypto = AndroidOccasionInstallationProofCrypto
    private val root: Path = app.noBackupFilesDir.resolve(if (correctedNetworkFixture)
        "occasion-commerce-runtime-sandbox-v2" else "occasion-commerce-runtime-sandbox-v1").toPath()
    private val storage = DirectoryOccasionSnapshotStorage(root.resolve("library"))
    private val registry = InstalledOccasionRegistry(DirectoryInstalledOccasionRegistryPersistence(root.resolve("library")))
    private val installer = LocalOccasionInstaller(registry)
    private val stager = RemoteOccasionArchiveStager(root.resolve("transfers"), storage)
    private val inventory: suspend (PaidOccasionInstallationScope) -> GooglePlayOccasionVerificationCandidate? =
        network?.inventory ?: { null }
    private val random = SecureRandom()
    private val owners = mutableMapOf<PaidOccasionInstallationScope, OccasionEntitlementCoordinator>()
    private val reconciliation = mutableMapOf<PaidOccasionInstallationScope, OccasionAuthorityReconciliation>()
    private val runtime: RemoteOccasionCommerceLibrary
    private val rights: RemoteOccasionLibraryRights
    private val createReconciler: (PaidOccasionInstallationScope) -> OccasionAuthorityReconciliation

    init {
        val admittedHost = if (network == null) isOfflineCommerceFixtureHost(app)
        else isNetworkCommerceFixtureHost(app) && storeAppId == OCCASION_COMMERCE_NETWORK_TEST_APP
        require(admittedHost && app.packageName == storeAppId && isDistributionIdentifier(storeAppId) &&
            storeAppId != "org.syriacplatform.commerce.fixture") { "Commerce sandbox host refused." }
        require(!correctedNetworkFixture || network != null && storeAppId == OCCASION_COMMERCE_NETWORK_TEST_APP)
        val installation = requireNotNull(AndroidOccasionInstallationKeys.openExisting(channel)) {
            "Explicit installation enrollment required."
        }
        val fingerprint = crypto.publicKeyFingerprint(installation.publicKeySpki())
        val keyOpener = { AndroidOccasionInstallationKeys.openExisting(channel) }
        val hash: (ByteArray) -> ByteArray = { MessageDigest.getInstance("SHA-256").digest(it) }
        // No authority exists in the offline fixture. Reject ALL entitlement
        // signatures (including catalog signatures), and never publish a
        // decision floor. This is not a substitute for a real independent
        // fence; the network mode always supplies its reviewed device fence.
        val verifier = if (network != null) decisionVerifier else object : EntitlementDecisionSignatureVerifier {
            override fun verify(keyId: String, signedBytes: ByteArray, signature: ByteArray) = false
        }
        fun owner(scope: PaidOccasionInstallationScope): OccasionEntitlementCoordinator =
            synchronized(owners) {
                owners.getOrPut(scope) {
                    val fence = network?.fenceFor?.invoke(scope) ?: object : OccasionDecisionFence {
                        override fun readFloor(): OccasionDecisionFloor? = null
                        override fun publish(statement: AuthenticatedOccasionEntitlement): Unit =
                            error("Offline fixture has no decision authority.")
                    }
                    OccasionEntitlementCoordinator(scope, AndroidOccasionDecisionPersistence(app, scope),
                        verifier, keyOpener, crypto, OccasionDecisionOrdering.Independent(fence))
                }
            }
        rights = RemoteOccasionLibraryRights(channel, CommerceStore.GOOGLE_PLAY, storeAppId, fingerprint, ::owner)
        val signed: OccasionAuthorityTransport
        val restore: OccasionAuthorityTransport?
        val paid: PaidOccasionArchiveAcquirer?
        val free: FreeOccasionArchiveAcquirer?
        if (network != null) {
            val endpoint = AndroidOccasionCommerceHttps(network.authorityHost)
            val archive = AndroidPaidOccasionArchiveTransport(network.r2Host, network.bucket, stager)
            // Restore-only v4 must never contact the old purchase/reconciliation route.
            signed = if (network.restoreIntegrityProvider != null) OccasionAuthorityTransport { null }
                else SignedOccasionAuthorityTransport(keyOpener, crypto, hash, endpoint)
            restore = network.restoreIntegrityProvider?.let {
                require(correctedNetworkFixture && network.bucket == "syriacplatform-sandbox")
                SignedOccasionRestoreTransport(keyOpener, crypto, hash, it, endpoint.restoreEndpoint())
            }
            val grant = PaidOccasionDownloadGrantClient(keyOpener, crypto, hash,
                { entitlementBytesHex(ByteArray(32).also(random::nextBytes)) }, endpoint, channel,
                network.r2Host, network.bucket, { System.currentTimeMillis() / 1000 })
            paid = PaidOccasionArchiveAcquirer(grant, inventory, archive::stage)
            free = if (network.usePrivateFreeArchiveDelivery) {
                require(correctedNetworkFixture && network.bucket == "syriacplatform-sandbox")
                val freeGrant = FreeOccasionDownloadGrantClient(storeAppId, fingerprint, keyOpener, crypto,
                    { entitlementBytesHex(ByteArray(32).also(random::nextBytes)) }, endpoint.freeDownloadEndpoint(),
                    network.r2Host, network.bucket, { System.currentTimeMillis() / 1000 })
                FreeOccasionArchiveAcquirer(freeGrant, archive::stage)
            } else null
        } else {
            signed = OccasionAuthorityTransport { null }
            restore = null
            paid = null
            free = null
        }
        runtime = RemoteOccasionCommerceLibrary(registry, installer, rights, storage::open, paid) { selection ->
            if (free != null) free.stage(selection) else freeStage(selection, stager)
        }
        createReconciler = { scope -> OccasionAuthorityReconciliation(owner(scope), signed, restore) }
    }

    private fun requireReady() { check(started && !poisoned) { "Commerce runtime not ready." } }

    /** Cold start: authenticate ALL history before exposing any installed
     * package. An empty/missing history is not permission to restore paid or
     * free records. Bootstrap only from explicit trusted full envelopes and
     * only when no installed registry records exist. Never auto reset. */
    suspend fun start(initialHistory: List<OccasionCatalogEnvelope>? = null) = withContext(Dispatchers.IO) {
        lock.withLock {
            check(!started && !poisoned)
            try {
                val stored = historyStore.read()
                val source = when {
                    stored == null -> requireNotNull(initialHistory).also { require(registry.snapshot().isEmpty()) }
                    initialHistory == null -> stored
                    else -> {
                        // A trusted full update may extend, never replace or
                        // drop, the already durably recorded exact history.
                        require(initialHistory.size >= stored.size && stored.indices.all { i ->
                            val old = stored[i]
                            val next = initialHistory[i]
                            old.keyId == next.keyId && old.payload().contentEquals(next.payload()) &&
                                old.signature().contentEquals(next.signature())
                        })
                        initialHistory
                    }
                }
                val checked = history.authenticate(source)
                if (stored == null || source.size > stored.size) historyStore.write(source)
                checked.forEach { runtime.accept(it) }
                envelopes = source.toList()
                // A new process owns no old reader/native file leases. Only
                // exact registry-retired roots are eligible for cleanup.
                installer.cleanupRemovedSnapshots(storage::deleteRemovedSnapshot)
                runtime.refreshInstalled()
                started = true
            } catch (failure: Throwable) {
                poisoned = true
                withContext(NonCancellable) { rights.disable() }
                throw failure
            }
        }
    }

    /** Durable signed history precedes visibility. On ambiguous failure retire
     * this owner; reopening requires full replay from private storage. */
    suspend fun accept(newEnvelope: OccasionCatalogEnvelope) = withContext(Dispatchers.IO) {
        lock.withLock {
            requireReady()
            val next = history.append(envelopes, newEnvelope)
            if (next.size == envelopes.size) return@withLock
            val verified = history.authenticate(next).last()
            try {
                historyStore.write(next)
                runtime.accept(verified)
                envelopes = next
                runtime.refreshInstalled()
            } catch (failure: Throwable) {
                poisoned = true
                withContext(NonCancellable) { rights.disable() }
                throw failure
            }
        }
    }

    suspend fun rows() = withContext(Dispatchers.IO) { lock.withLock { requireReady(); runtime.rows() } }

    /** Read current native inventory; no local purchase hint can directly
     * grant or revoke a right. Empty inventory preserves prior local access.
     * The app must retire active reader/audio/search UI after this completes,
     * before showing further content. Reconciliation is separate from checkout. */
    suspend fun reconcile(revision: OccasionPackageRevision, operation: OccasionAuthorityOperation): OccasionAuthorityOutcome =
        withContext(Dispatchers.IO) {
            lock.withLock {
                requireReady()
                reconcileLocked(revision, operation)
            }
        }

    private suspend fun reconcileLocked(revision: OccasionPackageRevision,
                                        operation: OccasionAuthorityOperation): OccasionAuthorityOutcome {
        val owner = rights.coordinator(revision) ?: return OccasionAuthorityOutcome.REFUSED
        val scope = owner.scope
        val candidate = inventory(scope) ?: return OccasionAuthorityOutcome.NO_DECISION
        val worker = reconciliation.getOrPut(scope) { createReconciler(scope) }
        val result = worker.reconcile(candidate, operation)
        runtime.refreshInstalled()
        return result
    }

    private suspend fun managementSnapshotLocked(): OccasionCommerceManagementSnapshot {
        val rows = runtime.rows().map(::commerceManagementRow)
        val admitted = runtime.library.entries().map {
            OccasionPackageRevision(it.packageId, it.occasion.id.value, it.contentVersion)
        }.toSet()
        val checkout = network?.checkout
        val checkoutTargets = if (checkout == null) emptySet() else rows.mapNotNull { row ->
            commerceCheckoutTarget(row.source)?.takeIf {
                row.source.purchaseMetadata?.binding?.let(checkout::supports) == true
            }
        }.toSet()
        return OccasionCommerceManagementSnapshot(rows, admitted, checkoutTargets)
    }

    suspend fun managementSnapshot(): OccasionCommerceManagementSnapshot =
        withContext(Dispatchers.IO) { lock.withLock { requireReady(); managementSnapshotLocked() } }

    /** Both quote and launch recheck actual current signed catalog, unknown
     * right and exact scoped binding under the owner lock. Native quote and
     * checkout are deliberately separate explicit gestures; no SDK objects
     * or offer tokens leave the port. */
    private suspend fun checkoutRowLocked(target: RemoteOccasionDownloadTarget): OccasionCommerceManagementRow? {
        val snapshot = managementSnapshotLocked()
        return snapshot.rows.singleOrNull {
            target in snapshot.checkoutTargets && commerceCheckoutTarget(it.source) == target
        }
    }

    suspend fun quoteCheckout(target: RemoteOccasionDownloadTarget): OccasionCommerceCheckoutQuote? =
        withContext(Dispatchers.IO) {
            lock.withLock {
                requireReady()
                pendingCheckout = null
                val port = network?.checkout ?: return@withLock null
                val row = checkoutRowLocked(target) ?: return@withLock null
                val metadata = row.source.purchaseMetadata ?: return@withLock null
                val scope = rights.coordinator(target.revision)?.scope ?: return@withLock null
                if (scope.binding != metadata.binding) return@withLock null
                val price = port.quote(scope) ?: return@withLock null
                OccasionCommerceCheckoutQuote(target, OccasionCheckoutApproval(scope, price)).also {
                    pendingCheckout = it
                }
            }
        }

    suspend fun launchCheckout(quote: OccasionCommerceCheckoutQuote): OccasionCheckoutLaunchOutcome =
        withContext(Dispatchers.IO) {
            lock.withLock {
                requireReady()
                if (pendingCheckout !== quote) return@withLock OccasionCheckoutLaunchOutcome.REFUSED
                pendingCheckout = null
                val port = network?.checkout ?: return@withLock OccasionCheckoutLaunchOutcome.REFUSED
                val row = checkoutRowLocked(quote.target) ?: return@withLock OccasionCheckoutLaunchOutcome.REFUSED
                val metadata = row.source.purchaseMetadata ?: return@withLock OccasionCheckoutLaunchOutcome.REFUSED
                val scope = rights.coordinator(quote.target.revision)?.scope ?: return@withLock OccasionCheckoutLaunchOutcome.REFUSED
                if (scope != quote.approval.scope || scope.binding != metadata.binding)
                    return@withLock OccasionCheckoutLaunchOutcome.REFUSED
                port.launch(quote.approval, metadata, row.source.access)
            }
        }

    /** UI must first retire active reader/audio/search leases. This action path
     * never opens checkout or retries; the action must still be available NOW. */
    suspend fun performManagementAction(action: OccasionCommerceManagementAction): OccasionCommerceManagementOutcome =
        withContext(Dispatchers.IO) {
            lock.withLock {
                requireReady()
                pendingCheckout = null
                if (!managementSnapshotLocked().permits(action))
                    return@withLock OccasionCommerceManagementOutcome.REFUSED
                when (action) {
                    is OccasionCommerceManagementAction.Verify -> when (reconcileLocked(action.revision, action.operation)) {
                        OccasionAuthorityOutcome.ACCEPTED -> OccasionCommerceManagementOutcome.COMPLETED
                        OccasionAuthorityOutcome.NO_DECISION -> OccasionCommerceManagementOutcome.NO_NEW_DECISION
                        OccasionAuthorityOutcome.REFUSED -> OccasionCommerceManagementOutcome.REFUSED
                    }
                    else -> {
                        val result = when (action) {
                            is OccasionCommerceManagementAction.Download -> runtime.add(action.target)
                            is OccasionCommerceManagementAction.Update -> runtime.replace(action.previous, action.target)
                            is OccasionCommerceManagementAction.Remove -> runtime.remove(action.previous)
                            else -> error("Unsupported management action.")
                        }
                        if (result is Result.Success) OccasionCommerceManagementOutcome.COMPLETED
                        else OccasionCommerceManagementOutcome.REFUSED
                    }
                }
            }
        }

    suspend fun add(target: RemoteOccasionDownloadTarget) =
        withContext(Dispatchers.IO) { lock.withLock { requireReady(); runtime.add(target) } }

    suspend fun replace(previous: InstalledOccasionRecord, target: RemoteOccasionDownloadTarget) =
        withContext(Dispatchers.IO) { lock.withLock { requireReady(); runtime.replace(previous, target) } }

    suspend fun remove(previous: InstalledOccasionRecord) =
        withContext(Dispatchers.IO) { lock.withLock { requireReady(); runtime.remove(previous) } }

    internal suspend fun readerIndexEntries(): List<OccasionLibraryEntry> =
        withContext(Dispatchers.IO) {
            lock.withLock {
                requireReady()
                require(network == null && storeAppId == OCCASION_COMMERCE_READER_TEST_APP)
                runtime.library.entries()
            }
        }

    /**
     * Native media only for the free, installed offline reader-integration
     * package. Do not use this path for paid content or the network test host.
     * The caller must wrap the returned resolver in a one-reader lifetime
     * lease and retire playback before any management operation.
     */
    internal suspend fun freeReaderMediaResolver(session: OccasionPackageSession): MediaResourceResolver =
        withContext(Dispatchers.IO) {
            lock.withLock {
                requireReady()
                require(network == null && storeAppId == OCCASION_COMMERCE_READER_TEST_APP)
                require(runtime.library.isCurrentReadable(session))
                val revision = OccasionPackageRevision(session.entry.packageId, session.entry.occasion.id.value,
                    session.entry.contentVersion)
                require(rights.evaluate(revision) == RemoteOccasionReadAccess.FREE)
                val record = registry.snapshot().single { it.revision == revision }
                object : MediaResourceResolver {
                    override fun resolve(mediaAsset: MediaAsset): Result<MediaResource> {
                        if (!session.ownsMedia(mediaAsset)) return Result.Failure(PlatformError(
                            ErrorCode.ENTITY_NOT_FOUND, "Media does not belong to this Occasion."
                        ))
                        return try {
                            val path = requireNotNull(storage.resolveInstalledMedia(record.rootToken, mediaAsset.path))
                            Result.Success(MediaResource(mediaAsset.id, Uri.fromFile(path.toFile()).toString()))
                        } catch (_: Exception) {
                            Result.Failure(PlatformError(ErrorCode.RESOURCE_UNAVAILABLE, "Installed test media unavailable."))
                        }
                    }
                }
            }
        }

    /** Read-only use while this owner is retained. UI must not retain native
     * media handles or stale sessions after a rights change/owner retirement. */
    suspend fun readableLibrary(): LocalOccasionLibrary =
        withContext(Dispatchers.IO) { lock.withLock { requireReady(); runtime.library } }
}
