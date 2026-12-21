package org.syriacplatform.content.library

/**
 * Synthetic/native-boundary vocabulary for one-time Google Play products.
 * No BillingClient, network, store credentials or runtime use in C.1.
 * Context is attached by the trusted host configuration, NOT asserted
 * by the purchase token or inferred from a Google account.
 */
internal data class GooglePlayOccasionContext(
    val channel: DistributionChannel,
    val storeAppId: String
) {
    init {
        require(isDistributionIdentifier(storeAppId)) { "Invalid Play application ID." }
    }
}

internal enum class GooglePlayOccasionResponseCode {
    OK, USER_CANCELED, ITEM_ALREADY_OWNED, ITEM_UNAVAILABLE,
    SERVICE_DISCONNECTED, SERVICE_UNAVAILABLE, BILLING_UNAVAILABLE, NETWORK_ERROR, OTHER_ERROR
}

internal enum class GooglePlayOccasionPurchaseState { PURCHASED, PENDING, UNSPECIFIED }
internal enum class GooglePlayOccasionObservationSource { PURCHASE_UPDATE, INVENTORY_QUERY }

private const val MAX_PLAY_PURCHASE_ROWS = 256
private const val MAX_PLAY_PRODUCTS_PER_ROW = 16
private const val MAX_PLAY_TOKEN_CHARS = 4096

/**
 * Raw reported token, not verified server evidence. Never interpolate it in
 * logs/errors. Keep the exact opaque value; no hashing, normalization or
 * parsing in this port. The length/visible-ASCII rule is a conservative
 * synthetic input bound, not a claim about Google's token wire format.
 */
internal class GooglePlayOccasionPurchaseToken private constructor(private val exact: String) {
    internal fun forAuthorityTransport(): String = exact
    override fun toString(): String = "GooglePlayOccasionPurchaseToken(REDACTED)"
    override fun equals(other: Any?): Boolean =
        other is GooglePlayOccasionPurchaseToken && exact == other.exact
    override fun hashCode(): Int = exact.hashCode()

    companion object {
        fun parse(raw: String): GooglePlayOccasionPurchaseToken? =
            if (raw.length in 1..MAX_PLAY_TOKEN_CHARS && raw.all { it in '!'..'~' })
                GooglePlayOccasionPurchaseToken(raw) else null
    }
}

/** Untrusted store-client observation. Do not log raw observations. */
internal class GooglePlayOccasionReportedPurchase(
    productIds: List<String>,
    internal val rawToken: String,
    val state: GooglePlayOccasionPurchaseState,
    val reportedAcknowledged: Boolean
) {
    private val exactProducts = productIds.toList()
    val productIds: List<String> get() = exactProducts.toList()
    override fun toString(): String = "GooglePlayOccasionReportedPurchase(REDACTED)"
}

/** Plans only: nothing here opens a store UI, submits payment or queries Play. */
internal sealed interface GooglePlayOccasionStoreAction {
    val requestedScope: PaidOccasionInstallationScope

    data class LaunchOneTimePurchase(
        override val requestedScope: PaidOccasionInstallationScope
    ) : GooglePlayOccasionStoreAction

    /** Query all current INAPP purchases; then filter for the exact requested right. */
    data class QueryOneTimePurchases(
        override val requestedScope: PaidOccasionInstallationScope
    ) : GooglePlayOccasionStoreAction
}

/**
 * Candidate for future authenticated backend verification only. The requested
 * scope is a routing constraint, not proof that the purchase belongs to this
 * installation. The reported acknowledgment flag is just a client hint.
 * No conversion to ScopedPaidOccasionDecision or license evidence.
 */
internal class GooglePlayOccasionVerificationCandidate(
    val requestedScope: PaidOccasionInstallationScope,
    val token: GooglePlayOccasionPurchaseToken,
    val reportedAcknowledged: Boolean
) {
    override fun toString(): String = "GooglePlayOccasionVerificationCandidate(REDACTED)"
}

internal sealed interface GooglePlayOccasionObservation {
    data object AwaitingPurchaseUpdate : GooglePlayOccasionObservation
    data object Canceled : GooglePlayOccasionObservation
    data object Unavailable : GooglePlayOccasionObservation
    data object Pending : GooglePlayOccasionObservation
    /** Successful inventory with no matching item is NOT an authoritative denial. */
    data object NoMatchingInventory : GooglePlayOccasionObservation
    data object Indeterminate : GooglePlayOccasionObservation
    data class QueryRequired(val action: GooglePlayOccasionStoreAction.QueryOneTimePurchases) :
        GooglePlayOccasionObservation

    /** All candidates still require independent verification and durable right delivery. */
    class NeedsAuthorityVerification(
        candidates: List<GooglePlayOccasionVerificationCandidate>,
        val alsoPending: Boolean
    ) : GooglePlayOccasionObservation {
        private val exact = candidates.toList()
        val candidates: List<GooglePlayOccasionVerificationCandidate> get() = exact.toList()
        init {
            require(exact.isNotEmpty()) { "No verification candidates." }
        }
        override fun toString(): String = "GooglePlayOccasionObservation.NeedsAuthorityVerification(REDACTED)"
    }
}

/**
 * Per-right, deterministic contract. The caller supplies an already trusted
 * expected scope and current authenticated catalog mapping; neither a client
 * callback nor this pure classifier is a security authority.
 *
 * All outcomes are observations, not ownership or revocation. No persistence,
 * consumption, acknowledgment, install, download, price or account handling.
 * Repeated callback/query observations may be reverified; backend token
 * uniqueness/idempotency and native callback correlation are later gates.
 */
internal class GooglePlayOccasionPurchaseContract(
    private val context: GooglePlayOccasionContext,
    private val expected: PaidOccasionInstallationScope
) {
    init {
        val product = expected.binding.product
        require(product.store == CommerceStore.GOOGLE_PLAY &&
            product.kind == StorePurchaseKind.NON_CONSUMABLE &&
            product.channel == context.channel && product.storeAppId == context.storeAppId) {
            "Wrong Play purchase scope."
        }
    }

    /** Requires a current available offer with the exact stable binding. */
    fun purchaseAction(currentMetadata: OccasionPurchaseMetadata?): GooglePlayOccasionStoreAction.LaunchOneTimePurchase? =
        if (currentMetadata?.offeredByCatalog == true && currentMetadata.binding == expected.binding)
            GooglePlayOccasionStoreAction.LaunchOneTimePurchase(expected) else null

    /** Restore is inventory/reconciliation, even for retained withdrawn bindings. */
    fun restoreAction(): GooglePlayOccasionStoreAction.QueryOneTimePurchases =
        GooglePlayOccasionStoreAction.QueryOneTimePurchases(expected)

    private fun queryRequired() = GooglePlayOccasionObservation.QueryRequired(restoreAction())

    /** An OK launch is only a successful launch, never a completed purchase. */
    fun launchResult(
        reportedContext: GooglePlayOccasionContext,
        code: GooglePlayOccasionResponseCode
    ): GooglePlayOccasionObservation {
        if (reportedContext != context) return GooglePlayOccasionObservation.Indeterminate
        return when (code) {
            GooglePlayOccasionResponseCode.OK -> GooglePlayOccasionObservation.AwaitingPurchaseUpdate
            GooglePlayOccasionResponseCode.ITEM_ALREADY_OWNED -> queryRequired()
            GooglePlayOccasionResponseCode.USER_CANCELED -> GooglePlayOccasionObservation.Canceled
            GooglePlayOccasionResponseCode.ITEM_UNAVAILABLE -> GooglePlayOccasionObservation.Unavailable
            else -> GooglePlayOccasionObservation.Indeterminate
        }
    }

    private data class Row(
        val products: Set<String>,
        val token: GooglePlayOccasionPurchaseToken,
        val state: GooglePlayOccasionPurchaseState,
        val acknowledged: Boolean
    )

    /**
     * Never inspect rows on a failed result. A successful query can include
     * unrelated products. Deduplicate exact identical rows by opaque token,
     * reject inconsistent token mappings or unsupported multi-item rows for
     * this target rather than guessing. No client result implies denial.
     */
    fun observe(
        source: GooglePlayOccasionObservationSource,
        reportedContext: GooglePlayOccasionContext,
        code: GooglePlayOccasionResponseCode,
        reported: List<GooglePlayOccasionReportedPurchase>?
    ): GooglePlayOccasionObservation {
        if (reportedContext != context) return GooglePlayOccasionObservation.Indeterminate
        if (code != GooglePlayOccasionResponseCode.OK) {
            if (source != GooglePlayOccasionObservationSource.PURCHASE_UPDATE)
                return GooglePlayOccasionObservation.Indeterminate
            return when (code) {
                GooglePlayOccasionResponseCode.ITEM_ALREADY_OWNED -> queryRequired()
                GooglePlayOccasionResponseCode.USER_CANCELED -> GooglePlayOccasionObservation.Canceled
                GooglePlayOccasionResponseCode.ITEM_UNAVAILABLE -> GooglePlayOccasionObservation.Unavailable
                else -> GooglePlayOccasionObservation.Indeterminate
            }
        }
        if (reported == null || reported.size > MAX_PLAY_PURCHASE_ROWS)
            return GooglePlayOccasionObservation.Indeterminate
        val targetId = expected.binding.product.productId
        val rows = linkedMapOf<GooglePlayOccasionPurchaseToken, Row>()
        for (report in reported) {
            val ids = report.productIds
            if (ids.size !in 1..MAX_PLAY_PRODUCTS_PER_ROW ||
                ids.any { !isDistributionIdentifier(it) } || ids.toSet().size != ids.size)
                return GooglePlayOccasionObservation.Indeterminate
            val token = GooglePlayOccasionPurchaseToken.parse(report.rawToken)
                ?: return GooglePlayOccasionObservation.Indeterminate
            val row = Row(ids.toSet(), token, report.state, report.reportedAcknowledged)
            val previous = rows[token]
            if (previous != null && previous != row) return GooglePlayOccasionObservation.Indeterminate
            rows[token] = row
        }

        val candidates = mutableListOf<GooglePlayOccasionVerificationCandidate>()
        var pending = false
        for (row in rows.values) {
            if (targetId !in row.products) continue
            if (row.products != setOf(targetId)) return GooglePlayOccasionObservation.Indeterminate
            when (row.state) {
                GooglePlayOccasionPurchaseState.UNSPECIFIED -> return GooglePlayOccasionObservation.Indeterminate
                GooglePlayOccasionPurchaseState.PENDING -> {
                    // Acknowledged pending evidence is internally inconsistent.
                    if (row.acknowledged) return GooglePlayOccasionObservation.Indeterminate
                    pending = true
                }
                GooglePlayOccasionPurchaseState.PURCHASED -> candidates.add(
                    GooglePlayOccasionVerificationCandidate(expected, row.token, row.acknowledged))
            }
        }
        if (candidates.isNotEmpty()) {
            return GooglePlayOccasionObservation.NeedsAuthorityVerification(candidates, pending)
        }
        if (pending) return GooglePlayOccasionObservation.Pending
        return if (source == GooglePlayOccasionObservationSource.INVENTORY_QUERY)
            GooglePlayOccasionObservation.NoMatchingInventory
        else GooglePlayOccasionObservation.Indeterminate
    }
}
