package org.syriacplatform.content.library

import android.content.Context
import java.security.MessageDigest
import java.security.SecureRandom

/** Explicit release-owned candidate. The actual project, hosts, receipt pin,
 * independent decision fence and native store inventory must be separately
 * reviewed and supplied. No defaults, no fixture input, no key generation,
 * no checkout port. A production owner is NOT created by the release launcher. */
internal class AndroidProductionOccasionRuntimeConfig(
    val playPolicy: ProductionOccasionPlayPolicy,
    val minimumCatalogSequence: Long,
    val catalogHost: String,
    authorityHost: String,
    r2Host: String,
    receiptSpki: ByteArray,
    receiptSpkiSha256: String,
    fenceFor: (PaidOccasionInstallationScope) -> OccasionDecisionFence,
    inventory: suspend (PaidOccasionInstallationScope) -> GooglePlayOccasionVerificationCandidate?,
    integrity: OccasionRestoreIntegrityTokenProvider
) {
    private val pin = receiptSpki.copyOf()
    internal val decisionVerifier: EntitlementDecisionSignatureVerifier
    internal val network: AndroidOccasionCommerceNetwork

    init {
        require(minimumCatalogSequence >= 1)
        val host = Regex("(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z0-9]{2,63}")
        require(host.matches(catalogHost) && host.matches(authorityHost) &&
            Regex("[a-f0-9]{32}\\.r2\\.cloudflarestorage\\.com").matches(r2Host))
        require(!catalogHost.startsWith("syriac-commerce-network-") && !authorityHost.startsWith("syriac-commerce-network-"))
        val digest = AndroidOccasionInstallationProofCrypto.publicKeyFingerprint(pin)
        require(digest == receiptSpkiSha256 && digest != AndroidProductionOccasionCatalog.SPKI_SHA256)
        decisionVerifier = AndroidEntitlementDecisionSignatureVerifier(mapOf("occasion-production-entitlement-v1" to pin))
        network = AndroidOccasionCommerceNetwork(authorityHost, r2Host, OCCASION_PRODUCTION_ARCHIVE_BUCKET,
            fenceFor, inventory, checkout = null, usePrivateFreeArchiveDelivery = true, restoreIntegrityProvider = integrity)
    }

    internal fun admission(context: Context, fingerprint: String): ProductionOccasionOnlineAdmission {
        val app = requireNotNull(context.applicationContext)
        val crypto = AndroidOccasionInstallationProofCrypto
        val random = SecureRandom()
        val key = { AndroidOccasionInstallationKeys.openExisting(DistributionChannel.PRODUCTION) }
        val client = SignedProductionInstallationAdmissionClient(key, crypto,
            { MessageDigest.getInstance("SHA-256").digest(it) },
            { entitlementBytesHex(ByteArray(32).also(random::nextBytes)) },
            requireNotNull(network.restoreIntegrityProvider),
            AndroidOccasionCommerceHttps(network.authorityHost).installationAdmissionEndpoint())
        return ProductionOccasionOnlineAdmission(fingerprint,
            { key()?.let { crypto.publicKeyFingerprint(it.publicKeySpki()) } },
            { isReviewedProductionOccasionHost(app, playPolicy) }, client::admit)
    }
}
