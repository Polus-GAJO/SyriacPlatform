package org.syriacplatform.search.benchmark

import java.io.File
import kotlin.test.Test
import kotlinx.coroutines.runBlocking
import org.syriacplatform.common.types.*
import org.syriacplatform.content.models.*
import org.syriacplatform.content.runtime.RuntimeContent
import org.syriacplatform.packageformat.loading.*
import org.syriacplatform.packagevalidation.compatibility.CoreCompatibilityDefaults
import org.syriacplatform.search.models.*
import org.syriacplatform.search.service.DefaultSearchService

class ShhimoScalabilityBenchmarkTest {
    private val vocabulary = mapOf(
        "ar" to "سلام نور رحمة صلاة ملك مجد حياة رجاء محبة أرض سماء قلب",
        "en" to "peace light mercy prayer king glory life hope love earth heaven heart",
        "fr" to "paix lumière miséricorde prière roi gloire vie espérance amour terre ciel cœur",
        "de" to "Frieden Licht Gnade Gebet König Herrlichkeit Leben Hoffnung Liebe Erde Himmel Herz"
    ).mapValues { it.value.split(' ') }

    private fun translations(original: List<TextTranslation>, source: String, seed: Int): List<TextTranslation> =
        original + vocabulary.filterKeys { lang -> original.none { it.language == lang } }
            .map { (lang, words) ->
                val count = source.split(' ').count { it.isNotBlank() }.coerceAtLeast(1)
                val random = kotlin.random.Random(seed xor lang.hashCode())
                TextTranslation(lang, List(count) { words[random.nextInt(words.size)] }.joinToString(" "))
            }

    // Search-only snapshot: not an exportable application package.
    internal fun scaled(base: RuntimeContent, factor: Int): RuntimeContent {
        val texts = mutableListOf<TextContent>()
        val petgomos = mutableListOf<Petgomo>()
        val items = mutableListOf<LiturgicalItem>()
        val sequences = mutableListOf<PrayerSequence>()
        val textStride = base.texts.maxOf { it.id.value } + 1
        val petgomoStride = base.petgomos.maxOf { it.id.value } + 1
        val itemStride = base.liturgicalItems.maxOf { it.id.value } + 1
        val sequenceStride = base.prayerSequences.maxOf { it.id.value } + 1
        var occurrence = 0L
        for (copy in 0 until factor) {
            fun textId(id: TextId) = TextId(id.value + copy * textStride)
            fun petgomoId(id: PetgomoId) = PetgomoId(id.value + copy * petgomoStride)
            fun itemId(id: LiturgicalItemId) = LiturgicalItemId(id.value + copy * itemStride)
            fun verses(list: List<TextOccurrence>) = list.map {
                TextOccurrence(TextOccurrenceId(++occurrence), textId(it.textId), it.petgomoId?.let(::petgomoId))
            }
            texts += base.texts.map {
                val id = textId(it.id)
                it.copy(id = id, translations = translations(it.translations, it.syriac, id.value.toInt()))
            }
            petgomos += base.petgomos.map {
                val id = petgomoId(it.id)
                it.copy(id = id, translations = translations(it.translations, it.syriac, id.value.toInt()))
            }
            items += base.liturgicalItems.map {
                val target = when (val t = it.target) {
                    is LiturgicalItemTarget.Text -> t.copy(textId = textId(t.textId), petgomoId = t.petgomoId?.let(::petgomoId))
                    is LiturgicalItemTarget.Qolo -> t.copy(verses = verses(t.verses))
                    is LiturgicalItemTarget.UnresolvedQolo -> t.copy(verses = verses(t.verses))
                    is LiturgicalItemTarget.NonMelodicText -> t.copy(verses = verses(t.verses))
                }
                it.copy(id = itemId(it.id), target = target)
            }
            sequences += base.prayerSequences.map {
                it.copy(id = PrayerSequenceId(it.id.value + copy * sequenceStride),
                    liturgicalItemIds = it.liturgicalItemIds.map(::itemId))
            }
        }
        return base.copy(texts = texts, petgomos = petgomos, liturgicalItems = items,
            prayerSequences = sequences)
    }

    @Test fun measureScaling() = runBlocking {
        val path = System.getProperty("syriacplatform.search.benchmark.package") ?: return@runBlocking
        val root = File(path)
        val loaded = ApplicationPackageLoader(object : PackageSource {
            override suspend fun readBytesOrNull(path: String): ByteArray? =
                root.resolve(path).takeIf { it.isFile }?.readBytes()
        }).load(CoreCompatibilityDefaults.CURRENT)
        check(loaded is PackageLoadResult.Success) { "Package loading failed: $loaded" }
        val base = RuntimeContent.from(loaded.packageData)
        for (factor in listOf(1, 2, 5, 10)) {
            val content = scaled(base, factor)
            val service = DefaultSearchService(content)
            println("SEARCH_SCALE factor=$factor texts=${content.texts.size} petgomos=${content.petgomos.size} translations=${content.texts.sumOf { it.translations.size } + content.petgomos.sumOf { it.translations.size }} items=${content.liturgicalItems.size} sequences=${content.prayerSequences.size}")
            val queries = listOf(
                "all_languages" to SearchQuery("peace"),
                "arabic" to SearchQuery("سلام", languages = setOf("ar")),
                "french" to SearchQuery("lumière", languages = setOf("fr")),
                "german" to SearchQuery("König", languages = setOf("de")),
                "absent" to SearchQuery("zzzzbenchmarknomatch"),
                "precise" to SearchQuery("peace", precision = SearchPrecision.PRECISE)
            )
            for ((label, query) in queries) {
                val start = System.nanoTime()
                val first = service.search(query)
                val firstMs = (System.nanoTime() - start) / 1e6
                check(if (label == "absent") first.hits.isEmpty() else first.hits.isNotEmpty())
                repeat(10) { service.search(query) }
                val samples = List(50) {
                    val t = System.nanoTime()
                    val page = service.search(query)
                    val ms = (System.nanoTime() - t) / 1e6
                    check(page == first)
                    ms
                }.sorted()
                println("SEARCH_SCALE factor=$factor case=$label firstMs=$firstMs p50Ms=${samples[24]} p95Ms=${samples[47]} maxMs=${samples.last()} pageHits=${first.hits.size}")
            }
            service.clearPreparedContent()
        }
    }
}
