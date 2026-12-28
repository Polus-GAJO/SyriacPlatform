package org.syriacplatform.content.library

import android.content.Context
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.QueryPurchasesParams
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Production-only read port; constructed only in the guarded native owner.
 * Build a native client only after fresh online installation admission in
 * the runtime and a matching local pin. No purchase UI, SDK writes or retries.
 * Reported acknowledgment is an untrusted hint until server verification. */
internal class AndroidProductionOccasionInventory(context: Context, policy: ProductionOccasionPlayPolicy) {
    private val app = requireNotNull(context.applicationContext)
    private val reader = ProductionOccasionInventoryReader(
        { scope -> withContext(Dispatchers.IO) {
            AndroidProductionInstallationEnrollment.hasPinnedIdentity(app, policy, scope.installationKeyFingerprint)
        } },
        ProductionPlayInventoryFactory { invalidated ->
            NativeProductionInventorySession(app, invalidated)
        })

    suspend fun candidate(scope: PaidOccasionInstallationScope): GooglePlayOccasionVerificationCandidate? =
        withContext(Dispatchers.Main.immediate) { reader.candidate(scope) }

    suspend fun observe(scope: PaidOccasionInstallationScope): GooglePlayOccasionObservation? =
        withContext(Dispatchers.Main.immediate) { reader.observe(scope) }
}

private class NativeProductionInventorySession(context: Context, invalidated: () -> Unit) : ProductionPlayInventorySession {
    private val client = BillingClient.newBuilder(context)
        .setListener { _, _ -> invalidated() }
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
        .build()

    override fun connect(setup: (GooglePlayOccasionResponseCode) -> Unit, disconnected: () -> Unit) {
        client.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) = setup(mapPlayReadOnlyResponse(result.responseCode))
            override fun onBillingServiceDisconnected() = disconnected()
        })
    }

    override fun query(result: (GooglePlayOccasionResponseCode, List<GooglePlayOccasionReportedPurchase>?) -> Unit) {
        val params = QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build()
        client.queryPurchasesAsync(params) { status, rows ->
            val code = mapPlayReadOnlyResponse(status.responseCode)
            result(code, if (code == GooglePlayOccasionResponseCode.OK) projectSdkInventory(rows) else null)
        }
    }

    override fun close() = client.endConnection()
}
