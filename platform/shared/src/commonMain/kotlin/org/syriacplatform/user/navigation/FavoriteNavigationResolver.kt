package org.syriacplatform.user.navigation

import org.syriacplatform.common.types.*
import org.syriacplatform.content.runtime.RuntimeContentIndex
import org.syriacplatform.packageformat.loading.ShhimoDailyNavigation
import org.syriacplatform.user.models.FavoriteTarget

data class FavoriteNavigationTarget(
    val sequenceId: PrayerSequenceId,
    val itemId: LiturgicalItemId,
    val itemPosition: Int
)

class FavoriteNavigationResolver(
    private val index: RuntimeContentIndex,
    private val dailyNavigation: ShhimoDailyNavigation? = null
) {
    fun resolve(target: FavoriteTarget): FavoriteNavigationTarget? {
        val itemId = LiturgicalItemId(target.liturgicalItemId)
        if (itemId !in index.liturgicalItemsById) return null
        val sequenceIds = when (target) {
            is FavoriteTarget.OccasionPrayer -> {
                val occasion = index.occasionsById[OccasionId(target.occasionId)] ?: return null
                occasion.prayerSequenceIds.filter {
                    index.prayerSequencesById[it]?.prayerId == PrayerId(target.prayerId)
                }
            }
            is FavoriteTarget.BookPrayer -> {
                val navigation = dailyNavigation ?: return null
                if (navigation.bookId != target.bookId) return null
                navigation.days.filter { it.dayId == target.dayId }
                    .flatMap { it.prayers }
                    .filter { it.prayerId == target.prayerId }
                    .map { PrayerSequenceId(it.sequenceId) }
                    .filter { index.prayerSequencesById[it]?.prayerId == PrayerId(target.prayerId) }
            }
        }
        return sequenceIds.flatMap { id ->
            index.prayerSequencesById[id]?.liturgicalItemIds.orEmpty()
                .mapIndexedNotNull { position, candidate ->
                    if (candidate == itemId) FavoriteNavigationTarget(id, itemId, position) else null
                }
        }.singleOrNull()
    }
}
