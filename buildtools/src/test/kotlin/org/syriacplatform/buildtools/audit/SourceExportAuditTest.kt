package org.syriacplatform.buildtools.audit

import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SourceExportAuditTest {
    private val audit = SourceExportAudit()

    @Test
    fun missingMembershipIsReported() = withExport { dir ->
        Files.delete(dir.resolve("OccaExis.csv"))
        val report = audit.audit(dir, SourceExportProfile.SHHIMO)
        assertTrue(report.hasErrors)
        assertTrue(report.issues.any {
            it.ruleId == "SOURCE_REQUIRED_FILE_MISSING" && it.location == "OccaExis.csv"
        })
    }

    @Test
    fun headerOnlyFilesAreNotStructuralErrors() = withExport { dir ->
        val report = audit.audit(dir, SourceExportProfile.SHHIMO)
        assertFalse(report.hasErrors)
        assertEquals(11, report.summary.information)
    }

    @Test
    fun incompleteTranslationGroupIsReported() = withExport { dir ->
        Files.writeString(dir.resolve("Languages.csv"), "ID\n")
        val report = audit.audit(dir, SourceExportProfile.SHHIMO)
        assertEquals(2, report.issues.count { it.ruleId == "SOURCE_EXPORT_GROUP_INCOMPLETE" })
    }

    @Test
    fun incompleteMelodyGroupIsReported() = withExport { dir ->
        Files.writeString(dir.resolve("MelodyGroup.csv"), "ID\n")
        assertTrue(audit.audit(dir, SourceExportProfile.SHHIMO).issues.any {
            it.ruleId == "SOURCE_EXPORT_GROUP_INCOMPLETE" && it.location == "MelodyGroupMember.csv"
        })
    }

    @Test
    fun emptyAndMalformedFilesAreReportedTogether() = withExport { dir ->
        Files.writeString(dir.resolve("Texts.csv"), "")
        Files.writeString(dir.resolve("Qolos.csv"), "ID,Name\n1\n")
        val report = audit.audit(dir, SourceExportProfile.SHHIMO)
        assertTrue(report.issues.any { it.ruleId == "SOURCE_CSV_HEADER_MISSING" && it.location == "Texts.csv" })
        assertTrue(report.issues.any { it.ruleId == "SOURCE_CSV_INVALID" && it.location == "Qolos.csv" })
    }

    @Test
    fun occasionUsesItsOwnRequiredFile() = withExport { dir ->
        Files.delete(dir.resolve("Days.csv"))
        Files.writeString(dir.resolve("Occasion.csv"), "ID\n1\n")
        assertFalse(audit.audit(dir, SourceExportProfile.OCCASION).hasErrors)
        assertTrue(audit.audit(dir, SourceExportProfile.SHHIMO).hasErrors)
    }

    @Test
    fun missingDirectoryProducesDiagnostic() = withExport { dir ->
        val report = audit.audit(dir.resolve("missing"), SourceExportProfile.SHHIMO)
        assertEquals("SOURCE_DIRECTORY_MISSING", report.issues.single().ruleId)
    }

    private fun withExport(block: (Path) -> Unit) {
        val dir = Files.createTempDirectory("source-export-audit")
        try {
            listOf("Days", "ExistsIn", "OccaExis", "ExistsInText", "PetExis",
                "Prayers", "Qolos", "Texts", "Petgomo", "Melody", "Qinto").forEach {
                Files.writeString(dir.resolve("$it.csv"), "ID\n")
            }
            block(dir)
        } finally {
            dir.toFile().deleteRecursively()
        }
    }
}
