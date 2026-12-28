package org.syriacplatform.content.library

import kotlinx.coroutines.CancellationException

/** One explicit online action obtains a new server admission before it reads
 * inventory, reconciles or requests an archive. Never used by cold-start
 * local reads, reader/media, removal, or catalog-only metadata refresh. No
 * local lease cache, auto-retry, recovery key generation or entitlement.
 * Even after admission the server independently enforces expiry and scope. */
internal class ProductionOccasionOnlineAdmission(
    private val expectedFingerprint: String,
    private val currentFingerprint: () -> String?,
    private val hostAllowed: () -> Boolean,
    private val admit: suspend (String) -> Boolean
) {
    init { require(Regex("sha256:[a-f0-9]{64}").matches(expectedFingerprint)) }

    suspend fun allow(): Boolean = try {
        hostAllowed() && currentFingerprint() == expectedFingerprint &&
            admit(expectedFingerprint) &&
            hostAllowed() && currentFingerprint() == expectedFingerprint
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) { false }
}
