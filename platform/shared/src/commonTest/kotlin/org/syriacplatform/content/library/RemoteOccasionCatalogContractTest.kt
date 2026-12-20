package org.syriacplatform.content.library

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RemoteOccasionCatalogContractTest {
    private fun hash(digit: Char) = "sha256:" + digit.toString().repeat(64)

    private fun entry(id: Long, order: Long = id, paid: Boolean = true) = RemoteOccasionEntry(
        revision = OccasionPackageRevision("org.syriacplatform.sandbox.occasion.$id", id, hash('a')),
        entitlementId = "sandbox-occasion-$id",
        title = "Fixture $id",
        displayOrder = order,
        releaseNumber = 1,
        artifact = RemoteOccasionArtifact(OccasionArchiveFormat.ZIP, hash('b'), 1024, 2048),
        compatibility = RemoteOccasionCompatibility("1", "1.0.0"),
        accessType = if (paid) OccasionAccessType.PAID else OccasionAccessType.FREE,
        availability = RemoteOccasionAvailability.AVAILABLE,
        androidProductId = if (paid) "fixture_occasion_$id" else null,
        iosProductId = if (paid) "fixture.occasion.$id" else null
    )

    private fun catalog(vararg entries: RemoteOccasionEntry, sequence: Long = 1) =
        RemoteOccasionCatalog(1, DistributionChannel.SANDBOX, sequence, entries.toList())

    @Test
    fun roundTripExplicitOrderAndExactDownloadTarget() {
        val a = entry(370, order = 30, paid = false)
        val b = entry(378, order = 10)
        val c = entry(379, order = 20)
        val d = entry(380, order = 0).copy(availability = RemoteOccasionAvailability.WITHDRAWN)
        val original = catalog(a, b, c, d)
        val raw = Json.encodeToString(RemoteOccasionCatalog.serializer(), original)
        val decoded = decodeRemoteOccasionCatalog(raw)
        assertEquals(original, decoded)
        assertEquals(listOf(378L, 379L, 370L), decoded.orderedAvailableEntries().map { it.revision.occasionId })
        assertEquals(a.revision, a.toLocalCatalogEntry().revision)
        assertEquals(a.artifact.downloadSizeBytes, a.toLocalCatalogEntry().byteSize)
        val target = assertNotNull(decoded.downloadTarget(b.revision))
        assertEquals(b.revision, target.revision)
        assertEquals(b.entitlementId, target.entitlementId)
        assertEquals(b.artifact.archiveSha256, target.archiveSha256)
        assertEquals(b.releaseNumber, target.releaseNumber)
        assertEquals(DistributionChannel.SANDBOX, target.channel)
        assertEquals(1L, target.catalogSequence)
        assertNull(decoded.downloadTarget(d.revision))
        assertNull(decoded.downloadTarget(b.revision.copy(contentVersion = hash('c'))))
        assertFails { decodeRemoteOccasionCatalog(raw.replaceFirst("{", "{\"unexpectedPrice\":10,")) }
        println("REMOTE CATALOG ROUND TRIP / TARGET OK")
    }

    @Test
    fun rejectInvalidMetadataAndConflictingIdentities() {
        val a = entry(370)
        val b = entry(378)
        assertFailsWith<IllegalArgumentException> { a.copy(revision = a.revision.copy(contentVersion = "legacy")) }
        assertFailsWith<IllegalArgumentException> { a.artifact.copy(archiveSha256 = "not-a-hash") }
        assertFailsWith<IllegalArgumentException> { a.artifact.copy(downloadSizeBytes = 0) }
        assertFailsWith<IllegalArgumentException> { a.artifact.copy(installedSizeBytes = -1) }
        assertFailsWith<IllegalArgumentException> { a.copy(entitlementId = "../invalid") }
        assertFailsWith<IllegalArgumentException> { a.copy(releaseNumber = 0) }
        assertFailsWith<IllegalArgumentException> { a.copy(androidProductId = null, iosProductId = null) }
        assertFailsWith<IllegalArgumentException> { catalog(a, b.copy(entitlementId = a.entitlementId)) }
        assertFailsWith<IllegalArgumentException> { catalog(a, b.copy(revision = b.revision.copy(occasionId = a.revision.occasionId))) }
        assertFailsWith<IllegalArgumentException> { catalog(a, b.copy(revision = b.revision.copy(packageId = a.revision.packageId))) }
        assertFailsWith<IllegalArgumentException> { catalog(a, b.copy(androidProductId = a.androidProductId)) }
        assertFailsWith<IllegalArgumentException> { catalog(a, b.copy(iosProductId = a.iosProductId)) }
        assertFailsWith<IllegalArgumentException> { catalog(a, b.copy(displayOrder = a.displayOrder)) }
        assertFailsWith<IllegalArgumentException> { catalog(a).copy(schemaVersion = 2) }
        assertFailsWith<IllegalArgumentException> { catalog(a, sequence = 0) }
        val preview = a.copy(revision = a.revision.copy(packageId = "org.syriacplatform.preview.occasion370"))
        assertFailsWith<IllegalArgumentException> { catalog(preview).copy(channel = DistributionChannel.PRODUCTION) }
        assertFailsWith<IllegalArgumentException> { catalog(a).copy(channel = DistributionChannel.PRODUCTION) }
        println("REMOTE CATALOG INVALID METADATA REJECTED")
    }

    @Test
    fun acceptNewRevisionWithoutChangingOwnershipOrInstallation() {
        val old = entry(379)
        val next = old.copy(
            revision = old.revision.copy(contentVersion = hash('c')),
            releaseNumber = 2,
            artifact = old.artifact.copy(archiveSha256 = hash('d'))
        )
        val previous = catalog(old)
        val successor = catalog(next, sequence = 2)
        requireRemoteCatalogSuccessor(previous, successor)
        assertEquals(old.entitlementId, next.entitlementId)
        assertEquals(old.androidProductId, next.androidProductId)
        assertNull(successor.downloadTarget(old.revision))
        val installed = InstalledOccasionRecord(old.revision, "1".repeat(32), old.title)
        val rows = occasionCatalogRows(successor.orderedAvailableEntries().map { it.toLocalCatalogEntry() }, listOf(installed))
        assertEquals(OccasionCatalogStatus.DifferentRevision, rows.single().status)
        assertEquals(installed, rows.single().installed)
        // A newer catalog can change presentation, not the release artifact.
        requireRemoteCatalogSuccessor(successor, catalog(next.copy(title = "Corrected display title"), sequence = 3))
        requireRemoteCatalogSuccessor(successor, successor)
        println("REMOTE CATALOG INDEPENDENT UPDATE OK")
    }

    @Test
    fun correctedTitleKeepsInstallationAndArtifactIdentity() {
        val old = entry(370, paid = false).copy(title = "Development Preview")
        val authored = "ܛܟܣܐ"
        val corrected = old.copy(title = authored)
        val before = catalog(old)
        val after = catalog(corrected, sequence = 2)
        requireRemoteCatalogSuccessor(before, after)
        val roundTrip = decodeRemoteOccasionCatalog(Json.encodeToString(RemoteOccasionCatalog.serializer(), after))
        val rows = roundTrip.orderedAvailableEntries().map { it.toLocalCatalogEntry() }
        assertEquals(authored, rows.single().title)
        assertEquals(OccasionCatalogStatus.Available, occasionCatalogRows(rows, emptyList()).single().status)
        val record = InstalledOccasionRecord(old.revision, "1".repeat(32), authored)
        val installed = occasionCatalogRows(rows, listOf(record)).single()
        assertEquals(OccasionCatalogStatus.Installed, installed.status)
        assertEquals(record, installed.installed)
        assertEquals(before.downloadTarget(old.revision)?.copy(catalogSequence = 2), after.downloadTarget(old.revision))
        println("REMOTE CATALOG AUTHORED TITLE / SAME INSTALLATION OK")
    }

    @Test
    fun rejectRollbackArtifactMutationAndIdentityRemapping() {
        val old = entry(379).copy(releaseNumber = 2)
        val previous = catalog(old, sequence = 5)
        fun rejected(next: RemoteOccasionCatalog) =
            assertFailsWith<IllegalArgumentException> { requireRemoteCatalogSuccessor(previous, next) }
        rejected(catalog(old, sequence = 4))
        rejected(catalog(old.copy(title = "Changed"), sequence = 5))
        rejected(catalog(old.copy(releaseNumber = 1), sequence = 6))
        rejected(catalog(old.copy(artifact = old.artifact.copy(archiveSha256 = hash('d'))), sequence = 6))
        rejected(catalog(old.copy(releaseNumber = 3, artifact = old.artifact.copy(archiveSha256 = hash('d'))), sequence = 6))
        rejected(catalog(old.copy(entitlementId = "unrelated-right"), sequence = 6))
        rejected(catalog(old.copy(androidProductId = "another_product"), sequence = 6))
        rejected(catalog(old.copy(iosProductId = null), sequence = 6))
        rejected(catalog(entry(380).copy(androidProductId = old.androidProductId), sequence = 6))
        rejected(catalog(old.copy(accessType = OccasionAccessType.FREE), sequence = 6))
        val productionEntry = entry(380).let { e ->
            e.copy(revision = e.revision.copy(packageId = "org.syriacplatform.occasion.380"))
        }
        rejected(catalog(productionEntry, sequence = 6).copy(channel = DistributionChannel.PRODUCTION))
        println("REMOTE CATALOG ROLLBACK / REMAPPING REJECTED")
    }

    @Test
    fun laterStoreMappingCanBeAddedWithoutReplacingExistingMapping() {
        val androidOnly = entry(379).copy(iosProductId = null)
        val bothStores = androidOnly.copy(iosProductId = "fixture.occasion.379")
        requireRemoteCatalogSuccessor(catalog(androidOnly), catalog(bothStores, sequence = 2))
        assertEquals(androidOnly.entitlementId, bothStores.entitlementId)
        assertEquals(androidOnly.revision, bothStores.revision)
    }

    @Test
    fun offlinePolicyPreservesVerifiedOwnershipButNeverCreatesIt() {
        val verified = PaidDeviceLicenseStatus.VERIFIED_FOR_THIS_INSTALLATION
        val missing = PaidDeviceLicenseStatus.NOT_VERIFIED
        for (state in PaidEntitlementState.entries) {
            assertEquals(state, reconcilePaidEntitlement(state, PaidEntitlementCheck.INDETERMINATE))
            assertFalse(canReadInstalledPaidOccasion(state, missing))
            assertEquals(state == PaidEntitlementState.OWNED, canReadInstalledPaidOccasion(state, verified))
        }
        val bought = reconcilePaidEntitlement(PaidEntitlementState.UNKNOWN, PaidEntitlementCheck.CONFIRMED_OWNED)
        assertTrue(canReadInstalledPaidOccasion(bought, verified))
        assertFalse(canReadInstalledPaidOccasion(bought, missing))
        val revoked = reconcilePaidEntitlement(bought, PaidEntitlementCheck.CONFIRMED_DENIED)
        assertFalse(canReadInstalledPaidOccasion(revoked, verified))
        val afterNetworkFailure = reconcilePaidEntitlement(revoked, PaidEntitlementCheck.INDETERMINATE)
        assertFalse(canReadInstalledPaidOccasion(afterNetworkFailure, verified))
        val restored = reconcilePaidEntitlement(afterNetworkFailure, PaidEntitlementCheck.CONFIRMED_OWNED)
        assertTrue(canReadInstalledPaidOccasion(restored, verified))
        println("REMOTE PAID OFFLINE / REVOCATION POLICY OK")
    }
}
