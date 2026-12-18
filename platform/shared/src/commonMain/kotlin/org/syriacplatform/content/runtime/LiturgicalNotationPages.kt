package org.syriacplatform.content.runtime

import org.syriacplatform.common.result.Result
import org.syriacplatform.common.types.MelodyId
import org.syriacplatform.content.models.MediaAsset

/** The resolved liturgical context already restricts melodies by Qolo, assignment and qinto. */
internal fun contextualNotationMelodyIds(target: ResolvedLiturgicalItemTarget?): List<MelodyId> =
    if (target is ResolvedLiturgicalItemTarget.Qolo) {
        (listOfNotNull(target.effectiveMelody) + target.melodyCandidates)
            .distinctBy { it.id }.map { it.id }
    } else emptyList()

/** Collect every contextual melody's notation, preserving candidate and page order. */
internal suspend fun loadLiturgicalNotationPages(
    melodyIds: List<MelodyId>,
    load: suspend (MelodyId) -> Result<List<MediaAsset>>
): Result<List<MediaAsset>> {
    val pages = mutableListOf<MediaAsset>()
    for (id in melodyIds.distinct()) {
        when (val result = load(id)) {
            is Result.Success -> pages.addAll(result.data)
            is Result.Failure -> return result
        }
    }
    return Result.Success(pages.distinctBy { it.id })
}
