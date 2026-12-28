package org.syriacplatform.content.library

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/** The production inventory session exposes only connect, query and close.
 * No purchase launch, acknowledge, consume, account identifiers or callbacks
 * carrying raw purchase rows from the global listener. Single short-lived
 * session per explicit request; no automatic reconnection or token cache. */
internal interface ProductionPlayInventorySession {
    fun connect(setup: (GooglePlayOccasionResponseCode) -> Unit, disconnected: () -> Unit)
    fun query(result: (GooglePlayOccasionResponseCode, List<GooglePlayOccasionReportedPurchase>?) -> Unit)
    fun close()
}

internal fun interface ProductionPlayInventoryFactory {
    fun open(invalidated: () -> Unit): ProductionPlayInventorySession
}

/** Testable production lifecycle. Native caller runs on the main dispatcher.
 * Exact signed-catalog scope and current protected installation supplied by
 * runtime; a store result is ONLY a candidate for authority verification.
 * Ordinary inventory candidates stay acknowledged-only. The explicitly
 * enabled checkout recovery port may use the complete observation for RECHECK. */
internal class ProductionOccasionInventoryReader(
    private val admitted: suspend (PaidOccasionInstallationScope) -> Boolean,
    private val factory: ProductionPlayInventoryFactory
) {
    private val mutex = Mutex()

    private suspend fun allowed(scope: PaidOccasionInstallationScope): Boolean {
        val product = scope.binding.product
        return product.channel == DistributionChannel.PRODUCTION &&
            product.storeAppId == OCCASION_PRODUCTION_FREE_APP &&
            product.store == CommerceStore.GOOGLE_PLAY &&
            product.kind == StorePurchaseKind.NON_CONSUMABLE && admitted(scope)
    }

    suspend fun candidate(scope: PaidOccasionInstallationScope): GooglePlayOccasionVerificationCandidate? =
        (observe(scope) as? GooglePlayOccasionObservation.NeedsAuthorityVerification)
            ?.takeUnless { it.alsoPending }?.candidates?.singleOrNull()?.takeIf { it.reportedAcknowledged }

    // Explicit checkout recovery needs the distinction between empty, pending,
    // unacknowledged and failed inventory. The archive path stays acknowledged-only.
    suspend fun observe(scope: PaidOccasionInstallationScope): GooglePlayOccasionObservation? =
        mutex.withLock {
            val callbackLock = Any()
            var dirty = false
            var retired = false
            val setup = CompletableDeferred<GooglePlayOccasionResponseCode>()
            val reply = CompletableDeferred<Pair<GooglePlayOccasionResponseCode, List<GooglePlayOccasionReportedPurchase>?>>()
            fun invalidated() {
                synchronized(callbackLock) {
                    if (!retired) {
                        dirty = true
                        setup.complete(GooglePlayOccasionResponseCode.SERVICE_DISCONNECTED)
                        reply.complete(GooglePlayOccasionResponseCode.SERVICE_DISCONNECTED to null)
                    }
                    Unit
                }
            }
            fun isDirty() = synchronized(callbackLock) { dirty }
            var session: ProductionPlayInventorySession? = null
            var cleanClose = true
            val candidate = try {
                if (!allowed(scope)) return@withLock null
                withTimeoutOrNull(20_000L) {
                    val active = factory.open(::invalidated)
                    session = active
                    if (isDirty()) return@withTimeoutOrNull null
                    active.connect({ code ->
                        synchronized(callbackLock) {
                            if (!retired && !setup.complete(code)) dirty = true
                            Unit
                        }
                    }, ::invalidated)
                    if (setup.await() != GooglePlayOccasionResponseCode.OK || isDirty() || !allowed(scope) || isDirty())
                        return@withTimeoutOrNull null
                    active.query { code, rows ->
                        synchronized(callbackLock) {
                            if (!retired) {
                                val bounded = try {
                                    if (code == GooglePlayOccasionResponseCode.OK) rows?.takeIf { it.size <= 256 }?.toList() else null
                                } catch (_: Exception) { null }
                                if (!reply.complete(code to bounded)) dirty = true
                            }
                            Unit
                        }
                    }
                    val (code, rows) = reply.await()
                    if (isDirty() || !allowed(scope) || isDirty()) return@withTimeoutOrNull null
                    val expected = GooglePlayOccasionContext(DistributionChannel.PRODUCTION, OCCASION_PRODUCTION_FREE_APP)
                    if (code != GooglePlayOccasionResponseCode.OK || rows == null) return@withTimeoutOrNull null
                    GooglePlayOccasionPurchaseContract(expected, scope).observe(
                        GooglePlayOccasionObservationSource.INVENTORY_QUERY, expected, code, rows)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            } finally {
                // Late native callbacks cannot affect a later query. A failed
                // close is not a usable fresh observation. No SDK retry.
                synchronized(callbackLock) { retired = true }
                try { session?.close() } catch (_: Exception) { cleanClose = false }
                setup.cancel()
                reply.cancel()
            }
            if (candidate == null || isDirty() || !cleanClose) return@withLock null
            try { if (allowed(scope)) candidate else null }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { null }
        }
}
