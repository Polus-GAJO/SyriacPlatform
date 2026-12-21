package org.syriacplatform.content.library

/**
 * Opaque process-local identities, compared by reference. Not a session ID
 * from Google, a purchase ID, a persisted counter or a security credential.
 */
internal class GooglePlayOccasionGatewaySession
internal class GooglePlayOccasionGatewayRequest(val session: GooglePlayOccasionGatewaySession)

internal sealed interface GooglePlayOccasionGatewayCommand {
    val session: GooglePlayOccasionGatewaySession

    data class Connect(override val session: GooglePlayOccasionGatewaySession) : GooglePlayOccasionGatewayCommand
    data class Close(override val session: GooglePlayOccasionGatewaySession) : GooglePlayOccasionGatewayCommand
    data class Launch(
        val request: GooglePlayOccasionGatewayRequest,
        val action: GooglePlayOccasionStoreAction.LaunchOneTimePurchase
    ) : GooglePlayOccasionGatewayCommand {
        override val session get() = request.session
    }
    data class Query(
        val request: GooglePlayOccasionGatewayRequest,
        val action: GooglePlayOccasionStoreAction.QueryOneTimePurchases
    ) : GooglePlayOccasionGatewayCommand {
        override val session get() = request.session
    }
}

/**
 * C.2 synthetic execution boundary. Submit only enqueues a command; it must
 * not reenter the owner or deliver callbacks inline. A future native bridge
 * must enforce main-thread/UI requirements and deliver events serially,
 * retaining the exact command identities. No BillingClient implementation.
 */
internal fun interface GooglePlayOccasionGateway {
    fun submit(command: GooglePlayOccasionGatewayCommand)
}

internal enum class GooglePlayOccasionConnectionState { DISCONNECTED, CONNECTING, READY, CLOSED }

private const val MAX_PLAY_LIFECYCLE_REVIEW_PRODUCTS = 256

/**
 * Single serialized, process-local owner for a trusted Play app/environment
 * and installation key. All user actions, gateway events and reads must be
 * dispatched on the same owner; not a multi-threaded or cross-process lock.
 * One UI launch guard spans selections and connection replacement. A purchase
 * update is a GLOBAL notification, not a correlated launch result. It only
 * schedules a fresh inventory query. It cannot end a purchase interaction.
 *
 * A synthetic host may confirm the exact local interaction ended, but this
 * is NOT a Play listener/API guarantee. Do not wire purchase updates, query
 * results, Activity resume or timeouts as this confirmation without a safe
 * native lifecycle contract. Unknown outcomes remain guarded.
 *
 * No entitlement, acknowledgement, consumption, download or persistence.
 * Repeated query candidates need future server idempotency. No automatic
 * purchase relaunch, even after failures or reconnect.
 */
internal class GooglePlayOccasionPurchaseLifecycle(
    private val context: GooglePlayOccasionContext,
    initialScope: PaidOccasionInstallationScope,
    private val gateway: GooglePlayOccasionGateway
) {
    private val fingerprint = initialScope.installationKeyFingerprint
    private var selected = initialScope
    private var contract = GooglePlayOccasionPurchaseContract(context, initialScope)
    private var session: GooglePlayOccasionGatewaySession? = null
    private var query: GooglePlayOccasionGatewayRequest? = null
    private var refreshQueued = false

    private class LaunchGuard(val request: GooglePlayOccasionGatewayRequest) {
        var replyPending = true
        var hostEnded = false
    }
    private var launch: LaunchGuard? = null

    // Conservative C.2 safeguard: locally observed pending/purchased/already
    // owned products require later authority review even if a later query is
    // empty. Never clear on reconnect or another selection. At capacity block
    // further launches instead of evicting old review markers.
    private val needsReview = mutableSetOf<String>()
    private var reviewCapacityExhausted = false

    var connectionState = GooglePlayOccasionConnectionState.DISCONNECTED
        private set
    var lastInventoryObservation: GooglePlayOccasionObservation = GooglePlayOccasionObservation.Indeterminate
        private set
    var lastLaunchObservation: GooglePlayOccasionObservation? = null
        private set
    val selectedScope: PaidOccasionInstallationScope get() = selected
    val launchGuarded: Boolean get() = launch != null
    val inventoryInFlight: Boolean get() = query != null

    private fun productId() = selected.binding.product.productId

    private fun markReview() {
        val id = productId()
        if (id in needsReview) return
        if (needsReview.size >= MAX_PLAY_LIFECYCLE_REVIEW_PRODUCTS) reviewCapacityExhausted = true
        else needsReview.add(id)
    }

    private fun retireConnection(current: GooglePlayOccasionGatewaySession) {
        if (session !== current) return
        session = null
        query = null
        refreshQueued = false
        lastInventoryObservation = GooglePlayOccasionObservation.Indeterminate
        if (launch?.replyPending == true) {
            launch?.replyPending = false // Old result cannot arrive into new session.
            lastLaunchObservation = GooglePlayOccasionObservation.Indeterminate
        }
        connectionState = GooglePlayOccasionConnectionState.DISCONNECTED
        // Even close failure does not restore this locally retired session.
        try {
            gateway.submit(GooglePlayOccasionGatewayCommand.Close(current))
        } catch (_: Exception) {
            // No raw diagnostic, token, or speculative retry.
        }
    }

    private fun send(command: GooglePlayOccasionGatewayCommand): Boolean =
        try {
            gateway.submit(command)
            true
        } catch (_: Exception) {
            // Submission may have reached the gateway before throwing. Retire
            // the session and keep the launch guard, never re-submit a charge.
            retireConnection(command.session)
            false
        }

    /** Explicit connect/reconnect; no purchase plan is retained for retry. */
    fun connect(): Boolean {
        if (connectionState != GooglePlayOccasionConnectionState.DISCONNECTED) return false
        val next = GooglePlayOccasionGatewaySession()
        session = next
        connectionState = GooglePlayOccasionConnectionState.CONNECTING
        return send(GooglePlayOccasionGatewayCommand.Connect(next))
    }

    fun onConnected(
        from: GooglePlayOccasionGatewaySession,
        reportedContext: GooglePlayOccasionContext,
        code: GooglePlayOccasionResponseCode
    ): Boolean {
        if (session !== from || connectionState != GooglePlayOccasionConnectionState.CONNECTING) return false
        if (reportedContext != context || code != GooglePlayOccasionResponseCode.OK) {
            retireConnection(from)
            return false
        }
        connectionState = GooglePlayOccasionConnectionState.READY
        return beginQuery()
    }

    fun onDisconnected(from: GooglePlayOccasionGatewaySession) {
        retireConnection(from)
    }

    /**
     * Same app/channel/installation only. Invalidate an outstanding old target
     * query; its native callback may still arrive but cannot update this target.
     * Changing the target while a launch is unresolved is refused.
     */
    fun selectScope(next: PaidOccasionInstallationScope): Boolean {
        if (connectionState == GooglePlayOccasionConnectionState.CLOSED || launch != null) return false
        val p = next.binding.product
        if (next.installationKeyFingerprint != fingerprint || p.store != CommerceStore.GOOGLE_PLAY ||
            p.kind != StorePurchaseKind.NON_CONSUMABLE || p.channel != context.channel ||
            p.storeAppId != context.storeAppId) return false
        if (next == selected) return true
        selected = next
        contract = GooglePlayOccasionPurchaseContract(context, next)
        query = null
        refreshQueued = false
        lastInventoryObservation = GooglePlayOccasionObservation.Indeterminate
        lastLaunchObservation = null
        if (connectionState == GooglePlayOccasionConnectionState.READY) return beginQuery()
        return true
    }

    private fun beginQuery(): Boolean {
        if (connectionState != GooglePlayOccasionConnectionState.READY || query != null ||
            launch?.replyPending == true) return false
        val current = requireNotNull(session)
        val ticket = GooglePlayOccasionGatewayRequest(current)
        query = ticket
        refreshQueued = false
        lastInventoryObservation = GooglePlayOccasionObservation.Indeterminate
        return send(GooglePlayOccasionGatewayCommand.Query(ticket, contract.restoreAction()))
    }

    /** Restore/foreground refresh, never a purchase. Coalesce notifications. */
    fun refreshInventory(): Boolean {
        if (connectionState != GooglePlayOccasionConnectionState.READY) return false
        if (query != null || launch?.replyPending == true) {
            refreshQueued = true
            lastInventoryObservation = GooglePlayOccasionObservation.Indeterminate
            return true
        }
        return beginQuery()
    }

    /**
     * Cancel only the local wait. The gateway may still deliver a result for
     * the retired ticket. This does not cancel a purchase or release a guard.
     */
    fun cancelInventoryWait(): Boolean {
        if (query == null && !refreshQueued) return false
        query = null
        refreshQueued = false
        lastInventoryObservation = GooglePlayOccasionObservation.Indeterminate
        return true
    }

    /** Exact current offer + explicit user action + fresh empty query only. */
    fun requestPurchase(currentMetadata: OccasionPurchaseMetadata?): Boolean {
        if (connectionState != GooglePlayOccasionConnectionState.READY ||
            launch != null || query != null || refreshQueued ||
            lastInventoryObservation != GooglePlayOccasionObservation.NoMatchingInventory ||
            reviewCapacityExhausted || productId() in needsReview) return false
        val action = contract.purchaseAction(currentMetadata) ?: return false
        val ticket = GooglePlayOccasionGatewayRequest(requireNotNull(session))
        launch = LaunchGuard(ticket)
        lastLaunchObservation = GooglePlayOccasionObservation.Indeterminate
        lastInventoryObservation = GooglePlayOccasionObservation.Indeterminate
        return send(GooglePlayOccasionGatewayCommand.Launch(ticket, action))
    }

    /**
     * This is the correlated submission result, not onPurchasesUpdated.
     * The fixture port treats Canceled/Unavailable/AlreadyOwned here as
     * definite no-active-UI outcomes. Native mapping must be validated.
     */
    fun onLaunchResult(
        request: GooglePlayOccasionGatewayRequest,
        reportedContext: GooglePlayOccasionContext,
        code: GooglePlayOccasionResponseCode
    ): Boolean {
        val guard = launch ?: return false
        if (guard.request !== request || session !== request.session || !guard.replyPending ||
            connectionState != GooglePlayOccasionConnectionState.READY) return false
        if (reportedContext != context) {
            retireConnection(request.session)
            return false
        }
        guard.replyPending = false
        val outcome = contract.launchResult(reportedContext, code)
        lastLaunchObservation = outcome
        when (outcome) {
            is GooglePlayOccasionObservation.QueryRequired -> {
                markReview()
                guard.hostEnded = true
            }
            GooglePlayOccasionObservation.Canceled, GooglePlayOccasionObservation.Unavailable ->
                guard.hostEnded = true
            else -> Unit
        }
        // An uncertain result still needs inventory; it cannot release the
        // guard without exact host confirmation that the UI is no longer open.
        if (outcome != GooglePlayOccasionObservation.AwaitingPurchaseUpdate ||
            refreshQueued || guard.hostEnded) return refreshInventory()
        return true
    }

    /** Global purchase update: discard raw rows/status, request a fresh query. */
    fun onPurchaseUpdate(
        from: GooglePlayOccasionGatewaySession,
        reportedContext: GooglePlayOccasionContext
    ): Boolean {
        if (session !== from || connectionState != GooglePlayOccasionConnectionState.READY ||
            reportedContext != context) return false
        return refreshInventory()
    }

    /**
     * Trusted LOCAL host confirmation for this exact interaction, including
     * after disconnect. A user cancel-wait gesture or a global store callback
     * IS NOT this signal. The fake host supplies it explicitly in C.2.
     */
    fun confirmHostInteractionEnded(request: GooglePlayOccasionGatewayRequest): Boolean {
        val guard = launch ?: return false
        if (connectionState == GooglePlayOccasionConnectionState.CLOSED ||
            guard.request !== request || guard.hostEnded) return false
        guard.hostEnded = true
        if (connectionState == GooglePlayOccasionConnectionState.READY) return refreshInventory()
        return true // Reconnect must query before guard release.
    }

    fun onInventoryResult(
        request: GooglePlayOccasionGatewayRequest,
        reportedContext: GooglePlayOccasionContext,
        code: GooglePlayOccasionResponseCode,
        rows: List<GooglePlayOccasionReportedPurchase>?
    ): Boolean {
        if (query !== request || session !== request.session ||
            connectionState != GooglePlayOccasionConnectionState.READY) return false
        query = null
        if (reportedContext != context) {
            retireConnection(request.session)
            return false
        }
        val observation = try {
            contract.observe(GooglePlayOccasionObservationSource.INVENTORY_QUERY, reportedContext, code, rows)
        } catch (_: Exception) {
            GooglePlayOccasionObservation.Indeterminate
        }
        if (refreshQueued) {
            // A later signal superseded this snapshot. Do not expose stale
            // candidates or release a guard on a pre-signal result. Preserve
            // positive purchase/pending hints conservatively for review.
            if (observation == GooglePlayOccasionObservation.Pending ||
                observation is GooglePlayOccasionObservation.NeedsAuthorityVerification) markReview()
            return beginQuery()
        }
        lastInventoryObservation = observation
        val usableSnapshot = when (observation) {
            GooglePlayOccasionObservation.Pending, is GooglePlayOccasionObservation.NeedsAuthorityVerification -> {
                markReview()
                true
            }
            GooglePlayOccasionObservation.NoMatchingInventory -> true
            else -> false
        }
        val guard = launch
        if (usableSnapshot && guard != null && guard.hostEnded && !guard.replyPending) launch = null
        return true
    }

    /** Terminal local owner. Old callbacks cannot reopen or touch it. */
    fun close() {
        if (connectionState == GooglePlayOccasionConnectionState.CLOSED) return
        session?.let(::retireConnection)
        connectionState = GooglePlayOccasionConnectionState.CLOSED
        lastInventoryObservation = GooglePlayOccasionObservation.Indeterminate
        lastLaunchObservation = null
        needsReview.clear()
    }
}
