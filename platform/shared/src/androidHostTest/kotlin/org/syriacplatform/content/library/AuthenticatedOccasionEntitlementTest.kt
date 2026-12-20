package org.syriacplatform.content.library

import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.SecureRandom
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

class AuthenticatedOccasionEntitlementTest {
    private fun keyPair(curve: String = "secp256r1"): KeyPair =
        KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec(curve)) }.generateKeyPair()

    private fun nonce(char: Char) = char.toString().repeat(64)

    private fun scope() = PaidOccasionInstallationScope(
        OccasionPurchaseBinding(
            CommerceStoreProduct(DistributionChannel.SANDBOX, CommerceStore.GOOGLE_PLAY,
                "org.syriacplatform.commerce.fixture", "fixture_occasion_370", StorePurchaseKind.NON_CONSUMABLE),
            "org.syriacplatform.sandbox.occasion.370", 370, "fixture-right-370"),
        "sha256:" + "a".repeat(64)
    )

    private fun decision(seq: Long = 1, denied: Boolean = false, expected: PaidOccasionInstallationScope = scope()) =
        ScopedPaidOccasionDecision(expected, seq, if (denied) PaidEntitlementCheck.CONFIRMED_DENIED
            else PaidEntitlementCheck.CONFIRMED_OWNED)

    // Independent wire fixture, not the implementation's serializer.
    private fun raw(seq: String = "1", check: String = "CONFIRMED_OWNED", n: String = nonce('b')) =
        ("1\nSANDBOX\nGOOGLE_PLAY\norg.syriacplatform.commerce.fixture\nfixture_occasion_370\n" +
            "NON_CONSUMABLE\norg.syriacplatform.sandbox.occasion.370\n370\nfixture-right-370\n" +
            "sha256:" + "a".repeat(64) + "\n" + seq + "\n" + check + "\n" + n).encodeToByteArray()

    private inner class Fixture {
        val authority = keyPair()
        val verifier = AndroidEntitlementDecisionSignatureVerifier(mapOf("authority-a" to authority.public.encoded))

        // Independent framing and real ECDSA signature using ephemeral fixture keys.
        fun sign(bytes: ByteArray, signer: KeyPair = authority, keyId: String = "authority-a",
                 channel: String = "SANDBOX", domain: String = "EntitlementDecision"): ByteArray =
            Signature.getInstance("SHA256withECDSA").run {
                initSign(signer.private)
                update(("SyriacPlatform/Occasions/$domain/v1\n$channel\n$keyId\n").encodeToByteArray())
                update(bytes)
                sign()
            }

        fun authenticate(bytes: ByteArray, signed: ByteArray = sign(bytes),
                         expected: PaidOccasionInstallationScope = scope(),
                         keyId: String = "authority-a") =
            AuthenticatedOccasionEntitlement.authenticate(expected, keyId, bytes, signed, verifier)

        fun accept(request: OccasionEntitlementRequest, bytes: ByteArray,
                   previous: AuthenticatedOccasionEntitlement? = null) =
            request.accept("authority-a", bytes, sign(bytes), verifier, previous)
    }

    @Test
    fun exactCanonicalSignedDecisionAndDefensiveCopies() {
        val f = Fixture()
        val bytes = raw()
        assertContentEquals(bytes, occasionEntitlementPayload(decision(), nonce('b')))
        val sig = f.sign(bytes)
        val auth = f.authenticate(bytes, sig)
        assertEquals(decision(), auth.decision)
        assertEquals(nonce('b'), auth.requestNonce)
        val originalSignature = sig.copyOf()
        bytes.fill(0)
        sig.fill(0)
        auth.signedPayload().fill(0)
        auth.signature().fill(0)
        assertContentEquals(raw(), auth.signedPayload())
        assertContentEquals(originalSignature, auth.signature())
        assertEquals(auth.decision, f.authenticate(auth.signedPayload(), auth.signature()).decision)
        // An authentic statement alone must not create B.1 license evidence.
        assertFalse(canReadScopedInstalledPaidOccasion(scope(),
            OccasionPackageRevision(scope().binding.packageId, 370, "sha256:" + "c".repeat(64)),
            auth.decision, null))
        println("SIGNED ENTITLEMENT EXACT WIRE / AUTHENTIC / NO READ AUTHORIZATION OK")
    }

    @Test
    fun rejectTamperedBytesWrongKeyDomainAndWrongCurve() {
        val f = Fixture()
        val bytes = raw()
        val sig = f.sign(bytes)
        assertFailsWith<IllegalArgumentException> { f.authenticate(raw(seq = "2"), sig) }
        assertFailsWith<IllegalArgumentException> { f.authenticate(bytes, f.sign(bytes, signer = keyPair())) }
        assertFailsWith<IllegalArgumentException> {
            f.authenticate(bytes, f.sign(bytes, keyId = "untrusted"), keyId = "untrusted")
        }
        assertFailsWith<IllegalArgumentException> { f.authenticate(bytes, f.sign(bytes, domain = "RemoteCatalog")) }
        assertFailsWith<IllegalArgumentException> { f.authenticate(bytes, f.sign(bytes, channel = "PRODUCTION")) }
        assertFailsWith<IllegalArgumentException> { f.authenticate(bytes, ByteArray(1)) }
        assertFailsWith<IllegalArgumentException> {
            AndroidEntitlementDecisionSignatureVerifier(mapOf("invalid" to keyPair("secp384r1").public.encoded))
        }
        println("SIGNED ENTITLEMENT TAMPER / PIN / DOMAIN / CURVE REFUSED")
    }

    @Test
    fun refuseSignedScopeChangesEvenWithTrustedSignature() {
        val f = Fixture()
        val valid = raw().decodeToString()
        val altered = listOf(
            valid.replace("SANDBOX", "PRODUCTION"),
            valid.replace("GOOGLE_PLAY", "APPLE_APP_STORE"),
            valid.replace("org.syriacplatform.commerce.fixture", "org.example.other"),
            valid.replace("fixture_occasion_370", "fixture_occasion_379"),
            valid.replace("NON_CONSUMABLE", "SUBSCRIPTION"),
            valid.replace("org.syriacplatform.sandbox.occasion.370", "org.example.other"),
            valid.replace("\n370\n", "\n379\n"),
            valid.replace("fixture-right-370", "fixture-right-379"),
            valid.replace("sha256:" + "a".repeat(64), "sha256:" + "d".repeat(64))
        )
        for (bad in altered) assertFailsWith<IllegalArgumentException> { f.authenticate(bad.encodeToByteArray()) }
        val production = scope().let { it.copy(binding = it.binding.copy(product =
            it.binding.product.copy(channel = DistributionChannel.PRODUCTION))) }
        assertFailsWith<IllegalArgumentException> {
            f.authenticate(raw(), f.sign(raw(), channel = "PRODUCTION"), expected = production)
        }
        println("SIGNED ENTITLEMENT ALL SCOPE BOUNDARIES REFUSED")
    }

    @Test
    fun refuseSignedAmbiguousMalformedAndOversizedPayloads() {
        val f = Fixture()
        val valid = raw().decodeToString()
        val malformed = listOf(
            raw(seq = "01"), raw(seq = "+1"), raw(seq = "0"), raw(seq = "-1"),
            raw(seq = "9223372036854775808"), raw(check = "INDETERMINATE"),
            raw(n = "B".repeat(64)), raw(n = "b".repeat(63)),
            (valid + "\n").encodeToByteArray(), valid.replace("\n", "\r\n").encodeToByteArray(),
            valid.replaceFirst("1\n", "2\n").encodeToByteArray(),
            valid.replace("fixture-right-370", "fixture-right-370\nfixture-right-370").encodeToByteArray()
        )
        for (bad in malformed) assertFailsWith<IllegalArgumentException> { f.authenticate(bad) }
        assertFails { f.authenticate(byteArrayOf(0xC3.toByte(), 0x28)) }
        assertFailsWith<IllegalArgumentException> { f.authenticate(ByteArray(2049), ByteArray(64)) }
        println("SIGNED ENTITLEMENT MALFORMED / NONCANONICAL / BOUNDS REFUSED")
    }

    @Test
    fun requestRequiresExactFreshNonceAndConsumesEveryAttempt() {
        val f = Fixture()
        val first = OccasionEntitlementRequest(scope(), nonce('b'))
        assertEquals(decision(), f.accept(first, raw()).decision)
        assertFailsWith<IllegalArgumentException> { f.accept(first, raw()) }
        val next = OccasionEntitlementRequest(scope(), nonce('c'))
        assertFailsWith<IllegalArgumentException> { f.accept(next, raw()) }
        assertFailsWith<IllegalArgumentException> { f.accept(next, raw(n = nonce('c'))) }
        val cancelled = OccasionEntitlementRequest(scope(), nonce('d'))
        cancelled.cancel()
        assertFailsWith<IllegalArgumentException> { f.accept(cancelled, raw(n = nonce('d'))) }
        val randomNonce = ByteArray(32).also { SecureRandom().nextBytes(it) }
            .joinToString("") { "%02x".format(it.toInt() and 255) }
        assertEquals(decision(), f.accept(OccasionEntitlementRequest(scope(), randomNonce),
            raw(n = randomNonce)).decision)
        println("SIGNED ENTITLEMENT FRESH NONCE / REPLAY / CANCELLATION OK")
    }

    @Test
    fun authenticatedDenialRejectsOlderOrConflictingDecisionAndAllowsFreshRestore() {
        val f = Fixture()
        val owned = f.accept(OccasionEntitlementRequest(scope(), nonce('b')), raw())
        val suspended = f.accept(OccasionEntitlementRequest(scope(), nonce('c')),
            raw(seq = "2", check = "CONFIRMED_DENIED", n = nonce('c')), owned)
        assertEquals(decision(2, denied = true), suspended.decision)
        assertFailsWith<IllegalArgumentException> {
            f.accept(OccasionEntitlementRequest(scope(), nonce('d')), raw(n = nonce('d')), suspended)
        }
        assertFailsWith<IllegalArgumentException> {
            f.accept(OccasionEntitlementRequest(scope(), nonce('e')), raw(seq = "2", n = nonce('e')), suspended)
        }
        val repeat = f.accept(OccasionEntitlementRequest(scope(), nonce('f')),
            raw(seq = "2", check = "CONFIRMED_DENIED", n = nonce('f')), suspended)
        assertEquals(suspended.decision, repeat.decision)
        val restored = f.accept(OccasionEntitlementRequest(scope(), nonce('1')),
            raw(seq = "3", n = nonce('1')), suspended)
        assertEquals(decision(3), restored.decision)
        assertEquals(PaidEntitlementState.SUSPENDED, suspended.decision.state)
        println("SIGNED ENTITLEMENT DENIAL / SEQUENCE / FRESH RESTORE OK")
    }
}
