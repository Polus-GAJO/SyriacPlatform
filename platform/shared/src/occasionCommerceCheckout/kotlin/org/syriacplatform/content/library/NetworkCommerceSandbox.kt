package org.syriacplatform.content.library

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.system.Os
import android.system.OsConstants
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
import java.io.FileOutputStream
import java.lang.ref.WeakReference
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.security.MessageDigest
import java.util.Base64
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.syriacplatform.common.result.Result
import org.syriacplatform.presentation.library.AndroidOccasionCommerceManagementDialog

private const val FREE_ID = 990011L
private const val PAID_ID = 990012L
private const val ROOT = "commerce-network"
private const val ORIGINAL_CATALOG = "6a000a49e525af09bda36437a0c0408528f2d85dc9873b24c286d4b1bd749791"
private const val CORRECTED_CATALOG = "6c2297ceeff5d97c5986eb6f96c196fa0bd23b5ce1a5f43d52398ac9f22834fc"
private fun digest(bytes: ByteArray) = entitlementBytesHex(MessageDigest.getInstance("SHA-256").digest(bytes))
private fun requireNetworkApp(app: Context) {
    require(isNetworkCommerceFixtureHost(app) &&
        app.checkSelfPermission(android.Manifest.permission.INTERNET) == PackageManager.PERMISSION_GRANTED &&
        app.checkSelfPermission("com.android.vending.BILLING") == PackageManager.PERMISSION_GRANTED)
}
private fun Context.networkAsset(name: String, limit: Int): ByteArray =
    assets.open("$ROOT/$name").use { input ->
        val buffer = ByteArray(limit + 1)
        var count = 0
        while (count < buffer.size) {
            val n = input.read(buffer, count, buffer.size - count)
            if (n < 0) break
            require(n > 0)
            count += n
        }
        require(count in 1..limit)
        buffer.copyOf(count)
    }

private data class NetworkFixtureConfig(
    val configDigest: String,
    val previousConfigDigest: String,
    val previousPublisher: AndroidCatalogSignatureVerifier,
    val previousPublisherId: String,
    val catalogDigest: String,
    val authorityHost: String,
    val r2Host: String,
    val publisher: AndroidCatalogSignatureVerifier,
    val decisionVerifier: AndroidEntitlementDecisionSignatureVerifier,
    val decisionKeyId: String,
    val envelope: OccasionCatalogEnvelope,
    val freeEntry: RemoteOccasionEntry,
    val freeTarget: RemoteOccasionDownloadTarget,
    val freeArchive: ByteArray
)

private fun loadNetworkFixture(app: Context): NetworkFixtureConfig {
    require(app.assets.list(ROOT)?.toSet() == setOf("config.json", "catalog.json", "catalog-signature.hex", "free-archive.base64", "previous-config.json"))
    val configBytes = app.networkAsset("config.json", 4096)
    val text = configBytes.decodeToString(throwOnInvalidSequence = true)
    StrictCatalogJson(text).validate()
    val c = Json.parseToJsonElement(text) as JsonObject
    require(c.keys == setOf("authorityHost", "r2Host", "bucket", "publisherKeyId", "publisherSpki",
        "decisionKeyId", "decisionSpki", "catalogSha256"))
    fun str(name: String): String = (c[name] as JsonPrimitive).also { require(it.isString) }.content
    val host = str("authorityHost")
    val r2 = str("r2Host")
    require(Regex("(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z0-9]{2,63}").matches(host) &&
        Regex("[a-f0-9]{32}\\.r2\\.cloudflarestorage\\.com").matches(r2) &&
        str("bucket") == "syriacplatform-sandbox")
    val publisherId = str("publisherKeyId")
    val decisionId = str("decisionKeyId")
    require(Regex("[A-Za-z0-9_-]{1,64}").matches(publisherId) &&
        Regex("[A-Za-z0-9_-]{1,64}").matches(decisionId) && publisherId != decisionId)
    val publisherSpki = networkFixtureHex(str("publisherSpki"), 91, 91)
    val decisionSpki = networkFixtureHex(str("decisionSpki"), 91, 91)
    require(!publisherSpki.contentEquals(decisionSpki))
    val publisher = AndroidCatalogSignatureVerifier(mapOf(publisherId to publisherSpki))
    val decision = AndroidEntitlementDecisionSignatureVerifier(mapOf(decisionId to decisionSpki))
    val payload = app.networkAsset("catalog.json", 16384)
    val catalogDigest = digest(payload)
    require(catalogDigest == str("catalogSha256") && catalogDigest == CORRECTED_CATALOG)
    val priorBytes = app.networkAsset("previous-config.json", 4096)
    val priorText = priorBytes.decodeToString(throwOnInvalidSequence = true)
    StrictCatalogJson(priorText).validate()
    val prior = Json.parseToJsonElement(priorText) as JsonObject
    fun priorStr(name: String): String = (prior[name] as JsonPrimitive).also { require(it.isString) }.content
    require(prior.keys == c.keys && priorStr("catalogSha256") == ORIGINAL_CATALOG &&
        listOf("authorityHost", "r2Host", "bucket", "decisionKeyId", "decisionSpki", "publisherKeyId")
            .all { priorStr(it) == str(it) })
    val priorSpki = networkFixtureHex(priorStr("publisherSpki"), 91, 91)
    require(!priorSpki.contentEquals(publisherSpki) && !priorSpki.contentEquals(decisionSpki))
    val priorPublisher = AndroidCatalogSignatureVerifier(mapOf(publisherId to priorSpki))
    val signature = networkFixtureHex(app.networkAsset("catalog-signature.hex", 160)
        .decodeToString(throwOnInvalidSequence = true), 8, 80)
    val envelope = OccasionCatalogEnvelope(publisherId, payload, signature)
    val catalog = envelope.authenticate(DistributionChannel.SANDBOX, publisher).catalog()
    require(catalog.catalogSequence == 1L && catalog.entries.map { it.revision.occasionId } == listOf(FREE_ID, PAID_ID))
    val free = catalog.entries.first()
    val paid = catalog.entries.last()
    val binding = networkFixtureBinding()
    require(free.accessType == OccasionAccessType.FREE && free.androidProductId == null &&
        paid.accessType == OccasionAccessType.PAID && paid.androidProductId == binding.product.productId &&
        paid.entitlementId == binding.entitlementId && paid.revision.packageId == binding.packageId &&
        catalog.entries.all {
            it.revision.packageId == "org.syriacplatform.sandbox.library.${it.revision.occasionId}" &&
                it.entitlementId == "sandbox-library-${it.revision.occasionId}" &&
                it.availability == RemoteOccasionAvailability.AVAILABLE &&
                it.artifact.downloadSizeBytes in 22L..65536L && it.artifact.installedSizeBytes in 1L..65536L
        })
    val archive = Base64.getDecoder().decode(app.networkAsset("free-archive.base64", 90000))
    require(archive.size.toLong() == free.artifact.downloadSizeBytes &&
        "sha256:" + digest(archive) == free.artifact.archiveSha256 &&
        free.artifact.archiveSha256 != paid.artifact.archiveSha256)
    return NetworkFixtureConfig(digest(configBytes), digest(priorBytes), priorPublisher, publisherId, catalogDigest, host, r2, publisher, decision, decisionId,
        envelope, free, requireNotNull(catalog.downloadTarget(free.revision)), archive)
}

private data class ActiveNetworkFixture(val runtime: AndroidOccasionCommerceRuntime, val publicSpki: String)

/** Corrected v3 preserves the existing key and separates catalog/registry roots.
 * Old data is read only; any recorded commerce or ambiguous state refuses transition. */
private object NetworkFixtureOwner {
    private val mutex = Mutex()
    private var owner: ActiveNetworkFixture? = null
    private var failed = false
    @Volatile private var host: WeakReference<Activity>? = null
    fun attach(activity: Activity) { host = WeakReference(activity) }
    fun detach(activity: Activity) { if (host?.get() === activity) host = null }

    suspend fun open(app: Context): ActiveNetworkFixture = withContext(Dispatchers.IO + NonCancellable) {
        mutex.withLock {
            requireNetworkApp(app)
            check(!failed)
            owner?.let { return@withLock it }
            try {
                val config = loadNetworkFixture(app)
                // Corrected v3 is an update to the exact already-enrolled v2.
                // No new installation key, no reset or reuse of the old catalog history.
                val installation = requireNotNull(AndroidOccasionInstallationKeys.openExisting(DistributionChannel.SANDBOX))
                val root = app.noBackupFilesDir
                val pin = root.resolve("occasion-network-fixture-config-v2")
                val history = AndroidOccasionCatalogHistoryStore(app, DistributionChannel.SANDBOX, true)
                val existing = history.read()
                if (existing == null) {
                    val oldPin = root.resolve("occasion-network-fixture-config-v1")
                    require(Files.isRegularFile(oldPin.toPath(), NOFOLLOW_LINKS) && oldPin.length() == 64L &&
                        oldPin.readText() == config.previousConfigDigest)
                    val oldHistory = requireNotNull(AndroidOccasionCatalogHistoryStore(app, DistributionChannel.SANDBOX).read())
                    val oldEnvelope = oldHistory.single()
                    require(oldEnvelope.keyId == config.previousPublisherId && digest(oldEnvelope.payload()) == ORIGINAL_CATALOG)
                    oldEnvelope.authenticate(DistributionChannel.SANDBOX, config.previousPublisher).catalog()
                    val oldRoot = root.resolve("occasion-commerce-runtime-sandbox-v1").resolve("library").toPath()
                    require(Files.isDirectory(oldRoot, NOFOLLOW_LINKS))
                    val oldRegistry = InstalledOccasionRegistry(DirectoryInstalledOccasionRegistryPersistence(oldRoot))
                    require(oldRegistry.snapshot().isEmpty() && oldRegistry.pendingRemovals().isEmpty())
                    require(Files.notExists(root.resolve("occasion-checkout-one-attempt-v1").toPath(), NOFOLLOW_LINKS) &&
                        Files.notExists(root.resolve("occasion-entitlements-v1").toPath(), NOFOLLOW_LINKS) &&
                        !AndroidNetworkOccasionDecisionFence.hasAnyMarker())
                    // If a previous migration was interrupted after committing
                    // its exact new pin, resume only with no new committed roots.
                    val freshRoot = root.resolve("occasion-commerce-runtime-sandbox-v2").toPath()
                    require(Files.notExists(freshRoot, NOFOLLOW_LINKS) ||
                        Files.isDirectory(freshRoot, NOFOLLOW_LINKS) &&
                        Files.isDirectory(freshRoot.resolve("library"), NOFOLLOW_LINKS) &&
                        InstalledOccasionRegistry(DirectoryInstalledOccasionRegistryPersistence(freshRoot.resolve("library"))).let {
                            it.snapshot().isEmpty() && it.pendingRemovals().isEmpty()
                        })
                    if (Files.notExists(pin.toPath(), NOFOLLOW_LINKS)) {
                        require(pin.createNewFile())
                        FileOutputStream(pin).use { it.write(config.configDigest.encodeToByteArray()); it.fd.sync() }
                        val dir = Os.open(root.absolutePath, OsConstants.O_RDONLY, 0)
                        try { check(OsConstants.S_ISDIR(Os.fstat(dir).st_mode)); Os.fsync(dir) } finally { Os.close(dir) }
                    }
                }
                require(Files.isRegularFile(pin.toPath(), NOFOLLOW_LINKS) && pin.length() == 64L &&
                    pin.readText() == config.configDigest)
                val scope = PaidOccasionInstallationScope(networkFixtureBinding(),
                    AndroidOccasionInstallationProofCrypto.publicKeyFingerprint(installation.publicKeySpki()))
                val readiness = NetworkFixtureReadiness(config.authorityHost, config.catalogDigest,
                    config.decisionKeyId, config.decisionVerifier)
                val network = createAndroidOccasionCheckoutNetwork(app, { host?.get() }, config.authorityHost,
                    config.r2Host, "syriacplatform-sandbox", { requested ->
                        require(requested == scope)
                        AndroidNetworkOccasionDecisionFence(app, requested)
                    }, OccasionCheckoutRule(scope.binding, "fixture-library-buy", "CHF", 1000000L), readiness::check)
                val runtime = AndroidOccasionCommerceRuntime(app, OCCASION_COMMERCE_NETWORK_TEST_APP, config.publisher,
                    config.decisionVerifier, 1L, 1L, network, correctedNetworkFixture = true) { selection, stager ->
                    require(selection.target == config.freeTarget && selection.artifact == config.freeEntry.artifact)
                    stager.stage(selection) { ByteArrayInputStream(config.freeArchive) }
                }
                runtime.start(listOf(config.envelope))
                val snapshot = runtime.managementSnapshot()
                require(snapshot.rows.size == 2 &&
                    snapshot.admitted.all { it.occasionId in setOf(FREE_ID, PAID_ID) })
                ActiveNetworkFixture(runtime, entitlementBytesHex(installation.publicKeySpki())).also { owner = it }
            } catch (failure: Throwable) {
                failed = true
                throw failure
            }
        }
    }
}

/** Only the explicitly gated network sandbox has this entry point.
 * Normal Occasions/Shhimo builds have no access to it. */
@Composable
fun NetworkCommerceSandbox(activity: Activity, onClose: () -> Unit) {
    val app = activity.applicationContext
    DisposableEffect(activity) {
        NetworkFixtureOwner.attach(activity)
        onDispose { NetworkFixtureOwner.detach(activity) }
    }
    var active by remember { mutableStateOf<ActiveNetworkFixture?>(null) }
    var busy by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var management by remember { mutableStateOf(false) }
    var titles by remember { mutableStateOf<List<String>>(emptyList()) }
    var readFailed by remember { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }
    suspend fun start() {
        busy = true
        try { active = NetworkFixtureOwner.open(app) }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { failed = true }
        finally { busy = false }
    }
    LaunchedEffect(app) { start() }
    val fixture = active
    LaunchedEffect(fixture, management) {
        titles = emptyList()
        readFailed = false
        if (fixture != null && !management) {
            try {
                titles = withContext(Dispatchers.IO) {
                    val library = fixture.runtime.readableLibrary()
                    library.entries().map { entry ->
                        require(entry.occasion.id.value in setOf(FREE_ID, PAID_ID))
                        val session = (library.open(entry.occasion.id) as? Result.Success<OccasionPackageSession>)?.data
                            ?: error("Installed fixture unavailable.")
                        require(library.isCurrentReadable(session) &&
                            session.readDeclaredMediaPath("media/notation/test.png")?.isNotEmpty() == true &&
                            library.isCurrentReadable(session))
                        session.entry.occasion.name
                    }
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { readFailed = true }
        }
    }
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("Occasions — Network Test v3")
        Text("Synthetic rites only. Use the approved license tester and test card.")
        when {
            busy -> CircularProgressIndicator()
            failed -> Text("Test library refused. Existing data and keys were not reset.")
            fixture == null -> Text("Existing v2 test installation required.")
            else -> {
                Button(onClick = {
                    val clipboard = app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("Installation public key", fixture.publicSpki))
                    copied = true
                }) { Text("Copy installation public key") }
                if (copied) Text("Public key copied.")
                if (!management) {
                    if (readFailed) Text("Installed test rite could not be reopened.")
                    else if (titles.isEmpty()) Text("No installed test rite.")
                    else titles.forEach { Text("$it — INSTALLED TEST PACKAGE READ OK") }
                }
                Button(enabled = !management, onClick = { titles = emptyList(); management = true }) {
                    Text("Manage library")
                }
            }
        }
        Button(enabled = !busy && !management, onClick = onClose) { Text("Close") }
    }
    if (management && fixture != null) {
        AndroidOccasionCommerceManagementDialog(fixture.runtime, retireContentLeases = { titles = emptyList() },
            onDismiss = { management = false })
    }
}
