package org.syriacplatform.buildtools.packagebuilder

import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path

/**
 * Local review only. No cloud client, key, SKU, access decision or catalog.
 * A distinct run root never replaces the source exports or existing candidates.
 */
fun main(args: Array<String>) {
    require(args.size == 3) { "Expected exports directory, media library and new draft run root." }
    val exports = Path.of(args[0]).toRealPath()
    val mediaLibrary = Path.of(args[1]).toRealPath()
    val mediaExport = exports.resolve("media").toRealPath()
    val root = Path.of(args[2]).toAbsolutePath().normalize()
    val ids = listOf(370L, 379L)
    require(Files.isDirectory(exports) && Files.isDirectory(mediaLibrary) && Files.isDirectory(mediaExport))
    require(root.parent.fileName.toString() == "publication-drafts" &&
        root.fileName.toString().matches(Regex("[0-9a-f]{32}"))) { "Invalid draft run root." }
    require(Files.notExists(root, NOFOLLOW_LINKS)) { "Draft run already exists; use a fresh run ID." }
    val sources = ids.associateWith { exports.resolve("occasion-$it").toRealPath() }
    require(sources.values.all { Files.isDirectory(it) && it.parent == exports }) {
        "Missing or redirected Occasion export."
    }
    require(mediaExport.parent == exports) { "Redirected media export." }
    OccasionOutputSafety.validate(root, listOf(exports, mediaLibrary) + sources.values)
    Files.createDirectories(root.parent)
    Files.createDirectory(root)
    val builder = OccasionPackageBuilder()
    for (id in ids) {
        val output = root.resolve("occasion-$id").resolve("package")
        val result = builder.buildPublicationDraft(requireNotNull(sources[id]), mediaExport, mediaLibrary, id, output)
        PackageTraceability.finalizePackage(result.outputDirectory)
        require(result.packageData.mediaAssets.isNotEmpty()) { "Publication draft must contain authored media." }
        println("PUBLICATION DRAFT PACKAGE BUILT: OccN=$id; prayers=${result.prayerCount}; items=${result.liturgicalItemCount}; media=${result.packageData.mediaAssets.size}")
    }
    println("LOCAL DRAFT PACKAGES BUILT / ARCHIVE VALIDATION STILL REQUIRED")
}
