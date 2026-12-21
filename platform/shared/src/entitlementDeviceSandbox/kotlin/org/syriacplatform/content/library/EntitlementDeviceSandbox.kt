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

        private val deviceContext = context
        fun fence() = AndroidSandboxOccasionDecisionFence(deviceContext, expected)
        var interruptRetirement = false
        val retiringFence by lazy {
            AndroidSandboxRetiringOccasionDecisionFence(deviceContext, expected, runId) {
                if (interruptRetirement) throw IOException("Fixture retirement interruption.")
            }
        }

        fun retiringOwner(persistence: OccasionDecisionPersistence = storage) =
            OccasionEntitlementCoordinator(expected, persistence, verifier, { openKey() }, crypto,
                OccasionDecisionOrdering.Independent(retiringFence))

        fun owner(persistence: OccasionDecisionPersistence = storage,
                  opener: () -> OccasionInstallationKeySigner? = { openKey() },
                  independent: Boolean = false) =
            OccasionEntitlementCoordinator(expected, persistence, verifier, opener, crypto,
                if (independent) OccasionDecisionOrdering.Independent(fence())
                else OccasionDecisionOrdering.LegacyDiagnosticOnly)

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


        // These newly scoped synthetic fixtures use the REAL independent
        // OS-managed keys. Only their own app-private decision slots are
        // deliberately replaced with previously authenticated fixture bytes.
        val e = fixture(900005)
        val eOwner = e.owner(independent = true)
        e.assertStatus(eOwner, StoredOccasionRightStatus.UNKNOWN)
        check(e.fence().markerCount() == 0)
        e.submit(authority, eOwner, 1)
        e.assertStatus(eOwner, StoredOccasionRightStatus.OWNED, true)
        val first = requireNotNull(e.storage.readRecord())
        e.submit(authority, eOwner, 1)
        check(e.fence().markerCount() == 1)
        trace("ENTITLEMENT DEVICE REAL FENCE KEY / FRESH PROOF / SAME DECISION NO ROTATION OK")
        e.submit(authority, eOwner, 2, denied = true)
        e.assertStatus(eOwner, StoredOccasionRightStatus.SUSPENDED)
        check(e.fence().markerCount() == 2 && e.fence().readFloor()?.sequence == 2L)
        e.storage.writeAnchorAtomically(first.copyOf())
        e.storage.writeRecordAtomically(first.copyOf())
        val rolledBack = e.owner(independent = true)
        e.assertStatus(rolledBack, StoredOccasionRightStatus.REVALIDATION_REQUIRED)
        try {
            e.submit(authority, rolledBack, 1)
            error("Stale decision accepted against real checkpoint.")
        } catch (_: IllegalArgumentException) { /* Expected refusal. */ }
        check(e.storage.readAnchor()?.contentEquals(first) == true &&
            e.storage.readRecord()?.contentEquals(first) == true)
        trace("ENTITLEMENT DEVICE REAL FENCE WHOLE FILE PAIR ROLLBACK REFUSED")

        val f = fixture(900006)
        f.submit(authority, f.owner(independent = true), 1)
        val oldPair = requireNotNull(f.storage.readRecord())
        val noAnchor = object : OccasionDecisionPersistence by f.storage {
            override fun writeAnchorAtomically(bytes: ByteArray) {
                throw IOException("Fixture interruption before first file publication.")
            }
        }
        val beforeFiles = f.owner(persistence = noAnchor, independent = true)
        try {
            f.submit(authority, beforeFiles, 2, denied = true)
            error("Interrupted first write unexpectedly committed.")
        } catch (_: IOException) { /* Expected injected error. */ }
        check(f.fence().readFloor()?.matches(
            ScopedPaidOccasionDecision(f.expected, 2, PaidEntitlementCheck.CONFIRMED_DENIED)) == true)
        check(f.storage.readAnchor()?.contentEquals(oldPair) == true &&
            f.storage.readRecord()?.contentEquals(oldPair) == true)
        f.assertStatus(f.owner(independent = true), StoredOccasionRightStatus.REVALIDATION_REQUIRED)
        trace("ENTITLEMENT DEVICE REAL FENCE BEFORE FIRST FILE FAILURE OK")

        val g = fixture(900007)
        g.submit(authority, g.owner(), 1) // Exact coherent signed pair, deliberately no fence.
        check(g.fence().readFloor() == null)
        val recovered = g.owner(independent = true)
        g.assertStatus(recovered, StoredOccasionRightStatus.REVALIDATION_REQUIRED)
        g.submit(authority, recovered, 1)
        g.assertStatus(recovered, StoredOccasionRightStatus.OWNED, true)
        g.submit(authority, recovered, 2, denied = true)
        g.assertStatus(recovered, StoredOccasionRightStatus.SUSPENDED)
        g.submit(authority, recovered, 3)
        g.assertStatus(recovered, StoredOccasionRightStatus.OWNED, true)
        g.assertStatus(g.owner(opener = { null }, independent = true),
            StoredOccasionRightStatus.REVALIDATION_REQUIRED)
        check(g.fence().markerCount() == 3)
        // A different independent scope has its own floor and key namespace.
        check(e.fence().readFloor()?.sequence == 2L && f.fence().readFloor()?.sequence == 2L)
        trace("ENTITLEMENT DEVICE REAL FENCE MISSING / FRESH RECOVERY / RESTORE / KEY REQUIRED OK")

        val h = fixture(900008)
        h.submit(authority, h.owner(independent = true), 1, denied = true)
        h.assertStatus(h.owner(independent = true), StoredOccasionRightStatus.SUSPENDED)
        check(h.fence().markerCount() == 1)
        trace("ENTITLEMENT DEVICE REAL FENCE DENIAL / SEPARATE SCOPE OK")

        // Retirement is opt-in only for fresh synthetic scopes. The actual
        // adapter can delete only lower aliases generated by its own instance.
        val i = fixture(900009)
        check(i.retiringFence.markerCount() == 0)
        val iOwner = i.retiringOwner()
        i.submit(authority, iOwner, 1)
        val iOld = requireNotNull(i.storage.readRecord())
        i.submit(authority, iOwner, 2, denied = true)
        check(i.retiringFence.markerCount() == 1 && i.retiringFence.readFloor()?.sequence == 2L)
        i.assertStatus(iOwner, StoredOccasionRightStatus.SUSPENDED)
        i.storage.writeAnchorAtomically(iOld.copyOf())
        i.storage.writeRecordAtomically(iOld.copyOf())
        i.assertStatus(i.retiringOwner(), StoredOccasionRightStatus.REVALIDATION_REQUIRED)
        try {
            i.submit(authority, i.retiringOwner(), 1)
            error("Retired checkpoint rollback accepted.")
        } catch (_: IllegalArgumentException) { /* Expected refusal. */ }
        trace("ENTITLEMENT DEVICE REAL RETENTION EXACT LOWER MARKER / OLD PAIR REFUSED")

        val j = fixture(900010)
        check(j.retiringFence.markerCount() == 0)
        j.submit(authority, j.retiringOwner(), 1)
        val jOld = requireNotNull(j.storage.readRecord())
        val jFailure = object : OccasionDecisionPersistence by j.storage {
            override fun writeAnchorAtomically(bytes: ByteArray) {
                throw IOException("Fixture first file interruption before retirement.")
            }
        }
        try {
            j.submit(authority, j.retiringOwner(jFailure), 2, denied = true)
            error("Interrupted publication accepted.")
        } catch (_: IOException) { /* Expected injected error. */ }
        check(j.retiringFence.markerCount() == 2 && j.retiringFence.readFloor()?.sequence == 2L &&
            j.storage.readAnchor()?.contentEquals(jOld) == true &&
            j.storage.readRecord()?.contentEquals(jOld) == true)
        j.assertStatus(j.retiringOwner(), StoredOccasionRightStatus.REVALIDATION_REQUIRED)
        trace("ENTITLEMENT DEVICE REAL RETENTION INTERRUPTED PUBLICATION KEEPS BOTH")

        val k = fixture(900011)
        check(k.retiringFence.markerCount() == 0)
        val kOwner = k.retiringOwner()
        k.submit(authority, kOwner, 1, denied = true)
        k.interruptRetirement = true
        k.submit(authority, kOwner, 2)
        check(k.retiringFence.markerCount() == 2 && k.retiringFence.readFloor()?.sequence == 2L)
        k.interruptRetirement = false
        k.assertStatus(kOwner, StoredOccasionRightStatus.OWNED, true)
        check(k.retiringFence.markerCount() == 2) // Offline read must not retry.
        k.submit(authority, kOwner, 2)
        check(k.retiringFence.markerCount() == 1 && k.retiringFence.readFloor()?.sequence == 2L)
        k.assertStatus(kOwner, StoredOccasionRightStatus.OWNED, true)
        trace("ENTITLEMENT DEVICE REAL RETENTION OPTIONAL FAILURE / FRESH RETRY OK")

        val l = fixture(900012)
        check(l.retiringFence.markerCount() == 0)
        val lOwner = l.retiringOwner()
        for (sequence in 1L..9L) {
            l.submit(authority, lOwner, sequence, denied = sequence % 2L == 0L)
            check(l.retiringFence.markerCount() == 1 && l.retiringFence.readFloor()?.sequence == sequence)
        }
        l.submit(authority, lOwner, 9)
        l.assertStatus(lOwner, StoredOccasionRightStatus.OWNED, true)
        check(l.retiringFence.markerCount() == 1)
        check(e.fence().markerCount() == 2 && f.fence().markerCount() == 2 &&
            g.fence().markerCount() == 3 && h.fence().markerCount() == 1 &&
            i.retiringFence.markerCount() == 1 && j.retiringFence.markerCount() == 2 &&
            k.retiringFence.markerCount() == 1 &&
            crypto.publicKeyFingerprint(requireNotNull(openKey()).publicKeySpki()) == fingerprint)
        trace("ENTITLEMENT DEVICE REAL RETENTION BOUNDED / OTHER SCOPES / IDENTITY OK")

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

        val e = fixture(900005)
        check(e.fence().markerCount() == 2)
        val oldE = decodeStoredOccasionDecision(e.expected, requireNotNull(e.storage.readRecord()), e.verifier)
        check(oldE.decision.decisionSequence == 1L && oldE.decision.check == PaidEntitlementCheck.CONFIRMED_OWNED)
        check(e.storage.readAnchor()?.contentEquals(requireNotNull(e.storage.readRecord())) == true)
        check(e.fence().readFloor()?.matches(
            ScopedPaidOccasionDecision(e.expected, 2, PaidEntitlementCheck.CONFIRMED_DENIED)) == true)
        e.assertStatus(e.owner(independent = true), StoredOccasionRightStatus.REVALIDATION_REQUIRED)
        trace("ENTITLEMENT DEVICE REOPEN REAL FENCE WHOLE FILE PAIR ROLLBACK REFUSED")
        val f = fixture(900006)
        check(f.fence().markerCount() == 2)
        val oldF = decodeStoredOccasionDecision(f.expected, requireNotNull(f.storage.readRecord()), f.verifier)
        check(oldF.decision.decisionSequence == 1L && oldF.decision.check == PaidEntitlementCheck.CONFIRMED_OWNED)
        check(f.storage.readAnchor()?.contentEquals(requireNotNull(f.storage.readRecord())) == true)
        check(f.fence().readFloor()?.matches(
            ScopedPaidOccasionDecision(f.expected, 2, PaidEntitlementCheck.CONFIRMED_DENIED)) == true)
        f.assertStatus(f.owner(independent = true), StoredOccasionRightStatus.REVALIDATION_REQUIRED)
        trace("ENTITLEMENT DEVICE REOPEN REAL FENCE FIRST FILE FAILURE REFUSED")
        val g = fixture(900007)
        check(g.fence().markerCount() == 3 && g.fence().readFloor()?.sequence == 3L)
        g.assertStatus(g.owner(independent = true), StoredOccasionRightStatus.OWNED, true)
        trace("ENTITLEMENT DEVICE REOPEN REAL FENCE RESTORED OWNED / OFFLINE KEY PROOF OK")
        val h = fixture(900008)
        check(h.fence().markerCount() == 1)
        h.assertStatus(h.owner(independent = true), StoredOccasionRightStatus.SUSPENDED)
        trace("ENTITLEMENT DEVICE REOPEN REAL FENCE DENIAL / SEPARATE SCOPE OK")

        // No new authority, mutation or retirement during cold reopen.
        val i = fixture(900009)
        check(i.retiringFence.markerCount() == 1 && i.retiringFence.readFloor()?.sequence == 2L)
        i.assertStatus(i.retiringOwner(), StoredOccasionRightStatus.REVALIDATION_REQUIRED)
        trace("ENTITLEMENT DEVICE REOPEN REAL RETENTION OLD PAIR REFUSED")
        val j = fixture(900010)
        check(j.retiringFence.markerCount() == 2 && j.retiringFence.readFloor()?.sequence == 2L)
        j.assertStatus(j.retiringOwner(), StoredOccasionRightStatus.REVALIDATION_REQUIRED)
        check(j.retiringFence.markerCount() == 2)
        trace("ENTITLEMENT DEVICE REOPEN REAL RETENTION INTERRUPTED PAIR REFUSED")
        val k = fixture(900011)
        check(k.retiringFence.markerCount() == 1 && k.retiringFence.readFloor()?.sequence == 2L)
        k.assertStatus(k.retiringOwner(), StoredOccasionRightStatus.OWNED, true)
        val l = fixture(900012)
        check(l.retiringFence.markerCount() == 1 && l.retiringFence.readFloor()?.sequence == 9L)
        l.assertStatus(l.retiringOwner(), StoredOccasionRightStatus.OWNED, true)
        check(k.retiringFence.markerCount() == 1 && l.retiringFence.markerCount() == 1)
        trace("ENTITLEMENT DEVICE REOPEN REAL RETENTION OWNED / BOUNDED / OFFLINE PROOF OK")
    }
}
