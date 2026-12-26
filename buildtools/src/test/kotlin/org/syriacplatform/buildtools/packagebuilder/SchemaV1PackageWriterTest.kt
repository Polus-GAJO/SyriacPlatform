package org.syriacplatform.buildtools.packagebuilder

import java.nio.file.Files
import java.nio.file.Path
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.syriacplatform.buildtools.preview.DevelopmentPreviewSlice
import org.syriacplatform.buildtools.schema.SchemaV1CanonicalMapper
import org.syriacplatform.buildtools.schema.SchemaV1CompositionMapper
import org.syriacplatform.buildtools.schema.SchemaV1NavigationMapper
import org.syriacplatform.buildtools.source.AuthorSourceDataLoader
import kotlinx.serialization.json.JsonNull
import org.syriacplatform.buildtools.schema.SchemaV1PerformanceMedia
import org.syriacplatform.buildtools.schema.SchemaV1MediaTimingSet
import org.syriacplatform.buildtools.schema.SchemaV1MediaSegment
import org.syriacplatform.buildtools.schema.SchemaV1TextOccurrenceMediaSegment

class SchemaV1PackageWriterTest {

    private val loader =
        AuthorSourceDataLoader()

    private val canonicalMapper =
        SchemaV1CanonicalMapper()

    private val compositionMapper =
        SchemaV1CompositionMapper()

    private val previewSlice =
        DevelopmentPreviewSlice()

    private val navigationMapper =
        SchemaV1NavigationMapper()

    private val assembler =
        SchemaV1PreviewPackageAssembler()

    private val writer =
        SchemaV1PackageWriter()

    private val json =
        Json {
            ignoreUnknownKeys = false
        }

    @Test
    fun writesMelodyMediaRelationshipsWithNotationRoleAndSort() {
        val source = loader.load(representativeExportDirectory())
        val canonical = canonicalMapper.map(source)
        val composition = previewSlice.create(compositionMapper.map(source))
        val navigation = navigationMapper.map(source, composition)
        val assembled = assembler.assemble(
            canonical = canonical,
            composition = composition,
            navigation = navigation,
            config = OccasionPackageBuildConfig.developmentPreview(
                occasionId = source.occasion.id
            )
        )
        val packageData = assembled.copy(
            melodyMedia = listOf(
                org.syriacplatform.buildtools.schema.SchemaV1MelodyMedia(
                    id = 42L,
                    melodyId = 100L,
                    mediaAssetId = 20L,
                    role = "NOTATION",
                    sort = 2L
                ),
                org.syriacplatform.buildtools.schema.SchemaV1MelodyMedia(
                    id = 43L,
                    melodyId = 100L,
                    mediaAssetId = 21L,
                    role = "RECORDING",
                    sort = 1L
                )
            )
        )
        val output = Files.createTempDirectory("melody-media-writer-test")
        try {
            writer.write(packageData, output)
            val relationships = readCollection(
                output.resolve("content").resolve("melody-media.json")
            )
            assertEquals(2, relationships.size)
            assertEquals("NOTATION",
                relationships[0].jsonObject.getValue("role").jsonPrimitive.content)
            assertEquals("100",
                relationships[0].jsonObject.getValue("melodyId").jsonPrimitive.content)
            assertEquals("20",
                relationships[0].jsonObject.getValue("mediaAssetId").jsonPrimitive.content)
            assertEquals("2",
                relationships[0].jsonObject.getValue("sort").jsonPrimitive.content)
            assertEquals("RECORDING",
                relationships[1].jsonObject.getValue("role").jsonPrimitive.content)
        } finally {
            output.toFile().deleteRecursively()
        }
    }

    @Test
    fun writesOptionalIndexTitleWithoutReplacingLocationTitle() {
        val original = loader.load(representativeExportDirectory())
        val linked = original.occasionLinks.mapNotNull { it.existsInId }.toSet()
        val textItem = original.existsIn.first { item ->
            item.id in linked && item.itemType != "PRAYER_NOTE" &&
                original.existsInTexts.any { it.existsInId == item.id && it.textId != null }
        }
        val qoloItem = original.existsIn.first {
            it.id in linked && it.id != textItem.id && it.itemType != "PRAYER_NOTE" &&
                it.qoloId != null && it.qoloId != 0L
        }
        val source = original.copy(
            existsIn = original.existsIn.map { item ->
                when (item.id) {
                    textItem.id -> item.copy(qoloId = null, qintoId = null, locationId = 11L,
                        indexTitle = "صلاة التوبة")
                    qoloItem.id -> item.copy(locationId = 11L, indexTitle = "عنوان الترتيلة")
                    else -> item
                }
            },
            locations = original.locations.filterNot { it.id == 11L } +
                org.syriacplatform.buildtools.source.models.LocationSource(11L, "ܣܶܕܪܳܐ")
        )
        val canonical = canonicalMapper.map(source)
        val composition = previewSlice.create(compositionMapper.map(source))
        val navigation = navigationMapper.map(source, composition)
        val assembled = assembler.assemble(
            canonical = canonical,
            composition = composition,
            navigation = navigation,
            config = OccasionPackageBuildConfig.developmentPreview(occasionId = source.occasion.id)
        )
        val output = Files.createTempDirectory("prayer-index-title-test")
        try {
            writer.write(assembled, output)
            val items = readCollection(output.resolve("content/liturgical-items.json"))
                .map { it.jsonObject }
            val text = items.single { it.getValue("id").jsonPrimitive.content == textItem.id.toString() }
            val qolo = items.single { it.getValue("id").jsonPrimitive.content == qoloItem.id.toString() }
            assertEquals("text", text.getValue("type").jsonPrimitive.content)
            assertEquals("صلاة التوبة", text.getValue("indexTitle").jsonPrimitive.content)
            assertEquals("qolo", qolo.getValue("type").jsonPrimitive.content)
            assertEquals("عنوان الترتيلة", qolo.getValue("indexTitle").jsonPrimitive.content)
            assertEquals("ܣܶܕܪܳܐ", text.getValue("locationTitle").jsonPrimitive.content)
            assertEquals("ܣܶܕܪܳܐ", qolo.getValue("locationTitle").jsonPrimitive.content)
            assertTrue(items.filterNot { it == text || it == qolo }.all { "indexTitle" !in it })
        } finally {
            output.toFile().deleteRecursively()
        }
    }

    @Test
    fun writesPhysicalSchemaV1DevelopmentPreviewPackage() {
        val source =
            loader.load(
                representativeExportDirectory()
            )

        val canonical =
            canonicalMapper.map(source)

        val fullComposition =
            compositionMapper.map(source)

        val preview =
            previewSlice.create(
                fullComposition
            )

        val navigation =
            navigationMapper.map(
                source = source,
                composition = preview
            )

        val config =
            OccasionPackageBuildConfig
                .developmentPreview(
                    occasionId =
                        source.occasion.id
                )

        val packageData =
            assembler.assemble(
                canonical = canonical,
                composition = preview,
                navigation = navigation,
                config = config
            )

        val output =
            outputDirectory()

        if (Files.exists(output)) {
            output.toFile()
                .deleteRecursively()
        }

        writer.write(
            packageData = packageData,
            outputDirectory = output
        )

        assertTrue(
            Files.isRegularFile(
                output.resolve(
                    "manifest.json"
                )
            )
        )

        assertTrue(
            Files.isDirectory(
                output.resolve("content")
            )
        )

        assertTrue(
            Files.isDirectory(
                output.resolve("media")
            )
        )

        val requiredFiles =
            listOf(
                "entry-points.json",
                "occasions.json",
                "prayers.json",
                "prayer-sequences.json",
                "liturgical-items.json",
                "texts.json",
                "qolos.json",
                "melodies.json"
            )

        requiredFiles.forEach {
                fileName ->

            assertTrue(
                Files.isRegularFile(
                    output
                        .resolve("content")
                        .resolve(fileName)
                ),
                "Expected generated file: $fileName"
            )
        }

        val liturgicalItems =
            readCollection(
                output
                    .resolve("content")
                    .resolve(
                        "liturgical-items.json"
                    )
            )

        assertEquals(
            52,
            liturgicalItems.size
        )

        assertTrue(
            liturgicalItems.all {
                it.jsonObject[
                    "type"
                ]?.jsonPrimitive?.content ==
                        "qolo"
            }
        )

        assertEquals(
            20,
            liturgicalItems.count {
                it.jsonObject[
                    "effectiveMelodyId"
                ] != JsonNull
            }
        )

        assertEquals(
            32,
            liturgicalItems.count {
                it.jsonObject[
                    "effectiveMelodyId"
                ] == JsonNull
            }
        )

        assertEquals(
            3,
            liturgicalItems.count {
                it.jsonObject
                    .getValue(
                        "melodyCandidateIds"
                    )
                    .jsonArray
                    .size > 1
            }
        )

        assertEquals(
            29,
            liturgicalItems.count {
                    item ->

                item.jsonObject[
                    "effectiveMelodyId"
                ] == JsonNull &&
                        item.jsonObject
                            .getValue(
                                "melodyCandidateIds"
                            )
                            .jsonArray
                            .isEmpty()
            }
        )

        val writtenOccurrences =
            liturgicalItems
                .flatMap {
                    it.jsonObject
                        .getValue("verses")
                        .jsonArray
                }

        val expectedOccurrenceIds =
            source.existsInTexts
                .filter { occurrence ->
                    occurrence.existsInId in
                            liturgicalItems
                                .map {
                                    it.jsonObject
                                        .getValue("id")
                                        .jsonPrimitive
                                        .content
                                        .toLong()
                                }
                                .toSet()
                }
                .map {
                    it.id
                }
                .toSet()

        assertEquals(
            expectedOccurrenceIds,
            writtenOccurrences
                .map {
                    it.jsonObject
                        .getValue("id")
                        .jsonPrimitive
                        .content
                        .toLong()
                }
                .toSet()
        )

        val qolos =
            readCollection(
                output
                    .resolve("content")
                    .resolve("qolos.json")
            )

        assertTrue(
            qolos.isNotEmpty()
        )

        val manifest =
            json.parseToJsonElement(
                Files.readString(
                    output.resolve(
                        "manifest.json"
                    )
                )
            ).jsonObject

        val compatibility =
            manifest
                .getValue("compatibility")
                .jsonObject

        assertEquals(
            "1.0.0",
            compatibility[
                "minimumCoreVersion"
            ]?.jsonPrimitive?.content
        )

        assertEquals(
            "1.0",
            compatibility[
                "targetSchemaVersion"
            ]?.jsonPrimitive?.content
        )

        val build =
            manifest
                .getValue("build")
                .jsonObject

        assertEquals(
            "2026-08-18T00:00:00Z",
            build[
                "generatedAt"
            ]?.jsonPrimitive?.content
        )

        assertEquals(
            "working-tree",
            build[
                "buildRevision"
            ]?.jsonPrimitive?.content
        )

        assertEquals(
            "1.0",
            manifest[
                "schemaVersion"
            ]?.jsonPrimitive?.content
        )

        assertEquals(
            "Occasion",
            manifest[
                "profile"
            ]?.jsonPrimitive?.content
        )

        /*
         * Qintos are deliberately absent from this
         * development-preview package.
         */
        assertFalse(
            Files.exists(
                output
                    .resolve("content")
                    .resolve("qintos.json")
            )
        )
    }


    @Test
    fun writesPerformanceTimingCollectionsWithCanonicalReferences() {
        val source =
            loader.load(
                representativeExportDirectory()
            )

        val canonical =
            canonicalMapper.map(source)

        val fullComposition =
            compositionMapper.map(source)

        val preview =
            previewSlice.create(fullComposition)

        val navigation =
            navigationMapper.map(
                source = source,
                composition = preview
            )

        val occurrence =
            preview.prayers
                .flatMap { it.resolvedItems }
                .flatMap { it.verses }
                .first()

        val liturgicalItemId =
            preview.prayers
                .flatMap { it.resolvedItems }
                .first { item ->
                    item.verses.any { it.id == occurrence.id }
                }
                .id

        val media =
            org.syriacplatform.buildtools.schema.SchemaV1CanonicalMedia(
                mediaAssets = emptyList(),
                melodyMedia = emptyList(),
                performanceMedia = listOf(
                    SchemaV1PerformanceMedia(
                        id = 401L,
                        liturgicalItemId = liturgicalItemId,
                        mediaAssetId = 301L,
                        role = "PERFORMANCE",
                        sort = 1L,
                        mediaTimingSetId = 701L
                    )
                ),
                mediaTimingSets = listOf(
                    SchemaV1MediaTimingSet(
                        id = 701L,
                        mediaAssetId = 301L,
                        name = null
                    )
                ),
                mediaSegments = listOf(
                    SchemaV1MediaSegment(
                        id = 801L,
                        mediaTimingSetId = 701L,
                        sequence = 1L,
                        startMs = null,
                        endMs = 1250L
                    )
                ),
                textOccurrenceMediaSegments = listOf(
                    SchemaV1TextOccurrenceMediaSegment(
                        id = 901L,
                        textOccurrenceId = occurrence.id,
                        mediaSegmentId = 801L
                    )
                )
            )

        val packageData =
            assembler.assemble(
                canonical = canonical,
                composition = preview,
                navigation = navigation,
                config =
                    OccasionPackageBuildConfig
                        .developmentPreview(
                            occasionId = source.occasion.id
                        ),
                media = media
            )

        val output =
            outputDirectory()
                .resolve("performance-timing-writer-test")

        if (Files.exists(output)) {
            output.toFile().deleteRecursively()
        }

        writer.write(
            packageData = packageData,
            outputDirectory = output
        )

        val performance =
            readCollection(
                output.resolve("content/performance-media.json")
            ).single().jsonObject

        assertEquals(
            liturgicalItemId.toString(),
            performance.getValue("liturgicalItemId").jsonPrimitive.content
        )
        assertEquals(
            "701",
            performance.getValue("mediaTimingSetId").jsonPrimitive.content
        )

        val timingSet =
            readCollection(
                output.resolve("content/media-timing-sets.json")
            ).single().jsonObject

        assertEquals(
            "301",
            timingSet.getValue("mediaAssetId").jsonPrimitive.content
        )
        assertEquals(JsonNull, timingSet.getValue("name"))

        val segment =
            readCollection(
                output.resolve("content/media-segments.json")
            ).single().jsonObject

        assertEquals(
            "701",
            segment.getValue("mediaTimingSetId").jsonPrimitive.content
        )
        assertEquals(JsonNull, segment.getValue("startMs"))
        assertEquals(
            "1250",
            segment.getValue("endMs").jsonPrimitive.content
        )

        val relation =
            readCollection(
                output.resolve(
                    "content/text-occurrence-media-segments.json"
                )
            ).single().jsonObject

        assertEquals(
            occurrence.id.toString(),
            relation.getValue("textOccurrenceId").jsonPrimitive.content
        )
        assertEquals(
            "801",
            relation.getValue("mediaSegmentId").jsonPrimitive.content
        )
    }

    private fun readCollection(
        path: Path
    ) =
        json.parseToJsonElement(
            Files.readString(path)
        )
            .jsonObject
            .getValue("items")
            .jsonArray

    private fun representativeExportDirectory():
            Path {

        return Path.of(
            "..",
            "author-database",
            "samples",
            "mapping-analysis"
        ).toAbsolutePath().normalize()
    }

    private fun outputDirectory():
            Path {

        return Path.of(
            "..",
            "buildtools",
            "build",
            "generated",
            "occasion-1-preview"
        ).toAbsolutePath().normalize()
    }
}