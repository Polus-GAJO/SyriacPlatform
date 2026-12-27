package org.syriacplatform.content.library

import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull

class OccasionEntitlementCoordinatorTest {
    @Test
    fun protectedKeyTransportSignsExactChallengeAndTokenHashBeforeAuthorityAcceptance() = runTest {
        val f = Fixture()
        val nonce = "b".repeat(64)
        val challenge = "a".repeat(64)
        val token = requireNotNull(GooglePlayOccasionPurchaseToken.parse("opaque-test-token"))
        fun sha(bytes: ByteArray) = java.security.MessageDigest.getInstance("SHA-256").digest(bytes)
        val hash = entitlementBytesHex(sha("opaque-test-token".encodeToByteArray()))
        var calls = 0
        val endpoint = object : OccasionAuthorityChallengeTransport {
            override suspend fun challenge(request: OccasionAuthorityChallengeRequest): String {
                calls++
                assertEquals("370", request.occasionId)
                assertEquals(entitlementBytesHex(f.installed.public.encoded), request.publicKeySpki)
                assertEquals("CLAIM", request.operation)
                assertEquals(nonce, request.requestNonce)
                assertEquals(hash, request.tokenHash)
                return challenge
            }
            override suspend fun submit(request: OccasionAuthoritySignedRequest): OccasionAuthorityWireDecision {
                calls++
                assertEquals("opaque-test-token", request.token)
                assertEquals(challenge, request.challenge)
                val expected = listOf("SyriacPlatform/Occasions/PurchaseRequest/v1", "SANDBOX",
                    "GOOGLE_PLAY", "org.syriacplatform.commerce.fixture", "fixture_occasion_370",
                    "NON_CONSUMABLE", "org.syriacplatform.sandbox.occasion.370", "370", "fixture-right-370",
                    f.scope.installationKeyFingerprint, "CLAIM", challenge, nonce, hash)
                    .joinToString("\n").encodeToByteArray()
                val signature = request.signature.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
                assertEquals(true, crypto.verify(f.installed.public.encoded, expected, signature))
                val (payload, signed) = f.response(nonce)
                return OccasionAuthorityWireDecision("authority-a", entitlementBytesHex(payload), entitlementBytesHex(signed))
            }
        }
        val transport = SignedOccasionAuthorityTransport({
            object : OccasionInstallationKeySigner {
                override fun publicKeySpki() = f.installed.public.encoded
                override fun signInstallationProof(message: ByteArray) = sign(f.installed, message)
            }
        }, crypto, ::sha, endpoint)
        val request = OccasionAuthorityPurchaseRequest(f.scope, OccasionAuthorityOperation.CLAIM, token, nonce)
        assertNotNull(transport.reconcile(request))
        assertEquals(2, calls)
        assertFailsWith<IllegalArgumentException> {
            transport.reconcile(OccasionAuthorityPurchaseRequest(
                f.scope.copy(installationKeyFingerprint = "sha256:" + "0".repeat(64)),
                OccasionAuthorityOperation.CLAIM, token, nonce))
        }
        assertEquals(2, calls)
    }

    @Test
    fun authorityTransportOnlyAcceptsFreshHexSignedScopeAndDoesNotCreateRightsFromNoDecision() = runTest {
        val f = Fixture()
        val owner = f.owner()
        val candidate = GooglePlayOccasionVerificationCandidate(f.scope,
            requireNotNull(GooglePlayOccasionPurchaseToken.parse("opaque-test-token")), false)
        var seq = 1L
        var mode = "valid"
        var previous: OccasionAuthorityWireDecision? = null
        var calls = 0
        val adapter = OccasionAuthorityReconciliation(owner, OccasionAuthorityTransport { request ->
            calls++
            assertEquals(f.scope, request.scope)
            assertEquals("opaque-test-token", request.token.forAuthorityTransport())
            if (mode == "missing") null
            else if (mode == "replay") previous
            else {
                val (payload, signature) = f.response(request.requestNonce, seq, denied = mode == "denied")
                OccasionAuthorityWireDecision("authority-a", entitlementBytesHex(payload),
                    if (mode == "malformed") "z" else entitlementBytesHex(signature)).also { previous = it }
            }
        })
        mode = "missing"
        assertEquals(OccasionAuthorityOutcome.NO_DECISION, adapter.reconcile(candidate, OccasionAuthorityOperation.CLAIM))
        assertEquals(expect(StoredOccasionRightStatus.UNKNOWN), owner.evaluateInstalled(f.revision))
        mode = "valid"
        assertEquals(OccasionAuthorityOutcome.ACCEPTED, adapter.reconcile(candidate, OccasionAuthorityOperation.CLAIM))
        assertEquals(expect(StoredOccasionRightStatus.OWNED, true), owner.evaluateInstalled(f.revision))
        mode = "replay"
        assertEquals(OccasionAuthorityOutcome.REFUSED, adapter.reconcile(candidate, OccasionAuthorityOperation.RECHECK))
        mode = "malformed"
        assertEquals(OccasionAuthorityOutcome.REFUSED, adapter.reconcile(candidate, OccasionAuthorityOperation.RECHECK))
        mode = "missing"
        assertEquals(OccasionAuthorityOutcome.NO_DECISION, adapter.reconcile(candidate, OccasionAuthorityOperation.RECHECK))
        assertEquals(expect(StoredOccasionRightStatus.OWNED, true), owner.evaluateInstalled(f.revision))
        val other = GooglePlayOccasionVerificationCandidate(
            f.scope.copy(binding = f.scope.binding.copy(entitlementId = "different")),
            candidate.token, true)
        assertEquals(OccasionAuthorityOutcome.REFUSED, adapter.reconcile(other, OccasionAuthorityOperation.RECHECK))
        assertEquals(5, calls)
        seq = 2
        mode = "denied"
        assertEquals(OccasionAuthorityOutcome.ACCEPTED, adapter.reconcile(candidate, OccasionAuthorityOperation.RECHECK))
        assertEquals(expect(StoredOccasionRightStatus.SUSPENDED), owner.evaluateInstalled(f.revision))
        println("OCCASION AUTHORITY RESPONSE BRIDGE / EXACT SCOPE / REPLAY / DENIAL OK")
    }

    @Test
    fun sandboxRestoreUsesDistinctSignedAndIntegrityFramesAndDurableDecision() = runTest {
        val f = Fixture()
        val restored = f.scope.copy(binding = f.scope.binding.copy(product =
            f.scope.binding.product.copy(storeAppId = "org.syriacplatform.sandbox.commerce")))
        val challenge = "a".repeat(64)
        fun sha(bytes: ByteArray) = java.security.MessageDigest.getInstance("SHA-256").digest(bytes)
        fun digest(bytes: ByteArray) = entitlementBytesHex(sha(bytes))
        val vector = restored.copy(installationKeyFingerprint = "sha256:" + "c".repeat(64))
        // Golden hashes generated by the actual Node server implementations.
        assertEquals("9563a0cf328f7590ba1039b9e3e9b3e55747a30cdfa6bc6f9e1df3b5c183dece",
            digest(occasionRestoreProofInput(vector, challenge, "b".repeat(64), "d".repeat(64), integrity = true)))
        assertEquals("8cde0c952104dd13ffeb67e6f72e9056abdc99b37244f548341d12943939e640",
            digest(occasionRestoreProofInput(vector, challenge, "b".repeat(64), "d".repeat(64))))
        val fence = Fence(restored)
        val ordering = OccasionDecisionOrdering.Independent(fence)
        val owner = f.owner(expected = restored, ordering = ordering)
        val candidate = GooglePlayOccasionVerificationCandidate(restored,
            requireNotNull(GooglePlayOccasionPurchaseToken.parse("test-restore-token")), true)
        val tokenHash = digest("test-restore-token".encodeToByteArray())
        var directNonce = ""
        var nonce = ""
        var submitCount = 0
        var issueCount = 0
        var integrityAvailable = true
        var replaceKey = false
        var denied = false
        var directInvalid = false
        val endpoint = object : OccasionRestoreChallengeTransport {
            override suspend fun challenge(request: OccasionRestoreChallengeRequest): String {
                issueCount++
                nonce = request.requestNonce
                assertEquals("370", request.occasionId)
                assertEquals(entitlementBytesHex(f.installed.public.encoded), request.publicKeySpki)
                assertEquals(tokenHash, request.tokenHash)
                kotlin.test.assertNotEquals(directNonce, nonce)
                return challenge
            }
            override suspend fun submit(request: OccasionRestoreSignedRequest): OccasionAuthorityWireDecision {
                submitCount++
                assertEquals("test-restore-token", request.token)
                assertEquals("opaque-mock-integrity", request.integrityToken)
                assertEquals(nonce, request.requestNonce)
                assertEquals(challenge, request.challenge)
                val signature = request.signature.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
                val message = occasionRestoreProofInput(restored, challenge, nonce, tokenHash)
                assertEquals(true, crypto.verify(f.installed.public.encoded, message, signature))
                val (payload, signed) = f.response(nonce, if (denied) 2 else 1, denied, restored)
                return OccasionAuthorityWireDecision("authority-a", entitlementBytesHex(payload), entitlementBytesHex(signed))
            }
        }
        val transport = SignedOccasionRestoreTransport({
            f.localKey?.let { pair -> object : OccasionInstallationKeySigner {
                override fun publicKeySpki() = pair.public.encoded
                override fun signInstallationProof(message: ByteArray) = sign(pair, message)
            } }
        }, crypto, ::sha, OccasionRestoreIntegrityTokenProvider { requestHash ->
            assertEquals(digest(occasionRestoreProofInput(restored, challenge, nonce, tokenHash, integrity = true)), requestHash)
            if (replaceKey) f.localKey = keyPair()
            if (integrityAvailable) "opaque-mock-integrity" else null
        }, endpoint)
        val direct = OccasionAuthorityTransport { request ->
            directNonce = request.requestNonce
            if (directInvalid) OccasionAuthorityWireDecision("authority-a", "xx", "xx") else null
        }
        val adapter = OccasionAuthorityReconciliation(owner, direct, transport)
        assertEquals(OccasionAuthorityOutcome.NO_DECISION,
            OccasionAuthorityReconciliation(owner, direct).reconcile(candidate, OccasionAuthorityOperation.CLAIM))
        assertEquals(OccasionAuthorityOutcome.NO_DECISION, adapter.reconcile(
            GooglePlayOccasionVerificationCandidate(restored, candidate.token, false), OccasionAuthorityOperation.CLAIM))
        directInvalid = true
        assertEquals(OccasionAuthorityOutcome.REFUSED, adapter.reconcile(candidate, OccasionAuthorityOperation.CLAIM))
        directInvalid = false
        assertEquals(0, issueCount)
        assertEquals(OccasionAuthorityOutcome.ACCEPTED, adapter.reconcile(candidate, OccasionAuthorityOperation.CLAIM))
        assertEquals(1, submitCount)
        val reopened = f.owner(expected = restored, ordering = ordering)
        assertEquals(expect(StoredOccasionRightStatus.OWNED, true), reopened.evaluateInstalled(f.revision))
        integrityAvailable = false
        assertEquals(OccasionAuthorityOutcome.NO_DECISION, adapter.reconcile(candidate, OccasionAuthorityOperation.RECHECK))
        assertEquals(1, submitCount)
        assertEquals(expect(StoredOccasionRightStatus.OWNED, true), owner.evaluateInstalled(f.revision))
        integrityAvailable = true
        replaceKey = true
        assertEquals(OccasionAuthorityOutcome.REFUSED, adapter.reconcile(candidate, OccasionAuthorityOperation.RECHECK))
        assertEquals(1, submitCount)
        f.localKey = f.installed
        replaceKey = false
        denied = true
        assertEquals(OccasionAuthorityOutcome.ACCEPTED, adapter.reconcile(candidate, OccasionAuthorityOperation.RECHECK))
        assertEquals(expect(StoredOccasionRightStatus.SUSPENDED), owner.evaluateInstalled(f.revision))
        assertEquals(2, submitCount)
        assertFailsWith<IllegalArgumentException> {
            transport.reconcile(OccasionAuthorityPurchaseRequest(f.scope, OccasionAuthorityOperation.RECHECK, candidate.token, "b".repeat(64)))
        }
        assertFailsWith<IllegalArgumentException> {
            transport.reconcile(OccasionAuthorityPurchaseRequest(restored, OccasionAuthorityOperation.CLAIM, candidate.token, "b".repeat(64)))
        }
        assertEquals(4, issueCount)
    }

    @Test
    fun restorePreparationAlwaysPrecedesChallengeAndRefusalNeverUsesServerBudget() = runTest {
        val f = Fixture()
        val restored = f.scope.copy(binding = f.scope.binding.copy(product =
            f.scope.binding.product.copy(storeAppId = "org.syriacplatform.sandbox.commerce")))
        val token = requireNotNull(GooglePlayOccasionPurchaseToken.parse("synthetic-token"))
        val events = mutableListOf<String>()
        var ready = false
        val integrity = object : OccasionRestoreIntegrityTokenProvider {
            override suspend fun prepare(): Boolean { events.add("prepare"); return ready }
            override suspend fun requestToken(requestHash: String): String? { events.add("token"); return null }
        }
        val endpoint = object : OccasionRestoreChallengeTransport {
            override suspend fun challenge(request: OccasionRestoreChallengeRequest): String {
                events.add("challenge")
                return "a".repeat(64)
            }
            override suspend fun submit(request: OccasionRestoreSignedRequest): OccasionAuthorityWireDecision? {
                error("No integrity token: submit is forbidden")
            }
        }
        val transport = SignedOccasionRestoreTransport({
            object : OccasionInstallationKeySigner {
                override fun publicKeySpki() = f.installed.public.encoded
                override fun signInstallationProof(message: ByteArray) = sign(f.installed, message)
            }
        }, crypto, { java.security.MessageDigest.getInstance("SHA-256").digest(it) }, integrity, endpoint)
        val request = OccasionAuthorityPurchaseRequest(restored, OccasionAuthorityOperation.RECHECK, token, "b".repeat(64))
        assertEquals(null, transport.reconcile(request))
        assertEquals(listOf("prepare"), events)
        ready = true
        events.clear()
        assertEquals(null, transport.reconcile(request))
        assertEquals(listOf("prepare", "challenge", "token"), events)
    }

    private val crypto = AndroidOccasionInstallationProofCrypto
    private fun keyPair(): KeyPair =
        KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()

    private fun sign(pair: KeyPair, bytes: ByteArray): ByteArray =
        Signature.getInstance("SHA256withECDSA").run {
            initSign(pair.private)
            update(bytes)
            sign()
        }

    private class Memory : OccasionDecisionPersistence {
        var anchor: ByteArray? = null
        var record: ByteArray? = null
        var failAnchor = false
        var failRecord = false
        var discardRecordWrite = false
        var failRecordRead = false
        override fun readAnchor(): ByteArray? = anchor?.copyOf()
        override fun readRecord(): ByteArray? {
            if (failRecordRead) throw IOException("Fixture read failure.")
            return record?.copyOf()
        }
        override fun writeAnchorAtomically(bytes: ByteArray) {
            if (failAnchor) throw IOException("Fixture anchor write failure.")
            anchor = bytes.copyOf()
        }
        override fun writeRecordAtomically(bytes: ByteArray) {
            if (failRecord) throw IOException("Fixture record write failure.")
            if (!discardRecordWrite) record = bytes.copyOf()
        }
    }

    /** Host-only disk fixture; not Android AtomicFile or AndroidKeyStore. */
    private class Disk(private val root: Path) : OccasionDecisionPersistence {
        private fun read(name: String): ByteArray? {
            val file = root.resolve(name)
            return if (Files.exists(file)) Files.readAllBytes(file) else null
        }
        private fun write(name: String, bytes: ByteArray) {
            val tmp = Files.createTempFile(root, "fixture-", ".tmp")
            try {
                Files.write(tmp, bytes)
                Files.move(tmp, root.resolve(name), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } finally {
                Files.deleteIfExists(tmp)
            }
        }
        override fun readAnchor() = read("anchor")
        override fun readRecord() = read("record")
        override fun writeAnchorAtomically(bytes: ByteArray) = write("anchor", bytes)
        override fun writeRecordAtomically(bytes: ByteArray) = write("record", bytes)
    }

    private fun scope(pair: KeyPair) = PaidOccasionInstallationScope(
        OccasionPurchaseBinding(CommerceStoreProduct(DistributionChannel.SANDBOX, CommerceStore.GOOGLE_PLAY,
            "org.syriacplatform.commerce.fixture", "fixture_occasion_370", StorePurchaseKind.NON_CONSUMABLE),
            "org.syriacplatform.sandbox.occasion.370", 370, "fixture-right-370"),
        crypto.publicKeyFingerprint(pair.public.encoded))

    private inner class Fixture(val storage: OccasionDecisionPersistence = Memory()) {
        private val authority = keyPair()
        val installed = keyPair()
        val scope = this@OccasionEntitlementCoordinatorTest.scope(installed)
        val verifier = AndroidEntitlementDecisionSignatureVerifier(mapOf("authority-a" to authority.public.encoded))
        var localKey: KeyPair? = installed
        val revision = OccasionPackageRevision(scope.binding.packageId, 370, "sha256:" + "a".repeat(64))

        fun owner(
            persistence: OccasionDecisionPersistence = storage,
            expected: PaidOccasionInstallationScope = scope,
            ordering: OccasionDecisionOrdering = OccasionDecisionOrdering.LegacyDiagnosticOnly
        ) = OccasionEntitlementCoordinator(expected, persistence, verifier, {
            localKey?.let { pair ->
                object : OccasionInstallationKeySigner {
                    override fun publicKeySpki(): ByteArray = pair.public.encoded
                    override fun signInstallationProof(message: ByteArray): ByteArray = sign(pair, message)
                }
            }
        }, crypto, ordering)

        fun response(nonce: String, seq: Long = 1, denied: Boolean = false,
                     expected: PaidOccasionInstallationScope = scope): Pair<ByteArray, ByteArray> {
            val decision = ScopedPaidOccasionDecision(expected, seq, if (denied) PaidEntitlementCheck.CONFIRMED_DENIED
                else PaidEntitlementCheck.CONFIRMED_OWNED)
            val payload = occasionEntitlementPayload(decision, nonce)
            val signature = sign(authority, ("SyriacPlatform/Occasions/EntitlementDecision/v1\n" +
                expected.binding.product.channel.name + "\nauthority-a\n").encodeToByteArray() + payload)
            return payload to signature
        }

        suspend fun submit(owner: OccasionEntitlementCoordinator, seq: Long = 1, denied: Boolean = false,
                           expected: PaidOccasionInstallationScope = scope) {
            val nonce = owner.beginOnlineVerification()
            val (payload, signature) = response(nonce, seq, denied, expected)
            owner.acceptOnlineDecision(nonce, "authority-a", payload, signature)
        }
    }

    private fun expect(status: StoredOccasionRightStatus, read: Boolean = false) =
        StoredOccasionReadEvaluation(status, read)

    @Test
    fun freshOwnershipPersistsAcrossDiskReopenAndContentRevisions() = runTest {
        val root = Files.createTempDirectory("occasion-entitlement-fixture-")
        try {
            val f = Fixture(Disk(root))
            val owner = f.owner()
            assertEquals(expect(StoredOccasionRightStatus.UNKNOWN), owner.evaluateInstalled(f.revision))
            f.submit(owner)
            assertEquals(expect(StoredOccasionRightStatus.OWNED, true), owner.evaluateInstalled(f.revision))
            val reopened = f.owner(Disk(root))
            assertEquals(expect(StoredOccasionRightStatus.OWNED, true), reopened.evaluateInstalled(f.revision))
            assertEquals(expect(StoredOccasionRightStatus.OWNED, true), reopened.evaluateInstalled(
                f.revision.copy(contentVersion = "sha256:" + "b".repeat(64))))
            assertEquals(expect(StoredOccasionRightStatus.OWNED), reopened.evaluateInstalled(
                f.revision.copy(occasionId = 379)))
            println("DURABLE ENTITLEMENT DISK REOPEN / OFFLINE / REVISION INDEPENDENCE OK")
        } finally {
            root.toFile().deleteRecursively() // Only this test's disposable directory.
        }
    }

    @Test
    fun signedDenialSurvivesRestartAndOlderOrConflictingReplyCannotRestore() = runTest {
        val store = Memory()
        val f = Fixture(store)
        val owner = f.owner()
        f.submit(owner)
        f.submit(owner, seq = 2, denied = true)
        val tombstone = assertNotNull(store.anchor).copyOf()
        assertContentEquals(tombstone, assertNotNull(store.record))
        val restarted = f.owner()
        assertEquals(expect(StoredOccasionRightStatus.SUSPENDED), restarted.evaluateInstalled(f.revision))
        assertFailsWith<IllegalArgumentException> { f.submit(restarted, seq = 1) }
        assertFailsWith<IllegalArgumentException> { f.submit(restarted, seq = 2) }
        assertContentEquals(tombstone, assertNotNull(store.anchor))
        assertContentEquals(tombstone, assertNotNull(store.record))
        assertEquals(expect(StoredOccasionRightStatus.SUSPENDED), restarted.evaluateInstalled(f.revision))
        f.submit(restarted, seq = 3)
        assertEquals(expect(StoredOccasionRightStatus.OWNED, true), f.owner().evaluateInstalled(f.revision))
        println("DURABLE ENTITLEMENT DENIAL TOMBSTONE / ROLLBACK / VERIFIED RESTORE OK")
    }

    @Test
    fun anchorFirstInterruptedRecordWriteBlocksRestartAndRepairsWithFreshDenial() = runTest {
        val store = Memory()
        val f = Fixture(store)
        val owner = f.owner()
        f.submit(owner)
        val old = assertNotNull(store.record).copyOf()
        store.failRecord = true
        assertFailsWith<IOException> { f.submit(owner, seq = 2, denied = true) }
        assertContentEquals(old, assertNotNull(store.record))
        assertEquals(PaidEntitlementState.SUSPENDED, decodeStoredOccasionDecision(f.scope,
            assertNotNull(store.anchor), f.verifier).decision.state)
        assertEquals(expect(StoredOccasionRightStatus.REVALIDATION_REQUIRED), owner.evaluateInstalled(f.revision))
        val reopened = f.owner()
        assertEquals(expect(StoredOccasionRightStatus.REVALIDATION_REQUIRED), reopened.evaluateInstalled(f.revision))
        store.failRecord = false
        assertFailsWith<IllegalArgumentException> { f.submit(reopened, seq = 1) }
        f.submit(reopened, seq = 2, denied = true)
        assertEquals(expect(StoredOccasionRightStatus.SUSPENDED), f.owner().evaluateInstalled(f.revision))
        println("DURABLE ENTITLEMENT INTERRUPTED WRITE / FAIL CLOSED / DENIAL REPAIR OK")
    }

    @Test
    fun absentCorruptAndSingleSlotRollbackRequireFreshAuthority() = runTest {
        val store = Memory()
        val f = Fixture(store)
        f.submit(f.owner())
        val old = assertNotNull(store.anchor).copyOf()
        f.submit(f.owner(), seq = 2, denied = true)
        val latest = assertNotNull(store.record).copyOf()
        store.anchor = old
        val rolledBack = f.owner()
        assertEquals(expect(StoredOccasionRightStatus.REVALIDATION_REQUIRED), rolledBack.evaluateInstalled(f.revision))
        assertFailsWith<IllegalArgumentException> { f.submit(rolledBack, seq = 1) }
        f.submit(rolledBack, seq = 2, denied = true)
        store.record = ByteArray(MAX_STORED_OCCASION_DECISION_BYTES + 1)
        val corrupt = f.owner()
        assertEquals(expect(StoredOccasionRightStatus.REVALIDATION_REQUIRED), corrupt.evaluateInstalled(f.revision))
        assertFailsWith<IllegalArgumentException> { f.submit(corrupt, seq = 1) }
        f.submit(corrupt, seq = 2, denied = true)
        store.anchor = null
        store.record = latest
        val missing = f.owner()
        assertEquals(expect(StoredOccasionRightStatus.REVALIDATION_REQUIRED), missing.evaluateInstalled(f.revision))
        assertFailsWith<IllegalArgumentException> { f.submit(missing, seq = 1) }
        f.submit(missing, seq = 3)
        assertEquals(expect(StoredOccasionRightStatus.OWNED, true), f.owner().evaluateInstalled(f.revision))
        println("DURABLE ENTITLEMENT ABSENT / CORRUPT / SINGLE SLOT ROLLBACK REFUSED")
    }

    @Test
    fun keyLossCopiedScopeAndFailedProofCannotAuthorizeOrOverwrite() = runTest {
        val store = Memory()
        val f = Fixture(store)
        val owner = f.owner()
        f.submit(owner)
        val previous = assertNotNull(store.record).copyOf()
        f.localKey = null
        assertEquals(expect(StoredOccasionRightStatus.REVALIDATION_REQUIRED), f.owner().evaluateInstalled(f.revision))
        val wrongKey = keyPair()
        f.localKey = wrongKey
        val copied = f.owner(expected = scope(wrongKey))
        assertEquals(expect(StoredOccasionRightStatus.REVALIDATION_REQUIRED), copied.evaluateInstalled(f.revision))
        assertFailsWith<IllegalArgumentException> { f.submit(owner, seq = 2) }
        assertContentEquals(previous, assertNotNull(store.record))
        assertContentEquals(previous, assertNotNull(store.anchor))
        f.localKey = f.installed
        // A latched failed positive proof cannot resume reads until fresh authority.
        assertEquals(expect(StoredOccasionRightStatus.REVALIDATION_REQUIRED), owner.evaluateInstalled(f.revision))
        f.submit(owner, seq = 2)
        assertEquals(expect(StoredOccasionRightStatus.OWNED, true), owner.evaluateInstalled(f.revision))
        println("DURABLE ENTITLEMENT KEY LOSS / COPY / FAILED PROOF REFUSED")
    }

    @Test
    fun cancelledPendingInvalidOrOldRequestDoesNotAlterHealthyRecord() = runTest {
        val store = Memory()
        val f = Fixture(store)
        val owner = f.owner()
        f.submit(owner)
        val previous = assertNotNull(store.record).copyOf()
        val abandoned = owner.beginOnlineVerification()
        val (payload, signature) = f.response(abandoned, seq = 2, denied = true)
        owner.cancelOnlineVerification(abandoned)
        assertFailsWith<IllegalArgumentException> {
            owner.acceptOnlineDecision(abandoned, "authority-a", payload, signature)
        }
        val nonce = owner.beginOnlineVerification()
        assertFailsWith<IllegalArgumentException> {
            owner.acceptOnlineDecision(nonce, "authority-a", payload, signature)
        }
        val wrong = owner.beginOnlineVerification()
        val (newPayload, _) = f.response(wrong, seq = 2)
        assertFailsWith<IllegalArgumentException> {
            owner.acceptOnlineDecision(wrong, "authority-a", newPayload, ByteArray(64))
        }
        assertContentEquals(previous, assertNotNull(store.record))
        assertContentEquals(previous, assertNotNull(store.anchor))
        assertEquals(expect(StoredOccasionRightStatus.OWNED, true), owner.evaluateInstalled(f.revision))
        println("DURABLE ENTITLEMENT NETWORK AMBIGUITY / INVALID REPLY / LAST GOOD OK")
    }

    @Test
    fun firstWriteFailureReadFailureAndUnconfirmedPublicationBlockLiveOwner() = runTest {
        val store = Memory()
        val f = Fixture(store)
        val owner = f.owner()
        f.submit(owner)
        val original = assertNotNull(store.record).copyOf()
        store.failAnchor = true
        assertFailsWith<IOException> { f.submit(owner, seq = 2, denied = true) }
        assertContentEquals(original, assertNotNull(store.record))
        assertContentEquals(original, assertNotNull(store.anchor))
        assertEquals(expect(StoredOccasionRightStatus.REVALIDATION_REQUIRED), owner.evaluateInstalled(f.revision))
        store.failAnchor = false
        store.failRecordRead = true
        assertFailsWith<IOException> { f.submit(owner, seq = 2, denied = true) }
        store.failRecordRead = false
        store.discardRecordWrite = true
        assertFailsWith<IllegalStateException> { f.submit(owner, seq = 2, denied = true) }
        assertEquals(expect(StoredOccasionRightStatus.REVALIDATION_REQUIRED), f.owner().evaluateInstalled(f.revision))
        store.discardRecordWrite = false
        f.submit(owner, seq = 2, denied = true)
        assertEquals(expect(StoredOccasionRightStatus.SUSPENDED), f.owner().evaluateInstalled(f.revision))
        println("DURABLE ENTITLEMENT IO / FIRST WRITE / READ BACK FAILURE REFUSED")
    }

    @Test
    fun canonicalEnvelopeAndInProcessWholePairRollbackRefused() = runTest {
        val store = Memory()
        val f = Fixture(store)
        val owner = f.owner()
        f.submit(owner)
        val old = assertNotNull(store.record).copyOf()
        val authentic = decodeStoredOccasionDecision(f.scope, old, f.verifier)
        assertContentEquals(old, encodeStoredOccasionDecision(authentic))
        val invalid = listOf(old + byteArrayOf(10), ByteArray(4609),
            old.decodeToString().replaceFirst("1\n", "2\n").encodeToByteArray(),
            old.decodeToString().replaceFirst("\nauthority-a\n", "\nunknown\n").encodeToByteArray())
        for (bad in invalid) assertFails { decodeStoredOccasionDecision(f.scope, bad, f.verifier) }
        f.submit(owner, seq = 2, denied = true)
        store.anchor = old.copyOf()
        store.record = old.copyOf()
        assertEquals(expect(StoredOccasionRightStatus.REVALIDATION_REQUIRED), owner.evaluateInstalled(f.revision))
        assertFailsWith<IllegalArgumentException> { f.submit(owner, seq = 1) }
        f.submit(owner, seq = 2, denied = true)
        assertEquals(expect(StoredOccasionRightStatus.SUSPENDED), owner.evaluateInstalled(f.revision))
        // Whole private-state rollback across process death is explicitly
        // NOT claimed detectable by these two slots; test covers live floor.
        println("DURABLE ENTITLEMENT CANONICAL ENVELOPE / LIVE WHOLE PAIR ROLLBACK REFUSED")
    }
    /** Independent in-memory stand-in, NOT a claimed Android protected store. */
    private class Fence(private val expected: PaidOccasionInstallationScope) : OccasionDecisionFence {
        var floor: OccasionDecisionFloor? = null
        var failRead = false
        var failPublish = false
        var discardPublish = false
        var publications = 0
        override fun readFloor(): OccasionDecisionFloor? {
            if (failRead) throw IOException("Fixture fence read failure.")
            return floor
        }

        override fun publish(statement: AuthenticatedOccasionEntitlement) {
            if (failPublish) throw IOException("Fixture fence write failure.")
            val decision = statement.decision
            require(decision.scope == expected && (floor?.permits(decision) != false))
            if (discardPublish) return
            floor = OccasionDecisionFloor(expected, decision.decisionSequence, setOf(decision.check))
            publications++
        }
    }

    @Test
    fun protectedFenceRefusesBothRolledBackSlotsAfterReopen() = runTest {
        val storage = Memory()
        val f = Fixture(storage)
        val fence = Fence(f.scope)
        val mode = OccasionDecisionOrdering.Independent(fence)
        val owner = f.owner(ordering = mode)
        f.submit(owner, seq = 1)
        val old = assertNotNull(storage.record).copyOf()
        f.submit(owner, seq = 2, denied = true)
        storage.anchor = old.copyOf()
        storage.record = old.copyOf()
        val reopened = f.owner(ordering = mode)
        assertEquals(expect(StoredOccasionRightStatus.REVALIDATION_REQUIRED), reopened.evaluateInstalled(f.revision))
        assertFailsWith<IllegalArgumentException> { f.submit(reopened, seq = 1) }
        f.submit(reopened, seq = 2, denied = true)
        assertEquals(expect(StoredOccasionRightStatus.SUSPENDED), f.owner(ordering = mode).evaluateInstalled(f.revision))
        f.submit(reopened, seq = 3)
        assertEquals(expect(StoredOccasionRightStatus.OWNED, true), f.owner(ordering = mode).evaluateInstalled(f.revision))
        println("INDEPENDENT FENCE WHOLE FILE PAIR ROLLBACK / DENIAL / FRESH RESTORE OK")
    }

    @Test
    fun fenceBeforeFirstFileWriteSurvivesInterruptedDenial() = runTest {
        val storage = Memory()
        val f = Fixture(storage)
        val fence = Fence(f.scope)
        val mode = OccasionDecisionOrdering.Independent(fence)
        val owner = f.owner(ordering = mode)
        f.submit(owner)
        val original = assertNotNull(storage.record).copyOf()
        storage.failAnchor = true
        assertFailsWith<IOException> { f.submit(owner, seq = 2, denied = true) }
        assertContentEquals(original, assertNotNull(storage.anchor))
        assertContentEquals(original, assertNotNull(storage.record))
        assertEquals(2L, fence.floor?.sequence)
        val reopened = f.owner(ordering = mode)
        assertEquals(expect(StoredOccasionRightStatus.REVALIDATION_REQUIRED), reopened.evaluateInstalled(f.revision))
        storage.failAnchor = false
        f.submit(reopened, seq = 2, denied = true)
        assertEquals(expect(StoredOccasionRightStatus.SUSPENDED), reopened.evaluateInstalled(f.revision))
        println("INDEPENDENT FENCE BEFORE FIRST FILE WRITE / INTERRUPTED DENIAL OK")
    }

    @Test
    fun noOfflineGrantWithMissingUnreadableOrWrongScopeFence() = runTest {
        val storage = Memory()
        val f = Fixture(storage)
        val fence = Fence(f.scope)
        val mode = OccasionDecisionOrdering.Independent(fence)
        val owner = f.owner(ordering = mode)
        assertEquals(expect(StoredOccasionRightStatus.UNKNOWN), owner.evaluateInstalled(f.revision))
        f.submit(owner)
        val good = assertNotNull(fence.floor)
        val old = assertNotNull(storage.record).copyOf()
        fence.floor = null
        assertEquals(expect(StoredOccasionRightStatus.REVALIDATION_REQUIRED), f.owner(ordering = mode).evaluateInstalled(f.revision))
        fence.failRead = true
        val unreadable = f.owner(ordering = mode)
        assertEquals(expect(StoredOccasionRightStatus.REVALIDATION_REQUIRED), unreadable.evaluateInstalled(f.revision))
        assertFailsWith<IOException> { f.submit(unreadable, seq = 2) }
        fence.failRead = false
        fence.floor = good.copy(scope = scope(keyPair()))
        assertEquals(expect(StoredOccasionRightStatus.REVALIDATION_REQUIRED), f.owner(ordering = mode).evaluateInstalled(f.revision))
        assertContentEquals(old, assertNotNull(storage.record))
        fence.floor = null
        val recovery = f.owner(ordering = mode)
        f.submit(recovery, seq = 2)
        assertEquals(expect(StoredOccasionRightStatus.OWNED, true), recovery.evaluateInstalled(f.revision))
        println("INDEPENDENT FENCE ABSENT / IO / WRONG SCOPE / FRESH RECOVERY OK")
    }

    @Test
    fun fencePublicationFailureNeverPublishesCandidateFiles() = runTest {
        val storage = Memory()
        val f = Fixture(storage)
        val fence = Fence(f.scope)
        val mode = OccasionDecisionOrdering.Independent(fence)
        val owner = f.owner(ordering = mode)
        f.submit(owner)
        val old = assertNotNull(storage.record).copyOf()
        fence.failPublish = true
        assertFailsWith<IOException> { f.submit(owner, seq = 2, denied = true) }
        assertEquals(expect(StoredOccasionRightStatus.REVALIDATION_REQUIRED), owner.evaluateInstalled(f.revision))
        assertContentEquals(old, assertNotNull(storage.anchor))
        assertContentEquals(old, assertNotNull(storage.record))
        fence.failPublish = false
        fence.discardPublish = true
        assertFailsWith<IllegalStateException> { f.submit(owner, seq = 2, denied = true) }
        assertContentEquals(old, assertNotNull(storage.record))
        fence.discardPublish = false
        f.submit(owner, seq = 2, denied = true)
        assertEquals(expect(StoredOccasionRightStatus.SUSPENDED), owner.evaluateInstalled(f.revision))
        // If not a single newer durable write succeeded, no claim that a
        // restarted process would distinguish the entirely unchanged state.
        println("INDEPENDENT FENCE WRITE / READ BACK FAILURE REFUSED")
    }

    @Test
    fun sameDecisionDoesNotRotateFenceAndConflictingFloorNeedsHigherSequence() = runTest {
        val f = Fixture()
        val fence = Fence(f.scope)
        val mode = OccasionDecisionOrdering.Independent(fence)
        val owner = f.owner(ordering = mode)
        f.submit(owner)
        f.submit(owner) // New signed nonce, but same authoritative verdict/sequence.
        assertEquals(1, fence.publications)
        val good = assertNotNull(fence.floor)
        fence.floor = good.copy(verdicts = setOf(PaidEntitlementCheck.CONFIRMED_OWNED,
            PaidEntitlementCheck.CONFIRMED_DENIED))
        val reopened = f.owner(ordering = mode)
        assertEquals(expect(StoredOccasionRightStatus.REVALIDATION_REQUIRED), reopened.evaluateInstalled(f.revision))
        assertFailsWith<IllegalArgumentException> { f.submit(reopened, seq = 1) }
        assertFailsWith<IllegalArgumentException> { f.submit(reopened, seq = 1, denied = true) }
        f.submit(reopened, seq = 2, denied = true)
        assertEquals(expect(StoredOccasionRightStatus.SUSPENDED), reopened.evaluateInstalled(f.revision))
        println("INDEPENDENT FENCE IDEMPOTENT RECHECK / CONFLICT / HIGHER DECISION OK")
    }

    @Test
    fun fenceAloneCannotGrantOwnershipWithoutSignedSlotsAndActualKey() = runTest {
        val storage = Memory()
        val f = Fixture(storage)
        val fence = Fence(f.scope)
        val mode = OccasionDecisionOrdering.Independent(fence)
        val owner = f.owner(ordering = mode)
        f.submit(owner)
        val exact = assertNotNull(storage.record).copyOf()
        storage.anchor = null
        storage.record = null
        assertEquals(expect(StoredOccasionRightStatus.REVALIDATION_REQUIRED), f.owner(ordering = mode).evaluateInstalled(f.revision))
        storage.anchor = exact.copyOf()
        storage.record = exact.copyOf()
        f.localKey = null
        assertEquals(expect(StoredOccasionRightStatus.REVALIDATION_REQUIRED), f.owner(ordering = mode).evaluateInstalled(f.revision))
        assertFailsWith<IllegalArgumentException> { f.submit(f.owner(ordering = mode), seq = 2) }
        assertEquals(1L, fence.floor?.sequence)
        assertContentEquals(exact, assertNotNull(storage.record))
        println("INDEPENDENT FENCE NO READ WITHOUT SIGNED PAIR / ACTUAL KEY OK")
    }


    /** Host model of an independent frontier with optional exact retirement. */
    private class RetiringFence(private val expected: PaidOccasionInstallationScope) : OccasionRetiringDecisionFence {
        val markers = mutableListOf<ScopedPaidOccasionDecision>()
        var calls = 0
        var failPublish = false
        var failRetirement = false
        var loseFrontier = false
        var failAfterOne = false
        var beforeRetire: () -> Unit = {}
        override fun readFloor(): OccasionDecisionFloor? {
            val seq = markers.maxOfOrNull { it.decisionSequence } ?: return null
            return OccasionDecisionFloor(expected, seq,
                markers.filter { it.decisionSequence == seq }.map { it.check }.toSet())
        }
        override fun publish(statement: AuthenticatedOccasionEntitlement) {
            if (failPublish) throw IOException("Fixture checkpoint write failure.")
            val decision = statement.decision
            require(decision.scope == expected && readFloor()?.permits(decision) != false)
            if (decision !in markers) markers.add(decision)
        }
        override fun retireSuperseded(statement: AuthenticatedOccasionEntitlement, verifyCurrent: () -> Unit) {
            calls++
            val decision = statement.decision
            verifyCurrent()
            beforeRetire()
            if (failRetirement) throw IOException("Fixture retirement interrupted.")
            if (loseFrontier) {
                // Adversarial adapter fault, not an authorized retirement.
                markers.remove(decision)
                throw IOException("Fixture lost frontier.")
            }
            for (old in markers.filter { it.decisionSequence < decision.decisionSequence }) {
                verifyCurrent()
                check(readFloor()?.matches(decision) == true)
                markers.remove(old)
                verifyCurrent()
                if (failAfterOne) throw IOException("Fixture retirement interrupted after one lower key.")
            }
        }
    }

    @Test
    fun retireOnlyAfterExactNewPairAndFrontierAndNeverOffline() = runTest {
        val storage = Memory()
        val f = Fixture(storage)
        val fence = RetiringFence(f.scope)
        val mode = OccasionDecisionOrdering.Independent(fence)
        val owner = f.owner(ordering = mode)
        fence.beforeRetire = {
            val anchor = assertNotNull(storage.anchor)
            assertContentEquals(anchor, assertNotNull(storage.record))
            val decision = decodeStoredOccasionDecision(f.scope, anchor, f.verifier).decision
            assertEquals(true, fence.readFloor()?.matches(decision))
        }
        f.submit(owner)
        val old = assertNotNull(storage.record).copyOf()
        for (seq in 2L..10L) {
            f.submit(owner, seq = seq, denied = seq % 2L == 0L)
            assertEquals(listOf(seq), fence.markers.map { it.decisionSequence })
        }
        val calls = fence.calls
        assertEquals(expect(StoredOccasionRightStatus.SUSPENDED), f.owner(ordering = mode).evaluateInstalled(f.revision))
        storage.anchor = old.copyOf()
        storage.record = old.copyOf()
        val restarted = f.owner(ordering = mode)
        assertEquals(expect(StoredOccasionRightStatus.REVALIDATION_REQUIRED), restarted.evaluateInstalled(f.revision))
        assertFailsWith<IllegalArgumentException> { f.submit(restarted) }
        assertEquals(calls, fence.calls)
        assertEquals(listOf(10L), fence.markers.map { it.decisionSequence })
        f.submit(restarted, seq = 10, denied = true)
        assertEquals(expect(StoredOccasionRightStatus.SUSPENDED), restarted.evaluateInstalled(f.revision))
        println("INDEPENDENT RETENTION EXACT COMMITTED PAIR / BOUNDED / OFFLINE ROLLBACK REFUSED")
    }

    @Test
    fun interruptedPublicationAndUnverifiedRequestsNeverRetire() = runTest {
        val storage = Memory()
        val f = Fixture(storage)
        val fence = RetiringFence(f.scope)
        val mode = OccasionDecisionOrdering.Independent(fence)
        val owner = f.owner(ordering = mode)
        f.submit(owner)
        val calls = fence.calls
        fence.failPublish = true
        assertFailsWith<IOException> { f.submit(owner, seq = 2, denied = true) }
        fence.failPublish = false
        storage.failAnchor = true
        assertFailsWith<IOException> { f.submit(owner, seq = 2, denied = true) }
        storage.failAnchor = false
        storage.failRecord = true
        assertFailsWith<IOException> { f.submit(owner, seq = 2, denied = true) }
        storage.failRecord = false
        storage.discardRecordWrite = true
        assertFailsWith<IllegalStateException> { f.submit(owner, seq = 2, denied = true) }
        storage.discardRecordWrite = false
        val nonce = owner.beginOnlineVerification()
        owner.cancelOnlineVerification(nonce)
        assertFailsWith<IllegalArgumentException> { f.submit(owner, seq = 1) }
        val invalidNonce = owner.beginOnlineVerification()
        val (payload, _) = f.response(invalidNonce, seq = 3)
        assertFails { owner.acceptOnlineDecision(invalidNonce, "authority-a", payload, byteArrayOf(1)) }
        assertEquals(calls, fence.calls)
        assertEquals(listOf(1L, 2L), fence.markers.map { it.decisionSequence })
        assertEquals(expect(StoredOccasionRightStatus.REVALIDATION_REQUIRED), f.owner(ordering = mode).evaluateInstalled(f.revision))
        f.submit(owner, seq = 2, denied = true)
        assertEquals(listOf(2L), fence.markers.map { it.decisionSequence })
        println("INDEPENDENT RETENTION FAILED PUBLICATION / UNVERIFIED REPLY / NO RETIREMENT OK")
    }

    @Test
    fun optionalPartialRetirementStopsAndRetriesOnFreshReconciliation() = runTest {
        val f = Fixture()
        val fence = RetiringFence(f.scope)
        val mode = OccasionDecisionOrdering.Independent(fence)
        val owner = f.owner(ordering = mode)
        f.submit(owner)
        fence.failRetirement = true
        f.submit(owner, seq = 2, denied = true)
        assertEquals(expect(StoredOccasionRightStatus.SUSPENDED), owner.evaluateInstalled(f.revision))
        assertEquals(listOf(1L, 2L), fence.markers.map { it.decisionSequence })
        fence.failRetirement = false
        fence.failAfterOne = true
        f.submit(owner, seq = 3)
        assertEquals(listOf(2L, 3L), fence.markers.map { it.decisionSequence })
        val calls = fence.calls
        fence.failAfterOne = false
        assertEquals(expect(StoredOccasionRightStatus.OWNED, true), f.owner(ordering = mode).evaluateInstalled(f.revision))
        assertEquals(calls, fence.calls)
        f.submit(owner, seq = 3)
        assertEquals(listOf(3L), fence.markers.map { it.decisionSequence })
        assertEquals(expect(StoredOccasionRightStatus.OWNED, true), owner.evaluateInstalled(f.revision))
        println("INDEPENDENT RETENTION PARTIAL FAILURE / COHERENT STATE / FRESH RETRY OK")
    }

    @Test
    fun unexpectedFrontierLossDuringRetirementFailsClosed() = runTest {
        val f = Fixture()
        val fence = RetiringFence(f.scope)
        val mode = OccasionDecisionOrdering.Independent(fence)
        val owner = f.owner(ordering = mode)
        f.submit(owner)
        fence.loseFrontier = true
        assertFailsWith<IllegalStateException> { f.submit(owner, seq = 2) }
        assertEquals(expect(StoredOccasionRightStatus.REVALIDATION_REQUIRED), owner.evaluateInstalled(f.revision))
        assertEquals(expect(StoredOccasionRightStatus.REVALIDATION_REQUIRED), f.owner(ordering = mode).evaluateInstalled(f.revision))
        fence.loseFrontier = false
        f.submit(owner, seq = 2)
        assertEquals(listOf(2L), fence.markers.map { it.decisionSequence })
        assertEquals(expect(StoredOccasionRightStatus.OWNED, true), owner.evaluateInstalled(f.revision))
        println("INDEPENDENT RETENTION UNEXPECTED FRONTIER LOSS / FAIL CLOSED / FRESH REPAIR OK")
    }

    @Test
    fun syntheticPlayObservationsNeverReplaceAuthenticatedDurableAuthority() = runTest {
        val storage = Memory()
        val f = Fixture(storage)
        val fence = Fence(f.scope)
        val mode = OccasionDecisionOrdering.Independent(fence)
        val owner = f.owner(ordering = mode)
        val ctx = GooglePlayOccasionContext(f.scope.binding.product.channel, f.scope.binding.product.storeAppId)
        val play = GooglePlayOccasionPurchaseContract(ctx, f.scope)
        val source = GooglePlayOccasionObservationSource.INVENTORY_QUERY
        val productId = f.scope.binding.product.productId
        fun report(state: GooglePlayOccasionPurchaseState, acknowledged: Boolean = false) =
            GooglePlayOccasionReportedPurchase(listOf(productId), "synthetic-not-a-real-token", state, acknowledged)
        fun observe(rows: List<GooglePlayOccasionReportedPurchase>?, code: GooglePlayOccasionResponseCode =
            GooglePlayOccasionResponseCode.OK) = play.observe(source, ctx, code, rows)

        assertEquals(GooglePlayOccasionObservation.Pending,
            observe(listOf(report(GooglePlayOccasionPurchaseState.PENDING))))
        val purchased = listOf(report(GooglePlayOccasionPurchaseState.PURCHASED, acknowledged = true))
        assertEquals(f.scope, (observe(purchased) as GooglePlayOccasionObservation.NeedsAuthorityVerification)
            .candidates.single().requestedScope)
        assertEquals(expect(StoredOccasionRightStatus.UNKNOWN), owner.evaluateInstalled(f.revision))
        assertEquals(0, fence.publications)
        assertEquals(null, storage.anchor)
        assertEquals(null, storage.record)

        // The test's independent ephemeral signing authority simulates the
        // future server decision. This is NOT verification of a Play token.
        f.submit(owner, seq = 1)
        val ownedPair = assertNotNull(storage.record).copyOf()
        assertEquals(expect(StoredOccasionRightStatus.OWNED, true), owner.evaluateInstalled(f.revision))
        assertEquals(GooglePlayOccasionObservation.NoMatchingInventory, observe(emptyList()))
        assertEquals(GooglePlayOccasionObservation.Indeterminate,
            observe(purchased, GooglePlayOccasionResponseCode.NETWORK_ERROR))
        val interruptedNonce = owner.beginOnlineVerification()
        owner.cancelOnlineVerification(interruptedNonce)
        assertContentEquals(ownedPair, assertNotNull(storage.anchor))
        assertContentEquals(ownedPair, assertNotNull(storage.record))
        assertEquals(expect(StoredOccasionRightStatus.OWNED, true), owner.evaluateInstalled(f.revision))

        // A simulated authoritative revocation, NOT a missing inventory item
        // or client cancellation, durably suspends the right.
        f.submit(owner, seq = 2, denied = true)
        val deniedPair = assertNotNull(storage.record).copyOf()
        val reopened = f.owner(ordering = mode)
        assertEquals(expect(StoredOccasionRightStatus.SUSPENDED), reopened.evaluateInstalled(f.revision))
        assertEquals(f.scope, (observe(purchased) as GooglePlayOccasionObservation.NeedsAuthorityVerification)
            .candidates.single().requestedScope)
        assertContentEquals(deniedPair, assertNotNull(storage.anchor))
        assertContentEquals(deniedPair, assertNotNull(storage.record))
        assertEquals(expect(StoredOccasionRightStatus.SUSPENDED), reopened.evaluateInstalled(f.revision))
        assertFailsWith<IllegalArgumentException> { f.submit(reopened, seq = 1) }

        // Fresh current authority restoration, without a new purchase.
        f.submit(reopened, seq = 3)
        assertEquals(expect(StoredOccasionRightStatus.OWNED, true), reopened.evaluateInstalled(f.revision))
        assertEquals(3, fence.publications)
        println("PLAY CONTRACT SYNTHETIC DURABLE OWNERSHIP / INDETERMINATE / DENIAL / FRESH RESTORE OK")
    }
}
