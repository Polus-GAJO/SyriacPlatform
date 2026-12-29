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

/** Only available in the explicitly non-packaging production compile mode.
 * Local gate for the first real-app internal candidate on the already
 * observed Play PQC-signed phone. That local observation is NOT a server
 * verdict or the eventual production certificate policy. */
fun createNativeInternalAppIntegrityTokenSource(context: Context): AndroidInternalAppIntegrityTokenSource {
    val app = requireNotNull(context.applicationContext)
    val localCheck = ProductionOccasionPlayPolicy(
        879756913301L, setOf(3L),
        setOf("67d09e9e0fc712590f19ed7a1da629e68f5af3994d5384b8a4ae85c3c3d76fae")
    )
    val provider = createStandardOccasionIntegrityProvider(app, localCheck.cloudProjectNumber) {
        isReviewedProductionOccasionHost(app, localCheck)
    }
    return object : AndroidInternalAppIntegrityTokenSource {
        override suspend fun prepare(): Boolean = provider.prepare()
        override suspend fun requestToken(requestHash: String): String? = provider.requestToken(requestHash)
    }
}

/** Eventual release owner binds to the existing reader, with checkout off.
 * No caller today: requires independently reviewed production configuration
 * and existing explicit installation enrollment. Not the diagnostic path. */
internal suspend fun openNativeProductionOccasionReader(
    context: Context, playPolicy: ProductionOccasionPlayPolicy, pricePolicy: ProductionOccasionPricePolicy,
    minimumCatalogSequence: Long, catalogHost: String, authorityHost: String, r2Host: String,
    receiptSpki: ByteArray, receiptSpkiSha256: String
): AndroidOccasionCommerceReaderHost =
    AndroidOccasionCommerceReaderHost.openReviewedProduction(
        createNativeProductionOccasionOwner(context, playPolicy, pricePolicy, minimumCatalogSequence,
            catalogHost, authorityHost, r2Host, receiptSpki, receiptSpkiSha256, checkoutApproved = false)
    )
