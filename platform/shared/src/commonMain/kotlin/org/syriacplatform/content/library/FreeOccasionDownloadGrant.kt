package org.syriacplatform.content.library

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private const val MAX_FREE_WIRE_INTEGER = 9007199254740991L
private val freeNoncePattern = Regex("[a-f0-9]{64}")
private val freeDigestPattern = Regex("sha256:[a-f0-9]{64}")
private val freeAppPattern = Regex("org\\.syriacplatform\\.(?:sandbox|test)\\.[A-Za-z0-9_]+(?:\\.[A-Za-z0-9_]+)*")

internal const val OCCASION_PRODUCTION_FREE_APP = "org.syriacplatform"
internal const val OCCASION_PRODUCTION_ARCHIVE_BUCKET = "syriacplatform-occasions-production"

private fun requireFreeAppId(storeAppId: String, channel: DistributionChannel) {
    require(isDistributionIdentifier(storeAppId) && when (channel) {
        DistributionChannel.SANDBOX -> freeAppPattern.matches(storeAppId)
        DistributionChannel.PRODUCTION -> storeAppId == OCCASION_PRODUCTION_FREE_APP
    })
}

internal fun requireFreeArchiveBucket(channel: DistributionChannel, bucket: String) {
    require(bucket == when (channel) {
        DistributionChannel.SANDBOX -> "syriacplatform-sandbox"
        DistributionChannel.PRODUCTION -> OCCASION_PRODUCTION_ARCHIVE_BUCKET
    })
}

/** Exact server FreeDownloadRequest/v1 frame. No purchase scope or token.
 * Production and sandbox bind distinct channel, app ID and private bucket.
 * The real host/runtime must be independently configured; no default host. */
internal fun freeDownloadProofInput(
    storeAppId: String, target: RemoteOccasionDownloadTarget, fingerprint: String,
    challenge: String, nonce: String
): ByteArray {
    requireFreeAppId(storeAppId, target.channel)
    require(
        listOf(target.catalogSequence, target.releaseNumber, target.revision.occasionId)
            .all { it in 1L..MAX_FREE_WIRE_INTEGER } &&
        isDistributionIdentifier(target.revision.packageId) && isDistributionIdentifier(target.entitlementId) &&
        freeDigestPattern.matches(target.revision.contentVersion) && freeDigestPattern.matches(target.archiveSha256) &&
        freeDigestPattern.matches(fingerprint) && freeNoncePattern.matches(challenge) && freeNoncePattern.matches(nonce))
    return listOf("SyriacPlatform/Occasions/FreeDownloadRequest/v1", storeAppId, fingerprint,
        target.channel.name, target.catalogSequence.toString(), target.revision.packageId,
        target.revision.occasionId.toString(), target.revision.contentVersion, target.entitlementId,
        target.releaseNumber.toString(), target.archiveSha256, challenge, nonce)
        .joinToString("\n").encodeToByteArray()
}

/** Separate HTTPS routes, not the paid endpoint. No billing or receipt fields. */
internal interface FreeOccasionDownloadEndpoint {
    suspend fun challenge(body: ByteArray): String?
    suspend fun submit(body: ByteArray): ByteArray?
}

/** Obtains only a temporary exact free archive URL, not ownership or a
 * permanent link. Bind the already-enrolled installation key, never create
 * a replacement key implicitly. The server independently authorizes the free
 * target and installation; local selection alone is not authority. */
internal class FreeOccasionDownloadGrantClient(
    private val storeAppId: String,
    private val expectedFingerprint: String,
    private val openExistingKey: () -> OccasionInstallationKeySigner?,
    private val crypto: OccasionInstallationProofCrypto,
    private val requestNonce: () -> String,
    private val endpoint: FreeOccasionDownloadEndpoint,
    private val expectedR2Host: String,
    private val expectedBucket: String,
    private val nowEpochSeconds: () -> Long,
    private val channel: DistributionChannel = DistributionChannel.SANDBOX
) {
    init {
        requireFreeAppId(storeAppId, channel)
        require(freeDigestPattern.matches(expectedFingerprint))
        require(Regex("[a-f0-9]{32}\\.r2\\.cloudflarestorage\\.com").matches(expectedR2Host))
        requireFreeArchiveBucket(channel, expectedBucket)
    }

    suspend fun request(selection: RemoteOccasionArchiveSelection): String {
        try {
            val target = selection.target
            require(selection.accessType == OccasionAccessType.FREE && target.channel == channel)
            RemoteArchiveLimits().requireArtifact(selection.artifact)
            val signer = requireNotNull(openExistingKey())
            val key = signer.publicKeySpki().copyOf()
            require(key.size == 91 && crypto.publicKeyFingerprint(key.copyOf()) == expectedFingerprint)
            val spki = entitlementBytesHex(key)
            val nonce = requestNonce()
            // Validate the frame before the first outbound request.
            freeDownloadProofInput(storeAppId, target, expectedFingerprint, "0".repeat(64), nonce)
            val targetJson = paidDownloadTargetJson(target)
            val issue = buildJsonObject {
                put("target", targetJson)
                put("publicKeySpki", spki)
                put("requestNonce", nonce)
            }.toString().encodeToByteArray()
            val challenge = requireNotNull(endpoint.challenge(issue))
            val message = freeDownloadProofInput(storeAppId, target, expectedFingerprint, challenge, nonce)
            val signature = signer.signInstallationProof(message.copyOf()).copyOf()
            require(signature.size in 8..80 && crypto.verify(key.copyOf(), message.copyOf(), signature.copyOf()))
            val submitted = buildJsonObject {
                put("target", targetJson)
                put("publicKeySpki", spki)
                put("requestNonce", nonce)
                put("challenge", challenge)
                put("signature", entitlementBytesHex(signature))
            }.toString().encodeToByteArray()
            return verifiedFreeDownloadUrl(requireNotNull(endpoint.submit(submitted)), target,
                expectedFingerprint, nonce, expectedR2Host, expectedBucket, nowEpochSeconds())
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            throw IllegalArgumentException("Free archive grant refused or invalid.")
        }
    }
}

/** A refused request never invokes staging, and there is no bundled/public
 * archive fallback. The existing guarded installer rechecks current signed
 * catalog rights before committing any verified staged files. */
internal class FreeOccasionArchiveAcquirer(
    private val grantClient: FreeOccasionDownloadGrantClient,
    private val stageExact: suspend (RemoteOccasionArchiveSelection, String) -> StagedOccasionSnapshot
) {
    suspend fun stage(selection: RemoteOccasionArchiveSelection): StagedOccasionSnapshot {
        val url = grantClient.request(selection)
        return stageExact(selection, url)
    }
}
