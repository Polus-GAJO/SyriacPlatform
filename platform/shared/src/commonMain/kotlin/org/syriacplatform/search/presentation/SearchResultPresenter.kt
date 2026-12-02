package org.syriacplatform.search.presentation

import org.syriacplatform.content.runtime.RuntimeContentIndex
import org.syriacplatform.content.models.LiturgicalItemTarget
import org.syriacplatform.content.models.TextTranslation
import org.syriacplatform.search.models.*

/** Resolves display data without copying the corpus or loading media. */
class SearchResultPresenter(private val index: RuntimeContentIndex) {
    fun present(hit: SearchHit): SearchResultPresentation {
        val ref = hit.match.content
        val (original, translations) = when (ref) {
            is SearchContentRef.Text -> index.textsById.getValue(ref.id).let { it.syriac to it.translations }
            is SearchContentRef.Petgomo -> index.petgomosById.getValue(ref.id).let { it.syriac to it.translations }
            is SearchContentRef.Qolo -> index.qolosById.getValue(ref.id).name to emptyList<TextTranslation>()
            is SearchContentRef.Melody -> index.melodiesById.getValue(ref.id).name to emptyList<TextTranslation>()
            is SearchContentRef.Location -> requireNotNull(index.liturgicalItemsById.getValue(ref.itemId).locationTitle) to emptyList<TextTranslation>()
        }
        val texts = buildList {
            if ("syr" in hit.matchedLanguages) add(SearchDisplayText("syr", original))
            for (translation in translations) {
                val tag = translation.language.trim().lowercase().replace('_', '-')
                if (tag in hit.matchedLanguages && translation.content.isNotBlank()) {
                    add(SearchDisplayText(tag, translation.content))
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
        return SearchResultPresentation(hit, original, texts, labels)
    }

    fun present(page: SearchPage): List<SearchResultPresentation> = page.hits.map(::present)
}
