package org.syriacplatform.packageformat

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import org.syriacplatform.common.result.Result
import org.syriacplatform.common.types.ErrorCode
import org.syriacplatform.common.types.LiturgicalItemId
import org.syriacplatform.common.types.MelodyId
import org.syriacplatform.common.types.PrayerId
import org.syriacplatform.common.types.QoloId
import org.syriacplatform.common.types.TextId
import org.syriacplatform.common.types.TextOccurrenceId
import org.syriacplatform.content.models.LiturgicalItem
import org.syriacplatform.content.models.LiturgicalItemTarget
import org.syriacplatform.content.models.prayerIndexTitle
import org.syriacplatform.content.models.PrayerSequence
import org.syriacplatform.packageformat.dto.LiturgicalItemJsonDto
import org.syriacplatform.packageformat.dto.PackageCollectionJsonDto
import org.syriacplatform.packageformat.dto.PrayerSequenceJsonDto
import org.syriacplatform.packageformat.mappers.toDomain
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PrayerSequenceAndLiturgicalItemTest {

    private val json = Json {
        ignoreUnknownKeys = true
    }

    @Test
    fun prayerSequencePreservesLiturgicalItemOrder() {
        val collection = json.decodeFromString<
                PackageCollectionJsonDto<PrayerSequenceJsonDto>
                >(
            prayerSequencesJson
        )

        val result = collection.items.single().toDomain()
        val sequence =
            assertIs<Result.Success<PrayerSequence>>(result).data

        assertEquals(
            301L,
            sequence.id.value
        )

        assertEquals(
            PrayerId(201),
            sequence.prayerId
        )

        assertEquals(
            listOf(
                LiturgicalItemId(503),
                LiturgicalItemId(501),
                LiturgicalItemId(502)
            ),
            sequence.liturgicalItemIds
        )
    }

    @Test
    fun textLiturgicalItemIsDecodedAndMapped() {
        val collection = decodeLiturgicalItems()

        val result = collection.items[0].toDomain()
        val item =
            assertIs<Result.Success<LiturgicalItem>>(result).data

        assertEquals(
            501L,
            item.id.value
        )

        val target =
            assertIs<LiturgicalItemTarget.Text>(item.target)

        assertEquals(
            TextId(1001),
            target.textId
        )
    }

    @Test
    fun nonMelodicTextWithContextualOccurrencesIsAccepted() {
        val payload = """
            {
              "id": 4132,
              "type": "text",
              "targetId": 0,
              "noteId": 349,
              "verses": [
                {"id": 9001, "textId": 1001, "petgomoId": null},
                {"id": 9002, "textId": 1002, "petgomoId": null},
                {"id": 9003, "textId": 1001, "petgomoId": null}
              ]
            }
        """.trimIndent()

        val dto = json.decodeFromString<LiturgicalItemJsonDto>(payload)
        val result = dto.toDomain()
        val item = assertIs<Result.Success<LiturgicalItem>>(result).data

        assertEquals(LiturgicalItemId(4132), item.id)
        assertEquals(349L, item.noteId)
        assertNull(item.indexTitle)
        val target = assertIs<LiturgicalItemTarget.NonMelodicText>(item.target)
        assertEquals(
            listOf(TextOccurrenceId(9001), TextOccurrenceId(9002), TextOccurrenceId(9003)),
            target.verses.map { it.id }
        )
        assertEquals(
            listOf(TextId(1001), TextId(1002), TextId(1001)),
            target.verses.map { it.textId }
        )
    }

    @Test
    fun optionalEditorialTitleOverridesOnlyThePrayerIndexLabel() {
        val payload = """
            {
              "id": 4132,
              "type": "text",
              "targetId": 0,
              "locationTitle": "ܣܶܕܪܳܐ",
              "indexTitle": "  صلاة التوبة  ",
              "verses": [{"id": 9001, "textId": 1001}]
            }
        """.trimIndent()
        val dto = json.decodeFromString<LiturgicalItemJsonDto>(payload)
        val custom = assertIs<Result.Success<LiturgicalItem>>(dto.toDomain()).data
        assertEquals("صلاة التوبة", custom.indexTitle)
        assertEquals("ܣܶܕܪܳܐ", custom.locationTitle)
        assertEquals("صلاة التوبة", custom.prayerIndexTitle(fallback = "Text"))
        val missing = assertIs<Result.Success<LiturgicalItem>>(
            dto.copy(indexTitle = null).toDomain()
        ).data
        val blank = assertIs<Result.Success<LiturgicalItem>>(
            dto.copy(indexTitle = "  ").toDomain()
        ).data
        assertNull(blank.indexTitle)
        assertEquals("ܣܶܕܪܳܐ", missing.prayerIndexTitle(fallback = "Text"))
        assertEquals("ܣܶܕܪܳܐ", blank.prayerIndexTitle(fallback = "Text"))
        assertEquals("Text", missing.copy(locationTitle = null).prayerIndexTitle(fallback = "Text"))
        assertEquals("ܣܶܕܪܳܐ: Qolo name", missing.prayerIndexTitle(qoloName = "Qolo name", fallback = "Qolo"))
        assertEquals("صلاة التوبة", custom.prayerIndexTitle(qoloName = "Qolo name", fallback = "Qolo"))
    }

    @Test
    fun qoloLiturgicalItemIsDecodedWithEffectiveMelody() {
        val collection = decodeLiturgicalItems()

        val result = collection.items[1].toDomain()
        val item =
            assertIs<Result.Success<LiturgicalItem>>(result).data

        assertEquals(
            502L,
            item.id.value
        )

        val target =
            assertIs<LiturgicalItemTarget.Qolo>(item.target)

        assertEquals(
            QoloId(438),
            target.qoloId
        )

        assertEquals(
            MelodyId(75),
            target.effectiveMelodyId
        )

        assertEquals(
            1,
            target.verses.size
        )

        assertEquals(
            TextOccurrenceId(9001),
            target.verses.single().id
        )

        assertEquals(
            TextId(1002),
            target.verses.single().textId
        )
    }

    @Test
    fun qoloWithoutEffectiveMelodyIsAccepted() {
        val dto =
            LiturgicalItemJsonDto(
                id = 502L,
                type = "qolo",
                targetId = 801L,
                effectiveMelodyId = null,
                petgomoId = null,
                verses = emptyList()
            )

        val result =
            dto.toDomain()

        val success =
            assertIs<Result.Success<LiturgicalItem>>(
                result
            )

        val target =
            assertIs<LiturgicalItemTarget.Qolo>(
                success.data.target
            )

        assertEquals(
            QoloId(801L),
            target.qoloId
        )

        assertNull(
            target.effectiveMelodyId
        )

        assertTrue(
            target.melodyCandidateIds.isEmpty()
        )
    }

    @Test
    fun textWithEffectiveMelodyProducesFailure() {
        val dto = LiturgicalItemJsonDto(
            id = 505,
            type = "text",
            targetId = 1001,
            effectiveMelodyId = 75
        )

        val result = dto.toDomain()
        val failure =
            assertIs<Result.Failure>(result)

        assertEquals(
            ErrorCode.INVALID_PACKAGE_DATA,
            failure.error.code
        )

        assertEquals(
            "Text liturgical item must not declare effectiveMelodyId: 505",
            failure.error.message
        )
    }

    @Test
    fun unsupportedLiturgicalItemTypeProducesFailure() {
        val dto = LiturgicalItemJsonDto(
            id = 506,
            type = "reading",
            targetId = 1200
        )

        val result = dto.toDomain()
        val failure =
            assertIs<Result.Failure>(result)

        assertEquals(
            ErrorCode.UNEXPECTED_ENTITY_TYPE,
            failure.error.code
        )

        assertEquals(
            "Unsupported liturgical item type: reading",
            failure.error.message
        )
    }

    @Test
    fun qoloWithAmbiguousMelodyCandidatesIsAccepted() {
        val dto =
            LiturgicalItemJsonDto(
                id = 503L,
                type = "qolo",
                targetId = 116L,
                effectiveMelodyId = null,
                melodyCandidateIds =
                    listOf(
                        119L,
                        1965L
                    ),
                petgomoId = null,
                verses = emptyList()
            )

        val result =
            dto.toDomain()

        val success =
            assertIs<Result.Success<LiturgicalItem>>(
                result
            )

        val target =
            assertIs<LiturgicalItemTarget.Qolo>(
                success.data.target
            )

        assertEquals(
            QoloId(116L),
            target.qoloId
        )

        assertNull(
            target.effectiveMelodyId
        )

        assertEquals(
            listOf(
                MelodyId(119L),
                MelodyId(1965L)
            ),
            target.melodyCandidateIds
        )
    }

    private fun decodeLiturgicalItems():
            PackageCollectionJsonDto<LiturgicalItemJsonDto> {
        return json.decodeFromString(
            liturgicalItemsJson
        )
    }

    private companion object {

        val prayerSequencesJson = """
            {
              "items": [
                {
                  "id": 301,
                  "prayerId": 201,
                  "liturgicalItemIds": [
                    503,
                    501,
                    502
                  ]
                }
              ]
            }
        """.trimIndent()

        val liturgicalItemsJson = """
            {
              "items": [
                {
                  "id": 501,
                  "type": "text",
                  "targetId": 1001
                },
                {
                  "id": 502,
                  "type": "qolo",
                  "targetId": 438,
                  "effectiveMelodyId": 75,
                  "verses": [
                    {
                      "id": 9001,
                      "textId": 1002,
                      "petgomoId": null
                    }
                  ]
                }
              ]
            }
        """.trimIndent()
    }
}