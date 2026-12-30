package org.syriacplatform.content.library

import android.app.Activity
import android.content.Context
import android.system.Os
import android.system.OsConstants
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryProductDetailsResult
import com.android.billingclient.api.QueryPurchasesParams
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Separate production and isolated real-app test attempt namespaces.
 * Small per-scope marker, never shared between these two modes.
 * No purchase token or signed receipt is written by this adapter. */
private class AndroidProductionCheckoutAttempts(context: Context, private val internalTest: Boolean) : ProductionCheckoutAttemptStore {
    private val root = context.noBackupFilesDir.resolve(if (internalTest)
        "occasion-internal-test-checkout-v1" else "occasion-commerce-runtime-production-v1")
    private fun file(scope: PaidOccasionInstallationScope) = root.resolve("checkout-" +
        (if (internalTest) internalTestCheckoutCorrelation(scope.installationKeyFingerprint) else productionCheckoutCorrelation(scope)))
    private fun syncDirectory(path: java.io.File = root) {
        val directory = Os.open(path.absolutePath, OsConstants.O_RDONLY, 0)
        try {
            check(OsConstants.S_ISDIR(Os.fstat(directory).st_mode))
            Os.fsync(directory)
        } finally { Os.close(directory) }
    }

    override fun available(scope: PaidOccasionInstallationScope): Boolean = try {
        (Files.isDirectory(root.toPath(), NOFOLLOW_LINKS) || Files.notExists(root.toPath(), NOFOLLOW_LINKS)) &&
            Files.notExists(file(scope).toPath(), NOFOLLOW_LINKS)
    } catch (_: Exception) { false }

    override fun reserve(scope: PaidOccasionInstallationScope): Boolean = try {
        val marker = file(scope)
        if (Files.notExists(root.toPath(), NOFOLLOW_LINKS)) {
            Files.createDirectory(root.toPath())
            syncDirectory(requireNotNull(root.parentFile))
        }
        if (!available(scope) || !marker.createNewFile()) false
        else {
            FileOutputStream(marker, true).use { it.fd.sync() }
            syncDirectory()
            true
        }
    } catch (_: Exception) { false }

    override fun clearAfterEmpty(scope: PaidOccasionInstallationScope): Boolean = try {
        val marker = file(scope).toPath()
        if (!Files.isDirectory(root.toPath(), NOFOLLOW_LINKS)) false
        else if (Files.notExists(marker, NOFOLLOW_LINKS)) true
        else if (!Files.isRegularFile(marker, NOFOLLOW_LINKS)) false
        else { Files.delete(marker); syncDirectory(); true }
    } catch (_: Exception) { false }
}

/** Explicitly enabled held native checkout. Fresh exact base-price query and
 * complete inventory in one BillingClient, then signed authority readiness
 * immediately before one foreground launch. Callback rows are never used.
 * No SDK acknowledgement, consume, retries or ownership decisions here. */
internal class AndroidProductionOccasionCheckout(
    context: Context,
    private val playPolicy: ProductionOccasionPlayPolicy,
    private val pricePolicy: ProductionOccasionPricePolicy,
    private val currentActivity: () -> Activity?,
    private val inventory: AndroidProductionOccasionInventory,
    private val internalTestClient: InternalTestOccasionClient? = null
) : ProductionOccasionCheckoutPort {
    private val app = requireNotNull(context.applicationContext)
    private val attempts = AndroidProductionCheckoutAttempts(app, internalTestClient != null)

    private fun pinned(scope: PaidOccasionInstallationScope) =
        AndroidProductionInstallationEnrollment.hasPinnedIdentity(app, playPolicy, scope.installationKeyFingerprint)

    override fun supports(scope: PaidOccasionInstallationScope): Boolean =
        pricePolicy.optionFor(scope.binding) != null && pinned(scope) &&
            (internalTestClient?.matchesScope(scope) != false) && attempts.available(scope)

    private fun foreground(): Activity? = currentActivity()?.takeIf { activity ->
        activity.applicationContext == app && !activity.isFinishing && !activity.isDestroyed &&
            (activity as? LifecycleOwner)?.lifecycle?.currentState?.isAtLeast(Lifecycle.State.RESUMED) == true
    }

    override suspend fun recover(scope: PaidOccasionInstallationScope, allowEmptyReset: Boolean): GooglePlayOccasionVerificationCandidate? {
        val observation = inventory.observe(scope)
        return withContext(Dispatchers.IO) {
            if (!pinned(scope) || internalTestClient?.matchesScope(scope) == false) null else recoverProductionCheckout(scope, observation, attempts, allowEmptyReset)
        }
    }

    override suspend fun launch(quote: OccasionCommerceCheckoutQuote, metadata: OccasionPurchaseMetadata,
                                access: RemoteOccasionReadAccess, ready: suspend () -> Boolean): OccasionCheckoutLaunchOutcome =
        withContext(Dispatchers.Main.immediate) {
            val scope = quote.approval.scope
            val optionId = pricePolicy.optionFor(scope.binding) ?: return@withContext OccasionCheckoutLaunchOutcome.REFUSED
            if (internalTestClient != null && (!isInternalTestTarget(quote.target) || !isInternalTestPrice(quote.approval.price)))
                return@withContext OccasionCheckoutLaunchOutcome.REFUSED
            if (foreground() == null || !withContext(Dispatchers.IO) { supports(scope) })
                return@withContext OccasionCheckoutLaunchOutcome.REFUSED
            val dirty = AtomicBoolean(false)
            val retired = AtomicBoolean(false)
            val setup = CompletableDeferred<Boolean>()
            val products = CompletableDeferred<QueryProductDetailsResult?>()
            val purchases = CompletableDeferred<List<GooglePlayOccasionReportedPurchase>?>()
            val checkoutEvent = CompletableDeferred<Boolean>()
            var client: BillingClient? = null
            var outcome = OccasionCheckoutLaunchOutcome.REFUSED
            try {
                val active = BillingClient.newBuilder(app)
                    .setListener { _, _ ->
                        if (!retired.get()) {
                            dirty.set(true)
                            checkoutEvent.complete(true)
                        }
                    }
                    .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
                    .build()
                client = active
                val prepared = withTimeoutOrNull(20_000L) {
                    active.startConnection(object : BillingClientStateListener {
                        override fun onBillingSetupFinished(result: BillingResult) {
                            if (!retired.get() && !setup.complete(result.responseCode == BillingClient.BillingResponseCode.OK)) dirty.set(true)
                        }
                        override fun onBillingServiceDisconnected() {
                            if (!retired.get()) {
                                dirty.set(true)
                                setup.complete(false); products.complete(null); purchases.complete(null)
                                checkoutEvent.complete(false)
                            }
                        }
                    })
                    if (!setup.await() || dirty.get()) return@withTimeoutOrNull null
                    val product = QueryProductDetailsParams.Product.newBuilder().setProductType(BillingClient.ProductType.INAPP)
                        .setProductId(scope.binding.product.productId).build()
                    active.queryProductDetailsAsync(QueryProductDetailsParams.newBuilder().setProductList(listOf(product)).build()) { code, reply ->
                        if (!retired.get() && !products.complete(if (code.responseCode == BillingClient.BillingResponseCode.OK) reply else null)) dirty.set(true)
                    }
                    val reply = products.await() ?: return@withTimeoutOrNull null
                    val projected = projectProductionPrice(reply) ?: return@withTimeoutOrNull null
                    if (projected.productId != scope.binding.product.productId ||
                        projected.price != quote.approval.price || projected.price.optionId != optionId || dirty.get())
                        return@withTimeoutOrNull null
                    val detail = reply.productDetailsList.single()
                    val options = detail.oneTimePurchaseOfferDetailsList
                    val option = if (options == null) detail.oneTimePurchaseOfferDetails else options.singleOrNull()
                    val token = option?.offerToken ?: return@withTimeoutOrNull null
                    if (token.length !in 1..4096 || token.any { it !in '!'..'~' }) return@withTimeoutOrNull null
                    val item = BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(detail).setOfferToken(token).build()
                    active.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build()) { code, rows ->
                        val result = if (code.responseCode == BillingClient.BillingResponseCode.OK) projectSdkInventory(rows) else null
                        if (!retired.get() && !purchases.complete(result)) dirty.set(true)
                    }
                    val rows = purchases.await() ?: return@withTimeoutOrNull null
                    val expected = GooglePlayOccasionContext(DistributionChannel.PRODUCTION, OCCASION_PRODUCTION_FREE_APP)
                    val observation = GooglePlayOccasionPurchaseContract(expected, scope).observe(
                        GooglePlayOccasionObservationSource.INVENTORY_QUERY, expected, GooglePlayOccasionResponseCode.OK, rows)
                    if (dirty.get() || observation != GooglePlayOccasionObservation.NoMatchingInventory) null
                    else Triple(item, OccasionCheckoutOffer(projected.productId, projected.price,
                        projected.oneTime, projected.regularBaseOption), observation)
                } ?: return@withContext OccasionCheckoutLaunchOutcome.REFUSED
                if (dirty.get() || !ready() || dirty.get() || !withContext(Dispatchers.IO) { pinned(scope) })
                    return@withContext OccasionCheckoutLaunchOutcome.REFUSED
                val testReadinessUntil = if (internalTestClient == null) null else {
                    withContext(Dispatchers.IO) { internalTestClient.checkoutReadyUntil(quote.target) }
                        ?: return@withContext OccasionCheckoutLaunchOutcome.REFUSED
                }
                val host = foreground() ?: return@withContext OccasionCheckoutLaunchOutcome.REFUSED
                if (dirty.get()) return@withContext OccasionCheckoutLaunchOutcome.REFUSED
                val launchFlow: (String) -> Unit = { correlation ->
                    check(!dirty.get() && foreground() === host && pinned(scope) &&
                        (internalTestClient?.matchesScope(scope) != false) &&
                        (testReadinessUntil == null || System.currentTimeMillis() < testReadinessUntil))
                    val params = BillingFlowParams.newBuilder().setProductDetailsParamsList(listOf(prepared.first))
                        .setObfuscatedAccountId(correlation).build()
                    check(active.launchBillingFlow(host, params).responseCode == BillingClient.BillingResponseCode.OK)
                }
                outcome = if (internalTestClient == null)
                    invokeProductionCheckoutOnce(quote, metadata, access, optionId, prepared.second, prepared.third, attempts, launchFlow)
                else invokeInternalTestCheckoutOnce(quote, metadata, access, optionId, prepared.second, prepared.third, attempts, launchFlow)
                if (outcome == OccasionCheckoutLaunchOutcome.LAUNCH_INVOCATION_RETURNED &&
                    withTimeoutOrNull(120_000L) { checkoutEvent.await() } != true)
                    outcome = OccasionCheckoutLaunchOutcome.LAUNCH_OUTCOME_UNKNOWN
                outcome
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (outcome == OccasionCheckoutLaunchOutcome.REFUSED) outcome else OccasionCheckoutLaunchOutcome.LAUNCH_OUTCOME_UNKNOWN
            } finally {
                retired.set(true)
                try { client?.endConnection() } catch (_: Exception) { }
            }
        }
}

