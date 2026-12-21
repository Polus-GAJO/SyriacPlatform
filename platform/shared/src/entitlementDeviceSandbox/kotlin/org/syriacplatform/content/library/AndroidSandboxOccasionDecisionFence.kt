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

/**
 * Device diagnostic only: AndroidKeyStore alias frontier, independent of
 * the app-file pair. A marker is not a license or hardware monotonic counter.
 * An ordinary app-file rollback leaves the OS-managed entries intact.
 * Only the trusted coordinator creates markers after authority verification.
 * Prior scopes remain append-only. Explicit new-run retirement diagnostics
 * may delete only exact lower marker aliases created by this instance.
 * No production retention strategy or protection against a compromised OS.
 */
internal class AndroidSandboxOccasionDecisionFence(
    context: Context,
    private val expected: PaidOccasionInstallationScope,
    private val retirementRunId: String? = null
) : OccasionDecisionFence {
    companion object {
        private const val APP = "org.syriacplatform.entitlementsandbox"
        private const val PROVIDER = "AndroidKeyStore"
        private const val MAX_MARKERS = 8
        private val lock = Any() // Single diagnostic app process.
        private val random = SecureRandom()
        private val suffixPattern = Regex("([1-9][0-9]{0,18})\\.([od])")
    }

    init {
        require(context.packageName == APP &&
            (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0 &&
            expected.binding.product.channel == DistributionChannel.SANDBOX &&
            expected.binding.product.storeAppId == APP &&
            (if (retirementRunId == null) expected.binding.occasionId in 900005L..900008L
             else expected.binding.occasionId in 900009L..900012L)) {
            "Independent checkpoint diagnostic scope only."
        }
        if (retirementRunId != null) {
            val id = expected.binding.occasionId
            require(retirementRunId.matches(Regex("[0-9a-f]{32}")) &&
                expected.binding.product.store == CommerceStore.GOOGLE_PLAY &&
                expected.binding.product.kind == StorePurchaseKind.NON_CONSUMABLE &&
                expected.binding.product.productId == "fixture_${retirementRunId}_$id" &&
                expected.binding.packageId == "org.syriac.fixture.r$retirementRunId.$id" &&
                expected.binding.entitlementId == "fixture-$retirementRunId-$id") {
                "Exact new synthetic retirement scope required."
            }
        }
    }

    // Process-local allowlist: never retire any pre-existing key, including
    // a marker from an older process even if it has this exact scope.
    private val createdHere = mutableSetOf<String>()

    private val prefix: String = run {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update("SyriacPlatform/Occasions/AndroidSandboxDecisionFence/v1\n".encodeToByteArray())
        val canonicalScope = occasionEntitlementPayload(
            ScopedPaidOccasionDecision(expected, 1, PaidEntitlementCheck.CONFIRMED_DENIED),
            "0".repeat(64))
        "syriacplatform.sandbox.fence.v1.${entitlementBytesHex(digest.digest(canonicalScope))}."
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
            check(result.size < MAX_MARKERS) { "Checkpoint diagnostic capacity exceeded." }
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

    /** Diagnostics only: verified count (no aliases/secret data printed). */
    fun markerCount(): Int = synchronized(lock) { markers(store()).size }

    override fun publish(statement: AuthenticatedOccasionEntitlement) = synchronized(lock) {
        val decision = statement.decision
        require(decision.scope == expected) { "Checkpoint scope mismatch." }
        val keyStore = store()
        val before = markers(keyStore)
        val prior = floor(before)
        require(prior?.permits(decision) != false) { "Checkpoint rollback or conflict." }
        if (prior?.matches(decision) == true) return@synchronized
        // This limit is diagnostic only. No old marker is deleted to make room.
        check(before.size < MAX_MARKERS) { "Checkpoint diagnostic capacity exhausted." }
        val target = alias(decision)
        check(!keyStore.containsAlias(target)) { "Checkpoint key already exists." }
        KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256, PROVIDER).apply {
            init(KeyGenParameterSpec.Builder(target, KeyProperties.PURPOSE_SIGN)
                .setKeySize(256)
                .setUserAuthenticationRequired(false)
                .build())
        }.generateKey()
        if (retirementRunId != null) createdHere.add(target)
        // Reopen OS service state, enumerate, check usable nonexportable key
        // and exact highest verdict. Never treat a failed operation as absent.
        val fresh = markers(store())
        check(fresh.size == before.size + 1 && fresh.containsAll(before) &&
            floor(fresh)?.matches(decision) == true) {
            "Checkpoint publication not confirmed."
        }
    }

    internal fun retireVerified(statement: AuthenticatedOccasionEntitlement,
                                verifyCurrent: () -> Unit, beforeDelete: () -> Unit) = synchronized(lock) {
        val decision = statement.decision
        require(retirementRunId != null && decision.scope == expected)
        verifyCurrent()
        val initial = markers(store())
        check(floor(initial)?.matches(decision) == true)
        val eligible = initial.filter { marker ->
            marker.sequence < decision.decisionSequence &&
                alias(ScopedPaidOccasionDecision(expected, marker.sequence, marker.check)) in createdHere
        }
        for (marker in eligible) {
            // The injected diagnostic failure runs BEFORE validation/deletion.
            beforeDelete()
            verifyCurrent()
            val keyStore = store()
            val before = markers(keyStore)
            val target = alias(ScopedPaidOccasionDecision(expected, marker.sequence, marker.check))
            check(floor(before)?.matches(decision) == true &&
                marker in before && marker.sequence < decision.decisionSequence &&
                target in createdHere && target != alias(decision))
            keyStore.deleteEntry(target)
            val afterStore = store()
            val after = markers(afterStore)
            check(!afterStore.containsAlias(target) && after.toSet() == (before - marker).toSet() &&
                floor(after)?.matches(decision) == true) { "Retired checkpoint not confirmed." }
            createdHere.remove(target)
            verifyCurrent()
        }
    }
}

/** Explicit opt-in, only for newly created synthetic scopes 900009..900012. */
internal class AndroidSandboxRetiringOccasionDecisionFence(
    context: Context,
    expected: PaidOccasionInstallationScope,
    runId: String,
    private val beforeDelete: () -> Unit = {}
) : OccasionRetiringDecisionFence {
    private val delegate = AndroidSandboxOccasionDecisionFence(context, expected, runId)
    override fun readFloor() = delegate.readFloor()
    override fun publish(statement: AuthenticatedOccasionEntitlement) = delegate.publish(statement)
    fun markerCount() = delegate.markerCount()
    override fun retireSuperseded(statement: AuthenticatedOccasionEntitlement, verifyCurrent: () -> Unit) =
        delegate.retireVerified(statement, verifyCurrent, beforeDelete)
}
