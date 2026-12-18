package org.syriacplatform.content.library

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.syriacplatform.common.result.Result
import org.syriacplatform.common.types.ErrorCode
import org.syriacplatform.common.types.OccasionId
import org.syriacplatform.common.types.PlatformError
import org.syriacplatform.packageformat.loading.PackageSource
import org.syriacplatform.packagevalidation.compatibility.CoreCompatibility
import org.syriacplatform.packagevalidation.compatibility.CoreCompatibilityDefaults

/**
 * Platform-owned immutable source. Fingerprint covers all content/media
 * bytes using the existing Build Tools PackageTraceability framing.
 * The platform adapter checks contained, regular, nonempty media without
 * loading audio into memory. This is an integrity check, not authentication.
 */
interface LocalOccasionSnapshot : PackageSource {
    val rootToken: String
    suspend fun contentFingerprint(): String
    suspend fun hasNonEmptyMedia(path: String): Boolean
}

/**
 * Complete copied candidate, not visible through the installed registry.
 * Promote atomically to a unique immutable app-owned root; never overwrite
 * another root. Promotion may leave an unregistered root on interruption.
 */
interface StagedOccasionSnapshot : LocalOccasionSnapshot {
    suspend fun promote()
}

/**
 * Initial local install and reopen coordinator (MO.5.2). Does not modify
 * the running preview library, favorites or preferences. One owner per
 * registry. Explicit replacement, removal, root cleanup and live reader
 * leases are separate lifecycle work.
 */
class LocalOccasionInstaller(
    private val registry: InstalledOccasionRegistry,
    private val compatibility: CoreCompatibility = CoreCompatibilityDefaults.CURRENT
) {
    private val mutex = Mutex()

    suspend fun install(
        expected: OccasionPackageRevision,
        prepare: suspend () -> StagedOccasionSnapshot
    ): Result<InstalledOccasionRecord> = mutex.withLock {
        try {
            if (registry.snapshot().any { it.revision.overlapsIdentity(expected) }) {
                return@withLock installFailure(ErrorCode.DUPLICATE_IDENTIFIER,
                    "Occasion or logical package is already installed.")
            }
            if (!isTraceableRevision(expected.contentVersion)) {
                return@withLock installFailure(ErrorCode.INVALID_PACKAGE_DATA,
                    "Local install requires a SHA-256 content revision.")
            }
            currentCoroutineContext().ensureActive()
            val staged = prepare()
            if (!isOccasionSnapshotToken(staged.rootToken)) {
                return@withLock installFailure(ErrorCode.INVALID_PACKAGE_DATA, "Invalid snapshot token.")
            }
            val verified = validate(expected, staged)
            val session = when (verified) {
                is Result.Success -> verified.data
                is Result.Failure -> return@withLock verified
            }
            val record = InstalledOccasionRecord(expected, staged.rootToken, session.entry.occasion.name)
            currentCoroutineContext().ensureActive()
            staged.promote()
            // Only a successfully validated and promoted root can be recorded.
            // Registry commit checks identity uniqueness again. If cancelled or
            // failed before publication, leave any orphan root untouched.
            registry.install(record)
            Result.Success(record)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            installFailure(ErrorCode.STORAGE_ERROR, "Local Occasion installation failed: ${error.message}", error)
        }
    }

    /** Revalidate an exact committed root on reopen; never silently remove a broken record. */
    suspend fun openInstalled(
        record: InstalledOccasionRecord,
        open: suspend (String) -> LocalOccasionSnapshot
    ): Result<OccasionPackageSession> = mutex.withLock {
        try {
            if (record !in registry.snapshot()) {
                return@withLock installFailure(ErrorCode.CONTENT_NOT_FOUND, "Installed record is unavailable.")
            }
            val source = open(record.rootToken)
            if (source.rootToken != record.rootToken) {
                return@withLock installFailure(ErrorCode.INVALID_PACKAGE_DATA, "Installed snapshot token mismatch.")
            }
            validate(record.revision, source)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            installFailure(ErrorCode.STORAGE_ERROR, "Cannot open installed Occasion: ${error.message}", error)
        }
    }

    private suspend fun validate(
        expected: OccasionPackageRevision,
        source: LocalOccasionSnapshot
    ): Result<OccasionPackageSession> {
        if (!isTraceableRevision(expected.contentVersion) ||
            source.contentFingerprint() != expected.contentVersion) {
            return installFailure(ErrorCode.INVALID_PACKAGE_DATA, "Package content fingerprint mismatch.")
        }
        // Reuse the existing repository/compatibility/identity validation,
        // not a second package decoder or a separate reading implementation.
        val validationLibrary = LocalOccasionLibrary(compatibility)
        val id = OccasionId(expected.occasionId)
        val admitted = validationLibrary.admit(expected.packageId, id, source)
        val entry = when (admitted) {
            is Result.Success -> admitted.data
            is Result.Failure -> return admitted
        }
        if (entry.contentVersion != expected.contentVersion) {
            return installFailure(ErrorCode.INVALID_PACKAGE_DATA, "Manifest content revision mismatch.")
        }
        val opened = validationLibrary.open(id)
        val session = when (opened) {
            is Result.Success -> opened.data
            is Result.Failure -> return opened
        }
        val loaded = session.repository.loadRuntimeStore()
        val store = when (loaded) {
            is Result.Success -> loaded.data
            is Result.Failure -> return loaded
        }
        for (media in store.content.mediaAssets) {
            currentCoroutineContext().ensureActive()
            if (!media.path.startsWith("media/") || !isSafeOccasionPackagePath(media.path) ||
                !source.hasNonEmptyMedia(media.path)) {
                return installFailure(ErrorCode.RESOURCE_NOT_FOUND,
                    "Unsafe, missing or empty declared media: ${media.path}")
            }
        }
        return Result.Success(session)
    }
}

internal fun isTraceableRevision(value: String): Boolean =
    value.length == 71 && value.startsWith("sha256:") &&
        value.drop(7).all { it in '0'..'9' || it in 'a'..'f' }

internal fun isSafeOccasionPackagePath(path: String): Boolean =
    path.isNotEmpty() && !path.startsWith("/") && '\\' !in path && ':' !in path &&
        path.none { it.code in 0..31 || it.code in 127..159 } &&
        path.split('/').none { it.isEmpty() || it == "." || it == ".." }

private fun installFailure(code: ErrorCode, message: String, cause: Throwable? = null): Result.Failure =
    Result.Failure(PlatformError(code, message, cause))
