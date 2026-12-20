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
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.syriacplatform.audio.contracts.MediaResourceResolver
import org.syriacplatform.common.result.Result
import org.syriacplatform.common.types.OccasionId
import org.syriacplatform.content.library.AndroidRemoteOccasionDeviceSandbox
import org.syriacplatform.content.library.LocalOccasionLibrary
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
        model.start(app) { library, resolvers, errors ->
            restoreRemoteSandbox(app, library, resolvers, errors)
        }
        setContent { OccasionLibraryPreviewContent(model) }
    }
}

private const val TAG = "R2DeviceSandbox"
private const val ASSETS = "remote-occasion-sandbox"

/**
 * No grant arrives from an intent or network broker in this test. The author
 * supplies one short-lived URL over adb stdin into this app's private no-backup
 * file. Consume and unlink that exact test-owned file before requesting bytes.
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

private suspend fun restoreRemoteSandbox(
    app: Context,
    library: LocalOccasionLibrary,
    resolvers: MutableMap<OccasionId, (OccasionPackageSession) -> MediaResourceResolver>,
    errors: MutableList<String>
) = withContext(Dispatchers.IO) {
    val trace = SandboxTrace(app)
    // Any exception involving the bearer grant is deliberately reported by a
    // fixed diagnostic, never through the preview model's raw error text.
    try {
        val grant = try { consumeGrant(app) } catch (_: Exception) {
            errors += "R2 sandbox: invalid one-time grant."
            trace.warn("R2 DEVICE GRANT REFUSED")
            null
        }
        if (grant != null) trace.info("R2 DEVICE GRANT CONSUMED")
        fun asset(name: String): ByteArray = app.assets.open("$ASSETS/$name").use { it.readBytes() }
        val anchor = JSONObject(asset("anchor.json").decodeToString(throwOnInvalidSequence = true))
        val sandbox = AndroidRemoteOccasionDeviceSandbox(
            app.noBackupFilesDir.resolve("remote-occasion-sandbox-v1").toPath(),
            asset("catalog.json"), asset("signature.der"), asset("public.der")
        )
        val entry = sandbox.entry
        require(anchor.getLong("occasionId") == entry.revision.occasionId &&
            anchor.getString("packageId") == entry.revision.packageId &&
            anchor.getString("contentVersion") == entry.revision.contentVersion &&
            anchor.getString("archiveSha256") == entry.artifact.archiveSha256 &&
            anchor.getLong("downloadSizeBytes") == entry.artifact.downloadSizeBytes &&
            anchor.getLong("installedSizeBytes") == entry.artifact.installedSizeBytes)
        trace.info("R2 DEVICE SIGNED SANDBOX TARGET OK: OccN=370")
        val before = sandbox.records()
        if (before.isEmpty()) trace.info("R2 DEVICE REGISTRY INITIALLY EMPTY")
        var installFailed = false
        if (grant != null && before.isEmpty()) {
            trace.info("R2 DEVICE DIRECT HTTPS INSTALL STARTED")
            when (val result = sandbox.install(grant)) {
                is Result.Success -> trace.info("R2 DEVICE DIRECT HTTPS / VERIFIED INSTALL OK: OccN=370")
                is Result.Failure -> {
                    installFailed = true
                    errors += "R2 sandbox: download or verification failed. No record published."
                    trace.warn("R2 DEVICE INSTALL REFUSED: ${result.error.code}")
                }
            }
        } else if (grant != null) {
            trace.info("R2 DEVICE EXISTING RECORD RETAINED; NO AUTOMATIC REPLACEMENT")
        }
        val records = sandbox.records()
        if (records.isEmpty() && grant == null) {
            errors += "R2 sandbox: waiting for an explicit one-time download grant."
            trace.info("R2 DEVICE WAITING FOR GRANT")
        }
        require(records.size <= 1)
        if (before.isNotEmpty() || installFailed) require(records == before)
        if (installFailed) trace.info("R2 DEVICE FAILED INSTALL / REGISTRY PRESERVED")
        if (records.isEmpty()) trace.info("R2 DEVICE REGISTRY EMPTY")
        for (record in records) {
            require(record.revision == entry.revision)
            val id = OccasionId(record.revision.occasionId)
            when (sandbox.admit(library, record)) {
                is Result.Failure -> {
                    errors += "R2 sandbox: installed record could not be reopened."
                    trace.warn("R2 DEVICE RESTORE REFUSED")
                }
                is Result.Success -> {
                    val session = (library.open(id) as? Result.Success<OccasionPackageSession>)?.data
                        ?: error("Unable to reopen sandbox session.")
                    val runtime = (session.repository.loadRuntimeStore() as? Result.Success<RuntimeContentStore>)?.data
                        ?: error("Unable to reopen sandbox content.")
                    require(runtime.content.mediaAssets.size == anchor.getInt("mediaCount"))
                    for (media in runtime.content.mediaAssets) {
                        require(session.ownsMedia(media) &&
                            Files.size(requireNotNull(sandbox.storage.resolveInstalledMedia(record.rootToken, media.path))) > 0)
                    }
                    resolvers[id] = { opened -> installedOccasionMediaResolver(sandbox.storage, record, opened) }
                    trace.info("R2 DEVICE RESTORED: OccN=370; declaredMedia=${runtime.content.mediaAssets.size}")
                }
            }
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        errors += "R2 sandbox: verification or restoration failed."
        trace.warn("R2 DEVICE SANDBOX FAILED")
    }
    trace.info("R2 DEVICE SANDBOX TRACE FINISHED")
    Unit
}
