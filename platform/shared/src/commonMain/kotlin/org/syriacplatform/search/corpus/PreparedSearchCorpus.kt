package org.syriacplatform.search.corpus

import org.syriacplatform.content.runtime.RuntimeContent
import org.syriacplatform.search.models.*
import org.syriacplatform.search.normalization.TextNormalizer
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** One searchable field in one language; no original text or media copy. */
data class PreparedSearchDocument(
    val match: SearchMatch,
    val normalizedText: String
)

class PreparedSearchCorpus private constructor(
    val precision: SearchPrecision,
    val documents: List<PreparedSearchDocument>
) {
    companion object {
        /** Caller selects a background dispatcher and owns cache lifecycle. */
        suspend fun prepare(
            content: RuntimeContent,
            precision: SearchPrecision = SearchPrecision.NORMAL
        ): PreparedSearchCorpus {
            val context = currentCoroutineContext()
            val documents = mutableListOf<PreparedSearchDocument>()
            fun add(ref: SearchContentRef, field: SearchField, language: String, text: String) {
                context.ensureActive()
                val tag = language.trim().lowercase().replace('_', '-')
                if (tag.isEmpty()) return
                val normalized = TextNormalizer.normalize(text, tag, precision)
                if (normalized.isNotBlank()) {
                    documents.add(PreparedSearchDocument(SearchMatch(ref, field, tag), normalized))
                }
            }
            for (text in content.texts) {
                val ref = SearchContentRef.Text(text.id)
                add(ref, SearchField.TEXT, "syr", text.syriac)
                for (translation in text.translations) {
                    add(ref, SearchField.TEXT, translation.language, translation.content)
                }
            }
            for (petgomo in content.petgomos) {
                val ref = SearchContentRef.Petgomo(petgomo.id)
                add(ref, SearchField.PETGOMO, "syr", petgomo.syriac)
                for (translation in petgomo.translations) {
                    add(ref, SearchField.PETGOMO, translation.language, translation.content)
                }
            }
            // Authored display names, not legacy searchName derivatives.
            for (qolo in content.qolos) {
                add(SearchContentRef.Qolo(qolo.id), SearchField.QOLO_NAME, "syr", qolo.name)
            }
            for (melody in content.melodies) {
                add(SearchContentRef.Melody(melody.id), SearchField.MELODY_NAME, "syr", melody.name)
            }
            for (item in content.liturgicalItems) {
                item.locationTitle?.let {
                    add(SearchContentRef.Location(item.id), SearchField.LOCATION_TITLE, "syr", it)
                }
            }
            context.ensureActive()
            return PreparedSearchCorpus(precision, documents.toList())
        }
    }
}
