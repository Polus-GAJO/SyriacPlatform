package org.syriacplatform.buildtools.audit

import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import org.syriacplatform.buildtools.source.CsvTableReader

/** Checks source identities without filtering or normalizing source rows. */
class SourceIdentityAudit(private val reader: CsvTableReader = CsvTableReader()) {
    fun audit(directory: Path, profile: SourceExportProfile): AuditReport {
        val issues = mutableListOf<AuditIssue>()
        val keys = commonKeys + when (profile) {
            SourceExportProfile.SHHIMO -> mapOf(
                "Days.csv" to "DayN",
                "MelodyGroup.csv" to "MelodyGroupID",
                "MelodyGroupMember.csv" to "MelodyGroupMemberID"
            )
            SourceExportProfile.OCCASION -> mapOf("Occasion.csv" to "OccN")
        }
        for ((file, key) in keys) {
            val path = directory.resolve(file)
            if (!Files.isRegularFile(path)) continue
            // Structural diagnostics are owned by SourceExportAudit.
            val table = try {
                reader.read(path)
            } catch (_: IOException) {
                continue
            } catch (_: IllegalArgumentException) {
                continue
            }
            if (table.headers.isEmpty()) continue
            if (key !in table.headers) {
                issues.add(AuditIssue("SOURCE_ID_COLUMN_MISSING", AuditSeverity.ERROR,
                    "Missing identity column $key.", file, file.removeSuffix(".csv")))
                continue
            }
            val seen = mutableSetOf<Long>()
            for ((index, row) in table.rows.withIndex()) {
                val raw = row[key]
                val id = raw?.toLongOrNull()
                val location = "$file:data-row-${index + 1}"
                val type = file.removeSuffix(".csv")
                if (id == null) {
                    issues.add(AuditIssue("SOURCE_ID_INVALID", AuditSeverity.ERROR,
                        "Identity $key must contain a Long; found ${raw ?: "null"}.",
                        location, type, raw))
                    continue
                }
                // Legacy lookup tables may contain sentinel identities. Do not
                // reject zero or negative values until their domain is verified.
                if (!seen.add(id)) {
                    issues.add(AuditIssue("SOURCE_ID_DUPLICATE", AuditSeverity.ERROR,
                        "Duplicate $key=$id.", location, type, id.toString()))
                }
            }
        }
        return AuditReport(issues)
    }

    private companion object {
        val commonKeys = linkedMapOf(
            "ExistsIn.csv" to "ID",
            "OccaExis.csv" to "OccaExisID",
            "ExistsInText.csv" to "ID",
            "PetExis.csv" to "PetExistID",
            "Prayers.csv" to "PrayerN",
            "Qolos.csv" to "QoloN",
            "Texts.csv" to "TextID",
            "Petgomo.csv" to "PetN",
            "Melody.csv" to "MelodyN",
            "Qinto.csv" to "QintoN",
            "Location.csv" to "LocationN",
            "Notes.csv" to "NoteN",
            "Languages.csv" to "LanguageID",
            "Translations.csv" to "TranslationID",
            "TranslationLinks.csv" to "LinkID"
        )
    }
}
