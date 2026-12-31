package org.syriacplatform.content.library

import android.content.Context
import java.security.MessageDigest
import java.security.SecureRandom

/** Explicit release-owned candidate. The actual project, hosts, receipt pin,
 * native store inventory and price policy must be separately
 * reviewed and supplied. The production OS decision fence is fixed here. No defaults, no fixture input, no key generation,
 * checkout off by default. First-free mode requires no paid pins or ports. */
internal class AndroidProductionOccasionRuntimeConfig(
    context: Context,
    val playPolicy: ProductionOccasionPlayPolicy,
    val minimumCatalogSequence: Long,
    val catalogHost: String,
    authorityHost: String,
    r2Host: String,
    receiptSpki: ByteArray?,
    receiptSpkiSha256: String?,
    inventory: suspend (PaidOccasionInstallationScope) -> GooglePlayOccasionVerificationCandidate?,
    integrity: OccasionRestoreIntegrityTokenProvider,
    internal val priceReader: ProductionOccasionPricePort?,
    internal val checkoutPort: ProductionOccasionCheckoutPort? = null,
    internal val firstFreeOnly: Boolean = false,
    internal val isolatedPaidFactory: ((suspend () -> RemoteOccasionDownloadTarget?) -> AndroidIsolatedOccasionPaidPort)? = null
) {
    private val app = requireNotNull(context.applicationContext)
    private val pin = receiptSpki?.copyOf()
    internal val decisionVerifier: EntitlementDecisionSignatureVerifier
    internal val network: AndroidOccasionCommerceNetwork

    init {
        require(minimumCatalogSequence >= 1)
        require(isolatedPaidFactory == null || firstFreeOnly)
        val host = Regex("(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z0-9]{2,63}")
        require(host.matches(catalogHost) && host.matches(authorityHost) &&
            Regex("[a-f0-9]{32}\\.r2\\.cloudflarestorage\\.com").matches(r2Host))
        require(!catalogHost.startsWith("syriac-commerce-network-") && !authorityHost.startsWith("syriac-commerce-network-"))
        val fenceFor: (PaidOccasionInstallationScope) -> OccasionDecisionFence
        if (firstFreeOnly) {
            require(pin == null && receiptSpkiSha256 == null && priceReader == null &&
                checkoutPort == null && minimumCatalogSequence == 1L)
            decisionVerifier = object : EntitlementDecisionSignatureVerifier {
                override fun verify(keyId: String, signedBytes: ByteArray, signature: ByteArray) = false
            }
            fenceFor = { error("First free library has no paid decision authority.") }
        } else {
            requireNotNull(priceReader)
            val reviewedPin = requireNotNull(pin)
            val digest = AndroidOccasionInstallationProofCrypto.publicKeyFingerprint(reviewedPin)
            require(digest == receiptSpkiSha256 && digest != AndroidProductionOccasionCatalog.SPKI_SHA256)
            decisionVerifier = AndroidEntitlementDecisionSignatureVerifier(mapOf("occasion-production-entitlement-v1" to reviewedPin))
            fenceFor = { scope -> createProductionOccasionDecisionFence(app, playPolicy, scope) }
        }
        val effectiveInventory: suspend (PaidOccasionInstallationScope) -> GooglePlayOccasionVerificationCandidate? =
            if (firstFreeOnly) { _ -> null } else inventory
        network = AndroidOccasionCommerceNetwork(authorityHost, r2Host, OCCASION_PRODUCTION_ARCHIVE_BUCKET,
            fenceFor, effectiveInventory, checkout = null, usePrivateFreeArchiveDelivery = true, restoreIntegrityProvider = integrity)
    }

    // Constructed only for an explicitly confirmed production launch.
    internal fun checkoutReadiness(): SignedProductionCheckoutReadinessClient {
        check(!firstFreeOnly)
        val random = SecureRandom()
        return SignedProductionCheckoutReadinessClient(
            { AndroidOccasionInstallationKeys.openExisting(DistributionChannel.PRODUCTION) },
            AndroidOccasionInstallationProofCrypto,
            { MessageDigest.getInstance("SHA-256").digest(it) },
            { entitlementBytesHex(ByteArray(32).also(random::nextBytes)) },
            AndroidOccasionCommerceHttps(network.authorityHost).productionCheckoutReadinessEndpoint(),
            decisionVerifier, { System.currentTimeMillis() / 1000 },
            { scope -> AndroidProductionInstallationEnrollment.hasPinnedIdentity(app, playPolicy, scope.installationKeyFingerprint) })
    }

    internal fun admission(fingerprint: String): ProductionOccasionOnlineAdmission {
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
            { AndroidProductionInstallationEnrollment.hasPinnedIdentity(app, playPolicy, fingerprint) }, client::admit)
    }
}
