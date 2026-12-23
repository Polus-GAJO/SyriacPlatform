package org.syriacplatform.content.library

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails

class PaidOccasionDownloadGrantTest {
    private val channel = DistributionChannel.SANDBOX
    private val revision = OccasionPackageRevision("org.syriacplatform.occasion.370", 370, "sha256:" + "1".repeat(64))
    private val target = RemoteOccasionDownloadTarget(channel, 1, revision, "occasion-370", 1, "sha256:" + "3".repeat(64))
    private val fingerprint = "sha256:" + "a".repeat(64)
    private val nonce = "d".repeat(64)
    private val host = "a".repeat(32) + ".r2.cloudflarestorage.com"
    private val bucket = "unit-test-private"
    private val issued = 1798010000L

    @Test
    fun proofWireMatchesIndependentServerFields() {
        val binding = OccasionPurchaseBinding(CommerceStoreProduct(channel, CommerceStore.GOOGLE_PLAY,
            "org.syriacplatform.commerce.fixture", "test_occasion_370", StorePurchaseKind.NON_CONSUMABLE),
            revision.packageId, revision.occasionId, target.entitlementId)
        val scope = PaidOccasionInstallationScope(binding, fingerprint)
        val challenge = "b".repeat(64)
        val hash = "c".repeat(64)
        val expected = listOf("SyriacPlatform/Occasions/DownloadRequest/v1", "SANDBOX", "GOOGLE_PLAY",
            "org.syriacplatform.commerce.fixture", "test_occasion_370", "NON_CONSUMABLE",
            revision.packageId, "370", "occasion-370", fingerprint,
            "SANDBOX", "1", revision.packageId, "370", revision.contentVersion, "occasion-370",
            "1", target.archiveSha256, challenge, nonce, hash).joinToString("\n")
        assertEquals(expected, paidDownloadProofInput(scope, target, challenge, nonce, hash).decodeToString())
        assertFails { paidDownloadProofInput(scope, target.copy(entitlementId = "other"), challenge, nonce, hash) }
        assertFails { paidDownloadProofInput(scope, target.copy(channel = DistributionChannel.PRODUCTION), challenge, nonce, hash) }
    }

    @Test
    fun grantMustMatchExactTargetInstallationNoncePathAndExpiration() {
        val url = "https://$host/$bucket/occasion-370-${"3".repeat(64)}.zip?" +
            "X-Amz-Algorithm=AWS4-HMAC-SHA256&X-Amz-Credential=${"b".repeat(32)}%2F20261223%2Fauto%2Fs3%2Faws4_request" +
            "&X-Amz-Date=20261223T071320Z&X-Amz-Expires=120&X-Amz-SignedHeaders=host&X-Amz-Signature=${"e".repeat(64)}"
        fun response(t: RemoteOccasionDownloadTarget = target, key: String = fingerprint,
                     requestNonce: String = nonce, link: String = url, status: String = "DOWNLOAD_GRANTED") =
            buildJsonObject {
                put("status", status)
                put("grant", buildJsonObject {
                    put("schemaVersion", 1)
                    put("target", paidDownloadTargetJson(t))
                    put("installationKeyFingerprint", key)
                    put("requestNonce", requestNonce)
                    put("url", link)
                    put("expiresAt", "2026-12-23T07:15:20.000Z")
                    put("expiresInSeconds", 120)
                })
            }.toString().encodeToByteArray()
        fun verify(body: ByteArray, now: Long = issued) =
            verifiedPaidDownloadUrl(body, target, fingerprint, nonce, host, bucket, now)
        assertEquals(url, verify(response()))
        assertFails { verify(response(), issued + 120) }
        assertFails { verify(response(), issued - 31) }
        for (bad in listOf(response(t = target.copy(releaseNumber = 2)),
            response(key = "sha256:" + "0".repeat(64)), response(requestNonce = "0".repeat(64)),
            response(link = url.replace(host, "elsewhere.example")),
            response(link = url.replace("occasion-370", "occasion-379")),
            response(link = url + "&unexpected=true"), response(status = "DOWNLOAD_REFUSED"))) {
            assertFails { verify(bad) }
        }
    }
}
