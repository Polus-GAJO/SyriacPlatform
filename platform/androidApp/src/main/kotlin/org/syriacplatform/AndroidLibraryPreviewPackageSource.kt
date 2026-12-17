package org.syriacplatform

import android.content.Context
import android.content.res.AssetManager
import android.net.Uri
import java.io.FileNotFoundException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.syriacplatform.audio.contracts.MediaResourceResolver
import org.syriacplatform.audio.models.MediaResource
import org.syriacplatform.common.result.Result
import org.syriacplatform.common.types.ErrorCode
import org.syriacplatform.common.types.OccasionId
import org.syriacplatform.common.types.PlatformError
import org.syriacplatform.content.library.OccasionPackageSession
import org.syriacplatform.content.models.MediaAsset
import org.syriacplatform.packageformat.loading.PackageSource

/** A read-only debug asset root. Later downloaded packages use another adapter. */
internal class AndroidLibraryPreviewPackageSource(
    context: Context,
    occasionId: OccasionId
) : PackageSource {
    private val assets: AssetManager = context.applicationContext.assets
    private val root = "occasion-library/occasion-${occasionId.value}"

    init { require(occasionId.value > 0L) }

    private fun qualifiedPath(path: String): String {
        require(path.isNotBlank() && !path.startsWith("/") && '\\' !in path &&
            ':' !in path && path.split('/').none { it.isEmpty() || it == "." || it == ".." }) {
            "Invalid package-relative asset path."
        }
        return "$root/$path"
    }

    override suspend fun readBytesOrNull(path: String): ByteArray? = withContext(Dispatchers.IO) {
        try {
            assets.open(qualifiedPath(path)).use { it.readBytes() }
        } catch (_: FileNotFoundException) {
            null
        }
    }

    /**
     * Produce a native URI only for media belonging to the active validated session.
     * Opening an asset here checks existence without loading a recording into memory.
     */
    fun mediaResolver(session: OccasionPackageSession): MediaResourceResolver =
        object : MediaResourceResolver {
            override fun resolve(mediaAsset: MediaAsset): Result<MediaResource> {
                if (!session.ownsMedia(mediaAsset)) return Result.Failure(PlatformError(
                    ErrorCode.ENTITY_NOT_FOUND, "Media is not owned by ${session.entry.packageId}."
                ))
                return try {
                    val path = qualifiedPath(mediaAsset.path)
                    assets.open(path).use { }
                    val uri = Uri.Builder().scheme("asset").authority("").path("/$path").build().toString()
                    Result.Success(MediaResource(mediaAsset.id, uri))
                } catch (error: Exception) {
                    Result.Failure(PlatformError(ErrorCode.RESOURCE_UNAVAILABLE,
                        "Unable to open package media: ${mediaAsset.path}", error))
                }
            }
        }
}
