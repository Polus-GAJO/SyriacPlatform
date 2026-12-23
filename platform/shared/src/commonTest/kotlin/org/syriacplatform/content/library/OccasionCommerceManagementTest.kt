package org.syriacplatform.content.library

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OccasionCommerceManagementTest {
    private val revision = OccasionPackageRevision("org.syriacplatform.sandbox.occasion.370", 370, "sha256:" + "a".repeat(64))
    private val previousRevision = revision.copy(contentVersion = "sha256:" + "b".repeat(64))
    private val entry = OccasionCatalogEntry(revision, "Test rite")
    private val old = InstalledOccasionRecord(previousRevision, "c".repeat(32), "Test rite")
    private val target = RemoteOccasionDownloadTarget(DistributionChannel.SANDBOX, 2, revision,
        "test-370", 2, "sha256:" + "d".repeat(64))
    private val metadata = OccasionPurchaseMetadata(OccasionPurchaseBinding(CommerceStoreProduct(
        DistributionChannel.SANDBOX, CommerceStore.GOOGLE_PLAY, "org.syriacplatform.sandbox.commerce",
        "test_370", StorePurchaseKind.NON_CONSUMABLE), revision.packageId, revision.occasionId, "test-370"), true)

    private fun available(access: RemoteOccasionReadAccess, target: RemoteOccasionDownloadTarget? = this.target,
                          canVerify: Boolean = access != RemoteOccasionReadAccess.FREE) =
        commerceManagementRow(RemoteOccasionCommerceRow(
            OccasionCatalogRow(entry, null, OccasionCatalogStatus.Available),
            access, if (access == RemoteOccasionReadAccess.FREE) null else metadata,
            access, target, revision.takeIf { canVerify }))

    @Test
    fun onlyFreeAndVerifiedOwnedCanRequestDownloadAndMetadataDoesNotGrantAccess() {
        for (access in RemoteOccasionReadAccess.entries) {
            val row = available(access)
            if (access == RemoteOccasionReadAccess.FREE || access == RemoteOccasionReadAccess.OWNED)
                assertEquals(OccasionCommerceManagementAction.Download(target), row.acquisition)
            else assertNull(row.acquisition)
            if (access == RemoteOccasionReadAccess.FREE) assertNull(row.verify)
            else assertEquals(OccasionCommerceManagementAction.Verify(revision,
                if (access == RemoteOccasionReadAccess.UNKNOWN) OccasionAuthorityOperation.CLAIM
                else OccasionAuthorityOperation.RECHECK), row.verify)
        }
        assertNull(available(RemoteOccasionReadAccess.OWNED, null).acquisition)
        assertNull(available(RemoteOccasionReadAccess.OWNED, target.copy(revision = previousRevision)).acquisition)
        assertNull(available(RemoteOccasionReadAccess.UNKNOWN, canVerify = false).verify)
    }

    @Test
    fun staleCatalogGenerationAndRemovedRecordCannotReuseSelection() {
        val before = available(RemoteOccasionReadAccess.OWNED)
        val current = available(RemoteOccasionReadAccess.OWNED, target.copy(catalogSequence = 3))
        val snapshot = OccasionCommerceManagementSnapshot(listOf(current), emptySet())
        assertFalse(snapshot.permits(requireNotNull(before.acquisition)))
        assertTrue(snapshot.permits(requireNotNull(current.acquisition)))
        assertFalse(OccasionCommerceManagementSnapshot(listOf(available(RemoteOccasionReadAccess.SUSPENDED)),
            emptySet()).permits(requireNotNull(current.acquisition)))
        assertFalse(snapshot.permits(OccasionCommerceManagementAction.Remove(old)))
    }

    @Test
    fun replacementNeedsSelectedAvailableRightAndExactRecordAndOmittedRowCannotDownload() {
        fun replacement(availableAccess: RemoteOccasionReadAccess) = commerceManagementRow(RemoteOccasionCommerceRow(
            OccasionCatalogRow(entry, old, OccasionCatalogStatus.DifferentRevision),
            RemoteOccasionReadAccess.OWNED, metadata, availableAccess, target, previousRevision))
        assertNull(replacement(RemoteOccasionReadAccess.UNKNOWN).acquisition)
        val row = replacement(RemoteOccasionReadAccess.OWNED)
        val update = assertIs<OccasionCommerceManagementAction.Update>(row.acquisition)
        assertEquals(old, update.previous)
        assertEquals(target, update.target)
        val snapshot = OccasionCommerceManagementSnapshot(listOf(row), setOf(previousRevision))
        assertFalse(snapshot.permits(update.copy(previous = old.copy(rootToken = "e".repeat(32)))))
        assertTrue(snapshot.permits(OccasionCommerceManagementAction.Remove(old)))

        val omitted = commerceManagementRow(RemoteOccasionCommerceRow(
            OccasionCatalogRow(null, old, OccasionCatalogStatus.InstalledNotListed),
            RemoteOccasionReadAccess.SUSPENDED, null, null, null, previousRevision))
        assertNull(omitted.acquisition)
        assertEquals(OccasionCommerceManagementAction.Verify(previousRevision, OccasionAuthorityOperation.RECHECK), omitted.verify)
        assertEquals(OccasionCommerceManagementAction.Remove(old), omitted.remove)
    }

    @Test
    fun identityConflictDoesNotOfferAcquisitionOrVerification() {
        val conflict = commerceManagementRow(RemoteOccasionCommerceRow(
            OccasionCatalogRow(entry, null, OccasionCatalogStatus.IdentityConflict, listOf(old)),
            RemoteOccasionReadAccess.OWNED, metadata, RemoteOccasionReadAccess.OWNED, target, revision))
        assertNull(conflict.acquisition)
        assertNull(conflict.verify)
        assertNull(conflict.remove)
    }

    @Test
    fun checkoutCandidatesAreExactUnknownCurrentUninstalledPaidTargetsOnly() {
        val unknown = available(RemoteOccasionReadAccess.UNKNOWN).source
        assertEquals(target, commerceCheckoutTarget(unknown))
        for (status in RemoteOccasionReadAccess.entries.filter { it != RemoteOccasionReadAccess.UNKNOWN }) {
            assertNull(commerceCheckoutTarget(available(status).source))
        }
        assertNull(commerceCheckoutTarget(unknown.copy(availableAccess = RemoteOccasionReadAccess.OWNED)))
        assertNull(commerceCheckoutTarget(unknown.copy(purchaseMetadata = null)))
        assertNull(commerceCheckoutTarget(unknown.copy(purchaseMetadata = metadata.copy(offeredByCatalog = false))))
        assertNull(commerceCheckoutTarget(unknown.copy(target = target.copy(revision = previousRevision))))
        assertNull(commerceCheckoutTarget(unknown.copy(target = target.copy(entitlementId = "wrong-right"))))
        assertNull(commerceCheckoutTarget(unknown.copy(reconciliationRevision = null)))
        assertNull(commerceCheckoutTarget(unknown.copy(row = OccasionCatalogRow(entry, old, OccasionCatalogStatus.DifferentRevision))))
        assertNull(commerceCheckoutTarget(unknown.copy(row = OccasionCatalogRow(entry, null, OccasionCatalogStatus.IdentityConflict, listOf(old)))))
        // Metadata and an eligible target by themselves do not turn on checkout.
        assertTrue(OccasionCommerceManagementSnapshot(listOf(commerceManagementRow(unknown)), emptySet())
            .checkoutTargets.isEmpty())
        assertNull(commerceManagementRow(unknown).acquisition)
    }
}
