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
            // Group lexical evidence before expanding contextual uses or paginating.
            val grouped = linkedMapOf<SearchContentRef, MutableList<SearchMatch>>()
            for (match in matches) {
                currentCoroutineContext().ensureActive()
                grouped.getOrPut(match.content) { mutableListOf() }.add(match)
            }
            val lookup = if (query.resultMode == SearchResultMode.LITURGICAL) {
                relationships ?: LiturgicalRelationshipLookup.prepare(content).also { relationships = it }
            } else null
            val coroutine = currentCoroutineContext()
            val hits = ArrayList<SearchHit>(query.limit)
            var remainingOffset = query.offset
            fun append(match: SearchMatch, languages: Set<String>, context: SearchLiturgicalContext?): Boolean {
                coroutine.ensureActive()
                if (remainingOffset > 0) {
                    remainingOffset--
                    return true
                }
                if (hits.size == query.limit) return false
                hits.add(SearchHit(match, context, languages))
                return true
            }
            for (evidence in grouped.values) {
                coroutine.ensureActive()
                val match = evidence.first()
                val languages = evidence.map { it.language }.toSet()
                if (lookup == null) {
                    if (!append(match, languages, null)) return@withLock SearchPage(hits, query.offset + hits.size)
                } else {
                    for (context in lookup.contextsFor(match.content)) {
                        if (!append(match, languages, context)) return@withLock SearchPage(hits, query.offset + hits.size)
                    }
                }
            }
            SearchPage(hits)
        }
    }

    internal suspend fun contextsFor(ref: SearchContentRef): List<SearchLiturgicalContext> = withContext(dispatcher) {
        mutex.withLock {
            val lookup = relationships ?: LiturgicalRelationshipLookup.prepare(content).also { relationships = it }
            lookup.contextsFor(ref)
        }
    }

    override suspend fun clearPreparedContent() {
        mutex.withLock {
            corpora.clear()
            relationships = null
        }
    }
}
