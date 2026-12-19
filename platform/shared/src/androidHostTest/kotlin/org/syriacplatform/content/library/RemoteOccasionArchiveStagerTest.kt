package org.syriacplatform.content.library

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.Path
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.Comparator
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RemoteOccasionArchiveStagerTest {
    private val manifest = "{}".encodeToByteArray()
    private val content = "fixture content".encodeToByteArray()
    private val media = byteArrayOf(12, 34, 56, 78, 90, 123, 45, 67)
    private val files = listOf("manifest.json" to manifest, "content/test.json" to content, "media/test.mp3" to media)
    private val expanded = files.sumOf { it.second.size.toLong() }

    private fun zip(items: List<Pair<String, ByteArray>> = files, comment: String? = null): ByteArray =
        ByteArrayOutputStream().let { bytes ->
            ZipOutputStream(bytes, Charsets.UTF_8).use { output ->
                comment?.let { output.setComment(it) }
                items.forEach { (name, data) ->
                    val entry = ZipEntry(name)
                    if (name.startsWith("media/")) {
                        entry.method = ZipEntry.STORED
                        entry.size = data.size.toLong()
                        entry.compressedSize = data.size.toLong()
                        entry.crc = CRC32().apply { update(data) }.value
                    }
                    output.putNextEntry(entry)
                    output.write(data)
                    output.closeEntry()
                }
            }
            bytes.toByteArray()
        }

    private fun hexDigest(bytes: ByteArray): String =
        "sha256:" + MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") {
            (it.toInt() and 255).toString(16).padStart(2, '0')
        }

    private class Selector {
        private val key = KeyPairGenerator.getInstance("EC").apply {
            initialize(ECGenParameterSpec("secp256r1"))
        }.generateKeyPair()
        private val verifier = AndroidCatalogSignatureVerifier(mapOf("archive-fixture" to key.public.encoded))

        fun session(archive: ByteArray, expanded: Long, digest: String, size: Long = archive.size.toLong()):
            Pair<AuthenticatedCatalogSession, RemoteOccasionDownloadTarget> {
            val entry = RemoteOccasionEntry(
                revision = OccasionPackageRevision("org.syriacplatform.sandbox.occasion.379", 379,
                    "sha256:" + "a".repeat(64)),
                entitlementId = "sandbox-occasion-379", title = "Fixture", displayOrder = 1,
                releaseNumber = 1,
                artifact = RemoteOccasionArtifact(OccasionArchiveFormat.ZIP, digest, size, expanded),
                compatibility = RemoteOccasionCompatibility("1", "1.0.0"),
                accessType = OccasionAccessType.FREE,
                availability = RemoteOccasionAvailability.AVAILABLE
            )
            val catalog = RemoteOccasionCatalog(1, DistributionChannel.SANDBOX, 1, listOf(entry))
            val payload = Json.encodeToString(RemoteOccasionCatalog.serializer(), catalog).encodeToByteArray()
            val signature = Signature.getInstance("SHA256withECDSA").run {
                initSign(key.private)
                update(remoteCatalogSigningInput(DistributionChannel.SANDBOX, "archive-fixture", payload))
                sign()
            }
            val accepted = AuthenticatedRemoteCatalog.authenticate(
                DistributionChannel.SANDBOX, "archive-fixture", payload, signature, verifier
            )
            val session = AuthenticatedCatalogSession(DistributionChannel.SANDBOX)
            session.accept(accepted)
            return session to requireNotNull(catalog.downloadTarget(entry.revision))
        }
    }

    private fun selection(archive: ByteArray, size: Long = expanded, digest: String = hexDigest(archive)) =
        Selector().session(archive, size, digest).let { (session, target) ->
            RemoteOccasionArchiveSelection.select(session, target)
        }

    private class Roots(val root: Path, limits: RemoteArchiveLimits = RemoteArchiveLimits()) {
        val transfer = root.resolve("transfer")
        val privateRoot = root.resolve("private")
        val storage = DirectoryOccasionSnapshotStorage(privateRoot)
        val stager = RemoteOccasionArchiveStager(transfer, storage, limits)

        fun assertNoTransfersOrPublishedSnapshots() {
            for (directory in listOf(transfer, privateRoot.resolve("snapshots"))) {
                if (Files.exists(directory)) Files.list(directory).use { assertEquals(0L, it.count()) }
            }
        }
    }

    private fun cleanup(root: Path) {
        Files.walk(root).use { stream ->
            stream.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
        }
    }

    @Test
    fun exactSignedTargetAndSuccessfulStagingWithoutPublication() = runTest {
        val temp = Files.createTempDirectory("remote-archive-good-")
        try {
            val root = Roots(temp)
            val bytes = zip()
            val (session, target) = Selector().session(bytes, expanded, hexDigest(bytes))
            assertFailsWith<IllegalArgumentException> {
                RemoteOccasionArchiveSelection.select(session, target.copy(catalogSequence = 2))
            }
            assertFailsWith<IllegalArgumentException> {
                RemoteOccasionArchiveSelection.select(session, target.copy(archiveSha256 = "sha256:" + "b".repeat(64)))
            }
            val staged = root.stager.stage(RemoteOccasionArchiveSelection.select(session, target)) {
                ByteArrayInputStream(bytes)
            }
            files.forEach { (name, data) -> assertContentEquals(data, staged.readBytesOrNull(name)) }
            assertTrue(isOccasionSnapshotToken(staged.rootToken))
            root.assertNoTransfersOrPublishedSnapshots()
            assertTrue(Files.isDirectory(root.privateRoot.resolve("staging").resolve(staged.rootToken)))
            println("REMOTE ARCHIVE VERIFIED / STAGED ONLY OK")
        } finally { cleanup(temp) }
    }

    @Test
    fun rejectLengthDigestAndDeclaredLimitsBeforeStaging() = runTest {
        val temp = Files.createTempDirectory("remote-archive-transfer-")
        try {
            val root = Roots(temp)
            val bytes = zip()
            val target = selection(bytes)
            for (wrong in listOf(bytes.copyOf(bytes.size - 1), bytes + byteArrayOf(0),
                bytes.copyOf().also { it[0] = (it[0].toInt() xor 1).toByte() })) {
                assertFails { root.stager.stage(target) { ByteArrayInputStream(wrong) } }
                root.assertNoTransfersOrPublishedSnapshots()
                assertFalse(Files.exists(root.privateRoot.resolve("staging")))
            }
            val limited = Roots(temp, RemoteArchiveLimits(maxArchiveBytes = bytes.size.toLong() - 1))
            var opened = false
            assertFails { limited.stager.stage(target) { opened = true; ByteArrayInputStream(bytes) } }
            assertFalse(opened)
            val limitedExpanded = Roots(temp, RemoteArchiveLimits(maxExpandedBytes = expanded - 1))
            assertFails { limitedExpanded.stager.stage(target) { opened = true; ByteArrayInputStream(bytes) } }
            assertFalse(opened)
            println("REMOTE ARCHIVE SHORT / LONG / SHA256 / LIMITS REJECTED")
        } finally { cleanup(temp) }
    }

    @Test
    fun rejectUnsafeDuplicateAndCollidingPathsBeforeStaging() = runTest {
        val temp = Files.createTempDirectory("remote-archive-paths-")
        try {
            val root = Roots(temp)
            val badNames = listOf("../escape", "content/../escape", "/media/x", "media\\x", "media/CON.txt",
                "media/a.", "outside/test", "media/\u0065\u0301.txt")
            for (name in badNames) {
                val items = files + (name to media)
                val bytes = zip(items)
                assertFails { root.stager.stage(selection(bytes, expanded + media.size)) { ByteArrayInputStream(bytes) } }
                root.assertNoTransfersOrPublishedSnapshots()
            }
            for (aliases in listOf(
                listOf("media/Case" to media, "media/case" to media),
                listOf("media/dir" to media, "media/dir/a" to media),
                listOf("media/Dir/a" to media, "media/dir/b" to media)
            )) {
                val bytes = zip(files + aliases)
                assertFails { root.stager.stage(selection(bytes, expanded + 2 * media.size)) { ByteArrayInputStream(bytes) } }
            }
            // ZipOutputStream itself prevents duplicate names; edit both local
            // and central name bytes of a same-length synthetic entry instead.
            val duplicate = zip(files + ("media/copy.mp3" to media))
            replaceAllAscii(duplicate, "media/copy.mp3", "media/test.mp3")
            assertFails { root.stager.stage(selection(duplicate, expanded + media.size)) { ByteArrayInputStream(duplicate) } }
            root.assertNoTransfersOrPublishedSnapshots()
            assertFalse(Files.exists(root.privateRoot.resolve("staging")))
            assertFalse(Files.exists(temp.resolve("escape")))
            println("REMOTE ARCHIVE PATH / DUPLICATE / COLLISION REJECTED")
        } finally { cleanup(temp) }
    }

    @Test
    fun rejectMetadataSizeLinkAndCorruptionEvenWithMatchingArchiveHash() = runTest {
        val temp = Files.createTempDirectory("remote-archive-structure-")
        try {
            val root = Roots(temp)
            val good = zip()
            assertFails {
                root.stager.stage(selection(good, expanded + 1)) { ByteArrayInputStream(good) }
            }
            val limited = Roots(temp, RemoteArchiveLimits(maxEntries = 2))
            assertFails { limited.stager.stage(selection(good)) { ByteArrayInputStream(good) } }
            val commented = zip(comment = "not supported")
            assertFails { root.stager.stage(selection(commented)) { ByteArrayInputStream(commented) } }
            val link = good.copyOf()
            val directory = littleEndian(link).getInt(link.size - 22 + 16)
            littleEndian(link).putInt(directory + 38, 0xA1FF0000.toInt())
            assertFails { root.stager.stage(selection(link)) { ByteArrayInputStream(link) } }
            val mismatch = good.copyOf()
            // Change a central name only, retaining its original local header.
            val secondCentral = directory + 46 + "manifest.json".length
            val nameOffset = secondCentral + 46 + "content/".length
            mismatch[nameOffset] = 'b'.code.toByte()
            assertFails { root.stager.stage(selection(mismatch)) { ByteArrayInputStream(mismatch) } }
            root.assertNoTransfersOrPublishedSnapshots()
            assertFalse(Files.exists(root.privateRoot.resolve("staging")))

            // CRC does not match a corrupted STORED entry even if the provider
            // signed the outer hash of those bytes.
            val crc = good.copyOf()
            val index = findBytes(crc, media)
            assertTrue(index >= 0)
            crc[index] = (crc[index].toInt() xor 1).toByte()
            assertFails { root.stager.stage(selection(crc)) { ByteArrayInputStream(crc) } }
            root.assertNoTransfersOrPublishedSnapshots()
            println("REMOTE ARCHIVE STRUCTURE / LINKS / EXPANDED SIZE / CRC REJECTED")
        } finally { cleanup(temp) }
    }

    @Test
    fun cancellationCleansOnlyTransferFile() = runTest {
        val temp = Files.createTempDirectory("remote-archive-cancel-")
        try {
            val root = Roots(temp)
            Files.createDirectories(root.transfer)
            val unrelated = root.transfer.resolve("unrelated.txt")
            Files.write(unrelated, byteArrayOf(1))
            val bytes = zip()
            val selected = selection(bytes)
            val work = async(start = CoroutineStart.LAZY) {
                val job = requireNotNull(currentCoroutineContext()[Job])
                root.stager.stage(selected) {
                    object : ByteArrayInputStream(bytes) {
                        override fun read(b: ByteArray, off: Int, len: Int): Int {
                            val got = super.read(b, off, minOf(len, 10))
                            job.cancel()
                            return got
                        }
                    }
                }
            }
            work.start()
            assertFailsWith<CancellationException> { work.await() }
            assertTrue(Files.exists(unrelated))
            Files.list(root.transfer).use { assertEquals(1L, it.count()) }
            assertFalse(Files.exists(root.privateRoot.resolve("staging")))
            println("REMOTE ARCHIVE CANCEL / EXACT TEMP CLEANUP OK")
        } finally { cleanup(temp) }
    }

    private fun littleEndian(bytes: ByteArray) = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)

    private fun findBytes(bytes: ByteArray, wanted: ByteArray, start: Int = 0): Int =
        (start..(bytes.size - wanted.size)).firstOrNull { i ->
            wanted.indices.all { j -> bytes[i + j] == wanted[j] }
        } ?: -1

    private fun replaceAllAscii(bytes: ByteArray, from: String, to: String) {
        val a = from.encodeToByteArray()
        val b = to.encodeToByteArray()
        require(a.size == b.size)
        var next = 0
        var found = 0
        while (true) {
            val index = findBytes(bytes, a, next)
            if (index < 0) break
            b.copyInto(bytes, index)
            next = index + b.size
            found++
        }
        assertEquals(2, found)
    }
}
