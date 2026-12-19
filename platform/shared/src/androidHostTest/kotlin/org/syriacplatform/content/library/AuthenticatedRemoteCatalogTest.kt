package org.syriacplatform.content.library

import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class AuthenticatedRemoteCatalogTest {
    private fun keyPair(curve: String = "secp256r1"): KeyPair =
        KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec(curve)) }.generateKeyPair()

    private fun hash(digit: Char) = "sha256:" + digit.toString().repeat(64)

    private fun entry(id: Long = 379, digit: Char = 'a', archive: Char = 'b', release: Long = 1) =
        RemoteOccasionEntry(
            revision = OccasionPackageRevision("org.syriacplatform.sandbox.occasion.$id", id, hash(digit)),
            entitlementId = "fixture-occasion-$id",
            title = "ܡܥܕܥܕܢܐ — $id",
            displayOrder = id,
            releaseNumber = release,
            artifact = RemoteOccasionArtifact(OccasionArchiveFormat.ZIP, hash(archive), 1024, 2048),
            compatibility = RemoteOccasionCompatibility("1", "1.0.0"),
            accessType = OccasionAccessType.PAID,
            availability = RemoteOccasionAvailability.AVAILABLE,
            androidProductId = "fixture_occasion_$id"
        )

    private fun catalog(sequence: Long, vararg entries: RemoteOccasionEntry) =
        RemoteOccasionCatalog(1, DistributionChannel.SANDBOX, sequence, entries.toList())

    private fun raw(catalog: RemoteOccasionCatalog) =
        Json.encodeToString(RemoteOccasionCatalog.serializer(), catalog).encodeToByteArray()

    private class Fixture {
        val publisher = KeyPairGenerator.getInstance("EC").apply {
            initialize(ECGenParameterSpec("secp256r1"))
        }.generateKeyPair()
        val verifier = AndroidCatalogSignatureVerifier(mapOf("fixture-a" to publisher.public.encoded))

        // Independent implementation of the documented input framing.
        fun sign(payload: ByteArray, signer: KeyPair = publisher,
                 channel: DistributionChannel = DistributionChannel.SANDBOX,
                 keyId: String = "fixture-a"): ByteArray =
            Signature.getInstance("SHA256withECDSA").run {
                initSign(signer.private)
                update(("SyriacPlatform/Occasions/RemoteCatalog/v1\n" + channel.name + "\n" + keyId + "\n")
                    .encodeToByteArray())
                update(payload)
                sign()
            }

        fun accept(payload: ByteArray, signature: ByteArray = sign(payload),
                   channel: DistributionChannel = DistributionChannel.SANDBOX,
                   keyId: String = "fixture-a"): AuthenticatedRemoteCatalog =
            AuthenticatedRemoteCatalog.authenticate(channel, keyId, payload, signature, verifier)
    }

    @Test
    fun authenticPayloadAndExactUtf8Framing() {
        val f = Fixture()
        val original = catalog(1, entry())
        val bytes = raw(original)
        val signed = f.sign(bytes)
        val verified = f.accept(bytes, signed)
        assertEquals(original, verified.catalog())
        // Mutating the caller's array after validation cannot change the accepted payload.
        bytes.fill(0)
        val session = AuthenticatedCatalogSession(DistributionChannel.SANDBOX)
        assertEquals(original, session.accept(verified))
        println("SIGNED CATALOG AUTHENTIC / UTF8 OK")
    }

    @Test
    fun rejectTamperingUntrustedKeyAndWrongChannel() {
        val f = Fixture()
        val payload = raw(catalog(1, entry()))
        val signed = f.sign(payload)
        val modified = raw(catalog(1, entry().copy(title = "Changed")))
        assertFailsWith<IllegalArgumentException> { f.accept(modified, signed) }
        assertFailsWith<IllegalArgumentException> { f.accept(payload, f.sign(payload, keyPair())) }
        assertFailsWith<IllegalArgumentException> {
            f.accept(payload, f.sign(payload, keyId = "unknown"), keyId = "unknown")
        }
        assertFailsWith<IllegalArgumentException> { f.accept(payload, signed, DistributionChannel.PRODUCTION) }
        // Even a valid signature in the requested domain cannot override the embedded channel.
        assertFailsWith<IllegalArgumentException> {
            f.accept(payload, f.sign(payload, channel = DistributionChannel.PRODUCTION), DistributionChannel.PRODUCTION)
        }
        assertFailsWith<IllegalArgumentException> { f.accept(payload, byteArrayOf(1)) }
        assertFailsWith<IllegalArgumentException> {
            AndroidCatalogSignatureVerifier(mapOf("wrong-curve" to keyPair("secp384r1").public.encoded))
        }
        println("SIGNED CATALOG TAMPER / KEY / CHANNEL REJECTED")
    }

    @Test
    fun rejectSignedAmbiguousOrOversizedJson() {
        val f = Fixture()
        val valid = raw(catalog(1, entry())).decodeToString()
        val duplicate = valid.replaceFirst("\"schemaVersion\":1", "\"schemaVersion\":1,\"schemaVersion\":1")
        val escaped = valid.replaceFirst("\"schemaVersion\":1", "\"schemaVersion\":1,\"\\u0073chemaVersion\":1")
        val nested = valid.replaceFirst("\"displayOrder\":379", "\"displayOrder\":379,\"displayOrder\":379")
        for (bad in listOf(duplicate, escaped, nested)) {
            assertFails { f.accept(bad.encodeToByteArray()) }
        }
        val deep = ("{\"x\":" + "[".repeat(40) + "0" + "]".repeat(40) + "}").encodeToByteArray()
        assertFails { f.accept(deep) }
        val invalidUtf8 = byteArrayOf(0xC3.toByte(), 0x28)
        assertFails { f.accept(invalidUtf8) }
        val oversized = ByteArray(2 * 1024 * 1024 + 1)
        assertFailsWith<IllegalArgumentException> { f.accept(oversized, ByteArray(64)) }
        println("SIGNED CATALOG AMBIGUOUS / BOUNDED INPUT REJECTED")
    }

    @Test
    fun preserveLastGoodStateAndRejectReplay() {
        val f = Fixture()
        val session = AuthenticatedCatalogSession(DistributionChannel.SANDBOX)
        assertNull(session.current())
        val first = catalog(1, entry())
        val second = catalog(2, entry(digit = 'c', archive = 'd', release = 2))
        session.accept(f.accept(raw(first)))
        session.accept(f.accept(raw(second)))
        assertEquals(second, session.accept(f.accept(raw(second))))
        assertFailsWith<IllegalArgumentException> { session.accept(f.accept(raw(first))) }
        assertFailsWith<IllegalArgumentException> {
            session.accept(f.accept(raw(second) + " ".encodeToByteArray()))
        }
        assertFailsWith<IllegalArgumentException> {
            session.accept(f.accept(raw(catalog(3, entry(digit = 'c', archive = 'e', release = 2)))))
        }
        assertEquals(second, session.current())
        println("SIGNED CATALOG REPLAY / LAST GOOD OK")
    }

    @Test
    fun retainIdentityAndArtifactHistoryAcrossCatalogOmission() {
        val f = Fixture()
        val session = AuthenticatedCatalogSession(DistributionChannel.SANDBOX)
        val first = entry()
        val updated = entry(digit = 'c', archive = 'd', release = 2)
        session.accept(f.accept(raw(catalog(1, first))))
        session.accept(f.accept(raw(catalog(2, updated))))
        val absent = catalog(3)
        session.accept(f.accept(raw(absent)))
        val invalidCandidates = listOf(
            first, // Release rollback after omission.
            updated.copy(entitlementId = "different-right"),
            entry(380).copy(androidProductId = first.androidProductId),
            first.copy(releaseNumber = 3, artifact = first.artifact.copy(archiveSha256 = hash('e')))
        )
        for (candidate in invalidCandidates) {
            assertFailsWith<IllegalArgumentException> {
                session.accept(f.accept(raw(catalog(4, candidate))))
            }
            assertEquals(absent, session.current())
        }
        val reappeared = catalog(4, updated)
        assertEquals(reappeared, session.accept(f.accept(raw(reappeared))))
        println("SIGNED CATALOG OMITTED IDENTITY / ARTIFACT HISTORY OK")
    }
}
