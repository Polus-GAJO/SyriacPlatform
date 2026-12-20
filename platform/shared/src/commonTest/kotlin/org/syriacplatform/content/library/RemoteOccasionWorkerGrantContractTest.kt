package org.syriacplatform.content.library

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

class RemoteOccasionWorkerGrantContractTest {
    private val hash = "a".repeat(64)
    private val host = "0".repeat(32) + ".r2.cloudflarestorage.com"
    private val token = "d".repeat(64)
    private val target = RemoteOccasionDownloadTarget(
        DistributionChannel.SANDBOX, 2,
        OccasionPackageRevision("org.syriacplatform.preview.occasion370", 370, "sha256:" + "b".repeat(64)),
        "sandbox-preview-370", 1, "sha256:$hash"
    )
    private val targetJson = """{"channel":"SANDBOX","catalogSequence":2,"revision":{"packageId":"org.syriacplatform.preview.occasion370","occasionId":370,"contentVersion":"sha256:${"b".repeat(64)}"},"entitlementId":"sandbox-preview-370","releaseNumber":1,"archiveSha256":"sha256:$hash"}"""
    private val url = "https://$host/syriacplatform-sandbox/occasion-370-$hash.zip?X-Amz-Algorithm=AWS4-HMAC-SHA256&X-Amz-Credential=${"1".repeat(32)}%2F20261220%2Fauto%2Fs3%2Faws4_request" +
        "&X-Amz-Date=20261220T120000Z&X-Amz-Expires=300&X-Amz-SignedHeaders=host&X-Amz-Signature=${"c".repeat(64)}"
    private val expiry = "2026-12-20T12:05:00.000Z"
    private val now = 1797768000L
    private val response = """{"schemaVersion":1,"target":$targetJson,"url":"$url","expiresAt":"$expiry","expiresInSeconds":300}"""

    @Test
    fun exactRequestAndAuthorizedResponse() = runTest {
        var calls = 0
        val client = SandboxWorkerGrantClient(host, { now }) { body, bearer ->
            calls++
            assertEquals(token, bearer)
            assertEquals(Json.parseToJsonElement("""{"schemaVersion":1,"target":$targetJson}"""),
                Json.parseToJsonElement(body.decodeToString()))
            response.encodeToByteArray()
        }
        assertEquals(url, client.request(target, token))
        assertEquals(url, client.request(target, token))
        assertEquals(2, calls)
        println("R2 WORKER EXACT REQUEST / FRESH GRANT CONTRACT OK")
    }

    @Test
    fun refuseInvalidRequestBeforeTransport() = runTest {
        var called = false
        val client = SandboxWorkerGrantClient(host, { now }) { _, _ ->
            called = true
            response.encodeToByteArray()
        }
        assertFailsWith<IllegalArgumentException> { client.request(target, "") }
        assertFailsWith<IllegalArgumentException> { client.request(target, token.uppercase()) }
        assertFailsWith<IllegalArgumentException> { client.request(target.copy(channel = DistributionChannel.PRODUCTION), token) }
        assertFailsWith<IllegalArgumentException> { client.request(target.copy(catalogSequence = 0), token) }
        assertFalse(called)
        println("R2 WORKER INVALID OPERATOR / PRODUCTION REQUEST REFUSED LOCALLY")
    }

    @Test
    fun refuseAmbiguousWrongTargetAndUnsafeGrant() = runTest {
        val invalid = listOf(
            response.replace("\"schemaVersion\":1", "\"schemaVersion\":2"),
            response.replace("\"schemaVersion\":1", "\"schemaVersion\":1,\"schemaVersion\":1"),
            response.replace("\"schemaVersion\":1", "\"schemaVersion\":1,\"extra\":true"),
            response.replace("\"catalogSequence\":2", "\"catalogSequence\":1"),
            response.replace("\"occasionId\":370", "\"occasionId\":379"),
            response.replace("\"releaseNumber\":1", "\"releaseNumber\":2"),
            response.replace("sandbox-preview-370", "sandbox-preview-other"),
            response.replace(host, "1".repeat(32) + ".r2.cloudflarestorage.com"),
            response.replace("https://", "http://"),
            response.replace("/syriacplatform-sandbox/", "/other/"),
            response.replace("occasion-370-", "occasion-379-"),
            response.replace("X-Amz-Expires=300", "X-Amz-Expires=600"),
            response.replace("\"expiresInSeconds\":300", "\"expiresInSeconds\":600"),
            response.replace("20261220T120000Z", "20261221T120000Z"),
            response.replace(expiry, "2026-12-20T12:06:00.000Z"),
            response.replace(url, "$url&extra=1"),
            response.replace(url, "$url#fragment"),
            response.replace(url, url.dropLast(1)),
            response + "{}"
        ).map { it.encodeToByteArray() } + listOf(
            byteArrayOf(0xC0.toByte(), 0x80.toByte()),
            ByteArray(MAX_SANDBOX_GRANT_RESPONSE_BYTES + 1) { 32 }
        )
        for (bytes in invalid) {
            val client = SandboxWorkerGrantClient(host, { now }) { _, _ -> bytes }
            assertFailsWith<IllegalArgumentException> { client.request(target, token) }
        }
        for (clock in listOf(now + 300, now - 31)) {
            val client = SandboxWorkerGrantClient(host, { clock }) { _, _ -> response.encodeToByteArray() }
            assertFailsWith<IllegalArgumentException> { client.request(target, token) }
        }
        println("R2 WORKER AMBIGUOUS / WRONG TARGET / URL / TTL / CLOCK / BOUNDS REJECTED")
    }

    @Test
    fun sanitizeTransportFailureAndPreserveCancellation() = runTest {
        val failed = SandboxWorkerGrantClient(host, { now }) { _, _ -> error("$token $url") }
        val error = assertFailsWith<IllegalArgumentException> { failed.request(target, token) }
        assertEquals("Sandbox Worker grant refused or invalid.", error.message)
        assertEquals(null, error.cause)
        val cancelled = SandboxWorkerGrantClient(host, { now }) { _, _ -> throw CancellationException("cancelled") }
        assertFailsWith<CancellationException> { cancelled.request(target, token) }
        println("R2 WORKER SAFE FAILURE / CANCELLATION OK")
    }
}
