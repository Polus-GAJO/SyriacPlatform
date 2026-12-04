package org.syriacplatform.user.storage

/** One owner per file. Null means absent, not unreadable. */
interface FavoritesPersistence {
    suspend fun read(): String?
    suspend fun writeAtomically(content: String)
}
