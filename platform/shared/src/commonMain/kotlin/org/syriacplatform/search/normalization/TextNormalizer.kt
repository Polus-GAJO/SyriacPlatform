package org.syriacplatform.search.normalization

import org.syriacplatform.search.models.SearchPrecision

/** Search-only normalization. Original content must remain unchanged. */
object TextNormalizer {
    fun normalize(
        text: String,
        language: String,
        precision: SearchPrecision = SearchPrecision.NORMAL
    ): String {
        val tag = language.lowercase().substringBefore('-').substringBefore('_')
        val canonical = canonicalSearchUnicode(text)
        val linguistic = when (tag) {
            "syr" -> ArabicNormalizer.normalize(SyriacNormalizer.normalize(canonical, precision), precision)
            "ar" -> ArabicNormalizer.normalize(canonical, precision)
            "en", "fr", "de" -> WesternTextNormalizer.normalize(canonical)
            else -> canonical
        }
        return buildString {
            var pendingSpace = false
            for (ch in linguistic) {
                if (ch == '\u200C' || ch == '\u200D' || ch == '\u0640') continue
                val boundary = ch.isWhitespace() ||
                    (precision == SearchPrecision.NORMAL && ch.category in punctuationCategories)
                if (boundary) {
                    pendingSpace = isNotEmpty()
                } else {
                    if (pendingSpace) append(' ')
                    append(ch)
                    pendingSpace = false
                }
            }
        }
    }

    private val punctuationCategories = setOf(
        CharCategory.CONNECTOR_PUNCTUATION, CharCategory.DASH_PUNCTUATION,
        CharCategory.START_PUNCTUATION, CharCategory.END_PUNCTUATION,
        CharCategory.INITIAL_QUOTE_PUNCTUATION, CharCategory.FINAL_QUOTE_PUNCTUATION,
        CharCategory.OTHER_PUNCTUATION, CharCategory.MATH_SYMBOL,
        CharCategory.CURRENCY_SYMBOL, CharCategory.MODIFIER_SYMBOL,
        CharCategory.OTHER_SYMBOL
    )
}

/** Platform Unicode NFC implementation; no compatibility folding. */
internal expect fun canonicalSearchUnicode(text: String): String
