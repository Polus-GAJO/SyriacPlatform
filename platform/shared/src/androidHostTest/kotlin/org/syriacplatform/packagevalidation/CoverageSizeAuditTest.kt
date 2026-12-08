package org.syriacplatform.packagevalidation

import kotlin.test.*
import org.syriacplatform.common.types.*
import org.syriacplatform.content.models.*
import org.syriacplatform.packagevalidation.PackageValidationTestFixture.packageWith
import java.nio.file.Files

class CoverageSizeAuditTest {
    @Test
    fun repeatedTextPositionsAndBlankTranslationsAreCountedSeparately() {
        val text = TextContent(TextId(1), "text", listOf(TextTranslation("ar", " "), TextTranslation("en", "translation")))
        val item = LiturgicalItem(LiturgicalItemId(1), LiturgicalItemTarget.NonMelodicText(
            listOf(TextOccurrence(TextOccurrenceId(1), text.id), TextOccurrence(TextOccurrenceId(2), text.id))))
        val report = PackageCoverageAudit(packageWith(texts = listOf(text), liturgicalItems = listOf(item))).report(null)
        assertTrue(report.any { it.startsWith("COVERAGE_UNIQUE_TRANSLATION language=en texts=1/1") })
        assertTrue(report.any { it.startsWith("COVERAGE_TRANSLATION scope=package language=en textPositions=2/2") })
        assertTrue(report.any { it.startsWith("COVERAGE_TRANSLATION scope=package language=ar textPositions=0/2") })
        assertTrue(report.any { it.startsWith("COVERAGE scope=package items=1 chants=0") })
    }

    @Test
    fun identicalMediaBytesAreCountedOnlyOnceAsRedundant() {
        val root = Files.createTempDirectory("package-size-test")
        try {
            Files.createDirectories(root.resolve("media"))
            Files.write(root.resolve("media/a.mp3"), byteArrayOf(1,2,3))
            Files.write(root.resolve("media/b.mp3"), byteArrayOf(1,2,3))
            Files.write(root.resolve("media/c.mp3"), byteArrayOf(1,2,4))
            val content = packageWith(mediaAssets = listOf(
                MediaAsset(MediaAssetId(1), "AUDIO", "media/a.mp3"),
                MediaAsset(MediaAssetId(2), "AUDIO", "media/b.mp3"),
                MediaAsset(MediaAssetId(3), "AUDIO", "media/c.mp3")))
            val report = PackageSizeAudit.report(root, content)
            assertTrue("SIZE_PACKAGE files=3 bytes=9" in report)
            assertTrue("SIZE_DUPLICATE_SUMMARY redundantBytes=3" in report)
        } finally { root.toFile().deleteRecursively() }
    }
}
