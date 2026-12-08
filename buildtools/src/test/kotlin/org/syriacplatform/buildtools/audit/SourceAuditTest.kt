package org.syriacplatform.buildtools.audit

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SourceAuditTest {
    @Test
    fun combinesAllFourLayersInOrderWithoutChangingFiles() {
        val dir = Files.createTempDirectory("combined-source-audit")
        try {
            val item = dir.resolve("ExistsIn.csv")
            val content = "ID,PrayerN\n1,99\n1,99\n"
            Files.writeString(item, content)
            Files.writeString(dir.resolve("Prayers.csv"), "PrayerN\n2\n")
            Files.writeString(dir.resolve("Notes.csv"), "NoteN,publicationStatus\n1,ARCHIVE\n")
            val report = SourceAudit().audit(dir, SourceExportProfile.SHHIMO)
            val rules = report.issues.map { it.ruleId }
            val inventory = rules.indexOf("SOURCE_REQUIRED_FILE_MISSING")
            val identity = rules.indexOf("SOURCE_ID_DUPLICATE")
            val reference = rules.indexOf("SOURCE_REFERENCE_MISSING")
            val semantic = rules.indexOf("SOURCE_NOTE_NOT_PUBLISHED")
            assertTrue(inventory >= 0 && identity > inventory && reference > identity && semantic > reference)
            assertTrue(report.hasErrors)
            assertEquals(content, Files.readString(item))
        } finally {
            dir.toFile().deleteRecursively()
        }
    }

    @Test
    fun missingDirectoryProducesOneInventoryError() {
        val dir = Files.createTempDirectory("missing-source-audit")
        try {
            val report = SourceAudit().audit(dir.resolve("absent"), SourceExportProfile.OCCASION)
            assertEquals("SOURCE_DIRECTORY_MISSING", report.issues.single().ruleId)
        } finally {
            dir.toFile().deleteRecursively()
        }
    }
}
