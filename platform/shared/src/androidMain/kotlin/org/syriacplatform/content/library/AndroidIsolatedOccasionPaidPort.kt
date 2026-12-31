package org.syriacplatform.content.library

/** Explicit opt-in bridge; no SDK implementation in ordinary Android hosts. */
internal interface AndroidIsolatedOccasionPaidPort : IsolatedOccasionPaidAccess {
    val scope: PaidOccasionInstallationScope
    suspend fun supportsCheckout(target: RemoteOccasionDownloadTarget): Boolean
    suspend fun price(target: RemoteOccasionDownloadTarget): OccasionCheckoutPrice?
    suspend fun launch(quote: OccasionCommerceCheckoutQuote, metadata: OccasionPurchaseMetadata): OccasionCheckoutLaunchOutcome
    suspend fun reconcile(target: RemoteOccasionDownloadTarget, allowEmptyReset: Boolean): OccasionAuthorityOutcome
    suspend fun stage(selection: RemoteOccasionArchiveSelection, stager: RemoteOccasionArchiveStager): StagedOccasionSnapshot
}
