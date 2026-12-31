package org.syriacplatform.content.library

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.file.Files
import java.nio.file.Path
import java.security.KeyPairGenerator
import java.security.KeyPair
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.Comparator
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import java.util.zip.ZipInputStream
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlin.test.assertNull
import org.syriacplatform.common.result.Result
import org.syriacplatform.content.models.MediaAsset
import org.syriacplatform.audio.models.MediaResource
import org.syriacplatform.common.types.OccasionId
import org.syriacplatform.packageformat.loading.PackagePaths
import org.syriacplatform.common.types.MediaAssetId
import org.syriacplatform.search.service.OccasionLibrarySearchSource
import org.syriacplatform.search.models.SearchQuery
import org.syriacplatform.search.models.SearchField
import kotlinx.coroutines.test.StandardTestDispatcher
import org.syriacplatform.user.models.FavoriteTarget
import org.syriacplatform.user.navigation.OccasionLibraryFavoriteNavigator

class RemoteOccasionInstallerIntegrationTest {
    @Test
    fun commerceLibraryOnlyExposesVerifiedPaidRecordsAndKeepsFreeAccessAndFiles() = runTest {
        val temp = Files.createTempDirectory("commerce-library-rights-")
        try {
            val roots = Roots(temp)
            val free = fixture(370, "ܫܠܡܐ Free")
            val paid = fixture(379, "ܫܠܡܐ Paid", paid = true)
            val availablePaid = fixture(380, "Other paid", paid = true)
            val cat = catalog(1, free.entry, paid.entry, availablePaid.entry)
            val crypto = AndroidOccasionInstallationProofCrypto
            fun key() = KeyPairGenerator.getInstance("EC").apply {
                initialize(ECGenParameterSpec("secp256r1"))
            }.generateKeyPair()
            fun sign(key: KeyPair, message: ByteArray): ByteArray =
                Signature.getInstance("SHA256withECDSA").run {
                    initSign(key.private)
                    update(message)
                    sign()
                }
            val installation = key()
            val authority = key()
            val fingerprint = crypto.publicKeyFingerprint(installation.public.encoded)
            val appId = "org.syriacplatform.sandbox.commerce"
            val binding = requireNotNull(paidOccasionPurchaseMetadata(cat, 379, CommerceStore.GOOGLE_PLAY, appId)).binding
            val scope = PaidOccasionInstallationScope(binding, fingerprint)
            val persistence = object : OccasionDecisionPersistence {
                private var anchor: ByteArray? = null
                private var record: ByteArray? = null
                override fun readAnchor() = anchor?.copyOf()
                override fun readRecord() = record?.copyOf()
                override fun writeAnchorAtomically(bytes: ByteArray) { anchor = bytes.copyOf() }
                override fun writeRecordAtomically(bytes: ByteArray) { record = bytes.copyOf() }
            }
            val owner = OccasionEntitlementCoordinator(scope, persistence,
                AndroidEntitlementDecisionSignatureVerifier(mapOf("authority-a" to authority.public.encoded)),
                { object : OccasionInstallationKeySigner {
                    override fun publicKeySpki() = installation.public.encoded
                    override fun signInstallationProof(message: ByteArray) = sign(installation, message)
                } }, crypto, OccasionDecisionOrdering.LegacyDiagnosticOnly)
            fun newRights() = RemoteOccasionLibraryRights(DistributionChannel.SANDBOX, CommerceStore.GOOGLE_PLAY,
                appId, fingerprint) { expected -> owner.takeIf { expected == scope } }
            val rights = newRights()
            var stageCalls = 0
            val runtime = RemoteOccasionCommerceLibrary(roots.registry, roots.installer, rights, roots.storage::open) {
                selection -> stageCalls++; roots.stage(selection, free)
            }
            val readerMedia = InstalledOccasionReaderMedia(runtime.library, roots.registry, rights, true) { record, asset ->
                roots.storage.resolveInstalledMedia(record.rootToken, asset.path)?.toUri()?.toString()
            }
            val signedCatalog = roots.publisher.sign(cat)
            runtime.accept(signedCatalog)
            assertEquals(RemoteOccasionReadAccess.UNKNOWN, rights.evaluate(paid.entry.revision))
            assertEquals(3, runtime.rows().size)
            val initialManagement = runtime.rows().map(::commerceManagementRow)
            assertIs<OccasionCommerceManagementAction.Download>(initialManagement.single {
                it.row.available?.revision == free.entry.revision
            }.acquisition)
            val locked = initialManagement.single { it.row.available?.revision == paid.entry.revision }
            assertNull(locked.acquisition)
            assertEquals(OccasionAuthorityOperation.CLAIM, locked.verify?.operation)
            assertIs<Result.Failure>(runtime.add(cat.target(availablePaid)))
            assertEquals(0, stageCalls)
            val freeRecord = assertIs<Result.Success<InstalledOccasionRecord>>(runtime.add(cat.target(free))).data
            assertEquals(1, stageCalls)
            // Test setup only: simulate files already committed on disk without
            // a right. The public/free acquisition path above cannot do this.
            val preparation = AuthenticatedCatalogSession(DistributionChannel.SANDBOX)
            preparation.accept(signedCatalog)
            val paidRecord = assertIs<Result.Success<InstalledOccasionRecord>>(
                roots.installer.install(paid.entry.revision) {
                    roots.stage(RemoteOccasionArchiveSelection.select(preparation, cat.target(paid)), paid)
                }).data
            runtime.refreshInstalled()
            assertEquals(listOf(370L), runtime.library.entries().map { it.occasion.id.value })
            assertIs<Result.Failure>(runtime.library.open(OccasionId(379)))
            assertEquals(listOf(freeRecord, paidRecord), roots.registry.snapshot())

            val unadmittedPaid = assertIs<Result.Success<OccasionPackageSession>>(
                roots.installer.openInstalled(paidRecord, roots.storage::open)).data
            assertFailsWith<IllegalArgumentException> { readerMedia.open(unadmittedPaid) }

            suspend fun decision(seq: Long, check: PaidEntitlementCheck) {
                // As in the runtime owner, retire before mutating rights.
                readerMedia.retire()
                val nonce = owner.beginOnlineVerification()
                val payload = occasionEntitlementPayload(ScopedPaidOccasionDecision(scope, seq, check), nonce)
                val signed = sign(authority, occasionEntitlementSigningInput(DistributionChannel.SANDBOX, "authority-a", payload))
                owner.acceptOnlineDecision(nonce, "authority-a", payload, signed)
            }
            decision(1, PaidEntitlementCheck.CONFIRMED_OWNED)
            runtime.refreshInstalled()
            assertEquals(listOf(370L, 379L), runtime.library.entries().map { it.occasion.id.value })
            val paidSession = assertIs<Result.Success<OccasionPackageSession>>(runtime.library.open(OccasionId(379))).data
            assertIs<Result.Success<ByteArray>>(paidSession.readMediaBytes(MediaAssetId(701)))
            assertTrue(runtime.library.isCurrentReadable(paidSession))
            val retainedRepository = paidSession.repository
            val freeSession = assertIs<Result.Success<OccasionPackageSession>>(runtime.library.open(OccasionId(370))).data
            assertIs<Result.Success<*>>(retainedRepository.loadRuntimeStore())
            assertIs<Result.Success<*>>(retainedRepository.loadLiturgicalItem(org.syriacplatform.common.types.LiturgicalItemId(501)))
            assertIs<Result.Success<*>>(freeSession.repository.loadRuntimeStore())

            val paidAsset = assertIs<Result.Success<MediaAsset>>(paidSession.repository.loadMediaAsset(MediaAssetId(701))).data
            val freeAsset = assertIs<Result.Success<MediaAsset>>(freeSession.repository.loadMediaAsset(MediaAssetId(701))).data
            val freeLease = readerMedia.open(freeSession)
            val freeUri = assertIs<Result.Success<MediaResource>>(freeLease.resolve(freeAsset)).data.uri
            val paidLease = readerMedia.open(paidSession)
            assertFalse(freeLease.isActive)
            assertIs<Result.Failure>(freeLease.resolve(freeAsset))
            val paidUri = assertIs<Result.Success<MediaResource>>(paidLease.resolve(paidAsset)).data.uri
            assertNotEquals(freeUri, paidUri)
            assertEquals(roots.storage.resolveInstalledMedia(paidRecord.rootToken, paidAsset.path)?.toUri()?.toString(), paidUri)
            assertIs<Result.Failure>(paidLease.resolve(paidAsset.copy(path = "media/notation/other.png")))
            val freeOnlyMedia = InstalledOccasionReaderMedia(runtime.library, roots.registry, rights, false) { _, _ ->
                error("Paid URI must not be resolved by free-only reader.")
            }
            assertFailsWith<IllegalArgumentException> { freeOnlyMedia.open(paidSession) }

            val newPaid = fixture(379, "Paid update", release = 2, paid = true)
            val updated = catalog(2, free.entry, newPaid.entry, availablePaid.entry)
            val signedUpdate = roots.publisher.sign(updated)
            readerMedia.retire()
            runtime.accept(signedUpdate)
            assertIs<Result.Failure>(paidLease.resolve(paidAsset))
            assertEquals(RemoteOccasionReadAccess.OWNED, rights.evaluate(newPaid.entry.revision))
            val upgrade = runtime.rows().map(::commerceManagementRow).single {
                it.row.available?.revision == newPaid.entry.revision
            }
            assertEquals(OccasionCommerceManagementAction.Update(paidRecord, updated.target(newPaid)), upgrade.acquisition)
            // Even verified offline ownership never authorizes archive acquisition.
            assertIs<Result.Failure>(runtime.replace(paidRecord, updated.target(newPaid)))
            assertEquals(1, stageCalls)
            assertEquals(listOf(freeRecord, paidRecord), roots.registry.snapshot())
            val omitted = catalog(3, free.entry)
            runtime.accept(roots.publisher.sign(omitted))
            assertEquals(RemoteOccasionReadAccess.OWNED, rights.evaluate(paid.entry.revision))
            assertEquals(RemoteOccasionReadAccess.UNKNOWN, rights.evaluate(paid.entry.revision.copy(
                contentVersion = "sha256:" + "0".repeat(64))))
            assertNull(rights.purchaseMetadata(paid.entry.revision))
            val search = OccasionLibrarySearchSource.create(runtime.library, StandardTestDispatcher(testScheduler))
            val favorites = OccasionLibraryFavoriteNavigator(runtime.library)
            val favorite = FavoriteTarget.OccasionPrayer(379, 401, 501)
            try {
                val query = SearchQuery("ܫܠܡܐ", fields = setOf(SearchField.TEXT))
                assertIs<Result.Success<*>>(search.search(query))
                assertIs<Result.Success<*>>(favorites.prepareReading(favorite))
                val preDenial = readerMedia.open(paidSession)
                assertIs<Result.Success<MediaResource>>(preDenial.resolve(paidAsset))
                decision(2, PaidEntitlementCheck.CONFIRMED_DENIED)
                assertIs<Result.Failure>(preDenial.resolve(paidAsset))
                assertFailsWith<IllegalArgumentException> { readerMedia.open(paidSession) }
                assertEquals(RemoteOccasionReadAccess.SUSPENDED, rights.evaluate(paid.entry.revision))
                val suspended = runtime.rows().map(::commerceManagementRow).single {
                    it.row.installed == paidRecord
                }
                assertNull(suspended.acquisition)
                assertEquals(OccasionAuthorityOperation.RECHECK, suspended.verify?.operation)
                assertEquals(OccasionCommerceManagementAction.Remove(paidRecord), suspended.remove)
                assertEquals(listOf(370L), runtime.library.entries().map { it.occasion.id.value })
                assertFalse(runtime.library.isCurrentReadable(paidSession))
                assertIs<Result.Failure>(paidSession.readMediaBytes(MediaAssetId(701)))
                assertNull(paidSession.readDeclaredMediaPath("media/notation/same.png"))
                // A retained reader/repository must not bypass the gate by
                // serving its already cached validated runtime store.
                assertIs<Result.Failure>(retainedRepository.loadRuntimeStore())
                assertIs<Result.Failure>(retainedRepository.loadRuntimeContent())
                assertIs<Result.Failure>(retainedRepository.loadOccasions())
                assertIs<Result.Failure>(retainedRepository.loadLiturgicalItem(org.syriacplatform.common.types.LiturgicalItemId(501)))
                assertIs<Result.Failure>(retainedRepository.loadMediaAsset(MediaAssetId(701)))
                assertIs<Result.Success<*>>(freeSession.repository.loadRuntimeStore())
                assertIs<Result.Success<ByteArray>>(freeSession.readMediaBytes(MediaAssetId(701)))
                assertIs<Result.Failure>(search.search(query))
                assertIs<Result.Failure>(favorites.prepareReading(favorite))
                assertIs<Result.Failure>(runtime.library.open(OccasionId(379)))
                assertEquals(listOf(freeRecord, paidRecord), roots.registry.snapshot())
                assertTrue(Files.isDirectory(roots.root.resolve("snapshots").resolve(paidRecord.rootToken)))
                assertTrue(roots.registry.pendingRemovals().isEmpty())
            } finally { search.close() }

            // New owner has no catalog history by default. Even the free
            // record is hidden until trusted history is restored.
            val restartedRights = newRights()
            val restarted = RemoteOccasionCommerceLibrary(roots.registry, roots.installer,
                restartedRights, roots.storage::open) { error("No restoration download.") }
            restarted.refreshInstalled()
            assertTrue(restarted.library.entries().isEmpty())
            restarted.accept(signedCatalog)
            restarted.accept(signedUpdate)
            restarted.accept(roots.publisher.sign(omitted))
            restarted.refreshInstalled()
            assertEquals(listOf(370L), restarted.library.entries().map { it.occasion.id.value })
            decision(3, PaidEntitlementCheck.CONFIRMED_OWNED)
            restarted.refreshInstalled()
            assertEquals(listOf(370L, 379L), restarted.library.entries().map { it.occasion.id.value })
            val restored = assertIs<Result.Success<OccasionPackageSession>>(restarted.library.open(OccasionId(379))).data
            assertIs<Result.Success<*>>(restored.repository.loadRuntimeStore())
            assertIs<Result.Success<ByteArray>>(restored.readMediaBytes(MediaAssetId(701)))
            val restoredMedia = InstalledOccasionReaderMedia(restarted.library, roots.registry, restartedRights, true) { record, asset ->
                roots.storage.resolveInstalledMedia(record.rootToken, asset.path)?.toUri()?.toString()
            }
            assertFailsWith<IllegalArgumentException> { restoredMedia.open(paidSession) }
            val restoredLease = restoredMedia.open(restored)
            assertEquals(paidUri, assertIs<Result.Success<MediaResource>>(restoredLease.resolve(paidAsset)).data.uri)
            restoredMedia.retire()
            assertIs<Result.Success<InstalledOccasionRecord>>(restarted.remove(paidRecord))
            assertIs<Result.Failure>(restoredLease.resolve(paidAsset))
            assertFailsWith<IllegalArgumentException> { restoredMedia.open(restored) }
            println("INSTALLED NATIVE MEDIA / FREE / OWNED / EXACT ROOT / RETIREMENT / RESTORE OK")
            assertFalse(restarted.library.isCurrentReadable(restored))
            assertIs<Result.Failure>(restored.repository.loadRuntimeStore())
            assertIs<Result.Failure>(restored.readMediaBytes(MediaAssetId(701)))
            assertEquals(listOf(370L), restarted.library.entries().map { it.occasion.id.value })
            assertEquals(1, stageCalls)
            println("GUARDED COMMERCE LIBRARY / FREE / PAID OFFLINE / DENIAL / RESTORATION / RETAINED READER REFUSED OK")
        } finally { cleanup(temp) }
    }

    @Test
    fun isolatedPaidRightsGuardActualReaderAndPublicationWithoutProductionCoordinator() = runTest {
        val temp = Files.createTempDirectory("isolated-paid-reader-")
        try {
            val roots = Roots(temp)
            // Synthetic snapshots with non-sandbox test IDs; no author content
            // or real test proof. The real runtime port is checked separately.
            val free = fixture(370, "Free", packageId = "org.example.test.occasion370")
            val paid = fixture(379, "Paid", paid = true, packageId = "org.example.test.occasion379")
            val other = fixture(380, "Other", paid = true, packageId = "org.example.test.occasion380")
            val cat = RemoteOccasionCatalog(1, DistributionChannel.PRODUCTION, 1,
                listOf(free.entry, paid.entry, other.entry))
            val target = cat.target(paid)
            val appId = "org.example.test.reader"
            val fp = "sha256:" + "a".repeat(64)
            val scope = PaidOccasionInstallationScope(requireNotNull(
                paidOccasionPurchaseMetadata(cat, 379, CommerceStore.GOOGLE_PLAY, appId)).binding, fp)
            var access = RemoteOccasionReadAccess.UNKNOWN
            var active = true
            var archiveAllowed = true
            var ordinaryCalls = 0
            val testAccess = object : IsolatedOccasionPaidAccess {
                override fun supports(expected: PaidOccasionInstallationScope, selected: RemoteOccasionDownloadTarget) =
                    active && expected == scope && selected == target
                override fun evaluate(expected: PaidOccasionInstallationScope, selected: RemoteOccasionDownloadTarget) =
                    if (supports(expected, selected)) access else RemoteOccasionReadAccess.REVALIDATION_REQUIRED
                override fun permitsArchive(selection: RemoteOccasionArchiveSelection, expected: PaidOccasionInstallationScope) =
                    archiveAllowed && evaluate(expected, selection.target) == RemoteOccasionReadAccess.OWNED &&
                        selection.artifact == paid.entry.artifact
            }
            val rights = RemoteOccasionLibraryRights(DistributionChannel.PRODUCTION, CommerceStore.GOOGLE_PLAY,
                appId, fp, testAccess) { ordinaryCalls++; error("Ordinary entitlement route must stay closed.") }
            var expireDuringStage = false
            var stageCalls = 0
            val runtime = RemoteOccasionCommerceLibrary(roots.registry, roots.installer, rights, roots.storage::open,
                RemoteOccasionPaidArchiveStage { selection, expected ->
                    assertEquals(scope, expected)
                    stageCalls++
                    roots.stage(selection, paid).also { if (expireDuringStage) active = false }
                }) { selection -> roots.stage(selection, free) }
            runtime.accept(roots.publisher.sign(cat))
            assertIs<Result.Success<InstalledOccasionRecord>>(runtime.add(cat.target(free)))
            assertEquals(RemoteOccasionReadAccess.UNKNOWN, rights.evaluate(paid.entry.revision))
            assertNull(rights.coordinator(paid.entry.revision))
            assertTrue(rights.canReconcile(paid.entry.revision))
            assertFalse(rights.canReconcile(other.entry.revision))
            assertIs<Result.Failure>(runtime.add(target))
            access = RemoteOccasionReadAccess.FREE // cannot become free through a test port
            assertFalse(rights.permits(paid.entry.revision))
            access = RemoteOccasionReadAccess.OWNED
            archiveAllowed = false
            assertIs<Result.Failure>(runtime.add(target))
            assertEquals(0, stageCalls)
            archiveAllowed = true
            expireDuringStage = true
            assertIs<Result.Failure>(runtime.add(target)) // final guarded publication rechecks lease
            assertEquals(listOf(370L), roots.registry.snapshot().map { it.revision.occasionId })
            active = true
            expireDuringStage = false
            assertIs<Result.Success<InstalledOccasionRecord>>(runtime.add(target))
            assertEquals(2, stageCalls)
            val session = assertIs<Result.Success<OccasionPackageSession>>(runtime.library.open(OccasionId(379))).data
            var uriCalls = 0
            var expireDuringResolve = false
            val readerMedia = InstalledOccasionReaderMedia(runtime.library, roots.registry, rights, true) { record, asset ->
                uriCalls++
                roots.storage.resolveInstalledMedia(record.rootToken, asset.path)?.toUri()?.toString()
                    .also { if (expireDuringResolve) active = false }
            }
            val asset = assertIs<Result.Success<MediaAsset>>(session.repository.loadMediaAsset(MediaAssetId(701))).data
            val lease = readerMedia.open(session)
            assertIs<Result.Success<MediaResource>>(lease.resolve(asset))
            assertEquals(1, uriCalls)

            // A changed receipt must refuse the URI even without owner retirement.
            access = RemoteOccasionReadAccess.SUSPENDED
            assertIs<Result.Failure>(lease.resolve(asset))
            assertEquals(1, uriCalls)
            access = RemoteOccasionReadAccess.OWNED

            // Expiry during the synchronous URI lookup also fails closed.
            expireDuringResolve = true
            assertIs<Result.Failure>(lease.resolve(asset))
            assertEquals(2, uriCalls)
            expireDuringResolve = false
            assertFalse(rights.canReconcile(paid.entry.revision))
            assertIs<Result.Failure>(lease.resolve(asset))
            assertEquals(2, uriCalls)
            assertIs<Result.Failure>(session.repository.loadRuntimeStore())
            assertIs<Result.Failure>(runtime.library.open(OccasionId(379)))

            // The independently admitted free content is still readable offline,
            // including its actual media resolver after the paid test expires.
            val freeSession = assertIs<Result.Success<OccasionPackageSession>>(runtime.library.open(OccasionId(370))).data
            val freeAsset = assertIs<Result.Success<MediaAsset>>(freeSession.repository.loadMediaAsset(MediaAssetId(701))).data
            val freeLease = readerMedia.open(freeSession)
            assertIs<Result.Success<MediaResource>>(freeLease.resolve(freeAsset))
            assertEquals(3, uriCalls)
            assertIs<Result.Failure>(lease.resolve(asset))
            assertEquals(listOf(370L, 379L), roots.registry.snapshot().map { it.revision.occasionId })
            assertEquals(0, ordinaryCalls)

            // Explicit catalog disable fences an already-open paid resolver
            // independently of the UI retirement contract.
            active = true
            val newLease = readerMedia.open(session)
            assertIs<Result.Success<MediaResource>>(newLease.resolve(asset))
            rights.disable()
            assertIs<Result.Failure>(newLease.resolve(asset))
            assertEquals(4, uriCalls)
            assertEquals(0, ordinaryCalls)
            println("ISOLATED PAID MEDIA / LIVE RECEIPT / EXPIRY BEFORE AND DURING URI / FREE PRESERVED / CATALOG FENCED OK")
        } finally { cleanup(temp) }
    }

    // Exact bytes from the corrected network fixture generator, not a separately
    // hand-built Kotlin archive. No private keys, billing or real content.
    @Test
    fun correctedNetworkArchivesPassTheRealInstallerBeforePlayUpload() = runTest {
        val cat = Json.decodeFromString(RemoteOccasionCatalog.serializer(), """{"schemaVersion":1,"channel":"SANDBOX","catalogSequence":1,"entries":[{"revision":{"packageId":"org.syriacplatform.sandbox.library.990011","occasionId":990011,"contentVersion":"sha256:34911d7b736e734538e09368407953a66b81ade4f159222598c96b495eae6574"},"entitlementId":"sandbox-library-990011","title":"Free network test rite","displayOrder":990011,"releaseNumber":1,"artifact":{"format":"ZIP","archiveSha256":"sha256:a21a4e7b56a02489c7c2ba7c75c9b24bc0be4074cd08dd987dcf2305e2b319ae","downloadSizeBytes":2007,"installedSizeBytes":1146},"compatibility":{"targetSchemaVersion":"1.0","minimumCoreVersion":"1.0.0"},"accessType":"FREE","availability":"AVAILABLE"},{"revision":{"packageId":"org.syriacplatform.sandbox.library.990012","occasionId":990012,"contentVersion":"sha256:246d8a143c410c5b10794d60311c32cd5c6eeb493c574ff2c5665cf86785de8f"},"entitlementId":"sandbox-library-990012","title":"Paid network test rite","displayOrder":990012,"releaseNumber":1,"artifact":{"format":"ZIP","archiveSha256":"sha256:377a4ed987e19e5828b56688140857eb52d0579d3feb798580a14e8c53d204a7","downloadSizeBytes":2018,"installedSizeBytes":1151},"compatibility":{"targetSchemaVersion":"1.0","minimumCoreVersion":"1.0.0"},"accessType":"PAID","availability":"AVAILABLE","androidProductId":"fixture_library_990012"}]}""")
        val free = Fixture(cat.entries[0], java.util.Base64.getDecoder().decode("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"))
        val paid = Fixture(cat.entries[1], java.util.Base64.getDecoder().decode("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"))
        val temp = Files.createTempDirectory("corrected-network-archives-")
        try {
            val roots = Roots(temp)
            val publisher = roots.publisher.sign(cat)
            val rights = RemoteOccasionLibraryRights(DistributionChannel.SANDBOX, CommerceStore.GOOGLE_PLAY,
                "org.syriacplatform.sandbox.commerce", "sha256:" + "a".repeat(64)) { null }
            val runtime = RemoteOccasionCommerceLibrary(roots.registry, roots.installer, rights, roots.storage::open) {
                roots.stage(it, free)
            }
            runtime.accept(publisher)
            val result = runtime.add(cat.target(free))
            val record = assertIs<Result.Success<InstalledOccasionRecord>>(result, result.toString()).data
            val reopened = assertIs<Result.Success<OccasionPackageSession>>(roots.installer.openInstalled(record, roots.storage::open)).data
            assertTrue(reopened.readDeclaredMediaPath("media/notation/test.png")?.isNotEmpty() == true)
            assertIs<Result.Failure>(runtime.add(cat.target(paid)))
            // Content acceptance only, bypassing the library's paid gate
            // inside this JVM-only test. Never publish paid rights.
            val session = AuthenticatedCatalogSession(DistributionChannel.SANDBOX)
            session.accept(publisher)
            val paidResult = roots.installer.install(paid.entry.revision) {
                roots.stage(RemoteOccasionArchiveSelection.select(session, cat.target(paid)), paid)
            }
            assertIs<Result.Success<InstalledOccasionRecord>>(paidResult, paidResult.toString())
            assertEquals(listOf(990011L), runtime.library.entries().map { it.occasion.id.value })
            println("CORRECTED NETWORK ARCHIVES PASS REAL INSTALLER / PAID UI LOCKED")
        } finally { cleanup(temp) }
    }

    private data class Fixture(val entry: RemoteOccasionEntry, val bytes: ByteArray)

    private fun fingerprint(files: Map<String, ByteArray>): String {
        val digest = MessageDigest.getInstance("SHA-256")
        for ((path, bytes) in files.toSortedMap()) {
            val name = path.encodeToByteArray()
            digest.update(ByteBuffer.allocate(4).putInt(name.size).array())
            digest.update(name)
            digest.update(ByteBuffer.allocate(8).putLong(bytes.size.toLong()).array())
            digest.update(bytes)
        }
        return hex(digest.digest())
    }

    private fun hex(bytes: ByteArray) = "sha256:" +
        bytes.joinToString("") { (it.toInt() and 255).toString(16).padStart(2, '0') }

    // Minimal valid runtime fixture based on the existing LocalOccasionLibraryTest.
    // No author exports, production IDs or real media.
    private fun fixture(
        id: Long, label: String, release: Long = 1, wrongFingerprint: Boolean = false,
        missingMedia: Boolean = false, paid: Boolean = false, brokenReference: Boolean = false,
        packageId: String = "org.syriacplatform.sandbox.occasion.$id"
    ): Fixture {
        val seq = (id shl 32) or 401L
        fun collection(items: String) = """{"items":[$items]}""".encodeToByteArray()
        val files = mutableMapOf(
            PackagePaths.ENTRY_POINTS to collection(
                """{"id":$id,"name":"Occasion $label","type":"occasion","targetId":$id,"default":true}"""),
            PackagePaths.OCCASIONS to collection(
                """{"id":$id,"name":"Occasion $label","prayerSequenceIds":[$seq]}"""),
            PackagePaths.PRAYERS to collection("""{"id":401,"name":"Prayer $label"}"""),
            PackagePaths.PRAYER_SEQUENCES to collection(
                """{"id":$seq,"prayerId":401,"liturgicalItemIds":[501]}"""),
            PackagePaths.LITURGICAL_ITEMS to collection(
                """{"id":501,"type":"text","targetId":${if (brokenReference) 999 else 601}}"""),
            PackagePaths.TEXTS to collection("""{"id":601,"syriac":"$label"}"""),
            PackagePaths.MEDIA_ASSETS to collection(
                """{"id":701,"type":"image","path":"media/notation/same.png"}""")
        )
        if (!missingMedia) files["media/notation/same.png"] = label.encodeToByteArray()
        val version = if (wrongFingerprint) "sha256:" + "f".repeat(64) else fingerprint(files)
        files[PackagePaths.MANIFEST] = """
            {"packageId":"$packageId","packageName":"Package $label",
             "schemaVersion":"1.0","packageVersion":"0.1.0","contentVersion":"$version",
             "application":{"id":"test-app","name":"Test","platform":"test","defaultLanguage":"syr"},
             "profile":"occasion",
             "build":{"generatedAt":"2026-12-19T00:00:00Z","buildTool":"test","buildVersion":"1.0.0","buildRevision":"test"},
             "compatibility":{"minimumCoreVersion":"1.0.0","targetSchemaVersion":"1.0","supportedFeatures":[]}}
        """.trimIndent().encodeToByteArray()
        val archive = ByteArrayOutputStream().let { buffer ->
            ZipOutputStream(buffer, Charsets.UTF_8).use { zip ->
                files.forEach { (name, data) ->
                    zip.putNextEntry(ZipEntry(name))
                    zip.write(data)
                    zip.closeEntry()
                }
            }
            buffer.toByteArray()
        }
        val entry = RemoteOccasionEntry(
            revision = OccasionPackageRevision(packageId, id, version),
            entitlementId = "sandbox-occasion-$id", title = "Occasion $label",
            displayOrder = id, releaseNumber = release,
            artifact = RemoteOccasionArtifact(OccasionArchiveFormat.ZIP,
                hex(MessageDigest.getInstance("SHA-256").digest(archive)),
                archive.size.toLong(), files.values.sumOf { it.size.toLong() }),
            compatibility = RemoteOccasionCompatibility("1.0", "1.0.0"),
            accessType = if (paid) OccasionAccessType.PAID else OccasionAccessType.FREE,
            availability = RemoteOccasionAvailability.AVAILABLE,
            androidProductId = if (paid) "sandbox-paid-$id" else null
        )
        return Fixture(entry, archive)
    }

    private class Publisher {
        private val key = KeyPairGenerator.getInstance("EC").apply {
            initialize(ECGenParameterSpec("secp256r1"))
        }.generateKeyPair()
        private val verifier = AndroidCatalogSignatureVerifier(mapOf("install-fixture" to key.public.encoded))

        fun sign(catalog: RemoteOccasionCatalog): AuthenticatedRemoteCatalog {
            val bytes = Json.encodeToString(RemoteOccasionCatalog.serializer(), catalog).encodeToByteArray()
            val signature = Signature.getInstance("SHA256withECDSA").run {
                initSign(key.private)
                update(remoteCatalogSigningInput(catalog.channel, "install-fixture", bytes))
                sign()
            }
            return AuthenticatedRemoteCatalog.authenticate(catalog.channel, "install-fixture", bytes, signature, verifier)
        }
    }

    private fun catalog(sequence: Long, vararg entries: RemoteOccasionEntry) =
        RemoteOccasionCatalog(1, DistributionChannel.SANDBOX, sequence, entries.toList())

    private fun RemoteOccasionCatalog.target(fixture: Fixture) = requireNotNull(downloadTarget(fixture.entry.revision))

    private class Roots(val temp: Path) {
        val root = temp.resolve("private")
        val storage = DirectoryOccasionSnapshotStorage(root)
        val stager = RemoteOccasionArchiveStager(temp.resolve("transfer"), storage)
        private val disk = DirectoryInstalledOccasionRegistryPersistence(root)
        var failWrite = false
        var failFinalOpen = false
        val registry = InstalledOccasionRegistry(object : InstalledOccasionRegistryPersistence {
            override suspend fun read() = disk.read()
            override suspend fun writeAtomically(content: String) {
                check(!failWrite) { "Injected pre-write failure." }
                disk.writeAtomically(content)
            }
        })
        val installer = LocalOccasionInstaller(registry)
        val remote = RemoteOccasionSandboxInstaller(installer) { token ->
            check(!failFinalOpen) { "Injected final open failure." }
            storage.open(token)
        }
        val publisher = Publisher()

        suspend fun accept(catalog: RemoteOccasionCatalog) = remote.accept(publisher.sign(catalog))

        suspend fun stage(selection: RemoteOccasionArchiveSelection, fixture: Fixture) =
            stager.stage(selection) { ByteArrayInputStream(fixture.bytes) }

        suspend fun install(catalog: RemoteOccasionCatalog, fixture: Fixture): InstalledOccasionRecord =
            assertIs<Result.Success<InstalledOccasionRecord>>(
                remote.install(requireNotNull(catalog.downloadTarget(fixture.entry.revision))) { stage(it, fixture) }).data

        suspend fun reopen(records: List<InstalledOccasionRecord>) {
            val reopened = InstalledOccasionRegistry(disk)
            val reader = LocalOccasionInstaller(reopened)
            val library = LocalOccasionLibrary()
            assertEquals(records, reopened.snapshot())
            for (record in records) {
                assertIs<Result.Success<OccasionLibraryEntry>>(library.admitInstalled(reader, record, storage::open))
                val session = assertIs<Result.Success<OccasionPackageSession>>(
                    library.open(OccasionId(record.revision.occasionId))).data
                assertEquals(record.revision.contentVersion, session.entry.contentVersion)
                assertTrue(Files.size(requireNotNull(storage.resolveInstalledMedia(record.rootToken, "media/notation/same.png"))) > 0)
            }
        }
    }

    private fun cleanup(temp: Path) {
        Files.walk(temp).use { files -> files.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) } }
    }

    @Test
    fun unchangedLocalManagementStrategyAddsReplacesAndRemoves() = runTest {
        val temp = Files.createTempDirectory("local-management-strategy-")
        try {
            val roots = Roots(temp)
            val library = LocalOccasionLibrary()
            val old = fixture(370, "Local A")
            val newer = fixture(370, "Local A2", release = 2)
            var prepares = 0
            // Synthetic regular files from the test's own ZIP, not a remote
            // download. Exercise the existing public local-manager constructor.
            suspend fun prepare(fixture: Fixture): StagedOccasionSnapshot {
                prepares++
                val files = linkedMapOf<String, ByteArray>()
                ZipInputStream(ByteArrayInputStream(fixture.bytes), Charsets.UTF_8).use { zip ->
                    while (true) {
                        val item = zip.nextEntry ?: break
                        files[item.name] = zip.readBytes()
                        zip.closeEntry()
                    }
                }
                return roots.storage.stageFiles(files.map { OccasionSnapshotFile(it.key, it.value.size.toLong()) }) {
                    ByteArrayInputStream(files.getValue(it))
                }
            }
            val initial = OccasionLibraryManager(roots.registry, roots.installer, library,
                listOf(old.entry.toLocalCatalogEntry()), roots.storage::open) { prepare(old) }
            assertTrue(initial.restore().isEmpty())
            assertEquals(0, prepares)
            val installed = assertIs<Result.Success<InstalledOccasionRecord>>(initial.add(old.entry.revision)).data
            val manager = OccasionLibraryManager(roots.registry, roots.installer, library,
                listOf(newer.entry.toLocalCatalogEntry()), roots.storage::open) { prepare(newer) }
            val updated = assertIs<Result.Success<InstalledOccasionRecord>>(
                manager.replace(installed, newer.entry.revision)).data
            assertEquals(newer.entry.revision.contentVersion, library.entries().single().contentVersion)
            assertIs<Result.Success<InstalledOccasionRecord>>(manager.remove(updated))
            assertEquals(2, prepares)
            assertTrue(roots.registry.snapshot().isEmpty())
            assertTrue(library.entries().isEmpty())
            assertEquals(listOf(installed.rootToken, updated.rootToken), roots.registry.pendingRemovals())
            println("LOCAL MANAGEMENT STRATEGY REGRESSION OK")
        } finally { cleanup(temp) }
    }

    @Test
    fun remoteManagementRequiresExplicitSelectionAndKeepsLiveLibraryIsolated() = runTest {
        val temp = Files.createTempDirectory("remote-management-")
        try {
            val roots = Roots(temp)
            val library = LocalOccasionLibrary()
            val a = fixture(370, "A")
            val b = fixture(379, "B")
            val paid = fixture(380, "Paid", paid = true)
            val withdrawn = fixture(378, "Withdrawn").entry.copy(availability = RemoteOccasionAvailability.WITHDRAWN)
            val firstCatalog = catalog(1, a.entry, b.entry, paid.entry, withdrawn)
            var stageCalls = 0
            var grant = false
            val oldManager = roots.remote.manager(roots.publisher.sign(firstCatalog), roots.registry, library) { selection ->
                stageCalls++
                check(grant) { "No test grant." }
                grant = false
                val chosen = listOf(a, b).single { it.entry.revision == selection.target.revision }
                roots.stage(selection, chosen)
            }
            assertTrue(oldManager.restore().isEmpty())
            assertEquals(listOf(a.entry.revision, b.entry.revision), oldManager.rows().map { it.available?.revision })
            assertTrue(library.entries().isEmpty())
            assertEquals(0, stageCalls)
            assertIs<Result.Failure>(oldManager.add(paid.entry.revision))
            assertIs<Result.Failure>(oldManager.add(withdrawn.revision))
            assertEquals(0, stageCalls)
            assertIs<Result.Failure>(oldManager.add(a.entry.revision))
            assertEquals(1, stageCalls)
            assertTrue(roots.registry.snapshot().isEmpty())
            assertTrue(library.entries().isEmpty())

            grant = true
            val first = assertIs<Result.Success<InstalledOccasionRecord>>(oldManager.add(a.entry.revision)).data
            assertFalse(grant)
            grant = true
            val second = assertIs<Result.Success<InstalledOccasionRecord>>(oldManager.add(b.entry.revision)).data
            assertFalse(grant)
            assertEquals(listOf(first, second), roots.registry.snapshot())
            assertEquals(listOf(370L, 379L), library.entries().map { it.occasion.id.value })
            assertIs<Result.Failure>(oldManager.add(a.entry.revision))
            assertEquals(3, stageCalls)
            assertTrue(oldManager.rows().all { it.status == OccasionCatalogStatus.Installed })

            val newer = fixture(370, "A2", release = 2)
            val nextCatalog = catalog(2, newer.entry, b.entry, paid.entry, withdrawn)
            val manager = roots.remote.manager(roots.publisher.sign(nextCatalog), roots.registry, library) { selection ->
                stageCalls++
                check(grant) { "No test grant." }
                grant = false
                assertEquals(newer.entry.revision, selection.target.revision)
                roots.stage(selection, newer)
            }
            assertEquals(OccasionCatalogStatus.DifferentRevision, manager.rows().first().status)
            assertEquals(first.revision.contentVersion, library.entries().first().contentVersion)
            assertIs<Result.Failure>(manager.add(newer.entry.revision))
            assertIs<Result.Failure>(manager.replace(first, a.entry.revision))
            assertEquals(3, stageCalls)

            // Failed guarded update preserves both the committed and live record.
            roots.failFinalOpen = true
            grant = true
            assertIs<Result.Failure>(manager.replace(first, newer.entry.revision))
            assertEquals(listOf(first, second), roots.registry.snapshot())
            assertEquals(first.revision.contentVersion, library.entries().first().contentVersion)
            assertTrue(roots.registry.pendingRemovals().isEmpty())
            roots.failFinalOpen = false
            grant = true
            val updated = assertIs<Result.Success<InstalledOccasionRecord>>(
                manager.replace(first, newer.entry.revision)).data
            assertEquals(listOf(updated, second), roots.registry.snapshot())
            assertEquals(listOf(newer.entry.revision.contentVersion, second.revision.contentVersion),
                library.entries().map { it.contentVersion })
            assertEquals(listOf(first.rootToken), roots.registry.pendingRemovals())
            assertTrue(Files.isDirectory(roots.root.resolve("snapshots").resolve(first.rootToken)))

            assertIs<Result.Success<InstalledOccasionRecord>>(manager.remove(updated))
            assertEquals(listOf(second), roots.registry.snapshot())
            assertEquals(listOf(379L), library.entries().map { it.occasion.id.value })
            assertEquals(listOf(first.rootToken, updated.rootToken), roots.registry.pendingRemovals())
            assertEquals(OccasionCatalogStatus.Available, manager.rows().first().status)
            // The stale catalog cannot reacquire the old revision, even though
            // its manager's row projection still lists it as available.
            val calls = stageCalls
            assertIs<Result.Failure>(oldManager.add(a.entry.revision))
            assertEquals(calls, stageCalls)
            roots.reopen(listOf(second))
            println("REMOTE MANAGEMENT EXPLICIT SELECT / GUARDED LIVE UPDATE / REMOVE / ISOLATION OK")
        } finally { cleanup(temp) }
    }

    @Test
    fun verifiedArchiveInstallsAndReopensTwoIndependentPackages() = runTest {
        val temp = Files.createTempDirectory("remote-install-ok-")
        try {
            val roots = Roots(temp)
            val a = fixture(378, "A")
            val b = fixture(379, "B")
            val latest = catalog(1, a.entry, b.entry)
            roots.accept(latest)
            val first = roots.install(latest, a)
            val second = roots.install(latest, b)
            assertNotEquals(first.rootToken, second.rootToken)
            assertEquals(listOf(first, second), roots.registry.snapshot())
            var staged = false
            assertIs<Result.Failure>(roots.remote.install(latest.target(a)) { staged = true; roots.stage(it, a) })
            assertFalse(staged)
            assertTrue(roots.registry.pendingRemovals().isEmpty())
            roots.reopen(listOf(first, second))
            println("REMOTE INSTALL / INDEPENDENT REOPEN OK")
        } finally { cleanup(temp) }
    }

    @Test
    fun rejectSignedButInvalidContentAndPaidOrStaleSelection() = runTest {
        val temp = Files.createTempDirectory("remote-install-invalid-")
        try {
            val roots = Roots(temp)
            val invalid = listOf(fixture(370, "Wrong", wrongFingerprint = true),
                fixture(378, "Missing", missingMedia = true),
                fixture(379, "Broken", brokenReference = true))
            val paid = fixture(380, "Paid", paid = true)
            val latest = catalog(1, *(invalid.map { it.entry } + paid.entry).toTypedArray())
            roots.accept(latest)
            for (bad in invalid) {
                assertIs<Result.Failure>(roots.remote.install(latest.target(bad)) { roots.stage(it, bad) })
            }
            var staged = false
            assertIs<Result.Failure>(roots.remote.install(latest.target(paid)) { staged = true; roots.stage(it, paid) })
            roots.accept(latest.copy(catalogSequence = 2))
            assertIs<Result.Failure>(roots.remote.install(latest.target(invalid.first())) { staged = true; roots.stage(it, invalid.first()) })
            assertFalse(staged)
            assertTrue(roots.registry.snapshot().isEmpty())
            assertTrue(roots.registry.pendingRemovals().isEmpty())
            println("REMOTE INSTALL CONTENT / PAID / STALE REJECTED")
        } finally { cleanup(temp) }
    }

    @Test
    fun newInstallRechecksFinalRootAndCurrentCatalogBeforePublication() = runTest {
        val temp = Files.createTempDirectory("remote-install-final-")
        try {
            val roots = Roots(temp)
            val a = fixture(378, "A")
            val current = catalog(1, a.entry)
            roots.accept(current)
            roots.failFinalOpen = true
            assertIs<Result.Failure>(roots.remote.install(current.target(a)) { roots.stage(it, a) })
            roots.failFinalOpen = false
            assertIs<Result.Failure>(roots.remote.install(current.target(a)) {
                val staged = roots.stage(it, a)
                roots.accept(catalog(2, a.entry.copy(availability = RemoteOccasionAvailability.WITHDRAWN)))
                staged
            })
            assertTrue(roots.registry.snapshot().isEmpty())
            assertTrue(roots.registry.pendingRemovals().isEmpty())
            println("REMOTE NEW INSTALL FINAL OPEN / WITHDRAWAL REJECTED")
        } finally { cleanup(temp) }
    }

    @Test
    fun selectedUpdateRetainsOtherPackageAndQueuesOnlyRetiredRoot() = runTest {
        val temp = Files.createTempDirectory("remote-replace-ok-")
        try {
            val roots = Roots(temp)
            val a = fixture(378, "A")
            val b = fixture(379, "B")
            val newest = fixture(378, "A2", release = 2)
            val old = catalog(1, a.entry, b.entry)
            roots.accept(old)
            val first = roots.install(old, a)
            val second = roots.install(old, b)
            val next = catalog(2, newest.entry, b.entry)
            roots.accept(next)
            val replacement = assertIs<Result.Success<InstalledOccasionRecord>>(
                roots.remote.replace(first, next.target(newest)) { roots.stage(it, newest) }).data
            assertEquals(newest.entry.revision, replacement.revision)
            assertNotEquals(first.rootToken, replacement.rootToken)
            assertEquals(listOf(replacement, second), roots.registry.snapshot())
            assertEquals(listOf(first.rootToken), roots.registry.pendingRemovals())
            assertTrue(Files.isDirectory(roots.root.resolve("snapshots").resolve(first.rootToken)))
            roots.reopen(listOf(replacement, second))
            println("REMOTE UPDATE / EXACT RETIRED ROOT OK")
        } finally { cleanup(temp) }
    }

    @Test
    fun withdrawnTargetAfterStagingAndFailedFinalOpenPreserveOldRecord() = runTest {
        val temp = Files.createTempDirectory("remote-replace-stale-")
        try {
            val roots = Roots(temp)
            val a = fixture(378, "A")
            val newest = fixture(378, "A2", release = 2)
            val old = catalog(1, a.entry)
            roots.accept(old)
            val first = roots.install(old, a)
            val next = catalog(2, newest.entry)
            roots.accept(next)
            roots.failFinalOpen = true
            assertIs<Result.Failure>(
                roots.remote.replace(first, next.target(newest)) { roots.stage(it, newest) })
            roots.failFinalOpen = false
            assertIs<Result.Failure>(roots.remote.replace(first, next.target(newest)) {
                val staged = roots.stage(it, newest)
                roots.accept(catalog(3, newest.entry.copy(availability = RemoteOccasionAvailability.WITHDRAWN)))
                staged
            })
            assertEquals(listOf(first), roots.registry.snapshot())
            assertTrue(roots.registry.pendingRemovals().isEmpty())
            roots.reopen(listOf(first))
            println("REMOTE UPDATE WITHDRAWAL / FINAL OPEN PRESERVATION OK")
        } finally { cleanup(temp) }
    }

    @Test
    fun registryWriteFailureDoesNotReplaceOrQueuePreviousRoot() = runTest {
        val temp = Files.createTempDirectory("remote-replace-write-")
        try {
            val roots = Roots(temp)
            val a = fixture(378, "A")
            val newest = fixture(378, "A2", release = 2)
            val old = catalog(1, a.entry)
            roots.accept(old)
            val first = roots.install(old, a)
            val next = catalog(2, newest.entry)
            roots.accept(next)
            roots.failWrite = true
            assertIs<Result.Failure>(roots.remote.replace(first, next.target(newest)) { roots.stage(it, newest) })
            roots.failWrite = false
            assertEquals(listOf(first), roots.registry.snapshot())
            assertTrue(roots.registry.pendingRemovals().isEmpty())
            roots.reopen(listOf(first))
            println("REMOTE UPDATE REGISTRY FAILURE / OLD ROOT RETAINED OK")
        } finally { cleanup(temp) }
    }
}

