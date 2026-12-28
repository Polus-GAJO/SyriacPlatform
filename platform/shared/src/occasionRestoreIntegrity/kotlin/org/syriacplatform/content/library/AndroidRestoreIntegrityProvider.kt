package org.syriacplatform.content.library

import android.content.Context
import android.content.pm.ApplicationInfo

/** Public Cloud project number, not a credential or a user-selectable input. */
private const val RESTORE_TEST_PROJECT = 686953482788L

internal fun permitsNativeRestoreIntegrityHost(packageName: String, debuggable: Boolean,
    reviewedInternalHost: Boolean, playInstaller: Boolean): Boolean =
    packageName == OCCASION_COMMERCE_NETWORK_TEST_APP && !debuggable && reviewedInternalHost && playInstaller

/** Only an explicit reviewed restore test host may instantiate this adapter.
 * The ordinary v3 test and regular applications never call this factory.
 * Installer attribution here is merely a local gate; Google signs the
 * verdict and the server independently verifies it. */
@Suppress("DEPRECATION")
internal fun createNativeRestoreIntegrityProvider(context: Context): OccasionRestoreIntegrityTokenProvider {
    val app = requireNotNull(context.applicationContext)
    fun admitted(): Boolean = try {
        permitsNativeRestoreIntegrityHost(app.packageName,
            app.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0,
            isNetworkCommerceFixtureHost(app),
            app.packageManager.getInstallerPackageName(app.packageName) == "com.android.vending")
    } catch (_: Exception) { false }
    return createStandardOccasionIntegrityProvider(app, RESTORE_TEST_PROJECT, ::admitted)
}
