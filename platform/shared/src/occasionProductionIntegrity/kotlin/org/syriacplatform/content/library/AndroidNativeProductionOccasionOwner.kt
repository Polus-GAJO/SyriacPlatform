package org.syriacplatform.content.library

import android.content.Context
import android.app.Activity

/** Compiled only by the explicit production non-packaging check. The reviewed
 * release owner will supply real configuration and retain one runtime.
 * Checkout opt-in only; no permission change, SDK warm-up on cold start,
 * account or implicit installation key creation. */
internal fun createNativeProductionOccasionOwner(
    context: Context,
    playPolicy: ProductionOccasionPlayPolicy,
    pricePolicy: ProductionOccasionPricePolicy,
    minimumCatalogSequence: Long,
    catalogHost: String,
    authorityHost: String,
    r2Host: String,
    receiptSpki: ByteArray,
    receiptSpkiSha256: String,
    checkoutApproved: Boolean = false,
    currentActivity: (() -> Activity?)? = null
): AndroidOccasionCommerceRuntime {
    val app = requireNotNull(context.applicationContext)
    require(checkoutApproved == (currentActivity != null))
    val integrity = createStandardOccasionIntegrityProvider(app, playPolicy.cloudProjectNumber) {
        isReviewedProductionOccasionHost(app, playPolicy)
    }
    val inventory = AndroidProductionOccasionInventory(app, playPolicy)
    val price = AndroidProductionOccasionPrice(app, playPolicy, pricePolicy)
    val checkout = if (checkoutApproved) AndroidProductionOccasionCheckout(app, playPolicy, pricePolicy,
        requireNotNull(currentActivity), inventory) else null
    val production = AndroidProductionOccasionRuntimeConfig(app, playPolicy, minimumCatalogSequence,
        catalogHost, authorityHost, r2Host, receiptSpki, receiptSpkiSha256, inventory::candidate, integrity, price, checkout)
    return AndroidOccasionCommerceRuntime(app, OCCASION_PRODUCTION_FREE_APP, publisher = null,
        decisionVerifier = null, initialCatalogSequence = 1, minimumCurrentSequence = minimumCatalogSequence,
        network = null, production = production) { _, _ -> error("No production bundled archive fallback.") }
}

/** Future host calls only on the first explicit library initialization action,
 * on its serialized background path. No launcher calls this function today. */
internal fun enrollNativeProductionOccasionInstallation(context: Context, policy: ProductionOccasionPlayPolicy): String =
    requireNotNull(AndroidProductionInstallationEnrollment.prepare(context, policy, explicitEnrollment = true))
