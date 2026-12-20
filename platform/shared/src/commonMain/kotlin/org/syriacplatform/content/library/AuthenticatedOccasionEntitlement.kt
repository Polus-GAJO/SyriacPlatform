package org.syriacplatform.content.library

private const val MAX_ENTITLEMENT_PAYLOAD_BYTES = 2048
private val entitlementKeyIdPattern = Regex("[A-Za-z0-9_-]{1,64}")
private val entitlementNoncePattern = Regex("[a-f0-9]{64}")

/** Dedicated entitlement authority pins, never catalog pins or network-supplied keys. */
internal interface EntitlementDecisionSignatureVerifier {
    fun verify(keyId: String, signedBytes: ByteArray, signature: ByteArray): Boolean
}

/**
 * V1 exact ASCII payload: 13 LF-separated lines, no final LF. Canonical positive
 * decimal integers and a 32-byte request nonce in lowercase hex. No JSON,
 * optional fields, clock expiry, store token, price or artifact revision.
 * This is an authoritative aggregate decision, not a store receipt.
 */
internal fun occasionEntitlementPayload(
    decision: ScopedPaidOccasionDecision,
    requestNonce: String
): ByteArray {
    require(entitlementNoncePattern.matches(requestNonce)) { "Invalid entitlement request nonce." }
    val binding = decision.scope.binding
    val product = binding.product
    return listOf(
        "1", product.channel.name, product.store.name, product.storeAppId,
        product.productId, product.kind.name, binding.packageId, binding.occasionId.toString(),
        binding.entitlementId, decision.scope.installationKeyFingerprint,
        decision.decisionSequence.toString(), decision.check.name, requestNonce
    ).joinToString("\n").encodeToByteArray().also {
        require(it.size in 1..MAX_ENTITLEMENT_PAYLOAD_BYTES) { "Entitlement payload size limit." }
    }
}

/** ECDSA P-256/SHA-256 DER signature; separate domain from catalog and download grants. */
internal fun occasionEntitlementSigningInput(
    channel: DistributionChannel,
    keyId: String,
    payload: ByteArray
): ByteArray {
    require(entitlementKeyIdPattern.matches(keyId)) { "Invalid entitlement signing key ID." }
    require(payload.size in 1..MAX_ENTITLEMENT_PAYLOAD_BYTES) { "Entitlement payload size limit." }
    return ("SyriacPlatform/Occasions/EntitlementDecision/v1\n" + channel.name + "\n" + keyId + "\n")
        .encodeToByteArray() + payload
}

/**
 * An authentic authority statement for the exact expected scope. Not necessarily
 * current; not proof that the installation holds its protected private key.
 * Never sufficient to unlock, download, install or replace content.
 * Retain the signed bytes for a later protected persistence adapter.
 */
internal class AuthenticatedOccasionEntitlement private constructor(
    val decision: ScopedPaidOccasionDecision,
    val requestNonce: String,
    val keyId: String,
    private val exactPayload: ByteArray,
    private val exactSignature: ByteArray
) {
    fun signedPayload(): ByteArray = exactPayload.copyOf()
    fun signature(): ByteArray = exactSignature.copyOf()

    companion object {
        fun authenticate(
            expected: PaidOccasionInstallationScope,
            keyId: String,
            payload: ByteArray,
            signature: ByteArray,
            verifier: EntitlementDecisionSignatureVerifier
        ): AuthenticatedOccasionEntitlement {
            require(payload.size in 1..MAX_ENTITLEMENT_PAYLOAD_BYTES) { "Entitlement payload size limit." }
            require(signature.size in 8..80) { "Invalid entitlement signature size." }
            val exact = payload.copyOf()
            val signed = signature.copyOf()
            require(verifier.verify(keyId, occasionEntitlementSigningInput(expected.binding.product.channel, keyId, exact),
                signed.copyOf())) { "Entitlement signature verification failed." }
            // The only accepted spelling is the canonical encoding of the trusted
            // expected scope plus the parsed sequence, verdict and nonce.
            val lines = exact.decodeToString(throwOnInvalidSequence = true).split('\n')
            require(lines.size == 13) { "Invalid entitlement payload structure." }
            val sequence = lines[10].toLongOrNull()
                ?: throw IllegalArgumentException("Invalid entitlement decision sequence.")
            val check = when (lines[11]) {
                "CONFIRMED_OWNED" -> PaidEntitlementCheck.CONFIRMED_OWNED
                "CONFIRMED_DENIED" -> PaidEntitlementCheck.CONFIRMED_DENIED
                else -> throw IllegalArgumentException("Invalid authoritative entitlement verdict.")
            }
            val decision = ScopedPaidOccasionDecision(expected, sequence, check)
            val nonce = lines[12]
            require(exact.contentEquals(occasionEntitlementPayload(decision, nonce))) {
                "Entitlement scope mismatch or noncanonical payload."
            }
            return AuthenticatedOccasionEntitlement(decision, nonce, keyId, exact, signed)
        }
    }
}

/**
 * In-memory, single-owner, one-request gate. Construct only with a fresh,
 * cryptographically random 32-byte nonce from the trusted platform. Invalidate
 * on cancellation or completion; never reuse a nonce across requests. This
 * binds the response to the outstanding request, not to wall clock time.
 * Server-side freshness, proof of possession and durable state are later gates.
 */
internal class OccasionEntitlementRequest(
    private val expected: PaidOccasionInstallationScope,
    private val nonce: String
) {
    init { require(entitlementNoncePattern.matches(nonce)) { "Invalid entitlement request nonce." } }
    private var open = true

    fun cancel() { open = false }

    fun accept(
        keyId: String,
        payload: ByteArray,
        signature: ByteArray,
        verifier: EntitlementDecisionSignatureVerifier,
        previous: AuthenticatedOccasionEntitlement?
    ): AuthenticatedOccasionEntitlement {
        require(open) { "Entitlement request closed." }
        // Each attempt consumes this request, including a rejected response.
        open = false
        val candidate = AuthenticatedOccasionEntitlement.authenticate(expected, keyId, payload, signature, verifier)
        require(candidate.requestNonce == nonce) { "Entitlement response is not for this request." }
        if (previous != null) {
            require(previous.decision.scope == expected) { "Previous entitlement scope mismatch." }
            require(candidate.decision.decisionSequence >= previous.decision.decisionSequence) {
                "Authenticated entitlement rollback."
            }
            require(candidate.decision.decisionSequence != previous.decision.decisionSequence ||
                candidate.decision == previous.decision) {
                "Conflicting authenticated entitlement decision."
            }
        }
        // An equal sequence and equal decision may have a new request nonce.
        // Caller must preserve the last good record if acceptance fails.
        return candidate
    }
}
