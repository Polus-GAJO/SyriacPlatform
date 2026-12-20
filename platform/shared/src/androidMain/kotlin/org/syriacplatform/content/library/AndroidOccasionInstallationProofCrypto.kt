package org.syriacplatform.content.library

import java.security.GeneralSecurityException
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.X509EncodedKeySpec

/**
 * Canonical SPKI: id-ecPublicKey, named curve prime256v1/secp256r1,
 * uncompressed SEC1 point (04 + 32-byte X + 32-byte Y).
 * The fixed DER prefix excludes alternative encodings of the same key.
 */
internal object AndroidOccasionInstallationProofCrypto : OccasionInstallationProofCrypto {
    private val prefix = byteArrayOf(
        0x30, 0x59, 0x30, 0x13, 0x06, 0x07, 0x2a, 0x86.toByte(), 0x48,
        0xce.toByte(), 0x3d, 0x02, 0x01, 0x06, 0x08, 0x2a, 0x86.toByte(),
        0x48, 0xce.toByte(), 0x3d, 0x03, 0x01, 0x07, 0x03, 0x42, 0x00, 0x04
    )

    private val random = SecureRandom()

    override fun newChallenge(): ByteArray = ByteArray(32).also { random.nextBytes(it) }

    private fun publicKey(spki: ByteArray): ECPublicKey {
        require(spki.size == 91 && spki.copyOfRange(0, prefix.size).contentEquals(prefix)) {
            "Expected canonical P-256 public key."
        }
        val parsed = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(spki.copyOf()))
        require(parsed is ECPublicKey && parsed.encoded.contentEquals(spki)) {
            "Invalid canonical P-256 public key."
        }
        // KeyFactory/Signature perform cryptographic key decoding and validation.
        return parsed
    }

    override fun publicKeyFingerprint(publicKeySpki: ByteArray): String {
        val exact = publicKeySpki.copyOf()
        publicKey(exact)
        val digest = MessageDigest.getInstance("SHA-256").digest(exact)
        return "sha256:" + digest.joinToString("") { (it.toInt() and 255).toString(16).padStart(2, '0') }
    }

    override fun verify(publicKeySpki: ByteArray, message: ByteArray, signature: ByteArray): Boolean {
        if (signature.size !in 8..80 || message.size !in 1..2500) return false
        return try {
            Signature.getInstance("SHA256withECDSA").run {
                initVerify(publicKey(publicKeySpki))
                update(message)
                verify(signature)
            }
        } catch (_: GeneralSecurityException) {
            false
        } catch (_: IllegalArgumentException) {
            false
        }
    }
}
