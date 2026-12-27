package org.syriacplatform.content.library

import android.content.Context
import java.security.MessageDigest
import java.security.SecureRandom
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Independent migration domain. Neither this frame nor its server reply is
 * an entitlement, a receipt, a grant, or a Play acknowledgement. */
internal fun networkMigrationProofInput(scope: PaidOccasionInstallationScope,
    challenge: String, nonce: String, tokenHash: String): ByteArray {
    require(scope.binding == networkFixtureBinding())
    require(Regex("sha256:[a-f0-9]{64}").matches(scope.installationKeyFingerprint))
    require(listOf(challenge, nonce, tokenHash).all { Regex("[a-f0-9]{64}").matches(it) })
    return listOf("SyriacPlatform/Occasions/V3MigrationRequest/v1", "SANDBOX", "GOOGLE_PLAY",
        "org.syriacplatform.sandbox.commerce", "fixture_library_990012", "990012",
        scope.installationKeyFingerprint, challenge, nonce, tokenHash).joinToString("\n").encodeToByteArray()
}

internal fun isNetworkMigrationConfirmed(bytes: ByteArray): Boolean = try {
    require(bytes.size in 1..8192)
    val raw = bytes.decodeToString(throwOnInvalidSequence = true)
    StrictCatalogJson(raw).validate()
    val obj = Json.parseToJsonElement(raw) as JsonObject
    obj.keys == setOf("status", "grantsEntitlement", "permitsAcknowledgement", "permitsOccasionDownload") &&
        obj["status"] == JsonPrimitive("V3_TEST_SOURCE_MIGRATED") &&
        listOf("grantsEntitlement", "permitsAcknowledgement", "permitsOccasionDownload").all {
            obj[it] == JsonPrimitive(false)
        }
} catch (_: Exception) { false }

/** The original v3 installation alone can supply its existing acknowledged
 * Play inventory candidate. No token, signature or server error is displayed
 * or saved. The migration server independently verifies the old source. */
internal class NetworkFixtureMigration(
    private val app: Context,
    private val scope: PaidOccasionInstallationScope,
    host: String,
    private val integrity: OccasionRestoreIntegrityTokenProvider
) {
    private val endpoint = AndroidOccasionCommerceHttps(host)
    private val random = SecureRandom()
    private val inventory = AndroidCommerceInventory(app)

    /** Only display the server-decoded public signing certificate set.
     * No purchase token, raw Integrity verdict, receipt or entitlement. */
    suspend fun diagnostic(): List<String>? = withContext(Dispatchers.IO) {
        try {
            if (!integrity.prepare()) return@withContext null
            val key = requireNotNull(AndroidOccasionInstallationKeys.openExisting(DistributionChannel.SANDBOX))
            val spki = key.publicKeySpki()
            require(AndroidOccasionInstallationProofCrypto.publicKeyFingerprint(spki) == scope.installationKeyFingerprint)
            val nonce = entitlementBytesHex(ByteArray(32).also(random::nextBytes))
            val timestamp = System.currentTimeMillis().toString()
            val frame = networkDiagnosticProofInput(scope, nonce, timestamp)
            val hash = entitlementBytesHex(MessageDigest.getInstance("SHA-256").digest(frame))
            val token = integrity.requestToken(hash) ?: return@withContext null
            val current = requireNotNull(AndroidOccasionInstallationKeys.openExisting(DistributionChannel.SANDBOX))
            require(current.publicKeySpki().contentEquals(spki))
            val signature = current.signInstallationProof(frame)
            require(signature.size in 8..80)
            val body = buildJsonObject {
                put("publicKeySpki", entitlementBytesHex(spki))
                put("requestNonce", nonce)
                put("timestampMillis", timestamp)
                put("signature", entitlementBytesHex(signature))
                put("integrityToken", token)
            }.toString().encodeToByteArray()
            parseNetworkDiagnostic(endpoint.integrityDiagnostic(body) ?: return@withContext null)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) { null }
    }

    @Suppress("DEPRECATION")
    suspend fun migrate(): Boolean = withContext(Dispatchers.IO) {
        try {
            require(isNetworkCommerceFixtureHost(app) &&
                app.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE == 0 &&
                app.packageManager.getPackageInfo(app.packageName, 0).versionCode == 4 &&
                scope.binding == networkFixtureBinding())
            val candidate = inventory.candidate(scope) ?: return@withContext false
            require(candidate.reportedAcknowledged && candidate.requestedScope == scope)
            val key = requireNotNull(AndroidOccasionInstallationKeys.openExisting(DistributionChannel.SANDBOX))
            val spki = key.publicKeySpki()
            require(AndroidOccasionInstallationProofCrypto.publicKeyFingerprint(spki) == scope.installationKeyFingerprint)
            val token = candidate.token.forAuthorityTransport()
            require(token.length in 1..4096 && token.all { it in '!'..'~' } &&
                token !in setOf(".", "..") && !token.startsWith("GPA."))
            val nonce = entitlementBytesHex(ByteArray(32).also(random::nextBytes))
            val tokenHash = entitlementBytesHex(MessageDigest.getInstance("SHA-256").digest(token.encodeToByteArray()))
            val challengeBody = buildJsonObject {
                put("publicKeySpki", entitlementBytesHex(spki))
                put("requestNonce", nonce)
                put("tokenHash", tokenHash)
            }.toString().encodeToByteArray()
            val challenge = endpoint.migrationChallenge(challengeBody) ?: return@withContext false
            val current = requireNotNull(AndroidOccasionInstallationKeys.openExisting(DistributionChannel.SANDBOX))
            require(current.publicKeySpki().contentEquals(spki))
            val frame = networkMigrationProofInput(scope, challenge, nonce, tokenHash)
            val signature = current.signInstallationProof(frame)
            require(signature.size in 8..80)
            val body = buildJsonObject {
                put("publicKeySpki", entitlementBytesHex(spki))
                put("requestNonce", nonce)
                put("challenge", challenge)
                put("token", token)
                put("signature", entitlementBytesHex(signature))
            }.toString().encodeToByteArray()
            isNetworkMigrationConfirmed(endpoint.migrationSubmit(body) ?: return@withContext false)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) { false }
    }
}

internal fun networkDiagnosticProofInput(scope: PaidOccasionInstallationScope, nonce: String,
    timestamp: String): ByteArray {
    require(scope.binding == networkFixtureBinding())
    require(Regex("sha256:[a-f0-9]{64}").matches(scope.installationKeyFingerprint))
    require(Regex("[a-f0-9]{64}").matches(nonce) && Regex("[1-9][0-9]{12,15}").matches(timestamp))
    return listOf("SyriacPlatform/Occasions/RestoreDiagnostic/v1",
        "org.syriacplatform.sandbox.commerce", "4", scope.installationKeyFingerprint,
        nonce, timestamp).joinToString("\n").encodeToByteArray()
}

internal fun parseNetworkDiagnostic(bytes: ByteArray): List<String>? = try {
    require(bytes.size in 1..8192)
    val raw = bytes.decodeToString(throwOnInvalidSequence = true)
    StrictCatalogJson(raw).validate()
    val obj = Json.parseToJsonElement(raw) as JsonObject
    require(obj.keys == setOf("status", "certificateSha256Hex", "grantsEntitlement") &&
        obj["status"] == JsonPrimitive("V4_INTEGRITY_DIAGNOSTIC_ONLY") &&
        obj["grantsEntitlement"] == JsonPrimitive(false))
    val values = (obj["certificateSha256Hex"] as JsonArray).map {
        (it as JsonPrimitive).also { value -> require(value.isString) }.content
    }
    require(values.size in 1..8 && values.toSet().size == values.size &&
        values.all { Regex("[a-f0-9]{64}").matches(it) } && values == values.sorted())
    values
} catch (_: Exception) { null }
