package org.syriacplatform.content.library

import java.security.MessageDigest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NetworkFixtureMigrationTest {
    private val scope = PaidOccasionInstallationScope(networkFixtureBinding(), "sha256:" + "a".repeat(64))
    private fun digest(bytes: ByteArray) =
        entitlementBytesHex(MessageDigest.getInstance("SHA-256").digest(bytes))

    @Test
    fun exactCrossLanguageDomainsAndStrictInputs() {
        assertEquals("5f94ab14d2a8739092afb6de6f4a41d74233b1881de5342acfe765960193a5e3",
            digest(networkMigrationProofInput(scope, "b".repeat(64), "c".repeat(64), "d".repeat(64))))
        assertEquals("67fdeeca16e5faafe2dbc2e3ca50a66b4aa29deda7ae3e8e8179cb41285baf95",
            digest(networkDiagnosticProofInput(scope, "c".repeat(64), "1798376000000")))
        assertFails { networkMigrationProofInput(scope, "B".repeat(64), "c".repeat(64), "d".repeat(64)) }
        assertFails { networkDiagnosticProofInput(scope, "c".repeat(64), "01") }
    }

    @Test
    fun migrationStatusNeverAcceptsEntitlementOrAdditionalFields() {
        val body = """{"status":"V3_TEST_SOURCE_MIGRATED","grantsEntitlement":false,"permitsAcknowledgement":false,"permitsOccasionDownload":false}"""
        assertTrue(isNetworkMigrationConfirmed(body.encodeToByteArray()))
        assertFalse(isNetworkMigrationConfirmed(body.replace("false", "true").encodeToByteArray()))
        assertFalse(isNetworkMigrationConfirmed(body.replace("false", "\"false\"").encodeToByteArray()))
        assertFalse(isNetworkMigrationConfirmed(body.replace("V3_TEST_SOURCE_MIGRATED", "V3_MIGRATION_REFUSED").encodeToByteArray()))
        assertFalse(isNetworkMigrationConfirmed(body.dropLast(1).plus(",\"extra\":false}").encodeToByteArray()))
        assertFalse(isNetworkMigrationConfirmed(body.replace("\"status\":", "\"status\":\"V3_TEST_SOURCE_MIGRATED\",\"status\":").encodeToByteArray()))
    }

    @Test
    fun diagnosticAcceptsOnlySortedUniquePublicDigestsAndNoGrant() {
        val a = "a".repeat(64)
        val b = "b".repeat(64)
        val body = """{"status":"V4_INTEGRITY_DIAGNOSTIC_ONLY","certificateSha256Hex":["$a","$b"],"grantsEntitlement":false}"""
        assertEquals(listOf(a,b), parseNetworkDiagnostic(body.encodeToByteArray()))
        assertNull(parseNetworkDiagnostic(body.replace(b, a).encodeToByteArray()))
        assertNull(parseNetworkDiagnostic(body.replace("false", "true").encodeToByteArray()))
        assertNull(parseNetworkDiagnostic(body.replace(a, "bad").encodeToByteArray()))
        assertNull(parseNetworkDiagnostic(body.replace("\"$a\",\"$b\"", "\"$b\",\"$a\"").encodeToByteArray()))
    }
}
