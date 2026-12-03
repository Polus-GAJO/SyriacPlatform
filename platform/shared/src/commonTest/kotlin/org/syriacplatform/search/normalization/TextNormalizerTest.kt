package org.syriacplatform.search.normalization

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import org.syriacplatform.search.models.SearchPrecision

class TextNormalizerTest {
    private fun normal(text: String, language: String) =
        TextNormalizer.normalize(text, language)

    @Test fun syriacMarksAndFormatting() {
        assertEquals("ܒܪܝܟ ܗܘ ܝܠܕܟ", normal("ܒܪܺܝܟ ܗܽܘ ܝܰܠܕܳܟ܀", "syr"))
        assertEquals("ܒܪܝܟ", normal("ܒ\u0304ܪ\u200Cܝ\u200Dܟ", "syr"))
        assertEquals("ܒ", normal("ܒ\u0732\u0741\u0742", "syr"))
        assertEquals("ܒ ܪ", normal("ܒ.ܪ", "syr"))
        assertNotEquals(normal("ܡܠܟܐ", "syr"), normal("ܡܠܩܐ", "syr"))
    }

    @Test fun precisePreservesMarksAndPunctuation() {
        assertEquals("ܒܰܪ܀", TextNormalizer.normalize(" ܒܰܪ܀ ", "syr", SearchPrecision.PRECISE))
    }

    @Test fun arabicPreservesLetterDistinctions() {
        assertEquals("سلام", normal("سَـلَام", "ar"))
        assertEquals(normal("أمل", "ar"), normal("امل", "ar"))
        assertEquals("امل", normal("ا\u0654مل", "ar"))
    }

    @Test fun arabicRelaxedSpellingAndMixedOriginalText() {
        for (language in listOf("ar", "syr")) {
            assertEquals("ايمان", normal("إِيمَان", language))
            assertEquals("الام", normal("آلَام", language))
            assertEquals("مومن", normal("مُؤْمِن", language))
            assertEquals("ملايكة", normal("مَلَائِكَة", language))
            assertEquals("محبة", normal("مَحَبَّة", language))
            assertEquals("السماء", normal("السَّمَاء", language))
            assertNotEquals(normal("السماء", language), normal("السما", language))
            assertNotEquals(normal("رحمة", language), normal("رحمه", language))
            assertNotEquals(normal("هدى", language), normal("هدا", language))
            assertEquals("إِيمَان", TextNormalizer.normalize("إِيمَان", language, SearchPrecision.PRECISE))
        }
        assertEquals("ܡܠܟܐ ايمان", normal("ܡܰܠܟܳܐ إِيمَان", "syr"))
    }

    @Test fun westernLanguagesPreserveAccents() {
        assertEquals("church", normal("CHURCH", "en"))
        assertEquals("église", normal("E\u0301GLISE", "fr"))
        assertNotEquals(normal("église", "fr"), normal("eglise", "fr"))
        assertEquals("schön", normal("SCHÖN", "de-CH"))
        assertNotEquals(normal("schön", "de"), normal("schon", "de"))
        assertNotEquals(normal("Straße", "de"), normal("Strasse", "de"))
    }

    @Test fun whitespaceAndEmptyInput() {
        assertEquals("one two", normal("  ONE,\tTWO!  ", "en"))
        assertEquals("", normal("܀\u200C\u0730", "syr"))
        assertEquals("123", normal("123", "syr"))
    }
}
