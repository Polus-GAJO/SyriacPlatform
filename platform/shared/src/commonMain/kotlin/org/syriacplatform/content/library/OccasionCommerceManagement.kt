package org.syriacplatform.content.library

/** Screen actions carry exact immutable catalog/registry identities, never an URL,
 * price, token or locally created entitlement. Runtime rechecks against a fresh
 * snapshot under its owner lock before every action. */
internal sealed interface OccasionCommerceManagementAction {
    data class Download(val target: RemoteOccasionDownloadTarget) : OccasionCommerceManagementAction
    data class Update(val previous: InstalledOccasionRecord, val target: RemoteOccasionDownloadTarget) : OccasionCommerceManagementAction
    data class Remove(val previous: InstalledOccasionRecord) : OccasionCommerceManagementAction
    data class Verify(val revision: OccasionPackageRevision, val operation: OccasionAuthorityOperation) : OccasionCommerceManagementAction
}

internal data class OccasionCommerceManagementRow(
    val source: RemoteOccasionCommerceRow,
    val acquisition: OccasionCommerceManagementAction?,
    val remove: OccasionCommerceManagementAction.Remove?,
    val verify: OccasionCommerceManagementAction.Verify?
) {
    val row get() = source.row
}

internal data class OccasionCommerceManagementSnapshot(
    val rows: List<OccasionCommerceManagementRow>,
    val admitted: Set<OccasionPackageRevision>
) {
    /** A download/update from a preceding catalog generation or removal of
     * a changed record fails even if the logical Occasion ID remains the same.
     * Verification may remain available for the same exact retained revision. */
    fun permits(action: OccasionCommerceManagementAction): Boolean =
        rows.any { action == it.acquisition || action == it.remove || action == it.verify }
}

internal enum class OccasionCommerceManagementOutcome {
    COMPLETED, NO_NEW_DECISION, REFUSED
}

/** UI affordance only; acquisition still requires the trusted exact-target
 * runtime and, for paid products, a newly verified authority grant. No price
 * or buy button until a separately reviewed native checkout port exists. */
internal fun commerceManagementRow(source: RemoteOccasionCommerceRow): OccasionCommerceManagementRow {
    val row = source.row
    val target = source.target?.takeIf { it.revision == row.available?.revision }
    val eligible = source.availableAccess == RemoteOccasionReadAccess.FREE ||
        source.availableAccess == RemoteOccasionReadAccess.OWNED
    val acquisition = if (eligible && target != null) when (row.status) {
        OccasionCatalogStatus.Available -> OccasionCommerceManagementAction.Download(target)
        OccasionCatalogStatus.DifferentRevision -> row.installed?.let {
            OccasionCommerceManagementAction.Update(it, target)
        }
        else -> null
    } else null
    val verify = source.reconciliationRevision?.takeIf {
        row.status != OccasionCatalogStatus.IdentityConflict &&
            it == (row.installed?.revision ?: row.available?.revision) &&
            source.access != RemoteOccasionReadAccess.FREE
    }?.let {
        val operation = if (source.access == RemoteOccasionReadAccess.UNKNOWN)
            OccasionAuthorityOperation.CLAIM else OccasionAuthorityOperation.RECHECK
        OccasionCommerceManagementAction.Verify(it, operation)
    }
    return OccasionCommerceManagementRow(source, acquisition,
        row.installed?.let { OccasionCommerceManagementAction.Remove(it) }, verify)
}
