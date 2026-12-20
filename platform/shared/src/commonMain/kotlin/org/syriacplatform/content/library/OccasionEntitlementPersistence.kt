package org.syriacplatform.content.library

internal const val MAX_STORED_OCCASION_DECISION_BYTES = 4608
private val storedKeyId = Regex("[A-Za-z0-9_-]{1,64}")
private val lowerHex = Regex("[0-9a-f]+")

internal fun entitlementBytesHex(bytes: ByteArray): String =
    bytes.joinToString("") { (it.toInt() and 255).toString(16).padStart(2, '0') }

private fun decodeEntitlementHex(value: String, minBytes: Int, maxBytes: Int): ByteArray {
    require(value.length in (minBytes * 2)..(maxBytes * 2) &&
        value.length % 2 == 0 && lowerHex.matches(value)) { "Invalid stored entitlement encoding." }
    return ByteArray(value.length / 2) { i ->
        value.substring(i * 2, i * 2 + 2).toInt(16).toByte()
    }
}

/** Local envelope v1, not a new authority protocol. Preserve exact signed bytes. */
internal fun encodeStoredOccasionDecision(statement: AuthenticatedOccasionEntitlement): ByteArray =
    listOf("1", statement.keyId, entitlementBytesHex(statement.signedPayload()),
        entitlementBytesHex(statement.signature())).joinToString("\n").encodeToByteArray().also {
        require(it.size in 1..MAX_STORED_OCCASION_DECISION_BYTES) { "Stored entitlement size limit." }
    }

internal fun decodeStoredOccasionDecision(
    expected: PaidOccasionInstallationScope,
    record: ByteArray,
    verifier: EntitlementDecisionSignatureVerifier
): AuthenticatedOccasionEntitlement {
    require(record.size in 1..MAX_STORED_OCCASION_DECISION_BYTES) { "Stored entitlement size limit." }
    val exact = record.copyOf()
    val fields = exact.decodeToString(throwOnInvalidSequence = true).split('\n')
    require(fields.size == 4 && fields[0] == "1" && storedKeyId.matches(fields[1])) {
        "Invalid stored entitlement envelope."
    }
    val statement = AuthenticatedOccasionEntitlement.authenticate(expected, fields[1],
        decodeEntitlementHex(fields[2], 1, 2048), decodeEntitlementHex(fields[3], 8, 80), verifier)
    require(exact.contentEquals(encodeStoredOccasionDecision(statement))) {
        "Noncanonical stored entitlement envelope."
    }
    return statement
}

/**
 * Two independently atomically written app-private, backup-excluded slots
 * for one exact installation scope. Null is absent, never unreadable; I/O
 * failures must surface. Anchor is published and checked before the record.
 * The two slots together are not a hardware monotonic counter. A coordinated
 * rollback of all private state on a compromised device is outside this
 * guarantee. Only one coordinator/process may own each scope.
 */
internal interface OccasionDecisionPersistence {
    fun readAnchor(): ByteArray?
    fun readRecord(): ByteArray?
    fun writeAnchorAtomically(bytes: ByteArray)
    fun writeRecordAtomically(bytes: ByteArray)
}
