package org.syriacplatform

import java.net.URI
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.syriacplatform.content.library.AndroidInternalAppIntegrityTokenSource

/** Real Android app release source, not another APK/module.
 * The guarded compile-only launcher supplies a fixed HTTPS origin and an ephemeral
 * tester capability. No deployed host, packaged candidate or automatic invocation.
 * This client can never grant a library, download, purchase or entitlement. */
internal class ProductionInternalIntegrityClient(
    reviewedOrigin: String,
    private val tokenSource: AndroidInternalAppIntegrityTokenSource
) {
    internal enum class Status { OBSERVED, LOCAL_PROVIDER_REFUSED, SESSION_REFUSED,
        TOKEN_MINT_REFUSED, PLAY_DECODE_REFUSED, VERDICT_REFUSED, TRANSPORT_REFUSED }
    internal data class Observation(val status: Status,
        val observedCertificateSha256: List<String> = emptyList(), val httpStatus: Int? = null)

    private val origin = URI(reviewedOrigin).also {
        require(it.scheme == "https" && !it.host.isNullOrBlank() &&
            it.rawUserInfo == null && it.port == -1 && it.rawQuery == null &&
            it.rawFragment == null && (it.rawPath.isNullOrEmpty() || it.rawPath == "/"))
    }
    private val hex = Regex("[a-f0-9]{64}")
    private val mutex = Mutex()
    private var used = false

    /** Called once by an explicit internal tester action, not by startup.
     * The capability and integrity token live only in this call's memory.
     * No proof files, custom encryption, logs, storage, or retry. */
    suspend fun check(testerCapability: String): Observation = mutex.withLock {
        if (used || !hex.matches(testerCapability)) return@withLock Observation(Status.SESSION_REFUSED)
        used = true
        try {
            // Warm up before obtaining the short-lived backend challenge.
            if (!tokenSource.prepare()) return@withLock Observation(Status.LOCAL_PROVIDER_REFUSED)
            val (challengeStatus, challenge) = post("/internal-integrity/challenge", testerCapability, JSONObject())
            if (challengeStatus != 200 || challenge.optString("status") != "CHALLENGE_READY" ||
                challenge.keys().asSequence().toSet() != setOf("status", "id", "expiresAt"))
                return@withLock Observation(Status.SESSION_REFUSED)
            val id = challenge.opt("id") as? String ?: return@withLock Observation(Status.SESSION_REFUSED)
            if (!hex.matches(id)) return@withLock Observation(Status.SESSION_REFUSED)
            val token = tokenSource.requestToken(internalAppRequestHash(id))
                ?: return@withLock Observation(Status.LOCAL_PROVIDER_REFUSED)
            if (token.length !in 1..32768 || token.any { it !in '!'..'~' })
                return@withLock Observation(Status.LOCAL_PROVIDER_REFUSED)
            val (status, body) = post("/internal-integrity/verify", testerCapability,
                JSONObject().put("id", id).put("integrityToken", token))
            when {
                status == 200 && body.optString("status") == "INTERNAL_INTEGRITY_OBSERVED" &&
                    body.opt("productionAdmission") == false && body.opt("commerceEnabled") == false &&
                    body.keys().asSequence().toSet() == setOf("status", "observedCertificateSha256",
                        "productionAdmission", "commerceEnabled") -> {
                    val array = body.optJSONArray("observedCertificateSha256")
                        ?: return@withLock Observation(Status.VERDICT_REFUSED)
                    if (array.length() !in 1..8) return@withLock Observation(Status.VERDICT_REFUSED)
                    val digests = (0 until array.length()).map { array.opt(it) as? String ?: "" }
                    if (digests.any { !hex.matches(it) } || digests.distinct().size != digests.size)
                        Observation(Status.VERDICT_REFUSED)
                    else Observation(Status.OBSERVED, digests)
                }
                status == 502 && body.optString("status") == "PROVIDER_REFUSED" -> {
                    val code = body.opt("httpStatus") as? Int
                    val safeCode = code?.takeIf { it in 100..599 }
                    when (body.optString("stage")) {
                        "TOKEN_MINT" -> Observation(Status.TOKEN_MINT_REFUSED, httpStatus = safeCode)
                        "PLAY_DECODE" -> Observation(Status.PLAY_DECODE_REFUSED, httpStatus = safeCode)
                        else -> Observation(Status.TRANSPORT_REFUSED)
                    }
                }
                status == 422 -> Observation(Status.VERDICT_REFUSED)
                else -> Observation(Status.SESSION_REFUSED)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            Observation(Status.TRANSPORT_REFUSED)
        }
    }

    private suspend fun post(path: String, capability: String, input: JSONObject): Pair<Int, JSONObject> =
        withContext(Dispatchers.IO) {
            require(path == "/internal-integrity/challenge" || path == "/internal-integrity/verify")
            val connection = origin.resolve(path).toURL().openConnection() as HttpsURLConnection
            try {
                connection.instanceFollowRedirects = false
                connection.useCaches = false
                connection.connectTimeout = 10_000
                connection.readTimeout = 35_000
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.setRequestProperty("Authorization", "Bearer $capability")
                connection.setRequestProperty("Content-Type", "application/json")
                connection.setRequestProperty("Accept", "application/json")
                val bytes = input.toString().toByteArray(Charsets.UTF_8)
                require(bytes.size <= 34_000)
                connection.setFixedLengthStreamingMode(bytes.size)
                connection.outputStream.use { it.write(bytes) }
                val status = connection.responseCode
                require(status in setOf(200, 403, 422, 502))
                val stream = if (status == 200) connection.inputStream else connection.errorStream
                val result = requireNotNull(stream).use {
                    val buffer = ByteArray(4096)
                    val output = ByteArrayOutputStream()
                    while (true) {
                        val count = it.read(buffer)
                        if (count == -1) break
                        require(output.size() + count <= 16_384)
                        output.write(buffer, 0, count)
                    }
                    JSONObject(output.toByteArray().decodeToString(throwOnInvalidSequence = true))
                }
                status to result
            } finally { connection.disconnect() }
        }

    private fun internalAppRequestHash(id: String): String {
        val frame = listOf("SyriacPlatform/Occasions/InternalAppIntegrity/v1", "org.syriacplatform", "3", id)
            .joinToString("\n")
        return MessageDigest.getInstance("SHA-256").digest(frame.toByteArray(Charsets.US_ASCII))
            .joinToString("") { "%02x".format(it.toInt() and 255) }
    }
}
