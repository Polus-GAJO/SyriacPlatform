package org.syriacplatform.content.library

import android.content.Context
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryProductDetailsResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** No Activity, launch port, ownership check, acknowledgment or write.
 * The guarded production owner constructs this fixed native implementation. */
internal class AndroidProductionOccasionPrice(
    context: Context,
    playPolicy: ProductionOccasionPlayPolicy,
    pricePolicy: ProductionOccasionPricePolicy
) : ProductionOccasionPricePort {
    private val app = requireNotNull(context.applicationContext)
    private val reader = ProductionOccasionPriceReader(pricePolicy,
        { scope -> withContext(Dispatchers.IO) {
            AndroidProductionInstallationEnrollment.hasPinnedIdentity(app, playPolicy, scope.installationKeyFingerprint)
        } }, ProductionPlayPriceFactory { invalidated -> NativeProductionPriceSession(app, invalidated) })

    override fun supports(binding: OccasionPurchaseBinding): Boolean = reader.supports(binding)
    override suspend fun read(scope: PaidOccasionInstallationScope): OccasionCheckoutPrice? =
        withContext(Dispatchers.Main.immediate) { reader.read(scope) }
}

/** Strict initial policy: exactly one returned base buy option, no rental,
 * preorder, promotion or restricted offer. Do not retain ProductDetails or
 * offer tokens. An absent/ambiguous option has NO displayable price. */
internal fun projectProductionPrice(reply: QueryProductDetailsResult): ProductionPlayPriceReply? = try {
    val detail = reply.productDetailsList.singleOrNull()
    val options = detail?.oneTimePurchaseOfferDetailsList
    val option = if (options == null) detail?.oneTimePurchaseOfferDetails else options.singleOrNull()
    if (detail == null || reply.unfetchedProductList.isNotEmpty() ||
        detail.productType != BillingClient.ProductType.INAPP || option == null ||
        !option.offerId.isNullOrEmpty() || option.rentalDetails != null || option.preorderDetails != null ||
        option.discountDisplayInfo != null || option.fullPriceMicros != null ||
        option.validTimeWindow != null || option.limitedQuantityInfo != null) null
    else ProductionPlayPriceReply(detail.productId, true, true,
        OccasionCheckoutPrice(requireNotNull(option.purchaseOptionId), option.priceCurrencyCode,
            option.priceAmountMicros, option.formattedPrice))
} catch (_: Exception) { null }

private class NativeProductionPriceSession(context: Context, invalidated: () -> Unit) : ProductionPlayPriceSession {
    private val client = BillingClient.newBuilder(context)
        .setListener { _, _ -> invalidated() }
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
        .build()

    override fun connect(setup: (GooglePlayOccasionResponseCode) -> Unit, disconnected: () -> Unit) {
        client.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) = setup(mapPlayReadOnlyResponse(result.responseCode))
            override fun onBillingServiceDisconnected() = disconnected()
        })
    }

    override fun query(productId: String, result: (GooglePlayOccasionResponseCode, ProductionPlayPriceReply?) -> Unit) {
        val product = QueryProductDetailsParams.Product.newBuilder().setProductType(BillingClient.ProductType.INAPP)
            .setProductId(productId).build()
        val params = QueryProductDetailsParams.newBuilder().setProductList(listOf(product)).build()
        client.queryProductDetailsAsync(params) { status, reply ->
            val code = mapPlayReadOnlyResponse(status.responseCode)
            result(code, if (code == GooglePlayOccasionResponseCode.OK) projectProductionPrice(reply) else null)
        }
    }

    override fun close() = client.endConnection()
}
