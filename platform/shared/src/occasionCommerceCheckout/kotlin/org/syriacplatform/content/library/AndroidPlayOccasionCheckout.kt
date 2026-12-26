package org.syriacplatform.content.library

import android.app.Activity
import android.content.Context
import android.content.pm.ApplicationInfo
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryProductDetailsResult
import com.android.billingclient.api.QueryPurchasesParams
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Native objects never leave the one current, short-lived client session. */
private class CheckoutNativeOffer(
    val product: ProductDetails,
    val token: String,
    val projection: OccasionCheckoutOffer
)

private fun selectNativeOffer(reply: QueryProductDetailsResult, rule: OccasionCheckoutRule): CheckoutNativeOffer? = try {
    val detail = reply.productDetailsList.singleOrNull()
    val options = detail?.oneTimePurchaseOfferDetailsList
    // For a single backward-compatible purchase option the SDK can omit
    // the list. Never pick a first option from a nonempty ambiguous list.
    val option = if (options == null) detail?.oneTimePurchaseOfferDetails else options.singleOrNull()
    if (detail == null || reply.unfetchedProductList.isNotEmpty() ||
        detail.productId != rule.binding.product.productId || detail.productType != BillingClient.ProductType.INAPP ||
        option == null || !option.offerId.isNullOrEmpty() || option.rentalDetails != null ||
        option.preorderDetails != null || option.discountDisplayInfo != null || option.fullPriceMicros != null ||
        option.validTimeWindow != null || option.limitedQuantityInfo != null) null
    else {
        val price = OccasionCheckoutPrice(requireNotNull(option.purchaseOptionId), option.priceCurrencyCode,
            option.priceAmountMicros, option.formattedPrice)
        val token = option.offerToken
        if (!rule.matches(price) || token == null || token.length !in 1..4096 || token.any { it !in '!'..'~' }) null
        else CheckoutNativeOffer(detail, token, OccasionCheckoutOffer(detail.productId, price, true, true))
    }
} catch (_: Exception) { null }

/** Compile-only opt-in native bridge for one approved sandbox checkout.
 * The future host supplies a retained current Activity provider and an
 * explicitly reviewed rule (one product/option/test price).
 * Requires Play installer attribution plus foreground resumed debug test app.
 * A test payment instrument must still be selected by the license tester.
 * Global callbacks invalidate observations, never establish rights or release
 * the durable launch reservation. No SDK acknowledgement/consume or retries. */
internal class AndroidPlayOccasionCheckout(
    context: Context,
    private val currentActivity: () -> Activity?,
    private val rule: OccasionCheckoutRule,
    private val ready: suspend (PaidOccasionInstallationScope) -> Boolean
) : AndroidOccasionCheckoutPort {
    private val app = requireNotNull(context.applicationContext)
    private val reservation = AndroidOccasionCheckoutReservation(app)

    init {
        require(app.packageName == OCCASION_COMMERCE_NETWORK_TEST_APP &&
            app.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0 &&
            rule.binding.product.storeAppId == app.packageName)
    }

    @Suppress("DEPRECATION")
    private fun installedFromPlay(): Boolean = try {
        app.packageManager.getInstallerPackageName(app.packageName) == "com.android.vending"
    } catch (_: Exception) { false }

    override fun supports(binding: OccasionPurchaseBinding): Boolean =
        binding == rule.binding && reservation.available() && installedFromPlay()

    private fun foreground(): Activity? = currentActivity()?.takeIf { activity ->
        activity.applicationContext == app && !activity.isFinishing && !activity.isDestroyed &&
            (activity as? LifecycleOwner)?.lifecycle?.currentState?.isAtLeast(Lifecycle.State.RESUMED) == true
    }

    private class Fresh(
        val client: BillingClient,
        val offer: CheckoutNativeOffer,
        val inventory: GooglePlayOccasionObservation,
        val dirty: AtomicBoolean,
        val notification: CompletableDeferred<Unit>
    )

    private suspend fun <T> withFresh(scope: PaidOccasionInstallationScope, use: suspend (Fresh) -> T): T? =
        withContext(Dispatchers.Main.immediate) {
            if (!supports(scope.binding) || foreground() == null || !ready(scope)) return@withContext null
            val dirty = AtomicBoolean(false)
            val notification = CompletableDeferred<Unit>()
            val connected = CompletableDeferred<Boolean>()
            val products = CompletableDeferred<QueryProductDetailsResult?>()
            val inventory = CompletableDeferred<List<GooglePlayOccasionReportedPurchase>?>()
            var client: BillingClient? = null
            try {
                val active = BillingClient.newBuilder(app)
                    .setListener { _, _ ->
                        dirty.set(true)
                        notification.complete(Unit)
                    }
                    .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
                    .build()
                client = active
                val fresh = withTimeoutOrNull(20_000L) {
                    active.startConnection(object : BillingClientStateListener {
                        override fun onBillingSetupFinished(result: BillingResult) {
                            connected.complete(result.responseCode == BillingClient.BillingResponseCode.OK)
                        }
                        override fun onBillingServiceDisconnected() {
                            dirty.set(true)
                            connected.complete(false)
                            products.complete(null)
                            inventory.complete(null)
                            notification.complete(Unit)
                        }
                    })
                    if (!connected.await() || dirty.get()) return@withTimeoutOrNull null
                    val product = QueryProductDetailsParams.Product.newBuilder()
                        .setProductType(BillingClient.ProductType.INAPP)
                        .setProductId(rule.binding.product.productId).build()
                    val params = QueryProductDetailsParams.newBuilder().setProductList(listOf(product)).build()
                    active.queryProductDetailsAsync(params) { result, reply ->
                        products.complete(if (result.responseCode == BillingClient.BillingResponseCode.OK) reply else null)
                    }
                    val offer = selectNativeOffer(products.await() ?: return@withTimeoutOrNull null, rule)
                        ?: return@withTimeoutOrNull null
                    if (dirty.get()) return@withTimeoutOrNull null
                    // Query inventory last. Do not interpret failed or ambiguous
                    // inventory as empty, and never trust callback purchase rows.
                    active.queryPurchasesAsync(QueryPurchasesParams.newBuilder()
                        .setProductType(BillingClient.ProductType.INAPP).build()) { result, rows ->
                        inventory.complete(if (result.responseCode == BillingClient.BillingResponseCode.OK)
                            projectSdkInventory(rows) else null)
                    }
                    val rows = inventory.await() ?: return@withTimeoutOrNull null
                    val expected = GooglePlayOccasionContext(DistributionChannel.SANDBOX, app.packageName)
                    val observation = GooglePlayOccasionPurchaseContract(expected, scope).observe(
                        GooglePlayOccasionObservationSource.INVENTORY_QUERY, expected,
                        GooglePlayOccasionResponseCode.OK, rows)
                    if (dirty.get() || observation != GooglePlayOccasionObservation.NoMatchingInventory) null
                    else Fresh(active, offer, observation, dirty, notification)
                } ?: return@withContext null
                if (fresh.dirty.get() || foreground() == null) null else use(fresh)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            } finally {
                try { client?.endConnection() } catch (_: Exception) { }
            }
        }

    override suspend fun quote(scope: PaidOccasionInstallationScope): OccasionCheckoutPrice? =
        withFresh(scope) { it.offer.projection.price }

    override suspend fun launch(approval: OccasionCheckoutApproval, metadata: OccasionPurchaseMetadata,
                                access: RemoteOccasionReadAccess): OccasionCheckoutLaunchOutcome {
        if (!rule.matches(approval.price)) return OccasionCheckoutLaunchOutcome.REFUSED
        return withFresh(approval.scope) { fresh ->
            // Recheck the active server after the native quote/inventory roundtrip.
            if (!ready(approval.scope)) return@withFresh OccasionCheckoutLaunchOutcome.REFUSED
            val host = foreground() ?: return@withFresh OccasionCheckoutLaunchOutcome.REFUSED
            val item = BillingFlowParams.ProductDetailsParams.newBuilder()
                .setProductDetails(fresh.offer.product).setOfferToken(fresh.offer.token).build()
            val result = invokeOccasionCheckoutOnce(approval, metadata, access, fresh.inventory,
                fresh.offer.projection, reservation) { correlation ->
                // A change after reservation is an uncertain one-shot outcome,
                // not permission to clear the marker or open another checkout.
                check(!fresh.dirty.get() && foreground() === host && installedFromPlay())
                val params = BillingFlowParams.newBuilder().setProductDetailsParamsList(listOf(item))
                    .setObfuscatedAccountId(correlation).build()
                check(fresh.client.launchBillingFlow(host, params).responseCode == BillingClient.BillingResponseCode.OK)
            }
            if (result == OccasionCheckoutLaunchOutcome.LAUNCH_INVOCATION_RETURNED) {
                // Keep the client alive during typical checkout; callback or
                // timeout only ends this wait, never confirms a purchase.
                withTimeoutOrNull(120_000L) { fresh.notification.await() }
            }
            result
        } ?: OccasionCheckoutLaunchOutcome.REFUSED
    }
}

/** Explicit wiring for the future network fixture host. No default authority,
 * R2 target, floor or store mapping; none can come from client-entered text.
 * The host must first establish those reviewed test resources independently. */
internal fun createAndroidOccasionCheckoutNetwork(
    context: Context,
    currentActivity: () -> Activity?,
    authorityHost: String,
    r2Host: String,
    bucket: String,
    fenceFor: (PaidOccasionInstallationScope) -> OccasionDecisionFence,
    rule: OccasionCheckoutRule,
    ready: suspend (PaidOccasionInstallationScope) -> Boolean
): AndroidOccasionCommerceNetwork {
    val inventory = AndroidCommerceInventory(context.applicationContext)
    val checkout = AndroidPlayOccasionCheckout(context, currentActivity, rule, ready)
    return AndroidOccasionCommerceNetwork(authorityHost, r2Host, bucket, fenceFor, inventory::candidate, checkout)
}
