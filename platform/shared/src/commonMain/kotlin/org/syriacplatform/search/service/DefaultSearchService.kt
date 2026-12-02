package org.syriacplatform.search.service

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.syriacplatform.content.runtime.RuntimeContent
import org.syriacplatform.search.corpus.PreparedSearchCorpus
import org.syriacplatform.search.engine.PreparedLinearSearchEngine
import org.syriacplatform.search.models.*
import org.syriacplatform.search.relationships.LiturgicalRelationshipLookup

/** One instance per immutable runtime content snapshot. */
class DefaultSearchService(
    private val content: RuntimeContent,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default
) : SearchService {
    private val mutex = Mutex()
    private val engine = PreparedLinearSearchEngine()
    private val corpora = mutableMapOf<SearchPrecision, PreparedSearchCorpus>()
    private var relationships: LiturgicalRelationshipLookup? = null

    override suspend fun search(query: SearchQuery): SearchPage = withContext(dispatcher) {
        if (query.text.isBlank() || query.fields.isEmpty()) return@withContext SearchPage(emptyList())
        mutex.withLock {
            val corpus = corpora[query.precision] ?: PreparedSearchCorpus.prepare(content, query.precision)
                .also { corpora[query.precision] = it }
            val matches = engine.findMatches(corpus, query)
            if (matches.isEmpty()) return@withLock SearchPage(emptyList())
            val lookup = if (query.resultMode == SearchResultMode.LITURGICAL) {
                relationships ?: LiturgicalRelationshipLookup.prepare(content).also { relationships = it }
            } else null
            val coroutine = currentCoroutineContext()
            val hits = ArrayList<SearchHit>(query.limit)
            var remainingOffset = query.offset
            fun append(match: SearchMatch, context: SearchLiturgicalContext?): Boolean {
                coroutine.ensureActive()
                if (remainingOffset > 0) {
                    remainingOffset--
                    return true
                }
                if (hits.size == query.limit) return false
                hits.add(SearchHit(match, context))
                return true
            }
            for (match in matches) {
                coroutine.ensureActive()
                if (lookup == null) {
                    if (!append(match, null)) return@withLock SearchPage(hits, query.offset + hits.size)
                } else {
                    for (context in lookup.contextsFor(match.content)) {
                        if (!append(match, context)) return@withLock SearchPage(hits, query.offset + hits.size)
                    }
                }
            }
            SearchPage(hits)
        }
    }

    override suspend fun clearPreparedContent() {
        mutex.withLock {
            corpora.clear()
            relationships = null
        }
    }
}
