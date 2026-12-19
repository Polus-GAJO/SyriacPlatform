package org.syriacplatform.content.library

import java.security.AlgorithmParameters
import java.security.GeneralSecurityException
import java.security.KeyFactory
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECParameterSpec
import java.security.spec.X509EncodedKeySpec

/**
 * JCA adapter (Android min API 26; JVM host tests). Pins are provided by the
 * trusted application configuration for its channel, never by the network.
 * This adapter contains no real publisher key and is not wired into the app.
 */
internal class AndroidCatalogSignatureVerifier(
    pinnedPublicKeys: Map<String, ByteArray>
) : CatalogSignatureVerifier {
    private val p256 = AlgorithmParameters.getInstance("EC").apply {
        init(ECGenParameterSpec("secp256r1"))
    }.getParameterSpec(ECParameterSpec::class.java)

    private val keys = pinnedPublicKeys.mapValues { (_, encoded) ->
        val key = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(encoded.copyOf()))
        require(key is ECPublicKey && sameCurve(key.params, p256)) { "Expected pinned P-256 public key." }
        key
    }

    override fun verify(keyId: String, signedBytes: ByteArray, signature: ByteArray): Boolean {
        val key = keys[keyId] ?: return false
        return try {
            Signature.getInstance("SHA256withECDSA").run {
                initVerify(key)
                update(signedBytes)
                verify(signature)
            }
        } catch (_: GeneralSecurityException) {
            false
        }
    }

    private fun sameCurve(a: ECParameterSpec, b: ECParameterSpec): Boolean =
        a.curve == b.curve && a.generator == b.generator && a.order == b.order && a.cofactor == b.cofactor
}
