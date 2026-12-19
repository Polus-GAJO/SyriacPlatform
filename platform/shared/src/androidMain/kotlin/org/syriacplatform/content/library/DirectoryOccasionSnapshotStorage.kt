package org.syriacplatform.content.library

import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.nio.file.StandardOpenOption.CREATE_NEW
import java.nio.file.StandardOpenOption.WRITE
import java.nio.file.attribute.BasicFileAttributes
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Exact file inventory for a trusted local streaming source (e.g. debug APK assets). */
data class OccasionSnapshotFile(val path: String, val size: Long)

/**
 * MO.5.2 directory adapter (Android API 26+ and JVM host tests).
 * The caller must supply a trusted, private, single-process storage root;
 * source directory must not be changed while copying. Exact queued-root deletion
 * is allowed only at cold start. No archive extraction or network access here.
 */
class DirectoryOccasionSnapshotStorage(
    private val storageRoot: Path,
    private val maxEntries: Int = 100_000,
    private val maxTotalBytes: Long = 16L * 1024 * 1024 * 1024,
    private val maxReadBytes: Long = 64L * 1024 * 1024
) {
    init {
        require(maxEntries > 0 && maxTotalBytes > 0 && maxReadBytes in 1..Int.MAX_VALUE.toLong())
    }

    suspend fun stage(input: Path): StagedOccasionSnapshot = withContext(Dispatchers.IO) {
        require(Files.isDirectory(input, NOFOLLOW_LINKS)) { "Expected a package directory." }
        val source = input.toRealPath()
        val prospectiveRoot = prospectiveRealPath(storageRoot)
        require(!source.startsWith(prospectiveRoot) && !prospectiveRoot.startsWith(source)) {
            "Source overlaps private storage."
        }
        val entries = packageEntries(source).filterNot { it.directory }
        stageFiles(entries.map { OccasionSnapshotFile(it.relative, it.size) }) { relative ->
            Files.newInputStream(resolveWithin(source, relative), NOFOLLOW_LINKS)
        }
    }

    /** Copy directly from an immutable inventory; no extra extracted package or audio byte array. */
    suspend fun stageFiles(
        files: List<OccasionSnapshotFile>,
        openStream: (String) -> InputStream
    ): StagedOccasionSnapshot = withContext(Dispatchers.IO) {
        require(files.size <= maxEntries && files.distinctBy { it.path }.size == files.size) {
            "Invalid or duplicate package inventory."
        }
        require(files.any { it.path == "manifest.json" }) { "Missing manifest." }
        var total = 0L
        for (file in files) {
            currentCoroutineContext().ensureActive()
            require(isSafeOccasionPackagePath(file.path) &&
                (file.path == "manifest.json" || file.path.startsWith("content/") || file.path.startsWith("media/"))) {
                "Unexpected package file: ${file.path}"
            }
            require(file.size in 0..(maxTotalBytes - total)) { "Package byte limit exceeded." }
            total += file.size
        }

        val root = ownedDirectory(storageRoot)
        val staging = ownedDirectory(root.resolve("staging"))
        val snapshots = ownedDirectory(root.resolve("snapshots"))
        val token = newToken()
        val candidate = staging.resolve(token)
        Files.createDirectory(candidate)
        for (entry in files) {
            currentCoroutineContext().ensureActive()
            val target = resolveWithin(candidate, entry.path)
            Files.createDirectories(target.parent)
            openStream(entry.path).use { inputStream ->
                FileChannel.open(target, CREATE_NEW, WRITE).use { channel ->
                    transferExactly(entry.size, inputStream) { buffer, count ->
                        val bytes = ByteBuffer.wrap(buffer, 0, count)
                        while (bytes.hasRemaining()) channel.write(bytes)
                    }
                    channel.force(true)
                }
            }
        }
        val snapshot = DirectorySnapshot(token, candidate)
        object : StagedOccasionSnapshot {
            override val rootToken = snapshot.rootToken
            override suspend fun readBytesOrNull(path: String) = snapshot.readBytesOrNull(path)
            override suspend fun contentFingerprint() = snapshot.contentFingerprint()
            override suspend fun hasNonEmptyMedia(path: String) = snapshot.hasNonEmptyMedia(path)
            override suspend fun promote() = withContext(Dispatchers.IO) {
                val target = snapshots.resolve(token)
                check(Files.notExists(target, NOFOLLOW_LINKS)) { "Snapshot token already exists." }
                Files.move(candidate, target, ATOMIC_MOVE)
                Unit
            }
        }
    }

    suspend fun open(token: String): LocalOccasionSnapshot = withContext(Dispatchers.IO) {
        DirectorySnapshot(token, installedRoot(token))
    }

    /**
     * Delete only the exact retired token supplied by the durable removal queue.
     * Missing roots are successful (e.g. a previous cleanup finished before
     * acknowledging the queue). Refuse links and unrelated paths.
     */
    suspend fun deleteRemovedSnapshot(token: String): Long = withContext(Dispatchers.IO) {
        require(isOccasionSnapshotToken(token)) { "Invalid snapshot token." }
        if (Files.notExists(storageRoot, NOFOLLOW_LINKS)) return@withContext 0L
        require(Files.isDirectory(storageRoot, NOFOLLOW_LINKS)) { "Invalid storage root." }
        val parent = storageRoot.toRealPath().resolve("snapshots")
        if (Files.notExists(parent, NOFOLLOW_LINKS)) return@withContext 0L
        require(Files.isDirectory(parent, NOFOLLOW_LINKS)) { "Invalid snapshots directory." }
        val path = parent.resolve(token)
        if (Files.notExists(path, NOFOLLOW_LINKS)) return@withContext 0L
        require(Files.isDirectory(path, NOFOLLOW_LINKS)) { "Invalid retired snapshot." }
        val entries = ArrayList<Path>()
        var bytes = 0L
        // Validate the complete remaining subtree before deleting anything.
        Files.walk(path).use { stream ->
            val iterator = stream.iterator()
            while (iterator.hasNext()) {
                currentCoroutineContext().ensureActive()
                val file = iterator.next()
                val attributes = Files.readAttributes(file, BasicFileAttributes::class.java, NOFOLLOW_LINKS)
                require(attributes.isDirectory || attributes.isRegularFile) { "Unsupported retired snapshot entry." }
                if (file != path) {
                    require(isSafeOccasionPackagePath(path.relativize(file).joinToString("/"))) {
                        "Invalid retired snapshot path."
                    }
                }
                require(entries.size <= maxEntries) { "Retired snapshot entry limit exceeded." }
                if (attributes.isRegularFile) {
                    require(attributes.size() in 0..(maxTotalBytes - bytes)) { "Retired snapshot byte limit exceeded." }
                    bytes += attributes.size()
                }
                entries.add(file)
            }
        }
        for (file in entries.sortedByDescending { it.nameCount }) {
            currentCoroutineContext().ensureActive()
            Files.delete(file)
        }
        check(Files.notExists(path, NOFOLLOW_LINKS)) { "Retired snapshot still exists." }
        bytes
    }

    /** Only the native resolver of an already admitted, owned session may use this. */
    fun resolveInstalledMedia(token: String, relative: String): Path? {
        require(relative.startsWith("media/")) { "Only media paths may be resolved." }
        return checkedFile(installedRoot(token), relative)?.takeIf { Files.size(it) > 0 }
    }

    private fun installedRoot(token: String): Path {
        require(isOccasionSnapshotToken(token)) { "Invalid snapshot token." }
        val root = storageRoot.toRealPath()
        require(Files.isDirectory(storageRoot, NOFOLLOW_LINKS)) { "Invalid storage root." }
        val parent = root.resolve("snapshots")
        require(Files.isDirectory(parent, NOFOLLOW_LINKS)) { "Missing snapshots directory." }
        val path = parent.resolve(token)
        require(Files.isDirectory(path, NOFOLLOW_LINKS)) { "Missing installed snapshot." }
        return path
    }

    private inner class DirectorySnapshot(
        override val rootToken: String,
        private val root: Path
    ) : LocalOccasionSnapshot {
        override suspend fun readBytesOrNull(path: String): ByteArray? = withContext(Dispatchers.IO) {
            val file = checkedFile(root, path) ?: return@withContext null
            require(Files.size(file) <= maxReadBytes) { "Package file exceeds read limit." }
            Files.readAllBytes(file)
        }

        override suspend fun hasNonEmptyMedia(path: String): Boolean = withContext(Dispatchers.IO) {
            path.startsWith("media/") && checkedFile(root, path)?.let { Files.size(it) > 0 } == true
        }

        override suspend fun contentFingerprint(): String = withContext(Dispatchers.IO) {
            val digest = MessageDigest.getInstance("SHA-256")
            // Exact Build Tools PackageTraceability framing; manifest excluded.
            val files = packageEntries(root).filter {
                !it.directory && (it.relative.startsWith("content/") || it.relative.startsWith("media/"))
            }.sortedBy { it.relative }
            for (entry in files) {
                currentCoroutineContext().ensureActive()
                val name = entry.relative.toByteArray(Charsets.UTF_8)
                digest.update(ByteBuffer.allocate(4).putInt(name.size).array())
                digest.update(name)
                digest.update(ByteBuffer.allocate(8).putLong(entry.size).array())
                Files.newInputStream(entry.file, NOFOLLOW_LINKS).use { input ->
                    transferExactly(entry.size, input) { buffer, count -> digest.update(buffer, 0, count) }
                }
            }
            "sha256:" + digest.digest().joinToString("") { (it.toInt() and 255).toString(16).padStart(2, '0') }
        }
    }

    private data class Entry(val file: Path, val relative: String, val size: Long, val directory: Boolean)

    private suspend fun packageEntries(root: Path): List<Entry> {
        require(Files.isDirectory(root, NOFOLLOW_LINKS)) { "Invalid package root." }
        val result = ArrayList<Entry>()
        var bytes = 0L
        Files.walk(root).use { stream ->
            val iterator = stream.iterator()
            while (iterator.hasNext()) {
                currentCoroutineContext().ensureActive()
                val file = iterator.next()
                if (file == root) continue
                val relative = root.relativize(file).joinToString("/")
                require(isSafeOccasionPackagePath(relative)) { "Invalid package path." }
                val attributes = Files.readAttributes(file, BasicFileAttributes::class.java, NOFOLLOW_LINKS)
                require(attributes.isDirectory || attributes.isRegularFile) { "Unsupported package entry: $relative" }
                require(
                    (relative == "manifest.json" && attributes.isRegularFile) ||
                    (relative in listOf("content", "media") && attributes.isDirectory) ||
                    relative.startsWith("content/") || relative.startsWith("media/")
                ) { "Unexpected package entry: $relative" }
                check(result.size < maxEntries) { "Package entry limit exceeded." }
                val size = if (attributes.isDirectory) 0L else attributes.size()
                require(size in 0..(maxTotalBytes - bytes)) { "Package byte limit exceeded." }
                bytes += size
                result.add(Entry(file, relative, size, attributes.isDirectory))
            }
        }
        require(result.any { it.relative == "manifest.json" }) { "Missing manifest." }
        return result
    }

    private suspend fun transferExactly(
        expectedSize: Long,
        input: java.io.InputStream,
        consume: (ByteArray, Int) -> Unit
    ) {
        val buffer = ByteArray(65536)
        var total = 0L
        while (true) {
            currentCoroutineContext().ensureActive()
            val count = input.read(buffer)
            if (count < 0) break
            require(count.toLong() <= expectedSize - total) { "Package file grew during read." }
            total += count
            consume(buffer, count)
        }
        require(total == expectedSize) { "Package file size changed during read." }
    }
}

/** One app-private document, written through an adjacent forced temporary file. */
class DirectoryInstalledOccasionRegistryPersistence(
    private val storageRoot: Path
) : InstalledOccasionRegistryPersistence {
    override suspend fun read(): String? = withContext(Dispatchers.IO) {
        val root = ownedDirectory(storageRoot)
        readRegistry(root.resolve("installed-occasions-v1.json"))
    }

    override suspend fun writeAtomically(content: String) = withContext(Dispatchers.IO) {
        val bytes = content.toByteArray(Charsets.UTF_8)
        require(bytes.size <= REGISTRY_LIMIT) { "Registry size limit exceeded." }
        val root = ownedDirectory(storageRoot)
        val target = root.resolve("installed-occasions-v1.json")
        // Do not replace a non-regular file, link, or unreadable document.
        readRegistry(target)
        val pending = root.resolve("registry-" + newToken() + ".pending")
        FileChannel.open(pending, CREATE_NEW, WRITE).use { channel ->
            val buffer = ByteBuffer.wrap(bytes)
            while (buffer.hasRemaining()) channel.write(buffer)
            channel.force(true)
        }
        try {
            Files.move(pending, target, ATOMIC_MOVE, REPLACE_EXISTING)
        } catch (error: IOException) {
            // A successful move followed by an error is still a commit.
            // Never blindly retry a potentially completed replacement.
            if (readRegistry(target) != content) throw error
        }
        Unit
    }

    private fun readRegistry(path: Path): String? {
        if (Files.notExists(path, NOFOLLOW_LINKS)) return null
        require(Files.isRegularFile(path, NOFOLLOW_LINKS)) { "Invalid registry file." }
        require(Files.size(path) <= REGISTRY_LIMIT.toLong()) { "Registry size limit exceeded." }
        return String(Files.readAllBytes(path), Charsets.UTF_8)
    }

    private companion object { const val REGISTRY_LIMIT = 8 * 1024 * 1024 }
}

private fun newToken(): String = UUID.randomUUID().toString().replace("-", "")

// Resolve existing ancestors before creating any directories (including when
// a caller accidentally chooses a location inside an input package).
private fun prospectiveRealPath(path: Path): Path {
    val absolute = path.toAbsolutePath().normalize()
    if (!Files.notExists(absolute, NOFOLLOW_LINKS)) return absolute.toRealPath()
    val parent = requireNotNull(absolute.parent) { "Missing storage ancestor." }
    return prospectiveRealPath(parent).resolve(absolute.fileName)
}

private fun ownedDirectory(path: Path): Path {
    Files.createDirectories(path)
    require(Files.isDirectory(path, NOFOLLOW_LINKS)) { "Invalid private directory." }
    return path.toRealPath()
}

private fun resolveWithin(root: Path, relative: String): Path {
    require(isSafeOccasionPackagePath(relative)) { "Invalid relative package path." }
    return root.resolve(relative).normalize().also {
        require(it.startsWith(root) && it != root) { "Path escapes package root." }
    }
}

private fun checkedFile(root: Path, relative: String): Path? {
    val resolved = resolveWithin(root, relative)
    // The root is app-owned and immutable. Reject links at every relative step.
    require(Files.isDirectory(root, NOFOLLOW_LINKS)) { "Invalid snapshot directory." }
    var current = root
    val segments = relative.split('/')
    for ((index, segment) in segments.withIndex()) {
        current = current.resolve(segment)
        if (Files.notExists(current, NOFOLLOW_LINKS)) return null
        if (index == segments.lastIndex) {
            require(Files.isRegularFile(current, NOFOLLOW_LINKS)) { "Invalid package file: $relative" }
        } else {
            require(Files.isDirectory(current, NOFOLLOW_LINKS)) { "Invalid package directory: $relative" }
        }
    }
    return resolved
}
