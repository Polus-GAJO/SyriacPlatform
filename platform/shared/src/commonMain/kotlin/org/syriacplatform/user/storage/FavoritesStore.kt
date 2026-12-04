package org.syriacplatform.user.storage

import kotlinx.coroutines.flow.StateFlow
import org.syriacplatform.user.models.FavoriteEntry
import org.syriacplatform.user.models.FavoriteTarget

interface FavoritesStore {
    val entries: StateFlow<List<FavoriteEntry>>
    suspend fun initialize()
    suspend fun add(entry: FavoriteEntry)
    suspend fun remove(target: FavoriteTarget)
}
