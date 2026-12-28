package org.syriacplatform.content.library

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private const val READY_KEY = "occasion-production-entitlement-v1"
private const val READY_REQUEST = "SyriacPlatform/Occasions/ProductionCheckoutReadyRequest/v1"
private const val READY_RESPONSE = "SyriacPlatform/Occasions/ProductionCheckoutReadyResponse/v1"
private fun readyId(s: String) = Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,127}").matches(s) && ".." !in s

internal fun productionCheckoutReadyRequestInput(
    scope: PaidOccasionInstallationScope, target: RemoteOccasionDownloadTarget,
    purchaseOptionId: String, challenge: String, nonce: String
): ByteArray {
    val binding = scope.binding
    val product = binding.product
    require(product.channel == DistributionChannel.PRODUCTION && target.channel == product.channel &&
        product.store == CommerceStore.GOOGLE_PLAY && product.kind == StorePurchaseKind.NON_CONSUMABLE &&
        product.storeAppId == "org.syriacplatform" &&
        binding.packageId == target.revision.packageId && binding.occasionId == target.revision.occasionId &&
        binding.entitlementId == target.entitlementId && binding.occasionId > 0 &&
        target.catalogSequence > 0 && target.releaseNumber > 0 &&
        isTraceableRevision(target.revision.contentVersion) && isTraceableRevision(target.archiveSha256))
    require(listOf(product.productId, binding.packageId, binding.entitlementId, purchaseOptionId).all(::readyId))
    require(Regex("sha256:[a-f0-9]{64}").matches(scope.installationKeyFingerprint))
    require(listOf(challenge, nonce).all { Regex("[a-f0-9]{64}").matches(it) })
    return listOf(READY_REQUEST, product.channel.name, product.store.name, product.storeAppId,
        product.productId, product.kind.name, binding.packageId, binding.occasionId.toString(),
        binding.entitlementId, scope.installationKeyFingerprint, target.channel.name,
        target.catalogSequence.toString(), target.revision.packageId, target.revision.occasionId.toString(),
        target.revision.contentVersion, target.entitlementId, target.releaseNumber.toString(),
        target.archiveSha256, purchaseOptionId, challenge, nonce).joinToString("\n").encodeToByteArray()
}

internal fun productionCheckoutReadyResponseInput(payload: ByteArray): ByteArray =
    "$READY_RESPONSE\n$READY_KEY\n".encodeToByteArray() + payload

private fun readinessHex(value: String, min: Int, max: Int): ByteArray {
    require(value.length in min * 2..max * 2 && value.length % 2 == 0 &&
        value.all { it in '0'..'9' || it in 'a'..'f' })
    return ByteArray(value.length / 2) { i -> value.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
}

/** No ownership, stored approval, launch permission or purchase token. */
internal fun verifyProductionCheckoutReady(
    bytes: ByteArray, requestHash: String, now: Long, verifier: EntitlementDecisionSignatureVerifier
): Boolean = try {
    require(bytes.size in 1..8192 && Regex("[a-f0-9]{64}").matches(requestHash))
    val text = bytes.decodeToString(throwOnInvalidSequence = true)
    StrictCatalogJson(text).validate()
    val obj = Json.parseToJsonElement(text) as JsonObject
    fun JsonObject.string(name: String): String = (this[name] as JsonPrimitive).also { require(it.isString) }.content
    require(obj.keys == setOf("status", "proof") && obj.string("status") == "CHECKOUT_READY")
    val proof = obj["proof"] as JsonObject
    require(proof.keys == setOf("keyId", "payload", "signature") && proof.string("keyId") == READY_KEY)
    val payload = readinessHex(proof.string("payload"), 1, 128)
    val parts = payload.decodeToString(throwOnInvalidSequence = true).split('\n')
    require(parts.size == 3 && parts[0] == requestHash &&
        parts.drop(1).all { Regex("[1-9][0-9]{0,11}").matches(it) })
    val issued = parts[1].toLong()
    val expires = parts[2].toLong()
    require(issued in 1L..253402300769L && expires == issued + 30L && now >= issued && now < expires)
    verifier.verify(READY_KEY, productionCheckoutReadyResponseInput(payload), readinessHex(proof.string("signature"), 8, 80))
} catch (_: Exception) { false }

internal interface ProductionCheckoutReadinessEndpoint {
    suspend fun challenge(body: ByteArray): String?
    suspend fun submit(body: ByteArray): ByteArray?
}

/** Explicitly held production-only port. The caller must still check fresh
 * store inventory and re-quote on the eventual launch path. Never persist
 * or reuse this result; a fresh proof requires a fresh challenge and nonce. */
internal class SignedProductionCheckoutReadinessClient(
    private val openExistingKey: () -> OccasionInstallationKeySigner?,
    private val crypto: OccasionInstallationProofCrypto,
    private val sha256: (ByteArray) -> ByteArray,
    private val freshNonce: () -> String,
    private val endpoint: ProductionCheckoutReadinessEndpoint,
    private val verifier: EntitlementDecisionSignatureVerifier,
    private val nowEpochSeconds: () -> Long,
    private val localAllowed: (PaidOccasionInstallationScope) -> Boolean
) {
    private val mutex = Mutex()
    suspend fun check(scope: PaidOccasionInstallationScope, target: RemoteOccasionDownloadTarget,
                      purchaseOptionId: String): Boolean = mutex.withLock {
        try {
            withTimeoutOrNull(20_000L) {
                val signer = requireNotNull(openExistingKey())
                val publicBytes = signer.publicKeySpki().copyOf()
                require(publicBytes.size == 91 && crypto.publicKeyFingerprint(publicBytes) == scope.installationKeyFingerprint)
                fun current() = require(localAllowed(scope) &&
                    openExistingKey()?.publicKeySpki()?.contentEquals(publicBytes) == true)
                val nonce = freshNonce()
                productionCheckoutReadyRequestInput(scope, target, purchaseOptionId, "0".repeat(64), nonce)
                current()
                val targetJson = paidDownloadTargetJson(target)
                val spki = entitlementBytesHex(publicBytes)
                val issue = buildJsonObject {
                    put("target", targetJson)
                    put("publicKeySpki", spki)
                    put("purchaseOptionId", purchaseOptionId)
                    put("requestNonce", nonce)
                }
                val challenge = endpoint.challenge(issue.toString().encodeToByteArray()) ?: return@withTimeoutOrNull false
                val input = productionCheckoutReadyRequestInput(scope, target, purchaseOptionId, challenge, nonce)
                current()
                val signature = signer.signInstallationProof(input.copyOf()).copyOf()
                require(signature.size in 8..80 && crypto.verify(publicBytes, input, signature))
                val submitted = buildJsonObject {
                    issue.forEach { (key, value) -> put(key, value) }
                    put("challenge", challenge)
                    put("signature", entitlementBytesHex(signature))
                }
                current()
                val reply = endpoint.submit(submitted.toString().encodeToByteArray()) ?: return@withTimeoutOrNull false
                val requestHash = entitlementBytesHex(sha256(input).also { require(it.size == 32) })
                current()
                verifyProductionCheckoutReady(reply, requestHash, nowEpochSeconds(), verifier)
            } ?: false
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            false
        }
    }
}
