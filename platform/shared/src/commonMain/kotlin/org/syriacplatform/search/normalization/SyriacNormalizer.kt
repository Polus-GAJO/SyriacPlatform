package org.syriacplatform.search.normalization

import org.syriacplatform.search.models.SearchPrecision

internal object SyriacNormalizer {
    fun normalize(text: String, precision: SearchPrecision): String {
        if (precision == SearchPrecision.PRECISE) return text
        return text.filterNot { ch ->
            ch in '\u0730'..'\u074A' ||
                ch in setOf('\u0304', '\u0307', '\u0308', '\u0323')
        }
    }
}
