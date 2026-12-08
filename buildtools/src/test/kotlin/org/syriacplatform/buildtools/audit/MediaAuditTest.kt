package org.syriacplatform.buildtools.audit

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MediaAuditTest {
    @Test
    fun combinesIdentityTimingAndPhysicalDiagnostics() {
        val dir = Files.createTempDirectory("combined-media-audit")
        try {
            val root = Files.createDirectory(dir.resolve("library"))
            val assets = "MediaAssetID,MediaType,SourceRelativePath\n1,AUDIO,missing.mp3\n"
            Files.writeString(dir.resolve("MediaAsset.csv"), assets)
            Files.writeString(dir.resolve("MediaSegment.csv"),
                "MediaSegmentID,MediaTimingSetID,Sequence,StartMs,EndMs\n1,1,1,,1000\n")
            val report = MediaAudit().audit(dir, root)
            val rules = report.issues.map { it.ruleId }
            val identity = rules.indexOf("MEDIA_FILE_MISSING")
            val timing = rules.indexOf("MEDIA_INTERVAL_INCOMPLETE")
            val physical = rules.indexOf("MEDIA_PHYSICAL_FILE_MISSING")
            assertTrue(identity >= 0 && timing > identity && physical > timing)
            assertTrue(report.hasErrors)
            assertEquals(1, report.summary.incomplete)
            assertEquals(assets, Files.readString(dir.resolve("MediaAsset.csv")))
        } finally { dir.toFile().deleteRecursively() }
    }
}
