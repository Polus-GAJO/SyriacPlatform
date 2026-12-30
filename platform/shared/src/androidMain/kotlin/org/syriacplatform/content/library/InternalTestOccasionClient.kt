package org.syriacplatform.content.library

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** All paths are fixed, test-only, under the same configured HTTPS origin. */
internal enum class InternalTestRoute(val path: String) {
    PURCHASE_CHALLENGE("/internal-test/v1/purchase/challenge"),
    PURCHASE_RECONCILE("/internal-test/v1/purchase/reconcile"),
    CHECKOUT_CHALLENGE("/internal-test/v1/checkout-ready/challenge"),
    CHECKOUT_CHECK("/internal-test/v1/checkout-ready/check"),
    DOWNLOAD_CHALLENGE("/internal-test/v1/download/challenge"),
    DOWNLOAD_GRANT("/internal-test/v1/download/grant")
}
internal fun interface InternalTestEndpoint {
    suspend fun post(route: InternalTestRoute, body: ByteArray): ByteArray?
}

/** The native composition may supply only a pinned enrolment, dedicated
 * receipt verifier and exact production catalog view. A provider purchase
 * object is not proof of ownership. No auto-retry, token retention or
 * SDK acknowledgement. Neither ordinary authority routes nor production
 * signed decisions are accepted here. */
internal class InternalTestOccasionClient(
    private val verifier: InternalTestProofVerifier,
    private val openKey: () -> OccasionInstallationKeySigner?,
    private val identityPinned: () -> Boolean,
    private val currentTarget: suspend () -> RemoteOccasionDownloadTarget?,
    private val endpoint: InternalTestEndpoint,
    private val now: () -> Long = System::currentTimeMillis,
    private val crypto: OccasionInstallationProofCrypto = AndroidOccasionInstallationProofCrypto
) {
    private val fp get() = verifier.fingerprint
    private fun currentIdentity(): Boolean =
        identityPinned() && now() < verifier.leaseExpiresAtMs &&
            openKey()?.let { crypto.publicKeyFingerprint(it.publicKeySpki()) == fp } == true
    fun matchesScope(scope: PaidOccasionInstallationScope): Boolean = try {
        isInternalTestScope(scope) && scope.installationKeyFingerprint == fp && currentIdentity()
    } catch (_: Exception) { false }

    private fun signer(): OccasionInstallationKeySigner {
        require(currentIdentity())
        return requireNotNull(openKey()).also { require(crypto.publicKeyFingerprint(it.publicKeySpki()) == fp) }
    }
    private fun signature(key: OccasionInstallationKeySigner, message: ByteArray): String {
        val sig = key.signInstallationProof(message)
        require(crypto.verify(key.publicKeySpki(), message, sig))
        return entitlementBytesHex(sig)
    }
    private fun nonce(): String = entitlementBytesHex(crypto.newChallenge()).also { require(internalTestNonce(it)) }
    private suspend fun exactCurrent(target: RemoteOccasionDownloadTarget): Boolean =
        isInternalTestTarget(target) && currentTarget() == target && currentIdentity()
    private suspend fun post(route: InternalTestRoute, body: JsonObject): ByteArray =
        requireNotNull(endpoint.post(route, body.toString().encodeToByteArray()))
    private suspend fun challenge(route: InternalTestRoute, body: JsonObject): String =
        parseInternalTestChallenge(post(route, body), now())
    private suspend fun <T> guarded(block: suspend () -> T): T? = try {
        block()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null // do not expose token, server text, proof or capability URL
    }

    /** Fresh native inventory candidate; the server independently queries
     * Google Play and enforces the test marker, exact product and binding. */
    suspend fun reconcile(candidate: GooglePlayOccasionVerificationCandidate,
                          operation: InternalTestPurchaseOperation): InternalTestDecision? = guarded {
        require(isInternalTestScope(candidate.requestedScope) && candidate.requestedScope.installationKeyFingerprint == fp)
        val target = requireNotNull(currentTarget())
        require(exactCurrent(target))
        val key = signer()
        val spkiHex = entitlementBytesHex(key.publicKeySpki())
        val token = candidate.token.forAuthorityTransport()
        require(internalTestToken(token))
        val hash = internalTestSha(token.encodeToByteArray())
        val requestNonce = nonce()
        val c = challenge(InternalTestRoute.PURCHASE_CHALLENGE, buildJsonObject {
            put("publicKeySpki", spkiHex)
            put("operation", operation.name); put("requestNonce", requestNonce); put("tokenHash", hash)
            put("signature", signature(key, internalTestPurchaseInput(fp, operation, requestNonce, hash)))
        })
        require(exactCurrent(target))
        val raw = post(InternalTestRoute.PURCHASE_RECONCILE, buildJsonObject {
            put("publicKeySpki", spkiHex)
            put("operation", operation.name); put("requestNonce", requestNonce); put("token", token); put("challenge", c)
            put("signature", signature(key, internalTestPurchaseInput(fp, operation, requestNonce, hash, c)))
        })
        require(exactCurrent(target))
        val response = internalTestJson(raw)
        require(response.keys == setOf("status", "testDecision"))
        // Pending, refusal, no new decision and uncertainty leave prior local
        // rights intact; only a verified signed positive or negative advances.
        val status = InternalTestVerdict.valueOf(response.testString("status"))
        verifier.decision(response.testObject("testDecision"), requestNonce, now()).also { require(it.verdict == status) }
    }

    private suspend fun delivery(operation: InternalTestDeliveryOperation, target: RemoteOccasionDownloadTarget,
                                 token: String?, consume: suspend (JsonObject, String) -> Unit) {
        require(exactCurrent(target))
        require((operation == InternalTestDeliveryOperation.DOWNLOAD) == (token != null))
        if (token != null) require(internalTestToken(token))
        val key = signer()
        val spkiHex = entitlementBytesHex(key.publicKeySpki())
        val hash = token?.let { internalTestSha(it.encodeToByteArray()) } ?: "0".repeat(64)
        val requestNonce = nonce()
        val ready = operation == InternalTestDeliveryOperation.CHECKOUT_READY
        val c = challenge(if (ready) InternalTestRoute.CHECKOUT_CHALLENGE else InternalTestRoute.DOWNLOAD_CHALLENGE,
            buildJsonObject {
                put("publicKeySpki", spkiHex); put("target", paidDownloadTargetJson(target)); put("requestNonce", requestNonce)
                if (!ready) put("tokenHash", hash)
                put("signature", signature(key, internalTestDeliveryInput(fp, operation, target, requestNonce, hash)))
            })
        require(exactCurrent(target))
        val raw = post(if (ready) InternalTestRoute.CHECKOUT_CHECK else InternalTestRoute.DOWNLOAD_GRANT, buildJsonObject {
            put("publicKeySpki", spkiHex); put("target", paidDownloadTargetJson(target)); put("requestNonce", requestNonce)
            put("challenge", c)
            if (token != null) put("token", token)
            put("signature", signature(key, internalTestDeliveryInput(fp, operation, target, requestNonce, hash, c)))
        })
        require(exactCurrent(target))
        consume(internalTestJson(raw), requestNonce)
    }

    /** Signed server readiness is advisory, immediately preceding the
     * explicit foreground Play launch. Native inventory and exact fresh
     * price still must be independently checked by the checkout owner. */
    suspend fun checkoutReadyUntil(target: RemoteOccasionDownloadTarget): Long? = guarded {
        var expiry: Long? = null
        delivery(InternalTestDeliveryOperation.CHECKOUT_READY, target, null) { response, nonce ->
            expiry = verifier.readiness(response, target, nonce, now())
        }
        requireNotNull(expiry).also { require(now() < it) }
    }

    /** Obtain a fresh grant for a verified cached test statement. Do not
     * persist the URL or surface it to the reader/management screen. */
    suspend fun download(selection: RemoteOccasionArchiveSelection, candidate: GooglePlayOccasionVerificationCandidate,
                         accepted: InternalTestDecision): InternalTestVerifiedGrant? = guarded {
        require(selection.accessType == OccasionAccessType.PAID && selection.artifact.downloadSizeBytes == 76_775_490L &&
            selection.artifact.archiveSha256 == INTERNAL_TEST_ARCHIVE_SHA &&
            isInternalTestScope(candidate.requestedScope) && candidate.requestedScope.installationKeyFingerprint == fp)
        val decision = verifier.decision(accepted.proof, accepted.requestNonce, now())
        require(decision.verdict == InternalTestVerdict.TEST_OWNED)
        var result: InternalTestVerifiedGrant? = null
        delivery(InternalTestDeliveryOperation.DOWNLOAD, selection.target, candidate.token.forAuthorityTransport()) { response, nonce ->
            result = verifier.download(response, selection.target, nonce, decision, now())
        }
        requireNotNull(result)
    }
}
