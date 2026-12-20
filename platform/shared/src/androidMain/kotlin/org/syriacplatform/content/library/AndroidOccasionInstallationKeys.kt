package org.syriacplatform.content.library

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.Signature
import java.security.spec.ECGenParameterSpec

/**
 * Isolated AndroidKeyStore adapter. No runtime calls or real enrollment yet.
 * A single app process owns creation; the synchronized object prevents two
 * in-process enrollments. Separate sandbox/production aliases per app UID.
 * No software fallback, silent key regeneration, import or deletion.
 */
internal object AndroidOccasionInstallationKeys {
    private const val PROVIDER = "AndroidKeyStore"

    private fun alias(channel: DistributionChannel): String = when (channel) {
        DistributionChannel.SANDBOX -> "syriacplatform.occasions.installation.sandbox.v1"
        DistributionChannel.PRODUCTION -> "syriacplatform.occasions.installation.production.v1"
    }

    private fun store(): KeyStore = KeyStore.getInstance(PROVIDER).apply { load(null) }

    /** Missing key is not permission to create a replacement or restore rights. */
    @Synchronized
    fun openExisting(channel: DistributionChannel): OccasionInstallationKeySigner? =
        open(store(), alias(channel))

    /**
     * Explicit initial enrollment only, after a later trusted coordinator has
     * checked the local state. An existing or unreadable entry is not replaced.
     */
    @Synchronized
    fun createNew(channel: DistributionChannel): OccasionInstallationKeySigner {
        val keyAlias = alias(channel)
        val existing = store()
        require(!existing.containsAlias(keyAlias)) { "Installation key already exists." }
        KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, PROVIDER).apply {
            initialize(KeyGenParameterSpec.Builder(keyAlias, KeyProperties.PURPOSE_SIGN)
                .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                .setDigests(KeyProperties.DIGEST_SHA256)
                .setUserAuthenticationRequired(false)
                .build())
        }.generateKeyPair()
        return requireNotNull(open(store(), keyAlias)) { "Created installation key unavailable." }
    }

    private fun open(keyStore: KeyStore, keyAlias: String): OccasionInstallationKeySigner? {
        if (!keyStore.containsAlias(keyAlias)) return null
        val entry = keyStore.getEntry(keyAlias, null)
        require(entry is KeyStore.PrivateKeyEntry) { "Unexpected installation key entry." }
        val privateKey = entry.privateKey
        require(privateKey.algorithm == KeyProperties.KEY_ALGORITHM_EC && privateKey.encoded == null) {
            "Expected non-exportable AndroidKeyStore EC key."
        }
        val spki = entry.certificate.publicKey.encoded.copyOf()
        // Check canonical P-256 representation before exposing the key handle.
        AndroidOccasionInstallationProofCrypto.publicKeyFingerprint(spki)
        return KeyHandle(privateKey, spki)
    }

    private class KeyHandle(private val key: PrivateKey, private val spki: ByteArray) :
        OccasionInstallationKeySigner {
        override fun publicKeySpki(): ByteArray = spki.copyOf()

        override fun signInstallationProof(message: ByteArray): ByteArray {
            require(message.size in 1..2500) { "Installation proof message size limit." }
            return Signature.getInstance("SHA256withECDSA").run {
                initSign(key)
                update(message)
                sign()
            }
        }
    }
}
