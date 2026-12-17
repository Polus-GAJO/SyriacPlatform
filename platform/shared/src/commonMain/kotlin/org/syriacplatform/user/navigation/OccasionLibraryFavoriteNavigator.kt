package org.syriacplatform.user.navigation

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.syriacplatform.common.result.Result
import org.syriacplatform.common.types.ErrorCode
import org.syriacplatform.common.types.OccasionId
import org.syriacplatform.common.types.PlatformError
import org.syriacplatform.content.library.LocalOccasionLibrary
import org.syriacplatform.content.library.OccasionLibraryEntry
import org.syriacplatform.navigation.AppSessionState
import org.syriacplatform.navigation.liturgicalReadingDestination
import org.syriacplatform.user.models.FavoriteEntry
import org.syriacplatform.user.models.FavoriteTarget

/** Read-only view over saved entries. Unavailable targets are never removed from storage. */
data class OccasionLibraryFavoritesPresentation(
    val entries: List<FavoriteEntry>,
    val unavailableTargets: Set<FavoriteTarget>
)

/** A freshly resolved authored identity, bound to the current admitted package. */
data class OccasionFavoriteReadingTarget(
    val entry: OccasionLibraryEntry,
    val session: AppSessionState
)

/**
 * Favorites are durable authored identities, unlike revision-bound search hits.
 * Resolve through the current registry; do not match bare item IDs across packages.
 * This layer never writes to the favorites store.
 */
class OccasionLibraryFavoriteNavigator(private val library: LocalOccasionLibrary) {
    suspend fun present(entries: List<FavoriteEntry>): Result<OccasionLibraryFavoritesPresentation> {
        val snapshot = library.snapshot()
        val available = mutableListOf<FavoriteEntry>()
        val resolvedTargets = mutableSetOf<FavoriteTarget>()
        for (session in snapshot.sessions) {
            currentCoroutineContext().ensureActive()
            val candidates = entries.filter {
                (it.target as? FavoriteTarget.OccasionPrayer)?.occasionId == session.entry.occasion.id.value
            }
            if (candidates.isEmpty()) continue
            val store = when (val loaded = session.repository.loadRuntimeStore()) {
                is Result.Success -> loaded.data
                is Result.Failure -> return loaded
            }
            val resolver = FavoriteNavigationResolver(store.index)
            val valid = candidates.filter { resolver.resolve(it.target) != null }
            available.addAll(resolver.ordered(valid))
            resolvedTargets.addAll(valid.map { it.target })
        }
        val unavailable = entries.filterNot { it.target in resolvedTargets }
        currentCoroutineContext().ensureActive()
        if (library.snapshot() != snapshot) return failure(
            ErrorCode.INVALID_STATE, "Library membership changed. Reopen favorites."
        )
        return Result.Success(OccasionLibraryFavoritesPresentation(
            available + unavailable, unavailable.map { it.target }.toSet()
        ))
    }

    /** Freshly resolve an exact authored membership before opening a reader. */
    suspend fun prepareReading(target: FavoriteTarget): Result<OccasionFavoriteReadingTarget> {
        val authored = target as? FavoriteTarget.OccasionPrayer
            ?: return failure(ErrorCode.INVALID_ARGUMENT, "Favorite belongs to another application.")
        val snapshot = library.snapshot()
        val session = snapshot.sessions.singleOrNull { it.entry.occasion.id == OccasionId(authored.occasionId) }
            ?: return failure(ErrorCode.CONTENT_NOT_FOUND, "Favorite occasion is not available.")
        val store = when (val loaded = session.repository.loadRuntimeStore()) {
            is Result.Success -> loaded.data
            is Result.Failure -> return loaded
        }
        val resolved = FavoriteNavigationResolver(store.index).resolve(authored)
            ?: return failure(ErrorCode.CONTENT_NOT_FOUND, "Favorite prayer/item is missing or ambiguous.")
        val item = when (val loaded = session.repository.loadLiturgicalItem(resolved.itemId)) {
            is Result.Success -> loaded.data
            is Result.Failure -> return loaded
        }
        currentCoroutineContext().ensureActive()
        if (library.snapshot() != snapshot) return failure(
            ErrorCode.INVALID_STATE, "Library membership changed. Reopen favorites."
        )
        return Result.Success(OccasionFavoriteReadingTarget(
            session.entry,
            AppSessionState(
                destination = liturgicalReadingDestination(item.target),
                occasionId = session.entry.occasion.id,
                prayerSequenceId = resolved.sequenceId,
                liturgicalItemId = resolved.itemId,
                itemPosition = resolved.itemPosition
            ).normalized()
        ))
    }

    private fun failure(code: ErrorCode, message: String): Result.Failure =
        Result.Failure(PlatformError(code, message))
}
