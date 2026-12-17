package org.syriacplatform.content.library

import java.nio.file.Files
import java.nio.file.Path
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertSame
import kotlin.test.assertTrue
import org.syriacplatform.common.result.Result
import org.syriacplatform.common.types.OccasionId
import org.syriacplatform.content.runtime.RuntimeContentStore
import org.syriacplatform.content.runtime.RuntimeOccasion
import org.syriacplatform.packageformat.loading.PackageSource

/** Explicit local generated-package test: never runs a builder or writes input files. */
class LocalOccasionPackageIntegrationTest {
    @Test
    fun validateAndOpenTwoRealPackagesIndependently() = runTest {
        val configured = System.getProperty("syriacplatform.library.packageA") ?: return@runTest
        val rootA = DirectorySource(configured)
        val rootB = DirectorySource(requireNotNull(System.getProperty("syriacplatform.library.packageB")))
        val a = OccasionId(requireNotNull(System.getProperty("syriacplatform.library.occasionA")).toLong())
        val b = OccasionId(requireNotNull(System.getProperty("syriacplatform.library.occasionB")).toLong())
        require(a != b && rootA.root != rootB.root)
        val library = LocalOccasionLibrary()
        for ((id, source) in listOf(a to rootA, b to rootB)) {
            val packageId = "org.syriacplatform.preview.occasion${id.value}"
            val admitted = library.admit(packageId, id, source)
            val entry = assertIs<Result.Success<OccasionLibraryEntry>>(admitted, "$packageId: $admitted").data
            println("LIBRARY ADMITTED: ${entry.packageId} | OccN=${entry.occasion.id.value} | ${entry.occasion.name} | ${entry.contentVersion}")
        }
        assertEquals(listOf(a, b), library.entries().map { it.occasion.id })
        val first = assertIs<Result.Success<OccasionPackageSession>>(library.open(a)).data
        val second = assertIs<Result.Success<OccasionPackageSession>>(library.open(b)).data
        suspend fun verify(session: OccasionPackageSession, source: DirectorySource): RuntimeContentStore {
            val id = session.entry.occasion.id
            val occasion = assertIs<Result.Success<RuntimeOccasion>>(session.repository.loadOccasion(id)).data
            val store = assertIs<Result.Success<RuntimeContentStore>>(session.repository.loadRuntimeStore()).data
            assertEquals(id, occasion.occasion.id)
            assertTrue(occasion.prayerSequences.any { it.items.isNotEmpty() }, "No items for Occasion ${id.value}")
            occasion.prayerSequences.forEach { prayer ->
                prayer.items.forEach { item ->
                    assertEquals(item, assertIs<Result.Success<*>>(
                        session.repository.loadLiturgicalItem(item.item.id)).data)
                }
            }
            // Ensure every declared media path names nonempty bytes beneath the owning root.
            // This is a read-only availability check, not decoding or playback.
            for (asset in store.content.mediaAssets) {
                val file = requireNotNull(source.file(asset.path)) { "Missing media: ${asset.path}" }
                assertTrue(Files.size(file) > 0, "Empty media: $file")
            }
            println("LIBRARY VERIFIED: OccN=${id.value}; prayers=${occasion.prayerSequences.size}; items=${occasion.prayerSequences.sumOf { it.items.size }}; media=${store.content.mediaAssets.size}")
            return store
        }
        val storeA = verify(first, rootA)
        val storeB = verify(second, rootB)
        assertIs<Result.Failure>(first.repository.loadOccasion(b))
        assertIs<Result.Failure>(second.repository.loadOccasion(a))
        assertSame(first, assertIs<Result.Success<OccasionPackageSession>>(library.open(a)).data)
        assertSame(storeA, assertIs<Result.Success<RuntimeContentStore>>(first.repository.loadRuntimeStore()).data)
        println("LIBRARY OVERLAP: item IDs=${storeA.index.liturgicalItemsById.keys.intersect(storeB.index.liturgicalItemsById.keys).size}; media IDs=${storeA.index.mediaAssetsById.keys.intersect(storeB.index.mediaAssetsById.keys).size}")
        println("LIBRARY A/B/A OK: two independent validated sources; no package replacement.")
    }

    private class DirectorySource(directory: String) : PackageSource {
        val root: Path = Path.of(directory).toRealPath()
        init { require(Files.isDirectory(root)) { "Not a package directory: $root" } }

        fun file(path: String): Path? {
            val requested = root.resolve(path).normalize()
            require(requested.startsWith(root)) { "Path escapes package root: $path" }
            if (Files.notExists(requested)) return null
            val real = requested.toRealPath()
            require(real.startsWith(root) && Files.isRegularFile(real)) { "Invalid package file: $path" }
            return real
        }

        override suspend fun readBytesOrNull(path: String): ByteArray? =
            file(path)?.let { Files.readAllBytes(it) }
    }
}
