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

    override suspend fun search(query: SearchQuery): SearchPage = searchInternal(query, false)

    internal suspend fun searchForPresentation(query: SearchQuery): SearchPage = searchInternal(query, true)

    private suspend fun searchInternal(query: SearchQuery, groupNames: Boolean): SearchPage = withContext(dispatcher) {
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
            val nameByRef = if (groupNames) buildMap<SearchContentRef, String> {
                content.qolos.forEach { put(SearchContentRef.Qolo(it.id), it.name) }
                content.melodies.forEach { put(SearchContentRef.Melody(it.id), it.name) }
                content.liturgicalItems.forEach { item ->
                    item.locationTitle?.let { put(SearchContentRef.Location(item.id), it) }
                }
            } else emptyMap()
            val nameGroups = linkedMapOf<Any, MutableList<List<SearchMatch>>>()
            for (evidence in grouped.values) {
                val ref = evidence.first().content
                val key = nameByRef[ref]?.let { "name:" + it.trim() } ?: ref
                nameGroups.getOrPut(key) { mutableListOf() }.add(evidence)
            }
            val coroutine = currentCoroutineContext()
            val hits = ArrayList<SearchHit>(query.limit)
            var remainingOffset = query.offset
            fun append(match: SearchMatch, languages: Set<String>, context: SearchLiturgicalContext?, equivalents: List<SearchMatch> = emptyList()): Boolean {
                coroutine.ensureActive()
                if (remainingOffset > 0) {
                    remainingOffset--
                    return true
                }
                if (hits.size == query.limit) return false
                hits.add(SearchHit(match, context, languages, equivalents))
                return true
            }
            for (group in nameGroups.values) {
                coroutine.ensureActive()
                val evidence = group.first()
                val match = evidence.first()
                val languages = evidence.map { it.language }.toSet()
                if (lookup == null) {
                    if (!append(match, languages, null, group.drop(1).map { it.first() }))
                        return@withLock SearchPage(hits, query.offset + hits.size)
                } else {
                    val seen = mutableSetOf<SearchLiturgicalContext>()
                    for (member in group) {
                        val actual = member.first()
                        for (context in lookup.contextsFor(actual.content)) {
                            if (!seen.add(context)) continue
                            if (!append(actual, member.map { it.language }.toSet(), context))
                                return@withLock SearchPage(hits, query.offset + hits.size)
                        }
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
