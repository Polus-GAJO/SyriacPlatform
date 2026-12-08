package org.syriacplatform.buildtools.packagebuilder

import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.util.Comparator

/** Protect input trees, including aliases through existing symbolic links. */
internal object OccasionOutputSafety {
    private fun resolved(path: Path): Path {
        val absolute = path.toAbsolutePath().normalize()
        if (Files.exists(absolute, LinkOption.NOFOLLOW_LINKS)) return absolute.toRealPath()
        val parent = requireNotNull(absolute.parent) { "Cannot resolve path: $absolute" }
        return resolved(parent).resolve(absolute.fileName).normalize()
    }

    fun validate(output: Path, protectedDirectories: List<Path>) {
        val target = output.toAbsolutePath().normalize()
        require(target.parent != null) { "Output must not be a filesystem root." }
        val realTarget = resolved(target)
        require(realTarget.parent != null) { "Resolved output must not be a filesystem root." }
        for (input in protectedDirectories) {
            val normalized = input.toAbsolutePath().normalize()
            val realInput = resolved(normalized)
            require(!target.startsWith(normalized) && !normalized.startsWith(target) &&
                !realTarget.startsWith(realInput) && !realInput.startsWith(realTarget)) {
                "Output overlaps protected input directory: $input"
            }
        }
        if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
            require(!Files.isSymbolicLink(target) && Files.isDirectory(target)) {
                "Output must be a real directory: $target"
            }
            // Refuse arbitrary nonempty directories; existing generated packages have a manifest.
            Files.newDirectoryStream(target).use { entries ->
                require(!entries.iterator().hasNext() ||
                    Files.isRegularFile(target.resolve("manifest.json"), LinkOption.NOFOLLOW_LINKS)) {
                    "Nonempty output is not a recognized package directory: $target"
                }
            }
        }
    }

    fun clear(output: Path, protectedDirectories: List<Path>) {
        validate(output, protectedDirectories)
        if (Files.exists(output, LinkOption.NOFOLLOW_LINKS)) {
            // Files.walk does not follow symbolic links by default.
            Files.walk(output).use { paths ->
                paths.sorted(Comparator.reverseOrder()).forEach { Files.delete(it) }
            }
        }
    }
}
