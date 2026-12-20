package org.syriacplatform.content.library

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

internal const val MAX_SANDBOX_GRANT_RESPONSE_BYTES = 8192
internal const val MAX_SANDBOX_GRANT_REQUEST_BYTES = 2048
private const val GRANT_TTL_SECONDS = 300
private val operatorTokenPattern = Regex("[0-9a-f]{64}")
private val r2HostPattern = Regex("[0-9a-f]{32}\\.r2\\.cloudflarestorage\\.com")
private val sigV4Query = Regex(
    "X-Amz-Algorithm=AWS4-HMAC-SHA256&X-Amz-Credential=[0-9a-f]{32}%2F([0-9]{8})%2Fauto%2Fs3%2Faws4_request" +
        "&X-Amz-Date=([0-9]{8}T[0-9]{6}Z)&X-Amz-Expires=300&X-Amz-SignedHeaders=host&X-Amz-Signature=[0-9a-f]{64}"
)
private val expiryPattern = Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}\\.000Z")

internal fun isSandboxOperatorToken(value: String): Boolean = operatorTokenPattern.matches(value)

private fun grantTargetJson(target: RemoteOccasionDownloadTarget): JsonObject = buildJsonObject {
    put("channel", target.channel.name)
    put("catalogSequence", target.catalogSequence)
    put("revision", buildJsonObject {
        put("packageId", target.revision.packageId)
        put("occasionId", target.revision.occasionId)
        put("contentVersion", target.revision.contentVersion)
    })
    put("entitlementId", target.entitlementId)
    put("releaseNumber", target.releaseNumber)
    put("archiveSha256", target.archiveSha256)
}

/**
 * Shared schema-1 broker contract. Only a coordinator-selected authenticated
 * SANDBOX target belongs here; this is not purchase authorization. The caller
 * supplies a native HTTPS POST adapter pinned to the intended broker.
 * Neither credentials nor returned URL are persisted or included in errors.
 */
internal class SandboxWorkerGrantClient(
    private val expectedR2Host: String,
    private val nowEpochSeconds: () -> Long,
    private val post: suspend (body: ByteArray, operatorToken: String) -> ByteArray
) {
    init { require(r2HostPattern.matches(expectedR2Host)) { "Invalid sandbox R2 host." } }

    suspend fun request(target: RemoteOccasionDownloadTarget, operatorToken: String): String {
        try {
            require(isSandboxOperatorToken(operatorToken))
            require(target.channel == DistributionChannel.SANDBOX && target.catalogSequence > 0 &&
                target.revision.occasionId > 0 && target.releaseNumber > 0 &&
                isTraceableRevision(target.revision.contentVersion) && isTraceableRevision(target.archiveSha256))
            val expectedTarget = grantTargetJson(target)
            val body = buildJsonObject {
                put("schemaVersion", 1)
                put("target", expectedTarget)
            }.toString().encodeToByteArray()
            require(body.size in 1..MAX_SANDBOX_GRANT_REQUEST_BYTES)
            val response = post(body, operatorToken)
            return verifiedUrl(response, target, expectedTarget)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // JSON/URI/transport exceptions may include bearer material.
            throw IllegalArgumentException("Sandbox Worker grant refused or invalid.")
        }
    }

    @OptIn(ExperimentalTime::class)
    private fun verifiedUrl(
        bytes: ByteArray, target: RemoteOccasionDownloadTarget, expectedTarget: JsonObject
    ): String {
        require(bytes.size in 1..MAX_SANDBOX_GRANT_RESPONSE_BYTES)
        val text = bytes.decodeToString(throwOnInvalidSequence = true)
        StrictCatalogJson(text).validate()
        val root = Json.parseToJsonElement(text) as? JsonObject ?: error("Invalid grant object.")
        require(root.keys == setOf("schemaVersion", "target", "url", "expiresAt", "expiresInSeconds") &&
            root["schemaVersion"] == JsonPrimitive(1) && root["target"] == expectedTarget &&
            root["expiresInSeconds"] == JsonPrimitive(GRANT_TTL_SECONDS))
        fun readString(key: String): String {
            val value = root[key] as? JsonPrimitive ?: error("Invalid grant string.")
            require(value.isString)
            return value.content
        }
        val expiry = readString("expiresAt")
        require(expiryPattern.matches(expiry))
        val url = readString("url")
        require(url.length in 1..4096 && url.all { it.code in 33..126 })
        val base = "https://$expectedR2Host/syriacplatform-sandbox/occasion-" +
            target.revision.occasionId + "-" + target.archiveSha256.removePrefix("sha256:") + ".zip?"
        require(url.startsWith(base))
        // The whole remaining query must match exactly. No extra parameters,
        // fragments, duplicate keys, alternate host or arbitrary object path.
        val match = requireNotNull(sigV4Query.matchEntire(url.substring(base.length)))
        val day = match.groupValues[1]
        val stamp = match.groupValues[2]
        require(stamp.startsWith(day))
        val issuedIso = stamp.substring(0, 4) + "-" + stamp.substring(4, 6) + "-" +
            stamp.substring(6, 8) + "T" + stamp.substring(9, 11) + ":" +
            stamp.substring(11, 13) + ":" + stamp.substring(13, 15) + "Z"
        val issued = Instant.parse(issuedIso).epochSeconds
        val expires = Instant.parse(expiry).epochSeconds
        val now = nowEpochSeconds()
        // Small future skew tolerance, but never accept an already expired URL.
        require(expires == issued + GRANT_TTL_SECONDS && issued <= now + 30 && expires > now)
        return url
    }
}
