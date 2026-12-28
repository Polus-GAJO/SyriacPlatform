package org.syriacplatform.content.library

import java.io.IOException
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ProductionOccasionLocalProtectionTest {
    private val fingerprint = "sha256:" + "a".repeat(64)
    private val scope = PaidOccasionInstallationScope(
        OccasionPurchaseBinding(CommerceStoreProduct(DistributionChannel.PRODUCTION, CommerceStore.GOOGLE_PLAY,
            "org.syriacplatform", "occasion_379", StorePurchaseKind.NON_CONSUMABLE),
            "org.syriacplatform.occasion.379", 379, "right-379"), fingerprint)

    private class EnrollmentMemory {
        var key: String? = null
        var pin: String? = null
        var pristine = true
        var generated = 0
        var written = 0
        var failOpen = false
        var failWrite = false
        val enrollment = ProductionInstallationEnrollment(
            { if (failOpen) throw IOException("unavailable synthetic key"); key },
            { generated++; ("sha256:" + "a".repeat(64)).also { key = it } },
            { pin },
            { if (failWrite) throw IOException("synthetic failed pin"); written++; check(pin == null); pin = it },
            { pristine })
    }

    @Test
    fun onlyExplicitPristineEnrollmentAndExistingIdentityIsNeverReplaced() {
        val memory = EnrollmentMemory()
        assertNull(memory.enrollment.prepare(false))
        assertEquals(0, memory.generated)
        assertEquals(fingerprint, memory.enrollment.prepare(true))
        assertEquals(fingerprint, memory.enrollment.prepare(false))
        assertEquals(fingerprint, memory.enrollment.prepare(true))
        assertEquals(1, memory.generated)
        assertEquals(1, memory.written)
        memory.key = null
        assertFails { memory.enrollment.prepare(true) }
        memory.key = "sha256:" + "b".repeat(64)
        assertFails { memory.enrollment.prepare(true) }
        memory.key = fingerprint
        memory.failOpen = true
        assertFails { memory.enrollment.prepare(true) }
        assertEquals(1, memory.generated)
    }

    @Test
    fun interruptedOrMissingPinNeverCreatesKeyOverProtectedState() {
        val memory = EnrollmentMemory()
        memory.pristine = false
        assertFails { memory.enrollment.prepare(true) }
        assertEquals(0, memory.generated)
        memory.pristine = true
        memory.failWrite = true
        assertFails { memory.enrollment.prepare(true) }
        assertEquals(1, memory.generated)
        assertNull(memory.enrollment.prepare(false))
        memory.pristine = false
        assertFails { memory.enrollment.prepare(true) }
        memory.pristine = true
        memory.failWrite = false
        // Explicit retry reuses the same proven key; no regeneration.
        assertEquals(fingerprint, memory.enrollment.prepare(true))
        assertEquals(1, memory.generated)
        memory.pin = "corrupt"
        assertFails { memory.enrollment.prepare(true) }
    }

    private val authority by lazy { KeyPairGenerator.getInstance("EC").apply {
        initialize(ECGenParameterSpec("secp256r1"))
    }.generateKeyPair() }

    private fun decision(sequence: Long, owned: Boolean = true,
                         expected: PaidOccasionInstallationScope = scope): AuthenticatedOccasionEntitlement {
        val keyId = "authority-a"
        val scoped = ScopedPaidOccasionDecision(expected, sequence,
            if (owned) PaidEntitlementCheck.CONFIRMED_OWNED else PaidEntitlementCheck.CONFIRMED_DENIED)
        val payload = occasionEntitlementPayload(scoped, "0".repeat(64))
        val sig = Signature.getInstance("SHA256withECDSA").run {
            initSign(authority.private)
            update(("SyriacPlatform/Occasions/EntitlementDecision/v1\n" +
                expected.binding.product.channel.name + "\n" + keyId + "\n").encodeToByteArray() + payload)
            sign()
        }
        return AuthenticatedOccasionEntitlement.authenticate(expected, keyId, payload, sig,
            AndroidEntitlementDecisionSignatureVerifier(mapOf(keyId to authority.public.encoded)))
    }

    private class MemoryMarkers : ProductionDecisionMarkerStore {
        val keys = mutableSetOf<String>()
        val deleted = mutableListOf<String>()
        var failRead = false
        var failCreate = false
        var failDelete = false
        override fun aliases(prefix: String): List<String> {
            if (failRead) throw IOException("synthetic enumeration failure")
            return keys.filter { it.startsWith(prefix) }
        }
        override fun requireUsable(alias: String) { check(alias in keys) }
        override fun create(alias: String) { if (failCreate) return; check(keys.add(alias)) }
        override fun delete(alias: String) {
            if (failDelete) throw IOException("synthetic deletion failure")
            check(keys.remove(alias))
            deleted += alias
        }
    }

    @Test
    fun freshProtectedFrontierRetainsDenialAcrossReopenAndRetiresOnlyLowerScopedKeys() {
        val store = MemoryMarkers()
        val prefix = productionMarkerScopePrefix(scope)
        val unrelated = "unrelated.key"
        val otherScope = scope.copy(installationKeyFingerprint = "sha256:" + "b".repeat(64))
        val other = productionMarkerScopePrefix(otherScope) + "1.o"
        assertTrue(prefix != productionMarkerScopePrefix(otherScope))
        store.keys += listOf(unrelated, other)
        val fence = ProductionOccasionDecisionMarkerFence(scope, store) { true }
        assertNull(fence.readFloor())
        val first = decision(1)
        val denied = decision(2, false)
        fence.publish(first)
        fence.publish(first)
        fence.publish(denied)
        val reopened = ProductionOccasionDecisionMarkerFence(scope, store) { true }
        assertTrue(reopened.readFloor()!!.matches(denied.decision))
        assertFails { reopened.publish(first) }
        assertFails { reopened.publish(decision(2)) }
        assertFails { reopened.publish(decision(3, expected = otherScope)) }
        assertFails { reopened.retireSuperseded(denied) { error("signed pair not committed") } }
        assertTrue(store.deleted.isEmpty())
        var verified = 0
        reopened.retireSuperseded(denied) {
            verified++
            check(reopened.readFloor()?.matches(denied.decision) == true)
        }
        assertTrue(verified >= 3)
        assertEquals(listOf(prefix + "1.o"), store.deleted)
        assertEquals(setOf(prefix + "2.d", unrelated, other), store.keys)
    }

    @Test
    fun malformedConflictAndReadWriteFailuresRefuseWithoutErasingFrontier() {
        val store = MemoryMarkers()
        var admitted = true
        val fence = ProductionOccasionDecisionMarkerFence(scope, store) { admitted }
        val prefix = productionMarkerScopePrefix(scope)
        val first = decision(1)
        fence.publish(first)
        val denied = decision(2, false)
        store.failCreate = true
        assertFails { fence.publish(denied) }
        assertTrue(fence.readFloor()!!.matches(first.decision))
        store.failCreate = false
        fence.publish(denied)
        store.failDelete = true
        assertFails { fence.retireSuperseded(denied) {} }
        assertTrue(fence.readFloor()!!.matches(denied.decision))
        store.failDelete = false
        store.keys += prefix + "2.o"
        assertEquals(2, fence.readFloor()!!.verdicts.size)
        assertFails { fence.retireSuperseded(denied) {} }
        store.keys += prefix + "bad"
        assertFails { fence.readFloor() }
        store.keys.remove(prefix + "bad")
        store.failRead = true
        assertFails { fence.readFloor() }
        store.failRead = false
        admitted = false
        assertFails { fence.readFloor() }
        assertTrue(store.deleted.isEmpty())
    }
}
