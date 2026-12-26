package org.syriacplatform.content.library

import android.content.Context
import android.content.pm.ApplicationInfo
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey

/** Append-only independent OS-keystore floor for this ONE network fixture.
 * No production claim, alias retirement, key reset or software fallback.
 * Exactly the same marker mechanics as the accepted device diagnostic, with
 * a distinct namespace and a fixed reviewed binding. */
internal class AndroidNetworkOccasionDecisionFence(
    context: Context,
    private val expected: PaidOccasionInstallationScope
) : OccasionDecisionFence {
    companion object {
        private const val PROVIDER = "AndroidKeyStore"
        private const val APP_PREFIX = "syriacplatform.networkfixture.fence.v1."
        private const val MAX_MARKERS = 8
        private val lock = Any()
        private val random = SecureRandom()
        private val suffixPattern = Regex("([1-9][0-9]{0,18})\\.([od])")

        fun hasAnyMarker(): Boolean = synchronized(lock) {
            val aliases = KeyStore.getInstance(PROVIDER).apply { load(null) }.aliases()
            while (aliases.hasMoreElements()) {
                if (aliases.nextElement().startsWith(APP_PREFIX)) return@synchronized true
            }
            false
        }
    }

    init {
        require(context.packageName == OCCASION_COMMERCE_NETWORK_TEST_APP &&
            context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0 &&
            expected.binding == networkFixtureBinding())
        val key = requireNotNull(AndroidOccasionInstallationKeys.openExisting(DistributionChannel.SANDBOX))
        require(AndroidOccasionInstallationProofCrypto.publicKeyFingerprint(key.publicKeySpki()) ==
            expected.installationKeyFingerprint)
    }

    private val prefix: String = run {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update("SyriacPlatform/Occasions/AndroidNetworkFixtureDecisionFence/v1\n".encodeToByteArray())
        val canonicalScope = occasionEntitlementPayload(
            ScopedPaidOccasionDecision(expected, 1, PaidEntitlementCheck.CONFIRMED_DENIED),
            "0".repeat(64))
        "$APP_PREFIX${entitlementBytesHex(digest.digest(canonicalScope))}."
    }

    private data class Marker(val sequence: Long, val check: PaidEntitlementCheck)

    private fun store(): KeyStore = KeyStore.getInstance(PROVIDER).apply { load(null) }

    private fun parse(alias: String): Marker {
        val match = requireNotNull(suffixPattern.matchEntire(alias.removePrefix(prefix))) {
            "Malformed checkpoint alias."
        }
        val sequence = requireNotNull(match.groupValues[1].toLongOrNull()) {
            "Invalid checkpoint sequence."
        }
        val check = when (match.groupValues[2]) {
            "o" -> PaidEntitlementCheck.CONFIRMED_OWNED
            "d" -> PaidEntitlementCheck.CONFIRMED_DENIED
            else -> error("Invalid checkpoint verdict.")
        }
        return Marker(sequence, check)
    }

    private fun alias(decision: ScopedPaidOccasionDecision): String {
        val suffix = when (decision.check) {
            PaidEntitlementCheck.CONFIRMED_OWNED -> "o"
            PaidEntitlementCheck.CONFIRMED_DENIED -> "d"
            else -> error("Non-authoritative checkpoint verdict.")
        }
        return "$prefix${decision.decisionSequence}.$suffix"
    }

    private fun requireUsable(keyStore: KeyStore, alias: String) {
        val key = keyStore.getKey(alias, null)
        check(key is SecretKey && key.algorithm.equals(KeyProperties.KEY_ALGORITHM_HMAC_SHA256, ignoreCase = true) &&
            key.encoded == null) {
            "Expected nonexportable checkpoint key."
        }
        // Check actual Keystore operation, rather than trusting alias presence
        // or swallowing an unavailable/invalidated key. Nothing is exported.
        val challenge = ByteArray(32).also(random::nextBytes)
        val result = Mac.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256).run {
            init(key)
            doFinal(challenge)
        }
        check(result.size == 32)
    }

    private fun markers(keyStore: KeyStore): List<Marker> {
        val result = ArrayList<Marker>()
        val aliases = keyStore.aliases()
        while (aliases.hasMoreElements()) {
            val alias = aliases.nextElement()
            if (!alias.startsWith(prefix)) continue
            check(result.size < MAX_MARKERS) { "Checkpoint fixture capacity exceeded." }
            val marker = parse(alias)
            requireUsable(keyStore, alias)
            check(marker !in result) { "Duplicate checkpoint marker." }
            result.add(marker)
        }
        return result
    }

    private fun floor(markers: List<Marker>): OccasionDecisionFloor? {
        val highest = markers.maxOfOrNull { it.sequence } ?: return null
        return OccasionDecisionFloor(expected, highest,
            markers.filter { it.sequence == highest }.map { it.check }.toSet())
    }

    override fun readFloor(): OccasionDecisionFloor? = synchronized(lock) {
        floor(markers(store()))
    }

    override fun publish(statement: AuthenticatedOccasionEntitlement) = synchronized(lock) {
        val decision = statement.decision
        require(decision.scope == expected) { "Checkpoint scope mismatch." }
        val keyStore = store()
        val before = markers(keyStore)
        val prior = floor(before)
        require(prior?.permits(decision) != false) { "Checkpoint rollback or conflict." }
        if (prior?.matches(decision) == true) return@synchronized
        // This limit is diagnostic only. No old marker is deleted to make room.
        check(before.size < MAX_MARKERS) { "Checkpoint fixture capacity exhausted." }
        val target = alias(decision)
        check(!keyStore.containsAlias(target)) { "Checkpoint key already exists." }
        KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256, PROVIDER).apply {
            init(KeyGenParameterSpec.Builder(target, KeyProperties.PURPOSE_SIGN)
                .setKeySize(256)
                .setUserAuthenticationRequired(false)
                .build())
        }.generateKey()
        // Reopen OS service state, enumerate, check usable nonexportable key
        // and exact highest verdict. Never treat a failed operation as absent.
        val fresh = markers(store())
        check(fresh.size == before.size + 1 && fresh.containsAll(before) &&
            floor(fresh)?.matches(decision) == true) {
            "Checkpoint publication not confirmed."
        }
    }

}
