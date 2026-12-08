package org.syriacplatform.packagevalidation

import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.InvalidPathException
import org.syriacplatform.common.types.ErrorCode
import org.syriacplatform.packageformat.parsed.ParsedApplicationPackage

/** Host-only, read-only inspection of packaged media. Never loads entire assets. */
class PackagedMediaFileAudit {
    fun audit(directory: Path, content: ParsedApplicationPackage): List<ValidationIssue> = buildList {
        fun issue(location: String, message: String, severity: ValidationSeverity = ValidationSeverity.FATAL) {
            add(ValidationIssue(severity, ErrorCode.INVALID_PACKAGE_DATA, message, location))
        }
        val root = try {
            directory.toRealPath().also { require(Files.isDirectory(it)) }
        } catch (e: Exception) {
            issue(directory.toString(), "Package directory unavailable: ${e.message}")
            return@buildList
        }
        val registered = mutableSetOf<String>()
        for (asset in content.mediaAssets) {
            val raw = asset.path
            val location = "mediaAssets[id=${asset.id.value}].path"
            if (!raw.startsWith("media/") || '\\' in raw || ':' in raw ||
                raw.split('/').any { it.isEmpty() || it == "." || it == ".." }) {
                issue(location, "Unsafe package media path: $raw")
                continue
            }
            registered.add(raw)
            try {
                val file = root.resolve(raw).toRealPath()
                if (!file.startsWith(root)) {
                    issue(location, "Media path escapes package: $raw")
                } else if (!Files.isRegularFile(file)) {
                    issue(location, "Media path is not a regular file: $raw")
                } else if (Files.size(file) == 0L || Files.newInputStream(file).use { it.read() } == -1) {
                    issue(location, "Empty media file: $raw")
                }
            } catch (e: IOException) {
                issue(location, "Missing or unreadable media file: $raw (${e.message})")
            } catch (e: InvalidPathException) {
                issue(location, "Invalid media path: $raw")
            } catch (e: SecurityException) {
                issue(location, "Access denied: $raw")
            }
        }
        val media = root.resolve("media")
        try {
            if (Files.exists(media)) {
                if (!Files.isDirectory(media) || !media.toRealPath().startsWith(root)) {
                    issue("media", "Invalid package media directory.")
                } else {
                    Files.walk(media).use { paths ->
                        paths.filter { Files.isRegularFile(it) || Files.isSymbolicLink(it) }
                            .sorted().forEach { file ->
                                val relative = root.relativize(file).joinToString("/") { it.toString() }
                                if (relative !in registered) {
                                    issue(relative, "Unregistered packaged media entry.", ValidationSeverity.WARNING)
                                }
                            }
                    }
                }
            }
        } catch (e: Exception) {
            issue("media", "Unable to inventory packaged media: ${e.message}")
        }
    }
}
