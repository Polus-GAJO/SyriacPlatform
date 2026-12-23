package org.syriacplatform.content.library

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.io.ByteArrayInputStream
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.util.Base64
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.syriacplatform.common.result.Result
import org.syriacplatform.common.types.OccasionId
import org.syriacplatform.presentation.library.AndroidOccasionCommerceManagementDialog

private const val FREE_ID = 990001L
private const val PAID_ID = 990002L
private const val KEY_ID = "offline-commerce-v1"
private const val ASSET_ROOT = "commerce-offline"

private fun requireOfflineApp(app: Context) {
    require(app.packageName == OCCASION_COMMERCE_OFFLINE_APP &&
        app.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0 &&
        app.checkSelfPermission(android.Manifest.permission.INTERNET) != PackageManager.PERMISSION_GRANTED &&
        app.checkSelfPermission("com.android.vending.BILLING") != PackageManager.PERMISSION_GRANTED)
}

private fun Context.fixtureAsset(name: String, maxSize: Int): ByteArray =
    assets.open("$ASSET_ROOT/$name").use { it.readBytes() }.also { require(it.size in 1..maxSize) }

private fun decodeFixtureHex(bytes: ByteArray, min: Int, max: Int): ByteArray {
    val value = bytes.decodeToString(throwOnInvalidSequence = true)
    require(value.length in min * 2..max * 2 && value.length % 2 == 0 &&
        value.all { it in '0'..'9' || it in 'a'..'f' })
    return ByteArray(value.length / 2) { i -> value.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
}

/** One runtime for the process. New enrollment only on explicit user action
 * and only without any prior commerce state. A missing key/history is never
 * automatically replaced. The offline APK uses a fixed signed catalog and
 * synthetic free ZIP; no credentials, authority key or paid archive exists. */
private object OfflineCommerceOwner {
    private val mutex = Mutex()
    private var owner: AndroidOccasionCommerceRuntime? = null
    private var failed = false

    suspend fun open(app: Context, enroll: Boolean): AndroidOccasionCommerceRuntime? =
        withContext(Dispatchers.IO + NonCancellable) {
            mutex.withLock {
                requireOfflineApp(app)
                check(!failed)
                owner?.let { return@withLock it }
                try {
                    val existing = AndroidOccasionInstallationKeys.openExisting(DistributionChannel.SANDBOX)
                    if (existing == null) {
                        val root = app.noBackupFilesDir.toPath()
                        for (name in listOf("occasion-commerce-runtime-sandbox-v1",
                            "occasion-commerce-catalog-v1", "occasion-entitlements-v1")) {
                            require(Files.notExists(root.resolve(name), NOFOLLOW_LINKS)) {
                                "Existing fixture state requires its original key."
                            }
                        }
                        if (!enroll) return@withLock null
                    } else {
                        require(AndroidOccasionCatalogHistoryStore(app, DistributionChannel.SANDBOX).read() != null) {
                            "Existing installation is missing its catalog history."
                        }
                    }
                    val payload = app.fixtureAsset("catalog.json", 8192)
                    val pin = decodeFixtureHex(app.fixtureAsset("publisher-spki.hex", 182), 91, 91)
                    val signature = decodeFixtureHex(app.fixtureAsset("catalog-signature.hex", 160), 8, 80)
                    val publisher = AndroidCatalogSignatureVerifier(mapOf(KEY_ID to pin))
                    val envelope = OccasionCatalogEnvelope(KEY_ID, payload, signature)
                    val catalog = envelope.authenticate(DistributionChannel.SANDBOX, publisher).catalog()
                    require(catalog.catalogSequence == 1L && catalog.entries.map { it.revision.occasionId } == listOf(FREE_ID, PAID_ID))
                    val free = catalog.entries.first()
                    val paid = catalog.entries.last()
                    require(free.accessType == OccasionAccessType.FREE && free.androidProductId == null &&
                        paid.accessType == OccasionAccessType.PAID && paid.androidProductId == "offline_fixture_paid_990002" &&
                        catalog.entries.all {
                            it.revision.packageId == "org.syriacplatform.sandbox.offline.${it.revision.occasionId}" &&
                                it.availability == RemoteOccasionAvailability.AVAILABLE
                        })
                    val freeTarget = requireNotNull(catalog.downloadTarget(free.revision))
                    val archive = Base64.getDecoder().decode(app.fixtureAsset("free-archive.base64", 32768))
                    require(archive.size.toLong() == free.artifact.downloadSizeBytes &&
                        "sha256:" + entitlementBytesHex(MessageDigest.getInstance("SHA-256").digest(archive)) ==
                        free.artifact.archiveSha256)
                    // Only after the exact packaged fixture is authenticated.
                    if (existing == null) AndroidOccasionInstallationKeys.createNew(DistributionChannel.SANDBOX)
                    val runtime = AndroidOccasionCommerceRuntime(
                        context = app,
                        storeAppId = OCCASION_COMMERCE_OFFLINE_APP,
                        publisher = publisher,
                        decisionVerifier = object : EntitlementDecisionSignatureVerifier {
                            override fun verify(keyId: String, signedBytes: ByteArray, signature: ByteArray) = false
                        },
                        initialCatalogSequence = 1L, minimumCurrentSequence = 1L,
                        network = null
                    ) { selection, stager ->
                        require(selection.target == freeTarget && selection.artifact == free.artifact)
                        stager.stage(selection) { ByteArrayInputStream(archive) }
                    }
                    runtime.start(listOf(envelope))
                    val state = runtime.managementSnapshot()
                    require(state.rows.size == 2 && state.admitted.all { it == free.revision })
                    require(state.rows.single { it.row.available?.revision == paid.revision }.acquisition == null)
                    owner = runtime
                    runtime
                } catch (failure: Throwable) {
                    failed = true
                    throw failure
                }
            }
        }
}

/** Public only in the explicit offline test source set. The normal Occasions
 * app has no reference to this screen. All content leases are scoped to a
 * short read; no native audio/notation/search handles are opened. */
@Composable
fun OfflineCommerceSandbox(context: Context, onClose: () -> Unit) {
    val app = context.applicationContext
    val scope = rememberCoroutineScope()
    var runtime by remember { mutableStateOf<AndroidOccasionCommerceRuntime?>(null) }
    var busy by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var management by remember { mutableStateOf(false) }
    var installedTitle by remember { mutableStateOf<String?>(null) }
    var installedReadFailed by remember { mutableStateOf(false) }

    suspend fun start(enroll: Boolean) {
        busy = true
        try {
            runtime = OfflineCommerceOwner.open(app, enroll)
            // Startup restores the library, not the management dialog.
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            failed = true
        } finally {
            busy = false
        }
    }
    LaunchedEffect(app) { start(false) }

    val active = runtime
    LaunchedEffect(active, management) {
        installedTitle = null
        installedReadFailed = false
        if (active != null && !management) {
            try {
                // Read the admitted package via the actual guarded library,
                // not from the packaged ZIP or the catalog title.
                installedTitle = withContext(Dispatchers.IO) {
                    val library = active.readableLibrary()
                    val entries = library.entries()
                    if (entries.isEmpty()) return@withContext null
                    val entry = entries.single()
                    require(entry.occasion.id == OccasionId(FREE_ID))
                    val session = (library.open(OccasionId(FREE_ID)) as? Result.Success<OccasionPackageSession>)?.data
                        ?: error("Installed fixture unavailable.")
                    require(library.isCurrentReadable(session) &&
                        session.readDeclaredMediaPath("media/notation/test.png")?.isNotEmpty() == true &&
                        library.isCurrentReadable(session))
                    session.entry.occasion.name
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                installedReadFailed = true
            }
        }
    }

    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("Occasions — Offline Test")
        Text("Synthetic catalog and local archive only. No network, billing or paid right.")
        when {
            busy -> CircularProgressIndicator()
            failed -> Text("Test library refused. Existing data and keys were not reset.")
            active == null -> Button(onClick = {
                if (!busy) {
                    busy = true
                    scope.launch { start(true) }
                }
            }) { Text("Initialize local test library") }
            else -> {
                if (!management) {
                    when {
                        installedReadFailed -> Text("Installed test package could not be reopened.")
                        installedTitle != null -> {
                            Text(requireNotNull(installedTitle))
                            Text("INSTALLED TEST PACKAGE READ OK")
                        }
                        else -> Text("No installed test rite.")
                    }
                }
                Button(enabled = !management, onClick = {
                    installedTitle = null
                    installedReadFailed = false
                    management = true
                }) { Text("Manage library") }
            }
        }
        Button(enabled = !busy && !management, onClick = onClose) { Text("Close") }
    }

    if (management && active != null) {
        AndroidOccasionCommerceManagementDialog(
            runtime = active,
            retireContentLeases = {
                // No retained reader, media, search or favorite handle exists
                // in this host. Withdraw the short-read presentation before
                // any library mutation. The dialog reloads authoritative rows.
                installedTitle = null
                installedReadFailed = false
            },
            onDismiss = { management = false }
        )
    }
}
