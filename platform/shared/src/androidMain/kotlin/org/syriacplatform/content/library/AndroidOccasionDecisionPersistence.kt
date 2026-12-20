package org.syriacplatform.content.library

import android.content.Context
import android.util.AtomicFile
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.security.MessageDigest

/**
 * Isolated Android storage adapter, not wired into either app.
 * No-backup directory, per-scope hashed names, bounded reads, AtomicFile
 * publication and read-back. No raw purchase proof/secret or unsigned
 * ownership flags are stored. Not a hardware monotonic counter. Single
 * coordinator/process owner, background I/O; actual Android tests pending.
 */
internal class AndroidOccasionDecisionPersistence(
    context: Context,
    expected: PaidOccasionInstallationScope
) : OccasionDecisionPersistence {
    private val directory = File(context.noBackupFilesDir, "occasion-entitlements-v1")
    // Stable scope identity only; the fixed fixture decision/nonce participates
    // in the hash domain, is NOT an actual signed stored decision.
    private val scopeName = entitlementBytesHex(MessageDigest.getInstance("SHA-256").digest(
        occasionEntitlementPayload(ScopedPaidOccasionDecision(expected, 1,
            PaidEntitlementCheck.CONFIRMED_DENIED), "0".repeat(64))))
    private val anchor = AtomicFile(File(directory, "$scopeName.anchor"))
    private val record = AtomicFile(File(directory, "$scopeName.record"))

    override fun readAnchor(): ByteArray? = read(anchor)
    override fun readRecord(): ByteArray? = read(record)
    override fun writeAnchorAtomically(bytes: ByteArray) = write(anchor, bytes)
    override fun writeRecordAtomically(bytes: ByteArray) = write(record, bytes)

    private fun read(file: AtomicFile): ByteArray? {
        val stream = try {
            file.openRead()
        } catch (error: FileNotFoundException) {
            val base = file.baseFile
            // A stranded sidecar or existing inaccessible file is not absence.
            if (base.exists() || File(base.path + ".bak").exists() ||
                File(base.path + ".new").exists() || (directory.exists() && !directory.isDirectory)) throw error
            return null
        }
        return stream.use { input ->
            // Cap even if an unexpected/corrupt file is much larger.
            val buffer = ByteArray(MAX_STORED_OCCASION_DECISION_BYTES + 1)
            var used = 0
            while (used < buffer.size) {
                val count = input.read(buffer, used, buffer.size - used)
                if (count < 0) break
                if (count == 0) throw IOException("Entitlement record read stalled.")
                used += count
            }
            buffer.copyOf(used)
        }
    }

    private fun write(file: AtomicFile, bytes: ByteArray) {
        require(bytes.size in 1..MAX_STORED_OCCASION_DECISION_BYTES) { "Entitlement record size limit." }
        if (!directory.isDirectory && !directory.mkdirs() && !directory.isDirectory) {
            throw IOException("Entitlement storage unavailable.")
        }
        val stream = file.startWrite()
        try {
            stream.write(bytes)
            stream.fd.sync()
        } catch (error: Throwable) {
            file.failWrite(stream)
            throw error
        }
        // Android AtomicFile may report a failure only through logs. Check
        // exact read-back explicitly before returning a successful publication.
        file.finishWrite(stream)
        if (read(file)?.contentEquals(bytes) != true) throw IOException("Entitlement publication not confirmed.")
    }
}
