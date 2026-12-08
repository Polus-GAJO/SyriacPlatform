package org.syriacplatform.buildtools.audit

import java.io.IOException
import java.nio.file.Files
import java.nio.file.InvalidPathException
import java.nio.file.Path
import java.util.Locale
import org.syriacplatform.buildtools.source.CsvTableReader

/** Read-only checks of registered assets, including assets not selected for a package. */
class PhysicalMediaAudit(private val reader: CsvTableReader = CsvTableReader()) {
    fun audit(directory: Path, libraryRoot: Path): AuditReport {
        val issues = mutableListOf<AuditIssue>()
        fun issue(code: String, id: String?, location: String, message: String,
                  severity: AuditSeverity = AuditSeverity.ERROR) {
            issues.add(AuditIssue(code, severity, message, location, "MediaAsset", id))
        }
        val root = try {
            if (!Files.isDirectory(libraryRoot)) throw IOException("Not a directory.")
            libraryRoot.toRealPath()
        } catch (e: IOException) {
            issue("MEDIA_LIBRARY_UNAVAILABLE", null, libraryRoot.toString(), e.message ?: "Cannot access library.")
            return AuditReport(issues)
        }
        // CSV structural diagnostics belong to MediaIdentityAudit.
        val table = try {
            reader.read(directory.resolve("MediaAsset.csv"))
        } catch (_: IOException) { return AuditReport(issues) }
        catch (_: IllegalArgumentException) { return AuditReport(issues) }
        for (row in table.rows) {
            val id = row["MediaAssetID"]
            val raw = row["SourceRelativePath"] ?: continue
            val portable = raw.replace('\\', '/')
            val parts = portable.split('/')
            if (portable.isBlank() || portable.startsWith("/") ||
                ':' in portable || parts.any { it.isEmpty() || it == "." || it == ".." }) {
                issue("MEDIA_PHYSICAL_PATH_UNSAFE", id, raw, "Expected a safe relative library path.")
                continue
            }
            try {
                val path = root.resolve(portable).normalize()
                if (!path.startsWith(root)) {
                    issue("MEDIA_PHYSICAL_PATH_UNSAFE", id, raw, "Path escapes library root.")
                    continue
                }
                if (Files.notExists(path)) {
                    issue("MEDIA_PHYSICAL_FILE_MISSING", id, raw, "Registered file does not exist.")
                    continue
                }
                val real = path.toRealPath()
                if (!real.startsWith(root)) {
                    issue("MEDIA_PHYSICAL_PATH_UNSAFE", id, raw, "Resolved path escapes library root.")
                    continue
                }
                if (!Files.isRegularFile(real)) {
                    issue("MEDIA_PHYSICAL_NOT_FILE", id, raw, "Path is not a regular file.")
                    continue
                }
                if (Files.size(real) == 0L) {
                    issue("MEDIA_PHYSICAL_FILE_EMPTY", id, raw, "File has zero bytes.")
                } else {
                    Files.newInputStream(real).use {
                        if (it.read() == -1) throw IOException("Unexpected end of file.")
                    }
                }
                val type = row["MediaType"]
                val extension = portable.substringAfterLast('/').substringAfterLast('.', "").lowercase(Locale.ROOT)
                val allowed = extensions[type]
                if (allowed != null && extension !in allowed) {
                    issue("MEDIA_EXTENSION_UNEXPECTED", id, raw, "Extension '$extension' is unusual for $type.", AuditSeverity.WARNING)
                }
            } catch (e: InvalidPathException) {
                issue("MEDIA_PHYSICAL_PATH_UNSAFE", id, raw, e.message ?: "Invalid path.")
            } catch (e: IOException) {
                issue("MEDIA_PHYSICAL_READ_FAILED", id, raw, e.message ?: "Cannot read file.")
            } catch (e: SecurityException) {
                issue("MEDIA_PHYSICAL_READ_FAILED", id, raw, e.message ?: "Access denied.")
            }
        }
        return AuditReport(issues)
    }

    private companion object {
        val images = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "tif", "tiff", "svg", "heic")
        val extensions = mapOf(
            "AUDIO" to setOf("mp3", "wav", "m4a", "aac", "flac", "ogg", "opus", "aif", "aiff", "wma"),
            "NOTATION" to images + setOf("pdf", "musicxml", "xml", "mxl", "mscz", "mscx"),
            "IMAGE" to images,
            "DOCUMENT" to setOf("pdf", "txt", "doc", "docx", "rtf", "odt", "html"),
            "VIDEO" to setOf("mp4", "mov", "mkv", "avi", "webm", "m4v", "mpeg", "mpg")
        )
    }
}
