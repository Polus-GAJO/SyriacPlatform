package org.syriacplatform.search.presentation

import org.syriacplatform.content.runtime.RuntimeContentIndex
import org.syriacplatform.content.models.LiturgicalItemTarget
import org.syriacplatform.content.models.TextTranslation
import org.syriacplatform.search.models.*
import org.syriacplatform.search.navigation.SearchNavigationResolver
import org.syriacplatform.search.engine.PreparedLinearSearchEngine
import org.syriacplatform.search.normalization.TextNormalizer

/** Resolves display data without copying the corpus or loading media. */
class SearchResultPresenter(private val index: RuntimeContentIndex) {
    private val navigationResolver = SearchNavigationResolver(index)
    private val engine = PreparedLinearSearchEngine()
    private val highlighter = SearchMatchHighlighter()

    fun present(hit: SearchHit, query: SearchQuery): SearchResultPresentation {
        val ref = hit.match.content
        val (original, translations) = when (ref) {
            is SearchContentRef.Text -> index.textsById.getValue(ref.id).let { it.syriac to it.translations }
            is SearchContentRef.Petgomo -> index.petgomosById.getValue(ref.id).let { it.syriac to it.translations }
            is SearchContentRef.Qolo -> index.qolosById.getValue(ref.id).name to emptyList<TextTranslation>()
            is SearchContentRef.Melody -> index.melodiesById.getValue(ref.id).name to emptyList<TextTranslation>()
            is SearchContentRef.Location -> requireNotNull(index.liturgicalItemsById.getValue(ref.itemId).locationTitle) to emptyList<TextTranslation>()
        }
        fun matches(text: String, tag: String): Boolean {
            val needle = TextNormalizer.normalize(query.text, tag, query.precision)
            return needle.isNotBlank() && engine.matchesText(TextNormalizer.normalize(text, tag, query.precision), needle, query.matchMode)
        }
        val texts = buildList {
            if ("syr" in hit.matchedLanguages && matches(original, "syr")) add(SearchDisplayText("syr", original, highlighter.ranges(original, "syr", query)))
            for (translation in translations) {
                val tag = translation.language.trim().lowercase().replace('_', '-')
                if (tag in hit.matchedLanguages && matches(translation.content, tag)) {
                    add(SearchDisplayText(tag, translation.content, highlighter.ranges(translation.content, tag, query)))
                }
            }
        }
        require(texts.isNotEmpty()) { "Search hit has no matching language content" }
        val labels = hit.context?.let { context ->
            val sequence = index.prayerSequencesById.getValue(context.sequenceId)
            require(sequence.liturgicalItemIds.getOrNull(context.itemPosition) == context.itemId)
            val item = index.liturgicalItemsById.getValue(context.itemId)
            val target = item.target as? LiturgicalItemTarget.Qolo
            SearchContextLabels(
                prayerName = index.prayersById.getValue(sequence.prayerId).name,
                locationTitle = item.locationTitle,
                qoloName = target?.let { index.qolosById.getValue(it.qoloId).name },
                melodyName = target?.effectiveMelodyId?.let { index.melodiesById.getValue(it).name }
            )
        }
        return SearchResultPresentation(hit, original, texts, labels, navigationResolver.resolve(hit))
    }

    fun present(page: SearchPage, query: SearchQuery): List<SearchResultPresentation> = page.hits.map { present(it, query) }
}
