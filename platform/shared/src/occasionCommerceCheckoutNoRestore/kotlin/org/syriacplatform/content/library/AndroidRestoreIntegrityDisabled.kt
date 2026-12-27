package org.syriacplatform.content.library

import android.content.Context

// Legacy network fixture is built without the native Integrity SDK.
internal fun createNativeRestoreIntegrityProvider(context: Context): OccasionRestoreIntegrityTokenProvider =
    error("Restore SDK not included in this variant.")
