package org.syriacplatform.content.library

/** Shared commerce vocabulary. SUBSCRIPTION is reserved; no subscription access policy exists yet. */
internal enum class StorePurchaseKind { NON_CONSUMABLE, SUBSCRIPTION }
internal enum class CommerceStore { GOOGLE_PLAY, APPLE_APP_STORE }

/** Store metadata, not purchase evidence. Keep app and environment boundaries explicit. */
internal data class CommerceStoreProduct(
    val channel: DistributionChannel,
    val store: CommerceStore,
    val storeAppId: String,
    val productId: String,
    val kind: StorePurchaseKind
) {
    init {
        require(isDistributionIdentifier(storeAppId)) { "Invalid store application ID." }
        require(isDistributionIdentifier(productId)) { "Invalid store product ID." }
    }
}

/** Stable logical right, independent of title, price, order, archive or content revision. */
internal data class OccasionPurchaseBinding(
    val product: CommerceStoreProduct,
    val packageId: String,
    val occasionId: Long,
    val entitlementId: String
) {
    init {
        require(product.kind == StorePurchaseKind.NON_CONSUMABLE) {
            "Subscription rights require a separate policy."
        }
        require(occasionId > 0 && isDistributionIdentifier(packageId) &&
            isDistributionIdentifier(entitlementId)) { "Invalid Occasion purchase identity." }
    }
}

internal data class OccasionPurchaseMetadata(
    val binding: OccasionPurchaseBinding,
    val offeredByCatalog: Boolean
)

/**
 * Structural projection only. A runtime caller must supply an authenticated,
 * currently accepted catalog and trusted app/store configuration. An absent
 * mapping, free/withdrawn/omitted entry is never itself a revocation decision.
 * A withdrawn product retains its binding for reconciliation but is not offered.
 * The native store may independently report that the product is unavailable.
 */
internal fun paidOccasionPurchaseMetadata(
    catalog: RemoteOccasionCatalog,
    occasionId: Long,
    store: CommerceStore,
    storeAppId: String
): OccasionPurchaseMetadata? {
    val entry = catalog.entries.singleOrNull { it.revision.occasionId == occasionId } ?: return null
    if (entry.accessType != OccasionAccessType.PAID) return null
    val productId = when (store) {
        CommerceStore.GOOGLE_PLAY -> entry.androidProductId
        CommerceStore.APPLE_APP_STORE -> entry.iosProductId
    } ?: return null
    val binding = OccasionPurchaseBinding(
        CommerceStoreProduct(catalog.channel, store, storeAppId, productId, StorePurchaseKind.NON_CONSUMABLE),
        entry.revision.packageId, entry.revision.occasionId, entry.entitlementId
    )
    return OccasionPurchaseMetadata(binding, entry.availability == RemoteOccasionAvailability.AVAILABLE)
}

/** Identify the protected public key of this installation, not a transferable device ID. */
internal data class PaidOccasionInstallationScope(
    val binding: OccasionPurchaseBinding,
    val installationKeyFingerprint: String
) {
    init {
        require(isTraceableRevision(installationKeyFingerprint)) { "Invalid installation key fingerprint." }
    }
}

/**
 * Pure contract input. NOT a signed/verified wire object. A future trusted adapter
 * must authenticate the server decision and its exact scope and durable ordering.
 * The server decides aggregate effective ownership, not the state of just one
 * receipt when several legitimate purchases may cover the same right.
 * A null decision represents unavailable, pending or ambiguous evidence.
 */
internal data class ScopedPaidOccasionDecision(
    val scope: PaidOccasionInstallationScope,
    val decisionSequence: Long,
    val check: PaidEntitlementCheck
) {
    init {
        require(decisionSequence > 0) { "Invalid entitlement decision sequence." }
        require(check != PaidEntitlementCheck.INDETERMINATE) { "Indeterminate is not an authoritative decision." }
    }

    val state: PaidEntitlementState
        get() = reconcilePaidEntitlement(PaidEntitlementState.UNKNOWN, check)
}

/**
 * Placeholder for evidence returned ONLY by a future verifier of a signed,
 * installation-bound license and protected-key proof of possession. A caller
 * constructing this value does not perform verification. No cryptography,
 * signature parser, trust pins or durable storage are implemented here.
 */
internal data class ScopedPaidOccasionLicenseEvidence(
    val scope: PaidOccasionInstallationScope,
    val decisionSequence: Long
) {
    init { require(decisionSequence > 0) { "Invalid license decision sequence." } }
}

private fun ScopedPaidOccasionLicenseEvidence?.matches(decision: ScopedPaidOccasionDecision): Boolean =
    this != null && scope == decision.scope && decisionSequence == decision.decisionSequence

/**
 * Pure, per-scope reconciliation. A confirmed positive decision and its matching
 * verified license must be accepted together; a confirmed denial needs no license.
 * Persist accepted state and its sequence atomically in a later protected adapter.
 * Rejection leaves the caller's previous immutable record unchanged.
 * No local state, purchase callback, installation or network error creates ownership.
 */
internal fun reconcileScopedPaidOccasion(
    expected: PaidOccasionInstallationScope,
    previous: ScopedPaidOccasionDecision?,
    incoming: ScopedPaidOccasionDecision?,
    incomingLicense: ScopedPaidOccasionLicenseEvidence? = null
): ScopedPaidOccasionDecision? {
    require(previous == null || previous.scope == expected) { "Previous entitlement scope mismatch." }
    if (incoming == null) {
        require(incomingLicense == null) { "License without authoritative decision." }
        return previous
    }
    require(incoming.scope == expected) { "Entitlement decision scope mismatch." }
    if (previous != null) {
        require(incoming.decisionSequence >= previous.decisionSequence) { "Entitlement decision rollback." }
        require(incoming.decisionSequence != previous.decisionSequence || incoming == previous) {
            "Conflicting entitlement decision at the same sequence."
        }
    }
    when (incoming.check) {
        PaidEntitlementCheck.CONFIRMED_OWNED ->
            require(incomingLicense.matches(incoming)) { "Matching verified installation license required." }
        PaidEntitlementCheck.CONFIRMED_DENIED ->
            require(incomingLicense == null) { "A denied decision cannot grant a license." }
        PaidEntitlementCheck.INDETERMINATE -> error("Indeterminate is not an authoritative decision.")
    }
    return incoming
}

/**
 * Evaluate only already installed, independently validated content. No wall
 * clock expiry for non-consumables. This never authorizes a download, update
 * or installation. The license evidence must be reverified for this installation
 * and match the latest accepted decision; the old license cannot undo a denial.
 */
internal fun canReadScopedInstalledPaidOccasion(
    expected: PaidOccasionInstallationScope,
    installedRevision: OccasionPackageRevision,
    decision: ScopedPaidOccasionDecision?,
    verifiedLicense: ScopedPaidOccasionLicenseEvidence?
): Boolean {
    if (installedRevision.packageId != expected.binding.packageId ||
        installedRevision.occasionId != expected.binding.occasionId ||
        decision == null || decision.scope != expected || !verifiedLicense.matches(decision)) return false
    return canReadInstalledPaidOccasion(decision.state, PaidDeviceLicenseStatus.VERIFIED_FOR_THIS_INSTALLATION)
}
