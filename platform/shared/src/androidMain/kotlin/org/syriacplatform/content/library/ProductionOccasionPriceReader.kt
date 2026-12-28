package org.syriacplatform.content.library

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/** The independently reviewed Play mapping must agree with the signed catalog's
 * exact paid binding. Prices are NOT pinned: Play supplies currency and price
 * for the current store account/region. No mapping or price from UI input. */
internal class ProductionOccasionPricePolicy(options: Map<OccasionPurchaseBinding, String>) {
    private val reviewed = options.toMap()
    init {
        require(reviewed.size in 1..256)
        require(reviewed.keys.map { it.product.productId }.distinct().size == reviewed.size)
        require(reviewed.all { (binding, option) ->
            binding.product.channel == DistributionChannel.PRODUCTION &&
                binding.product.storeAppId == OCCASION_PRODUCTION_FREE_APP &&
                binding.product.store == CommerceStore.GOOGLE_PLAY &&
                binding.product.kind == StorePurchaseKind.NON_CONSUMABLE &&
                isDistributionIdentifier(option)
        })
    }
    fun optionFor(binding: OccasionPurchaseBinding): String? = reviewed[binding]
}

/** A price observation is intentionally NOT an approval or a purchase token. */
internal data class ProductionPlayPriceReply(
    val productId: String,
    val oneTime: Boolean,
    val regularBaseOption: Boolean,
    val price: OccasionCheckoutPrice
)

internal interface ProductionOccasionPricePort {
    fun supports(binding: OccasionPurchaseBinding): Boolean
    suspend fun read(scope: PaidOccasionInstallationScope): OccasionCheckoutPrice?
}

internal interface ProductionPlayPriceSession {
    fun connect(setup: (GooglePlayOccasionResponseCode) -> Unit, disconnected: () -> Unit)
    fun query(productId: String, result: (GooglePlayOccasionResponseCode, ProductionPlayPriceReply?) -> Unit)
    fun close()
}

internal fun interface ProductionPlayPriceFactory {
    fun open(invalidated: () -> Unit): ProductionPlayPriceSession
}

/** Single fresh, bounded query. Only the exact reviewed regular buy option is
 * returned; no SDK details/token leave the native session. No retries or cache.
 * Update/disconnection, duplicate callbacks and failed close refuse the read. */
internal class ProductionOccasionPriceReader(
    private val policy: ProductionOccasionPricePolicy,
    private val admitted: suspend (PaidOccasionInstallationScope) -> Boolean,
    private val factory: ProductionPlayPriceFactory
) : ProductionOccasionPricePort {
    private val mutex = Mutex()

    override fun supports(binding: OccasionPurchaseBinding): Boolean = policy.optionFor(binding) != null

    override suspend fun read(scope: PaidOccasionInstallationScope): OccasionCheckoutPrice? = mutex.withLock {
        val option = policy.optionFor(scope.binding) ?: return@withLock null
        val productId = scope.binding.product.productId
        val callbackLock = Any()
        var retired = false
        var dirty = false
        val setup = CompletableDeferred<GooglePlayOccasionResponseCode>()
        val response = CompletableDeferred<Pair<GooglePlayOccasionResponseCode, ProductionPlayPriceReply?>>()
        fun invalidated() {
            synchronized(callbackLock) {
                if (!retired) {
                    dirty = true
                    setup.complete(GooglePlayOccasionResponseCode.SERVICE_DISCONNECTED)
                    response.complete(GooglePlayOccasionResponseCode.SERVICE_DISCONNECTED to null)
                }
                Unit
            }
        }
        fun clean() = synchronized(callbackLock) { !dirty }
        var session: ProductionPlayPriceSession? = null
        var closed = true
        val price = try {
            if (!admitted(scope)) return@withLock null
            withTimeoutOrNull(20_000L) {
                val active = factory.open(::invalidated)
                session = active
                if (!clean()) return@withTimeoutOrNull null
                active.connect({ code ->
                    synchronized(callbackLock) {
                        if (!retired && !setup.complete(code)) dirty = true
                        Unit
                    }
                }, ::invalidated)
                if (setup.await() != GooglePlayOccasionResponseCode.OK || !clean() || !admitted(scope) || !clean())
                    return@withTimeoutOrNull null
                active.query(productId) { code, reply ->
                    synchronized(callbackLock) {
                        if (!retired && !response.complete(code to reply)) dirty = true
                        Unit
                    }
                }
                val (code, reply) = response.await()
                if (code != GooglePlayOccasionResponseCode.OK || !clean() || !admitted(scope) || !clean())
                    return@withTimeoutOrNull null
                reply?.takeIf { it.productId == productId && it.oneTime && it.regularBaseOption &&
                    it.price.optionId == option }?.price
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        } finally {
            synchronized(callbackLock) { retired = true }
            try { session?.close() } catch (_: Exception) { closed = false }
            setup.cancel()
            response.cancel()
        }
        if (price == null || !clean() || !closed) return@withLock null
        try { if (admitted(scope)) price else null }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { null }
    }
}

/** Transient display only. It cannot be accepted by launchCheckout. */
internal data class ProductionOccasionDisplayedPrice(
    val target: RemoteOccasionDownloadTarget,
    val price: OccasionCheckoutPrice
)
