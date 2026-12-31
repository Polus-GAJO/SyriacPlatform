package org.syriacplatform.content.library

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/** Shared free/paid target wire fields; decimal strings preserve exact Long values in JS. */
internal fun paidDownloadTargetJson(target: RemoteOccasionDownloadTarget): JsonObject = buildJsonObject {
    put("channel", target.channel.name)
    put("catalogSequence", target.catalogSequence.toString())
    put("revision", buildJsonObject {
        put("packageId", target.revision.packageId)
        put("occasionId", target.revision.occasionId.toString())
        put("contentVersion", target.revision.contentVersion)
    })
    put("entitlementId", target.entitlementId)
    put("releaseNumber", target.releaseNumber.toString())
    put("archiveSha256", target.archiveSha256)
}

internal fun paidDownloadProofInput(
    scope: PaidOccasionInstallationScope, target: RemoteOccasionDownloadTarget,
    challenge: String, requestNonce: String, tokenHash: String
): ByteArray {
    val binding = scope.binding
    val product = binding.product
    require(product.store == CommerceStore.GOOGLE_PLAY && product.channel == target.channel &&
        binding.packageId == target.revision.packageId && binding.occasionId == target.revision.occasionId &&
        binding.entitlementId == target.entitlementId && target.catalogSequence > 0 &&
        target.releaseNumber > 0 && isTraceableRevision(target.revision.contentVersion) &&
        isTraceableRevision(target.archiveSha256))
    require(listOf(challenge, requestNonce, tokenHash).all { Regex("[a-f0-9]{64}").matches(it) })
    return listOf("SyriacPlatform/Occasions/DownloadRequest/v1", product.channel.name,
        product.store.name, product.storeAppId, product.productId, product.kind.name,
        binding.packageId, binding.occasionId.toString(), binding.entitlementId, scope.installationKeyFingerprint,
        target.channel.name, target.catalogSequence.toString(), target.revision.packageId,
        target.revision.occasionId.toString(), target.revision.contentVersion, target.entitlementId,
        target.releaseNumber.toString(), target.archiveSha256, challenge, requestNonce, tokenHash)
        .joinToString("\n").encodeToByteArray()
}

/** Only a pinned authority HTTPS adapter may implement this port. No token on
 * challenge issuance; no persistence/logging of either request or response.
 * Bounds, strict TLS, no redirects, and no retry of a consumed request required.
 */
internal interface PaidOccasionDownloadEndpoint {
    suspend fun challenge(body: ByteArray): String?
    suspend fun submit(body: ByteArray): ByteArray?
}

/** Returns only an exact short-lived HTTPS GET capability, never local rights.
 * Stage immediately with the exact archive stager. A new attempt needs a fresh
 * challenge and fresh provider read. The bearer URL is not a permanent asset URL.
 */
internal class PaidOccasionDownloadGrantClient(
    private val openExistingKey: () -> OccasionInstallationKeySigner?,
    private val crypto: OccasionInstallationProofCrypto,
    private val sha256: (ByteArray) -> ByteArray,
    private val requestNonce: () -> String,
    private val endpoint: PaidOccasionDownloadEndpoint,
    private val channel: DistributionChannel,
    private val expectedR2Host: String,
    private val expectedBucket: String,
    private val nowEpochSeconds: () -> Long
) {
    init {
        require(Regex("[a-f0-9]{32}\\.r2\\.cloudflarestorage\\.com").matches(expectedR2Host))
        require(Regex("[a-z0-9][a-z0-9-]{1,61}[a-z0-9]").matches(expectedBucket))
    }

    suspend fun request(selection: RemoteOccasionArchiveSelection, scope: PaidOccasionInstallationScope,
                        candidate: GooglePlayOccasionVerificationCandidate): String {
        try {
            val target = selection.target
            require(target.channel == channel && candidate.requestedScope == scope)
            val signer = requireNotNull(openExistingKey())
            val publicKey = signer.publicKeySpki().copyOf()
            require(publicKey.size == 91 && crypto.publicKeyFingerprint(publicKey) == scope.installationKeyFingerprint)
            val spki = entitlementBytesHex(publicKey)
            val token = candidate.token.forAuthorityTransport()
            val hash = sha256(token.encodeToByteArray())
            require(hash.size == 32)
            val tokenHash = entitlementBytesHex(hash)
            val nonce = requestNonce()
            // Validate all scope and target fields before making an outbound request.
            paidDownloadProofInput(scope, target, "0".repeat(64), nonce, tokenHash)
            val targetJson = paidDownloadTargetJson(target)
            val issue = buildJsonObject {
                put("target", targetJson)
                put("publicKeySpki", spki)
                put("requestNonce", nonce)
                put("tokenHash", tokenHash)
            }.toString().encodeToByteArray()
            val challenge = requireNotNull(endpoint.challenge(issue))
            val message = paidDownloadProofInput(scope, target, challenge, nonce, tokenHash)
            val signature = signer.signInstallationProof(message.copyOf()).copyOf()
            require(signature.size in 8..80 && crypto.verify(publicKey, message, signature))
            val submitted = buildJsonObject {
                put("target", targetJson)
                put("publicKeySpki", spki)
                put("requestNonce", nonce)
                put("challenge", challenge)
                put("token", token)
                put("signature", entitlementBytesHex(signature))
            }.toString().encodeToByteArray()
            return verifiedPaidDownloadUrl(requireNotNull(endpoint.submit(submitted)), target,
                scope.installationKeyFingerprint, nonce, expectedR2Host, expectedBucket, nowEpochSeconds())
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            throw IllegalArgumentException("Paid archive grant refused or invalid.")
        }
    }
}

/** TLS-authenticated response, not signed entitlement evidence. Reject unknown
 * fields, mismatched target/device/nonce, alternate hosts/paths and expiry.
 */
internal fun verifiedPaidDownloadUrl(
    bytes: ByteArray, target: RemoteOccasionDownloadTarget, fingerprint: String, nonce: String,
    host: String, bucket: String, now: Long
): String = verifiedExactDownloadUrl(bytes, target, fingerprint, nonce, host, bucket, now, "DOWNLOAD_GRANTED")

/** Same exact R2 response shape, but distinctly authorized by the free endpoint.
 * A paid status is never accepted here, or vice versa. */
internal fun verifiedFreeDownloadUrl(
    bytes: ByteArray, target: RemoteOccasionDownloadTarget, fingerprint: String, nonce: String,
    host: String, bucket: String, now: Long
): String {
    requireFreeArchiveBucket(target.channel, bucket)
    return verifiedExactDownloadUrl(bytes, target, fingerprint, nonce, host, bucket, now, "FREE_DOWNLOAD_GRANTED")
}

@OptIn(ExperimentalTime::class)
private fun verifiedExactDownloadUrl(
    bytes: ByteArray, target: RemoteOccasionDownloadTarget, fingerprint: String, nonce: String,
    host: String, bucket: String, now: Long, expectedStatus: String
): String {
    require(bytes.size in 1..8192)
    require(now in 1L..(Long.MAX_VALUE - 150))
    val text = bytes.decodeToString(throwOnInvalidSequence = true)
    StrictCatalogJson(text).validate()
    val root = Json.parseToJsonElement(text) as? JsonObject ?: error("Invalid grant.")
    require(root.keys == setOf("status", "grant") && root["status"] == JsonPrimitive(expectedStatus))
    val grant = root["grant"] as? JsonObject ?: error("Invalid grant.")
    require(grant.keys == setOf("schemaVersion", "target", "installationKeyFingerprint", "requestNonce",
        "url", "expiresAt", "expiresInSeconds") && grant["schemaVersion"] == JsonPrimitive(1) &&
        grant["target"] == paidDownloadTargetJson(target) &&
        grant["installationKeyFingerprint"] == JsonPrimitive(fingerprint) &&
        grant["requestNonce"] == JsonPrimitive(nonce) && grant["expiresInSeconds"] == JsonPrimitive(120))
    fun string(name: String): String {
        val value = grant[name] as? JsonPrimitive ?: error("Invalid grant.")
        require(value.isString)
        return value.content
    }
    val url = string("url")
    require(url.length in 1..4096 && url.all { it.code in 33..126 })
    val base = "https://$host/$bucket/occasion-${target.revision.occasionId}-${target.archiveSha256.removePrefix("sha256:")}.zip?"
    require(url.startsWith(base))
    val query = Regex("X-Amz-Algorithm=AWS4-HMAC-SHA256&X-Amz-Credential=[0-9a-f]{32}%2F([0-9]{8})%2Fauto%2Fs3%2Faws4_request" +
        "&X-Amz-Date=([0-9]{8}T[0-9]{6}Z)&X-Amz-Expires=120&X-Amz-SignedHeaders=host&X-Amz-Signature=[0-9a-f]{64}")
    val match = requireNotNull(query.matchEntire(url.substring(base.length)))
    val stamp = match.groupValues[2]
    require(stamp.startsWith(match.groupValues[1]))
    val issued = Instant.parse(stamp.substring(0, 4) + "-" + stamp.substring(4, 6) + "-" +
        stamp.substring(6, 8) + "T" + stamp.substring(9, 11) + ":" + stamp.substring(11, 13) + ":" +
        stamp.substring(13, 15) + "Z").epochSeconds
    val expiry = string("expiresAt")
    require(Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}\\.000Z").matches(expiry))
    val expires = Instant.parse(expiry).epochSeconds
    require(expires == issued + 120 && issued <= now + 30 && expires > now)
    return url
}

/** Native composition port: query the exact store candidate, obtain a new
 * grant, and immediately pass it to the existing exact archive stager.
 * The native downloader must use HTTPS GET, no redirects, no URL logging,
 * and enforce artifact bytes/ZIP/hash limits. No fallback to free staging.
 */
internal fun interface RemoteOccasionPaidArchiveStage {
    suspend fun stage(selection: RemoteOccasionArchiveSelection, scope: PaidOccasionInstallationScope): StagedOccasionSnapshot
}

internal class PaidOccasionArchiveAcquirer(
    private val grantClient: PaidOccasionDownloadGrantClient,
    private val candidateFor: suspend (PaidOccasionInstallationScope) -> GooglePlayOccasionVerificationCandidate?,
    private val stageExact: suspend (RemoteOccasionArchiveSelection, String) -> StagedOccasionSnapshot
) : RemoteOccasionPaidArchiveStage {
    override suspend fun stage(selection: RemoteOccasionArchiveSelection,
                               scope: PaidOccasionInstallationScope): StagedOccasionSnapshot {
        val candidate = requireNotNull(candidateFor(scope))
        val url = grantClient.request(selection, scope, candidate)
        return stageExact(selection, url)
    }
}
