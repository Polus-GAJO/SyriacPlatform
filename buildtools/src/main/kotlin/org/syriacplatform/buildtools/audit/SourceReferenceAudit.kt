package org.syriacplatform.buildtools.audit

import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import org.syriacplatform.buildtools.source.CsvTableReader

/**
 * Checks closed references in an exported slice. Missing or malformed tables
 * are diagnosed by the inventory and identity audits, not inferred here.
 * Rules follow SourceValidator and PublishedTranslationValidator, with
 * explicit exceptions for weekly membership and unresolved Qolo/Qinto.
 */
class SourceReferenceAudit(private val reader: CsvTableReader = CsvTableReader()) {
    private data class Rule(
        val source: String, val identity: String, val field: String,
        val target: String, val targetKey: String,
        val required: Boolean = false, val allowZero: Boolean = false
    )

    fun audit(directory: Path, profile: SourceExportProfile): AuditReport {
        val issues = mutableListOf<AuditIssue>()
        val rules = commonRules + if (profile == SourceExportProfile.OCCASION) {
            listOf(Rule("OccaExis", "OccaExisID", "OccN", "Occasion", "OccN", true))
        } else emptyList()
        val tables = (rules.flatMap { listOf(it.source, it.target) }).distinct().associateWith { name ->
            val path = directory.resolve("$name.csv")
            if (!Files.isRegularFile(path)) null else try {
                reader.read(path)
            } catch (_: IOException) {
                null
            } catch (_: IllegalArgumentException) {
                null
            }
        }
        for (rule in rules) {
            val source = tables[rule.source] ?: continue
            val target = tables[rule.target] ?: continue
            if (rule.targetKey !in target.headers) continue
            if (rule.field !in source.headers) {
                if (rule.required) issues.add(AuditIssue(
                    "SOURCE_REFERENCE_COLUMN_MISSING", AuditSeverity.ERROR,
                    "Missing reference column ${rule.field}.", "${rule.source}.csv", rule.source))
                continue
            }
            val ids = target.rows.mapNotNull { it[rule.targetKey]?.toLongOrNull() }.toSet()
            for ((index, row) in source.rows.withIndex()) {
                val raw = row[rule.field]
                val value = raw?.toLongOrNull()
                val code = when {
                    raw == null && !rule.required -> continue
                    value == null -> "SOURCE_REFERENCE_INVALID"
                    value == 0L && rule.allowZero -> continue
                    value !in ids -> "SOURCE_REFERENCE_MISSING"
                    else -> continue
                }
                issues.add(AuditIssue(code, AuditSeverity.ERROR,
                    "${rule.field}=${raw ?: "null"} does not resolve to ${rule.target}.${rule.targetKey}.",
                    "${rule.source}.csv:data-row-${index + 1}", rule.source, row[rule.identity]))
            }
        }
        // A book export includes links to occasions outside its slice.
        // Only the link's parent ExistsIn is closed in that profile.
        return AuditReport(issues)
    }

    private companion object {
        val commonRules = listOf(
            Rule("OccaExis", "OccaExisID", "ExistInID", "ExistsIn", "ID", true),
            Rule("ExistsIn", "ID", "PrayerN", "Prayers", "PrayerN"),
            Rule("ExistsIn", "ID", "QoloN", "Qolos", "QoloN", allowZero = true),
            Rule("ExistsIn", "ID", "QintoN", "Qinto", "QintoN", allowZero = true),
            Rule("ExistsInText", "ID", "ExistsInID", "ExistsIn", "ID", true),
            Rule("ExistsInText", "ID", "TextID", "Texts", "TextID", true),
            Rule("PetExis", "PetExistID", "ExistInTextID", "ExistsInText", "ID", true),
            Rule("PetExis", "PetExistID", "PetN", "Petgomo", "PetN", true),
            Rule("Translations", "TranslationID", "LanguageID", "Languages", "LanguageID", true),
            Rule("TranslationLinks", "LinkID", "TranslationID", "Translations", "TranslationID", true),
            Rule("TranslationLinks", "LinkID", "TextID", "Texts", "TextID"),
            Rule("TranslationLinks", "LinkID", "PetN", "Petgomo", "PetN")
        )
    }
}
