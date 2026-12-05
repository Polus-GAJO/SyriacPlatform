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
    fun refreshed(entry: org.syriacplatform.user.models.FavoriteEntry): org.syriacplatform.user.models.FavoriteEntry {
        val resolved = resolve(entry.target) ?: return entry
        val item = index.liturgicalItemsById[resolved.itemId] ?: return entry
        val textId = when (val target = item.target) {
            is org.syriacplatform.content.models.LiturgicalItemTarget.Text -> target.textId
            is org.syriacplatform.content.models.LiturgicalItemTarget.Qolo -> target.verses.firstOrNull()?.textId
            is org.syriacplatform.content.models.LiturgicalItemTarget.NonMelodicText -> target.verses.firstOrNull()?.textId
            is org.syriacplatform.content.models.LiturgicalItemTarget.UnresolvedQolo -> target.verses.firstOrNull()?.textId
        }
        val qolo = (item.target as? org.syriacplatform.content.models.LiturgicalItemTarget.Qolo)?.let { index.qolosById[it.qoloId]?.name }
        val title = qolo?.takeIf { it.isNotBlank() }
            ?: textId?.let { index.textsById[it]?.syriac }?.take(120)
            ?: item.locationTitle ?: entry.displaySnapshot.title
        val group = when (val target = entry.target) {
            is FavoriteTarget.OccasionPrayer -> index.occasionsById[OccasionId(target.occasionId)]?.name
            is FavoriteTarget.BookPrayer -> dailyNavigation?.days?.firstOrNull { it.dayId == target.dayId }?.let {
                it.dayName ?: entry.displaySnapshot.path.substringBefore(" - ")
            }
        }
        val prayer = index.prayerSequencesById[resolved.sequenceId]?.prayerId?.let { index.prayersById[it]?.name }
        val path = listOfNotNull(group, prayer, item.locationTitle).joinToString(" - ").ifBlank { entry.displaySnapshot.path }
        return entry.copy(displaySnapshot = org.syriacplatform.user.models.FavoriteDisplaySnapshot(title, path))
    }

    fun ordered(entries: List<org.syriacplatform.user.models.FavoriteEntry>): List<org.syriacplatform.user.models.FavoriteEntry> {
        data class Rank(val group: Int, val prayer: Int, val item: Int)
        val occasionOrder = index.occasionsById.keys.withIndex().associate { it.value to it.index }
        val ranked = entries.map { entry ->
            val resolved = resolve(entry.target)
            val rank = if (resolved == null) null else when (val target = entry.target) {
                is FavoriteTarget.OccasionPrayer -> {
                    val id = OccasionId(target.occasionId)
                    val group = occasionOrder[id]
                    val prayer = index.occasionsById[id]?.prayerSequenceIds?.indexOf(resolved.sequenceId)
                    if (group != null && prayer != null && prayer >= 0) Rank(group, prayer, resolved.itemPosition) else null
                }
                is FavoriteTarget.BookPrayer -> {
                    val days = dailyNavigation?.days.orEmpty()
                    val group = days.indexOfFirst { it.dayId == target.dayId }
                    val prayer = days.getOrNull(group)?.prayers?.indexOfFirst { it.sequenceId == resolved.sequenceId.value }
                    if (group >= 0 && prayer != null && prayer >= 0) Rank(group, prayer, resolved.itemPosition) else null
                }
            }
            entry to rank
        }
        return ranked.sortedWith(compareBy({ it.second?.group ?: Int.MAX_VALUE },
            { it.second?.prayer ?: Int.MAX_VALUE }, { it.second?.item ?: Int.MAX_VALUE })).map { refreshed(it.first) }
    }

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
