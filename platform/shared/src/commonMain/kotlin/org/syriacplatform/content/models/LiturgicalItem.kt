package org.syriacplatform.content.models

import org.syriacplatform.common.types.LiturgicalItemId

/**
 * ظهور قانوني واحد داخل التسلسل الليتورجي.
 *
 * يملك العنصر هوية مستقلة عن الكيان الذي يشير إليه،
 * لأن النص أو القولو نفسه قد يظهر في مواضع وسياقات متعددة.
 */
data class LiturgicalItem(
    val id: LiturgicalItemId,
    val target: LiturgicalItemTarget,
    val noteId: Long? = null,
    val locationTitle: String? = null,
    val qintoTitle: String? = null,
    val usesWeeklyQinto: Boolean = false,
    /** Optional editorial title for this occurrence in the prayer index. */
    val indexTitle: String? = null
)

/** Presentation label only; never changes liturgical identity or location. */
internal fun LiturgicalItem.prayerIndexTitle(
    qoloName: String? = null,
    fallback: String
): String {
    return indexTitle?.trim()?.takeIf { it.isNotEmpty() }
        ?: listOfNotNull(
            locationTitle?.takeIf { it.isNotBlank() },
            qoloName?.takeIf { it.isNotBlank() }
        ).joinToString(": ").ifBlank { fallback }
}