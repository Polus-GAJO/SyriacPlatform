package org.syriacplatform.user.services

import org.syriacplatform.user.contracts.FavoritesService
import org.syriacplatform.user.models.*
import org.syriacplatform.user.storage.FavoritesStore

class DefaultFavoritesService(private val store: FavoritesStore) : FavoritesService {
    override val entries = store.entries
    override suspend fun initialize() = store.initialize()
    override suspend fun add(entry: FavoriteEntry) = store.add(entry)
    override suspend fun remove(target: FavoriteTarget) = store.remove(target)
}
