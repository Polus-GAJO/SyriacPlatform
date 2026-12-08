package org.syriacplatform.buildtools.audit

import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SourceReferenceAuditTest {
    private val audit = SourceReferenceAudit()

    @Test
    fun missingAndNullRequiredReferencesAreReported() = withExport { dir ->
        write(dir, "ExistsIn", "ID\n1\n")
        write(dir, "Texts", "TextID\n2\n")
        write(dir, "ExistsInText", "ID,ExistsInID,TextID\n10,9,2\n11,1,\n")
        val report = audit.audit(dir, SourceExportProfile.SHHIMO)
        assertEquals(setOf("SOURCE_REFERENCE_MISSING", "SOURCE_REFERENCE_INVALID"),
            report.issues.map { it.ruleId }.toSet())
        assertEquals(2, report.summary.errors)
    }

    @Test
    fun unresolvedQoloAndQintoAreAllowed() = withExport { dir ->
        write(dir, "ExistsIn", "ID,QoloN,QintoN\n1,0,0\n2,,\n")
        write(dir, "Qolos", "QoloN\n")
        write(dir, "Qinto", "QintoN\n")
        assertFalse(audit.audit(dir, SourceExportProfile.SHHIMO).hasErrors)
    }

    @Test
    fun bookLinksMayReferenceExternalOccasions() = withExport { dir ->
        write(dir, "ExistsIn", "ID\n1\n")
        write(dir, "OccaExis", "OccaExisID,ExistInID,OccN\n1,1,0\n2,1,379\n")
        write(dir, "Occasion", "OccN\n379\n")
        assertFalse(audit.audit(dir, SourceExportProfile.SHHIMO).hasErrors)
        assertEquals("1", audit.audit(dir, SourceExportProfile.OCCASION).issues.single().entityId)
    }

    @Test
    fun malformedOptionalReferenceIsNotTreatedAsNull() = withExport { dir ->
        write(dir, "ExistsIn", "ID,PrayerN\n1,x\n")
        write(dir, "Prayers", "PrayerN\n1\n")
        assertEquals("SOURCE_REFERENCE_INVALID",
            audit.audit(dir, SourceExportProfile.SHHIMO).issues.single().ruleId)
    }

    @Test
    fun missingRequiredReferenceColumnIsReported() = withExport { dir ->
        write(dir, "ExistsIn", "ID\n1\n")
        write(dir, "OccaExis", "OccaExisID\n1\n")
        assertEquals("SOURCE_REFERENCE_COLUMN_MISSING",
            audit.audit(dir, SourceExportProfile.SHHIMO).issues.single().ruleId)
    }

    @Test
    fun missingTranslationTargetIsReported() = withExport { dir ->
        write(dir, "Languages", "LanguageID\n1\n")
        write(dir, "Translations", "TranslationID,LanguageID\n2,9\n")
        assertTrue(audit.audit(dir, SourceExportProfile.SHHIMO).hasErrors)
    }

    private fun write(dir: Path, name: String, content: String) {
        Files.writeString(dir.resolve("$name.csv"), content)
    }

    private fun withExport(block: (Path) -> Unit) {
        val dir = Files.createTempDirectory("source-reference-audit")
        try { block(dir) } finally { dir.toFile().deleteRecursively() }
    }
}
