package org.syriacplatform.buildtools.packagebuilder

import org.syriacplatform.buildtools.schema.SchemaV1PrayerSequence

/** Validate navigation before any package files are written. */
internal object ShhimoNavigationIntegrity {
    fun validate(days: List<ShhimoDailyPackageDay>, sequences: List<SchemaV1PrayerSequence>) {
        require(days.isNotEmpty() && days.map { it.dayId } == days.map { it.dayId }.distinct().sorted() &&
            days.all { it.dayId in 1L..7L && it.prayers.isNotEmpty() }) {
            "Shhimo daily package requires unique ordered non-empty days 1 through 7."
        }
        for (day in days) {
            require(day.prayers.map { it.prayerId }.distinct().size == day.prayers.size) {
                "Duplicate prayer in day ${day.dayId}."
            }
        }
        val references = days.flatMap { it.prayers }
        val ids = references.map { it.sequenceId }
        require(ids.all { it > 0L } && ids.distinct().size == ids.size) {
            "Invalid or duplicate Shhimo sequence IDs."
        }
        require(sequences.map { it.id }.distinct().size == sequences.size) {
            "Duplicate canonical prayer sequence IDs."
        }
        require(ids.toSet() == sequences.map { it.id }.toSet()) {
            "Daily navigation and prayer sequences differ."
        }
        val byId = sequences.associateBy { it.id }
        for (reference in references) {
            require(byId.getValue(reference.sequenceId).prayerId == reference.prayerId) {
                "Navigation prayer ${reference.prayerId} differs from sequence ${reference.sequenceId} prayer."
            }
        }
    }
}
