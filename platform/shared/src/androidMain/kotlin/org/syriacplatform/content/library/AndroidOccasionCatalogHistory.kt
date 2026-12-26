package org.syriacplatform.content.library

import android.content.Context
import android.util.AtomicFile
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException

/** Versioned binary framing; no key material/token persisted. Public publisher
 * signatures and exact payloads only, in Android's app-private no-backup root.
 * Ordinary app storage is not a hardware anti-rollback counter. A whole-file
 * rollback above the configured trusted floor is not detectable offline. */
internal class AndroidOccasionCatalogHistoryStore(context: Context, channel: DistributionChannel, correctedNetworkFixture: Boolean = false) {
    init { require(!correctedNetworkFixture || channel == DistributionChannel.SANDBOX &&
        isNetworkCommerceFixtureHost(context)) }
    private val root = File(context.noBackupFilesDir, if (correctedNetworkFixture) "occasion-commerce-catalog-v2" else "occasion-commerce-catalog-v1")
    private val file = AtomicFile(File(root, channel.name.lowercase() + ".history"))

    fun read(): List<OccasionCatalogEnvelope>? = readBytes()?.let(::decodeOccasionHistory)

    /** Caller is the single serialized owner; validate full candidate before
     * this durable commit. Read-back prevents false-positive AtomicFile success. */
    fun write(envelopes: List<OccasionCatalogEnvelope>) {
        val bytes = encodeOccasionHistory(envelopes)
        if (!root.isDirectory && !root.mkdirs() && !root.isDirectory) throw IOException("Catalog storage unavailable.")
        val stream = file.startWrite()
        try {
            stream.write(bytes)
            stream.fd.sync()
        } catch (failure: Throwable) {
            file.failWrite(stream)
            throw failure
        }
        file.finishWrite(stream)
        if (readBytes()?.contentEquals(bytes) != true) throw IOException("Catalog publication not confirmed.")
    }

    private fun readBytes(): ByteArray? {
        val stream = try { file.openRead() }
        catch (failure: FileNotFoundException) {
            val base = file.baseFile
            if (base.exists() || File(base.path + ".bak").exists() ||
                File(base.path + ".new").exists() || (root.exists() && !root.isDirectory)) throw failure
            return null
        }
        return stream.use { input ->
            val out = ByteArrayOutputStream()
            val chunk = ByteArray(65536)
            while (true) {
                val n = input.read(chunk, 0, minOf(chunk.size, MAX_OCCASION_HISTORY_BYTES + 1 - out.size()))
                if (n < 0) break
                require(n > 0 && out.size() + n <= MAX_OCCASION_HISTORY_BYTES)
                out.write(chunk, 0, n)
            }
            out.toByteArray()
        }
    }
}

private const val CATALOG_HISTORY_MAGIC = 0x534f4331

internal fun encodeOccasionHistory(envelopes: List<OccasionCatalogEnvelope>): ByteArray {
    require(envelopes.size in 1..MAX_OCCASION_CATALOG_HISTORY)
    val out = ByteArrayOutputStream()
    DataOutputStream(out).use { data ->
        data.writeInt(CATALOG_HISTORY_MAGIC)
        data.writeInt(envelopes.size)
        for (envelope in envelopes) {
            val fields = listOf(envelope.keyId.encodeToByteArray(), envelope.payload(), envelope.signature())
            for (bytes in fields) {
                require(out.size().toLong() + 4 + bytes.size <= MAX_OCCASION_HISTORY_BYTES)
                data.writeInt(bytes.size)
                data.write(bytes)
            }
        }
    }
    return out.toByteArray()
}

internal fun decodeOccasionHistory(bytes: ByteArray): List<OccasionCatalogEnvelope> {
    require(bytes.size in 1..MAX_OCCASION_HISTORY_BYTES)
    return DataInputStream(ByteArrayInputStream(bytes)).use { data ->
        require(data.readInt() == CATALOG_HISTORY_MAGIC)
        val size = data.readInt()
        require(size in 1..MAX_OCCASION_CATALOG_HISTORY)
        fun field(min: Int, max: Int): ByteArray {
            val n = data.readInt()
            require(n in min..max && n <= data.available())
            return ByteArray(n).also { data.readFully(it) }
        }
        val entries = List(size) {
            OccasionCatalogEnvelope(field(1, 64).decodeToString(throwOnInvalidSequence = true),
                field(1, 2 * 1024 * 1024), field(8, 80))
        }
        require(data.read() == -1)
        entries
    }
}
