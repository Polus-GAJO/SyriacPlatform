package org.syriacplatform.content.library

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OccasionCommerceContractTest {
    private fun hash(digit: Char) = "sha256:" + digit.toString().repeat(64)

    private fun entry(id: Long = 370) = RemoteOccasionEntry(
        OccasionPackageRevision("org.syriacplatform.sandbox.occasion.$id", id, hash('a')),
        "sandbox-right-$id", "Fixture $id", id, 1,
        RemoteOccasionArtifact(OccasionArchiveFormat.ZIP, hash('b'), 1024, 2048),
        RemoteOccasionCompatibility("1", "1.0.0"),
        OccasionAccessType.PAID, RemoteOccasionAvailability.AVAILABLE,
        androidProductId = "fixture_occasion_$id", iosProductId = "fixture.occasion.$id"
    )

    private fun catalog(vararg entries: RemoteOccasionEntry, sequence: Long = 1) =
        RemoteOccasionCatalog(1, DistributionChannel.SANDBOX, sequence, entries.toList())

    private val appId = "org.syriacplatform.commerce.fixture"
    private fun metadata(
        sourceCatalog: RemoteOccasionCatalog = catalog(entry()),
        store: CommerceStore = CommerceStore.GOOGLE_PLAY,
        id: Long = 370
    ) = paidOccasionPurchaseMetadata(sourceCatalog, id, store, appId)

    private fun scope() = PaidOccasionInstallationScope(assertNotNull(metadata()).binding, hash('c'))
    private fun owned(scope: PaidOccasionInstallationScope, seq: Long = 1) =
        ScopedPaidOccasionDecision(scope, seq, PaidEntitlementCheck.CONFIRMED_OWNED)
    private fun denied(scope: PaidOccasionInstallationScope, seq: Long = 2) =
        ScopedPaidOccasionDecision(scope, seq, PaidEntitlementCheck.CONFIRMED_DENIED)
    private fun license(d: ScopedPaidOccasionDecision) =
        ScopedPaidOccasionLicenseEvidence(d.scope, d.decisionSequence)

    @Test
    fun independentStableStoreMappingsAcrossContentRevisions() {
        val old = entry()
        val next = old.copy(title = "Corrected title", releaseNumber = 2,
            revision = old.revision.copy(contentVersion = hash('d')),
            artifact = old.artifact.copy(archiveSha256 = hash('e')))
        val android = assertNotNull(metadata(catalog(old)))
        val ios = assertNotNull(metadata(catalog(old), CommerceStore.APPLE_APP_STORE))
        assertEquals(android, metadata(catalog(next, sequence = 2)))
        assertTrue(android.offeredByCatalog)
        assertEquals(android.binding.entitlementId, ios.binding.entitlementId)
        assertEquals(StorePurchaseKind.NON_CONSUMABLE, android.binding.product.kind)
        assertEquals("fixture_occasion_370", android.binding.product.productId)
        assertEquals("fixture.occasion.370", ios.binding.product.productId)
        assertFalse(android.binding == ios.binding)
        assertFalse(android.binding == assertNotNull(metadata(catalog(entry(379)), id = 379)).binding)
        println("OCCASION COMMERCE STABLE STORE / REVISION MAPPINGS OK")
    }

    @Test
    fun freeMissingMappingWithdrawalAndSubscriptionAreNotNewPaidOffers() {
        val old = entry()
        assertNull(metadata(catalog(old.copy(accessType = OccasionAccessType.FREE))))
        assertNull(metadata(catalog(old.copy(androidProductId = null))))
        assertNull(metadata(catalog()))
        val withdrawn = assertNotNull(metadata(catalog(old.copy(availability = RemoteOccasionAvailability.WITHDRAWN))))
        assertFalse(withdrawn.offeredByCatalog)
        assertEquals(assertNotNull(metadata()).binding, withdrawn.binding)
        assertFailsWith<IllegalArgumentException> {
            withdrawn.binding.copy(product = withdrawn.binding.product.copy(kind = StorePurchaseKind.SUBSCRIPTION))
        }
        assertFailsWith<IllegalArgumentException> { withdrawn.binding.product.copy(storeAppId = "../wrong") }
        assertFailsWith<IllegalArgumentException> { scope().copy(installationKeyFingerprint = "not-a-fingerprint") }
        println("OCCASION COMMERCE FREE / WITHDRAWN / UNSUPPORTED SUBSCRIPTION OK")
    }

    @Test
    fun noOwnershipFromMissingOrIndeterminateEvidence() {
        val expected = scope()
        assertNull(reconcileScopedPaidOccasion(expected, null, null))
        assertFalse(canReadScopedInstalledPaidOccasion(expected, entry().revision, null, null))
        assertFailsWith<IllegalArgumentException> {
            ScopedPaidOccasionDecision(expected, 1, PaidEntitlementCheck.INDETERMINATE)
        }
        val d = owned(expected)
        assertFailsWith<IllegalArgumentException> { reconcileScopedPaidOccasion(expected, null, d) }
        assertFailsWith<IllegalArgumentException> { reconcileScopedPaidOccasion(expected, null, null, license(d)) }
        assertFailsWith<IllegalArgumentException> { d.copy(decisionSequence = 0) }
        println("OCCASION COMMERCE NO OFFLINE / PENDING / UNVERIFIED OWNERSHIP OK")
    }

    @Test
    fun validOwnershipAndCurrentLicenseReadAcrossUpdatesButNotOtherOccasions() {
        val expected = scope()
        val d = owned(expected)
        val accepted = assertNotNull(reconcileScopedPaidOccasion(expected, null, d, license(d)))
        assertEquals(PaidEntitlementState.OWNED, accepted.state)
        assertEquals(accepted, reconcileScopedPaidOccasion(expected, accepted, null))
        assertTrue(canReadScopedInstalledPaidOccasion(expected, entry().revision, accepted, license(d)))
        assertTrue(canReadScopedInstalledPaidOccasion(expected,
            entry().revision.copy(contentVersion = hash('f')), accepted, license(d)))
        assertFalse(canReadScopedInstalledPaidOccasion(expected, entry(379).revision, accepted, license(d)))
        assertFalse(canReadScopedInstalledPaidOccasion(expected, entry().revision, accepted, null))
        assertFalse(canReadScopedInstalledPaidOccasion(expected, entry().revision, accepted,
            license(d).copy(decisionSequence = 2)))
        println("OCCASION COMMERCE OWNED / OFFLINE / REVISION INDEPENDENCE OK")
    }

    @Test
    fun refuseWrongStoreApplicationChannelProductEntitlementAndInstallation() {
        val expected = scope()
        val b = expected.binding
        val p = b.product
        val otherScopes = listOf(
            expected.copy(installationKeyFingerprint = hash('d')),
            expected.copy(binding = b.copy(product = p.copy(channel = DistributionChannel.PRODUCTION))),
            expected.copy(binding = b.copy(product = p.copy(store = CommerceStore.APPLE_APP_STORE))),
            expected.copy(binding = b.copy(product = p.copy(storeAppId = "org.example.other"))),
            expected.copy(binding = b.copy(product = p.copy(productId = "other_product"))),
            expected.copy(binding = b.copy(entitlementId = "another-right")),
            expected.copy(binding = b.copy(packageId = "org.example.other")),
            expected.copy(binding = b.copy(occasionId = 379))
        )
        val d = owned(expected)
        for (other in otherScopes) {
            val otherDecision = owned(other)
            assertFailsWith<IllegalArgumentException> {
                reconcileScopedPaidOccasion(expected, null, otherDecision, license(otherDecision))
            }
            assertFailsWith<IllegalArgumentException> {
                reconcileScopedPaidOccasion(expected, null, d, license(otherDecision))
            }
            assertFailsWith<IllegalArgumentException> {
                reconcileScopedPaidOccasion(other, d, null)
            }
            assertFalse(canReadScopedInstalledPaidOccasion(expected, entry().revision, d, license(otherDecision)))
            assertFalse(canReadScopedInstalledPaidOccasion(other, entry().revision, d, license(d)))
        }
        println("OCCASION COMMERCE CROSS STORE / APP / CHANNEL / DEVICE REFUSED")
    }

    @Test
    fun denyRollbackAndRestoreOnlyWithNewerMatchingLicense() {
        val expected = scope()
        val first = owned(expected)
        val active = assertNotNull(reconcileScopedPaidOccasion(expected, null, first, license(first)))
        assertEquals(active, reconcileScopedPaidOccasion(expected, active, first, license(first)))
        val revoked = denied(expected)
        val suspended = assertNotNull(reconcileScopedPaidOccasion(expected, active, revoked))
        assertEquals(PaidEntitlementState.SUSPENDED, suspended.state)
        assertEquals(suspended, reconcileScopedPaidOccasion(expected, suspended, null))
        assertFalse(canReadScopedInstalledPaidOccasion(expected, entry().revision, suspended, license(first)))
        assertFailsWith<IllegalArgumentException> {
            reconcileScopedPaidOccasion(expected, suspended, first, license(first))
        }
        val conflicting = owned(expected, seq = 2)
        assertFailsWith<IllegalArgumentException> {
            reconcileScopedPaidOccasion(expected, suspended, conflicting, license(conflicting))
        }
        val restored = owned(expected, seq = 3)
        assertFailsWith<IllegalArgumentException> {
            reconcileScopedPaidOccasion(expected, suspended, restored, license(first))
        }
        assertFailsWith<IllegalArgumentException> {
            reconcileScopedPaidOccasion(expected, active, revoked, license(revoked))
        }
        val newRecord = assertNotNull(reconcileScopedPaidOccasion(expected, suspended, restored, license(restored)))
        assertTrue(canReadScopedInstalledPaidOccasion(expected, entry().revision, newRecord, license(restored)))
        assertFalse(canReadScopedInstalledPaidOccasion(expected, entry().revision, newRecord, license(first)))
        println("OCCASION COMMERCE REVOCATION / ROLLBACK / VERIFIED RESTORE OK")
    }
}
