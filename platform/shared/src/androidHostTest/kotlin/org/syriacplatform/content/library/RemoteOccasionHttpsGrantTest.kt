package org.syriacplatform.content.library

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class RemoteOccasionHttpsGrantTest {
    private val hash = "a".repeat(64)
    private val host = "0".repeat(32) + ".r2.cloudflarestorage.com"
    private val path = "/syriacplatform-sandbox/occasion-370-$hash.zip"
    private val query = "X-Amz-Signature=fixture"
    private val entry = RemoteOccasionEntry(
        OccasionPackageRevision("org.syriacplatform.preview.occasion370", 370,
            "sha256:" + "b".repeat(64)),
        "sandbox-preview-370", "Test", 0, 1,
        RemoteOccasionArtifact(OccasionArchiveFormat.ZIP, "sha256:$hash", 10, 20),
        RemoteOccasionCompatibility("1", "1"), OccasionAccessType.FREE,
        RemoteOccasionAvailability.AVAILABLE
    )

    @Test
    fun acceptsOnlyExactDigestAddressedHttpsObject() {
        val raw = "https://$host$path?$query"
        assertEquals(raw, exactSandboxGrant(raw, entry).toString())
        val invalid = listOf(
            "http://$host$path?$query",
            "https://example.invalid$path?$query",
            "https://$host.example.invalid$path?$query",
            "https://evil@$host$path?$query",
            "https://$host:443$path?$query",
            "https://$host/syriacplatform-sandbox/other.zip?$query",
            "https://$host/other-bucket/occasion-370-$hash.zip?$query",
            "https://$host$path?$query#fragment",
            "https://$host$path",
            "https://$host$path?wrong=fixture",
            "https://$host$path?$query\n"
        )
        for (url in invalid) assertFailsWith<IllegalArgumentException> { exactSandboxGrant(url, entry) }
        println("R2 DEVICE HTTPS EXACT TARGET / UNSAFE URL REJECTION OK")
    }
}
