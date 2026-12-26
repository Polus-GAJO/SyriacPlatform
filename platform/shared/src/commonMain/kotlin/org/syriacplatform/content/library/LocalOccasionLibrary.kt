package org.syriacplatform.content.library

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.syriacplatform.common.result.Result
import org.syriacplatform.common.types.ErrorCode
import org.syriacplatform.common.types.MediaAssetId
import org.syriacplatform.common.types.OccasionId
import org.syriacplatform.common.types.PlatformError
import org.syriacplatform.content.models.Occasion
import org.syriacplatform.content.models.MediaAsset
import org.syriacplatform.content.repository.ApplicationPackageContentRepository
import org.syriacplatform.content.runtime.RuntimeContentStore
import org.syriacplatform.packageformat.loading.ApplicationPackageLoader
import org.syriacplatform.packageformat.loading.PackageSource
import org.syriacplatform.packageformat.models.PackageProfile
import org.syriacplatform.packagevalidation.compatibility.CoreCompatibility
import org.syriacplatform.packagevalidation.compatibility.CoreCompatibilityDefaults

/** Immutable snapshot identity, not a version ordering or a favorite key. */
data class OccasionLibraryEntry(
    val packageId: String,
    val contentVersion: String,
    val occasion: Occasion
)

/**
 * One validated package, one source and one repository; never resolves a
 * bare ID against another package. The caller owns the immutable source.
 */
class OccasionPackageSession internal constructor(
    val entry: OccasionLibraryEntry,
    val repository: ApplicationPackageContentRepository,
    private val store: RuntimeContentStore,
    private val source: PackageSource,
    private val readGate: (suspend () -> Boolean)? = null
) {
    internal fun guardedBy(gate: suspend () -> Boolean): OccasionPackageSession =
        OccasionPackageSession(entry, repository.guardedBy(gate), store, source, gate)

    /** Exact metadata ownership check before native URI resolution. */
    fun ownsMedia(asset: MediaAsset): Boolean = store.index.mediaAssetsById[asset.id] == asset

    /** Path adapter for the existing notation viewer; never searches other packages. */
    suspend fun readDeclaredMediaPath(path: String): ByteArray? {
        val asset = store.content.mediaAssets.firstOrNull { it.path == path } ?: return null
        return when (val result = readMediaBytes(asset.id)) {
            is Result.Success -> result.data
            is Result.Failure -> null
        }
    }

    /**
     * Read declared media in this package only (for notation or small reads).
     * Streaming/native audio URI resolution belongs to the platform adapter.
     */
    suspend fun readMediaBytes(id: MediaAssetId): Result<ByteArray> {
        if (readGate?.invoke() == false) return failure(
            ErrorCode.RESOURCE_UNAVAILABLE, "Occasion access is currently unavailable."
        )
        val asset = store.index.mediaAssetsById[id] ?: return failure(
            ErrorCode.ENTITY_NOT_FOUND, "Media asset ${id.value} is not declared in ${entry.packageId}."
        )
        return try {
            val bytes = source.readBytesOrNull(asset.path)
            if (readGate?.invoke() == false) failure(
                ErrorCode.RESOURCE_UNAVAILABLE, "Occasion access is currently unavailable."
            ) else if (bytes == null || bytes.isEmpty()) failure(
                ErrorCode.RESOURCE_NOT_FOUND, "Media unavailable in ${entry.packageId}: ${asset.path}"
            ) else Result.Success(bytes)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Result.Failure(PlatformError(
                ErrorCode.RESOURCE_UNAVAILABLE,
                "Cannot read media from ${entry.packageId}: ${asset.path}", error
            ))
        }
    }
}

internal data class OccasionLibrarySnapshot(
    val revision: Long,
    val sessions: List<OccasionPackageSession>
)

/**
 * MO.2.1 in-memory local-library foundation. Loading/validation uses the
 * existing per-package repository. Sources must be prepared immutable roots.
 * Local installation, replacement and removal are coordinated with the installer;
 * global search consumes the immutable membership snapshot.
 *
 * Admission validates manifest identity and package data only; complete
 * physical media audit and transactional installation are separate gates.
 * Concurrent admissions commit under one mutex; failed/duplicate admission
 * never replaces an earlier session.
 */
class LocalOccasionLibrary private constructor(
    private val compatibility: CoreCompatibility,
    private val accessGate: InstalledOccasionAccessGate?
) {
    /** Existing bundled/local preview only. Remote commerce uses the guarded constructor. */
    constructor(compatibility: CoreCompatibility = CoreCompatibilityDefaults.CURRENT) : this(compatibility, null)

    internal constructor(accessGate: InstalledOccasionAccessGate,
                         compatibility: CoreCompatibility = CoreCompatibilityDefaults.CURRENT) :
        this(compatibility, accessGate)

    private val mutex = Mutex()
    private val sessions = linkedMapOf<OccasionId, OccasionPackageSession>()
    private var revision = 0L

    suspend fun entries(): List<OccasionLibraryEntry> = snapshot().sessions.map { it.entry }

    private fun OccasionLibraryEntry.revision() =
        OccasionPackageRevision(packageId, occasion.id.value, contentVersion)

    private suspend fun permits(revision: OccasionPackageRevision): Boolean = try {
        accessGate?.permits(revision) ?: true
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        false
    }

    private suspend fun permits(entry: OccasionLibraryEntry): Boolean =
        accessGate == null || permits(entry.revision())

    private fun guarded(session: OccasionPackageSession): OccasionPackageSession {
        if (accessGate == null) return session
        // Bind all later repository/media reads to the exact published
        // session, not just a revision that might have been removed.
        lateinit var published: OccasionPackageSession
        published = session.guardedBy { isCurrentReadable(published) }
        return published
    }

    /** Atomic ordered membership for an immutable library-search snapshot. */
    internal suspend fun snapshot(): OccasionLibrarySnapshot = mutex.withLock {
        val visible = sessions.values.filter { permits(it.entry) }
        OccasionLibrarySnapshot(revision, visible)
    }

    /**
     * Recheck exact live membership and current access before opening a reader.
     * The UI must still retire reader/audio/search handles before rights changes.
     */
    suspend fun isCurrentReadable(session: OccasionPackageSession): Boolean = mutex.withLock {
        sessions[session.entry.occasion.id] === session && permits(session.entry)
    }

    /** Explicit catalog order, with unlisted sessions retained in their existing order. */
    internal suspend fun preferOrder(ids: List<OccasionId>) = mutex.withLock {
        require(ids.distinct().size == ids.size) { "Duplicate order identity." }
        val ordered = ids.filter { it in sessions } + sessions.keys.filter { it !in ids }
        if (ordered != sessions.keys.toList()) {
            val previous = sessions.toMap()
            sessions.clear()
            ordered.forEach { id -> sessions[id] = previous.getValue(id) }
            revision++
        }
        Unit
    }

    suspend fun open(occasionId: OccasionId): Result<OccasionPackageSession> =
        mutex.withLock {
            sessions[occasionId]?.takeIf { permits(it.entry) }?.let { Result.Success(it) } ?: failure(
                ErrorCode.CONTENT_NOT_FOUND, "Occasion ${occasionId.value} is not in the local library."
            )
        }

    suspend fun admit(
        expectedPackageId: String,
        expectedOccasionId: OccasionId,
        source: PackageSource
    ): Result<OccasionLibraryEntry> {
        // Guarded remote library admits only independently validated committed
        // roots, never a caller-provided loose PackageSource.
        if (accessGate != null) return failure(ErrorCode.INVALID_STATE,
            "Remote Occasion admission requires an installed record.")
        if (expectedPackageId.isBlank() || expectedOccasionId.value <= 0) return failure(
            ErrorCode.INVALID_ARGUMENT, "A package ID and positive Occasion ID are required."
        )

        val repository = ApplicationPackageContentRepository(ApplicationPackageLoader(source), compatibility)
        val loaded = try {
            repository.loadValidatedSnapshot()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            return Result.Failure(PlatformError(
                ErrorCode.PACKAGE_READ_FAILED, "Cannot read package $expectedPackageId.", error
            ))
        }
        val snapshot = when (val result = loaded) {
            is Result.Success -> result.data
            is Result.Failure -> return result
        }
        val manifest = snapshot.manifest
        if (manifest.profile != PackageProfile.OCCASION) return failure(
            ErrorCode.UNSUPPORTED_PACKAGE_PROFILE, "Only Occasion packages can enter this library."
        )
        if (manifest.packageId != expectedPackageId || manifest.contentVersion.isBlank()) return failure(
            ErrorCode.INVALID_PACKAGE_DATA, "Package identity or content revision does not match the admission request."
        )
        val occasion = snapshot.store.content.occasions.singleOrNull()
        if (occasion == null || occasion.id != expectedOccasionId) return failure(
            ErrorCode.INVALID_PACKAGE_DATA, "Expected exactly Occasion ${expectedOccasionId.value} in ${manifest.packageId}."
        )

        val entry = OccasionLibraryEntry(manifest.packageId, manifest.contentVersion, occasion)
        val session = OccasionPackageSession(entry, repository, snapshot.store, source)
        return publish(session)
    }

    /** Reopen and validate one exact registered snapshot before admitting it to live search/reading. */
    suspend fun admitInstalled(
        installer: LocalOccasionInstaller,
        record: InstalledOccasionRecord,
        open: suspend (String) -> LocalOccasionSnapshot
    ): Result<OccasionLibraryEntry> {
        if (!permits(record.revision)) return failure(ErrorCode.RESOURCE_UNAVAILABLE,
            "Occasion access has not been verified.")
        return when (val result = installer.openInstalled(record, open)) {
            is Result.Success -> publish(result.data)
            is Result.Failure -> result
        }
    }

    /**
     * Keep live membership locked for the exact replacement transaction.
     * Validation uses a separate temporary library inside the installer.
     * A missing old session is allowed (recovery of an unavailable record).
     */
    internal suspend fun replaceInstalled(
        installer: LocalOccasionInstaller,
        previous: InstalledOccasionRecord,
        expected: OccasionPackageRevision,
        prepare: suspend () -> StagedOccasionSnapshot,
        open: suspend (String) -> LocalOccasionSnapshot
    ): Result<InstalledOccasionRecord> = replaceInstalledWith(previous, expected) {
        installer.replace(previous, expected, prepare, open)
    }

    /** Same locked live publication, with a catalog-guarded remote replacement. */
    internal suspend fun replaceInstalledWith(
        previous: InstalledOccasionRecord,
        expected: OccasionPackageRevision,
        acquire: suspend () -> Result<ReplacedOccasion>
    ): Result<InstalledOccasionRecord> = mutex.withLock {
        val id = OccasionId(previous.revision.occasionId)
        val current = sessions[id]
        if (!previous.revision.sameIdentity(expected) || previous.revision == expected ||
            (current != null && (current.entry.packageId != previous.revision.packageId ||
                current.entry.contentVersion != previous.revision.contentVersion)) ||
            sessions.any { (otherId, other) -> otherId != id && other.entry.packageId == expected.packageId }) {
            return@withLock failure(ErrorCode.INVALID_STATE, "The live Occasion replacement no longer matches.")
        }
        when (val replacement = acquire()) {
            is Result.Failure -> replacement
            is Result.Success -> {
                // The installer validates the final session against expected,
                // and publishes the exact record before returning success.
                // A right can be suspended while staging. The committed
                // registry/root stays intact, but never expose an unverified session.
                if (permits(expected)) sessions[id] = guarded(replacement.data.session)
                else sessions.remove(id)
                revision++
                Result.Success(replacement.data.record)
            }
        }
    }

    /** Withdraw an exact registered identity; old sessions cannot lose files during this process. */
    internal suspend fun removeInstalled(
        installer: LocalOccasionInstaller,
        previous: InstalledOccasionRecord
    ): Result<InstalledOccasionRecord> = mutex.withLock {
        val id = OccasionId(previous.revision.occasionId)
        val current = sessions[id]
        if (current != null && (current.entry.packageId != previous.revision.packageId ||
            current.entry.contentVersion != previous.revision.contentVersion)) {
            return@withLock failure(ErrorCode.INVALID_STATE, "The live Occasion removal no longer matches.")
        }
        when (val removed = installer.remove(previous)) {
            is Result.Failure -> removed
            is Result.Success -> {
                if (sessions.remove(id) != null) revision++
                removed
            }
        }
    }

    private suspend fun publish(session: OccasionPackageSession): Result<OccasionLibraryEntry> {
        val entry = session.entry
        val occasion = entry.occasion
        return mutex.withLock {
            currentCoroutineContext().ensureActive()
            if (!permits(entry)) return@withLock failure(
                ErrorCode.RESOURCE_UNAVAILABLE, "Occasion access has not been verified.")
            if (sessions.containsKey(occasion.id) || sessions.values.any { it.entry.packageId == entry.packageId }) {
                return@withLock failure(ErrorCode.DUPLICATE_IDENTIFIER,
                    "Occasion or package is already present; replacement is not implicit.")
            }
            sessions[occasion.id] = guarded(session)
            revision++
            Result.Success(entry)
        }
    }
}

private fun failure(code: ErrorCode, message: String): Result.Failure =
    Result.Failure(PlatformError(code, message))
