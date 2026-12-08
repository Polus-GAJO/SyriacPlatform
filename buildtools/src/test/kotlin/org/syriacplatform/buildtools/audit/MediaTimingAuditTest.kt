package org.syriacplatform.buildtools.audit

import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class MediaTimingAuditTest {
    @Test
    fun validMinuteBoundaryAndOverlapAreAllowed() = fixture { d ->
        segments(d, "1,1,1,59000,101000\n2,1,2,100000,123456\n3,2,1,0,1000\n")
        assertFalse(MediaTimingAudit().audit(d).hasErrors)
    }
    @Test
    fun invalidSecondsNegativeAndMalformedValuesAreReported() = fixture { d ->
        segments(d, "1,1,1,60000,101000\n2,1,2,-1,abc\n")
        assertEquals(3, MediaTimingAudit().audit(d).summary.errors)
    }
    @Test
    fun reversedEqualAndDuplicateSequenceAreReported() = fixture { d ->
        segments(d, "1,1,1,1000,1000\n2,1,1,2000,1000\n3,1,0,0,1000\n")
        assertEquals(4, MediaTimingAudit().audit(d).summary.errors)
    }
    @Test
    fun missingBoundsAndPublishedTimingAreIncomplete() = fixture { d ->
        segments(d, "1,1,1,,1000\n")
        write(d, "ExistsInMedia", "ExistsInMediaID,MediaAssetID,MediaTimingSetID,publicationStatus\n1,1,,PUBLISHED\n2,1,,ARCHIVE\n")
        val report = MediaTimingAudit().audit(d)
        assertFalse(report.hasErrors)
        assertEquals(2, report.summary.incomplete)
    }
    @Test
    fun sharedTimingIsAllowedButAssetMismatchIsNot() = fixture { d ->
        write(d, "MediaTimingSet", "MediaTimingSetID,MediaAssetID\n1,7\n")
        write(d, "ExistsInMedia", "ExistsInMediaID,MediaAssetID,MediaTimingSetID,publicationStatus\n1,7,1,PUBLISHED\n2,7,1,PUBLISHED\n3,8,1,ARCHIVE\n")
        assertEquals("MEDIA_TIMING_ASSET_MISMATCH", MediaTimingAudit().audit(d).issues.single().ruleId)
    }
    @Test
    fun missingTimingColumnsAreErrorsEvenWithoutRows() = fixture { d ->
        write(d, "MediaSegment", "MediaSegmentID,MediaTimingSetID\n")
        assertEquals(3, MediaTimingAudit().audit(d).summary.errors)
    }
    private fun segments(d: Path, rows: String) {
        write(d, "MediaSegment", "MediaSegmentID,MediaTimingSetID,Sequence,StartMs,EndMs\n" + rows)
    }
    private fun write(d: Path, name: String, content: String) {
        Files.writeString(d.resolve("$name.csv"), content)
    }
    private fun fixture(block: (Path) -> Unit) {
        val d = Files.createTempDirectory("media-timing-audit")
        try { block(d) } finally { d.toFile().deleteRecursively() }
    }
}
