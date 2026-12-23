package org.syriacplatform.content.library

import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Handler
import android.os.Looper
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryProductDetailsResult
import com.android.billingclient.api.QueryPurchasesParams

/** Use only typed response categories, never SDK debug messages. Unknown is indeterminate. */
internal fun mapPlayReadOnlyResponse(code: Int): GooglePlayOccasionResponseCode = when (code) {
    BillingClient.BillingResponseCode.OK -> GooglePlayOccasionResponseCode.OK
    BillingClient.BillingResponseCode.USER_CANCELED -> GooglePlayOccasionResponseCode.USER_CANCELED
    BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> GooglePlayOccasionResponseCode.ITEM_ALREADY_OWNED
    BillingClient.BillingResponseCode.ITEM_UNAVAILABLE -> GooglePlayOccasionResponseCode.ITEM_UNAVAILABLE
    BillingClient.BillingResponseCode.SERVICE_DISCONNECTED -> GooglePlayOccasionResponseCode.SERVICE_DISCONNECTED
    BillingClient.BillingResponseCode.SERVICE_UNAVAILABLE -> GooglePlayOccasionResponseCode.SERVICE_UNAVAILABLE
    BillingClient.BillingResponseCode.BILLING_UNAVAILABLE -> GooglePlayOccasionResponseCode.BILLING_UNAVAILABLE
    BillingClient.BillingResponseCode.NETWORK_ERROR -> GooglePlayOccasionResponseCode.NETWORK_ERROR
    else -> GooglePlayOccasionResponseCode.OTHER_ERROR
}

private class MainPlayReadOnlyQueue : PlayReadOnlyEventQueue {
    private val handler = Handler(Looper.getMainLooper())
    override fun checkOwner() {
        check(Looper.myLooper() === Looper.getMainLooper()) { "Play fixture requires main-thread ownership." }
    }
    override fun post(event: () -> Unit) {
        // A stopped process/Looper cannot deliver a callback; no inline fallback.
        handler.post { event() }
    }
}

internal fun isPlayReadOnlyFixtureHost(packageName: String, debuggable: Boolean,
    scope: PaidOccasionInstallationScope): Boolean {
    val p = scope.binding.product
    return debuggable && packageName == PLAY_READ_ONLY_FIXTURE_CONTEXT.storeAppId &&
        p.storeAppId == packageName && p.channel == DistributionChannel.SANDBOX &&
        p.store == CommerceStore.GOOGLE_PLAY && p.kind == StorePurchaseKind.NON_CONSUMABLE
}

/**
 * Opt-in read-only boundary. Build the SDK client only on explicit connect.
 * The separate device fixture is the only runtime caller.
 * A debug/package check is an isolation safeguard, NOT store authentication.
 */
internal fun createAndroidPlayReadOnlyBridge(
    context: Context,
    initialScope: PaidOccasionInstallationScope,
    trace: (PlayReadOnlyTrace) -> Unit = {}
): AndroidPlayReadOnlyBridge {
    val app = requireNotNull(context.applicationContext)
    require(isPlayReadOnlyFixtureHost(app.packageName,
        app.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0, initialScope)) {
        "Play read-only fixture host refused."
    }
    val queue = MainPlayReadOnlyQueue()
    queue.checkOwner()
    return AndroidPlayReadOnlyBridge(initialScope, queue, PlayReadOnlyClientFactory { update ->
        SdkPlayReadOnlyClient(app, update)
    }, trace)
}

/** Copy only bounded SDK projections; no raw response, SDK objects or offer tokens retained. */
internal fun projectSdkInventory(rows: List<Purchase>): List<GooglePlayOccasionReportedPurchase>? {
    if (rows.size > 256) return null
    return try {
        val result = ArrayList<GooglePlayOccasionReportedPurchase>(rows.size)
        for (row in rows) {
            val products = row.products
            val token = row.purchaseToken
            if (products.size !in 1..16 || token.length !in 1..4096 ||
                products.any { it.length !in 1..256 }) return null
            val state = when (row.purchaseState) {
                Purchase.PurchaseState.PURCHASED -> GooglePlayOccasionPurchaseState.PURCHASED
                Purchase.PurchaseState.PENDING -> GooglePlayOccasionPurchaseState.PENDING
                else -> GooglePlayOccasionPurchaseState.UNSPECIFIED
            }
            result.add(GooglePlayOccasionReportedPurchase(products, token, state, row.isAcknowledged))
        }
        result
    } catch (_: Exception) { null }
}

private fun projectSdkProduct(reply: QueryProductDetailsResult): PlayReadOnlyProductReply? {
    return try {
        val products = reply.productDetailsList
        val unfetched = reply.unfetchedProductList
        if (products.size > 1 || unfetched.size > 1) return null
        val projected = products.map { product ->
            if (product.productId.length !in 1..256) return null
            val offers = product.oneTimePurchaseOfferDetailsList.orEmpty()
            if (offers.size > 1) return null
            PlayReadOnlyRawProduct(product.productId, product.productType == BillingClient.ProductType.INAPP,
                offers.map { offer ->
                    val price = offer.formattedPrice
                    val currency = offer.priceCurrencyCode
                    val optionId = offer.purchaseOptionId
                    val offerId = offer.offerId
                    if (price.length > 128 || currency.length > 3 ||
                        (optionId?.length ?: 0) > 128 || (offerId?.length ?: 0) > 128) return null
                    PlayReadOnlyRawOffer(price, currency, offer.priceAmountMicros, optionId, offerId,
                        rental = offer.rentalDetails != null, preorder = offer.preorderDetails != null,
                        limitedTime = offer.validTimeWindow != null, limitedQuantity = offer.limitedQuantityInfo != null,
                        discounted = offer.discountDisplayInfo != null)
                })
        }
        val missing = unfetched.map { row ->
            if (row.productId.length !in 1..256) return null
            PlayReadOnlyUnfetched(row.productId, row.productType == BillingClient.ProductType.INAPP)
        }
        PlayReadOnlyProductReply(projected, missing)
    } catch (_: Exception) { null }
}

private class SdkPlayReadOnlyClient(context: Context, update: () -> Unit) : PlayReadOnlyClient {
    // Deliberately no auto service reconnection. The owner retires each
    // disconnected session and requires an explicit new client/connection.
    private val client = BillingClient.newBuilder(context)
        .setListener { _, _ -> update() } // Global hint only, ignore rows and status.
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
        .build()

    override fun connect(setup: (GooglePlayOccasionResponseCode) -> Unit, disconnected: () -> Unit) {
        client.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(billingResult: BillingResult) =
                setup(mapPlayReadOnlyResponse(billingResult.responseCode))
            override fun onBillingServiceDisconnected() = disconnected()
        })
    }

    override fun inventory(
        result: (GooglePlayOccasionResponseCode, List<GooglePlayOccasionReportedPurchase>?) -> Unit
    ) {
        val params = QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build()
        client.queryPurchasesAsync(params) { status, purchases ->
            val code = mapPlayReadOnlyResponse(status.responseCode)
            result(code, if (code == GooglePlayOccasionResponseCode.OK) projectSdkInventory(purchases) else null)
        }
    }

    override fun product(
        productId: String,
        result: (GooglePlayOccasionResponseCode, PlayReadOnlyProductReply?) -> Unit
    ) {
        val product = QueryProductDetailsParams.Product.newBuilder().setProductId(productId)
            .setProductType(BillingClient.ProductType.INAPP).build()
        val params = QueryProductDetailsParams.newBuilder().setProductList(listOf(product)).build()
        client.queryProductDetailsAsync(params) { status, details ->
            val code = mapPlayReadOnlyResponse(status.responseCode)
            result(code, if (code == GooglePlayOccasionResponseCode.OK) projectSdkProduct(details) else null)
        }
    }

    override fun close() = client.endConnection()
}


/**
 * Explicit read-only native inventory port for the sandbox commerce owner.
 * This file remains compiled only by the existing Play opt-in build flags.
 * Actual app identity must equal the reviewed scope. One short-lived client
 * per request; no launch, acknowledgement, consume, automatic retry or
 * persistent purchase token. Empty/ambiguous/pending inventory yields no
 * candidate, never a local ownership verdict.
 */
internal class AndroidCommerceInventory(private val context: Context) {
    suspend fun candidate(scope: PaidOccasionInstallationScope): GooglePlayOccasionVerificationCandidate? =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main.immediate) {
            val app = context.applicationContext
            val product = scope.binding.product
            require(app.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0 &&
                product.channel == DistributionChannel.SANDBOX &&
                product.store == CommerceStore.GOOGLE_PLAY &&
                product.kind == StorePurchaseKind.NON_CONSUMABLE && product.storeAppId == app.packageName &&
                app.packageName != PLAY_READ_ONLY_FIXTURE_CONTEXT.storeAppId)
            val expected = GooglePlayOccasionContext(product.channel, app.packageName)
            val dirty = java.util.concurrent.atomic.AtomicBoolean(false)
            val setup = kotlinx.coroutines.CompletableDeferred<GooglePlayOccasionResponseCode>()
            val inventory = kotlinx.coroutines.CompletableDeferred<Pair<GooglePlayOccasionResponseCode,
                List<GooglePlayOccasionReportedPurchase>?>>()
            var client: PlayReadOnlyClient? = null
            try {
                kotlinx.coroutines.withTimeoutOrNull(20_000L) {
                    val active = SdkPlayReadOnlyClient(app) { dirty.set(true) }
                    client = active
                    active.connect(setup = { setup.complete(it) }, disconnected = {
                        dirty.set(true)
                        setup.complete(GooglePlayOccasionResponseCode.SERVICE_DISCONNECTED)
                        inventory.complete(GooglePlayOccasionResponseCode.SERVICE_DISCONNECTED to null)
                    })
                    if (setup.await() != GooglePlayOccasionResponseCode.OK) return@withTimeoutOrNull null
                    active.inventory { code, rows -> inventory.complete(code to rows) }
                    val (code, rows) = inventory.await()
                    if (dirty.get()) return@withTimeoutOrNull null
                    val result = GooglePlayOccasionPurchaseContract(expected, scope).observe(
                        GooglePlayOccasionObservationSource.INVENTORY_QUERY, expected, code, rows)
                    (result as? GooglePlayOccasionObservation.NeedsAuthorityVerification)
                        ?.takeUnless { it.alsoPending }?.candidates?.singleOrNull()
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            } finally {
                try { client?.close() } catch (_: Exception) { }
            }
        }
}
