package org.syriacplatform.content.library

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.URI
import java.security.cert.Certificate
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RemoteOccasionWorkerTransportTest {
    private val worker = "syriacplatform-sandbox-grants.fixture.workers.dev"
    private val endpoint = URI("https://$worker/v1/download-grants")
    private val token = "d".repeat(64)
    private val body = "{}".encodeToByteArray()
    private val reply = "{}".encodeToByteArray()

    private class FakeConnection(
        uri: URI, private val status: Int, private val bytes: ByteArray,
        private val headers: Map<String, String>
    ) : HttpsURLConnection(uri.toURL()) {
        val sent = ByteArrayOutputStream()
        var openedBody = false
        var disconnected = false
        override fun connect() {}
        override fun disconnect() { disconnected = true }
        override fun usingProxy() = false
        override fun getCipherSuite() = "fixture"
        override fun getLocalCertificates(): Array<Certificate>? = null
        override fun getServerCertificates(): Array<Certificate>? = null
        override fun getOutputStream(): OutputStream = sent
        override fun getInputStream(): InputStream {
            openedBody = true
            return ByteArrayInputStream(bytes)
        }
        override fun getResponseCode(): Int = status
        override fun getHeaderField(name: String?): String? = name?.let { headers[it] }
    }

    private val goodHeaders = mapOf(
        "Content-Type" to "application/json; charset=utf-8",
        "Cache-Control" to "no-store, private"
    )

    @Test
    fun pinnedPostAndBoundedSuccessfulResponse() = runTest {
        val http = FakeConnection(endpoint, 200, reply, goodHeaders + ("Content-Length" to "2"))
        val statuses = mutableListOf<Int>()
        val transport = AndroidSandboxWorkerGrantTransport(worker, { statuses.add(it) }) {
            assertEquals(endpoint, it)
            http
        }
        assertContentEquals(reply, transport.post(body, token))
        assertEquals("POST", http.requestMethod)
        assertEquals("Bearer $token", http.getRequestProperty("Authorization"))
        assertEquals("identity", http.getRequestProperty("Accept-Encoding"))
        assertFalse(http.instanceFollowRedirects)
        assertFalse(http.useCaches)
        assertContentEquals(body, http.sent.toByteArray())
        assertEquals(listOf(200), statuses)
        assertTrue(http.disconnected)
        println("R2 WORKER PINNED HTTPS POST / EXACT BODY OK")
    }

    @Test
    fun refusedStatusesNeverReadBodyAndDisconnect() = runTest {
        for (code in listOf(301, 302, 307, 308, 401, 403, 503)) {
            val http = FakeConnection(endpoint, code, reply, goodHeaders)
            val statuses = mutableListOf<Int>()
            val transport = AndroidSandboxWorkerGrantTransport(worker, { statuses.add(it) }) { http }
            val error = assertFailsWith<IOException> { transport.post(body, token) }
            assertEquals("Sandbox Worker HTTPS request rejected.", error.message)
            assertEquals(listOf(code), statuses)
            assertFalse(http.openedBody)
            assertTrue(http.disconnected)
        }
        println("R2 WORKER REDIRECT / UNAUTHORIZED / DISABLED RESPONSE REFUSED")
    }

    @Test
    fun refuseInvalidEncodingHeadersAndOversizedBody() = runTest {
        val connections = listOf(
            FakeConnection(endpoint, 200, reply, emptyMap()),
            FakeConnection(endpoint, 200, reply, goodHeaders - "Cache-Control"),
            FakeConnection(endpoint, 200, reply, goodHeaders + ("Content-Encoding" to "gzip")),
            FakeConnection(endpoint, 200, reply, goodHeaders + ("Content-Length" to "8193")),
            FakeConnection(endpoint, 200, reply, goodHeaders + ("Content-Length" to "3")),
            FakeConnection(endpoint, 200, ByteArray(8193), goodHeaders),
            FakeConnection(endpoint, 200, byteArrayOf(), goodHeaders)
        )
        for (http in connections) {
            val transport = AndroidSandboxWorkerGrantTransport(worker) { http }
            assertFailsWith<IOException> { transport.post(body, token) }
            assertTrue(http.disconnected)
        }
        println("R2 WORKER HEADER / SIZE / ENCODING REJECTION OK")
    }
}
