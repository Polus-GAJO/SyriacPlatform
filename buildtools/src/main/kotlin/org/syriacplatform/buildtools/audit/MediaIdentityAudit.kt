package org.syriacplatform.buildtools.audit

import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import org.syriacplatform.buildtools.source.CsvTableReader
import org.syriacplatform.buildtools.source.MediaSourceMapper

/** Audits the shared media export, including archived links. External content IDs
 * cannot be resolved against an individual book or occasion export. */
class MediaIdentityAudit(
    private val reader: CsvTableReader = CsvTableReader(),
    private val mapper: MediaSourceMapper = MediaSourceMapper()
) {
    fun audit(directory: Path): AuditReport {
        val issues = mutableListOf<AuditIssue>()
        fun issue(code: String, table: String, id: String?, message: String) {
            issues.add(AuditIssue(code, AuditSeverity.ERROR, message, "$table.csv", table, id))
        }
        val tables = keys.mapValues { (name, key) ->
            val path = directory.resolve("$name.csv")
            if (!Files.isRegularFile(path)) {
                issue("MEDIA_FILE_MISSING", name, null, "Required media export file is missing.")
                null
            } else try {
                reader.read(path).also {
                    if (key !in it.headers) issue("MEDIA_ID_COLUMN_MISSING", name, null, "Missing $key.")
                }
            } catch (e: IOException) {
                issue("MEDIA_CSV_INVALID", name, null, e.message ?: "Read failed.")
                null
            } catch (e: IllegalArgumentException) {
                issue("MEDIA_CSV_INVALID", name, null, e.message ?: "Invalid CSV.")
                null
            }
        }
        val ids = keys.mapValues { (name, key) ->
            val seen = mutableSetOf<Long>()
            val table = tables[name]
            if (table != null && key in table.headers) {
                for (row in table.rows) {
                    val raw = row[key]
                    val id = raw?.toLongOrNull()
                    if (id == null || id <= 0) issue("MEDIA_ID_INVALID", name, raw, "Expected positive $key.")
                    else if (!seen.add(id)) issue("MEDIA_ID_DUPLICATE", name, raw, "Duplicate $key.")
                }
            }
            seen
        }
        val paths = mutableSetOf<String>()
        for ((name, key) in keys) {
            for (row in tables[name]?.rows.orEmpty()) {
                val id = row[key]
                if (name == "MelodyMedia" || name == "ExistsInMedia") {
                    if (row["publicationStatus"]?.trim() !in setOf("PUBLISHED", "ARCHIVE")) {
                        issue("MEDIA_PUBLICATION_INVALID", name, id, "Expected PUBLISHED or ARCHIVE.")
                    }
                }
                try {
                    when (name) {
                        "MediaAsset" -> {
                            val asset = mapper.toMediaAsset(row)
                            if (!paths.add(asset.sourceRelativePath.lowercase(Locale.ROOT))) {
                                issue("MEDIA_PATH_DUPLICATE", name, id, "Duplicate SourceRelativePath.")
                            }
                        }
                        "MelodyMedia" -> mapper.toMelodyMedia(row)
                        "ExistsInMedia" -> mapper.toExistsInMedia(row)
                        "MediaTimingSet" -> mapper.toMediaTimingSet(row)
                        "ExistsInTextMediaSegment" -> mapper.toExistsInTextMediaSegment(row)
                        // Timing values are audited separately using author-time semantics.
                    }
                } catch (e: IllegalArgumentException) {
                    issue("MEDIA_ROW_INVALID", name, id, e.message ?: "Invalid row.")
                } catch (e: IllegalStateException) {
                    issue("MEDIA_ROW_INVALID", name, id, e.message ?: "Invalid row.")
                }
            }
        }
        for ((source, field, target, optional) in references) {
            val targetTable = tables[target] ?: continue
            if (keys.getValue(target) !in targetTable.headers) continue
            val sourceTable = tables[source] ?: continue
            if (field !in sourceTable.headers) {
                if (!optional) issue("MEDIA_REFERENCE_COLUMN_MISSING", source, null, "Missing $field.")
                continue
            }
            for (row in sourceTable.rows) {
                val raw = row[field]
                if (raw == null && optional) continue
                if (raw?.toLongOrNull() !in ids.getValue(target)) {
                    issue("MEDIA_REFERENCE_INVALID", source, row[keys.getValue(source)],
                        "$field=$raw does not resolve to $target.")
                }
            }
        }
        return AuditReport(issues)
    }

    private data class Reference(val source: String, val field: String, val target: String, val optional: Boolean = false)
    private companion object {
        val keys = linkedMapOf(
            "MediaAsset" to "MediaAssetID",
            "MelodyMedia" to "MelodyMediaID",
            "ExistsInMedia" to "ExistsInMediaID",
            "MediaTimingSet" to "MediaTimingSetID",
            "MediaSegment" to "MediaSegmentID",
            "ExistsInTextMediaSegment" to "ExistsInTextMediaSegmentID"
        )
        val references = listOf(
            Reference("MelodyMedia", "MediaAssetID", "MediaAsset"),
            Reference("ExistsInMedia", "MediaAssetID", "MediaAsset"),
            Reference("MediaTimingSet", "MediaAssetID", "MediaAsset"),
            Reference("ExistsInMedia", "MediaTimingSetID", "MediaTimingSet", true),
            Reference("MediaSegment", "MediaTimingSetID", "MediaTimingSet"),
            Reference("ExistsInTextMediaSegment", "MediaSegmentID", "MediaSegment")
        )
    }
}
