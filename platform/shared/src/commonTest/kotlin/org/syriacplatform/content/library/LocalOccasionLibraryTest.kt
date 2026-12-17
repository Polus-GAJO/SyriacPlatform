package org.syriacplatform.content.library

import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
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

class LocalOccasionLibraryTest {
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
        brokenReference: Boolean = false, includeMedia: Boolean = true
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
            PackagePaths.TEXTS to collection("""{"id":601,"syriac":"$label"}"""),
            PackagePaths.MEDIA_ASSETS to collection(
                """{"id":701,"type":"image","path":"media/notation/same.png"}""")
        )
        if (includeMedia) files["media/notation/same.png"] = label.encodeToByteArray()
        return FakeSource(files)
    }
}
