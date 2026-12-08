package org.syriacplatform.buildtools.audit

import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MediaIdentityAuditTest {
    @Test
    fun sharedAssetAndTimingSetAreAllowed() = fixture { d ->
        write(d, "ExistsInMedia", "ExistsInMediaID,ExistsInID,MediaAssetID,Role,Sort,MediaTimingSetID,publicationStatus\n1,100,1,PERFORMANCE,1,1,PUBLISHED\n2,200,1,PERFORMANCE,1,1,ARCHIVE\n")
        assertFalse(MediaIdentityAudit().audit(d).hasErrors)
    }
    @Test
    fun archivedDuplicateAndBrokenReferenceAreReported() = fixture { d ->
        write(d, "ExistsInMedia", "ExistsInMediaID,ExistsInID,MediaAssetID,Role,Sort,MediaTimingSetID,publicationStatus\n1,100,1,PERFORMANCE,1,1,PUBLISHED\n1,200,99,PERFORMANCE,1,,ARCHIVE\n")
        val rules = MediaIdentityAudit().audit(d).issues.map { it.ruleId }
        assertEquals(listOf("MEDIA_ID_DUPLICATE", "MEDIA_REFERENCE_INVALID"), rules)
    }
    @Test
    fun missingFileAndInvalidPublicationAreReported() = fixture { d ->
        Files.delete(d.resolve("MediaSegment.csv"))
        write(d, "MelodyMedia", "MelodyMediaID,MelodyN,MediaAssetID,Role,Sort,publicationStatus\n1,999,1,RECORDING,1,DRAFT\n")
        val rules = MediaIdentityAudit().audit(d).issues.map { it.ruleId }
        assertTrue("MEDIA_FILE_MISSING" in rules)
        assertTrue("MEDIA_PUBLICATION_INVALID" in rules)
    }
    @Test
    fun duplicatePathsAreCaseInsensitive() = fixture { d ->
        write(d, "MediaAsset", "MediaAssetID,MediaType,SourceRelativePath\n1,AUDIO,a.mp3\n2,AUDIO,A.mp3\n")
        assertEquals("MEDIA_PATH_DUPLICATE", MediaIdentityAudit().audit(d).issues.single().ruleId)
    }
    private fun write(d: Path, name: String, content: String) {
        Files.writeString(d.resolve("$name.csv"), content)
    }
    private fun fixture(block: (Path) -> Unit) {
        val d = Files.createTempDirectory("media-identity-audit")
        try {
            write(d, "MediaAsset", "MediaAssetID,MediaType,SourceRelativePath\n1,AUDIO,a.mp3\n")
            write(d, "MelodyMedia", "MelodyMediaID,MelodyN,MediaAssetID,Role,Sort,publicationStatus\n")
            write(d, "ExistsInMedia", "ExistsInMediaID,ExistsInID,MediaAssetID,Role,Sort,MediaTimingSetID,publicationStatus\n")
            write(d, "MediaTimingSet", "MediaTimingSetID,MediaAssetID\n1,1\n")
            write(d, "MediaSegment", "MediaSegmentID,MediaTimingSetID\n")
            write(d, "ExistsInTextMediaSegment", "ExistsInTextMediaSegmentID,ExistsInTextID,MediaSegmentID\n")
            block(d)
        } finally { d.toFile().deleteRecursively() }
    }
}
