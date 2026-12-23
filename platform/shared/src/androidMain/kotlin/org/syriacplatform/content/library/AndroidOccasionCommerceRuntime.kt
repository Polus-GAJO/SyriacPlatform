package org.syriacplatform.content.library

import android.content.Context
import android.content.pm.ApplicationInfo
import java.nio.file.Path
import java.security.MessageDigest
import java.security.SecureRandom
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.syriacplatform.common.result.Result

/**
 * Single Android commerce composition owner, sandbox-only and opt-in.
 * App startup/UI must retain ONE instance and provide the reviewed independent
 * decision fence, store inventory port, publisher pins, authority host and
 * private R2 configuration. No default credentials, new key enrollment,
 * checkout or automatic app startup. Never use LegacyDiagnosticOnly here.
 */
internal class AndroidOccasionCommerceRuntime(
    context: Context,
    private val storeAppId: String,
    publisher: CatalogSignatureVerifier,
    decisionVerifier: EntitlementDecisionSignatureVerifier,
    initialCatalogSequence: Long,
    minimumCurrentSequence: Long,
    authorityHost: String,
    r2Host: String,
    bucket: String,
    fenceFor: (PaidOccasionInstallationScope) -> OccasionDecisionFence,
    private val inventory: suspend (PaidOccasionInstallationScope) -> GooglePlayOccasionVerificationCandidate?,
    freeStage: suspend (RemoteOccasionArchiveSelection) -> StagedOccasionSnapshot
) {
    private val app = requireNotNull(context.applicationContext)
    private val channel = DistributionChannel.SANDBOX
    private val lock = Mutex()
    private var started = false
    private var poisoned = false
    private var envelopes: List<OccasionCatalogEnvelope> = emptyList()
    private val history = OccasionCatalogHistory(channel, publisher, initialCatalogSequence, minimumCurrentSequence)
    private val historyStore = AndroidOccasionCatalogHistoryStore(app, channel)
    private val crypto = AndroidOccasionInstallationProofCrypto
    private val root: Path = app.noBackupFilesDir.resolve("occasion-commerce-runtime-sandbox-v1").toPath()
    private val storage = DirectoryOccasionSnapshotStorage(root.resolve("library"))
    private val registry = InstalledOccasionRegistry(DirectoryInstalledOccasionRegistryPersistence(root.resolve("library")))
    private val installer = LocalOccasionInstaller(registry)
    private val stager = RemoteOccasionArchiveStager(root.resolve("transfers"), storage)
    private val endpoint = AndroidOccasionCommerceHttps(authorityHost)
    private val archive = AndroidPaidOccasionArchiveTransport(r2Host, bucket, stager)
    private val random = SecureRandom()
    private val owners = mutableMapOf<PaidOccasionInstallationScope, OccasionEntitlementCoordinator>()
    private val reconciliation = mutableMapOf<PaidOccasionInstallationScope, OccasionAuthorityReconciliation>()
    private val runtime: RemoteOccasionCommerceLibrary
    private val rights: RemoteOccasionLibraryRights
    private val createReconciler: (PaidOccasionInstallationScope) -> OccasionAuthorityReconciliation

    init {
        require(app.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0 &&
            app.packageName == storeAppId && isDistributionIdentifier(storeAppId) &&
            storeAppId != "org.syriacplatform.commerce.fixture") { "Commerce sandbox host refused." }
        val installation = requireNotNull(AndroidOccasionInstallationKeys.openExisting(channel)) {
            "Explicit installation enrollment required."
        }
        val fingerprint = crypto.publicKeyFingerprint(installation.publicKeySpki())
        val keyOpener = { AndroidOccasionInstallationKeys.openExisting(channel) }
        val hash: (ByteArray) -> ByteArray = { MessageDigest.getInstance("SHA-256").digest(it) }
        fun owner(scope: PaidOccasionInstallationScope): OccasionEntitlementCoordinator =
            synchronized(owners) {
                owners.getOrPut(scope) {
                    OccasionEntitlementCoordinator(scope, AndroidOccasionDecisionPersistence(app, scope),
                        decisionVerifier, keyOpener, crypto, OccasionDecisionOrdering.Independent(fenceFor(scope)))
                }
            }
        val signed = SignedOccasionAuthorityTransport(keyOpener, crypto, hash, endpoint)
        rights = RemoteOccasionLibraryRights(channel, CommerceStore.GOOGLE_PLAY, storeAppId, fingerprint, ::owner)
        val grant = PaidOccasionDownloadGrantClient(keyOpener, crypto, hash,
            { entitlementBytesHex(ByteArray(32).also(random::nextBytes)) }, endpoint, channel, r2Host, bucket,
            { System.currentTimeMillis() / 1000 })
        val paid = PaidOccasionArchiveAcquirer(grant, inventory, archive::stage)
        runtime = RemoteOccasionCommerceLibrary(registry, installer, rights, storage::open, paid, freeStage)
        createReconciler = { scope -> OccasionAuthorityReconciliation(owner(scope), signed) }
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
     * before showing further content. No checkout in this owner. */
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
        return OccasionCommerceManagementSnapshot(rows, admitted)
    }

    suspend fun managementSnapshot(): OccasionCommerceManagementSnapshot =
        withContext(Dispatchers.IO) { lock.withLock { requireReady(); managementSnapshotLocked() } }

    /** UI must first retire active reader/audio/search leases. No automatic
     * retry or native checkout; the action must still be available NOW. */
    suspend fun performManagementAction(action: OccasionCommerceManagementAction): OccasionCommerceManagementOutcome =
        withContext(Dispatchers.IO) {
            lock.withLock {
                requireReady()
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

    /** Read-only use while this owner is retained. UI must not retain native
     * media handles or stale sessions after a rights change/owner retirement. */
    suspend fun readableLibrary(): LocalOccasionLibrary =
        withContext(Dispatchers.IO) { lock.withLock { requireReady(); runtime.library } }
}
