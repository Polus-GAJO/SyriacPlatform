package org.syriacplatform.packagevalidation

import org.syriacplatform.packageformat.parsed.ParsedApplicationPackage
import org.syriacplatform.content.models.*
import org.syriacplatform.packageformat.loading.ShhimoDailyNavigation

/** Structural comparison only; does not install or migrate packages. */
internal object PackageComparison {
    fun identityDifferences(old: ParsedApplicationPackage, new: ParsedApplicationPackage): List<String> = buildList {
        if (old.manifest.packageId != new.manifest.packageId) add("packageId")
        if (old.manifest.application.id != new.manifest.application.id) add("application.id")
        if (old.manifest.profile != new.manifest.profile) add("profile")
    }

    fun report(old: ParsedApplicationPackage, new: ParsedApplicationPackage,
               oldNav: ShhimoDailyNavigation?, newNav: ShhimoDailyNavigation?): List<String> = buildList {
        val identity = identityDifferences(old,new)
        add("COMPARE_IDENTITY differences=${identity.joinToString(",").ifEmpty { "none" }}")
        add("COMPARE_MANIFEST oldSchema=${old.manifest.schemaVersion} newSchema=${new.manifest.schemaVersion} oldPackageVersion=${old.manifest.packageVersion} newPackageVersion=${new.manifest.packageVersion} oldContentVersion=${old.manifest.contentVersion} newContentVersion=${new.manifest.contentVersion}")
        add("COMPARE_BUILD old=${old.manifest.build} new=${new.manifest.build}")
        fun <K,V> compare(label: String, a: Map<K,V>, b: Map<K,V>) {
            val added = b.keys - a.keys
            val removed = a.keys - b.keys
            val changed = (a.keys intersect b.keys).filter { a[it] != b[it] }
            add("COMPARE_COLLECTION name=$label added=${added.size} removed=${removed.size} changed=${changed.size} unchanged=${a.size-removed.size-changed.size}")
            for ((kind, keys) in listOf("added" to added, "removed" to removed, "changed" to changed)) {
                if (keys.isNotEmpty()) add("COMPARE_IDS name=$label kind=$kind ids=${keys.map { it.toString() }.sorted().joinToString(",")}")
            }
        }
        add("COMPARE_COMPATIBILITY old=${old.manifest.compatibility} new=${new.manifest.compatibility}")
        compare("entryPoints",old.entryPoints.associateBy { it.id },new.entryPoints.associateBy { it.id })
        compare("occasions",old.occasions.associateBy { it.id },new.occasions.associateBy { it.id })
        compare("prayers",old.prayers.associateBy { it.id },new.prayers.associateBy { it.id })
        compare("qintos",old.qintos.associateBy { it.id },new.qintos.associateBy { it.id })
        compare("melodyMedia",old.melodyMedia.associateBy { it.id },new.melodyMedia.associateBy { it.id })
        compare("melodyQintoAssignments",old.melodyQintoAssignments.groupBy { it.melodyId to it.qintoId }.mapValues { it.value.toSet() },new.melodyQintoAssignments.groupBy { it.melodyId to it.qintoId }.mapValues { it.value.toSet() })
        compare("texts",old.texts.associateBy { it.id },new.texts.associateBy { it.id })
        compare("petgomos",old.petgomos.associateBy { it.id },new.petgomos.associateBy { it.id })
        compare("qolos",old.qolos.associateBy { it.id },new.qolos.associateBy { it.id })
        compare("melodies",old.melodies.associateBy { it.id },new.melodies.associateBy { it.id })
        compare("items",old.liturgicalItems.associateBy { it.id },new.liturgicalItems.associateBy { it.id })
        compare("mediaAssets",old.mediaAssets.associateBy { it.id },new.mediaAssets.associateBy { it.id })
        compare("performanceMedia",old.performanceMedia.associateBy { it.id },new.performanceMedia.associateBy { it.id })
        compare("timingSets",old.mediaTimingSets.associateBy { it.id },new.mediaTimingSets.associateBy { it.id })
        compare("segments",old.mediaSegments.associateBy { it.id },new.mediaSegments.associateBy { it.id })
        compare("occurrenceTimingLinks",old.textOccurrenceMediaSegments.associateBy { it.id },new.textOccurrenceMediaSegments.associateBy { it.id })
        compare("notes",old.notes.associateBy { it.id },new.notes.associateBy { it.id })
        fun occurrences(p: ParsedApplicationPackage) = p.liturgicalItems.flatMap { item ->
            val verses = when(val target = item.target) {
                is LiturgicalItemTarget.Text -> emptyList()
                is LiturgicalItemTarget.NonMelodicText -> target.verses
                is LiturgicalItemTarget.Qolo -> target.verses
                is LiturgicalItemTarget.UnresolvedQolo -> target.verses
            }
            verses.map { it.id to (item.id to it) }
        }.toMap()
        compare("occurrences",occurrences(old),occurrences(new))
        if (oldNav != null && newNav != null) {
            fun contexts(p: ParsedApplicationPackage, nav: ShhimoDailyNavigation) =
                nav.days.flatMap { day -> day.prayers.map { prayer ->
                    Triple(nav.bookId,day.dayId,prayer.prayerId) to p.prayerSequences.single { it.id.value == prayer.sequenceId }.liturgicalItemIds
                } }.toMap()
            compare("dailyPrayerContexts",contexts(old,oldNav),contexts(new,newNav))
            fun sequenceIds(nav: ShhimoDailyNavigation) = nav.days.flatMap { day ->
                day.prayers.map { Triple(nav.bookId,day.dayId,it.prayerId) to it.sequenceId }
            }.toMap()
            compare("dailySequenceIds",sequenceIds(oldNav),sequenceIds(newNav))
        } else {
            compare("sequences",old.prayerSequences.associateBy { it.id },new.prayerSequences.associateBy { it.id })
        }
    }
}
