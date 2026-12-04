package org.syriacplatform.user.models

import kotlinx.serialization.Serializable

@Serializable
data class FavoriteDisplaySnapshot(val title: String, val path: String)

@Serializable
data class FavoriteEntry(
    val target: FavoriteTarget,
    val addedAtEpochMillis: Long,
    val displaySnapshot: FavoriteDisplaySnapshot
)

@Serializable
data class FavoritesDocument(
    val schemaVersion: Int,
    val favorites: List<FavoriteEntry>
)
