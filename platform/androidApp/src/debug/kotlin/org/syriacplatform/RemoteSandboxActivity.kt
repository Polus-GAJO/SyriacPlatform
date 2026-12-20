package org.syriacplatform

import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.ViewModelProvider
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.syriacplatform.audio.contracts.MediaResourceResolver
import org.syriacplatform.common.result.Result
import org.syriacplatform.common.types.OccasionId
import org.syriacplatform.content.library.AndroidRemoteOccasionDeviceSandbox
import org.syriacplatform.content.library.LocalOccasionLibrary
import org.syriacplatform.content.library.InstalledOccasionRecord
import org.syriacplatform.content.library.OccasionCatalogStatus
import org.syriacplatform.content.library.OccasionPackageSession
import org.syriacplatform.content.runtime.RuntimeContentStore

/** Explicit debug-only launcher, registered only for the isolated sandbox APK. */
class RemoteSandboxActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (packageName != "org.syriacplatform.r2sandbox" ||
            (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) == 0) {
            finish()
            return
        }
        window.navigationBarColor = android.graphics.Color.TRANSPARENT
        if (android.os.Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        val model = ViewModelProvider(this)[OccasionLibraryPreviewModel::class.java]
        val app = applicationContext
        model.start(app) { library, resolvers, errors, progress ->
            restoreRemoteSandbox(app, library, resolvers, errors, progress)
        }
        setContent { OccasionLibraryPreviewContent(model) }
    }
}

private const val TAG = "R2DeviceSandbox"
private const val ASSETS = "remote-occasion-sandbox"

/**
 * No grant arrives from an intent or network broker in this test. The author
 * supplies one short-lived URL over adb stdin into this app's private no-backup
 * file. Consume and unlink that exact test-owned file on launch; hold the grant in memory until explicit selection.
 */
private fun consumeGrant(app: Context): String? {
    val path = app.noBackupFilesDir.resolve("r2-sandbox-grant.pending").toPath()
    if (Files.notExists(path, NOFOLLOW_LINKS)) return null
    try {
        require(Files.isRegularFile(path, NOFOLLOW_LINKS) && Files.size(path) in 1L..4098L)
        return Files.readAllBytes(path).decodeToString(throwOnInvalidSequence = true).trim()
    } finally {
        Files.deleteIfExists(path)
    }
}


// Keep diagnostics available even if the device suppresses logcat. Only the
// fixed sandbox markers (and the existing sanitized error code/count) enter
// this private, no-backup file; never the grant, URL, credential or exception.
private class SandboxTrace(app: Context) {
    private val file = app.noBackupFilesDir.resolve("r2-sandbox-status.txt")
    private var writable = true

    init {
        try {
            file.writeText("R2 DEVICE SANDBOX TRACE STARTED\n", Charsets.UTF_8)
        } catch (_: Exception) {
            writable = false
            Log.w(TAG, "R2 DEVICE STATUS FILE UNAVAILABLE")
        }
    }

    fun info(message: String) = record(message, false)
    fun warn(message: String) = record(message, true)

    private fun record(message: String, warning: Boolean) {
        if (writable) {
            try {
                file.appendText(message + "\n", Charsets.UTF_8)
            } catch (_: Exception) {
                writable = false
                Log.w(TAG, "R2 DEVICE STATUS FILE UNAVAILABLE")
            }
        }
        if (warning) Log.w(TAG, message) else Log.i(TAG, message)
    }
}

// One storage/registry owner and one cleanup attempt per cold process.
private val sandboxMutex = Mutex()
private var deviceSandbox: AndroidRemoteOccasionDeviceSandbox? = null
private var cleanupDone = false

private suspend fun restoreRemoteSandbox(
    app: Context,
    library: LocalOccasionLibrary,
    resolvers: MutableMap<OccasionId, (OccasionPackageSession) -> MediaResourceResolver>,
    errors: MutableList<String>,
    onProgress: (Float?) -> Unit
): PreviewRemoteManagement = withContext(Dispatchers.IO) {
    val trace = SandboxTrace(app)
    try {
        // Remove the private handoff file immediately; retain the bearer only
        // in this ViewModel's manager closure until explicit Add/Update.
        var pendingGrant = try { consumeGrant(app) } catch (_: Exception) {
            trace.warn("R2 DEVICE GRANT REFUSED")
            null
        }
        fun asset(name: String): ByteArray = app.assets.open("$ASSETS/$name").use { it.readBytes() }
        val anchor = JSONObject(asset("anchor.json").decodeToString(throwOnInvalidSequence = true))
        val sandbox = sandboxMutex.withLock {
            deviceSandbox ?: AndroidRemoteOccasionDeviceSandbox(
                app.noBackupFilesDir.resolve("remote-occasion-sandbox-v1").toPath(),
                asset("catalog.json"), asset("signature.der"), asset("public.der")
            ).also { deviceSandbox = it }
        }
        val entry = sandbox.entry
        require(anchor.getLong("occasionId") == entry.revision.occasionId &&
            anchor.getString("packageId") == entry.revision.packageId &&
            anchor.getString("contentVersion") == entry.revision.contentVersion &&
            anchor.getString("archiveSha256") == entry.artifact.archiveSha256 &&
            anchor.getLong("downloadSizeBytes") == entry.artifact.downloadSizeBytes &&
            anchor.getLong("installedSizeBytes") == entry.artifact.installedSizeBytes)
        trace.info("R2 DEVICE SIGNED SANDBOX TARGET OK: OccN=370")

        val before = sandbox.records()
        require(before.size <= 1 && before.all { it.revision == entry.revision })
        sandboxMutex.withLock {
            if (!cleanupDone) {
                cleanupDone = true
                for ((token, outcome) in sandbox.cleanupRemovedSnapshots()) {
                    when (outcome) {
                        is Result.Success -> trace.info("R2 DEVICE RETIRED ROOT CLEANED: token=$token; bytes=${outcome.data}")
                        is Result.Failure -> {
                            errors += "R2 sandbox: retired root cleanup pending."
                            trace.warn("R2 DEVICE RETIRED ROOT CLEANUP REFUSED: ${outcome.error.code}")
                        }
                    }
                }
            }
        }
        if (before.isNotEmpty() && pendingGrant != null) {
            pendingGrant = null
            trace.info("R2 DEVICE EXISTING RECORD RETAINED; NO AUTOMATIC REPLACEMENT")
        }
        if (pendingGrant != null) trace.info("R2 DEVICE GRANT READY; WAITING FOR USER SELECTION")
        if (before.isEmpty()) trace.info("R2 DEVICE REGISTRY EMPTY; NO AUTOMATIC INSTALL")

        val manager = sandbox.manager(library, grantForSelection = {
            // Consume once even when the request is expired, tampered, or fails.
            val grant = pendingGrant
            pendingGrant = null
            if (grant == null) trace.info("R2 DEVICE USER SELECTION NEEDS FRESH GRANT")
            else trace.info("R2 DEVICE USER SELECTED HTTPS INSTALL; GRANT CONSUMED")
            grant
        }, onProgress = onProgress)

        fun resolverFor(record: InstalledOccasionRecord): (OccasionPackageSession) -> MediaResourceResolver =
            { session -> installedOccasionMediaResolver(sandbox.storage, record, session) }

        suspend fun verifyOpened(record: InstalledOccasionRecord) {
            val id = OccasionId(record.revision.occasionId)
            require(record.revision == entry.revision)
            val session = (library.open(id) as? Result.Success<OccasionPackageSession>)?.data
                ?: error("Unable to reopen sandbox session.")
            require(session.entry.occasion.name == entry.title) { "Catalog title does not match the authored rite." }
            trace.info("R2 DEVICE AUTHORED TITLE VERIFIED: OccN=370")
            val runtime = (session.repository.loadRuntimeStore() as? Result.Success<RuntimeContentStore>)?.data
                ?: error("Unable to reopen sandbox content.")
            require(runtime.content.mediaAssets.size == anchor.getInt("mediaCount"))
            for (media in runtime.content.mediaAssets) {
                require(session.ownsMedia(media) &&
                    Files.size(requireNotNull(sandbox.storage.resolveInstalledMedia(record.rootToken, media.path))) > 0)
            }
            trace.info("R2 DEVICE RESTORED: OccN=370; declaredMedia=${runtime.content.mediaAssets.size}")
        }

        for ((record, outcome) in manager.restore()) {
            when (outcome) {
                is Result.Failure -> {
                    errors += "Occasion 370: installed sandbox record could not be reopened."
                    trace.warn("R2 DEVICE RESTORE REFUSED")
                }
                is Result.Success -> {
                    resolvers[OccasionId(record.revision.occasionId)] = resolverFor(record)
                    verifyOpened(record)
                }
            }
        }
        require(sandbox.records() == before)
        trace.info("R2 DEVICE MANAGEMENT READY: OccN=370")
        trace.info("R2 DEVICE SANDBOX TRACE FINISHED")
        PreviewRemoteManagement(manager, ::resolverFor) { revision, previous, remove, result ->
            try {
                require(revision == entry.revision)
                when (result) {
                    is Result.Success -> {
                        if (remove) {
                            trace.info("R2 DEVICE USER REMOVED: OccN=370; token=${result.data.rootToken}; cleanup pending")
                        } else {
                            trace.info(if (previous == null)
                                "R2 DEVICE USER VERIFIED INSTALL OK: OccN=370; token=${result.data.rootToken}"
                            else "R2 DEVICE USER VERIFIED UPDATE OK: OccN=370; token=${result.data.rootToken}")
                            verifyOpened(result.data)
                        }
                    }
                    is Result.Failure -> trace.warn("R2 DEVICE USER ACTION REFUSED: ${result.error.code}")
                }
                val rows = manager.rows()
                if (rows.single().status == OccasionCatalogStatus.Available)
                    trace.info("R2 DEVICE REGISTRY EMPTY; AVAILABLE")
                else if (rows.single().status == OccasionCatalogStatus.Installed)
                    trace.info("R2 DEVICE REGISTRY INSTALLED")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                trace.warn("R2 DEVICE USER ACTION DIAGNOSTIC FAILED")
            }
            trace.info("R2 DEVICE USER ACTION FINISHED")
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        trace.warn("R2 DEVICE SANDBOX FAILED")
        trace.info("R2 DEVICE SANDBOX TRACE FINISHED")
        // Never allow a raw error carrying a grant into the preview model.
        error("R2 sandbox: library verification or restoration failed.")
    }
}
