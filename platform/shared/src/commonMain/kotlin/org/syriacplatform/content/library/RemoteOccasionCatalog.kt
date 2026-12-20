package org.syriacplatform.content.library

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Distribution environment, independent of the app version or package schema. */
@Serializable
enum class DistributionChannel { SANDBOX, PRODUCTION }

@Serializable
enum class OccasionAccessType { FREE, PAID }

@Serializable
enum class RemoteOccasionAvailability { AVAILABLE, WITHDRAWN }

@Serializable
enum class OccasionArchiveFormat { ZIP }

/** SHA-256 of the exact downloaded archive, not PackageTraceability's content/media hash. */
@Serializable
data class RemoteOccasionArtifact(
    val format: OccasionArchiveFormat,
    val archiveSha256: String,
    val downloadSizeBytes: Long,
    val installedSizeBytes: Long
) {
    init {
        require(isTraceableRevision(archiveSha256)) { "Invalid archive SHA-256." }
        require(downloadSizeBytes > 0 && installedSizeBytes > 0) { "Invalid artifact sizes." }
    }
}

/** Descriptive preflight metadata; the package loader still checks the actual manifest. */
@Serializable
data class RemoteOccasionCompatibility(
    val targetSchemaVersion: String,
    val minimumCoreVersion: String
) {
    init {
        require(targetSchemaVersion.isNotBlank() && targetSchemaVersion == targetSchemaVersion.trim())
        require(minimumCoreVersion.isNotBlank() && minimumCoreVersion == minimumCoreVersion.trim())
    }
}

/**
 * Metadata only. Product IDs are stable store-specific mappings, not prices or
 * purchase evidence. The common entitlement ID remains independent of content
 * revision and both store mappings. An unavailable store may omit its product ID.
 */
@Serializable
data class RemoteOccasionEntry(
    val revision: OccasionPackageRevision,
    val entitlementId: String,
    val title: String,
    val displayOrder: Long,
    val releaseNumber: Long,
    val artifact: RemoteOccasionArtifact,
    val compatibility: RemoteOccasionCompatibility,
    val accessType: OccasionAccessType,
    val availability: RemoteOccasionAvailability,
    val description: String? = null,
    val androidProductId: String? = null,
    val iosProductId: String? = null
) {
    init {
        require(isDistributionIdentifier(revision.packageId)) { "Invalid distribution package ID." }
        require(isDistributionIdentifier(entitlementId)) { "Invalid entitlement ID." }
        require(isTraceableRevision(revision.contentVersion)) { "Invalid content fingerprint." }
        require(title.isNotBlank()) { "Catalog title is required." }
        require(displayOrder >= 0 && releaseNumber > 0) { "Invalid order or release number." }
        require(androidProductId == null || isDistributionIdentifier(androidProductId)) { "Invalid Android product ID." }
        require(iosProductId == null || isDistributionIdentifier(iosProductId)) { "Invalid iOS product ID." }
        require(accessType != OccasionAccessType.PAID || androidProductId != null || iosProductId != null) {
            "Paid Occasion must have a store product mapping."
        }
    }

    /** Existing management metadata only; this neither authorizes nor installs content. */
    fun toLocalCatalogEntry(): OccasionCatalogEntry = OccasionCatalogEntry(
        revision = revision, title = title, authoredSort = displayOrder,
        byteSize = artifact.downloadSizeBytes
    )
}

/**
 * Remote catalog schema 1. This is the payload, NOT a verified signature.
 * Its decoder validates structure; production callers must authenticate the
 * exact payload, enforce channel and persistent anti-rollback policy before
 * using it. No credentials, permanent download URLs or price strings here.
 */
@Serializable
data class RemoteOccasionCatalog(
    val schemaVersion: Int,
    val channel: DistributionChannel,
    val catalogSequence: Long,
    val entries: List<RemoteOccasionEntry>
) {
    init {
        require(schemaVersion == 1) { "Unsupported remote catalog schema." }
        require(catalogSequence > 0) { "Invalid catalog sequence." }
        requireUnique(entries.map { it.revision.packageId }, "package ID")
        requireUnique(entries.map { it.revision.occasionId }, "Occasion ID")
        requireUnique(entries.map { it.entitlementId }, "entitlement ID")
        requireUnique(entries.map { it.displayOrder }, "display order")
        requireUnique(entries.mapNotNull { it.androidProductId }, "Android product ID")
        requireUnique(entries.mapNotNull { it.iosProductId }, "iOS product ID")
        if (channel == DistributionChannel.PRODUCTION) {
            require(entries.none {
                it.revision.packageId.startsWith("org.syriacplatform.preview.", ignoreCase = true) ||
                    it.revision.packageId.startsWith("org.syriacplatform.sandbox.", ignoreCase = true)
            }) {
                "Preview/sandbox package IDs cannot be published in the production catalog."
            }
        }
    }

    fun orderedAvailableEntries(): List<RemoteOccasionEntry> =
        entries.filter { it.availability == RemoteOccasionAvailability.AVAILABLE }.sortedBy { it.displayOrder }

    /** An exact acquisition request descriptor, NOT a download authorization. */
    fun downloadTarget(revision: OccasionPackageRevision): RemoteOccasionDownloadTarget? {
        val entry = entries.singleOrNull {
            it.revision == revision && it.availability == RemoteOccasionAvailability.AVAILABLE
        } ?: return null
        return RemoteOccasionDownloadTarget(channel, catalogSequence, entry.revision,
            entry.entitlementId, entry.releaseNumber, entry.artifact.archiveSha256)
    }
}

/** The service must independently authorize this exact target and return a scoped grant. */
data class RemoteOccasionDownloadTarget(
    val channel: DistributionChannel,
    val catalogSequence: Long,
    val revision: OccasionPackageRevision,
    val entitlementId: String,
    val releaseNumber: Long,
    val archiveSha256: String
)

private val remoteCatalogJson = Json {
    ignoreUnknownKeys = false
    isLenient = false
}

/** Strict structural decode only. Does not authenticate a publisher or grant access. */
fun decodeRemoteOccasionCatalog(payload: String): RemoteOccasionCatalog =
    remoteCatalogJson.decodeFromString<RemoteOccasionCatalog>(payload)

/**
 * Check adjacent authenticated catalog payloads before accepting a refresh.
 * This is a structural invariant, not signature or persistent replay protection.
 * A future trusted history must remember identities/releases even across absences.
 */
fun requireRemoteCatalogSuccessor(previous: RemoteOccasionCatalog, next: RemoteOccasionCatalog) {
    require(previous.channel == next.channel) { "Catalog channel changed." }
    require(next.catalogSequence >= previous.catalogSequence) { "Catalog sequence rollback." }
    if (next.catalogSequence == previous.catalogSequence) {
        require(next == previous) { "Same catalog sequence has different payload." }
        return
    }
    val priorByOccasion = previous.entries.associateBy { it.revision.occasionId }
    val priorByPackage = previous.entries.associateBy { it.revision.packageId }
    val priorByEntitlement = previous.entries.associateBy { it.entitlementId }
    val priorByAndroid = previous.entries.mapNotNull { e -> e.androidProductId?.let { it to e } }.toMap()
    val priorByIos = previous.entries.mapNotNull { e -> e.iosProductId?.let { it to e } }.toMap()
    for (entry in next.entries) {
        val matches = listOfNotNull(priorByOccasion[entry.revision.occasionId],
            priorByPackage[entry.revision.packageId], priorByEntitlement[entry.entitlementId],
            entry.androidProductId?.let { priorByAndroid[it] }, entry.iosProductId?.let { priorByIos[it] })
        for (old in matches) {
            requireRemoteOccasionEntrySuccessor(old, entry)
        }
    }
}

/** Reused by authenticated catalog history, including previously omitted entries. */
internal fun requireRemoteOccasionEntrySuccessor(old: RemoteOccasionEntry, entry: RemoteOccasionEntry) {
    require(old.revision.sameIdentity(entry.revision) && old.entitlementId == entry.entitlementId) {
        "Previously assigned identity cannot be remapped."
    }
    require(old.androidProductId == null || old.androidProductId == entry.androidProductId) {
        "Android product mapping changed."
    }
    require(old.iosProductId == null || old.iosProductId == entry.iosProductId) {
        "iOS product mapping changed."
    }
    // Conversion needs a separate policy preserving already granted rights.
    require(old.accessType == entry.accessType) { "Access-type migration requires a separate policy." }
    require(entry.releaseNumber >= old.releaseNumber) { "Occasion release rollback." }
    if (entry.releaseNumber == old.releaseNumber || entry.revision == old.revision ||
        entry.artifact.archiveSha256 == old.artifact.archiveSha256) {
        require(entry.revision == old.revision && entry.artifact == old.artifact &&
            entry.compatibility == old.compatibility) {
            "Existing release/content fingerprint cannot refer to different bytes or compatibility."
        }
    }
}

internal fun isDistributionIdentifier(value: String): Boolean =
    value.length in 1..128 && isAsciiLetterOrDigit(value.first()) &&
        value.all { isAsciiLetterOrDigit(it) || it in "._-" } && ".." !in value

private fun isAsciiLetterOrDigit(value: Char): Boolean =
    value in 'a'..'z' || value in 'A'..'Z' || value in '0'..'9'

private fun <T> requireUnique(values: List<T>, name: String) {
    require(values.toSet().size == values.size) { "Duplicate remote catalog $name." }
}
