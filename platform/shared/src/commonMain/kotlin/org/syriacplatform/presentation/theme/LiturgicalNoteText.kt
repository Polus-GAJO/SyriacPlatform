
package org.syriacplatform.presentation.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.em

/**
 * Notes are Arabic by default. Syriac runs use the bundled Syriac font.
 * Shared liturgical markup provides red spans and removes valid brackets.
 */
object LiturgicalNoteText {
    internal fun isSyriac(char: Char): Boolean =
        char in '\u0700'..'\u074F' || char in '\u0860'..'\u086F'

    internal fun isArabic(char: Char): Boolean =
        char in '\u0600'..'\u06FF' || char in '\u0750'..'\u077F' ||
            char in '\u08A0'..'\u08FF'

    @Composable
    fun annotated(source: String): AnnotatedString {
        val syriacFamily = LiturgicalFontFamilies.syriac()
        return withSyriacFont(source, syriacFamily)
    }

    fun withSyriacFont(
        source: String,
        syriacFamily: FontFamily
    ): AnnotatedString {
        val parsed = LiturgicalTextMarkup.parse(source)
        val text = parsed.text

        return buildAnnotatedString {
            append(text)

            // Apply the same red markup as liturgical texts.
            for (span in parsed.redSpans) {
                addStyle(
                    SpanStyle(color = LiturgicalColors.Red),
                    span.start,
                    span.endExclusive
                )
            }

            // Keep Arabic visually proportional to Syriac, including mixed notes.
            // Relative units preserve the caller's chosen note size.
            var arabicStart = -1
            for (i in text.indices) {
                val arabic = isArabic(text[i]) ||
                    (text[i] in '\u0300'..'\u036F' && arabicStart >= 0)
                if (arabic && arabicStart < 0) arabicStart = i
                if (!arabic && arabicStart >= 0) {
                    addStyle(
                        SpanStyle(fontSize = SyriacTextStyles.ArabicToSyriacSizeRatio.em),
                        arabicStart,
                        i
                    )
                    arabicStart = -1
                }
            }
            if (arabicStart >= 0) {
                addStyle(
                    SpanStyle(fontSize = SyriacTextStyles.ArabicToSyriacSizeRatio.em),
                    arabicStart,
                    text.length
                )
            }

            // Preserve Syriac font selection in mixed-language notes.
            var start = -1
            for (i in text.indices) {
                val syriac = isSyriac(text[i]) ||
                    (text[i] in '\u0300'..'\u036F' && start >= 0)

                if (syriac && start < 0) start = i

                if (!syriac && start >= 0) {
                    addStyle(
                        SpanStyle(fontFamily = syriacFamily),
                        start,
                        i
                    )
                    start = -1
                }
            }

            if (start >= 0) {
                addStyle(
                    SpanStyle(fontFamily = syriacFamily),
                    start,
                    text.length
                )
            }
        }
    }
}
