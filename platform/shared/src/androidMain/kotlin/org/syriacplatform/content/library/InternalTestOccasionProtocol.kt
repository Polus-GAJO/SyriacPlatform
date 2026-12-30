package org.syriacplatform.content.library

import java.security.MessageDigest
import java.time.Instant
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * V7 candidate wire contract for the single real-app licence test.
 * The catalog is genuine PRODUCTION metadata; these signatures are NOT
 * production entitlements. Never translate a test proof into a production
 * ScopedPaidOccasionDecision or use a production receipt verifier for it.
 */
internal const val INTERNAL_TEST_KEY_ID = "occasion-internal-test-entitlement-v1"
internal const val INTERNAL_TEST_PRODUCT = "occasion_379"
internal const val INTERNAL_TEST_OPTION = "occasion-379-buy"
internal const val INTERNAL_TEST_PACKAGE = "org.syriacplatform.occasion379"
internal const val INTERNAL_TEST_ARCHIVE_SHA = "sha256:193d3a20b0682e60268aabacb799f5cabfc4206bcc85c613ade2542ec5f7bd9b"
internal const val INTERNAL_TEST_R2_HOST = "fd9f2e4fe4c195f9cd5d08340037b5e0.r2.cloudflarestorage.com"
internal const val INTERNAL_TEST_R2_BUCKET = "syriacplatform-occasions-production"
private const val BASE = "SyriacPlatform/Occasions/"
private const val PRODUCTION_RECEIPT_PIN = "sha256:f70adb3d0e7def5e0be86f980ba9fe4b03c525da96b9b4c495aef528777dd3cd"
private const val PUBLISHER_PIN = "sha256:65a269838b6e7f301fe95284387d9386a564678911382325369746bf51338dbc"
private const val MAX_SEQUENCE = 9007199254740991L
private const val MAX_TIME = 253402300799000L
private const val MAX_CLOCK_SKEW_MS = 5_000L
private val hex64 = Regex("[a-f0-9]{64}")
private val fingerprintFormat = Regex("sha256:[a-f0-9]{64}")

internal fun internalTestSha(bytes: ByteArray): String =
    entitlementBytesHex(MessageDigest.getInstance("SHA-256").digest(bytes))
internal fun internalTestFingerprint(value: String): Boolean = fingerprintFormat.matches(value)
internal fun internalTestNonce(value: String): Boolean = hex64.matches(value)
internal fun internalTestToken(value: String): Boolean =
    value.length in 1..4096 && value.all { it in '!'..'~' } &&
        value !in setOf(".", "..") && !value.startsWith("GPA.")

private fun identity(fp: String): List<String> {
    require(internalTestFingerprint(fp))
    return listOf("INTERNAL_TEST_ONLY", "org.syriacplatform", INTERNAL_TEST_PRODUCT,
        INTERNAL_TEST_OPTION, INTERNAL_TEST_PACKAGE, "379", "occasion-379", "CH", fp)
}

/** Stable, deliberately distinct from productionCheckoutCorrelation. */
internal fun internalTestCheckoutCorrelation(fp: String): String =
    internalTestSha((listOf(BASE + "InternalTestCheckout/v1") + identity(fp).drop(1))
        .joinToString("\n").encodeToByteArray())

internal fun isInternalTestTarget(target: RemoteOccasionDownloadTarget): Boolean =
    target.channel == DistributionChannel.PRODUCTION && target.catalogSequence == 1L &&
        target.revision.packageId == INTERNAL_TEST_PACKAGE && target.revision.occasionId == 379L &&
        fingerprintFormat.matches(target.revision.contentVersion) &&
        target.entitlementId == "occasion-379" && target.releaseNumber == 1L &&
        target.archiveSha256 == INTERNAL_TEST_ARCHIVE_SHA

internal fun isInternalTestScope(scope: PaidOccasionInstallationScope): Boolean {
    val b = scope.binding
    return b.product.channel == DistributionChannel.PRODUCTION && b.product.store == CommerceStore.GOOGLE_PLAY &&
        b.product.storeAppId == "org.syriacplatform" && b.product.productId == INTERNAL_TEST_PRODUCT &&
        b.product.kind == StorePurchaseKind.NON_CONSUMABLE && b.packageId == INTERNAL_TEST_PACKAGE &&
        b.occasionId == 379L && b.entitlementId == "occasion-379" && internalTestFingerprint(scope.installationKeyFingerprint)
}
private fun targetParts(target: RemoteOccasionDownloadTarget): List<String> {
    require(isInternalTestTarget(target))
    return listOf(target.channel.name, target.catalogSequence.toString(), target.revision.packageId,
        target.revision.occasionId.toString(), target.revision.contentVersion, target.entitlementId,
        target.releaseNumber.toString(), target.archiveSha256)
}
internal enum class InternalTestPurchaseOperation { CLAIM, RECHECK }
internal enum class InternalTestDeliveryOperation { CHECKOUT_READY, DOWNLOAD }

internal fun internalTestPurchaseInput(fp: String, operation: InternalTestPurchaseOperation, nonce: String,
                                       tokenHash: String, challenge: String? = null): ByteArray {
    require(internalTestNonce(nonce) && internalTestNonce(tokenHash) &&
        (challenge == null || internalTestNonce(challenge)))
    val domain = BASE + (if (challenge == null) "InternalTestPurchaseIssue/v1" else "InternalTestPurchaseRequest/v1")
    return (listOf(domain) + identity(fp) + listOf(operation.name, nonce, tokenHash) + listOfNotNull(challenge))
        .joinToString("\n").encodeToByteArray()
}
internal fun internalTestDeliveryInput(fp: String, operation: InternalTestDeliveryOperation,
                                       target: RemoteOccasionDownloadTarget, nonce: String,
                                       tokenHash: String, challenge: String? = null): ByteArray {
    require(internalTestNonce(nonce) && internalTestNonce(tokenHash) &&
        (tokenHash == "0".repeat(64)) == (operation == InternalTestDeliveryOperation.CHECKOUT_READY) &&
        (challenge == null || internalTestNonce(challenge)))
    val domain = BASE + (if (challenge == null) "InternalTestDeliveryIssue/v1" else "InternalTestDeliveryRequest/v1")
    return (listOf(domain) + identity(fp) + listOf(operation.name) + targetParts(target) +
        listOf(nonce, tokenHash) + listOfNotNull(challenge)).joinToString("\n").encodeToByteArray()
}

internal fun internalTestJson(bytes: ByteArray): JsonObject {
    require(bytes.size in 1..8192)
    val text = bytes.decodeToString(throwOnInvalidSequence = true)
    StrictCatalogJson(text).validate()
    return Json.parseToJsonElement(text) as? JsonObject ?: error("Invalid test response.")
}
internal fun JsonObject.testString(name: String): String =
    (this[name] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: error("Invalid test response.")
internal fun JsonObject.testObject(name: String): JsonObject =
    this[name] as? JsonObject ?: error("Invalid test response.")
internal fun JsonObject.testLong(name: String): Long =
    (this[name] as? JsonPrimitive)?.takeUnless { it.isString }?.content?.let(::testPositiveLong)
        ?: error("Invalid test response.")
private fun testPositiveLong(s: String): Long {
    require(Regex("[1-9][0-9]{0,15}").matches(s))
    return s.toLong().also { require(it <= MAX_SEQUENCE) }
}
private fun testTime(s: String): Long = testPositiveLong(s).also { require(it <= MAX_TIME) }

internal fun parseInternalTestChallenge(bytes: ByteArray, now: Long): String {
    val obj = internalTestJson(bytes)
    require(obj.keys == setOf("challenge", "expiresAtMs"))
    val nonce = obj.testString("challenge")
    val expiry = obj.testLong("expiresAtMs")
    require(internalTestNonce(nonce) && now in 1L..MAX_TIME && expiry > now &&
        expiry <= MAX_TIME && expiry - now <= 120_000L + MAX_CLOCK_SKEW_MS)
    return nonce
}
private fun testHex(s: String, min: Int, max: Int): ByteArray {
    require(s.length in min * 2..max * 2 && s.length % 2 == 0 &&
        s.all { it in '0'..'9' || it in 'a'..'f' })
    return ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
}
internal enum class InternalTestVerdict { TEST_OWNED, TEST_DENIED }

/** No public production right conversion. Only a verifier can decode a wire
 * record; every cached read repeats the signature and possession check. */
internal class InternalTestDecision internal constructor(
    val sourceId: String, val sequence: Long, val verdict: InternalTestVerdict,
    val requestNonce: String, val issuedAtMs: Long, val expiresAtMs: Long,
    val proof: JsonObject
)
internal class InternalTestVerifiedGrant internal constructor(val url: String, val expiresAtMs: Long)

/** Public key and lease must be independently pinned by the future reviewed
 * real-app test config, never supplied by a network response. No default pin. */
internal class InternalTestProofVerifier(
    val fingerprint: String,
    publicKeySpki: ByteArray,
    expectedKeyFingerprint: String,
    val leaseExpiresAtMs: Long,
    private val crypto: OccasionInstallationProofCrypto = AndroidOccasionInstallationProofCrypto
) {
    private val pin = publicKeySpki.copyOf()
    init {
        require(internalTestFingerprint(fingerprint) && internalTestFingerprint(expectedKeyFingerprint) &&
            expectedKeyFingerprint !in setOf(PRODUCTION_RECEIPT_PIN, PUBLISHER_PIN, fingerprint) &&
            crypto.publicKeyFingerprint(pin) == expectedKeyFingerprint && leaseExpiresAtMs in 1L..MAX_TIME)
    }
    private fun verify(domain: String, proof: JsonObject): List<String> {
        require(proof.keys == setOf("keyId", "payload", "signature") && proof.testString("keyId") == INTERNAL_TEST_KEY_ID)
        val payload = testHex(proof.testString("payload"), 1, 2048)
        require(payload.all { it.toInt() == 10 || it.toInt() in 33..126 })
        val signature = testHex(proof.testString("signature"), 8, 80)
        val message = (BASE + domain + "\n" + INTERNAL_TEST_KEY_ID + "\n").encodeToByteArray() + payload
        require(crypto.verify(pin, message, signature))
        val fields = payload.decodeToString(throwOnInvalidSequence = true).split('\n')
        require(fields.take(10) == listOf("1") + identity(fingerprint))
        return fields
    }
    private fun times(issued: String, expiry: String, now: Long, maxLifetime: Long): Pair<Long, Long> {
        val i = testTime(issued); val e = testTime(expiry)
        require(now in 1L..MAX_TIME && i <= now + MAX_CLOCK_SKEW_MS && e > now && i < e &&
            e <= leaseExpiresAtMs && e - i <= maxLifetime)
        return i to e
    }

    /** Expired statements may be authenticated only for anti-rollback
     * comparison; they never authorize offline reading or any download. */
    fun decision(proof: JsonObject, expectedNonce: String?, now: Long,
                 allowExpiredForOrdering: Boolean = false): InternalTestDecision {
        val fields = verify("InternalTestEntitlementDecision/v1", proof)
        require(fields.size == 16 && internalTestNonce(fields[10]) && internalTestNonce(fields[13]) &&
            (expectedNonce == null || fields[13] == expectedNonce))
        val sequence = testPositiveLong(fields[11])
        val verdict = InternalTestVerdict.valueOf(fields[12])
        val issued = testTime(fields[14]); val expiry = testTime(fields[15])
        require(now in 1L..MAX_TIME && issued <= now + MAX_CLOCK_SKEW_MS && expiry == leaseExpiresAtMs &&
            expiry > issued && expiry - issued <= 86_400_000L && (allowExpiredForOrdering || now < expiry))
        return InternalTestDecision(fields[10], sequence, verdict, fields[13], issued, expiry, proof)
    }

    fun readiness(response: JsonObject, target: RemoteOccasionDownloadTarget, nonce: String, now: Long): Long {
        require(response.keys == setOf("status", "testReady") && response.testString("status") == "TEST_CHECKOUT_READY")
        val fields = verify("InternalTestCheckoutReady/v1", response.testObject("testReady"))
        require(fields.size == 21 && fields.subList(10, 18) == targetParts(target) &&
            internalTestNonce(nonce) && fields[18] == nonce)
        return times(fields[19], fields[20], now, 30_000L).second
    }

    fun download(response: JsonObject, target: RemoteOccasionDownloadTarget, nonce: String,
                 accepted: InternalTestDecision, now: Long): InternalTestVerifiedGrant {
        val decision = decision(accepted.proof, accepted.requestNonce, now)
        require(decision.verdict == InternalTestVerdict.TEST_OWNED)
        require(response.keys == setOf("status", "testGrant") && response.testString("status") == "TEST_DOWNLOAD_GRANTED")
        val grant = response.testObject("testGrant")
        require(grant.keys == setOf("target", "url", "expiresAtMs", "proof") &&
            grant["target"] == paidDownloadTargetJson(target))
        val fields = verify("InternalTestDownloadGrant/v1", grant.testObject("proof"))
        val url = grant.testString("url")
        require(fields.size == 24 && fields.subList(10, 18) == targetParts(target) &&
            fields[18] == decision.sourceId && testPositiveLong(fields[19]) == decision.sequence &&
            internalTestNonce(nonce) && fields[20] == nonce && fields[21] == internalTestSha(url.encodeToByteArray()))
        val (_, expiry) = times(fields[22], fields[23], now, 120_000L)
        require(expiry == grant.testLong("expiresAtMs"))
        checkExactUrl(url, expiry, now)
        return InternalTestVerifiedGrant(url, expiry)
    }

    private fun checkExactUrl(url: String, expiry: Long, now: Long) {
        require(url.length in 1..4096 && url.all { it in '!'..'~' })
        val prefix = "https://$INTERNAL_TEST_R2_HOST/$INTERNAL_TEST_R2_BUCKET/occasion-379-${INTERNAL_TEST_ARCHIVE_SHA.removePrefix("sha256:")}.zip?"
        require(url.startsWith(prefix))
        val query = Regex("X-Amz-Algorithm=AWS4-HMAC-SHA256&X-Amz-Credential=[0-9a-f]{32}%2F([0-9]{8})%2Fauto%2Fs3%2Faws4_request" +
            "&X-Amz-Date=([0-9]{8}T[0-9]{6}Z)&X-Amz-Expires=120&X-Amz-SignedHeaders=host&X-Amz-Signature=[0-9a-f]{64}")
        val match = requireNotNull(query.matchEntire(url.substring(prefix.length)))
        val stamp = match.groupValues[2]
        require(stamp.startsWith(match.groupValues[1]))
        val iso = stamp.substring(0, 4) + "-" + stamp.substring(4, 6) + "-" + stamp.substring(6, 8) +
            "T" + stamp.substring(9, 11) + ":" + stamp.substring(11, 13) + ":" + stamp.substring(13, 15) + "Z"
        val since = Instant.parse(iso).toEpochMilli()
        require(since > 0 && since <= now && expiry == since + 120_000L)
    }
}
