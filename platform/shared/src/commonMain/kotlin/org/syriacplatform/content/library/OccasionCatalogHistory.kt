package org.syriacplatform.content.library

/** Exact publisher envelope. No mutable bytes escape; not authenticated until
 * replay through the pinned verifier and catalog successor checks. */
internal class OccasionCatalogEnvelope(
    val keyId: String, payload: ByteArray, signature: ByteArray
) {
    private val exactPayload = payload.copyOf()
    private val exactSignature = signature.copyOf()
    init {
        require(Regex("[A-Za-z0-9_-]{1,64}").matches(keyId))
        require(exactPayload.size in 1..2 * 1024 * 1024 && exactSignature.size in 8..80)
    }
    fun payload() = exactPayload.copyOf()
    fun signature() = exactSignature.copyOf()
    fun authenticate(channel: DistributionChannel, verifier: CatalogSignatureVerifier) =
        AuthenticatedRemoteCatalog.authenticate(channel, keyId, exactPayload, exactSignature, verifier)
}

internal const val MAX_OCCASION_CATALOG_HISTORY = 64
internal const val MAX_OCCASION_HISTORY_BYTES = 32 * 1024 * 1024

/**
 * Full contiguous signed replay, including omitted/withdrawn entries; never reconstruct
 * history from untrusted registry metadata or only the last catalog.
 * A trusted minimum first sequence and separately configured minimum current
 * sequence prevent older initial catalogs from being accepted. Storage is
 * bounded; at capacity stop rather than silently dropping identity history.
 */
internal class OccasionCatalogHistory(
    private val channel: DistributionChannel,
    private val verifier: CatalogSignatureVerifier,
    private val initialSequence: Long,
    private val minimumCurrentSequence: Long
) {
    init { require(initialSequence > 0 && minimumCurrentSequence >= initialSequence) }

    fun authenticate(envelopes: List<OccasionCatalogEnvelope>): List<AuthenticatedRemoteCatalog> {
        require(envelopes.size in 1..MAX_OCCASION_CATALOG_HISTORY)
        val session = AuthenticatedCatalogSession(channel)
        var previous = 0L
        var bytes = 8L
        val verified = envelopes.map { envelope ->
            bytes += envelope.payload().size + envelope.signature().size + envelope.keyId.length + 12
            require(bytes <= MAX_OCCASION_HISTORY_BYTES)
            val candidate = envelope.authenticate(channel, verifier)
            val sequence = candidate.catalog().catalogSequence
            require(if (previous == 0L) sequence == initialSequence else previous < Long.MAX_VALUE && sequence == previous + 1) {
                "Catalog history sequence invalid."
            }
            session.accept(candidate)
            previous = sequence
            candidate
        }
        require(previous >= minimumCurrentSequence) { "Catalog history below trusted floor." }
        return verified
    }

    /** A complete update must preserve every previously recorded exact envelope,
     * including its signature. Verify the whole candidate before any durable
     * write or reader/rights mutation. A refused update leaves the old history.
     */
    fun authenticateExtension(existing: List<OccasionCatalogEnvelope>,
                              proposed: List<OccasionCatalogEnvelope>): List<AuthenticatedRemoteCatalog> {
        require(proposed.size >= existing.size && existing.indices.all { i ->
            val old = existing[i]
            val next = proposed[i]
            old.keyId == next.keyId && old.payload().contentEquals(next.payload()) &&
                old.signature().contentEquals(next.signature())
        }) { "Catalog history prefix changed." }
        return authenticate(proposed)
    }

    /** Never overwrite a prior envelope or append a different same-sequence payload. */
    fun append(existing: List<OccasionCatalogEnvelope>, next: OccasionCatalogEnvelope): List<OccasionCatalogEnvelope> {
        if (existing.isEmpty()) return listOf(next).also { authenticate(it) }
        val verified = authenticate(existing)
        val candidate = next.authenticate(channel, verifier)
        val last = verified.last()
        if (candidate.catalog().catalogSequence == last.catalog().catalogSequence) {
            require(candidate.samePayload(last))
            return existing.toList()
        }
        return (existing + next).also { authenticate(it) }
    }
}
