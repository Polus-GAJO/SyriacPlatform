package org.syriacplatform.content.library

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.URI
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Native sandbox POST only; redirects disabled, no explicit retries or URL logging. */
internal class AndroidSandboxWorkerGrantTransport(
    workerHost: String,
    private val onStatus: (Int) -> Unit = {},
    private val openConnection: (URI) -> HttpsURLConnection = {
        it.toURL().openConnection() as HttpsURLConnection
    }
) {
    private val endpoint: URI

    init {
        require(Regex("syriacplatform-sandbox-grants\\.[a-z0-9-]+\\.workers\\.dev").matches(workerHost))
        endpoint = URI("https://$workerHost/v1/download-grants")
    }

    suspend fun post(body: ByteArray, operatorToken: String): ByteArray = withContext(Dispatchers.IO) {
        var connection: HttpsURLConnection? = null
        try {
            require(body.size in 1..MAX_SANDBOX_GRANT_REQUEST_BYTES && isSandboxOperatorToken(operatorToken))
            currentCoroutineContext().ensureActive()
            val http = openConnection(endpoint)
            connection = http
            http.instanceFollowRedirects = false
            http.useCaches = false
            http.connectTimeout = 10_000
            http.readTimeout = 10_000
            http.requestMethod = "POST"
            http.doOutput = true
            http.setFixedLengthStreamingMode(body.size)
            http.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            http.setRequestProperty("Accept", "application/json")
            http.setRequestProperty("Accept-Encoding", "identity")
            http.setRequestProperty("Authorization", "Bearer $operatorToken")
            val start = System.nanoTime()
            http.outputStream.use { it.write(body) }
            val status = http.responseCode
            onStatus(status)
            require(status == 200) { "Worker request refused." }
            val type = http.getHeaderField("Content-Type").orEmpty()
            require(Regex("application/json(?:\\s*;\\s*charset=utf-8)?", RegexOption.IGNORE_CASE).matches(type))
            val cache = http.getHeaderField("Cache-Control").orEmpty()
            require(cache.split(',').any { it.trim().equals("no-store", ignoreCase = true) })
            val encoding = http.getHeaderField("Content-Encoding")
            require(encoding == null || encoding.equals("identity", ignoreCase = true))
            val length = http.getHeaderField("Content-Length")
            require(length == null || length.toLongOrNull()?.let { it in 1L..MAX_SANDBOX_GRANT_RESPONSE_BYTES.toLong() } == true)
            val out = ByteArrayOutputStream()
            http.inputStream.use { stream ->
                val buffer = ByteArray(2048)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    require(System.nanoTime() - start < 30_000_000_000L)
                    val count = stream.read(buffer, 0,
                        minOf(buffer.size, MAX_SANDBOX_GRANT_RESPONSE_BYTES + 1 - out.size()))
                    require(System.nanoTime() - start < 30_000_000_000L)
                    if (count < 0) break
                    require(count > 0 && out.size() + count <= MAX_SANDBOX_GRANT_RESPONSE_BYTES)
                    out.write(buffer, 0, count)
                }
            }
            require(out.size() > 0 && (length == null || out.size().toLong() == length.toLongOrNull()))
            out.toByteArray()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Request and response exceptions can expose the Authorization
            // header or grant. Never propagate raw causes to installer or UI.
            throw IOException("Sandbox Worker HTTPS request rejected.")
        } finally {
            // Do not allow a platform disconnect exception to expose a URL.
            try { connection?.disconnect() } catch (_: Exception) { }
        }
    }
}
