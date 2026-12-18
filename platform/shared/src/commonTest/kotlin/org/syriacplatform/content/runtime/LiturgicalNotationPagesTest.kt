package org.syriacplatform.content.runtime

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlinx.coroutines.test.runTest
import org.syriacplatform.common.result.Result
import org.syriacplatform.common.types.GroupId
import org.syriacplatform.common.types.LiturgicalItemId
import org.syriacplatform.common.types.MediaAssetId
import org.syriacplatform.common.types.MelodyId
import org.syriacplatform.common.types.QintoId
import org.syriacplatform.common.types.QoloId
import org.syriacplatform.content.models.LiturgicalItem
import org.syriacplatform.content.models.LiturgicalItemTarget
import org.syriacplatform.content.models.MediaAsset
import org.syriacplatform.content.models.Melody
import org.syriacplatform.content.models.MelodyMedia
import org.syriacplatform.content.models.MelodyQintoAssignment
import org.syriacplatform.content.models.Qinto
import org.syriacplatform.content.models.Qolo

class LiturgicalNotationPagesTest {
    private val qolo = Qolo(QoloId(1), GroupId(1), 1, "Hymn", "hymn", null)
    private val itemId = LiturgicalItemId(1)
    private val melodies = (1L..5L).map {
        Melody(MelodyId(it), qolo.id, "Melody $it", "melody $it", true)
    }
    private fun image(id: Long) = MediaAsset(MediaAssetId(id), "IMAGE", "media/notation/$id.jpg")
    private val images = (11L..16L).map(::image)
    private val audio = MediaAsset(MediaAssetId(99), "AUDIO", "media/audio/99.mp3")

    private fun resolver(): RuntimeContentResolver {
        val content = RuntimeContent(
            entryPoints = emptyList(),
            occasions = emptyList(),
            prayers = emptyList(),
            prayerSequences = emptyList(),
            liturgicalItems = listOf(
                LiturgicalItem(
                    id = itemId,
                    target = LiturgicalItemTarget.Qolo(
                        qoloId = qolo.id,
                        effectiveMelodyId = null,
                        melodyCandidateIds = melodies.map { it.id },
                        verses = emptyList()
                    ),
                    usesWeeklyQinto = true
                )
            ),
            texts = emptyList(),
            petgomos = emptyList(),
            qolos = listOf(qolo),
            melodies = melodies,
            qintos = listOf(Qinto(QintoId(1), "First"), Qinto(QintoId(2), "Second")),
            melodyQintoAssignments = melodies.mapIndexed { index, melody ->
                MelodyQintoAssignment(melody.id, QintoId(if (index < 4) 1 else 2), null)
            },
            mediaAssets = images + audio,
            melodyMedia = listOf(
                MelodyMedia(1, MelodyId(1), MediaAssetId(12), "NOTATION", 2),
                MelodyMedia(2, MelodyId(1), MediaAssetId(11), "NOTATION", 1),
                MelodyMedia(3, MelodyId(1), audio.id, "RECORDING", 0),
                MelodyMedia(4, MelodyId(2), MediaAssetId(13), "NOTATION", 1),
                MelodyMedia(5, MelodyId(3), MediaAssetId(14), "NOTATION", 1),
                MelodyMedia(6, MelodyId(4), MediaAssetId(15), "NOTATION", 1),
                MelodyMedia(7, MelodyId(4), MediaAssetId(13), "NOTATION", 2),
                MelodyMedia(8, MelodyId(5), MediaAssetId(16), "NOTATION", 1)
            )
        )
        return RuntimeContentResolver(RuntimeContentStore(content, RuntimeContentIndex.from(content)))
    }

    @Test
    fun allFourMelodiesInSelectedQintoContributeOrderedUniqueNotations() = runTest {
        val resolver = resolver()
        val resolved = assertIs<Result.Success<ResolvedLiturgicalItem>>(
            resolver.resolveLiturgicalItemForQinto(itemId, QintoId(1))
        ).data
        assertEquals("First", resolved.item.qintoTitle)
        val ids = contextualNotationMelodyIds(resolved.target)
        assertEquals(melodies.take(4).map { it.id }, ids)
        val result = loadLiturgicalNotationPages(ids) { resolver.resolveMelodyNotations(it) }
        assertEquals(images.take(5), assertIs<Result.Success<List<MediaAsset>>>(result).data)

        val other = assertIs<Result.Success<ResolvedLiturgicalItem>>(
            resolver.resolveLiturgicalItemForQinto(itemId, QintoId(2))
        ).data
        assertEquals("Second", other.item.qintoTitle)
        val otherPages = loadLiturgicalNotationPages(contextualNotationMelodyIds(other.target)) {
            resolver.resolveMelodyNotations(it)
        }
        assertEquals(listOf(images.last()), assertIs<Result.Success<List<MediaAsset>>>(otherPages).data)
    }

    @Test
    fun noMelodyChoiceAndNoNotationAreSafe() = runTest {
        val first = melodies.first()
        val target = ResolvedLiturgicalItemTarget.Qolo(qolo, first, listOf(first, melodies[1]), emptyList())
        val ids = contextualNotationMelodyIds(target)
        assertEquals(listOf(first.id, melodies[1].id), ids)
        val pages = loadLiturgicalNotationPages(ids) { Result.Success(emptyList()) }
        assertEquals(emptyList(), assertIs<Result.Success<List<MediaAsset>>>(pages).data)
        val nonMelodic = ResolvedLiturgicalItemTarget.NonMelodicText(emptyList())
        val empty = loadLiturgicalNotationPages(contextualNotationMelodyIds(nonMelodic)) {
            error("Non-melodic items must not request notation")
        }
        assertEquals(emptyList(), assertIs<Result.Success<List<MediaAsset>>>(empty).data)
    }

    @Test
    fun invalidReferenceDoesNotSilentlyProduceAnIncompleteList() = runTest {
        val resolver = resolver()
        assertIs<Result.Failure>(
            loadLiturgicalNotationPages(listOf(MelodyId(1), MelodyId(999))) {
                resolver.resolveMelodyNotations(it)
            }
        )
    }
}
