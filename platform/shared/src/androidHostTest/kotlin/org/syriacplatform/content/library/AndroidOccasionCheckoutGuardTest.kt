package org.syriacplatform.content.library

import kotlin.test.Test
import kotlin.test.assertEquals

class AndroidOccasionCheckoutGuardTest {
    private val scope = PaidOccasionInstallationScope(
        OccasionPurchaseBinding(
            CommerceStoreProduct(DistributionChannel.SANDBOX, CommerceStore.GOOGLE_PLAY,
                OCCASION_COMMERCE_NETWORK_TEST_APP, "fixture_occasion_370", StorePurchaseKind.NON_CONSUMABLE),
            "org.syriacplatform.sandbox.occasion.370", 370L, "fixture-right-370"),
        "sha256:" + "a".repeat(64))
    private val price = OccasionCheckoutPrice("fixture-buy", "CHF", 1000000L, "CHF 1.00")
    private val approval = OccasionCheckoutApproval(scope, price)
    private val metadata = OccasionPurchaseMetadata(scope.binding, true)
    private val offer = OccasionCheckoutOffer(scope.binding.product.productId, price, true, true)
    private class Reservation : OccasionCheckoutReservation {
        var claimed = false
        override fun reserveOneAttempt(): Boolean {
            if (claimed) return false
            claimed = true
            return true
        }
    }

    @Test
    fun internalReleaseHostRequiresExactPackageMarkerAndPlayInstaller() {
        val network = OCCASION_COMMERCE_NETWORK_TEST_APP
        for (pkg in listOf(network, OCCASION_COMMERCE_OFFLINE_APP, "org.syriacplatform.occasions")) {
            for (debug in listOf(false, true)) for (release in listOf(false, true))
                for (play in listOf(false, true)) {
                    assertEquals(pkg == network && (debug || release && play),
                        isNetworkCommerceFixtureHost(pkg, debug, release, play))
                }
        }
    }

    @Test
    fun exactAuthorityCorrelation() {
        // Independently generated using the Node server's scope.mjs.
        assertEquals("7d53589c488696ca6cec9adf3acf252c201f1b7cc368df727b37917cd07d3cc1",
            occasionCheckoutCorrelation(scope))
    }

    @Test
    fun alreadyReservedSurvivesNewLaunchOwner() {
        val reservation = Reservation()
        var calls = 0
        repeat(2) {
            val result = invokeOccasionCheckoutOnce(approval, metadata, RemoteOccasionReadAccess.UNKNOWN,
                GooglePlayOccasionObservation.NoMatchingInventory, offer, reservation) {
                check(reservation.claimed)
                calls++
            }
            assertEquals(if (it == 0) OccasionCheckoutLaunchOutcome.LAUNCH_INVOCATION_RETURNED
                else OccasionCheckoutLaunchOutcome.REFUSED, result)
        }
        assertEquals(1, calls)
    }

    @Test
    fun failedOrUncertainSdkCallNeverReleasesReservation() {
        val reservation = Reservation()
        assertEquals(OccasionCheckoutLaunchOutcome.LAUNCH_OUTCOME_UNKNOWN,
            invokeOccasionCheckoutOnce(approval, metadata, RemoteOccasionReadAccess.UNKNOWN,
                GooglePlayOccasionObservation.NoMatchingInventory, offer, reservation) { error("simulated SDK failure") })
        assertEquals(OccasionCheckoutLaunchOutcome.REFUSED,
            invokeOccasionCheckoutOnce(approval, metadata, RemoteOccasionReadAccess.UNKNOWN,
                GooglePlayOccasionObservation.NoMatchingInventory, offer, reservation) { error("must not launch") })
    }

    @Test
    fun ambiguousInventoryPriceOrCatalogNeverReserves() {
        val reservation = Reservation()
        fun refuse(
            current: OccasionPurchaseMetadata? = metadata,
            access: RemoteOccasionReadAccess = RemoteOccasionReadAccess.UNKNOWN,
            inventory: GooglePlayOccasionObservation = GooglePlayOccasionObservation.NoMatchingInventory,
            actualOffer: OccasionCheckoutOffer? = offer
        ) {
            assertEquals(OccasionCheckoutLaunchOutcome.REFUSED,
                invokeOccasionCheckoutOnce(approval, current, access, inventory, actualOffer, reservation) {
                    error("must not launch")
                })
            assertEquals(false, reservation.claimed)
        }
        refuse(current = null)
        refuse(current = metadata.copy(offeredByCatalog = false))
        refuse(access = RemoteOccasionReadAccess.OWNED)
        refuse(access = RemoteOccasionReadAccess.REVALIDATION_REQUIRED)
        refuse(access = RemoteOccasionReadAccess.SUSPENDED)
        refuse(inventory = GooglePlayOccasionObservation.Pending)
        refuse(inventory = GooglePlayOccasionObservation.Indeterminate)
        refuse(actualOffer = null)
        refuse(actualOffer = offer.copy(productId = "other_product"))
        refuse(actualOffer = offer.copy(oneTime = false))
        refuse(actualOffer = offer.copy(regularBaseOption = false))
        refuse(actualOffer = offer.copy(price = price.copy(micros = 2000000L)))
        refuse(actualOffer = offer.copy(price = price.copy(optionId = "other-option")))
        refuse(actualOffer = offer.copy(price = price.copy(currency = "EUR")))
    }

    @Test
    fun reservationFailureNeverInvokesLaunch() {
        assertEquals(OccasionCheckoutLaunchOutcome.REFUSED,
            invokeOccasionCheckoutOnce(approval, metadata, RemoteOccasionReadAccess.UNKNOWN,
                GooglePlayOccasionObservation.NoMatchingInventory, offer, OccasionCheckoutReservation { error("storage failure") }) {
                error("must not launch")
            })
    }

    @Test
    fun reviewedRulePinsExactOptionCurrencyAndMicros() {
        val rule = OccasionCheckoutRule(scope.binding, price.optionId, price.currency, price.micros)
        assertEquals(true, rule.matches(price))
        assertEquals(false, rule.matches(price.copy(optionId = "wrong-option")))
        assertEquals(false, rule.matches(price.copy(currency = "USD")))
        assertEquals(false, rule.matches(price.copy(micros = 1000001L)))
        // Formatted label is provided afresh by Play; the confirmation guard
        // separately requires the exact label displayed to the user.
        assertEquals(true, rule.matches(price.copy(formattedPrice = "1.00 CHF")))
    }
}
