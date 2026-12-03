package org.syriacplatform.search.normalization

import org.syriacplatform.search.models.SearchPrecision

internal object ArabicNormalizer {
    fun normalize(text: String, precision: SearchPrecision): String {
        if (precision == SearchPrecision.PRECISE) return text
        return buildString {
            for (ch in text) {
                when (ch) {
                    in '\u064B'..'\u065F', '\u0670', '\u0621' -> Unit
                    'أ', 'إ', 'آ', 'ٱ' -> append('ا')
                    'ؤ' -> append('و')
                    'ئ' -> append('ي')
                    else -> append(ch)
                }
            }
        }
    }
}
