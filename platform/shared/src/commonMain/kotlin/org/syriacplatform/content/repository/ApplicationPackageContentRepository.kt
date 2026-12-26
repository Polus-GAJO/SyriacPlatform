package org.syriacplatform.content.repository

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.syriacplatform.common.result.Result
import org.syriacplatform.common.types.ErrorCode
import org.syriacplatform.common.types.PlatformError
import org.syriacplatform.common.types.QoloId
import org.syriacplatform.common.types.QintoId
import org.syriacplatform.content.models.Qolo
import org.syriacplatform.packageformat.loading.ApplicationPackageLoader
import org.syriacplatform.packageformat.loading.PackageLoadResult
import org.syriacplatform.packageformat.models.PackageManifest
import org.syriacplatform.packagevalidation.compatibility.CoreCompatibility
import org.syriacplatform.content.runtime.RuntimeContent
import org.syriacplatform.content.runtime.RuntimeContentSource
import org.syriacplatform.content.runtime.RuntimeContentStore
import org.syriacplatform.common.types.MediaAssetId
import org.syriacplatform.common.types.MelodyId
import org.syriacplatform.common.types.OccasionId
import org.syriacplatform.content.runtime.RuntimeContentResolver
import org.syriacplatform.content.runtime.RuntimeEntryPoint
import org.syriacplatform.content.runtime.RuntimeOccasion
import org.syriacplatform.content.models.EntryPoint
import org.syriacplatform.content.models.MediaAsset
import org.syriacplatform.content.models.Occasion
import org.syriacplatform.content.models.Note
import org.syriacplatform.common.types.LiturgicalItemId
import org.syriacplatform.common.types.PerformanceMediaId
import org.syriacplatform.common.types.TextOccurrenceId
import org.syriacplatform.content.runtime.ResolvedPerformanceMedia
import org.syriacplatform.content.runtime.ResolvedPerformanceTextOccurrenceInterval
import org.syriacplatform.content.runtime.ResolvedLiturgicalItem

/**
 * ContentRepository يعتمد على Application Package الكاملة
 * بدل قراءة Collection منفردة مباشرة من JSON.
 *
 * الحزمة تُحمّل وتُتحقق مرة واحدة ثم تُستخدم
 * لجميع عمليات قراءة المحتوى اللاحقة.
 */
class ApplicationPackageContentRepository private constructor(
    private val loader: ApplicationPackageLoader,
    private val coreCompatibility: CoreCompatibility,
    private val delegate: ApplicationPackageContentRepository?,
    private val readGate: (suspend () -> Boolean)?
) : ContentRepository, RuntimeContentSource {
    constructor(loader: ApplicationPackageLoader, coreCompatibility: CoreCompatibility) :
        this(loader, coreCompatibility, null, null)

    /**
     * Share the already validated immutable snapshot without handing its
     * unguarded repository to an installed-commerce reader. Every content
     * lookup, including cached runtime store reads, passes through this gate.
     */
    internal fun guardedBy(gate: suspend () -> Boolean): ApplicationPackageContentRepository =
        ApplicationPackageContentRepository(loader, coreCompatibility, this, gate)

    private fun unreadable(): Result.Failure = Result.Failure(PlatformError(
        ErrorCode.RESOURCE_UNAVAILABLE, "Occasion access is currently unavailable."
    ))

    private val storeMutex = Mutex()

    private var cachedSnapshot: ValidatedPackageSnapshot? = null

    override suspend fun loadQolo(
        id: QoloId
    ): Result<Qolo> {
        return when (
            val storeResult =
                loadStore()
        ) {
            is Result.Success -> {
                val qolo =
                    storeResult.data
                        .index
                        .qolosById[id]

                if (qolo != null) {
                    Result.Success(qolo)
                } else {
                    Result.Failure(
                        PlatformError(
                            code =
                                ErrorCode.CONTENT_NOT_FOUND,
                            message =
                                "Qolo was not found: ${id.value}"
                        )
                    )
                }
            }

            is Result.Failure ->
                storeResult
        }
    }

    override suspend fun loadAllQolos():
            Result<List<Qolo>> {

        return when (
            val storeResult =
                loadStore()
        ) {
            is Result.Success ->
                Result.Success(
                    storeResult.data
                        .content
                        .qolos
                )

            is Result.Failure ->
                storeResult
        }
    }

    override suspend fun loadRuntimeContent(): Result<RuntimeContent> =
        when (val result = loadStore()) {
            is Result.Success -> Result.Success(result.data.content)
            is Result.Failure -> result
        }

    override suspend fun loadRuntimeStore(): Result<RuntimeContentStore> = loadStore()

    private suspend fun loadStore(): Result<RuntimeContentStore> =
        when (val result = loadValidatedSnapshot()) {
            is Result.Success -> Result.Success(result.data.store)
            is Result.Failure -> result
        }

    /** Manifest and runtime store come from the same successful load. */
    internal suspend fun loadValidatedSnapshot(): Result<ValidatedPackageSnapshot> {
        val source = delegate
        if (source == null) return loadLocalValidatedSnapshot()
        val gate = requireNotNull(readGate)
        if (!gate()) return unreadable()
        val result = source.loadValidatedSnapshot()
        return if (gate()) result else unreadable()
    }

    private suspend fun loadLocalValidatedSnapshot():
            Result<ValidatedPackageSnapshot> = storeMutex.withLock {

        cachedSnapshot?.let { snapshot ->
            return@withLock Result.Success(snapshot)
        }

        when (
            val result =
                loader.load(
                    coreCompatibility =
                        coreCompatibility
                )
        ) {
            is PackageLoadResult.Success -> {
                val store =
                    RuntimeContentStore.from(
                        result.packageData
                    )

                val snapshot = ValidatedPackageSnapshot(
                    manifest = result.packageData.manifest,
                    store = store
                )
                cachedSnapshot = snapshot

                Result.Success(snapshot)
            }

            is PackageLoadResult.ValidationFailed -> {
                val fatalIssues =
                    result.validationReport
                        .fatalIssues

                val fatalDetails =
                    fatalIssues
                        .take(5)
                        .joinToString(
                            separator = "\n"
                        ) { issue ->
                            buildString {
                                append(issue.code)
                                append(": ")
                                append(issue.message)

                                issue.location
                                    ?.let { location ->
                                        append(" [")
                                        append(location)
                                        append("]")
                                    }
                            }
                        }

                val remainingCount =
                    fatalIssues.size - 5

                Result.Failure(
                    PlatformError(
                        code =
                            ErrorCode.PACKAGE_STRUCTURE_INVALID,
                        message =
                            buildString {
                                append(
                                    "Application package failed validation: "
                                )
                                append(fatalIssues.size)
                                append(" fatal issue(s).")

                                if (fatalDetails.isNotEmpty()) {
                                    append("\n")
                                    append(fatalDetails)
                                }

                                if (remainingCount > 0) {
                                    append("\n... and ")
                                    append(remainingCount)
                                    append(" more fatal issue(s).")
                                }
                            }
                    )
                )
            }

            is PackageLoadResult.Failure ->
                Result.Failure(
                    result.error
                )
        }
    }

    override suspend fun loadDefaultEntryPoint():
            Result<RuntimeEntryPoint> {

        return when (
            val storeResult =
                loadStore()
        ) {
            is Result.Success -> {
                val resolver =
                    RuntimeContentResolver(
                        store = storeResult.data
                    )

                resolver.resolveDefaultEntryPoint()
            }

            is Result.Failure ->
                storeResult
        }
    }

    override suspend fun loadNote(id: Long): Result<Note> {
        return when (val storeResult = loadStore()) {
            is Result.Success -> {
                val note = storeResult.data.index.notesById[id]
                if (note != null) {
                    Result.Success(note)
                } else {
                    Result.Failure(
                        PlatformError(
                            code = ErrorCode.CONTENT_NOT_FOUND,
                            message = "Note was not found: $id"
                        )
                    )
                }
            }
            is Result.Failure -> storeResult
        }
    }

    override suspend fun loadOccasion(
        id: OccasionId
    ): Result<RuntimeOccasion> {

        return when (
            val storeResult =
                loadStore()
        ) {
            is Result.Success -> {
                val resolver =
                    RuntimeContentResolver(
                        store = storeResult.data
                    )

                resolver.resolveOccasion(id)
            }

            is Result.Failure ->
                storeResult
        }
    }

    override suspend fun loadEntryPoints():
            Result<List<EntryPoint>> {

        return when (
            val storeResult =
                loadStore()
        ) {
            is Result.Success ->
                Result.Success(
                    storeResult.data
                        .content
                        .entryPoints
                )

            is Result.Failure ->
                storeResult
        }
    }

    override suspend fun loadOccasions():
            Result<List<Occasion>> {

        return when (
            val storeResult =
                loadStore()
        ) {
            is Result.Success ->
                Result.Success(
                    storeResult.data
                        .content
                        .occasions
                )

            is Result.Failure ->
                storeResult
        }
    }

    suspend fun loadLiturgicalItemForQinto(
        id: LiturgicalItemId,
        qintoId: QintoId
    ): Result<ResolvedLiturgicalItem> = when (val result = loadStore()) {
        is Result.Success -> RuntimeContentResolver(result.data)
            .resolveLiturgicalItemForQinto(id, qintoId)
        is Result.Failure -> result
    }

    suspend fun loadPerformanceMediaForQinto(
        id: LiturgicalItemId,
        qintoId: QintoId
    ): Result<List<ResolvedPerformanceMedia>> = when (val result = loadStore()) {
        is Result.Success -> RuntimeContentResolver(result.data)
            .resolvePerformanceMedia(id, qintoId)
        is Result.Failure -> result
    }

    override suspend fun loadLiturgicalItem(
        id: LiturgicalItemId
    ): Result<ResolvedLiturgicalItem> {

        return when (
            val storeResult = loadStore()
        ) {
            is Result.Success -> {
                val resolver =
                    RuntimeContentResolver(
                        store = storeResult.data
                    )

                resolver.resolveLiturgicalItem(id)
            }

            is Result.Failure ->
                storeResult
        }
    }
    override suspend fun loadMediaAsset(
        id: MediaAssetId
    ): Result<MediaAsset> {
        return when (
            val storeResult =
                loadStore()
        ) {
            is Result.Success -> {
                RuntimeContentResolver(
                    store = storeResult.data
                ).resolveMediaAsset(id)
            }

            is Result.Failure ->
                storeResult
        }
    }

    override suspend fun loadMelodyNotations(
        id: MelodyId
    ): Result<List<MediaAsset>> = when (val storeResult = loadStore()) {
        is Result.Success -> RuntimeContentResolver(storeResult.data).resolveMelodyNotations(id)
        is Result.Failure -> storeResult
    }

    override suspend fun loadMelodyRecordings(
        id: MelodyId
    ): Result<List<MediaAsset>> {
        return when (
            val storeResult =
                loadStore()
        ) {
            is Result.Success -> {
                RuntimeContentResolver(
                    store = storeResult.data
                ).resolveMelodyRecordings(id)
            }

            is Result.Failure ->
                storeResult
        }
    }

    override suspend fun loadPerformanceMedia(
        liturgicalItemId: LiturgicalItemId
    ): Result<List<ResolvedPerformanceMedia>> {
        return when (
            val storeResult = loadStore()
        ) {
            is Result.Success ->
                RuntimeContentResolver(
                    store = storeResult.data
                ).resolvePerformanceMedia(
                    liturgicalItemId
                )

            is Result.Failure ->
                storeResult
        }
    }

    override suspend fun loadPerformanceTextOccurrenceIntervals(
        performanceId: PerformanceMediaId,
        textOccurrenceId: TextOccurrenceId
    ): Result<List<ResolvedPerformanceTextOccurrenceInterval>> {
        return when (
            val storeResult = loadStore()
        ) {
            is Result.Success ->
                RuntimeContentResolver(
                    store = storeResult.data
                ).resolvePerformanceTextOccurrenceIntervals(
                    performanceId = performanceId,
                    textOccurrenceId = textOccurrenceId
                )

            is Result.Failure ->
                storeResult
        }
    }
}
