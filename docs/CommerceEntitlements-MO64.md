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

## MO.6.4B.1 — Author test acceptance (2026-12-20)

Author reported `BUILD SUCCESSFUL in 2m 49s` (33 actionable tasks, 14
executed, 19 up-to-date) at the B.1 checkpoint `969a306`. Six explicit
new test markers:

- OCCASION COMMERCE STABLE STORE / REVISION MAPPINGS OK
- OCCASION COMMERCE OWNED / OFFLINE / REVISION INDEPENDENCE OK
- OCCASION COMMERCE FREE / WITHDRAWN / UNSUPPORTED SUBSCRIPTION OK
- OCCASION COMMERCE CROSS STORE / APP / CHANNEL / DEVICE REFUSED
- OCCASION COMMERCE NO OFFLINE / PENDING / UNVERIFIED OWNERSHIP OK
- OCCASION COMMERCE REVOCATION / ROLLBACK / VERIFIED RESTORE OK

Reported same-run remote archive, catalog, exact HTTPS grant, installer,
management, Worker grant and Worker transport tests also passed. Accept
B.1 at the host-model scope. No paid device, store, persistence or backend
validation implied.

## MO.6.4B.2(a) — Authenticated decision and request binding

Split B.2 into an independently testable signature/request gate (a) and
protected installation key/durable decision lifecycle (b, possibly further
subdivided). Keep the existing B.1 structural model independent and do
not construct its license evidence from a signed decision alone.

### Entitlement authority protocol v1 (isolated implementation)

Use ECDSA P-256 with SHA-256 and ASN.1 DER signature, as in the existing
catalog verification primitive, but with a separate entitlement authority
key set and domain. The trusted app configuration chooses keys for its
expected channel; no key supplied by the transport becomes trusted. The
adapter takes dedicated pins and has no real pins or runtime wiring. Android
JCA verifies the P-256 key and signature; iOS adapter is later work.

The signed input is the ASCII domain line
`SyriacPlatform/Occasions/EntitlementDecision/v1`, channel name line, key
ID line, each terminated by LF, followed by the exact payload. Key ID is
1–64 ASCII letters/digits/underscore/hyphen. Payload is a canonical ASCII
record (13 LF-separated fields, no final LF, max 2048 bytes); signature
bounded to 8–80 bytes and cryptographically verified before decoding:

```text
1
SANDBOX
GOOGLE_PLAY
org.syriacplatform.commerce.fixture
fixture_occasion_370
NON_CONSUMABLE
org.syriacplatform.sandbox.occasion.370
370
fixture-right-370
sha256:aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa
1
CONFIRMED_OWNED
bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb
```

Fields: schema version, distribution channel, store, store app ID,
product ID, purchase kind, package ID, positive Occasion ID, entitlement
ID, installation public-key fingerprint, positive decision sequence,
confirmed aggregate verdict, 32-byte nonce (64 lowercase hexadecimal
characters). Integers must be positive canonical decimal; unsupported
verdicts including INDETERMINATE and unsupported purchase kinds are refused.
No price, version of content, store token, personal data or clock expiry.
The fixture is not a real product/right/key. The code reconstructs expected
canonical bytes from the trusted expected scope and parsed sequence, verdict
and nonce, and requires exact equality, rejecting alternate encodings,
extra fields, whitespace, malformed UTF-8 and any scope mismatch.

The authenticated object is privately constructed only after signature and
scope checking; it retains defensive copies of original signed bytes for a
future persistence adapter. An authentic record alone is not guaranteed
fresh; offline authenticity does not create a right. Online use requires
an `OccasionEntitlementRequest` with a new cryptographically random nonce
chosen by the trusted platform (generation not yet wired). It accepts only
its exact nonce, consumes the in-memory request on every attempted response,
and supports cancellation. A request must never be reused or concurrently
owned. This is online response binding, not a server-side nonce issuance or
replay database, and not device proof. If a previous authenticated record
is supplied, reject lower sequence or a contradictory verdict at the same
sequence; same decision at equal sequence may be freshly signed with a new
nonce. The previous record is not changed on rejection. This relies on the
caller supplying the actual last accepted protected record, not arbitrary
fresh or stale cached state. Server must check current rights before signing,
not return a fresh nonce on an outdated decision. Wire transport/envelope,
key rotation, backend freshness, secure nonce generation, private-key proof,
trusted first enrollment, revalidation scheduler and atomic persistent
anti-rollback state are not implemented in (a). A freshly constructed
request or a verified historical signature cannot by itself defeat restored
old local state. No wall-clock expiration for existing non-consumables.

### Host tests and next gate

`AuthenticatedOccasionEntitlementTest` uses ephemeral P-256 keys, independent
literal wire and JCA signing fixtures, no real data or remote network:

- canonical wire, true signature, defensive copies, no read authorization;
- tampering, unknown/wrong pin, cross-purpose/channel signatures, wrong curve;
- all exact scope boundaries even with trusted signer;
- signed malformed/noncanonical/oversized inputs;
- exact request nonce, replay, cancellation, and random nonce fixture;
- authenticated denial, rollback, equal sequence conflict, fresh restore.

Run the existing opt-in remote contract test group:

```powershell
cd D:\SyriacPlatform
git pull --ff-only origin feature/occasions-library
cd platform
.\gradlew.bat :shared:testAndroidHostTest -PremoteCatalogContractTest=true --console=plain
```

No Windows/Kotlin/Gradle compilation was performed by the coding agent;
test and author acceptance remain pending. Next B.2(b): actual local
protected-key proof-of-possession adapter and secure decision persistence
protocol, with loss/copy/replay/corruption and restart cases. No actual
rights granted, application wiring, store product, real purchase or
Cloudflare change in B.2(a).

JCA verification reference: https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/security/Signature.html;
public key encoding reference: https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/security/spec/X509EncodedKeySpec.html.

## MO.6.4B.2(a) — Author host acceptance (2026-12-20)

At `ae44cff` the author reported BUILD SUCCESSFUL in 1m 49s (33 tasks,
7 executed, 26 up-to-date). All six new markers:

- SIGNED ENTITLEMENT TAMPER / PIN / DOMAIN / CURVE REFUSED
- SIGNED ENTITLEMENT EXACT WIRE / AUTHENTIC / NO READ AUTHORIZATION OK
- SIGNED ENTITLEMENT DENIAL / SEQUENCE / FRESH RESTORE OK
- SIGNED ENTITLEMENT FRESH NONCE / REPLAY / CANCELLATION OK
- SIGNED ENTITLEMENT MALFORMED / NONCANONICAL / BOUNDS REFUSED
- SIGNED ENTITLEMENT ALL SCOPE BOUNDARIES REFUSED

Reported signed catalog, commerce, archives, remote catalog, HTTPS grant,
installer/management, Worker grant and transport tests also passed.
Accept B.2(a) in the shared/Android host signature/request scope alone.

## MO.6.4B.2(b.1) — Isolated local installation key proof

Subdivide B.2(b) into (b.1) protected key interface, local proof and
Android adapter, and (b.2) durable current-decision lifecycle. The latter
must precede any read/download authorization; separately verify physical
key handling in the isolated Android sandbox. No real app integration.

The installation identity is SHA-256 of canonical DER SubjectPublicKeyInfo
for the P-256 named curve (id-ecPublicKey and prime256v1/secp256r1 OIDs,
uncompressed SEC1 point 04 plus X and Y, each 32 bytes). Canonical SPKI
length is 91 bytes and the first 27 are hex
`3059301306072a8648ce3d020106082a8648ce3d03010703420004`.
No trailing bytes, alternate curve or alternate encoding; the platform
uses its cryptographic key parser and SHA-256, formatting the fingerprint
as `sha256:` plus 64 lowercase hex digits. iOS must use the same canonical
representation later (not its raw point bytes or device ID).

`VerifiedOccasionInstallationProof.verify` takes the trusted expected
installation scope, authentic authority statement, local signing key handle
and trusted platform crypto. Require exact scope and CONFIRMED_OWNED,
then compare the fingerprint of the local public key. Missing, different,
invalid or inaccessible keys cannot make positive evidence. A fresh 32-byte
local random challenge is generated *inside* each evaluation; signer receives
only a defensive copy of the message; verify its DER P-256/SHA-256 signature
against the checked public key. This proves possession, not just knowledge
of the public key/fingerprint. Proof domain is ASCII:

```text
SyriacPlatform/Occasions/InstallationProof/v1
<32-byte random challenge as 64 lowercase hex digits>
<exact B.2(a) authority signing input (domain, channel, key ID, payload)>
```

Each of the first two lines ends in LF; append exact authority signing input,
including the original online request nonce. The local challenge is distinct
from the response nonce, and is not server-side device authentication or
attestation. No proof bytes from the network are accepted; the signer receives
a fresh challenge for every evaluation. An in-memory proof has exact statement
identity (decision, authority key ID and request nonce), cannot be serialized
as durable entitlement, and is not evidence of freshness or durable ordering.
Never grant read access from it alone, and do not issue B.1 license evidence
in this stage. Confirmed denial requires no positive proof and is handled
by the future current-decision coordinator. No account ID or clock dependency.

Android implementation uses the existing JCA primitives and AndroidKeyStore
(min SDK already 26). `AndroidOccasionInstallationKeys` separates initial
`createNew` from `openExisting`; the latter may return absent or fail but
never generates a substitute. Create refuses an existing alias including an
unreadable entry, uses EC P-256, purpose SIGN, SHA-256, no user-authentication
prompt, and checks non-exportable private key representation on read. Separate
app-UID-scoped SANDBOX and PRODUCTION aliases, single-process synchronized
creation. No key import/export, software fallback, replacement or deletion.
No installation key is actually created by this checkpoint. The future trusted
coordinator must distinguish first enrollment from lost keys and restored
records, prevent concurrent/multiprocess enrollment, re-open the key for
fresh proofs, and never auto-enroll on corrupt or missing decision records.
Non-exportability is an AndroidKeyStore contract, not proof of hardware
backing, attestation or compromised-device resistance. Actual physical device
including key-loss/restart/backup behavior remains a separate test. Apple
native key adapter and canonical key conversion remain later work.

### Host tests / next gate

`OccasionInstallationProofTest` uses ephemeral software JCA key pairs and
real signatures: canonical fingerprint and independent domain encoding;
copied statement/public key and mismatched private key; fresh challenge,
replay and mutation refusal; unavailable/failed key, denial and wrong scope;
malformed encoding/wrong curve/signature bounds; exact statement scope,
sequence and nonce matching. No AndroidKeyStore call is executed by host
tests. Independent scratch Python/OpenSSL verification confirmed canonical
91-byte DER SPKI prefix, ECDSA signature and changed-challenge rejection;
this is not an Android or Kotlin build. No production keys or credentials.

```powershell
cd D:\SyriacPlatform
git pull --ff-only origin feature/occasions-library
cd platform
.\gradlew.bat :shared:testAndroidHostTest -PremoteCatalogContractTest=true --console=plain
```

Windows Kotlin compilation and author host acceptance are pending. Next
B.2(b.2): design trusted durable monotonic decision storage (including
signed denial tombstones), atomic persistence, consistency/rollback and
restart/corruption tests with fail-closed handling for unknown/lost state.
A fully restored old private app state cannot be assumed detectable using
only a static keystore key; specify platform limitations and require fresh
online enrollment/revalidation when state cannot be trusted. Keep paid
runtime disabled until secure state integration and real-device verification.

Reference: https://developer.android.com/reference/android/security/keystore/KeyGenParameterSpec
and https://developer.android.com/privacy-and-security/keystore.
