package org.syriacplatform.search.normalization

internal object WesternTextNormalizer {
    // Preserve accents, umlauts and sharp s. No transliteration or spelling folding.
    fun normalize(text: String): String = text.lowercase()
}
