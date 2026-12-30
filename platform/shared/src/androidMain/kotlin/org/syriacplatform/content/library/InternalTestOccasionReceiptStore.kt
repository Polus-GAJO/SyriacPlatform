package org.syriacplatform.content.library

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.system.Os
import android.system.OsConstants
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.nio.file.StandardOpenOption.WRITE
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey
import kotlinx.serialization.json.JsonObject

/** Distinct test ordering. A source change at the same sequence is
 * conservatively refused. An old test-owned statement cannot replace a
 * newer denial. This floor never enters the production entitlement fence. */
internal data class InternalTestFloor(val sequence: Long, val verdict: InternalTestVerdict, val sourceId: String) {
    init { require(sequence in 1L..9007199254740991L && internalTestNonce(sourceId)) }
    fun permits(next: InternalTestFloor): Boolean =
        next.sequence > sequence || next == this
}
private fun InternalTestDecision.floor() = InternalTestFloor(sequence, verdict, sourceId)

internal interface InternalTestReceiptPersistence {
    fun read(): JsonObject?
    fun readFloor(): InternalTestFloor?
    /** Durable checkpoint BEFORE receipt publication. Never move backwards. */
    fun publishFloor(next: InternalTestFloor)
    fun write(proof: JsonObject)
}

/** Offline access is only an isolated test observation during the signed
 * lease. It is not permanent customer ownership. Key possession, current
 * floor and signed record are independently checked on every local read.
 * Ambiguous/partial writes fail closed; a fresh valid server observation
 * at the exact same or higher frontier can recover without deleting state. */
internal class InternalTestReceiptStore(
    private val verifier: InternalTestProofVerifier,
    private val persistence: InternalTestReceiptPersistence,
    private val openKey: () -> OccasionInstallationKeySigner?,
    private val identityPinned: () -> Boolean,
    private val now: () -> Long = System::currentTimeMillis,
    private val crypto: OccasionInstallationProofCrypto = AndroidOccasionInstallationProofCrypto
) {
    private fun prove(): Boolean {
        if (!identityPinned()) return false
        val signer = openKey() ?: return false
        val key = signer.publicKeySpki()
        if (crypto.publicKeyFingerprint(key) != verifier.fingerprint) return false
        val nonce = crypto.newChallenge()
        if (nonce.size != 32) return false
        val message = "SyriacPlatform/Occasions/InternalTestLocalPossession/v1\n".encodeToByteArray() + nonce
        return crypto.verify(key, message, signer.signInstallationProof(message))
    }

    @Synchronized
    fun accept(observed: InternalTestDecision): Boolean = try {
        require(prove())
        val expected = verifier.decision(observed.proof, observed.requestNonce, now())
        val previousFloor = persistence.readFloor()
        val previousProof = persistence.read()
        if (previousProof != null) {
            val previous = verifier.decision(previousProof, null, now(), allowExpiredForOrdering = true)
            // The receipt may be behind a floor after an interrupted write,
            // but a receipt ahead of its floor indicates inconsistent state.
            require(previousFloor != null && previous.floor().permits(previousFloor))
            require(previous.floor().permits(expected.floor()))
        }
        require(previousFloor?.permits(expected.floor()) != false)
        persistence.publishFloor(expected.floor())
        require(persistence.readFloor() == expected.floor())
        persistence.write(expected.proof)
        require(persistence.readFloor() == expected.floor() && persistence.read() == expected.proof)
        true
    } catch (_: Exception) {
        false
    }

    @Synchronized
    fun current(): InternalTestDecision? = try {
        if (!prove()) null else persistence.read()?.let { raw ->
            verifier.decision(raw, null, now()).takeIf { persistence.readFloor() == it.floor() }
        }
    } catch (_: Exception) { null }

    /** A pristine state can display purchase; an uncertain cache must not be
     * treated as pristine (verify first instead of opening another checkout). */
    @Synchronized
    fun access(): RemoteOccasionReadAccess = try {
        if (!prove() || now() >= verifier.leaseExpiresAtMs) RemoteOccasionReadAccess.REVALIDATION_REQUIRED
        else {
            val floor = persistence.readFloor()
            val raw = persistence.read()
            if (floor == null && raw == null) RemoteOccasionReadAccess.UNKNOWN
            else when (current()?.verdict) {
                InternalTestVerdict.TEST_OWNED -> RemoteOccasionReadAccess.OWNED
                InternalTestVerdict.TEST_DENIED -> RemoteOccasionReadAccess.SUSPENDED
                null -> RemoteOccasionReadAccess.REVALIDATION_REQUIRED
            }
        }
    } catch (_: Exception) { RemoteOccasionReadAccess.REVALIDATION_REQUIRED }
}

/** Android private file plus independent non-exportable marker aliases.
 * Per pinned test key/lease/installation namespace: no production cache,
 * no backup, no software fallback. A marker is not a trusted wall clock or
 * a hardware monotonic counter; complete OS compromise/reset is out of scope. */
internal class AndroidInternalTestReceiptPersistence(
    context: Context,
    private val namespace: String
) : InternalTestReceiptPersistence {
    private val app = requireNotNull(context.applicationContext)
    private val base = app.noBackupFilesDir.toPath().resolve(ROOT_NAME)
    private val directory = base.resolve(namespace)
    private val file = directory.resolve("signed-test-decision.json")
    private val prefix = MARKER_PREFIX + namespace + "."
    private val suffix = Regex("([1-9][0-9]{0,15})\\.([od])\\.([a-f0-9]{64})")

    companion object {
        const val ROOT_NAME = "occasion-internal-test-receipts-v1"
        private const val MARKER_PREFIX = "syriacplatform.occasions.internaltest.fence.v1."
        private const val PROVIDER = "AndroidKeyStore"
        private const val MAX_MARKERS = 32
        private fun keys() = KeyStore.getInstance(PROVIDER).apply { load(null) }
        fun hasAnyMarker(): Boolean {
            val names = keys().aliases()
            while (names.hasMoreElements()) if (names.nextElement().startsWith(MARKER_PREFIX)) return true
            return false
        }
        fun namespace(fp: String, receiptPin: String, expires: Long): String {
            require(internalTestFingerprint(fp) && internalTestFingerprint(receiptPin) && expires > 0)
            return internalTestSha("InternalTestLocalCache/v1\n$fp\n$receiptPin\n$expires".encodeToByteArray())
        }
    }

    init { require(internalTestNonce(namespace)) }

    private fun sync(path: Path) {
        val descriptor = Os.open(path.toString(), OsConstants.O_RDONLY, 0)
        try { check(OsConstants.S_ISDIR(Os.fstat(descriptor).st_mode)); Os.fsync(descriptor) }
        finally { Os.close(descriptor) }
    }
    private fun requireDirectories(create: Boolean): Boolean {
        val parent = app.noBackupFilesDir.toPath()
        require(Files.isDirectory(parent, NOFOLLOW_LINKS))
        for (path in listOf(base, directory)) {
            if (Files.notExists(path, NOFOLLOW_LINKS)) {
                if (!create) return false
                Files.createDirectory(path)
                sync(requireNotNull(path.parent))
            }
            require(Files.isDirectory(path, NOFOLLOW_LINKS))
        }
        return true
    }

    private fun alias(floor: InternalTestFloor): String =
        prefix + floor.sequence + "." + (if (floor.verdict == InternalTestVerdict.TEST_OWNED) "o" else "d") + "." + floor.sourceId

    private fun requireKey(store: KeyStore, name: String) {
        val key = store.getKey(name, null)
        check(key is SecretKey && key.encoded == null && key.algorithm.equals(KeyProperties.KEY_ALGORITHM_HMAC_SHA256, true))
        val challenge = AndroidOccasionInstallationProofCrypto.newChallenge()
        check(Mac.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256).run { init(key); doFinal(challenge) }.size == 32)
    }

    private fun markers(): Set<InternalTestFloor> {
        val store = keys()
        val names = store.aliases()
        val result = mutableSetOf<InternalTestFloor>()
        while (names.hasMoreElements()) {
            val name = names.nextElement()
            if (!name.startsWith(prefix)) continue
            check(result.size < MAX_MARKERS)
            val match = requireNotNull(suffix.matchEntire(name.removePrefix(prefix)))
            val floor = InternalTestFloor(match.groupValues[1].toLong(),
                if (match.groupValues[2] == "o") InternalTestVerdict.TEST_OWNED else InternalTestVerdict.TEST_DENIED,
                match.groupValues[3])
            requireKey(store, name)
            check(result.add(floor))
        }
        return result
    }
    override fun readFloor(): InternalTestFloor? {
        val all = markers()
        val max = all.maxOfOrNull { it.sequence } ?: return null
        return all.single { floor -> floor.sequence == max }
    }

    override fun publishFloor(next: InternalTestFloor) {
        requireDirectories(true)
        val previous = readFloor()
        require(previous?.permits(next) != false)
        if (previous == next) return
        val before = markers()
        require(before.size < MAX_MARKERS)
        val name = alias(next)
        require(!keys().containsAlias(name))
        KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256, PROVIDER).apply {
            init(KeyGenParameterSpec.Builder(name, KeyProperties.PURPOSE_SIGN).setKeySize(256)
                .setUserAuthenticationRequired(false).build())
        }.generateKey()
        check(markers() == before + next && readFloor() == next)
        // Retain all marks during the bounded single-test lease.
    }

    override fun read(): JsonObject? {
        if (!requireDirectories(false) || Files.notExists(file, NOFOLLOW_LINKS)) return null
        require(Files.isRegularFile(file, NOFOLLOW_LINKS) && Files.size(file) in 1L..8192L)
        val buffer = ByteArray(8193)
        var used = 0
        Files.newInputStream(file, NOFOLLOW_LINKS).use { stream ->
            while (used < buffer.size) {
                val n = stream.read(buffer, used, buffer.size - used)
                if (n < 0) break
                require(n > 0)
                used += n
            }
        }
        return internalTestJson(buffer.copyOf(used))
    }
    override fun write(proof: JsonObject) {
        requireDirectories(true)
        val bytes = proof.toString().encodeToByteArray()
        require(bytes.size in 1..8192)
        val temp = Files.createTempFile(directory, "signed-test-", ".tmp")
        try {
            FileChannel.open(temp, WRITE, NOFOLLOW_LINKS).use { channel ->
                val buffer = ByteBuffer.wrap(bytes)
                while (buffer.hasRemaining()) check(channel.write(buffer) > 0)
                channel.force(true)
            }
            Files.move(temp, file, ATOMIC_MOVE, REPLACE_EXISTING)
            sync(directory)
        } finally { Files.deleteIfExists(temp) }
    }
}
