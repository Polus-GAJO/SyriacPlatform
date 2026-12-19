package org.syriacplatform.content.library

/**
 * Last authoritative entitlement decision for one exact logical entitlement and
 * installation context. Persisting/verifying it securely is future work.
 * UNKNOWN is not an affirmative denial; SUSPENDED requires confirmed denial.
 */
enum class PaidEntitlementState { UNKNOWN, OWNED, SUSPENDED }

/**
 * Result of a trusted store/backend reconciliation. A network error, stale or
 * ambiguous inventory, missing account context, and pending payment must NOT
 * be mapped to CONFIRMED_DENIED or CONFIRMED_OWNED.
 */
enum class PaidEntitlementCheck { CONFIRMED_OWNED, CONFIRMED_DENIED, INDETERMINATE }

/**
 * Evidence supplied only after validating the signed device grant and proof
 * of possession of the local protected key for this exact entitlement,
 * application/environment and device. A copied file is not verified evidence.
 * No cryptography, trusted persistence, or native store integration here.
 */
enum class PaidDeviceLicenseStatus { NOT_VERIFIED, VERIFIED_FOR_THIS_INSTALLATION }

fun reconcilePaidEntitlement(
    previous: PaidEntitlementState,
    check: PaidEntitlementCheck
): PaidEntitlementState = when (check) {
    PaidEntitlementCheck.CONFIRMED_OWNED -> PaidEntitlementState.OWNED
    PaidEntitlementCheck.CONFIRMED_DENIED -> PaidEntitlementState.SUSPENDED
    PaidEntitlementCheck.INDETERMINATE -> previous
}

/**
 * No time-based expiry: a verified device grant plus ownership is sufficient
 * for an already installed, otherwise valid snapshot even when offline.
 * This rule is independent of the catalog and registry and cannot authorize
 * any new download, whose authorization is always server-side.
 */
fun canReadInstalledPaidOccasion(
    entitlement: PaidEntitlementState,
    deviceLicense: PaidDeviceLicenseStatus
): Boolean = entitlement == PaidEntitlementState.OWNED &&
    deviceLicense == PaidDeviceLicenseStatus.VERIFIED_FOR_THIS_INSTALLATION
