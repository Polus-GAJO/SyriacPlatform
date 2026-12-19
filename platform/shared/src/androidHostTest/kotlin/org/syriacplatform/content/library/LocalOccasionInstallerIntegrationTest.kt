package org.syriacplatform.content.library

import java.nio.file.Files
import java.nio.file.Path
import java.util.Comparator
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import org.syriacplatform.common.result.Result
import org.syriacplatform.common.types.OccasionId
import org.syriacplatform.content.runtime.RuntimeContentStore

class LocalOccasionInstallerIntegrationTest {
    @Test
    fun installReopenAndIsolateTwoRealPackages() = runTest(timeout = 5.minutes) {
        val configured = System.getProperty("syriacplatform.library.packageA") ?: return@runTest
        val roots = listOf(
            Path.of(configured).toRealPath(),
            Path.of(requireNotNull(System.getProperty("syriacplatform.library.packageB"))).toRealPath()
        )
        val ids = listOf(
            requireNotNull(System.getProperty("syriacplatform.library.occasionA")).toLong(),
            requireNotNull(System.getProperty("syriacplatform.library.occasionB")).toLong()
        )
        require(roots[0] != roots[1] && ids[0] != ids[1])
        val manifests = roots.map { Files.readAllBytes(it.resolve("manifest.json")) }
        val revisions = manifests.zip(ids).map { (bytes, id) ->
            val manifest = Json.parseToJsonElement(String(bytes, Charsets.UTF_8)).jsonObject
            val packageId = "org.syriacplatform.preview.occasion$id"
            assertEquals(packageId, manifest.getValue("packageId").jsonPrimitive.content)
            OccasionPackageRevision(packageId, id, manifest.getValue("contentVersion").jsonPrimitive.content)
        }

        // Only this newly created test directory is modified/cleaned up.
        val temp = Files.createTempDirectory("syriac-occasion-install-")
        try {
            val privateRoot = temp.resolve("private")
            val storage = DirectoryOccasionSnapshotStorage(privateRoot)
            val registry = InstalledOccasionRegistry(DirectoryInstalledOccasionRegistryPersistence(privateRoot))
            val installer = LocalOccasionInstaller(registry)
            val records = mutableListOf<InstalledOccasionRecord>()
            for ((index, revision) in revisions.withIndex()) {
                val result = installer.install(revision) { storage.stage(roots[index]) }
                val record = assertIs<Result.Success<InstalledOccasionRecord>>(result, "$result").data
                records += record
                assertEquals(revision, record.revision)
                assertTrue(Files.isDirectory(privateRoot.resolve("snapshots").resolve(record.rootToken)))
                assertEquals(records, registry.snapshot())
                println("LOCAL INSTALL VERIFIED: OccN=${record.revision.occasionId}; revision=${record.revision.contentVersion}")
            }
            assertNotEquals(records[0].rootToken, records[1].rootToken)
            var duplicatePrepared = false
            assertIs<Result.Failure>(installer.install(revisions[0]) {
                duplicatePrepared = true
                error("Duplicate installation must not stage a package")
            })
            assertTrue(!duplicatePrepared, "Duplicate installation attempted staging.")
            assertEquals(records, registry.snapshot())

            // A freshly created registry and installer must discover the same order.
            val reopenedRegistry = InstalledOccasionRegistry(DirectoryInstalledOccasionRegistryPersistence(privateRoot))
            val reopenedStorage = DirectoryOccasionSnapshotStorage(privateRoot)
            val reopenedInstaller = LocalOccasionInstaller(reopenedRegistry)
            assertEquals(records, reopenedRegistry.snapshot())
            val restoredLibrary = LocalOccasionLibrary()
            for ((index, record) in records.withIndex()) {
                val result = restoredLibrary.admitInstalled(reopenedInstaller, record, reopenedStorage::open)
                assertIs<Result.Success<OccasionLibraryEntry>>(result, "$result")
                val expectedId = OccasionId(ids[index])
                val session = assertIs<Result.Success<OccasionPackageSession>>(restoredLibrary.open(expectedId)).data
                assertEquals(expectedId, session.entry.occasion.id)
                assertEquals(record.revision.contentVersion, session.entry.contentVersion)
                val runtime = assertIs<Result.Success<RuntimeContentStore>>(session.repository.loadRuntimeStore()).data
                assertTrue(runtime.content.mediaAssets.isNotEmpty(), "Expected actual packaged media.")
                val firstMedia = runtime.content.mediaAssets.first()
                assertTrue(session.ownsMedia(firstMedia))
                val mediaFile = requireNotNull(reopenedStorage.resolveInstalledMedia(record.rootToken, firstMedia.path))
                assertTrue(mediaFile.startsWith(privateRoot.toRealPath().resolve("snapshots").resolve(record.rootToken)))
                assertTrue(Files.size(mediaFile) > 0)
                assertFailsWith<IllegalArgumentException> {
                    reopenedStorage.resolveInstalledMedia(record.rootToken, "media/../manifest.json")
                }
                assertIs<Result.Success<*>>(session.repository.loadOccasion(expectedId))
                assertIs<Result.Failure>(session.repository.loadOccasion(OccasionId(ids[1 - index])))
                println("LOCAL REOPEN VERIFIED: OccN=${record.revision.occasionId}")
            }

            assertEquals(ids, restoredLibrary.entries().map { it.occasion.id.value })
            println("LOCAL LIVE LIBRARY RESTORE OK: ordered sessions and contained native media paths.")

            // Corrupt ONLY a private test copy. A changed byte/length must fail
            // even if the manifest still claims the original content revision.
            val installedFirst = privateRoot.resolve("snapshots").resolve(records[0].rootToken)
            val media = Files.walk(installedFirst.resolve("media")).use { files ->
                files.filter { Files.isRegularFile(it) }.findFirst().orElseThrow {
                    IllegalStateException("Expected packaged media file.")
                }
            }
            Files.write(media, byteArrayOf(42), java.nio.file.StandardOpenOption.APPEND)
            val afterCorruption = LocalOccasionLibrary()
            assertIs<Result.Failure>(afterCorruption.admitInstalled(reopenedInstaller, records[0], reopenedStorage::open))
            assertIs<Result.Success<OccasionLibraryEntry>>(afterCorruption.admitInstalled(reopenedInstaller, records[1], reopenedStorage::open))
            assertEquals(listOf(ids[1]), afterCorruption.entries().map { it.occasion.id.value })
            assertEquals(records, reopenedRegistry.snapshot())
            for ((index, root) in roots.withIndex()) {
                assertTrue(manifests[index].contentEquals(Files.readAllBytes(root.resolve("manifest.json"))))
            }
            println("LOCAL INSTALL RESTART/ISOLATION OK: duplicate refused; corrupt copy rejected; other package and registry retained.")
        } finally {
            deleteTestTree(temp)
        }
    }

    @Test
    fun invalidStagedPackageIsNeverPublished() = runTest {
        val temp = Files.createTempDirectory("syriac-occasion-invalid-")
        try {
            val source = Files.createDirectory(temp.resolve("input"))
            Files.write(source.resolve("manifest.json"), "{}".toByteArray())
            val overlapping = source.resolve("private")
            assertFailsWith<IllegalArgumentException> { DirectoryOccasionSnapshotStorage(overlapping).stage(source) }
            assertTrue(Files.notExists(overlapping), "Overlap check must precede directory creation.")
            val root = temp.resolve("private")
            val storage = DirectoryOccasionSnapshotStorage(root)
            val registry = InstalledOccasionRegistry(DirectoryInstalledOccasionRegistryPersistence(root))
            val installer = LocalOccasionInstaller(registry)
            val revision = OccasionPackageRevision("invalid.test.package", 1, "sha256:" + "0".repeat(64))
            val result = installer.install(revision) { storage.stage(source) }
            assertIs<Result.Failure>(result)
            assertTrue(registry.snapshot().isEmpty())
            Files.list(root.resolve("snapshots")).use { assertEquals(0L, it.count()) }
            assertEquals("{}", String(Files.readAllBytes(source.resolve("manifest.json")), Charsets.UTF_8))
            val shortCopy = installer.install(revision) {
                storage.stageFiles(listOf(OccasionSnapshotFile("manifest.json", 5))) {
                    java.io.ByteArrayInputStream("{}".toByteArray())
                }
            }
            assertIs<Result.Failure>(shortCopy)
            assertTrue(registry.snapshot().isEmpty())
            Files.list(root.resolve("snapshots")).use { assertEquals(0L, it.count()) }
            println("LOCAL INSTALL REJECTION OK: invalid package and short stream not published.")
        } finally {
            deleteTestTree(temp)
        }
    }
    @Test
    fun managementStartsEmptyAndAddsOnlySelectedPackagesInCatalogOrder() = runTest(timeout = 5.minutes) {
        val configured = System.getProperty("syriacplatform.library.packageA") ?: return@runTest
        val roots = listOf(
            Path.of(configured).toRealPath(),
            Path.of(requireNotNull(System.getProperty("syriacplatform.library.packageB"))).toRealPath()
        )
        val ids = listOf(
            requireNotNull(System.getProperty("syriacplatform.library.occasionA")).toLong(),
            requireNotNull(System.getProperty("syriacplatform.library.occasionB")).toLong()
        )
        val catalog = roots.zip(ids).map { (root, id) ->
            val manifest = Json.parseToJsonElement(String(Files.readAllBytes(root.resolve("manifest.json")), Charsets.UTF_8)).jsonObject
            val revision = OccasionPackageRevision(
                manifest.getValue("packageId").jsonPrimitive.content, id,
                manifest.getValue("contentVersion").jsonPrimitive.content
            )
            OccasionCatalogEntry(revision, "Occasion $id")
        }
        val temp = Files.createTempDirectory("syriac-occasion-selection-")
        try {
            val root = temp.resolve("private")
            val storage = DirectoryOccasionSnapshotStorage(root)
            val registry = InstalledOccasionRegistry(DirectoryInstalledOccasionRegistryPersistence(root))
            val library = LocalOccasionLibrary()
            val prepared = mutableListOf<Long>()
            val manager = OccasionLibraryManager(registry, LocalOccasionInstaller(registry), library, catalog, storage::open) { entry ->
                prepared += entry.revision.occasionId
                storage.stage(roots[ids.indexOf(entry.revision.occasionId)])
            }
            assertTrue(manager.restore().isEmpty())
            assertTrue(registry.snapshot().isEmpty())
            assertTrue(prepared.isEmpty())
            assertEquals(listOf(OccasionCatalogStatus.Available, OccasionCatalogStatus.Available), manager.rows().map { it.status })
            assertIs<Result.Failure>(manager.add(catalog[0].revision.copy(contentVersion = "sha256:" + "0".repeat(64))))
            assertTrue(prepared.isEmpty())

            // Install B first; A remains available and must not enter search/reading.
            val b = assertIs<Result.Success<InstalledOccasionRecord>>(manager.add(catalog[1].revision)).data
            assertEquals(listOf(ids[1]), prepared)
            assertEquals(listOf(ids[1]), library.entries().map { it.occasion.id.value })
            assertIs<Result.Failure>(library.open(OccasionId(ids[0])))
            assertEquals(listOf(OccasionCatalogStatus.Available, OccasionCatalogStatus.Installed), manager.rows().map { it.status })
            assertIs<Result.Failure>(manager.add(catalog[1].revision))
            assertEquals(listOf(ids[1]), prepared)

            val a = assertIs<Result.Success<InstalledOccasionRecord>>(manager.add(catalog[0].revision)).data
            assertEquals(listOf(ids[1], ids[0]), prepared)
            assertEquals(ids, library.entries().map { it.occasion.id.value })
            assertEquals(listOf(b, a), registry.snapshot())
            assertTrue(manager.rows().all { it.status == OccasionCatalogStatus.Installed })

            val reopenedRegistry = InstalledOccasionRegistry(DirectoryInstalledOccasionRegistryPersistence(root))
            val reopenedLibrary = LocalOccasionLibrary()
            val reopenedManager = OccasionLibraryManager(reopenedRegistry, LocalOccasionInstaller(reopenedRegistry),
                reopenedLibrary, catalog, storage::open) { error("Restore must never prepare a package.") }
            val restored = reopenedManager.restore()
            assertEquals(listOf(a, b), restored.map { it.first })
            assertTrue(restored.all { it.second is Result.Success<*> })
            assertEquals(ids, reopenedLibrary.entries().map { it.occasion.id.value })
            assertEquals(listOf(b, a), reopenedRegistry.snapshot())
            println("LOCAL USER SELECTION OK: empty start; only selected packages; catalog order; unchanged restart records.")
        } finally {
            deleteTestTree(temp)
        }
    }

    @Test
    fun replacementValidatesCandidateAndPreservesOtherPackageAndPreviousRoot() = runTest(timeout = 10.minutes) {
        val configured = System.getProperty("syriacplatform.library.packageA") ?: return@runTest
        val sourceA = Path.of(configured).toRealPath()
        val sourceB = Path.of(requireNotNull(System.getProperty("syriacplatform.library.packageB"))).toRealPath()
        val idA = requireNotNull(System.getProperty("syriacplatform.library.occasionA")).toLong()
        val idB = requireNotNull(System.getProperty("syriacplatform.library.occasionB")).toLong()
        require(idA != idB && sourceA != sourceB)
        fun revision(source: Path, id: Long): OccasionPackageRevision {
            val manifest = Json.parseToJsonElement(String(Files.readAllBytes(source.resolve("manifest.json")), Charsets.UTF_8)).jsonObject
            return OccasionPackageRevision(manifest.getValue("packageId").jsonPrimitive.content, id,
                manifest.getValue("contentVersion").jsonPrimitive.content)
        }

        val originalA = revision(sourceA, idA)
        val originalB = revision(sourceB, idB)
        val temp = Files.createTempDirectory("syriac-occasion-replacement-")
        try {
            val root = temp.resolve("private")
            val storage = DirectoryOccasionSnapshotStorage(root)
            val registry = InstalledOccasionRegistry(DirectoryInstalledOccasionRegistryPersistence(root))
            val installer = LocalOccasionInstaller(registry)
            val a = assertIs<Result.Success<InstalledOccasionRecord>>(
                installer.install(originalA) { storage.stage(sourceA) }).data
            val b = assertIs<Result.Success<InstalledOccasionRecord>>(
                installer.install(originalB) { storage.stage(sourceB) }).data

            // Copy into the test-owned root only. Change one authored field and
            // recompute the actual canonical content fingerprint; never patch originals.
            val revisedSource = temp.resolve("revised-input")
            val originalManifest = Files.readAllBytes(sourceA.resolve("manifest.json"))
            val originalOccasions = Files.readAllBytes(sourceA.resolve("content/occasions.json"))
            Files.walk(sourceA).use { stream ->
                stream.forEach { file ->
                    val destination = revisedSource.resolve(sourceA.relativize(file))
                    if (Files.isDirectory(file)) Files.createDirectories(destination)
                    else Files.copy(file, destination)
                }
            }
            val occasionPath = revisedSource.resolve("content/occasions.json")
            val collection = Json.parseToJsonElement(String(Files.readAllBytes(occasionPath), Charsets.UTF_8)).jsonObject
            val item = collection.getValue("items").jsonArray.single().jsonObject
            val revisedTitle = item.getValue("name").jsonPrimitive.content + " (test revision)"
            Files.write(occasionPath, JsonObject(collection + ("items" to JsonArray(listOf(
                JsonObject(item + ("name" to JsonPrimitive(revisedTitle)))
            )))).toString().toByteArray(Charsets.UTF_8))
            val fingerprint = storage.stage(revisedSource).contentFingerprint()
            val manifestPath = revisedSource.resolve("manifest.json")
            val manifest = Json.parseToJsonElement(String(Files.readAllBytes(manifestPath), Charsets.UTF_8)).jsonObject
            Files.write(manifestPath, JsonObject(manifest + ("contentVersion" to JsonPrimitive(fingerprint))).toString().toByteArray(Charsets.UTF_8))
            val revisedA = revision(revisedSource, idA)
            assertNotEquals(originalA, revisedA)

            val catalog = listOf(OccasionCatalogEntry(revisedA, revisedTitle),
                OccasionCatalogEntry(originalB, "Occasion $idB"))
            val library = LocalOccasionLibrary()
            var badCandidate = true
            var failFinalOpen = false
            var failedPromotedToken: String? = null
            var prepared = 0
            val manager = OccasionLibraryManager(registry, installer, library, catalog, { token ->
                if (failFinalOpen && token != a.rootToken && token != b.rootToken) {
                    failedPromotedToken = token
                    error("Test injected failure opening the promoted candidate")
                }
                storage.open(token)
            }) {
                prepared++
                storage.stage(if (badCandidate) sourceA else revisedSource)
            }
            assertTrue(manager.restore().all { it.second is Result.Success<*> })
            assertEquals(listOf(OccasionCatalogStatus.DifferentRevision, OccasionCatalogStatus.Installed),
                manager.rows().map { it.status })
            val previousSession = assertIs<Result.Success<OccasionPackageSession>>(library.open(OccasionId(idA))).data
            val otherSession = assertIs<Result.Success<OccasionPackageSession>>(library.open(OccasionId(idB))).data
            val oldLibraryRevision = library.snapshot().revision

            // Wrong identity/stale choice refuses before copying.
            assertIs<Result.Failure>(manager.replace(b, revisedA))
            assertIs<Result.Failure>(manager.replace(a, originalA))
            assertEquals(0, prepared)
            assertTrue(registry.pendingRemovals().isEmpty())

            // Wrong package bytes refuse; both installed records and live sessions remain unchanged.
            assertIs<Result.Failure>(manager.replace(a, revisedA))
            assertEquals(1, prepared)
            assertEquals(listOf(a, b), registry.snapshot())
            assertTrue(registry.pendingRemovals().isEmpty())
            assertEquals(oldLibraryRevision, library.snapshot().revision)
            assertTrue(previousSession === assertIs<Result.Success<OccasionPackageSession>>(library.open(OccasionId(idA))).data)

            badCandidate = false
            // A promoted but unreadable candidate must not replace the record.
            failFinalOpen = true
            assertIs<Result.Failure>(manager.replace(a, revisedA))
            assertEquals(2, prepared)
            assertEquals(listOf(a, b), registry.snapshot())
            assertTrue(registry.pendingRemovals().isEmpty())
            assertEquals(oldLibraryRevision, library.snapshot().revision)
            assertTrue(previousSession === assertIs<Result.Success<OccasionPackageSession>>(library.open(OccasionId(idA))).data)
            failFinalOpen = false

            val replacement = assertIs<Result.Success<InstalledOccasionRecord>>(manager.replace(a, revisedA)).data
            assertEquals(3, prepared)
            assertEquals(revisedA, replacement.revision)
            assertEquals(revisedTitle, replacement.displayTitle)
            assertNotEquals(a.rootToken, replacement.rootToken)
            assertEquals(listOf(replacement, b), registry.snapshot())
            assertEquals(listOf(a.rootToken), registry.pendingRemovals())
            assertTrue(library.snapshot().revision > oldLibraryRevision)
            assertEquals(listOf(idA, idB), library.entries().map { it.occasion.id.value })
            val updatedSession = assertIs<Result.Success<OccasionPackageSession>>(library.open(OccasionId(idA))).data
            assertEquals(revisedTitle, updatedSession.entry.occasion.name)
            assertEquals(revisedA.contentVersion, updatedSession.entry.contentVersion)
            assertTrue(otherSession === assertIs<Result.Success<OccasionPackageSession>>(library.open(OccasionId(idB))).data)
            assertTrue(manager.rows().all { it.status == OccasionCatalogStatus.Installed })
            val runtime = assertIs<Result.Success<RuntimeContentStore>>(updatedSession.repository.loadRuntimeStore()).data
            val media = runtime.content.mediaAssets.first()
            assertTrue(updatedSession.ownsMedia(media))
            assertTrue(requireNotNull(storage.resolveInstalledMedia(replacement.rootToken, media.path))
                .startsWith(root.toRealPath().resolve("snapshots").resolve(replacement.rootToken)))
            assertTrue(Files.isDirectory(root.resolve("snapshots").resolve(a.rootToken)))
            assertIs<Result.Failure>(manager.replace(a, revisedA))
            assertEquals(3, prepared)

            // Simulate a full process restart: only a committed retired root
            // may be deleted before a new reader opens. A failed promoted
            // candidate remains unqueued and is deliberately not swept.
            val snapshots = root.resolve("snapshots")
            val previousPath = snapshots.resolve(a.rootToken)
            val replacementPath = snapshots.resolve(replacement.rootToken)
            val otherPath = snapshots.resolve(b.rootToken)
            val failedCandidatePath = snapshots.resolve(requireNotNull(failedPromotedToken))
            assertTrue(Files.isDirectory(previousPath) && Files.isDirectory(failedCandidatePath))
            val previousBytes = Files.walk(previousPath).use { paths ->
                paths.filter { Files.isRegularFile(it) }.mapToLong { Files.size(it) }.sum()
            }
            val reopenedRegistry = InstalledOccasionRegistry(DirectoryInstalledOccasionRegistryPersistence(root))
            val reopenedInstaller = LocalOccasionInstaller(reopenedRegistry)
            assertEquals(listOf(a.rootToken), reopenedRegistry.pendingRemovals())
            val refused = reopenedInstaller.cleanupRemovedSnapshots { error("Injected cleanup failure") }
            assertIs<Result.Failure>(refused.single().second)
            assertEquals(listOf(a.rootToken), reopenedRegistry.pendingRemovals())
            assertTrue(Files.isDirectory(previousPath))
            val cleaned = reopenedInstaller.cleanupRemovedSnapshots(storage::deleteRemovedSnapshot).single()
            assertEquals(a.rootToken, cleaned.first)
            val bytes = assertIs<Result.Success<Long>>(cleaned.second).data
            assertTrue(bytes > 0)
            assertEquals(previousBytes, bytes)
            assertTrue(Files.notExists(previousPath))
            assertTrue(Files.isDirectory(replacementPath) && Files.isDirectory(otherPath))
            assertTrue(Files.isDirectory(failedCandidatePath))
            assertTrue(reopenedRegistry.pendingRemovals().isEmpty())
            assertTrue(reopenedInstaller.cleanupRemovedSnapshots(storage::deleteRemovedSnapshot).isEmpty())

            val reopened = LocalOccasionLibrary()
            val reopenedManager = OccasionLibraryManager(reopenedRegistry, reopenedInstaller,
                reopened, catalog, storage::open) { error("Restart must not copy any package.") }
            assertTrue(reopenedManager.restore().all { it.second is Result.Success<*> })
            assertEquals(listOf(replacement, b), reopenedRegistry.snapshot())
            assertEquals(revisedTitle, reopened.entries().first().occasion.name)
            assertTrue(originalManifest.contentEquals(Files.readAllBytes(sourceA.resolve("manifest.json"))))
            assertTrue(originalOccasions.contentEquals(Files.readAllBytes(sourceA.resolve("content/occasions.json"))))
            println("LOCAL REPLACEMENT OK: invalid candidate and promoted-root failure refused; only OccN=$idA replaced; new revision=${revisedA.contentVersion}; other record retained; previous root retained until restart; restart restored.")
            println("LOCAL REPLACEMENT CLEANUP OK: exact retired token=${a.rootToken}; bytes=$bytes; failed candidate, replacement and other root retained; retry succeeded.")
        } finally {
            deleteTestTree(temp)
        }
    }

    @Test
    fun removalWithdrawsOnlySelectedRecordAndReclaimsOnlyQueuedRootOnRestart() = runTest(timeout = 5.minutes) {
        val configured = System.getProperty("syriacplatform.library.packageA") ?: return@runTest
        val sourceA = Path.of(configured).toRealPath()
        val sourceB = Path.of(requireNotNull(System.getProperty("syriacplatform.library.packageB"))).toRealPath()
        val idA = requireNotNull(System.getProperty("syriacplatform.library.occasionA")).toLong()
        val idB = requireNotNull(System.getProperty("syriacplatform.library.occasionB")).toLong()
        require(sourceA != sourceB && idA != idB)
        fun revision(path: Path, id: Long): OccasionPackageRevision {
            val manifest = Json.parseToJsonElement(
                String(Files.readAllBytes(path.resolve("manifest.json")), Charsets.UTF_8)).jsonObject
            return OccasionPackageRevision("org.syriacplatform.preview.occasion$id", id,
                manifest.getValue("contentVersion").jsonPrimitive.content)
        }
        val revisionA = revision(sourceA, idA)
        val revisionB = revision(sourceB, idB)
        val catalog = listOf(OccasionCatalogEntry(revisionA, "Occasion $idA"),
            OccasionCatalogEntry(revisionB, "Occasion $idB"))
        val temp = Files.createTempDirectory("syriac-occasion-remove-")
        try {
            val root = temp.resolve("private")
            val storage = DirectoryOccasionSnapshotStorage(root)
            val registry = InstalledOccasionRegistry(DirectoryInstalledOccasionRegistryPersistence(root))
            val installer = LocalOccasionInstaller(registry)
            val library = LocalOccasionLibrary()
            val manager = OccasionLibraryManager(registry, installer, library, catalog, storage::open) {
                storage.stage(if (it.revision == revisionA) sourceA else sourceB)
            }
            val a = assertIs<Result.Success<InstalledOccasionRecord>>(manager.add(revisionA)).data
            val b = assertIs<Result.Success<InstalledOccasionRecord>>(manager.add(revisionB)).data
            val aPath = root.resolve("snapshots").resolve(a.rootToken)
            val bPath = root.resolve("snapshots").resolve(b.rootToken)
            val bSession = assertIs<Result.Success<OccasionPackageSession>>(library.open(OccasionId(idB))).data
            val before = library.snapshot().revision
            val unrelated = root.resolve("snapshots").resolve("f".repeat(32))
            assertTrue(unrelated != aPath && unrelated != bPath)
            Files.createDirectory(unrelated)
            val sentinel = unrelated.resolve("keep")
            Files.write(sentinel, byteArrayOf(42))

            assertIs<Result.Failure>(manager.remove(a.copy(displayTitle = "Stale title")))
            assertEquals(listOf(a, b), registry.snapshot())
            assertEquals(emptyList(), registry.pendingRemovals())
            assertEquals(before, library.snapshot().revision)

            assertEquals(a, assertIs<Result.Success<InstalledOccasionRecord>>(manager.remove(a)).data)
            assertEquals(listOf(b), registry.snapshot())
            assertEquals(listOf(a.rootToken), registry.pendingRemovals())
            assertTrue(library.snapshot().revision > before)
            assertIs<Result.Failure>(library.open(OccasionId(idA)))
            assertTrue(bSession === assertIs<Result.Success<OccasionPackageSession>>(library.open(OccasionId(idB))).data)
            assertEquals(listOf(OccasionCatalogStatus.Available, OccasionCatalogStatus.Installed),
                manager.rows().map { it.status })
            assertTrue(Files.isDirectory(aPath), "A live process must retain retired files.")
            assertIs<Result.Failure>(manager.remove(a))

            // Re-add before restart; the new immutable root must not be deleted.
            val newA = assertIs<Result.Success<InstalledOccasionRecord>>(manager.add(revisionA)).data
            val newPath = root.resolve("snapshots").resolve(newA.rootToken)
            assertNotEquals(a.rootToken, newA.rootToken)
            assertEquals(listOf(idA, idB), library.entries().map { it.occasion.id.value })
            assertEquals(listOf(a.rootToken), registry.pendingRemovals())
            assertTrue(bSession === assertIs<Result.Success<OccasionPackageSession>>(library.open(OccasionId(idB))).data)

            val restartedRegistry = InstalledOccasionRegistry(DirectoryInstalledOccasionRegistryPersistence(root))
            val restartedInstaller = LocalOccasionInstaller(restartedRegistry)
            assertEquals(listOf(a.rootToken), restartedRegistry.pendingRemovals())
            val refused = restartedInstaller.cleanupRemovedSnapshots { error("Injected cleanup failure") }
            assertIs<Result.Failure>(refused.single().second)
            assertEquals(listOf(a.rootToken), restartedRegistry.pendingRemovals())
            assertTrue(Files.isDirectory(aPath))
            assertFailsWith<IllegalArgumentException> { storage.deleteRemovedSnapshot("../outside") }

            val cleaned = restartedInstaller.cleanupRemovedSnapshots(storage::deleteRemovedSnapshot)
            assertEquals(a.rootToken, cleaned.single().first)
            val bytes = assertIs<Result.Success<Long>>(cleaned.single().second).data
            assertTrue(bytes > 0)
            assertTrue(Files.notExists(aPath))
            assertTrue(Files.isDirectory(bPath) && Files.isDirectory(newPath) && Files.isRegularFile(sentinel))
            assertTrue(restartedRegistry.pendingRemovals().isEmpty())
            assertEquals(0L, storage.deleteRemovedSnapshot(a.rootToken))
            assertTrue(restartedInstaller.cleanupRemovedSnapshots(storage::deleteRemovedSnapshot).isEmpty())
            val reopened = LocalOccasionLibrary()
            val reopenedManager = OccasionLibraryManager(restartedRegistry, restartedInstaller, reopened,
                catalog, storage::open) { error("Restart must not copy packages.") }
            assertTrue(reopenedManager.restore().all { it.second is Result.Success<*> })
            assertEquals(listOf(idA, idB), reopened.entries().map { it.occasion.id.value })
            assertEquals(listOf(b, newA), restartedRegistry.snapshot())
            assertTrue(InstalledOccasionRegistry(DirectoryInstalledOccasionRegistryPersistence(root)).pendingRemovals().isEmpty())
            println("LOCAL REMOVAL OK: exact withdrawal; old files retained while live; re-add isolated; restart cleanup bytes=$bytes; other and unrelated roots retained; failure retried.")
        } finally {
            deleteTestTree(temp)
        }
    }

    private fun deleteTestTree(temp: Path) {
        val paths = Files.walk(temp).use { stream ->
            stream.sorted(Comparator.reverseOrder<Path>()).iterator().asSequence().toList()
        }
        paths.forEach { Files.delete(it) }
    }
}
