package org.syriacplatform.buildtools.audit

import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import org.syriacplatform.buildtools.source.CsvTableReader

enum class SourceExportProfile {
    SHHIMO,
    OCCASION
}

/**
 * Read-only inventory of the CSV export contract.
 * Required files may contain zero data rows, but must have a header.
 * Row-level identity and reference checks belong to subsequent audit rules.
 */
class SourceExportAudit(
    private val reader: CsvTableReader = CsvTableReader()
) {
    fun audit(directory: Path, profile: SourceExportProfile): AuditReport {
        val issues = mutableListOf<AuditIssue>()
        fun issue(rule: String, severity: AuditSeverity, message: String, location: String) {
            issues.add(AuditIssue(rule, severity, message, location))
        }

        if (!Files.isDirectory(directory)) {
            issue("SOURCE_DIRECTORY_MISSING", AuditSeverity.ERROR,
                "Source export directory is missing or not a directory.", directory.toString())
            return AuditReport(issues)
        }

        val required = commonRequired + when (profile) {
            SourceExportProfile.SHHIMO -> listOf("Days.csv")
            SourceExportProfile.OCCASION -> listOf("Occasion.csv")
        }
        val groups = listOf(
            listOf("Languages.csv", "Translations.csv", "TranslationLinks.csv")
        ) + if (profile == SourceExportProfile.SHHIMO) {
            listOf(listOf("MelodyGroup.csv", "MelodyGroupMember.csv"))
        } else emptyList()
        val optional = listOf("Location.csv", "Notes.csv")
        val known = (required + optional + groups.flatten()).distinct()
        val present = known.filter { Files.isRegularFile(directory.resolve(it)) }.toSet()

        for (name in required) {
            if (name !in present) {
                issue("SOURCE_REQUIRED_FILE_MISSING", AuditSeverity.ERROR,
                    "Required export file is missing or not a regular file.", name)
            }
        }
        for (group in groups) {
            val found = group.filter { it in present }
            if (found.isNotEmpty() && found.size != group.size) {
                for (name in group.filterNot { it in present }) {
                    issue("SOURCE_EXPORT_GROUP_INCOMPLETE", AuditSeverity.ERROR,
                        "Missing member of export group: ${group.joinToString()}.", name)
                }
            }
        }
        for (name in known) {
            val path = directory.resolve(name)
            if (name !in present) {
                if (name !in required && Files.exists(path)) {
                    issue("SOURCE_NOT_REGULAR_FILE", AuditSeverity.ERROR,
                        "Expected a regular CSV file.", name)
                }
                continue
            }
            try {
                val table = reader.read(path)
                if (table.headers.isEmpty()) {
                    issue("SOURCE_CSV_HEADER_MISSING", AuditSeverity.ERROR,
                        "CSV has no header row.", name)
                } else if (table.rows.isEmpty()) {
                    issue("SOURCE_CSV_NO_ROWS", AuditSeverity.INFO,
                        "CSV has a header but no data rows.", name)
                }
            } catch (e: IOException) {
                issue("SOURCE_CSV_READ_FAILED", AuditSeverity.ERROR,
                    e.message ?: "CSV could not be read.", name)
            } catch (e: IllegalArgumentException) {
                issue("SOURCE_CSV_INVALID", AuditSeverity.ERROR,
                    e.message ?: "Invalid CSV structure.", name)
            }
        }
        return AuditReport(issues)
    }

    private companion object {
        val commonRequired = listOf(
            "ExistsIn.csv", "OccaExis.csv", "ExistsInText.csv", "PetExis.csv",
            "Prayers.csv", "Qolos.csv", "Texts.csv", "Petgomo.csv",
            "Melody.csv", "Qinto.csv"
        )
    }
}
