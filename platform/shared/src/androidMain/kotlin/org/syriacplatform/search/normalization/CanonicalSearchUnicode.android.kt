package org.syriacplatform.search.normalization

import java.text.Normalizer

internal actual fun canonicalSearchUnicode(text: String): String =
    Normalizer.normalize(text, Normalizer.Form.NFC)
