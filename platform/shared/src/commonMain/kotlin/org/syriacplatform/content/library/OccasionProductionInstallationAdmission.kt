package org.syriacplatform.content.library

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** App/device admission only. No product, purchase token, account identity,
 * receipt or entitlement belongs to this wire protocol. */
internal fun productionInstallationAdmissionProofInput(
    fingerprint: String, challenge: String, requestNonce: String, integrity: Boolean = false
): ByteArray {
    require(Regex("sha256:[a-f0-9]{64}").matches(fingerprint))
    require(listOf(challenge, requestNonce).all { Regex("[a-f0-9]{64}").matches(it) })
    val domain = if (integrity) "GooglePlayInstallationAdmissionIntegrity" else "GooglePlayInstallationAdmissionRequest"
    return listOf("SyriacPlatform/Occasions/$domain/v1", "PRODUCTION", "GOOGLE_PLAY", "org.syriacplatform",
        fingerprint, "ADMIT", challenge, requestNonce).joinToString("\n").encodeToByteArray()
}

internal class OccasionInstallationAdmissionChallengeRequest(val publicKeySpki: String, val requestNonce: String) {
    override fun toString() = "OccasionInstallationAdmissionChallengeRequest(REDACTED)"
}

internal class OccasionInstallationAdmissionSignedRequest(
    val publicKeySpki: String, val requestNonce: String, val challenge: String,
    val signature: String, val integrityToken: String
) {
    override fun toString() = "OccasionInstallationAdmissionSignedRequest(REDACTED)"
}

internal interface OccasionInstallationAdmissionEndpoint {
    suspend fun challenge(request: OccasionInstallationAdmissionChallengeRequest): String?
    suspend fun submit(request: OccasionInstallationAdmissionSignedRequest): Boolean
}

/** Offline-engineered candidate; only a future explicitly configured production
 * owner may inject its native Integrity provider, secure nonce source, protected
 * key opener and exact production HTTPS endpoint. No key generation, retries,
 * persisted admission or ownership inference. The server enforces expiry. */
internal class SignedProductionInstallationAdmissionClient(
    private val openExistingKey: () -> OccasionInstallationKeySigner?,
    private val crypto: OccasionInstallationProofCrypto,
    private val sha256: (ByteArray) -> ByteArray,
    private val freshNonce: () -> String,
    private val integrity: OccasionRestoreIntegrityTokenProvider,
    private val endpoint: OccasionInstallationAdmissionEndpoint
) {
    private val mutex = Mutex()

    suspend fun admit(expectedFingerprint: String): Boolean = mutex.withLock {
        try {
            val signer = requireNotNull(openExistingKey())
            val publicBytes = signer.publicKeySpki().copyOf()
            require(publicBytes.size == 91 &&
                crypto.publicKeyFingerprint(publicBytes) == expectedFingerprint)
            fun stillCurrent() = require(openExistingKey()?.publicKeySpki()?.contentEquals(publicBytes) == true)
            val nonce = freshNonce()
            require(Regex("[a-f0-9]{64}").matches(nonce))
            val spki = entitlementBytesHex(publicBytes)
            if (!integrity.prepare()) return@withLock false
            stillCurrent()
            val challenge = endpoint.challenge(OccasionInstallationAdmissionChallengeRequest(spki, nonce))
                ?: return@withLock false
            val message = productionInstallationAdmissionProofInput(expectedFingerprint, challenge, nonce)
            val requestHash = entitlementBytesHex(sha256(productionInstallationAdmissionProofInput(
                expectedFingerprint, challenge, nonce, integrity = true)).also { require(it.size == 32) })
            stillCurrent()
            val signature = signer.signInstallationProof(message.copyOf()).copyOf()
            require(signature.size in 8..80 && crypto.verify(publicBytes, message, signature))
            val token = integrity.requestToken(requestHash) ?: return@withLock false
            require(token.length in 1..32768 && token.all { it in '!'..'~' })
            stillCurrent()
            val admitted = endpoint.submit(OccasionInstallationAdmissionSignedRequest(
                spki, nonce, challenge, entitlementBytesHex(signature), token))
            stillCurrent()
            admitted
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            false
        }
    }
}
