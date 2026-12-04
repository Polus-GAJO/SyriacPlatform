package org.syriacplatform.user.contracts

import kotlinx.coroutines.flow.StateFlow
import org.syriacplatform.user.models.*

interface FavoritesService {
    val entries: StateFlow<List<FavoriteEntry>>
    suspend fun initialize()
    suspend fun add(entry: FavoriteEntry)
    suspend fun remove(target: FavoriteTarget)
}
