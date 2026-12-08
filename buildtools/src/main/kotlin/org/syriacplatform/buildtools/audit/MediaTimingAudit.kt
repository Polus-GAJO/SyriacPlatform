package org.syriacplatform.buildtools.audit

import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import org.syriacplatform.buildtools.source.CsvTableReader

/** Checks author-time MMSSmmm values, not package elapsed milliseconds. */
class MediaTimingAudit(private val reader: CsvTableReader = CsvTableReader()) {
    fun audit(directory: Path): AuditReport {
        val issues = mutableListOf<AuditIssue>()
        fun table(name: String) = try {
            val path = directory.resolve("$name.csv")
            if (Files.isRegularFile(path)) reader.read(path) else null
        } catch (_: IOException) { null }
        catch (_: IllegalArgumentException) { null }
        fun issue(code: String, table: String, id: String?, message: String,
                  severity: AuditSeverity = AuditSeverity.ERROR) {
            issues.add(AuditIssue(code, severity, message, "$table.csv", table, id))
        }
        val segments = table("MediaSegment")
        val sequences = mutableSetOf<Pair<Long, Long>>()
        if (segments != null) {
            for (field in listOf("Sequence", "StartMs", "EndMs")) {
                if (field !in segments.headers) issue("MEDIA_TIMING_COLUMN_MISSING", "MediaSegment", null, "Missing $field.")
            }
            for (row in segments.rows) {
                val id = row["MediaSegmentID"]
                val set = row["MediaTimingSetID"]?.toLongOrNull()
                val sequence = row["Sequence"]?.toLongOrNull()
                if ("Sequence" in segments.headers) {
                    if (sequence == null || sequence <= 0) {
                        issue("MEDIA_SEQUENCE_INVALID", "MediaSegment", id, "Sequence must be positive.")
                    } else if (set != null && !sequences.add(set to sequence)) {
                        issue("MEDIA_SEQUENCE_DUPLICATE", "MediaSegment", id, "Duplicate Sequence=$sequence in timing set $set.")
                    }
                }
                fun elapsed(field: String): Long? {
                    if (field !in segments.headers) return null
                    val raw = row[field]
                    if (raw == null) return null
                    val value = raw.toLongOrNull()
                    if (value == null || value < 0 || (value / 1000) % 100 >= 60) {
                        issue("MEDIA_TIMING_VALUE_INVALID", "MediaSegment", id, "$field=$raw is not a valid nonnegative MMSSmmm value.")
                        return null
                    }
                    return (value / 100000) * 60000 + ((value / 1000) % 100) * 1000 + value % 1000
                }
                val start = elapsed("StartMs")
                val end = elapsed("EndMs")
                if (start != null && end != null && end <= start) {
                    issue("MEDIA_INTERVAL_INVALID", "MediaSegment", id, "End must exceed start (elapsed ms: $start to $end).")
                }
                if (listOf("StartMs", "EndMs").any { it in segments.headers && row[it] == null }) {
                    issue("MEDIA_INTERVAL_INCOMPLETE", "MediaSegment", id, "Start or end is not authored.", AuditSeverity.INCOMPLETE)
                }
            }
        }
        val sets = table("MediaTimingSet")?.rows.orEmpty().groupBy { it["MediaTimingSetID"]?.toLongOrNull() }
        for (row in table("ExistsInMedia")?.rows.orEmpty()) {
            val id = row["ExistsInMediaID"]
            val raw = row["MediaTimingSetID"]
            if (raw == null) {
                if (row["publicationStatus"]?.trim() == "PUBLISHED") {
                    issue("MEDIA_PERFORMANCE_TIMING_INCOMPLETE", "ExistsInMedia", id, "Published performance has no timing set.", AuditSeverity.INCOMPLETE)
                }
                continue
            }
            val set = raw.toLongOrNull()?.let { sets[it]?.singleOrNull() } ?: continue
            val asset = row["MediaAssetID"]?.toLongOrNull()
            val setAsset = set["MediaAssetID"]?.toLongOrNull()
            if (asset != null && setAsset != null && asset != setAsset) {
                issue("MEDIA_TIMING_ASSET_MISMATCH", "ExistsInMedia", id, "Performance asset $asset differs from timing set asset $setAsset.")
            }
        }
        return AuditReport(issues)
    }
}
