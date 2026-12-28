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
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OccasionProductionRestoreWireTest {
    private fun hash(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes)
    private fun scope(fingerprint: String = "sha256:" + "a".repeat(64),
        channel: DistributionChannel = DistributionChannel.PRODUCTION,
        appId: String = "org.syriacplatform",
        store: CommerceStore = CommerceStore.GOOGLE_PLAY) = PaidOccasionInstallationScope(
        OccasionPurchaseBinding(CommerceStoreProduct(channel, store, appId, "occasion_379",
            StorePurchaseKind.NON_CONSUMABLE), "org.syriacplatform.occasion.379", 379, "occasion-379"), fingerprint)

    @Test
    fun productionRestoreFrameMatchesServerAndRejectsCrossedEnvironment() {
        val target = scope()
        val challenge = "b".repeat(64)
        val nonce = "c".repeat(64)
        val tokenHash = "d".repeat(64)
        val expected = listOf("SyriacPlatform/Occasions/GooglePlayRestoreRequest/v1",
            "PRODUCTION", "GOOGLE_PLAY", "org.syriacplatform", "occasion_379", "NON_CONSUMABLE",
            "org.syriacplatform.occasion.379", "379", "occasion-379", target.installationKeyFingerprint,
            "RESTORE", challenge, nonce, tokenHash).joinToString("\n").encodeToByteArray()
        assertContentEquals(expected, occasionRestoreProofInput(target, challenge, nonce, tokenHash))
        assertEquals("79171ce0ed3c70a4ee6ea91c7705f75dd9d4560530f9bbf02ecb6011a382ba07",
            entitlementBytesHex(hash(occasionRestoreProofInput(target, challenge, nonce, tokenHash, integrity = true))))
        assertTrue(permitsOccasionRestoreScope(scope(channel = DistributionChannel.SANDBOX,
            appId = "org.syriacplatform.sandbox.commerce")))
        for (wrong in listOf(scope(channel = DistributionChannel.SANDBOX),
            scope(appId = "org.syriacplatform.sandbox.commerce"), scope(appId = "org.syriacplatform.shhimo"),
            scope(store = CommerceStore.APPLE_APP_STORE))) {
            assertFalse(permitsOccasionRestoreScope(wrong))
            assertFailsWith<IllegalArgumentException> { occasionRestoreProofInput(wrong, challenge, nonce, tokenHash) }
        }
    }

    @Test
    fun productionWireRequiresExplicitTransportScopeAndSignsSameChallenge() = runTest {
        val pair = KeyPairGenerator.getInstance("EC").apply {
            initialize(ECGenParameterSpec("secp256r1"))
        }.generateKeyPair()
        val signer = object : OccasionInstallationKeySigner {
            override fun publicKeySpki() = pair.public.encoded
            override fun signInstallationProof(message: ByteArray): ByteArray =
                Signature.getInstance("SHA256withECDSA").run {
                    initSign(pair.private)
                    update(message)
                    sign()
                }
        }
        val crypto = AndroidOccasionInstallationProofCrypto
        val target = scope(crypto.publicKeyFingerprint(pair.public.encoded))
        val token = requireNotNull(GooglePlayOccasionPurchaseToken.parse("synthetic-not-a-real-token"))
        val nonce = "c".repeat(64)
        val request = OccasionAuthorityPurchaseRequest(target, OccasionAuthorityOperation.RECHECK, token, nonce)
        val tokenHash = entitlementBytesHex(hash(token.forAuthorityTransport().encodeToByteArray()))
        val challenge = "b".repeat(64)
        var prepares = 0
        var submits = 0
        val integrity = object : OccasionRestoreIntegrityTokenProvider {
            override suspend fun prepare(): Boolean { prepares++; return true }
            override suspend fun requestToken(requestHash: String): String {
                assertEquals(entitlementBytesHex(hash(occasionRestoreProofInput(target, challenge,
                    nonce, tokenHash, integrity = true))), requestHash)
                return "synthetic-integrity"
            }
        }
        val endpoint = object : OccasionRestoreChallengeTransport {
            override suspend fun challenge(request: OccasionRestoreChallengeRequest): String {
                assertEquals(1, prepares)
                assertEquals("379", request.occasionId)
                assertEquals(entitlementBytesHex(pair.public.encoded), request.publicKeySpki)
                assertEquals(tokenHash, request.tokenHash)
                assertEquals(nonce, request.requestNonce)
                return challenge
            }
            override suspend fun submit(request: OccasionRestoreSignedRequest): OccasionAuthorityWireDecision? {
                submits++
                val signature = ByteArray(request.signature.length / 2) { i ->
                    request.signature.substring(i * 2, i * 2 + 2).toInt(16).toByte()
                }
                assertTrue(crypto.verify(pair.public.encoded,
                    occasionRestoreProofInput(target, challenge, nonce, tokenHash), signature))
                assertEquals("synthetic-integrity", request.integrityToken)
                return null // Never accept an unsigned ownership result.
            }
        }
        val sandbox = SignedOccasionRestoreTransport({ signer }, crypto, ::hash, integrity, endpoint)
        assertFailsWith<IllegalArgumentException> { sandbox.reconcile(request) }
        assertEquals(0, prepares)
        val production = SignedOccasionRestoreTransport({ signer }, crypto, ::hash, integrity, endpoint,
            expectedChannel = DistributionChannel.PRODUCTION)
        assertNull(production.reconcile(request))
        assertEquals(1, prepares)
        assertEquals(1, submits)
    }
}
