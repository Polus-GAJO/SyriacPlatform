package org.syriacplatform.content.library

import kotlinx.serialization.json.Json

private const val MAX_CATALOG_BYTES = 2 * 1024 * 1024
private const val MAX_CATALOG_ENTRIES = 2048
private const val MAX_HISTORY_ENTRIES = 10_000
private const val MAX_JSON_DEPTH = 32
private const val MAX_JSON_NODES = 200_000
private val catalogKeyIdPattern = Regex("[A-Za-z0-9_-]{1,64}")

/** Platform adapter using publisher pins, never keys supplied by the envelope. */
internal interface CatalogSignatureVerifier {
    fun verify(keyId: String, signedBytes: ByteArray, signature: ByteArray): Boolean
}

/**
 * Wire signing input v1: domain line, expected channel line, key ID line,
 * then the exact UTF-8 JSON bytes. No reserialization or normalization.
 * Signature format: ECDSA P-256 with SHA-256, ASN.1 DER.
 */
internal fun remoteCatalogSigningInput(
    channel: DistributionChannel,
    keyId: String,
    payload: ByteArray
): ByteArray {
    require(catalogKeyIdPattern.matches(keyId)) { "Invalid catalog key ID." }
    require(payload.size in 1..MAX_CATALOG_BYTES) { "Catalog payload size limit." }
    return ("SyriacPlatform/Occasions/RemoteCatalog/v1\n" + channel.name + "\n" + keyId + "\n")
        .encodeToByteArray() + payload
}

/** A verified publisher payload, not a purchase, download authorization, or freshness proof. */
internal class AuthenticatedRemoteCatalog private constructor(
    private val decoded: RemoteOccasionCatalog,
    private val payload: ByteArray
) {
    fun catalog(): RemoteOccasionCatalog = decoded.copy(entries = decoded.entries.toList())

    internal fun samePayload(other: AuthenticatedRemoteCatalog): Boolean =
        payload.contentEquals(other.payload)

    companion object {
        fun authenticate(
            expectedChannel: DistributionChannel,
            keyId: String,
            payload: ByteArray,
            signature: ByteArray,
            verifier: CatalogSignatureVerifier
        ): AuthenticatedRemoteCatalog {
            require(payload.size in 1..MAX_CATALOG_BYTES) { "Catalog payload size limit." }
            require(signature.size in 8..80) { "Invalid catalog signature size." }
            val exactPayload = payload.copyOf()
            require(verifier.verify(keyId, remoteCatalogSigningInput(expectedChannel, keyId, exactPayload),
                signature.copyOf())) { "Catalog signature verification failed." }
            val json = exactPayload.decodeToString(throwOnInvalidSequence = true)
            // Duplicate names can be silently collapsed by JSON decoders. Reject
            // them (including escaped aliases) and enforce bounded nesting first.
            StrictCatalogJson(json).validate()
            val catalog = decodeRemoteOccasionCatalog(json)
            require(catalog.channel == expectedChannel) { "Wrong signed catalog channel." }
            require(catalog.entries.size <= MAX_CATALOG_ENTRIES) { "Catalog entry limit exceeded." }
            return AuthenticatedRemoteCatalog(catalog, exactPayload)
        }
    }
}

/**
 * Isolated, single-owner in-memory acceptance gate for authenticated fixtures.
 * Remember latest identities and seen artifact bindings even through omissions.
 * Validate ALL entries before changing state. Persistence, recovery, trusted
 * fresh-install floor, key rotation and concurrent runtime ownership are later
 * gates; a newly constructed session alone cannot defeat historical replay.
 */
internal class AuthenticatedCatalogSession(private val expectedChannel: DistributionChannel) {
    private var latest: AuthenticatedRemoteCatalog? = null
    private var byOccasion = emptyMap<Long, RemoteOccasionEntry>()
    private var byContent = emptyMap<Pair<Long, String>, RemoteOccasionEntry>()
    private var byArchive = emptyMap<Pair<Long, String>, RemoteOccasionEntry>()

    fun current(): RemoteOccasionCatalog? = latest?.catalog()

    /**
     * Resolve an exact previously authenticated content revision to its latest
     * retained stable identity. Omission/withdrawal does not turn a paid
     * revision into free content. Unknown revisions are never inferred from
     * the registry. Cold-start callers must restore authenticated history.
     */
    fun retainedIdentity(revision: OccasionPackageRevision): RemoteOccasionEntry? {
        val historical = byContent[revision.occasionId to revision.contentVersion] ?: return null
        if (historical.revision != revision) return null
        return byOccasion[revision.occasionId]?.takeIf {
            it.revision.sameIdentity(revision)
        }
    }

    fun accept(candidate: AuthenticatedRemoteCatalog): RemoteOccasionCatalog {
        val next = candidate.catalog()
        require(next.channel == expectedChannel) { "Wrong catalog session channel." }
        latest?.let { previous ->
            val last = previous.catalog()
            requireRemoteCatalogSuccessor(last, next)
            if (last.catalogSequence == next.catalogSequence) {
                require(previous.samePayload(candidate)) { "Same sequence has different signed bytes." }
                return last
            }
        }

        val previousPackage = byOccasion.values.associateBy { it.revision.packageId }
        val previousEntitlement = byOccasion.values.associateBy { it.entitlementId }
        val previousAndroid = byOccasion.values.mapNotNull { e -> e.androidProductId?.let { it to e } }.toMap()
        val previousIos = byOccasion.values.mapNotNull { e -> e.iosProductId?.let { it to e } }.toMap()
        val nextOccasion = byOccasion.toMutableMap()
        val nextContent = byContent.toMutableMap()
        val nextArchive = byArchive.toMutableMap()
        for (entry in next.entries) {
            val id = entry.revision.occasionId
            val linked = listOfNotNull(byOccasion[id], previousPackage[entry.revision.packageId],
                previousEntitlement[entry.entitlementId],
                entry.androidProductId?.let { previousAndroid[it] },
                entry.iosProductId?.let { previousIos[it] })
            linked.forEach { requireRemoteOccasionEntrySuccessor(it, entry) }
            val contentKey = id to entry.revision.contentVersion
            val archiveKey = id to entry.artifact.archiveSha256
            listOfNotNull(byContent[contentKey], byArchive[archiveKey]).forEach { old ->
                require(old.revision == entry.revision && old.artifact == entry.artifact &&
                    old.compatibility == entry.compatibility) {
                    "Previously verified content/archive cannot identify different bytes."
                }
            }
            nextOccasion[id] = entry
            nextContent[contentKey] = entry
            nextArchive[archiveKey] = entry
            require(nextOccasion.size <= MAX_HISTORY_ENTRIES &&
                nextContent.size <= MAX_HISTORY_ENTRIES && nextArchive.size <= MAX_HISTORY_ENTRIES) {
                "Catalog history capacity exceeded."
            }
        }
        byOccasion = nextOccasion
        byContent = nextContent
        byArchive = nextArchive
        latest = candidate
        return next
    }
}

/** Bounded syntax/duplicate-name preflight; typed decoding remains in the existing catalog decoder. */
internal class StrictCatalogJson(private val source: String) {
    private var index = 0
    private var nodes = 0

    fun validate() {
        whitespace()
        require(peek() == '{') { "Catalog must be a JSON object." }
        value(0)
        whitespace()
        require(index == source.length) { "Unexpected trailing JSON data." }
    }

    private fun value(depth: Int) {
        require(depth <= MAX_JSON_DEPTH && ++nodes <= MAX_JSON_NODES) { "Catalog JSON limit." }
        whitespace()
        when (peek()) {
            '{' -> {
                expect('{')
                val keys = mutableSetOf<String>()
                if (consume('}')) return
                do {
                    whitespace()
                    require(keys.add(string())) { "Duplicate JSON object member." }
                    expect(':')
                    value(depth + 1)
                } while (consume(','))
                expect('}')
            }
            '[' -> {
                expect('[')
                if (consume(']')) return
                do { value(depth + 1) } while (consume(','))
                expect(']')
            }
            '"' -> { string() }
            't' -> literal("true")
            'f' -> literal("false")
            'n' -> literal("null")
            '-', in '0'..'9' -> number()
            else -> throw IllegalArgumentException("Invalid catalog JSON value.")
        }
    }

    private fun string(): String {
        val start = index
        require(peek() == '"') { "Expected JSON string." }
        index++
        while (index < source.length) {
            val ch = source[index++]
            when {
                ch == '"' -> {
                    val decoded = Json.decodeFromString<String>(source.substring(start, index))
                    var i = 0
                    while (i < decoded.length) {
                        val code = decoded[i++].code
                        if (code in 0xD800..0xDBFF) {
                            require(i < decoded.length && decoded[i++].code in 0xDC00..0xDFFF) {
                                "Unpaired JSON surrogate."
                            }
                        } else require(code !in 0xDC00..0xDFFF) { "Unpaired JSON surrogate." }
                    }
                    return decoded
                }
                ch == '\\' -> {
                    require(index < source.length) { "Truncated JSON escape." }
                    val escaped = source[index++]
                    if (escaped == 'u') {
                        repeat(4) {
                            val digit = peek()
                            require(digit in '0'..'9' || digit in 'a'..'f' || digit in 'A'..'F') {
                                "Invalid JSON Unicode escape."
                            }
                            index++
                        }
                    } else require(escaped in "\"\\/bfnrt") { "Invalid JSON escape." }
                }
                else -> require(ch.code >= 32) { "Unescaped JSON control character." }
            }
        }
        throw IllegalArgumentException("Unterminated JSON string.")
    }

    private fun number() {
        if (peek() == '-') index++
        require(peek() in '0'..'9') { "Invalid JSON number." }
        if (peek() == '0') index++ else digits()
        if (peek() == '.') { index++; digits() }
        if (peek() == 'e' || peek() == 'E') {
            index++
            if (peek() == '+' || peek() == '-') index++
            digits()
        }
    }

    private fun digits() {
        val start = index
        while (peek() in '0'..'9') index++
        require(index > start) { "Missing JSON number digits." }
    }

    private fun literal(word: String) {
        require(source.startsWith(word, index)) { "Invalid JSON literal." }
        index += word.length
    }

    private fun whitespace() {
        while (peek() in " \t\r\n") index++
    }

    private fun peek(): Char = source.getOrElse(index) { '\u0000' }

    private fun consume(ch: Char): Boolean {
        whitespace()
        if (peek() != ch) return false
        index++
        return true
    }

    private fun expect(ch: Char) {
        require(consume(ch)) { "Invalid catalog JSON structure." }
    }
}
