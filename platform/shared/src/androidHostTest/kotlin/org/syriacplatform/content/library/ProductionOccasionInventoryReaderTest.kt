package org.syriacplatform.content.library

import java.io.IOException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ProductionOccasionInventoryReaderTest {
    private val scope = PaidOccasionInstallationScope(
        OccasionPurchaseBinding(CommerceStoreProduct(DistributionChannel.PRODUCTION, CommerceStore.GOOGLE_PLAY,
            "org.syriacplatform", "occasion_379", StorePurchaseKind.NON_CONSUMABLE),
            "org.syriacplatform.occasion.379", 379, "right-379"), "sha256:" + "a".repeat(64))
    private val ok = GooglePlayOccasionResponseCode.OK
    private val disconnected = GooglePlayOccasionResponseCode.SERVICE_DISCONNECTED
    private val purchased = GooglePlayOccasionPurchaseState.PURCHASED
    private val pending = GooglePlayOccasionPurchaseState.PENDING

    private fun row(token: String = "synthetic-token", ids: List<String> = listOf("occasion_379"),
                    state: GooglePlayOccasionPurchaseState = purchased, ack: Boolean = true) =
        GooglePlayOccasionReportedPurchase(ids, token, state, ack)

    private class Session(
        val onChanged: () -> Unit,
        var code: GooglePlayOccasionResponseCode = GooglePlayOccasionResponseCode.OK,
        var rows: List<GooglePlayOccasionReportedPurchase>? = null
    ) : ProductionPlayInventorySession {
        var connects = 0
        var queries = 0
        var closes = 0
        var failClose = false
        var onConnect: ((GooglePlayOccasionResponseCode) -> Unit, () -> Unit) -> Unit = { callback, _ -> callback(code) }
        var onQuery: ((GooglePlayOccasionResponseCode, List<GooglePlayOccasionReportedPurchase>?) -> Unit) -> Unit =
            { callback -> callback(code, rows) }
        lateinit var disconnect: () -> Unit

        override fun connect(setup: (GooglePlayOccasionResponseCode) -> Unit, disconnected: () -> Unit) {
            connects++
            disconnect = disconnected
            onConnect(setup, disconnected)
        }
        override fun query(result: (GooglePlayOccasionResponseCode, List<GooglePlayOccasionReportedPurchase>?) -> Unit) {
            queries++
            onQuery(result)
        }
        override fun close() { closes++; if (failClose) throw IOException("synthetic close failure") }
    }

    @Test
    fun exactAcknowledgedCandidateOnlyFreshOneShotQueries() = runTest {
        val sessions = mutableListOf<Session>()
        val reader = ProductionOccasionInventoryReader({ true }, ProductionPlayInventoryFactory { changed ->
            Session(changed, rows = listOf(row(), row("unrelated", listOf("other")))).also { sessions += it }
        })
        assertTrue(sessions.isEmpty())
        repeat(2) {
            val candidate = assertNotNull(reader.candidate(scope))
            assertEquals(scope, candidate.requestedScope)
            assertEquals("synthetic-token", candidate.token.forAuthorityTransport())
            assertTrue(candidate.reportedAcknowledged)
            assertEquals("GooglePlayOccasionVerificationCandidate(REDACTED)", candidate.toString())
        }
        assertEquals(2, sessions.size)
        assertTrue(sessions.all { it.connects == 1 && it.queries == 1 && it.closes == 1 })
    }

    @Test
    fun wrongEnvironmentOrChangedLocalIdentityRefusesBeforeOrAfterQuery() = runTest {
        var allowed = false
        val sessions = mutableListOf<Session>()
        val reader = ProductionOccasionInventoryReader({ allowed }, ProductionPlayInventoryFactory { changed ->
            Session(changed, rows = listOf(row())).also { s ->
                sessions += s
                s.onQuery = { result -> allowed = false; result(ok, s.rows) }
            }
        })
        assertNull(reader.candidate(scope))
        allowed = true
        val product = scope.binding.product
        for (wrong in listOf(product.copy(storeAppId = "org.syriacplatform.shhimo"),
            product.copy(channel = DistributionChannel.SANDBOX, storeAppId = "org.syriacplatform.sandbox.commerce"),
            product.copy(store = CommerceStore.APPLE_APP_STORE))) {
            assertNull(reader.candidate(scope.copy(binding = scope.binding.copy(product = wrong))))
        }
        assertTrue(sessions.isEmpty())
        assertNull(reader.candidate(scope))
        assertEquals(1, sessions.single().queries)
        assertEquals(1, sessions.single().closes)
    }

    @Test
    fun noPurchaseOrUnacknowledgedOrAmbiguousOrPendingIsNotOwnershipOrDenial() = runTest {
        val cases = listOf(
            emptyList(), null, listOf(row(ack = false)), listOf(row(state = pending, ack = false)),
            listOf(row(), row("other-pending", state = pending, ack = false)),
            listOf(row(), row("another")), listOf(row(ids = listOf("occasion_379", "other"))),
            listOf(row("bad token")), listOf(row(ids = listOf("other"))),
            listOf(row(), row(ack = false)), List(257) { row() }
        )
        for (rows in cases) {
            lateinit var session: Session
            val reader = ProductionOccasionInventoryReader({ true }, ProductionPlayInventoryFactory { changed ->
                Session(changed, rows = rows).also { session = it }
            })
            assertNull(reader.candidate(scope))
            assertEquals(1, session.closes)
        }
        val duplicate = ProductionOccasionInventoryReader({ true }, ProductionPlayInventoryFactory { changed ->
            Session(changed, rows = listOf(row(), row()))
        })
        assertNotNull(duplicate.candidate(scope)) // same exact opaque row is deduplicated by the contract
    }

    @Test
    fun setupAndQueryErrorsDuplicateCallbacksUpdatesAndDisconnectRefuse() = runTest {
        for (mode in 0..5) {
            lateinit var session: Session
            val reader = ProductionOccasionInventoryReader({ true }, ProductionPlayInventoryFactory { changed ->
                Session(changed, rows = listOf(row())).also { s ->
                    session = s
                    when (mode) {
                        0 -> s.onConnect = { setup, _ -> setup(disconnected) }
                        1 -> s.onQuery = { callback -> callback(disconnected, s.rows) }
                        2 -> s.onConnect = { setup, _ -> setup(ok); setup(ok) }
                        3 -> s.onQuery = { callback -> changed(); callback(ok, s.rows) }
                        4 -> s.onQuery = { callback -> s.disconnect(); callback(ok, s.rows) }
                        5 -> s.onQuery = { callback -> callback(ok, s.rows); callback(ok, s.rows) }
                    }
                }
            })
            assertNull(reader.candidate(scope))
            assertEquals(1, session.closes)
            assertEquals(if (mode == 0 || mode == 2) 0 else 1, session.queries)
        }
    }

    @Test
    fun timeoutCancellationCloseFailureAndLateCallbacksDoNotLeakToNextQuery() = runTest {
        lateinit var late: (GooglePlayOccasionResponseCode, List<GooglePlayOccasionReportedPurchase>?) -> Unit
        val sessions = mutableListOf<Session>()
        val reader = ProductionOccasionInventoryReader({ true }, ProductionPlayInventoryFactory { changed ->
            Session(changed, rows = listOf(row())).also { s ->
                sessions += s
                when (sessions.size) {
                    1, 2 -> s.onQuery = { callback -> late = callback }
                    3 -> s.failClose = true
                }
            }
        })
        assertNull(reader.candidate(scope)) // virtual 20-second timeout
        late(ok, listOf(row()))
        val job = launch(start = CoroutineStart.UNDISPATCHED) { reader.candidate(scope) }
        job.cancelAndJoin()
        late(ok, listOf(row("stale")))
        assertNull(reader.candidate(scope)) // close failure
        assertNotNull(reader.candidate(scope))
        assertEquals(4, sessions.size)
        assertTrue(sessions.all { it.closes == 1 && it.queries == 1 })
    }
}
