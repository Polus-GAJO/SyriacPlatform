package org.syriacplatform.content.library

/** C.3(a) fixture identity, never the ordinary app or existing R2 sandbox. */
internal val PLAY_READ_ONLY_FIXTURE_CONTEXT =
    GooglePlayOccasionContext(DistributionChannel.SANDBOX, "org.syriacplatform.commerce.fixture")

/** The production Looper implementation posts; the fixture explicitly drains. */
internal interface PlayReadOnlyEventQueue {
    fun checkOwner()
    fun post(event: () -> Unit)
}

/** No launch/acknowledge/consume method exists on this SDK-facing port. */
internal interface PlayReadOnlyClient {
    fun connect(setup: (GooglePlayOccasionResponseCode) -> Unit, disconnected: () -> Unit)
    fun inventory(result: (GooglePlayOccasionResponseCode, List<GooglePlayOccasionReportedPurchase>?) -> Unit)
    fun product(productId: String, result: (GooglePlayOccasionResponseCode, PlayReadOnlyProductReply?) -> Unit)
    fun close()
}

internal fun interface PlayReadOnlyClientFactory {
    fun create(update: () -> Unit): PlayReadOnlyClient
}

/** Optional typed instrumentation; no native objects, tokens or messages. */
internal enum class PlayReadOnlyTraceKind {
    CONNECT_RETURNED, CONNECT_FAILED, SETUP_REPLY, INVENTORY_RETURNED, INVENTORY_FAILED,
    INVENTORY_REPLY, SERVICE_DISCONNECTED, CLOSE_RETURNED, CLOSE_FAILED
}
internal data class PlayReadOnlyTrace(
    val kind: PlayReadOnlyTraceKind,
    val code: GooglePlayOccasionResponseCode? = null
)

/** Safe projections; no BillingClient object, purchase option token or raw JSON. */
internal data class PlayReadOnlyRawOffer(
    val formattedPrice: String,
    val currency: String,
    val micros: Long,
    val purchaseOptionId: String?,
    val offerId: String?,
    val rental: Boolean,
    val preorder: Boolean,
    val limitedTime: Boolean,
    val limitedQuantity: Boolean,
    val discounted: Boolean
)
internal data class PlayReadOnlyRawProduct(
    val productId: String,
    val oneTime: Boolean,
    val offers: List<PlayReadOnlyRawOffer>
)
internal data class PlayReadOnlyUnfetched(val productId: String, val oneTime: Boolean)
internal class PlayReadOnlyProductReply(
    val products: List<PlayReadOnlyRawProduct>,
    val unfetched: List<PlayReadOnlyUnfetched>
)

internal sealed interface PlayReadOnlyPrice {
    data object NotRequested : PlayReadOnlyPrice
    data object Waiting : PlayReadOnlyPrice
    data object Unavailable : PlayReadOnlyPrice
    data object Indeterminate : PlayReadOnlyPrice
    /** Display-only snapshot; not a launchable offer or store proof. */
    data class Display(val formattedPrice: String, val currency: String, val micros: Long) : PlayReadOnlyPrice
}

/**
 * Deliberately refuse ambiguity: a single non-discounted base purchase option
 * only, not rental/preorder/time/quantity-limited offers. No choice made
 * between multiple offers and no arbitrary first item. Values are not trusted
 * entitlement evidence. Never format or calculate price locally.
 */
internal fun projectPlayReadOnlyPrice(
    expectedProduct: String,
    code: GooglePlayOccasionResponseCode,
    reply: PlayReadOnlyProductReply?
): PlayReadOnlyPrice {
    if (code != GooglePlayOccasionResponseCode.OK || reply == null ||
        reply.products.size > 1 || reply.unfetched.size > 1) return PlayReadOnlyPrice.Indeterminate
    if (reply.products.isEmpty() && reply.unfetched.size == 1) {
        val item = reply.unfetched.single()
        return if (item.productId == expectedProduct && item.oneTime) PlayReadOnlyPrice.Unavailable
        else PlayReadOnlyPrice.Indeterminate
    }
    val product = reply.products.singleOrNull() ?: return PlayReadOnlyPrice.Indeterminate
    if (reply.unfetched.isNotEmpty() || product.productId != expectedProduct || !product.oneTime)
        return PlayReadOnlyPrice.Indeterminate
    if (product.offers.isEmpty()) return PlayReadOnlyPrice.Unavailable
    val offer = product.offers.singleOrNull() ?: return PlayReadOnlyPrice.Indeterminate
    val optionId = offer.purchaseOptionId
    if (optionId == null || optionId.length !in 1..128 || !isDistributionIdentifier(optionId) ||
        offer.offerId != null || offer.rental || offer.preorder || offer.limitedTime || offer.limitedQuantity || offer.discounted ||
        offer.micros <= 0 || offer.currency.length != 3 || offer.currency.any { it !in 'A'..'Z' } ||
        offer.formattedPrice.length !in 1..128 || offer.formattedPrice.isBlank() ||
        offer.formattedPrice.any { it.code in 0..31 || it.code in 127..159 }) return PlayReadOnlyPrice.Indeterminate
    return PlayReadOnlyPrice.Display(offer.formattedPrice, offer.currency, offer.micros)
}

/**
 * Read-only adapter over the C.2 owner. Single owner queue, explicit lifetime;
 * all callbacks are posted rather than reentering gateway submission. No
 * purchase action exposed. The only executable port is a fixture factory
 * or the separately gated Android read-only SDK factory.
 */
internal class AndroidPlayReadOnlyBridge(
    initialScope: PaidOccasionInstallationScope,
    private val queue: PlayReadOnlyEventQueue,
    private val factory: PlayReadOnlyClientFactory,
    private val trace: (PlayReadOnlyTrace) -> Unit = {}
) {
    private val context = PLAY_READ_ONLY_FIXTURE_CONTEXT
    private class Active(val session: GooglePlayOccasionGatewaySession, val client: PlayReadOnlyClient)
    private class Quote(val active: Active, val scope: PaidOccasionInstallationScope)
    private var active: Active? = null
    private var inventoryTicket: GooglePlayOccasionGatewayRequest? = null
    private var quote: Quote? = null
    private var priceState: PlayReadOnlyPrice = PlayReadOnlyPrice.NotRequested
    private val lifecycle = GooglePlayOccasionPurchaseLifecycle(context, initialScope,
        GooglePlayOccasionGateway { submit(it) })

    init { queue.checkOwner() }

    val connectionState: GooglePlayOccasionConnectionState get() {
        queue.checkOwner()
        return lifecycle.connectionState
    }
    val inventoryInFlight: Boolean get() {
        queue.checkOwner()
        return lifecycle.inventoryInFlight
    }
    val inventory: GooglePlayOccasionObservation get() {
        queue.checkOwner()
        return lifecycle.lastInventoryObservation
    }
    val price: PlayReadOnlyPrice get() {
        queue.checkOwner()
        return priceState
    }
    val selectedScope: PaidOccasionInstallationScope get() {
        queue.checkOwner()
        return lifecycle.selectedScope
    }

    /** Trace is an observer only; no reentry, raw error or change in owner behavior. */
    private fun emit(kind: PlayReadOnlyTraceKind, code: GooglePlayOccasionResponseCode? = null) {
        try { trace(PlayReadOnlyTrace(kind, code)) } catch (_: Exception) { /* diagnostic only */ }
    }

    private fun clearQuote() {
        quote = null
        priceState = PlayReadOnlyPrice.NotRequested
    }

    private fun event(session: GooglePlayOccasionGatewaySession, action: (Active) -> Unit) {
        queue.post {
            queue.checkOwner()
            val current = active
            if (current != null && current.session === session) action(current)
        }
    }

    private fun submit(command: GooglePlayOccasionGatewayCommand) {
        queue.checkOwner()
        when (command) {
            is GooglePlayOccasionGatewayCommand.Connect -> {
                check(active == null)
                val session = command.session
                try {
                    val client = factory.create {
                        event(session) {
                            clearQuote()
                            lifecycle.onPurchaseUpdate(session, context)
                        }
                    }
                    active = Active(session, client)
                    client.connect(
                        setup = { code ->
                            event(session) {
                                if (lifecycle.connectionState == GooglePlayOccasionConnectionState.CONNECTING) {
                                    emit(PlayReadOnlyTraceKind.SETUP_REPLY, code)
                                    lifecycle.onConnected(session, context, code)
                                }
                            }
                        },
                        disconnected = {
                            event(session) {
                                emit(PlayReadOnlyTraceKind.SERVICE_DISCONNECTED)
                                lifecycle.onDisconnected(session)
                            }
                        }
                    )
                    emit(PlayReadOnlyTraceKind.CONNECT_RETURNED)
                } catch (failure: Exception) {
                    emit(PlayReadOnlyTraceKind.CONNECT_FAILED)
                    throw failure
                }
            }
            is GooglePlayOccasionGatewayCommand.Query -> {
                clearQuote()
                val current = checkNotNull(active)
                check(current.session === command.session)
                inventoryTicket = command.request
                try {
                    current.client.inventory { code, rows ->
                        event(command.session) {
                            if (inventoryTicket !== command.request) return@event
                            inventoryTicket = null
                            emit(PlayReadOnlyTraceKind.INVENTORY_REPLY, code)
                            if (code == GooglePlayOccasionResponseCode.SERVICE_DISCONNECTED) {
                                lifecycle.onDisconnected(command.session)
                            } else {
                                lifecycle.onInventoryResult(command.request, context, code, rows)
                            }
                        }
                    }
                    emit(PlayReadOnlyTraceKind.INVENTORY_RETURNED)
                } catch (failure: Exception) {
                    emit(PlayReadOnlyTraceKind.INVENTORY_FAILED)
                    throw failure
                }
            }
            is GooglePlayOccasionGatewayCommand.Close -> {
                val current = active
                if (current != null && current.session === command.session) {
                    active = null // Retire before calling SDK; late events cannot revive it.
                    inventoryTicket = null
                    clearQuote()
                    try {
                        current.client.close()
                        emit(PlayReadOnlyTraceKind.CLOSE_RETURNED)
                    } catch (failure: Exception) {
                        emit(PlayReadOnlyTraceKind.CLOSE_FAILED)
                        throw failure
                    }
                }
            }
            is GooglePlayOccasionGatewayCommand.Launch ->
                error("Purchase launch disabled in read-only Play fixture.")
        }
    }

    fun connect(): Boolean {
        queue.checkOwner()
        return lifecycle.connect()
    }
    fun selectScope(scope: PaidOccasionInstallationScope): Boolean {
        queue.checkOwner()
        clearQuote()
        return lifecycle.selectScope(scope)
    }
    fun refreshInventory(): Boolean {
        queue.checkOwner()
        clearQuote()
        return lifecycle.refreshInventory()
    }
    fun cancelInventoryWait(): Boolean {
        queue.checkOwner()
        clearQuote()
        val canceled = lifecycle.cancelInventoryWait()
        if (canceled) inventoryTicket = null
        return canceled
    }

    /** Explicit query only after accepted empty inventory and exact offered binding. */
    fun requestPrice(metadata: OccasionPurchaseMetadata?): Boolean {
        queue.checkOwner()
        val current = active ?: return false
        val scope = lifecycle.selectedScope
        if (lifecycle.connectionState != GooglePlayOccasionConnectionState.READY ||
            lifecycle.inventoryInFlight ||
            lifecycle.lastInventoryObservation != GooglePlayOccasionObservation.NoMatchingInventory ||
            metadata?.offeredByCatalog != true || metadata.binding != scope.binding ||
            quote != null) return false
        val ticket = Quote(current, scope)
        quote = ticket
        priceState = PlayReadOnlyPrice.Waiting
        return try {
            current.client.product(scope.binding.product.productId) { code, reply ->
                event(current.session) {
                    if (quote === ticket && active === ticket.active &&
                        lifecycle.selectedScope == ticket.scope &&
                        lifecycle.connectionState == GooglePlayOccasionConnectionState.READY &&
                        !lifecycle.inventoryInFlight &&
                        lifecycle.lastInventoryObservation == GooglePlayOccasionObservation.NoMatchingInventory) {
                        quote = null
                        if (code == GooglePlayOccasionResponseCode.SERVICE_DISCONNECTED) {
                            lifecycle.onDisconnected(current.session)
                        } else {
                            priceState = projectPlayReadOnlyPrice(scope.binding.product.productId, code, reply)
                        }
                    }
                }
            }
            true
        } catch (_: Exception) {
            quote = null
            priceState = PlayReadOnlyPrice.Indeterminate
            false
        }
    }

    fun close() {
        queue.checkOwner()
        clearQuote()
        lifecycle.close()
    }
}
