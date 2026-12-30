package org.syriacplatform.content.library

import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Cross-language public fixtures generated from the server wire functions
 * with an ephemeral synthetic signing key. No private key or real proof. */
class InternalTestOccasionProtocolTest {
    private val fp = "sha256:" + "a".repeat(64)
    private val nonce = "c".repeat(64)
    private val challenge = "d".repeat(64)
    private val tokenHash = internalTestSha("synthetic-token".encodeToByteArray())
    private val now = 1798690000000L
    private val lease = now + 600000L
    private val target = RemoteOccasionDownloadTarget(DistributionChannel.PRODUCTION, 1L,
        OccasionPackageRevision(INTERNAL_TEST_PACKAGE, 379L, "sha256:" + "b".repeat(64)),
        "occasion-379", 1L, INTERNAL_TEST_ARCHIVE_SHA)
    private val scope = PaidOccasionInstallationScope(OccasionPurchaseBinding(CommerceStoreProduct(
        DistributionChannel.PRODUCTION, CommerceStore.GOOGLE_PLAY, "org.syriacplatform", INTERNAL_TEST_PRODUCT,
        StorePurchaseKind.NON_CONSUMABLE), INTERNAL_TEST_PACKAGE, 379L, "occasion-379"), fp)
    private fun hex(s: String) = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    private fun obj(s: String) = internalTestJson(s.encodeToByteArray())
    private val verifier get() = InternalTestProofVerifier(fp, hex(KEY_SPKI), KEY_PIN, lease)

    @Test
    fun wireHashesAgreeWithServer() {
        assertEquals(CORRELATION, internalTestCheckoutCorrelation(fp))
        assertFalse(CORRELATION == productionCheckoutCorrelation(scope))
        assertEquals(PURCHASE_ISSUE_SHA, internalTestSha(internalTestPurchaseInput(fp, InternalTestPurchaseOperation.RECHECK, nonce, tokenHash)))
        assertEquals(PURCHASE_REQUEST_SHA, internalTestSha(internalTestPurchaseInput(fp, InternalTestPurchaseOperation.RECHECK, nonce, tokenHash, challenge)))
        assertEquals(CHECKOUT_ISSUE_SHA, internalTestSha(internalTestDeliveryInput(fp, InternalTestDeliveryOperation.CHECKOUT_READY, target, nonce, "0".repeat(64))))
        assertEquals(CHECKOUT_REQUEST_SHA, internalTestSha(internalTestDeliveryInput(fp, InternalTestDeliveryOperation.CHECKOUT_READY, target, nonce, "0".repeat(64), challenge)))
        assertEquals(DOWNLOAD_ISSUE_SHA, internalTestSha(internalTestDeliveryInput(fp, InternalTestDeliveryOperation.DOWNLOAD, target, nonce, tokenHash)))
        assertEquals(DOWNLOAD_REQUEST_SHA, internalTestSha(internalTestDeliveryInput(fp, InternalTestDeliveryOperation.DOWNLOAD, target, nonce, tokenHash, challenge)))
        assertFails { internalTestDeliveryInput(fp, InternalTestDeliveryOperation.DOWNLOAD, target.copy(catalogSequence = 2L), nonce, tokenHash) }
        assertFails { internalTestDeliveryInput(fp, InternalTestDeliveryOperation.CHECKOUT_READY, target, nonce, tokenHash) }
    }

    @Test
    fun signedDecisionReadinessAndGrantAreExactAndExpire() {
        val owned = verifier.decision(obj(OWNED), nonce, now)
        val denied = verifier.decision(obj(DENIED), nonce, now)
        assertEquals(InternalTestVerdict.TEST_OWNED, owned.verdict)
        assertEquals(InternalTestVerdict.TEST_DENIED, denied.verdict)
        assertEquals(1L, owned.sequence)
        assertEquals(2L, denied.sequence)
        val old = InternalTestFloor(owned.sequence, owned.verdict, owned.sourceId)
        val newer = InternalTestFloor(denied.sequence, denied.verdict, denied.sourceId)
        assertTrue(old.permits(newer))
        assertFalse(newer.permits(old))
        assertFalse(newer.permits(newer.copy(sourceId = "f".repeat(64))))
        assertFails { verifier.decision(obj(OWNED), challenge, now) }
        assertFails { verifier.decision(obj(OWNED), nonce, lease) }
        assertFails { verifier.decision(JsonObject(obj(OWNED) + ("keyId" to JsonPrimitive("occasion-production-entitlement-v1"))), nonce, now) }
        assertFails { InternalTestProofVerifier(fp, hex(KEY_SPKI), fp, lease) }
        verifier.readiness(obj(READY), target, nonce, now)
        assertFails { verifier.readiness(obj(READY), target, nonce, now + 30000L) }
        assertFails { verifier.readiness(obj(READY), target.copy(releaseNumber = 2L), nonce, now) }
        val grant = verifier.download(obj(GRANT), target, nonce, owned, now)
        assertEquals(now + 120000L, grant.expiresAtMs)
        assertFails { verifier.download(obj(GRANT), target, nonce, denied, now) }
        assertFails { verifier.download(obj(GRANT), target, challenge, owned, now) }
        assertFails { verifier.download(obj(GRANT), target, nonce, owned, grant.expiresAtMs) }
        val response = obj(GRANT)
        val changed = JsonObject(response.testObject("testGrant") + ("url" to JsonPrimitive(grant.url + "x")))
        assertFails { verifier.download(JsonObject(response + ("testGrant" to changed)), target, nonce, owned, now) }
    }

    @Test
    fun checkoutRefusesWrongTargetPriceAndInventoryBeforeReservation() {
        var reserved = false
        val attempts = object : ProductionCheckoutAttemptStore {
            override fun available(scope: PaidOccasionInstallationScope) = !reserved
            override fun reserve(scope: PaidOccasionInstallationScope): Boolean {
                if (reserved) return false
                reserved = true
                return true
            }
            override fun clearAfterEmpty(scope: PaidOccasionInstallationScope) = false
        }
        val price = OccasionCheckoutPrice(INTERNAL_TEST_OPTION, "CHF", 1000000L, "CHF 1.00")
        val metadata = OccasionPurchaseMetadata(scope.binding, true)
        fun invoke(t: RemoteOccasionDownloadTarget, p: OccasionCheckoutPrice, i: GooglePlayOccasionObservation?,
                   launch: (String) -> Unit): OccasionCheckoutLaunchOutcome =
            invokeInternalTestCheckoutOnce(OccasionCommerceCheckoutQuote(t, OccasionCheckoutApproval(scope,p)),
                metadata, RemoteOccasionReadAccess.UNKNOWN, INTERNAL_TEST_OPTION,
                OccasionCheckoutOffer(INTERNAL_TEST_PRODUCT, p, true, true), i, attempts, launch)
        val empty = GooglePlayOccasionObservation.NoMatchingInventory
        assertEquals(OccasionCheckoutLaunchOutcome.REFUSED, invoke(target.copy(catalogSequence = 2L), price, empty) { error("wrong scope") })
        assertEquals(OccasionCheckoutLaunchOutcome.REFUSED, invoke(target, price.copy(micros = 2000000L), empty) { error("wrong price") })
        assertEquals(OccasionCheckoutLaunchOutcome.REFUSED, invoke(target, price, GooglePlayOccasionObservation.Pending) { error("pending") })
        assertFalse(reserved)
        assertEquals(OccasionCheckoutLaunchOutcome.LAUNCH_INVOCATION_RETURNED, invoke(target,price,empty) { assertTrue(reserved); assertEquals(CORRELATION,it) })
        assertEquals(OccasionCheckoutLaunchOutcome.REFUSED, invoke(target, price, empty) { error("duplicate") })
    }

    @Test
    fun strictChallengeAndJsonRefuseExpiredOrDuplicateFields() {
        val c = """{"challenge":"$challenge","expiresAtMs":${now+120000L}}"""
        assertEquals(challenge, parseInternalTestChallenge(c.encodeToByteArray(), now))
        assertFails { parseInternalTestChallenge(c.encodeToByteArray(), now+120000L) }
        assertFails { obj("""{"keyId":"one","keyId":"two"}""") }
    }

    @Test
    fun isolatedStoreRequiresPossessionAndDurableFloorAndCannotRollback() {
        val generator = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }
        val installation = generator.generateKeyPair()
        val authority = generator.generateKeyPair()
        val crypto = AndroidOccasionInstallationProofCrypto
        val actualFp = crypto.publicKeyFingerprint(installation.public.encoded)
        val actualPin = crypto.publicKeyFingerprint(authority.public.encoded)
        fun signature(key: java.security.PrivateKey, message: ByteArray): ByteArray =
            Signature.getInstance("SHA256withECDSA").run { initSign(key); update(message); sign() }
        val signer = object : OccasionInstallationKeySigner {
            override fun publicKeySpki() = installation.public.encoded
            override fun signInstallationProof(message: ByteArray) = signature(installation.private, message)
        }
        val checked = InternalTestProofVerifier(actualFp, authority.public.encoded, actualPin, lease)
        fun proof(sequence: Long, verdict: InternalTestVerdict): InternalTestDecision {
            val payload = listOf("1", "INTERNAL_TEST_ONLY", "org.syriacplatform", INTERNAL_TEST_PRODUCT,
                INTERNAL_TEST_OPTION, INTERNAL_TEST_PACKAGE, "379", "occasion-379", "CH", actualFp,
                "e".repeat(64), sequence.toString(), verdict.name, nonce, now.toString(), lease.toString())
                .joinToString("\n").encodeToByteArray()
            val message = ("SyriacPlatform/Occasions/InternalTestEntitlementDecision/v1\n" +
                INTERNAL_TEST_KEY_ID + "\n").encodeToByteArray() + payload
            val raw = JsonObject(mapOf("keyId" to JsonPrimitive(INTERNAL_TEST_KEY_ID),
                "payload" to JsonPrimitive(entitlementBytesHex(payload)),
                "signature" to JsonPrimitive(entitlementBytesHex(signature(authority.private, message)))))
            return checked.decision(raw, nonce, now)
        }
        var raw: JsonObject? = null
        var floor: InternalTestFloor? = null
        var fail = false
        var pinned = true
        var time = now
        val persistence = object : InternalTestReceiptPersistence {
            override fun read() = raw
            override fun readFloor() = floor
            override fun publishFloor(next: InternalTestFloor) { require(floor?.permits(next) != false); floor = next }
            override fun write(proof: JsonObject) { check(!fail); raw = proof }
        }
        fun open() = InternalTestReceiptStore(checked, persistence, { signer }, { pinned }, { time })
        val owned = proof(1L, InternalTestVerdict.TEST_OWNED)
        val denied = proof(2L, InternalTestVerdict.TEST_DENIED)
        assertEquals(RemoteOccasionReadAccess.UNKNOWN, open().access())
        assertTrue(open().accept(owned))
        assertEquals(RemoteOccasionReadAccess.OWNED, open().access())
        fail = true
        assertFalse(open().accept(denied))
        assertEquals(RemoteOccasionReadAccess.REVALIDATION_REQUIRED, open().access())
        fail = false
        assertFalse(open().accept(owned))
        assertTrue(open().accept(denied))
        assertEquals(RemoteOccasionReadAccess.SUSPENDED, open().access())
        pinned = false
        assertEquals(RemoteOccasionReadAccess.REVALIDATION_REQUIRED, open().access())
        pinned = true
        time = lease
        assertEquals(RemoteOccasionReadAccess.REVALIDATION_REQUIRED, open().access())
    }

    companion object {
        private const val CORRELATION = """3c9d0672b51f88dfac1a50a6409407ab06d14d62aeb8d2531fece7f5a0a3f919"""
        private const val PURCHASE_ISSUE_SHA = """f5caaeee0eef0da040e50fb3da026084e4d92ece100b7f69071b07e97b5962b9"""
        private const val PURCHASE_REQUEST_SHA = """43f67fdcde7c173d512930fb06010749e8c6f7e9a999513ba30dab68883b43a4"""
        private const val CHECKOUT_ISSUE_SHA = """49fe17be82281f5932c1622666d2e21bd775052b188fd1dc230da693428470b1"""
        private const val CHECKOUT_REQUEST_SHA = """f1261f158424de794678f2a557b3a5f911a21bbbcc425098d5f05f934dd04022"""
        private const val DOWNLOAD_ISSUE_SHA = """1c024df268054f5be50e21de1f6205c83113e0f456a64c9881a744fe02892fa4"""
        private const val DOWNLOAD_REQUEST_SHA = """f1089df5ffa3684944888cef52a21d7518b03e9e77d9083ffae977617e1ad844"""
        private const val KEY_SPKI = """3059301306072a8648ce3d020106082a8648ce3d03010703420004618a3d92f2ba9b68cbc91c279cb79ffc8c74437e429f11071e15f7d4e8b307ff18ef6f3325aed0a8f81a70d90d1f2dfb393a801d6c0cbc3c026f4b564fd0b0ca"""
        private const val KEY_PIN = """sha256:48be8dcf8b43f5529e15e396efeb8bfc6f6a986ca59b0a135bbeff20d50ca947"""
        private const val OWNED = """{"keyId":"occasion-internal-test-entitlement-v1","payload":"310a494e5445524e414c5f544553545f4f4e4c590a6f72672e737972696163706c6174666f726d0a6f63636173696f6e5f3337390a6f63636173696f6e2d3337392d6275790a6f72672e737972696163706c6174666f726d2e6f63636173696f6e3337390a3337390a6f63636173696f6e2d3337390a43480a7368613235363a616161616161616161616161616161616161616161616161616161616161616161616161616161616161616161616161616161616161616161616161616161610a656565656565656565656565656565656565656565656565656565656565656565656565656565656565656565656565656565656565656565656565656565650a310a544553545f4f574e45440a636363636363636363636363636363636363636363636363636363636363636363636363636363636363636363636363636363636363636363636363636363630a313739383639303030303030300a31373938363930363030303030","signature":"30450220499fd9cfa6fec7c1f9e83d7c45ef7e8a754059697041f79cd4953f2de1d5b641022100e8b281efb545a0d2af7cc612b8e0971f68c9689bef8ab3381ed982eb302c038f"}"""
        private const val DENIED = """{"keyId":"occasion-internal-test-entitlement-v1","payload":"310a494e5445524e414c5f544553545f4f4e4c590a6f72672e737972696163706c6174666f726d0a6f63636173696f6e5f3337390a6f63636173696f6e2d3337392d6275790a6f72672e737972696163706c6174666f726d2e6f63636173696f6e3337390a3337390a6f63636173696f6e2d3337390a43480a7368613235363a616161616161616161616161616161616161616161616161616161616161616161616161616161616161616161616161616161616161616161616161616161610a656565656565656565656565656565656565656565656565656565656565656565656565656565656565656565656565656565656565656565656565656565650a320a544553545f44454e4945440a636363636363636363636363636363636363636363636363636363636363636363636363636363636363636363636363636363636363636363636363636363630a313739383639303030303030300a31373938363930363030303030","signature":"30440220676d5928bd0ef2ff48fa1234acde5182016845e5c39daf5278aa11be06237b6f02205b4df302796cc7810f277396c6fd0c6874e70e169a2f9e1c31e81c2349b5d185"}"""
        private const val READY = """{"status":"TEST_CHECKOUT_READY","testReady":{"keyId":"occasion-internal-test-entitlement-v1","payload":"310a494e5445524e414c5f544553545f4f4e4c590a6f72672e737972696163706c6174666f726d0a6f63636173696f6e5f3337390a6f63636173696f6e2d3337392d6275790a6f72672e737972696163706c6174666f726d2e6f63636173696f6e3337390a3337390a6f63636173696f6e2d3337390a43480a7368613235363a616161616161616161616161616161616161616161616161616161616161616161616161616161616161616161616161616161616161616161616161616161610a50524f44554354494f4e0a310a6f72672e737972696163706c6174666f726d2e6f63636173696f6e3337390a3337390a7368613235363a626262626262626262626262626262626262626262626262626262626262626262626262626262626262626262626262626262626262626262626262626262620a6f63636173696f6e2d3337390a310a7368613235363a313933643361323062303638326536303236386161626163623739396635636162666334323036626363383563363133616465323534326563356637626439620a636363636363636363636363636363636363636363636363636363636363636363636363636363636363636363636363636363636363636363636363636363630a313739383639303030303030300a31373938363930303330303030","signature":"304402201e72010ebf8e0eb5c6ded7032187cf1134ee1b163f577b9ef851c108f69b96aa02205f7d7ddf8b0bd34c6bfd8865d89ccdf510c0393bd476bd56305347edccf317a9"}}"""
        private const val GRANT = """{"status":"TEST_DOWNLOAD_GRANTED","testGrant":{"target":{"channel":"PRODUCTION","catalogSequence":"1","revision":{"packageId":"org.syriacplatform.occasion379","occasionId":"379","contentVersion":"sha256:bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"},"entitlementId":"occasion-379","releaseNumber":"1","archiveSha256":"sha256:193d3a20b0682e60268aabacb799f5cabfc4206bcc85c613ade2542ec5f7bd9b"},"url":"https://fd9f2e4fe4c195f9cd5d08340037b5e0.r2.cloudflarestorage.com/syriacplatform-occasions-production/occasion-379-193d3a20b0682e60268aabacb799f5cabfc4206bcc85c613ade2542ec5f7bd9b.zip?X-Amz-Algorithm=AWS4-HMAC-SHA256&X-Amz-Credential=00000000000000000000000000000000%2F20261231%2Fauto%2Fs3%2Faws4_request&X-Amz-Date=20261231T040640Z&X-Amz-Expires=120&X-Amz-SignedHeaders=host&X-Amz-Signature=ffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffff","expiresAtMs":1798690120000,"proof":{"keyId":"occasion-internal-test-entitlement-v1","payload":"310a494e5445524e414c5f544553545f4f4e4c590a6f72672e737972696163706c6174666f726d0a6f63636173696f6e5f3337390a6f63636173696f6e2d3337392d6275790a6f72672e737972696163706c6174666f726d2e6f63636173696f6e3337390a3337390a6f63636173696f6e2d3337390a43480a7368613235363a616161616161616161616161616161616161616161616161616161616161616161616161616161616161616161616161616161616161616161616161616161610a50524f44554354494f4e0a310a6f72672e737972696163706c6174666f726d2e6f63636173696f6e3337390a3337390a7368613235363a626262626262626262626262626262626262626262626262626262626262626262626262626262626262626262626262626262626262626262626262626262620a6f63636173696f6e2d3337390a310a7368613235363a313933643361323062303638326536303236386161626163623739396635636162666334323036626363383563363133616465323534326563356637626439620a656565656565656565656565656565656565656565656565656565656565656565656565656565656565656565656565656565656565656565656565656565650a310a636363636363636363636363636363636363636363636363636363636363636363636363636363636363636363636363636363636363636363636363636363630a393133343534633339343233313631356561656563623434626230323265386161646565653630623739336362326234646631613235386630383331636262330a313739383639303030303030300a31373938363930313230303030","signature":"30450221009707e2cd4d9ee91e6368ec6d4c0f17655232269abae96e6e55e6d0c2aafad6cf0220458c7b92f04a512ea64c5d390d00eddea96d127b86eec0654584a53622a76032"}}}"""
    }
}
