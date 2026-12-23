package org.syriacplatform.content.library

import android.content.Context
import android.content.pm.ApplicationInfo
import android.system.Os
import android.system.OsConstants
import java.io.FileOutputStream
import java.security.MessageDigest

/** Exact installation-scoped correlation expected by the authority's scope.mjs.
 * This is not a proof of purchase, a Google account identity or a credential. */
internal fun occasionCheckoutCorrelation(scope: PaidOccasionInstallationScope): String {
    val binding = scope.binding
    val product = binding.product
    require(product.channel == DistributionChannel.SANDBOX &&
        product.store == CommerceStore.GOOGLE_PLAY &&
        product.kind == StorePurchaseKind.NON_CONSUMABLE &&
        product.storeAppId == OCCASION_COMMERCE_NETWORK_TEST_APP)
    val input = listOf("SyriacPlatform/Occasions/GooglePlayCheckout/v1",
        product.channel.name, product.store.name, product.storeAppId, product.productId,
        product.kind.name, binding.packageId, binding.occasionId.toString(),
        binding.entitlementId, scope.installationKeyFingerprint).joinToString("\n")
    return entitlementBytesHex(MessageDigest.getInstance("SHA-256").digest(input.encodeToByteArray()))
}

/** A reviewed, explicitly confirmed price; the native port must separately
 * query the exact product/option and reproduce these fields immediately
 * before launch. No offer token is persisted or exposed in UI. */
internal data class OccasionCheckoutPrice(
    val optionId: String,
    val currency: String,
    val micros: Long,
    val formattedPrice: String
) {
    init {
        require(isDistributionIdentifier(optionId) && currency.length == 3 &&
            currency.all { it in 'A'..'Z' } && micros > 0 &&
            formattedPrice.length in 1..128 && formattedPrice.isNotBlank() &&
            formattedPrice.none { it.code in 0..31 || it.code in 127..159 })
    }
}

internal data class OccasionCheckoutApproval(
    val scope: PaidOccasionInstallationScope,
    val price: OccasionCheckoutPrice
)

internal data class OccasionCheckoutOffer(
    val productId: String,
    val price: OccasionCheckoutPrice,
    val oneTime: Boolean,
    val regularBaseOption: Boolean
)

/** Return true only after an irreversible (for this test app's local data)
 * reservation. No release/reset operation. An SDK exception or an ambiguous
 * response must leave the marker, as must process/activity recreation. */
internal fun interface OccasionCheckoutReservation {
    fun reserveOneAttempt(): Boolean
}

internal enum class OccasionCheckoutLaunchOutcome { REFUSED, LAUNCH_INVOCATION_RETURNED, LAUNCH_OUTCOME_UNKNOWN }

/** Prepared native boundary, not yet a BillingClient bridge. The future owner
 * must invoke this on its serialized main/UI path, using fresh complete Play
 * replies, current authenticated catalog metadata and current access, after
 * explicit confirmation of the displayed price by the tester. A global
 * purchase update or a successful launch is not evidence of ownership. */
internal fun invokeOccasionCheckoutOnce(
    approval: OccasionCheckoutApproval,
    metadata: OccasionPurchaseMetadata?,
    access: RemoteOccasionReadAccess,
    inventory: GooglePlayOccasionObservation,
    offer: OccasionCheckoutOffer?,
    reservation: OccasionCheckoutReservation,
    launch: (correlation: String) -> Unit
): OccasionCheckoutLaunchOutcome {
    val scope = approval.scope
    val product = scope.binding.product
    if (product.channel != DistributionChannel.SANDBOX ||
        product.store != CommerceStore.GOOGLE_PLAY ||
        product.kind != StorePurchaseKind.NON_CONSUMABLE ||
        product.storeAppId != OCCASION_COMMERCE_NETWORK_TEST_APP ||
        access != RemoteOccasionReadAccess.UNKNOWN ||
        inventory != GooglePlayOccasionObservation.NoMatchingInventory ||
        offer == null || offer.productId != product.productId ||
        !offer.oneTime || !offer.regularBaseOption || offer.price != approval.price ||
        metadata?.offeredByCatalog != true || metadata.binding != scope.binding) {
        return OccasionCheckoutLaunchOutcome.REFUSED
    }
    val correlation = occasionCheckoutCorrelation(scope)
    val reserved = try { reservation.reserveOneAttempt() } catch (_: Exception) { false }
    if (!reserved) return OccasionCheckoutLaunchOutcome.REFUSED
    // The marker is durable BEFORE any SDK/UI call. Never retry after this point.
    return try {
        launch(correlation)
        OccasionCheckoutLaunchOutcome.LAUNCH_INVOCATION_RETURNED
    } catch (_: Exception) {
        OccasionCheckoutLaunchOutcome.LAUNCH_OUTCOME_UNKNOWN
    }
}

/** Fixed test-app-only, app-wide marker (not per target or activity). Atomic
 * create prevents competing process reservations. Sync both file and directory
 * before reporting success; any failure leaves any created marker in place.
 * This guards normal process restarts, not hostile rollback, a reinstall or
 * clearing app data. It is intentionally not a production recovery policy. */
internal class AndroidOccasionCheckoutReservation(context: Context) : OccasionCheckoutReservation {
    private val app = requireNotNull(context.applicationContext)
    private val root = app.noBackupFilesDir
    private val marker = root.resolve("occasion-checkout-one-attempt-v1")

    init {
        require(app.packageName == OCCASION_COMMERCE_NETWORK_TEST_APP &&
            app.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0)
    }

    // Presentation hint only; reserveOneAttempt remains the atomic gate.
    fun available(): Boolean = root.isDirectory && !marker.exists()

    override fun reserveOneAttempt(): Boolean = try {
        if (!root.isDirectory || !marker.createNewFile()) false
        else {
            FileOutputStream(marker, true).use { it.fd.sync() }
            // Android's public SDK does not expose O_DIRECTORY. Validate the
            // opened descriptor itself before syncing its directory entry.
            val directory = Os.open(root.absolutePath, OsConstants.O_RDONLY, 0)
            try {
                check(OsConstants.S_ISDIR(Os.fstat(directory).st_mode))
                Os.fsync(directory)
            } finally { Os.close(directory) }
            true
        }
    } catch (_: Exception) { false }
}

/** Host-provided reviewed store mapping, never derived from UI input or an
 * untrusted Play response. Price is constrained for the one mock-payment test;
 * even the vendor-formatted label must be freshly read before confirmation. */
internal data class OccasionCheckoutRule(
    val binding: OccasionPurchaseBinding,
    val optionId: String,
    val currency: String,
    val micros: Long
) {
    init {
        val product = binding.product
        require(product.channel == DistributionChannel.SANDBOX &&
            product.store == CommerceStore.GOOGLE_PLAY && product.kind == StorePurchaseKind.NON_CONSUMABLE &&
            product.storeAppId == OCCASION_COMMERCE_NETWORK_TEST_APP &&
            isDistributionIdentifier(optionId) && currency.length == 3 &&
            currency.all { it in 'A'..'Z' } && micros > 0)
    }
    fun matches(price: OccasionCheckoutPrice): Boolean =
        price.optionId == optionId && price.currency == currency && price.micros == micros
}

/** Only an explicitly supplied native test adapter may implement checkout.
 * Ordinary app builds have no implementation. No acknowledgement or consume. */
internal interface AndroidOccasionCheckoutPort {
    fun supports(binding: OccasionPurchaseBinding): Boolean
    suspend fun quote(scope: PaidOccasionInstallationScope): OccasionCheckoutPrice?
    suspend fun launch(approval: OccasionCheckoutApproval, metadata: OccasionPurchaseMetadata,
                       access: RemoteOccasionReadAccess): OccasionCheckoutLaunchOutcome
}

/** Process-local, one confirmation. Never persisted. Target includes exact
 * authenticated catalog generation, and the approval includes priced scope. */
internal class OccasionCommerceCheckoutQuote(
    val target: RemoteOccasionDownloadTarget,
    val approval: OccasionCheckoutApproval
) {
    override fun toString(): String = "OccasionCommerceCheckoutQuote(REDACTED)"
}
