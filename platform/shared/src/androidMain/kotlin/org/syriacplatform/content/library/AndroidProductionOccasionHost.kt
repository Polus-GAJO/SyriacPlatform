package org.syriacplatform.content.library

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import java.security.MessageDigest

/** Reviewed release configuration, compiled into a future owner, NOT data
 * supplied by the server/catalog/user. No real project or signing pins here.
 * The fixture's Cloud project is permanently excluded. */
internal class ProductionOccasionPlayPolicy(
    val cloudProjectNumber: Long,
    allowedVersionCodes: Set<Long>,
    certificateSha256Hex: Set<String>
) {
    private val versions = allowedVersionCodes.toSet()
    private val certificates = certificateSha256Hex.toSet()

    init {
        require(cloudProjectNumber > 0 && cloudProjectNumber != 686953482788L)
        require(versions.size in 1..32 && versions.all { it > 0 })
        require(certificates.size in 1..8 && certificates.all { Regex("[a-f0-9]{64}").matches(it) })
    }

    /** Local defense in depth; never substitutes for server Play Integrity.
     * Exact APK signer set, not an upload key or caller-supplied cert. */
    fun permits(appId: String, debuggable: Boolean, playInstaller: Boolean,
                versionCode: Long, signerDigests: Set<String>): Boolean =
        appId == OCCASION_PRODUCTION_FREE_APP && !debuggable && playInstaller &&
            versionCode in versions && signerDigests == certificates
}

@Suppress("DEPRECATION")
internal fun isReviewedProductionOccasionHost(context: Context, policy: ProductionOccasionPlayPolicy): Boolean = try {
    val app = requireNotNull(context.applicationContext)
    val manager = app.packageManager
    val name = app.packageName
    if (name != OCCASION_PRODUCTION_FREE_APP) false
    else {
        val info = manager.getPackageInfo(name,
            if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES)
        val signatures = if (Build.VERSION.SDK_INT >= 28) info.signingInfo?.apkContentsSigners else info.signatures
        val digests = requireNotNull(signatures).map {
            entitlementBytesHex(MessageDigest.getInstance("SHA-256").digest(it.toByteArray()))
        }
        val version = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
        val installer = if (Build.VERSION.SDK_INT >= 30) manager.getInstallSourceInfo(name).installingPackageName
            else manager.getInstallerPackageName(name)
        digests.size == digests.toSet().size && policy.permits(name,
            app.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0,
            installer == "com.android.vending", version, digests.toSet())
    }
} catch (_: Exception) { false }
