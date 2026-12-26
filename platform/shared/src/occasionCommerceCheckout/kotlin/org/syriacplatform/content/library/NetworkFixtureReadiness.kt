package org.syriacplatform.content.library

import java.security.SecureRandom
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal fun networkFixtureBinding(): OccasionPurchaseBinding = OccasionPurchaseBinding(
    CommerceStoreProduct(DistributionChannel.SANDBOX, CommerceStore.GOOGLE_PLAY,
        OCCASION_COMMERCE_NETWORK_TEST_APP, "fixture_library_990012", StorePurchaseKind.NON_CONSUMABLE),
    "org.syriacplatform.sandbox.library.990012", 990012L, "sandbox-library-990012")

internal fun networkFixtureHex(value: String, min: Int, max: Int): ByteArray {
    require(value.length in min * 2..max * 2 && value.length % 2 == 0 &&
        value.all { it in '0'..'9' || it in 'a'..'f' })
    return ByteArray(value.length / 2) { i -> value.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
}

internal fun networkFixturePayload(scope: PaidOccasionInstallationScope, digest: String, nonce: String): ByteArray {
    require(scope.binding == networkFixtureBinding())
    require(Regex("[a-f0-9]{64}").matches(digest) && Regex("[a-f0-9]{64}").matches(nonce))
    return listOf(OCCASION_COMMERCE_NETWORK_TEST_APP, scope.installationKeyFingerprint, digest, nonce)
        .joinToString("\n").encodeToByteArray()
}

/** Not an entitlement, and never persisted or reused. Request signed by the
 * actual installation and reply independently verified by the authority pin. */
internal class NetworkFixtureReadiness(
    private val host: String,
    private val catalogDigest: String,
    private val authorityKeyId: String,
    private val verifier: EntitlementDecisionSignatureVerifier
) {
    private val random = SecureRandom()
    private val transport = AndroidOccasionCommerceHttps(host)
    suspend fun check(scope: PaidOccasionInstallationScope): Boolean = withContext(Dispatchers.IO) {
        try {
            val key = requireNotNull(AndroidOccasionInstallationKeys.openExisting(DistributionChannel.SANDBOX))
            val spki = key.publicKeySpki()
            require(AndroidOccasionInstallationProofCrypto.publicKeyFingerprint(spki) == scope.installationKeyFingerprint)
            val nonce = entitlementBytesHex(ByteArray(32).also(random::nextBytes))
            val payload = networkFixturePayload(scope, catalogDigest, nonce)
            val signature = key.signInstallationProof(
                "SyriacPlatform/Occasions/FixtureReadyRequest/v1\n".encodeToByteArray() + payload)
            val body = buildJsonObject {
                put("publicKeySpki", entitlementBytesHex(spki))
                put("nonce", nonce)
                put("catalogSha256", catalogDigest)
                put("signature", entitlementBytesHex(signature))
            }.toString().encodeToByteArray()
            val bytes = transport.fixtureReadiness(body) ?: return@withContext false
            verifyNetworkFixtureReady(bytes, payload, authorityKeyId, verifier)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            false
        }
    }
}

internal fun verifyNetworkFixtureReady(bytes: ByteArray, expected: ByteArray, keyId: String,
    verifier: EntitlementDecisionSignatureVerifier): Boolean = try {
    require(bytes.size in 1..8192)
    val raw = bytes.decodeToString(throwOnInvalidSequence = true)
    StrictCatalogJson(raw).validate()
    val obj = Json.parseToJsonElement(raw) as JsonObject
    fun JsonObject.string(name: String): String = (this[name] as JsonPrimitive).also { require(it.isString) }.content
    require(obj.keys == setOf("status", "proof") && obj.string("status") == "FIXTURE_READY")
    val proof = obj["proof"] as JsonObject
    require(proof.keys == setOf("keyId", "payload", "signature") && proof.string("keyId") == keyId)
    val payload = networkFixtureHex(proof.string("payload"), 1, 2048)
    require(payload.contentEquals(expected))
    verifier.verify(keyId, ("SyriacPlatform/Occasions/FixtureReadyResponse/v1\n$keyId\n").encodeToByteArray() + payload,
        networkFixtureHex(proof.string("signature"), 8, 80))
} catch (_: Exception) { false }
