package org.syriacplatform.content.library

import java.security.MessageDigest

/** The first internal V4 approval covers exactly the already reviewed signed
 * sequence-1 metadata and archive 370. No future catalog automatically inherits it. */
private const val FIRST_PAYLOAD_SHA256 = "88a1a0ab46f2a6d9c66ba71eb064db76f6f933b05cefc4e79d9d53f049836b8b"
private const val FIRST_FREE_ARCHIVE_SHA256 = "sha256:b81e1fdf4548339097e80f20c33fa328933b55156a222fb2f4e43ebaeb5c7672"

internal fun requireFirstFreeLibraryHistory(history: List<OccasionCatalogEnvelope>) {
    val envelope = history.single()
    require(entitlementBytesHex(MessageDigest.getInstance("SHA-256").digest(envelope.payload())) == FIRST_PAYLOAD_SHA256)
    // Existing publisher verification and full history authentication MUST
    // still follow this exact-payload scope check before any durable write.
}

internal fun isFirstFreeLibraryTarget(target: RemoteOccasionDownloadTarget): Boolean =
    target.channel == DistributionChannel.PRODUCTION && target.catalogSequence == 1L &&
        target.revision.occasionId == 370L && target.revision.packageId == "org.syriacplatform.occasion370" &&
        target.entitlementId == "occasion-370" && target.releaseNumber == 1L &&
        target.archiveSha256 == FIRST_FREE_ARCHIVE_SHA256
