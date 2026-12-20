package org.syriacplatform

import android.content.Context
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import org.syriacplatform.audio.contracts.MediaResourceResolver
import org.syriacplatform.audio.models.MediaResource
import org.syriacplatform.common.result.Result
import org.syriacplatform.common.types.ErrorCode
import org.syriacplatform.common.types.OccasionId
import org.syriacplatform.common.types.PlatformError
import org.syriacplatform.content.library.DirectoryInstalledOccasionRegistryPersistence
import org.syriacplatform.content.library.DirectoryOccasionSnapshotStorage
import org.syriacplatform.content.library.InstalledOccasionRecord
import org.syriacplatform.content.library.InstalledOccasionRegistry
import org.syriacplatform.content.library.LocalOccasionInstaller
import org.syriacplatform.content.library.LocalOccasionLibrary
import org.syriacplatform.content.library.OccasionCatalogEntry
import org.syriacplatform.content.library.OccasionLibraryManager
import org.syriacplatform.content.library.OccasionPackageRevision
import org.syriacplatform.content.library.OccasionPackageSession
import org.syriacplatform.content.library.OccasionSnapshotFile
import org.syriacplatform.content.models.MediaAsset

/**
 * Debug-only bootstrap policy: seed missing identities from the selected APK
 * inventory, then open only registered private snapshots. Never fall back to
 * assets for a bad installed record; never replace, remove or reset records.
 * This policy is not the first-run behavior of the future product.
 */
internal class AndroidDurableOccasionPreview private constructor(context: Context) {
    private val app = context.applicationContext
    private val root = app.noBackupFilesDir.resolve("occasion-library-preview-v1").toPath()
    private val storage = DirectoryOccasionSnapshotStorage(root)
    private val registry = InstalledOccasionRegistry(DirectoryInstalledOccasionRegistryPersistence(root))
    private val installer = LocalOccasionInstaller(registry)
    private var startupCleanupDone = false

    suspend fun restore(
        ids: List<OccasionId>,
        library: LocalOccasionLibrary,
        mediaResolvers: MutableMap<OccasionId, (OccasionPackageSession) -> MediaResourceResolver>,
        errors: MutableList<String>
    ) = bootstrapMutex.withLock {
        // If the registry itself is unreadable, abort; never recreate it.
        registry.snapshot()
        cleanupAtColdStart(errors)
        for (id in ids) {
            try {
                val expected = revision(id)
                val existing = registry.snapshot().firstOrNull {
                    it.revision.occasionId == expected.occasionId || it.revision.packageId == expected.packageId
                }
                if (existing != null) {
                    if (existing.revision != expected) {
                        errors += "Occasion ${id.value}: installed revision differs from bundled preview; no automatic replacement."
                    }
                    Log.i(TAG, "SEED SKIPPED: OccN=${id.value}; existing registry record")
                    continue
                }
                when (val result = installer.install(expected) {
                    val inventory = inventory(id)
                    storage.stageFiles(inventory) { relative ->
                        app.assets.open("occasion-library/occasion-${id.value}/$relative")
                    }
                }) {
                    is Result.Success -> Log.i(TAG, "SEED INSTALLED: OccN=${id.value}; token=${result.data.rootToken}")
                    is Result.Failure -> errors += "Occasion ${id.value}: ${result.error.message ?: result.error.code}"
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                errors += "Occasion ${id.value}: ${error.message ?: "Unable to prepare bundled package."}"
            }
        }

        // Keep explicit catalog order, then any independently installed records
        // no longer in that catalog. Failure of one record does not hide others.
        val committed = registry.snapshot()
        val ordered = ids.mapNotNull { id -> committed.firstOrNull { it.revision.occasionId == id.value } } +
            committed.filter { record -> ids.none { it.value == record.revision.occasionId } }
        for (record in ordered) {
            val id = OccasionId(record.revision.occasionId)
            when (val opened = library.admitInstalled(installer, record, storage::open)) {
                is Result.Success -> {
                    mediaResolvers[id] = { session -> installedResolver(record, session) }
                    Log.i(TAG, "RESTORED: OccN=${id.value}; token=${record.rootToken}")
                }
                is Result.Failure -> {
                    errors += "Occasion ${id.value}: ${opened.error.message ?: opened.error.code}"
                    Log.w(TAG, "RESTORE FAILED: OccN=${id.value}; ${opened.error.code}")
                }
            }
        }
    }

    /** Read only authored catalog metadata; no install until the user selects a row. */
    suspend fun manager(
        ids: List<OccasionId>,
        library: LocalOccasionLibrary,
        errors: MutableList<String>
    ): OccasionLibraryManager {
        bootstrapMutex.withLock { cleanupAtColdStart(errors) }
        val catalog = mutableListOf<OccasionCatalogEntry>()
        for (id in ids) {
            try {
                val revision = revision(id)
                val title = withContext(Dispatchers.IO) {
                    val collection = app.assets.open("occasion-library/occasion-${id.value}/content/occasions.json")
                        .bufferedReader(Charsets.UTF_8).use { JSONObject(it.readText()).getJSONArray("items") }
                    require(collection.length() == 1) { "Expected exactly one catalog Occasion." }
                    val item = collection.getJSONObject(0)
                    require(item.getLong("id") == id.value) { "Catalog Occasion ID mismatch." }
                    item.getString("name")
                }
                val bytes = inventory(id).sumOf { it.size }
                catalog += OccasionCatalogEntry(revision, title, byteSize = bytes)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                errors += "Occasion ${id.value}: ${error.message ?: "Catalog unavailable."}"
            }
        }
        return OccasionLibraryManager(registry, installer, library, catalog, storage::open) { entry ->
            val id = OccasionId(entry.revision.occasionId)
            storage.stageFiles(inventory(id)) { relative ->
                app.assets.open("occasion-library/occasion-${id.value}/$relative")
            }
        }
    }

    // Called under the process-wide bootstrap lock, before any reader opens.
    private suspend fun cleanupAtColdStart(errors: MutableList<String>) {
        if (startupCleanupDone) return
        startupCleanupDone = true
        for ((token, result) in installer.cleanupRemovedSnapshots(storage::deleteRemovedSnapshot)) {
            when (result) {
                is Result.Success -> Log.i(TAG, "REMOVED SNAPSHOT CLEANED: token=$token; bytes=${result.data}")
                is Result.Failure -> {
                    Log.w(TAG, "REMOVED SNAPSHOT CLEANUP FAILED: token=$token; ${result.error.code}")
                    errors += "Retired Occasion storage cleanup pending; will retry after restart."
                }
            }
        }
    }

    fun resolverFor(record: InstalledOccasionRecord): (OccasionPackageSession) -> MediaResourceResolver =
        { session -> installedResolver(record, session) }

    private suspend fun revision(id: OccasionId): OccasionPackageRevision = withContext(Dispatchers.IO) {
        val manifest = app.assets.open("occasion-library/occasion-${id.value}/manifest.json")
            .bufferedReader(Charsets.UTF_8).use { JSONObject(it.readText()) }
        val packageId = "org.syriacplatform.preview.occasion${id.value}"
        require(manifest.getString("packageId") == packageId) { "Unexpected bundled package identity." }
        OccasionPackageRevision(packageId, id.value, manifest.getString("contentVersion"))
    }

    private suspend fun inventory(id: OccasionId): List<OccasionSnapshotFile> = withContext(Dispatchers.IO) {
        app.assets.open("occasion-library/inventory-${id.value}.txt")
            .bufferedReader(Charsets.UTF_8).useLines { lines ->
                lines.map { line ->
                    val separator = line.lastIndexOf('\t')
                    require(separator > 0) { "Invalid preview inventory entry." }
                    OccasionSnapshotFile(line.substring(0, separator), line.substring(separator + 1).toLong())
                }.toList()
            }
    }

    private fun installedResolver(record: InstalledOccasionRecord, session: OccasionPackageSession): MediaResourceResolver =
        installedOccasionMediaResolver(storage, record, session)

    companion object {
        // Separate Activity instances must not seed the same document concurrently.
        private val bootstrapMutex = Mutex()
        @Volatile private var instance: AndroidDurableOccasionPreview? = null
        fun get(context: Context): AndroidDurableOccasionPreview =
            instance ?: synchronized(this) {
                instance ?: AndroidDurableOccasionPreview(context.applicationContext).also { instance = it }
            }
        fun managementEnabled(context: Context): Boolean =
            context.assets.list("occasion-library")?.contains("management.txt") == true
        private const val TAG = "OccasionDurablePreview"
        fun enabled(context: Context): Boolean =
            context.assets.list("occasion-library")?.contains("durable.txt") == true
    }
}


internal fun installedOccasionMediaResolver(storage: DirectoryOccasionSnapshotStorage, record: InstalledOccasionRecord, session: OccasionPackageSession): MediaResourceResolver {
    require(record.revision.packageId == session.entry.packageId &&
        record.revision.occasionId == session.entry.occasion.id.value &&
        record.revision.contentVersion == session.entry.contentVersion)
    return object : MediaResourceResolver {
        override fun resolve(mediaAsset: MediaAsset): Result<MediaResource> {
            if (!session.ownsMedia(mediaAsset)) return Result.Failure(PlatformError(
                ErrorCode.ENTITY_NOT_FOUND, "Media is not owned by ${session.entry.packageId}."
            ))
            return try {
                val path = requireNotNull(storage.resolveInstalledMedia(record.rootToken, mediaAsset.path)) {
                    "Installed media is missing."
                }
                Result.Success(MediaResource(mediaAsset.id, Uri.fromFile(path.toFile()).toString()))
            } catch (error: Exception) {
                Result.Failure(PlatformError(ErrorCode.RESOURCE_UNAVAILABLE,
                    "Unable to open installed media: ${mediaAsset.path}", error))
            }
        }
    }
}
