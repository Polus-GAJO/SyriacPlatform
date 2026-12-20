# MO.6.4 — Commerce and durable Occasion entitlements

## MO.6.4A — Author-approved design (2026-12-20)

The author reviewed the purchase/restoration model, offline and multi-device
trade-offs, and the long-term funding discussion and agreed to proceed with
the recommendations. This approves the design direction, not store products,
prices, a production entitlement service or a release.

### Sustainable commercial model

- Occasions: free base installation; separately free or paid rites. Paid rites
  are non-consumable, one-time purchases; a valid right includes re-download
  and manual updates of that rite without another payment. Do not sell a new
  product for each editorial revision. Access type conversion, withdrawal
  conditions and commercial terms need a separate decision; never silently
  erase a previously granted right.
- Shhimo: the separate annual subscription direction remains intended, with
  its own policy for continuous value, renewal and expiry. Do not reuse the
  non-consumable perpetual offline policy for an expiring subscription.
- Occasions: an optional annual all-library access pass is a future
  sustainability option, not an active product or a decision to replace the
  individual purchases. If pursued, separately specify covered content, price,
  renewal, offline validity and overlapping rights; ending a pass must never
  cancel an independently owned rite. Beth Gazo's commercial model remains
  open. Tahra stays free and is not changed here.
- No actual price, new store product, subscription term, sale or launch is
  approved. Model recurring income and actual editorial/recording costs
  separately; there are no SyriacPlatform conversion/renewal measurements
  yet. Review financial sustainability using measured costs and usage before
  setting prices. Store price presentation must come from the official store.

### Identity and authority boundaries

Keep distinct (1) the signed catalog and exact immutable artifact target,
(2) stable logical entitlement (package ID, Occasion ID, entitlement ID),
(3) store-specific commercial product (store, app ID, environment, product
ID and purchase kind), (4) verified store transaction/ownership, (5) a
device-installation-bound license, (6) actual installed content registry,
and (7) a short-lived exact-target R2 download grant. Local installation,
catalog metadata, a purchase callback, a password, a cached URL or a
copied license file is not proof of ownership. Catalog withdrawal/omission
is not itself revocation. The installed revision can change independently
of the right. Use the existing authenticated catalog and archive-validation
pipeline, keeping content updates manual.

Start without a separate SyriacPlatform end-user account, email/password or
cross-store identity service. Official Google Play Billing and Apple StoreKit
adapters supply store evidence to a trusted backend. Verify proof using the
official platform API/cryptography on the server, including correct app,
product, environment and transaction state. Use idempotent reconciliation,
transaction uniqueness, verified event ordering and aggregate effective
rights (do not revoke a right merely because one of multiple legitimate
sources was revoked). Do not grant pending purchases. Acknowledge a
verified and durably delivered Google non-consumable right within the
applicable store deadline; never consume it. Finish a verified Apple
transaction after delivering the right durably. The download does not
need to have finished first.

Backend direction: an isolated Cloudflare Worker entitlement service,
D1 for purchase/entitlement/installation/license decision records, private
R2 for content only. D1 is not the author database; store only the minimum
necessary identifiers and protected purchase proof, with restricted access,
retention and secret handling. No account passwords, store signing keys,
R2 credentials or operator tokens in release clients. Actual schema,
signing keys, logging/redaction, idempotency and race handling require
review and tests. Do not deploy or create resources yet. The current
sandbox operator-token flow must never become the production authority.

### Restore, device changes and offline use

- A store-proven right can be restored by explicit Restore Purchases and
  reconciled opportunistically when connected, without purchasing again.
  Reinstall/phone change on the same store gets a newly verified license
  for the new installation; it is not a transfer of a local file.
- Allow legitimate multiple-device use of a verified store right; no
  arbitrary fixed device count at launch. Do not automatically transfer
  ownership between Google Play and Apple App Store. A user may own
  the same logical rite via either store, but each proof is scoped to
  its own store/app/environment. Cross-store portability, family-sharing
  rules, abuse controls and account linking require explicit later review.
- Bind a signed local license to a protected, preferably non-exportable
  installation key with proof of possession. Android Keystore and iOS
  Keychain/Secure Enclave as supported, backup exclusion and secure/atomic
  decision persistence are implementation requirements. Do not derive
  ownership from a device ID, device-copy, or a user-settable clock.
- An already verified non-consumable license and otherwise valid installed
  package may be used offline indefinitely with no calendar expiry. On
  connectivity, reconcile against trusted current store/backend evidence.
  Network failure, pending payment, ambiguous inventory or an uncertain
  account context are indeterminate: preserve the last authoritative
  decision, but never establish new ownership or grant a new download
  on that basis. Do not assume the OS exposes a reliable store-account ID.
- Confirmed refund, revocation or authoritative loss of applicable
  ownership suspends access; do not silently delete installed files,
  favorites or settings. Verified restoration can reactivate access.
  Persist the highest accepted authoritative decision sequence per scope,
  including a denial, so older positive evidence cannot reverse it.
  Exact account-context and multi-purchase reconciliation will need
  platform-specific validation. Revalidation should not auto-update content.
- Unlimited offline use entails a residual delay for detecting revocation
  on a disconnected device. Protected keys reduce casual copying but do
  not provide absolute DRM against compromised devices or authorized
  users sharing their store account. No promise of immediate revocation
  without a connection.

### MO.6.4B.1 — Shared pure model (implementation submitted; test gate pending)

Add internal commonMain commerce vocabulary and a structural mapping
from an already authenticated catalog to a store product. Only
NON_CONSUMABLE Occasion bindings are supported. SUBSCRIPTION is a reserved
kind, intentionally rejected by this binding; it grants no access.
Withdrawn entries retain their identity but are not offered. Free and
missing store mappings do not generate paid products.

Add a per-installation decision scope (logical and store binding plus
SHA-256 public-key fingerprint), positive sequence and confirmed owned/
denied state. A positive decision needs matching verified license evidence;
a denial accepts no license. An unavailable/indeterminate reconciliation
returns the prior immutable record. Reject older/conflicting decisions,
wrong store/app/channel/product/entitlement/package/occasion/key and
wrong-sequence license evidence. Read only already installed valid
content of that logical identity with current positive evidence; never
use this function to authorize installation or download.

These are pure models, not cryptographic evidence types or a trusted
runtime boundary. The evidence objects are explicitly placeholders
for later verification; constructing them does not verify any signature.
Anti-rollback is relative to a supplied previous record, not durable
rollback resistance. No runtime use, serialization, store SDK, local
key storage, backend, subscription, UI change or product publication
in B.1. Existing sandbox/free/ordinary apps are unchanged.

Six common tests cover stable mappings across revision, unavailable
offers, unsupported subscriptions, refusal of missing/indeterminate
evidence, existing installed access independent of revision, exact
scope boundaries, denial/rollback and verified restore. Included in
the existing opt-in remote catalog host test group:

```powershell
cd D:\SyriacPlatform
git pull --ff-only origin feature/occasions-library
cd platform
.\gradlew.bat :shared:testAndroidHostTest -PremoteCatalogContractTest=true --console=plain
```

Windows compilation and test results are pending author execution.
Proceed after the gate passes.

### Proposed next implementation gates (refine after B.1)

- B.2: signed entitlement/installation-license protocol, verification and
  durable monotonic decision record, platform-protected key interfaces,
  negative tests (tampering, replay, scope and corrupt persistence).
- C: isolated Google Play one-time purchase/restore adapter and test
  flows; no production product or actual payment without explicit approval.
- D: isolated server-side validation and ledger/decision issuance, including
  notifications and revocation, authenticated exact-target paid grants;
  coordinate with C in local/fake and store test environments before live
  acceptance. Server verification must precede any actual paid grant.
- E: Apple StoreKit adapter and platform key integration when the iOS
  environment is available. Shared domain logic stays common.
- MO.6.5: independent Android/iOS, multi-package, update, restore,
  refund/denial, offline and account/device-change acceptance. Separate
  release checklist, cost/price review and explicit publication approval.

### Official references for the implementation stages

- [Google Play Billing integration](https://developer.android.com/google/play/billing/integrate)
- [Google Play one-time purchase lifecycle](https://developer.android.com/google/play/billing/lifecycle/one-time)
- [Google Play Billing security](https://developer.android.com/google/play/billing/security)
- [Google Play Billing testing](https://developer.android.com/google/play/billing/test)
- [Android Keystore](https://developer.android.com/privacy-and-security/keystore)
- [Android backup](https://developer.android.com/identity/data/autobackup)
- [Apple StoreKit Transaction](https://developer.apple.com/documentation/storekit/transaction)
- [Apple current entitlements](https://developer.apple.com/documentation/storekit/transaction/currententitlements)
- [Apple restore / AppStore.sync](https://developer.apple.com/documentation/storekit/appstore/sync())
- [Apple device-only Keychain accessibility](https://developer.apple.com/documentation/security/ksecattraccessiblewhenunlockedthisdeviceonly)
- [App Store Review Guidelines](https://developer.apple.com/app-store/review/guidelines/)
- [Cloudflare D1 Worker API](https://developers.cloudflare.com/d1/worker-api/d1-database/)
