package org.syriacplatform.presentation.theme

import androidx.compose.ui.text.font.FontFamily
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LiturgicalNoteTextTest {
    @Test
    fun arabicNoteKeepsTextAndUsesSharedSizeRatio() {
        val source = "هذه ملاحظة عربية."
        val result = LiturgicalNoteText.withSyriacFont(source, FontFamily.Serif)
        assertEquals(source, result.text)
        val arabicSpans = result.spanStyles.filter { it.item.fontSize.value == SyriacTextStyles.ArabicToSyriacSizeRatio }
        assertEquals(3, arabicSpans.size)
        assertTrue(result.spanStyles.none { it.item.fontFamily == FontFamily.Serif })
    }

    @Test
    fun mixedNotePreservesSyriacFontAndScalesArabic() {
        val source = "نقرأ ܫܠܡܐ ثم ܗܰܠܶܠܽܘܝܰܗ."
        val result = LiturgicalNoteText.withSyriacFont(source, FontFamily.Serif)
        assertEquals(source, result.text)
        val syriacSpans = result.spanStyles.filter { it.item.fontFamily == FontFamily.Serif }
        assertEquals(2, syriacSpans.size)
        for ((index, word) in listOf("ܫܠܡܐ", "ܗܰܠܶܠܽܘܝܰܗ").withIndex()) {
            val span = syriacSpans[index]
            assertEquals(source.indexOf(word), span.start)
            assertEquals(source.indexOf(word) + word.length, span.end)
        }
        assertTrue(result.spanStyles.any { it.item.fontSize.value == SyriacTextStyles.ArabicToSyriacSizeRatio })
    }

    @Test
    fun syriacAtEndOfNoteIsStyled() {
        val source = "النص ܫܠܡܐ"
        val result = LiturgicalNoteText.withSyriacFont(source, FontFamily.Serif)
        assertEquals(source.length, result.spanStyles.single { it.item.fontFamily == FontFamily.Serif }.end)
    }

    @Test
    fun redMarkupAndArabicScaleWorkTogether() {
        val result = LiturgicalNoteText.withSyriacFont("قبل [نص أحمر] ܫܠܡܐ", FontFamily.Serif)
        assertEquals("قبل نص أحمر ܫܠܡܐ", result.text)
        assertTrue(result.spanStyles.any { it.item.color == LiturgicalColors.Red })
        assertTrue(result.spanStyles.any { it.item.fontSize.value == SyriacTextStyles.ArabicToSyriacSizeRatio })
        assertTrue(result.spanStyles.any { it.item.fontFamily == FontFamily.Serif })
    }
}
