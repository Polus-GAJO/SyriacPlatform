package org.syriacplatform.packagevalidation

import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.syriacplatform.common.types.MediaAssetId
import org.syriacplatform.content.models.MediaAsset
import org.syriacplatform.packagevalidation.PackageValidationTestFixture.packageWith

class PackagedMediaFileAuditTest {
    private fun withPackage(block: (Path) -> Unit) {
        val root = Files.createTempDirectory("package-media-audit")
        try {
            Files.createDirectories(root.resolve("media"))
            block(root)
        } finally {
            root.toFile().deleteRecursively()
        }
    }
    private fun asset(path: String) = MediaAsset(MediaAssetId(1), "AUDIO", path)

    @Test
    fun validFileIsAccepted() = withPackage { root ->
        Files.write(root.resolve("media/a.mp3"), byteArrayOf(1))
        assertTrue(PackagedMediaFileAudit().audit(root, packageWith(mediaAssets = listOf(asset("media/a.mp3")))).isEmpty())
    }

    @Test
    fun missingFileIsFatal() = withPackage { root ->
        assertEquals(ValidationSeverity.FATAL, PackagedMediaFileAudit().audit(root,
            packageWith(mediaAssets = listOf(asset("media/missing.mp3")))).single().severity)
    }

    @Test
    fun emptyFileIsFatal() = withPackage { root ->
        Files.createFile(root.resolve("media/a.mp3"))
        assertEquals(ValidationSeverity.FATAL, PackagedMediaFileAudit().audit(root,
            packageWith(mediaAssets = listOf(asset("media/a.mp3")))).single().severity)
    }

    @Test
    fun traversalIsRejected() = withPackage { root ->
        assertEquals(ValidationSeverity.FATAL, PackagedMediaFileAudit().audit(root,
            packageWith(mediaAssets = listOf(asset("media/../a.mp3")))).single().severity)
    }

    @Test
    fun unregisteredFileIsWarning() = withPackage { root ->
        Files.write(root.resolve("media/extra.mp3"), byteArrayOf(1))
        assertEquals(ValidationSeverity.WARNING, PackagedMediaFileAudit().audit(root, packageWith()).single().severity)
    }

    @Test
    fun noMediaIsAllowed() = withPackage { root ->
        Files.delete(root.resolve("media"))
        assertTrue(PackagedMediaFileAudit().audit(root, packageWith()).isEmpty())
    }
}
