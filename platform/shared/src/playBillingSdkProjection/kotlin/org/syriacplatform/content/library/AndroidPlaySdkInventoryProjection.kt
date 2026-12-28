package org.syriacplatform.content.library

import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.Purchase

/** Use only typed response categories, never SDK debug messages. Unknown is indeterminate. */
internal fun mapPlayReadOnlyResponse(code: Int): GooglePlayOccasionResponseCode = when (code) {
    BillingClient.BillingResponseCode.OK -> GooglePlayOccasionResponseCode.OK
    BillingClient.BillingResponseCode.USER_CANCELED -> GooglePlayOccasionResponseCode.USER_CANCELED
    BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> GooglePlayOccasionResponseCode.ITEM_ALREADY_OWNED
    BillingClient.BillingResponseCode.ITEM_UNAVAILABLE -> GooglePlayOccasionResponseCode.ITEM_UNAVAILABLE
    BillingClient.BillingResponseCode.SERVICE_DISCONNECTED -> GooglePlayOccasionResponseCode.SERVICE_DISCONNECTED
    BillingClient.BillingResponseCode.SERVICE_UNAVAILABLE -> GooglePlayOccasionResponseCode.SERVICE_UNAVAILABLE
    BillingClient.BillingResponseCode.BILLING_UNAVAILABLE -> GooglePlayOccasionResponseCode.BILLING_UNAVAILABLE
    BillingClient.BillingResponseCode.NETWORK_ERROR -> GooglePlayOccasionResponseCode.NETWORK_ERROR
    else -> GooglePlayOccasionResponseCode.OTHER_ERROR
}

/** Copy only bounded SDK projections; no raw response, SDK objects or offer tokens retained. */
internal fun projectSdkInventory(rows: List<Purchase>): List<GooglePlayOccasionReportedPurchase>? {
    if (rows.size > 256) return null
    return try {
        val result = ArrayList<GooglePlayOccasionReportedPurchase>(rows.size)
        for (row in rows) {
            val products = row.products
            val token = row.purchaseToken
            if (products.size !in 1..16 || token.length !in 1..4096 ||
                products.any { it.length !in 1..256 }) return null
            val state = when (row.purchaseState) {
                Purchase.PurchaseState.PURCHASED -> GooglePlayOccasionPurchaseState.PURCHASED
                Purchase.PurchaseState.PENDING -> GooglePlayOccasionPurchaseState.PENDING
                else -> GooglePlayOccasionPurchaseState.UNSPECIFIED
            }
            result.add(GooglePlayOccasionReportedPurchase(products, token, state, row.isAcknowledged))
        }
        result
    } catch (_: Exception) { null }
}

