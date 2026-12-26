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

## MO.6.4B.2(b.1) — Author host acceptance (2026-12-20)

At `ff64da4` author reported BUILD SUCCESSFUL in 1m 13s (33 tasks,
7 executed, 26 up-to-date). All six explicit new test markers:

- INSTALLATION PROOF CANONICAL FINGERPRINT / REAL SIGNATURE / NO READ AUTHORIZATION OK
- INSTALLATION PROOF KEY ENCODING / CURVE / SIGNATURE BOUNDS REFUSED
- INSTALLATION PROOF LOST KEY / SIGNER FAILURE / DENIAL / SCOPE REFUSED
- INSTALLATION PROOF EXACT AUTHORITY STATEMENT / SEQUENCE / NONCE OK
- INSTALLATION PROOF COPIED LICENSE / PUBLIC KEY / WRONG PRIVATE KEY REFUSED
- INSTALLATION PROOF FRESH CHALLENGE / REPLAY / MUTATED INPUT REFUSED

Reported same-run archive, remote catalog, HTTPS grant, installer/management,
Worker grant and transport cases also passed. Accept host cryptographic proof
only; the AndroidKeyStore adapter itself still needs an actual isolated device
exercise.

## MO.6.4B.2(b.2) — Durable decision lifecycle, isolated host-test gate

### Design / exact storage

Separate from installed-content registry and publisher catalog. One
serialized coordinator/process owner per exact stable non-consumable scope
(app, store, environment, product, package, Occasion, entitlement, key
fingerprint). No receipt, R2 token, account ID, price or contents in storage.
Store only bounded canonical envelope: four ASCII LF-separated lines, no
trailing LF (version 1, authority key ID, lowercase hex exact signed payload,
lowercase hex original signature). Maximum 4608 bytes; payload 1–2048 and
signature 8–80 bytes. Re-authenticate B.2(a) signature and exact expected
scope on every load. No unsigned ownership boolean or independently mutable
sequence is trusted.

Persist two independently atomic slots: signed anchor and signed record.
The anchor is a redundant signed decision checkpoint, **not** a protected
hardware counter. Publish anchor first, read back exact bytes, then publish
record, then read back both. Any mismatch, corrupt/missing single slot or
failure to confirm publication prevents offline reads. An observed valid
record from either slot contributes to the monotonic in-process floor; a
contradiction at the same highest sequence requires a higher authenticated
sequence to resolve. Remember known decisions even on failed publication or
read failures. Preserve signed denials as tombstones; never remove them when
content is removed. Both slots must authenticate and match exact bytes for a
coherent cached decision. A new online response may re-sign the identical
verdict/sequence with a new nonce or advance the sequence, never go below
any known valid floor or contradict the highest verdict at the same sequence.
If storage is corrupt/partial, only a fresh online authoritative decision
can repair, using every remaining authentic floor and the current in-process
floor. No silent reset. Storage IO errors propagate; reading returns safe
revalidation-required status. Missing both slots on a fresh scope is UNKNOWN,
not ownership. The coordinator never creates keys; trusted configuration must
supply an opener of the existing installation key.

Online verification starts with a fresh platform random nonce, only one
outstanding request per coordinator (new request cancels previous). An
actual positive response needs correct request nonce, signature, scope,
monotonic acceptance and fresh local private-key proof before publication.
Confirmed authoritative denial needs no positive proof. Invalid, stale,
ambiguous or cancelled responses do not overwrite a healthy last decision.
Once an applicable authoritative reply is accepted and proof/publication is
pending, block the running owner's read path until a coherent verified commit.
Commit section is non-cancellable after checking cancellation, so cancellation
cannot deliberately leave half-written state; interruption/process loss can
still occur. Every later evaluation re-reads and verifies both slots and
opens the existing local key again for a new fresh proof; only then project
B.1 license evidence inside this isolated evaluation. The already installed
content must be independently validated by its existing package pipeline;
no new download/installation is authorized. No access expiry by date; loss of
key or storage integrity requires new verification, not automatic subscription
or refund. No runtime wiring so far.

### Android storage adapter and limitations

Use `Context.noBackupFilesDir/occasion-entitlements-v1`, one anchor and
record file per hash of exact scope using a fixed domain/schema payload as
hash input. No paths from server or user. Android `AtomicFile` provides
per-file publication; sync write and verify read-back. Bounded stream reads;
absence distinguished from stranded sidecars or known unreadable entries.
I/O on background dispatcher, single owner per scope, no cross-process
coordination. Android documentation excludes noBackupFilesDir from normal
Auto Backup; real migration/restore behavior still needs device validation.
No production or sandbox files actually written by this checkpoint.

The two-phase pair detects interruption after the anchor advances and
before the record is committed, single-slot loss/corruption/rollback, and
rollback of both slots inside a live coordinator (remembered floor). A
failed very first durable write of an authoritative denial may leave both
old slots unchanged; the running coordinator blocks but after complete
process death the older pair is indistinguishable from unmodified state.
A privileged actor restoring both old coherent files and restarting with the
same still-valid key may evade file-only rollback detection. A static
non-exportable key and backup exclusion are not hardware monotonic counters.
Do not advertise absolute DRM or instant offline revocation. Revalidation
on connectivity, protected ordering hardening and physical-device testing
are required before paid runtime acceptance. In particular consider a
separate device-bound checkpoint/fence that is not restored with app files
and explicit recovery behavior for lost keystore state; do not assume
hardware rollback resistance available on every device. No automatically
expiring licenses or automatic key regeneration introduced. No real keys
or store purchases provisioned.

### Host tests

Eight tests in `OccasionEntitlementCoordinatorTest` (ephemeral JCA key fixtures,
in-memory fault injection, one temporary host disk fixture using atomic rename,
not Android AtomicFile/Keystore instrumentation):

- disk reopen by a fresh owner, offline non-consumable and revision independence;
- signed denial tombstone after restart, stale/conflicting reply and verified restore;
- interruption after anchor publication, refuse old record, repair with fresh denial;
- missing/corrupt/single-slot rollback and repair respecting remaining floor;
- missing/replaced key, copied scope and failed proof without overwriting state;
- cancelled/pending/stale/wrong reply, healthy prior decision preserved;
- first-slot write, read and read-back failures, fail closed in running owner;
- canonical signed envelope and whole-pair rollback resistance in a live owner.

```powershell
cd D:\SyriacPlatform
git pull --ff-only origin feature/occasions-library
cd platform
.\gradlew.bat :shared:testAndroidHostTest -PremoteCatalogContractTest=true --console=plain
```

Kotlin/Gradle compilation and author tests pending. Next gate: audit observed
results, then isolated Android device key/storage acceptance and rollback
hardening before store adapters and any paid production client. User's
ordinary apps, source content, Cloudflare/DNS and versions unchanged.

References: https://developer.android.com/reference/android/util/AtomicFile
and https://developer.android.com/identity/data/autobackup.

## MO.6.4B.2(b.2) — Author host acceptance (2026-12-20)

At `77d42f53`, all eight explicit durable markers were reported:

- DURABLE ENTITLEMENT NETWORK AMBIGUITY / INVALID REPLY / LAST GOOD OK
- DURABLE ENTITLEMENT KEY LOSS / COPY / FAILED PROOF REFUSED
- DURABLE ENTITLEMENT ABSENT / CORRUPT / SINGLE SLOT ROLLBACK REFUSED
- DURABLE ENTITLEMENT CANONICAL ENVELOPE / LIVE WHOLE PAIR ROLLBACK REFUSED
- DURABLE ENTITLEMENT IO / FIRST WRITE / READ BACK FAILURE REFUSED
- DURABLE ENTITLEMENT DISK REOPEN / OFFLINE / REVISION INDEPENDENCE OK
- DURABLE ENTITLEMENT INTERRUPTED WRITE / FAIL CLOSED / DENIAL REPAIR OK
- DURABLE ENTITLEMENT DENIAL TOMBSTONE / ROLLBACK / VERIFIED RESTORE OK

Reported installation proof, archive, catalog, HTTPS grant, installer,
management and Worker grant/transport regression markers passed.
BUILD SUCCESSFUL in 49s; 33 tasks, 7 executed and 26 up-to-date.
Accept host scope, not device or production runtime.

## MO.6.4B.2(b.3) — Isolated device diagnostic submitted

Explicit opt-in build only: `:entitlementSandbox:assembleDebug
-PentitlementDeviceSandbox=true`. Dedicated APK ID
`org.syriacplatform.entitlementsandbox`, dedicated generated build roots;
the shared diagnostic source is not compiled into ordinary builds.
The PowerShell script checks exact APK ID, debug status, absence of
network and Play billing permissions and bundled Occasion assets before
installation. App checks its own package/flags/permissions at runtime.
No launcher action, Cloudflare, receipt, actual store, production
authority pin, author media, or changes to either existing app/version.
No uninstall or app-data clearing. Only this diagnostic process is stopped.

Initialize creates a fresh synthetic run with four independently scoped
rights. Only the explicit initial enrollment path can create the sandbox
key, in this separate application UID; subsequent runs open existing
key (refuse missing key if prior fixture history exists). Duplicate
enrollment is refused and the fingerprint remains identical. The actual
Android adapter requires a non-exportable private key and canonical P-256
SPKI. Synthetic authority is an ephemeral JCA software key on-device,
not a trust anchor used in real programs; only the public pin, installation
fingerprint, initial PID and ready marker are saved. All rights use the
real Android AtomicFile / noBackupFilesDir adapter; no content is installed.
Test only the shared read predicate with synthetic revisions.

- 900001: initial unknown -> verified owned; revision independence and
  other Occasion refused; null and wrong-key injected openers refused
  without mutating the records; genuine key still proves ownership.
- 900002: owned -> signed denial; stale reply denied, tombstone retained.
- 900003: owned -> interrupted denial; real anchor write, injected failure
  before record publication; old record retained, mismatched pair refused.
- 900004: owned -> deliberately corrupt this synthetic record only -> fresh
  denial repair -> newer signed restore; coherent access again.

Reopen explicitly force-stops only diagnostics app, checks a different
PID and same existing key, re-authenticates the stored decisions with
the persisted public pin and verifies A owned, B suspended, C revalidation
required and D owned. No authority private key or network is used on
reopen; no new right is created. This is a process-death test, not actual
device migration, destructive key deletion, privileged whole-pair restore
or a hardware rollback counter. Fault injection is an actual first-slot
publication with simulated second-slot failure, not a power-cut test.
No actual store purchases or paid-content runtime validation.

Run from Windows with one authorized device connected:

```powershell
cd D:\SyriacPlatform
git pull --ff-only origin feature/occasions-library
.\tools\Test-OccasionEntitlementDeviceSandbox.ps1 -Phase Initialize
# After PASS, optionally disable Wi-Fi/mobile data (APK has no INTERNET).
.\tools\Test-OccasionEntitlementDeviceSandbox.ps1 -Phase Reopen
```

The script prints only fixed trace markers and exact phase/run PASS/FAIL.
Save both outputs before further runs. No sensitive purchases, tokens
or signing keys printed or required. Device build/test pending.
Do not claim physical acceptance until both traces arrive; then evaluate
the independent protected ordering/recovery fence before real store
adapters and paid runtime integration.

## MO.6.4B.2(b.3) — Author Android device acceptance (2026-12-20)

At `3b36329`, author supplied full Initialize and Reopen traces for the
same run. BUILD SUCCESSFUL in 3m 35s, 58 actionable tasks, all 58 executed.
APK ID/debug/no-network/no-billing/no-content check passed; streamed
install succeeded. Manifest removal-rule warnings indicate there was no
other declaration of the two permissions; other warnings were nonfatal.

Initialize markers:

- ENTITLEMENT DEVICE ISOLATED / DEBUG / NO BACKUP / NO NETWORK OK
- ENTITLEMENT DEVICE REAL KEYSTORE OPEN / NONEXPORTABLE / DUPLICATE REFUSED
- ENTITLEMENT DEVICE REAL STORAGE / FRESH PROOF / REVISION / WRONG OR MISSING KEY OK
- ENTITLEMENT DEVICE SIGNED DENIAL / STALE RESTORE REFUSED
- ENTITLEMENT DEVICE REAL ANCHOR / INJECTED RECORD FAILURE / FAIL CLOSED OK
- ENTITLEMENT DEVICE REAL SLOT CORRUPTION / FRESH DENIAL / RESTORE OK
- ENTITLEMENT DEVICE INITIAL FIXTURES READY / NO PRIVATE AUTHORITY PERSISTED
- ENTITLEMENT DEVICE PASS phase=initialize

Reopen markers:

- ENTITLEMENT DEVICE ISOLATED / DEBUG / NO BACKUP / NO NETWORK OK
- ENTITLEMENT DEVICE NEW PROCESS / SAME EXISTING KEY OK
- ENTITLEMENT DEVICE REOPEN OWNED / FRESH OFFLINE PROOF OK
- ENTITLEMENT DEVICE REOPEN DENIAL TOMBSTONE OK
- ENTITLEMENT DEVICE REOPEN INTERRUPTED PAIR REFUSED
- ENTITLEMENT DEVICE REOPEN REPAIRED RIGHT / FRESH OFFLINE PROOF OK
- ENTITLEMENT DEVICE PASS phase=reopen

Accept actual Android isolated KeyStore+AtomicFile and process restart
scope. Not actual store/production license, real paid content, physical
key loss or full device backup/migration, hardware rollback counter,
privileged two-file rollback or power-cut test.

## MO.6.4B.2(b.4a) — Independent ordering contract (host gate)

Add `OccasionDecisionFence` platform port and scoped `OccasionDecisionFloor`
(sequence and verdict set at that sequence). The existing coordinator
requires an explicit ordering mode; `LegacyDiagnosticOnly` retains the
accepted B.2(b.3) benchmark and existing host tests, not a paid runtime
path. `Independent` requires its separate trusted platform port with
no fallback, and never treats a public key or independent marker as a
valid entitlement on its own. No platform adapter is implemented here.
The host fixture models independence by retaining its floor while the
two app-file copies are restored or corrupted.

Independent evaluation reads the fence first and both signed slots,
remembers all observed greatest decisions, requires an exact matching
scope/sequence/single verdict and exact matching original signed pair,
then verifies the existing installation key for positive access.
A retained higher floor rejects stale file copies after process restart.
A missing fence with otherwise intact signed files, wrong scope, conflicting
verdicts, IO failure or mismatch never gives offline access. Both slots
and fence absent on a clean scope still mean UNKNOWN, not ownership.
Recovery requires an authenticated current reply bound to a fresh nonce,
at least as new as every readable floor; same-sequence conflict needs a
higher authoritative sequence. IO/format failures that cannot be read
must not be silently reset. Positive proof is required before publishing.
Within the non-cancellable commit section advance and confirm fence,
then the anchor, then record, then verify all three. If the fence was
published but the first file write fails, the higher floor blocks a
stale coherent pair on reopen. A fresh recheck of the identical sequence
and verdict does not create another fence marker.
No time expiry, content deletion, or new purchase required; when online
the future authority must provide the *current* decision, not reissue
a historical receipt state. No purchase transport, real key mutation
or actual platform fence creation in this host gate.

Candidate platform strategy for the next gate: per-scope OS-managed
Keystore/Keychain checkpoint independent of app-file restoration, whose
stored frontier contains an accepted sequence/verdict, without exporting
a key. Investigate bounded retention of marker generations (avoiding
indefinite accumulation), safe creation/read-back and crash recovery;
do not delete/rotate existing keys or claim hardware rollback resistance.
AOSP KeyMint distinguishes ordinary key deletion from supported
rollback-resistant secure-hardware deletion:
https://source.android.com/docs/security/features/keystore/implementer-ref
Neither ordinary Keystore aliases nor a static non-exportable key alone
guarantees protection against a compromised OS restoring both app data
and independent state. If the very first protected publication fails
with no durable change, old coherent state is indistinguishable on
restart. Actual platform store/rollback capabilities, backup behavior,
bounded capacity and failure recovery must be established separately.
No promise of instant revocation while offline.

Six new host cases in `OccasionEntitlementCoordinatorTest`:

- whole pair rollback after recreate with independent higher floor;
- interruption after fence but before first file write;
- absent, unreadable, wrong-scope fence and fresh recovery;
- fence write/read-back failure leaves candidate files unpublished;
- same decision idempotence, conflicting floor needs higher sequence;
- fence alone cannot authorize without authentic signed pair and local key.

All prior tests retain explicitly selected legacy diagnostic mode.
The physical diagnostic also explicitly selects that mode, and continues
to be separate from the ordinary application. Author compilation and
test execution pending; this is not a device or production acceptance.

```powershell
cd D:\SyriacPlatform
git pull --ff-only origin feature/occasions-library
cd platform
.\gradlew.bat :shared:testAndroidHostTest -PremoteCatalogContractTest=true --console=plain
```

## MO.6.4B.2(b.4a) — Author host acceptance (2026-12-21)

At `9ead9e5`, BUILD SUCCESSFUL in 4m 42s; 33 actionable tasks, 23
executed, 10 up-to-date. All six explicit independent-fence markers:

- INDEPENDENT FENCE BEFORE FIRST FILE WRITE / INTERRUPTED DENIAL OK
- INDEPENDENT FENCE NO READ WITHOUT SIGNED PAIR / ACTUAL KEY OK
- INDEPENDENT FENCE WHOLE FILE PAIR ROLLBACK / DENIAL / FRESH RESTORE OK
- INDEPENDENT FENCE ABSENT / IO / WRONG SCOPE / FRESH RECOVERY OK
- INDEPENDENT FENCE IDEMPOTENT RECHECK / CONFLICT / HIGHER DECISION OK
- INDEPENDENT FENCE WRITE / READ BACK FAILURE REFUSED

All eight legacy durable coordinator markers and reported installation
proof, archive, catalog, HTTPS grant, installer/management, Worker grant
and transport regressions also passed. Accept shared host contract;
the fence fixture itself was independent memory, not AndroidKeyStore.

## MO.6.4B.2(b.4b) — Actual Android independent checkpoint diagnostic submitted

Extend the previously accepted isolated APK, not normal Android/iOS
apps. `AndroidSandboxOccasionDecisionFence` resides exclusively in
`src/entitlementDeviceSandbox`. It requires that debug APK's package ID
and sandbox fixture scope (900005..900008). Neither production nor any
real Occasion can select this adapter. No Android permissions added.

Use AndroidKeyStore entries as independently OS-managed checkpoint
metadata. The alias prefix is a separate versioned domain plus SHA-256
of the canonical scope, including installation key fingerprint, channel,
store, app/product, Occasion/package and logical right. Only canonical
positive decimal sequence and verdict o/d suffixes. Enumerate matching
entries, strictly parse, reject malformed, duplicate or excessive
markers and unusable keys; never substitute a file-based checkpoint.
Each marker is a real HMAC-SHA256 key of 256 bits generated only by the
trusted isolated coordinator after fresh signed authority decision and,
for a positive decision, installation proof. On each read, open key,
require nonexportable HMAC key, exercise with a fresh random challenge.
The MAC output is not persisted, exported or authorization evidence.
The greatest observed sequence retains all verdicts there; the shared
coordinator is responsible for authentic signed files and real proof.
Same sequence/verdict is idempotent; older or conflicting decision is
refused; higher decision adds marker, confirms exact frontier and prior
marker preservation by reopening the KeyStore. Single diagnostic process,
shared lock; no cross-process or compromised-OS guarantee.

This is append-only **diagnostic** retention, at most eight markers per
synthetic scope, no key overwrite or deletion. No production enrollment,
no migration, no replacement of the existing installation key. Each
successful run creates eight new synthetic marker keys over four
run-specific scope namespaces; prior runs are kept. Capacity exhaustion
or failed first durable publication must be handled before production:
if no durable change succeeded, a cold restart may see unchanged old
state. A missing/invalid marker with restored app files never grants
access through the shared independent path. The model protects file-only
rollback while the OS-managed checkpoint is retained. It is **not**
hardware rollback-resistant storage, a secure monotonic counter, proof
of actual purchase or absolute DRM. No claim of resistance to a rooted
OS or rollback/deletion/recreation of both stores. Production retention
and recovery policy remains pending; avoid indefinite alias growth and
do not delete any existing keys without an approved strategy.
References:
https://developer.android.com/reference/android/security/keystore/KeyGenParameterSpec
https://developer.android.com/privacy-and-security/keystore
https://source.android.com/docs/security/features/keystore/implementer-ref

The original four fixtures remain, with explicit LegacyDiagnosticOnly.
New actual independent scopes are initialized from a fresh run ID:

- 900005: owned sequence 1, repeated fresh same-sequence reply does not
  create marker, denied sequence 2, restore *both* old signed files
  within this new synthetic scope; refuse read, refuse stale reply,
  keep both old files and higher real marker for process restart.
- 900006: owned sequence 1, accept signed denial sequence 2, real
  Keystore checkpoint publish succeeds, inject first AtomicFile write
  failure before touching either old file; retain old pair and new
  checkpoint, require recovery. This is injection, not power-cut.
- 900007: existing coherent signed pair without checkpoint is refused;
  freshly signed same decision creates real marker, signed denial then
  higher signed ownership restore; null key opener still fails, other
  scope markers unchanged.
- 900008: independent signed denial without positive ownership;
  retained separate scope descriptor and marker.

Reopen: different process and actual existing installation key; verify
both stale signed file copies still agree with each other but older
than real marker in 900005/900006, both refused; 900007 owned with fresh
key proof, 900008 suspended. No fresh authority response on reopen.
Only synthetic files belonging to the current run are deliberately
rewritten for fault testing, no deletion of any files/keys and no
ordinary app data. Real source DB, R2, Worker, DNS, products, versions,
UI, permissions and publications unchanged. Keep R2 sandbox disabled.
Actual build and both new phases pending.

From Windows with one authorized Android device:

```powershell
cd D:\SyriacPlatform
git pull --ff-only origin feature/occasions-library
.\tools\Test-OccasionEntitlementDeviceSandbox.ps1 -Phase Initialize
# After successful Initialize, optionally switch the phone offline.
.\tools\Test-OccasionEntitlementDeviceSandbox.ps1 -Phase Reopen
```

Observe the new REAL FENCE markers in both phases and exact phase PASS.
No uninstall, app-data clear, credentials, token or key output needed.
Do not claim device acceptance until both actual traces arrive.

## MO.6.4B.2(b.4b) — Author Android independent-checkpoint acceptance (2026-12-21)

At `c1867d3`, author supplied both phase traces for the same run.
BUILD SUCCESSFUL in 2m 8s; 58 actionable tasks, 24 executed, 34
up-to-date. Isolated APK ID/debug/no network/no billing/no content
verified; streamed install succeeded. Other compiler warnings nonfatal.

New Initialize markers:

- ENTITLEMENT DEVICE REAL FENCE KEY / FRESH PROOF / SAME DECISION NO ROTATION OK
- ENTITLEMENT DEVICE REAL FENCE WHOLE FILE PAIR ROLLBACK REFUSED
- ENTITLEMENT DEVICE REAL FENCE BEFORE FIRST FILE FAILURE OK
- ENTITLEMENT DEVICE REAL FENCE MISSING / FRESH RECOVERY / RESTORE / KEY REQUIRED OK
- ENTITLEMENT DEVICE REAL FENCE DENIAL / SEPARATE SCOPE OK

New Reopen markers:

- ENTITLEMENT DEVICE REOPEN REAL FENCE WHOLE FILE PAIR ROLLBACK REFUSED
- ENTITLEMENT DEVICE REOPEN REAL FENCE FIRST FILE FAILURE REFUSED
- ENTITLEMENT DEVICE REOPEN REAL FENCE RESTORED OWNED / OFFLINE KEY PROOF OK
- ENTITLEMENT DEVICE REOPEN REAL FENCE DENIAL / SEPARATE SCOPE OK

Both phases reported PASS and PHASE COMPLETE. Legacy fixture tests and
actual existing installation-key proof passed again. Reopen reported
COLD launch and new process. The diagnostic cannot access the network;
no authority private key persisted. Accept actual diagnostic Android
Keystore independent frontier against restoration of both app-private
signed files while the newer Keystore markers survive. First-file
interruption was injected after marker publication, not a power-cut.
This is not privileged rollback of both stores, cross-OS transfer,
hardware rollback-resistant deletion, destructive key loss, or actual
paid-store runtime validation. No user data/production keys deleted.

## Proposed MO.6.4B.2(b.4c) — Bounded checkpoint retention and recovery

**Proposal for author approval, not implementation or accepted policy.**

The append-only diagnostic is now proven on the phone, but production
cannot grow a key for every change forever. Prefer an exact-scope
latest frontier in steady state, with a transient new marker alongside
the previous marker(s) during a decision transition. Keep the stable
nonexportable installation-signing key separate from the disposable
marker-key namespace. No new marker on an unchanged authenticated
sequence/verdict. Catalog/content revision changes do not rotate either.

1. Under the same serialized per-scope owner, verify fresh authority
   statement and nonce; for ownership, existing installation-key proof.
   Observe current protected frontier; reject stale/conflicting response.
2. Create and reopen/verify the newer marker first, then write and
   read back both signed app-file slots. Before any retirement, prove
   all three agree with the same fresh authoritative decision. If any
   step fails, leave every marker untouched (the new marker, if created,
   blocks old pairs). Never retire a marker solely because an older
   stored file or unauthenticated metadata says to do so.
3. After successful publication/reconciliation, only exact aliases
   already verified to belong to the same scope and with strictly lower
   sequence can become retirement candidates. Never delete an alias
   at the greatest sequence (including both verdicts on conflict), any
   installation proof key, other scope, earlier diagnostic run,
   production key, unrelated app key, or content. A conflict is not
   resolved by deleting a member; require a higher authenticated
   decision.
4. Re-enumerate and verify the frontier and exact expected pair before
   each deletion and read back the remaining frontier after it. Stop
   on unexpected state or error. An optional retirement failure does
   not lower the accepted floor; the existing newer marker is
   retained. Retry retirement only on fresh authenticated
   reconciliation, not on offline launch. If the highest key or
   files are unreadable, missing or incoherent, fail closed and
   require recovery. Do not silently reset or create a new identity.
5. Temporary accumulation from interrupted or failed retirement is
   acceptable within bounded capacity. Never delete a highest marker
   merely to free storage for a new decision. At capacity, do not
   admit a transition unless a safe retirement path using verified
   current state is available; no claim of cold-restart revocation
   if not a single new durable marker could be published. Surface
   failure and revalidate when connected. Production capacity and
   recovery need separate validation.

Online recovery: with intact installation key but absent/corrupt
local license state, use a fresh current signed authority decision
respecting every readable floor, not cached receipt or self-repair.
If the installation key itself is lost, explicit trusted enrollment
of a new installation requires store restoration and a newly bound
decision: never regenerate into the old scope automatically, never
force a legitimate owner to buy again merely because of reinstall.
No account requirement or time expiry introduced. Same-store
ownership and device transfer policy unchanged; cross-store
restoration remains outside initial scope. Offline cannot create
ownership or learn an as-yet-unreceived denial.

Android Java KeyStore provides exact-alias `deleteEntry`; ordinary
deletion is not an independently verified hardware monotonic counter.
See https://developer.android.com/reference/java/security/KeyStore.html
and prior documented AOSP KeyMint limitations. A compromised OS can
affect both stores. No production adapter, deletion, cleanup command,
new entitlement or version change authorized/implemented in this
checkpoint. The recommended next step is a narrowly scoped host and
physical diagnostic of retirement **only of superseded marker keys
created inside that new synthetic run**, after explicit author approval.
Prior diagnostic runs, installation key, ordinary app and source DB
remain untouched. No Cloudflare/R2 or store operations.

## 2026-12-21 — MO.6.4B.2(b.4c) approved policy and isolated bounded-retention diagnostic

Author approved the proposed latest-frontier and online recovery policy
and confirmed the previous Initialize screen (PASS); both previous
phase traces were already accepted. Implement only the host contract
and opt-in synthetic Android diagnostic, pending actual build and tests.

- An optional retirement fence port is invoked by the serialized
  coordinator only after the fresh authenticated decision, existing
  positive key proof if needed, and confirmed publication of the
  independent frontier and both exact signed files. The supplied
  verification callback reauthenticates and checks the current exact
  bytes and independent floor. No offline or failed-publication cleanup.
- After optional cleanup failure, stop that attempt; retain the decision
  only if a fresh read confirms the same exact pair and floor. Otherwise
  fail closed. A fresh signed reconciliation can retry. No rotation for
  an unchanged sequence/verdict.
- Android deliberately restricts deletion to strictly lower, canonical
  exact aliases in new synthetic scopes 900009–900012 and the current
  adapter instance's process-local created-key allowlist. Scope must
  match the run ID, product, package, right, channel and store. Verify
  before each exact deleteEntry and reopen/verify after it. Never
  delete a highest marker, installation key, another scope, prior
  run, or pre-existing key. Existing 900005–900008 tests remain
  append-only. Fresh Initialize requires empty new-run scopes; Reopen
  performs reads only. Retrying real retirement is demonstrated within
  the same Initialize process; the allowlist intentionally does not
  permit retirement of keys from an earlier process. No general
  production cleanup or cross-process recovery algorithm is claimed.
- Host tests cover exact publication, bounded transitions, rollback,
  failed initial/second slot and fence writes, invalid/stale responses,
  optional partial cleanup and fresh retry, and fail-closed response
  to a simulated lost frontier. Actual device fixtures exercise lower
  marker retirement with old pair rollback, interrupted first-file
  publication keeping both keys, optional retirement interruption and
  same-decision retry, nine transitions with one remaining marker,
  neighboring scope counts and unchanged identity. Cold Reopen tests
  old-pair refusal and offline proof; no authority secret persisted.
- Eight markers remain the per-scope diagnostic cap. At capacity no
  marker is removed merely to admit a new decision. A failed first
  durable change, compromised OS or combined rollback remains outside
  the guarantee. Real capacity recovery and paid runtime are pending.
  The previously proposed legitimate same-store recovery/no repurchase
  principle is accepted; no account or offline expiry introduced.

No destructive action has been executed by this code checkpoint.
On the author's next isolated diagnostic Initialize, only superseded
keys created during that run may be deleted. Preserve all existing
apps and previous run/identity keys. No cloud, store, UI, version,
content, media or production changes. R2 sandbox stays disabled.

Windows author verification (first host tests; stop on failure):
```powershell
cd D:\SyriacPlatform
git pull --ff-only origin feature/occasions-library
cd platform
.\gradlew.bat :shared:testAndroidHostTest -PremoteCatalogContractTest=true --console=plain
```
After host success, from repository root:
```powershell
cd D:\SyriacPlatform
.\tools\Test-OccasionEntitlementDeviceSandbox.ps1 -Phase Initialize
# After Initialize PASS, optionally disconnect phone from the internet.
.\tools\Test-OccasionEntitlementDeviceSandbox.ps1 -Phase Reopen
```
Require all INDEPENDENT RETENTION host markers and REAL RETENTION
device markers, plus both phase PASS/PHASE COMPLETE. Device script
allows longer polling for the additional genuine Keystore operations.
No uninstall or app-data clear. This checkpoint has not been compiled
or run in the current agent environment.


## 2026-12-21 — MO.6.4B.2(b.4c) author host and Android retention acceptance

At code checkpoint `65a9ca6`, the author reported all four new host
retention test markers:

- INDEPENDENT RETENTION EXACT COMMITTED PAIR / BOUNDED / OFFLINE ROLLBACK REFUSED
- INDEPENDENT RETENTION UNEXPECTED FRONTIER LOSS / FAIL CLOSED / FRESH REPAIR OK
- INDEPENDENT RETENTION FAILED PUBLICATION / UNVERIFIED REPLY / NO RETIREMENT OK
- INDEPENDENT RETENTION PARTIAL FAILURE / COHERENT STATE / FRESH RETRY OK

The submitted output also shows prior durable entitlement and independent
fence regressions passing. Device build: BUILD SUCCESSFUL in 1m 26s,
58 actionable tasks (24 executed, 34 up-to-date); configuration cache
reused. APK ID/debug/no network/no billing/no content verified, streamed
install successful. Both launches COLD. The Initialize and Reopen traces
match the same synthetic run ID and report PASS and PHASE COMPLETE.

New actual device Initialize markers:

- ENTITLEMENT DEVICE REAL RETENTION EXACT LOWER MARKER / OLD PAIR REFUSED
- ENTITLEMENT DEVICE REAL RETENTION INTERRUPTED PUBLICATION KEEPS BOTH
- ENTITLEMENT DEVICE REAL RETENTION OPTIONAL FAILURE / FRESH RETRY OK
- ENTITLEMENT DEVICE REAL RETENTION BOUNDED / OTHER SCOPES / IDENTITY OK

New actual device Reopen markers:

- ENTITLEMENT DEVICE REOPEN REAL RETENTION OLD PAIR REFUSED
- ENTITLEMENT DEVICE REOPEN REAL RETENTION INTERRUPTED PAIR REFUSED
- ENTITLEMENT DEVICE REOPEN REAL RETENTION OWNED / BOUNDED / OFFLINE PROOF OK

All prior device fence/installation proof regressions reported PASS;
same existing key in a new process, no persisted private authority. Accept
the isolated host and real Android synthetic diagnostic gates for bounded
checkpoint retention. The failure tests are deliberate injections, not
real power cuts. The diagnostic APK lacks INTERNET/BILLING, so offline
proof is exercised regardless of the physical connectivity setting.

The actual retirement permission was limited to strictly lower keys
created within this new synthetic run. It does not authorize deletion
of any prior run, ordinary app or production key. The adapter's
process-local allowlist intentionally does not permit later deletion
of markers from past processes. The current eight-marker cap and
production cleanup/capacity recovery, enrollment and revalidation,
combined or privileged rollback, real-store proof, backend decision
issuance and paid runtime remain unresolved at production scope.
No claim of absolute DRM or immediate offline revocation.

Proposed next gate for author agreement: MO.6.4C.1 — isolated Google Play
purchase/restore adapter contract and deterministic synthetic test
flows, without real products, transactions, backend deployment or
runtime paid access. Distinguish cancellation, pending, unverified,
ambiguous/unavailable and store-reported purchased candidates from
verified durable ownership; map only the exact stable app/store/product
scope; treat restore as reconciliation, not a second purchase. Keep
download, install, ownership and acknowledgment separate; require
trusted server verification and durable entitlement delivery before
acknowledgment/paid grant. Verify current official store documentation
before actual adapter integration. C.1 is a proposal, not implemented
or accepted at this checkpoint. Real capacity recovery and production
B.2 runtime integration still need their own gate before enabling
paid content. No account, offline expiration, actual payment, release
version, UI, source database, media, cloud, store or DNS changes.
R2 sandbox remains disabled; no additional phone test needed for
this documentation-only acceptance.


## 2026-12-21 — MO.6.4C.1 Google Play purchase/restore contract, host gate

The author approved moving from accepted isolated B.2 diagnostics to the
synthetic C.1 purchase/restore adapter contract. Only code and tests are
submitted; no real store product, BillingClient dependency, transaction,
external account, acknowledgment, consume, server, user interface or
runtime integration. The existing independent entitlement coordinator
is unchanged, as are ordinary apps, R2, versions, content and visuals.

`GooglePlayOccasionPurchaseContract` is pure commonMain per-right logic.
Trusted caller chooses an exact installation scope (store, channel,
app, product, logical rite binding and installation key fingerprint).
The supplied current offer must match that entire stable binding and
be offered by the authenticated catalog before any launch plan exists.
An absent or withdrawn offer cannot be a new purchase; restore is a
query plan for current one-time INAPP purchases, including for a retained
withdrawn right, never a launch/second payment. No pricing or product
availability is invented. The store may independently refuse the offer.

Separate launch status from an actual purchase-update callback and an
inventory-query response. OK launch merely waits for an observation;
ITEM_ALREADY_OWNED from launch/update requests inventory, not ownership
or another purchase. Cancel/unavailable/errors and null/ambiguous
responses do not change rights. Failed query rows are ignored. A
successful empty or unrelated inventory is NoMatchingInventory, not
authoritative non-ownership; an empty callback is indeterminate.
Pending purchases cannot become verification candidates until PURCHASED.
Even an already-acknowledged PURCHASED observation is unverified.

Only exact single-product matching rows become
`GooglePlayOccasionVerificationCandidate` values, carrying requested
scope for routing, opaque token and an untrusted acknowledgment hint.
They never produce signed decisions, ownership evidence, install,
download or acknowledgment permission. The native adapter must obtain
app/environment context from trusted configuration, not infer a store
account identifier or trust a field of the raw purchase. Duplicate
identical rows in one response are coalesced; conflicting rows with
the same token, malformed inputs and unsupported multi-item matches
are refused as indeterminate. Distinct valid tokens are retained as
separate candidates (aggregate rights decided by future authority).
A pending alternative does not become a candidate. Repeated callbacks
and restores can rediscover the same token; durable idempotency and
cross-request ordering are server/native gates, not claimed here.

Synthetic bounds: 256 rows, 16 distinct canonical identifiers per row,
1–4096 visible ASCII token characters. This is a conservative fixture
classifier, not Google's token-format or full SDK-response specification;
verify against actual SDK in a later gate. No normalization of token.
Token and observation string representations are redacted; expose exact
token only for future trusted authority transport, never print/persist it
here. Native callback correlation, resource/connection lifecycle,
threading and runtime context validation remain to implement. The
contract is not a network parser and does not trust client observations.

Official Play guidance reviewed for this gate:
- https://developer.android.com/google/play/billing/security
- https://developer.android.com/google/play/billing/integrate
- https://developer.android.com/google/play/billing/lifecycle/one-time
- https://developer.android.com/google/play/developer-api/

A future secure server must verify each token with Play, use exact
app/product scope, idempotently reconcile all applicable valid purchases,
and durably deliver the right before acknowledging the **verified
transaction**, not an arbitrary token that shares an already owned
logical right. Never consume these non-consumables. Acknowledgment of
a pending or unverified token is forbidden. A mere cancellation,
disappearance from client inventory or refund without revocation is
not by itself an authoritative revocation. Actual notification/voided
purchase and aggregate decision verification, deadlines, safe logging,
retry/idempotency and durable acknowledgment delivery remain pending.

Seven new common contract tests: exact offer/withdrawn restore,
launch vs completion and already-owned query, pending/purchased/ack
hint, unrelated inventory/new installation, failure and context,
duplicate/conflicting/multi-product tokens, bounded/redacted inputs.
One Android host-only test uses the existing coordinator, ephemeral
real signing/proof fixture and modeled independent fence. It shows
mere observed purchase cannot create ownership; an independent fresh
signed decision can grant it; unavailable/empty inventory leaves the
coherent previous decision; a synthetic signed denial suspends it;
the same reported token and old signed response cannot restore it;
fresh higher signed authority can. This is a synthetic authority
decision test, NOT Play token validation or actual refund/restore.
No production B.2 capacity/recovery, enrollment or paid runtime claim.

Host gate (no phone or Cloudflare action required):
```powershell
cd D:\SyriacPlatform
git pull --ff-only origin feature/occasions-library
cd platform
.\gradlew.bat :shared:testAndroidHostTest -PremoteCatalogContractTest=true --console=plain
```
Require all eight PLAY CONTRACT markers and BUILD SUCCESSFUL. The
test selector includes the new common contract test and retains the
prior commerce, entitlement, archive, Worker and management regressions.
Build/tests not executed by the agent (no Kotlin/Android build environment
available here); author host verification pending. Next gate to be
selected after acceptance; do not enable real BillingClient, real
payments, API credentials, server resources or paid-content access
without separate review. R2 sandbox remains disabled.


## 2026-12-21 — MO.6.4C.1 author host acceptance

At code checkpoint `4baff3e`, author reported BUILD SUCCESSFUL in
1m 20s, 33 actionable tasks (20 executed, 3 from cache, 10 up-to-date),
configuration cache entry stored. All seven new common tests and the
new Android-host integration test explicitly reported their markers:

- PLAY CONTRACT INVENTORY ABSENCE / OTHER PRODUCT / NEW INSTALLATION REVERIFY OK
- PLAY CONTRACT DUPLICATE / MULTIPLE CANDIDATES / TOKEN CONFLICT REFUSED
- PLAY CONTRACT PENDING / PURCHASED CANDIDATE / ACK HINT NOT OWNERSHIP OK
- PLAY CONTRACT EXACT OFFER / WITHDRAWN RESTORE QUERY / NO REPURCHASE OK
- PLAY CONTRACT LAUNCH ONLY / ALREADY OWNED REQUERY / CANCEL OK
- PLAY CONTRACT BOUNDED INPUT / OPAQUE TOKEN / REDACTED COPIES OK
- PLAY CONTRACT NETWORK / FAILED QUERY / WRONG CONTEXT REFUSED
- PLAY CONTRACT SYNTHETIC DURABLE OWNERSHIP / INDETERMINATE / DENIAL / FRESH RESTORE OK

Accept C.1 at the synthetic contract and real host cryptographic
fixture integration scope. No native Play SDK, real token verification,
charge/refund, server delivery, production entitlement integration or
device/store acceptance is implied. No extra phone test is required.
The successful host task includes the configured regression selector;
the author provided the eight requested markers rather than every
other individual test line.

Proposed next gate, subject to author agreement: MO.6.4C.2 —
isolated purchase/restore execution lifecycle with a replaceable
Google Play gateway. Build/test the asynchronous boundary between
the C.1 purchase/query plans and store observations: one active
purchase launch, reconnection/inventory refresh, correlation of a
query with its current request, delayed or duplicate purchase updates,
cancellation, stale callbacks after disconnection/replacement, pending
to purchased, already-owned requery rather than relaunch, and
bounded safe failure reporting. Use deterministic fake gateway tests
without a real billing session or purchase. Keep lifecycle and
untrusted purchase evidence separate from ownership, acknowledgment,
consumption and download; no automatic purchase retry. Native SDK
wiring, current product/offer handling and store test setup need
separate review against current official API before enabling them.
D still requires independent server verification, token idempotency,
authoritative rights aggregation/decision issuance and acknowledgment
delivery. Production B.2 enrollment, capacity recovery and integration
must be resolved before paid runtime. C.2 is a proposal, not implemented.
No app UI, versions, content, DB, media, R2/Worker, DNS, store product,
credentials or actual payment changes. R2 sandbox remains disabled.

## 2026-12-21 — MO.6.4C.2 synthetic execution lifecycle implementation

Author approved C.2 after the C.1 host acceptance. Add the commonMain
`GooglePlayOccasionPurchaseLifecycle` and a replaceable command gateway,
with deterministic common tests and the existing host regression selector.
This is an isolated serialized owner, not a native BillingClient adapter,
UI, production purchase service or entitlement authority.

- Per-owner trusted app/channel/store/installation scope; opaque process-local
  session and request identities, reference-matched. Explicit connect and
  reconnect query inventory; disconnect retires the old session and callbacks.
  Target changes retire the old query and start a fresh one if connected.
- Require an explicit selection, exact current offered binding, successful
  matching empty inventory, no unresolved launch or outstanding/queued query
  and no review marker. One launch guard spans products, disconnection and
  reconnection. There is no automatic purchase retry.
- Global purchase-update notifications schedule a fresh inventory query,
  never correlate a transaction to the current local UI interaction. Coalesce
  signals observed while a query or launch submission reply is pending; never
  release the guard or expose verification candidates from a superseded query.
  Preserve positive pending/purchased hints from such queries as review blocks.
- A correlated submission result is not purchase completion. In this
  synthetic port only, exact canceled/unavailable/already-owned submission
  replies mean no active host interaction. Otherwise the fake host must
  confirm the exact interaction ended; this may arrive after reconnect.
  This is explicitly NOT a callback guaranteed by Play. Never infer host end
  from global updates, query results, Activity resume, user cancellation of
  a local wait or elapsed time. A fresh usable post-end query is also required.
- Already-owned schedules inventory, never relaunches. Pending/purchased or
  already-owned hints require later authority review even if the next query
  is empty; block same-product launches and preserve review across selections
  and reconnect. Bound markers to 256 products; on overflow block launches
  rather than evict markers. No authority-based marker clearing in C.2.
- Failed submission may have been enqueued; retain launch guard, retire
  session, best-effort close; no automatic resubmission or raw diagnostics.
  Canceling a query wait ignores the retired ticket, not the payment.
  Close is terminal. This owner assumes all events/reads are serialized
  and gateway submissions enqueue without synchronous reentry.
- Empty client inventory is not authoritative denial, a purchased candidate
  is not ownership, and repeated observations require future server
  idempotency. No entitlement evidence, consumption, acknowledgment,
  download, persistence or payment API. The guard is process-local; it
  makes no cross-process, cross-device or actual duplicate-charge guarantee.
  The native bridge must prove safe lifecycle, threading, account/context,
  eligibility/offer selection and closure correlation before any paid launch.
  A fresh inventory query alone is not a production eligibility decision.
  Native Play integration, server token verification/aggregation and durable
  delivery, B.2 production enrollment/recovery and paid runtime remain gated.

Official guidance for the separation of global purchase updates from
fresh inventory reconciliation: https://developer.android.com/google/play/billing/integrate
and https://developer.android.com/reference/com/android/billingclient/api/PurchasesUpdatedListener .
No claim of an exact per-launch callback correlation in that API.

Ten new synthetic lifecycle tests: exact offer/single launch/pending review;
explicit retry following exact cancellation/unavailable; already-owned review
retained across selection; disconnect/stale session/unknown launch guard;
stale query/target switch/cancel wait/wrong context; coalesced updates/stale
snapshot; uncertain submission failure; exact host end/fresh query failure;
terminal close; bounded review without eviction. All tests use fake gateway
commands and synthetic tokens, not Play, a phone, or payment. C.1 and prior
host tests remain in the selector.

Author host gate (no phone or Cloudflare changes):
```powershell
cd D:\SyriacPlatform
git pull --ff-only origin feature/occasions-library
cd platform
.\gradlew.bat :shared:testAndroidHostTest -PremoteCatalogContractTest=true --console=plain
```
Require all ten PLAY LIFECYCLE markers and BUILD SUCCESSFUL. Code review
performed; build/test execution unavailable in agent environment (no
Kotlin/Android toolchain). Author host acceptance pending; do not enable
real BillingClient, actual payment, production runtime, store products,
credentials, server resources or change the R2 disabled state. No app UI,
version, content, DB, media or existing commerce/entitlement changes.

## 2026-12-21 — MO.6.4C.2 author host acceptance

At checkpoint `4fe71c0`, author reported BUILD SUCCESSFUL in 1m 46s,
33 actionable tasks (7 executed, 26 up-to-date), configuration cache
entry stored. All ten new lifecycle tests explicitly passed:

- PLAY LIFECYCLE TERMINAL CLOSE / LATE CALLBACKS REFUSED
- PLAY LIFECYCLE EXACT HOST END / PRE-END QUERY / NETWORK FAILURE / RECOVERY OK
- PLAY LIFECYCLE CANCEL / UNAVAILABLE / FRESH QUERY / EXPLICIT RETRY ONLY OK
- PLAY LIFECYCLE COALESCED UPDATES / STALE SNAPSHOT / CONSERVATIVE REVIEW OK
- PLAY LIFECYCLE FRESH OFFER / SINGLE LAUNCH / GLOBAL UPDATE / PENDING REVIEW OK
- PLAY LIFECYCLE STALE QUERY / TARGET SWITCH / CANCEL WAIT / WRONG CONTEXT OK
- PLAY LIFECYCLE RECONNECT / STALE SESSION / UNKNOWN LAUNCH GUARD OK
- PLAY LIFECYCLE ALREADY OWNED / REVIEW RETAINED ACROSS SELECTIONS OK
- PLAY LIFECYCLE ENQUEUE FAILURE / QUERY FAILURE / NEVER AUTOMATIC RETRY OK
- PLAY LIFECYCLE BOUNDED REVIEW / NO EVICTION / FAIL CLOSED OK

Accept C.2 at the deterministic fake-gateway and host build/test scope.
The configured regression task succeeded; individual prior-test markers
were not supplied again. This does not establish native store behavior,
per-launch callback correlation, cross-process protection, actual payment
or server-verified ownership. No additional phone test required for C.2.
The process-local guard and conservative review markers are not a
production eligibility or durable transaction policy.

Proposed next gate, subject to author agreement: MO.6.4C.3(a) —
design and isolate the Android/Google Play SDK boundary without opening
a purchase flow. First review the current official SDK/API, compatible
dependency/toolchain and test prerequisites. Specify the native serialized
connection/query bridge, exact application/environment and request
correlation, callback lifecycle, safe error/cleanup behavior and how to
obtain actual store product/offer information without granting a right.
Then implement/test a read-only adapter in an isolated non-production
configuration, with deterministic native-boundary fixtures before any
real store session. Reject Launch by default in this gate. Do not
synthesize exact host closure from a global notification, lifecycle resume,
timeout, or empty query. Decide safe native launch recovery separately,
and coordinate with D (server-side verification, durable idempotent
reconciliation and delivery) before real test purchases or any paid
download/read. No production account enrollment, new store products,
charges, real credentials, UI/versions, content, DB, media, Cloudflare
or deployment changes approved by this acceptance. R2 remains disabled.
C.3(a) is proposed, not implemented.

## 2026-12-21 — MO.6.4C.3(a) opt-in Android Play read-only boundary

Author approved the next isolated gate. Reviewed the official Play Billing
integration guide, version 9 migration, release notes and SDK method
references, including multiple one-time offers, pending purchases,
asynchronous product/inventory query and global purchase update semantics.
Pin `com.android.billingclient:billing:9.1.0` (official release June 18,
2026). No KTX or other new dependencies. Existing AGP 9.0.1, Kotlin 2.4.0,
compile/target SDK 36, min SDK 26 unchanged; actual dependency resolution
and compilation on the author host remain required.

- The dependency and Android-only adapter source/test directories are
  enabled exclusively by `-PplayBillingReadOnlyHostTest=true` with the
  exact :shared:testAndroidHostTest task and existing remote contract
  selector. Refuse other requested tasks or content/sandbox/test inputs.
  Shared build outputs isolated under platform/build/play-read-only-host.
  No SDK or adapter added to ordinary builds, no test APK or Activity
  created, no manifest/account/store configuration or version change.
- Real SDK factory is compile-only here, no call site. Checks Android
  application context exact package org.syriacplatform.commerce.fixture,
  debug flag and SANDBOX Google non-consumable scope. A package/debug
  check is only a fixture safeguard, not proof of Play account/app/channel.
  No ordinary app or R2 sandbox ID accepted. No factory call from tests.
- Android main Looper serialization; all callbacks posted, not reentrant.
  Per-session client, explicit connection/reconnection, typed response
  categories without debug messages, pending one-time support, manual
  close and exact native session/inventory ticket checks. Failed
  submissions retire the owner connection per C.2. Global updates ignore
  raw rows/status and requery current INAPP inventory; stale sessions,
  canceled or replaced query results cannot be applied. No automatic
  service reconnection enabled. No purchase, acknowledgement, consumption,
  authorization, local entitlement write, download or raw SDK logging.
- SDK projections bound rows/IDs/tokens and do not inspect failed results.
  Existing C.1 classifier interprets observations; it is not an
  ownership authority. Pending and PURCHASED rows remain only observations
  or unverified candidates.
- Explicit price query for exactly offered selected binding after successful
  empty inventory. QueryProductDetailsAsync maps exact INAPP product and
  unfetched response; no ProductDetails object or offer token retained.
  Display only the store's localized formatted price, currency and micros.
  Conservative fixture rule: one ordinary paid base option with a valid
  purchase-option ID; reject ambiguous multiple offers, wrong product/type,
  discount offer ID/discount info, rental, preorder, limited time/quantity,
  free/malformed price or ambiguous response. Unfetched exact product =
  unavailable for display, never entitlement denial. No invented price;
  no inference of production eligibility from empty inventory or a price.
  Invalidate display and in-flight price ticket on update, new inventory,
  selection, cancellation, disconnect or close. No UI shown.
- Native port has only connect, query inventory, query products and close;
  no launch method. The read-only owner facade does not expose C.2
  purchase/host-end actions; the gateway explicitly throws if a Launch
  is ever submitted. No actual BillingClient session is run. The later
  native launch/recovery mapping, current store eligibility/offer rules,
  real app/store test account, authenticated server reconciliation and
  durable delivery remain separate gates. This gate does not establish
  actual SDK behavior on a phone or store operation.

References (reviewed for this gate):
- https://developer.android.com/google/play/billing/integrate
- https://developer.android.com/google/play/billing/release-notes
- https://developer.android.com/google/play/billing/migrate-gpblv9
- https://developer.android.com/reference/com/android/billingclient/api/QueryProductDetailsResult
- https://developer.android.com/reference/com/android/billingclient/api/ProductDetails.OneTimePurchaseOfferDetails
- https://developer.android.com/reference/com/android/billingclient/api/BillingClient.BillingResponseCode

Eight Android host boundary fixture tests: protected app/channel/scope
and SDK response categories; posted synchronous/background events;
exact current offer/localized display; ambiguous/rental/preorder/
discount/limited offer refusal; global update and switched target;
pending/purchased unverified candidate only; disconnect/new connection/
terminal close; failure/cancellation/late result. Fake client only,
no real Play calls or credentials. Include all C.1/C.2 and earlier opt-in
host regressions.

Author gate (two separate invocations; first verifies the normal source
path with existing test selector, second compiles/tests the opt-in path):
```powershell
cd D:\SyriacPlatform
git pull --ff-only origin feature/occasions-library
cd platform
.\gradlew.bat :shared:testAndroidHostTest -PremoteCatalogContractTest=true --console=plain
.\gradlew.bat :shared:testAndroidHostTest -PremoteCatalogContractTest=true -PplayBillingReadOnlyHostTest=true --console=plain
```
Require BUILD SUCCESSFUL for both and all eight PLAY NATIVE READ ONLY
markers in the second. Gradle may download the pinned SDK on the first
opt-in run. No need to connect a phone or create a Play product/account
configuration. No Kotlin/Android toolchain in agent environment; SDK
resolution/compile/test execution pending author host. Approve only
host/compile boundary if it passes. No production purchase, credentials,
payment, R2/Worker setup, content, database, UI or application version
changes; R2 sandbox remains disabled.

## 2026-12-21 — MO.6.4C.3(a) author host acceptance

At checkpoint `bd21670`, author supplied both successful host invocations:
opt-in build/test in 48s, 33 actionable tasks (21 executed, 12 up-to-date);
ordinary regression build/test in 11s, 33 actionable tasks (16 executed,
5 from cache, 12 up-to-date). Both stored configuration cache entries.
All eight new opt-in fixture tests reported their markers:

- PLAY NATIVE READ ONLY GLOBAL UPDATE / TARGET SWITCH / STALE PRICE AND QUERY OK
- PLAY NATIVE READ ONLY FIXTURE HOST / SDK CATEGORY MAPPING OK
- PLAY NATIVE READ ONLY EXACT LOCALIZED DISPLAY / FRESH INVENTORY / NO PURCHASE OK
- PLAY NATIVE READ ONLY DISCONNECT / RECONNECT / RETIRED CLIENT / TERMINAL CLOSE OK
- PLAY NATIVE READ ONLY SUBMISSION ERROR / CANCEL WAIT / LATE RESULT REFUSED
- PLAY NATIVE READ ONLY PENDING / PURCHASE CANDIDATE / NO AUTHORITY OK
- PLAY NATIVE READ ONLY AMBIGUOUS / WRONG / RENTAL / PREORDER / LIMITED PRICE REFUSED
- PLAY NATIVE READ ONLY SERIAL QUEUE / INLINE AND BACKGROUND CALLBACK OK

Ordinary regression output included the explicit R2 WORKER REDIRECT /
UNAUTHORIZED / DISABLED RESPONSE REFUSED marker. Both tasks succeeded;
not every prior individual marker was resupplied. Accept C.3(a) at
SDK dependency resolution, Android compilation and fake-boundary host
test scope. No actual Play session, store account/product, price read
from a live store, real native phone callback or paid entitlement
acceptance implied. No APK installation or release during this gate.

Proposed next gate, subject to author approval: MO.6.4C.3(b.1) —
isolated Android real-SDK read-only diagnostic. Keep the existing
host-only gate; add a separately opt-in debug-only fixture under the
already reserved application ID org.syriacplatform.commerce.fixture,
with no ordinary app, content, entitlement, R2, purchase UI, launch,
acknowledgement, consume or payment code. Inspect the produced APK
and verify the exact app ID/debug isolation before installation.
Begin with controlled device diagnostics of real SDK connection,
typed responses, callback threading, time-bounded explicit inventory
query if ready, disconnection/recovery/cleanup; do not log raw tokens,
purchase rows, account data, SDK debug messages or raw exceptions.
An unconfigured fixture may be refused by Play; record the refusal as
a negative diagnostic, not successful live inventory or offer validation.
No store price/offer result is expected without a matching configured
product. Real store readiness has a distinct later gate: review exact
test app/package, license-tester setup and product/offer requirements
before any approved console configuration. Official test guidance:
https://developer.android.com/google/play/billing/test .
A license tester can sideload an eligible debug build when the package
matches the configured app; the tester account must be added to the
developer's license-testing configuration. Do not assume this fixture
is registered or licensed. No publishing, production enrollment,
products/prices, purchase launch or real payment authorized now.
Server-side authoritative verification and durable delivery (D) remain
required before any paid access. No changes to regular apps, existing
content, Cloudflare or R2 disabled state. C.3(b.1) proposed, not implemented.

## 2026-12-21 — MO.6.4C.3(b.1) isolated real-SDK device diagnostic

Author approved a separate debug-only fixture, not Play Console setup.
Preserve C.3(a)'s host-only gate; add separately gated
`playBillingReadOnlyDevice=true` only for
`:playReadOnlySandbox:assembleDebug`, no combined flags/tasks, release
variant disabled, outputs isolated under platform/build/play-read-only-device.
Module ID/namespace `org.syriacplatform.commerce.fixture` (previously
reserved), not an ordinary app or prior sandbox. Existing pinned Billing
9.1.0 and default app versions/builds unchanged. Enable the shared read-only
source/SDK only for the two explicit fixture modes; device runner only
in the device mode. No new actual product, account, signing credential,
app registration or price configuration.

- APK inspection before install: exact package ID, debuggable, billing
  permission declared, no direct INTERNET permission, no author content
  package assets (existing Compose/UI resources not claimed absent).
  Manifest no backup and runtime package/debug/no-backup/permission checks.
  Device fixture connects to Play via its service; does not directly
  request network content or contact R2. SDK itself contains billing
  APIs, but the fixture has no app purchase invocation, no offer/price
  query, no acknowledge/consume path, no entitlement creation/storage,
  no production UI or actual liturgical content. No unlink/delete/clear
  existing apps/data. APK install -r only the exact debug fixture.
- Optional typed trace hook on the already tested read-only bridge,
  serialized on the main Looper; record connect call return/failure,
  accepted setup response, accepted exact inventory request/response,
  service-disconnect callback and actual SDK endConnection return/failure.
  Ignore stale/retired replies; observer does not control lifecycle or
  propagate raw SDK strings. Returned SDK close is not proof that a
  remote server disconnected. New host regression verifies synchronous
  setup posted, exact current reply, stale callback suppression and real
  close failure category for a fake client.
- Device runner performs two bounded attempts, each with a new owner and
  separate client. Wait up to 12 seconds for connect; if ready, C.2's
  initial INAPP inventory query, then an explicit fresh query, each
  bounded to 12 seconds locally. Record only the accepted observation
  category (no matching fixture item / unverified pending or purchase
  candidate / indeterminate). Discard obsolete replies, close terminal
  owner, then repeat after a short delay. No automatic SDK reconnection,
  no attempt to force a service-disconnected callback; explicit close/
  new client is distinct from spontaneous service disconnection. A
  timeout retires the local wait, not proof of remote cancellation.
  Never infer live success from a setup OK alone or negative empty state;
  outcome INVENTORY_OBSERVED only when both initial and explicit refresh
  returned usable observations. Not ownership; an empty fixture item
  result is not proof that the store account has no purchases.
- Unavailable, refused or timed-out SDK paths are useful negative
  diagnostics. COMPLETE means both bounded runs reached local terminal
  state with SDK close return (or failed creation/submission without an
  outstanding active client) and isolation checks, not live Play
  inventory acceptance. Actual close failure/trace failure/foreground
  interruption fails or aborts. Trace bounded, private no_backup,
  exact fresh run ID/phase; only fixed markers and typed response
  categories, no purchase records, tokens, account, raw SDK diagnostic,
  raw exception, or system logcat. The diagnostic displays only its
  phase/status. No persistence of ownership.
- The script supports operator-declared Online, Offline and Recovery
  trials. Network state is not measured, changed or forced by the
  script; author manually switches phone connectivity and keeps USB.
  An offline attempt may still reach the local Play service or report
  cached inventory; no assumption of a specific status. Report all safe
  markers, not a blanket claim of server revalidation. First run Online,
  review before Offline and Recovery. No phone or store account data
  collected. With an unregistered fixture the Play service may refuse;
  require separate licensed/configured exact-package diagnostic for real
  test-store readiness. Google test prerequisites:
  https://developer.android.com/google/play/billing/test and lifecycle:
  https://developer.android.com/reference/com/android/billingclient/api/BillingClient .

Author host regression (nine PLAY NATIVE READ ONLY markers, including
SAFE TRACE / STALE CALLBACK / CLOSE FAILURE, and BUILD SUCCESSFUL):
```powershell
cd D:\SyriacPlatform
git pull --ff-only origin feature/occasions-library
cd platform
.\gradlew.bat :shared:testAndroidHostTest -PremoteCatalogContractTest=true -PplayBillingReadOnlyHostTest=true --console=plain
cd ..
```
Then with phone online and connected by USB:
```powershell
.\tools\Test-PlayReadOnlyDeviceSandbox.ps1 -Phase Online
```
Only after reviewing the first run, manually disconnect phone Internet
(Wi-Fi and mobile data) and run -Phase Offline; restore Internet and
run -Phase Recovery. Each invocation independently verifies/builds and
installs the fixture and runs an isolated process. Do NOT interpret
COMPLETE alone as live acceptance; review per-attempt SETUP_REPLY,
INVENTORY_REPLY, OUTCOME and LOCAL_OWNER_TERMINAL plus APK marker.
No Kotlin/Android/PowerShell device execution in agent environment;
host and device author verification pending. Actual Play test account/
app/product setup, offer/launch mapping, backend verification and
durable delivery remain separate approvals. No production app, Cloudflare,
R2 disabled state, DB or content changes.

### MO.6.4C.3(b.1) — author device diagnostic acceptance (2026-12-21)

Author logs for Online, Offline and Recovery each show a successful build
(2m11s, 3s and 2s respectively), verified isolated APK identity/debug/BILLING/
no direct INTERNET/no content, successful installation and two independent
client attempts. All six attempts returned SETUP_REPLY OK, both initial and
explicit refresh INVENTORY_REPLY OK, NO_MATCHING_FIXTURE_ITEM, CLOSE_RETURNED,
LOCAL_OWNER_TERMINAL and OUTCOME INVENTORY_OBSERVED. All three phases
completed with READ ONLY / NO PURCHASE / NO ENTITLEMENT. Aggregate: 6/6
setup replies, 12/12 inventory replies, 6/6 local client closures.
Accept the real-device read-only diagnostic scope only. Network conditions
were operator-declared, not measured by the harness; offline responses may
come from local/cache state and do not establish fresh server contact.
No spontaneous service-disconnected callback or negative SDK result
occurred in these observations. Empty fixture inventory does not establish
account-wide absence of purchases. No real configured SKU, localized price,
purchase launch, acknowledgement, backend verification, ownership or
production-store readiness was tested.

The eight earlier C.3(a) host markers were previously reported successful.
Confirmation of the additional C.3(b.1) host trace regression marker
(PLAY NATIVE READ ONLY SAFE TRACE / STALE CALLBACK / CLOSE FAILURE OK)
and BUILD SUCCESSFUL is still pending; absence of this report is not a
test failure. Request the marker or run the documented host command if
not yet performed.

### Proposed MO.6.4C.3(b.2) — configured test-store readiness (approval pending)

First establish a reviewed, isolated Play Console test-only setup for
org.syriacplatform.commerce.fixture: verify current official prerequisites,
exact application identity, test account/license testing, appropriate
restricted testing distribution and a dedicated test-only one-time
product. If Play requires an uploaded signed release-format artifact,
prepare a separately reviewed restricted fixture artifact instead of
publishing the existing debug diagnostic APK. No production release,
production products or commercial pricing decisions. Do not use the
existing Tahra, Occasions or Shhimo applications as the fixture. Then,
under a separate test gate, query the configured product and its actual
localized display price read-only; no purchase launch, acknowledgement,
consumption, entitlement publication or delivery. Subsequent transaction
tests and authenticated server authority remain separately reviewed
steps. No Play Console changes, production app changes, R2/Cloudflare
changes or Kotlin changes were made by this documentation checkpoint.

## MO.6.4C.3(b.2) — approved test-store preflight (2026-12-21)

Author located and reported the C.3(b.1) missing host test marker:
`AndroidPlayReadOnlyBridgeTest > traceOnlyReportsAcceptedSdkCategoriesAndActualCloseOutcome`,
`PLAY NATIVE READ ONLY SAFE TRACE / STALE CALLBACK / CLOSE FAILURE OK`.
This confirms that individual test's successful marker; the final build
status of that specific host invocation was not separately supplied.
The prior device diagnostic acceptance stands. Author approved starting
C.3(b.2).

Review current official Google documentation before console changes:
- https://developer.android.com/google/play/billing/test — license testers
  can use sideloaded debug versions when package identity matches the
  Play-configured application; not proof that a new package can be
  configured without an initial upload.
- https://support.google.com/googleplay/android-developer/answer/9859152
  — create a separate app draft; current UI may ask for package name.
- https://support.google.com/googleplay/android-developer/answer/6062777
  — license tester list, matching active tester account/package, published
  test-track app and test product prerequisites; internal track recommended.
- https://support.google.com/googleplay/android-developer/answer/9845334
  — internal-track tester access and license testing are distinct; avoid
  real charges and unrestricted access.
- https://support.google.com/googleplay/android-developer/answer/1153481
  — unique, immutable one-time product identifier and BILLING permission.

Stage 1 operator action: create only the isolated Play Console app draft,
proposed display name `SyriacPlatform Commerce Test`, package
`org.syriacplatform.commerce.fixture` (if requested), English default,
App, Free base app. This is a fixture, not a customer offering. Verify
declarations truthfully; do not change existing Tahra/Occasions/Shhimo,
start production/open release, create a product yet, upload any current
debug artifact, or share keys/accounts. Stop at the new app dashboard
and report its state, with private account data excluded from screenshots.
If Console offers a suitable test-specific route, review before upload.
License tester setup is account-scoped: prefer a dedicated controlled
test Google account on the phone, preserve existing lists and settings,
and separately restrict internal-track testers. No merchant/payment
profile changes without specific review.

The existing source is opt-in debug-only; release variant is disabled.
If initial upload/internal-track setup is required, prepare a separate
reviewed, explicitly gated signed test artifact with exact fixture ID
and no real content/direct Internet/purchase launch/entitlement. Do not
enable an unrestricted release of the current diagnostic or sign using
a production app's key. Report the Console prerequisites first, then
prepare and validate the isolated artifact. Select a dedicated immutable
test product ID matching the reviewed fixture mapping only after app
identity is established; localized display price read-only next. No
purchase, acknowledgment, consumption or authority changes now.

Preflight documentation only: no Play Console action performed by the
agent and no code, production app, R2, or Cloudflare changes.

### MO.6.4C.3(b.2) — isolated registration bundle (2026-12-21)

Author reported creating the independent Console app after reviewing its
declarations; English UK selected. No Console state or export compliance
classification independently verified. Keep Draft/Internal testing only,
never open testing or Production.

Code checkpoint 1b0b8ba adds standalone Gradle build
platform/playStoreFixture, not included in normal settings. Only explicit
:app:bundleRelease with -PplayStoreFixtureBundle=true; debug variant disabled,
unsigned nondebuggable release-format AAB, exact fixture package
org.syriacplatform.commerce.fixture, versionCode 1, version 1.0-internal.
Inherit SDK versions and Billing 9.1.0 from existing catalog; no :shared,
author content or production key. Single user-requested foreground Play
setup/close diagnostic with 12-second bound, retirement on stop,
no raw callbacks/payloads logged, no direct INTERNET, no backup, no
inventory/product query, purchase, acknowledgement, consumption,
entitlement or delivery. The debug-only read-only bridge is unchanged.

Author build:
```powershell
cd D:\SyriacPlatform
git pull --ff-only origin feature/occasions-library
.\tools\Prepare-PlayCommerceInternalBundle.ps1
```
Script builds unsigned AAB, checks ZIP structure, rejects unexpected
modules/assets/native libraries/signature entries, prints SHA256/path.
Stop here. ZIP check is NOT manifest validation; actual bundletool
validation and manifest inspection, dependency/export review and dedicated
local upload-key signing with exact signed-file verification required
before upload. No production key, secrets in logs or repository. See
https://developer.android.com/build/building-cmdline and
https://developer.android.com/tools/bundletool . Debug sideload and
Play-signed fixture share a package but have different signing identities;
no automatic uninstall/clear/overwrite. Review license testing and the
internal tester track before distributing anything. The registration
artifact is not the later configured price diagnostic.

No Android build/PowerShell execution in agent environment; author build
pending. No signing, upload, test account/product configuration,
production app, Cloudflare, R2 or public release action performed.

### MO.6.4C.3(b.2) — unsigned AAB build passed; inspection pending (2026-12-21)

Author Windows result: BUILD SUCCESSFUL in 2m32s, 46/46 tasks executed;
PLAY INTERNAL FIXTURE UNSIGNED BUNDLE STRUCTURE OK / NO ASSETS / NO NATIVE LIBS;
exact retained app-release.aab SHA256
2661c432053b74b176bbe0a1e7c022663738af756791714086efc9830a12b450.
Not signed, installed, or uploaded. This accepts only build and ZIP structure,
not the actual manifest, live setup, full legal compliance or Play acceptance.
Code checkpoint 1196f57 adds Inspect-PlayCommerceInternalBundle.ps1:
recheck exact author digest, fetch official bundletool-all 1.18.3 from
https://github.com/google/bundletool/releases/tag/1.18.3 if not cached,
require SHA256 a099cfa1543f55593bc2ed16a70a7c67fe54b1747bb7301f37fdfd6d91028e29
(corroborated by ScoopInstaller/Main bucket/bundletool.json and MixinNetwork
verify-mixin-apk.sh, not claimed as an independently retrieved vendor digest).
Reject changed cached binary, validate bundle, dump actual base manifest,
verify exact app ID, version 1, min/target 26/36, nondebug/no backup,
expected BILLING permission/no direct INTERNET, reviewed permission list,
only the expected exported launcher, and unchanged retained SHA256. Unknown
permissions or components fail for explicit review. No signature or upload.
Author test:
```powershell
cd D:\SyriacPlatform
git pull --ff-only origin feature/occasions-library
.\tools\Inspect-PlayCommerceInternalBundle.ps1 -ExpectedSha256 "2661c432053b74b176bbe0a1e7c022663738af756791714086efc9830a12b450"
```
Do not rebuild the retained unsigned AAB. PowerShell/device-side execution
not available in agent environment. Stop after inspection, report markers
or refusal; decide signing after review. Never use a production key or
upload to production/open testing. No changes to ordinary apps or Console.

### MO.6.4C.3(b.2) — real manifest inspection stopped at exported-component gate (2026-12-21)

Author result: retained AAB and pinned bundletool digest accepted; bundletool
validate passed; actual manifest ID/version/target/nondebug/no-backup passed;
BILLING, ACCESS_NETWORK_STATE and fixture-specific non-exported receiver
permission only, no direct INTERNET. Strict exported launcher check refused.
Cause not yet established; do not accept or sign the artifact. Diagnostic-only
inspector change reports actual component types/names, exported and permission
attributes and intent-filter action/category names, then applies the original
unchanged gate. Rerun against the exact retained SHA256 above, no rebuild.
Return markers from PLAY INTERNAL MANIFEST ID onward. No AAB, manifest,
dependency, ordinary app, signing, publication, Console or R2 changes.
PowerShell execution remains author-side; further acceptance pending.

### MO.6.4C.3(b.2) — actual external profiling receiver identified; rebuild required (2026-12-21)

Author inspection identified exactly two exported components: the expected
InternalFixtureActivity with MAIN/LAUNCHER, and
androidx.profileinstaller.ProfileInstallReceiver protected by DUMP, with
INSTALL_PROFILE, SKIP_FILE, SAVE_PROFILE, BENCHMARK_OPERATION filters. The
other reported Billing/Google/AndroidX components explicitly have exported=false.
AndroidX documents this receiver as intended for external profiling tools,
not ordinary runtime use (https://developer.android.com/reference/androidx/profileinstaller/ProfileInstallReceiver).
DUMP is not intended for third-party applications; its presence here is a
receiver-side required permission, not a requested app permission.
Exclude only this receiver from the standalone fixture's merged manifest
using tools:node="remove" (https://developer.android.com/build/manage-manifests).
No library removal, startup initializer removal, changes to Billing,
ordinary apps, content or signing. The inspector now requires receiver
absence and explicit exported values, uses XML LocalName for the activity
node type (not an ambiguous PowerShell XML-adapted Name property), and
retains the one-exported-launcher gate. No waiver.
Rebuild unsigned AAB with Prepare-PlayCommerceInternalBundle.ps1; the
previous digest is no longer the target. Inspect the new exact SHA256 with
Inspect-PlayCommerceInternalBundle.ps1 and report successful final markers
or refusal. Windows/Gradle and device verification are pending; no signing,
upload, install or Console changes. This is not live Play acceptance.

### MO.6.4C.3(b.2) — actual isolated unsigned AAB inspection passed; upload-key preparation (2026-12-21)

Author result: exact retained unsigned SHA256
68dea3a2b908a23fe643ed5a3e15dfd01b24b2033007484116427ea9551b98b4;
bundletool validation, actual ID/version/min/target/nondebug/no backup,
expected permissions/no direct INTERNET, profiling receiver absent and
exactly one exported component (InternalFixtureActivity MAIN/LAUNCHER)
all passed. This supersedes the rejected prior artifact. Retain the exact
new unsigned file, do not rebuild. No Play account or live Billing
acceptance yet, no signature/upload/install performed.

Next, dedicate an upload key strictly to org.syriacplatform.commerce.fixture,
never reuse Tahra, ordinary app, production, debug or authority keys. Use
Play App Signing with Google-generated app-signing key for this fixture
(https://developer.android.com/studio/publish/app-signing). The local key
is PKCS12, RSA 3072, SHA256withRSA, validity 10000 days, alias
commercefixtureupload, generic test-only certificate subject. Store outside
repo under %LOCALAPPDATA%\SyriacPlatform\PlayCommerceFixtureUpload. New
Initialize-PlayCommerceInternalUploadKey.ps1 prompts via keytool, does not
accept password arguments or write credentials, refuses existing key/cert
overwrite, exports public DER certificate and displays public SHA256 only.
If public export fails after key creation, keep the key and, once reviewed,
use -ResumePublicCertificate to export without regenerating it.
Backup encrypted private keystore safely outside repo and store password
separately; no private file/password in chat, commits, or Console. Only
public cert SHA256 and final marker should be reported. No signing/upload
in this step; exact signed artifact verification is a separate gate.
PowerShell/Windows execution remains author-side.

An ephemeral Linux keytool smoke test confirmed RSA generation, DER export
and SHA256 certificate fingerprint equality; it did not create the owner's key.


### MO.6.4C.3 - Exact retained fixture AAB signed and verified (2026-12-21)

Author Windows acceptance: dedicated local upload key generated successfully.
The exact previously accepted unsigned AAB was signed without rebuilding.

Unsigned AAB SHA256:
68dea3a2b908a23fe643ed5a3e15dfd01b24b2033007484116427ea9551b98b4

Signed AAB SHA256:
48454b0150e77e0a9d29c885c97d4205ba81c2b28fa24340a2c2653ab5b9d590

Dedicated public upload certificate SHA256:
b3c193051c7e9ed441e5007a455fd95a96c93b3f08949b3753679979cc0500cc

Sign-PlayCommerceInternalBundle.ps1 passed on the author's Windows machine.
The existing unsigned inspection gates passed again.
JAR signature verification, exact signer certificate verification,
single-signer enforcement, payload entry equality, signed bundletool
validation and retained unsigned SHA256 verification all passed.

Synthetic verifier tests rejected modified, added unsigned, missing
and duplicate payload entries, and additional signing metadata.

Expected self-signed certificate and timestamp warnings were observed.
Final marker: PLAY INTERNAL SIGNED AND VERIFIED / NOT UPLOADED.

The signed artifact is app-release-signed.aab in the isolated fixture
release output directory. Build artifacts are excluded from Git.
No credentials or private keys are stored in the repository.
No regular application changes, upload, installation or Play Console
actions were performed.

Next gate: isolated Play Console application registration and Internal
Testing setup using the exact accepted signed AAB.
Live Billing acceptance remains pending.

### MO.6.4C.3(b.2) - Play Internal release and device setup/close acceptance (2026-12-21)

Author Console screenshots: version code 1 (1.0-internal), exact fixture
package org.syriacplatform.commerce.fixture, Internal testing track Active,
Available to internal testers, released 21 Dec 22:48; Not reviewed and
temporary package-based app name. No production/open/closed rollout.
Console accepted the signed artifact documented at checkpoint 2148082.
The no-testers warning was addressed by selecting the dedicated one-member
test list; missing deobfuscation mapping was an expected warning because
the fixture's release build sets isMinifyEnabled=false. Licence testing
was saved with that same one-member list and RESPOND_NORMALLY; account
identifiers are not recorded here. The initial opt-in download showed
Item not found, then became available and installed successfully.

Author device evidence: pm list packages -i returned the exact fixture
package with installer=com.android.vending; dumpsys reported versionCode=1,
versionName=1.0-internal, targetSdk=36, minSdk=32. The accepted AAB manifest
and Console report minSdk 26. The installed APK minSdk difference may be
from device-targeted APK generation (bundletool supports variant-level
minSdk injection; https://github.com/google/bundletool/releases/tag/1.18.2).
Exact cause for this Play-generated APK not independently verified; this
is not a change to the source/declared AAB minSdk or acceptance of all
supported device variants.

Author screenshot after pressing Check Google Play connection displayed
"Play setup OK. Not a purchase or ownership check. Connection closed."
Reviewed InternalFixtureActivity.java: this status requires accepted
BillingResponseCode.OK and local endConnection without a reported
exception. This accepts release distribution and the foreground
setup/close diagnostic on the author's phone only. No configured product,
price lookup, purchase, server verification, entitlement or content
delivery was tested; successful setup alone does not establish those.
Do not promote the fixture beyond Internal testing.

Next gate: create a dedicated one-time test-only product in this exact
isolated Play app. The existing PlayReadOnlyDeviceDiagnostic.kt binding is
SANDBOX / GOOGLE_PLAY / org.syriacplatform.commerce.fixture /
fixture_occasion_370 / NON_CONSUMABLE; it is not a production product or
real right. Use this exact product ID, one ordinary Buy purchase option,
no offers/rental/subscription/discount/preorder, a positive test price,
and restricted availability. Review Console tax/compliance and any
merchant/payment profile prerequisites truthfully; do not change account
payment settings or other apps without separate review. Product ID is
immutable after creation. User must confirm displayed configuration and
activation before coding the configured price test. Next test reads
actual localized price only, with no purchase launch, acknowledge,
consume, entitlement or delivery. No app code, R2/Cloudflare or ordinary
app change in this documentation checkpoint.

### MO.6.4C.3(b.2) - Configured test product active; isolated price diagnostic v2 (2026-12-22)

Author Console screenshot confirms product fixture_occasion_370, name
Commerce Test Item, the test-only description, Digital app sales,
purchase option fixture-buy / Buy / Backwards compatible, Switzerland
as its sole displayed region, and Active status (last updated 21 Dec).
The proposed CHF 1.00 price is not visible on that screenshot; it is
not independently verified or asserted as a returned store price.
No other option or offer is shown. The author performed these Console
actions; the agent has not changed Console settings or account data.

The next isolated release-format bundle retains the same fixture package,
SDK versions, standalone gated Gradle build, no backup, no direct INTERNET,
no shared/content dependency and pinned Billing 9.1.0. Version code 2,
version name 1.1-internal. Retain the existing setup-only button and add
an explicit foreground Read test product and price button. Require Play
installer attribution for the product query (not proof of ownership).
Connect and query with separate 12-second bounds, ignore stale/duplicate
callbacks and purchase updates, close on completion/disconnect/stop;
reported close failure blocks further attempts in this activity.
No automatic reconnect or query, no purchase flow, purchase inventory,
acknowledgment, consumption, account information, token extraction,
persistence, entitlement or content delivery.

Use queryProductDetailsAsync for exactly INAPP / fixture_occasion_370.
Require successful response, one exact product, no unfetched siblings,
one exact fixture-buy ordinary option (same checks for a single
backwards-compatible response), no rental/preorder/discount/time window
or distinct offer ID. Require a nonempty bounded product name, store
formatted price, currency code and positive price micros. Report only
these display values and fixed diagnostics/response codes; do not log
raw SDK objects or debug messages. No local expected-price fallback;
a successful read is not ownership or a real transaction.
Relevant SDK references:
- https://developer.android.com/reference/com/android/billingclient/api/QueryProductDetailsResult
- https://developer.android.com/reference/com/android/billingclient/api/ProductDetails
- https://developer.android.com/reference/com/android/billingclient/api/ProductDetails.OneTimePurchaseOfferDetails
- https://developer.android.com/google/play/billing/one-time-product-multi-purchase-options-offers

Synthetic Java checks against fake SDK result objects passed for actual
returned price/currency, single-option fallback, wrong product/option,
extra/discount/rental/preorder options, missing/zero price, invalid
currency/name, non-OK and unfetched/mixed results. A separate synthetic
activity with fake Android/Billing interfaces passed setup-only,
one-product query, close, stale reply after close/stop and close-failure
checks. These are smoke checks, not Android SDK compilation, real
Billing 9.1.0 execution or device acceptance. Windows build, PowerShell
and real Play execution remain author-side.

The existing preparation script copies retained exact accepted v1
artifacts (if present) into ignored app/build/accepted-v1 before
rebuilding, checks digests, refuses unexpected old signed output
and refuses rebuild when signed v2 already exists. Keep an independent
backup if desired; clean can remove build output. The inspector now
requires versionCode 2 / versionName 1.1-internal, preserving all other
actual merged manifest, component, permission and bundle gates.
Signing retains the dedicated existing upload key and exact digest
checks; output is app-release-v2-signed.aab, never overwrite a signed
output. No new key or certificate required.

Author next step:
```powershell
cd D:\SyriacPlatform
git pull --ff-only origin feature/occasions-library
.\tools\Prepare-PlayCommerceInternalBundle.ps1
```
Stop after build/ZIP structure; report actual new unsigned SHA256 and
final markers (or failure). Inspect with the new SHA256 separately
before author-side signing and Internal testing update. Do not rebuild
the inspected artifact, sign/upload now, create another app, promote
any release or modify ordinary apps/Cloudflare/R2. Test the Play-
installed version 2 and actual returned price later.

### MO.6.4C.3(b.2) — live configured product/price diagnostic accepted (2026-12-22)

Author built checkpoint faecb631d10bede9350d7b4d28ab115d5a98e889 on
Windows: BUILD SUCCESSFUL in 54s, 46 actionable tasks (19 executed,
27 up-to-date), actual Java compilation succeeded; both exact v1
artifacts were preserved. The reported v2 unsigned AAB SHA256 is
a9526d0cfcbfa34be4cf98ff864dd1c8cbae8b29b6b7c2bc24a1e8e15061863c.
Exact digest and bundletool 1.18.3 validation passed; actual fixture
manifest ID/version 2/target 36/nondebug/no backup, expected
permissions and no direct INTERNET, external profiling receiver absent,
only expected exported launcher all passed. Author reported
PLAY INTERNAL SIGNED AND VERIFIED / NOT UPLOADED; the v2 signed
app-release-v2-signed.aab SHA256 is
5d50eafdf9b25823224c983c441d7df49ab44ed7cfc3d59d0ad3952896dff480.
Dedicated previously accepted public upload certificate:
b3c193051c7e9ed441e5007a455fd95a96c93b3f08949b3753679979cc0500cc.

Author Play Console preview showed new bundle 2 (1.1-internal),
API 26+, target 36, no device support changes in displayed rows,
2.42 MB new install and 625 KB update estimates; old v1 not included.
One warning was collapsed in the screenshot, so its actual text was
not supplied for independent confirmation. Author subsequently
showed the v2 UI running on the phone; exact new device dumpsys
version/installer output not separately supplied. Successful product
query from the reviewed v2 code also requires installer attribution
to com.android.vending; this is not cryptographic proof of source.
Internal testing only, no public release requested or authorized.

First real device query returned:
  Test product unavailable (status code 4).
  No price accepted.
  Connection closed.
This is UnfetchedProduct.StatusCode.NO_ELIGIBLE_OFFER, not
BillingResponseCode.ITEM_UNAVAILABLE. Google documents that the product
is found but an eligible offer/purchase option is not available:
https://developer.android.com/reference/com/android/billingclient/api/UnfetchedProduct.StatusCode .
The author screenshots showed the active Google Play country Lebanon,
and the exact fixture purchase option available only in Switzerland
with CHF 1.00. Country mismatch explained the observed refusal.
No account identifier is stored here. The author installed the official
Play Billing Lab and was instructed to apply a temporary Swiss Play
Country override as the existing license tester, without real payment
methods, out-of-app purchase test, or permanent Play country change.
https://developer.android.com/google/play/billing/test supports regional
test overrides with a two-hour expiry. Exact override setup screen
and permanent account country after the test were not separately
provided; no permanent change is claimed.

Author screenshot of the subsequent positive result:
  Product details OK (read-only).
  Product ID: fixture_occasion_370
  Purchase option: fixture-buy
  Name: Commerce Test Item
  Play price: CHF 1.00
  Currency: CHF
  Price micros: 1000000
  No purchase or ownership check.
  Connection closed.

Accept actual read-only product ID, eligible purchase option, name,
formatted localized price, currency, price micros and local connection
close on this author's device. The observed unavailable-option path
did not display a fallback/cached price. This validates the configured
synthetic fixture only; it does not validate a transaction or a
purchase/ownership state, refund, acknowledgement, pending purchase,
server verification, authenticated ownership or content delivery.
No purchase flow, real payment or entitlement has been tested or enabled
by the v2 app. Other apps and R2/Cloudflare remain unchanged.

Next separately reviewed gate: plan an isolated license-tester purchase
flow using only the test payment instruments, no live payment methods
or production products. Explicitly review cancellation, pending and
successful test transaction handling; never grant a real content right
from client-side purchase data alone, and design the test acknowledgement,
refund/revocation/reset and authority boundary before executing a
successful purchase. Keep current v2 as accepted read-only baseline.
No code or Console changes in this documentation checkpoint.


### MO.6.4C.3(b.3) — isolated checkout and purchase-state diagnostic v3 (2026-12-22)

Author approved continuing after the live v2 read-only acceptance.
Keep the exact same isolated registration, product ID, one-time ordinary
buy option, restricted Internal testing track and dedicated upload key.
The v3 package is org.syriacplatform.commerce.fixture, versionCode 3,
versionName 1.2-internal. No shared module, content assets, direct INTERNET,
backup, debug variant, production product, R2 or authority dependency;
Billing 9.1.0 remains unchanged. No release promotion.

Scope and operator safety:
- Google Play Internal testing alone does not make transactions free.
  Only the controlled license-tester account, matching Play-installed
  fixture, and the official Play checkout visibly identifying a test
  purchase with a mock test instrument are permitted. Installer
  attribution and an in-app confirmation are not proof of test mode.
  Never choose a real card, balance or payment instrument. Cancel if
  account/test status is uncertain; if Swiss availability is absent,
  use the authorized temporary Play Billing Lab country test setting
  (not a permanent account change). No other offer, price or region
  is needed.
- First live v3 test is **cancel only**: confirm the account and mock
  instrument notice in the official Play checkout, cancel without
  approving a payment, return to fixture, report USER_CANCELED and
  query inventory again. Stop before a successful or pending payment.
- Retain v2 product-read and connection buttons. Add explicit Read test
  purchase state (INAPP inventory) and Open test checkout. No checkout
  until an explicit successful empty inventory read; repeat a fresh
  preflight inventory and exact product/option query for each launch.
  Existing, unknown, pending, extra or malformed purchase records and
  failed inventory refuse checkout. The store still enforces ownership
  and availability; empty client inventory is not authoritative proof.
- Checkout additionally requires the actual Swiss currency CHF and
  1000000 micros (CHF 1.00) accepted for this synthetic fixture, a
  nonempty offer token and an explicit confirmation with the returned
  formatted price. This restriction applies to checkout only; the
  read-only diagnostic still shows actual valid localized prices.
  No cached product details, fallback price or automatic launch.
- Launch BillingFlowParams with exact returned ProductDetails and exact
  offer token, on the main thread while resumed. Setup OK, launch OK,
  and a purchase callback are distinct. Handle USER_CANCELED separately;
  report other response codes without raw debug strings. Read-only state
  checks require exactly one purchase from the fixture package for the
  configured product and quantity 1. Only display PENDING or PURCHASED
  plus the latter's acknowledgement flag; unknown states refuse.
  Any callback may be unrelated/ambiguous; never interpret as verified
  payment or entitlement. No getPurchaseToken, order IDs, account
  identifiers, raw JSON, signatures, logs, local state persistence,
  acknowledgement, consumption or content privileges.
- Connection, inventory and product queries each have 12s bounds;
  confirmation has 30s; checkout has 180s (waiting for a callback,
  not a payment settlement deadline). Preserve the bounded connection
  across onStop only while Play checkout covers the fixture. No auto
  restart or retry on resume; close on terminal result/timeout/
  disconnection/destroy; stale callbacks retired; close failure blocks
  buttons. After any checkout launch attempt, require a fresh explicit
  empty inventory read before another checkout. If result is missing,
  treat as unknown and reconcile manually. Recreated Activity also
  requires a new explicit empty read.

Further test plan, separate live approval after cancel acceptance:
1. Verify explicit mock decline, then a slow mock decline/PENDING and
   later manual state query (including reopening fixture). No right.
2. Only after that review, an approved mock test purchase can be
   observed in v3 without acknowledgement. This is deliberately a
   diagnostic of the unacknowledged path; Google documents automatic
   refund after about three minutes for unacknowledged license-tester
   purchases. Check the Orders view and verify no current purchase
   returned before repeating; if still owned, stop and review refund
   AND revoke of the exact test order in Console. No consume/reset
   of production or other orders; no assertion of refund from an
   empty client query alone. If a real instrument is ever used
   accidentally, stop and review the actual order/refund separately.
3. Implement a separate controlled backend proof gate before testing
   durable acknowledgement. Use Play Developer API productsv2 GET
   scoped to the fixture package; require official testPurchaseContext,
   correct product/purchase option/quantity, PURCHASED, appropriate
   unconsumed/acknowledgement state and unique token binding. Never
   export purchase tokens in chats/screenshots/logs, put credentials in
   the app, or issue a real Occasion right from test evidence. Keep test
   proof and simulated durable delivery separate from real entitlements;
   acknowledge only after verified durable delivery, idempotently, via
   the official acknowledgement API. Pending, unknown or wrong-scope
   evidence never acknowledges. Later verify restored acknowledged
   state and exact test-order refund/revocation with server reconciliation.
   API credentials, protected token transport, ledger and authorization
   remain a separate design/implementation gate, not in v3.

Official references (reviewed):
- https://developer.android.com/google/play/billing/test
- https://developer.android.com/google/play/billing/test/one-time
- https://developer.android.com/google/play/billing/integrate
- https://developer.android.com/google/play/billing/one-time-product-multi-purchase-options-offers
- https://developers.google.com/android-publisher/api-ref/rest/v3/purchases.productsv2/getproductpurchasev2
- https://developers.google.com/android-publisher/api-ref/rest/v3/purchases.productsv2
- https://developer.android.com/google/play/billing/security

Synthetic Java compilation against fake Android/Billing interfaces
(source/target 11 on host JDK 21) and smoke execution passed: connection/
product display, explicit inventory gate, local and Play cancellation,
checkout across onStop, stale callback refusal, pending/purchased
observations, wrong product/quantity/price and error refusal, timeout,
failed launch and close failure. These fake interfaces do NOT validate
the actual Android SDK/Billing 9.1.0, real checkout lifecycle or store.
No actual Windows Gradle/PowerShell, payment or device action performed.

Preparation script preserves exact accepted v2 unsigned and signed
artifacts under ignored app/build/accepted-v2 (with SHA256 checks and
no overwrite), retains the v1 gates and refuses rebuild when signed v3
already exists. Keep independent copies outside build if desired.
Inspector requires actual version 3 / 1.2-internal, retains SDK,
permission, exported component and manifest verification; signing
destination is app-release-v3-signed.aab with existing dedicated key
and signer/payload checks. No new key, signing or upload yet.

Author next step (unsigned build only):

```powershell
cd D:\SyriacPlatform
git pull --ff-only origin feature/occasions-library
.\tools\Prepare-PlayCommerceInternalBundle.ps1
```

Stop after unsigned build, report final markers and SHA256 (or refusal).
Actual manifest verification, exact retained signing and Internal testing
update are separate gates. Do not initiate any purchase on v2 or change
the Console configuration at this stage. No regular app, production
signing, Cloudflare/R2 or author database changes.

### MO.6.4C.3(b.3) — v3 unsigned build, manifest inspection and signing accepted (2026-12-22)

Author Windows execution of code checkpoint
dad803bb8ade040575949433bd19531860147649:
BUILD SUCCESSFUL in 49s, 46 tasks (19 executed, 27 up-to-date);
actual Java compilation and unsigned structure checks passed, no
assets/native libraries. V1 signed and both V2 artifacts reported
preserved. Retained unsigned v3 SHA256:
d7140de445a4742dc2c82ceb6152d230795fcc6898501ce6f0dbd5ff1f7c9ab7
Author reported final inspector acceptance, external profiling receiver
absent and exactly one expected exported launcher. Signing script
then reported signed bundletool validation OK and SIGNED AND VERIFIED /
NOT UPLOADED, identical retained unsigned digest and expected dedicated
public upload certificate SHA256:
b3c193051c7e9ed441e5007a455fd95a96c93b3f08949b3753679979cc0500cc
Exact signed v3 SHA256:
cfd10ea3b935daab79fab21c83d1034de6466f961125c8b5bac59a561c766e1a
Artifact: platform/playStoreFixture/app/build/outputs/bundle/release/
app-release-v3-signed.aab. No rebuild, signing key change or new
product needed. Acceptance is based on the author's reported script
markers, not independent access to the binary or device.

Next: upload only this exact retained signed v3 AAB to existing
org.syriacplatform.commerce.fixture Internal testing track; verify
version 3 (1.2-internal), exact test track, restricted tester list,
no unexpected blockers, and old release superseded. At preview,
stop for review of warnings before publishing. No public/open/
closed-track release, no production app, R2, database or pricing
changes. Install/update through Play with the controlled license tester
account after reviewed internal rollout. First checkout test is cancel
only; do not buy. No live v3 checkout or inventory evidence yet.


### MO.6.4C.3(b.3) — live v3 empty inventory and checkout cancellation accepted (2026-12-22)

Author Play Console preview screenshot showed Internal testing release
3 (1.2-internal), API 26+, target 36; new install estimate 2.43 MB
(5 KB above previous release), update estimate 625 KB. Warning text
and final rollout page were not supplied separately. The author's
phone then showed four-button v3 fixture and live inventory result:
  Play inventory: no purchase returned.
  No content granted or acknowledgement performed. Not verified ownership.
  Connection closed.
The checkout button was enabled following the explicit empty read.
Actual v3 device dumpsys/installer report not separately supplied;
reviewed code requires Play installer attribution for inventory and
checkout, which is not cryptographic source proof.

Author supplied official Google Play checkout screenshot for
Commerce Test Item, CHF 1.00, org.syriacplatform.commerce.fixture
(unreviewed), Test card, always approves, and visible no-charge test
order notice. No account identifier or order token captured. Author
canceled without completing purchase. Subsequent fixture screenshot:
  Play checkout canceled (USER_CANCELED).
  No content granted or acknowledgement performed. Not verified ownership.
  Read test purchase state before another checkout.
  Connection closed.
Checkout disabled as intended. Author confirmed matching results;
a separate post-cancel empty inventory screenshot was not supplied.
Accept actual empty pre-checkout inventory, official mock checkout
launch, explicit cancellation callback and close/recheck gate.
No approved or pending transaction, acknowledgement, verified
ownership, refund, revocation, or content grant established.

Next operator test only: read inventory again and require empty;
open checkout, select the mock Test card, always declines (not
the default approving card), verify the no-charge test notice and
controlled tester account, then submit the test attempt. Observe
Play refusal and fixture response, read inventory again and verify
empty before further tests. If test card or notice is absent, cancel.
Do not use a real payment method, approving card, or change Console
product/track. No code/backend/production changes in this checkpoint.
Reference: https://developer.android.com/google/play/billing/test/one-time .


### MO.6.4C.3(b.3) — live v3 immediate mock decline accepted (2026-12-22)

The author supplied the Google Play error screenshot, "Declined by
always denied test instrument", confirming intentional mock refusal.
The fixture returned:
  Play checkout callback: not confirmed. (response code 3)
  No content granted or acknowledgement performed. Not verified ownership.
  Read test purchase state before another checkout.
  Connection closed.
Checkout was disabled, as intended. BillingResponseCode 3 is
BILLING_UNAVAILABLE (a broad billing failure), not a unique decline
code; the official Play error in this particular test establishes the
mock payment refusal. Accept non-success handling, no entitlement or
acknowledgement and the fresh inventory gate. A separate post-decline
inventory screenshot was not supplied; do not assert it was empty.

Next isolated operator test: explicitly read inventory and require
an empty result, then open checkout. Select only the mock Slow test
card, declines after a few minutes, verify the controlled tester and
official no-charge notice before submitting the mock attempt. Cancel
if either is uncertain or the correct instrument is missing. Capture
the callback and manually read inventory promptly; observe PENDING if
returned, checkout disabled, no acknowledgement/content grant. Close
and reopen the fixture (no uninstall or clearing data) and manually
read inventory while pending and again after the delayed decline.
If still pending, wait and query again; if PURCHASED or unexpected
results appear, stop for review. Do not infer a refund or verified
ownership from empty inventory. No approving card, real instrument,
successful purchase, code change, backend, ordinary app or Console
configuration change authorized in this step.

References:
- https://developer.android.com/reference/com/android/billingclient/api/BillingClient.BillingResponseCode
- https://developer.android.com/google/play/billing/test/one-time


### MO.6.4C.3(b.3) — unexpected PURCHASED observation; reconcile before continuing (2026-12-22)

During the intended delayed-decline test the author supplied a fixture
screenshot showing:
  Play inventory: PURCHASED (client observation only).
  Acknowledged: no
  No content granted or acknowledgement performed. Not verified ownership.
  Connection closed.
Checkout was disabled. The author reports that after a few minutes
the inventory again returned no purchase. The selected instrument,
official test notice for this particular attempt, any preceding
PENDING callback/inventory, restart behavior, final empty screenshot
and exact order status have not been independently supplied.
Do not mark delayed decline or refund accepted. The observed
PURCHASED state is consistent with an approved transaction, and a
license-tester unacknowledged purchase can be automatically refunded
after approximately three minutes, but empty inventory alone does
not distinguish refund, decline or other explanations. The screenshot
does establish the diagnostic's observed unacknowledged purchased
state and checkout blocking; no real entitlement is established.

Pause new transactions. Ask author to confirm chosen test instrument
and check exact fixture order in Play Console Orders/Play apps order
management for test designation and final status (read-only). Do not
share order identifiers, account email, tokens or other private
details in chat. If the order is not demonstrably a mock order, stop
and review actual payment/refund separately. Once reconciled, repeat
delayed-decline test only if needed; require observed PENDING and
subsequent empty inventory with no grant, including restart check.
No acknowledgement, consume, refund action, purchase retry, code
change, production app or backend change in this checkpoint.
Reference: https://developer.android.com/google/play/billing/test/one-time .


### MO.6.4C.3(b.3) — test order reconciled; delayed decline remains open (2026-12-22)

Author explicitly confirms selection of Slow test card, declines after
a few minutes. Supplied Play Console order details identify the
product as Test: Commerce Test Item, package
org.syriacplatform.commerce.fixture, one-time product
fixture_occasion_370, fixture-buy, quantity 1, billing country CH,
list CHF 1.00, tax/total/estimated revenue each CHF 0.00.
Final order status Refunded; refund button disabled.
Console history (UTC, 22 Dec 2026):
  11:08:28 Pending / order received
  11:09:30 Processed
  11:14:30 Refunded
Elapsed 62 seconds to processing, 5 minutes from processing to refund.
The author previously reported empty device inventory after a few
minutes. No order ID, purchase token or account identifier retained
in these notes. No agent-side Console action.

Accept the observed test-only transaction, client PURCHASED with
Acknowledged: no and blocked checkout, absence of content grant, actual
Console refund and author-reported subsequent empty inventory.
The order's Pending history establishes a store-side pending interval,
not that the app observed PENDING while pending or after restart.
The actual sequence is processing then refund, not the documented
expected direct delayed decline. Cause unresolved; no assertion that
the author selected the wrong instrument or that Google malfunctioned.
Timing is consistent in broad terms with an unacknowledged mock
purchase refund but Console does not establish its cause and observed
5-minute interval differs from the documented approximately 3 minutes.
No durable ownership/acknowledgement, backend verification or
entitlement proven. Source review of current InternalFixtureActivity.java
confirmed describePurchases uses getPurchaseState() and named SDK
PENDING/PURCHASED constants independently, with no mapping from one
to the other. No code change.

Reconciliation permits one controlled repeat of the delayed-decline
scenario only, with fresh explicit empty inventory, correct mock
instrument and official no-charge test notice. Capture the checkout
instrument/notice before submission; capture app callback and manual
inventory immediately upon return. If pending, close/reopen and
manually re-read promptly, then poll manually after the delayed
outcome, and review the new order history. If callback arrives only
after processing, record that limitation; do not invent PENDING.
If unexpected PURCHASED recurs, stop new attempts and reconcile the
exact test order again, then investigate before adding acknowledgment
or backend code. No successful-payment retry, live instrument,
manual refund action, consume, grant or production/backend change
authorized in this checkpoint.
References:
- https://developer.android.com/google/play/billing/test/one-time
- https://developer.android.com/reference/com/android/billingclient/api/Purchase.PurchaseState


### MO.6.4C.3(b.3) — live PENDING observations accepted; current test uses delayed approval (2026-12-22)

Author supplied five device screenshots for the repeat. Empty inventory
with enabled checkout, official Play checkout for Commerce Test Item
at CHF 1.00 with no-charge test notice, and specifically the selected
instrument "Slow test card. Approves after a few minutes" (approval,
not decline). The fixture displays:
  Play checkout callback: PENDING (payment not completed).
  No content granted or acknowledgement performed. Not verified ownership.
  Read test purchase state before another checkout.
  Connection closed.
Two screenshots of explicit inventory show:
  Play inventory: PENDING (payment not completed).
  No content granted or acknowledgement performed. Not verified ownership.
  Connection closed.
Checkout disabled in all pending screenshots. Accept actual pending
callback and pending inventory display/gate/no-grant/no-ack behavior.
Author explains delayed return on previous attempt; this accounts
for missing the early pending interval, but selected instrument in
the earlier attempt was not independently captured. This repeat's
screenshot does establish delayed approval rather than decline.
Restart between the two pending reads is not explicitly confirmed.
The supplied empty inventory screenshot is not confirmed as a
post-settlement result (it appears to precede checkout).
Do not mark direct delayed decline, post-restart observation, or
this new order's final refund as accepted yet.

No new checkout. Ask author to confirm whether the app was closed
and reopened between pending reads, read current inventory and inspect
this latest test order history in Console, without identifiers/tokens.
For an approving test instrument, PURCHASED then refund if unacknowledged
is expected; do not grant/acknowledge/consume or infer refund solely
from empty inventory. Once reconciled, one distinct delayed-decline
test can be reviewed if still needed. No code, backend, production
or Console configuration changes.


### MO.6.4C.3(b.3) — pending survives restart; empty inventory after settlement (2026-12-22)

Author confirms closing and reopening the fixture between the two
previous PENDING inventory screenshots. Author further reports that
inventory subsequently returned "no purchase returned" and checkout
became enabled. Accept the pending state read after app reopen and
the later reported empty inventory/checkout re-enable behavior.
The author described the final result as being in Play Console but
quoted the fixture inventory message, not an order-management status;
do not claim an independently confirmed final refund for this latest
order. Prior separate test order is already confirmed Refunded.
Request the latest exact test order's final Console status and history
(read-only, no identifiers/tokens), and do not start another checkout
until reconciled. Direct delayed-decline outcome remains unverified.
No code, acknowledgement, consumption, live payment, entitlement,
backend, or production changes in this checkpoint.


### MO.6.4C.3(b.3) — delayed approval and subsequent refund reconciled (2026-12-22)

Author supplied current order management screenshots. The latest order
is marked Test: Commerce Test Item for
org.syriacplatform.commerce.fixture, fixture_occasion_370, fixture-buy,
one-time product, quantity 1, country CH, list price CHF 1.00,
tax/total/estimated revenue CHF 0.00, final status Refunded.
History (22 Dec 2026 UTC):
  11:34:59 Pending / order received
  11:36:01 Processed
  11:41:01 Refunded
Processing after 62 seconds; refund 5 minutes after processing.
This corresponds to the previous delayed-approval checkout screenshot
and pending callback/inventory evidence, author-confirmed app reopen
while pending, subsequent reported empty inventory and enabled
checkout. Accept delayed-approval path in isolated v3 with no grant
or acknowledgement and a confirmed Console refund. No independently
captured PURCHASED screen for this exact order; earlier separate
test order established that client state. Refund cause is not shown
in Console; timing consistent with unacknowledged test purchase
handling, not proof of the reason. No order ID, account identifier,
or purchase token recorded here.

The only remaining v3 live scenario from this diagnostic matrix is
the direct delayed decline. One test permitted: explicitly read empty
inventory; choose mock instrument with wording Declines after a few
minutes (not Approves), check the official test/no-charge notice,
capture selection and submit the mock test only. Read PENDING promptly
if returned. After settlement read fresh inventory and verify empty
with no grant/ack; check latest exact order final history in Console
if available. If a cancelled attempt has no order entry, report that
rather than substituting another order. If PURCHASED unexpectedly
appears, stop new attempts and reconcile the mock order, then review
rather than looping. No need to repeat already accepted pending
restart or delayed approval scenarios. No real payment instrument,
acknowledgement, consume, manual refund, code or production changes.
After diagnostic acceptance, separately review controlled server-side
Play proof and durable test acknowledgement design; no real content
entitlement based on client observation alone.


### MO.6.4C.3(b.3) — final delayed-decline author report (2026-12-22)

Author explicitly reports that the selected mock instrument was
Slow test card. Declines after a few minutes, the fixture remained
PENDING and subsequently returned no purchase after a few minutes.
Accept the delayed-decline client scenario at author-report scope.
The accompanying Console screenshot is the earlier 11:08:28 UTC
order already reconciled above, not evidence for the newest attempt.
No new order history or independent final store cancellation evidence
was supplied. Ask author to confirm that no new pending/processed order
remains in the order-management list; if the new attempt produced no
order entry, record that. Do not claim the screenshot matches it, or
repeat an already accepted mock transaction just to obtain a screenshot.
The v3 diagnostic matrix now has author-side observations for all
planned core client scenarios. Keep latest declined-order reconciliation
as a distinct evidence limitation; no new checkout while unresolved.
No actual entitlement, acknowledgement, backend or grant demonstrated.

### Proposed MO.6.4D.1(a) — isolated server-side Play proof contract

Proceed to design/local simulated verification independently of
the last order reconciliation; real Google API requests and explicit
credential/permission setup are separate gates. Preserve accepted v3,
current ordinary apps, shared entitlement architecture and existing
private R2 sandbox. No Console, Google Cloud, Worker, D1 or R2 resource
creation or deployment in this checkpoint.

Start with a read-only local verifier contract using the official
purchases.productsv2.getproductpurchasev2 response model and a strict
fixture-only allowlist (org.syriacplatform.commerce.fixture /
fixture_occasion_370 / fixture-buy / quantity 1 / SANDBOX). The package
is bound by the actual authenticated API request scope, not a client
assertion or fabricated response field. A testPurchaseContext expected
from the genuine API is mandatory; do not accept production, unknown
purchase states, wrong product/option, ambiguous line items, unsupported
offer types or consumed items. Require PURCHASED before eligibility;
PENDING/CANCELLED and indeterminate or malformed transport results
cannot establish rights. Distinguish already-acknowledged evidence
for reconciliation from initial unacknowledged proof; neither generates
an entitlement in this read-only substage. Use synthetic responses and
an injected transport; no live token or API credentials yet. Validate
schema against official documentation before implementation.

Later live proof must remain operator-controlled with a dedicated
least-privilege service identity scoped to the isolated fixture,
protected token handling, TLS, redaction, bounded retries, and no
credentials or raw tokens in client logs, chat, Git or URLs recorded
in infrastructure logs. Before exposed device proof endpoints or
acknowledgement, separately design authentication, installation
proof/challenge, token binding, duplicate/replay/race handling,
durable D1 ledger, authority signatures, reconciliation and explicit
test-only right issuance. A verified token alone is not a secure
installation identity. Reconcile legitimate same-store restoration
and multiple installation rights with transaction uniqueness; avoid
creating a second financial transaction or duplicate logical grant.
Never consume a non-consumable. Acknowledgement will be tested only
after a verified and durably recorded synthetic right, not a real
content grant. No actual purchase or backend write is authorized by
this proposal. No code changes yet; next implementation gate is a
local fake API test suite, with author approval before live setup.

References:
- https://developers.google.com/android-publisher/api-ref/rest/v3/purchases.productsv2/getproductpurchasev2
- https://developers.google.com/android-publisher/api-ref/rest/v3/purchases.productsv2
- https://developer.android.com/google/play/billing/security
- https://developer.android.com/google/play/billing/test/one-time


### MO.6.4C.3(b.3) — final delayed decline reconciled; v3 diagnostic accepted (2026-12-22)

Author confirmed the earlier screenshot was for a previous order.
The replacement Console screenshot shows the latest fixture
one-time product fixture_occasion_370, quantity 1, CHF 1.00 list
price, final status Cancelled (order created 12:53:07 UTC).
Together with the author's report of the selected delayed-decline
mock instrument, PENDING followed by no purchase returned and
checkout availability, this closes the planned v3 client diagnostic
matrix. The new screenshot itself does not identify the payment
instrument or show order history/test designation. Evidence is
limited to author-side measurements and screenshots; no independent
server proof, ownership, acknowledgement or real content grant.
No order IDs or purchase tokens retained here. No further checkout
is needed for this client-stage acceptance.

### MO.6.4D.1(a) — simulated server proof contract implemented (2026-12-22)

Author approved proceeding to server verification. Added isolated
tools/play-commerce-proof/verify-fixture-purchase.mjs and its Node
built-in test suite. No external dependencies or Android/native app
changes. Uses a fixed fixture package, product, purchase option and
unit quantity; all results remain simulated and read-only. The
injected lookup boundary models the GET by package and token, but
does not make any network requests. ProductPurchaseV2 test context
must indicate TEST; pending and cancelled results are distinct and
non-authorizing. Completed proof requires unconsumed quantity 1,
refundableQuantity 1 (no quantity refunded), Google's normalized
completion timestamp, and known acknowledgement state. Separate
outcomes for unacknowledged and already acknowledged evidence;
neither authorizes acknowledgement or grants entitlement. Unknown,
malformed, wrong-scope, non-test and transport failures fail closed.
Token and provider error/body contents never appear in the result.
The fake lookup accepts JSON from a trusted internal boundary only;
it is not an HTTP endpoint or a parser for untrusted client-supplied
proof. No duplicate-key/streaming parser, timeout, retry, credentials,
authentication, durable ledger, token binding or replay protection
is implemented here; these are separate live integration gates.
Strict fields may need confirmation against actual Google API data;
missing evidence remains non-authorizing.

Independent host run using Node v24.24.0:
  node --test tools/play-commerce-proof/verify-fixture-purchase.test.mjs
  50 tests passed, 0 failed.
Next: author runs the same test after a fast-forward checkout.
Then separately configure a dedicated Google service identity for
the fixture and a controlled read-only live Google API lookup.
No Google Cloud, Console, Worker, D1, R2, production app or product
configuration changes, no live purchase, token capture or actual
entitlement/acknowledgement in this implementation.


### MO.6.4D.1(b) — keyless service identity and live cancelled proof (2026-12-22)

Author Windows Node v26.15.1: all 50 simulated classifier tests passed.
Author created dedicated Google Cloud project syriacplatform-commerce-test,
enabled androidpublisher.googleapis.com and created service account
syriac-commerce-verifier in that project. Author Play Console screenshots
and report show app-scoped read-only app information, automatic app
quality read-only access and financial data for the fixture only;
no account-wide grants. Following repeated HTTP 401, advised adding
Manage orders and subscriptions exclusively for that fixture (the general
Google Billing API setup lists financial data and order management).
The author subsequently reports a successful request and keyboard
language change; whether the additional permission was actually saved
and which change resolved the 401 are not independently confirmed.
The extra role, if present, can permit write operations; this diagnostic
does not perform them. No service account private key created as directed.

Cloud Shell operator enabled iamcredentials.googleapis.com and
reported IAM policy update granting Service Account Token Creator
only on the dedicated service account to the author. Use IAM Credentials
generateAccessToken with androidpublisher scope and 600s lifetime.
Credentials and purchase tokens are not captured in this repository
or chat. The operator grant remains in place until this diagnostic
is complete; remove it when no longer needed.

Author's actual read-only Python Cloud Shell probe on the previously
reconciled cancelled test order returned:
  GOOGLE PLAY API CONNECTION OK
  Purchase state: CANCELLED
  Test instrument: TEST
  Acknowledgement: ACKNOWLEDGEMENT_STATE_PENDING
  Product matches fixture: True
  Option matches fixture: True
  Quantity: 1
  Refundable quantity: 0
  READ ONLY / NO ENTITLEMENT / NO ACKNOWLEDGEMENT
Accept live Google service-account authentication and scoped read of
this specific negative test order. No transaction identifier, account
email or token retained. This is a genuine API observation per author
report, not durable verified ownership or independent agent access.

Added operator-only live-fixture-purchase.mjs integrating the prior
classifier with the fixed Cloud Shell project/service account and
keyless, scoped IAM credentials. Only the IAM token POST and exact
fixture Play purchase GET exist; no order write operations. Use TLS,
timeout, redirect refusal, bounded response bodies, encoded opaque
purchase token and sanitized status output. Reuse classifier and
distinguish completed API observations from actual entitlement;
no acknowledgement, consumption, durable ledger or content grants.
For controlled Cloud Shell sessions only, use a hidden input pipe
(no token file, argument, environment variable, echo or history).
No deployment, public endpoint, real purchases, application changes,
R2 access or credential material. Test dependencies are injected;
the unit tests make no live calls. Host Node v24.24.0: 68 tests
passed (50 prior and 18 new), 0 failed. Windows and Cloud Shell
new CLI not yet exercised by author. Next: pull, run the tests,
upload two code-only modules to Cloud Shell, read the same cancelled
order with the actual Node CLI and require CANCELLED. Then read a
previous refunded test order. Only after this acceptance consider a
controlled approving mock test, still no acknowledgement or grants.
Remaining gates: operator-bound evidence, replay and token binding,
durable isolated ledger, acknowledgement design, reconciliation, no
actual rights before the full security architecture.

References:
- https://docs.cloud.google.com/iam/docs/reference/credentials/rest/v1/projects.serviceAccounts/generateAccessToken
- https://developers.google.com/android-publisher/api-ref/rest/v3/purchases.productsv2/getproductpurchasev2
- https://developers.google.com/android-publisher/getting_started


### MO.6.4D.1(b) — actual Node read-only API acceptance (2026-12-22)

Author uploaded the two code-only modules to Cloud Shell and executed
the operator diagnostic with a hidden token prompt. Reported four
observations, each SCOPED_TOKEN_OBTAINED, IAM HTTP 200, Play HTTP 200,
grantsEntitlement false, permitsAcknowledgement false:
- Previous cancelled test order: CANCELLED.
- New immediate approving mock test: API_OBSERVED_PURCHASED_UNACKNOWLEDGED.
- The same approving test order after reported refund: CANCELLED.
- A new delayed-decline mock test during payment: PENDING.

Accept the live read-only fixture diagnostic at author-report scope.
No raw token, order ID, account identifier or credentials recorded.
The most recent pending order's final settlement has not yet been
reported; do not start a further checkout solely to repeat coverage.
No automatic acknowledgement, content grant, deployment or durable
ownership is demonstrated. Cloud Shell operator impersonation remains
for possible controlled follow-up; remove when no longer needed.
No further read-only purchase-state matrix repetition is necessary.

### MO.6.4D.2(a) — local simulated durable transaction ledger (2026-12-22)

To progress without additional live store experiments, implement a
standalone Node SQLite simulation in the two new
tools/play-commerce-proof/simulated-fixture-ledger*.mjs files.
No real Google token, API observation, Android code, cloud resource,
credentials, signatures, acknowledgement, download or actual right
is used. This tests transactional semantics only, before any exposed
endpoint or D1 deployment. The fixture logical product is fixed by the
isolated module. Synthetic source IDs and synthetic subject IDs model
already trusted bindings, not a decision to require user accounts.
Real source identity (protected token uniqueness), installation proof,
request/nonce binding, legitimate restore authorization without a
separate end-user account, multi-installation issuance and additional
eligibility checks still need explicit trusted evidence. A purchase
token alone does not bind a person or installation. Do not wire the
read-only CLI directly into this ledger.

The model persists each source's unique subject, latest trusted
observation sequence, last authoritative sequence and source verdict.
Uncertain/pending data retains the last authoritative verdict and
cannot create one. An older positive cannot establish a decision
after a newer observation. An out-of-order cancellation newer than
the last authoritative state is not masked by later uncertainty.
Identical retries are idempotent, conflicting or older observations
and cross-subject source reuse are refused. A source confirmed cancelled
cannot be made positive again by that same source in this conservative
simulation; independently verified replacement/restoration can restore
aggregate access. Aggregate state changes increment a persistent
sequence, and cancellation of one source does not negate another
independent active source. Source and aggregate changes are atomic
within one local SQLite transaction. All returns explicitly deny actual
entitlement, acknowledgement and download, including simulated positive
states. Observation sequences are trusted synthetic ordering inputs,
NOT provider event sequencing; actual serialized lookup/reconciliation
and stale-response handling remain a distinct design requirement.

Local Node v24.24.0 run: 81 tests passed, 0 failed (68 existing plus
13 new). New tests cover pending/indeterminate, malformed and non-fake
input, idempotency, cross-binding, late authoritative cancellation,
stale/conflicting evidence, terminal denial and new-source restore,
multiple sources, restart, and injected transaction/storage failure.
The new test suite is independent of the Windows Android build and uses
temporary local SQLite files only. Windows author test pending:
```powershell
cd D:\SyriacPlatform
git pull --ff-only origin feature/occasions-library
node --test tools/play-commerce-proof/verify-fixture-purchase.test.mjs tools/play-commerce-proof/live-fixture-purchase.test.mjs tools/play-commerce-proof/simulated-fixture-ledger.test.mjs
```

Limitations: local SQLite transaction control is deliberately not D1
Worker code; an eventual D1 adapter must use atomic conditional writes
and batch semantics with concurrency tests, not transfer BEGIN/COMMIT
calls. No schema migration, production trust, protection against
database restoration/tampering, installation binding, authority signer,
reconciliation worker or acknowledgement outbox yet. Next gate: establish
the trusted boundary for source/installation binding and a D1-compatible
transactional proof/reconciliation design with no public endpoint or
live acknowledgement before review. Keep the already accepted Android
fixture and private R2 sandbox unchanged.
References:
- https://developer.android.com/google/play/billing/security
- https://developers.cloudflare.com/d1/sql-api/sql-statements/


### MO.6.4D.2(a) — author host acceptance (2026-12-22)

Author reported 81 tests, 81 passed, 0 failed/skipped, duration 291.1611 ms
after pulling checkpoint 7907c5b. Accept the isolated local simulated
ledger and earlier diagnostic unit suites. No new actual store checkout,
D1 deployment or entitlement issuance implied.

### MO.6.4D.2(b) — D1-shaped atomic ledger adapter, local test gate (2026-12-22)

Added simulated-d1-fixture-ledger.mjs and its test file under
tools/play-commerce-proof. Keep the tested local SQLite model as the
reference; new adapter uses an injected D1Database-shaped binding and
only prepared SQL / bind / batch, with conditional UPSERTs. No SQL
transaction control in the adapter (D1 manages transactions). Source
binding/ordering and aggregate decision updates are in one batch
together with before/after reads; no client-side read then later write.
Late cancellation, uncertainty, same-sequence conflict, terminal
cancellation, source uniqueness and aggregate sequence semantics match
the reference. The adapter returns only simulated outcomes with all
actual authorization flags false. On storage error, including a lost
reply after commit, retry identical trusted synthetic input, not a new
purchase or a new observation sequence. A mock runs the exact SQL in
local SQLite transactions, including injected rollback and committed-
response-loss scenarios. Local multi-caller test shares a synchronous
SQLite batch emulator; it does not establish real distributed D1
concurrency, replica/session consistency, D1 quotas or deployment.

Ten added test cases, including deterministic 300-observation parity
against the prior SQLite reference, complete rollback, restart,
indeterminate/pending, terminal refund, cross-binding and competing
calls. Independent Node v24.24.0: 91 test cases passed, zero failed
(81 previous + 10 D1-shaped adapter tests). Windows author gate:
```powershell
cd D:\SyriacPlatform
git pull --ff-only origin feature/occasions-library
node --test tools/play-commerce-proof/*.test.mjs
```
No Cloudflare resources or application wiring changed. Actual D1
migration/transaction tests in a separate sandbox are a subsequent
gate, with synthetic identifiers only and no publicly accessible
endpoint or real payment. Need actual D1 compatibility and concurrency
verification before claiming deployment-ready.

### MO.6.4D — next trusted-proof boundary (design constraints)

Keep the author's approved no-independent-user-account approach and
indefinite offline use of an already-verified local license. A
synthetic subject in the ledger is NOT an account or device identifier.
For actual store data, associate unique provider purchase evidence
with an internal entitlement/source identity, distinct from the
installation(s) authorized for that right. Store a protected
server-derived token identifier for deduplication; retain raw token
only where necessary for server revalidation in protected storage,
never logs, URLs exposed to clients, Git, or local license. Define
secret rotation and retention before using actual records. Each
installation must prove possession of its protected key, with a
single-use server nonce and exact scope; the purchase-intent binding,
authenticated provider read and ledger write must be orchestrated by
a trusted server, not claimed in client fields. An optional opaque
purchase-intent identifier passed through the official Billing API
and checked against the provider response can correlate initial
checkout, but must not be presented as a Google account ID.

For eventual Android app/device eligibility, evaluate Play Integrity
standard verdict with server-verified request hash bound to the exact
operation, challenge, installation key fingerprint and relevant
purchase proof digest; the Integrity app licensing verdict concerns
app access and is NOT independent proof that the specific purchasing
Google account belongs to that device or user. Purchase token alone
is not a secure installation identity. With no account system, the
same-store restore path cannot infer a stable Google account ID from
Billing or pretend attestation proves per-product ownership. Before
automated paid restoration, explicitly validate and decide the
remaining bearer-token/relay risk or stronger recovery/binding policy
consistent with the original user-facing goal. Do not silently
introduce logins, device limits, or a real entitlement from a client
inventory report. Controlled fixture-only operator binding can be
tested separately without solving public production restore.

Use trusted serialized provider lookups/reconciliation for the real
source; synthetic input sequences are not a provider clock. Future
reconciliation/notification delivery, replay/idempotent operation
identifiers, safe retry, signed scope-bound decision issuance and
a durable acknowledgement outbox must be designed and tested before
enabling store write access or paid content grants. Acknowledge only
after verified durable right fulfillment; never consume this
non-consumable. No real acknowledgment or public endpoint authorized
by the current test implementation.

References:
- https://developers.cloudflare.com/d1/worker-api/d1-database/
- https://developers.cloudflare.com/d1/sql-api/sql-statements/
- https://developer.android.com/google/play/billing/security
- https://developer.android.com/google/play/billing/developer-payload
- https://developer.android.com/google/play/integrity/standard


### MO.6.4D.2(b) — author host acceptance (2026-12-22)

Author reported 91 tests passed, 0 failed/skipped, duration 263.8112 ms
at checkpoint 9be9127. Accept the D1-shaped local batch contract and
reference parity. No live D1 resource, provider write or actual right
is proven by this gate.

### MO.6.4D.2(c) — isolated remote D1 diagnostic prepared (2026-12-22)

Added a fixed synthetic-only Worker diagnostic, local host tests and
tools/Start-D1CommerceSandboxProbe.ps1. Use a new database named exactly
syriacplatform-commerce-sandbox, distinct from any existing resources.
Use Wrangler local development with the D1 binding remote:true,
not wrangler dev --remote or deploy. The launcher resolves the exact
database name / UUID against the currently authenticated account,
copies only diagnostic code into a fresh temporary directory and
generates a temporary Wrangler config with workers_dev and preview_urls
false, no routes, a single D1 binding, loopback 127.0.0.1:8791.
The local Worker has no store, R2, signing, user, purchase-token,
credential or entitlement interface. Reject non-loopback host,
non-POST, Origin header, request bodies and unexpected query paths.
POST /run uses server-created random synthetic run ID, exclusively
fixed scenarios; POST /check?run=... reads a strictly shaped existing
synthetic run. No actual rights, acknowledgement or download permitted.

Nine fixed live diagnostic groups: initialize/blank new synthetic
subject, pending, durable synthetic decision, duplicate/conflict/binding,
late refund despite uncertainty, independent source restore/aggregate,
competing atomic batches, real constraint failure rollback, durable
read. Preserve prior run rows rather than deleting/resetting data.
A failed test must not be interpreted as successful; possible storage
failure or lost remote response requires review rather than a new
store purchase. After success, independently read that synthetic
run in the actual remote D1 via wrangler d1 execute --remote (not
the local simulator); optionally restart local development and read
the same synthetic run. Only then accept actual remote compatibility.
The genuine D1 database and any resource usage remain under author
control. No public Worker deployment, R2 modifications or payment.

Local Node v24.24.0: all 95 tests passed, 0 failed (91 prior plus four
fixed-probe host cases). The probe used the D1-shaped local SQLite
binding; neither Windows PowerShell launch nor actual Wrangler/D1
remote binding was executed in the agent environment. The launcher
requires the author's Node/npm and Wrangler authentication and a
separate sandbox UUID from the author-created database. Azure/Google
Cloud Shell is not needed. No API keys pasted into chat.

Author instructions (run after pulling this checkpoint):
```powershell
cd D:\SyriacPlatform
git pull --ff-only origin feature/occasions-library
Set-Location $env:TEMP
npx --yes wrangler@4 login
npx --yes wrangler@4 d1 create syriacplatform-commerce-sandbox --location=weur
```
Use the dedicated returned database UUID for the launcher; no other
database ID. If already authenticated login is optional, and if the
dedicated database already exists, verify its identity rather than
creating another. Use --location=weur as location hint, not an
absolute data residency guarantee. Then:
```powershell
cd D:\SyriacPlatform
.\tools\Start-D1CommerceSandboxProbe.ps1
```
At DatabaseId prompt supply just the UUID from the create result.
Once ready, keep that terminal open and execute from a second terminal:
```powershell
curl.exe -sS -X POST http://127.0.0.1:8791/run
```
Report only diagnostic result, not account IDs or credentials.
Next verify actual D1 storage for that run and then stop the loopback
session. No new live purchase required.

References:
- https://developers.cloudflare.com/d1/best-practices/local-development/
- https://developers.cloudflare.com/workers/local-development/
- https://developers.cloudflare.com/d1/cli-commands/
- https://developers.cloudflare.com/d1/configuration/data-location/


### MO.6.4D.2(c) — actual remote D1 diagnostic accepted (2026-12-22)

Author created the dedicated syriacplatform-commerce-sandbox database
and started the Windows PowerShell 5.1 launcher with Wrangler 4.177.0.
Output confirmed the SANDBOX_DB binding is remote (not local), exact
name/ID match, local loopback address and no public Worker deployment.
POST /run returned PASS for all nine fixed synthetic scenarios:
INITIALIZE, PENDING_NO_RIGHT, FIRST_DURABLE_SIMULATED_DECISION,
DUPLICATE_CONFLICT_AND_BINDING, LATE_CANCEL_NOT_MASKED_BY_UNCERTAINTY,
INDEPENDENT_SOURCE_RESTORE_AND_AGGREGATE, COMPETING_BATCHES_ONE_BINDING,
ATOMIC_CONSTRAINT_ROLLBACK, DURABLE_READ. All three actual authorization
flags false. An independent wrangler d1 execute --remote query of the
same synthetic run returned exactly subject suffix a / SIMULATED_DENIED /
sequence 4 and c / SIMULATED_OWNED / sequence 1. Accept actual remote
D1 batch compatibility, the tested competing binding, constraint-
rollback and persistence scenarios (not exhaustive distributed or
production security acceptance). No database UUID, operator identity,
order ID, purchase token, credentials or private data retained.
Use npx.cmd in Windows PowerShell if npx.ps1 is blocked by the system's
execution policy; do not weaken that policy. The remote database remains
synthetic only; no need for further repetition of this matrix.

### MO.6.4D.3(a) — synthetic signed request and provider-intent binding (2026-12-22)

Added isolated simulated-fixture-proof-binding.mjs and unit tests.
Real ephemeral P-256 cryptography, local Node SQLite, fake provider
transport only. The fixture token input must match an explicitly
synthetic format; real store tokens cannot be accepted by this module.
Internal harness creates an opaque random 64-hex intent associated
with canonical 91-byte DER SPKI / SHA-256 installation fingerprint.
A server-generated random 64-hex short-lived (300 seconds, trusted
test clock) nonce binds that exact intent and key. Exact request
signing input is ASCII LF-separated (no final newline):
SyriacPlatform/Commerce/FixtureProofRequest/v1, SANDBOX,
CLAIM_OR_RECHECK, fixture app ID, fixture product ID, fixture purchase
option ID, intent ID, nonce, installation fingerprint, SHA-256 of
the synthetic token. Verify canonical P-256 SPKI, DER ECDSA/SHA-256,
stored challenge expiry and single-use nonce; a correctly signed
attempt atomically consumes the challenge before fake provider lookup.
Network failure/pending requires a new challenge, not a new purchase.
No raw token/secret or provider error output. Use the prior strict
fixture classifier and compare the authoritative fake response's
obfuscatedExternalAccountId with the stored intent. This field is
only an equality-test model: actual Google obfuscated account/profile
ID semantics and appropriate stable anonymous purchase correlation
must be reviewed before adapting the live Billing flow; an intent is
not an identity or Google account ID.

A positive unacknowledged simulated proof records unique source-
to-intent/key association in one local transaction, protected
HMAC-SHA256 source identifier using an injected synthetic 32-byte key;
no raw purchase token stored. Idempotent same binding, reject other
source for intent or other intent/key for source. Already acknowledged
only for prior matching association reconciliation, not new binding.
Cancelled/pending/indeterminate never record association. Association
is not ownership or current purchase state; the earlier transactional
decision ledger, fresh serialized provider reads, server proof ordering
and durable authorized fulfillment/acknowledgement still need to be
integrated. Existing binding is not removed on refund, to preserve
uniqueness; the rights ledger handles confirmed denial separately.
Nonce consumption and binding insertion survive local SQLite restart;
test-key marker refuses mismatched key on reopen. No approved actual
secret storage/rotation scheme, D1 schema/API, rate limits, enrollment,
attestation, public service, automatic restore/new-device binding,
real ownership, licenses, acknowledgement or R2 access. This does not
alter the author's no-independent-account policy; further production
restore risk review remains necessary. No Google Cloud or Cloudflare
change made by this implementation.

Independent Node v24.24.0: all 108 tests passed (95 prior plus 13 new).
New cases include canonical signing input, copied/wrong key, tampered
token/nonce/signature, concurrent reuse, expiry, missing/wrong provider
intent, wrong SKU/non-test, pending/cancelled/transport failure,
source and intent uniqueness/idempotency, acknowledged evidence,
malformed key and non-synthetic token, persistent nonce and association,
and refusal of changed test key. Windows author test pending:
```powershell
cd D:\SyriacPlatform
git pull --ff-only origin feature/occasions-library
node --test tools/play-commerce-proof/*.test.mjs
```
Next: trusted orchestration of scoped source lookup / current decision /
acknowledgement readiness, with simulated durable lifecycle/outbox and
secret/replay policy before any real test acknowledgement. No need to
repeat the completed Google Play read-only or D1 matrix.

References:
- https://developers.google.com/android-publisher/api-ref/rest/v3/purchases.productsv2
- https://developer.android.com/google/play/billing/developer-payload
- https://developer.android.com/google/play/billing/security


### MO.6.4D.3(a) — author host acceptance (2026-12-22)

Author reported 108 tests passed, zero failed/skipped, 263.0572 ms,
at checkpoint dbfcbfa. Accept synthetic signed request/binding unit
coverage. No additional phone, authentication, remote D1 or store
state matrix repetition required.

### MO.6.4D.3(b) — integrated synthetic proof lifecycle and durable outbox (2026-12-22)

Added simulated-fixture-lifecycle.mjs and tests and an explicitly
separate openSimulatedFixtureLifecycle factory in the previously
accepted proof-binding module. Keep binding-only mode and its 13
previous cases unchanged. Require a fresh lifecycle DB; do not
reinterpret previous association-only data as fulfillment. The
existing fake-token restriction, strict classifier, HMAC source
deduplication and signed one-time challenge remain in force.

Within one local SQLite transaction, associate the validated source
and record the synthetic decision and acknowledgement outbox.
No actual entitlement, acknowledgement, license or download granted.
Invalid/pending/uncertain evidence cannot create an association;
after a positive it retains the decision but blocks unconfirmed
outbox dispatch. A matched cancellation is terminal for that
intent/source, including when delayed past uncertainty; unbound
cancellation keeps a tombstone, not a new association. A durable
server-start sequence fences old positive results and suppresses
dispatch while a newer lookup is outstanding. This is conservative
simulation ordering, not real provider event ordering or a deployed
distributed queue. Already-acknowledged evidence requires an
existing durable simulated positive association. A contradiction
cannot reopen a confirmed outbox. The operator-only synthetic
recordSimulatedDispatchAttempt changes READY to AWAITING_CONFIRMATION
atomically, only when the latest applied lookup matches the started
sequence and its read is less than 30 seconds old. It records a
counter only, never invokes a provider or issues a request. Only
fresh verified acknowledged evidence marks CONFIRMED; after an
uncertain response, fresh unacknowledged evidence permits simulated
retry without incrementing the decision sequence. The 30-second
window is a conservative test choice, not a production SLA or
guarantee about provider state between read and write.

Independent Node v24.24.0: 121 tests passed, zero failed (108 previous,
13 new), including rollback after attempted binding, re-opening
storage, loss/uncertainty, dispatch replay and expiry, out-of-order
responses, wrong source/installation, cancellation and refusal of
wrong DB mode/key. Only protected synthetic source IDs persisted;
no real tokens or secret storage. The local integrated model is per
single source/intent, not a replacement of the earlier aggregate D1
ledger; no production multi-device restore, outbox network worker,
real acknowledgement endpoint, actual D1 integration, deployed
authentication or app change. Real acknowledgement cannot be
made atomic with external Play API; it must use durable fulfillment,
fresh read, retry and authoritative reconciliation. Google endpoint
reference: https://developers.google.com/android-publisher/api-ref/rest/v3/purchases.products/acknowledge

Author gate:
```powershell
cd D:\SyriacPlatform
git pull --ff-only origin feature/occasions-library
node --test tools/play-commerce-proof/*.test.mjs
```
After host acceptance, focus on the controlled actual fixture path
rather than more standalone synthetic matrices: establish actual
request correlation (review appropriate stable obfuscated identifier
semantics or operator-controlled binding), isolated durable server
storage/fulfillment and a scoped keyless server identity; then obtain
explicit approval for a single actual test acknowledgement. Continue
to refuse real purchases, public grants, token logging and automatic
cross-device restore until those separate trust gates are satisfied.


### MO.6.4D.3(b) — author host acceptance (2026-12-22)

Author reported 121 tests passed, zero failed/skipped, 296.8263 ms
at checkpoint 01730fc. Accept integrated synthetic lifecycle/outbox
host gate; no more standalone synthetic matrices required.

### MO.6.4D.4(a) — controlled actual test receipt and acknowledgement prepared

Author explicitly approved one actual test acknowledgement and
temporarily granting Manage orders and subscriptions ONLY on the
existing SyriacPlatform Commerce Test application to the dedicated
service account. Never grant account-wide or unrelated-app permissions.
Remove the added permission once the controlled test is concluded.

New tools/play-commerce-proof/live-fixture-fulfillment.mjs,
live-fixture-operator.mjs and run-live-fixture-operator.sh, with
10 additional local tests (131 passed, zero failed). No actual
credentials, Google request, test checkout or acknowledgement executed
by the agent. Cloud Shell operator-only mode is NOT a production server,
public API, automatic installation proof, or D1 integration. It
fulfills the diagnostic item as an isolated, durable, operator-readable
test receipt, not a license for an Occasion or production content.
The operator explicitly supplies the corresponding order ID and
purchase token copied from the very same Console order, by hidden
input. Require authoritative Google ProductPurchaseV2 orderId equality
and the existing strict fixed package/product/option/TEST context,
one quantity, complete unconsumed unrefunded purchase. No guessing
Google account identity. No raw tokens or order IDs stored; local
HMAC-deduplication uses a generated private key in a 0700 directory,
0600 key/DB, independent of earlier sandbox and D1. No persistent
service-account key; short-lived scoped impersonation as previously
accepted. Shell uses exclusive flock, Node synchronously commits
SQLite receipt/ack attempt, pins at most one test source before its
first actual write, rechecks authoritative state immediately before
dispatch, and reads back afterwards. HTTP success alone is never
confirmation. Pending, revoked, mismatched, non-test, unbound
acknowledged or indeterminate evidence never permits a write. No
automatic retries; an operator may retry the same pair after fresh
checks, but never start another checkout or delete the ledger just to
bypass the one-order fence. Read-only invocation has no ack callback.
No consume/refund/revoke API calls. Raw tokens, OAuth tokens and
provider responses are never printed. ACK TEST typed at prompt is
an explicit confirmation; do not proceed for real payment instruments.
Do not reuse the private data directory for subsequent projects.

Local tests cover actual operator flow with injected fake transport,
direct durable read before acknowledgement, cancellation between
reads, unbound ACK, wrong data, unknown/lost response, retry, pin and
binding conflict, rollback and reopen, exact scoped GET/POST path.
No claim of live acceptance, real entitlement, automatic restore,
production secure token retention/rotation, app eligibility/attestation,
or remotely deployed D1 proof lifecycle. The operator-only local
Cloud Shell receipt is a deliberate narrow gate before actual D1
integration. Actual acknowledgement permission may take time to
propagate; if the operation is not confirmed, report sanitized
output and stop, do not create a second order.

Prepare the four-file upload bundle on Windows from the repository:
```powershell
cd D:\SyriacPlatform
git pull --ff-only origin feature/occasions-library
node --test tools/play-commerce-proof/*.test.mjs
$files = @('verify-fixture-purchase.mjs','live-fixture-fulfillment.mjs','live-fixture-operator.mjs','run-live-fixture-operator.sh') | ForEach-Object { Join-Path 'tools\play-commerce-proof' $_ }
Compress-Archive -LiteralPath $files -DestinationPath "$env:TEMP\play-fixture-operator.zip" -Force
```
Upload that zip to Cloud Shell home, not the private receipt directory.
Before a new checkout, run:
```bash
WORK="$(mktemp -d "$HOME/play-fixture-operator.XXXXXX")"
unzip -q "$HOME/play-fixture-operator.zip" -d "$WORK"
cd "$WORK"
bash run-live-fixture-operator.sh prepare
```
Only if READY_FOR_ONE_FIXTURE_TEST and correctly scoped Play permission
are in place, run bash run-live-fixture-operator.sh ack-test; type ACK TEST
to authorize, then create one test-card-always-approves order in the
existing V3 app (must show test/no charge). Copy same order ID and
purchase token from Console once into the two hidden prompts. Do not
paste into ChatGPT, command history or screenshots. Google test
orders may refund automatically quickly when unacknowledged; prepare
everything first. Primary acceptance: ACKNOWLEDGEMENT_CONFIRMED with
FULFILLED diagnostic receipt, CONFIRMED outbox, one attempt, and
no real entitlement or download. If not confirmed, stop and report
status only. Independently reconcile same order and remove temporary
write privilege after observation. No new APK or D1 sandbox changes.

References:
- https://developers.google.com/android-publisher/getting_started
- https://developers.google.com/android-publisher/api-ref/rest/v3/purchases.productsv2
- https://developers.google.com/android-publisher/api-ref/rest/v3/purchases.products/acknowledge
- https://developer.android.com/google/play/billing/test


### MO.6.4D.4(a) — actual controlled fixture acknowledgement accepted (2026-12-22)

The author uploaded the four-file bundle to Cloud Shell. Windows ZIP
contained CRLF in the shell wrapper; after running
`sed -i 's/\r$//' run-live-fixture-operator.sh`, preparation returned
READY_FOR_ONE_FIXTURE_TEST, SCOPED_TOKEN_OBTAINED, durablePrivateStorage
true, grantsRealEntitlement false, and playWriteAttempted false.
The author then performed the explicitly approved single actual test
and reported ACKNOWLEDGEMENT_CONFIRMED, fixtureReceiptState FULFILLED,
acknowledgementOutbox CONFIRMED, acknowledgementAttempts 1,
acknowledgementHttpStatus 204, grantsRealEntitlement false, and
permitsOccasionDownload false. This is direct author-reported
evidence of successful scoped write AND authoritative post-write read,
with durable operator-local diagnostic receipt and one attempted
acknowledgement. Do not record the receipt identifier, provider
order ID, token, credentials or private storage contents here.
Accept this actual test acknowledgement gate at author-report scope.
No claim of actual content fulfillment, production ownership,
installation binding, public service, D1 integration or device
restore. No further checkout or ack-test invocation is needed.
The temporary Play Manage orders and subscriptions permission must
now be removed for the test application service account (preserve
the existing read/financial permissions). Perform one independent
read-only reconciliation of the same Console order using
`bash run-live-fixture-operator.sh read-only` in the existing
Cloud Shell work directory. Expected same fixture receipt ID,
FULFILLED and CONFIRMED, attempts unchanged at one and
acknowledgementHttpStatus null. This invocation has no Play
acknowledgement callback; it must not initiate another purchase.
Confirm permission removal and report the sanitized result.
If read-only reconciliation is blocked, stop without regranting
write access or initiating another checkout.

Next: integrate a scoped trusted server/installation claim and D1
durable fulfilment/acknowledgement reconciliation, preserving the
no-independent-account and indefinite-offline verified-license
policy. The operator receipt is not a migration input or proof of
end-user identity. Never import actual tokens into synthetic D1.


### MO.6.4D.4(a) — read-only reconciliation and privilege removal accepted

Author confirmed removal of app-scoped Manage orders and subscriptions
and ran the existing operator CLI in read-only mode on the same order.
Reported ACKNOWLEDGEMENT_CONFIRMED, same diagnostic receipt ID,
FULFILLED, CONFIRMED outbox, one acknowledgement attempt unchanged,
acknowledgementHttpStatus null, grantsRealEntitlement false and
permitsOccasionDownload false. The write gate is closed; do not
restore the temporary permission, repeat checkout, acknowledge,
consume or refund as part of the following proof gate. Accept
persistence and independent authoritative reconciliation at author
report scope. Receipt identifier deliberately not retained here.

### MO.6.4D.4(b) — signed fresh actual test evidence to isolated remote D1

Prepared d1-live-fixture-evidence.mjs, d1-live-fixture-export.mjs,
run-d1-live-fixture-export.sh, d1-live-fixture-worker.mjs,
d1-live-fixture-evidence.test.mjs and Start-D1LiveFixtureProof.ps1.
Independent Node v24.24.0: 139 passed, zero failed (131 previous plus
eight crypto/SQL/transport-boundary cases); no actual D1 or Play
request executed by agent. This is an operator-controlled bridge,
NOT production trusted service identity or automated installation
binding, nor a new license, entitlement, download, or ack worker.

Create a separate database called exactly
syriacplatform-commerce-live-proof; never use the existing synthetic
sandbox or production data. Temporary Wrangler config verifies exact
name/UUID in the authenticated account and binds only that remote D1,
local loopback port 8792, no routes, no public deployment, no Play
credentials in Cloudflare. Generate dedicated local P-256 diagnostic
signing key in existing protected Cloud Shell operator fixture
directory, mode 0600; this is NOT a Google service account key or
production signer. Only public canonical SPKI crosses to the Windows
launcher; the operator must copy it from their own Cloud Shell, not
from untrusted input. D1 pins issuer fingerprint and target UUID.
Challenge is random, target-scoped, 15-minute TTL. Export uses same
previously acknowledged one-test Console order (original durable
receipt/HMAC/key marker/pin only constrain eligibility) and a fresh
authoritative read-only Google GET. No raw purchase token/order ID,
local receipt ID, Google credential, original HMAC or signing key in
the envelope. Source/order HMACs are separate target-specific domains.
Envelope binds fixture scope, issuer, target, challenge, observation
time, test-only flag and acknowledged/cancelled state via canonical
P-256 IEEE P1363 signature. Refuse pending, unknown, wrong order,
wrong product, non-test, unacknowledged or missing prior one-order
fixture. Copy envelope directly between the user's terminals, not
ChatGPT or Git. Worker checks strict schema/signature and freshness
(5-minute age / 60-second future skew), challenge issuer/target and
expiry. Atomic D1 batch conditionally records at most one source/order
and consumes challenge, rejects new binding/stale positive, accepts
terminal cancellation, same accepted envelope is idempotent, same
nonce with different signed body refused. No grant, acknowledgement
or download permission even for a positive actual observation.
Evidence is historical diagnostic, not a current signed license;
later status read does not freshly query Google. Manual transfer
does not establish app/installation ownership or automatic
reconciliation, and operator signer/HMAC key retention/rotation
is not a production solution.

Windows preparation:
```powershell
cd D:\SyriacPlatform
git pull --ff-only origin feature/occasions-library
node --test tools/play-commerce-proof/*.test.mjs
$files = @('verify-fixture-purchase.mjs','live-fixture-fulfillment.mjs','live-fixture-operator.mjs','d1-live-fixture-evidence.mjs','d1-live-fixture-export.mjs','run-d1-live-fixture-export.sh') | ForEach-Object { Join-Path 'tools\play-commerce-proof' $_ }
Compress-Archive -LiteralPath $files -DestinationPath "$env:TEMP\play-d1-live-proof.zip" -Force
Set-Location $env:TEMP
npx.cmd --yes wrangler@4 d1 create syriacplatform-commerce-live-proof --location=weur
```
If database already exists verify its name and ID, do not create or
delete again. Upload the zip to Cloud Shell home. In Cloud Shell:
```bash
WORK="$(mktemp -d "$HOME/play-d1-live-proof.XXXXXX")"
unzip -q "$HOME/play-d1-live-proof.zip" -d "$WORK"
cd "$WORK"
sed -i 's/\r$//' run-d1-live-fixture-export.sh
bash run-d1-live-fixture-export.sh prepare
```
Copy only hexadecimal characters following ISSUER_PUBLIC_SPKI=.
On Windows run from D:\SyriacPlatform:
```powershell
.\tools\Start-D1LiveFixtureProof.ps1
```
Supply exact new DatabaseId and own public IssuerSpki when prompted.
Keep Worker open; in second PowerShell:
```powershell
(Invoke-RestMethod -Method Post -Uri 'http://127.0.0.1:8792/challenge').challenge
```
Paste challenge in Cloud Shell when running:
```bash
bash run-d1-live-fixture-export.sh export
```
Then same order ID and token from Play Console, hidden input.
If STOPPED report only status, do not retry checkout or modify
privileges. On success transfer one complete JSON line directly to
Windows second PowerShell, as response to:
```powershell
$proof = Read-Host 'Paste signed evidence JSON'
Invoke-RestMethod -Method Post -Uri 'http://127.0.0.1:8792/accept' -ContentType 'application/json' -Body $proof
Remove-Variable proof
```
Expected TEST_EVIDENCE_RECORDED, ACKNOWLEDGED_TEST, evidenceCount 1,
all authorization flags false. If actual cancellation observed report
CANCELLED_TEST, not successful current purchase. Independent check:
```powershell
Set-Location $env:TEMP
npx.cmd --yes wrangler@4 d1 execute syriacplatform-commerce-live-proof --remote --command "SELECT state,evidence_count FROM operator_d1_evidence WHERE id=1;"
```
After verification stop local Worker. No other DB, Google write,
public endpoint, new APK, or real content grants. Cloud Shell signing
key stays private. Need actual scope verified before further production
work. Reference D1 transactional batch semantics:
https://developers.cloudflare.com/d1/worker-api/d1-database/


### MO.6.4D.4(b) — actual signed evidence accepted by remote-bound Worker (2026-12-22)

Author created the dedicated live-proof D1 and prepared the operator
issuer in Cloud Shell. After initial clipboard/line-wrap and proof
freshness rejections (zero recorded evidence, correctly fail closed),
the author reported TEST_EVIDENCE_RECORDED, ACKNOWLEDGED_TEST,
evidenceCount 1, grantsRealEntitlement false, permitsAcknowledgement
false and permitsOccasionDownload false. Accept the actual operator
bridge at author-report scope: a fresh scoped Play read was exported,
verified against the pinned issuer/challenge and recorded by the
remote-bound local Worker. No additional test purchase or Google
write permission was needed. No identifiers, raw tokens, order IDs,
signed envelopes or private key material retained here. Independent
D1 query of the dedicated remote database (state and evidence_count
only) remains the final corroboration before local Worker shutdown.
Do not repeat the Cloud Shell export or create a new challenge merely
to obtain that corroboration.

The rejected copy attempts demonstrated no grant or record. For manual
transfer preserve the complete JSON object from opening brace through
closing brace, including the complete 128-character hexadecimal
signature, but exclude the Cloud Shell prompt. Fresh evidence age
must be within five minutes and the challenge within its fifteen-minute
TTL. Future operator tooling should transfer a file/structured value
rather than ask the author to manually reconstruct a terminal line.
Actual evidence is not an entitlement or installation claim; the
bridge has no public deployment, production identity, automated
restore, real license issuance or paid archive download. Next work
must address the production trust architecture/installation and
server proof boundary, not repeat the accepted operator matrix.

### MO.6.4D.4(b) — independent remote D1 corroboration accepted (2026-12-22)

The author ran the independent remote Wrangler SELECT against the
separate syriacplatform-commerce-live-proof database. The result
contained one row: state ACKNOWLEDGED_TEST, evidence_count 1.
Accept the independent persisted-state corroboration and close the
manual operator-to-D1 bridge gate. No further checkout, proof export,
challenge, Google write privilege, D1 query or repeated manual test
is required for this gate. Stop the local loopback Worker if still
running. Preserve the test evidence and keep the synthetic sandbox
separate. This is author-reported actual remote persistence, not
production authority or independently verified end-user identity.
No real entitlement, download or production service was enabled.

Next: design the automated app/server trust boundary and keyless
service authentication, then integrate purchase verification,
installation binding, durable entitlement/acknowledgement and
licensed download in an isolated end-to-end test before production.
The previously accepted no-independent-account, verified indefinite
offline access and online reconciliation policy remains unchanged.
Public cross-device restore requires explicit review of bearer-token
risk and account/installation binding limits; do not treat the manual
operator signature or a Play purchase token by itself as proof of the
requesting user's identity. Avoid manual proof copy in the automated
path. No new deployment or expanded privilege authorized by this
acceptance record.

### MO.6.4D.5 — private keyless runtime (implementation ready; live acceptance pending)

Author approved preparing a private Google Cloud Run test service, subject
to billing and scoped permissions verification. Keep D1/R2 in Cloudflare.
Selected region europe-west1; no new app, store order, Play permission or
production deployment. Billing must be checked before any cloud changes; no
automatic billing linkage. Build and runtime use separate dedicated accounts,
the runtime gets token creation ONLY on the existing fixture verifier.
Cloud Run IAM invoker checking remains enabled, no unauthenticated access.
One maximum instance configured, zero minimum; this is not a spending cap.
Build/image storage can incur charges. The service is a new read-only
adapter, not a client-facing API and not an entitlement authority.

`tools/play-commerce-proof/cloud-run-fixture/` contains the actual HTTP
server, metadata-to-scoped-IAM credential adapter, container, guarded deploy
script, authenticated readiness check, tests and operational notes. Uses the
existing read-only classifier, exact fixed scope; no credential files,
operator gcloud invocation at runtime, app keys, D1 change or Play write.
The private readiness endpoint checks runtime IAM credentials without
querying Play purchases. The private verify endpoint accepts one opaque token
only, returns redacted evidence with rights/write/download flags false.
The service depends on Cloud Run IAM, not client self-assertions; must never
be publicly exposed. Production identity between service, app and D1 and
purchase/install binding still need explicit implementation. No public
restore risk decision or production permission expansion is assumed.

Agent ran local Node v24.24.0: 147 passed, zero failed (139 accepted
previous tests plus eight runtime/HTTP tests using injected API responses).
Shell syntax and Python parse checked. Container build, IAM setup, billing
and live service invocation not executed by agent. Author can fetch the
committed source from the public repository by exact commit and run the
guarded script in Cloud Shell. No ZIP or manual proof copying. Details in
`tools/play-commerce-proof/cloud-run-fixture/README.md`. The next acceptance
is anonymous access blocked and authenticated keyless scoped runtime ready;
do not create another purchase for deployment readiness.

### MO.6.4D.5 — private fixture deployed; resume readiness (2026-12-23)

Author enabled the free trial and verified project billing. First build
failed on source-object read permissions; unchanged scoped builder IAM
succeeded on the second build, consistent with IAM propagation. Author
reported Cloud Run revision deployed and serving 100% traffic, with only
the operator listed as service IAM invoker. The previous URL guard failed
on Google's valid deterministic regional service URL before readiness.
This is a deployed private-fixture candidate, not completed live acceptance.
Correct both URL checks to accept only the exact deterministic URL for the
named service, verified numeric project number, and europe-west1 region.
New check-private-fixture.sh confirms project/service policies, runtime
identity, invoker IAM enabled, exact URL and anonymous rejection, then
runs the authenticated scoped readiness check. No deployment/IAM edit,
no new purchase, no token copied or D1 write. Do not rerun deployment.
Local 147 Node tests still pass; nine direct URL validation checks and
bash syntax also pass. Actual anonymous and authenticated checks pending.
If failure, inspect sanitized status only rather than grant more roles.

### MO.6.4D.5 — live private keyless runtime readiness ACCEPTED (2026-12-23)

The author directly invoked the deployed deterministic regional URL after
an overly restrictive equality check on status.url stopped. Reported
ANONYMOUS HTTP 403 and AUTHENTICATED KEYLESS SCOPED RUNTIME OK. Accept
actual Cloud Run IAM rejection of anonymous access and successful
attached runtime account -> existing scoped verifier credential issuance.
No Play purchase lookup from the runtime has yet been observed; no new
order, entitlement, D1 change, acknowledgement, or content download.
The permanent resume script now derives the deterministic URL from the
explicit named project/service/region rather than comparing with an
alternative provider status URL. It still checks the named service is
Ready, runtime identity, project/service public IAM and invoker check,
then probes anonymous and authenticated requests. Local shell syntax,
147 Node tests and three mocked shell cases (alternative URL, public
IAM, anonymous 200 rejection) passed. No actual new deploy or check by
agent; do not ask author to repeat the successful readiness check.

Next meaningful implementation: connect the verified keyless runtime to
a separately scoped D1 test evidence endpoint automatically. Investigate
Google-signed runtime ID tokens with exact audience, issuer, pinned
service-account subject, short freshness, request-body binding and
idempotent D1 challenge; never expose Google credentials, purchase tokens
or public write permission. Keep original operator evidence and synthetic
records untouched. An actual read of the same existing fixture order
through Cloud Run and automatic durable D1 recording is the next combined
gate, not another purchase or manual signed JSON transfer. A Worker
endpoint reachable by the service must cryptographically authenticate the
service, fail closed, and must never authorize real rights; any new
resource/deployment needs author review. Initial/restore app installation
binding and paid grants remain separate. Official keyless identity
reference: https://cloud.google.com/docs/authentication/get-id-token


### MO.6.4D.6 — automatic runtime → D1 evidence bridge candidate (2026-12-23)

Author approved a new Google-authenticated diagnostic Worker and one
private test Cloud Run revision. Existing read-only Play permissions and
runtime IAM remain unchanged. Pin the public numeric runtime service account
ID, Google's fixed JWKS, issuer, exact body-digest audience and freshness.
Use the existing dedicated live-proof D1 database and two separate
runtime_d1_fixture_* tables; no change to prior operator or simulation
evidence. Worker is network reachable but authentication required before
any D1 operation. Proof contains no raw store token, order ID or Google
credential. The hashed source is restricted to a single test fixture, not
a production user/account entitlement key. No acknowledgement, download,
real entitlement, service-account key, or broader IAM permission.
The Cloud Run route verifies Google Play directly and forwards only
acknowledged/cancelled verified test observations. D1 transaction handles
duplicate evidence and refuses source conflicts; cancellation is terminal.

Local 154 Node tests passed (147 existing + 7 new integration/security tests
with local RSA, mocked Google transport and SQLite batch). Bash syntax and
Python compilation passed. The Windows deploy script has not been executed
locally because PowerShell is unavailable. No actual service deployment or
live bridge result by agent. Author can perform deployment from the updated
repository per cloud-run-fixture/README.md, then read the same previously
acknowledged fixture order using one hidden purchase-token prompt. No new
purchase and no manual proof JSON transfer. Verify anonymous HTTP 401 for
Worker, private Cloud Run and scoped readiness, then direct live read and
durable D1 result. Build, registry and service costs remain possible.
Production app protocol, installation/account binding, rights and paid
downloads are deliberately outside this candidate.


### MO.6.4D.6 — live runtime bridge verified (2026-12-23)

Author deployed the dedicated Worker against syriacplatform-commerce-live-proof
with the correct pinned Google runtime subject; anonymous Worker POST
returned HTTP 401. Private Cloud Run revision syriac-commerce-read-fixture-00002-zc6
deployed successfully, serving 100% traffic; anonymous invocation HTTP 403,
authenticated keyless scoped runtime readiness OK. Author then performed
one live read of the previously acknowledged fixture purchase via the new
route. Returned RUNTIME_TEST_EVIDENCE_RECORDED, Cloud Run HTTP 200, Play HTTP
200, API_OBSERVED_PURCHASED_ALREADY_ACKNOWLEDGED, ACKNOWLEDGED_TEST,
evidenceCount 1; grantsRealEntitlement, permitsAcknowledgement, and
permitsOccasionDownload all false. No new purchase, Play write, manual JSON
transfer, or actual entitlement. Automatic authenticated runtime-to-D1
recording reported successful. Independent read-only remote D1 query of
runtime_d1_fixture_observation remains the final durable-storage check;
do not repeat the purchase or deployment. This is still an isolated fixture,
not a production authorization path.


### MO.6.4D.6 — independent D1 corroboration ACCEPTED (2026-12-23)

Author executed the read-only SQL query against remote
syriacplatform-commerce-live-proof (2083ca21-04db-4217-829c-f32769724817).
Returned exactly one row: ACKNOWLEDGED_TEST, evidence_count 1.
Accept the automatic authenticated Google Play -> private Cloud Run ->
Google-authenticated Worker -> durable D1 diagnostic path. The previously
verified operator and synthetic tables were not repurposed. No need to
repeat the purchase, deployment, remote queries or existing 154-test matrix.
No production rights, acknowledgement, license or R2 authorization follows
from this observation.

Next gate: bind a verified purchase to an authenticated installation before
issuing any device-bound right or download grant. Existing observation is
operator-associated and predates an actual purchase correlation to a device
key; neither the token nor a new device signature alone establishes that
binding. For a genuine initial-acquisition end-to-end diagnostic, use
the isolated Play fixture, a protected Android installation key, a bounded
single-use server challenge, and a server-verified obfuscated purchase
correlation provided at checkout. Google returns developer-provided
obfuscated identifiers via its purchase API; these are app identifiers,
not Google account identity. Exact provider scope and matched receipt,
durable fulfillment before any acknowledgement, and signed test-only
rights must remain separate from production. A new test transaction and/or
test SKU, external publication or permissions require author approval.
No independent end-user account is introduced; new-device restore protocol
and copied-token risk are separately gated. Reuse previously accepted
request signing, durable decision model and private R2 pipeline rather than
repeat standalone experiments.


### MO.6.4D.7(a) — second test SKU, protected installation correlation candidate (2026-12-23)

Author approved creating the second product in the EXISTING isolated Play
Internal fixture, not a new app or production purchase. Proposed exact IDs:
fixture_bound_occasion_370 / fixture-bound-buy, Bound Commerce Test Item,
Buy, CHF 1.00 and same region/test setup. Do not alter the first product.
Do not purchase the second yet: v3 is still the old checkout; durable
device fulfillment, acknowledgement and download gates are incomplete.

Added BoundFixtureKey.java (AndroidKeyStore P-256, canonical SPKI hash,
domain-separated 64-hex obfuscated checkout account ID, DER request
signature), not yet invoked by the app. Added bound-fixture protocol,
strict second-SKU authoritative Google classifier and keyless scoped GET,
app-facing paired test HTTP candidate and separate Google-authenticated
D1 ledger Worker candidate with one installation, single-use bounded
challenge, exact source association, refusal of initial acknowledged
unbound evidence and terminal cancellation. All existing evidence retained;
no real rights, Play writes or downloads. Pairing hash and expiry gate
public request candidate before any provider/D1 work. No private signing
key, purchase or provider credential in repository. No deployment or
IAM changes. Public app-facing separate test service requires explicit
author approval; previous private service must remain unchanged. Deployment
of new worker and temporary acknowledgement permission still pending review.
The current candidate cannot fulfill a purchase, so do not buy until the
entire test path is ready.

Local Node: 164 pass (154 prior plus 10 new, including actual RSA and
P-256 local signatures, SQLite atomic ledger, local HTTP paired device ->
mocked Google scoped read -> authenticated D1-shaped Worker). Android class
not compiled or tested on device in this environment. Continue with actual
v4 checkout wiring, durable test-only fulfillment, separate scoped ack
dispatch/reconciliation, signed test right and isolated download, before
one approved test purchase. No repeated old state tests or manual JSON.


### MO.6.4D.7(b) — initial-acquisition v4 candidate, not yet deployed (2026-12-23)

Author reports second product active and provided a canonical P-256 public
authority key from Cloud Shell (SHA-256 SPKI
78fdb858d9fefe7a8e3c50fbe194e292bbe3c8266582a61bc9d48083c754c76a).
Author explicitly approved the new isolated HTTPS service, paired test-only
API, dedicated authenticated Worker, Secret Manager and temporary
fixture-only Play order-management permission. No permission changes or
deployment performed by agent. Public pin only in source.

Added durable receipt before acknowledgement, confirmed fresh read before
grant, one-use synthetic R2 object download and signed test receipt bound
to installation. v4 app (versionName 1.3-internal) wires second SKU only,
uses the protected key correlation in checkout, excludes the known old
fixture SKU from inventory without accepting other products, sends opaque
purchase token directly to the paired server, verifies signed test-only
license and private synthetic object, atomically stores a no-backup
receipt, and verifies locally with proof of current key possession.
No raw purchase token stored. Empty valid inventory locally suspends a
cached receipt rather than claiming signed revocation. Refund reconciliation
after inventory removal and production account/device restore remain future
work. v4 separate signed output and preservation of exact v3 artifacts;
no uninstall, no production apps or real Occasion access.

Local 165 Node tests passed, including full mock Play -> signed runtime
Worker -> SQLite -> mock private R2 flow and cancellation. JVM Java/Node
canonical wire vectors matched; Android classes were partially compiled
with key API stubs, not Android SDK. Bash syntax checked. PowerShell,
Android AAB build, manifest inspection, signing and actual on-device
behavior require author's Windows environment. Deployment scripts prepared
only; existing private service and old proof remain untouched. See
tools/play-commerce-proof/bound-fixture/README.md. Build v4 first, then
deploy isolated Worker and Cloud Run only after approved operator gates;
test-only Play permission granted immediately before one test purchase
and removed afterwards. No purchase until all readiness checks pass.


### MO.6.4D.7 — v4 upload and isolated Worker, Cloud Run startup repair

Author reports unsigned v4 SHA-256
b03a69b1e2be3d5401c7f6b97ff4e03def8ce9071e7c41b03e76d10034348cce,
signed AAB SHA-256
7f289b39b5524e5b2ddf787987e71450cf262cd5782c7d35465af4d0b655c3d5,
expected upload certificate and signed bundletool validation OK.
Play review showed v4 (1.3-internal) on Internal testing. Dedicated Worker
deployed with exact D1/R2 bindings; upload fixed synthetic object complete.
Initial 404 immediately after deploy, subsequent anonymous POST returned
401 UNAUTHENTICATED with no rights. Do not redeploy Worker unnecessarily.

First separate Cloud Run revision 00001-zdh failed startup: Node reported
EACCES opening /app/bound-fixture/service.mjs. Cloud Shell's restrictive
umask 077 correctly protects staging and private local material but copied
source files inside the image retained restrictive permissions. Dockerfile
now normalizes only the explicitly staged source tree to read-only,
traversable modes for non-root node; secret injection, private key, IAM,
ports and previous service are unchanged. Local source-mode check confirmed
600 -> 444 for module and 700 -> 555 for directory; actual container and
cloud startup still require author's redeploy. No new purchase or Play write.


### MO.6.4D.7 — bound initial-acquisition and offline lifecycle ACCEPTED (2026-12-23)

Author reported Cloud Run syriac-commerce-bound-fixture revision 00003-czm
healthy and anonymous unmatched pairing HTTP 401. The v4 product query
initially returned unfetched status 3 before activation and then status 4.
The CHF 1.00 Swiss option was correctly configured; renewing the Play
Billing Lab country session resolved the latter (temporary country
configuration expires after two hours). Exact second SKU and purchase
option, CHF currency and 1000000 micros were observed. A later checkout
was refused before purchase at the pairing/server gate. Renewing only
the Cloud Run pairing hash/expiry resolved it, with no AAB rebuild.

Author's single mock purchase then returned all five success markers:
BOUND TEST RIGHT VERIFIED; PLAY ACKNOWLEDGEMENT CONFIRMED; PRIVATE R2 TEST
OBJECT DOWNLOADED; SIGNED LOCAL TEST RECEIPT SAVED; NO REAL ENTITLEMENT.
The author closed the app, disconnected network, reopened it and reported
OFFLINE TEST RECEIPT VERIFIED; INSTALLATION KEY PROOF OK; exact synthetic
text (SyriacPlatform bound commerce fixture v1); NO REAL ENTITLEMENT.
Author also confirmed removal of temporary Manage orders and subscriptions
permission. Accept the actual live initial purchase, verified correlated
device binding, durable test fulfillment/acknowledgement, private synthetic
R2 delivery, signed local receipt and restart/offline key possession evidence.
These are author-reported observations; no independent new remote D1
SELECT performed, and no need to repeat checkout or fixture tests. The
fixture's one-installation limit and synthetic file are intentional and
not production proof of cross-device restore, multi-source rights, refund
reconciliation, real Occasion download or general customer identity.
Preserve this evidence and all existing records. Close public invocation
of only the new bound test Cloud Run service (pending operator action);
leave former private service, D1, R2, keys and established evidence intact.
No production deployment, real payment or entitlement authorized.

### MO.6.4D.8 — real Occasion protocol integration begins (2026-12-23)

Do not expand the hard-coded fixture into production or give a synthetic
receipt access to real archives. Original app/library uses a different
scope and the existing shared AuthenticatedOccasionEntitlement v1 protocol,
OccasionEntitlementCoordinator and exact-target archive staging path.
The first integration component, services/occasion-commerce/entitlement-decision.mjs,
implements the actual shared 13-line canonical ASCII signed decision
protocol with P-256/SHA-256 DER and the existing dedicated signing domain.
The transport-independent issuer reads a committed aggregate via a trusted
injected ledger reader, matches every scope field, refuses unknown or
indeterminate outcomes (null emits no statement), invalid Long values,
wrong channel, invalid scope or extra request fields, and cannot sign a
client-chosen sequence/verdict. Response is keyId plus hex payload and
signature; transport must decode these to exact bytes for the existing
shared coordinator. This is a signing component, not a complete trusted
runtime: callers must authenticate installation/challenge, resolve scope
from server-owned catalog history, ensure durable aggregate ordering and
current source state, and keep keys and test/production stores separate.
No new HTTP endpoint, real store mapping, signing key, deployment, grant,
authority configuration, UI or runtime behavior changed. Local five Node
tests passed (canonical independent Kotlin wire vector, actual ECDSA,
scope/nonce/range/denial/uncertainty and request refusal). No new Android
build or manual test requested for this step.

Next integration: bind the production-shaped server resolver to stable
catalog identity and exact verified store evidence, aggregate ledger,
then connect the existing protected shared decision coordinator and
manual archive acquisition. Maintain free-library behavior; do not admit
paid registry records into search/favorites/reading/media without current
local verified right. New download/update always needs a fresh exact
authorized target; cached offline ownership alone is not a download grant.
Retain installed files on suspension. Account-free legitimate restore on
another installation, ongoing provider cancellation/refund reconciliation,
and production app/SKU/key/permission/publication approval remain explicit
requirements. Do not repeat accepted isolated fixture infrastructure tests.


### MO.6.4D.8(b) — catalog-bound server reconciliation candidate (2026-12-23)

Added the scoped server integration modules in services/occasion-commerce:
- scope.mjs: canonical scope, stable scope identity and domain-separated
  installation/entitlement checkout correlation.
- catalog-binding.mjs: trusted current catalog plus separately reviewed retained
  paid bindings, rejecting duplicate/remapped identities, paid/free transitions,
  fixture identities in production, and new claims for withdrawn/absent items.
  Existing bound identities can still be rechecked after withdrawal.
- google-play-read.mjs: pinned ProductPurchaseV2 GET, bounded response and timeout,
  test/production separation, exact product/option/quantity/installation
  correlation, acknowledgement/consumption/refund checks, redacted errors,
  HMAC source identity independent of installation. No provider write.
- occasion-ledger.mjs: independent D1-shaped SQL tables; atomic source binding
  and aggregate sequence updates, durable receipt before acknowledgement,
  one acknowledgement reservation, explicit revocation, independent sources.
  Unknown already-acknowledged purchases remain unbound; stale observations
  cannot revive revoked sources. Uncertainty does not erase prior rights.
- reconcile-purchase.mjs: trusted internal orchestration with optional injected
  acknowledgement adapter (disabled by default); read -> durable receipt ->
  fresh authoritative read -> single reservation -> external acknowledgement ->
  fresh confirmation -> signed current aggregate. No blind retry after an
  ambiguous acknowledgement, no positive decision from mere acknowledgement
  HTTP status, and no signature for pending/unverified evidence. The issuer
  uses the original shared canonical protocol.

Local Node 24 tests: 12/12 pass (5 original signature tests plus 7 integration
tests). Tests use actual Node SQLite with an emulated D1 batch interface,
mocked Google read/write and real ECDSA; no remote D1, live Play, Android
SDK/build or production deployment was performed. No real product mappings,
credentials, access grants or public routes introduced. Do not interpret a
test signed decision as a production entitlement.

Trust boundary: the server must authenticate the protected installation
signature and consume a unique challenge before calling this internal
reconciler; the catalog must be authenticated and its immutable binding
history persisted/reviewed server-side. Provide channel-isolated databases
and authentication credentials, stable protected source HMAC key and
decision signing identity. This candidate does not implement those
provisioning/transport steps, a live acknowledgement writer, retry recovery
after reserved-but-unattempted writes, secure provider-token retention,
RTDN/voided-purchase reconciliation, legitimate cross-installation restore,
or exact-target real archive delivery. Those are not proven by this test.

Next: connect the authenticated request transport and existing shared
Occasion coordinator, gate paid library visibility and exact-target
acquisition, then test the integrated app without touching the accepted
fixture or launching real paid products. Public invocation cleanup of the
bound fixture remains unconfirmed by the operator; no additional purchase
is required for that cleanup.


### MO.6.4D.8(c) — guarded shared library and authenticated request candidate (2026-12-23)

Implemented the shared remote commerce composition candidate. Existing
bundled/local preview and the accepted isolated free/paid fixtures keep
their original configuration; no production app startup or UI changed.

- AuthenticatedCatalogSession resolves a previously authenticated exact
  content revision to its retained stable identity, including after omission
  or withdrawal. RemoteOccasionLibraryRights checks channel, app, store,
  product, entitlement, logical identity and installation fingerprint
  against the exact coordinator scope. Missing catalog history, unverifiable
  identity, key or right fails closed. Verified free revisions work without
  a payment or coordinator. For paid content the existing durable coordinator
  performs fresh local key proof; no wall-clock limit or network dependency.
- Guarded LocalOccasionLibrary refuses loose-source admission; only exact
  independently validated installed records enter it. The gate is checked
  before root opening and live publication, on entries/snapshot/open and
  before/after shared declared-media byte reads. Search and favorite
  navigation already consume and recheck library snapshots; a revoked
  session is excluded, cached favorite identities remain stored. An active
  reader's repository/native audio lease is NOT automatically revoked by
  this check; the future app owner must close existing reader, media and
  search presentation on confirmed loss of access. isCurrentReadable
  supplies that check.
- RemoteOccasionCommerceLibrary uses the same manager, installer and exact
  current catalog selection/commit guard for free downloads via an injected
  trusted staging adapter. Its rows distinguish local read access, registry,
  and purchase metadata. refreshInstalled reopens newly eligible registered
  roots without download, and does not delete suspended content. New paid
  install/update deliberately refuses even if locally owned until a fresh
  exact-target paid grant protocol exists. No real store prices or checkout
  enabled; cached offline ownership is not download authorization.
- OccasionAuthorityReconciliation routes a Play candidate only to its exact
  coordinator, starts/cancels a fresh decision nonce, accepts canonical
  hex payload/signature through existing signature/order/key-proof/persistence
  checks, and never promotes an unsigned status or missing response. The
  SignedOccasionAuthorityTransport adapter signs the canonical domain, complete
  local scope, operation, server challenge, decision nonce and SHA-256 of the
  opaque token using the existing installation key. Actual HTTPS adapter,
  pinned authority configuration and native Billing integration remain absent.
- services/occasion-commerce/installation-request.mjs implements the
  corresponding server-owned scope resolution, canonical P-256 SPKI proof,
  two-minute single-use challenge bound to the complete request, bounded
  durable SQL storage and atomic consume before provider reconciliation.
  Only a matching signature and unexpired consumed challenge can invoke the
  trusted reconciler. No route, deployment, credentials, production rights
  or hardware attestation claim; a future HTTP boundary needs TLS, bounded
  bodies, rate limits, abuse controls and isolated identities.

Node tests passed 13/13, with actual SQLite under a D1-shaped adapter and
real JCA-compatible ECDSA request proof, substitution, expiry and concurrent
one-time consumption checks. Three Android host tests were added (shared
library free/paid visibility, old revision and omission, paid update refused,
search/favorite/media/retained roots and restored history; signed authority
response replay/refusal/denial; protected key canonical request). They have
not been compiled or run in this environment (no Kotlin/Gradle/Android SDK).
No user device test, remote schema migration, live grant or deployment done.
Do not claim paid real archive access or production readiness.

Next integrate authenticated durable catalog history, exact-target paid
server grant and native HTTPS/Billing adapters; wire the runtime into
Occasions startup and retire active reader/search/audio on access change.
Legitimate new-install restore, ongoing refund notification reconciliation,
and acknowledgement recovery remain explicit later gates. Keep the accepted
synthetic purchase/offline proof and existing production apps unchanged.


### MO.6.4D.8(d) — exact paid archive grant candidate (2026-12-23)

- The new internal paid-download gate uses a distinct P-256 proof domain and
  D1 challenge table, with a 120-second single-use challenge, atomic consume,
  exact target (including catalog sequence, revision, release and archive
  hash), installation scope, nonce and token hash. A request cannot choose a
  bucket, object key, product or verdict. Current authenticated catalog and
  reviewed store mapping must agree, paid and available, before and after
  a fresh Google read. Decimal strings preserve exact target integers.
- Only a fresh PURCHASED_ACKNOWLEDGED Google observation and the particular
  already committed, non-revoked acknowledged source plus owned aggregate
  (read together from the primary) can receive a grant. No initial binding or
  acknowledgement from the download path. Pending, unacknowledged, refunded,
  cancelled, unbound, uncertain, wrong-installation and wrong-target requests
  fail closed. Confirmed terminal observations update the ledger; a refunded
  source cannot borrow another source's aggregate ownership. No Play write.
- Exact content-addressed private R2 GET URL with 120-second expiry, no
  caller-selected URL/path and no signing secrets in responses. Configuration
  must be channel-isolated using bucket-scoped read-only R2 credentials and
  trusted server catalog/history. A presigned URL is a short-lived bearer
  capability, NOT installation-bound after issuance; immediate revocation of
  previously issued URLs is not guaranteed. Do not log/persist it, redirect,
  or share it. Failed downloads need a fresh grant. No remote upload.
- Shared Kotlin proof/framing and grant response validator enforce exact
  catalog target, installation fingerprint, nonce, configured HTTPS R2 host,
  bucket, immutable path, signature-query shape and expiry. Pinned native
  HTTPS endpoint and archive stager adapters are still required. The optional
  PaidOccasionArchiveAcquirer queries a matching scoped store candidate,
  requests fresh grant, then passes the exact selection and URL to the
  platform stager. The commerce library checks locally verified ownership
  and selected artifact before stage and under the current-catalog commit
  guard. Default remains paid acquisition disabled; cached offline ownership
  alone cannot request or authorize a new download.
- Node 24: 14/14 tests pass (real local SQLite with D1-shaped batch, mocked
  provider, real P-256 signatures, concurrent replay prevention, exact source
  and target, expiry, catalog change, revoked source and cross-check against
  the existing sandbox SigV4 signer). Two shared Kotlin proof/URL contract
  tests added but not compiled/run in this environment (no Kotlin/Gradle/SDK).
  No actual Google/Cloudflare calls, remote schema changes, production
  credentials, real purchases, real archive delivery or app startup changes.

Next: implement the native pinned HTTPS and Billing adapters, persist
authenticated catalog history, wire the application owner and active-session
revocation, then exercise the whole flow in isolation. Before any production
enablement: review provider-token retention and refund/RTDN reconciliation,
acknowledgement recovery, restore across installations, real catalog/store
mapping and operational controls. Existing fixtures and apps are unchanged.


### MO.6.4D.8(e) — native Android composition and bounded HTTP candidate (2026-12-23)

- Internal HTTP boundary defines four exact HTTPS POST routes (purchase and
  download challenge, reconciliation and grant). Bounded UTF-8 JSON, duplicate
  names rejected, private no-store responses, no unsigned positive/negative
  verdict, redacted errors. A mandatory trusted host admission hook must
  implement rate limits and provider concurrency/budget admission; no default
  allowing requests, listener, public deployment, actual admission policy
  or credentials are included. Tests exercise all four routes through real
  P-256 request gates and a local SQLite D1-shaped ledger in-process.
- AndroidOccasionCommerceHttps implements both shared signed request ports
  using standard Android TLS hostname/certificate validation, fixed configured
  host and exact route, bounded fixed-length POST, no redirect or explicit
  retry, strict no-store/JSON response checking and neutral failures. This
  is origin pinning, not a custom SPKI certificate pin. AndroidPaidOccasionArchiveTransport
  checks host/path and streams exact R2 bytes to the existing verified ZIP/hash
  stager, not to the installed registry directly.
- OccasionCatalogHistory and AndroidOccasionCatalogHistoryStore preserve full
  signed envelopes with bounded binary framing in app-private no-backup
  AtomicFile storage, read-back, pinned verification and contiguous replay from
  configured initial sequence. Missing, corrupt, truncated, out-of-order or
  remapped history fails closed. Cap 64 envelopes / 32 MiB; stop rather than
  discard identity history. Publisher must use contiguous sequence numbers
  and supply full history/checkpoint strategy before production. Whole-file
  rollback above a separately trusted configured floor is not detectable
  offline by this storage alone. No hardware monotonicity claim.
- AndroidOccasionCommerceRuntime composes the real existing protected-key
  opener, per-scope independent decision fence and persistence, catalog/right
  owner, exact staging/registry, signed HTTP clients, read-only inventory port,
  reconciliation and add/replace/remove in a serialized sandbox-only owner.
  No legacy diagnostic decision mode, key regeneration, real checkout or app
  startup. Explicit bootstrap only if no history and registry empty; existing
  signed history may be extended but not replaced. An ambiguous publication
  retires the owner and disables guarded library membership; UI must still
  close active reader/native audio/search presentation and not retain leases.
  Independent fence, reviewed environment config and key enrollment supplied
  by future sandbox host, not automatically generated here.
- AndroidCommerceInventory in the existing opt-in Play source set implements a
  fresh bounded native INAPP query using the already reviewed read-only SDK
  port on main dispatcher, exact debug sandbox app/scope, pending/ambiguous
  fail-closed and no raw token persistence. Purchase updates/disconnect
  invalidate the query. Does not expose checkout, acknowledgement, consume or
  infer denial from empty inventory. Single candidate only; multi-source
  reconciliation and legitimate cross-installation restore remain open.
- Local Node 24 tests passed 17/17, including signed HTTP integration and
  rejection of malicious/malformed/oversize/unadmitted requests. Android host
  parser/history tests and existing paid grant tests added to the established
  remote catalog host test mode. Android compile/test unavailable here (no
  Kotlin/Gradle/SDK). No source changes to the ordinary app entry point,
  released app, previous fixture, Cloud Run, D1, R2 or Google Play configuration.

One combined operator build/check (Windows PowerShell):
```powershell
cd D:\SyriacPlatform
git pull --ff-only origin feature/occasions-library
cd platform
.\gradlew.bat :shared:testAndroidHostTest -PremoteCatalogContractTest=true -PplayBillingReadOnlyHostTest=true
```

Next: use build output to resolve any compiler/host issues before wiring an
explicit sandbox Occasions startup/UI; implement safe native one-time purchase
launch and durable interaction guard, tested authority deployment with actual
admission/HTTP boundary, independent device floor, and active session
retirement. Do not claim production readiness or open real sales.

## MO.6.4D.8(f) — management-screen integration (sandbox adapter, 2026-12-23)

- Operator reported combined Android host task BUILD SUCCESSFUL in 3m 10s
  (33 actionable tasks) for preceding checkpoint 524cea8; configuration cache
  stored. The task summary does not enumerate each individual test.
- Added management row projection with separate installed and available-revision
  access, exact signed-catalog download target and retained-scope reconciliation
  availability. Free and verified-owned available rows may request download or
  update, but the runtime still independently requires fresh authorization and
  verified exact archive staging. Unknown/suspended/revalidation-required paid
  rights cannot request an archive. Identity conflicts cannot acquire or
  reconcile; an omitted installed record may be explicitly removed or rechecked.
- Reuses existing localized library-management window. Ordinary bundled/remote
  preview callers retain the public signature and existing behavior. Commerce
  mode shows verified/unknown/suspended/free labels, explicit verification, and
  only permitted download/update/remove affordances. It does not display an
  invented price or offer a native purchase. Verification submits a CLAIM for
  unknown rights or RECHECK for known/revalidation-required rights; no new
  server decision does not itself erase valid offline ownership.
- Android adapter invokes actual retained sandbox runtime and serializes screen
  actions under its lock. The exact action is compared to a fresh projection
  before execution; selection from an old catalog generation cannot download a
  replacement target. Remove requires the exact committed record. No automatic
  retry. UI disables actions during work, clears stale affordances on an
  exception, and requires the host to retire reader/native audio/notation/
  search/favorites leases before loading or mutation. This callback is a host
  contract, not an already implemented Occasions lifecycle integration.
- Added four host policy tests and extended actual signed-catalog/guarded
  installed-library integration test to cover locked paid, verified update and
  suspended omitted-row actions. The earlier local Node suite re-passed 17/17.
  New Kotlin/Compose compile and tests await the Windows Android build; this
  environment has no Gradle/Kotlin tooling. UI is an internal shared Android
  composable, not yet registered/launched in the Android app. No new APK or
  deployment, no real entitlement or store checkout. Next: explicit isolated
  host configuration/launch and native checkout, then one bounded integration
  test with reviewed backend and store bindings.


## MO.6.4D.8(g) — runnable offline management fixture (2026-12-23)

- Operator reported BUILD SUCCESSFUL in 2m 20s for 7c0835d, 33 actionable
  tasks, 7 executed, 26 up-to-date, configuration cache stored. This accepts
  the previous combined Android host-test task; no per-test count reported.
- New explicitly enabled local Android module commerceOfflineSandbox only
  with :commerceOfflineSandbox:assembleDebug -PoccasionCommerceOfflineSandbox=true.
  Unique debug application ID org.syriacplatform.commerceoffline and isolated
  build directories, manifest explicitly removes INTERNET and BILLING,
  disables backup, and declares its own launcher. No normal app changes,
  Play registration, release or real purchase. No author content or previous
  fixture credentials. Script checks actual APK ID/debuggable/launcher,
  permissions and exact synthetic asset inventory before installing only
  this test APK; no data clearing or uninstall.
- Static APK-contained sandbox publisher public key, signature and exact
  catalog; ephemeral publisher private key was never stored. Two synthetic
  identities 990001 (FREE) and 990002 (PAID, no archive and no authority).
  Free fixture archive is verified by signed exact metadata and normal
  ZIP32/hash/registry/package validation, using the SAME private staging
  storage and guarded library as the commerce runtime. Local encrypted-key
  enrollment is explicit and refuses missing original key/history amid
  prior commerce state; no reset. Retained single runtime across Activity
  recreation; full authenticated history replay and exact pending-removed-root
  cleanup at new process startup. On close of management window the host
  reopens the actual admitted test session and reads declared local media
  bytes, not a catalog title pretending to be installed content.
- Offline configuration constructs neither native inventory, authority HTTP
  nor R2 grant transport, refuses all entitlement signatures and decision
  publication, and has no paid acquisition port. Its no-authority fence
  cannot be used for network mode. The network test configuration requires
  a different fixed sandbox package ID org.syriacplatform.sandbox.commerce
  and retains real independent-fence/inventory requirements; no network
  route or store binding has been deployed for it. The offline fixture
  never grants even a simulated paid entitlement.
- Existing authority/paid-download Node suite and new signature/ZIP32/exact
  fixture asset test passed 18/18 locally. Python independently verified
  archive CRCs and UTF-8 ZIP flags. No Gradle/Android or PowerShell runtime
  available here; device build, installation and UI behavior must be
  confirmed by the operator.

One command after updating feature/occasions-library on Windows:
```powershell
cd D:\SyriacPlatform
git pull --ff-only origin feature/occasions-library
.\tools\Test-OccasionCommerceOfflineSandbox.ps1
```
Connect the Android device with USB debugging. First use: Initialize local
test library. Download Free test rite (from included synthetic ZIP, no
internet); Paid test rite must have no Download, and Verify ownership cannot
create a right. Close management: INSTALLED TEST PACKAGE READ OK; close and
reopen the test app to verify durable restoration. Remove the free fixture
using existing explicit confirmation. No need for Cloud Shell or Play Console.
Next: approved native checkout and authority binding, not another paid
fixture deployment merely to repeat the previously accepted bound flow.


## MO.6.4D.8(h) — offline acceptance and checkout reservation (2026-12-23)

- Operator reported offline APK build and isolated installation successful
  (58 tasks, 57 executed, 1 cached; verified APK identity, DEBUG, no network,
  no billing and synthetic content). All requested phone checks passed,
  including free download/reopen, locked paid row and explicit free removal.
  Operator noticed management opened automatically on every app restart.
- Fixed the startup assignment in the OFFLINE fixture: restoring its runtime
  no longer opens management. Initial composition shows the home/readable
  library, with management opened only by explicit button action. No change
  to signed catalog, registry, installed data, access policy or ordinary apps.
  This corrected startup has not yet been run on the device.
- Prepared the next checkout boundary: exact installation-scoped correlation
  compatible with server scope.mjs (independent Node vector), exact reviewed
  base-option price/scope/catalog/access and no-matching-inventory checks,
  and an app-wide one-attempt reservation committed before SDK invocation.
  Android marker uses atomic exclusive file creation, sync of file and
  parent directory, private no-backup storage, fixed debug network fixture
  package, and no reset/release path. Failure, SDK ambiguity and restarts
  never permit a second attempt through this gate. The local guard is not
  a hardware rollback defense, nor does it survive app-data clearing or
  reinstall. It is a deliberately one-shot integration-test constraint, not
  a production retry/cancellation policy.
- No BillingClient checkout caller, UI purchase action, store product
  mapping, new Play permission, deployment or real entitlement is enabled.
  Native bridge must provide complete fresh product/offer and inventory
  observations, authenticated latest metadata, explicit tester confirmation
  and serialized main-thread invocation. Actual Android marker and SDK
  path still require device testing. Paid ownership, acknowledgement and
  archive admission remain independent server decisions.
- Five new Android host tests registered in existing remote contract suite.
  Node authority/archive/offline-fixture tests passed 18/18; host Kotlin
  compile/test and revised Android screen not executable in this workspace.
  Combine verification with the next native checkout checkpoint rather than
  asking the operator to repeat the entire successful offline test.

## MO.6.4D.8(i) — native checkout bridge and library confirmation (2026-12-23)

- Wired the optional, isolated Android network-checkout port into the library
  management dialog. Only an uninstalled, currently available UNKNOWN paid
  right with exact authenticated catalog target, reconciliation identity and
  reviewed store mapping can show View test price. Offline and ordinary builds
  have no configured port and never gain a purchase action.
- Explicit quote and explicit confirmation are separate gestures. Runtime
  serializes both under its owner lock, rechecks exact target/catalog sequence,
  current rights state, retained installation scope and current product binding,
  and consumes the process-local quote by identity. Re-fetch native offer and
  inventory immediately before launch; require the exact displayed price and
  independently reviewed option ID, currency and micros. No discount, rental,
  preorder, limited quantity/time, ambiguous product/offer, missing/unfetched
  product or ambiguous inventory is accepted. Do not retain any SDK object
  or offer token across sessions.
- New SDK bridge uses one short-lived client on the Android main dispatcher,
  checks fixed sandbox debug app, Play installer attribution and resumed host,
  queries complete native product details and inventory, rejects disconnect or
  purchase-update invalidation before launch, and passes the exact canonical
  installation-bound obfuscated account ID. The earlier durable app-wide
  reservation is required before calling launchBillingFlow. Callback/timeout
  ends only the local wait; no rights, automatic acknowledgement, consumption,
  retry or paid download is created by it. Explicit Verify ownership still
  obtains a fresh inventory candidate and a signed authority decision. The
  tester must confirm the approved license-test account/mock payment method;
  the app cannot itself force the Play test instrument.
- New Gradle gate occasionCommerceCheckoutHostTest compiles native bridge,
  existing read-only port and host tests in an isolated directory only for
  the single explicit shared host test task. It cannot be combined with APK,
  ordinary, offline, device or publishing modes. Tests added for exact
  checkout candidate projection and reviewed price rule. Offline fixture
  retains null network and no checkout SDK. No Play product, permission,
  service, R2 object, APK or public release changed.
- Node authority/paid-download/offline-fixture suite passed again 18/18.
  This workspace has no Android Kotlin/Gradle SDK; execute the combined
  Android host test to validate the new native source and guard compilation.
  A live purchase has NOT been attempted through this bridge. Actual network
  fixture host, trusted catalog/publisher/decision pins, independent decision
  fence, reviewed product mapping, authenticated server admission and archive
  delivery configuration remain required before a single live test.
  For a later debug fixture installed via Play, Internal App Sharing supports
  debuggable APKs; package must still be registered and license-test product
  and account configured. Do not publish or use real payment.

Run on Windows, without Cloud Shell, Play Console, or the phone:
```powershell
cd D:\SyriacPlatform
git pull --ff-only origin feature/occasions-library
cd platform
.\gradlew.bat :shared:testAndroidHostTest -PremoteCatalogContractTest=true -PoccasionCommerceCheckoutHostTest=true
```

## MO.6.4D.8(i.1) — Android SDK compilation correction

- Operator's host test at c1d03be reached :shared:compileAndroidMain but
  failed on the public Android SDK's unavailable O_DIRECTORY flag and
  nullable Billing one-time option offer token. No host tests ran.
- Open the private parent with public OsConstants.O_RDONLY, verify that
  the opened descriptor is a directory with S_ISDIR(fstat().st_mode),
  then fsync it and close it. Keep the original exclusive marker and
  fail-closed behavior on any open/stat/sync/close failure.
- Explicitly reject a null SDK offer token before any token length/character
  validation or construction of the nonnullable native launch wrapper. Do
  not synthesize an offer token or weaken the reviewed option rule.
- Repeat the same Android host test after updating the branch. No cloud,
  store, app, product or data changes are needed.


## MO.6.4D.8(j) — resumed integration authority candidate (2026-12-26)

- Operator reported BUILD SUCCESSFUL in 1m 37s after d709941 (33 tasks,
  7 executed, 26 up-to-date; configuration cache reused). This accepts the
  corrected combined checkout/remote catalog Android host-test command.
  No device checkout was performed by the new shared UI. The offline startup
  correction is still awaiting the next consolidated device check.
- Added a single sandbox-only server composition in
  services/occasion-commerce/sandbox-authority.mjs. It connects the exact
  signed catalog, independently enrolled installation SPKI, Play V2 reader,
  D1 purchase/acknowledgement ledger, single-use P-256 proof gates, signed
  decision issuer, restricted R2 grant and four HTTP routes. Startup refuses
  mismatched publisher signature/digest, app scope, installation key or
  catalog mapping. The dedicated D1 primary retains a singleton immutable
  configuration fingerprint (including source-HMAC identity and decision key);
  reopening cannot silently reset the trust anchors or acknowledgement budget.
- Candidate mapping, NOT registered or deployed: app
  org.syriacplatform.sandbox.commerce, synthetic rites 990011 (free) and
  990012 (paid), package org.syriacplatform.sandbox.library.990012,
  entitlement sandbox-library-990012, product fixture_library_990012,
  purchase option fixture-library-buy. These are isolated test-only design
  identifiers chosen for the integration candidate, not author-database IDs,
  a production SKU or a request to create another app yet.
- Acknowledgement defaults OFF. When explicitly enabled by a future approved
  deployment, exact TEST evidence + durable per-source reservation precede
  one additional persistent global attempt reservation. The adapter POSTs the
  exact Play product/token acknowledgement endpoint with no retry or consume.
  Only the independent post-write V2 read and committed decision can establish
  rights. A lost HTTP response is treated as uncertainty, not a grant.
  Download independently checks the fresh exact source and committed aggregate.
- Two new executable local tests cover full HTTP challenge/proof/reconciliation,
  mock acknowledgement (including a deliberately lost response), signed owned
  decision, 120-second content-addressed private URL, restart, second-token
  acknowledgement refusal, refund/denial, wrong installation, production
  observation, admission refusal and immutable trust pin. All provider calls
  and keys here are local test doubles; no real Play POST, object request,
  permission change, Cloud Run, Worker, D1 or R2 deployment has been performed.
- Remaining before shared-UI device test: prepare exact synthetic archives and
  publisher/authority public pins, Android retained network host and independent
  keystore fence, authenticated operator enrollment, dedicated verified remote
  D1 adapter and trusted host admission/rate budget, approved keyless runtime
  credentials and read-only R2 credential, and explicit fixture deployment
  and Play test mapping decision. Do not reuse diagnostic DBs or enable writes
  merely because local tests passed. No user action needed for this source-only
  checkpoint; combine the next Android checks rather than repeat known passes.


## MO.6.4D.8(k) — isolated Android network fixture candidate (2026-12-26)

- Added an opt-in Android debug module commerceNetworkSandbox using the
  retained shared runtime/management dialog, with explicit first public-key
  enrollment, persistent public configuration pin and separate append-only
  installation-key decision fence. The default screen reopens independently
  of the library dialog. No production app startup change.
- New signed readiness endpoint checks the exact enrolled P-256 installation,
  immutable catalog digest, fresh request nonce, explicitly enabled
  acknowledgement and unspent global acknowledgement attempt. The Android
  bridge checks this proof before product quote and again before launch.
  Readiness is neither an entitlement nor a reservation, and does not call
  Google or prove the Play permission is active. Operator must independently
  verify the test-only permission and license tester before enabling.
- Exact fixed sandbox app/product/option as in (j); price CHF 1.00. One-shot
  launch remains guarded by native Play attribution, foreground activity,
  fresh product/inventory reads and exclusive durable reservation. No
  real card, production app, reusable checkout or SDK-side acknowledgement.
- tools/play-commerce-proof/prepare-network-library-fixture.mjs generates
  only synthetic ZIP32 packages with matching signed catalog, SHA-256,
  sizes and manifest identities, using an ephemeral publisher key. Requires
  explicit independently obtained authority PUBLIC SPKI, key ID, HTTPS
  host and R2 account ID. Keep the generated public app-assets directory
  and the separate paid archive together, outside checkout/repository.
  Do not regenerate after enrollment or include the private paid archive
  in the APK. No private keys are output by the asset generator.
- Build gate permits only explicit :commerceNetworkSandbox:assembleDebug
  -PoccasionCommerceNetworkSandbox=true
  -PoccasionCommerceNetworkAssets=<absolute outside-repository app-assets>.
  It requires exactly the four reviewed generated public files, isolates
  shared output, and rejects ordinary/other fixture modes. Actual Play
  installation attribution will require a separately approved test install
  method and exact app/product registration; no registration or publish
  action performed here.
- Local Node verification: 22/22 tests (21 commerce service, one existing
  offline fixture); added tests cover signed readiness, wrong installation,
  nonce/catalog/signature mutations, disabled/exhausted attempt, generated
  public asset catalog authentication and both synthetic ZIP identities.
  Added gated Android host readiness signature test; Android SDK/Gradle
  unavailable in this workspace, so no Android compile, APK, phone test,
  remote service, cloud data, Play write or permission change claimed.
- Next: run the existing combined Android host test once, which now also
  compiles the isolated checkout composition and runs the readiness test.
  Once successful, prepare reviewed public configuration and dedicated
  runtime/admission/D1 adapter and test enrollment. No need to repeat
  successful previous diagnostic cloud proof or offline payment exercise.


## MO.6.4D.8(l) — restricted network runtime and operator preparation (2026-12-26)

- Operator accepted the combined Android host test for b79c511:
  BUILD SUCCESSFUL in 2m 7s, 33 tasks (12 executed, 1 from cache,
  20 up-to-date). No APK or device checkout has yet been performed.
- Shared exact SQL moved to services/occasion-commerce/commerce-sql.mjs;
  all existing authority/receipt/challenge semantics retained. The new
  network-library D1 bridge accepts only listed batch patterns and typed
  bind values; a request never contains SQL. Fixed Worker endpoint
  syriac-commerce-network-ledger.poles-gajuo.workers.dev/batch, dedicated
  syriacplatform-commerce-network-fixture DB (new UUID to be verified).
  Google metadata identity token is audience-bound to canonical request
  SHA-256; fixed runtime subject and email, Google JWKS, strict freshness.
  A new operator-created DB identity sentinel is required; nonce replay
  insertion, persistent 2048-batch budget and authority SQL run in one
  D1 batch transaction. No nonce replay, existing DB reset, generic SQL,
  or retry on uncertain response.
- Cloud Run candidate syriac-commerce-network-library in the existing
  test project/europe-west1 has pinned public config and installation SPKI,
  independent authority and source keys in a new version-pinned Secret
  Manager secret, only scoped keyless androidpublisher credentials.
  R2 credentials must be Object Read only, scoped to the existing
  syriacplatform-sandbox bucket (not production). On startup verify exact
  paid synthetic object's length/SHA-256 via restricted presigned GET.
  No Play call at startup. Read-only deployment explicitly sets
  NETWORK_ACK_UNTIL=0. A later separately approved enablement is bounded
  to <=24h and the one existing global acknowledgement reservation;
  expiry refuses readiness and Play POST even if a process survives.
  Admission is per-process and D1 budget is durable, NOT a cost cap.
- New local integration tests use actual RSA signature verification,
  simulated Google metadata/IAM/Play/R2, real SQLite atomic batches and
  signed installation/authority proof, including wrong subject/audience,
  unknown SQL/batch, invalid params, replay, wrong DB sentinel, transaction
  failure, exhausted batch budget, complete mock purchase and grant,
  read-only restart, refund denial, bounded HTTP/expiry. Combined with
  selected existing service/bound/runtime/offline tests: 52/52 pass.
- Local preparation in Cloud Shell (no cloud writes): run
  tools/play-commerce-proof/network-library/prepare-operator.sh with the
  public Cloudflare account ID. Fresh private keys remain under
  ~/.syriac-network-library-v1. Download ONLY its public-fixture.zip
  with cloudshell download. Script refuses replacement/regeneration.
  Tested locally with synthetic account ID, extracted public ZIP and
  verified exact catalog/archive digests.
- Windows Prepare-NetworkCommerceDevice.ps1 safely extracts only public
  assets, builds dedicated debug APK, checks app identity, permissions,
  exact packaged asset hashes and excludes paid ZIP. Does not sideload:
  Play installation attribution is essential; register exact new test
  app and reviewed product, Internal App Sharing install, enroll ONLY
  after final Play install. No actual Play registration yet.
- Windows Deploy-NetworkCommerceLedger.ps1 verifies existing sandbox
  and live-proof database IDs in the selected CF account; creates only
  a new DB (refuses existing), writes identity sentinel, uploads
  content-addressed synthetic ZIP and deploys isolated Worker with
  only that DB binding. Verifies anonymous HTTP 401 (read-only
  propagation checks). Operator must ensure new Worker name is unused
  before first deployment. Partial failure stops rather than resets.
- Cloud Shell deploy-readonly.sh requires original prepared files,
  verified new DB UUID and the public SPKI from the Play-installed phone.
  Prompts for sandbox-restricted read-only R2 access credentials without
  echo; streams secret to Secret Manager and checks original public pin
  and source-key equality by pipe. Stages explicit public source only.
  Requires a separate operator confirmation and does not enable Play
  write permission or checkout. Verify healthy exact HTTPS service and
  unauthenticated challenge refusal. No actual remote deployment or
  billing change claimed; PowerShell scripts not executed here (no
  PowerShell/Windows SDK); shell scripts parsed and local preparation
  exercised. Operator approvals are required for first new cloud
  resources and Play registration; only after readiness, one later
  approved mock purchase test. No previous fixture should be reset.

### Network fixture: internal testing update, not Internal App Sharing

Operator reported the initial v1 registration AAB was installed and launched
via Google Play internal testing. IAS still refused the isolated debug APK.
Use the already active internal track instead: build the dedicated nondebug
v2 AAB with tools/Prepare-NetworkCommerceInternalRelease.ps1. The script
reuses the existing verified catalog and dedicated TEST upload certificate,
validates exact fixture asset hashes, manifest and unsigned/signed payload,
and does not upload. Select the existing network test app and Internal
testing only; never promote to production.

The explicit internal-release flag is valid only for the isolated bundle
task, with separate build outputs. The nondebug runtime requires the exact
sandbox package, dedicated release manifest marker and Play installation
attribution. Debug behavior remains unchanged; the offline test remains
debug-only. Checkout's existing Play installer, foreground, independently
signed readiness, reviewed binding and one-attempt reservation still apply.
No cloud change, write enablement, content change or real entitlement.
The new Android build and device run remain operator acceptance gates.
