package org.syriacplatform.buildtools.packagebuilder

import java.nio.file.Files
import kotlin.test.*

class PackageTraceabilityTest {
    @Test fun fingerprintTracksContentAndMediaButNotManifest() {
        val root = Files.createTempDirectory("package-traceability")
        try {
            Files.createDirectories(root.resolve("content"))
            Files.createDirectories(root.resolve("media"))
            Files.writeString(root.resolve("content/book-daily-navigation.json"),"first")
            Files.writeString(root.resolve("media/a.mp3"),"audio")
            val first = PackageTraceability.contentVersion(root)
            Files.writeString(root.resolve("manifest.json"),"metadata")
            assertEquals(first,PackageTraceability.contentVersion(root))
            Files.writeString(root.resolve("media/a.mp3"),"Audio")
            assertNotEquals(first,PackageTraceability.contentVersion(root))
            Files.writeString(root.resolve("media/a.mp3"),"audio")
            assertEquals(first,PackageTraceability.contentVersion(root))
            Files.writeString(root.resolve("content/book-daily-navigation.json"),"second")
            assertNotEquals(first,PackageTraceability.contentVersion(root))
        } finally { root.toFile().deleteRecursively() }
    }
}
