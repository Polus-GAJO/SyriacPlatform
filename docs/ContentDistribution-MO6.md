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


## 2026-12-19 — Surface verification of MO.6.1 and MO.6.2A

Author ran the requested opt-in host test on Surface Pro 11 at code
checkpoint 2a4ddf8. Reported all five expected markers (round-trip/target,
invalid metadata rejection, independent update, rollback/remapping rejection,
offline/revocation), BUILD SUCCESSFUL in 3m 16s, 33 actionable tasks
(7 executed, 26 up-to-date), configuration cache stored. Accept MO.6.1
within this reported host-test scope; the sixth test method does not emit a
marker. No Android reader/runtime, iOS, production security, payment or R2
test is implied.

MO.6.2 is split into A (authenticated catalog fixtures), B (bounded archive
acquisition, byte verification and safe staging), C (integration with existing
install/update and exact target recheck). MO.6.2A adds an isolated common
authentication/acceptance gate and Android/JVM JCA adapter:

- ECDSA P-256 with SHA-256, ASN.1 DER signature, X.509 SubjectPublicKeyInfo
  public-key pins. Signing input is UTF-8 of literal domain
  SyriacPlatform/Occasions/RemoteCatalog/v1 followed by LF, expected channel
  enum name followed by LF, key ID followed by LF, then exact payload
  bytes. No JSON reserialization. Key ID is 1–64 ASCII letters, digits,
  underscore or hyphen. Key selection comes only from application-trusted
  per-channel configuration. Reject unknown pins, wrong curve, invalid
  signature, and wrong channel (both signed domain and decoded payload).
  No real keypair, private key, production key provisioning, or network
  envelope decoder in the repository; temporary host-generated keys only.
  Verify the actual publisher signing adapter and Android device provider
  interoperability before any release.
- Limit payload to 2 MiB, signature to 8–80 bytes, typed entries to 2,048,
  JSON depth to 32 and values to 200,000. Preflight exact authenticated
  UTF-8 with a bounded syntax/duplicate-member check, including escaped key
  aliases and unpaired surrogates; decode with existing typed catalog
  decoder after preflight. Unknown fields and invalid metadata are still
  refused. Duplicate member handling follows the unambiguous-input
  principle of RFC 8259. These limits are test defaults, not production
  capacity claims.
- AuthenticatedCatalogSession accepts verified envelopes in a single-owner,
  in-memory fixture scope. Reject lower catalog sequences, unequal exact
  payload bytes at the same sequence, identity remapping or release rollback
  including previously omitted entries, and changed bindings for previously
  seen content/archive hashes. Bound each retained history map to 10,000
  entries; check whole candidate before replacing latest known-good state.
  Existing structural successor logic is extracted into a reused entry
  helper, with no relaxed invariants. Same verified payload may be accepted
  idempotently. History is NOT yet persisted across process restarts and
  does not defeat historical replay on new/fresh installations. Trusted
  durable high-water/history storage, key provisioning/rotation/recovery,
  first-install freshness, signed withdrawal and concurrent runtime
  integration remain security gates before real publication. No catalog
  entry grants a purchase or download permission.
- Native signature adapter is a narrow Android/JVM implementation; future
  iOS uses equivalent verification with the same domain and bytes.
  No new runtime dependencies or reader/UI changes.

Add Android host AuthenticatedRemoteCatalogTest with five tests using real
ephemeral P-256 signatures, independently framed fixture input. Cover
successful UTF-8 authentication, tampered bytes, unknown/wrong pin, wrong
channel/curve, signed duplicate/nested/escaped JSON members, size/depth/UTF-8
limits, exact replay/last-good state, and past identity/artifact history.
Run the same opt-in contract command (now includes the six original tests
plus five new tests and no author media):

    .\gradlew.bat :shared:testAndroidHostTest -PremoteCatalogContractTest=true --console=plain

Expected new markers: SIGNED CATALOG AUTHENTIC / UTF8 OK;
SIGNED CATALOG TAMPER / KEY / CHANNEL REJECTED;
SIGNED CATALOG AMBIGUOUS / BOUNDED INPUT REJECTED;
SIGNED CATALOG REPLAY / LAST GOOD OK;
SIGNED CATALOG OMITTED IDENTITY / ARTIFACT HISTORY OK; BUILD SUCCESSFUL.
Only static code review was possible for MO.6.2A by the coding agent;
Surface compilation/host verification pending. No archive transport or
installation integration yet, no R2/commerce setup, DNS, publication, branch
merge, version change, author-data deletion or app UI changes.

References:
- https://developer.android.com/reference/java/security/KeyFactory
- https://www.rfc-editor.org/rfc/rfc8259


## 2026-12-19 — MO.6.2A host acceptance and MO.6.2B streaming archive staging

Author ran the opt-in combined host suite on Surface Pro at checkpoint
fcc1160: all five signed catalog markers and all five earlier catalog/
access markers reported, BUILD SUCCESSFUL in 1m, 33 actionable tasks
(7 executed, 26 up-to-date), configuration cache stored. Accept MO.6.2A
in this host fixture scope. No runtime, persistent history, iOS, actual
download or production security test is implied.

MO.6.2B adds an isolated acquisition/staging boundary:
- In commonMain, RemoteOccasionArchiveSelection can be produced only from a
  session's currently accepted authenticated catalog and exact target
  (channel, sequence, package revision, entitlement, release and archive hash).
  The pinned selection is metadata, not permission to download. The caller
  will separately obtain a fresh server grant and recheck target/ownership
  before local commit in subsequent increments.
- RemoteOccasionArchiveStager (Android/JVM) consumes an injectable blocking
  InputStream on Dispatchers.IO, for now synthetic local streams only.
  Stream to one unique app-private transfer file with bounded chunks;
  enforce declared compressed length (short and long rejected), check
  SHA-256 against the signed catalog before any ZIP parsing, and cooperatively
  check coroutine cancellation between reads. Future HTTP must supply
  cancellable requests/read timeouts and enforce HTTPS, scoped grant,
  no secret logging, and disk-space preflight. A blocking InputStream itself
  cannot guarantee immediate cancellation until its read returns.
- Initial controlled ZIP32 publisher profile: file-only UTF-8 names,
  STORED or DEFLATED, signature-prefixed ZIP data descriptor when DEFLATE uses descriptor,
  no explicit directory entries, external links/special file types, metadata
  extras, comments, encryption, split/multi-disk ZIP, ZIP64 or arbitrary prefix/
  suffix/padding. EOCD and central/local header ranges must agree exactly;
  preflight rejects malformed lengths, offsets, file type, names, conflicting
  views, duplicate paths, case/NFC aliases, file/directory collisions,
  nonportable/reserved names and unsupported top-level files. Names are
  limited to 1024 UTF-8 bytes, 32 segments and 255 bytes per segment,
  with at most 100,000 distinct file/directory path components. Reject
  non-NFC names rather than silently rewriting package references.
  Required regular nonempty manifest.json and content/ file; media/ optional.
  Explicit directory entries are unnecessary (directories are derived from
  regular file paths). These deliberately strict requirements must be met
  by our future archive publisher; not intended as a general ZIP extractor.
- Initial defensive ceilings: compressed archive 2 GiB; total expanded
  regular-file bytes 16 GiB (sum includes manifest); 20,000 file entries,
  central directory 32 MiB; ordinary ZIP32 per-entry limits. Configurable
  downward for tests; not measured capacity or a promise that all current
  author packages fit. Audit actual package sizes, inventory and filename
  portability during publisher preparation; if necessary agree a separately
  tested format/limit extension rather than bypass validation.
- Match ZipFile inventory to checked headers, then stream each file through
  explicit length/CRC32 checking to the existing DirectoryOccasionSnapshotStorage
  stageFiles adapter. No ZIP entry is used as an arbitrary extraction destination;
  adapter creates new regular files under a unique staging root. No registry
  write, promotion, replacement or deletion of existing installations. The
  outer archive's SHA-256 and internal CRC are different checks; full manifest,
  contentVersion/PackageTraceability, compatibility, runtime/media and
  exact installed record validation remain the existing installer responsibility
  and will be exercised end-to-end in MO.6.2C.
- Always attempt deletion of just the request's temporary compressed archive
  in finally (including failures/cancellation); if file I/O prevents cleanup,
  surface failure, no sweep. Existing storage can leave an unregistered new
  staging candidate on failed extraction; preserve it for conservative future
  audit/owned-attempt cleanup, never install it or sweep historical roots.
  No physical deletion outside new transfer/test-owned files.
- Archive logic currently only runs in isolated host fixtures; do not expose
  it to production runtime without persistent authenticated catalog state,
  fresh server download grants and final atomic installer coordination.

Five new Android host RemoteOccasionArchiveStagerTest methods exercise
synthetic signed catalog selections, narrow ZIP writer (Java ZipOutputStream),
successful exact-file staging without registry publication, wrong compressed
length/hash and limits, traversal/case/Unicode/duplicate/file-directory
collision, malformed ZIP metadata/links, signed wrong expanded size and
CRC corruption, cooperative cancellation and exact temporary cleanup.
No author media or real networking. They extend the same opt-in test mode:

    .\gradlew.bat :shared:testAndroidHostTest -PremoteCatalogContractTest=true --console=plain

Expect 16 total test methods including previous 11, and new printed markers:
REMOTE ARCHIVE VERIFIED / STAGED ONLY OK;
REMOTE ARCHIVE SHORT / LONG / SHA256 / LIMITS REJECTED;
REMOTE ARCHIVE PATH / DUPLICATE / COLLISION REJECTED;
REMOTE ARCHIVE STRUCTURE / LINKS / EXPANDED SIZE / CRC REJECTED;
REMOTE ARCHIVE CANCEL / EXACT TEMP CLEANUP OK; BUILD SUCCESSFUL.
New code statically reviewed but not compiled or executed by coding agent.
Verify Surface host results before MO.6.2C, including real publisher package
fixtures when ready. No app changes, versions, author database/exports,
live R2, real commerce, DNS, publication or branch merge.

Reference: https://www.loc.gov/preservation/digital/formats/fdd/fdd000354.shtml
and https://docs.oracle.com/en/java/javase/17/docs/api/java.base/java/util/zip/ZipFile.html

 
## 2026-12-19 — MO.6.2B host acceptance and MO.6.2C guarded installer integration

Author's Surface Pro opt-in host run at bfccc39 reports all five new archive
markers plus signed and common catalog markers, BUILD SUCCESSFUL in 45s
(33 actionable tasks: 7 executed, 26 up-to-date), configuration cache stored.
Accept MO.6.2B in synthetic Android host scope only.

MO.6.2C reuses the existing local installer and immutable directory adapter
through a common sandbox-only coordinator for FREE fixtures. Recheck exact
authenticated catalog target before staging and at the registry commit;
serialize acceptance and publication under one catalog mutex. New install
reopens and validates the final promoted root, replacement retains existing
CAS and exact deferred cleanup. Paid content refused before staging; no
production/server authorization, actual store purchase, transport or
persistent catalog trust. Six synthetic Android host integration tests
exercise real local registry and package validation with streamed signed ZIPs:
two independent installations/reopen, invalid content/paid/stale selections,
new-install final validation/withdrawal, successful exact replacement,
withdrawal/final-open failure preservation, registry failure preservation.
No runtime UI/live manager/resolver wiring; old live sessions and roots must
remain available until the later manager integration and cold-start cleanup.
See [ContentDistribution-MO6.md](ContentDistribution-MO6.md) for detailed
scope and markers. Surface opt-in host test pending, no agent Gradle/device
run. No version, branch merge, original data, R2, DNS or publication changes.

### MO.6.2C transaction boundary and test gate

- Keep the existing public LocalOccasionInstaller.install and internal
  replace signatures and local behavior. Extract shared implementations,
  including the existing content fingerprint, manifest, loader/compatibility,
  Occasion identity, runtime and declared-media checks. Guarded new install
  also reopens the promoted token and validates from that final root.
- RemoteOccasionSandboxInstaller owns a SANDBOX authenticated session only.
  Before any stage, resolve an exact current available target and reject
  paid content even if its catalog signature is valid. The test adapter
  supplies RemoteOccasionArchiveStager.stage and the matching private
  DirectoryOccasionSnapshotStorage.open. No arbitrary archive extraction
  or second runtime package parser. This trusted internal callback boundary
  is not an API for untrusted callers or a production rights check.
- Recheck on entry to staging to avoid stale queued operations; refresh can
  still occur during copy/validation. A final guard compares exact target
  (including sequence) and artifact under the same mutex used for catalog
  acceptance and holds it through the atomic local registry write. A changed
  sequence requires explicit fresh selection even if bytes are unchanged.
  Locks coordinate only this sandbox session and the single-owner local
  installer/registry within one process. No persistent freshness proof,
  server authorization or cross-process transaction is claimed.
- Failure before registry publication never replaces, removes or queues
  an old installed root. Newly promoted invalid/stale candidates can remain
  unregistered for conservative audit; no sweeping added. Successful update
  queues only the exact retired record's token using existing cold-start
  policy. Cancellation near a registry commit retains the existing
  re-read-to-reconcile contract. No automatic installs or updates.
- This increment exercises disk registry and reopening into a fresh
  LocalOccasionLibrary, NOT the existing live UI manager or production media
  resolver. Future runtime coordination must also refresh live membership
  and resolver as one user operation, keep old sessions valid, obtain scope-
  bound server grants, verify device rights before commit (including paid),
  persist trusted history, and prevent unauthorized offline use. The
  sandbox gate is deliberately not an interim paid-content mechanism.

Run on Surface with the same opt-in mode:

    .\gradlew.bat :shared:testAndroidHostTest -PremoteCatalogContractTest=true --console=plain

Expected 22 test methods in the combined mode (16 previous + 6 new).
New success markers:
- REMOTE INSTALL / INDEPENDENT REOPEN OK
- REMOTE INSTALL CONTENT / PAID / STALE REJECTED
- REMOTE NEW INSTALL FINAL OPEN / WITHDRAWAL REJECTED
- REMOTE UPDATE / EXACT RETIRED ROOT OK
- REMOTE UPDATE WITHDRAWAL / FINAL OPEN PRESERVATION OK
- REMOTE UPDATE REGISTRY FAILURE / OLD ROOT RETAINED OK

Fixtures use only minimal synthetic manifests/contents and generated signing
keys; no author's packages are used. Re-run accepted MO.5 actual package
regression and audit controlled ZIP publisher against real package inventories
before the on-device/private R2 gate. The coding agent reviewed code but has
not compiled or executed these tests.


## 2026-12-19 — MO.6.2C host acceptance and MO.6.3A local real-package gate

Author's Surface Pro opt-in host run at 3815aeb reports all six new remote
installer markers and all prior catalog/signature/archive markers:
BUILD SUCCESSFUL in 45s, 33 actionable tasks (6 executed, 27 up-to-date),
configuration cache stored. Accept MO.6.2C in synthetic Android host scope.
This does not authorize real paid use, device runtime/production deployment.

Proceed with MO.6.3A before any R2 setup: re-run the accepted MO.5 library
regression with explicit existing generated preview inputs (initially 370
and 379) plus opt-in `-PremoteRealPackageTest=true`. Added Android host
RemoteRealOccasionArchiveTest for a real-package round trip. Read existing
traceable preview directories only. Build temporary controlled UTF-8 ZIP32
archives with bounded streaming and generated test key; sign sandbox catalog,
verify and install using the exact MO.6.2 path, then reopen independently from
disk, validate manifest and declared media, report archive/expanded byte
counts and hash. Dispose of only the new test-owned copies; no production
publisher/release artifact, export, data migration, live UI, R2/HTTP, actual
purchases or DNS change. Do not rebuild missing/legacy previews blindly.
No agent Gradle or device run; actual package inventory/profile/size and
regression results pending author test. Preserve originals and existing
versions/branches. See [ContentDistribution-MO6.md](ContentDistribution-MO6.md).

### MO.6.3A scope and test command

Use the already generated preview directories for 370 and 379 (verified
MO.5 traceable identities); check that both exist and have manifest.json.
The opt-in mode is additive to the previously accepted local library
regression class filters and must have both package paths and IDs. No
dependency on regeneration, no alteration to source package manifests or
contents, no export of Access/author resources. Stop and investigate if a
source is absent or has a legacy literal contentVersion. The reader's
strict ZIP parser remains the authoritative format and portable path gate.

The host-only temporary archive writer traverses regular files in approved
package roots, rejects links, unknown entries and inventory/size overflows,
writes only bounded file-only UTF-8 DEFLATE entries (fixed DOS-representable
timestamp, no extra directory entries), counts actual expanded bytes and
hashes the archive. Before installing both, check estimated usable temporary
space including the additional compressed transfer and a reserve. This is
a capacity preflight, not a disk-space guarantee. Actual installer must
accept exact catalog/manifest fingerprint and all runtime/declared media
checks. Ephemeral keys/products/entitlements are sandbox fixtures only;
preview package IDs may not enter a production catalog. New test-generated
archives and copies are cleaned at the end, not retained as publishable
artifacts. Their printed hashes identify that particular tested byte stream,
not a stable release identity or server object. No production publisher yet.

PowerShell from D:\SyriacPlatform\platform (same MO.5 inputs):

    $a = "D:\SyriacPlatform\buildtools\build\generated\occasion-370-preview"
    $b = "D:\SyriacPlatform\buildtools\build\generated\occasion-379-preview"
    if (!(Test-Path "$a\manifest.json") -or !(Test-Path "$b\manifest.json")) { throw "Missing preview package." }
    .\gradlew.bat :shared:testAndroidHostTest "-PlibraryPackageA=$a" "-PlibraryPackageB=$b" -PlibraryOccasionA=370 -PlibraryOccasionB=379 -PremoteRealPackageTest=true --console=plain

Expect accepted local regression markers, plus two each:
- REMOTE REAL ARCHIVE VERIFIED: OccN=...; files=...; mediaFiles=...;
  expandedBytes=...; archiveBytes=...; contentVersion=...; archiveSha256=...
- REMOTE REAL REOPEN OK: OccN=...; declaredMedia=...
- REMOTE REAL TWO PACKAGES / SIGNED ARCHIVE / ISOLATION OK
- BUILD SUCCESSFUL.

The reported measurements will inform the publisher's controlled profile
and storage planning. Run other selected preview pairs (378/380) later if
needed. Before actual R2 content upload: agree on private sandbox setup,
exact approved candidate(s), and author-controlled publish procedure; no
automatic publication or production payment. The future melody-only
recording exclusion (retain required notation and liturgically positioned
recordings, keep source database intact) remains a production packaging
gate, not part of this read-only baseline measurement. Test actual publisher
output and production identity/grant/trusted history/live runtime integration
separately. New host test statically reviewed, not compiled by coding agent.


## 2026-12-19 — MO.6.3A real-package acceptance and MO.6.3B private R2 proposal

Author reported the combined MO.5 regression and explicit real-package
round-trip at eda6e98 on Surface Pro: all reported local installer,
replacement/cleanup, removal, selection, restore, and two-source
isolation checks passed. RemoteRealOccasionArchiveTest verified two signed
archives, reopened both independently with their declared media, and
printed REMOTE REAL TWO PACKAGES / SIGNED ARCHIVE / ISOLATION OK.
BUILD SUCCESSFUL in 53s, 33 actionable tasks (3 executed, 30 up-to-date),
configuration cache stored. Accept MO.6.3A within the reported Android host
scope; not live device/HTTP/R2/paid/iOS acceptance.

Measured temporary sandbox artifacts (decimal MB; exact bytes below):
| OccN | Files | Media files | Expanded bytes | Archive bytes |
|---|---:|---:|---:|---:|
| 370 | 55 | 39 | 61025703 | 56615236 |
| 379 | 60 | 43 | 102534405 | 100077516 |

Total expanded 163560108 bytes; compressed 156692752 bytes, 4.20% less.
Both fit the current controlled ZIP32 profile in these tests; the modest
savings do not justify lossy audio changes. Larger occasions and the
final media-selection policy still need their own measurements. The two
temporary archives are not durable publishable artifacts.

Next proposal: author-controlled MO.6.3B empty, private R2 Standard sandbox
bucket, provisionally named syriacplatform-sandbox, automatic location or
Western Europe hint if desired. No public r2.dev address, custom domain,
DNS migration or published object. R2 requires account subscription
checkout; free Standard monthly included usage is not a hard spending cap.
Author to review/approve terms and any billing setup personally. First test
a harmless synthetic fixture, only after explicit approval of upload;
later select an exact private, validated real-package candidate under
author approval. Use narrowly scoped credentials, never in GitHub/app/chat.
A short-lived GET grant will later allow the client to fetch one object
from the S3 API endpoint; signed catalog and local installer remain the
integrity gate. Production grant service/device rights, persistent trust,
live UI integration, purchase and content publication remain later work.
No actual account/bucket/token/DNS changes or published content performed
in this checkpoint; no version or merge. See ContentDistribution-MO6.md.

### Recorded real fixture identity (not a release record)

- 370: contentVersion
  `sha256:0d05cde19909df0d297a3265448fefb34de41ed68276fb0e56bb699df9ee5e0a`;
  observed temporary ZIP hash
  `sha256:e0402419f39656612c0243db34c842a62a59681a69ab7e0a62982a9be2223c1b`;
  reopened declaredMedia=39, one prayer / 14 items.
- 379: contentVersion
  `sha256:ff905f186ea0d45ce35a2bc9462403777a4664da75e2b1c5c253bd3495776087`;
  observed temporary ZIP hash
  `sha256:42a2ffa8d699129c4a0360e30eca8750674ec7bc68c882adfb94e21a5bfe3d08`;
  reopened declaredMedia=43, one prayer / 23 items.
- Author's earlier local regression reports overlap item IDs=0/media IDs=0,
  successful A/B/A independent source access, duplicate/corrupt rejection,
  preservation of old roots until restart, precise cleanup and retry.
  The replacement revision and token from that test are test-only state.

### MO.6.3B proposed setup and limits (pending author acceptance)

Consulted official R2 documentation 2026-12-19:
- https://developers.cloudflare.com/r2/get-started/
- https://developers.cloudflare.com/r2/buckets/create-buckets/
- https://developers.cloudflare.com/r2/reference/data-location/
- https://developers.cloudflare.com/r2/pricing/
- https://developers.cloudflare.com/r2/api/s3/presigned-urls/

Standard monthly free included usage: 10 GB-month storage, 1 million
Class A and 10 million Class B requests, no R2 direct internet egress
charge. The measured two ZIPs total ~0.157 GB and fit within free storage
if account usage stays within allowances; no total-cost guarantee (other
account traffic/services may bill; checkout and terms are for author).
Infrequent Access has no Standard allowance; do not select it for first
sandbox. No need to move polusgajo.com DNS to Cloudflare for this private
S3 API test, no custom domain required. The current private presigned URLs
use R2's S3 API hostname, not a custom domain. Reserve content.polusgajo.com
for later architecture review (e.g. broker service), not raw presigned
URL substitution. Location hint is not legal-residency guarantee; choose
jurisdiction restrictions separately if actually required.

Sequence: (1) author confirms checkout and an empty private bucket under
their account; (2) prepare a separate harmless local synthetic test object/
sandbox catalog and an author-reviewed locally generated upload/download
workflow, distinct from production publication; (3) explicitly approve
upload and test unauthorized GET denial, authorized short-lived single-
object GET, exact-length/hash/staging, and error handling; (4) separately
approve selected real test candidate and use a controlled persistent
candidate bundle, not the already cleaned temporary artifacts. The actual
download authorization broker must authenticate rights before issuing grants;
no server secret or long-lived credentials in app, no reliance on secrecy
of URLs or catalog signatures as store rights. Never share signed URL query
strings, access/secret keys, payment fields or account credentials in chat
or logs. Scope permissions and separate test from future production tokens.
Melody-only recording exclusion, retaining needed notation and liturgical
recordings and protecting original author media, remains a production
content gate. No code or configuration changes in this documentation-only
checkpoint.


## 2026-12-20 — MO.6.3B private R2 sandbox created by author

Author created their Cloudflare account, completed R2 subscription checkout
(the confirmation displayed $0 due today), and created the empty bucket
`syriacplatform-sandbox`. Dashboard screenshot confirms Standard storage,
Public Access Disabled, Bucket Size 0 B and Class A/B operations 0 at that
view. Creation screen had Automatic location with Eastern Europe selected
by Cloudflare; no jurisdiction override. The author performed these steps,
not the coding agent. No credentials, billing details, account ID, or
signed URL stored here. No DNS/custom domain or content upload performed.
Approval of the next harmless synthetic probe upload is requested
separately. Actual HTTP transport/authorization/real package upload and
phone testing remain unverified. Keep private access disabled for public
users; use scoped test-only credentials and short-lived signed GET later.
No code, versions, merge or original content changes.


## 2026-12-20 — MO.6.3B private R2 synthetic probe acceptance

After explicit author approval, the author manually uploaded only the harmless
30-byte ASCII fixture `r2-probe.txt` to the private Standard sandbox bucket.
Its local SHA-256 was
`8c82011264c6bb4dcc5fc46416893e3600edc9fc7b89ce089b473781055269b0`.
An unsigned request to the S3 API returned HTTP 400, XML InvalidArgument /
Authorization. This is an explicit refusal, not a successful download.
The author created a user API token after being instructed to choose object
read-only, sandbox-only scope and a short TTL; the exact saved token
settings were not independently inspected. No credentials, account ID or
signed URL are recorded in GitHub.

The repo-only, read-only `tools/Test-R2SandboxProbe.ps1` at checkpoint
`1ba6e5d` uses local masked credential prompts, an AWS published SigV4
test vector, a fixed sandbox object path, region auto, a 60-second signed
GET, bounded length/SHA-256 verification and no redirects. No dependencies
on AWS CLI or Python; no writes or object deletion. The agent independently
checked the example signature and fixture hash, not the Windows script
execution. The author's Surface Pro run reported:

- R2 TAMPERED GRANT REJECTED: HTTP 403
- R2 EXPIRED GRANT REJECTED: HTTP 403 (reused the same URL after 65 seconds)
- R2 PRIVATE PROBE OK; author confirmed 30 bytes and identical content.

The final OK marker in this script is reachable only after the local
signature-vector test, unsigned rejection, authorized HTTP 200 exact
length/hash check, tampered-signature rejection and expired grant rejection
all succeeded. The full earlier output lines were not separately supplied.
Accept MO.6.3B within the private synthetic-object host test scope.
The fixture is not liturgical content. A presigned URL is a temporary
bearer grant for the object, not proof of an end user's purchase or a
device-bound credential. Production authorization, online ownership
revalidation, offline rights, store integration, real-package HTTP
installation and Android/iOS device tests remain separate gates. The
test-only signer is not production app code. Keep public access disabled;
retire the temporary read credential when no longer required.

Next: propose OccN=370 for a controlled local candidate (previously measured
~56.6 MB archive; actual new candidate size/hash must be measured again).
Generate and validate it without changing source data, record exact
contentVersion, archive digest/bytes and object key, then obtain explicit
author approval of that exact private upload. Test authenticated download
and exact hash/length through the existing signed catalog/archive installer
and independently reopen on the host, then test the app on Android before
advancing. No actual content upload, DNS modification, production release,
purchase, branch merge, version increment or original data change in this
checkpoint. See ContentDistribution-MO6.md.


## 2026-12-20 — MO.6.3C author-approved local candidate preparation (pending host test)

Author chose OccN=370 for the next private real-content sandbox test.
Added an explicit author-only `tools/Prepare-R2SandboxCandidate.ps1 -OccasionId 370`
workflow. Reuse the present media-aware builder and traceability finalization
with the latest already exported Occasion/shared-media CSVs and configured media
library. Use a unique run under the Git-ignored
`buildtools/build/sandbox-candidates/<run-id>/package`; refuse reuse, keep
existing generated previews and original exports/media untouched. No APK
build/install and no version change. Do not run Gradle clean on the retained
candidate before the later tests. A failure leaves newly generated candidate
files for inspection; never upload partial/unverified results.

The explicit single-candidate Android host mode reuses the MO.6.3A bounded
UTF-8 ZIP32 writer, transient ECDSA sandbox signature, exact catalog target,
archive stager, guarded install, isolated registry, fresh reopen and declared
media checks. The existing two-package test continues to use the same
verification helper and retain its two-package isolation checks. Once the
single-candidate test passes, retain a new copy of the verified ZIP under
`validated/` with a digest-addressed filename
`occasion-<OccN>-<archiveSha256 without sha256 prefix>.zip`, and an unsigned
`candidate-catalog.json` in that directory. Recheck length/SHA-256 after copy
and independently with PowerShell. Temporary transfer/install trees are
test-owned; the generated source and retained ZIP/catalog are not cleaned.
The catalog is local sandbox metadata, not durable publisher trust or rights.
FREE is for this test only; no pricing decision. Production media-selection
policy (remove melody-only recordings, keep needed notation and liturgical
recordings) remains unchanged and pending its own gate.

Expected host marker: R2 LOCAL CANDIDATE VERIFIED / RETAINED / NOT UPLOADED.
Expected wrapper marker: R2 CANDIDATE READY FOR AUTHOR REVIEW - NOT UPLOADED.
Record the actual new revision, digest, byte counts, exact object key and
candidate path from the author's test before asking explicit approval of
that exact private R2 upload. No live R2 request, credentials, actual
publication, DNS, purchase, merge, device test or original-data changes in
this preparation checkpoint. Agent reviewed current code but cannot run
the author's Windows/Android/Gradle build or real export here; actual
compilation/host verification remains pending.


### MO.6.3C first Windows run — build passed, host compile correction pending retest

Author reported at `ac5f558`: the isolated media-aware OccN=370 source
built successfully in 21s (2 tasks: 1 executed, 1 up-to-date), 39 media
assets, 1 prayer and 14 liturgical items. The subsequent Android host
compile failed at RemoteRealOccasionArchiveTest.kt:120 because
`Files.writeString` was unavailable on the Android compile API surface.
No candidate validation marker or upload occurred. Correct only catalog
retention to use explicit UTF-8 bytes (`encodeToByteArray`) with
`Files.write(..., CREATE_NEW, WRITE)`. Add an explicit
`-ResumeRunId` option to the author wrapper for a previously generated
package with no validated directory, skipping its build and rerunning
the same host verifier and independent PowerShell digest/length check.
Preserve the successful source build and all existing files. The fix is
reviewed but not yet compiled/tested on the author's machine. No upload,
version, DNS, original data or UI changes.


### MO.6.3C local OccN=370 candidate verified and retained (upload approval pending)

Author resumed run `d61ace7efd7b4e1381b0a4740e7d97a2` at code checkpoint
`0872613`. Android host test compiled and reported BUILD SUCCESSFUL in
23s, 33 actionable tasks (3 executed, 30 up-to-date), configuration cache
reused. A nonfatal warning about redundant Json format instance creation
does not invalidate the test. Previous separate build reported one prayer,
14 liturgical items and 39 media assets.

Exact retained candidate:
- OccN: 370; package ID: org.syriacplatform.preview.occasion370
- contentVersion: sha256:f1e56b2c4e44db35e9f2f17d45cd0e99e7ddf14363680ef44fd9b1f5e1a0f4e5
- archiveSha256: sha256:3f09fe512cdc901640dcca666cd93df301630bf4409daadd20cea8e7145fd9d3
- Files: 56; media files and reopened declared media: 39
- Archive bytes: 56616790; expanded bytes: 61028863
- Exact object key (bucket root):
  `occasion-370-3f09fe512cdc901640dcca666cd93df301630bf4409daadd20cea8e7145fd9d3.zip`
- Retained relative directory:
  `buildtools/build/sandbox-candidates/d61ace7efd7b4e1381b0a4740e7d97a2/validated/`
  (ZIP above and local unsigned candidate-catalog.json).

REMOTE REAL ARCHIVE VERIFIED, REMOTE REAL REOPEN OK,
R2 LOCAL CANDIDATE VERIFIED / RETAINED / NOT UPLOADED, independent
PowerShell SHA-256 matched the archive exactly, and R2 CANDIDATE READY
FOR AUTHOR REVIEW - NOT UPLOADED. Accept local candidate preparation in
the reported host test scope. The contentVersion differs from the earlier
370 fixture; the new object must not be substituted by the earlier ZIP.
Keep this precise verified file, do not rebuild it or run Gradle clean
before the next step. Author approval of the exact private upload is
still required; only the ZIP is proposed for manual upload to the private
syriacplatform-sandbox bucket root. Do not upload unsigned candidate metadata,
expose the bucket, change DNS, release publicly, or upload credentials.
After the author confirms the upload, verify the authenticated HTTP byte
stream against these anchored metadata and existing installer, reopen
and test the phone separately. No claim of actual R2 candidate transfer,
device installation, purchase entitlements, or production release yet.
This checkpoint is documentation only.


### MO.6.3C private candidate uploaded by author; real HTTP/host verification pending

Author confirmed manual upload of the previously verified OccN=370 ZIP.
Their dashboard screenshot showed an object beginning occasion-370-3f09fe512c
at bucket root, 56.62 MB, Standard class, Public Access Disabled, and the
separate 30-byte probe. The screenshot truncates the full key; the exact
object identity and length/hash still require authenticated retrieval.
No unsigned catalog or production content publication is shown. No DNS
change, new payment, bucket permission change or credential disclosure.

Added an author-only read-only workflow `tools/Test-R2SandboxOccasion370.ps1`.
The Git-tracked `tools/R2SandboxOccasion370.json` contains only the exact
approved local candidate metadata already recorded above, not content or
credentials. Both author scripts share the same previously tested SigV4
functions and public example self-test through `tools/R2SandboxSigV4.ps1`.
The real fixture script checks the local catalog against the approved anchor,
rejects unsigned requests, prompts for sandbox read credentials locally, and
uses a 300-second single-object GET on the HTTPS S3 API endpoint. No
redirects, no raw exception or signed URL output. Receive into a new
Git-ignored `buildtools/build/sandbox-downloads/<run-id>/downloaded.zip.part`
with bounded exact length (including a trailing-byte check) and SHA-256
verification. Move to downloaded.zip only on exact match. Source ZIP and
retained candidate metadata remain unchanged; partial files are retained
locally for inspection and never passed to the installer.

The explicit `sandboxDownloadedRunId` host test consumes that downloaded
ZIP, not the original ZIP, rechecks anchor and unsigned local catalog,
signs a transient SANDBOX catalog, runs the existing exact archive stager,
guarded install and fresh registry/reopen checks (39 declared media).
The original source manifest is only used for a post-install comparison.
The PowerShell transport and host install are separate stages by design;
only a non-secret local run ID enters Gradle. No S3 credentials or signed
URL enter the app, Gradle, GitHub or logs. This is not mobile HTTP integration,
persistent production trust, store entitlement or proof of offline rights.
Only test-owned temporary installation roots are reclaimed; the downloaded
file is retained. Actual Windows PowerShell/Android compile and live R2
transfer/host installation tests are pending the author run. No APK build,
phone test, real purchase, version increment, merge or source modification.


### MO.6.3C real private R2 download and isolated host installation accepted

Author reported successful Windows execution of the workflow at `fb13318`.
RemoteRealOccasionArchiveTest.installDownloadedPrivateR2Candidate printed:
- REMOTE REAL ARCHIVE VERIFIED: OccN=370; files=56; mediaFiles=39;
  expandedBytes=61028863; archiveBytes=56616790.
- REMOTE REAL REOPEN OK: OccN=370; declaredMedia=39.
- R2 DOWNLOADED ARCHIVE / SIGNED TARGET / INSTALL / REOPEN OK:
  OccN=370; bytes=56616790.
- BUILD SUCCESSFUL in 20s; 33 actionable tasks (3 executed, 30 up-to-date);
  configuration cache stored.
- R2 REAL DOWNLOAD AND HOST INSTALL TEST COMPLETE.

The author masked the digest/revision text when reporting output; the
previously recorded exact anchor remains authoritative. In this wrapper
the final completion marker is reached only after unsigned refusal,
authorized HTTP 200, exact size and SHA-256 of the downloaded file, and
successful host Gradle verification. The supplied excerpt did not
separately show the HTTP status lines; success of those gates follows
from the code and final marker. The host test checks the same anchored
metadata independently, uses the downloaded ZIP as its sole installation
archive, validates via the signed SANDBOX target and existing stager and
installer, and reopens the independent installed root. Accept this first
real R2 candidate transport/integrity/host installation scope. This is
not a real-device download, mobile transport integration, actual purchase,
cross-device rights, or production release. No source data, credentials,
versions, public access, DNS or merge changed in this documentation checkpoint.

Next proposed MO.6.3D: an explicit debug-only Android real-device download
test of the same anchored sandbox candidate. Design a bounded HTTPS byte
source with redirects refused, cancellation and error handling, pass
bytes directly to existing stager/guarded installer. Use an author-generated
short-lived one-object grant via an isolated test handoff, never embed the
R2 S3 access/secret keys in app/build/config, never log or persist the
signed query in source, production configuration or catalog. Select
the exact SANDBOX test target, keep existing installed-library state and
approved visuals intact; isolate test storage or otherwise obtain explicit
author approval before affecting existing records. Verify online direct
download, reopen after restart, text/notation/audio offline, failed
download leaves prior state intact, and manual update policy. No real
paid rights or production grant service implied. Review the test handoff
and scope with the author before implementing device work; MO.6.4 remains
separate.


### MO.6.3D author-approved isolated Android device sandbox (implementation pending tests)

Author approved the next Android device scope. Add explicit debug-only
`remoteSandboxDevicePreview=true`, separate application ID
`org.syriacplatform.r2sandbox`, distinct launcher label and no-backup,
HTTPS-only manifest overlay with INTERNET permission; normal app ID,
version, approved visuals and bundled/durable preview branches unchanged.
Reuse the existing library model/reader, search, favorites and media
resolver, with an injected restoration path for the separate debug launcher.
The sandbox is an independent app/private storage and registry; no APK
install, clear-data, uninstall or replacement of regular app records.

The build stages only the already approved anchor and local catalog
metadata, a fresh ephemeral P-256 SANDBOX signature and public pin
(no content ZIP, R2 secrets or long-lived private key). The debug task
uses the v1 signing frame, and the Android sandbox facade authenticates
using the shared verifier, confirms the exact anchor and passes an exact
free sandbox target to the existing guarded installer and bounded stager.
The new Android HTTPS adapter restricts to the S3 HTTPS host and exact
digest-named object, refuses redirects, requires successful HTTP and
matching declared length when supplied, disables caching, requests
identity encoding and uses bounded connect/read and transfer deadlines.
The existing stager handles byte/hash/ZIP/CRC/expanded-size validation
and coroutine checks. No raw bearer errors logged. Test-only source
adapter is not a production grant service or proof of paid rights.

`tools/Prepare-R2SandboxDevice370.ps1` runs the host remote contract
suite including the exact HTTPS grant rejection test, builds the opt-in
debug APK and verifies its separate application ID with aapt2 and that
the required catalog assets and no bundled Occasion package are present
before installing. `tools/Send-R2SandboxDeviceGrant.ps1` prompts for R2
read credentials locally, generates a 300-second object grant using the
tested SigV4 helper, and sends only the URL through adb stdin (not a
command argument) to a new, non-overwriting test-owned no-backup pending
file. The debug launcher consumes and deletes that exact file before
network use. Force-stop applies to the sandbox only. No secrets in the
APK, no URL in Git/Gradle/catalog/ordinary app. A handoff failure may
leave a short-lived pending file; launch the test app to consume it,
never reset ordinary app data. This controlled temporary private handoff
is not a production authorization method.

First device run with `-TamperSignature`: expect install refused and
registry preserved (empty). Then send a genuine grant to the same test
app without rebuild, expect direct HTTPS/verified install and restored
39 media. Force-stop/reopen the separate app without grant/offline, test
reading/notation/audio; a later grant must not replace an existing
record automatically. No real update artifact, revocation, purchase or
cross-device rights tested in this step. All implementation, build,
host and device results remain pending actual author tests; agent did
not run Windows or Android compilation. No R2 write, DNS, version,
production release, source data or branch merge change.


### MO.6.3D first APK build succeeded; bundled-content gate correctly refused install

At `7001769` author reported Android APK BUILD SUCCESSFUL in 26s,
59 tasks (20 executed, 39 up-to-date), configuration cache stored.
The prepare wrapper then refused installation because the APK contained
`assets/composeResources/org.syriacplatform.resources/files/manifest.json`
(848 bytes), confirmed by a read-only ZIP inventory. The previous output
directory was shared with ordinary preview builds; the finding is
consistent with a stale generated Compose resource. The actual origin
of the residual bytes is not independently established. Do not weaken
the gate, install this APK, clear ordinary app data or run Gradle clean.

Correction: for the explicit device sandbox build only, configure the
shared and androidApp build directories early in the root project as
`platform/build/r2-device-sandbox/shared` and
`platform/build/r2-device-sandbox/androidApp` respectively. Leave all
ordinary build outputs and buildtools candidate intact; use no build
cache for this sandbox assemble invocation to avoid reusing suspect
cached outputs. Update wrapper to read the separate APK path; preserve
identity and catalog asset checks and additionally reject packaged
Compose content/media paths, reporting matching entry names if detected.
No local files deleted, no APK installed, no R2 access or original
content change. Actual corrected Windows build/APK inventory and device
tests pending.

## 2026-12-20 — MO.6.4A decisions accepted; MO.6.4B.1 shared contract submitted

The author approved the sustainability and commerce design recommendations.
See [CommerceEntitlements-MO64.md](CommerceEntitlements-MO64.md) for the
accepted decisions, trust boundaries, residual offline/copy risks and staged
implementation. Keep the Occasion app free, each rite independently free or
non-consumable; restore valid purchases within the purchasing store and allow
legitimate multi-device usage without an arbitrary device limit. No initial
SyriacPlatform account, no automatic cross-store transfer, indefinite offline
use of valid installed non-consumables with verification on connectivity,
manual content updates. A confirmed authoritative denial suspends access
without deleting files/settings; uncertain evidence preserves last decision.
Shhimo annual subscription remains a separate intended model. An optional
annual Occasion library pass is a future candidate only; if pursued, preserve
independent purchased rights. No prices or subscription products approved.

B.1 adds internal shared `OccasionCommerceContract.kt` and six common tests
`OccasionCommerceContractTest` to the existing remote catalog host test group.
The pure model maps exact store/product identity and per-installation scope,
requires matching license evidence for a confirmed positive decision, rejects
scope mismatch and stale/conflicting authoritative sequence, and never
licenses a new download. License evidence is a placeholder, not cryptographic
verification; protected keys, signed verification, persistent rollback
resistance, native adapters and backend are later gates. No runtime wiring,
visual or version changes, R2/Worker/D1 deployment, DNS modification, real
purchase, release, original database modification or branch merge. Windows
compilation and author host tests are pending. Keep the existing sandbox
disabled. Next gate: host test acceptance, then MO.6.4B.2 trust protocol.

## 2026-12-20 — MO.6.4B.1 author host acceptance; MO.6.4B.2(a) signed decision gate submitted

Author supplied all six `OccasionCommerceContractTest` success markers at
`969a306`: stable store/revision mapping; owned/offline/revision
independence; free/withdrawn/unsupported subscription; cross-store/app/
channel/device refusal; no offline/pending/unverified ownership; and
revocation/rollback/verified restore. The same run supplied successful
archive stager, remote catalog, exact HTTPS grant, installer/management,
Worker grant and Worker transport regression markers. BUILD SUCCESSFUL in
2m 49s; 33 tasks, 14 executed and 19 up-to-date. Accept B.1 within the
reported shared/Android host model scope, not device or purchase acceptance.

B.2(a) implements the isolated authoritative signed-decision protocol:
`AuthenticatedOccasionEntitlement.kt`, a dedicated entitlement verifier
interface and Android JCA adapter reusing the existing P-256 verifier
primitive with independently configured authority pins. The canonical
bounded v1 payload includes exact app/store/channel/product/logical right,
installation key fingerprint, sequence, confirmed verdict and request
nonce. Both positive and negative decisions are signed; a distinct signing
domain rejects catalog signatures. Verify exact bytes before parsing, then
reject noncanonical scope, sequence, verdict, or nonce. A one-request
in-memory gate compares against the outstanding random challenge, consumes
every attempt, rejects older/conflicting decisions relative to the supplied
previous authenticated record, and allows equal verdict at equal sequence
with a new request nonce. Signature evidence alone never grants reading,
download, installation or ownership; no B.1 license evidence is issued.
Six new Android host tests use actual ephemeral ECDSA keys and independent
wire/signing fixtures. See CommerceEntitlements-MO64.md for exact protocol
and limits. Build and author tests pending for B.2(a). B.2(b) will address
protected key proof, trusted initialization, persistent atomic decision
ordering and corrupted/restored state before any paid runtime wiring.
No versions, UI, original data, store products, remote deployment, DNS,
release or branch merge changed. Keep sandbox disabled.

## 2026-12-20 — MO.6.4B.2(a) host acceptance; B.2(b.1) installation proof submitted

Author reported all six `AuthenticatedOccasionEntitlementTest` markers
at `ae44cff`: tamper/pin/domain/curve refusal; exact wire/authentic/no
read authorization; denial/sequence/fresh restore; fresh nonce/replay/
cancellation; malformed/noncanonical/bounds refusal; all scope boundaries
refused. All reported existing signed catalog, B.1 commerce, archive,
remote catalog, HTTPS grant, installer/management, Worker grant and
transport regression markers passed. BUILD SUCCESSFUL in 1m 49s;
33 tasks, 7 executed and 26 up-to-date. Accept B.2(a) host scope only.

B.2(b.1) adds isolated shared local proof-of-possession contract,
canonical P-256 SPKI SHA-256 fingerprint, fresh local challenge bound to
the exact authenticated positive authority statement, and real JCA
verification. AndroidKeyStore adapter uses explicit create-new versus
open-existing, per-channel app-scoped alias, non-exportable EC signing
key and no import, deletion, software fallback or automatic replacement.
Host fixtures exercise the mathematical proof using ephemeral JCA keys,
not the physical AndroidKeyStore. No actual key creation on a device in
this checkpoint. A signature or proof alone still cannot grant B.1
license evidence, reading or paid download; the persistent authoritative
record and protected ordering must be addressed next (B.2(b.2)).
A separate real-device test must check key behavior before runtime use.
Six `OccasionInstallationProofTest` cases are included in the opt-in
remote contract host group; Windows build and host results pending.
Independent scratch Python/OpenSSL check of the canonical SPKI prefix,
ECDSA signature and changed-challenge rejection passed; not a Kotlin or
Android build. See CommerceEntitlements-MO64.md for trust boundaries.
No UI, version, store, Cloudflare/author database, DNS, release, device
data or branch merge changes. Keep sandbox disabled.

## 2026-12-20 — MO.6.4B.2(b.1) host acceptance; B.2(b.2) durable coordinator submitted

Author supplied all six `OccasionInstallationProofTest` success markers at
`ff64da4`: canonical fingerprint/real signature/no read authorization;
key encoding/curve/signature bounds refused; lost key/signer failure/denial/
scope refused; exact authority statement/sequence/nonce; copied license/
public key/wrong private key refused; and fresh challenge/replay/mutated
input refused. Reported archive, remote catalog, HTTPS grant, installer/
management, Worker grant and transport regression markers passed. BUILD
SUCCESSFUL in 1m 13s, 33 tasks (7 executed, 26 up-to-date). Accept B.2(b.1)
Android host cryptographic proof only; no physical AndroidKeyStore exercise.

B.2(b.2) adds isolated `OccasionEntitlementCoordinator`, bounded canonical
stored envelope, two independently atomic slots (signed anchor first,
signed record second), exact read-back, and Android AtomicFile adapter in
noBackupFilesDir with scope-derived paths. Re-authenticate both, remember
highest authentic sequence/contradictions, and require byte-exact agreement
and fresh local key proof before projecting B.1 read evidence for already
validated installed content. Signed denials persist as tombstones. Fresh
online response bound to coordinator-generated nonce is needed for initial
rights or repair; uncertain responses do not change healthy state. No
automatic enrollment, key replacement, files/content deletion or acquisition.
Loss, stale or corrupt one-slot state and partial publication fail closed;
a fresh authoritative same verdict/sequence or newer may repair. A failed
first write that changes no durable state blocks the running owner but
cannot guarantee a persisted denial after total process loss. Coordinated
rollback of both private slots and restart is not detected by a static
Keystore key alone. Keep these limitations explicit; neither this adapter
nor proof is a hardware monotonic counter or absolute DRM. Review physical
key, backup and storage behavior and independent rollback safeguard before
paid runtime integration. See CommerceEntitlements-MO64.md.
Eight `OccasionEntitlementCoordinatorTest` cases in opt-in host group;
actual Kotlin/Gradle build pending author execution. No phone/storage
operation, prices, actual store products, Cloudflare, DNS, UI, version,
publication, original source data or merge changed. Keep sandbox disabled.

## 2026-12-20 — MO.6.4B.2(b.2) host acceptance; B.2(b.3) isolated device diagnostic

Author reported all eight `OccasionEntitlementCoordinatorTest` markers
at `77d42f53`, including uncertainty/last good, key loss/copy, missing or
corrupt slot, live whole-pair rollback, I/O/read-back failure, disk reopen,
interrupted publication, denial tombstone and verified restoration.
Reported installation-proof, archive, remote catalog, HTTPS grant,
installer/management and Worker transport regressions passed.
BUILD SUCCESSFUL in 49s (33 tasks: 7 executed, 26 up-to-date).
Accept B.2(b.2) host scope, not physical device or paid runtime.

B.2(b.3) submits opt-in isolated Android diagnostic APK
`org.syriacplatform.entitlementsandbox`, built separately from both real
apps and the R2 sandbox. No INTERNET/BILLING permissions, no author
package assets, backup disabled. No external authority, store or R2.
Synthetic, run-specific scopes use the actual AndroidKeyStore adapter,
AtomicFile adapter and shared coordinator with a temporary on-device
software authority (only public pin retained). Initial phase checks
nonexportable key opening, duplicate enrollment refusal, signed ownership
and revision independence, wrong/missing key refusal (injected opener),
denial and stale reply refusal, an injected record-write failure after
actual anchor publication, and actual fixture slot corruption/repair.
Second phase force-stops only the diagnostics app and verifies a new
process, the same existing key, coherent owned/denied, interrupted-pair
refusal and repaired owned records without any private authority key
or network. No old fixture or existing app files removed.
Device build and both phases pending author execution.
This is not a hardware monotonic counter, actual key deletion/migration,
device-wide backup transfer, hostile whole-pair rollback after process
death, or real store/paid-content runtime validation. No version changes
to existing apps, real purchase, Cloudflare changes, DNS, content
publication, author data or merge. Keep R2 sandbox disabled.

## 2026-12-20 — MO.6.4B.2(b.3) device acceptance; B.2(b.4a) independent ordering contract

At `3b36329` the author reported actual Android build success (3m 35s,
58/58 tasks executed), exact debug APK identity, no network/billing or
bundled content, install success, and both Initialize and Reopen PASS
for the same synthetic run. Actual AndroidKeyStore opening and nonexportable
key check, duplicate creation refusal, actual AtomicFile slots, revision/
wrong-or-missing-opener refusal, signed denial/stale refusal, injected
record-write interruption after real anchor publication, slot corruption
and fresh restoration all passed. Reopen was a cold launch of a different
process with the same existing key; owned, durable denial, interrupted
pair refusal and repaired right were verified without network or
persisted private authority. Build warnings were nonfatal (including
manifest removal rules with no other permission declaration).
Accept the isolated device scope, not actual purchase, full device
transfer, key deletion, hostile storage rollback or paid runtime.

B.2(b.4a) adds the explicit Independent ordering mode to the shared
coordinator, with a trusted platform fence port and scoped sequence/verdict
floor, not read authorization. The previously accepted diagnostic selects
LegacyDiagnosticOnly explicitly; no real runtime may select that mode.
Independent mode reads the protected floor before the two signed slots;
requires exact agreement of all three and fresh local private-key proof.
Publish and confirm the independent floor before either file, only after
fresh authenticated authority and (for ownership) actual key proof.
Same verdict/sequence rechecks do not republish the floor. Missing, wrong
scope, conflicting, unreadable or mismatched floor blocks offline access;
signed fresh recovery respects every known floor. An independent floor
alone cannot authorize. Six new host tests in the existing opt-in group
simulate rollback of both files after reopen, failure before first file
write, absent/wrong/unreadable fence, publish/read-back failure, conflict
and idempotence, and proof/record requirements. No real platform fence
implementation yet; independent memory fixture is NOT device security.
If the entire independent store is also restored, or the first attempted
durable publication never succeeded, this cannot guarantee offline denial
after process loss. Next: select platform protection/retention strategy,
then isolated actual device validation; no key deletion or new purchase
system, authority, external services, Cloudflare, versions, content, DNS,
UI or merge changes. R2 sandbox remains disabled. Author host tests pending.

## 2026-12-21 — MO.6.4B.2(b.4a) host acceptance; B.2(b.4b) Android independent checkpoint diagnostic

At `9ead9e5` author reported BUILD SUCCESSFUL in 4m 42s (33 tasks,
23 executed, 10 up-to-date). All six independent-fence and eight prior
durable coordinator markers, installation proof, archives, catalog,
HTTPS/Worker grant and transport and installer/management regressions
reported passed. Accept shared independent ordering host contract only.

B.2(b.4b) adds `AndroidSandboxOccasionDecisionFence` only to the existing
opt-in device diagnostic source set, never regular APKs. Distinct
sandbox-only scope-derived SHA-256 alias namespace; positive canonical
sequence and owned/denied verdict suffix. Real OS-managed HMAC-SHA256
nonexportable marker keys; verify usable key and fresh MAC, enumerate
canonical scoped markers to find greatest sequence and verdict set.
Exact same decision makes no new marker. No replacement or deletion,
eight markers maximum per synthetic scope, no production retention
or capacity promise. Create only after authentic fresh decision and
positive key proof where applicable, confirm by reopening and reading
the actual Keystore. Markers alone grant no ownership. Existing
LegacyDiagnosticOnly cases remain as previously accepted; four new
synthetic scopes use Independent mode. Initialize rehearses both-file
rollback, first-file failure after checkpoint, missing checkpoint and
fresh restoration, separate denied scope, no rotation and missing
installation key refusal. Reopen checks unchanged genuine higher
checkpoint rejects both old signed files and interrupted first write;
restored ownership and denial remain independent and verified offline.
Eight new marker keys expected per successful run, retained within only
this diagnostic app UID. No key deletion, no authority secret persisted,
no content/receipt/network/backend/production purchase, versions, DNS,
Cloudflare or existing-app modification. Keep R2 sandbox disabled.
Actual Android build/test pending. The fence resists rollback of app
files while the independent store survives; no hardware monotonic
counter, hostile OS or full device rollback guarantee. Production
retention/cleanup and recovery must be decided before paid runtime;
do not silently promote the diagnostic implementation.

## 2026-12-21 — MO.6.4B.2(b.4b) real-device acceptance; proposed B.2(b.4c) retention gate

At `c1867d3` author supplied BUILD SUCCESSFUL in 2m 8s (58 tasks:
24 executed, 34 up-to-date), exact isolated APK ID/debug/no network/no
billing/no content check, successful install, and both Initialize and
Reopen PASS for the same synthetic run. All five new real-fence
Initialize markers and four Reopen markers passed. A different cold
process with the same existing installation key refused both old signed
files after denied sequence 2 and after injected first-file failure
despite the coherent old pair; verified restored ownership and isolated
denial offline. Legacy diagnostics also passed. Accept actual Android
file-only rollback protection with surviving OS-managed checkpoint;
not hardware rollback resistance, full device backup, destructive key
loss, real purchase or paid runtime.

Next proposed gate B.2(b.4c), subject to explicit author approval:
bounded checkpoint retention with creation and durable verification
before retiring only strictly older markers for the same exact
synthetic scope. Preserve all current highest markers, including any
conflict, and installation key. Prefer one latest decision marker in
steady state; create new before cleanup; never prune on offline reads,
unknown/unreadable state, stale or unauthenticated replies or failed
durable write. Recheck exact highest/slot state and verify after each
retirement; if optional cleanup fails, stop retrying destructive
operations, preserve the new frontier and retry only on a later fresh
verified reconciliation. A missing fence/installation key requires
trusted online recovery, not repurchase or silent key substitution.
Device capacity exhaustion/first publication failure remains an
explicit limitation, not a guarantee of revocation after complete
process loss. Test only new fixture-scoped diagnostic markers if
approved; retain all prior run markers and the actual installation
key; no existing file/key removal or production/store/cloud changes
approved by this documentation update. No implementation of cleanup
yet. R2 sandbox remains disabled.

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
