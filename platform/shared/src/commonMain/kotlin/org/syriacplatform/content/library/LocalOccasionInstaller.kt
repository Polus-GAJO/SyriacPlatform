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

/** Validated final immutable source paired with the newly committed record. */
internal data class ReplacedOccasion(
    val record: InstalledOccasionRecord,
    val session: OccasionPackageSession
)

/**
 * Local install, reopen and explicit replacement coordinator. Does not
 * modify the live library, favorites or preferences. One owner per registry.
 * Replacement and removal queue exact retired roots for cold-start-only cleanup, never a live sweep.
 */
class LocalOccasionInstaller(
    private val registry: InstalledOccasionRegistry,
    private val compatibility: CoreCompatibility = CoreCompatibilityDefaults.CURRENT
) {
    private val mutex = Mutex()

    suspend fun install(
        expected: OccasionPackageRevision,
        prepare: suspend () -> StagedOccasionSnapshot
    ): Result<InstalledOccasionRecord> = installCandidate(expected, prepare, null) { publish -> publish() }

    /** Remote sandbox path: validate again after promotion and guard the registry commit. */
    internal suspend fun installGuarded(
        expected: OccasionPackageRevision,
        prepare: suspend () -> StagedOccasionSnapshot,
        open: suspend (String) -> LocalOccasionSnapshot,
        commitGuard: suspend (suspend () -> Unit) -> Unit
    ): Result<InstalledOccasionRecord> = installCandidate(expected, prepare, open, commitGuard)

    private suspend fun installCandidate(
        expected: OccasionPackageRevision,
        prepare: suspend () -> StagedOccasionSnapshot,
        openFinal: (suspend (String) -> LocalOccasionSnapshot)?,
        commitGuard: suspend (suspend () -> Unit) -> Unit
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
            if (!isOccasionSnapshotToken(staged.rootToken) ||
                registry.snapshot().any { it.rootToken == staged.rootToken } ||
                staged.rootToken in registry.pendingRemovals()) {
                return@withLock installFailure(ErrorCode.INVALID_PACKAGE_DATA, "Invalid or already reserved snapshot token.")
            }
            val verified = validate(expected, staged)
            val session = when (verified) {
                is Result.Success -> verified.data
                is Result.Failure -> return@withLock verified
            }
            val record = InstalledOccasionRecord(expected, staged.rootToken, session.entry.occasion.name)
            currentCoroutineContext().ensureActive()
            staged.promote()
            if (openFinal != null) {
                val source = openFinal(staged.rootToken)
                if (source.rootToken != staged.rootToken) {
                    return@withLock installFailure(ErrorCode.INVALID_PACKAGE_DATA, "Promoted snapshot token mismatch.")
                }
                when (val verifiedFinal = validate(expected, source)) {
                    is Result.Failure -> return@withLock verifiedFinal
                    is Result.Success -> Unit
                }
            }
            // Only a successfully validated and promoted root can be recorded.
            // Registry commit checks identity uniqueness again. If cancelled or
            // failed before publication, leave any orphan root untouched.
            commitGuard { registry.install(record) }
            Result.Success(record)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            installFailure(ErrorCode.STORAGE_ERROR, "Local Occasion installation failed: ${error.message}", error)
        }
    }

    /**
     * Validate and promote a distinct candidate, validate its final immutable
     * root, then atomically compare-and-replace the exact registry record and
     * queue its retired token. The old root stays intact for the live process;
     * failed replacement never queues it. The manager holds the UI operation
     * open through live publication and resolver refresh.
     */
    internal suspend fun replace(
        previous: InstalledOccasionRecord,
        expected: OccasionPackageRevision,
        prepare: suspend () -> StagedOccasionSnapshot,
        open: suspend (String) -> LocalOccasionSnapshot
    ): Result<ReplacedOccasion> = replaceGuarded(previous, expected, prepare, open) { publish -> publish() }

    internal suspend fun replaceGuarded(
        previous: InstalledOccasionRecord,
        expected: OccasionPackageRevision,
        prepare: suspend () -> StagedOccasionSnapshot,
        open: suspend (String) -> LocalOccasionSnapshot,
        commitGuard: suspend (suspend () -> Unit) -> Unit
    ): Result<ReplacedOccasion> = mutex.withLock {
        try {
            val committed = registry.snapshot()
            if (previous !in committed || !previous.revision.sameIdentity(expected) ||
                previous.revision == expected) {
                return@withLock installFailure(ErrorCode.INVALID_STATE,
                    "The installed record or selected replacement is no longer valid.")
            }
            if (!isTraceableRevision(expected.contentVersion)) {
                return@withLock installFailure(ErrorCode.INVALID_PACKAGE_DATA,
                    "Replacement requires a SHA-256 content revision.")
            }
            currentCoroutineContext().ensureActive()
            val staged = prepare()
            if (!isOccasionSnapshotToken(staged.rootToken) ||
                committed.any { it.rootToken == staged.rootToken } ||
                staged.rootToken in registry.pendingRemovals()) {
                return@withLock installFailure(ErrorCode.INVALID_PACKAGE_DATA,
                    "Replacement must use a distinct snapshot token.")
            }
            when (val verified = validate(expected, staged)) {
                is Result.Failure -> return@withLock verified
                is Result.Success -> Unit
            }
            currentCoroutineContext().ensureActive()
            staged.promote()
            // The staging source points at its old directory after promotion.
            // Reopen and validate from the final root before the registry CAS.
            val source = open(staged.rootToken)
            if (source.rootToken != staged.rootToken) {
                return@withLock installFailure(ErrorCode.INVALID_PACKAGE_DATA,
                    "Promoted snapshot token mismatch.")
            }
            val session = when (val verified = validate(expected, source)) {
                is Result.Success -> verified.data
                is Result.Failure -> return@withLock verified
            }
            val record = InstalledOccasionRecord(expected, staged.rootToken, session.entry.occasion.name)
            currentCoroutineContext().ensureActive()
            commitGuard { registry.replace(previous, record) }
            Result.Success(ReplacedOccasion(record, session))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            installFailure(ErrorCode.STORAGE_ERROR, "Local Occasion replacement failed: ${error.message}", error)
        }
    }

    /** Confirmed logical removal; the root is not deleted by this operation. */
    internal suspend fun remove(previous: InstalledOccasionRecord): Result<InstalledOccasionRecord> = mutex.withLock {
        try {
            if (previous !in registry.snapshot()) return@withLock installFailure(
                ErrorCode.INVALID_STATE, "Installed record changed or no longer exists.")
            registry.removeAndScheduleCleanup(previous)
            Result.Success(previous)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            installFailure(ErrorCode.STORAGE_ERROR, "Local Occasion removal failed: ${error.message}", error)
        }
    }

    /**
     * Cold-start-only cleanup. Caller must ensure no live session in this
     * process has opened the storage yet. Never sweep unregistered roots.
     * A failed/partial deletion remains queued for the next cold start.
     */
    suspend fun cleanupRemovedSnapshots(
        delete: suspend (String) -> Long
    ): List<Pair<String, Result<Long>>> = mutex.withLock {
        val outcomes = mutableListOf<Pair<String, Result<Long>>>()
        for (token in registry.pendingRemovals()) {
            try {
                check(registry.snapshot().none { it.rootToken == token }) { "Snapshot is still registered." }
                val bytes = delete(token)
                registry.acknowledgeRemoval(token)
                outcomes += token to Result.Success(bytes)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                outcomes += token to installFailure(ErrorCode.STORAGE_ERROR,
                    "Removed snapshot cleanup failed: ${error.message}", error)
            }
        }
        outcomes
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
