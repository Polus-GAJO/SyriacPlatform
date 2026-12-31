package org.syriacplatform.content.library

import android.content.Context
import android.content.pm.ApplicationInfo
import android.net.Uri
import org.syriacplatform.audio.contracts.MediaResourceResolver
import java.nio.file.Path
import java.security.MessageDigest
import java.security.SecureRandom
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.syriacplatform.common.result.Result
import org.syriacplatform.common.types.ErrorCode
import org.syriacplatform.common.types.PlatformError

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
 * Single Android commerce composition owner, sandbox or explicit held production candidate.
 * App startup/UI must retain ONE instance and provide the reviewed independent
 * decision fence, store inventory port, publisher pins, authority host and
 * private R2 configuration. No default credentials, new key enrollment,
 * default checkout port or automatic app startup. Never use LegacyDiagnosticOnly here.
 */
internal class AndroidOccasionCommerceRuntime(
    context: Context,
    private val storeAppId: String,
    publisher: CatalogSignatureVerifier?,
    decisionVerifier: EntitlementDecisionSignatureVerifier?,
    initialCatalogSequence: Long,
    minimumCurrentSequence: Long,
    private val network: AndroidOccasionCommerceNetwork?,
    correctedNetworkFixture: Boolean = false,
    private val production: AndroidProductionOccasionRuntimeConfig? = null,
    freeStage: suspend (RemoteOccasionArchiveSelection, RemoteOccasionArchiveStager) -> StagedOccasionSnapshot
) {
    private val app = requireNotNull(context.applicationContext)
    internal val isProduction: Boolean get() = production != null
    internal val isInternalPaidTest: Boolean get() = production?.isolatedPaidFactory != null
    private val firstFreeOnly = production?.firstFreeOnly == true
    private val channel = if (production == null) DistributionChannel.SANDBOX else DistributionChannel.PRODUCTION
    private val activeNetwork = production?.network ?: network
    // Refuse a crossed environment before constructing any local storage.
    init {
        if (production != null) {
            require(network == null && publisher == null && decisionVerifier == null && !correctedNetworkFixture &&
                initialCatalogSequence == 1L && minimumCurrentSequence == production.minimumCatalogSequence &&
                storeAppId == OCCASION_PRODUCTION_FREE_APP && isReviewedProductionOccasionHost(app, production.playPolicy))
        } else {
            require(publisher != null && decisionVerifier != null)
        }
    }
    private val productionFingerprint = production?.let {
        requireNotNull(AndroidProductionInstallationEnrollment.prepare(app, it.playPolicy, false)) {
            "Explicit pinned production installation required."
        }
    }
    private val lock = Mutex()
    private var started = false
    private var poisoned = false
    private var pendingCheckout: OccasionCommerceCheckoutQuote? = null
    private var envelopes: List<OccasionCatalogEnvelope> = emptyList()
    private val history = if (production != null) AndroidProductionOccasionCatalog.history(minimumCurrentSequence)
        else OccasionCatalogHistory(channel, requireNotNull(publisher), initialCatalogSequence, minimumCurrentSequence)
    private val productionCatalog = production?.let { AndroidProductionCatalogTransport(it.catalogHost, minimumCurrentSequence) }
    private val historyStore = AndroidOccasionCatalogHistoryStore(app, channel, correctedNetworkFixture)
    private val crypto = AndroidOccasionInstallationProofCrypto
    private val root: Path = app.noBackupFilesDir.resolve(when {
        production != null -> "occasion-commerce-runtime-production-v1"
        correctedNetworkFixture -> "occasion-commerce-runtime-sandbox-v2"
        else -> "occasion-commerce-runtime-sandbox-v1"
    }).toPath()
    private val storage = DirectoryOccasionSnapshotStorage(root.resolve("library"))
    private val registry = InstalledOccasionRegistry(DirectoryInstalledOccasionRegistryPersistence(root.resolve("library")))
    private val installer = LocalOccasionInstaller(registry)
    private val stager = RemoteOccasionArchiveStager(root.resolve("transfers"), storage)
    private val inventory: suspend (PaidOccasionInstallationScope) -> GooglePlayOccasionVerificationCandidate? =
        activeNetwork?.inventory ?: { null }
    private val random = SecureRandom()
    private val owners = mutableMapOf<PaidOccasionInstallationScope, OccasionEntitlementCoordinator>()
    private val reconciliation = mutableMapOf<PaidOccasionInstallationScope, OccasionAuthorityReconciliation>()
    private val runtime: RemoteOccasionCommerceLibrary
    private val rights: RemoteOccasionLibraryRights
    private val internalPaidTest: AndroidIsolatedOccasionPaidPort?
    private val readerMedia: InstalledOccasionReaderMedia
    private val onlineAdmission: ProductionOccasionOnlineAdmission?
    private val createReconciler: (PaidOccasionInstallationScope) -> OccasionAuthorityReconciliation

    init {
        val admittedHost = when {
            production != null -> isReviewedProductionOccasionHost(app, production.playPolicy)
            activeNetwork == null -> isOfflineCommerceFixtureHost(app)
            else -> isNetworkCommerceFixtureHost(app) && storeAppId == OCCASION_COMMERCE_NETWORK_TEST_APP
        }
        require(admittedHost && app.packageName == storeAppId && isDistributionIdentifier(storeAppId) &&
            storeAppId != "org.syriacplatform.commerce.fixture") { "Commerce host refused." }
        require(!correctedNetworkFixture || activeNetwork != null && storeAppId == OCCASION_COMMERCE_NETWORK_TEST_APP)
        val installation = requireNotNull(AndroidOccasionInstallationKeys.openExisting(channel)) {
            "Explicit installation enrollment required."
        }
        val fingerprint = crypto.publicKeyFingerprint(installation.publicKeySpki())
        val keyOpener = { AndroidOccasionInstallationKeys.openExisting(channel) }
        if (production != null) require(productionFingerprint == fingerprint) { "Production identity changed." }
        onlineAdmission = production?.admission(fingerprint)
        val hash: (ByteArray) -> ByteArray = { MessageDigest.getInstance("SHA-256").digest(it) }
        // No authority exists in the offline fixture. Reject ALL entitlement
        // signatures (including catalog signatures), and never publish a
        // decision floor. This is not a substitute for a real independent
        // fence; the network mode always supplies its reviewed device fence.
        val verifier = production?.decisionVerifier ?: if (activeNetwork != null) requireNotNull(decisionVerifier) else object : EntitlementDecisionSignatureVerifier {
            override fun verify(keyId: String, signedBytes: ByteArray, signature: ByteArray) = false
        }
        fun owner(scope: PaidOccasionInstallationScope): OccasionEntitlementCoordinator =
            synchronized(owners) {
                owners.getOrPut(scope) {
                    val fence = activeNetwork?.fenceFor?.invoke(scope) ?: object : OccasionDecisionFence {
                        override fun readFloor(): OccasionDecisionFloor? = null
                        override fun publish(statement: AuthenticatedOccasionEntitlement): Unit =
                            error("Offline fixture has no decision authority.")
                    }
                    OccasionEntitlementCoordinator(scope, AndroidOccasionDecisionPersistence(app, scope),
                        verifier, keyOpener, crypto, OccasionDecisionOrdering.Independent(fence))
                }
            }
        var testCatalogOwner: RemoteOccasionLibraryRights? = null
        internalPaidTest = production?.isolatedPaidFactory?.invoke {
            testCatalogOwner?.current()?.let { catalog ->
                catalog.entries.singleOrNull { it.revision.occasionId == 379L }?.let { catalog.downloadTarget(it.revision) }
            }
        }
        rights = RemoteOccasionLibraryRights(channel, CommerceStore.GOOGLE_PLAY, storeAppId, fingerprint, internalPaidTest) { scope ->
            if (firstFreeOnly) null else owner(scope)
        }
        testCatalogOwner = rights
        val signed: OccasionAuthorityTransport
        val restore: OccasionAuthorityTransport?
        val paid: RemoteOccasionPaidArchiveStage?
        val free: FreeOccasionArchiveAcquirer?
        if (activeNetwork != null) {
            val endpoint = AndroidOccasionCommerceHttps(activeNetwork.authorityHost)
            val archive = AndroidPaidOccasionArchiveTransport(activeNetwork.r2Host, activeNetwork.bucket, stager)
            // Restore-only v4 must never contact the old purchase/reconciliation route.
            signed = if (firstFreeOnly || production == null && activeNetwork.restoreIntegrityProvider != null) OccasionAuthorityTransport { null }
                else SignedOccasionAuthorityTransport(keyOpener, crypto, hash, endpoint)
            restore = if (firstFreeOnly) null else activeNetwork.restoreIntegrityProvider?.let {
                require(production != null || correctedNetworkFixture && activeNetwork.bucket == "syriacplatform-sandbox")
                SignedOccasionRestoreTransport(keyOpener, crypto, hash, it, endpoint.restoreEndpoint(), expectedChannel = channel)
            }
            val test = internalPaidTest
            paid = if (test != null) RemoteOccasionPaidArchiveStage { selection, scope ->
                require(test.scope == scope)
                test.stage(selection, stager)
            } else if (firstFreeOnly) null else {
                val grant = PaidOccasionDownloadGrantClient(keyOpener, crypto, hash,
                    { entitlementBytesHex(ByteArray(32).also(random::nextBytes)) }, endpoint, channel,
                    activeNetwork.r2Host, activeNetwork.bucket, { System.currentTimeMillis() / 1000 })
                PaidOccasionArchiveAcquirer(grant, inventory, archive::stage)
            }
            free = if (activeNetwork.usePrivateFreeArchiveDelivery) {
                require(production != null || correctedNetworkFixture && activeNetwork.bucket == "syriacplatform-sandbox")
                val freeGrant = FreeOccasionDownloadGrantClient(storeAppId, fingerprint, keyOpener, crypto,
                    { entitlementBytesHex(ByteArray(32).also(random::nextBytes)) }, endpoint.freeDownloadEndpoint(),
                    activeNetwork.r2Host, activeNetwork.bucket, { System.currentTimeMillis() / 1000 }, channel = channel)
                FreeOccasionArchiveAcquirer(freeGrant, archive::stage)
            } else null
        } else {
            signed = OccasionAuthorityTransport { null }
            restore = null
            paid = null
            free = null
        }
        runtime = RemoteOccasionCommerceLibrary(registry, installer, rights, storage::open, paid) { selection ->
            check(!isInternalPaidTest) { "Retired free download is not available in the paid test." }
            if (free != null) free.stage(selection)
            else {
                check(production == null) { "Production requires a private free grant." }
                freeStage(selection, stager)
            }
        }
        readerMedia = InstalledOccasionReaderMedia(runtime.library, registry, rights, allowPaid = activeNetwork != null && (!firstFreeOnly || internalPaidTest != null)) { record, asset ->
            storage.resolveInstalledMedia(record.rootToken, asset.path)?.let { Uri.fromFile(it.toFile()).toString() }
        }
        createReconciler = { scope ->
            check(!firstFreeOnly)
            OccasionAuthorityReconciliation(owner(scope), signed, restore)
        }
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
                    stored == null -> {
                        require(registry.snapshot().isEmpty())
                        // First install may fetch signed metadata; existing local
                        // history always starts offline without a network call.
                        requireNotNull(initialHistory ?: productionCatalog?.fetchExtension(emptyList()))
                    }
                    initialHistory == null -> stored
                    else -> initialHistory
                }
                if (firstFreeOnly) requireFirstFreeLibraryHistory(source)
                val checked = history.authenticateExtension(stored.orEmpty(), source)
                if (stored == null || source.size > stored.size) historyStore.write(source)
                runtime.acceptExtension(checked)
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
            acceptHistoryLocked(next)
        }
    }

    /** Explicit full-history update on the same owner; no automatic
     * download, checkout or network endpoint is enabled by this method. */
    suspend fun acceptHistory(candidate: List<OccasionCatalogEnvelope>) = withContext(Dispatchers.IO) {
        lock.withLock {
            requireReady()
            acceptHistoryLocked(candidate.toList())
        }
    }

    private suspend fun acceptHistoryLocked(candidate: List<OccasionCatalogEnvelope>) {
        val next = candidate.toList()
        if (firstFreeOnly) requireFirstFreeLibraryHistory(next)
        val verified = history.authenticateExtension(envelopes, next)
        if (next.size == envelopes.size) return
        readerMedia.retire()
        pendingCheckout = null
        try {
            historyStore.write(next)
            runtime.acceptExtension(verified.drop(envelopes.size))
            envelopes = next
            runtime.refreshInstalled()
        } catch (failure: Throwable) {
            poisoned = true
            withContext(NonCancellable) { rights.disable() }
            throw failure
        }
    }

    /** Explicit metadata-only update. No installation admission and no
     * purchase/download; failure preserves the persisted catalog and rights. */
    suspend fun refreshProductionCatalog(): Boolean = withContext(Dispatchers.IO) {
        lock.withLock {
            requireReady()
            val transport = productionCatalog ?: return@withLock false
            val next = transport.fetchExtension(envelopes) ?: return@withLock false
            acceptHistoryLocked(next)
            true
        }
    }

    private suspend fun allowOnlineAction(): Boolean =
        if (production == null) true else requireNotNull(onlineAdmission).allow()

    private fun onlineRefused(): Result<InstalledOccasionRecord> =
        Result.Failure(PlatformError(ErrorCode.RESOURCE_UNAVAILABLE, "Installation admission refused."))

    private suspend fun permitsAcquisition(target: RemoteOccasionDownloadTarget): Boolean {
        val test = internalPaidTest
        if (test != null) return test.supports(test.scope, target) &&
            rights.evaluate(target.revision) == RemoteOccasionReadAccess.OWNED &&
            rights.current()?.downloadTarget(target.revision) == target
        return (!firstFreeOnly || isFirstFreeLibraryTarget(target)) && allowOnlineAction()
    }

    private suspend fun downloadLocked(target: RemoteOccasionDownloadTarget): Result<InstalledOccasionRecord> =
        if (!permitsAcquisition(target)) onlineRefused() else runtime.add(target)

    private suspend fun updateLocked(previous: InstalledOccasionRecord, target: RemoteOccasionDownloadTarget): Result<InstalledOccasionRecord> =
        if (!permitsAcquisition(target)) onlineRefused() else runtime.replace(previous, target)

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
                                        operation: OccasionAuthorityOperation,
                                        allowEmptyReset: Boolean = true): OccasionAuthorityOutcome {
        val test = internalPaidTest
        if (test != null) {
            if (operation != OccasionAuthorityOperation.RECHECK) return OccasionAuthorityOutcome.REFUSED
            val target = rights.current()?.downloadTarget(revision) ?: return OccasionAuthorityOutcome.REFUSED
            if (!test.supports(test.scope, target) || !rights.canReconcile(revision)) return OccasionAuthorityOutcome.REFUSED
            readerMedia.retire()
            val outcome = test.reconcile(target, allowEmptyReset)
            runtime.refreshInstalled()
            return outcome
        }
        if (firstFreeOnly) return OccasionAuthorityOutcome.REFUSED
        if (production != null && operation != OccasionAuthorityOperation.RECHECK) return OccasionAuthorityOutcome.REFUSED
        readerMedia.retire()
        val owner = rights.coordinator(revision) ?: return OccasionAuthorityOutcome.REFUSED
        if (!allowOnlineAction()) return OccasionAuthorityOutcome.REFUSED
        val scope = owner.scope
        // Explicit production recovery accepts a fresh exact UNACKNOWLEDGED
        // candidate for server RECHECK only. The paid download path still uses
        // the acknowledged-only inventory port. No callback grants a right.
        val recovery = production?.checkoutPort
        val candidate = (if (recovery != null) recovery.recover(scope, allowEmptyReset) else inventory(scope))
            ?: return OccasionAuthorityOutcome.NO_DECISION
        val worker = reconciliation.getOrPut(scope) { createReconciler(scope) }
        val result = worker.reconcile(candidate, operation)
        runtime.refreshInstalled()
        return result
    }

    private suspend fun managementSnapshotLocked(): OccasionCommerceManagementSnapshot {
        val rows = runtime.rows().map(::commerceManagementRow).map { row ->
            // Production uses RECHECK for both purchase recovery and restore.
            // Server independently validates token, source and correlation.
            val test = internalPaidTest
            if (test != null) row.copy(
                verify = row.verify?.copy(operation = OccasionAuthorityOperation.RECHECK),
                acquisition = row.acquisition?.takeIf {
                    row.source.target?.let { test.supports(test.scope, it) } == true
                }) else if (firstFreeOnly) row.copy(
                verify = null, acquisition = row.acquisition?.takeIf {
                    row.source.target?.let(::isFirstFreeLibraryTarget) == true
                }) else if (production == null) row else row.copy(verify = row.verify?.copy(operation = OccasionAuthorityOperation.RECHECK))
        }
        val admitted = runtime.library.entries().map {
            OccasionPackageRevision(it.packageId, it.occasion.id.value, it.contentVersion)
        }.toSet()
        val checkout = if (production == null) activeNetwork?.checkout else null
        val productionCheckout = production?.checkoutPort
        val checkoutTargets = rows.mapNotNull { row ->
            val target = commerceCheckoutTarget(row.source) ?: return@mapNotNull null
            val binding = row.source.purchaseMetadata?.binding ?: return@mapNotNull null
            val test = internalPaidTest
            if (test != null) {
                target.takeIf { test.scope.binding == binding && test.supportsCheckout(it) }
            } else if (productionCheckout != null) {
                val scope = rights.coordinator(target.revision)?.scope ?: return@mapNotNull null
                target.takeIf { scope.binding == binding && productionCheckout.supports(scope) }
            } else target.takeIf { checkout?.supports(binding) == true }
        }.toSet()
        val priceReader = production?.priceReader
        val priceTargets = if (priceReader == null) emptySet() else rows.mapNotNull { row ->
            commerceCheckoutTarget(row.source)?.takeIf {
                it !in checkoutTargets && row.source.purchaseMetadata?.binding?.let(priceReader::supports) == true
            }
        }.toSet()
        return OccasionCommerceManagementSnapshot(rows, admitted, checkoutTargets, priceTargets)
    }

    suspend fun managementSnapshot(): OccasionCommerceManagementSnapshot =
        withContext(Dispatchers.IO) { lock.withLock { requireReady(); managementSnapshotLocked() } }

    /** Explicit display-only read. No pending checkout approval is created.
     * Recheck the exact signed target, installation admission and scoped binding
     * under the owner lock. A stale, free, withdrawn or owned row cannot read.
     * Local Play price is informational, not proof the item can be bought. */
    suspend fun readProductionPrice(target: RemoteOccasionDownloadTarget): ProductionOccasionDisplayedPrice? =
        withContext(Dispatchers.IO) {
            lock.withLock {
                requireReady()
                val reader = production?.priceReader ?: return@withLock null
                val snapshot = managementSnapshotLocked()
                val row = snapshot.rows.singleOrNull {
                    target in snapshot.productionPriceTargets && commerceCheckoutTarget(it.source) == target
                } ?: return@withLock null
                val binding = row.source.purchaseMetadata?.binding ?: return@withLock null
                val scope = rights.coordinator(target.revision)?.scope ?: return@withLock null
                if (scope.binding != binding || !reader.supports(binding) || !allowOnlineAction()) return@withLock null
                val price = reader.read(scope) ?: return@withLock null
                if (target !in managementSnapshotLocked().productionPriceTargets) return@withLock null
                ProductionOccasionDisplayedPrice(target, price)
            }
        }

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
                val row = checkoutRowLocked(target) ?: return@withLock null
                val metadata = row.source.purchaseMetadata ?: return@withLock null
                val test = internalPaidTest
                val scope = test?.scope ?: rights.coordinator(target.revision)?.scope ?: return@withLock null
                if (scope.binding != metadata.binding) return@withLock null
                val price = if (test != null) test.price(target) else if (production != null) {
                    if (production.checkoutPort?.supports(scope) != true || !allowOnlineAction()) return@withLock null
                    production.priceReader?.read(scope)
                } else activeNetwork?.checkout?.quote(scope)
                if (price == null || checkoutRowLocked(target) == null) return@withLock null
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
                val row = checkoutRowLocked(quote.target) ?: return@withLock OccasionCheckoutLaunchOutcome.REFUSED
                val metadata = row.source.purchaseMetadata ?: return@withLock OccasionCheckoutLaunchOutcome.REFUSED
                val test = internalPaidTest
                val scope = test?.scope ?: rights.coordinator(quote.target.revision)?.scope ?: return@withLock OccasionCheckoutLaunchOutcome.REFUSED
                if (scope != quote.approval.scope || scope.binding != metadata.binding)
                    return@withLock OccasionCheckoutLaunchOutcome.REFUSED
                if (test != null) {
                    val launched = test.launch(quote, metadata)
                    if (launched != OccasionCheckoutLaunchOutcome.REFUSED)
                        reconcileLocked(quote.target.revision, OccasionAuthorityOperation.RECHECK, allowEmptyReset = false)
                    return@withLock launched
                }
                if (production == null) {
                    val port = activeNetwork?.checkout ?: return@withLock OccasionCheckoutLaunchOutcome.REFUSED
                    return@withLock port.launch(quote.approval, metadata, row.source.access)
                }
                val port = production.checkoutPort ?: return@withLock OccasionCheckoutLaunchOutcome.REFUSED
                if (!allowOnlineAction()) return@withLock OccasionCheckoutLaunchOutcome.REFUSED
                val readiness = production.checkoutReadiness()
                val launched = port.launch(quote, metadata, row.source.access) {
                    withContext(Dispatchers.IO) {
                        checkoutRowLocked(quote.target) != null &&
                            readiness.check(scope, quote.target, quote.approval.price.optionId)
                    }
                }
                if (launched != OccasionCheckoutLaunchOutcome.REFUSED) {
                    // A single fresh recovery query after checkout. Never
                    // reopen Google Play automatically. On cancellation/process
                    // death the explicit Verify action performs the same RECHECK.
                    reconcileLocked(quote.target.revision, OccasionAuthorityOperation.RECHECK, allowEmptyReset = false)
                }
                launched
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
                readerMedia.retire()
                when (action) {
                    is OccasionCommerceManagementAction.Verify -> when (reconcileLocked(action.revision, action.operation)) {
                        OccasionAuthorityOutcome.ACCEPTED -> OccasionCommerceManagementOutcome.COMPLETED
                        OccasionAuthorityOutcome.NO_DECISION -> OccasionCommerceManagementOutcome.NO_NEW_DECISION
                        OccasionAuthorityOutcome.REFUSED -> OccasionCommerceManagementOutcome.REFUSED
                    }
                    else -> {
                        val result = when (action) {
                            is OccasionCommerceManagementAction.Download -> downloadLocked(action.target)
                            is OccasionCommerceManagementAction.Update -> updateLocked(action.previous, action.target)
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
        withContext(Dispatchers.IO) { lock.withLock { requireReady(); readerMedia.retire(); downloadLocked(target) } }

    suspend fun replace(previous: InstalledOccasionRecord, target: RemoteOccasionDownloadTarget) =
        withContext(Dispatchers.IO) { lock.withLock { requireReady(); readerMedia.retire(); updateLocked(previous, target) } }

    suspend fun remove(previous: InstalledOccasionRecord) =
        withContext(Dispatchers.IO) { lock.withLock { requireReady(); readerMedia.retire(); runtime.remove(previous) } }

    internal suspend fun readerIndexEntries(): List<OccasionLibraryEntry> =
        withContext(Dispatchers.IO) {
            lock.withLock {
                requireReady()
                requireReaderHost()
                runtime.library.entries()
            }
        }

    // The original offline management APK has no reader host. The guarded
    // network runtime can prepare owned media, but no new UI factory or
    // production launcher is enabled by this capability.
    private fun requireReaderHost() {
        require(when {
            production != null -> storeAppId == OCCASION_PRODUCTION_FREE_APP &&
                isReviewedProductionOccasionHost(app, production.playPolicy)
            activeNetwork == null -> storeAppId == OCCASION_COMMERCE_READER_TEST_APP
            else -> storeAppId == OCCASION_COMMERCE_NETWORK_TEST_APP
        })
    }

    /** Exact registered snapshot, authenticated FREE or locally OWNED access
     * and an owner-retired native media lease. The caller must still stop
     * playback before management/reconciliation (already delivered URIs
     * cannot be revoked). The offline integration remains free-only. */
    internal suspend fun readerMediaResolver(session: OccasionPackageSession): MediaResourceResolver =
        withContext(Dispatchers.IO) {
            lock.withLock {
                requireReady()
                requireReaderHost()
                readerMedia.open(session)
            }
        }

    /** Read-only use while this owner is retained. UI must not retain native
     * media handles or stale sessions after a rights change/owner retirement. */
    suspend fun readableLibrary(): LocalOccasionLibrary =
        withContext(Dispatchers.IO) { lock.withLock { requireReady(); runtime.library } }
}
