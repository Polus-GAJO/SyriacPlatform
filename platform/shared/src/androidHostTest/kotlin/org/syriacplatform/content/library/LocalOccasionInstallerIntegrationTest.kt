package org.syriacplatform.content.library

import java.nio.file.Files
import java.nio.file.Path
import java.util.Comparator
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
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
    private fun deleteTestTree(temp: Path) {
        val paths = Files.walk(temp).use { stream ->
            stream.sorted(Comparator.reverseOrder<Path>()).iterator().asSequence().toList()
        }
        paths.forEach { Files.delete(it) }
    }
}
