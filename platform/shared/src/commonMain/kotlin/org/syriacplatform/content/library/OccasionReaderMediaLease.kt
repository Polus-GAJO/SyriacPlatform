package org.syriacplatform.content.library

import kotlinx.coroutines.flow.MutableStateFlow
import org.syriacplatform.audio.contracts.MediaResourceResolver
import org.syriacplatform.audio.models.MediaResource
import org.syriacplatform.common.result.Result
import org.syriacplatform.common.types.ErrorCode
import org.syriacplatform.common.types.PlatformError
import org.syriacplatform.content.models.MediaAsset

/**
 * A one-reader lifetime fence for synchronous native media resolution.
 * Retirement is permanent; an old callback cannot obtain a new URI after
 * withdrawal. It does not revoke a URI already delivered to a player.
 * The UI owner must therefore stop and release that player before mutations.
 * This is a presentation lifetime guard, NOT an entitlement or download grant.
 */
class OccasionReaderMediaLease(
    private val delegate: MediaResourceResolver
) : MediaResourceResolver {
    private val active = MutableStateFlow(true)
    val isActive: Boolean get() = active.value

    fun retire() { active.value = false }

    override fun resolve(mediaAsset: MediaAsset): Result<MediaResource> {
        if (!isActive) return retired()
        val result = delegate.resolve(mediaAsset)
        return if (isActive) result else retired()
    }

    private fun retired(): Result.Failure = Result.Failure(PlatformError(
        ErrorCode.RESOURCE_UNAVAILABLE, "Occasion reader is no longer active."
    ))
}

/**
 * Native-media bridge shared by installed commerce readers. The retained
 * runtime owner serializes open/retire with catalog, registry and entitlement
 * mutations. Every mutation must retire this lease BEFORE altering state;
 * the UI must additionally release any player that already has a URI.
 * Isolated paid media additionally rechecks the live local test receipt
 * before and after resolving each new URI, including expiry without an
 * owner mutation. No network call or new entitlement is created.
 */
internal class InstalledOccasionReaderMedia(
    private val library: LocalOccasionLibrary,
    private val registry: InstalledOccasionRegistry,
    private val rights: RemoteOccasionLibraryRights,
    private val allowPaid: Boolean,
    private val resolveUri: (InstalledOccasionRecord, MediaAsset) -> String?
) {
    private var current: OccasionReaderMediaLease? = null

    fun retire() {
        current?.retire()
        current = null
    }

    suspend fun open(session: OccasionPackageSession): OccasionReaderMediaLease {
        retire()
        require(library.isCurrentReadable(session)) { "Reader is not currently admitted." }
        val revision = OccasionPackageRevision(session.entry.packageId, session.entry.occasion.id.value,
            session.entry.contentVersion)
        val access = rights.evaluate(revision)
        require(access == RemoteOccasionReadAccess.FREE ||
            (allowPaid && access == RemoteOccasionReadAccess.OWNED)) { "Reader access refused." }
        val record = registry.snapshot().single { it.revision == revision }
        val canResolve = rights.mediaResolutionFence(revision)
        require(canResolve()) { "Reader access refused." }
        val delegate = object : MediaResourceResolver {
            private fun refused() = Result.Failure(PlatformError(
                ErrorCode.RESOURCE_UNAVAILABLE, "Installed Occasion media unavailable."
            ))

            override fun resolve(mediaAsset: MediaAsset): Result<MediaResource> {
                if (!canResolve()) return refused()
                if (!session.ownsMedia(mediaAsset)) return Result.Failure(PlatformError(
                    ErrorCode.ENTITY_NOT_FOUND, "Media does not belong to this Occasion."
                ))
                return try {
                    val uri = requireNotNull(resolveUri(record, mediaAsset))
                    if (canResolve()) Result.Success(MediaResource(mediaAsset.id, uri)) else refused()
                } catch (_: Exception) {
                    refused()
                }
            }
        }
        return OccasionReaderMediaLease(delegate).also { current = it }
    }
}
