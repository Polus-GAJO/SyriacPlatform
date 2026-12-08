package org.syriacplatform.buildtools.packagebuilder

import java.nio.file.Files
import java.nio.file.Path
import org.syriacplatform.buildtools.schema.SchemaV1MediaAsset
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Book-profile navigation is written separately from Occasion navigation. */
class ShhimoDailyPackageWriter(
    private val contentWriter: SchemaV1PackageWriter = SchemaV1PackageWriter()
) {
    fun write(bookId: Long, data: ShhimoDailyPackage, output: Path, mediaLibraryRoot: Path? = null, sourceMediaAssets: List<SchemaV1MediaAsset> = emptyList()) {
        require(bookId > 0L)
        require(data.content.entryPoints.isEmpty() && data.content.occasions.isEmpty()) {
            "Book packages must not contain Occasion navigation."
        }
        ShhimoNavigationIntegrity.validate(data.days, data.content.prayerSequences)
        contentWriter.write(data.content, output, mediaLibraryRoot, sourceMediaAssets)
        val navigation = buildJsonObject {
            put("bookId", bookId)
            put("days", buildJsonArray {
                data.days.forEach { day ->
                    add(buildJsonObject {
                        put("dayId", day.dayId)
                        day.dayName?.let { put("dayName", it) }
                        put("prayers", buildJsonArray {
                            day.prayers.forEach { prayer ->
                                add(buildJsonObject {
                                    put("prayerId", prayer.prayerId)
                                    put("sequenceId", prayer.sequenceId)
                                })
                            }
                        })
                    })
                }
            })
        }
        Files.writeString(
            output.resolve("content").resolve("book-daily-navigation.json"),
            Json { prettyPrint = true }.encodeToString(
                kotlinx.serialization.json.JsonObject.serializer(), navigation
            )
        )
        // These two collections belong exclusively to the Occasion profile.
        Files.deleteIfExists(output.resolve("content/entry-points.json"))
        Files.deleteIfExists(output.resolve("content/occasions.json"))
    }
}
