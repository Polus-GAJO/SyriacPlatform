package org.syriacplatform.content.library

import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.StandardOpenOption.CREATE_NEW
import java.nio.file.StandardOpenOption.WRITE
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.time.LocalDateTime
import java.util.Comparator
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import org.syriacplatform.common.result.Result
import org.syriacplatform.common.types.OccasionId
import org.syriacplatform.content.runtime.RuntimeContentStore

/**
 * MO.6.3A explicitly selected, local real-package round trip. The input is an
 * already generated, traceable standalone preview, never an author DB/export.
 * Installed copies and working archives live in a newly owned temporary directory.
 * MO.6.3C optionally retains only the verified ZIP and unsigned metadata in an
 * explicitly generated local sandbox candidate. No upload, publication,
 * persistent signing keys, production catalog or UI.
 */
class RemoteRealOccasionArchiveTest {
    private data class InputFile(val path: Path, val name: String, val size: Long)

    private data class Candidate(
        val entry: RemoteOccasionEntry,
        val archive: Path,
        val manifest: ByteArray,
        val fileCount: Int,
        val mediaCount: Int
    )

    @Test
    fun signedControlledArchivesInstallAndReopenTwoRealPackages() = runTest(timeout = 20.minutes) {
        // This test is only selected with explicit library paths and opt-in.
        if (System.getProperty("syriacplatform.library.remoteRealPackageTest") != "true") return@runTest
        val ids = listOf(
            requireNotNull(System.getProperty("syriacplatform.library.occasionA")).toLong(),
            requireNotNull(System.getProperty("syriacplatform.library.occasionB")).toLong()
        )
        val sources = listOf(
            Path.of(requireNotNull(System.getProperty("syriacplatform.library.packageA"))),
            Path.of(requireNotNull(System.getProperty("syriacplatform.library.packageB")))
        )
        require(sources.all { Files.isDirectory(it, NOFOLLOW_LINKS) })
        val roots = sources.map { it.toRealPath() }
        require(ids.all { it > 0 } && ids.distinct().size == 2 &&
            roots[0] != roots[1] && !roots[0].startsWith(roots[1]) && !roots[1].startsWith(roots[0]))
        val temp = Files.createTempDirectory("syriac-remote-real-")
        try {
            val work = temp.toRealPath()
            require(roots.none { work.startsWith(it) || it.startsWith(work) })
            val candidates = roots.zip(ids).mapIndexed { index, (root, id) ->
                prepareCandidate(root, id, index.toLong(), work.resolve("occasion-$id.zip"))
            }

            verifyCandidates(work, candidates, ids)
            println("REMOTE REAL TWO PACKAGES / SIGNED ARCHIVE / ISOLATION OK")
        } finally {
            // Only files under the new test-owned directory (never any inputs).
            Files.walk(temp).use { stream ->
                stream.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
            }
        }
    }

    /**
     * Verify the two actual publication-draft packages through the same temporary
     * signed SANDBOX install/reopen path. The temporary catalog and key are never
     * retained; only archive bytes and a non-catalog review report are saved.
     * Commercial classification is independent of archive content.
     */
    @Test
    fun preparePublicationDraftArchives() = runTest(timeout = 20.minutes) {
        val configured = System.getProperty("syriacplatform.publication.draftRoot") ?: return@runTest
        val requested = Path.of(configured).toAbsolutePath().normalize()
        require(Files.isDirectory(requested, NOFOLLOW_LINKS) && requested.toRealPath() == requested)
        require(requested.parent.fileName.toString() == "publication-drafts" &&
            requested.fileName.toString().matches(Regex("[0-9a-f]{32}"))) { "Invalid publication draft root." }
        val retained = requested.resolve("verified")
        require(Files.notExists(retained, NOFOLLOW_LINKS)) { "Draft archives already retained." }
        val ids = listOf(370L, 379L)
        val roots = ids.map { id ->
            requested.resolve("occasion-$id").resolve("package").also {
                require(Files.isDirectory(it, NOFOLLOW_LINKS) && it.toRealPath() == it)
            }
        }
        val temp = Files.createTempDirectory("syriac-publication-draft-")
        try {
            val work = temp.toRealPath()
            require(!work.startsWith(requested) && !requested.startsWith(work))
            val candidates = roots.zip(ids).mapIndexed { index, (root, id) ->
                prepareCandidate(root, id, index.toLong(), work.resolve("occasion-$id.zip"),
                    expectedPackageId = "org.syriacplatform.occasion$id")
            }
            verifyCandidates(work, candidates, ids)
            require(Files.getFileStore(requested).usableSpace >=
                candidates.sumOf { it.entry.artifact.downloadSizeBytes } + 1024L * 1024)
            Files.createDirectory(retained)
            val records = candidates.map { candidate ->
                val entry = candidate.entry
                val artifact = entry.artifact
                val file = "occasion-${entry.revision.occasionId}-${artifact.archiveSha256.removePrefix("sha256:")}.zip"
                val output = retained.resolve(file)
                Files.copy(candidate.archive, output)
                require(Files.size(output) == artifact.downloadSizeBytes &&
                    sha256OfFile(output) == artifact.archiveSha256) { "Retained draft archive differs." }
                buildJsonObject {
                    put("occasionId", entry.revision.occasionId)
                    put("proposedPackageId", entry.revision.packageId)
                    put("title", entry.title)
                    put("contentVersion", entry.revision.contentVersion)
                    put("archiveSha256", artifact.archiveSha256)
                    put("archiveFile", file)
                    put("downloadSizeBytes", artifact.downloadSizeBytes)
                    put("installedSizeBytes", artifact.installedSizeBytes)
                    put("mediaFileCount", candidate.mediaCount)
                    put("targetSchemaVersion", entry.compatibility.targetSchemaVersion)
                    put("minimumCoreVersion", entry.compatibility.minimumCoreVersion)
                }
            }
            val report = buildJsonObject {
                put("kind", "LOCAL_PUBLICATION_REVIEW_ONLY")
                put("runId", requested.fileName.toString())
                put("archives", JsonArray(records))
            }
            val reportBytes = (Json { prettyPrint = true }
                .encodeToString(JsonObject.serializer(), report) + "\n").encodeToByteArray()
            Files.write(retained.resolve("draft-artifacts.json"), reportBytes, CREATE_NEW, WRITE)
            println("PUBLICATION DRAFT ARCHIVES VERIFIED / BOTH REOPENED / NO PUBLISH")
        } finally {
            Files.walk(temp).use { stream -> stream.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) } }
        }
    }

    /**
     * MO.6.3C: build input is a fresh, isolated package from the explicit
     * buildtools sandbox task. Only retain the exact locally verified ZIP
     * and its unsigned catalog metadata; neither is a published release.
     */
    @Test
    fun prepareSinglePrivateUploadCandidate() = runTest(timeout = 20.minutes) {
        val configured = System.getProperty("syriacplatform.sandbox.candidateRoot") ?: return@runTest
        val id = requireNotNull(System.getProperty("syriacplatform.sandbox.candidateOccasion")).toLong()
        require(id > 0)
        val requestedRoot = Path.of(configured).toAbsolutePath().normalize()
        require(Files.isDirectory(requestedRoot, NOFOLLOW_LINKS))
        val root = requestedRoot.toRealPath()
        require(root.fileName.toString().matches(Regex("[0-9a-f]{32}")) &&
            root.parent.fileName.toString() == "sandbox-candidates") { "Not a sandbox candidate root." }
        val packageRoot = root.resolve("package")
        require(Files.isDirectory(packageRoot, NOFOLLOW_LINKS) && packageRoot.toRealPath() == packageRoot)
        val retained = root.resolve("validated")
        require(Files.notExists(retained, NOFOLLOW_LINKS)) { "Candidate already prepared; choose a new run." }
        val temp = Files.createTempDirectory("syriac-r2-candidate-")
        try {
            val work = temp.toRealPath()
            require(!work.startsWith(root) && !root.startsWith(work))
            val candidate = prepareCandidate(packageRoot, id, 0, work.resolve("candidate.zip"))
            val catalog = verifyCandidates(work, listOf(candidate), listOf(id))
            val artifact = candidate.entry.artifact
            val objectKey = "occasion-$id-${artifact.archiveSha256.removePrefix("sha256:")}.zip"
            // Only make these new, local outputs after the same verification
            // used by the previous real-package test completes successfully.
            require(Files.getFileStore(root).usableSpace >= artifact.downloadSizeBytes + 1024L * 1024)
            Files.createDirectory(retained)
            val output = retained.resolve(objectKey)
            Files.copy(candidate.archive, output)
            require(Files.size(output) == artifact.downloadSizeBytes &&
                sha256OfFile(output) == artifact.archiveSha256) { "Retained archive differs from verified bytes." }
            val catalogBytes = (Json { prettyPrint = true }
                .encodeToString(RemoteOccasionCatalog.serializer(), catalog) + "\n").encodeToByteArray()
            Files.write(retained.resolve("candidate-catalog.json"), catalogBytes, CREATE_NEW, WRITE)
            println("R2 CANDIDATE OCCASION: $id")
            println("R2 CANDIDATE CONTENT VERSION: ${candidate.entry.revision.contentVersion}")
            println("R2 CANDIDATE ARCHIVE SHA256: ${artifact.archiveSha256}")
            println("R2 CANDIDATE ARCHIVE BYTES: ${artifact.downloadSizeBytes}")
            println("R2 CANDIDATE EXPANDED BYTES: ${artifact.installedSizeBytes}")
            println("R2 CANDIDATE OBJECT KEY: $objectKey")
            println("R2 CANDIDATE LOCAL ZIP: $output")
            println("R2 CANDIDATE LOCAL CATALOG: ${retained.resolve("candidate-catalog.json")}")
            println("R2 LOCAL CANDIDATE VERIFIED / RETAINED / NOT UPLOADED")
        } finally {
            Files.walk(temp).use { stream ->
                stream.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
            }
        }
    }


    /**
     * Opt-in MO.6.3C host test of the newly downloaded exact R2 artifact.
     * Transport stays in the local PowerShell harness, so this test receives
     * neither credentials nor the signed URL. The original upload ZIP is
     * never opened; the local manifest is used only for a post-install assertion.
     */
    @Test
    fun installDownloadedPrivateR2Candidate() = runTest(timeout = 20.minutes) {
        val configured = System.getProperty("syriacplatform.sandbox.downloadRoot") ?: return@runTest
        val downloadRoot = Path.of(configured).toAbsolutePath().normalize()
        require(Files.isDirectory(downloadRoot, NOFOLLOW_LINKS) && downloadRoot.toRealPath() == downloadRoot)
        require(downloadRoot.fileName.toString().matches(Regex("[0-9a-f]{32}")) &&
            downloadRoot.parent.fileName.toString() == "sandbox-downloads")
        val anchorPath = Path.of(requireNotNull(System.getProperty("syriacplatform.sandbox.anchorPath")))
        val anchor = Json.parseToJsonElement(readSmallMetadata(anchorPath).decodeToString(throwOnInvalidSequence = true)).jsonObject
        fun field(name: String) = anchor.getValue(name).jsonPrimitive.content
        val id = field("occasionId").toLong()
        val runId = field("candidateRunId")
        val hash = field("archiveSha256")
        val contentVersion = field("contentVersion")
        val archiveBytes = field("downloadSizeBytes").toLong()
        val expandedBytes = field("installedSizeBytes").toLong()
        val fileCount = field("fileCount").toInt()
        val mediaCount = field("mediaCount").toInt()
        require(id == 370L && runId.matches(Regex("[0-9a-f]{32}")) &&
            isTraceableRevision(hash) && isTraceableRevision(contentVersion))
        require(field("objectKey") == "occasion-$id-${hash.removePrefix("sha256:")}.zip")

        val candidateBase = Path.of(requireNotNull(System.getProperty("syriacplatform.sandbox.candidatesRoot"))).toRealPath()
        val candidateRoot = candidateBase.resolve(runId)
        require(Files.isDirectory(candidateRoot, NOFOLLOW_LINKS) && candidateRoot.toRealPath() == candidateRoot)
        val catalogPath = candidateRoot.resolve("validated/candidate-catalog.json")
        val retainedCatalog = decodeRemoteOccasionCatalog(readSmallMetadata(catalogPath).decodeToString(throwOnInvalidSequence = true))
        require(retainedCatalog.channel == DistributionChannel.SANDBOX && retainedCatalog.catalogSequence == 1L)
        val entry = retainedCatalog.entries.single()
        assertEquals(OccasionPackageRevision(field("packageId"), id, contentVersion), entry.revision)
        assertEquals(RemoteOccasionArtifact(OccasionArchiveFormat.ZIP, hash, archiveBytes, expandedBytes), entry.artifact)
        require(entry.accessType == OccasionAccessType.FREE &&
            entry.availability == RemoteOccasionAvailability.AVAILABLE &&
            entry.displayOrder == 0L && entry.releaseNumber == 1L &&
            entry.entitlementId == "sandbox-preview-$id")
        val downloaded = downloadRoot.resolve("downloaded.zip")
        require(Files.isRegularFile(downloaded, NOFOLLOW_LINKS) && downloaded.toRealPath() == downloaded)
        assertEquals(archiveBytes, Files.size(downloaded))
        val manifest = readSmallMetadata(candidateRoot.resolve("package/manifest.json"))
        // Older retained metadata used packageName. Copy only the authored title
        // in memory, then require the verified archive's installed name to match.
        val title = authoredTitle(readSmallMetadata(candidateRoot.resolve("package/content/occasions.json")), id)
        val candidate = Candidate(entry.copy(title = title), downloaded, manifest, fileCount, mediaCount)
        val temp = Files.createTempDirectory("syriac-r2-downloaded-")
        try {
            val work = temp.toRealPath()
            require(!work.startsWith(downloadRoot) && !downloadRoot.startsWith(work) &&
                !work.startsWith(candidateRoot) && !candidateRoot.startsWith(work))
            // The existing stager independently verifies the full compressed
            // SHA-256 and length, ZIP inventory, CRC and expanded data before
            // the guarded sandbox installation and fresh library reopen.
            verifyCandidates(work, listOf(candidate), listOf(id), expectedMediaCount = mediaCount)
            println("R2 DOWNLOADED ARCHIVE / SIGNED TARGET / INSTALL / REOPEN OK: OccN=$id; bytes=$archiveBytes; SHA256=$hash")
        } finally {
            Files.walk(temp).use { stream ->
                stream.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
            }
        }
    }

    private fun readSmallMetadata(path: Path): ByteArray {
        require(Files.isRegularFile(path, NOFOLLOW_LINKS) && Files.size(path) in 1L..(2L * 1024 * 1024)) {
            "Missing or oversized local test metadata."
        }
        return Files.readAllBytes(path)
    }

    private fun authoredTitle(bytes: ByteArray, id: Long): String {
        val collection = Json.parseToJsonElement(bytes.decodeToString(throwOnInvalidSequence = true)).jsonObject
        val occasion = collection.getValue("items").jsonArray.single().jsonObject
        require(occasion.getValue("id").jsonPrimitive.content.toLong() == id)
        val name = occasion.getValue("name").jsonPrimitive
        require(name.isString && name.content.isNotBlank())
        return name.content
    }

    private suspend fun verifyCandidates(
        work: Path, candidates: List<Candidate>, ids: List<Long>, expectedMediaCount: Int? = null
    ): RemoteOccasionCatalog {
        // The source ZIPs already occupy disk. Install the expanded roots
        // plus at most one extra compressed transfer, leaving a margin.
        val requiredSpace = candidates.sumOf { it.entry.artifact.installedSizeBytes } +
            candidates.maxOf { it.entry.artifact.downloadSizeBytes } + 256L * 1024 * 1024
        require(Files.getFileStore(work).usableSpace >= requiredSpace) {
            "Insufficient temporary disk space for verified real-package installation."
        }

        val catalog = RemoteOccasionCatalog(1, DistributionChannel.SANDBOX, 1,
            candidates.map { it.entry })
        val key = KeyPairGenerator.getInstance("EC").apply {
            initialize(ECGenParameterSpec("secp256r1"))
        }.generateKeyPair()
        val payload = Json.encodeToString(RemoteOccasionCatalog.serializer(), catalog).encodeToByteArray()
        val keyId = "real-local-fixture"
        val signature = Signature.getInstance("SHA256withECDSA").run {
            initSign(key.private)
            update(remoteCatalogSigningInput(catalog.channel, keyId, payload))
            sign()
        }
        val authenticated = AuthenticatedRemoteCatalog.authenticate(catalog.channel, keyId, payload, signature,
            AndroidCatalogSignatureVerifier(mapOf(keyId to key.public.encoded)))

        val privateRoot = work.resolve("private")
        val transferRoot = work.resolve("transfer")
        val storage = DirectoryOccasionSnapshotStorage(privateRoot)
        val registry = InstalledOccasionRegistry(DirectoryInstalledOccasionRegistryPersistence(privateRoot))
        val installer = LocalOccasionInstaller(registry)
        val coordinator = RemoteOccasionSandboxInstaller(installer, storage::open)
        val stager = RemoteOccasionArchiveStager(transferRoot, storage)
        coordinator.accept(authenticated)
        val records = mutableListOf<InstalledOccasionRecord>()
        for (candidate in candidates) {
            val target = requireNotNull(catalog.downloadTarget(candidate.entry.revision))
            val record = assertIs<Result.Success<InstalledOccasionRecord>>(
                coordinator.install(target) { selection ->
                    stager.stage(selection) { Files.newInputStream(candidate.archive, NOFOLLOW_LINKS) }
                }, "Failed verified real archive for ${candidate.entry.revision.occasionId}").data
            assertEquals(candidate.entry.revision, record.revision)
            assertEquals(candidate.entry.title, record.displayTitle, "Catalog title must equal the authored rite name.")
            records += record
            assertEquals(records, registry.snapshot())
            assertContentEquals(candidate.manifest, storage.open(record.rootToken).readBytesOrNull("manifest.json"))
            println("REMOTE REAL ARCHIVE VERIFIED: OccN=${record.revision.occasionId}; " +
                "files=${candidate.fileCount}; mediaFiles=${candidate.mediaCount}; " +
                "expandedBytes=${candidate.entry.artifact.installedSizeBytes}; " +
                "archiveBytes=${candidate.entry.artifact.downloadSizeBytes}; " +
                "contentVersion=${record.revision.contentVersion}; archiveSha256=${candidate.entry.artifact.archiveSha256}")
        }
        assertEquals(records.size, records.map { it.rootToken }.distinct().size)
        assertTrue(registry.pendingRemovals().isEmpty())
        Files.list(transferRoot).use { assertEquals(0L, it.count(), "Transfer archives must be cleaned.") }

        // Simulate a fresh registry + library using only committed roots.
        val restarted = InstalledOccasionRegistry(DirectoryInstalledOccasionRegistryPersistence(privateRoot))
        val reader = LocalOccasionInstaller(restarted)
        val library = LocalOccasionLibrary()
        assertEquals(records, restarted.snapshot())
        for ((index, record) in records.withIndex()) {
            assertIs<Result.Success<OccasionLibraryEntry>>(library.admitInstalled(reader, record, storage::open))
            val id = OccasionId(ids[index])
            val session = assertIs<Result.Success<OccasionPackageSession>>(library.open(id)).data
            assertEquals(record.revision.contentVersion, session.entry.contentVersion)
            val runtime = assertIs<Result.Success<RuntimeContentStore>>(session.repository.loadRuntimeStore()).data
            assertTrue(runtime.content.mediaAssets.isNotEmpty(), "Expected actual packaged media.")
            expectedMediaCount?.let { assertEquals(it, runtime.content.mediaAssets.size) }
            for (media in runtime.content.mediaAssets) {
                assertTrue(session.ownsMedia(media))
                assertTrue(Files.size(requireNotNull(storage.resolveInstalledMedia(record.rootToken, media.path))) > 0)
            }
            assertIs<Result.Success<*>>(session.repository.loadOccasion(id))
            for (other in ids.filter { it != id.value }) {
                assertIs<Result.Failure>(session.repository.loadOccasion(OccasionId(other)))
            }
            println("REMOTE REAL REOPEN OK: OccN=${id.value}; declaredMedia=${runtime.content.mediaAssets.size}")
        }
        assertEquals(ids, library.entries().map { it.occasion.id.value })
        return catalog
    }

    private fun prepareCandidate(root: Path, id: Long, order: Long, archive: Path,
        expectedPackageId: String = "org.syriacplatform.preview.occasion$id"): Candidate {
        val limits = RemoteArchiveLimits()
        val files = mutableListOf<InputFile>()
        var expanded = 0L
        var traversed = 0
        Files.walk(root).use { stream ->
            val iterator = stream.iterator()
            while (iterator.hasNext()) {
                val path = iterator.next()
                if (path == root) continue
                require(++traversed <= 100_000) { "Input inventory limit exceeded." }
                val name = root.relativize(path).joinToString("/")
                require(isSafeOccasionPackagePath(name) && path.toRealPath().startsWith(root)) {
                    "Nonportable or uncontained input path."
                }
                require(!Files.isSymbolicLink(path)) { "Input links are refused." }
                if (Files.isDirectory(path, NOFOLLOW_LINKS)) {
                    require(name == "content" || name == "media" || name.startsWith("content/") || name.startsWith("media/")) {
                        "Unexpected directory in standalone package: $name"
                    }
                    continue
                }
                require(Files.isRegularFile(path, NOFOLLOW_LINKS) &&
                    (name == "manifest.json" || name.startsWith("content/") || name.startsWith("media/"))) {
                    "Unexpected input entry: $name"
                }
                require(files.size < limits.maxEntries && name.encodeToByteArray().size <= 1024)
                val size = Files.size(path)
                require(size >= 0 && size < 0xffffffffL && size <= limits.maxExpandedBytes - expanded) {
                    "Input exceeds ZIP32/expanded size limits."
                }
                expanded += size
                files += InputFile(path, name, size)
            }
        }
        require(files.any { it.name.startsWith("content/") })
        val manifestFile = files.single { it.name == "manifest.json" }
        require(manifestFile.size in 1L..(2L * 1024 * 1024)) { "Manifest size limit." }
        val manifest = Files.readAllBytes(manifestFile.path)
        require(manifest.size.toLong() == manifestFile.size)
        val metadata = Json.parseToJsonElement(manifest.decodeToString(throwOnInvalidSequence = true)).jsonObject
        val packageId = metadata.getValue("packageId").jsonPrimitive.content
        require(packageId == expectedPackageId) { "Wrong package identity for this local verification." }
        val contentVersion = metadata.getValue("contentVersion").jsonPrimitive.content
        require(isTraceableRevision(contentVersion)) { "Rebuild this legacy preview with the traceable exporter first." }
        require(metadata.getValue("profile").jsonPrimitive.content.equals("Occasion", ignoreCase = true))
        val compatibility = metadata.getValue("compatibility").jsonObject
        val title = authoredTitle(readSmallMetadata(files.single { it.name == "content/occasions.json" }.path), id)

        // Deliberately temporary writer, not the production publisher.
        // Fixed DOS-representable time avoids generated timestamp extra fields.
        // File-only UTF-8 DEFLATE entries with the standard signed data descriptor.
        val reserve = minOf(limits.maxArchiveBytes, expanded + 64L * 1024 * 1024) + 256L * 1024 * 1024
        require(Files.getFileStore(archive.parent).usableSpace >= reserve) {
            "Insufficient temporary disk space for real-package ZIP creation."
        }
        val buffer = ByteArray(65536)
        ZipOutputStream(BoundedOutput(Files.newOutputStream(archive, CREATE_NEW, WRITE),
            limits.maxArchiveBytes), Charsets.UTF_8).use { zip ->
            zip.setLevel(Deflater.BEST_SPEED)
            for (file in files.sortedBy { it.name }) {
                val entry = ZipEntry(file.name)
                entry.setTimeLocal(LocalDateTime.of(2000, 1, 1, 0, 0))
                zip.putNextEntry(entry)
                var read = 0L
                Files.newInputStream(file.path, NOFOLLOW_LINKS).use { input ->
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        require(n > 0 && n.toLong() <= file.size - read) { "Input changed while archiving." }
                        zip.write(buffer, 0, n)
                        read += n
                    }
                }
                require(read == file.size) { "Input changed while archiving." }
                zip.closeEntry()
            }
        }
        val hash = sha256OfFile(archive)
        val artifact = RemoteOccasionArtifact(OccasionArchiveFormat.ZIP, hash, Files.size(archive), expanded)
        limits.requireArtifact(artifact)
        return Candidate(RemoteOccasionEntry(
            revision = OccasionPackageRevision(packageId, id, contentVersion),
            entitlementId = "sandbox-preview-$id",
            title = title,
            displayOrder = order, releaseNumber = 1,
            artifact = artifact,
            compatibility = RemoteOccasionCompatibility(
                compatibility.getValue("targetSchemaVersion").jsonPrimitive.content,
                compatibility.getValue("minimumCoreVersion").jsonPrimitive.content
            ),
            accessType = OccasionAccessType.FREE,
            availability = RemoteOccasionAvailability.AVAILABLE
        ), archive, manifest, files.size, files.count { it.name.startsWith("media/") })
    }

    private fun sha256OfFile(path: Path): String {
        val buffer = ByteArray(65536)
        val digest = MessageDigest.getInstance("SHA-256")
        Files.newInputStream(path, NOFOLLOW_LINKS).use { input ->
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        return "sha256:" + digest.digest().joinToString("") {
            (it.toInt() and 255).toString(16).padStart(2, '0')
        }
    }

    private class BoundedOutput(private val out: OutputStream, private val limit: Long) : OutputStream() {
        private var count = 0L
        override fun write(value: Int) {
            require(count < limit) { "Archive exceeds compressed size limit." }
            out.write(value)
            count++
        }
        override fun write(bytes: ByteArray, offset: Int, length: Int) {
            require(length >= 0 && length.toLong() <= limit - count) { "Archive exceeds compressed size limit." }
            out.write(bytes, offset, length)
            count += length
        }
        override fun flush() = out.flush()
        override fun close() = out.close()
    }
}
