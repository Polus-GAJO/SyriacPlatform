package org.syriacplatform.content.library

import java.io.ByteArrayOutputStream
import java.net.URI
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal const val PRODUCTION_CATALOG_HISTORY_PATH = "/v1/catalog/history"
internal const val PRODUCTION_CATALOG_HISTORY_TYPE = "application/vnd.syriacplatform.occasion-catalog-history.v1"

/** Explicit metadata refresh only. Host and floor must come from trusted
 * production composition, never from a catalog or user input. No default
 * endpoint, no account, checkout, grant or archive transfer. A failed fetch
 * returns null without modifying local catalog storage or installed rights.
 */
internal class AndroidProductionCatalogTransport(
    private val catalogHost: String,
    private val minimumCurrentSequence: Long,
    private val openConnection: (URI) -> HttpsURLConnection = { it.toURL().openConnection() as HttpsURLConnection }
) {
    init {
        require(Regex("(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z0-9]{2,63}").matches(catalogHost))
        require(minimumCurrentSequence >= 1)
    }

    suspend fun fetchExtension(existing: List<OccasionCatalogEnvelope>): List<OccasionCatalogEnvelope>? =
        withContext(Dispatchers.IO) {
            var connection: HttpsURLConnection? = null
            try {
                val prefix = existing.toList()
                currentCoroutineContext().ensureActive()
                val http = openConnection(URI("https://$catalogHost$PRODUCTION_CATALOG_HISTORY_PATH"))
                connection = http
                http.instanceFollowRedirects = false
                http.useCaches = false
                http.connectTimeout = 10_000
                http.readTimeout = 20_000
                http.requestMethod = "GET"
                http.setRequestProperty("Accept", PRODUCTION_CATALOG_HISTORY_TYPE)
                http.setRequestProperty("Accept-Encoding", "identity")
                http.setRequestProperty("Cache-Control", "no-store")
                val started = System.nanoTime()
                if (http.responseCode != 200) return@withContext null
                require(http.getHeaderField("Content-Type") == PRODUCTION_CATALOG_HISTORY_TYPE)
                require(http.getHeaderField("Cache-Control").orEmpty().split(',').any {
                    it.trim().equals("no-store", ignoreCase = true)
                })
                val encoding = http.getHeaderField("Content-Encoding")
                require(encoding == null || encoding.equals("identity", ignoreCase = true))
                val length = http.getHeaderField("Content-Length")?.toLongOrNull()
                require(length != null && length in 1L..MAX_OCCASION_HISTORY_BYTES.toLong())
                val out = ByteArrayOutputStream()
                http.inputStream.use { input ->
                    val buffer = ByteArray(65536)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        require(System.nanoTime() - started < 90_000_000_000L)
                        val count = input.read(buffer, 0, minOf(buffer.size, length.toInt() + 1 - out.size()))
                        require(System.nanoTime() - started < 90_000_000_000L)
                        if (count < 0) break
                        require(count > 0 && out.size() + count <= length)
                        out.write(buffer, 0, count)
                    }
                }
                require(out.size().toLong() == length)
                val candidate = decodeOccasionHistory(out.toByteArray())
                AndroidProductionOccasionCatalog.authenticateExtension(prefix, candidate, minimumCurrentSequence)
                candidate
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            } finally {
                try { connection?.disconnect() } catch (_: Exception) { }
            }
        }
}
