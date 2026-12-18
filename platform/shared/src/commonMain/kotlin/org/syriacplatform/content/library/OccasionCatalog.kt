package org.syriacplatform.content.library

import kotlinx.serialization.Serializable

/**
 * Exact identity of one package revision in the single author namespace.
 * contentVersion is an equality token, not an ordered version number.
 * Numeric Occasion ID is serialized as a Long (like durable favorite IDs).
 */
@Serializable
data class OccasionPackageRevision(
    val packageId: String,
    val occasionId: Long,
    val contentVersion: String
) {
    init { validate() }

    internal fun validate() {
        require(packageId.isNotBlank() && packageId == packageId.trim()) { "Invalid logical package ID." }
        require(occasionId > 0) { "Invalid Occasion ID." }
        require(contentVersion.isNotBlank() && contentVersion == contentVersion.trim()) {
            "Invalid content revision."
        }
    }

    internal fun sameIdentity(other: OccasionPackageRevision): Boolean =
        packageId == other.packageId && occasionId == other.occasionId

    internal fun overlapsIdentity(other: OccasionPackageRevision): Boolean =
        packageId == other.packageId || occasionId == other.occasionId
}

/**
 * Metadata supplied by a catalog, not proof of an installed or validated
 * package. The caller supplies explicit display order; IDs and hashes are
 * never used to infer liturgical order or update direction.
 */
data class OccasionCatalogEntry(
    val revision: OccasionPackageRevision,
    val title: String,
    val authoredSort: Long? = null,
    val byteSize: Long? = null
) {
    init {
        require(title.isNotBlank()) { "Catalog title is required." }
        require(byteSize == null || byteSize > 0) { "Invalid catalog package size." }
    }
}

/**
 * A committed local installation record. The opaque root token names an
 * immutable app-owned snapshot; it is not a path, URL, or package ID.
 * The manager must validate the package/files before calling the registry.
 * The display title is a cached snapshot, not authoritative liturgical data.
 */
@Serializable
data class InstalledOccasionRecord(
    val revision: OccasionPackageRevision,
    val rootToken: String,
    val displayTitle: String
) {
    init { validate() }

    internal fun validate() {
        revision.validate()
        // A platform-generated 128-bit token (lower-case hex without hyphens).
        // Reject path separators, traversal, absolute paths and arbitrary names.
        require(isOccasionSnapshotToken(rootToken)) {
            "Invalid installed snapshot token."
        }
        require(displayTitle.isNotBlank()) { "Installed display title is required." }
    }
}

/** DifferentRevision deliberately makes no claim that the available revision is newer. */
enum class OccasionCatalogStatus {
    Available,
    Installed,
    DifferentRevision,
    IdentityConflict,
    InstalledNotListed
}

data class OccasionCatalogRow(
    val available: OccasionCatalogEntry?,
    val installed: InstalledOccasionRecord?,
    val status: OccasionCatalogStatus,
    val conflictingInstallations: List<InstalledOccasionRecord> = emptyList()
)

/**
 * Pure catalog/registry projection. Offline installed rows remain visible
 * when their catalog is absent, and conflicting identities are never treated
 * as a match. Catalog list order is explicit; offline-only rows follow
 * committed registry order.
 */
fun occasionCatalogRows(
    available: List<OccasionCatalogEntry>,
    installed: List<InstalledOccasionRecord>
): List<OccasionCatalogRow> {
    require(available.distinctBy { it.revision.packageId }.size == available.size) {
        "Duplicate catalog package ID."
    }
    require(available.distinctBy { it.revision.occasionId }.size == available.size) {
        "Duplicate catalog Occasion ID."
    }
    validateInstalledOccasions(installed)
    val listed = available.map { entry ->
        val related = installed.filter { it.revision.overlapsIdentity(entry.revision) }
        val match = related.singleOrNull()?.takeIf { it.revision.sameIdentity(entry.revision) }
        when {
            match != null -> OccasionCatalogRow(entry, match,
                if (match.revision == entry.revision) OccasionCatalogStatus.Installed
                else OccasionCatalogStatus.DifferentRevision)
            related.isNotEmpty() -> OccasionCatalogRow(entry, null, OccasionCatalogStatus.IdentityConflict, related)
            else -> OccasionCatalogRow(entry, null, OccasionCatalogStatus.Available)
        }
    }
    return listed + installed.filter { record ->
        available.none { it.revision.sameIdentity(record.revision) }
    }.map { record -> OccasionCatalogRow(null, record, OccasionCatalogStatus.InstalledNotListed) }
}

internal fun validateInstalledOccasions(records: List<InstalledOccasionRecord>) {
    records.forEach { it.validate() }
    require(records.distinctBy { it.revision.packageId }.size == records.size) {
        "Duplicate installed package ID."
    }
    require(records.distinctBy { it.revision.occasionId }.size == records.size) {
        "Duplicate installed Occasion ID."
    }
    require(records.distinctBy { it.rootToken }.size == records.size) {
        "Duplicate installed snapshot token."
    }
}

internal fun isOccasionSnapshotToken(value: String): Boolean =
    value.length == 32 && value.all { it in '0'..'9' || it in 'a'..'f' }
