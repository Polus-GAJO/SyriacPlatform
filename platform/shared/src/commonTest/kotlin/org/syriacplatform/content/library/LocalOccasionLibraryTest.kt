package org.syriacplatform.content.library

import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import org.syriacplatform.common.result.Result
import org.syriacplatform.common.types.ErrorCode
import org.syriacplatform.common.types.LiturgicalItemId
import org.syriacplatform.common.types.MediaAssetId
import org.syriacplatform.common.types.OccasionId
import org.syriacplatform.content.runtime.ResolvedLiturgicalItemTarget
import org.syriacplatform.packageformat.loading.PackagePaths
import org.syriacplatform.packageformat.loading.PackageSource
import org.syriacplatform.search.models.SearchField
import org.syriacplatform.search.models.SearchQuery
import org.syriacplatform.search.models.SearchResultMode
import org.syriacplatform.search.presentation.SearchPresentationPage
import org.syriacplatform.search.service.OccasionLibrarySearchSource
import org.syriacplatform.search.service.OccasionSearchRoute
import org.syriacplatform.search.service.OccasionSearchReadingTarget
import org.syriacplatform.navigation.AppDestination
import org.syriacplatform.user.models.FavoriteTarget
import org.syriacplatform.user.models.FavoriteEntry
import org.syriacplatform.user.models.FavoriteDisplaySnapshot
import org.syriacplatform.user.navigation.OccasionLibraryFavoriteNavigator
import org.syriacplatform.user.navigation.OccasionLibraryFavoritesPresentation
import org.syriacplatform.user.navigation.OccasionFavoriteReadingTarget
import org.syriacplatform.user.storage.FavoritesPersistence
import org.syriacplatform.user.storage.JsonFavoritesStore

class LocalOccasionLibraryTest {
    @Test
    fun retiredReaderMediaLeaseNeverResolvesAgain() = runTest {
        val library = LocalOccasionLibrary()
        assertIs<Result.Success<OccasionLibraryEntry>>(library.admit("package-a", OccasionId(378), fixture("package-a", 378, "A")))
        val session = assertIs<Result.Success<OccasionPackageSession>>(library.open(OccasionId(378))).data
        val media = assertIs<Result.Success<org.syriacplatform.content.models.MediaAsset>>(
            session.repository.loadMediaAsset(MediaAssetId(701))).data
        var resolves = 0
        val delegate = object : org.syriacplatform.audio.contracts.MediaResourceResolver {
            override fun resolve(mediaAsset: org.syriacplatform.content.models.MediaAsset): Result<org.syriacplatform.audio.models.MediaResource> {
                resolves++
                return Result.Success(org.syriacplatform.audio.models.MediaResource(mediaAsset.id, "file:///test.png"))
            }
        }
        val old = OccasionReaderMediaLease(delegate)
        assertIs<Result.Success<*>>(old.resolve(media))
        old.retire()
        old.retire()
        assertFalse(old.isActive)
        assertIs<Result.Failure>(old.resolve(media))
        assertEquals(1, resolves)
        val next = OccasionReaderMediaLease(delegate)
        assertIs<Result.Success<*>>(next.resolve(media))
        assertEquals(2, resolves)

        lateinit var racing: OccasionReaderMediaLease
        racing = OccasionReaderMediaLease(object : org.syriacplatform.audio.contracts.MediaResourceResolver {
            override fun resolve(mediaAsset: org.syriacplatform.content.models.MediaAsset): Result<org.syriacplatform.audio.models.MediaResource> {
                racing.retire()
                return delegate.resolve(mediaAsset)
            }
        })
        assertIs<Result.Failure>(racing.resolve(media))
        assertFalse(racing.isActive)
        println("OCCASION READER MEDIA LEASE RETIREMENT / IN-FLIGHT REFUSAL OK")
    }

    @Test
    fun separateSourcesResolveSameItemAndMediaIdWithoutMixing() = runTest {
        val library = LocalOccasionLibrary()
        val a = fixture("package-a", 378, "A")
        val b = fixture("package-b", 379, "B")
        assertTrue(library.entries().isEmpty())
        assertIs<Result.Success<OccasionLibraryEntry>>(library.admit("package-a", OccasionId(378), a))
        assertIs<Result.Success<OccasionLibraryEntry>>(library.admit("package-b", OccasionId(379), b))
        assertEquals(listOf(378L, 379L), library.entries().map { it.occasion.id.value })
        val first = assertIs<Result.Success<OccasionPackageSession>>(library.open(OccasionId(378))).data
        val second = assertIs<Result.Success<OccasionPackageSession>>(library.open(OccasionId(379))).data
        suspend fun text(session: OccasionPackageSession): String {
            val item = assertIs<Result.Success<*>>(
                session.repository.loadLiturgicalItem(LiturgicalItemId(501))
            ).data as org.syriacplatform.content.runtime.ResolvedLiturgicalItem
            return assertIs<ResolvedLiturgicalItemTarget.Text>(item.target).text.syriac
        }
        assertEquals("A", text(first))
        assertEquals("B", text(second))
        assertEquals("A", text(first))
        assertContentEquals(byteArrayOf(65), assertIs<Result.Success<ByteArray>>(
            first.readMediaBytes(MediaAssetId(701))).data)
        assertContentEquals(byteArrayOf(66), assertIs<Result.Success<ByteArray>>(
            second.readMediaBytes(MediaAssetId(701))).data)
        assertContentEquals(byteArrayOf(65), first.readDeclaredMediaPath("media/notation/same.png"))
        assertContentEquals(byteArrayOf(66), second.readDeclaredMediaPath("media/notation/same.png"))
        assertNull(first.readDeclaredMediaPath("media/notation/undeclared.png"))
        val media = assertIs<Result.Success<org.syriacplatform.content.models.MediaAsset>>(
            first.repository.loadMediaAsset(MediaAssetId(701))).data
        assertTrue(first.ownsMedia(media))
        assertFalse(first.ownsMedia(media.copy(path = "media/notation/other.png")))
        assertEquals(ErrorCode.ENTITY_NOT_FOUND, assertIs<Result.Failure>(
            second.readMediaBytes(MediaAssetId(702))).error.code)
        assertIs<Result.Failure>(second.repository.loadOccasion(OccasionId(378)))
        assertEquals("revision-A", first.entry.contentVersion)
        assertEquals("revision-B", second.entry.contentVersion)
        assertSame(first, assertIs<Result.Success<OccasionPackageSession>>(
            library.open(OccasionId(378))).data)
        assertEquals(1, a.manifestReads)
        assertEquals(1, b.manifestReads)
    }

    @Test
    fun rejectsWrongIdentityAndInvalidReferencesWithoutReplacingValidSession() = runTest {
        val library = LocalOccasionLibrary()
        val valid = fixture("package-a", 378, "A")
        assertEquals(ErrorCode.CONTENT_NOT_FOUND,
            assertIs<Result.Failure>(library.open(OccasionId(378))).error.code)
        assertIs<Result.Failure>(library.admit("wrong-id", OccasionId(378), valid))
        assertIs<Result.Failure>(library.admit("package-a", OccasionId(379), valid))
        assertIs<Result.Failure>(library.admit("broken", OccasionId(379),
            fixture("broken", 379, "B", brokenReference = true)))
        assertTrue(library.entries().isEmpty())
        assertIs<Result.Success<OccasionLibraryEntry>>(library.admit("package-a", OccasionId(378), valid))
        val first = assertIs<Result.Success<OccasionPackageSession>>(library.open(OccasionId(378))).data
        assertEquals(ErrorCode.DUPLICATE_IDENTIFIER, assertIs<Result.Failure>(
            library.admit("other-id", OccasionId(378), fixture("other-id", 378, "B"))).error.code)
        assertEquals(ErrorCode.DUPLICATE_IDENTIFIER, assertIs<Result.Failure>(
            library.admit("package-a", OccasionId(379), fixture("package-a", 379, "B"))).error.code)
        assertEquals(listOf(first.entry), library.entries())
        assertSame(first, assertIs<Result.Success<OccasionPackageSession>>(
            library.open(OccasionId(378))).data)
    }

    @Test
    fun missingMediaDoesNotFallBackAndReadFailureDoesNotPublishEntry() = runTest {
        val library = LocalOccasionLibrary()
        assertIs<Result.Success<OccasionLibraryEntry>>(library.admit("a", OccasionId(378),
            fixture("a", 378, "A")))
        assertIs<Result.Success<OccasionLibraryEntry>>(library.admit("b", OccasionId(379),
            fixture("b", 379, "B", includeMedia = false)))
        val session = assertIs<Result.Success<OccasionPackageSession>>(library.open(OccasionId(379))).data
        assertEquals(ErrorCode.RESOURCE_NOT_FOUND, assertIs<Result.Failure>(
            session.readMediaBytes(MediaAssetId(701))).error.code)
        assertNull(session.readDeclaredMediaPath("media/notation/same.png"))
        val failedSource = object : PackageSource {
            override suspend fun readBytesOrNull(path: String): ByteArray? = error("read failed")
        }
        assertEquals(ErrorCode.PACKAGE_READ_FAILED, assertIs<Result.Failure>(
            library.admit("c", OccasionId(370), failedSource)).error.code)
        assertEquals(2, library.entries().size)
    }

    @Test
    fun concurrentDuplicateAdmissionCanPublishOnlyOnce() = runTest {
        val library = LocalOccasionLibrary()
        val first = async { library.admit("a", OccasionId(378), fixture("a", 378, "A")) }
        val second = async { library.admit("b", OccasionId(378), fixture("b", 378, "B")) }
        val outcomes = listOf(first.await(), second.await())
        assertEquals(1, outcomes.count { it is Result.Success })
        assertEquals(1, outcomes.count { it is Result.Failure })
        assertEquals(1, library.entries().size)
    }

    @Test
    fun librarySearchPagesAcrossPackagesAndResolvesExactScope() = runTest {
        val library = LocalOccasionLibrary()
        // Intentionally admit in non-ID order. Both packages share text/item IDs,
        // but contain different texts and independently authored prayer sequences.
        assertIs<Result.Success<OccasionLibraryEntry>>(library.admit("b", OccasionId(379),
            fixture("b", 379, "B", searchText = "ܫܠܡܐ B")))
        assertIs<Result.Success<OccasionLibraryEntry>>(library.admit("a", OccasionId(378),
            fixture("a", 378, "A", searchText = "ܫܠܡܐ A")))
        val source = OccasionLibrarySearchSource.create(library, StandardTestDispatcher(testScheduler))
        try {
            val query = SearchQuery("ܫܠܡܐ", fields = setOf(SearchField.TEXT), limit = 1)
            val first = assertIs<Result.Success<SearchPresentationPage>>(source.search(query)).data
            assertEquals(1, first.nextOffset)
            val second = assertIs<Result.Success<SearchPresentationPage>>(
                source.search(query.copy(offset = requireNotNull(first.nextOffset)))).data
            assertNull(second.nextOffset)
            val a = first.results.single()
            val b = second.results.single()
            assertEquals("ܫܠܡܐ B", a.originalText)
            assertEquals("ܫܠܡܐ A", b.originalText)
            assertEquals(a.hit.match.content, b.hit.match.content)
            assertEquals(a.hit.context?.itemId, b.hit.context?.itemId)
            assertEquals(OccasionId(379), a.occasionScope?.occasionId)
            assertEquals(OccasionId(378), b.occasionScope?.occasionId)
            assertEquals("b", a.occasionScope?.packageId)
            assertEquals("revision-A", b.occasionScope?.contentVersion)
            val firstRoute = assertIs<Result.Success<OccasionSearchRoute>>(source.resolve(a)).data
            val secondRoute = assertIs<Result.Success<OccasionSearchRoute>>(source.resolve(b)).data
            assertEquals(OccasionId(379), firstRoute.path.occasionId)
            assertEquals(OccasionId(378), secondRoute.path.occasionId)
            assertEquals(a.hit.context, firstRoute.context)
            assertEquals(b.hit.context, secondRoute.context)
            val reading = assertIs<Result.Success<OccasionSearchReadingTarget>>(
                source.prepareReading(b, query, secondRoute.path)).data
            assertEquals(secondRoute, reading.route)
            assertEquals(AppDestination.PRAYER_DETAILS, reading.session.destination)
            assertEquals(OccasionId(378), reading.session.occasionId)
            assertEquals(secondRoute.context.sequenceId, reading.session.prayerSequenceId)
            assertEquals(secondRoute.context.itemId, reading.session.liturgicalItemId)
            assertEquals(secondRoute.context, reading.arrival.context)
            assertEquals(query, reading.arrival.query)
            assertEquals(SearchField.TEXT, reading.arrival.field)
            assertIs<Result.Failure>(source.prepareReading(a, query, secondRoute.path))
            assertIs<Result.Failure>(source.resolve(a.copy(occasionScope = b.occasionScope)))
            assertIs<Result.Failure>(source.resolve(a, secondRoute.path))
            val both = assertIs<Result.Success<SearchPresentationPage>>(
                source.search(query.copy(limit = 2))).data
            assertEquals(listOf(a, b), both.results)
            assertNull(both.nextOffset)
            val beyond = assertIs<Result.Success<SearchPresentationPage>>(
                source.search(query.copy(offset = 2))).data
            assertTrue(beyond.results.isEmpty())
            assertNull(beyond.nextOffset)

            val canonical = assertIs<Result.Success<SearchPresentationPage>>(
                source.search(query.copy(resultMode = SearchResultMode.CANONICAL, limit = 2))).data
            assertEquals(2, canonical.results.size)
            for (result in canonical.results) {
                assertIs<Result.Failure>(source.resolve(result))
                val use = result.canonicalUses.single()
                assertEquals(result.occasionScope, use.occasionScope)
                assertIs<Result.Success<OccasionSearchRoute>>(source.resolve(use))
            }
        } finally {
            source.close()
        }
    }

    @Test
    fun librarySearchRejectsStaleMembershipAndClosedSnapshot() = runTest {
        val library = LocalOccasionLibrary()
        val dispatcher = StandardTestDispatcher(testScheduler)
        val empty = OccasionLibrarySearchSource.create(library, dispatcher)
        val query = SearchQuery("ܫܠܡܐ", fields = setOf(SearchField.TEXT))
        try {
            assertTrue(assertIs<Result.Success<SearchPresentationPage>>(empty.search(query))
                .data.results.isEmpty())
            assertIs<Result.Success<OccasionLibraryEntry>>(library.admit("a", OccasionId(378),
                fixture("a", 378, "A", searchText = "ܫܠܡܐ A")))
            assertEquals(ErrorCode.INVALID_STATE, assertIs<Result.Failure>(empty.search(query)).error.code)
        } finally {
            empty.close()
        }
        val first = OccasionLibrarySearchSource.create(library, dispatcher)
        val old = try {
            val result = assertIs<Result.Success<SearchPresentationPage>>(first.search(query)).data.results.single()
            assertIs<Result.Success<OccasionLibraryEntry>>(library.admit("b", OccasionId(379),
                fixture("b", 379, "B", searchText = "ܫܠܡܐ B")))
            assertEquals(ErrorCode.INVALID_STATE, assertIs<Result.Failure>(first.search(query)).error.code)
            assertEquals(ErrorCode.INVALID_STATE, assertIs<Result.Failure>(first.resolve(result)).error.code)
            result
        } finally {
            first.close()
        }
        val current = OccasionLibrarySearchSource.create(library, dispatcher)
        try {
            val results = assertIs<Result.Success<SearchPresentationPage>>(current.search(query)).data.results
            assertEquals(2, results.size)
            assertEquals(ErrorCode.INVALID_STATE, assertIs<Result.Failure>(current.resolve(old)).error.code)
            assertIs<Result.Success<OccasionSearchRoute>>(current.resolve(results.first()))
        } finally {
            current.close()
        }
        assertEquals(ErrorCode.INVALID_STATE, assertIs<Result.Failure>(current.search(query)).error.code)
    }

    @Test
    fun libraryFavoritesPreserveScopedIdentitiesAndUnavailableEntries() = runTest {
        val library = LocalOccasionLibrary()
        assertIs<Result.Success<OccasionLibraryEntry>>(library.admit("b", OccasionId(379),
            fixture("b", 379, "B")))
        assertIs<Result.Success<OccasionLibraryEntry>>(library.admit("a", OccasionId(378),
            fixture("a", 378, "A")))
        val persistence = object : FavoritesPersistence {
            var raw: String? = null
            var writes = 0
            override suspend fun read(): String? = raw
            override suspend fun writeAtomically(content: String) {
                raw = content
                writes++
            }
        }
        val store = JsonFavoritesStore(persistence)
        fun entry(occasion: Long, prayer: Long = 401) = FavoriteEntry(
            FavoriteTarget.OccasionPrayer(occasion, prayer, 501), occasion,
            FavoriteDisplaySnapshot("saved $occasion", "old path")
        )
        val a = entry(378)
        val b = entry(379)
        val missing = entry(370)
        val wrongPrayer = entry(378, prayer = 999)
        store.add(a)
        store.add(b)
        store.add(missing)
        store.add(wrongPrayer)
        store.add(a) // same identity, no duplicate and no new write
        assertEquals(4, persistence.writes)
        val before = persistence.raw
        val navigator = OccasionLibraryFavoriteNavigator(library)
        val list = assertIs<Result.Success<OccasionLibraryFavoritesPresentation>>(
            navigator.present(store.entries.value)).data
        assertEquals(listOf(b.target, a.target, wrongPrayer.target, missing.target),
            list.entries.map { it.target })
        assertEquals(listOf("B", "A"), list.entries.take(2).map { it.displaySnapshot.title })
        assertEquals(setOf(missing.target, wrongPrayer.target), list.unavailableTargets)
        assertEquals(missing, list.entries.last())
        assertEquals(before, persistence.raw) // refreshed display labels do not rewrite storage
        assertEquals(4, persistence.writes)

        val routeA = assertIs<Result.Success<OccasionFavoriteReadingTarget>>(
            navigator.prepareReading(a.target)).data
        val routeB = assertIs<Result.Success<OccasionFavoriteReadingTarget>>(
            navigator.prepareReading(b.target)).data
        assertEquals(OccasionId(378), routeA.session.occasionId)
        assertEquals(OccasionId(379), routeB.session.occasionId)
        assertEquals("a", routeA.entry.packageId)
        assertEquals("b", routeB.entry.packageId)
        assertEquals(routeA.session.liturgicalItemId, routeB.session.liturgicalItemId)
        assertFalse(routeA.session.prayerSequenceId == routeB.session.prayerSequenceId)
        assertEquals(AppDestination.PRAYER_DETAILS, routeA.session.destination)
        assertEquals(0, routeA.session.itemPosition)
        assertEquals(routeA.session, routeA.session.normalized())
        assertNull(routeA.session.copy(destination = AppDestination.HOME).normalized().itemPosition)
        assertNull(routeA.session.copy(itemPosition = -1).normalized().itemPosition)
        assertIs<Result.Failure>(navigator.prepareReading(missing.target))
        assertIs<Result.Failure>(navigator.prepareReading(wrongPrayer.target))

        // Later admission makes an existing favorite available again, with no mutation.
        assertIs<Result.Success<OccasionLibraryEntry>>(library.admit("c", OccasionId(370),
            fixture("c", 370, "C")))
        val refreshed = assertIs<Result.Success<OccasionLibraryFavoritesPresentation>>(
            navigator.present(store.entries.value)).data
        assertEquals(setOf(wrongPrayer.target), refreshed.unavailableTargets)
        assertIs<Result.Success<OccasionFavoriteReadingTarget>>(navigator.prepareReading(missing.target))
        assertEquals(before, persistence.raw)

        val reopened = JsonFavoritesStore(persistence)
        reopened.initialize()
        assertEquals(store.entries.value, reopened.entries.value)
        reopened.remove(a.target) // explicit deletion of one favorite only
        assertEquals(setOf(b.target, missing.target, wrongPrayer.target),
            reopened.entries.value.map { it.target }.toSet())
        assertEquals(5, persistence.writes)
    }

    private class FakeSource(private val files: Map<String, ByteArray>) : PackageSource {
        var manifestReads = 0
            private set
        override suspend fun readBytesOrNull(path: String): ByteArray? {
            if (path == PackagePaths.MANIFEST) manifestReads++
            return files[path]
        }
    }

    private fun fixture(
        packageId: String, occasionId: Long, label: String,
        brokenReference: Boolean = false, includeMedia: Boolean = true,
        searchText: String = label
    ): FakeSource {
        val seq = (occasionId shl 32) or 401L
        fun collection(items: String) = """{"items":[$items]}""".encodeToByteArray()
        val files = mutableMapOf(
            PackagePaths.MANIFEST to """
                {"packageId":"$packageId","packageName":"Package $label",
                 "schemaVersion":"1.0","packageVersion":"0.1.0","contentVersion":"revision-$label",
                 "application":{"id":"test-app","name":"Test","platform":"test","defaultLanguage":"syr"},
                 "profile":"occasion",
                 "build":{"generatedAt":"2026-12-17T00:00:00Z","buildTool":"test","buildVersion":"1.0.0","buildRevision":"test"},
                 "compatibility":{"minimumCoreVersion":"1.0.0","targetSchemaVersion":"1.0","supportedFeatures":[]}}
            """.trimIndent().encodeToByteArray(),
            PackagePaths.ENTRY_POINTS to collection(
                """{"id":$occasionId,"name":"Occasion $label","type":"occasion","targetId":$occasionId,"default":true}"""),
            PackagePaths.OCCASIONS to collection(
                """{"id":$occasionId,"name":"Occasion $label","prayerSequenceIds":[$seq]}"""),
            PackagePaths.PRAYERS to collection("""{"id":401,"name":"Prayer $label"}"""),
            PackagePaths.PRAYER_SEQUENCES to collection(
                """{"id":$seq,"prayerId":401,"liturgicalItemIds":[501]}"""),
            PackagePaths.LITURGICAL_ITEMS to collection(
                """{"id":501,"type":"text","targetId":${if (brokenReference) 999 else 601}}"""),
            PackagePaths.TEXTS to collection("""{"id":601,"syriac":"$searchText"}"""),
            PackagePaths.MEDIA_ASSETS to collection(
                """{"id":701,"type":"image","path":"media/notation/same.png"}""")
        )
        if (includeMedia) files["media/notation/same.png"] = label.encodeToByteArray()
        return FakeSource(files)
    }
}
