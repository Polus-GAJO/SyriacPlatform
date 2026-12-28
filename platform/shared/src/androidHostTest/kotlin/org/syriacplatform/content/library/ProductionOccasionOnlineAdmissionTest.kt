package org.syriacplatform.content.library

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.assertFailsWith

class ProductionOccasionOnlineAdmissionTest {
    private val fingerprint = "sha256:" + "a".repeat(64)

    @Test
    fun localHostRequiresExactProductionAppRecognizedSigningSetAndVersion() {
        val a = "1".repeat(64)
        val b = "2".repeat(64)
        val mutable = mutableSetOf(a, b)
        val versions = mutableSetOf(17L)
        val policy = ProductionOccasionPlayPolicy(123456789L, versions, mutable)
        mutable.clear()
        versions.clear()
        assertTrue(policy.permits("org.syriacplatform", false, true, 17, setOf(a, b)))
        for (wrong in listOf("org.syriacplatform.sandbox.commerce", "org.syriacplatform.shhimo", "org.other"))
            assertFalse(policy.permits(wrong, false, true, 17, setOf(a, b)))
        assertFalse(policy.permits("org.syriacplatform", true, true, 17, setOf(a, b)))
        assertFalse(policy.permits("org.syriacplatform", false, false, 17, setOf(a, b)))
        assertFalse(policy.permits("org.syriacplatform", false, true, 18, setOf(a, b)))
        assertFalse(policy.permits("org.syriacplatform", false, true, 17, setOf(a)))
        assertFalse(policy.permits("org.syriacplatform", false, true, 17, setOf(a, b, "3".repeat(64))))
        assertFailsWith<IllegalArgumentException> { ProductionOccasionPlayPolicy(686953482788L, setOf(17L), setOf(a)) }
        assertFailsWith<IllegalArgumentException> { ProductionOccasionPlayPolicy(123456789L, emptySet(), setOf(a)) }
        assertFailsWith<IllegalArgumentException> { ProductionOccasionPlayPolicy(123456789L, setOf(17L), setOf("bad")) }
    }

    @Test
    fun eachExplicitOnlineActionNeedsFreshAdmissionAndSameInstallation() = runTest {
        var current: String? = fingerprint
        var allowed = true
        var serverAllows = true
        var afterProof = {}
        var calls = 0
        val gate = ProductionOccasionOnlineAdmission(fingerprint, { current }, { allowed }) { expected ->
            assertEquals(fingerprint, expected)
            calls++
            afterProof()
            serverAllows
        }
        // Not called merely by creating an owner/reading a local library.
        assertEquals(0, calls)
        allowed = false
        assertFalse(gate.allow())
        assertEquals(0, calls)
        allowed = true
        current = null
        assertFalse(gate.allow())
        assertEquals(0, calls)
        current = fingerprint
        assertTrue(gate.allow())
        assertTrue(gate.allow())
        assertEquals(2, calls) // no cached authorization or automatic retry
        serverAllows = false
        assertFalse(gate.allow())
        assertEquals(3, calls)
        serverAllows = true
        afterProof = { current = "sha256:" + "b".repeat(64) }
        assertFalse(gate.allow())
        assertEquals(4, calls)
        current = fingerprint
        afterProof = { allowed = false }
        assertFalse(gate.allow())
        assertEquals(5, calls)
    }

    @Test
    fun providerExceptionsRefuseAndCancellationIsPropagated() = runTest {
        val refused = ProductionOccasionOnlineAdmission(fingerprint, { fingerprint }, { true }) { error("synthetic") }
        assertFalse(refused.allow())
        val cancelled = ProductionOccasionOnlineAdmission(fingerprint, { fingerprint }, { true }) {
            throw CancellationException("synthetic")
        }
        assertFailsWith<CancellationException> { cancelled.allow() }
    }
}
