package org.syriacplatform.content.library

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal enum class OccasionAuthorityOperation { CLAIM, RECHECK }

/**
 * Internal transport request. The future HTTPS adapter must sign the entire
 * request with the protected installation key and a consumed server challenge.
 * Scope derives from the authenticated catalog/coordinator, not from a store
 * callback. Do not log the opaque token or the signed response.
 */
internal class OccasionAuthorityPurchaseRequest(
    val scope: PaidOccasionInstallationScope,
    val operation: OccasionAuthorityOperation,
    val token: GooglePlayOccasionPurchaseToken,
    val requestNonce: String
) {
    override fun toString() = "OccasionAuthorityPurchaseRequest(REDACTED)"
}

/** Only the signed statement counts; an unsigned response status never grants or denies. */
internal class OccasionAuthorityWireDecision(
    val keyId: String,
    val payload: String,
    val signature: String
) {
    override fun toString() = "OccasionAuthorityWireDecision(REDACTED)"
}

internal fun interface OccasionAuthorityTransport {
    suspend fun reconcile(request: OccasionAuthorityPurchaseRequest): OccasionAuthorityWireDecision?
}

internal enum class OccasionAuthorityOutcome { ACCEPTED, NO_DECISION, REFUSED }

/**
 * Adapter for the server's hex payload/signature into the actual shared
 * durable coordinator. Single owner per scope, serializes requests, never
 * accepts unsigned status or maps empty inventory to a denial. No checkout,
 * Play write, download grant or HTTP implementation.
 */
internal class OccasionAuthorityReconciliation(
    private val coordinator: OccasionEntitlementCoordinator,
    private val transport: OccasionAuthorityTransport,
    private val restoreTransport: OccasionAuthorityTransport? = null
) {
    private val mutex = Mutex()

    suspend fun reconcile(
        candidate: GooglePlayOccasionVerificationCandidate,
        operation: OccasionAuthorityOperation
    ): OccasionAuthorityOutcome = mutex.withLock {
        val direct = reconcileOnce(candidate, operation, transport)
        // A neutral direct response is not evidence of a new installation.
        // Only an opt-in, acknowledged, exactly scoped inventory candidate may try
        // the separate restore gate, which verifies the original source.
        val restore = restoreTransport
        if (direct == OccasionAuthorityOutcome.NO_DECISION && restore != null &&
            candidate.reportedAcknowledged && permitsOccasionRestoreScope(candidate.requestedScope))
            reconcileOnce(candidate, OccasionAuthorityOperation.RECHECK, restore)
        else direct
    }

    private suspend fun reconcileOnce(
        candidate: GooglePlayOccasionVerificationCandidate,
        operation: OccasionAuthorityOperation,
        selectedTransport: OccasionAuthorityTransport
    ): OccasionAuthorityOutcome {
        if (candidate.requestedScope != coordinator.scope ||
            coordinator.scope.binding.product.store != CommerceStore.GOOGLE_PLAY)
            return OccasionAuthorityOutcome.REFUSED
        var nonce: String? = null
        return try {
            val requestNonce = coordinator.beginOnlineVerification()
            nonce = requestNonce
            val answer = selectedTransport.reconcile(OccasionAuthorityPurchaseRequest(
                coordinator.scope, operation, candidate.token, requestNonce
            )) ?: return OccasionAuthorityOutcome.NO_DECISION
            coordinator.acceptOnlineDecision(requestNonce, answer.keyId,
                decodeLowerHex(answer.payload, 1, 2048), decodeLowerHex(answer.signature, 8, 80))
            OccasionAuthorityOutcome.ACCEPTED
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            OccasionAuthorityOutcome.REFUSED
        } finally {
            nonce?.let { requestNonce ->
                withContext(NonCancellable) { coordinator.cancelOnlineVerification(requestNonce) }
            }
        }
    }
}

private fun decodeLowerHex(value: String, minBytes: Int, maxBytes: Int): ByteArray {
    require(value.length in minBytes * 2..maxBytes * 2 && value.length % 2 == 0 &&
        value.all { it in '0'..'9' || it in 'a'..'f' }) { "Invalid authority wire encoding." }
    return ByteArray(value.length / 2) { i -> value.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
}

/** Exact schema for the challenge endpoint; no purchase token on issuance. */
internal class OccasionAuthorityChallengeRequest(
    val occasionId: String,
    val publicKeySpki: String,
    val operation: String,
    val requestNonce: String,
    val tokenHash: String
) {
    override fun toString() = "OccasionAuthorityChallengeRequest(REDACTED)"
}

/** Exact schema for the signed request endpoint. Never log token/signature. */
internal class OccasionAuthoritySignedRequest(
    val occasionId: String,
    val publicKeySpki: String,
    val operation: String,
    val requestNonce: String,
    val challenge: String,
    val token: String,
    val signature: String
) {
    override fun toString() = "OccasionAuthoritySignedRequest(REDACTED)"
}

/** Native pinned HTTPS adapter still required; the server enforces challenge expiry. */
internal interface OccasionAuthorityChallengeTransport {
    suspend fun challenge(request: OccasionAuthorityChallengeRequest): String?
    suspend fun submit(request: OccasionAuthoritySignedRequest): OccasionAuthorityWireDecision?
}

/** Same ASCII wire as services/occasion-commerce/installation-request.mjs. */
internal fun occasionAuthorityRequestProofInput(
    scope: PaidOccasionInstallationScope,
    operation: OccasionAuthorityOperation,
    challenge: String,
    requestNonce: String,
    tokenHash: String
): ByteArray {
    val hex = Regex("[a-f0-9]{64}")
    require(listOf(challenge, requestNonce, tokenHash).all(hex::matches))
    val binding = scope.binding
    val product = binding.product
    require(product.store == CommerceStore.GOOGLE_PLAY)
    return listOf("SyriacPlatform/Occasions/PurchaseRequest/v1", product.channel.name,
        product.store.name, product.storeAppId, product.productId, product.kind.name,
        binding.packageId, binding.occasionId.toString(), binding.entitlementId,
        scope.installationKeyFingerprint, operation.name, challenge, requestNonce, tokenHash)
        .joinToString("\n").encodeToByteArray()
}

/**
 * Protected-key transport adapter. The platform supplies SHA-256 and an
 * existing key opener, not an exported private key. Signed scope is
 * reconstructed from the local trusted catalog/coordinator; the server
 * independently resolves it. No automatic resubmission of a failed challenge.
 */
internal class SignedOccasionAuthorityTransport(
    private val openExistingKey: () -> OccasionInstallationKeySigner?,
    private val crypto: OccasionInstallationProofCrypto,
    private val sha256: (ByteArray) -> ByteArray,
    private val endpoint: OccasionAuthorityChallengeTransport
) : OccasionAuthorityTransport {
    override suspend fun reconcile(request: OccasionAuthorityPurchaseRequest): OccasionAuthorityWireDecision? {
        val signer = requireNotNull(openExistingKey()) { "Installation key unavailable." }
        val publicBytes = signer.publicKeySpki().copyOf()
        require(publicBytes.size == 91 &&
            crypto.publicKeyFingerprint(publicBytes) == request.scope.installationKeyFingerprint)
        val spki = entitlementBytesHex(publicBytes)
        val token = request.token.forAuthorityTransport()
        val hash = sha256(token.encodeToByteArray())
        require(hash.size == 32)
        val tokenHash = entitlementBytesHex(hash)
        val id = request.scope.binding.occasionId.toString()
        val op = request.operation.name
        val challenge = endpoint.challenge(OccasionAuthorityChallengeRequest(
            id, spki, op, request.requestNonce, tokenHash)) ?: return null
        val message = occasionAuthorityRequestProofInput(request.scope, request.operation,
            challenge, request.requestNonce, tokenHash)
        val signature = signer.signInstallationProof(message.copyOf()).copyOf()
        require(signature.size in 8..80)
        require(crypto.verify(publicBytes, message, signature))
        return endpoint.submit(OccasionAuthoritySignedRequest(id, spki, op, request.requestNonce,
            challenge, token, entitlementBytesHex(signature)))
    }
}
