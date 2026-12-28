package org.syriacplatform.content.library

import java.security.MessageDigest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** The backed-up CONTENT publisher only. No authority key, endpoint,
 * enrollment or production runtime activation here.
 * Accept exact envelopes, never public keys supplied by the caller/network.
 */
internal object AndroidProductionOccasionCatalog {
    internal const val KEY_ID = "occasion-production-publisher-v1"
    internal const val SPKI_SHA256 = "sha256:65a269838b6e7f301fe95284387d9386a564678911382325369746bf51338dbc"
    private const val SPKI_HEX = "3059301306072a8648ce3d020106082a8648ce3d0301070342000461711dd3efe9e3f5dee82f354675100eeaa1b522271a0285d073bf59f212d49a0c7c95469150c8456bfa7cdb9030324576f7909b8357b3aad694426e5e89cfea"
    private val verifier by lazy {
        val pin = hex(SPKI_HEX, 91, 91)
        require("sha256:" + entitlementBytesHex(MessageDigest.getInstance("SHA-256").digest(pin)) == SPKI_SHA256)
        AndroidCatalogSignatureVerifier(mapOf(KEY_ID to pin))
    }

    private fun hex(value: String, min: Int, max: Int): ByteArray {
        require(value.length in min * 2..max * 2 && value.length % 2 == 0 &&
            value.all { it in '0'..'9' || it in 'a'..'f' })
        return ByteArray(value.length / 2) { ((value[it * 2].digitToInt(16) shl 4) or value[it * 2 + 1].digitToInt(16)).toByte() }
    }

    /** Local envelope format emitted by the offline signing tool.
     * The compact exact form rejects duplicate/unknown outer keys. */
    internal fun decodeEnvelope(bytes: ByteArray): OccasionCatalogEnvelope {
        require(bytes.size in 1..(4 * 1024 * 1024 + 512))
        val raw = bytes.decodeToString(throwOnInvalidSequence = true)
        val value = Json.parseToJsonElement(raw) as? JsonObject ?: error("Invalid envelope.")
        require(value.keys == setOf("keyId", "payloadHex", "signatureHex"))
        fun field(name: String): String {
            val p = value[name] as? JsonPrimitive ?: error("Invalid envelope field.")
            require(p.isString)
            return p.content
        }
        val id = field("keyId")
        val payload = field("payloadHex")
        val signature = field("signatureHex")
        require(id == KEY_ID)
        val exact = """{"keyId":"$id","payloadHex":"$payload","signatureHex":"$signature"}"""
        require(raw == exact || raw == exact + "\n")
        return OccasionCatalogEnvelope(id, hex(payload, 1, 2 * 1024 * 1024), hex(signature, 8, 80))
    }

    internal fun history(minimumCurrentSequence: Long): OccasionCatalogHistory =
        OccasionCatalogHistory(DistributionChannel.PRODUCTION, verifier, 1L, minimumCurrentSequence)

    /** The minimum sequence must come from trusted release/owner policy, not
     * from the envelopes. This prepares authenticated content metadata only. */
    internal fun authenticateExtension(
        existing: List<OccasionCatalogEnvelope>,
        proposed: List<OccasionCatalogEnvelope>,
        minimumCurrentSequence: Long
    ): List<AuthenticatedRemoteCatalog> =
        OccasionCatalogHistory(DistributionChannel.PRODUCTION, verifier, 1L, minimumCurrentSequence)
            .authenticateExtension(existing, proposed)

    internal fun authenticate(
        envelopes: List<OccasionCatalogEnvelope>,
        minimumCurrentSequence: Long
    ): List<AuthenticatedRemoteCatalog> =
        OccasionCatalogHistory(DistributionChannel.PRODUCTION, verifier, 1L, minimumCurrentSequence)
            .authenticate(envelopes)
}
