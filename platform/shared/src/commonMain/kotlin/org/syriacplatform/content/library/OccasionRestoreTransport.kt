package org.syriacplatform.content.library

internal fun permitsOccasionRestoreScope(scope: PaidOccasionInstallationScope): Boolean =
    scope.binding.product.let {
        it.store == CommerceStore.GOOGLE_PLAY && it.kind == StorePurchaseKind.NON_CONSUMABLE &&
            ((it.channel == DistributionChannel.SANDBOX &&
                it.storeAppId == "org.syriacplatform.sandbox.commerce") ||
                (it.channel == DistributionChannel.PRODUCTION &&
                    it.storeAppId == "org.syriacplatform"))
    }

/** No token, account identity, or client verdict in the challenge request. */
internal class OccasionRestoreChallengeRequest(
    val occasionId: String, val publicKeySpki: String, val requestNonce: String, val tokenHash: String
) {
    override fun toString() = "OccasionRestoreChallengeRequest(REDACTED)"
}

internal class OccasionRestoreSignedRequest(
    val occasionId: String, val publicKeySpki: String, val requestNonce: String,
    val challenge: String, val token: String, val signature: String, val integrityToken: String
) {
    override fun toString() = "OccasionRestoreSignedRequest(REDACTED)"
}

internal interface OccasionRestoreChallengeTransport {
    suspend fun challenge(request: OccasionRestoreChallengeRequest): String?
    suspend fun submit(request: OccasionRestoreSignedRequest): OccasionAuthorityWireDecision?
}

/** Standard Play Integrity token port. Prepare BEFORE the short-lived
 * signed challenge. The explicitly configured native provider
 * requests an opaque token for this exact requestHash. No local verdict. */
internal fun interface OccasionRestoreIntegrityTokenProvider {
    suspend fun prepare(): Boolean = true
    suspend fun requestToken(requestHash: String): String?
}

/** Exact server frames, including a domain distinct from ordinary purchases. */
internal fun occasionRestoreProofInput(
    scope: PaidOccasionInstallationScope, challenge: String, requestNonce: String,
    tokenHash: String, integrity: Boolean = false
): ByteArray {
    require(permitsOccasionRestoreScope(scope))
    require(listOf(challenge, requestNonce, tokenHash).all { Regex("[a-f0-9]{64}").matches(it) })
    val binding = scope.binding
    val product = binding.product
    val domain = if (integrity) "GooglePlayRestoreIntegrity" else "GooglePlayRestoreRequest"
    return listOf("SyriacPlatform/Occasions/$domain/v1", product.channel.name,
        product.store.name, product.storeAppId, product.productId, product.kind.name,
        binding.packageId, binding.occasionId.toString(), binding.entitlementId,
        scope.installationKeyFingerprint, "RESTORE", challenge, requestNonce, tokenHash)
        .joinToString("\n").encodeToByteArray()
}

/** The new installation signs a fresh challenge; integrity binds the same
 * request but cannot itself grant a right. Only the coordinator can consume
 * the returned signed statement. No key enrollment, Play write or retries. */
internal class SignedOccasionRestoreTransport(
    private val openExistingKey: () -> OccasionInstallationKeySigner?,
    private val crypto: OccasionInstallationProofCrypto,
    private val sha256: (ByteArray) -> ByteArray,
    private val integrity: OccasionRestoreIntegrityTokenProvider,
    private val endpoint: OccasionRestoreChallengeTransport,
    // The existing test host remains sandbox-only. A future production owner
    // must explicitly supply its distinct provider and channel.
    private val expectedChannel: DistributionChannel = DistributionChannel.SANDBOX
) : OccasionAuthorityTransport {
    override suspend fun reconcile(request: OccasionAuthorityPurchaseRequest): OccasionAuthorityWireDecision? {
        require(request.operation == OccasionAuthorityOperation.RECHECK && permitsOccasionRestoreScope(request.scope) &&
            request.scope.binding.product.channel == expectedChannel)
        val signer = requireNotNull(openExistingKey())
        val publicBytes = signer.publicKeySpki().copyOf()
        require(publicBytes.size == 91 &&
            crypto.publicKeyFingerprint(publicBytes) == request.scope.installationKeyFingerprint)
        fun stillCurrent() = require(openExistingKey()?.publicKeySpki()?.contentEquals(publicBytes) == true)
        fun hash(bytes: ByteArray) = entitlementBytesHex(sha256(bytes).also { require(it.size == 32) })
        val token = request.token.forAuthorityTransport()
        val tokenHash = hash(token.encodeToByteArray())
        val id = request.scope.binding.occasionId.toString()
        val spki = entitlementBytesHex(publicBytes)
        require(Regex("[a-f0-9]{64}").matches(request.requestNonce))
        if (!integrity.prepare()) return null
        stillCurrent()
        val challenge = endpoint.challenge(OccasionRestoreChallengeRequest(id, spki,
            request.requestNonce, tokenHash)) ?: return null
        val message = occasionRestoreProofInput(request.scope, challenge, request.requestNonce, tokenHash)
        val requestHash = hash(occasionRestoreProofInput(request.scope, challenge,
            request.requestNonce, tokenHash, integrity = true))
        stillCurrent()
        val signature = signer.signInstallationProof(message.copyOf()).copyOf()
        require(signature.size in 8..80 && crypto.verify(publicBytes, message, signature))
        val integrityToken = integrity.requestToken(requestHash) ?: return null
        require(integrityToken.length in 1..32768 && integrityToken.all { it in '!'..'~' })
        stillCurrent()
        return endpoint.submit(OccasionRestoreSignedRequest(id, spki, request.requestNonce,
            challenge, token, entitlementBytesHex(signature), integrityToken))
    }
}
