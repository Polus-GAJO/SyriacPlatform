package org.syriacplatform.user.storage

import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.test.*
import org.syriacplatform.user.models.*

class JsonFavoritesStoreTest {
    private class MemoryPersistence : FavoritesPersistence {
        var content: String? = null
        var fail = false
        override suspend fun read() = content
        override suspend fun writeAtomically(content: String) {
            check(!fail)
            this.content = content
        }
    }

    private fun entry(id: Long) = FavoriteEntry(
        FavoriteTarget.BookPrayer(1, 2, 3, id), id,
        FavoriteDisplaySnapshot("title", "path")
    )

    @Test fun roundTripAndIdempotence() = runTest {
        val persistence = MemoryPersistence()
        val store = JsonFavoritesStore(persistence)
        store.add(entry(1))
        store.add(entry(1))
        store.add(entry(2))
        val reopened = JsonFavoritesStore(persistence)
        reopened.initialize()
        assertEquals(listOf(entry(2), entry(1)), reopened.entries.value)
        reopened.remove(entry(1).target)
        assertEquals(listOf(entry(2)), reopened.entries.value)
    }

    @Test fun failedWriteKeepsPreviousState() = runTest {
        val persistence = MemoryPersistence()
        val store = JsonFavoritesStore(persistence)
        store.add(entry(1))
        val previous = persistence.content
        persistence.fail = true
        assertFailsWith<IllegalStateException> { store.add(entry(2)) }
        assertEquals(previous, persistence.content)
        assertEquals(listOf(entry(1)), store.entries.value)
    }

    @Test fun invalidDocumentIsNotOverwritten() = runTest {
        val persistence = MemoryPersistence()
        persistence.content = "invalid"
        val store = JsonFavoritesStore(persistence)
        assertFails { store.add(entry(1)) }
        assertEquals("invalid", persistence.content)
    }

    @Test fun concurrentAddsAreNotLost() = runTest {
        val store = JsonFavoritesStore(MemoryPersistence())
        kotlinx.coroutines.coroutineScope {
            repeat(30) { index -> launch { store.add(entry(index.toLong() + 1)) } }
        }
        assertEquals(30, store.entries.value.size)
    }
}
