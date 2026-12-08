package org.syriacplatform.buildtools.audit

import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class SourceSemanticAuditTest {
    private val audit = SourceSemanticAudit()
    @Test
    fun petgomoMismatchIsReported() = fixture { d ->
        write(d, "ExistsInText", "ID,TextID\n1,10\n")
        write(d, "PetExis", "PetExistID,ExistInTextID,TextID\n2,1,11\n3,1,10\n4,1,\n")
        assertEquals("PETGOMO_TEXT_MISMATCH", audit.audit(d, SourceExportProfile.SHHIMO).issues.single().ruleId)
    }
    @Test
    fun invalidTranslationTargetsAndPublicationAreReported() = fixture { d ->
        write(d, "TranslationLinks", "LinkID,TextID,PetN,IsPublished\n1,2,3,true\n2,,,false\n")
        assertEquals(3, audit.audit(d, SourceExportProfile.SHHIMO).summary.errors)
    }
    @Test
    fun duplicatePublishedLanguageIsScopedByTargetType() = fixture { d ->
        write(d, "Translations", "TranslationID,LanguageID\n1,7\n2,7\n")
        write(d, "TranslationLinks", "LinkID,TranslationID,TextID,PetN,IsPublished\n1,1,9,,true\n2,2,,9,true\n3,2,9,,true\n")
        assertEquals("SOURCE_TRANSLATION_DUPLICATE_LANGUAGE", audit.audit(d, SourceExportProfile.SHHIMO).issues.single().ruleId)
    }
    @Test
    fun notesAndLanguageCodesAreChecked() = fixture { d ->
        write(d, "Notes", "NoteN,publicationStatus\n1,ARCHIVE\n2,PUBLISHED\n")
        write(d, "Languages", "LanguageID,LanguageCode\n1,ar\n2,ar\n")
        assertEquals(2, audit.audit(d, SourceExportProfile.OCCASION).summary.errors)
    }
    @Test
    fun melodyGroupReferencesAreCheckedForBook() = fixture { d ->
        write(d, "ExistsIn", "ID,MelodyGroupID\n1,9\n")
        write(d, "MelodyGroup", "MelodyGroupID\n2\n")
        write(d, "MelodyGroupMember", "MelodyGroupMemberID,MelodyGroupID,MelodyN\n1,2,99\n")
        write(d, "Melody", "MelodyN\n3\n")
        assertEquals(2, audit.audit(d, SourceExportProfile.SHHIMO).summary.errors)
        assertFalse(audit.audit(d, SourceExportProfile.OCCASION).hasErrors)
    }
    @Test
    fun absentOptionalContentIsAllowed() = fixture { d ->
        assertFalse(audit.audit(d, SourceExportProfile.SHHIMO).hasErrors)
    }
    private fun write(d: Path, name: String, content: String) {
        Files.writeString(d.resolve("$name.csv"), content)
    }
    private fun fixture(block: (Path) -> Unit) {
        val d = Files.createTempDirectory("source-semantic-audit")
        try { block(d) } finally { d.toFile().deleteRecursively() }
    }
}
