package org.syriacplatform.search.benchmark

import java.io.File
import kotlin.test.*
import kotlinx.coroutines.runBlocking
import org.syriacplatform.common.result.Result
import org.syriacplatform.common.types.QintoId
import org.syriacplatform.content.repository.ApplicationPackageContentRepository
import org.syriacplatform.content.runtime.ResolvedLiturgicalItemTarget
import org.syriacplatform.content.models.LiturgicalItemTarget
import org.syriacplatform.packageformat.loading.*
import org.syriacplatform.packagevalidation.compatibility.CoreCompatibilityDefaults
import org.syriacplatform.search.models.SearchContentRef
import org.syriacplatform.search.relationships.LiturgicalRelationshipLookup

class ShhimoSearchQintoAuditTest {
    @Test fun auditWeeklyMelodyRelationships() = runBlocking {
        val path = System.getProperty("syriacplatform.search.benchmark.package") ?: return@runBlocking
        val root = File(path)
        val repository = ApplicationPackageContentRepository(
            ApplicationPackageLoader(object : PackageSource {
                override suspend fun readBytesOrNull(path: String): ByteArray? =
                    root.resolve(path).takeIf { it.isFile }?.readBytes()
            }), CoreCompatibilityDefaults.CURRENT
        )
        val store = (repository.loadRuntimeStore() as Result.Success).data
        val lookup = LiturgicalRelationshipLookup.prepare(store.content)
        val weekly = store.content.liturgicalItems.filter { it.usesWeeklyQinto && it.target is LiturgicalItemTarget.Qolo }
        assertTrue(weekly.isNotEmpty())
        for (tone in 1L..8L) {
            val qinto = QintoId(tone)
            var resolvedCount = 0
            var missingSearchLinks = 0
            var noMelody = 0
            for (item in weekly) {
                val target = item.target as LiturgicalItemTarget.Qolo
                val expected = (listOfNotNull(target.effectiveMelodyId) + target.melodyCandidateIds)
                    .distinct().filter { id ->
                        store.index.melodyQintoAssignmentsByMelodyId[id].orEmpty().any { it.qintoId == qinto }
                    }.toSet()
                val resolved = (repository.loadLiturgicalItemForQinto(item.id, qinto) as Result.Success).data
                val actual = resolved.target as ResolvedLiturgicalItemTarget.Qolo
                val ids = (listOfNotNull(actual.effectiveMelody) + actual.melodyCandidates).map { it.id }.toSet()
                assertEquals(expected, ids, "Item ${item.id.value}, qinto $tone")
                if (ids.isEmpty()) noMelody++
                for (id in ids) {
                    resolvedCount++
                    if (lookup.contextsFor(SearchContentRef.Melody(id)).none { it.itemId == item.id }) missingSearchLinks++
                }
            }
            assertEquals(0, missingSearchLinks, "Missing weekly melody search links for qinto $tone")
            println("SEARCH_QINTO_AUDIT qinto=$tone weeklyItems=${weekly.size} resolvedMelodies=$resolvedCount noMelody=$noMelody missingSearchLinks=$missingSearchLinks")
        }
    }
}
