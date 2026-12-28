package org.syriacplatform.content.library

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.Comparator
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class FreeOccasionDownloadGrantTest {
    private val appId = "org.syriacplatform.sandbox.commerce"
    private val channel = DistributionChannel.SANDBOX
    private val host = "a".repeat(32) + ".r2.cloudflarestorage.com"
    private val bucket = "syriacplatform-sandbox"
    private val nonce = "d".repeat(64)
    private val challengeHex = "e".repeat(64)
    private val issued = 1798010000L
    private val crypto = AndroidOccasionInstallationProofCrypto
    private val installation = keyPair()
    private val signer = signerFor(installation)
    private val fingerprint = crypto.publicKeyFingerprint(installation.public.encoded)
    private val content = "Synthetic test content".encodeToByteArray()
    private val archive = ByteArrayOutputStream().let { bytes ->
        ZipOutputStream(bytes, Charsets.UTF_8).use { zip ->
            zip.putNextEntry(ZipEntry("content/fixture.txt"))
            zip.write(content)
            zip.closeEntry()
        }
        bytes.toByteArray()
    }

    private fun keyPair() = KeyPairGenerator.getInstance("EC").apply {
        initialize(ECGenParameterSpec("secp256r1"))
    }.generateKeyPair()

    private fun sign(key: KeyPair, bytes: ByteArray): ByteArray = Signature.getInstance("SHA256withECDSA").run {
        initSign(key.private)
        update(bytes)
        sign()
    }

    private fun signerFor(key: KeyPair) = object : OccasionInstallationKeySigner {
        override fun publicKeySpki(): ByteArray = key.public.encoded
        override fun signInstallationProof(message: ByteArray): ByteArray = sign(key, message)
    }

    private fun hash(bytes: ByteArray) = "sha256:" + entitlementBytesHex(MessageDigest.getInstance("SHA-256").digest(bytes))

    private fun selection(access: OccasionAccessType = OccasionAccessType.FREE,
                          distribution: DistributionChannel = channel): RemoteOccasionArchiveSelection {
        val entry = RemoteOccasionEntry(
            OccasionPackageRevision(if (distribution == DistributionChannel.PRODUCTION)
                "org.syriacplatform.occasion370" else "org.syriacplatform.sandbox.occasion990101",
                if (distribution == DistributionChannel.PRODUCTION) 370 else 990101, "sha256:" + "a".repeat(64)),
            if (distribution == DistributionChannel.PRODUCTION) "occasion-370" else "synthetic-990101", "Synthetic free fixture", 1, 1,
            RemoteOccasionArtifact(OccasionArchiveFormat.ZIP, hash(archive), archive.size.toLong(), content.size.toLong()),
            RemoteOccasionCompatibility("1", "1.0"), access, RemoteOccasionAvailability.AVAILABLE,
            androidProductId = if (access == OccasionAccessType.PAID) "synthetic_paid" else null
        )
        val catalog = RemoteOccasionCatalog(1, distribution, 1, listOf(entry))
        val publisher = keyPair()
        val keyId = "fixture-publisher"
        val payload = Json.encodeToString(RemoteOccasionCatalog.serializer(), catalog).encodeToByteArray()
        val signed = sign(publisher, remoteCatalogSigningInput(distribution, keyId, payload))
        val verifier = AndroidCatalogSignatureVerifier(mapOf(keyId to publisher.public.encoded))
        val session = AuthenticatedCatalogSession(distribution)
        session.accept(AuthenticatedRemoteCatalog.authenticate(distribution, keyId, payload, signed, verifier))
        return RemoteOccasionArchiveSelection.select(session, requireNotNull(catalog.downloadTarget(entry.revision)))
    }

    private fun url(target: RemoteOccasionDownloadTarget): String = urlForBucket(target,
        if (target.channel == DistributionChannel.PRODUCTION) OCCASION_PRODUCTION_ARCHIVE_BUCKET else bucket)

    private fun urlForBucket(target: RemoteOccasionDownloadTarget, archiveBucket: String): String =
        "https://$host/$archiveBucket/occasion-${target.revision.occasionId}-${target.archiveSha256.removePrefix("sha256:")}.zip?" +
            "X-Amz-Algorithm=AWS4-HMAC-SHA256&X-Amz-Credential=${"b".repeat(32)}%2F20261223%2Fauto%2Fs3%2Faws4_request" +
            "&X-Amz-Date=20261223T071320Z&X-Amz-Expires=120&X-Amz-SignedHeaders=host&X-Amz-Signature=${"f".repeat(64)}"

    private fun response(target: RemoteOccasionDownloadTarget, status: String = "FREE_DOWNLOAD_GRANTED",
                         key: String = fingerprint, responseNonce: String = nonce, link: String = url(target)) =
        buildJsonObject {
            put("status", status)
            put("grant", buildJsonObject {
                put("schemaVersion", 1)
                put("target", paidDownloadTargetJson(target))
                put("installationKeyFingerprint", key)
                put("requestNonce", responseNonce)
                put("url", link)
                put("expiresAt", "2026-12-23T07:15:20.000Z")
                put("expiresInSeconds", 120)
            })
        }.toString().encodeToByteArray()

    private inner class MockEndpoint(val selected: RemoteOccasionArchiveSelection) : FreeOccasionDownloadEndpoint {
        var issueCalls = 0
        var submitCalls = 0
        var answer: ByteArray? = response(selected.target)
        var challengeAnswer: String? = challengeHex
        var cancelled = false
        private fun parsed(body: ByteArray) = Json.parseToJsonElement(body.decodeToString()) as JsonObject
        private fun fields(obj: JsonObject) {
            assertEquals(paidDownloadTargetJson(selected.target), obj["target"])
            assertEquals(JsonPrimitive(entitlementBytesHex(installation.public.encoded)), obj["publicKeySpki"])
            assertEquals(JsonPrimitive(nonce), obj["requestNonce"])
        }
        override suspend fun challenge(body: ByteArray): String? {
            issueCalls++
            if (cancelled) throw CancellationException("test cancelled")
            val obj = parsed(body)
            assertEquals(setOf("target", "publicKeySpki", "requestNonce"), obj.keys)
            fields(obj)
            return challengeAnswer
        }
        override suspend fun submit(body: ByteArray): ByteArray? {
            submitCalls++
            val obj = parsed(body)
            assertEquals(setOf("target", "publicKeySpki", "requestNonce", "challenge", "signature"), obj.keys)
            fields(obj)
            assertEquals(JsonPrimitive(challengeHex), obj["challenge"])
            val proof = (obj["signature"] as JsonPrimitive).content.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
            // Independently reconstruct server field order; no paid scope/token.
            val t = selected.target
            val frame = listOf("SyriacPlatform/Occasions/FreeDownloadRequest/v1",
                if (t.channel == DistributionChannel.PRODUCTION) "org.syriacplatform" else appId, fingerprint,
                t.channel.name, "1", t.revision.packageId, t.revision.occasionId.toString(), t.revision.contentVersion,
                t.entitlementId, "1", t.archiveSha256, challengeHex, nonce).joinToString("\n").encodeToByteArray()
            assertTrue(crypto.verify(installation.public.encoded, frame, proof))
            return answer
        }
    }

    private fun client(endpoint: FreeOccasionDownloadEndpoint, key: OccasionInstallationKeySigner? = signer,
                       clock: Long = issued, application: String = appId, targetBucket: String = bucket,
                       distribution: DistributionChannel = channel) =
        FreeOccasionDownloadGrantClient(application, fingerprint, { key }, crypto, { nonce },
            endpoint, host, targetBucket, { clock }, distribution)

    @Test
    fun canonicalFrameAndSafeIntegerBoundsMatchServer() {
        val target = RemoteOccasionDownloadTarget(channel, 1,
            OccasionPackageRevision("org.syriacplatform.sandbox.occasion990101", 990101, "sha256:" + "a".repeat(64)),
            "synthetic-990101", 1, "sha256:" + "b".repeat(64))
        val fixedFingerprint = "sha256:" + "c".repeat(64)
        val expected = listOf("SyriacPlatform/Occasions/FreeDownloadRequest/v1", appId, fixedFingerprint,
            "SANDBOX", "1", target.revision.packageId, "990101", target.revision.contentVersion,
            target.entitlementId, "1", target.archiveSha256, challengeHex, nonce).joinToString("\n")
        assertEquals(expected, freeDownloadProofInput(appId, target, fixedFingerprint, challengeHex, nonce).decodeToString())
        assertEquals("sha256:e5c4c6a325beac107fec96a1477c6805ce67275d5d410e58a03e2a545d6e8bee", hash(expected.encodeToByteArray()))
        assertFails { freeDownloadProofInput(appId, target.copy(catalogSequence = 9007199254740992L), fixedFingerprint, challengeHex, nonce) }
        assertFails { freeDownloadProofInput(appId, target.copy(channel = DistributionChannel.PRODUCTION), fixedFingerprint, challengeHex, nonce) }
        assertFails { freeDownloadProofInput("org.syriacplatform", target, fixedFingerprint, challengeHex, nonce) }
        assertFails { freeDownloadProofInput(appId, target, fixedFingerprint, "X", nonce) }
    }

    @Test
    fun productionFrameAndExactBucketRequireExplicitChannelWithoutActivatingRuntime() = runTest {
        val prod = DistributionChannel.PRODUCTION
        val target = RemoteOccasionDownloadTarget(prod, 1,
            OccasionPackageRevision("org.syriacplatform.occasion370", 370, "sha256:" + "a".repeat(64)),
            "occasion-370", 1, "sha256:" + "b".repeat(64))
        val fp = "sha256:" + "c".repeat(64)
        assertEquals("sha256:3176ebef6200f1f1834fd8b6f98ff90fee0aec1823bb6916347590a66084baa7",
            hash(freeDownloadProofInput("org.syriacplatform", target, fp, challengeHex, nonce)))
        assertFails { freeDownloadProofInput(appId, target, fp, challengeHex, nonce) }

        // Synthetic publisher and synthetic endpoint only; not production
        // catalog trust, account/device admission or an actual R2 transfer.
        val selected = selection(distribution = prod)
        val endpoint = MockEndpoint(selected)
        val production = client(endpoint, application = OCCASION_PRODUCTION_FREE_APP,
            targetBucket = OCCASION_PRODUCTION_ARCHIVE_BUCKET, distribution = prod)
        assertFails { client(endpoint).request(selected) }
        assertFails { client(endpoint, application = OCCASION_PRODUCTION_FREE_APP,
            targetBucket = bucket, distribution = prod) }
        assertFails { client(endpoint, application = appId,
            targetBucket = OCCASION_PRODUCTION_ARCHIVE_BUCKET, distribution = prod) }
        assertFails { production.request(selection()) }
        assertFails { production.request(selection(OccasionAccessType.PAID, prod)) }
        assertEquals(0, endpoint.issueCalls)
        assertEquals(url(selected.target), production.request(selected))
        endpoint.answer = response(selected.target, link = urlForBucket(selected.target, bucket))
        assertFails { production.request(selected) }
        endpoint.answer = response(selected.target, status = "DOWNLOAD_GRANTED")
        assertFails { production.request(selected) }
    }

    @Test
    fun exactProofAndGrantStageOnlyVerifiedPrivateBytes() = runTest {
        val selected = selection()
        assertEquals(OccasionAccessType.FREE, selected.accessType)
        val endpoint = MockEndpoint(selected)
        val root = Files.createTempDirectory("free-archive-proof-")
        try {
            val transfer = root.resolve("transfer")
            val privateRoot = root.resolve("private")
            val stager = RemoteOccasionArchiveStager(transfer, DirectoryOccasionSnapshotStorage(privateRoot))
            val acquirer = FreeOccasionArchiveAcquirer(client(endpoint)) { exact, link ->
                assertEquals(selected.target, exact.target)
                assertEquals(url(selected.target), link)
                // Transport in this test is local synthetic bytes only; never fetch the dummy URL.
                stager.stage(exact) { ByteArrayInputStream(archive) }
            }
            val staged = acquirer.stage(selected)
            assertContentEquals(content, staged.readBytesOrNull("content/fixture.txt"))
            assertEquals(1, endpoint.issueCalls)
            assertEquals(1, endpoint.submitCalls)
            Files.list(transfer).use { assertEquals(0L, it.count()) }
            assertTrue(Files.isDirectory(privateRoot.resolve("staging").resolve(staged.rootToken)))
        } finally {
            Files.walk(root).use { stream -> stream.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) } }
        }
    }

    @Test
    fun refusalNeverStagesAndDoesNotFallBackToOldOrPaidPath() = runTest {
        val selected = selection()
        val endpoint = MockEndpoint(selected)
        var stageCalls = 0
        val acquired = FreeOccasionArchiveAcquirer(client(endpoint)) { _, _ ->
            stageCalls++
            error("Refused grants must not stage")
        }
        endpoint.answer = null
        assertFails { acquired.stage(selected) }
        endpoint.answer = response(selected.target, status = "DOWNLOAD_GRANTED")
        assertFails { acquired.stage(selected) }
        endpoint.answer = response(selected.target, link = url(selected.target).replace(host, "elsewhere.example"))
        assertFails { acquired.stage(selected) }
        endpoint.answer = response(selected.target, responseNonce = "0".repeat(64))
        assertFails { acquired.stage(selected) }
        endpoint.answer = response(selected.target, key = "sha256:" + "0".repeat(64))
        assertFails { acquired.stage(selected) }
        endpoint.answer = response(selected.target.copy(releaseNumber = 2))
        assertFails { acquired.stage(selected) }
        endpoint.answer = response(selected.target)
        assertFails { client(endpoint, clock = issued + 120).request(selected) }
        endpoint.challengeAnswer = null
        val before = endpoint.submitCalls
        assertFails { acquired.stage(selected) }
        assertEquals(before, endpoint.submitCalls)
        assertEquals(0, stageCalls)
    }

    @Test
    fun paidOrMissingOrReplacedKeyRefusedBeforeNetworkAndCancellationPropagates() = runTest {
        val selected = selection()
        val endpoint = MockEndpoint(selected)
        assertFails { client(endpoint).request(selection(OccasionAccessType.PAID)) }
        assertFails { client(endpoint, key = null).request(selected) }
        assertFails { client(endpoint, key = signerFor(keyPair())).request(selected) }
        assertFails { client(endpoint, application = "org.syriacplatform") }
        assertFails { client(endpoint, targetBucket = "real-production-bucket") }
        assertEquals(0, endpoint.issueCalls)
        endpoint.cancelled = true
        assertFailsWith<CancellationException> { client(endpoint).request(selected) }
        assertEquals(0, endpoint.submitCalls)
    }
}
