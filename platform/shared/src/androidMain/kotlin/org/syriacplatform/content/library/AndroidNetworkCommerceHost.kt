package org.syriacplatform.content.library

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager

private const val NETWORK_RELEASE_MARKER = "org.syriacplatform.sandbox.commerce.INTERNAL_TEST_RELEASE"

// Package and variant isolation, not a store authenticity or payment proof.
// A nondebug host additionally needs the dedicated internal-bundle marker
// and Play installer attribution. The server's independent test gates remain.
internal fun isNetworkCommerceFixtureHost(packageName: String, debuggable: Boolean,
    internalRelease: Boolean, playInstaller: Boolean): Boolean =
    packageName == OCCASION_COMMERCE_NETWORK_TEST_APP &&
        (debuggable || (internalRelease && playInstaller))

@Suppress("DEPRECATION")
internal fun isNetworkCommerceFixtureHost(context: Context): Boolean {
    val app = context.applicationContext
    if (app.packageName != OCCASION_COMMERCE_NETWORK_TEST_APP) return false
    val debug = app.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
    if (debug) return true
    return try {
        val metadata = app.packageManager.getApplicationInfo(app.packageName, PackageManager.GET_META_DATA).metaData
        isNetworkCommerceFixtureHost(app.packageName, false,
            metadata?.getBoolean(NETWORK_RELEASE_MARKER, false) == true,
            app.packageManager.getInstallerPackageName(app.packageName) == "com.android.vending")
    } catch (_: Exception) { false }
}
