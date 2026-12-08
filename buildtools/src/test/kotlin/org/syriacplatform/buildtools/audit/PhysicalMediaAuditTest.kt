package org.syriacplatform.buildtools.audit

import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class PhysicalMediaAuditTest {
    @Test
    fun readableFileAndWindowsRelativePathAreAccepted() = fixture { d, root ->
        Files.createDirectory(root.resolve("audio"))
        Files.writeString(root.resolve("audio/a.mp3"), "sample")
        rows(d, "1,AUDIO,audio\\a.mp3\n")
        assertFalse(PhysicalMediaAudit().audit(d, root).hasErrors)
        assertEquals(0, PhysicalMediaAudit().audit(d, root).summary.total)
    }
    @Test
    fun missingEmptyAndDirectoryAreReported() = fixture { d, root ->
        Files.createFile(root.resolve("empty.mp3"))
        Files.createDirectory(root.resolve("folder"))
        rows(d, "1,AUDIO,missing.mp3\n2,AUDIO,empty.mp3\n3,AUDIO,folder\n")
        assertEquals(setOf("MEDIA_PHYSICAL_FILE_MISSING", "MEDIA_PHYSICAL_FILE_EMPTY", "MEDIA_PHYSICAL_NOT_FILE"),
            PhysicalMediaAudit().audit(d, root).issues.map { it.ruleId }.toSet())
    }
    @Test
    fun unsafePathsAreRejected() = fixture { d, root ->
        rows(d, "1,AUDIO,../a.mp3\n2,AUDIO,C:/a.mp3\n3,AUDIO,/a.mp3\n4,AUDIO,C:a.mp3\n")
        assertEquals(4, PhysicalMediaAudit().audit(d, root).summary.errors)
    }
    @Test
    fun unusualExtensionIsOnlyWarning() = fixture { d, root ->
        Files.writeString(root.resolve("a.jpg"), "sample")
        rows(d, "1,AUDIO,a.jpg\n2,NOTATION,a.jpg\n")
        val report = PhysicalMediaAudit().audit(d, root)
        assertFalse(report.hasErrors)
        assertEquals(1, report.summary.warnings)
    }
    @Test
    fun missingRootIsReported() = fixture { d, root ->
        assertEquals("MEDIA_LIBRARY_UNAVAILABLE",
            PhysicalMediaAudit().audit(d, root.resolve("missing")).issues.single().ruleId)
    }
    private fun rows(d: Path, rows: String) {
        Files.writeString(d.resolve("MediaAsset.csv"), "MediaAssetID,MediaType,SourceRelativePath\n" + rows)
    }
    private fun fixture(block: (Path, Path) -> Unit) {
        val d = Files.createTempDirectory("physical-media-audit")
        try { block(d, Files.createDirectory(d.resolve("library"))) }
        finally { d.toFile().deleteRecursively() }
    }
}
