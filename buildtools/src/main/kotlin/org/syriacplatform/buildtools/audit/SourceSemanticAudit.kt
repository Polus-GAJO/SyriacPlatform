package org.syriacplatform.buildtools.audit

import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import org.syriacplatform.buildtools.source.CsvTableReader

/** Collects semantic diagnostics without changing the existing build validators. */
class SourceSemanticAudit(private val reader: CsvTableReader = CsvTableReader()) {
    fun audit(directory: Path, profile: SourceExportProfile): AuditReport {
        val issues = mutableListOf<AuditIssue>()
        val cache = mutableMapOf<String, org.syriacplatform.buildtools.source.CsvTable?>()
        fun table(name: String) = cache.getOrPut(name) {
            val path = directory.resolve("$name.csv")
            if (!Files.isRegularFile(path)) null else try {
                reader.read(path)
            } catch (_: IOException) { null }
            catch (_: IllegalArgumentException) { null }
        }
        fun issue(code: String, type: String, id: String?, message: String) {
            issues.add(AuditIssue(code, AuditSeverity.ERROR, message, "$type.csv", type, id))
        }
        val occurrences = table("ExistsInText")?.rows.orEmpty()
            .groupBy { it["ID"]?.toLongOrNull() }
        for (row in table("PetExis")?.rows.orEmpty()) {
            val parent = row["ExistInTextID"]?.toLongOrNull()?.let { occurrences[it]?.singleOrNull() }
            val text = row["TextID"]?.toLongOrNull()
            if (parent != null && text != null && text != parent["TextID"]?.toLongOrNull()) {
                issue("PETGOMO_TEXT_MISMATCH", "PetExis", row["PetExistID"],
                    "TextID=$text differs from the referenced occurrence TextID=${parent["TextID"]}.")
            }
        }
        val codes = mutableSetOf<String>()
        for (row in table("Languages")?.rows.orEmpty()) {
            val code = row["LanguageCode"]
            if (code == null || !codes.add(code)) {
                issue("SOURCE_LANGUAGE_CODE_INVALID", "Languages", row["LanguageID"],
                    "Missing or duplicate LanguageCode=$code.")
            }
        }
        val translations = table("Translations")?.rows.orEmpty()
            .groupBy { it["TranslationID"]?.toLongOrNull() }
        val published = mutableSetOf<Triple<String, Long, Long>>()
        for (row in table("TranslationLinks")?.rows.orEmpty()) {
            val id = row["LinkID"]
            val text = row["TextID"]
            val pet = row["PetN"]
            val isPublished = row["IsPublished"]?.equals("true", ignoreCase = true) == true
            if (!isPublished) issue("SOURCE_TRANSLATION_NOT_PUBLISHED", "TranslationLinks", id,
                "Exported translation link must be published.")
            if ((text == null) == (pet == null)) {
                issue("SOURCE_TRANSLATION_TARGET_INVALID", "TranslationLinks", id,
                    "Exactly one of TextID or PetN is required.")
                continue
            }
            val target = (text ?: pet)?.toLongOrNull() ?: continue
            val language = row["TranslationID"]?.toLongOrNull()
                ?.let { translations[it]?.singleOrNull() }
                ?.get("LanguageID")?.toLongOrNull() ?: continue
            if (isPublished && !published.add(Triple(if (text != null) "Text" else "Petgomo", target, language))) {
                issue("SOURCE_TRANSLATION_DUPLICATE_LANGUAGE", "TranslationLinks", id,
                    "Multiple published translations for target $target and LanguageID=$language.")
            }
        }
        for (row in table("Notes")?.rows.orEmpty()) {
            if (row["publicationStatus"]?.trim() != "PUBLISHED") {
                issue("SOURCE_NOTE_NOT_PUBLISHED", "Notes", row["NoteN"],
                    "Exported note must have publicationStatus=PUBLISHED.")
            }
        }
        if (profile == SourceExportProfile.SHHIMO) {
            val groups = table("MelodyGroup")
            val members = table("MelodyGroupMember")
            val groupIds = groups?.rows.orEmpty().mapNotNull { it["MelodyGroupID"]?.toLongOrNull() }.toSet()
            val melodies = table("Melody")
            val melodyIds = melodies?.rows.orEmpty().mapNotNull { it["MelodyN"]?.toLongOrNull() }.toSet()
            for (row in table("ExistsIn")?.rows.orEmpty()) {
                val raw = row["MelodyGroupID"] ?: continue
                if (groups != null && raw.toLongOrNull() !in groupIds) {
                    issue("SOURCE_MELODY_GROUP_MISSING", "ExistsIn", row["ID"], "Missing MelodyGroupID=$raw.")
                } else if (groups == null && !Files.exists(directory.resolve("MelodyGroup.csv"))) {
                    issue("SOURCE_MELODY_GROUP_MISSING", "ExistsIn", row["ID"], "Missing group export for MelodyGroupID=$raw.")
                }
            }
            for (row in members?.rows.orEmpty()) {
                if (groups != null && row["MelodyGroupID"]?.toLongOrNull() !in groupIds) {
                    issue("SOURCE_MELODY_GROUP_MISSING", "MelodyGroupMember", row["MelodyGroupMemberID"], "Member references missing group.")
                }
                if (melodies != null && row["MelodyN"]?.toLongOrNull() !in melodyIds) {
                    issue("SOURCE_MELODY_MEMBER_MISSING", "MelodyGroupMember", row["MelodyGroupMemberID"], "Member references missing melody.")
                }
            }
        }
        return AuditReport(issues)
    }
}
