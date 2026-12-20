package org.syriacplatform.content.library

import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OccasionInstallationProofTest {
    private val crypto = AndroidOccasionInstallationProofCrypto

    private fun keyPair(curve: String = "secp256r1"): KeyPair =
        KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec(curve)) }.generateKeyPair()

    private fun sign(pair: KeyPair, bytes: ByteArray): ByteArray =
        Signature.getInstance("SHA256withECDSA").run {
            initSign(pair.private)
            update(bytes)
            sign()
        }

    private fun fingerprint(pair: KeyPair): String =
        "sha256:" + MessageDigest.getInstance("SHA-256").digest(pair.public.encoded)
            .joinToString("") { "%02x".format(it.toInt() and 255) }

    private fun scope(pair: KeyPair) = PaidOccasionInstallationScope(
        OccasionPurchaseBinding(CommerceStoreProduct(DistributionChannel.SANDBOX, CommerceStore.GOOGLE_PLAY,
            "org.syriacplatform.commerce.fixture", "fixture_occasion_370", StorePurchaseKind.NON_CONSUMABLE),
            "org.syriacplatform.sandbox.occasion.370", 370, "fixture-right-370"),
        fingerprint(pair))

    /** Software JCA fixture only; NOT evidence of AndroidKeyStore behavior. */
    private inner class Fixture {
        val authority = keyPair()
        val installed = keyPair()
        val scope = this@OccasionInstallationProofTest.scope(installed)
        val verifier = AndroidEntitlementDecisionSignatureVerifier(mapOf("authority-a" to authority.public.encoded))

        fun statement(seq: Long = 1, denied: Boolean = false, nonce: Char = 'a',
                      expected: PaidOccasionInstallationScope = scope): AuthenticatedOccasionEntitlement {
            val decision = ScopedPaidOccasionDecision(expected, seq, if (denied) PaidEntitlementCheck.CONFIRMED_DENIED
                else PaidEntitlementCheck.CONFIRMED_OWNED)
            val bytes = occasionEntitlementPayload(decision, nonce.toString().repeat(64))
            val sig = sign(authority, ("SyriacPlatform/Occasions/EntitlementDecision/v1\n" +
                expected.binding.product.channel.name + "\nauthority-a\n").encodeToByteArray() + bytes)
            return AuthenticatedOccasionEntitlement.authenticate(expected, "authority-a", bytes, sig, verifier)
        }
    }

    private inner class SoftwareSigner(private val pair: KeyPair) : OccasionInstallationKeySigner {
        val messages = mutableListOf<ByteArray>()
        override fun publicKeySpki(): ByteArray = pair.public.encoded
        override fun signInstallationProof(message: ByteArray): ByteArray {
            messages.add(message.copyOf())
            return sign(pair, message)
        }
    }

    @Test
    fun canonicalFingerprintAndExactProofDomainWithRealSignature() {
        val f = Fixture()
        val statement = f.statement()
        val signer = SoftwareSigner(f.installed)
        assertEquals(91, signer.publicKeySpki().size)
        assertEquals(fingerprint(f.installed), crypto.publicKeyFingerprint(signer.publicKeySpki()))
        val proof = VerifiedOccasionInstallationProof.verify(f.scope, statement, signer, crypto)
        assertTrue(proof.matches(statement))
        assertEquals(statement.decision, proof.decision)
        val challenge = ByteArray(32) { 0x12 }
        val expected = ("SyriacPlatform/Occasions/InstallationProof/v1\n" + "12".repeat(32) +
            "\nSyriacPlatform/Occasions/EntitlementDecision/v1\nSANDBOX\nauthority-a\n")
            .encodeToByteArray() + statement.signedPayload()
        assertContentEquals(expected, occasionInstallationProofInput(statement, challenge))
        assertTrue(crypto.verify(signer.publicKeySpki(), expected, sign(f.installed, expected)))
        assertFalse(canReadScopedInstalledPaidOccasion(f.scope,
            OccasionPackageRevision(f.scope.binding.packageId, 370, "sha256:" + "b".repeat(64)),
            proof.decision, null))
        println("INSTALLATION PROOF CANONICAL FINGERPRINT / REAL SIGNATURE / NO READ AUTHORIZATION OK")
    }

    @Test
    fun copiedStatementOrPublicKeyCannotSubstituteForPrivateKey() {
        val f = Fixture()
        val statement = f.statement()
        val other = keyPair()
        val wrong = SoftwareSigner(other)
        assertFailsWith<IllegalArgumentException> {
            VerifiedOccasionInstallationProof.verify(f.scope, statement, wrong, crypto)
        }
        assertTrue(wrong.messages.isEmpty())
        val pretend = object : OccasionInstallationKeySigner {
            override fun publicKeySpki() = f.installed.public.encoded
            override fun signInstallationProof(message: ByteArray) = sign(other, message)
        }
        assertFailsWith<IllegalArgumentException> {
            VerifiedOccasionInstallationProof.verify(f.scope, statement, pretend, crypto)
        }
        println("INSTALLATION PROOF COPIED LICENSE / PUBLIC KEY / WRONG PRIVATE KEY REFUSED")
    }

    @Test
    fun freshChallengeRefusesPreviouslyCapturedSignatureAndMutatedInput() {
        val f = Fixture()
        val statement = f.statement()
        val honest = SoftwareSigner(f.installed)
        VerifiedOccasionInstallationProof.verify(f.scope, statement, honest, crypto)
        VerifiedOccasionInstallationProof.verify(f.scope, statement, honest, crypto)
        assertEquals(2, honest.messages.size)
        assertFalse(honest.messages[0].contentEquals(honest.messages[1]))
        val captured = sign(f.installed, honest.messages[0])
        val replay = object : OccasionInstallationKeySigner {
            override fun publicKeySpki() = f.installed.public.encoded
            override fun signInstallationProof(message: ByteArray) = captured.copyOf()
        }
        assertFailsWith<IllegalArgumentException> {
            VerifiedOccasionInstallationProof.verify(f.scope, statement, replay, crypto)
        }
        val mutate = object : OccasionInstallationKeySigner {
            override fun publicKeySpki() = f.installed.public.encoded
            override fun signInstallationProof(message: ByteArray): ByteArray {
                message[0] = 0
                return sign(f.installed, message)
            }
        }
        assertFailsWith<IllegalArgumentException> {
            VerifiedOccasionInstallationProof.verify(f.scope, statement, mutate, crypto)
        }
        println("INSTALLATION PROOF FRESH CHALLENGE / REPLAY / MUTATED INPUT REFUSED")
    }

    @Test
    fun missingOrFailedKeyDeniedAndWrongScopeNeverProveAccess() {
        val f = Fixture()
        val statement = f.statement()
        val signer = SoftwareSigner(f.installed)
        assertFailsWith<IllegalArgumentException> {
            VerifiedOccasionInstallationProof.verify(f.scope, statement, null, crypto)
        }
        assertFailsWith<IllegalArgumentException> {
            VerifiedOccasionInstallationProof.verify(f.scope, f.statement(denied = true), signer, crypto)
        }
        val different = f.scope.copy(binding = f.scope.binding.copy(entitlementId = "another-right"))
        assertFailsWith<IllegalArgumentException> {
            VerifiedOccasionInstallationProof.verify(different, statement, signer, crypto)
        }
        assertTrue(signer.messages.isEmpty())
        val failed = object : OccasionInstallationKeySigner {
            override fun publicKeySpki() = f.installed.public.encoded
            override fun signInstallationProof(message: ByteArray): ByteArray = error("Fixture key unavailable.")
        }
        assertFails { VerifiedOccasionInstallationProof.verify(f.scope, statement, failed, crypto) }
        println("INSTALLATION PROOF LOST KEY / SIGNER FAILURE / DENIAL / SCOPE REFUSED")
    }

    @Test
    fun malformedKeyWrongCurveAndMalformedSignatureRejected() {
        val f = Fixture()
        val statement = f.statement()
        val curve = keyPair("secp384r1")
        val bad = f.installed.public.encoded.copyOf().also { it[0] = 0 }
        for (bytes in listOf(curve.public.encoded, bad, f.installed.public.encoded + byteArrayOf(0))) {
            assertFails { crypto.publicKeyFingerprint(bytes) }
            val signer = object : OccasionInstallationKeySigner {
                override fun publicKeySpki() = bytes
                override fun signInstallationProof(message: ByteArray): ByteArray = error("Must not sign.")
            }
            assertFailsWith<IllegalArgumentException> {
                VerifiedOccasionInstallationProof.verify(f.scope, statement, signer, crypto)
            }
        }
        for (sig in listOf(ByteArray(1), ByteArray(81), ByteArray(64))) {
            val signer = object : OccasionInstallationKeySigner {
                override fun publicKeySpki() = f.installed.public.encoded
                override fun signInstallationProof(message: ByteArray) = sig
            }
            assertFailsWith<IllegalArgumentException> {
                VerifiedOccasionInstallationProof.verify(f.scope, statement, signer, crypto)
            }
        }
        println("INSTALLATION PROOF KEY ENCODING / CURVE / SIGNATURE BOUNDS REFUSED")
    }

    @Test
    fun proofMatchesOnlyExactAuthenticStatementNotNewSequenceOrNonce() {
        val f = Fixture()
        val original = f.statement()
        val proof = VerifiedOccasionInstallationProof.verify(f.scope, original, SoftwareSigner(f.installed), crypto)
        assertTrue(proof.matches(original))
        assertFalse(proof.matches(f.statement(seq = 2)))
        assertFalse(proof.matches(f.statement(nonce = 'b')))
        assertFalse(proof.matches(f.statement(denied = true)))
        println("INSTALLATION PROOF EXACT AUTHORITY STATEMENT / SEQUENCE / NONCE OK")
    }
}
