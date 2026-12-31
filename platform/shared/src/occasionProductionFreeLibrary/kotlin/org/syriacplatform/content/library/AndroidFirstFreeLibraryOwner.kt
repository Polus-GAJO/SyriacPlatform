package org.syriacplatform.content.library

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

// Proposed fixed service identities. Neither endpoint is deployed by this
// compile-only source. Bind/verify both exact HTTPS origins before packaging.
private const val CATALOG_HOST = "syriac-occasion-library-catalog-879756913301.europe-west1.run.app"
private const val AUTHORITY_HOST = "syriac-occasion-library-free-879756913301.europe-west1.run.app"
private const val R2_HOST = "fd9f2e4fe4c195f9cd5d08340037b5e0.r2.cloudflarestorage.com"

// Exact current local APK signer observed on the known internal test phone.
// Google server admission separately checks the genuine complete three-cert set.
// V5 is the reviewed presentation-only in-place update. This local check
// admits the same Play signer and preserves the stored installation identity;
// V6 adds the store permission only; no paid runtime or remote admission
// change. V4/V5 remain the earlier local identities without Billing.
private val playPolicy = ProductionOccasionPlayPolicy(879756913301L, setOf(4L, 5L, 6L),
    setOf("67d09e9e0fc712590f19ed7a1da629e68f5af3994d5384b8a4ae85c3c3d76fae"))

@Suppress("DEPRECATION")
private fun checkedApp(context: Context): Context =
    requireNotNull(context.applicationContext).also {
        require(isReviewedProductionOccasionHost(it, playPolicy))
        val info = it.packageManager.getPackageInfo(it.packageName, PackageManager.GET_PERMISSIONS)
        val version = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
        val billingDeclared = info.requestedPermissions?.contains("com.android.vending.BILLING") == true
        require(billingDeclared == (version == 6L))
        if (version != 6L) {
            require(it.checkSelfPermission("com.android.vending.BILLING") != PackageManager.PERMISSION_GRANTED)
        }
        // Only the declaration is required on V6: offline reading must not
        // depend on the Play service being available. All paid ports stay null.
    }

/** Returns only the PUBLIC fingerprint, never a key, token or proof file.
 * Only an explicit first action can create the durable local identity. */
fun firstFreeLibraryInstallationId(context: Context, explicitEnrollment: Boolean): String? =
    AndroidProductionInstallationEnrollment.prepare(checkedApp(context), playPolicy, explicitEnrollment)

/** One retained real reader. Stored history/installed free content loads offline.
 * The first metadata fetch is separate from the server admission for download.
 * No receipt pin, price inventory, paid transport, checkout or restore. */
suspend fun openFirstFreeLibraryReader(context: Context): AndroidOccasionCommerceReaderHost {
    val app = checkedApp(context)
    requireNotNull(firstFreeLibraryInstallationId(app, explicitEnrollment = false))
    val integrity = createStandardOccasionIntegrityProvider(app, playPolicy.cloudProjectNumber) {
        isReviewedProductionOccasionHost(app, playPolicy)
    }
    val production = AndroidProductionOccasionRuntimeConfig(
        app, playPolicy, 1L, CATALOG_HOST, AUTHORITY_HOST, R2_HOST,
        receiptSpki = null, receiptSpkiSha256 = null, inventory = { null },
        integrity = integrity, priceReader = null, checkoutPort = null, firstFreeOnly = true
    )
    return AndroidOccasionCommerceReaderHost.openReviewedProduction(
        AndroidOccasionCommerceRuntime(app, OCCASION_PRODUCTION_FREE_APP, publisher = null,
            decisionVerifier = null, initialCatalogSequence = 1, minimumCurrentSequence = 1,
            network = null, production = production) { _, _ -> error("No bundled archive fallback.") }
    )
}

// Separate V7-only composition; the V4–V6 launcher above does not call it.
// The deployment must provision and verify this dedicated origin, an
// independent receipt key and a finite lease BEFORE building a candidate.
private const val INTERNAL_PAID_HOST = "syriac-occasion-library-paid-test-879756913301.europe-west1.run.app"
private const val INTERNAL_PAID_TESTER = "sha256:8036d66ecd68bd6a80b5ef403a59f2055fd6b3e7fefe2f8b97e7a06e58c4627c"

/** Same package, existing key, signed history, registry and actual reader.
 * Explicit public key pin and lease (no default, enrollment or new storage
 * root). The caller supplies the currently foreground activity, not a
 * captured activity from a previous configuration. The V6 entrypoint is
 * unchanged. Expired test access refuses 379 without losing stored free 370.
 */
@Suppress("DEPRECATION")
suspend fun openInternalPaidLibraryReader(
    context: Context,
    receiptSpki: ByteArray,
    receiptPin: String,
    leaseExpiresAtMs: Long,
    currentActivity: () -> android.app.Activity?
): AndroidOccasionCommerceReaderHost {
    val app = requireNotNull(context.applicationContext)
    val testPolicy = ProductionOccasionPlayPolicy(879756913301L, setOf(7L),
        setOf("67d09e9e0fc712590f19ed7a1da629e68f5af3994d5384b8a4ae85c3c3d76fae"))
    require(isReviewedProductionOccasionHost(app, testPolicy))
    val info = app.packageManager.getPackageInfo(app.packageName, PackageManager.GET_PERMISSIONS)
    require(info.requestedPermissions?.contains("com.android.vending.BILLING") == true)
    require(AndroidProductionInstallationEnrollment.prepare(app, testPolicy, false) == INTERNAL_PAID_TESTER)
    val pin = receiptSpki.copyOf()
    val integrity = createStandardOccasionIntegrityProvider(app, testPolicy.cloudProjectNumber) {
        isReviewedProductionOccasionHost(app, testPolicy)
    }
    val production = AndroidProductionOccasionRuntimeConfig(
        app, testPolicy, 1L, CATALOG_HOST, AUTHORITY_HOST, R2_HOST,
        receiptSpki = null, receiptSpkiSha256 = null, inventory = { null },
        integrity = integrity, priceReader = null, checkoutPort = null, firstFreeOnly = true,
        isolatedPaidFactory = { currentTarget ->
            AndroidInternalTestOccasionPaidPort(app, testPolicy, INTERNAL_PAID_TESTER, pin, receiptPin,
                leaseExpiresAtMs, currentTarget, AndroidOccasionCommerceHttps(INTERNAL_PAID_HOST).internalTestEndpoint(),
                currentActivity)
        }
    )
    return AndroidOccasionCommerceReaderHost.openReviewedProduction(
        AndroidOccasionCommerceRuntime(app, OCCASION_PRODUCTION_FREE_APP, publisher = null,
            decisionVerifier = null, initialCatalogSequence = 1, minimumCurrentSequence = 1,
            network = null, production = production) { _, _ -> error("No bundled archive fallback.") }
    )
}
