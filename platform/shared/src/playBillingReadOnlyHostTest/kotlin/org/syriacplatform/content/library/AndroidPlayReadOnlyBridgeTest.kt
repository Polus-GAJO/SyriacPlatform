package org.syriacplatform.content.library

import com.android.billingclient.api.BillingClient
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class AndroidPlayReadOnlyBridgeTest {
    private val context = PLAY_READ_ONLY_FIXTURE_CONTEXT
    private fun scope(id: Long = 370) = PaidOccasionInstallationScope(
        OccasionPurchaseBinding(
            CommerceStoreProduct(context.channel, CommerceStore.GOOGLE_PLAY, context.storeAppId,
                "fixture_occasion_$id", StorePurchaseKind.NON_CONSUMABLE),
            "org.syriacplatform.sandbox.occasion.$id", id, "fixture-right-$id"),
        "sha256:" + "a".repeat(64))

    private class Events : PlayReadOnlyEventQueue {
        private val owner = Thread.currentThread()
        private val pending = ArrayDeque<() -> Unit>()
        override fun checkOwner() { check(Thread.currentThread() === owner) }
        override fun post(event: () -> Unit) { synchronized(pending) { pending.addLast(event) } }
        fun drain() {
            checkOwner()
            while (true) {
                val next = synchronized(pending) { pending.removeFirstOrNull() } ?: return
                next()
            }
        }
    }
    private class Client(val update: () -> Unit) : PlayReadOnlyClient {
        lateinit var setup: (GooglePlayOccasionResponseCode) -> Unit
        lateinit var disconnected: () -> Unit
        val queries = mutableListOf<(GooglePlayOccasionResponseCode, List<GooglePlayOccasionReportedPurchase>?) -> Unit>()
        val prices = mutableListOf<Pair<String, (GooglePlayOccasionResponseCode, PlayReadOnlyProductReply?) -> Unit>>()
        var closes = 0
        var failInventory = false
        var failPrice = false
        var failClose = false
        var synchronousSetup = false
        override fun connect(setup: (GooglePlayOccasionResponseCode) -> Unit, disconnected: () -> Unit) {
            this.setup = setup
            this.disconnected = disconnected
            if (synchronousSetup) setup(GooglePlayOccasionResponseCode.OK)
        }
        override fun inventory(result: (GooglePlayOccasionResponseCode, List<GooglePlayOccasionReportedPurchase>?) -> Unit) {
            queries += result
            if (failInventory) error("synthetic port failure")
        }
        override fun product(productId: String, result: (GooglePlayOccasionResponseCode, PlayReadOnlyProductReply?) -> Unit) {
            prices += productId to result
            if (failPrice) error("synthetic product failure")
        }
        override fun close() { closes++; if (failClose) error("synthetic close failure") }
    }
    private inner class Fixture(sync: Boolean = false) {
        val events = Events()
        val clients = mutableListOf<Client>()
        val traces = mutableListOf<PlayReadOnlyTrace>()
        val bridge = AndroidPlayReadOnlyBridge(scope(), events, PlayReadOnlyClientFactory { update ->
            Client(update).also { it.synchronousSetup = sync; clients += it }
        }, { traces += it })
        val client get() = clients.last()
        fun connect() {
            assertTrue(bridge.connect())
            if (!client.synchronousSetup) client.setup(GooglePlayOccasionResponseCode.OK)
            events.drain()
        }
        fun empty() {
            client.queries.last()(GooglePlayOccasionResponseCode.OK, emptyList())
            events.drain()
        }
        fun ready() { connect(); empty() }
        fun metadata() = OccasionPurchaseMetadata(bridge.selectedScope.binding, true)
        fun price() { assertTrue(bridge.requestPrice(metadata())) }
        fun deliverPrice(reply: PlayReadOnlyProductReply = product(bridge.selectedScope.binding.product.productId)) {
            client.prices.last().second(GooglePlayOccasionResponseCode.OK, reply)
            events.drain()
        }
    }
    private fun offer() = PlayReadOnlyRawOffer("CHF 4.90", "CHF", 4_900_000L, "base-buy",
        null, rental = false, preorder = false, limitedTime = false, limitedQuantity = false, discounted = false)
    private fun product(id: String, first: PlayReadOnlyRawOffer = offer(), vararg extra: PlayReadOnlyRawOffer) =
        PlayReadOnlyProductReply(listOf(PlayReadOnlyRawProduct(id, true, listOf(first) + extra)), emptyList())
    private fun row(scope: PaidOccasionInstallationScope, state: GooglePlayOccasionPurchaseState) =
        GooglePlayOccasionReportedPurchase(listOf(scope.binding.product.productId), "synthetic-fixture-token", state, false)

    @Test
    fun fixtureHostAndSdkResponseMapping() {
        assertTrue(isPlayReadOnlyFixtureHost(context.storeAppId, true, scope()))
        assertFalse(isPlayReadOnlyFixtureHost(context.storeAppId, false, scope()))
        assertFalse(isPlayReadOnlyFixtureHost("org.syriacplatform", true, scope()))
        assertFalse(isPlayReadOnlyFixtureHost("org.syriacplatform.r2sandbox", true, scope()))
        val production = scope().copy(binding = scope().binding.copy(
            product = scope().binding.product.copy(channel = DistributionChannel.PRODUCTION)))
        assertFalse(isPlayReadOnlyFixtureHost(context.storeAppId, true, production))
        assertFailsWith<IllegalArgumentException> {
            AndroidPlayReadOnlyBridge(production, Events(), PlayReadOnlyClientFactory { error("never create") })
        }
        val codes = listOf(
            BillingClient.BillingResponseCode.OK to GooglePlayOccasionResponseCode.OK,
            BillingClient.BillingResponseCode.USER_CANCELED to GooglePlayOccasionResponseCode.USER_CANCELED,
            BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED to GooglePlayOccasionResponseCode.ITEM_ALREADY_OWNED,
            BillingClient.BillingResponseCode.ITEM_UNAVAILABLE to GooglePlayOccasionResponseCode.ITEM_UNAVAILABLE,
            BillingClient.BillingResponseCode.SERVICE_DISCONNECTED to GooglePlayOccasionResponseCode.SERVICE_DISCONNECTED,
            BillingClient.BillingResponseCode.SERVICE_UNAVAILABLE to GooglePlayOccasionResponseCode.SERVICE_UNAVAILABLE,
            BillingClient.BillingResponseCode.BILLING_UNAVAILABLE to GooglePlayOccasionResponseCode.BILLING_UNAVAILABLE,
            BillingClient.BillingResponseCode.NETWORK_ERROR to GooglePlayOccasionResponseCode.NETWORK_ERROR,
            BillingClient.BillingResponseCode.DEVELOPER_ERROR to GooglePlayOccasionResponseCode.OTHER_ERROR,
            98765 to GooglePlayOccasionResponseCode.OTHER_ERROR
        )
        codes.forEach { (native, mapped) -> assertEquals(mapped, mapPlayReadOnlyResponse(native)) }
        println("PLAY NATIVE READ ONLY FIXTURE HOST / SDK CATEGORY MAPPING OK")
    }

    @Test
    fun synchronousAndBackgroundCallbacksAreQueuedNotReentrant() {
        val f = Fixture(sync = true)
        assertTrue(f.bridge.connect())
        assertEquals(GooglePlayOccasionConnectionState.CONNECTING, f.bridge.connectionState)
        assertTrue(f.client.queries.isEmpty())
        f.events.drain()
        assertEquals(GooglePlayOccasionConnectionState.READY, f.bridge.connectionState)
        assertEquals(1, f.client.queries.size)
        val callback = f.client.queries.single()
        Thread { callback(GooglePlayOccasionResponseCode.OK, emptyList()) }.apply { start(); join() }
        assertEquals(GooglePlayOccasionObservation.Indeterminate, f.bridge.inventory)
        f.events.drain()
        assertEquals(GooglePlayOccasionObservation.NoMatchingInventory, f.bridge.inventory)
        assertFalse(f.bridge.connect())
        f.client.setup(GooglePlayOccasionResponseCode.OK)
        f.events.drain()
        assertEquals(1, f.client.queries.size)
        println("PLAY NATIVE READ ONLY SERIAL QUEUE / INLINE AND BACKGROUND CALLBACK OK")
    }

    @Test
    fun exactDisplayPriceOnlyAfterFreshInventoryAndOfferedBinding() {
        val f = Fixture()
        assertFalse(f.bridge.requestPrice(f.metadata()))
        f.connect()
        assertFalse(f.bridge.requestPrice(f.metadata()))
        f.empty()
        assertFalse(f.bridge.requestPrice(null))
        assertFalse(f.bridge.requestPrice(f.metadata().copy(offeredByCatalog = false)))
        assertFalse(f.bridge.requestPrice(OccasionPurchaseMetadata(scope(379).binding, true)))
        f.price()
        assertFalse(f.bridge.requestPrice(f.metadata()))
        assertEquals(PlayReadOnlyPrice.Waiting, f.bridge.price)
        assertEquals(scope().binding.product.productId, f.client.prices.single().first)
        f.deliverPrice()
        assertEquals(PlayReadOnlyPrice.Display("CHF 4.90", "CHF", 4_900_000L), f.bridge.price)
        assertEquals(GooglePlayOccasionObservation.NoMatchingInventory, f.bridge.inventory)
        assertTrue(f.bridge.refreshInventory())
        assertEquals(PlayReadOnlyPrice.NotRequested, f.bridge.price)
        println("PLAY NATIVE READ ONLY EXACT LOCALIZED DISPLAY / FRESH INVENTORY / NO PURCHASE OK")
    }

    @Test
    fun ambiguousWrongOrUnsupportedPricesAreNotChosen() {
        val id = scope().binding.product.productId
        val o = offer()
        val refuses = listOf(
            product("fixture_occasion_379"),
            product(id, o, o),
            product(id, o.copy(rental = true)),
            product(id, o.copy(preorder = true)),
            product(id, o.copy(limitedTime = true)),
            product(id, o.copy(limitedQuantity = true)),
            product(id, o.copy(discounted = true)),
            product(id, o.copy(offerId = "sale")),
            product(id, o.copy(purchaseOptionId = null)),
            product(id, o.copy(micros = 0)),
            product(id, o.copy(currency = "chf")),
            product(id, o.copy(formattedPrice = "\n")),
            product(id, o.copy(formattedPrice = "x".repeat(129))),
            PlayReadOnlyProductReply(listOf(PlayReadOnlyRawProduct(id, false, listOf(o))), emptyList()),
            PlayReadOnlyProductReply(listOf(PlayReadOnlyRawProduct(id, true, listOf(o))),
                listOf(PlayReadOnlyUnfetched(id, true))),
            PlayReadOnlyProductReply(emptyList(), listOf(PlayReadOnlyUnfetched("wrong", true)))
        )
        refuses.forEach { assertEquals(PlayReadOnlyPrice.Indeterminate,
            projectPlayReadOnlyPrice(id, GooglePlayOccasionResponseCode.OK, it)) }
        assertEquals(PlayReadOnlyPrice.Unavailable, projectPlayReadOnlyPrice(id, GooglePlayOccasionResponseCode.OK,
            PlayReadOnlyProductReply(emptyList(), listOf(PlayReadOnlyUnfetched(id, true)))))
        assertEquals(PlayReadOnlyPrice.Indeterminate,
            projectPlayReadOnlyPrice(id, GooglePlayOccasionResponseCode.NETWORK_ERROR, product(id)))
        println("PLAY NATIVE READ ONLY AMBIGUOUS / WRONG / RENTAL / PREORDER / LIMITED PRICE REFUSED")
    }

    @Test
    fun globalUpdateAndTargetSwitchDiscardOldPriceAndInventoryTickets() {
        val f = Fixture()
        f.ready()
        f.price()
        val oldPrice = f.client.prices.single().second
        f.client.update()
        f.events.drain()
        assertEquals(PlayReadOnlyPrice.NotRequested, f.bridge.price)
        val preSwitch = f.client.queries.last()
        assertTrue(f.bridge.selectScope(scope(379)))
        oldPrice(GooglePlayOccasionResponseCode.OK, product(scope().binding.product.productId))
        preSwitch(GooglePlayOccasionResponseCode.SERVICE_DISCONNECTED, null)
        f.events.drain()
        assertEquals(GooglePlayOccasionConnectionState.READY, f.bridge.connectionState)
        assertEquals(PlayReadOnlyPrice.NotRequested, f.bridge.price)
        f.empty()
        f.price()
        f.deliverPrice()
        assertIs<PlayReadOnlyPrice.Display>(f.bridge.price)
        assertEquals(scope(379).binding.product.productId, f.client.prices.last().first)
        println("PLAY NATIVE READ ONLY GLOBAL UPDATE / TARGET SWITCH / STALE PRICE AND QUERY OK")
    }

    @Test
    fun pendingAndPurchasedOnlyCandidatesNotPriceOrEntitlement() {
        val f = Fixture()
        f.connect()
        f.client.queries.single()(GooglePlayOccasionResponseCode.OK,
            listOf(row(scope(), GooglePlayOccasionPurchaseState.PENDING)))
        f.events.drain()
        assertEquals(GooglePlayOccasionObservation.Pending, f.bridge.inventory)
        assertFalse(f.bridge.requestPrice(f.metadata()))
        f.client.update()
        f.events.drain()
        f.client.queries.last()(GooglePlayOccasionResponseCode.OK,
            listOf(row(scope(), GooglePlayOccasionPurchaseState.PURCHASED)))
        f.events.drain()
        val observation = assertIs<GooglePlayOccasionObservation.NeedsAuthorityVerification>(f.bridge.inventory)
        assertEquals(scope(), observation.candidates.single().requestedScope)
        assertFalse(f.bridge.requestPrice(f.metadata()))
        assertTrue(f.client.prices.isEmpty())
        println("PLAY NATIVE READ ONLY PENDING / PURCHASE CANDIDATE / NO AUTHORITY OK")
    }

    @Test
    fun disconnectReconnectAndCloseIgnoreRetiredClients() {
        val f = Fixture()
        f.ready()
        f.price()
        val old = f.client
        old.disconnected()
        f.events.drain()
        assertEquals(1, old.closes)
        assertEquals(GooglePlayOccasionConnectionState.DISCONNECTED, f.bridge.connectionState)
        f.ready()
        old.update()
        old.setup(GooglePlayOccasionResponseCode.OK)
        old.prices.single().second(GooglePlayOccasionResponseCode.OK, product(scope().binding.product.productId))
        old.queries.single()(GooglePlayOccasionResponseCode.OK, emptyList())
        old.disconnected()
        f.events.drain()
        assertEquals(1, f.client.queries.size)
        assertEquals(PlayReadOnlyPrice.NotRequested, f.bridge.price)
        f.bridge.close()
        f.bridge.close()
        assertEquals(1, f.client.closes)
        f.client.update()
        f.events.drain()
        assertFalse(f.bridge.connect())
        assertFalse(f.bridge.requestPrice(f.metadata()))
        assertEquals(GooglePlayOccasionConnectionState.CLOSED, f.bridge.connectionState)
        println("PLAY NATIVE READ ONLY DISCONNECT / RECONNECT / RETIRED CLIENT / TERMINAL CLOSE OK")
    }

    @Test
    fun failedCallsAndCanceledWaitDoNotPublishLateResults() {
        val f = Fixture()
        f.ready()
        f.client.failPrice = true
        assertFalse(f.bridge.requestPrice(f.metadata()))
        f.deliverPrice()
        assertEquals(PlayReadOnlyPrice.Indeterminate, f.bridge.price)
        assertTrue(f.bridge.refreshInventory())
        val canceled = f.client.queries.last()
        assertTrue(f.bridge.cancelInventoryWait())
        canceled(GooglePlayOccasionResponseCode.OK, emptyList())
        f.events.drain()
        assertEquals(GooglePlayOccasionObservation.Indeterminate, f.bridge.inventory)
        assertFalse(f.bridge.requestPrice(f.metadata()))
        f.client.failInventory = true
        assertFalse(f.bridge.refreshInventory())
        assertEquals(GooglePlayOccasionConnectionState.DISCONNECTED, f.bridge.connectionState)
        assertEquals(1, f.client.closes)
        f.client.queries.last()(GooglePlayOccasionResponseCode.OK, emptyList())
        f.events.drain()
        assertEquals(GooglePlayOccasionObservation.Indeterminate, f.bridge.inventory)
        println("PLAY NATIVE READ ONLY SUBMISSION ERROR / CANCEL WAIT / LATE RESULT REFUSED")
    }

    @Test
    fun traceOnlyReportsAcceptedSdkCategoriesAndActualCloseOutcome() {
        val f = Fixture(sync = true)
        assertTrue(f.bridge.connect())
        assertEquals(listOf(PlayReadOnlyTrace(PlayReadOnlyTraceKind.CONNECT_RETURNED)), f.traces)
        f.events.drain()
        assertEquals(listOf(
            PlayReadOnlyTrace(PlayReadOnlyTraceKind.CONNECT_RETURNED),
            PlayReadOnlyTrace(PlayReadOnlyTraceKind.SETUP_REPLY, GooglePlayOccasionResponseCode.OK),
            PlayReadOnlyTrace(PlayReadOnlyTraceKind.INVENTORY_RETURNED)), f.traces)
        assertTrue(f.bridge.inventoryInFlight)
        val old = f.client
        f.empty()
        assertFalse(f.bridge.inventoryInFlight)
        assertEquals(PlayReadOnlyTrace(PlayReadOnlyTraceKind.INVENTORY_REPLY,
            GooglePlayOccasionResponseCode.OK), f.traces.last())
        old.disconnected()
        f.events.drain()
        assertEquals(PlayReadOnlyTrace(PlayReadOnlyTraceKind.CLOSE_RETURNED), f.traces.last())
        val count = f.traces.size
        old.setup(GooglePlayOccasionResponseCode.OK)
        old.queries.single()(GooglePlayOccasionResponseCode.OK, listOf(row(scope(), GooglePlayOccasionPurchaseState.PURCHASED)))
        old.disconnected()
        f.events.drain()
        assertEquals(count, f.traces.size)
        f.ready()
        f.client.failClose = true
        f.bridge.close()
        assertEquals(PlayReadOnlyTrace(PlayReadOnlyTraceKind.CLOSE_FAILED), f.traces.last())
        assertEquals(GooglePlayOccasionConnectionState.CLOSED, f.bridge.connectionState)
        println("PLAY NATIVE READ ONLY SAFE TRACE / STALE CALLBACK / CLOSE FAILURE OK")
    }

}
