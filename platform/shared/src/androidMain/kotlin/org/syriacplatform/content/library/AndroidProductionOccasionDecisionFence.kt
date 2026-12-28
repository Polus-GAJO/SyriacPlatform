package org.syriacplatform.content.library

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey

private const val PRODUCTION_MARKER_PREFIX = "syriacplatform.occasions.production.fence.v1."
private val productionMarkerLock = Any()

/** Local OS-protected checkpoint keys, separate from the signed record files.
 * The port and marker policy are tested on the host with a fake key store. */
internal interface ProductionDecisionMarkerStore {
    fun aliases(prefix: String): List<String>
    fun requireUsable(alias: String)
    fun create(alias: String)
    fun delete(alias: String)
}

internal fun productionMarkerScopePrefix(scope: PaidOccasionInstallationScope): String {
    require(permitsOccasionRestoreScope(scope) && scope.binding.product.channel == DistributionChannel.PRODUCTION)
    val domain = "SyriacPlatform/Occasions/AndroidProductionDecisionFence/v1\n".encodeToByteArray()
    val canonical = occasionEntitlementPayload(ScopedPaidOccasionDecision(scope, 1, PaidEntitlementCheck.CONFIRMED_DENIED),
        "0".repeat(64))
    return PRODUCTION_MARKER_PREFIX +
        entitlementBytesHex(MessageDigest.getInstance("SHA-256").digest(domain + canonical)) + "."
}

/** Independent floor, not a license. Publish a new non-exportable marker before
 * either signed slot. Retire strictly lower markers ONLY after the coordinator
 * has durably read back both signed slots and the exact frontier. */
internal class ProductionOccasionDecisionMarkerFence(
    private val scope: PaidOccasionInstallationScope,
    private val store: ProductionDecisionMarkerStore,
    private val admitted: () -> Boolean
) : OccasionRetiringDecisionFence {
    private val prefix = productionMarkerScopePrefix(scope)
    private data class Marker(val alias: String, val sequence: Long, val verdict: PaidEntitlementCheck)
    private val suffix = Regex("([1-9][0-9]{0,18})\\.([od])")
    private val capacity = 32

    private fun markers(): Set<Marker> {
        check(admitted()) { "Production installation refused." }
        val aliases = store.aliases(prefix)
        check(aliases.size <= capacity && aliases.toSet().size == aliases.size)
        return aliases.map { name ->
            require(name.startsWith(prefix))
            val parsed = requireNotNull(suffix.matchEntire(name.removePrefix(prefix)))
            val sequence = requireNotNull(parsed.groupValues[1].toLongOrNull())
            val verdict = if (parsed.groupValues[2] == "o") PaidEntitlementCheck.CONFIRMED_OWNED
                else PaidEntitlementCheck.CONFIRMED_DENIED
            store.requireUsable(name)
            Marker(name, sequence, verdict)
        }.toSet()
    }

    private fun floor(markers: Set<Marker>): OccasionDecisionFloor? {
        val sequence = markers.maxOfOrNull { it.sequence } ?: return null
        return OccasionDecisionFloor(scope, sequence, markers.filter { it.sequence == sequence }.map { it.verdict }.toSet())
    }

    override fun readFloor(): OccasionDecisionFloor? = synchronized(productionMarkerLock) { floor(markers()) }

    override fun publish(statement: AuthenticatedOccasionEntitlement) = synchronized(productionMarkerLock) {
        val decision = statement.decision
        require(decision.scope == scope)
        val prior = markers()
        val priorFloor = floor(prior)
        require(priorFloor?.permits(decision) != false)
        if (priorFloor?.matches(decision) == true) return@synchronized
        check(prior.size < capacity) { "Production checkpoint capacity exhausted; revalidation required." }
        val verdict = when (decision.check) {
            PaidEntitlementCheck.CONFIRMED_OWNED -> "o"
            PaidEntitlementCheck.CONFIRMED_DENIED -> "d"
            else -> error("Non-authoritative checkpoint.")
        }
        val marker = Marker(prefix + decision.decisionSequence + "." + verdict, decision.decisionSequence, decision.check)
        store.create(marker.alias)
        val next = markers()
        check(next == prior + marker && floor(next)?.matches(decision) == true) { "Checkpoint not confirmed." }
    }

    override fun retireSuperseded(statement: AuthenticatedOccasionEntitlement, verifyCurrent: () -> Unit) =
        synchronized(productionMarkerLock) {
            val decision = statement.decision
            require(decision.scope == scope)
            verifyCurrent()
            var current = markers()
            check(floor(current)?.matches(decision) == true)
            for (old in current.filter { it.sequence < decision.decisionSequence }.sortedBy { it.sequence }) {
                verifyCurrent()
                check(markers() == current && floor(current)?.matches(decision) == true)
                check(old.sequence < decision.decisionSequence)
                store.delete(old.alias)
                val after = markers()
                check(after == current - old && floor(after)?.matches(decision) == true)
                current = after
                verifyCurrent()
            }
        }
}

/** Only exact scoped production aliases can be used or deleted. No software
 * fallback. The real AndroidKeyStore is not a hardware monotonic counter and
 * cannot defend against compromise/reset of the complete OS security state. */
internal class AndroidProductionDecisionMarkerStore(private val prefix: String) : ProductionDecisionMarkerStore {
    companion object {
        private const val PROVIDER = "AndroidKeyStore"
        private val random = SecureRandom()
        private fun store() = KeyStore.getInstance(PROVIDER).apply { load(null) }

        fun hasAnyProductionMarker(): Boolean = synchronized(productionMarkerLock) {
            val names = store().aliases()
            while (names.hasMoreElements()) if (names.nextElement().startsWith(PRODUCTION_MARKER_PREFIX)) return@synchronized true
            false
        }
    }

    init { require(Regex(Regex.escape(PRODUCTION_MARKER_PREFIX) + "[a-f0-9]{64}\\.").matches(prefix)) }
    private fun requireAlias(alias: String) {
        require(alias.startsWith(prefix) && Regex("[1-9][0-9]{0,18}\\.[od]").matches(alias.removePrefix(prefix)))
    }

    override fun aliases(prefix: String): List<String> {
        require(prefix == this.prefix)
        val names = store().aliases()
        val matches = mutableListOf<String>()
        while (names.hasMoreElements()) {
            val name = names.nextElement()
            if (name.startsWith(prefix)) {
                check(matches.size < 32)
                matches.add(name)
            }
        }
        return matches
    }

    override fun requireUsable(alias: String) {
        requireAlias(alias)
        val key = store().getKey(alias, null)
        check(key is SecretKey && key.encoded == null &&
            key.algorithm.equals(KeyProperties.KEY_ALGORITHM_HMAC_SHA256, ignoreCase = true))
        val challenge = ByteArray(32).also(random::nextBytes)
        check(Mac.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256).run { init(key); doFinal(challenge) }.size == 32)
    }

    override fun create(alias: String) {
        requireAlias(alias)
        check(!store().containsAlias(alias))
        KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256, PROVIDER).apply {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN).setKeySize(256)
                .setUserAuthenticationRequired(false).build())
        }.generateKey()
        requireUsable(alias)
    }

    override fun delete(alias: String) {
        requireUsable(alias)
        store().deleteEntry(alias)
        check(!store().containsAlias(alias))
    }
}

internal fun createProductionOccasionDecisionFence(context: Context, policy: ProductionOccasionPlayPolicy,
                                                   scope: PaidOccasionInstallationScope): OccasionDecisionFence {
    val app = requireNotNull(context.applicationContext)
    val prefix = productionMarkerScopePrefix(scope)
    val allowed = { AndroidProductionInstallationEnrollment.hasPinnedIdentity(app, policy, scope.installationKeyFingerprint) }
    require(allowed())
    return ProductionOccasionDecisionMarkerFence(scope, AndroidProductionDecisionMarkerStore(prefix), allowed)
}
