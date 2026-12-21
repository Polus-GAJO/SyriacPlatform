package org.syriacplatform.content.library

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class GooglePlayOccasionPurchaseLifecycleTest {
    private val context = GooglePlayOccasionContext(DistributionChannel.SANDBOX,
        "org.syriacplatform.commerce.fixture")
    private fun scope(id: Long = 370) = PaidOccasionInstallationScope(
        OccasionPurchaseBinding(
            CommerceStoreProduct(context.channel, CommerceStore.GOOGLE_PLAY,
                context.storeAppId, "fixture_occasion_$id", StorePurchaseKind.NON_CONSUMABLE),
            "org.syriacplatform.sandbox.occasion.$id", id, "fixture-right-$id"),
        "sha256:" + "a".repeat(64))

    private class FakeGateway : GooglePlayOccasionGateway {
        val commands = mutableListOf<GooglePlayOccasionGatewayCommand>()
        var failNext = false
        override fun submit(command: GooglePlayOccasionGatewayCommand) {
            commands += command
            if (failNext) {
                failNext = false
                error("synthetic submission failure after enqueue")
            }
        }
        fun lastConnect() = assertIs<GooglePlayOccasionGatewayCommand.Connect>(commands.last())
        fun lastQuery() = assertIs<GooglePlayOccasionGatewayCommand.Query>(commands.last())
        fun lastLaunch() = assertIs<GooglePlayOccasionGatewayCommand.Launch>(commands.last())
        fun launchCount() = commands.count { it is GooglePlayOccasionGatewayCommand.Launch }
        fun queryCount() = commands.count { it is GooglePlayOccasionGatewayCommand.Query }
    }

    private inner class Fixture {
        val gateway = FakeGateway()
        val owner = GooglePlayOccasionPurchaseLifecycle(context, scope(), gateway)
        fun connect(): GooglePlayOccasionGatewaySession {
            assertTrue(owner.connect())
            val session = gateway.lastConnect().session
            assertTrue(owner.onConnected(session, context, GooglePlayOccasionResponseCode.OK))
            return session
        }
        fun reply(
            rows: List<GooglePlayOccasionReportedPurchase>? = emptyList(),
            code: GooglePlayOccasionResponseCode = GooglePlayOccasionResponseCode.OK,
            request: GooglePlayOccasionGatewayRequest = gateway.lastQuery().request
        ) {
            assertTrue(owner.onInventoryResult(request, context, code, rows))
        }
        fun readyEmpty(): GooglePlayOccasionGatewaySession {
            val session = connect()
            reply()
            return session
        }
        fun offer() = OccasionPurchaseMetadata(owner.selectedScope.binding, true)
        fun launch(): GooglePlayOccasionGatewayRequest {
            assertTrue(owner.requestPurchase(offer()))
            val command = gateway.lastLaunch()
            assertEquals(owner.selectedScope, command.action.requestedScope)
            return command.request
        }
        fun row(state: GooglePlayOccasionPurchaseState = GooglePlayOccasionPurchaseState.PURCHASED) =
            GooglePlayOccasionReportedPurchase(listOf(owner.selectedScope.binding.product.productId),
                "synthetic-lifecycle-token", state, false)
    }

    @Test
    fun exactFreshInventoryAndOneLaunchAcrossSelections() {
        val f = Fixture()
        val o = f.owner
        assertFalse(o.requestPurchase(f.offer()))
        val session = f.connect()
        assertFalse(o.requestPurchase(f.offer()))
        f.reply()
        assertFalse(o.requestPurchase(f.offer().copy(offeredByCatalog = false)))
        assertFalse(o.requestPurchase(OccasionPurchaseMetadata(scope(379).binding, true)))
        val launch = f.launch()
        assertFalse(o.requestPurchase(f.offer()))
        assertFalse(o.selectScope(scope(379)))
        assertTrue(o.onLaunchResult(launch, context, GooglePlayOccasionResponseCode.OK))
        assertEquals(GooglePlayOccasionObservation.AwaitingPurchaseUpdate, o.lastLaunchObservation)
        assertTrue(o.onPurchaseUpdate(session, context))
        f.reply(listOf(f.row(GooglePlayOccasionPurchaseState.PENDING)))
        assertEquals(GooglePlayOccasionObservation.Pending, o.lastInventoryObservation)
        assertTrue(o.launchGuarded)
        assertFalse(o.confirmHostInteractionEnded(GooglePlayOccasionGatewayRequest(session)))
        assertTrue(o.confirmHostInteractionEnded(launch))
        f.reply(listOf(f.row(GooglePlayOccasionPurchaseState.PENDING)))
        assertFalse(o.launchGuarded)
        assertFalse(o.requestPurchase(f.offer()))
        assertTrue(o.onPurchaseUpdate(session, context))
        f.reply(listOf(f.row()))
        val candidate = assertIs<GooglePlayOccasionObservation.NeedsAuthorityVerification>(
            o.lastInventoryObservation).candidates.single()
        assertEquals(scope(), candidate.requestedScope)
        assertTrue(o.onPurchaseUpdate(session, context))
        f.reply()
        assertFalse(o.requestPurchase(f.offer()))
        assertEquals(1, f.gateway.launchCount())
        println("PLAY LIFECYCLE FRESH OFFER / SINGLE LAUNCH / GLOBAL UPDATE / PENDING REVIEW OK")
    }

    @Test
    fun exactCancellationRequeryAndExplicitRetryOnly() {
        val f = Fixture()
        val session = f.readyEmpty()
        val launch = f.launch()
        assertTrue(f.owner.onPurchaseUpdate(session, context))
        assertEquals(1, f.gateway.queryCount())
        assertTrue(f.owner.onLaunchResult(launch, context, GooglePlayOccasionResponseCode.USER_CANCELED))
        assertEquals(GooglePlayOccasionObservation.Canceled, f.owner.lastLaunchObservation)
        assertTrue(f.owner.launchGuarded)
        f.reply()
        assertFalse(f.owner.launchGuarded)
        assertEquals(1, f.gateway.launchCount())
        val next = f.launch()
        assertFalse(f.owner.onLaunchResult(launch, context, GooglePlayOccasionResponseCode.OK))
        assertTrue(f.owner.onLaunchResult(next, context, GooglePlayOccasionResponseCode.ITEM_UNAVAILABLE))
        f.reply()
        assertFalse(f.owner.launchGuarded)
        assertEquals(2, f.gateway.launchCount())
        println("PLAY LIFECYCLE CANCEL / UNAVAILABLE / FRESH QUERY / EXPLICIT RETRY ONLY OK")
    }

    @Test
    fun alreadyOwnedNeverRelaunchesEvenAfterEmptyOrScopeChanges() {
        val f = Fixture()
        f.readyEmpty()
        val launch = f.launch()
        assertTrue(f.owner.onLaunchResult(launch, context,
            GooglePlayOccasionResponseCode.ITEM_ALREADY_OWNED))
        assertIs<GooglePlayOccasionObservation.QueryRequired>(f.owner.lastLaunchObservation)
        f.reply()
        assertFalse(f.owner.launchGuarded)
        assertFalse(f.owner.requestPurchase(f.offer()))
        assertTrue(f.owner.selectScope(scope(379)))
        f.reply()
        val other = f.launch()
        assertTrue(f.owner.onLaunchResult(other, context, GooglePlayOccasionResponseCode.USER_CANCELED))
        f.reply()
        assertTrue(f.owner.selectScope(scope()))
        f.reply()
        assertFalse(f.owner.requestPurchase(f.offer()))
        assertEquals(2, f.gateway.launchCount())
        println("PLAY LIFECYCLE ALREADY OWNED / REVIEW RETAINED ACROSS SELECTIONS OK")
    }

    @Test
    fun disconnectedLaunchAndLateCallbacksRequireExactHostClosureAndFreshQuery() {
        val f = Fixture()
        val previous = f.readyEmpty()
        val launch = f.launch()
        f.owner.onDisconnected(previous)
        assertTrue(f.owner.launchGuarded)
        assertEquals(GooglePlayOccasionConnectionState.DISCONNECTED, f.owner.connectionState)
        val fresh = f.connect()
        assertFalse(previous === fresh)
        assertFalse(f.owner.onLaunchResult(launch, context, GooglePlayOccasionResponseCode.USER_CANCELED))
        assertFalse(f.owner.onPurchaseUpdate(previous, context))
        f.owner.onDisconnected(previous)
        f.reply()
        assertTrue(f.owner.launchGuarded)
        assertFalse(f.owner.requestPurchase(f.offer()))
        assertTrue(f.owner.confirmHostInteractionEnded(launch))
        f.reply()
        assertFalse(f.owner.launchGuarded)
        assertEquals(1, f.gateway.launchCount())
        println("PLAY LIFECYCLE RECONNECT / STALE SESSION / UNKNOWN LAUNCH GUARD OK")
    }

    @Test
    fun staleQueryWrongTargetCancellationAndContextRefusal() {
        val f = Fixture()
        val session = f.connect()
        val first = f.gateway.lastQuery().request
        assertFalse(f.owner.selectScope(scope().copy(installationKeyFingerprint = "sha256:" + "b".repeat(64))))
        assertTrue(f.owner.selectScope(scope(379)))
        val second = f.gateway.lastQuery().request
        assertFalse(f.owner.onInventoryResult(first, context, GooglePlayOccasionResponseCode.OK, emptyList()))
        assertTrue(f.owner.cancelInventoryWait())
        assertFalse(f.owner.onInventoryResult(second, context, GooglePlayOccasionResponseCode.OK, emptyList()))
        assertFalse(f.owner.requestPurchase(f.offer()))
        assertTrue(f.owner.refreshInventory())
        val third = f.gateway.lastQuery().request
        assertFalse(f.owner.onInventoryResult(GooglePlayOccasionGatewayRequest(session), context,
            GooglePlayOccasionResponseCode.OK, emptyList()))
        assertFalse(f.owner.onInventoryResult(third, context.copy(storeAppId = "org.example.other"),
            GooglePlayOccasionResponseCode.OK, emptyList()))
        assertEquals(GooglePlayOccasionConnectionState.DISCONNECTED, f.owner.connectionState)
        assertFalse(f.owner.requestPurchase(f.offer()))
        f.connect()
        f.reply()
        assertEquals(scope(379), f.owner.selectedScope)
        assertEquals(0, f.gateway.launchCount())
        println("PLAY LIFECYCLE STALE QUERY / TARGET SWITCH / CANCEL WAIT / WRONG CONTEXT OK")
    }

    @Test
    fun repeatedNotificationsCoalesceAndSupersededHintsNeverAuthorizeOrRelaunch() {
        val f = Fixture()
        val session = f.readyEmpty()
        assertTrue(f.owner.onPurchaseUpdate(session, context))
        val old = f.gateway.lastQuery().request
        repeat(4) { assertTrue(f.owner.onPurchaseUpdate(session, context)) }
        assertEquals(2, f.gateway.queryCount())
        f.reply(listOf(f.row()), request = old)
        assertEquals(3, f.gateway.queryCount())
        assertEquals(GooglePlayOccasionObservation.Indeterminate, f.owner.lastInventoryObservation)
        assertFalse(f.owner.onInventoryResult(old, context, GooglePlayOccasionResponseCode.OK, emptyList()))
        f.reply()
        assertFalse(f.owner.requestPurchase(f.offer()))
        assertTrue(f.owner.refreshInventory())
        f.reply(listOf(f.row()))
        assertIs<GooglePlayOccasionObservation.NeedsAuthorityVerification>(f.owner.lastInventoryObservation)
        assertEquals(0, f.gateway.launchCount())
        println("PLAY LIFECYCLE COALESCED UPDATES / STALE SNAPSHOT / CONSERVATIVE REVIEW OK")
    }

    @Test
    fun uncertainSubmitAfterEnqueueNeverAutomaticallyRetries() {
        val f = Fixture()
        f.readyEmpty()
        f.gateway.failNext = true
        assertFalse(f.owner.requestPurchase(f.offer()))
        val launched = f.gateway.commands.filterIsInstance<GooglePlayOccasionGatewayCommand.Launch>().single()
        assertTrue(f.owner.launchGuarded)
        assertEquals(GooglePlayOccasionConnectionState.DISCONNECTED, f.owner.connectionState)
        f.connect()
        f.reply()
        assertTrue(f.owner.launchGuarded)
        assertTrue(f.owner.confirmHostInteractionEnded(launched.request))
        f.reply()
        assertFalse(f.owner.launchGuarded)
        assertEquals(1, f.gateway.launchCount())
        f.gateway.failNext = true
        assertFalse(f.owner.refreshInventory())
        assertEquals(GooglePlayOccasionConnectionState.DISCONNECTED, f.owner.connectionState)
        assertFalse(f.owner.requestPurchase(f.offer()))
        f.gateway.failNext = true
        assertFalse(f.owner.connect())
        assertEquals(GooglePlayOccasionConnectionState.DISCONNECTED, f.owner.connectionState)
        println("PLAY LIFECYCLE ENQUEUE FAILURE / QUERY FAILURE / NEVER AUTOMATIC RETRY OK")
    }

    @Test
    fun postClosureFreshQueryFailureKeepsGuardAndNeedsExplicitRefresh() {
        val f = Fixture()
        val session = f.readyEmpty()
        val launch = f.launch()
        assertTrue(f.owner.onLaunchResult(launch, context, GooglePlayOccasionResponseCode.OK))
        assertTrue(f.owner.onPurchaseUpdate(session, context))
        val preClosure = f.gateway.lastQuery().request
        assertTrue(f.owner.confirmHostInteractionEnded(launch))
        f.reply(request = preClosure)
        assertTrue(f.owner.launchGuarded)
        f.reply(null, GooglePlayOccasionResponseCode.NETWORK_ERROR)
        assertTrue(f.owner.launchGuarded)
        assertEquals(GooglePlayOccasionObservation.Indeterminate, f.owner.lastInventoryObservation)
        assertTrue(f.owner.refreshInventory())
        f.reply()
        assertFalse(f.owner.launchGuarded)
        assertEquals(1, f.gateway.launchCount())
        println("PLAY LIFECYCLE EXACT HOST END / PRE-END QUERY / NETWORK FAILURE / RECOVERY OK")
    }

    @Test
    fun terminalCloseIgnoresLateCallbacksAndRepeatedClose() {
        val f = Fixture()
        val session = f.connect()
        val query = f.gateway.lastQuery().request
        f.owner.close()
        val count = f.gateway.commands.size
        f.owner.close()
        f.owner.onDisconnected(session)
        assertFalse(f.owner.onConnected(session, context, GooglePlayOccasionResponseCode.OK))
        assertFalse(f.owner.onInventoryResult(query, context, GooglePlayOccasionResponseCode.OK, emptyList()))
        assertFalse(f.owner.onPurchaseUpdate(session, context))
        assertFalse(f.owner.connect())
        assertFalse(f.owner.selectScope(scope(379)))
        assertFalse(f.owner.requestPurchase(f.offer()))
        assertEquals(GooglePlayOccasionConnectionState.CLOSED, f.owner.connectionState)
        assertEquals(count, f.gateway.commands.size)
        println("PLAY LIFECYCLE TERMINAL CLOSE / LATE CALLBACKS REFUSED")
    }

    @Test
    fun reviewCapacityFailsClosedWithoutEviction() {
        val f = Fixture()
        f.connect()
        f.reply(listOf(f.row()))
        for (id in 1L..256L) {
            assertTrue(f.owner.selectScope(scope(id)))
            f.reply(listOf(f.row()))
        }
        assertTrue(f.owner.selectScope(scope(1000)))
        f.reply()
        assertFalse(f.owner.requestPurchase(f.offer()))
        assertTrue(f.owner.selectScope(scope()))
        f.reply()
        assertFalse(f.owner.requestPurchase(f.offer()))
        assertEquals(0, f.gateway.launchCount())
        println("PLAY LIFECYCLE BOUNDED REVIEW / NO EVICTION / FAIL CLOSED OK")
    }
}
