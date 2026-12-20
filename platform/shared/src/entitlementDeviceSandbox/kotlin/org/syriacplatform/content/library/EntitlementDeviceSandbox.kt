package org.syriacplatform.content.library

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Process
import java.io.File
import java.io.IOException
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import kotlinx.coroutines.runBlocking

/**
 * Opt-in diagnostic source set only. Synthetic local authority, no store,
 * network, real content, production pins or real entitlement provisioning.
 */
object EntitlementDeviceSandbox {
    private const val APP = "org.syriacplatform.entitlementsandbox"
    private const val PIN = "device-fixture-v1"
    private val channel = DistributionChannel.SANDBOX
    private val crypto = AndroidOccasionInstallationProofCrypto

    fun run(context: Context, phase: String, runId: String, trace: (String) -> Unit) {
        check(context.packageName == APP &&
            (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0 &&
            (context.applicationInfo.flags and ApplicationInfo.FLAG_ALLOW_BACKUP) == 0 &&
            context.checkSelfPermission(android.Manifest.permission.INTERNET) == PackageManager.PERMISSION_DENIED &&
            context.checkSelfPermission("com.android.vending.BILLING") == PackageManager.PERMISSION_DENIED)
        require(runId.matches(Regex("[0-9a-f]{32}")))
        trace("ENTITLEMENT DEVICE ISOLATED / DEBUG / NO BACKUP / NO NETWORK OK")
        val root = File(context.noBackupFilesDir, "entitlement-device-fixture-v1")
        val directory = File(root, runId)
        runBlocking {
            when (phase) {
                "initialize" -> initialize(context, root, directory, runId, trace)
                "reopen" -> reopen(context, directory, runId, trace)
                else -> error("Invalid phase.")
            }
        }
    }

    private fun keyPair(): KeyPair = KeyPairGenerator.getInstance("EC").apply {
        initialize(ECGenParameterSpec("secp256r1"))
    }.generateKeyPair()

    private fun sign(pair: KeyPair, input: ByteArray): ByteArray =
        Signature.getInstance("SHA256withECDSA").run {
            initSign(pair.private)
            update(input)
            sign()
        }

    private fun openKey() = AndroidOccasionInstallationKeys.openExisting(channel)

    private fun scope(runId: String, id: Long, fingerprint: String) = PaidOccasionInstallationScope(
        OccasionPurchaseBinding(CommerceStoreProduct(channel, CommerceStore.GOOGLE_PLAY,
            APP, "fixture_${runId}_$id", StorePurchaseKind.NON_CONSUMABLE),
            "org.syriac.fixture.r$runId.$id", id, "fixture-$runId-$id"),
        fingerprint)

    private class Fixture(context: Context, runId: String, id: Long, fingerprint: String, pin: ByteArray) {
        val expected = scope(runId, id, fingerprint)
        val storage = AndroidOccasionDecisionPersistence(context, expected)
        val verifier = AndroidEntitlementDecisionSignatureVerifier(mapOf(PIN to pin))
        val revision = OccasionPackageRevision(expected.binding.packageId, id, "sha256:" + "a".repeat(64))

        fun owner(persistence: OccasionDecisionPersistence = storage,
                  opener: () -> OccasionInstallationKeySigner? = { openKey() }) =
            OccasionEntitlementCoordinator(expected, persistence, verifier, opener, crypto,
                OccasionDecisionOrdering.LegacyDiagnosticOnly)

        suspend fun submit(authority: KeyPair, owner: OccasionEntitlementCoordinator, sequence: Long,
                           denied: Boolean = false) {
            val nonce = owner.beginOnlineVerification()
            val decision = ScopedPaidOccasionDecision(expected, sequence,
                if (denied) PaidEntitlementCheck.CONFIRMED_DENIED else PaidEntitlementCheck.CONFIRMED_OWNED)
            val payload = occasionEntitlementPayload(decision, nonce)
            owner.acceptOnlineDecision(nonce, PIN, payload,
                sign(authority, occasionEntitlementSigningInput(channel, PIN, payload)))
        }

        suspend fun assertStatus(owner: OccasionEntitlementCoordinator, status: StoredOccasionRightStatus,
                                 read: Boolean = false) {
            check(owner.evaluateInstalled(revision) == StoredOccasionReadEvaluation(status, read))
        }
    }

    private suspend fun initialize(context: Context, root: File, directory: File, runId: String,
                                   trace: (String) -> Unit) {
        check(!directory.exists())
        check(root.isDirectory || root.mkdirs())
        val existing = openKey()
        val key = existing ?: run {
            // Prior fixture history with a lost key requires explicit human action.
            check(requireNotNull(root.list()).isEmpty())
            AndroidOccasionInstallationKeys.createNew(channel)
        }
        val fingerprint = crypto.publicKeyFingerprint(key.publicKeySpki())
        val duplicate = runCatching { AndroidOccasionInstallationKeys.createNew(channel) }
        check(duplicate.exceptionOrNull() is IllegalArgumentException)
        check(crypto.publicKeyFingerprint(requireNotNull(openKey()).publicKeySpki()) == fingerprint)
        trace("ENTITLEMENT DEVICE REAL KEYSTORE OPEN / NONEXPORTABLE / DUPLICATE REFUSED")
        check(directory.mkdir())
        val authority = keyPair() // Software key for synthetic decisions only, never written to disk.
        val pin = authority.public.encoded
        fun fixture(id: Long) = Fixture(context, runId, id, fingerprint, pin)

        val a = fixture(900001)
        val owner = a.owner()
        a.assertStatus(owner, StoredOccasionRightStatus.UNKNOWN)
        a.submit(authority, owner, 1)
        a.assertStatus(owner, StoredOccasionRightStatus.OWNED, true)
        check(owner.evaluateInstalled(a.revision.copy(contentVersion = "sha256:" + "b".repeat(64))) ==
            StoredOccasionReadEvaluation(StoredOccasionRightStatus.OWNED, true))
        check(!owner.evaluateInstalled(a.revision.copy(occasionId = 900002)).canReadInstalled)
        val saved = requireNotNull(a.storage.readRecord())
        a.assertStatus(a.owner(opener = { null }), StoredOccasionRightStatus.REVALIDATION_REQUIRED)
        val other = keyPair()
        val wrong = object : OccasionInstallationKeySigner {
            override fun publicKeySpki(): ByteArray = other.public.encoded
            override fun signInstallationProof(message: ByteArray): ByteArray = sign(other, message)
        }
        a.assertStatus(a.owner(opener = { wrong }), StoredOccasionRightStatus.REVALIDATION_REQUIRED)
        check(a.storage.readAnchor()?.contentEquals(saved) == true &&
            a.storage.readRecord()?.contentEquals(saved) == true)
        a.assertStatus(a.owner(), StoredOccasionRightStatus.OWNED, true)
        trace("ENTITLEMENT DEVICE REAL STORAGE / FRESH PROOF / REVISION / WRONG OR MISSING KEY OK")

        val b = fixture(900002)
        val bOwner = b.owner()
        b.submit(authority, bOwner, 1)
        b.submit(authority, bOwner, 2, denied = true)
        b.assertStatus(bOwner, StoredOccasionRightStatus.SUSPENDED)
        try {
            b.submit(authority, bOwner, 1)
            error("Stale decision accepted.")
        } catch (_: IllegalArgumentException) { /* Expected refusal. */ }
        b.assertStatus(b.owner(), StoredOccasionRightStatus.SUSPENDED)
        trace("ENTITLEMENT DEVICE SIGNED DENIAL / STALE RESTORE REFUSED")

        val c = fixture(900003)
        c.submit(authority, c.owner(), 1)
        val old = requireNotNull(c.storage.readRecord())
        val interrupted = object : OccasionDecisionPersistence by c.storage {
            override fun writeRecordAtomically(bytes: ByteArray) {
                throw IOException("Fixture interruption after anchor publication.")
            }
        }
        val interruptedOwner = c.owner(interrupted)
        try {
            c.submit(authority, interruptedOwner, 2, denied = true)
            error("Interrupted record unexpectedly committed.")
        } catch (_: IOException) { /* Expected injected failure. */ }
        check(c.storage.readRecord()?.contentEquals(old) == true)
        check(decodeStoredOccasionDecision(c.expected, requireNotNull(c.storage.readAnchor()),
            c.verifier).decision.state == PaidEntitlementState.SUSPENDED)
        c.assertStatus(interruptedOwner, StoredOccasionRightStatus.REVALIDATION_REQUIRED)
        c.assertStatus(c.owner(), StoredOccasionRightStatus.REVALIDATION_REQUIRED)
        trace("ENTITLEMENT DEVICE REAL ANCHOR / INJECTED RECORD FAILURE / FAIL CLOSED OK")

        val d = fixture(900004)
        d.submit(authority, d.owner(), 1)
        d.storage.writeRecordAtomically(byteArrayOf(1, 2, 3))
        val damaged = d.owner()
        d.assertStatus(damaged, StoredOccasionRightStatus.REVALIDATION_REQUIRED)
        d.submit(authority, damaged, 2, denied = true)
        d.assertStatus(damaged, StoredOccasionRightStatus.SUSPENDED)
        d.submit(authority, damaged, 3)
        d.assertStatus(d.owner(), StoredOccasionRightStatus.OWNED, true)
        trace("ENTITLEMENT DEVICE REAL SLOT CORRUPTION / FRESH DENIAL / RESTORE OK")

        // Only public metadata; new run directory, no old files overwritten.
        File(directory, "public.der").writeBytes(pin)
        File(directory, "fingerprint.txt").writeText(fingerprint)
        File(directory, "initial-pid.txt").writeText(Process.myPid().toString())
        File(directory, "ready.txt").writeText("1")
        trace("ENTITLEMENT DEVICE INITIAL FIXTURES READY / NO PRIVATE AUTHORITY PERSISTED")
    }

    private suspend fun reopen(context: Context, directory: File, runId: String, trace: (String) -> Unit) {
        check(directory.isDirectory && File(directory, "ready.txt").readText() == "1")
        val priorPid = File(directory, "initial-pid.txt").readText().toInt()
        check(priorPid != Process.myPid())
        val pinFile = File(directory, "public.der")
        check(pinFile.length() == 91L)
        val pin = pinFile.readBytes()
        val fingerprint = File(directory, "fingerprint.txt").readText()
        check(crypto.publicKeyFingerprint(requireNotNull(openKey()).publicKeySpki()) == fingerprint)
        trace("ENTITLEMENT DEVICE NEW PROCESS / SAME EXISTING KEY OK")
        fun fixture(id: Long) = Fixture(context, runId, id, fingerprint, pin)
        val a = fixture(900001)
        a.assertStatus(a.owner(), StoredOccasionRightStatus.OWNED, true)
        trace("ENTITLEMENT DEVICE REOPEN OWNED / FRESH OFFLINE PROOF OK")
        val b = fixture(900002)
        b.assertStatus(b.owner(), StoredOccasionRightStatus.SUSPENDED)
        trace("ENTITLEMENT DEVICE REOPEN DENIAL TOMBSTONE OK")
        val c = fixture(900003)
        c.assertStatus(c.owner(), StoredOccasionRightStatus.REVALIDATION_REQUIRED)
        trace("ENTITLEMENT DEVICE REOPEN INTERRUPTED PAIR REFUSED")
        val d = fixture(900004)
        d.assertStatus(d.owner(), StoredOccasionRightStatus.OWNED, true)
        trace("ENTITLEMENT DEVICE REOPEN REPAIRED RIGHT / FRESH OFFLINE PROOF OK")
    }
}
