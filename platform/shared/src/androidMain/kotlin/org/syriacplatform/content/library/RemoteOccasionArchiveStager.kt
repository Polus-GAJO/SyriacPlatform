package org.syriacplatform.content.library

import java.io.FilterInputStream
import java.io.InputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.StandardOpenOption.TRUNCATE_EXISTING
import java.nio.file.StandardOpenOption.WRITE
import java.security.MessageDigest
import java.text.Normalizer
import java.util.Locale
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Isolated Android/JVM transport boundary. The caller provides a newly opened
 * authorized byte stream (local synthetic fixtures in MO.6.2B). No HTTP,
 * entitlement, registry mutation, or snapshot promotion here.
 * Both roots must be app-private and owned by one process. Only the exact
 * transfer temporary file created by this invocation is cleaned here.
 */
internal class RemoteOccasionArchiveStager(
    private val transferRoot: Path,
    private val storage: DirectoryOccasionSnapshotStorage,
    private val limits: RemoteArchiveLimits = RemoteArchiveLimits()
) {
    suspend fun stage(
        selection: RemoteOccasionArchiveSelection,
        openSource: () -> InputStream
    ): StagedOccasionSnapshot = withContext(Dispatchers.IO) {
        val artifact = selection.artifact
        limits.requireArtifact(artifact)
        currentCoroutineContext().ensureActive()
        Files.createDirectories(transferRoot)
        require(Files.isDirectory(transferRoot, NOFOLLOW_LINKS)) { "Invalid private transfer root." }
        val part = Files.createTempFile(transferRoot.toRealPath(), "occasion-transfer-", ".zip")
        try {
            receiveExactly(part, artifact, openSource)
            // No ZIP parsing until full compressed size and SHA-256 match.
            val inventory = inspectZip32(part, artifact, limits)
            ZipFile(part.toFile(), Charsets.UTF_8).use { zip ->
                val entries = zip.entries().asSequence().toList()
                require(entries.size == inventory.size) { "ZIP inventory count mismatch." }
                val byName = entries.associateBy { it.name }
                require(byName.size == entries.size) { "Duplicate ZIP entry." }
                val expectedByName = inventory.associateBy { it.path }
                inventory.forEach { expected ->
                    currentCoroutineContext().ensureActive()
                    val actual = requireNotNull(byName[expected.path]) { "ZIP inventory missing entry." }
                    require(!actual.isDirectory && actual.size == expected.size &&
                        actual.compressedSize == expected.compressedSize && actual.crc == expected.crc &&
                        actual.method == expected.method) { "ZIP inventory disagrees with preflight." }
                }
                // The existing storage creates only new regular files, checks
                // exact byte lengths, and owns the uncommitted snapshot.
                storage.stageFiles(inventory.map { OccasionSnapshotFile(it.path, it.size) }) { relative ->
                    val expected = expectedByName.getValue(relative)
                    VerifiedZipEntryStream(zip.getInputStream(byName.getValue(relative)), expected)
                }
            }
        } finally {
            Files.deleteIfExists(part)
        }
    }

    private suspend fun receiveExactly(
        part: Path,
        artifact: RemoteOccasionArtifact,
        openSource: () -> InputStream
    ) {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(65536)
        var remaining = artifact.downloadSizeBytes
        openSource().use { source ->
            FileChannel.open(part, WRITE, TRUNCATE_EXISTING, NOFOLLOW_LINKS).use { output ->
                while (remaining > 0) {
                    currentCoroutineContext().ensureActive()
                    val requested = minOf(remaining, buffer.size.toLong()).toInt()
                    val n = source.read(buffer, 0, requested)
                    require(n in 1..requested) { "Incomplete or invalid archive stream." }
                    digest.update(buffer, 0, n)
                    val bytes = ByteBuffer.wrap(buffer, 0, n)
                    while (bytes.hasRemaining()) output.write(bytes)
                    remaining -= n
                }
                currentCoroutineContext().ensureActive()
                require(source.read() == -1) { "Archive exceeds declared compressed length." }
                output.force(true)
            }
        }
        val actual = "sha256:" + digest.digest().joinToString("") {
            (it.toInt() and 255).toString(16).padStart(2, '0')
        }
        require(actual == artifact.archiveSha256) { "Archive SHA-256 mismatch." }
    }
}

private data class Zip32File(
    val path: String,
    val nameBytes: ByteArray,
    val size: Long,
    val compressedSize: Long,
    val crc: Long,
    val method: Int,
    val flags: Int,
    val localOffset: Long
)

// Deliberately limited publisher profile: regular UTF-8 files, ZIP32,
// STORE/DEFLATE, no explicit directories, extras, comments, encryption,
// split volumes, ZIP64 or hidden/gapped local records. Signed descriptors
// are allowed for DEFLATE. This permits Java ZipOutputStream fixtures.
private suspend fun inspectZip32(
    part: Path,
    artifact: RemoteOccasionArtifact,
    limits: RemoteArchiveLimits
): List<Zip32File> = RandomAccessFile(part.toFile(), "r").use { file ->
    val length = file.length()
    require(length == artifact.downloadSizeBytes && length >= 22)
    val endOffset = length - 22
    val end = file.at(endOffset, 22, length)
    require(end.u32(0) == 0x06054b50L && end.u16(20) == 0 &&
        end.u16(4) == 0 && end.u16(6) == 0 && end.u16(8) == end.u16(10)) {
        "Unsupported ZIP end record."
    }
    val count = end.u16(10)
    require(count in 1..limits.maxEntries) { "ZIP entry count limit." }
    val directorySize = end.u32(12)
    val directoryOffset = end.u32(16)
    require(directoryOffset > 0 && directoryOffset <= endOffset &&
        directorySize == endOffset - directoryOffset &&
        directorySize <= 32L * 1024 * 1024) { "Invalid ZIP directory bounds." }

    var position = directoryOffset
    var expanded = 0L
    val result = ArrayList<Zip32File>(count)
    val paths = PortablePackagePaths()
    repeat(count) {
        currentCoroutineContext().ensureActive()
        val central = file.at(position, 46, endOffset)
        require(central.u32(0) == 0x02014b50L) { "Invalid ZIP central record." }
        val flags = central.u16(8)
        val method = central.u16(10)
        require(central.u16(6) in 10..20 && (flags and 0x0800) != 0 &&
            (flags and 0x0808.inv()) == 0 && (method == ZipEntry.STORED || method == ZipEntry.DEFLATED) &&
            ((flags and 8) == 0 || method == ZipEntry.DEFLATED)) { "Unsupported ZIP compression or flags." }
        val compressed = central.u32(20)
        val size = central.u32(24)
        require(compressed < 0xffffffffL && size < 0xffffffffL &&
            compressed <= directoryOffset &&
            (method != ZipEntry.STORED || compressed == size)) { "Invalid ZIP entry size." }
        require(size <= artifact.installedSizeBytes - expanded) { "ZIP expanded length exceeds declared size." }
        expanded += size
        val nameLength = central.u16(28)
        require(nameLength in 1..1024 && central.u16(30) == 0 &&
            central.u16(32) == 0 && central.u16(34) == 0) { "Unsupported ZIP metadata." }
        val attributes = central.u32(38)
        val unixType = (attributes ushr 16).toInt() and 0xf000
        require((unixType == 0 || unixType == 0x8000) && (attributes and 0x10L) == 0L) {
            "ZIP must contain regular files only."
        }
        val nameBytes = file.bytesAt(position + 46, nameLength, endOffset)
        val name = nameBytes.decodeToString(throwOnInvalidSequence = true)
        paths.add(name)
        val localOffset = central.u32(42)
        require(localOffset < directoryOffset) { "Invalid local ZIP offset." }
        result += Zip32File(name, nameBytes, size, compressed, central.u32(16), method, flags, localOffset)
        position += 46L + nameLength
    }
    require(position == endOffset && expanded == artifact.installedSizeBytes &&
        result.any { it.path == "manifest.json" && it.size > 0 } &&
        result.any { it.path.startsWith("content/") }) { "ZIP expanded size or package inventory mismatch." }

    // Central and local views must agree. Each physical range must be
    // contiguous and disjoint; no hidden entry, padding, or overlap.
    var nextLocal = 0L
    for (entry in result.sortedBy { it.localOffset }) {
        currentCoroutineContext().ensureActive()
        require(entry.localOffset == nextLocal) { "ZIP local ranges overlap or contain hidden data." }
        val local = file.at(entry.localOffset, 30, directoryOffset)
        require(local.u32(0) == 0x04034b50L && local.u16(4) in 10..20 &&
            local.u16(6) == entry.flags && local.u16(8) == entry.method &&
            local.u16(26) == entry.nameBytes.size && local.u16(28) == 0) {
            "ZIP local header disagrees with central directory."
        }
        require(file.bytesAt(entry.localOffset + 30, entry.nameBytes.size, directoryOffset)
            .contentEquals(entry.nameBytes)) { "ZIP local name mismatch." }
        val dataStart = entry.localOffset + 30 + entry.nameBytes.size
        require(entry.compressedSize <= directoryOffset - dataStart) { "ZIP compressed data crosses directory." }
        val dataEnd = dataStart + entry.compressedSize
        if ((entry.flags and 8) != 0) {
            require(local.u32(14) == 0L && local.u32(18) == 0L && local.u32(22) == 0L) {
                "Unsupported ZIP descriptor header."
            }
            val descriptor = file.at(dataEnd, 16, directoryOffset)
            require(descriptor.u32(0) == 0x08074b50L && descriptor.u32(4) == entry.crc &&
                descriptor.u32(8) == entry.compressedSize && descriptor.u32(12) == entry.size) {
                "ZIP data descriptor mismatch."
            }
            nextLocal = dataEnd + 16
        } else {
            require(local.u32(14) == entry.crc && local.u32(18) == entry.compressedSize &&
                local.u32(22) == entry.size) { "ZIP local size or CRC mismatch." }
            nextLocal = dataEnd
        }
    }
    require(nextLocal == directoryOffset) { "Unexpected ZIP bytes before central directory." }
    result
}

private fun RandomAccessFile.bytesAt(offset: Long, count: Int, end: Long): ByteArray {
    require(offset >= 0 && offset <= end && count >= 0 && count.toLong() <= end - offset) {
        "Truncated ZIP structure."
    }
    seek(offset)
    return ByteArray(count).also { readFully(it) }
}

private fun RandomAccessFile.at(offset: Long, count: Int, end: Long): ByteBuffer =
    ByteBuffer.wrap(bytesAt(offset, count, end)).order(ByteOrder.LITTLE_ENDIAN)

private fun ByteBuffer.u16(offset: Int): Int = getShort(offset).toInt() and 0xffff
private fun ByteBuffer.u32(offset: Int): Long = getInt(offset).toLong() and 0xffffffffL

/** Validate paths before storage opens any candidate file. */
private val reservedWindowsNames = setOf("CON", "PRN", "AUX", "NUL")
private val reservedWindowsPort = Regex("(?:COM|LPT)[1-9¹²³]")

private class PortablePackagePaths {
    private val files = mutableSetOf<String>()
    private val directories = mutableSetOf<String>()
    private val exact = mutableMapOf<String, String>()

    fun add(path: String) {
        require(isSafeOccasionPackagePath(path) &&
            (path == "manifest.json" || path.startsWith("content/") || path.startsWith("media/"))) {
            "Invalid package ZIP path."
        }
        val segments = path.split('/')
        require(segments.size <= 32) { "ZIP path depth exceeded." }
        var canonical = ""
        var original = ""
        for ((i, segment) in segments.withIndex()) {
            require(segment.encodeToByteArray().size <= 255 &&
                segment == Normalizer.normalize(segment, Normalizer.Form.NFC) &&
                segment.none { it in "<>\"|?*" } && !segment.endsWith('.') && !segment.endsWith(' ')) {
                "Nonportable ZIP pathname."
            }
            val upper = segment.uppercase(Locale.ROOT)
            val base = upper.substringBefore('.')
            require(base !in reservedWindowsNames && !reservedWindowsPort.matches(base)) { "Reserved ZIP pathname." }
            val folded = Normalizer.normalize(upper, Normalizer.Form.NFC)
            canonical = if (i == 0) folded else "$canonical/$folded"
            original = if (i == 0) segment else "$original/$segment"
            val previous = exact.putIfAbsent(canonical, original)
            require(previous == null || previous == original) { "Case/Unicode ZIP path collision." }
            require(exact.size <= 100_000) { "ZIP path component inventory limit." }
            if (i == segments.lastIndex) {
                require(canonical !in directories && files.add(canonical)) { "Duplicate or conflicting ZIP file." }
            } else {
                require(canonical !in files) { "ZIP file/directory collision." }
                directories.add(canonical)
            }
        }
    }
}

/** Explicit length and CRC check: do not depend on native ZIP stream CRC behavior. */
private class VerifiedZipEntryStream(
    input: InputStream,
    private val expected: Zip32File
) : FilterInputStream(input) {
    private val crc = CRC32()
    private var count = 0L

    override fun read(): Int {
        val value = super.read()
        if (value < 0) checkEnd() else {
            require(count < expected.size) { "ZIP entry expands beyond declared length." }
            crc.update(value)
            count++
        }
        return value
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        val n = super.read(buffer, offset, length)
        if (n < 0) checkEnd() else {
            require(n > 0 || length == 0) { "Invalid zero-length ZIP read." }
            require(n.toLong() <= expected.size - count) { "ZIP entry expands beyond declared length." }
            crc.update(buffer, offset, n)
            count += n
        }
        return n
    }

    private fun checkEnd() {
        require(count == expected.size && crc.value == expected.crc) { "ZIP entry length or CRC mismatch." }
    }
}
