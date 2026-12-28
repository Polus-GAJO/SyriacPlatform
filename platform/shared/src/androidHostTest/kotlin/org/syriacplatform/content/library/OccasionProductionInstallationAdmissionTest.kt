package org.syriacplatform.content.library

import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OccasionProductionInstallationAdmissionTest {
    private fun hash(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes)
    private val challenge = "b".repeat(64)
    private val nonce = "c".repeat(64)
    private fun signer(): OccasionInstallationKeySigner {
        val pair = KeyPairGenerator.getInstance("EC").apply {
            initialize(ECGenParameterSpec("secp256r1"))
        }.generateKeyPair()
        return object : OccasionInstallationKeySigner {
            override fun publicKeySpki() = pair.public.encoded
            override fun signInstallationProof(message: ByteArray): ByteArray =
                Signature.getInstance("SHA256withECDSA").run {
                    initSign(pair.private)
                    update(message)
                    sign()
                }
        }
    }

    @Test
    fun exactProductionFrameMatchesNode() {
        val fingerprint = "sha256:" + "a".repeat(64)
        val expected = listOf("SyriacPlatform/Occasions/GooglePlayInstallationAdmissionRequest/v1",
            "PRODUCTION", "GOOGLE_PLAY", "org.syriacplatform", fingerprint,
            "ADMIT", challenge, nonce).joinToString("\n").encodeToByteArray()
        assertContentEquals(expected, productionInstallationAdmissionProofInput(fingerprint, challenge, nonce))
        assertEquals("19af0593d875aabe32eb9f0f6af70d4e21404d11e8e8954e35c1b8467a78ab71",
            entitlementBytesHex(hash(productionInstallationAdmissionProofInput(fingerprint, challenge, nonce, integrity = true))))
        assertFailsWith<IllegalArgumentException> {
            productionInstallationAdmissionProofInput("wrong", challenge, nonce)
        }
    }

    @Test
    fun protectedKeyAndAttestationMustBindOneChallenge() = runTest {
        val original = signer()
        val alternate = signer()
        var current: OccasionInstallationKeySigner? = original
        val crypto = AndroidOccasionInstallationProofCrypto
        val publicBytes = original.publicKeySpki()
        val fingerprint = crypto.publicKeyFingerprint(publicBytes)
        val events = mutableListOf<String>()
        var changeKey = false
        var serverAllows = true
        val provider = object : OccasionRestoreIntegrityTokenProvider {
            override suspend fun prepare(): Boolean { events += "prepare"; return true }
            override suspend fun requestToken(requestHash: String): String {
                events += "token"
                assertEquals(entitlementBytesHex(hash(productionInstallationAdmissionProofInput(
                    fingerprint, challenge, nonce, integrity = true))), requestHash)
                if (changeKey) current = alternate
                return "synthetic-integrity"
            }
        }
        val endpoint = object : OccasionInstallationAdmissionEndpoint {
            override suspend fun challenge(request: OccasionInstallationAdmissionChallengeRequest): String {
                events += "challenge"
                assertEquals(entitlementBytesHex(publicBytes), request.publicKeySpki)
                assertEquals(nonce, request.requestNonce)
                return challenge
            }
            override suspend fun submit(request: OccasionInstallationAdmissionSignedRequest): Boolean {
                events += "submit"
                assertEquals("synthetic-integrity", request.integrityToken)
                assertEquals(challenge, request.challenge)
                assertEquals(nonce, request.requestNonce)
                assertEquals(entitlementBytesHex(publicBytes), request.publicKeySpki)
                val signature = ByteArray(request.signature.length / 2) { i ->
                    request.signature.substring(i * 2, i * 2 + 2).toInt(16).toByte()
                }
                assertTrue(crypto.verify(publicBytes, productionInstallationAdmissionProofInput(
                    fingerprint, challenge, nonce), signature))
                return serverAllows
            }
        }
        val client = SignedProductionInstallationAdmissionClient({ current }, crypto, ::hash, { nonce }, provider, endpoint)
        assertFalse(client.admit("sha256:" + "d".repeat(64)))
        assertTrue(events.isEmpty())
        assertTrue(client.admit(fingerprint))
        assertEquals(listOf("prepare", "challenge", "token", "submit"), events)
        events.clear()
        serverAllows = false
        assertFalse(client.admit(fingerprint))
        assertEquals(listOf("prepare", "challenge", "token", "submit"), events)
        events.clear()
        changeKey = true
        assertFalse(client.admit(fingerprint))
        assertEquals(listOf("prepare", "challenge", "token"), events)
        events.clear()
        current = null
        assertFalse(client.admit(fingerprint))
        assertTrue(events.isEmpty())
    }

    @Test
    fun admissionResponseIsExactAndNeverAnEntitlement() {
        assertTrue(parseProductionInstallationAdmission(
            """{"status":"INSTALLATION_ADMITTED","expiresAt":1900}""".encodeToByteArray(), 1000))
        for (body in listOf(
            """{"status":"INSTALLATION_ADMITTED","expiresAt":1000}""",
            """{"status":"INSTALLATION_ADMITTED","expiresAt":1931}""",
            """{"status":"INSTALLATION_ADMITTED","expiresAt":"1900"}""",
            """{"status":"INSTALLATION_ADMITTED","expiresAt":1900,"signedDecision":null}""",
            """{"status":"SIGNED_DECISION","expiresAt":1900}""",
            """{"status":"INSTALLATION_ADMITTED","expiresAt":1900,"expiresAt":1800}"""
        )) assertFalse(parseProductionInstallationAdmission(body.encodeToByteArray(), 1000))
    }
}
