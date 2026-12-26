package org.syriacplatform.content.library

import android.content.Context
import java.io.ByteArrayInputStream
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.security.MessageDigest
import java.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal const val OFFLINE_COMMERCE_FREE_ID = 990001L
private const val PAID_ID = 990002L
private const val KEY_ID = "offline-commerce-v1"
private const val ASSET_ROOT = "commerce-offline"

private fun requireOfflineApp(app: Context) {
    require(isOfflineCommerceFixtureHost(app))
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
internal object OfflineCommerceOwner {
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
                    require(catalog.catalogSequence == 1L && catalog.entries.map { it.revision.occasionId } == listOf(OFFLINE_COMMERCE_FREE_ID, PAID_ID))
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
                        storeAppId = app.packageName,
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

