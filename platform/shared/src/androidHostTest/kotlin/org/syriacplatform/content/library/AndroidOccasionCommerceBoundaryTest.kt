package org.syriacplatform.content.library

import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertNull

class AndroidOccasionCommerceBoundaryTest {
    @Test
    fun offlineReaderIntegrationAndOriginalFixtureNeverAcceptNetworkOrProductionHosts() {
        for (app in listOf(OCCASION_COMMERCE_OFFLINE_APP, OCCASION_COMMERCE_READER_TEST_APP)) {
            assertEquals(true, permitsOfflineCommerceHost(app, true, false, false))
            assertEquals(false, permitsOfflineCommerceHost(app, false, false, false))
            assertEquals(false, permitsOfflineCommerceHost(app, true, true, false))
            assertEquals(false, permitsOfflineCommerceHost(app, true, false, true))
        }
        for (app in listOf("org.syriacplatform", "org.syriacplatform.shhimo", OCCASION_COMMERCE_NETWORK_TEST_APP,
            "org.syriacplatform.commerce.fixture", "org.syriacplatform.r2sandbox")) {
            assertEquals(false, permitsOfflineCommerceHost(app, true, false, false))
        }
        println("READER INTEGRATION OFFLINE HOST BOUNDARY OK")
    }

    @Test
    fun productionPublisherEnvelopeRejectsWrongKeysAndAmbiguousWire() {
        val id = AndroidProductionOccasionCatalog.KEY_ID
        val key = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
        val payload = Json.encodeToString(RemoteOccasionCatalog.serializer(),
            RemoteOccasionCatalog(1, DistributionChannel.PRODUCTION, 1, emptyList())).encodeToByteArray()
        val signature = Signature.getInstance("SHA256withECDSA").run {
            initSign(key.private)
            update(remoteCatalogSigningInput(DistributionChannel.PRODUCTION, id, payload))
            sign()
        }
        val raw = """{"keyId":"$id","payloadHex":"${entitlementBytesHex(payload)}","signatureHex":"${entitlementBytesHex(signature)}"}"""
        val envelope = AndroidProductionOccasionCatalog.decodeEnvelope((raw + "\n").encodeToByteArray())
        assertEquals(id, envelope.keyId)
        // The structure and signature from this synthetic signer are valid,
        // but they must not be accepted by the fixed production publisher pin.
        assertFails { AndroidProductionOccasionCatalog.authenticate(listOf(envelope), 1L) }
        assertFails { AndroidProductionOccasionCatalog.authenticate(emptyList(), 1L) }
        assertFails { AndroidProductionOccasionCatalog.decodeEnvelope(raw.replace(id, "sandbox").encodeToByteArray()) }
        assertFails { AndroidProductionOccasionCatalog.decodeEnvelope(
            (raw.dropLast(1) + ""","keyId":"$id"}""").encodeToByteArray()) }
        println("PRODUCTION PUBLISHER PIN / FOREIGN SIGNATURE AND AMBIGUOUS ENVELOPE REFUSED")
    }

    @Test
    fun challengeAndDecisionRequireExactShapeAndNeverAcceptUnsignedStatus() {
        val challenge = "a".repeat(64)
        fun challengeBody(expires: String) = """{"challenge":"$challenge","expiresAt":$expires}""".encodeToByteArray()
        assertEquals(challenge, parseCommerceChallenge(challengeBody("1120"), 1000))
        for (bad in listOf("1000", "1151", "\"1120\"", "1120.0")) {
            assertNull(parseCommerceChallenge(challengeBody(bad), 1000))
        }
        assertNull(parseCommerceChallenge("""{"challenge":"$challenge","expiresAt":1120,"extra":1}""".encodeToByteArray(), 1000))
        assertNull(parseCommerceChallenge("""{"challenge":"$challenge","expiresAt":1120,"expiresAt":1121}""".encodeToByteArray(), 1000))
        val sig = "a1".repeat(8)
        val signed = """{"status":"SIGNED_DECISION","signedDecision":{"keyId":"test","payload":"ab","signature":"$sig"}}"""
        assertEquals("ab", parseCommerceDecision(signed.encodeToByteArray())?.payload)
        assertNull(parseCommerceDecision(signed.replace("SIGNED_DECISION", "CONFIRMED_OWNED").encodeToByteArray()))
        assertNull(parseCommerceDecision(signed.replace("\"ab\"", "\"zz\"").encodeToByteArray()))
        assertNull(parseCommerceDecision("""{"status":"NO_DECISION","signedDecision":null}""".encodeToByteArray()))
        assertNull(parseCommerceDecision("""{"status":"CONFIRMED_OWNED","signedDecision":null}""".encodeToByteArray()))
    }

    @Test
    fun signedHistorySurvivesOmissionButRejectsRemapRollbackTamperAndTruncation() {
        val channel = DistributionChannel.SANDBOX
        val key = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
        val verifier = AndroidCatalogSignatureVerifier(mapOf("test" to key.public.encoded))
        val policy = OccasionCatalogHistory(channel, verifier, 1, 1)
        val entry = RemoteOccasionEntry(
            revision = OccasionPackageRevision("org.syriacplatform.sandbox.occasion.370", 370, "sha256:" + "a".repeat(64)),
            entitlementId = "test-370", title = "ܡܥܕܥܕܢܐ", displayOrder = 370, releaseNumber = 1,
            artifact = RemoteOccasionArtifact(OccasionArchiveFormat.ZIP, "sha256:" + "b".repeat(64), 1024, 2048),
            compatibility = RemoteOccasionCompatibility("1", "1.0.0"),
            accessType = OccasionAccessType.PAID, availability = RemoteOccasionAvailability.AVAILABLE, androidProductId = "test_370"
        )
        fun envelope(sequence: Long, entries: List<RemoteOccasionEntry>): OccasionCatalogEnvelope {
            val payload = Json.encodeToString(RemoteOccasionCatalog.serializer(),
                RemoteOccasionCatalog(1, channel, sequence, entries)).encodeToByteArray()
            val signature = Signature.getInstance("SHA256withECDSA").run {
                initSign(key.private)
                update(remoteCatalogSigningInput(channel, "test", payload))
                sign()
            }
            return OccasionCatalogEnvelope("test", payload, signature)
        }
        val first = envelope(1, listOf(entry))
        val second = envelope(2, emptyList())
        val history = policy.append(policy.append(emptyList(), first), second)
        val encoded = encodeOccasionHistory(history)
        val reopened = decodeOccasionHistory(encoded)
        val session = AuthenticatedCatalogSession(channel)
        policy.authenticate(reopened).forEach { session.accept(it) }
        assertEquals(entry, session.retainedIdentity(entry.revision))
        assertEquals(2, policy.append(reopened, second).size)
        assertFails { policy.append(reopened, first) }
        assertFails { policy.append(reopened, envelope(3, listOf(entry.copy(androidProductId = "other")))) }
        assertFails { OccasionCatalogHistory(channel, verifier, 1, 2).authenticate(listOf(first)) }
        assertFails { decodeOccasionHistory(encoded.copyOf(encoded.size - 1)) }
        assertFails { decodeOccasionHistory(encoded + byteArrayOf(0)) }
        val tampered = OccasionCatalogEnvelope(first.keyId, first.payload().also { it[0] = 0 }, first.signature())
        assertFails { policy.authenticate(listOf(tampered)) }
    }
}
