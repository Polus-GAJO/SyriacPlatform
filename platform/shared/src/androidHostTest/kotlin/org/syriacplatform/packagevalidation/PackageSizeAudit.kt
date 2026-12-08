package org.syriacplatform.packagevalidation

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.LinkOption
import java.util.stream.Collectors
import java.security.MessageDigest
import javax.imageio.ImageIO
import org.syriacplatform.packageformat.parsed.ParsedApplicationPackage

/** Read-only logical file sizes, byte-identical media and image header dimensions. */
internal object PackageSizeAudit {
    fun report(root: Path, content: ParsedApplicationPackage): List<String> = buildList {
        val files = Files.walk(root).use { stream ->
            stream.filter { Files.isRegularFile(it, LinkOption.NOFOLLOW_LINKS) }.collect(Collectors.toList())
        }
        val sizes = files.associateWith { Files.size(it) }
        val registered = content.mediaAssets.associateBy { root.resolve(it.path).normalize() }
        add("SIZE_PACKAGE files=${files.size} bytes=${sizes.values.sum()}")
        for ((type, group) in files.groupBy { registered[it]?.type ?: "OTHER" }.toSortedMap()) {
            add("SIZE_TYPE type=$type files=${group.size} bytes=${group.sumOf { sizes.getValue(it) }}")
        }
        for (file in files.sortedWith(compareByDescending<Path> { sizes.getValue(it) }.thenBy { it.toString() }).take(10)) {
            add("SIZE_LARGEST bytes=${sizes.getValue(file)} path=${root.relativize(file)}")
        }
        val media = files.filter { registered.containsKey(it) }
        var duplicateBytes = 0L
        for ((size, group) in media.groupBy { sizes.getValue(it) }.toSortedMap()) {
            if (group.size < 2) continue
            for ((_, identical) in group.groupBy { sha256(it) }) {
                if (identical.size < 2) continue
                duplicateBytes += size * (identical.size - 1)
                add("SIZE_DUPLICATE bytesEach=$size paths=${identical.map { root.relativize(it).toString() }.sorted().joinToString("|")}")
            }
        }
        add("SIZE_DUPLICATE_SUMMARY redundantBytes=$duplicateBytes")
        val dimensions = mutableListOf<Pair<Path,Long>>()
        var unreadable = 0
        for (file in media.filter { registered[it]?.type == "NOTATION" && it.fileName.toString().substringAfterLast('.').lowercase() in setOf("jpg","jpeg","png","gif","bmp") }) {
            try {
                val stream = ImageIO.createImageInputStream(file.toFile()) ?: error("No image input")
                stream.use {
                    val readers = ImageIO.getImageReaders(it)
                    require(readers.hasNext()) { "No image reader" }
                    val reader = readers.next()
                    try {
                        reader.input = it
                        val width = reader.getWidth(0)
                        val height = reader.getHeight(0)
                        dimensions.add(file to width.toLong()*height*4)
                        add("SIZE_NOTATION path=${root.relativize(file)} width=$width height=$height rgbaBytes=${width.toLong()*height*4}")
                    } finally { reader.dispose() }
                }
            } catch (e: Exception) {
                unreadable++
                add("SIZE_NOTATION_UNREADABLE path=${root.relativize(file)} reason=${e.message}")
            }
        }
        add("SIZE_NOTATION_SUMMARY inspected=${dimensions.size} unreadable=$unreadable maxRgbaBytes=${dimensions.maxOfOrNull { it.second } ?: 0}")
    }

    private fun sha256(file: Path): String {
        val digest = MessageDigest.getInstance("SHA-256")
        Files.newInputStream(file).use { input ->
            val buffer = ByteArray(65536)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer,0,count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
    }
}
