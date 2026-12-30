package org.syriacplatform.content.library

import android.content.Context
import android.system.Os
import android.system.OsConstants
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.StandardOpenOption.CREATE_NEW
import java.nio.file.StandardOpenOption.WRITE

/** Testable local enrollment policy. Neither a key nor its public pin is an
 * entitlement. An existing key without a pin may resume an interrupted first
 * enrollment ONLY with explicit action and no other protected commerce state. */
internal class ProductionInstallationEnrollment(
    private val openVerifiedKey: () -> String?,
    private val createVerifiedKey: () -> String,
    private val readPin: () -> String?,
    private val writeNewPin: (String) -> Unit,
    private val pristine: () -> Boolean
) {
    private fun exact(value: String) = value.also { require(Regex("sha256:[a-f0-9]{64}").matches(it)) }

    fun prepare(explicitEnrollment: Boolean): String? {
        val pin = readPin()?.let(::exact)
        val existing = openVerifiedKey()?.let(::exact)
        if (pin != null) {
            check(existing == pin) { "Production installation identity unavailable or changed." }
            return pin
        }
        check(pristine()) { "Existing commerce state has no installation pin." }
        if (!explicitEnrollment) return null
        val identity = existing ?: exact(createVerifiedKey())
        check(openVerifiedKey() == identity && readPin() == null && pristine())
        writeNewPin(identity)
        check(readPin() == identity && openVerifiedKey() == identity)
        return identity
    }
}

/** Explicit, serialized, non-exportable installation identity. Never reset,
 * migrate or delete a key, pin, archive or signed decision. A partially written
 * or inaccessible pin refuses use. Reinstall with genuinely clean app state
 * can establish a separate identity, but only the authority restores rights. */
internal object AndroidProductionInstallationEnrollment {
    private const val PIN = "occasion-commerce-installation-production-v1"
    private val otherState = listOf(
        "occasion-commerce-catalog-v1", "occasion-commerce-catalog-v2",
        "occasion-commerce-runtime-production-v1", "occasion-entitlements-v1",
        "occasion-commerce-runtime-sandbox-v1", "occasion-commerce-runtime-sandbox-v2",
        "occasion-network-fixture-config-v1", "occasion-network-fixture-config-v2",
        "occasion-checkout-one-attempt-v1", "occasion-internal-test-checkout-v1",
        AndroidInternalTestReceiptPersistence.ROOT_NAME
    )
    private val crypto = AndroidOccasionInstallationProofCrypto

    private fun verifiedFingerprint(signer: OccasionInstallationKeySigner): String {
        val spki = signer.publicKeySpki()
        val identity = crypto.publicKeyFingerprint(spki)
        val challenge = "SyriacPlatform/Occasions/ProductionLocalEnrollment/v1\n".encodeToByteArray() + crypto.newChallenge()
        check(crypto.verify(spki, challenge, signer.signInstallationProof(challenge))) { "Local key proof refused." }
        return identity
    }

    @Synchronized
    fun prepare(context: Context, policy: ProductionOccasionPlayPolicy, explicitEnrollment: Boolean): String? {
        val app = requireNotNull(context.applicationContext)
        require(isReviewedProductionOccasionHost(app, policy))
        val root = app.noBackupFilesDir.toPath()
        check(Files.isDirectory(root, NOFOLLOW_LINKS))
        val pin = root.resolve(PIN)
        fun open() = AndroidOccasionInstallationKeys.openExisting(DistributionChannel.PRODUCTION)?.let(::verifiedFingerprint)
        return ProductionInstallationEnrollment(::open,
            { verifiedFingerprint(AndroidOccasionInstallationKeys.createNew(DistributionChannel.PRODUCTION)) },
            { readPin(pin) }, { writePin(root, pin, it) },
            { otherState.all { Files.notExists(root.resolve(it), NOFOLLOW_LINKS) } &&
                !AndroidProductionDecisionMarkerStore.hasAnyProductionMarker() &&
                !AndroidInternalTestReceiptPersistence.hasAnyMarker() })
            .prepare(explicitEnrollment)
    }

    /** No mutation, no network, no key enrollment. Used by the fence; actual
     * local possession is separately checked by the entitlement coordinator. */
    fun hasPinnedIdentity(context: Context, policy: ProductionOccasionPlayPolicy, expected: String): Boolean {
        val app = requireNotNull(context.applicationContext)
        if (!isReviewedProductionOccasionHost(app, policy)) return false
        val key = AndroidOccasionInstallationKeys.openExisting(DistributionChannel.PRODUCTION) ?: return false
        return readPin(app.noBackupFilesDir.toPath().resolve(PIN)) == expected &&
            crypto.publicKeyFingerprint(key.publicKeySpki()) == expected
    }

    private fun readPin(path: Path): String? {
        if (Files.notExists(path, NOFOLLOW_LINKS)) return null
        check(Files.isRegularFile(path, NOFOLLOW_LINKS) && Files.size(path) == 71L)
        val bytes = ByteArray(72)
        var used = 0
        Files.newInputStream(path, NOFOLLOW_LINKS).use { input ->
            while (used < bytes.size) {
                val n = input.read(bytes, used, bytes.size - used)
                if (n < 0) break
                check(n > 0)
                used += n
            }
        }
        check(used == 71)
        return bytes.copyOf(used).decodeToString(throwOnInvalidSequence = true).also {
            require(Regex("sha256:[a-f0-9]{64}").matches(it))
        }
    }

    private fun writePin(root: Path, path: Path, identity: String) {
        val bytes = identity.encodeToByteArray()
        require(bytes.size == 71)
        FileChannel.open(path, CREATE_NEW, WRITE).use { channel ->
            val buffer = ByteBuffer.wrap(bytes)
            while (buffer.hasRemaining()) check(channel.write(buffer) > 0)
            channel.force(true)
        }
        val directory = Os.open(root.toString(), OsConstants.O_RDONLY, 0)
        try {
            check(OsConstants.S_ISDIR(Os.fstat(directory).st_mode))
            Os.fsync(directory)
        } finally { Os.close(directory) }
        check(readPin(path) == identity)
    }
}
