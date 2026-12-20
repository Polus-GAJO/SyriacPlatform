package org.syriacplatform.content.library

import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.net.URI
import java.nio.file.Path
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.CancellationException
import org.syriacplatform.common.result.Result
import org.syriacplatform.common.types.ErrorCode
import org.syriacplatform.common.types.PlatformError

/**
 * Author-only Android sandbox acquisition. The application supplies a pinned,
 * locally staged sandbox catalog and a one-object HTTPS grant. No purchase
 * rights, signing secrets, general-purpose URL fetching or production path.
 */
class AndroidRemoteOccasionDeviceSandbox(
    privateRoot: Path,
    payload: ByteArray,
    signature: ByteArray,
    pinnedPublicKey: ByteArray
) {
    val storage = DirectoryOccasionSnapshotStorage(privateRoot.resolve("library"))
    private val registry = InstalledOccasionRegistry(DirectoryInstalledOccasionRegistryPersistence(privateRoot.resolve("library")))
    private val installer = LocalOccasionInstaller(registry)
    private val coordinator = RemoteOccasionSandboxInstaller(installer, storage::open)
    private val stager = RemoteOccasionArchiveStager(privateRoot.resolve("remote-transfer"), storage)
    private val authenticated = AuthenticatedRemoteCatalog.authenticate(
        DistributionChannel.SANDBOX, KEY_ID, payload, signature,
        AndroidCatalogSignatureVerifier(mapOf(KEY_ID to pinnedPublicKey))
    )
    val entry: RemoteOccasionEntry = authenticated.catalog().entries.single().also {
        require(authenticated.catalog().catalogSequence == 2L &&
            it.revision.occasionId == 370L &&
            it.revision.packageId == "org.syriacplatform.preview.occasion370" &&
            it.entitlementId == "sandbox-preview-370" &&
            it.availability == RemoteOccasionAvailability.AVAILABLE &&
            it.accessType == OccasionAccessType.FREE)
    }

    suspend fun records(): List<InstalledOccasionRecord> = registry.snapshot()

    /** Call only before the first library admission of a cold process. */
    suspend fun cleanupRemovedSnapshots(): List<Pair<String, Result<Long>>> =
        installer.cleanupRemovedSnapshots(storage::deleteRemovedSnapshot)

    /** Explicit UI selection is the only caller of the one-use grant provider. */
    suspend fun manager(
        library: LocalOccasionLibrary,
        grantForSelection: suspend (RemoteOccasionDownloadTarget) -> String?,
        onProgress: (Float?) -> Unit = {}
    ): OccasionLibraryManager = coordinator.manager(authenticated, registry, library) { selection ->
        val grant = grantForSelection(selection.target)
            ?: error("A fresh sandbox download grant is required.")
        val uri = exactSandboxGrant(grant, entry)
        stager.stage(selection) {
            openSandboxHttps(uri, selection.artifact.downloadSizeBytes, onProgress)
        }
    }

    /** Only the exact signed sandbox selection may be sent to the debug broker. */
    suspend fun requestWorkerGrant(
        target: RemoteOccasionDownloadTarget,
        operatorToken: String,
        workerHost: String,
        expectedR2Host: String,
        onHttpStatus: (Int) -> Unit = {}
    ): String {
        require(authenticated.catalog().downloadTarget(entry.revision) == target) { "Unexpected sandbox target." }
        val transport = AndroidSandboxWorkerGrantTransport(workerHost, onHttpStatus)
        return SandboxWorkerGrantClient(expectedR2Host, { System.currentTimeMillis() / 1000 }, transport::post)
            .request(target, operatorToken)
    }

    suspend fun admit(library: LocalOccasionLibrary, record: InstalledOccasionRecord): Result<OccasionLibraryEntry> =
        library.admitInstalled(installer, record, storage::open)

    suspend fun install(grant: String): Result<InstalledOccasionRecord> {
        // No automatic replacement/update, even if another grant arrives.
        if (registry.snapshot().isNotEmpty()) return Result.Failure(PlatformError(
            ErrorCode.INVALID_STATE, "Existing sandbox record retained; replacement is not enabled."
        ))
        return try {
            val uri = exactSandboxGrant(grant, entry)
            val catalog = coordinator.accept(authenticated)
            val target = requireNotNull(catalog.downloadTarget(entry.revision))
            coordinator.install(target) { selection ->
                stager.stage(selection) { openSandboxHttps(uri, selection.artifact.downloadSizeBytes) }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Do not propagate an exception carrying the signed URL.
            Result.Failure(PlatformError(ErrorCode.RESOURCE_UNAVAILABLE, "Sandbox HTTPS acquisition rejected."))
        }
    }

    private companion object {
        const val KEY_ID = "r2-device-sandbox-v1"
    }
}

/** Accept exactly the S3 HTTPS host, bucket and digest-addressed object from the signed target. */
internal fun exactSandboxGrant(grant: String, entry: RemoteOccasionEntry): URI {
    val uri = try {
        require(grant.length in 1..4096 && grant.all { it.code in 33..126 })
        URI(grant)
    } catch (_: Exception) {
        throw IllegalArgumentException("Invalid sandbox grant.")
    }
    val expectedPath = "/syriacplatform-sandbox/occasion-${entry.revision.occasionId}-" +
        entry.artifact.archiveSha256.removePrefix("sha256:") + ".zip"
    val query = uri.rawQuery.orEmpty()
    require(uri.scheme == "https" && uri.host?.matches(Regex("[a-f0-9]{32}\\.r2\\.cloudflarestorage\\.com")) == true &&
        uri.port == -1 && uri.rawUserInfo == null && uri.rawFragment == null &&
        uri.rawPath == expectedPath && query.isNotBlank() &&
        query.split('&').any { it.startsWith("X-Amz-Signature=") }) { "Wrong sandbox grant target." }
    return uri
}

/** Response stream only; the existing archive stager enforces exact length/hash/ZIP/CRC. */
private fun openSandboxHttps(
    uri: URI, expectedLength: Long, onProgress: (Float?) -> Unit = {}
): InputStream {
    var connection: HttpsURLConnection? = null
    try {
        val http = uri.toURL().openConnection() as HttpsURLConnection
        connection = http
        http.instanceFollowRedirects = false
        http.useCaches = false
        http.connectTimeout = 15_000
        http.readTimeout = 15_000
        http.requestMethod = "GET"
        http.setRequestProperty("Accept-Encoding", "identity")
        val start = System.nanoTime()
        require(http.responseCode == 200) { "Sandbox HTTP request refused." }
        val length = http.getHeaderField("Content-Length")
        require(length == null || length.toLongOrNull() == expectedLength) { "Unexpected HTTP length." }
        val encoding = http.getHeaderField("Content-Encoding")
        require(encoding == null || encoding.equals("identity", ignoreCase = true)) { "Unexpected HTTP encoding." }
        val stream = http.inputStream
        onProgress(0f)
        return object : FilterInputStream(stream) {
            private var received = 0L
            private var reported = 0
            private fun report(count: Int) {
                if (count <= 0) return
                received += count
                val percent = ((received.toDouble() / expectedLength) * 100).toInt().coerceIn(0, 100)
                if (percent != reported) {
                    reported = percent
                    onProgress(percent / 100f)
                }
            }

            private fun <T> boundedRead(read: () -> T): T {
                try {
                    require(System.nanoTime() - start < 300_000_000_000L)
                    val result = read()
                    require(System.nanoTime() - start < 300_000_000_000L)
                    return result
                } catch (_: Exception) {
                    throw IOException("Sandbox HTTPS transfer interrupted.")
                }
            }

            override fun read(): Int = boundedRead { stream.read() }.also { if (it >= 0) report(1) }
            override fun read(bytes: ByteArray, offset: Int, count: Int): Int =
                boundedRead { stream.read(bytes, offset, count) }.also { report(it) }

            override fun close() {
                try { super.close() }
                catch (_: Exception) { throw IOException("Sandbox HTTPS stream close failed.") }
                finally {
                    http.disconnect()
                    onProgress(null)
                }
            }
        }
    } catch (_: Exception) {
        connection?.disconnect()
        throw IOException("Sandbox HTTPS request failed.")
    }
}
