package org.syriacplatform.content.library

import java.security.KeyPairGenerator
import java.security.KeyPair
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OccasionProductionCheckoutReadinessTest {
    private val channel = DistributionChannel.PRODUCTION
    private val revision = OccasionPackageRevision("org.syriacplatform.occasion.379", 379, "sha256:" + "b".repeat(64))
    private val target = RemoteOccasionDownloadTarget(channel, 1, revision, "occasion-379", 1, "sha256:" + "c".repeat(64))
    private val binding = OccasionPurchaseBinding(CommerceStoreProduct(channel, CommerceStore.GOOGLE_PLAY,
        "org.syriacplatform", "occasion_379", StorePurchaseKind.NON_CONSUMABLE), revision.packageId, 379, target.entitlementId)
    private val option = "reviewed-buy"
    private val challenge = "d".repeat(64)
    private val nonce = "e".repeat(64)
    private val keyId = "occasion-production-entitlement-v1"
    private val now = 1798010000L
    private fun key() = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
    private fun hash(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes)
    private fun sign(pair: KeyPair, bytes: ByteArray) = Signature.getInstance("SHA256withECDSA").run {
        initSign(pair.private); update(bytes); sign()
    }
    private fun signer(pair: KeyPair): OccasionInstallationKeySigner = object : OccasionInstallationKeySigner {
        override fun publicKeySpki() = pair.public.encoded
        override fun signInstallationProof(message: ByteArray) = sign(pair, message)
    }
    private fun reply(pair: KeyPair, digest: String, issued: Long = now, expires: Long = issued + 30,
                      wrongDomain: Boolean = false): ByteArray {
        val payload = "$digest\n$issued\n$expires".encodeToByteArray()
        val frame = if (wrongDomain) payload else productionCheckoutReadyResponseInput(payload)
        return buildJsonObject {
            put("status", "CHECKOUT_READY")
            put("proof", buildJsonObject {
                put("keyId", keyId)
                put("payload", entitlementBytesHex(payload))
                put("signature", entitlementBytesHex(sign(pair, frame)))
            })
        }.toString().encodeToByteArray()
    }

    @Test
    fun frameMatchesNodeAndRejectsForeignScope() {
        val scope = PaidOccasionInstallationScope(binding, "sha256:" + "a".repeat(64))
        val bytes = productionCheckoutReadyRequestInput(scope, target, option, challenge, nonce)
        assertEquals("b579955cb92ce848f0cf097a463e3691f194cb6b3c797d62e45775f7d5adf437", entitlementBytesHex(hash(bytes)))
        assertFails { productionCheckoutReadyRequestInput(scope, target.copy(entitlementId = "other"), option, challenge, nonce) }
        assertFails { productionCheckoutReadyRequestInput(scope, target.copy(channel = DistributionChannel.SANDBOX), option, challenge, nonce) }
        assertFails { productionCheckoutReadyRequestInput(scope, target, "bad option", challenge, nonce) }
    }

    @Test
    fun proofRequiresExactRequestFreshTimesAndAuthorityDomain() {
        val pair = key()
        val verifier = AndroidEntitlementDecisionSignatureVerifier(mapOf(keyId to pair.public.encoded))
        val digest = "a".repeat(64)
        val good = reply(pair, digest)
        assertTrue(verifyProductionCheckoutReady(good, digest, now, verifier))
        assertTrue(verifyProductionCheckoutReady(good, digest, now + 29, verifier))
        for (time in listOf(now - 1, now + 30, now + 31)) {
            assertFalse(verifyProductionCheckoutReady(good, digest, time, verifier))
        }
        for (bad in listOf(reply(key(), digest), reply(pair, "b".repeat(64)),
            reply(pair, digest, expires = now + 31), reply(pair, digest, wrongDomain = true),
            good.decodeToString().replace("CHECKOUT_READY", "SIGNED_DECISION").encodeToByteArray(),
            good.decodeToString().replace(keyId, "foreign").encodeToByteArray(),
            (good.decodeToString().dropLast(1) + ""","status":"CHECKOUT_READY"}""").encodeToByteArray())) {
            assertFalse(verifyProductionCheckoutReady(bad, digest, now, verifier))
        }
    }

    @Test
    fun freshInstallationProofNeverSurvivesLocalIdentityChange() = runTest {
        val original = signer(key())
        val alternate = signer(key())
        var current = original
        val crypto = AndroidOccasionInstallationProofCrypto
        val scope = PaidOccasionInstallationScope(binding, crypto.publicKeyFingerprint(original.publicKeySpki()))
        val authority = key()
        val verifier = AndroidEntitlementDecisionSignatureVerifier(mapOf(keyId to authority.public.encoded))
        var allowed = true
        var changeKey = false
        var returned = true
        var challenges = 0
        var submits = 0
        val endpoint = object : ProductionCheckoutReadinessEndpoint {
            override suspend fun challenge(body: ByteArray): String {
                challenges++
                val obj = Json.parseToJsonElement(body.decodeToString()) as JsonObject
                assertEquals(setOf("target", "publicKeySpki", "purchaseOptionId", "requestNonce"), obj.keys)
                assertEquals(paidDownloadTargetJson(target), obj["target"])
                assertEquals(JsonPrimitive(option), obj["purchaseOptionId"])
                if (changeKey) current = alternate
                return this@OccasionProductionCheckoutReadinessTest.challenge
            }
            override suspend fun submit(body: ByteArray): ByteArray? {
                submits++
                val obj = Json.parseToJsonElement(body.decodeToString()) as JsonObject
                assertEquals(setOf("target", "publicKeySpki", "purchaseOptionId", "requestNonce", "challenge", "signature"), obj.keys)
                val input = productionCheckoutReadyRequestInput(scope, target, option, challenge, nonce)
                val sig = (obj["signature"] as JsonPrimitive).content
                val signature = ByteArray(sig.length / 2) { i -> sig.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
                assertTrue(crypto.verify(original.publicKeySpki(), input, signature))
                return if (returned) reply(authority, entitlementBytesHex(hash(input))) else null
            }
        }
        val client = SignedProductionCheckoutReadinessClient({ current }, crypto, ::hash, { nonce }, endpoint,
            verifier, { now }, { allowed })
        assertTrue(client.check(scope, target, option))
        assertEquals(1, challenges); assertEquals(1, submits)
        returned = false
        assertFalse(client.check(scope, target, option))
        assertEquals(2, challenges); assertEquals(2, submits)
        allowed = false
        assertFalse(client.check(scope, target, option))
        assertEquals(2, challenges)
        allowed = true; changeKey = true
        assertFalse(client.check(scope, target, option))
        assertEquals(3, challenges); assertEquals(2, submits)
    }
}
