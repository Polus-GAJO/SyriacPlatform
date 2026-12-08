package org.syriacplatform.buildtools.packagebuilder

import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.test.assertFalse

class OccasionOutputSafetyTest {
    private fun fixture(block: (Path) -> Unit) {
        val root = Files.createTempDirectory("occasion-output-safety")
        try { block(root) } finally { root.toFile().deleteRecursively() }
    }

    @Test
    fun rejectsEqualAncestorAndDescendant() = fixture { root ->
        val source = Files.createDirectories(root.resolve("source"))
        val marker = Files.writeString(source.resolve("data.csv"), "keep")
        for (output in listOf(root, source, source.resolve("child"))) {
            assertFailsWith<IllegalArgumentException> {
                OccasionOutputSafety.clear(output, listOf(source))
            }
        }
        assertTrue(Files.exists(marker))
    }

    @Test
    fun protectsAllInputs() = fixture { root ->
        val inputs = listOf("source", "media-export", "library").map { Files.createDirectories(root.resolve(it)) }
        for (input in inputs) {
            assertFailsWith<IllegalArgumentException> {
                OccasionOutputSafety.validate(input.resolve("new"), inputs)
            }
        }
    }

    @Test
    fun rejectsUnrecognizedNonemptyDirectory() = fixture { root ->
        val output = Files.createDirectory(root.resolve("output"))
        val marker = Files.writeString(output.resolve("important.txt"), "keep")
        assertFailsWith<IllegalArgumentException> { OccasionOutputSafety.clear(output, emptyList()) }
        assertTrue(Files.exists(marker))
    }

    @Test
    fun allowsFreshAndExistingPackageOutput() = fixture { root ->
        val source = Files.createDirectory(root.resolve("source"))
        val output = root.resolve("output")
        OccasionOutputSafety.validate(output, listOf(source))
        Files.createDirectory(output)
        OccasionOutputSafety.validate(output, listOf(source))
        Files.writeString(output.resolve("manifest.json"), "{}")
        OccasionOutputSafety.clear(output, listOf(source))
        assertFalse(Files.exists(output))
        assertTrue(Files.exists(source))
    }
}
