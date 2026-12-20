package org.syriacplatform.content.library

/** The implementation must use only a trusted local installation key handle. */
internal interface OccasionInstallationKeySigner {
    fun publicKeySpki(): ByteArray
    fun signInstallationProof(message: ByteArray): ByteArray
}

/** Trusted platform cryptography; not an input from the store or the network. */
internal interface OccasionInstallationProofCrypto {
    fun newChallenge(): ByteArray
    /** SHA-256 of canonical named-curve P-256 SPKI DER, with lowercase hex prefix. */
    fun publicKeyFingerprint(publicKeySpki: ByteArray): String
    fun verify(publicKeySpki: ByteArray, message: ByteArray, signature: ByteArray): Boolean
}

private fun proofHex(bytes: ByteArray): String =
    bytes.joinToString("") { (it.toInt() and 255).toString(16).padStart(2, '0') }

/**
 * Domain-separated local possession challenge. Bind the exact authenticated
 * authority statement (including channel, key ID, scope, sequence, verdict and
 * original request nonce), not an archive or a reusable network credential.
 */
internal fun occasionInstallationProofInput(
    authority: AuthenticatedOccasionEntitlement,
    challenge: ByteArray
): ByteArray {
    require(challenge.size == 32) { "Invalid installation proof challenge." }
    val signedStatement = occasionEntitlementSigningInput(
        authority.decision.scope.binding.product.channel, authority.keyId, authority.signedPayload())
    return ("SyriacPlatform/Occasions/InstallationProof/v1\n" + proofHex(challenge) + "\n")
        .encodeToByteArray() + signedStatement
}

/**
 * In-memory proof that a trusted key handle signed a fresh challenge for the
 * specified authentic positive statement. NOT a durable/current decision,
 * hardware attestation, B.1 license evidence, or permission to read/download.
 * Obtain a fresh proof when evaluating a current accepted record; do not
 * serialize proof objects or trust a previous proof after key loss/restore.
 */
internal class VerifiedOccasionInstallationProof private constructor(
    val decision: ScopedPaidOccasionDecision,
    private val authorityKeyId: String,
    private val authorityRequestNonce: String
) {
    fun matches(statement: AuthenticatedOccasionEntitlement): Boolean =
        decision == statement.decision && authorityKeyId == statement.keyId &&
            authorityRequestNonce == statement.requestNonce

    companion object {
        fun verify(
            expected: PaidOccasionInstallationScope,
            statement: AuthenticatedOccasionEntitlement,
            localKey: OccasionInstallationKeySigner?,
            crypto: OccasionInstallationProofCrypto
        ): VerifiedOccasionInstallationProof {
            require(statement.decision.scope == expected) { "Installation proof scope mismatch." }
            require(statement.decision.check == PaidEntitlementCheck.CONFIRMED_OWNED) {
                "No installation proof for a denied right."
            }
            requireNotNull(localKey) { "Local installation key unavailable." }
            val keyBytes = localKey.publicKeySpki().copyOf()
            require(keyBytes.size == 91) { "Invalid installation public key encoding." }
            require(crypto.publicKeyFingerprint(keyBytes.copyOf()) == expected.installationKeyFingerprint) {
                "Installation public key mismatch."
            }
            // The trusted platform generates the challenge inside every
            // evaluation. Neither the untrusted response nor the signer
            // supplies it. No caller-supplied proof/signature is accepted.
            val challenge = crypto.newChallenge().copyOf()
            val message = occasionInstallationProofInput(statement, challenge)
            val signature = localKey.signInstallationProof(message.copyOf()).copyOf()
            require(signature.size in 8..80) { "Invalid installation proof signature size." }
            require(crypto.verify(keyBytes.copyOf(), message.copyOf(), signature)) {
                "Installation private-key proof failed."
            }
            return VerifiedOccasionInstallationProof(statement.decision, statement.keyId, statement.requestNonce)
        }
    }
}
