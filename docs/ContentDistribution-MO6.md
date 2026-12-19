# MO.6.1 — Remote content distribution contract and access policy

Date: 2026-12-19. Baseline: feature/occasions-library at fc5c243
(code checkpoint b028448). Author approved the three initial policy
choices and the subsequent device-license / online reconciliation policy.
This is the MO.6.1A architecture decision and isolated MO.6.1B common contract;
MO.6.1C host verification is pending. Scope: Ma'da'dono / Occasions only.
Shhimo and future Beth Gazo business models are unaffected.

## Author-approved policies

- Free application, individually priced or free Occasions, one-time
  non-consumable purchase. Ownership is independent of installation,
  package revision, title, order and changing store price.
- No mandatory independent SyriacPlatform sign-in at launch.
  The store-specific purchase and current verified store context govern
  acquisition/restoration. Android/iOS portability remains a future decision;
  reserve the stable common entitlement identity for future account linkage.
- Paid content must have a verified local device/installation-bound license
  in addition to ownership and valid installed content. Use a protected
  non-exportable per-installation key where supported. Moving an APK,
  files, backup, or license to another device is not a purchase or a valid
  license. A device may be newly authorized online from a valid purchase.
- No fixed offline expiry or periodic mandatory connectivity. Reading and
  playback must continue with the last valid, securely stored ownership
  decision and locally verified license while offline or if the validation
  service is unavailable. A definitive denial (refund/revocation or verified
  loss of the relevant store entitlement) suspends paid access; a pending
  transaction, network error, stale/ambiguous inventory, or missing account
  context alone is not definitive denial. A later unavailable check does not
  erase suspension or grant a new entitlement. Reinstatement requires a new
  verified affirmative decision and valid device license.
- Opportunistically check whenever the app starts/resumes online and when
  connectivity returns while in use; coalesce/throttle attempts and retry
  transient failures. Check freshly on purchase, restore, update, and
  download. Reading must not wait on network access. Reconcile store
  transaction updates and backend revocations, including while foregrounded.
- Suspension must not automatically delete package files, settings, or
  favorites. Stop/withdraw access to affected paid reading/search/media
  sessions safely; restore access without redownload if files remain valid.
  Free content remains unaffected. Remove only through explicit local
  management and the existing retirement policy.
- No hard device-count limit in the initial design. Legitimate use on
  multiple supported devices with the purchasing store account and device
  replacement are distinct from transfer to a different account.
  The service should be capable of recognizing unusual activation patterns,
  using minimal data and preserving recovery. No fixed limits or sharing
  policy beyond this approved direction. Store APIs do not universally
  expose account identity or immediate account changes: validate exact
  availability and account-context semantics in MO.6.4/5. No guarantee
  against patched clients, extracted plaintext, intentional account sharing,
  or indefinitely offline revocation. The trade-off is explicit.
- Manual content update only. Catalog and entitlement reconciliation may
  run automatically; never automatically replace a package.

## Boundaries

1. Author station: export from SyriacAuthorDB, build and validate one
   immutable Occasion package; filter liturgical distribution media before
   first real publication (preserve required contextual recordings, eligible
   notation, author originals and Beth Gazo resources). Review and approve
   explicitly. The local daily preview workflow remains separate.
2. Publish approved immutable artifacts to a private R2 bucket, verify them,
   then publish authenticated catalog metadata atomically. Sandbox and
   production use separate trusted namespaces, keys and commerce environments.
3. Distribution API (proposed Worker + trusted purchase/activation service):
   serve catalog, reconcile store evidence, manage licenses, and authorize
   exact artifact downloads. Private bucket is never exposed by a permanent
   public URL. Paid download requires a fresh server-side entitlement check;
   free download is explicitly allowed by the published policy. A grant is
   scoped to the exact artifact and short-lived. R2 credentials/private
   signing material remain outside the app. Presigned R2 URL is a bearer
   capability, not DRM; it uses the S3 endpoint rather than a custom domain.
   content.polusgajo.com remains a future API-domain proposal only.
4. Shared commonMain: validated metadata, stable identities, access-state
   reconciliation, library projection and lifecycle. Native payment,
   protected key/attestation, cryptographic and transport/filesystem adapters
   for Android and later iOS; no duplicate package parser or visual UI.
5. Existing installed registry, LocalOccasionInstaller, LocalOccasionLibrary,
   session/prefs/favorites and exact-token retirement remain installation
   authority. Not entitlement authority. No implicit migration of existing
   preview package IDs or trial snapshots into paid production rights.
   Production package and store-product IDs are to be explicitly reserved
   before live distribution (fixtures use synthetic IDs).

## Catalog schema 1 (separate from package/app/registry version numbers)

RemoteOccasionCatalog is a payload, not a proof of authenticity. Fields:
schemaVersion=1; channel=SANDBOX or PRODUCTION; positive catalogSequence;
entries (full snapshot, including optionally withdrawn entries).
Each entry has:
- revision: existing OccasionPackageRevision (packageId, positive occasionId,
  contentVersion = sha256: followed by 64 lowercase hex digits)
- stable entitlementId, title, optional description, explicit unique
  displayOrder, positive per-Occasion releaseNumber
- artifact: format=ZIP, archiveSha256 with same hash syntax but over exact
  archive bytes (including manifest), positive compressed downloadSizeBytes
  and extracted installedSizeBytes
- compatibility: targetSchemaVersion and minimumCoreVersion; preflight only,
  always validate the actual manifest with existing compatibility rules
- accessType=FREE/PAID, availability=AVAILABLE/WITHDRAWN, optional platform
  product IDs. PAID requires at least one platform mapping; absent mapping
  does not make a paid rite free. Price display is obtained from the store.
  Store IDs may initially be absent for a not-yet-supported platform and
  later added; previously assigned non-null IDs must not be changed.
- No R2 credentials, price, raw purchase evidence, device ID, or permanent URL.

Package ID, author OccN and entitlement ID are one-to-one in the initial
single author namespace; per-store product IDs unique within that store.
Order is explicit, independent of numeric Occasion ID or install order.
A catalog update cannot reuse a previously mapped identity for a different
Occasion. Initial/follow-up publishing must enforce identity reservations
and release history across omitted/withdrawn entries. No automatic transition
from FREE to PAID or the reverse until a separate migration policy protecting
already granted rights has been agreed. Changing display metadata or store
price does not change an artifact or entitlement. Hashes identify equality,
not recency: monotonic releaseNumber orders each published Occasion, and
catalogSequence orders catalog snapshots. An equal sequence must have an
identical decoded payload. An unchanged release or content fingerprint or
archive hash must not identify changed artifact metadata/bytes/compatibility.
A deliberate restoration of older bytes requires a newer authorized release
and a separately checked history; no automatic downgrade.

## Security gates for the next increments

Before trusting network metadata: verify a domain-separated signed payload
against pinned trusted publisher keys, reject wrong channel/schema, bound
input size/counts and reject ambiguous JSON, validate structure and
monotonic sequence against a securely stored last-accepted catalog plus
per-identity history. Verify before replacing the cached known-good
catalog. A stale invalid fetch must not remove installed content or overwrite
authority. Key rotation, persistent replay resistance (including fresh install
limits), publisher signing workflow and recovery require dedicated tests.
A SHA-256 content or archive fingerprint alone is not authentication.

MO.6.1B's pure helpers only compare adjacent decoded payloads; they DO NOT
authenticate signatures, persist trusted state/history, or authorize retrieval.
RemoteOccasionDownloadTarget binds channel, catalog sequence, exact package
revision, entitlementId, releaseNumber and archive hash. It is a request
descriptor, never a grant. The server must verify current publication/rights,
validate authentic platform evidence, reject replay/mismatch and issue a
short-lived download capability for that immutable target. Do not log
bearer URLs, tokens or private keys. Plan appropriate platform integrity
signals, proof of possession and replay-safe, idempotent validation.
No app-generated boolean may substitute for backend/store proof.

MO.6.2 must download with cancellation, bounded streaming, size and full
archive SHA-256 checks before extraction; reject unsafe/duplicate/colliding
paths, traversal, symlinks, invalid inventory, excessive entries/expanded
bytes and unexpected files. Stage only into a new owned candidate and use
existing PackageTraceability/content/manifest/media validation and atomic
registry promotion. Never write over live files. Separate cancellable
network phase from local commit; on catalog refresh recheck selected exact
target, ownership and current record before commit. A refreshable catalog
must not relax the existing identity/stale-selection gates. Preserve
installed revision ordering metadata separately as necessary; no schema
migration is included here. Keep old root available on all failures and
retire only after successful replacement. Do not sweep historical orphans.

MO.6.4/5: real store evidence validation (server + native adapter), secure
per-installation key, signed grant bound to app/environment, entitlement
and protected device key, and verified local persistence. Use Android
Keystore and iOS appropriate device-only key storage; exclude protected
license state and private content from transferable backups. Decide optional
content encryption only after testing audio/notation and offline performance.
Validate actual current-account behavior, grant replay/resurrection resistance,
refund/revocation, pending payments, restore after app/device loss,
account switching, same-account multi-device use, failure vs denial,
and offline interruption. No cryptographic implementation yet.
A local entitlement and license must both be valid for the exact right;
a signed license alone is insufficient after confirmed revocation.
No periodic expiry or real purchase required for tests.

## Implementation and next gate

Added commonMain RemoteOccasionCatalog.kt and PaidOccasionAccessPolicy.kt
without altering the existing catalog, registry, installer, app UI or runtime.
The pure reconciler distinguishes OWNED, UNKNOWN and SUSPENDED and preserves
the preceding state on INDETERMINATE; reading installed paid content
requires OWNED plus externally verified matching device-license evidence.
This is a policy contract only and is not wired to the reader or existing
local preview. No signature verifier, keys, entitlement persistence,
commerce, transport, encryption, real payment or backend.

New commonTest RemoteOccasionCatalogContractTest exercises synthetic
370/378/379/380 metadata, decoding, explicit order, exact target projection,
bad inputs, duplicate identities, monotonic releases, stale/remapped artifacts,
optional store mapping, and offline/denial/restoration policy.
An opt-in test mode bypasses the author preview build and leaves ordinary
and existing integration modes unchanged. On Surface Pro, from platform:

    .\gradlew.bat :shared:testAndroidHostTest -PremoteCatalogContractTest=true --console=plain

Expect six test methods, including markers REMOTE CATALOG ROUND TRIP / TARGET OK,
REMOTE CATALOG INVALID METADATA REJECTED, REMOTE CATALOG INDEPENDENT UPDATE OK,
REMOTE CATALOG ROLLBACK / REMAPPING REJECTED, REMOTE PAID OFFLINE / REVOCATION POLICY OK,
and BUILD SUCCESSFUL. Static source review only: no Gradle build or device
test has been executed by the coding agent. After host acceptance, proceed
with authenticated fixture/catalog and safe archive transport in MO.6.2;
R2 sandbox MO.6.3, store sandbox MO.6.4, actual device/offline tests MO.6.5.
No versions, app IDs, real publication, DNS change, branch merge, production
store setup, file deletion or author database change.
