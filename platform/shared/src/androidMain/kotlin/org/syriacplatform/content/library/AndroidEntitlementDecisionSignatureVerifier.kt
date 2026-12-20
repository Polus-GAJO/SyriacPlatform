package org.syriacplatform.content.library

/**
 * Reuse the existing P-256 JCA verification primitive, with independently
 * configured entitlement-authority pins. No production key, catalog key,
 * store token or Android runtime integration is supplied by this adapter.
 */
internal class AndroidEntitlementDecisionSignatureVerifier(
    entitlementAuthorityPins: Map<String, ByteArray>
) : EntitlementDecisionSignatureVerifier {
    private val verifier = AndroidCatalogSignatureVerifier(entitlementAuthorityPins)

    override fun verify(keyId: String, signedBytes: ByteArray, signature: ByteArray): Boolean =
        verifier.verify(keyId, signedBytes, signature)
}
