package org.syriacplatform.content.library

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal enum class StoredOccasionRightStatus { UNKNOWN, REVALIDATION_REQUIRED, OWNED, SUSPENDED }

internal data class StoredOccasionReadEvaluation(
    val status: StoredOccasionRightStatus,
    val canReadInstalled: Boolean = false
)

/**
 * Isolated single-owner lifecycle of one logical non-consumable right.
 * Trusted configuration supplies scope, pins, crypto and a local KEY OPENER
 * (never create a replacement key here). All public operations serialized;
 * caller runs on a background dispatcher for blocking platform storage/key IO.
 * No runtime integration or paid download authorization.
 */
internal class OccasionEntitlementCoordinator(
    private val expected: PaidOccasionInstallationScope,
    private val persistence: OccasionDecisionPersistence,
    private val verifier: EntitlementDecisionSignatureVerifier,
    private val openExistingKey: () -> OccasionInstallationKeySigner?,
    private val crypto: OccasionInstallationProofCrypto,
    ordering: OccasionDecisionOrdering
) {
    /** Trusted routing adapters must match the entire scope, not just an Occasion ID. */
    val scope: PaidOccasionInstallationScope get() = expected
    private val fence = (ordering as? OccasionDecisionOrdering.Independent)?.fence
    private val mutex = Mutex()
    private class Outstanding(val nonce: String, val gate: OccasionEntitlementRequest)
    private var outstanding: Outstanding? = null

    // In-process remembered floor includes authenticated contradictory verdicts
    // at equal sequence. It is never lowered, even on failed writes or rereads.
    private var highestSequence = 0L
    private var verdictsAtHighest = emptySet<PaidEntitlementCheck>()
    private var revalidationRequired = false

    private data class Slot(val bytes: ByteArray?, val authentic: AuthenticatedOccasionEntitlement?)
    private data class Slots(val anchor: Slot, val record: Slot, val independentFloor: OccasionDecisionFloor?)

    private fun remember(decision: ScopedPaidOccasionDecision) {
        if (decision.decisionSequence > highestSequence) {
            highestSequence = decision.decisionSequence
            verdictsAtHighest = setOf(decision.check)
        } else if (decision.decisionSequence == highestSequence) {
            verdictsAtHighest = verdictsAtHighest + decision.check
        }
    }

    private fun respectsFloor(decision: ScopedPaidOccasionDecision): Boolean =
        decision.decisionSequence > highestSequence ||
            (decision.decisionSequence == highestSequence && verdictsAtHighest == setOf(decision.check))

    private fun decodeSlot(bytes: ByteArray?): Slot {
        val exact = bytes?.copyOf() ?: return Slot(null, null)
        val authentic = try {
            decodeStoredOccasionDecision(expected, exact, verifier)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            // Signed malformed/corrupt data is never treated as absent or
            // silently reset. Revalidate online; retain all valid floors.
            null
        }
        authentic?.let { remember(it.decision) }
        return Slot(exact, authentic)
    }

    private fun readIndependentFloor(): OccasionDecisionFloor? {
        val current = fence?.readFloor() ?: return null
        require(current.scope == expected) { "Independent entitlement floor scope mismatch." }
        // Snapshot the set rather than trust a mutable adapter-owned instance.
        val exact = current.copy(verdicts = current.verdicts.toSet())
        for (verdict in exact.verdicts) {
            remember(ScopedPaidOccasionDecision(expected, exact.sequence, verdict))
        }
        return exact
    }

    private fun readSlots(): Slots {
        // Read independent protection before either file. Retain every valid
        // observed floor even if a subsequent file read fails.
        val floor = readIndependentFloor()
        val anchor = decodeSlot(persistence.readAnchor())
        return Slots(anchor, decodeSlot(persistence.readRecord()), floor)
    }

    private fun coherent(slots: Slots): AuthenticatedOccasionEntitlement? {
        val anchor = slots.anchor.authentic ?: return null
        if (slots.record.authentic == null || slots.anchor.bytes == null || slots.record.bytes == null ||
            !slots.anchor.bytes.contentEquals(slots.record.bytes) || !respectsFloor(anchor.decision) ||
            (fence != null && slots.independentFloor?.matches(anchor.decision) != true)) return null
        return anchor
    }

    /** Start only when a trusted caller is about to contact the authority. */
    suspend fun beginOnlineVerification(): String = mutex.withLock {
        outstanding?.gate?.cancel()
        outstanding = null
        val challenge = crypto.newChallenge().copyOf()
        require(challenge.size == 32) { "Invalid online verification nonce." }
        val nonce = entitlementBytesHex(challenge)
        outstanding = Outstanding(nonce, OccasionEntitlementRequest(expected, nonce))
        nonce
    }

    /** A network failure/pending result is not a new decision or a revocation. */
    suspend fun cancelOnlineVerification(nonce: String): Unit = mutex.withLock {
        val pending = outstanding
        if (pending?.nonce == nonce) {
            pending.gate.cancel()
            outstanding = null
        }
    }

    /**
     * Only an authenticated response to this coordinator's outstanding request
     * can establish or repair storage. Re-read BOTH signed slots before commit;
     * every valid observed sequence is a floor. Positive decisions also require
     * the actual local key. Confirmed denial is persisted without positive proof.
     *
     * Independent mode publishes its protected floor first, then the
     * anchor and record. Diagnostic legacy mode starts with the anchor.
     * A failure after floor publication blocks stale pairs. A failure after
     * anchor publication creates a
     * mismatch, never a readable stale record. Retry using a fresh online reply
     * at the same verdict/sequence or newer. A failed initial protected write
     * (or legacy first file write) with no durable
     * change cannot guarantee denial after the entire process dies; in-process
     * reads remain blocked, and connected revalidation is required.
     */
    suspend fun acceptOnlineDecision(nonce: String, keyId: String, payload: ByteArray, signature: ByteArray) =
        mutex.withLock {
            val pending = requireNotNull(outstanding) { "No outstanding entitlement verification." }
            require(pending.nonce == nonce) { "Wrong outstanding entitlement request." }
            outstanding = null
            // Authenticate and consume the nonce before considering persistence.
            // The coordinator, not the caller, checks the durable/in-process floor.
            val candidate = pending.gate.accept(keyId, payload, signature, verifier, null)
            val slots = try {
                readSlots()
            } catch (cancel: CancellationException) {
                revalidationRequired = true
                remember(candidate.decision)
                throw cancel
            } catch (error: Exception) {
                revalidationRequired = true
                remember(candidate.decision)
                throw error
            }
            if (coherent(slots) == null && (slots.anchor.bytes != null || slots.record.bytes != null ||
                    highestSequence > 0)) revalidationRequired = true
            require(respectsFloor(candidate.decision)) { "Stored entitlement rollback or verdict conflict." }
            // Once a current authoritative response is observed, do not keep
            // serving any old cached license if proof/commit is interrupted.
            remember(candidate.decision)
            revalidationRequired = true
            if (candidate.decision.check == PaidEntitlementCheck.CONFIRMED_OWNED) {
                val proof = VerifiedOccasionInstallationProof.verify(expected, candidate, openExistingKey(), crypto)
                require(proof.matches(candidate)) { "Installation proof mismatch." }
            }
            val encoded = encodeStoredOccasionDecision(candidate)
            currentCoroutineContext().ensureActive()
            withContext(NonCancellable) {
                if (fence != null) {
                    // Publish and verify the independent sequence/verdict BEFORE
                    // either file. Even a first-slot failure now leaves a floor.
                    if (slots.independentFloor?.matches(candidate.decision) != true) {
                        fence.publish(candidate)
                    }
                    check(readIndependentFloor()?.matches(candidate.decision) == true) {
                        "Independent entitlement floor publication not confirmed."
                    }
                }
                persistence.writeAnchorAtomically(encoded.copyOf())
                check(persistence.readAnchor()?.contentEquals(encoded) == true) {
                    "Entitlement anchor publication not confirmed."
                }
                persistence.writeRecordAtomically(encoded.copyOf())
                fun verifyCurrent() {
                    val committed = readSlots()
                    check(coherent(committed)?.decision == candidate.decision &&
                        committed.anchor.bytes?.contentEquals(encoded) == true &&
                        committed.record.bytes?.contentEquals(encoded) == true) {
                        "Entitlement record publication not confirmed."
                    }
                }
                verifyCurrent()
                // Only a freshly authenticated, durably confirmed decision can
                // retire superseded markers. Never run cleanup on offline read.
                if (fence is OccasionRetiringDecisionFence) {
                    try {
                        fence.retireSuperseded(candidate, ::verifyCurrent)
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (_: Exception) {
                        // Optional cleanup stopped. Keep the accepted decision
                        // only if its exact signed pair and frontier still agree.
                    }
                    verifyCurrent()
                }
                revalidationRequired = false
            }
        }

    /**
     * Read only already installed independently validated content. No clock
     * expiry for a valid non-consumable. Never cache a license or trust a
     * previous proof: re-read both slots, authenticate both, and open the
     * existing key for a fresh proof on each evaluation.
     */
    suspend fun evaluateInstalled(installedRevision: OccasionPackageRevision): StoredOccasionReadEvaluation =
        mutex.withLock {
            try {
                val slots = readSlots()
                val current = coherent(slots)
                if (current == null) {
                    if (slots.anchor.bytes == null && slots.record.bytes == null &&
                        highestSequence == 0L && !revalidationRequired) {
                        return@withLock StoredOccasionReadEvaluation(StoredOccasionRightStatus.UNKNOWN)
                    }
                    revalidationRequired = true
                    return@withLock StoredOccasionReadEvaluation(StoredOccasionRightStatus.REVALIDATION_REQUIRED)
                }
                if (revalidationRequired) {
                    return@withLock StoredOccasionReadEvaluation(StoredOccasionRightStatus.REVALIDATION_REQUIRED)
                }
                if (current.decision.check == PaidEntitlementCheck.CONFIRMED_DENIED) {
                    return@withLock StoredOccasionReadEvaluation(StoredOccasionRightStatus.SUSPENDED)
                }
                val proof = VerifiedOccasionInstallationProof.verify(expected, current, openExistingKey(), crypto)
                require(proof.matches(current)) { "Installation proof mismatch." }
                // Only this isolated coherent-record + fresh-key-proof path
                // projects B.1 evidence. It grants neither installation nor
                // download; no app runtime currently calls this coordinator.
                val evidence = ScopedPaidOccasionLicenseEvidence(expected, current.decision.decisionSequence)
                StoredOccasionReadEvaluation(StoredOccasionRightStatus.OWNED,
                    canReadScopedInstalledPaidOccasion(expected, installedRevision, current.decision, evidence))
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                revalidationRequired = true
                StoredOccasionReadEvaluation(StoredOccasionRightStatus.REVALIDATION_REQUIRED)
            }
        }
}
