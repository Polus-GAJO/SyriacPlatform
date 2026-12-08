package org.syriacplatform.buildtools.audit

import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SourceIdentityAuditTest {
    private val audit = SourceIdentityAudit()

    @Test
    fun duplicateNumericIdentityIsReportedWithinTable() = withExport { dir ->
        Files.writeString(dir.resolve("ExistsIn.csv"), "ID\n1\n01\n2\n")
        val issue = audit.audit(dir, SourceExportProfile.SHHIMO).issues.single()
        assertEquals("SOURCE_ID_DUPLICATE", issue.ruleId)
        assertEquals("1", issue.entityId)
        assertEquals("ExistsIn.csv:data-row-2", issue.location)
    }

    @Test
    fun sameIdentityAcrossTablesAndRepeatedReferencesAreAllowed() = withExport { dir ->
        Files.writeString(dir.resolve("ExistsIn.csv"), "ID,QoloN\n1,0\n2,0\n")
        Files.writeString(dir.resolve("OccaExis.csv"), "OccaExisID,OccN\n1,0\n2,0\n")
        assertFalse(audit.audit(dir, SourceExportProfile.SHHIMO).hasErrors)
    }

    @Test
    fun missingIdentityColumnIsReportedEvenWithoutRows() = withExport { dir ->
        Files.writeString(dir.resolve("Texts.csv"), "TheText\n")
        assertEquals("SOURCE_ID_COLUMN_MISSING",
            audit.audit(dir, SourceExportProfile.SHHIMO).issues.single().ruleId)
    }

    @Test
    fun nullMalformedAndOverflowIdentitiesAreReported() = withExport { dir ->
        Files.writeString(dir.resolve("Texts.csv"), "TextID,TheText\n,a\nx,b\n9223372036854775808,c\n")
        val report = audit.audit(dir, SourceExportProfile.SHHIMO)
        assertEquals(3, report.summary.errors)
        assertTrue(report.issues.all { it.ruleId == "SOURCE_ID_INVALID" })
    }

    @Test
    fun legacyLookupIdentitiesAreNotRejectedByGenericRule() = withExport { dir ->
        Files.writeString(dir.resolve("Qinto.csv"), "QintoN\n0\n-1\n1\n")
        assertFalse(audit.audit(dir, SourceExportProfile.SHHIMO).hasErrors)
    }

    @Test
    fun profileSpecificKeysAreChecked() = withExport { dir ->
        Files.writeString(dir.resolve("Days.csv"), "DayN\n1\n1\n")
        Files.writeString(dir.resolve("Occasion.csv"), "OccN\n379\n379\n")
        assertEquals("Days", audit.audit(dir, SourceExportProfile.SHHIMO).issues.single().entityType)
        assertEquals("Occasion", audit.audit(dir, SourceExportProfile.OCCASION).issues.single().entityType)
    }

    @Test
    fun structuralErrorsRemainOwnedByInventoryAudit() = withExport { dir ->
        Files.writeString(dir.resolve("Texts.csv"), "TextID,TheText\n1\n")
        assertFalse(audit.audit(dir, SourceExportProfile.SHHIMO).hasErrors)
        assertTrue(SourceExportAudit().audit(dir, SourceExportProfile.SHHIMO).issues.any {
            it.ruleId == "SOURCE_CSV_INVALID" && it.location == "Texts.csv"
        })
    }

    private fun withExport(block: (Path) -> Unit) {
        val dir = Files.createTempDirectory("source-identity-audit")
        try {
            block(dir)
        } finally {
            dir.toFile().deleteRecursively()
        }
    }
}
