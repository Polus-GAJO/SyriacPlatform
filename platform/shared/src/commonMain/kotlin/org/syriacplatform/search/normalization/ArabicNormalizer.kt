package org.syriacplatform.search.normalization

import org.syriacplatform.search.models.SearchPrecision

internal object ArabicNormalizer {
    fun normalize(text: String, precision: SearchPrecision): String {
        if (precision == SearchPrecision.PRECISE) return text
        // Preserve hamza, madda and letter distinctions.
        return text.filterNot { it in '\u064B'..'\u0652' || it == '\u0670' }
    }
}
