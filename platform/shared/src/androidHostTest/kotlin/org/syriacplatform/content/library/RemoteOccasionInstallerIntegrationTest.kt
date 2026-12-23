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
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlin.test.assertNull
import org.syriacplatform.common.result.Result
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

            suspend fun decision(seq: Long, check: PaidEntitlementCheck) {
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

            val newPaid = fixture(379, "Paid update", release = 2, paid = true)
            val updated = catalog(2, free.entry, newPaid.entry, availablePaid.entry)
            val signedUpdate = roots.publisher.sign(updated)
            runtime.accept(signedUpdate)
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
                decision(2, PaidEntitlementCheck.CONFIRMED_DENIED)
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
            assertEquals(1, stageCalls)
            println("GUARDED COMMERCE LIBRARY / FREE / PAID OFFLINE / DENIAL / RESTORATION OK")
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
        missingMedia: Boolean = false, paid: Boolean = false, brokenReference: Boolean = false
    ): Fixture {
        val packageId = "org.syriacplatform.sandbox.occasion.$id"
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
