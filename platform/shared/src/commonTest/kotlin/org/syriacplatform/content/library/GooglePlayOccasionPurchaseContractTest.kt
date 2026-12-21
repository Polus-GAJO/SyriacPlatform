package org.syriacplatform.content.library

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GooglePlayOccasionPurchaseContractTest {
    private val context = GooglePlayOccasionContext(DistributionChannel.SANDBOX,
        "org.syriacplatform.commerce.fixture")
    private val product = CommerceStoreProduct(context.channel, CommerceStore.GOOGLE_PLAY,
        context.storeAppId, "fixture_occasion_370", StorePurchaseKind.NON_CONSUMABLE)
    private val binding = OccasionPurchaseBinding(product, "org.syriacplatform.sandbox.occasion.370",
        370, "fixture-right-370")
    private val scope = PaidOccasionInstallationScope(binding, "sha256:" + "a".repeat(64))
    private val contract = GooglePlayOccasionPurchaseContract(context, scope)

    private fun row(
        token: String = "synthetic-token-a",
        state: GooglePlayOccasionPurchaseState = GooglePlayOccasionPurchaseState.PURCHASED,
        acknowledged: Boolean = false,
        ids: List<String> = listOf(product.productId)
    ) = GooglePlayOccasionReportedPurchase(ids, token, state, acknowledged)

    private fun observe(
        rows: List<GooglePlayOccasionReportedPurchase>?,
        source: GooglePlayOccasionObservationSource = GooglePlayOccasionObservationSource.PURCHASE_UPDATE,
        code: GooglePlayOccasionResponseCode = GooglePlayOccasionResponseCode.OK,
        reportedContext: GooglePlayOccasionContext = context
    ) = contract.observe(source, reportedContext, code, rows)

    @Test
    fun exactCurrentOfferAndRestoreQueryNotRepurchase() {
        val offer = OccasionPurchaseMetadata(binding, true)
        val launch = assertNotNull(contract.purchaseAction(offer))
        assertEquals(scope, launch.requestedScope)
        assertNull(contract.purchaseAction(null))
        assertNull(contract.purchaseAction(offer.copy(offeredByCatalog = false)))
        val wrong = listOf(
            binding.copy(product = product.copy(store = CommerceStore.APPLE_APP_STORE)),
            binding.copy(product = product.copy(channel = DistributionChannel.PRODUCTION)),
            binding.copy(product = product.copy(storeAppId = "org.example.other")),
            binding.copy(product = product.copy(productId = "fixture_occasion_379")),
            binding.copy(packageId = "org.example.other"),
            binding.copy(occasionId = 379),
            binding.copy(entitlementId = "another-right")
        )
        for (other in wrong) assertNull(contract.purchaseAction(OccasionPurchaseMetadata(other, true)))
        for (other in wrong.take(3)) {
            assertFailsWith<IllegalArgumentException> {
                GooglePlayOccasionPurchaseContract(context, scope.copy(binding = other))
            }
        }
        assertEquals(scope, contract.restoreAction().requestedScope)
        // A retained withdrawn binding may still be restored without offering it for sale.
        assertNull(contract.purchaseAction(offer.copy(offeredByCatalog = false)))
        assertIs<GooglePlayOccasionStoreAction.QueryOneTimePurchases>(contract.restoreAction())
        println("PLAY CONTRACT EXACT OFFER / WITHDRAWN RESTORE QUERY / NO REPURCHASE OK")
    }

    @Test
    fun launchSuccessIsNotPurchaseAndAlreadyOwnedRequestsInventory() {
        assertEquals(GooglePlayOccasionObservation.AwaitingPurchaseUpdate,
            contract.launchResult(context, GooglePlayOccasionResponseCode.OK))
        assertEquals(GooglePlayOccasionObservation.Canceled,
            contract.launchResult(context, GooglePlayOccasionResponseCode.USER_CANCELED))
        assertEquals(GooglePlayOccasionObservation.Unavailable,
            contract.launchResult(context, GooglePlayOccasionResponseCode.ITEM_UNAVAILABLE))
        assertEquals(contract.restoreAction(), assertIs<GooglePlayOccasionObservation.QueryRequired>(
            contract.launchResult(context, GooglePlayOccasionResponseCode.ITEM_ALREADY_OWNED)).action)
        assertEquals(contract.restoreAction(), assertIs<GooglePlayOccasionObservation.QueryRequired>(
            observe(null, code = GooglePlayOccasionResponseCode.ITEM_ALREADY_OWNED)).action)
        assertEquals(GooglePlayOccasionObservation.Indeterminate,
            observe(null, GooglePlayOccasionObservationSource.INVENTORY_QUERY,
                GooglePlayOccasionResponseCode.ITEM_ALREADY_OWNED))
        println("PLAY CONTRACT LAUNCH ONLY / ALREADY OWNED REQUERY / CANCEL OK")
    }

    @Test
    fun pendingThenPurchasedAndAcknowledgmentHintRemainUnverified() {
        assertEquals(GooglePlayOccasionObservation.Pending,
            observe(listOf(row(state = GooglePlayOccasionPurchaseState.PENDING))))
        assertEquals(GooglePlayOccasionObservation.Indeterminate,
            observe(listOf(row(state = GooglePlayOccasionPurchaseState.PENDING, acknowledged = true))))
        val ready = assertIs<GooglePlayOccasionObservation.NeedsAuthorityVerification>(
            observe(listOf(row())))
        val candidate = ready.candidates.single()
        assertEquals(scope, candidate.requestedScope)
        assertTrue(candidate.token.forAuthorityTransport() == "synthetic-token-a")
        assertFalse(candidate.reportedAcknowledged)
        assertFalse(ready.alsoPending)
        assertTrue(assertIs<GooglePlayOccasionObservation.NeedsAuthorityVerification>(
            observe(listOf(row(acknowledged = true)))).candidates.single().reportedAcknowledged)
        val mixed = assertIs<GooglePlayOccasionObservation.NeedsAuthorityVerification>(observe(listOf(
            row(), row("synthetic-token-b", GooglePlayOccasionPurchaseState.PENDING))))
        assertTrue(mixed.alsoPending)
        assertEquals(1, mixed.candidates.size)
        println("PLAY CONTRACT PENDING / PURCHASED CANDIDATE / ACK HINT NOT OWNERSHIP OK")
    }

    @Test
    fun inventoryFiltersUnrelatedProductsAndNewInstallationMustReverify() {
        val source = GooglePlayOccasionObservationSource.INVENTORY_QUERY
        val other = row("synthetic-token-b", ids = listOf("fixture_occasion_379"))
        assertEquals(GooglePlayOccasionObservation.NoMatchingInventory, observe(emptyList(), source))
        assertEquals(GooglePlayOccasionObservation.NoMatchingInventory, observe(listOf(other), source))
        assertEquals(GooglePlayOccasionObservation.Indeterminate, observe(emptyList()))
        assertEquals(GooglePlayOccasionObservation.Indeterminate, observe(null, source))
        val first = assertIs<GooglePlayOccasionObservation.NeedsAuthorityVerification>(
            observe(listOf(other, row(), row()), source)).candidates.single()
        assertEquals(scope, first.requestedScope)
        val newScope = scope.copy(installationKeyFingerprint = "sha256:" + "b".repeat(64))
        val newDevice = GooglePlayOccasionPurchaseContract(context, newScope)
        assertEquals(newScope, newDevice.restoreAction().requestedScope)
        val restored = assertIs<GooglePlayOccasionObservation.NeedsAuthorityVerification>(
            newDevice.observe(source, context, GooglePlayOccasionResponseCode.OK, listOf(row())))
            .candidates.single()
        assertEquals(newScope, restored.requestedScope)
        assertTrue(first.token == restored.token)
        println("PLAY CONTRACT INVENTORY ABSENCE / OTHER PRODUCT / NEW INSTALLATION REVERIFY OK")
    }

    @Test
    fun failedQueriesAndLateStoreFailuresNeverUsePurchaseRows() {
        val reported = listOf(row(acknowledged = true))
        for (code in GooglePlayOccasionResponseCode.entries.filter { it != GooglePlayOccasionResponseCode.OK }) {
            assertEquals(GooglePlayOccasionObservation.Indeterminate,
                observe(reported, GooglePlayOccasionObservationSource.INVENTORY_QUERY, code))
            val update = observe(reported, code = code)
            assertFalse(update is GooglePlayOccasionObservation.NeedsAuthorityVerification)
        }
        for (code in listOf(GooglePlayOccasionResponseCode.NETWORK_ERROR,
            GooglePlayOccasionResponseCode.SERVICE_DISCONNECTED, GooglePlayOccasionResponseCode.OTHER_ERROR)) {
            assertEquals(GooglePlayOccasionObservation.Indeterminate, contract.launchResult(context, code))
            assertEquals(GooglePlayOccasionObservation.Indeterminate, observe(reported, code = code))
        }
        val wrongContexts = listOf(context.copy(channel = DistributionChannel.PRODUCTION),
            context.copy(storeAppId = "org.example.other"))
        for (wrong in wrongContexts) {
            assertEquals(GooglePlayOccasionObservation.Indeterminate, observe(reported, reportedContext = wrong))
            assertEquals(GooglePlayOccasionObservation.Indeterminate,
                contract.launchResult(wrong, GooglePlayOccasionResponseCode.OK))
        }
        println("PLAY CONTRACT NETWORK / FAILED QUERY / WRONG CONTEXT REFUSED")
    }

    @Test
    fun exactDuplicatesDeduplicatedButAmbiguousTokensAndMultiItemRowsRefused() {
        val two = assertIs<GooglePlayOccasionObservation.NeedsAuthorityVerification>(
            observe(listOf(row(), row(), row("synthetic-token-b")))).candidates
        assertEquals(2, two.size)
        assertTrue(two[0].token != two[1].token)
        for (conflict in listOf(
            row(state = GooglePlayOccasionPurchaseState.PENDING),
            row(acknowledged = true),
            row(ids = listOf("fixture_occasion_379"))
        )) {
            assertEquals(GooglePlayOccasionObservation.Indeterminate, observe(listOf(row(), conflict)))
        }
        assertEquals(GooglePlayOccasionObservation.Indeterminate,
            observe(listOf(row(ids = listOf(product.productId, "fixture_occasion_379")))))
        assertEquals(GooglePlayOccasionObservation.Indeterminate,
            observe(listOf(row(ids = listOf(product.productId, product.productId)))))
        assertEquals(GooglePlayOccasionObservation.Indeterminate,
            observe(listOf(row(), row("synthetic-token-b", GooglePlayOccasionPurchaseState.UNSPECIFIED))))
        println("PLAY CONTRACT DUPLICATE / MULTIPLE CANDIDATES / TOKEN CONFLICT REFUSED")
    }

    @Test
    fun boundedOpaqueTokensAndDefensiveCopiesWithoutTokenLogging() {
        for (bad in listOf("", " leading", "trailing ", "bad\nvalue", "x".repeat(4097))) {
            assertEquals(GooglePlayOccasionObservation.Indeterminate, observe(listOf(row(bad))))
        }
        for (bad in listOf(emptyList(), listOf("../bad"), List(17) { "fixture_$it" })) {
            assertEquals(GooglePlayOccasionObservation.Indeterminate, observe(listOf(row(ids = bad))))
        }
        assertEquals(GooglePlayOccasionObservation.Indeterminate,
            observe(List(257) { row("synthetic-token-$it") }))
        val mutable = mutableListOf(product.productId)
        val reported = row("SecretSyntheticFixtureToken+/_=", ids = mutable)
        mutable[0] = "fixture_occasion_379"
        val result = assertIs<GooglePlayOccasionObservation.NeedsAuthorityVerification>(observe(listOf(reported)))
        val candidate = result.candidates.single()
        assertTrue(candidate.token.forAuthorityTransport() == "SecretSyntheticFixtureToken+/_=")
        for (safe in listOf(reported.toString(), result.toString(), candidate.toString(), candidate.token.toString()))
            assertFalse(safe.contains("SecretSyntheticFixtureToken"))
        // Returned lists are copies, so mutations cannot change the retained report/result.
        (result.candidates as? MutableList<GooglePlayOccasionVerificationCandidate>)?.let { copy ->
            // Kotlin may use an immutable singleton List implementation; never rely on mutability.
            runCatching { copy.clear() }
        }
        assertEquals(1, result.candidates.size)
        println("PLAY CONTRACT BOUNDED INPUT / OPAQUE TOKEN / REDACTED COPIES OK")
    }
}
