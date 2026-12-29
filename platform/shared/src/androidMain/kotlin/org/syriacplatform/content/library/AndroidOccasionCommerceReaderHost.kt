package org.syriacplatform.content.library

import android.content.Context
import androidx.compose.runtime.Composable
import org.syriacplatform.audio.contracts.MediaResourceResolver
import org.syriacplatform.presentation.library.AndroidOccasionCommerceManagementDialog

/**
 * Bridge from the existing guarded owner to the real Occasions library UI.
 * No new library, installer, entitlement or second source of membership.
 * The production factory is held until its reviewed owner is composed.
 */
class AndroidOccasionCommerceReaderHost private constructor(
    private val runtime: AndroidOccasionCommerceRuntime,
    val library: LocalOccasionLibrary
) {
    /** Serialize with the owner’s mutations before republishing the cover. */
    suspend fun refreshedEntries(): List<OccasionLibraryEntry> =
        runtime.readerIndexEntries()

    suspend fun mediaResolver(session: OccasionPackageSession): MediaResourceResolver =
        runtime.readerMediaResolver(session)

    @Composable
    fun Management(retireContentLeases: suspend () -> Unit, onDismiss: () -> Unit) {
        AndroidOccasionCommerceManagementDialog(runtime, retireContentLeases, onDismiss)
    }

    companion object {
        /** Same reader, only a genuine production owner. No sandbox fallback,
         * enrollment, or checkout enabled here. Startup authenticates stored
         * history (and may fetch signed metadata on an approved first launch). */
        internal suspend fun openReviewedProduction(runtime: AndroidOccasionCommerceRuntime): AndroidOccasionCommerceReaderHost {
            require(runtime.isProduction)
            runtime.start()
            return AndroidOccasionCommerceReaderHost(runtime, runtime.readableLibrary())
        }

        /** Null only when first-run explicit test enrollment is still needed. */
        suspend fun openOfflineIntegration(context: Context, enroll: Boolean): AndroidOccasionCommerceReaderHost? {
            val app = requireNotNull(context.applicationContext)
            require(app.packageName == OCCASION_COMMERCE_READER_TEST_APP && isOfflineCommerceFixtureHost(app))
            val runtime = OfflineCommerceOwner.open(app, enroll) ?: return null
            return AndroidOccasionCommerceReaderHost(runtime, runtime.readableLibrary())
        }
    }
}
