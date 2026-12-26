package org.syriacplatform.content.library

import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

class NetworkFixtureReadinessTest {
    @Test
    fun onlyThePinnedAuthorityCanApproveTheExactFreshRequest() {
        val key = KeyPairGenerator.getInstance("EC").apply {
            initialize(ECGenParameterSpec("secp256r1"))
        }.generateKeyPair()
        val keyId = "authority-a"
        val verifier = AndroidEntitlementDecisionSignatureVerifier(mapOf(keyId to key.public.encoded))
        val scope = PaidOccasionInstallationScope(networkFixtureBinding(), "sha256:" + "a".repeat(64))
        val catalog = "b".repeat(64)
        val nonce = "c".repeat(64)
        val payload = networkFixturePayload(scope, catalog, nonce)
        assertEquals(listOf("org.syriacplatform.sandbox.commerce", scope.installationKeyFingerprint, catalog, nonce)
            .joinToString("\n"), payload.decodeToString())
        val signature = Signature.getInstance("SHA256withECDSA").apply {
            initSign(key.private)
            update("SyriacPlatform/Occasions/FixtureReadyResponse/v1\n$keyId\n".encodeToByteArray() + payload)
        }.sign()
        val wire = buildJsonObject {
            put("status", "FIXTURE_READY")
            put("proof", buildJsonObject {
                put("keyId", keyId)
                put("payload", entitlementBytesHex(payload))
                put("signature", entitlementBytesHex(signature))
            })
        }.toString()
        assertTrue(verifyNetworkFixtureReady(wire.encodeToByteArray(), payload, keyId, verifier))
        assertFalse(verifyNetworkFixtureReady(wire.encodeToByteArray(),
            networkFixturePayload(scope, catalog, "d".repeat(64)), keyId, verifier))
        assertFalse(verifyNetworkFixtureReady(wire.encodeToByteArray(), payload, "another", verifier))
        assertFalse(verifyNetworkFixtureReady(wire.replace(entitlementBytesHex(signature), "00".repeat(64))
            .encodeToByteArray(), payload, keyId, verifier))
        assertFalse(verifyNetworkFixtureReady(wire.replace("\"status\"", "\"status\":\"FIXTURE_READY\",\"status\"")
            .encodeToByteArray(), payload, keyId, verifier))
    }
}
