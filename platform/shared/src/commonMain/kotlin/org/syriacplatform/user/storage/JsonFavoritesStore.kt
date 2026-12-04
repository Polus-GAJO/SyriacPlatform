package org.syriacplatform.user.storage

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import org.syriacplatform.user.models.*

class JsonFavoritesStore(private val persistence: FavoritesPersistence) : FavoritesStore {
    private val mutex = Mutex()
    private val state = MutableStateFlow<List<FavoriteEntry>>(emptyList())
    override val entries = state.asStateFlow()
    private var initialized = false
    private val json = Json { encodeDefaults = true }

    override suspend fun initialize() = mutex.withLock { load() }

    private suspend fun load() {
        if (initialized) return
        val raw = persistence.read()
        val entries = if (raw == null) emptyList() else {
            val document = json.decodeFromString<FavoritesDocument>(raw)
            require(document.schemaVersion == 1) { "Unsupported favorites schema" }
            require(document.favorites.distinctBy { it.target }.size == document.favorites.size) {
                "Duplicate favorite identities"
            }
            document.favorites
        }
        state.value = entries
        initialized = true
    }

    override suspend fun add(entry: FavoriteEntry) = mutate { old ->
        if (old.any { it.target == entry.target }) old else listOf(entry) + old
    }

    override suspend fun remove(target: FavoriteTarget) = mutate { old ->
        old.filterNot { it.target == target }
    }

    private suspend fun mutate(transform: (List<FavoriteEntry>) -> List<FavoriteEntry>) {
        mutex.withLock {
            load()
            val next = transform(state.value)
            if (next == state.value) return@withLock
            val encoded = json.encodeToString(FavoritesDocument(1, next))
            withContext(NonCancellable) {
                persistence.writeAtomically(encoded)
                state.value = next
            }
        }
    }
}
