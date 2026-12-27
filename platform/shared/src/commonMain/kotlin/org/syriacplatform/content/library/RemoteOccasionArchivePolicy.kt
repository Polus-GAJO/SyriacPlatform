package org.syriacplatform.content.library

/** Conservative ZIP32 distribution limits; not measured production capacity. */
internal data class RemoteArchiveLimits(
    val maxArchiveBytes: Long = 2L * 1024 * 1024 * 1024,
    val maxExpandedBytes: Long = 16L * 1024 * 1024 * 1024,
    val maxEntries: Int = 20_000
) {
    init {
        require(maxArchiveBytes in 22L..(2L * 1024 * 1024 * 1024))
        require(maxExpandedBytes in 1L..(16L * 1024 * 1024 * 1024))
        require(maxEntries in 1..20_000)
    }

    fun requireArtifact(artifact: RemoteOccasionArtifact) {
        require(artifact.format == OccasionArchiveFormat.ZIP)
        require(artifact.downloadSizeBytes in 22L..maxArchiveBytes) { "Archive byte limit exceeded." }
        require(artifact.installedSizeBytes in 1L..maxExpandedBytes) { "Expanded byte limit exceeded." }
    }
}

/**
 * Exact transport metadata resolved from the last accepted authenticated
 * catalog in this fixture session. Not a purchase or download grant.
 * A future coordinator must recheck current catalog and authorization
 * before committing; this selection intentionally pins one artifact.
 */
internal class RemoteOccasionArchiveSelection private constructor(
    val target: RemoteOccasionDownloadTarget,
    val artifact: RemoteOccasionArtifact,
    val accessType: OccasionAccessType
) {
    companion object {
        fun select(
            session: AuthenticatedCatalogSession,
            target: RemoteOccasionDownloadTarget
        ): RemoteOccasionArchiveSelection {
            val current = requireNotNull(session.current()) { "No accepted catalog." }
            require(current.downloadTarget(target.revision) == target) { "Stale or unavailable archive target." }
            val entry = current.entries.single { it.revision == target.revision }
            return RemoteOccasionArchiveSelection(target, entry.artifact, entry.accessType)
        }
    }
}
