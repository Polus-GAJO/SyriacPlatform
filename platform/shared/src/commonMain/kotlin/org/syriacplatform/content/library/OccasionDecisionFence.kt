package org.syriacplatform.content.library

/**
 * Independent device-protected decision floor, not another file restored
 * with the two signed entitlement slots. A floor is NOT ownership evidence.
 * Multiple authentic verdicts at the same sequence block both until a
 * higher authoritative decision. No content, expiry or store token here.
 */
internal data class OccasionDecisionFloor(
    val scope: PaidOccasionInstallationScope,
    val sequence: Long,
    val verdicts: Set<PaidEntitlementCheck>
) {
    init {
        require(sequence > 0)
        require(verdicts.isNotEmpty() && verdicts.all {
            it == PaidEntitlementCheck.CONFIRMED_OWNED || it == PaidEntitlementCheck.CONFIRMED_DENIED
        })
    }

    fun matches(decision: ScopedPaidOccasionDecision): Boolean =
        scope == decision.scope && sequence == decision.decisionSequence &&
            verdicts == setOf(decision.check)

    fun permits(decision: ScopedPaidOccasionDecision): Boolean =
        scope == decision.scope && (decision.decisionSequence > sequence || matches(decision))
}

/**
 * Trusted platform port. No implementation against AndroidKeyStore or
 * Keychain yet. Must remain independent of restored app-private files.
 * Return null ONLY when no checkpoint exists, never on an I/O/permission/
 * enumeration/format error. Never lower or contradict the observed floor;
 * publication must be durable and read back before returning. The caller
 * supplies only the exact, freshly authenticated server statement, not an
 * unsigned ownership flag. A same-verdict/sequence recheck is idempotent.
 * No implicit re-enrollment, rollback, key deletion or software fallback.
 *
 * One serialized owner per scope; no cross-process guarantee. If storage is
 * unavailable before the first durable change, a revoked right cannot be
 * guaranteed to remain blocked across process loss. A missing fence cannot
 * authorize offline access even if both old signed slots match.
 */
internal interface OccasionDecisionFence {
    fun readFloor(): OccasionDecisionFloor?
    fun publish(statement: AuthenticatedOccasionEntitlement)
}

/**
 * Optional, explicitly opted-in retirement capability. Only the serialized
 * coordinator invokes it after fresh authenticated publication of both slots
 * and the independent floor. The platform must restrict deletion to exact,
 * verified superseded markers in its authorized scope; never the frontier,
 * installation identity, or unrelated keys. Recheck the supplied invariant
 * before each deletion and re-open/verify the frontier after each deletion.
 * A failed optional retirement is not a new entitlement decision.
 */
internal interface OccasionRetiringDecisionFence : OccasionDecisionFence {
    fun retireSuperseded(statement: AuthenticatedOccasionEntitlement, verifyCurrent: () -> Unit)
}

/** Explicit modes: the accepted old diagnostic baseline is never the
 * protected path. Real paid runtime must use Independent when integrated. */
internal sealed interface OccasionDecisionOrdering {
    data object LegacyDiagnosticOnly : OccasionDecisionOrdering
    data class Independent(val fence: OccasionDecisionFence) : OccasionDecisionOrdering
}
