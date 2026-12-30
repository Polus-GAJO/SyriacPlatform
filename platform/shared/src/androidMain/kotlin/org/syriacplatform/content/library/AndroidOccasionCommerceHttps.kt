package org.syriacplatform.content.library

import java.io.ByteArrayOutputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.net.URI
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private const val MAX_COMMERCE_BYTES = 8192
private const val MAX_RESTORE_REQUEST_BYTES = 81920

/** Host pin means an exact configured HTTPS origin with normal Android TLS
 * hostname/certificate validation, not a custom trust manager or SPKI pin.
 * Fixed POST paths; no redirects, auto retries, cookies or credentials
 * deliberately attached. The authority must supply no-store responses. */
internal class AndroidOccasionCommerceHttps(
    private val authorityHost: String,
    private val nowEpochSeconds: () -> Long = { System.currentTimeMillis() / 1000 },
    private val openConnection: (URI) -> HttpsURLConnection = { it.toURL().openConnection() as HttpsURLConnection }
) : OccasionAuthorityChallengeTransport, PaidOccasionDownloadEndpoint {
    init {
        require(Regex("(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z0-9]{2,63}").matches(authorityHost))
    }

    override suspend fun challenge(request: OccasionAuthorityChallengeRequest): String? {
        val body = buildJsonObject {
            put("occasionId", request.occasionId)
            put("publicKeySpki", request.publicKeySpki)
            put("operation", request.operation)
            put("requestNonce", request.requestNonce)
            put("tokenHash", request.tokenHash)
        }.toString().encodeToByteArray()
        return parseCommerceChallenge(post("/v1/purchase/challenge", body) ?: return null, nowEpochSeconds())
    }

    override suspend fun submit(request: OccasionAuthoritySignedRequest): OccasionAuthorityWireDecision? {
        val body = buildJsonObject {
            put("occasionId", request.occasionId)
            put("publicKeySpki", request.publicKeySpki)
            put("operation", request.operation)
            put("requestNonce", request.requestNonce)
            put("challenge", request.challenge)
            put("token", request.token)
            put("signature", request.signature)
        }.toString().encodeToByteArray()
        return parseCommerceDecision(post("/v1/purchase/reconcile", body) ?: return null)
    }

    override suspend fun challenge(body: ByteArray): String? {
        val response = post("/v1/download/challenge", body) ?: return null
        return parseCommerceChallenge(response, nowEpochSeconds())
    }

    override suspend fun submit(body: ByteArray): ByteArray? = post("/v1/download/grant", body)

    /** Separate port so a free request cannot be sent to the paid routes.
     * Only the opt-in sandbox composition creates this endpoint. */
    internal fun freeDownloadEndpoint(): FreeOccasionDownloadEndpoint = object : FreeOccasionDownloadEndpoint {
        override suspend fun challenge(body: ByteArray): String? {
            val response = post("/v1/free-download/challenge", body) ?: return null
            return parseCommerceChallenge(response, nowEpochSeconds())
        }
        override suspend fun submit(body: ByteArray): ByteArray? = post("/v1/free-download/grant", body)
    }

    /** Opt-in restore port. Existing purchase and download schemas stay unchanged. */
    internal fun restoreEndpoint(): OccasionRestoreChallengeTransport = object : OccasionRestoreChallengeTransport {
        override suspend fun challenge(request: OccasionRestoreChallengeRequest): String? {
            val body = buildJsonObject {
                put("occasionId", request.occasionId)
                put("publicKeySpki", request.publicKeySpki)
                put("requestNonce", request.requestNonce)
                put("tokenHash", request.tokenHash)
            }.toString().encodeToByteArray()
            return parseCommerceChallenge(post("/v1/restore/challenge", body) ?: return null, nowEpochSeconds())
        }

        override suspend fun submit(request: OccasionRestoreSignedRequest): OccasionAuthorityWireDecision? {
            val body = buildJsonObject {
                put("occasionId", request.occasionId)
                put("publicKeySpki", request.publicKeySpki)
                put("requestNonce", request.requestNonce)
                put("challenge", request.challenge)
                put("token", request.token)
                put("signature", request.signature)
                put("integrityToken", request.integrityToken)
            }.toString().encodeToByteArray()
            return parseCommerceDecision(post("/v1/restore/submit", body) ?: return null)
        }
    }

    /** Production admission only. The future explicit production owner must
     * provide the exact origin and native provider; not wired into the fixture. */
    internal fun installationAdmissionEndpoint(): OccasionInstallationAdmissionEndpoint =
        object : OccasionInstallationAdmissionEndpoint {
            override suspend fun challenge(request: OccasionInstallationAdmissionChallengeRequest): String? {
                val body = buildJsonObject {
                    put("publicKeySpki", request.publicKeySpki)
                    put("requestNonce", request.requestNonce)
                }.toString().encodeToByteArray()
                return parseCommerceChallenge(post("/v1/installation/challenge", body) ?: return null, nowEpochSeconds())
            }

            override suspend fun submit(request: OccasionInstallationAdmissionSignedRequest): Boolean {
                val body = buildJsonObject {
                    put("publicKeySpki", request.publicKeySpki)
                    put("requestNonce", request.requestNonce)
                    put("challenge", request.challenge)
                    put("signature", request.signature)
                    put("integrityToken", request.integrityToken)
                }.toString().encodeToByteArray()
                return parseProductionInstallationAdmission(post("/v1/installation/admit", body) ?: return false, nowEpochSeconds())
            }
        }

    /** Held production readiness: independent of purchase and receipt routes. */
    internal fun productionCheckoutReadinessEndpoint(): ProductionCheckoutReadinessEndpoint =
        object : ProductionCheckoutReadinessEndpoint {
            override suspend fun challenge(body: ByteArray): String? {
                return parseCommerceChallenge(post("/v1/checkout-ready/challenge", body) ?: return null, nowEpochSeconds())
            }
            override suspend fun submit(body: ByteArray): ByteArray? = post("/v1/checkout-ready/check", body)
        }

    // Migration admission is separate from entitlement/receipt endpoints.
    internal suspend fun migrationChallenge(body: ByteArray): String? {
        return parseCommerceChallenge(post("/v1/migration/challenge", body) ?: return null, nowEpochSeconds())
    }

    internal suspend fun migrationSubmit(body: ByteArray): ByteArray? = post("/v1/migration/submit", body)

    internal suspend fun integrityDiagnostic(body: ByteArray): ByteArray? = post("/v1/diagnostic/integrity", body)

    // Readiness has no entitlement semantics; only the opt-in fixture can
    // validate its distinct signed proof before a checkout.
    internal suspend fun fixtureReadiness(body: ByteArray): ByteArray? = post("/v1/fixture/readiness", body)

    // Only the separately composed internal test client can request this port.
    internal fun internalTestEndpoint(): InternalTestEndpoint =
        InternalTestEndpoint { route, body -> post(route.path, body) }

    private suspend fun post(path: String, body: ByteArray): ByteArray? = withContext(Dispatchers.IO) {
        var connection: HttpsURLConnection? = null
        try {
            require(body.size in 1..(if (path == "/v1/restore/submit" || path == "/v1/diagnostic/integrity" || path == "/v1/installation/admit") MAX_RESTORE_REQUEST_BYTES else MAX_COMMERCE_BYTES))
            require(path in setOf("/v1/purchase/challenge", "/v1/purchase/reconcile",
                "/v1/download/challenge", "/v1/download/grant", "/v1/fixture/readiness",
                "/v1/free-download/challenge", "/v1/free-download/grant", "/v1/restore/challenge", "/v1/restore/submit",
                "/v1/migration/challenge", "/v1/migration/submit", "/v1/diagnostic/integrity",
                "/v1/installation/challenge", "/v1/installation/admit",
                "/v1/checkout-ready/challenge", "/v1/checkout-ready/check") ||
                InternalTestRoute.entries.any { it.path == path })
            currentCoroutineContext().ensureActive()
            val http = openConnection(URI("https://$authorityHost$path"))
            connection = http
            http.instanceFollowRedirects = false
            http.useCaches = false
            http.connectTimeout = 10_000
            http.readTimeout = 20_000
            http.requestMethod = "POST"
            http.doOutput = true
            // Fixed-length mode prevents transparent auth/redirect replay of
            // the submitted body; there is no application retry.
            http.setFixedLengthStreamingMode(body.size)
            http.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            http.setRequestProperty("Accept", "application/json")
            http.setRequestProperty("Accept-Encoding", "identity")
            http.setRequestProperty("Cache-Control", "no-store")
            val started = System.nanoTime()
            http.outputStream.use { it.write(body) }
            if (http.responseCode != 200) return@withContext null
            require(Regex("application/json(?:\\s*;\\s*charset=utf-8)?", RegexOption.IGNORE_CASE)
                .matches(http.getHeaderField("Content-Type").orEmpty()))
            require(http.getHeaderField("Cache-Control").orEmpty().split(',').any {
                it.trim().equals("no-store", ignoreCase = true)
            })
            val encoding = http.getHeaderField("Content-Encoding")
            require(encoding == null || encoding.equals("identity", ignoreCase = true))
            val length = http.getHeaderField("Content-Length")
            require(length == null || length.toLongOrNull()?.let { it in 1L..MAX_COMMERCE_BYTES.toLong() } == true)
            val out = ByteArrayOutputStream()
            http.inputStream.use { stream ->
                val buffer = ByteArray(2048)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    require(System.nanoTime() - started < 90_000_000_000L)
                    val count = stream.read(buffer, 0, minOf(buffer.size, MAX_COMMERCE_BYTES + 1 - out.size()))
                    require(System.nanoTime() - started < 90_000_000_000L)
                    if (count < 0) break
                    require(count > 0 && out.size() + count <= MAX_COMMERCE_BYTES)
                    out.write(buffer, 0, count)
                }
            }
            require(out.size() > 0 && (length == null || out.size().toLong() == length.toLongOrNull()))
            out.toByteArray()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null // Fail closed; never return transport errors containing tokens/URLs.
        } finally {
            try { connection?.disconnect() } catch (_: Exception) { }
        }
    }
}

private fun commerceJson(bytes: ByteArray): JsonObject {
    require(bytes.size in 1..MAX_COMMERCE_BYTES)
    val text = bytes.decodeToString(throwOnInvalidSequence = true)
    StrictCatalogJson(text).validate()
    return Json.parseToJsonElement(text) as? JsonObject ?: error("Invalid response.")
}
private fun JsonObject.commerceString(name: String): String {
    val value = this[name] as? JsonPrimitive ?: error("Invalid response.")
    require(value.isString)
    return value.content
}

/** The server enforces actual expiry on consume; client only avoids stale or
 * implausibly long challenges. A bad local clock cannot extend server expiry. */
internal fun parseCommerceChallenge(bytes: ByteArray, now: Long): String? = try {
    val obj = commerceJson(bytes)
    require(obj.keys == setOf("challenge", "expiresAt"))
    val challenge = obj.commerceString("challenge")
    require(Regex("[a-f0-9]{64}").matches(challenge))
    val expiry = obj["expiresAt"] as? JsonPrimitive ?: error("Invalid expiry.")
    require(!expiry.isString && Regex("[1-9][0-9]{0,18}").matches(expiry.content))
    val expires = expiry.content.toLong()
    require(now in 1L..(Long.MAX_VALUE - 150) && expires > now && expires <= now + 150)
    challenge
} catch (_: Exception) { null }

/** Short-lived admission is not a signed decision. Never persist this reply
 * or interpret it as ownership. The server checks its own clock separately. */
internal fun parseProductionInstallationAdmission(bytes: ByteArray, now: Long): Boolean = try {
    val obj = commerceJson(bytes)
    require(obj.keys == setOf("status", "expiresAt") && obj.commerceString("status") == "INSTALLATION_ADMITTED")
    val expiry = obj["expiresAt"] as? JsonPrimitive ?: error("Invalid expiry.")
    require(!expiry.isString && Regex("[1-9][0-9]{0,18}").matches(expiry.content))
    val expires = expiry.content.toLong()
    now in 1L..(Long.MAX_VALUE - 930) && expires > now && expires <= now + 930
} catch (_: Exception) { false }

internal fun parseCommerceDecision(bytes: ByteArray): OccasionAuthorityWireDecision? = try {
    val obj = commerceJson(bytes)
    require(obj.keys == setOf("status", "signedDecision"))
    val status = obj.commerceString("status")
    if (status == "NO_DECISION") {
        require(obj["signedDecision"] == JsonNull)
        null
    } else {
        require(status == "SIGNED_DECISION")
        val decision = obj["signedDecision"] as? JsonObject ?: error("Invalid decision.")
        require(decision.keys == setOf("keyId", "payload", "signature"))
        val keyId = decision.commerceString("keyId")
        val payload = decision.commerceString("payload")
        val signature = decision.commerceString("signature")
        fun lowerHex(value: String, min: Int, max: Int) =
            value.length in min * 2..max * 2 && value.length % 2 == 0 &&
                value.all { it in '0'..'9' || it in 'a'..'f' }
        require(Regex("[A-Za-z0-9_-]{1,64}").matches(keyId) &&
            lowerHex(payload, 1, 2048) && lowerHex(signature, 8, 80))
        // Not ownership: the existing coordinator verifies signature, exact
        // scope, fresh nonce, ordering and durable local key proof.
        OccasionAuthorityWireDecision(keyId, payload, signature)
    }
} catch (_: Exception) { null }

/** Shared exact-archive transfer used only behind a strictly validated
 * free or paid download grant. The class name is retained for existing callers.
 * Independently verify exact host/path before network I/O; the stager verifies
 * archive size, hash, ZIP profile and installed content before publication. */
internal class AndroidPaidOccasionArchiveTransport(
    private val host: String, private val bucket: String,
    private val stager: RemoteOccasionArchiveStager,
    private val openConnection: (URI) -> HttpsURLConnection = { it.toURL().openConnection() as HttpsURLConnection }
) {
    init {
        require(Regex("[a-f0-9]{32}\\.r2\\.cloudflarestorage\\.com").matches(host))
        require(Regex("[a-z0-9][a-z0-9-]{1,61}[a-z0-9]").matches(bucket))
    }

    suspend fun stage(selection: RemoteOccasionArchiveSelection, grant: String): StagedOccasionSnapshot =
        stager.stage(selection) {
            openExact(selection, grant)
        }

    private fun openExact(selection: RemoteOccasionArchiveSelection, grant: String): InputStream {
        var connection: HttpsURLConnection? = null
        try {
            val uri = URI(grant)
            val path = "/$bucket/occasion-${selection.target.revision.occasionId}-" +
                selection.artifact.archiveSha256.removePrefix("sha256:") + ".zip"
            require(grant.length in 1..4096 && uri.scheme == "https" && uri.host == host &&
                uri.port == -1 && uri.rawUserInfo == null && uri.rawFragment == null && uri.rawPath == path &&
                !uri.rawQuery.isNullOrBlank())
            val http = openConnection(uri)
            connection = http
            http.instanceFollowRedirects = false
            http.useCaches = false
            http.connectTimeout = 15_000
            http.readTimeout = 15_000
            http.requestMethod = "GET"
            http.setRequestProperty("Accept-Encoding", "identity")
            val started = System.nanoTime()
            require(http.responseCode == 200)
            val length = http.getHeaderField("Content-Length")
            require(length == null || length.toLongOrNull() == selection.artifact.downloadSizeBytes)
            val encoding = http.getHeaderField("Content-Encoding")
            require(encoding == null || encoding.equals("identity", ignoreCase = true))
            val stream = http.inputStream
            return object : FilterInputStream(stream) {
                private fun <T> bounded(block: () -> T): T = try {
                    require(System.nanoTime() - started < 300_000_000_000L)
                    block().also { require(System.nanoTime() - started < 300_000_000_000L) }
                } catch (_: Exception) { throw IOException("Archive transfer interrupted.") }
                override fun read(): Int = bounded { stream.read() }
                override fun read(bytes: ByteArray, offset: Int, length: Int): Int =
                    bounded { stream.read(bytes, offset, length) }
                override fun close() {
                    try { super.close() }
                    catch (_: Exception) { throw IOException("Archive stream close failed.") }
                    finally { try { http.disconnect() } catch (_: Exception) { } }
                }
            }
        } catch (_: Exception) {
            try { connection?.disconnect() } catch (_: Exception) { }
            throw IOException("Archive HTTPS request refused.")
        }
    }
}

