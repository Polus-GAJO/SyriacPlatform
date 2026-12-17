package org.syriacplatform.content.repository

import org.syriacplatform.content.runtime.RuntimeContentStore
import org.syriacplatform.packageformat.models.PackageManifest

/** Only produced by the repository after successful loading and validation. */
internal data class ValidatedPackageSnapshot(
    val manifest: PackageManifest,
    val store: RuntimeContentStore
)
