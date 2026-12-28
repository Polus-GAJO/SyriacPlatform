package org.syriacplatform.content.library

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ProductionOccasionCheckoutTest {
    private val channel = DistributionChannel.PRODUCTION
    private val revision = OccasionPackageRevision("org.syriacplatform.occasion.379", 379, "sha256:" + "b".repeat(64))
    private val target = RemoteOccasionDownloadTarget(channel, 1, revision, "occasion-379", 1, "sha256:" + "c".repeat(64))
    private val scope = PaidOccasionInstallationScope(OccasionPurchaseBinding(CommerceStoreProduct(channel,
        CommerceStore.GOOGLE_PLAY, "org.syriacplatform", "occasion_379", StorePurchaseKind.NON_CONSUMABLE),
        revision.packageId, revision.occasionId, target.entitlementId), "sha256:" + "a".repeat(64))
    private val price = OccasionCheckoutPrice("reviewed-buy", "CHF", 4500000L, "CHF 4.50")
    private val quote = OccasionCommerceCheckoutQuote(target, OccasionCheckoutApproval(scope, price))
    private val metadata = OccasionPurchaseMetadata(scope.binding, true)
    private val offer = OccasionCheckoutOffer(scope.binding.product.productId, price, true, true)
    private val empty = GooglePlayOccasionObservation.NoMatchingInventory
    private class Attempts : ProductionCheckoutAttemptStore {
        private val reserved = mutableSetOf<PaidOccasionInstallationScope>()
        var resets = 0
        override fun available(scope: PaidOccasionInstallationScope) = scope !in reserved
        override fun reserve(scope: PaidOccasionInstallationScope) = reserved.add(scope)
        override fun clearAfterEmpty(scope: PaidOccasionInstallationScope): Boolean {
            resets++
            reserved.remove(scope)
            return true
        }
    }
    private fun observe(rows: List<GooglePlayOccasionReportedPurchase>): GooglePlayOccasionObservation {
        val expected = GooglePlayOccasionContext(channel, "org.syriacplatform")
        return GooglePlayOccasionPurchaseContract(expected, scope).observe(
            GooglePlayOccasionObservationSource.INVENTORY_QUERY, expected, GooglePlayOccasionResponseCode.OK, rows)
    }
    private fun purchased(ack: Boolean) = GooglePlayOccasionReportedPurchase(listOf("occasion_379"),
        "synthetic-token", GooglePlayOccasionPurchaseState.PURCHASED, ack)

    @Test
    fun exactFreshPriceAndTargetAndEmptyInventoryRequiredBeforeReserve() {
        val attempts = Attempts()
        fun refuse(q: OccasionCommerceCheckoutQuote = quote, m: OccasionPurchaseMetadata = metadata,
                   access: RemoteOccasionReadAccess = RemoteOccasionReadAccess.UNKNOWN,
                   option: String? = price.optionId, f: OccasionCheckoutOffer? = offer,
                   inventory: GooglePlayOccasionObservation? = empty) {
            assertEquals(OccasionCheckoutLaunchOutcome.REFUSED,
                invokeProductionCheckoutOnce(q, m, access, option, f, inventory, attempts) { error("must not launch") })
            assertTrue(attempts.available(scope))
        }
        refuse(m = metadata.copy(offeredByCatalog = false))
        refuse(access = RemoteOccasionReadAccess.OWNED)
        refuse(access = RemoteOccasionReadAccess.SUSPENDED)
        refuse(q = OccasionCommerceCheckoutQuote(target.copy(entitlementId = "other"), quote.approval))
        refuse(option = null)
        refuse(option = "other-buy")
        refuse(f = offer.copy(price = price.copy(micros = 5000000L)))
        refuse(f = offer.copy(price = price.copy(formattedPrice = "4.50")))
        refuse(f = offer.copy(regularBaseOption = false))
        refuse(f = offer.copy(productId = "other"))
        refuse(inventory = null)
        refuse(inventory = GooglePlayOccasionObservation.Pending)
        refuse(inventory = observe(listOf(purchased(false))))
    }

    @Test
    fun durableAttemptUncertainLaunchAndExplicitEmptyVerification() {
        val attempts = Attempts()
        var calls = 0
        fun launch(block: (String) -> Unit) = invokeProductionCheckoutOnce(quote, metadata,
            RemoteOccasionReadAccess.UNKNOWN, price.optionId, offer, empty, attempts, block)
        assertEquals(OccasionCheckoutLaunchOutcome.LAUNCH_OUTCOME_UNKNOWN, launch {
            assertFalse(attempts.available(scope)); calls++; error("simulated disconnected SDK")
        })
        assertEquals(OccasionCheckoutLaunchOutcome.REFUSED, launch { calls++ })
        assertNull(recoverProductionCheckout(scope, empty, attempts, allowEmptyReset = false))
        assertFalse(attempts.available(scope))
        assertNull(recoverProductionCheckout(scope, null, attempts, allowEmptyReset = true))
        assertNull(recoverProductionCheckout(scope, GooglePlayOccasionObservation.Pending, attempts, allowEmptyReset = true))
        assertEquals(0, attempts.resets)
        assertNull(recoverProductionCheckout(scope, empty, attempts, allowEmptyReset = true))
        assertTrue(attempts.available(scope))
        assertEquals(OccasionCheckoutLaunchOutcome.LAUNCH_INVOCATION_RETURNED, launch {
            assertEquals("0435582dadda5347063e25748d9de4309a247ecf2a134e38077df211bb58b560", it); calls++
        })
        assertEquals(2, calls)
        assertFalse(attempts.available(scope))
    }

    @Test
    fun recoveryAcceptsOnlySinglePurchasedCandidateWithoutGrantingOwnership() {
        val attempts = Attempts()
        assertTrue(attempts.reserve(scope))
        val unack = assertNotNull(recoverProductionCheckout(scope, observe(listOf(purchased(false))), attempts, true))
        assertFalse(unack.reportedAcknowledged)
        assertEquals(scope, unack.requestedScope)
        val ack = assertNotNull(recoverProductionCheckout(scope, observe(listOf(purchased(true))), attempts, true))
        assertTrue(ack.reportedAcknowledged)
        assertNull(recoverProductionCheckout(scope, observe(listOf(purchased(true),
            GooglePlayOccasionReportedPurchase(listOf("occasion_379"), "second-token",
                GooglePlayOccasionPurchaseState.PENDING, false))), attempts, true))
        assertNull(recoverProductionCheckout(scope, observe(listOf(purchased(false),
            GooglePlayOccasionReportedPurchase(listOf("occasion_379"), "second-token",
                GooglePlayOccasionPurchaseState.PURCHASED, false))), attempts, true))
        assertFalse(attempts.available(scope))
        assertEquals(0, attempts.resets)
    }

    @Test
    fun restoreInventoryStillRequiresAcknowledgedButExplicitRecoveryReadsUnacknowledged() = runTest {
        val reader = ProductionOccasionInventoryReader({ true }, ProductionPlayInventoryFactory {
            object : ProductionPlayInventorySession {
                override fun connect(setup: (GooglePlayOccasionResponseCode) -> Unit, disconnected: () -> Unit) {
                    setup(GooglePlayOccasionResponseCode.OK)
                }
                override fun query(result: (GooglePlayOccasionResponseCode, List<GooglePlayOccasionReportedPurchase>?) -> Unit) {
                    result(GooglePlayOccasionResponseCode.OK, listOf(purchased(false)))
                }
                override fun close() {}
            }
        })
        assertNull(reader.candidate(scope))
        val candidate = assertNotNull(recoverProductionCheckout(scope, reader.observe(scope), Attempts(), false))
        assertFalse(candidate.reportedAcknowledged)
        assertEquals(scope, candidate.requestedScope)
    }
}
