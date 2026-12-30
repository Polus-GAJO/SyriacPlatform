package org.syriacplatform.content.library

import java.security.MessageDigest

/** Separate production port; never reuses the test app's one-attempt marker
 * or fixed CHF test rule. Not constructed by the release launcher. */
internal interface ProductionOccasionCheckoutPort {
    fun supports(scope: PaidOccasionInstallationScope): Boolean
    suspend fun launch(quote: OccasionCommerceCheckoutQuote, metadata: OccasionPurchaseMetadata,
                       access: RemoteOccasionReadAccess,
                       ready: suspend () -> Boolean): OccasionCheckoutLaunchOutcome
    suspend fun recover(scope: PaidOccasionInstallationScope, allowEmptyReset: Boolean): GooglePlayOccasionVerificationCandidate?
}

internal fun productionCheckoutCorrelation(scope: PaidOccasionInstallationScope): String {
    val binding = scope.binding
    val product = binding.product
    require(product.channel == DistributionChannel.PRODUCTION && product.store == CommerceStore.GOOGLE_PLAY &&
        product.storeAppId == OCCASION_PRODUCTION_FREE_APP && product.kind == StorePurchaseKind.NON_CONSUMABLE)
    val bytes = listOf("SyriacPlatform/Occasions/GooglePlayCheckout/v1", product.channel.name,
        product.store.name, product.storeAppId, product.productId, product.kind.name, binding.packageId,
        binding.occasionId.toString(), binding.entitlementId, scope.installationKeyFingerprint)
        .joinToString("\n").encodeToByteArray()
    return entitlementBytesHex(MessageDigest.getInstance("SHA-256").digest(bytes))
}

/** A durable local UX hold after an ambiguous launch. Not a right, and not a
 * server purchase reservation. Only complete fresh empty inventory plus an
 * explicit verify action may clear an uncertain attempt. Google owns the
 * non-consumable purchase state. No token, price or account stored here. */
internal interface ProductionCheckoutAttemptStore {
    fun available(scope: PaidOccasionInstallationScope): Boolean
    fun reserve(scope: PaidOccasionInstallationScope): Boolean
    fun clearAfterEmpty(scope: PaidOccasionInstallationScope): Boolean
}

/** Only a fresh exact purchased candidate may enter server reconciliation.
 * Pending, failed, and ambiguous inventory never clears the attempt or
 * produces a claim. Empty inventory never revokes a right. */
internal fun recoverProductionCheckout(
    scope: PaidOccasionInstallationScope, observation: GooglePlayOccasionObservation?,
    attempts: ProductionCheckoutAttemptStore, allowEmptyReset: Boolean
): GooglePlayOccasionVerificationCandidate? {
    if (observation == GooglePlayOccasionObservation.NoMatchingInventory) {
        if (allowEmptyReset) attempts.clearAfterEmpty(scope)
        return null
    }
    return (observation as? GooglePlayOccasionObservation.NeedsAuthorityVerification)
        ?.takeUnless { it.alsoPending }?.candidates?.singleOrNull()
        ?.takeIf { it.requestedScope == scope }
}

/** The native bridge has just obtained a fresh quote and complete inventory
 * from one connection. The runtime has already checked the current catalog
 * and signed authority readiness. Reserve before opening Google Play, never
 * convert a callback or SDK result into a local entitlement. */
internal fun invokeProductionCheckoutOnce(
    quote: OccasionCommerceCheckoutQuote,
    metadata: OccasionPurchaseMetadata,
    access: RemoteOccasionReadAccess,
    reviewedOption: String?,
    fresh: OccasionCheckoutOffer?,
    inventory: GooglePlayOccasionObservation?,
    attempts: ProductionCheckoutAttemptStore,
    launch: (correlation: String) -> Unit
): OccasionCheckoutLaunchOutcome {
    return invokeScopedCheckoutOnce(quote, metadata, access, reviewedOption, fresh, inventory, attempts,
        ::productionCheckoutCorrelation, launch)
}

/** Only the isolated test has a fixed temporary price and distinct correlation.
 * Signed readiness must have been checked by the native owner. */
internal fun invokeInternalTestCheckoutOnce(
    quote: OccasionCommerceCheckoutQuote,
    metadata: OccasionPurchaseMetadata,
    access: RemoteOccasionReadAccess,
    reviewedOption: String?,
    fresh: OccasionCheckoutOffer?,
    inventory: GooglePlayOccasionObservation?,
    attempts: ProductionCheckoutAttemptStore,
    launch: (correlation: String) -> Unit
): OccasionCheckoutLaunchOutcome {
    if (!isInternalTestTarget(quote.target) || !isInternalTestScope(quote.approval.scope) ||
        reviewedOption != INTERNAL_TEST_OPTION || !isInternalTestPrice(quote.approval.price))
        return OccasionCheckoutLaunchOutcome.REFUSED
    return invokeScopedCheckoutOnce(quote, metadata, access, reviewedOption, fresh, inventory, attempts,
        { internalTestCheckoutCorrelation(it.installationKeyFingerprint) }, launch)
}

internal fun isInternalTestPrice(price: OccasionCheckoutPrice): Boolean =
    price.optionId == INTERNAL_TEST_OPTION && price.currency == "CHF" && price.micros == 1_000_000L

private fun invokeScopedCheckoutOnce(
    quote: OccasionCommerceCheckoutQuote,
    metadata: OccasionPurchaseMetadata,
    access: RemoteOccasionReadAccess,
    reviewedOption: String?,
    fresh: OccasionCheckoutOffer?,
    inventory: GooglePlayOccasionObservation?,
    attempts: ProductionCheckoutAttemptStore,
    correlationFor: (PaidOccasionInstallationScope) -> String,
    launch: (correlation: String) -> Unit
): OccasionCheckoutLaunchOutcome {
    val scope = quote.approval.scope
    val binding = scope.binding
    val target = quote.target
    val product = binding.product
    if (product.channel != DistributionChannel.PRODUCTION || target.channel != product.channel ||
        product.store != CommerceStore.GOOGLE_PLAY || product.storeAppId != OCCASION_PRODUCTION_FREE_APP ||
        product.kind != StorePurchaseKind.NON_CONSUMABLE || !metadata.offeredByCatalog ||
        metadata.binding != binding || target.revision.packageId != binding.packageId ||
        target.revision.occasionId != binding.occasionId || target.entitlementId != binding.entitlementId ||
        access != RemoteOccasionReadAccess.UNKNOWN || inventory != GooglePlayOccasionObservation.NoMatchingInventory ||
        reviewedOption == null || reviewedOption != quote.approval.price.optionId ||
        fresh == null || !fresh.oneTime || !fresh.regularBaseOption ||
        fresh.productId != product.productId || fresh.price != quote.approval.price)
        return OccasionCheckoutLaunchOutcome.REFUSED
    val correlation = correlationFor(scope)
    if (!(try { attempts.reserve(scope) } catch (_: Exception) { false })) return OccasionCheckoutLaunchOutcome.REFUSED
    return try {
        launch(correlation)
        OccasionCheckoutLaunchOutcome.LAUNCH_INVOCATION_RETURNED
    } catch (_: Exception) {
        OccasionCheckoutLaunchOutcome.LAUNCH_OUTCOME_UNKNOWN
    }
}

