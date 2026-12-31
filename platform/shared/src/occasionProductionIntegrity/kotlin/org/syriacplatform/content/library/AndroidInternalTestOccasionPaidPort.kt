package org.syriacplatform.content.library

import android.app.Activity
import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Source-only single-tester native composition. The eventual runtime must
 * provide a fresh authenticated catalog target, independent dedicated HTTPS
 * endpoint and explicit approved lease + key pin. No default deployment,
 * no fallback to the ordinary paid acquisition/production entitlement cache,
 * no automatic purchasing or enrollment.
 *
 * The runtime must serialize these calls with catalog and registry operations.
 * It must recheck canCommit immediately before publication, and use access
 * for paid reader/media access on every reopening. The V6 launcher does not
 * construct this port.
 */
internal class AndroidInternalTestOccasionPaidPort(
    context: Context,
    playPolicy: ProductionOccasionPlayPolicy,
    expectedInstallationFingerprint: String,
    receiptSpki: ByteArray,
    receiptPin: String,
    leaseExpiresAtMs: Long,
    private val currentTarget: suspend () -> RemoteOccasionDownloadTarget?,
    endpoint: InternalTestEndpoint,
    currentActivity: () -> Activity?
) : AndroidIsolatedOccasionPaidPort {
    private val app = requireNotNull(context.applicationContext)
    private val fingerprint = requireNotNull(
        AndroidProductionInstallationEnrollment.prepare(app, playPolicy, false)
    ).also { require(it == expectedInstallationFingerprint) }
    override val scope = PaidOccasionInstallationScope(
        OccasionPurchaseBinding(
            CommerceStoreProduct(DistributionChannel.PRODUCTION, CommerceStore.GOOGLE_PLAY,
                OCCASION_PRODUCTION_FREE_APP, INTERNAL_TEST_PRODUCT, StorePurchaseKind.NON_CONSUMABLE),
            INTERNAL_TEST_PACKAGE, 379L, "occasion-379"), fingerprint)
    private val policy = ProductionOccasionPricePolicy(mapOf(scope.binding to INTERNAL_TEST_OPTION))
    private val keyOpener = { AndroidOccasionInstallationKeys.openExisting(DistributionChannel.PRODUCTION) }
    private val pinned = { AndroidProductionInstallationEnrollment.hasPinnedIdentity(app, playPolicy, fingerprint) }
    private val verifier = InternalTestProofVerifier(fingerprint, receiptSpki, receiptPin, leaseExpiresAtMs)
    private val client = InternalTestOccasionClient(verifier, keyOpener, pinned, currentTarget, endpoint)
    private val receipts = InternalTestReceiptStore(verifier, AndroidInternalTestReceiptPersistence(app,
        AndroidInternalTestReceiptPersistence.namespace(fingerprint, receiptPin, leaseExpiresAtMs)), keyOpener, pinned)
    private val inventory = AndroidProductionOccasionInventory(app, playPolicy)
    private val prices = AndroidProductionOccasionPrice(app, playPolicy, policy)
    private val checkout = AndroidProductionOccasionCheckout(app, playPolicy, policy, currentActivity, inventory, client)

    init {
        val now = System.currentTimeMillis()
        require(leaseExpiresAtMs > 0 && leaseExpiresAtMs - now <= 86_400_000L)
    }

    override fun supports(scope: PaidOccasionInstallationScope, target: RemoteOccasionDownloadTarget): Boolean =
        scope == this.scope && isInternalTestTarget(target) && client.matchesScope(scope)

    override fun evaluate(scope: PaidOccasionInstallationScope, target: RemoteOccasionDownloadTarget): RemoteOccasionReadAccess =
        if (supports(scope, target)) receipts.access() else RemoteOccasionReadAccess.REVALIDATION_REQUIRED

    override fun permitsArchive(selection: RemoteOccasionArchiveSelection, scope: PaidOccasionInstallationScope): Boolean =
        selection.accessType == OccasionAccessType.PAID &&
            selection.artifact.archiveSha256 == INTERNAL_TEST_ARCHIVE_SHA &&
            selection.artifact.downloadSizeBytes == 76_775_490L &&
            evaluate(scope, selection.target) == RemoteOccasionReadAccess.OWNED

    private suspend fun exact(target: RemoteOccasionDownloadTarget): Boolean =
        supports(scope, target) && currentTarget() == target

    /** Offline caller still needs to resolve an authenticated catalog target;
     * expiry or a lost key cannot confer read access. */
    suspend fun access(target: RemoteOccasionDownloadTarget): RemoteOccasionReadAccess =
        withContext(Dispatchers.IO) {
            if (exact(target)) receipts.access() else RemoteOccasionReadAccess.REVALIDATION_REQUIRED
        }

    override suspend fun supportsCheckout(target: RemoteOccasionDownloadTarget): Boolean =
        withContext(Dispatchers.IO) {
            exact(target) && receipts.access() == RemoteOccasionReadAccess.UNKNOWN && checkout.supports(scope)
        }

    override suspend fun price(target: RemoteOccasionDownloadTarget): OccasionCheckoutPrice? =
        withContext(Dispatchers.IO) {
            if (!supportsCheckout(target)) return@withContext null
            prices.read(scope)?.takeIf { isInternalTestPrice(it) && supportsCheckout(target) }
        }

    /** Only after the user's explicit approval of the temporary displayed
     * price. The SDK port independently queries details/inventory/readiness.
     * Google controls the displayed payment instruments; the operator must
     * cancel unless the licence tester's test payment method is shown. */
    override suspend fun launch(quote: OccasionCommerceCheckoutQuote,
                       metadata: OccasionPurchaseMetadata): OccasionCheckoutLaunchOutcome =
        withContext(Dispatchers.IO) {
            if (quote.approval.scope != scope || metadata.binding != scope.binding ||
                !metadata.offeredByCatalog || !supportsCheckout(quote.target))
                return@withContext OccasionCheckoutLaunchOutcome.REFUSED
            checkout.launch(quote, metadata, receipts.access()) { supportsCheckout(quote.target) }
        }

    /** Fresh inventory only; callbacks, pending or empty are never grants.
     * The server alone verifies the test marker and acknowledges purchases. */
    override suspend fun reconcile(target: RemoteOccasionDownloadTarget, allowEmptyReset: Boolean): OccasionAuthorityOutcome =
        withContext(Dispatchers.IO) {
            if (!exact(target)) return@withContext OccasionAuthorityOutcome.REFUSED
            val candidate = checkout.recover(scope, allowEmptyReset)
                ?: return@withContext OccasionAuthorityOutcome.NO_DECISION
            val decision = client.reconcile(candidate, InternalTestPurchaseOperation.RECHECK)
                ?: return@withContext OccasionAuthorityOutcome.NO_DECISION
            if (exact(target) && receipts.accept(decision)) OccasionAuthorityOutcome.ACCEPTED
            else OccasionAuthorityOutcome.REFUSED
        }

    suspend fun canCommit(selection: RemoteOccasionArchiveSelection): Boolean =
        withContext(Dispatchers.IO) {
            exact(selection.target) && permitsArchive(selection, scope)
        }

    /** Private staging only. The guarded installer must separately validate
     * archive content and invoke canCommit before making it visible. The short
     * grant URL stays in memory, never reaches UI or persistent storage. */
    override suspend fun stage(selection: RemoteOccasionArchiveSelection, stager: RemoteOccasionArchiveStager): StagedOccasionSnapshot =
        withContext(Dispatchers.IO) {
            check(canCommit(selection)) { "Internal test download refused." }
            val accepted = requireNotNull(receipts.current())
            val candidate = requireNotNull(inventory.candidate(scope))
            val grant = requireNotNull(client.download(selection, candidate, accepted))
            check(canCommit(selection) && System.currentTimeMillis() < grant.expiresAtMs)
            AndroidPaidOccasionArchiveTransport(INTERNAL_TEST_R2_HOST, INTERNAL_TEST_R2_BUCKET, stager)
                .stage(selection, grant.url)
        }
}
