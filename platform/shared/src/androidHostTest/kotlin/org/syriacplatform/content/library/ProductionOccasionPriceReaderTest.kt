package org.syriacplatform.content.library

import java.io.IOException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ProductionOccasionPriceReaderTest {
    private val scope = PaidOccasionInstallationScope(
        OccasionPurchaseBinding(CommerceStoreProduct(DistributionChannel.PRODUCTION, CommerceStore.GOOGLE_PLAY,
            OCCASION_PRODUCTION_FREE_APP, "occasion_379", StorePurchaseKind.NON_CONSUMABLE),
            "org.syriacplatform.occasion.379", 379, "right-379"), "sha256:" + "a".repeat(64))
    private val policy = ProductionOccasionPricePolicy(mapOf(scope.binding to "reviewed-buy"))
    private val ok = GooglePlayOccasionResponseCode.OK
    private val disconnected = GooglePlayOccasionResponseCode.SERVICE_DISCONNECTED
    private val chf = OccasionCheckoutPrice("reviewed-buy", "CHF", 4_500_000, "CHF 4.50")
    private val eur = OccasionCheckoutPrice("reviewed-buy", "EUR", 3_990_000, "3,99 €")
    private val reply = ProductionPlayPriceReply("occasion_379", true, true, chf)

    private class Session(var reply: ProductionPlayPriceReply?) : ProductionPlayPriceSession {
        var connects = 0
        val products = mutableListOf<String>()
        var closes = 0
        var failClose = false
        var onConnect: ((GooglePlayOccasionResponseCode) -> Unit) -> Unit = { it(GooglePlayOccasionResponseCode.OK) }
        var onQuery: ((GooglePlayOccasionResponseCode, ProductionPlayPriceReply?) -> Unit) -> Unit =
            { it(GooglePlayOccasionResponseCode.OK, reply) }
        lateinit var disconnect: () -> Unit
        override fun connect(setup: (GooglePlayOccasionResponseCode) -> Unit, disconnected: () -> Unit) {
            connects++
            disconnect = disconnected
            onConnect(setup)
        }
        override fun query(productId: String, result: (GooglePlayOccasionResponseCode, ProductionPlayPriceReply?) -> Unit) {
            products += productId
            onQuery(result)
        }
        override fun close() { closes++; if (failClose) throw IOException("synthetic close failure") }
    }

    @Test
    fun localizedCurrentPriceIsNotHardcodedAndEveryReadOpensFreshSession() = runTest {
        val sessions = mutableListOf<Session>()
        val reader = ProductionOccasionPriceReader(policy, { true }, ProductionPlayPriceFactory {
            Session(reply.copy(price = if (sessions.isEmpty()) chf else eur)).also { sessions += it }
        })
        assertTrue(reader.supports(scope.binding))
        assertTrue(sessions.isEmpty())
        assertEquals(chf, reader.read(scope))
        assertEquals(eur, reader.read(scope))
        assertEquals(2, sessions.size)
        assertTrue(sessions.all { it.connects == 1 && it.products == listOf("occasion_379") && it.closes == 1 })
    }

    @Test
    fun exactReviewedBindingCannotBeSubstitutedAndMappingIsCopied() = runTest {
        val product = scope.binding.product
        val wrongBindings = listOf(
            scope.binding.copy(occasionId = 370),
            scope.binding.copy(entitlementId = "other-right"),
            scope.binding.copy(product = product.copy(storeAppId = "org.syriacplatform.sandbox.commerce")),
            scope.binding.copy(product = product.copy(channel = DistributionChannel.SANDBOX)),
            scope.binding.copy(product = product.copy(store = CommerceStore.APPLE_APP_STORE)),
            scope.binding.copy(product = product.copy(productId = "occasion_370"))
        )
        val mapping = mutableMapOf(scope.binding to "reviewed-buy")
        val frozen = ProductionOccasionPricePolicy(mapping)
        mapping.clear()
        var calls = 0
        val reader = ProductionOccasionPriceReader(frozen, { true }, ProductionPlayPriceFactory {
            calls++; Session(reply)
        })
        for (binding in wrongBindings) {
            assertFalse(reader.supports(binding))
            assertNull(reader.read(scope.copy(binding = binding)))
        }
        assertEquals(0, calls)
        assertEquals(chf, reader.read(scope))
        assertFailsWith<IllegalArgumentException> { ProductionOccasionPricePolicy(emptyMap()) }
        assertFailsWith<IllegalArgumentException> {
            ProductionOccasionPricePolicy(mapOf(wrongBindings[2] to "reviewed-buy"))
        }
        assertFailsWith<IllegalArgumentException> {
            ProductionOccasionPricePolicy(mapOf(scope.binding to "reviewed-buy", wrongBindings[0] to "other-buy"))
        }
        assertFailsWith<IllegalArgumentException> { ProductionOccasionPricePolicy(mapOf(scope.binding to "bad option")) }
    }

    @Test
    fun missingWrongOrNonBaseOfferCannotProduceAPrice() = runTest {
        for (bad in listOf(null, reply.copy(productId = "occasion_370"),
            reply.copy(oneTime = false), reply.copy(regularBaseOption = false),
            reply.copy(price = chf.copy(optionId = "other-buy")))) {
            lateinit var session: Session
            val reader = ProductionOccasionPriceReader(policy, { true }, ProductionPlayPriceFactory {
                Session(bad).also { session = it }
            })
            assertNull(reader.read(scope))
            assertEquals(1, session.closes)
        }
        assertFailsWith<IllegalArgumentException> { chf.copy(micros = 0) }
        assertFailsWith<IllegalArgumentException> { chf.copy(currency = "chf") }
        assertFailsWith<IllegalArgumentException> { chf.copy(formattedPrice = "") }
    }

    @Test
    fun setupQueryDuplicateUpdateDisconnectCloseAndAdmissionFailuresAreRefused() = runTest {
        for (mode in 0..8) {
            var admitted = mode != 0
            val sessions = mutableListOf<Session>()
            val reader = ProductionOccasionPriceReader(policy, { admitted }, ProductionPlayPriceFactory { changed ->
                Session(reply).also { s ->
                    sessions += s
                    when (mode) {
                        1 -> s.onConnect = { it(disconnected) }
                        2 -> s.onConnect = { it(ok); it(ok) }
                        3 -> s.onQuery = { it(disconnected, reply) }
                        4 -> s.onQuery = { changed(); it(ok, reply) }
                        5 -> s.onQuery = { s.disconnect(); it(ok, reply) }
                        6 -> s.onQuery = { it(ok, reply); it(ok, reply) }
                        7 -> s.failClose = true
                        8 -> s.onQuery = { admitted = false; it(ok, reply) }
                    }
                }
            })
            assertNull(reader.read(scope))
            assertEquals(if (mode == 0) 0 else 1, sessions.size)
            assertTrue(sessions.all { it.closes == 1 })
        }
    }

    @Test
    fun timeoutCancellationAndLateRepliesNeverReachLaterRead() = runTest {
        lateinit var late: (GooglePlayOccasionResponseCode, ProductionPlayPriceReply?) -> Unit
        val sessions = mutableListOf<Session>()
        val reader = ProductionOccasionPriceReader(policy, { true }, ProductionPlayPriceFactory {
            Session(reply.copy(price = eur)).also { s ->
                sessions += s
                if (sessions.size < 3) s.onQuery = { late = it }
            }
        })
        assertNull(reader.read(scope))
        late(ok, reply)
        val job = launch(start = CoroutineStart.UNDISPATCHED) { reader.read(scope) }
        job.cancelAndJoin()
        late(ok, reply)
        assertEquals(eur, reader.read(scope))
        assertEquals(3, sessions.size)
        assertTrue(sessions.all { it.closes == 1 })
    }
}
