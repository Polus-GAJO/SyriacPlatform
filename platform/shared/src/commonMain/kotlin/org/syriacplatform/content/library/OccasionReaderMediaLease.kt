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
