package org.syriacplatform.buildtools.packagebuilder

import java.nio.file.Files
import java.nio.file.Path
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.time.Instant
import kotlinx.serialization.json.*

/** CLI finalization after all content and media (including daily navigation) are written. */
internal object PackageTraceability {
    fun contentVersion(root: Path): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val files = listOf("content", "media").flatMap { folder ->
            val directory = root.resolve(folder)
            if (!Files.exists(directory)) emptyList()
            else Files.walk(directory).use { stream ->
                stream.filter { Files.isRegularFile(it) }.toList()
            }
        }.sortedBy { root.relativize(it).joinToString("/") }
        val buffer = ByteArray(65536)
        for (file in files) {
            val name = root.relativize(file).joinToString("/").toByteArray(Charsets.UTF_8)
            digest.update(ByteBuffer.allocate(4).putInt(name.size).array())
            digest.update(name)
            digest.update(ByteBuffer.allocate(8).putLong(Files.size(file)).array())
            Files.newInputStream(file).use { input ->
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    digest.update(buffer,0,count)
                }
            }
        }
        return "sha256:" + digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
    }

    fun finalizePackage(root: Path) {
        val path = root.resolve("manifest.json")
        val manifest = Json.parseToJsonElement(Files.readString(path)).jsonObject
        val build = manifest.getValue("build").jsonObject
        val updated = JsonObject(manifest + mapOf(
            "contentVersion" to JsonPrimitive(contentVersion(root)),
            "build" to JsonObject(build + mapOf(
                "generatedAt" to JsonPrimitive(Instant.now().toString()),
                "buildRevision" to JsonPrimitive(revision())
            ))
        ))
        Files.writeString(path, Json { prettyPrint = true }.encodeToString(JsonObject.serializer(),updated) + "\n")
    }

    private fun revision(): String = try {
        fun git(vararg args: String): String? {
            val process = ProcessBuilder(listOf("git") + args).redirectErrorStream(true).start()
            val output = process.inputStream.bufferedReader().use { it.readText() }.trim()
            return if (process.waitFor() == 0) output else null
        }
        val head = git("rev-parse","HEAD")
        val status = git("status","--porcelain","--untracked-files=no")
        if (head == null || status == null) "unknown"
        else head + if (status.isNotEmpty()) "-dirty" else ""
    } catch (_: java.io.IOException) { "unknown" }
}
