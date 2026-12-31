# M'ad'dono — real-app internal Integrity checkpoint (MO.6.13t, 2026-12-29)

The prior v1/v2 internal track, upload certificate, private staged assets and
temporary IAM cleanup remain accepted as previously recorded. No repeat of the
standalone diagnostic is required. The actual app is `platform/androidApp`
(`org.syriacplatform`); its release-only candidate metadata now reserves
versionCode 3, versionName 1.0-internal. Debug metadata and the unconditional
release packaging hold are unchanged.

## Implemented in source

- `ProductionInternalIntegrityClient` in the actual app's release sources:
  explicitly initiated, prepares the existing native SDK before obtaining a
  server challenge, calculates a domain-separated SHA-256 request hash, sends
  the opaque Standard token via HTTPS and handles only bounded observations.
  No file transport, external private key, raw logging, new app/module or
  persistence.
- The native adapter in the guarded production compile source set uses project
  879756913301, version 3, and the previously observed **local** PQC signer on
  the enrolled phone as a local-only restriction. This is not the eventual
  production verdict certificate-set policy.
- The server handler factory exposes only two prospective POST paths:
  /internal-integrity/challenge and /internal-integrity/verify.
  Its configuration accepts a digest of a privately issued 256-bit tester
  capability, with at most 15 minutes authorization and a single challenge
  valid for at most two minutes. One attempt is consumed before provider
  access. Only sanitized status, stage and numeric HTTP status (when known)
  leave on provider failure. Positive observations contain only the observed
  signing digests and explicit false admission/commerce fields, and require
  matching request, freshness, reviewed package/version, genuine response,
  Play recognition, license and device integrity. The known Play certificate
  inventory is only an observation filter, not a production exact-set pin.
- The existing admission transport reuses the same bounded Google decoder and
  rejects test overrides. Production authorization is otherwise unchanged.

## Hold / next integration

No listener, actual endpoint, IAM grant, credentials, deployment, production
configuration pin, launcher invocation, real reader binding, or released app
was created by this checkpoint. The real release launcher still fails closed.
The source-only handler is single-process, not durable across restarts or
replicas; it must not be deployed as is to a multi-instance public service.
Before wiring the launcher, review a narrowly authenticated HTTPS ingress
with durable one-use checks, bounded request/time/traffic limits and scoped
server-owned Google access. Do not expose the existing private staged host,
and do not embed or persist the tester capability. The first real-app internal
candidate needs the exact version, runtime/manifest/exclusion and signing
reviews, a separately approved internal build path, and the accepted reader UI
composition. No publication, download, purchase, or real entitlement before
the relevant independent gates have been accepted.

Acceptance in this checkpoint is source-level only: synthetic Node tests cover
the request frame, one-use transport, stage classification, invalid inputs,
genuine verdict requirements and existing admission regression. Actual
Android compilation, network and Play response remain unverified.

## MO.6.13u — accepted real-app compile; isolated direct verification transport

On 2026-12-29 the operator reported the Windows compile on
`8710739ffe2140d2b90ebcb114c0818f480a9a6e` successful in 1m13s
(21 actionable tasks, 4 executed, 17 up-to-date). The sole reported warning
was the deprecated Android asset source directory API, not a compilation
failure. The original result is accepted; no v1/v2 reinstall or proof-file
diagnostic is needed. The prior temporary IAM binding was removed, and
the custom role definition retained. Earlier Google HTTP 400 does not
establish an Integrity verdict.

The next source increment replaces the proof-file and human-impersonation
route, not the app's identity:

- The actual release activity selects its verification-only screen under
  the existing exact non-packaging compile flag. All ordinary release
  builds select the held screen instead. The one-time entry is in memory,
  with an explicit user action, no startup request and no commerce.
- A separate verification-only HTTP adapter is prepared for a prospective
  dedicated Cloud Run service named `syriac-occasion-integrity-internal`
  (project 879756913301, europe-west1). It does not mount or import the
  private production commerce host, databases, storage, or billing.
  The scoped metadata token adapter verifies the runtime project and
  attached read account before requesting the Play Integrity OAuth scope.
  No new IAM binding, service-account key or human impersonation is needed
  by the source design. Actual scoped token issuance is not verified live.
- A short operator lease authorizes one explicit random tester capability
  per process, valid for at most 15 minutes; a challenge lasts at most two
  minutes and only one provider call is allowed. A restarted or replacement
  process cannot accept any prior tester capability or challenge. Operator
  issuance on a new process creates a fresh session. This is not a durable
  operator issuance counter or a production admission mechanism.
  Bounded HTTP routes reject anonymous requests, wrong methods, paths and
  inputs; only sanitized failure stages/HTTP status or the limited verdict
  observation are returned. No persistence or raw request logging.
- An adapter for the existing reader host can accept a future reviewed
  production owner with checkout off. No caller, enrollment, production
  configuration, content gate or reader access is enabled.
- Source/API regression tests: 28 passed (compile source contracts, internal
  checker, isolated HTTP ingress including real loopback, synthetic scoped
  metadata and existing admission). These are not live Play results or
  Android compilation of the new launcher. The deprecation correction
  retains the debug sandbox asset path.

Next: compile the new real-app composition in the same guarded mode; then
review exact runtime/manifest/dependencies/content exclusion before permitting
one version-3 internal AAB. Review the dedicated temporary HTTPS deployment
and its cleanup separately, before making any network endpoint available.
Use one explicit phone action and a private short-lived verification code;
no proof files and no other APK/module. On a genuine server result, review
certificate-set policy and the independent existing production gates.
No live endpoint, build packaging, new signing or Play upload was performed
by this increment. Production stays held; no download, entitlement, checkout,
public publication, R2/D1 or IAM change.

## MO.6.13v — real-app verification launcher compile accepted; held V3 build

Operator successfully compiled the new real-app verification launcher from
`4babb14db3cd149c2ba883c26066b145b7c0d490` on Windows on 2026-12-29:
BUILD SUCCESSFUL in 30s, 21 actionable tasks (4 executed, 17 up-to-date).
The cache invalidation after the Gradle source edit was expected; the
previous deprecated source-directory warning was no longer reported.
This is accepted compilation, not a packaged or live server verdict.

This increment permits exactly one additional explicit Gradle mode:
`:androidApp:bundleRelease -PoccasionProductionInternalBundle=true`.
The original compile-only mode still permits only its compile task. The modes
are mutually exclusive, conflict with author/fixture settings, and reject
injected signing for the internal bundle. Normal release APK/AAB, aggregate
release packaging and installation remain held; the four AGP bundle-only
tasks are exempt only for the exact internal bundle request. The same actual
app launcher and native SDK source sets are selected in both guarded modes.
Only the internal manifest overlay adds INTERNET, removes the Billing
permission and disables backup and cleartext; the ordinary source, debug
and Shhimo manifests are unchanged. No purchase or reader owner is invoked.

`tools/occasion-production/Build-HeldRealAppInternalV3.ps1` creates a new
detached sibling Git worktree (the original worktree, V1/V2 files and upload
identity remain untouched). It checks clean tracked sources and absence of
ignored inputs, disables Gradle build/configuration cache for the build and
uses the workstation's existing SDK/JDK. It produces only an unsigned AAB
of the real module, rejects obvious signature/private/content entries and
unexpected modules, reports asset SHA-256, native files, manifest and
metadata, and retains the complete entry inventory with the original
candidate hash. The source and synthetic tests pass (30/30); the new
Windows packaging command and its generated artifacts have not yet run.
A clean-worktree build is deliberately used instead of risking a stale
development resource tree. No password/keystore is touched.

The first inventory is not final approval. Before signing, inspect the
retained exact bytes, binary manifest, resource/asset inventory and
dependencies. Do not rebuild an accepted candidate. Then use the existing
production upload identity for the internal track only. The dedicated HTTPS
verification endpoint remains undeployed; review and provision it only
for the explicit tester action after the candidate is available. No new app,
file-based proof transfer, Play test overrides, production gate change,
server-side admission, publication or real entitlement is authorized.

### V3 first-build manifest merge correction

The operator's first unsigned V3 build at `3af7e307efb37b566ace3b4161605da444aa49ef`
stopped in `:androidApp:processReleaseMainManifest` because the
internal overlay's `allowBackup="false"` conflicted with the unchanged
main manifest's `allowBackup="true"`. Only the internal overlay now has
`tools:replace="android:allowBackup"`, explicitly retaining the
verification-only backup restriction. The ordinary main/debug/held release
manifests and the release packaging hold are not relaxed.

The build tool accepts an explicit numbered attempt; `-Attempt 2` creates
the fresh sibling worktree ending in `-v3-candidate-2`, while preserving
the failed first worktree. No automatic retry, deletion, signing or upload.
The 30 source/synthetic tests pass; Gradle merge and V3 packaging must be
confirmed on Windows.

### V3 successful attempt 2 / retained artifact pinned

The operator reported the corrected build successful at
`7b5fa176763446885bb984cd58efef7c030ff373`. The exact original remains in
the detached sibling `SyriacPlatform-Occasions-v3-candidate-2` (not the
active source worktree):

- AAB: `platform/androidApp/build/outputs/bundle/release/androidApp-release.aab`
- SHA-256: `95e32d00d2316d80cbc488e9c5080d8a74c1d0e197c09a9145ff1e1c3d8932fa`
- bytes: 15,025,022
- unsigned build inventory: `platform/androidApp/build/held-v3-inventory.txt`

Build script baseline checks passed; this result alone does not establish
the exact binary manifest or full asset/dependency inventory. The new
`Review-RetainedRealAppV3.ps1` pins the build source, size and digest and
reviews the original read-only with `HeldRealAppV3Audit.java`: actual
AAPT2 proto manifest and launcher, package/version/SDK, backup/cleartext,
Internet and no Billing permission, full permission/component inventory,
all actual asset/native/raw resource entries with digest, embedded
dependency coordinates, DEX header/digest/class indexes and real launcher
and Standard Integrity SDK definitions. It also prints an aggregate
sorted entry-name/size/digest pin for the subsequent signing comparison.
Components, dependencies and assets still require review. No rewrite or
rebuild. Java source-launch was checked locally and its parsing logic was
rehearsed against the previously accepted V2 artifact (1400 classes),
not the Windows-resident V3. The 30 existing Node checks still pass.
No key access, signing, upload, deployment or commerce authorization.

### V3 full retained binary review accepted for local signing

On 29 December 2026 the operator supplied the complete retained read-only
review output for the pinned 15,025,022-byte AAB at build commit
`7b5fa176763446885bb984cd58efef7c030ff373`. The review was run from
`61b9ee15c94b5c45aaf2fa31926208a33d6c5d09`. It confirmed 240 entries,
38,545,830 expanded bytes, 3 DEX files (25,410 definitions, 2,089 real-app
classes), actual MainActivity and Standard Play Integrity SDK 1.6.0.
The sorted entry-name/size/SHA-256 inventory digest is
`e4c068d2276436c7c2b3d6c9b55bbec7152fc9684dd2adfe6c87abb44128953b`.

The complete reported inventory was reviewed: 17 assets consist of the
shared UI drawables (including Shhimo shared UI artwork), six fonts,
three font-license texts, four generated localized UI string tables and
the parchment README; the four native libraries are the same AndroidX
graphics-path library for the four ABIs. The two raw resources are Billing
SDK metadata. No packaged author library/archive, audio, notation or
development content was reported. The 165 dependency coordinates match
the expected AndroidX, Compose/Kotlin, Media3 and Google library families,
including Billing 9.1.0 projection dependencies, Play Services and
transport dependencies; the presence of libraries alone is not a runtime
network or privacy audit.

Actual binary manifest: package org.syriacplatform, version 3 /
1.0-internal, min 26 / target 36. INTERNET, ACCESS_NETWORK_STATE,
WAKE_LOCK and the app's signature-level nonexported dynamic receiver
permission only. No Billing permission or location permission. Backup and
cleartext are disabled. MainActivity is the single exported launcher;
the only additional exported component is AndroidX ProfileInstallReceiver,
protected by android.permission.DUMP. Billing proxy activities, Google API
and Play Core dialogs, resource/startup providers and DataTransport
services/receiver are nonexported. Billing intent queries are not billing
permission. The internal diagnostic purpose and closed content/commerce
restrictions remain unchanged.

Accepted only for local signing of the exact retained bytes with the
existing registered upload certificate SHA-256
`99ccf96be992f255ba3fe72bc502fd46fcfab198c0c1325ab915bc0d59488acd`.
`Sign-HeldRealAppV3.ps1` rechecks the original, source, existing certificate
and key locally; native password prompts only. It creates a new copy in
the candidate build's `held-signed-v3` directory, not a rebuild or
replacement. The independent `HeldRealAppV3SignedAudit.java` verifies
every one of the 240 payload entries byte-for-byte by SHA-256/size/CRC,
the aggregate pin, exact three signature entries, all JAR entry signature
digests and a single pinned certificate, and verifies the original remains
unchanged. Synthetic signature tests use disposable credentials only.
The actual Windows signing operation, Play distribution, end-to-end
Integrity verdict and backend remain unverified. No public release,
content/commerce enablement, or production admission change.


### V3 Windows signing accepted — 30 December 2026

Operator reported the guarded local signing completed successfully using
source commit `5abe8207a49271203fdfe916585728302a03391b`. The independent
audit verified all 240 original payload entries, exactly three signature
entries and the single pinned upload signer; the original unsigned AAB
remains unchanged. The self-signed upload certificate warning is expected
for this existing upload identity.

- App: `org.syriacplatform`, versionCode 3, versionName `1.0-internal`.
- Upload certificate SHA-256: `99ccf96be992f255ba3fe72bc502fd46fcfab198c0c1325ab915bc0d59488acd`.
- Signed AAB SHA-256: `e15d4b11e919a37633947129bc22b3b8fee814488f412398209f9aab95777746`.
- Signed AAB bytes: 15,048,211.
- Relative path in the retained attempt-2 worktree:
  `platform/androidApp/build/held-signed-v3/Maddono-v3-upload-signed.aab`.

Next operator action: upload only this verified signed AAB to the existing
M'ad'dono internal testing track and update the enrolled device via
Google Play. No new build, signing, key, track, tester group or public
release. Publish only to the existing internal testers; stop on any
blocking error or unexpected package/version. The actual Play upload
and installed V3 identity have not yet been observed. The isolated
HTTPS verification endpoint is not yet deployed: do not attempt a
live Integrity check or enter a tester capability until it is ready.
No production content, payment, entitlement, admission or cloud
configuration has been enabled by this signing.


### V3 internal installed screen and single direct verification deployment

The operator supplied the actual phone screenshot with the real-app
M'ad'dono verification launcher, the unavailable-library status, masked
internal verification-code field and explicit Verify installation button.
This is evidence of the expected V3 UI; it is not yet a server verdict or
independent installed signer verification. Play review displayed only
mapping and native debug-symbol warnings, not blocking upload errors.

Use the existing Cloud Shell clone. No new Android build or new app.

```bash
cd ~/syriac-network-library-src
git fetch origin
git switch --detach origin/feature/occasions-library
bash tools/occasion-production/run-internal-integrity-v3.sh
```

Confirm `START MADDONO INTEGRITY TEST`. One temporary standalone Cloud Run
service at the exact HTTPS origin compiled into V3 is created using the
existing pinned builder and Play read account (no new grants or key files).
The guarded source upload contains exactly the three reviewed server
modules and Dockerfile, no content or commerce secrets. Deploy privately,
verify service account, unique tag/UID, traffic/revision, env and no mounts,
then disable the platform invoker check **only for that newly created service**
so the phone's own random expiring application bearer can reach it. The
existing private production host and its IAM restrictions are checked before
and after; no changes to any existing deployed resource. The new service is
configured for zero minimum, one maximum instance, one concurrent request
and 60-second request timeout; scaling limits are not hard cost guarantees.
Cloud Build/Artifact Registry/Cloud Run costs may apply; build artifacts and
local nonsecret receipts remain after service cleanup.

The operator authorization is a random 256-bit secret in Shell memory only;
only its hash and a 45-minute maximum absolute lease are deployed. The
script verifies the expected anonymous refusal and privately issues one
15-minute tester capability on the actual compiled origin, no Play request.
Paste the capability into the phone's existing verification field (never
share the code in chat), tap Verify installation once and retain only the
sanitized screen result. Press Enter in Cloud Shell afterwards; timeout at
15 minutes also triggers cleanup. The script checks unique label and recorded
UID before deleting only that temporary service and verifies the original
private service's revision remains unchanged. If interrupted after deployment,
the same command with `--close` permits explicit guarded cleanup. No retry
of a provider-consumed challenge; retain the result, including failure stage
if any. A restart may lose the in-memory session safely; no cross-instance
durability claim or production admission. No source change to the Android
app, no new APK/AAB, no Play writes, R2/D1 change, purchases or entitlement.

37 host/source-contract tests pass, including five new deployment checks;
shell syntax checked. Live service deployment, attached metadata token
mint, actual backend request/Google verdict and deletion still await the
operator's Cloud Shell run. The newly created service is temporary, not an
approved production architecture.


### Genuine direct V3 Play Integrity observation accepted — 30 December 2026

Operator's phone screenshot from the actual M'ad'dono internal application
shows `OBSERVED` and all three SHA-256 app-signing certificate digests:

- `67d09e9e0fc712590f19ed7a1da629e68f5af3994d5384b8a4ae85c3c3d76fae`
- `734da7a5684ad2838a228ce02232614f8157c9575aef56000f36dd2afc6a10c6`
- `c18ca002d0ef12c5eecee3271cb9b382664cb71061256b7dd35b790228aabf93`

All three exactly match the previous Play App signing certificate inventory
(PQC, classical, and previous signing certificate respectively). This is
not the upload certificate. The reviewed V3 client displays OBSERVED only
after the dedicated verification host returns the successful, bounded
INTERNAL_INTEGRITY_OBSERVED response. In the reviewed host source this
requires a successful Google Standard token decode, genuine non-test
response, matching package/version (org.syriacplatform, versionCode 3),
challenge-bound request hash, fresh timestamp, PLAY_RECOGNIZED, LICENSED,
MEETS_DEVICE_INTEGRITY and an approved certificate inventory. The screenshot
is operator evidence of that verified path, not independently retrieved raw
Google token data. No raw token, tester capability or personal identity is
retained here. The new direct transport has now succeeded without any
proof-file export/import, human impersonation, service-account key or
another standalone test app.

Accept this genuine end-to-end observation for the tested installation.
Do not repeat V1/V2/V3 diagnostic tests on the same unchanged installation.
Do not automatically generalize a certificate set returned on one device
to all Android versions or future rotated signing keys; review the
production exact-set policy separately. The screen explicitly confirms
no production admission or commerce enabled. The library is intentionally
still unavailable, and no real content delivery, purchase/restore,
entitlement, closed-test completion or public release has been established.

Next immediate action: finish the temporary service cleanup in the
already-running Cloud Shell script (press Enter and confirm
TEMPORARY VERIFICATION SERVICE REMOVED / PRIVATE PRODUCTION HOST UNCHANGED).
Cleanup was confirmed by the operator on 30 December 2026:

```
CLOSING TEMPORARY VERIFICATION SERVICE
Deleted service [syriac-occasion-integrity-internal].
TEMPORARY VERIFICATION SERVICE REMOVED / PRIVATE PRODUCTION HOST UNCHANGED
```

The temporary service is closed according to the guarded script's reported
checks. This concludes the V3 diagnostic milestone. Move to the actual
reader/library integration and separate guarded content/commerce
authorization; no more dedicated diagnostic builds are needed for this
accepted observation.


### MO.6.14a — actual library metadata gateway prepared (30 December 2026)

The operator removed the six obsolete test-only Android packages
(`org.syriacplatform.commerce.fixture`, `org.syriacplatform.entitlementsandbox`,
`org.syriacplatform.commerceintegration`, `org.syriacplatform.sandbox.commerce`,
`org.syriacplatform.commerceoffline`, `org.syriacplatform.r2sandbox`).
The real Play-installed M'ad'dono remains in place. Do not ask the operator
to reinstall the old fixtures or repeat completed identity tests.

Begin the real library runtime rather than another Android diagnostic.
Preserve the previously verified private staging, empty commerce schema and
closed D1 gate. The actual Android production catalog transport already
requires GET /v1/catalog/history, the SOC1 signed-history wire and no-store
response; use that contract, not a second catalog format or fake metadata.

- `prepare-library-catalog.mjs` requires explicit trusted operator publication
  approval, validates the runtime config, checks the exact three-object
  inventory, reads/hashes only the exact first signed catalog envelope,
  authenticates it with the existing pinned publisher, and checks inventory
  again. It returns only the verified catalog envelope, not R2 credentials,
  the receipt key, source HMAC, archive bytes or publication policy.
- `library-catalog-host.mjs` independently verifies the exact retained
  envelope/publisher and uses the existing production SOC1 response factory.
  Its sole route is the bounded GET catalog history; all upload, grant,
  admission, purchase, restore, archive and unknown paths refuse. The gateway
  holds immutable metadata in memory and does not call R2, D1 or Play.
  There is no automatic listener, deployment or public access. Authorization
  must be a trusted composition decision, never a request field.
- This separates catalog metadata from the secret-bearing private authority.
  The existing staged host is unchanged and must not be made public.
  Distribution of metadata and archive 370 (FREE) and of archive 379 (PAID)
  are distinct approvals; a catalog route available to arbitrary HTTPS
  clients would expose only the signed titles and associated metadata, not
  the archives. Before deployment, obtain explicit author approval for that
  metadata exposure, consider ingress quotas/costs, and resolve the remaining
  author/translation rights hold for any content delivered.
- Nine local Node tests pass: the earlier framing and held runtime checks
  plus exact catalog-only read, approval/pin/tamper/inventory refusal, real
  loopback HTTP SOC1 equality, method/body/range/unknown/business route
  refusal, immutable snapshot and no runtime storage/provider requests.
  Synthetic disposable signatures/metadata only, no real author bytes.
  Actual Cloud Run deployment, production URL/Android release binding,
  installed-reader composition and free archive delivery are still pending.

No new Android application or bundle, no password/key access, no production
publication, Cloud Run, Play, R2 or D1 mutation. Next implement the real
reader and free-only authority composition together for one functional
internal-release candidate; keep paid routes/checkout and public store
release held. Do not use this catalog-only source milestone as grounds for
another standalone installation or repeat of the V3 diagnostic.


### MO.6.14b — first internal free library authority prepared (30 December 2026)

The operator explicitly approved exposing the signed catalog metadata for
370 and 379 and enabling only the free 370 download for internal testers.
Paid 379, checkout, restore, actual paid entitlements and public store
release remain held. No blanket approval for subsequent catalog revisions.

The first-free authority source now separates the branded, exact 370 archive
readback from the full paid-capable publication policy. It uses the same
production installation challenge/signature/Standard Integrity request hash
wire, the exact three Google-observed V3 signing certificate digests and
versionCode 4 only. A trusted installation fingerprint allowlist (1–100
entries, default refusal) is independently required in addition to a genuine
fresh PLAY_RECOGNIZED, LICENSED, MEETS_DEVICE_INTEGRITY verdict. The existing
durable installation and free download challenges remain one-use; admission
lasts 900 seconds and the exact-object R2 grant 120 seconds. Installed free
content is not subject to online admission expiry. The free HTTP boundary
does not instantiate paid, restore or checkout handlers, or reference the
source HMAC, receipt signer or Play Publisher API.

The pinned preparation reads/authenticates only the exact signed catalog
and complete private archive 370, validates the three-object inventory,
and returns a handler with a nine-statement typed SQL facade. No paid archive
read, mode/authority pin write, purchase row or DDL is needed. Existing
immutable paid policy stays separate; an expired or revoked first-free
admission cannot constitute paid authority. Before any later authority
migration, allow outstanding 900-second admission rows to expire.

Local checks: 133 passing Node tests across retained commerce and production
staging/bridge suites, including the new actual wire composition with a
synthetic publisher, private R2 and Google response, typed worker/SQLite
primary, allowlisted test installation, wrong version and simulated verdict
rejection, replay refusal, exact grant, 379 refusal, gate closure and zero
paid ledger state. No real Google, R2, D1 or author data was called or changed.

Source only: no deployment, public ingress, live gate activation, package
build, signing or Play upload. Before live use the remote Worker must also
enforce a free-only SQL batch allowlist (do not just open its broad existing
gate), and the reviewed host must implement bounded ingress, live checks,
temporary tester enrollment and scoped Integrity transport. Keep the staged
private host unchanged. Next bind the existing native reader/library and
the signed catalog/free authority to one functional internal V4 candidate;
do not request another diagnostic-only APK or proof-file transfer.

### MO.6.14c — real reader and remote free-only primary boundary (30 December 2026)

The V4 source integrates the existing Android Occasions library reader,
management, search, favorites and installed media with the authenticated
production history/registry. It deliberately uses the same app ID
`org.syriacplatform`, versionCode 4, versionName `1.0-internal-library`,
rather than another standalone test application. The first explicit
library initialization creates the existing non-exportable installation
identity and displays only its public fingerprint for the tester allowlist.
There are no proof files, reusable login codes or diagnostic token exports.
An existing identity and authenticated installed free content are reopened
offline; the initial catalog fetch and free download require the service.
The Android local APK certificate policy is limited to the observed
PQC-signed internal handset; the server still validates the exact three
observed Google certificate digests and genuine bound verdict.

The native first-free policy pins the exact reviewed sequence-1 metadata
payload and archive 370. It refuses paid media, verification, restore,
paid transport, pricing and checkout and rejects unexpected catalog history
before storing it. The catalog can expose the approved metadata for 370/379,
but only the exact first free 370 can request download admission. The
existing native Billing SDK classes may still be compiled in the guarded
source mode, but no billing permission, native inventory/price/checkout
port or paid decision authority is enabled in this composition. V3 and the
ordinary held release retain their original source selection.

The new `occasionProductionFreeLibraryCompileCheck=true` flag is restricted
to the existing exact release Kotlin compile check; V4 packaging is
intentionally still refused. Proposed fixed HTTPS service names
`syriac-occasion-library-catalog-879756913301.europe-west1.run.app` and
`syriac-occasion-library-free-879756913301.europe-west1.run.app` are not live
verified yet. Verify them (or adjust the pinned source before packaging)
when composing the bounded hosts.

A separate `first-free-library-worker.mjs` deployment entry intercepts the
exact typed primary /batch route with a code-owned six-shape/nine-statement
allowlist before Google identity verification or any D1 operation. It retains
canonical request checks, signed body identity, atomic D1 gate, nonce and
first-primary constraints and refuses paid/restore/checkout/DDL batches
even if the gate is enabled. It must REPLACE the existing broad staged
Worker batch entry, not coexist with an accessible broad route. The old
held/staged probes keep the closed-state semantics; they are not free-runtime
readiness probes after activation. No gate was opened by this change.

Local verification: 15 Android source-contract checks (not Gradle or an
Android runtime test) and 19 Node tests across typed RPC, held runtime and
staged host suites passed, using synthetic SQLite, HTTP and identity data;
the first-free deployment entry was tested under an enabled synthetic gate,
including six allowed shapes, valid but disallowed paid/DDL shapes,
closed gate and unchanged paid schema. Native Android compilation is still
pending on a configured Android environment. No new Android bundle,
signing, Play write, production request, Cloud Run, R2 or D1 mutation.
Next prepare and verify the bounded real catalog/free service deployment
and scoped live gate handling, then compile/build/audit a single real V4
candidate; obtain the first tester public identity after installing V4
and exercise the library download, reader and offline usage. No more
standalone diagnostics.

### MO.6.14d — first catalog deployment and unsigned functional V4 operator actions (30 December 2026)

The next operator actions are now prepared. This is the genuine library
release, not a fourth diagnostic APK. There is a sequencing dependency:
the signed metadata service can be published under the existing explicit
370/379 metadata approval; the V4 reader creates the tester's public
installation fingerprint; only then can a free-download authority have its
exact nonempty tester allowlist. Therefore the V4 **local unsigned** build
can be prepared now, before the live download gate is opened. It does not
authorize signing or Play upload by itself.

- `node tools/occasion-production/deploy-library-catalog.mjs` in the existing
  Cloud Shell checkout: after the explicit metadata-publication confirmation,
  reads the pinned original runtime secret into operator memory (never copies
  it to the build), verifies the exact catalog against the private R2 inventory,
  and stages only the signed metadata, public publisher pin and verifier
  source. Creates a dedicated no-project-role/no-secret-role/no-user-key
  catalog service identity and a separate Cloud Run service with scale 0–1.
  First deploys private, verifies exact signed SOC1 bytes/length and refusal
  of business routes, then disables the invoker check only on that metadata
  service. Verifies anonymous exact-byte readback and original private host
  configuration. On failed public verification attempts to re-enable the
  catalog-only invoker check; no resource deletion or blind retry. Its
  `CATALOG_URL` must equal the pinned Android catalog origin. The operator
  may incur Cloud Run/build charges. Existing signed archives stay private;
  no Play, Worker, D1 gate, private runtime, credential version or paid state
  changes. The deployment script has not been run against Google here.
- `Build-HeldRealAppInternalV4.ps1`: exact guarded local unsigned AAB task only,
  clean detached worktree from accepted V4 source, unchanged app ID and
  versionCode 4. The V4-specific flag cannot enable other tasks or injected
  signing; the V3 path stays unchanged. It produces an inventory and runs the
  reused binary manifest/DEX parser adapted to the freshly observed V4 hash,
  size, actual library classes and SDK. This is an initial audit, not a
  pre-approved artifact digest or authorization to sign. Review before signing
  and preserve the previous versions. No author content staged and no Play upload.
- Local verification: 16 native source-contract tests and 9 held-runtime
  tests passed (including synthetic private/public catalog service checks,
  exact signed history, wrong-byte refusal and metadata-only image input).
  Java source launcher compiled the new binary inspector and refused missing
  inputs. Actual Android build and live Cloud Run deployment remain pending
  operator actions; there is no Android SDK or production cloud access here.

After the operator reports the successful metadata URL and unsigned AAB
inventory, verify the exact retained artifact, prepare signing/upload once
for V4 internal testing, then use its one-time Initialize library and Copy
tester ID. Do not re-run V3 proof export or create another diagnostic app.
The scoped free-only Worker deployment, runtime account/secret isolation,
live gate and allowlisted free archive service are not active yet.

### MO.6.14e — metadata deployment receipt and retained V4 signing preflight

The operator reported `MADDONO CATALOG METADATA LIVE` followed by the generic
STOP. In the published script the verified receipt and success line precede
the finally block; Node's `rmSync(directory,{recursive:false,force:true})`
throws ERR_FS_EISDIR (reproduced locally). Correct the cleanup with
`rmdirSync` for the exclusively created empty lock. The existing deployment
must not be repeated. The read-only `--verify-existing` action verifies the
local successful receipt, exact public SOC1 bytes, canonical signed envelope
and both pinned catalog digests, public business-route refusal, catalog-only
service identity and no project/secret grants or user-managed keys, and the
unchanged private staged service. It reads no secret values; it leaves the
old lock and receipt intact and makes no cloud writes. Live confirmation is
pending the operator's read-only result.

The operator's retained V4 candidate, built from
`37b0a5ce90ac521bf7ee4f5398b5c8137fc7e11c`, has these exact pins:
- AAB SHA-256 `52835237bfb94afa5c7d98e881c7b6010d22d78359da755bd51f9d6ddddc1aa7`
- Size 15,029,551 bytes; 240 entries; 38,557,750 expanded bytes.
- Payload inventory SHA-256
  `5aa07507bad25f5b67db349c090edfaf6390fba2c343471ed02ad6a5b9eaa5a0`.
- 3 DEX files, 25,425 definitions, 2,104 real-app classes; 17 assets, 4
  native entries, 107 resources. Binary identity/basic policy passed, but the
  full manifest/dependency/asset output was not supplied.

Rather than ask for the long output or rebuild, the V4 signing script first
runs exact retained read-only binary review and comparison to the previously
reviewed and pinned V3 AAB. The complete manifest element tree must match
except for the two version attributes, and every entry name and all
non-DEX payload bytes must match except that manifest and generated VCS
metadata. Differences stop signing for review. Otherwise, after explicit
operator confirmation, the existing upload identity signs a distinct copy
and an independent JAR verifier confirms each exact V4 payload entry and
the pinned single upload certificate. No Gradle or upload; V3 and original
V4 remain unchanged. Both Java source launchers compile locally, and the
synthetic catalog/runtime and native source checks pass. Actual comparison
and signing require the operator's Windows-resident artifacts. No free
download authority, paid access or Play release is enabled by these actions.


### MO.6.14f — live catalog accepted and two generated profile differences

The operator's read-only existing deployment check succeeded:
`CATALOG_URL=https://syriac-occasion-library-catalog-879756913301.europe-west1.run.app`,
1395 bytes, SHA-256
`47069ccd5c5dbb6ae297957048857ae5ef7942209661f45f0f461e22cf3df76d`.
The signed catalog is live, the private authority is unchanged, business
routes were refused, and the prior empty deployment lock remains preserved.
No repeat deployment or change to the download/commerce gate is necessary.

The V4 signing preflight refused before signing and reported only
`BUNDLE-METADATA/com.android.tools.build.profiles/baseline.prof` and
`BUNDLE-METADATA/com.android.tools.build.profiles/baseline.profm` as changed.
These are binary ART optimization profile files dependent on compiled DEX
(Android Developers Baseline Profiles overview and AndroidX
ProfileTranscoder). The exact V3 and V4 artifact/payload pins remain
unchanged. Permit only those two named metadata changes and check the
bounded profile/metadata magic and version header in both archives,
plus exact V4 readback hashes. Require precisely the two observed profile
changes; no new entry or other difference is accepted. Full comparison
of manifest policy, dependency, resource, asset and native bytes remains.
The independent signed verifier is unchanged and must verify every payload
entry including the two profiles. Retry only the guarded signing command;
do not rebuild or redeploy. Local source/header checks pass; Windows actual
artifact comparison and signing are pending.


### MO.6.14g — V4 signed artifact accepted for internal Play testing

The operator reported successful local signing using the existing registered
upload certificate, SHA-256
`99ccf96be992f255ba3fe72bc502fd46fcfab198c0c1325ab915bc0d59488acd`.
The reviewed V3 baseline comparison passed and the independent signed
verifier confirmed 240 exact payload entries, 3 signature entries and one
pinned upload signer. Original unsigned artifact unchanged. Signing source
`e96a0e5ec77542f790b89e6a86b29e56902da940`; signed artifact:
- `Maddono-v4-upload-signed.aab`, 15,052,739 bytes.
- SHA-256 `a83684d4131cbf3c72f18017e9018dd2f9c059f85f16059c1325a69753183b5c`.
- Retained sibling worktree `SyriacPlatform-Occasions-v4-candidate`,
  `platform/androidApp/build/held-signed-v4/Maddono-v4-upload-signed.aab`.

The next operator action is uploading that exact AAB as version code 4
(`1.0-internal-library`) on the existing M'ad'dono INTERNAL testing track,
not Production, and updating the installed app using Google Play with the
existing tester account. There is no new package or installation fixture.
Do not uninstall, clear app data, or use Android Studio install. On the
fresh V4 startup screen use Initialize library, then Copy tester ID
(the public installation fingerprint only), and retain it for the exact
free-only tester allowlist. No private keys or tokens are to be shared.
The catalog is live, but the private authority and all download/commerce
gates are still closed. Upload, internal rollout, V4 enrollment and
first free archive access have not yet been verified.


### MO.6.14h — V4 public tester installation identity received (30 December 2026)

The operator supplied a well-formed public SHA-256 installation fingerprint
from V4. Do not commit the fingerprint in repository source; retain the
single exact value only in an operator-local receipt and future narrow
service configuration. This is enrollment input, not an accepted Play
Integrity verdict or download entitlement.

The first operator action is now the identity-only
`prepare-free-library-identity.mjs` on Cloud Shell. It verifies the exact
production project, private service identity and no public/private-secret
or project grant for the new account, the unchanged Play-read identity and
empty direct policy, and absence of the new service/account or prior
identity receipt. With explicit approval it creates only
`syriac-occasion-free`, checks its unique numeric ID and absence of keys or
direct grants, rechecks the private/project baseline, and saves the
approved tester fingerprint and public account subject in the protected
local receipt. The new account has no project or secret binding and no
user-managed key. Its permanent unique numeric subject will be pinned in
the next restricted free-only Worker and isolated runtime composition,
without adopting the original private runtime identity. Local syntax and
pure identity/fail-closed policy assertions passed. Actual Cloud Shell
creation/readback not yet exercised. No live download, IAM grant, R2/D1
write, Cloud Run deployment, Play write, commerce or gate change. V4 remains
the only required internal app; no new APK is planned for the first 370
installation and offline check.


The first identity-only operator run stopped at `Free service account read`
after the successful create command and preserved the local plan. Google IAM
service account visibility can lag creation by 60 seconds or more. Do not
repeat creation. The recovery action `--verify-existing` reads the original
local plan, checks the current project/private baseline and existing exact
account name, unique ID, display name, no direct grants and no user keys.
It writes or verifies only the protected local identity receipt and never
changes cloud resources. For the original plan, compare the saved private
service identity and current no-grant policy checks; its original project
policy etag was not retained. New plans retain the etag. Read-only not-found
backoff is bounded; no retry on other errors. Mocked gcloud recovery succeeded
and was idempotent, refused unexpected keys, and bounded backoff was tested.
Live existing-account verification remains pending.


### First free library: isolated bridge preparation (2026-12-30)

Operator readback confirmed the dedicated service account unique subject
`102675293657294803433`; no project or secret grant, user key, or gate/Play
change. The next operator action is the Windows-only
`tools/occasion-production/deploy-first-free-bridge.mjs` with the already
enrolled tester's public fingerprint. This replaces the existing Worker,
not a parallel broad RPC service. It checks all previous local receipts and
the complete empty 23-object schema, verifies the closed gate and existing
anonymous refusals, and requires explicit confirmation before deploying.
The new Worker accepts only the six previously reviewed free SQL batch
patterns, only from the dedicated Google runtime identity, and pins
installation upsert/read to one tester for just under 24 hours. A separately
body-bound read-only readiness route confirms gate state without writing
a nonce. The original private host remains configured as before; paid RPC
is refused by this replacement. The scope expiry stops new free RPC calls;
it does not remove the Worker or change the SQL gate itself. Local
simulation verified successful deploy, read-only rerun, refusal for a
different tester, identity and expiry fencing, and unchanged schema/gate.
No live Worker deployment or first download is claimed yet. The subsequent
isolated host and its exact occasion 370 storage access still require
preparation; the production gate remains closed, V4 is unchanged, and no
payment or public publication is authorized by this step.


### First free library: isolated host and single-device test (2026-12-30)

Operator confirmed `MADDONO FREE BRIDGE READY`, with exact lease expiry
`2026-12-31T08:52:29.992Z`, primary gate closed and no D1 or Play write.
The next action is Cloud Shell `node tools/occasion-production/deploy-first-free-library.mjs 2026-12-31T08:52:29.992Z`
with confirmation `DEPLOY HELD MADDONO FREE HOST`. On the existing V4 HTTPS
origin, this prepares the isolated, bounded Cloud Run service and checks the
exact signed catalog and complete archive 370 readback. The service receives
only a finite, exact GET-only capability pool for the approved 370 archive,
with individual 120-second presigned URLs issued on a 60-second grid,
ending no later than the existing Worker lease. No parent R2 secret, paid
receipt signing key, project-level grant, user-managed key, or source HMAC
is provided to the new service. The single new secret is accessible only
to the dedicated runtime account (apart from existing inherited operator
permissions); public HTTPS ingress is enabled only after private readiness
verification. The only application routes are installation admission and
free download challenge/grant. Paid/restore/checkout routes are refused.
The existing private production host and SQL gate are unchanged by host
deployment. The new host incurs ordinary possible Cloud Run/build costs.

After successful host readback, from the Windows Occasions checkout run
`node .\tools\occasion-production\first-free-gate.mjs open` and confirm
`OPEN MADDONO FIRST FREE TEST`. This checks exact closed schema, existing
bridge receipt, host readiness and paid refusal, then modifies only the
existing gate row with an exact compare-and-swap and verifies the open
state. An open verification failure attempts safe reclosure after readback.
On the **existing Play-installed V4**, download occasion 370, open the
installed content and verify offline. Do not rebuild/reinstall or clear app
data. Close promptly after the download (even if the test fails) with
`node .\tools\occasion-production\first-free-gate.mjs close` and confirmation
`CLOSE MADDONO FREE GATE`. The Worker expiry independently refuses new
free RPCs but does not itself reset the D1 gate. Closing does not delete
legitimately installed content. The temporary service and capability secret
will require later cleanup. No paid activity or public app release is
approved. Local targeted tests: 35 passed, including exact capability and
HTTP fences, retained schema, and gate open/reclosure after expiry. Live host
deployment, admission, download and offline acceptance remain pending.


### First free library accepted on device; accepted presentation branch integrated (2026-12-30)

The operator confirmed the real V4 host `MADDONO V4 FREE HOST VERIFIED / EXACT 370 READBACK / PRIMARY GATE CLOSED / NO PLAY DECODE OR COMMERCE` and the narrow gate open, then successfully downloaded and opened free occasion 370 on the Play-installed M'ad'dono app. The operator closed the app and disabled connectivity, restarted it, and confirmed that the downloaded occasion worked offline. This is an author-confirmed device acceptance of the first real free download and offline read path, not acceptance of paid commerce, automatic content publication or a public Play release. Gate close readback and temporary host/secret cleanup still require confirmation.

The author reported presentation regressions: redundant single-prayer label (ܛܟܣܐ), title not opening the occasion index, missing note red markup and agreed typography/spacing, and missing hymn parchment. The root cause of the first regressions is the divergence of `feature/content-display-improvements` (accepted closeout `77265d20ef8d11f86c910a5cbc28220294d23ccc`) from the production library branch at `d709941dd60987b41ff1092dc074cbd406d300e6`. All 29 changed files on that branch have been compared by blob SHA with the common ancestor and the library head: all 29 are nonconflicting. Integrate the exact accepted blobs, including the tests, author schema and optional `IndexTitle` exporter/model/reader changes, preserving all other library, host and signing code. The original signed V4 artifact and accepted 370 archive remain unchanged. Older packages lack the optional index title and retain the documented fallback. No re-export, R2 write, service permission change, signing or Play write at this integration step.

A separate issue explains the missing parchment: the shared `ParchmentHymnBackground` wrapper is enabled for occasion, prayer and hymn reading in the existing library reader, but `platform/shared/src/androidMain/assets/shhimo-parchment.jpg` was not tracked in either branch. The V4 clean worktree deliberately excluded ignored files; if the JPEG is missing the existing code falls back to the material theme. Recover the exact already-approved local image from the author's main checkout, verify its digest and package it explicitly as a visual resource (not a content archive), then review the new version candidate. Do not invent a new design, reinstall V4, clear data, reopen gates, or bypass V4-only admission merely to test visual changes. Android build/device acceptance of the integrated presentation remains pending.

### 2026-12-30 — V4 first-free acceptance and held V5 presentation update

The author confirmed the first-free gate was closed immediately after downloading and testing occasion 370 (including reopening offline): `MADDONO FREE GATE CLOSED / NO PAID OR ARCHIVE CHANGE`. All 29 accepted content-display files were integrated in merge `566d7f4103e18282cce96aca6140e691c935f00e`. The author confirmed the original local `D:\SyriacPlatform\platform\shared\src\androidMain\assets\shhimo-parchment.jpg` is 404122 bytes with displayed SHA-256 prefix `a892d6a9928ce3f250ed2254619caf5e10b4d93492259c7` (table truncation). The operator computes the entire digest directly from that local file; build settings, local staged bytes, binary inventory and signing recheck it against the prefix and full supplied digest. No new artwork or author archive is manufactured. Only that exact JPEG enters the held V5 build, in the ignored candidate build directory. The original local artwork remains unchanged.

The explicit V5 selection is `org.syriacplatform`, versionCode 5, versionName `1.0-internal-library-ui`. It retains the V4 free-only host and local signing/installer policy, with local version 5 added for the in-place update. The existing installed archive, persisted installation identity, and catalog should survive a Play update without uninstall/data clearing. This is **not** a new remote admission version: the server allowlist, paid paths, free gate, archived content, and private authority are unchanged. First verify the previously installed 370 in airplane mode; no new download required. If offline acceptance fails, preserve local app data and report; do not enroll again, clear files or open the gate blindly.

Build with `Build-HeldRealAppInternalV5.ps1 -ParchmentSha256 <full local SHA-256>`, using a new detached worktree. The independent binary review compares the exact retained unsigned V4 (15029551 bytes, SHA-256 52835237bfb94afa5c7d98e881c7b6010d22d78359da755bd51f9d6ddddc1aa7) and permits the version, presentation DEX, generated ART/VCS metadata and exact JPEG changes only. Retain the review receipt. Use `Sign-HeldRealAppV5.ps1` only after successful review. It repeats the review and creates a separate copy signed with the existing pinned production upload certificate, and verifies every payload entry and signer. No signing or upload occurs in the build script. No Play release or cloud change is performed by these scripts. Native Gradle build, local signing and internal Play update/device verification remain pending. Temporary free infrastructure cleanup is separate from the confirmed gate closure.

### MO.6.14 — V5 internal in-place update and presentation accepted (2026-12-30)

The operator reported a successful native V5 build and exact retained binary audit from source commit `87a8f35178bdd2b53d4e6403c57b458293db027b`. V4 baseline match confirmed identical manifest policy, dependencies, native libraries, resources and prior assets; exactly the approved parchment was added. Full original parchment SHA-256: `a892d6a9928ce3f250ed2254619caf5e10b4d93492259c7a503b070a56d4dd89` (404122 bytes). Retained unsigned V5 SHA-256 `6c35e1299079fffcdc967f2d1093d5b577f772ab9fa18281e1c8c76642935a7e`, 15437275 bytes; payload inventory SHA-256 `c3393bac720e07a2a7106c1e4e88fd787d3ebc48356aee17010ec317c6c882e7`; 241 entries, 18 assets, 4 native entries, 107 resources, 3 DEX, 25427 classes, 2106 real app classes. Retained signed V5 SHA-256 `61532f1e23aabad6b94cc53e23f26a6a4e96fc1842b9d3b855f92e8c514c28f7`, 15460565 bytes, verified 241 exact payload entries plus 3 signature entries and one existing pinned upload signer `99ccf96be992f255ba3fe72bc502fd46fcfab198c0c1325ab915bc0d59488acd`. Original unsigned artifact was unchanged. Retain both in `SyriacPlatform-Occasions-v5-candidate/platform/androidApp/build`, signed under `held-signed-v5/Maddono-v5-upload-signed.aab`.

Following the prescribed internal Play update and offline acceptance checklist, the author reported “كل شي جيد” (all good). Record operator acceptance of V5: in-place update preserving previously downloaded free occasion 370 and offline use, hidden redundant single-prayer title, tappable occasion title/index, red note markup, accepted text sizing/spacing, and parchment background. This is author-reported device acceptance, not independent device telemetry. The previously confirmed gate closure remains the last observed gate state; no V5 online admission/download test, paid entitlement, production rollout or commerce enablement is implied. No further diagnostic APK or UI rebuild is necessary for this milestone. Retain V5 as the real app's accepted internal baseline; next review the closed gate and scoped temporary free-service/secret/bridge cleanup before advancing to additional content and the separate guarded paid-commerce stage. Do not delete the catalog, private production authority, valid archive, local app data, or installation identity. No cloud or Play change in this documentation checkpoint.

### MO.6.15a — retire first-free test infrastructure (2026-12-30)

V5 device acceptance stands. Operator authorized proceeding toward the real application; retire only the completed temporary first-free service `syriac-occasion-library-free` and its single temporary GET-signature secret `syriac-occasion-first-free-get-v1`. Before Cloud Shell retirement, run the existing Windows `first-free-gate.mjs close` to confirm the exact primary gate is closed (read-only when already closed; explicit confirmation if not). Do not reopen it. The Cloud Shell retirement tool `retire-first-free-library.mjs` uses the original protected READY host/identity/plan receipts, exact production project/region and dedicated numeric subject, the exact original lease ending 2026-12-31T08:52:29.992Z, revision and service config, secret labels/replication/version metadata and exact unique dedicated secret grant. It does not access the secret value. After explicit confirmation it records intent, deletes the exact temporary Cloud Run service, verifies absence, deletes the sole disposable secret with its metadata ETag, then verifies both absent and protected resources unchanged. Unexpected resource/receipt changes stop; recover a partial delete only by matching the recorded intent. Secret deletion is irreversible; the signatures were issued only for the finite test lease. No other service, secret, account, archive, ledger, user identity, receipt, catalog, Play release or V5 app data changes. Preserve the original account for possible reviewed reuse. The existing Worker stays closed; its temporary restriction also independently expires, and its configuration will be replaced in the subsequent reviewed distribution stage, not redeployed unnecessarily here. No cloud operation has yet been performed for this retirement checkpoint. Local synthetic retirement and existing first-free host tests: 12 passed, including cancellation, wrong receipt, changed protected/temporary identity, interruption/recovery and exact secret metadata. Actual Cloud Shell deletion and final readback are pending. Official CLI references: https://docs.cloud.google.com/sdk/gcloud/reference/run/services/delete and https://docs.cloud.google.com/sdk/gcloud/reference/secrets/delete.

### MO.6.15b — first-free retirement accepted; move to the real store item (2026-12-30)

The operator reported `TEMPORARY GET CAPABILITY SECRET REMOVED` and
`MADDONO FIRST FREE TEST RETIRED / PROTECTED RESOURCES UNCHANGED / ACCOUNT RETAINED / NO D1 R2 PLAY OR WORKER WRITE`.
Record the completed narrow retirement as operator-reported evidence, not a
new independent cloud probe. The temporary service and capability secret
are retired; the dedicated account is retained. The primary gate was last
verified closed and the existing restricted Worker lease independently ends
at 2026-12-31T08:52:29.992Z. Keep the private staged authority, live metadata
catalog, approved archives, V5 reader and its installed 370 untouched.

Next milestone is the existing real app's first paid occasion, not another
diagnostic or commerce-fixture app. The first signed catalog and
`publication-envelope.mjs` fix 370 FREE and 379 PAID, with exact product
ID `occasion_379`, package `org.syriacplatform.occasion379`, entitlement
`occasion-379`. The previously proposed Google Play purchase option is
`occasion-379-buy` (see OccasionPublicationPreflight.md); its actual
registration/readback is still to be established. It is a permanent one-time
Buy, not a rental, subscription, or repeatable consumable. Do not turn 379
free, republish content, or substitute a synthetic product to avoid this
step. The final display title, description, price and regional availability
are author/store inputs, not supplied by the signed product ID.

First inspect the REAL app `org.syriacplatform` in Play Console,
Monetize with Play > Products > One-time products. Check whether the
product exists or whether the console requires a billing-enabled bundle or
merchant setup first. Report only that status; no product activation or
permission change yet. If creation is available, prepare a draft only after
author review of its price/title and region. Existing V5 intentionally
lacks BILLING permission and uses the retired free-only runtime; the later
real app revision must preserve the exact accepted UI, installed archive,
installation key and library registry, while integrating the reviewed
billing/authority paths. The current production Google Play verifier
explicitly refuses test purchase contexts; an ordinary license test must
never become a production entitlement. Plan any no-charge test with
separate test authority/decision scope on the same real app, or separately
obtain explicit consent for any real paid transaction, before enabling
checkout. No test purchase or real charge is authorized by this
checkpoint. No live authority, Worker, D1, R2, IAM, Play write, app build
or public release in this documentation-only change. Official references:
https://support.google.com/googleplay/android-developer/answer/16430488,
https://support.google.com/googleplay/android-developer/answer/1153481,
https://developer.android.com/google/play/billing/test.

### MO.6.16 — V6 real app Billing registration (2026-12-30)

The author showed the real app's One-time products page requiring the
BILLING permission before any one-time product can be added. The accepted
V5 already contains Google Play Billing 9.1.0 but explicitly removes
that permission in its internal manifest. V6 is a minimal registration
update on the same app and same internal track (versionCode 6,
versionName 1.0-internal-library-billing). It alone adds
com.android.vending.BILLING, reusing the existing SDK. It retains the
exact accepted V5 presentation, local installed archive, identity and
registry. Local admission recognizes V6 but still enforces the existing
Play signing/installer policy and exact declared billing permission.
The free-only reader has no paid price, receipt, checkout or inventory
provider, no new remote admission, and no active free-service URL:
the previous temporary host has been retired. No server, gate, IAM,
R2, Worker, D1, Play write, or commerce change is performed by this
source update.

Build-HeldRealAppInternalV6.ps1 creates a fresh detached candidate
worktree and verifies the retained V5 unsigned baseline
(15437275 bytes, SHA-256 6c35e1299079fffcdc967f2d1093d5b577f772ab9fa18281e1c8c76642935a7e)
and exact approved parchment (404122 bytes, full SHA-256
a892d6a9928ce3f250ed2254619caf5e10b4d93492259c7a503b070a56d4dd89).
Its independent binary audit allows only the one manifest permission
and version difference, DEX changes, and generated ART/VCS metadata;
all other baseline policy and payload components must match.
Sign-HeldRealAppV6.ps1 requires the exact build receipt, repeats the
audit, and creates a separate locally signed AAB using the existing
pinned upload signer. Both source and exact signed bytes remain reviewed
before manual upload to the existing internal track. Preserve prior V5
and V6 artifacts; never clear app data or create a new package or track.

Local targeted source tests: 20 existing tests and 4 new V6 tests passed,
including execution of the Java manifest normalizer on synthetic binary
manifests and refusal of any other permission/policy change. Actual Android
Gradle build, binary audit of its output, local signing, manual internal
Play release and Play Console registration readiness remain pending.
After Play processes V6, check One-time products again; if creation is
available, review the exact existing catalog product ID occasion_379,
author title/price/regions and permanent Buy option before creating it.
No purchase, real entitlement or public release is authorized here.


### MO.6.16a — V6 internal release and real product draft accepted (2026-12-30)

The operator reported V6 native build and retained binary review success
from source `ebd3acc48888adf1aeed344180bc74e7789d776a`. Unsigned AAB
`fd71fa3c3d15c3f70731af44e9a6827130685bd168b8178064dd2d8b5012955b`
(15437341 bytes), signed AAB
`6f66cf9dadbc351dcb8dad125a1620290a2346ee415f3f8b660dcefd91254b68`
(15460625 bytes), 241 identical payload entries + 3 signature entries,
one pinned existing upload signer
`99ccf96be992f255ba3fe72bc502fd46fcfab198c0c1325ab915bc0d59488acd`.
Keep both originals in the existing V6 candidate worktree. The author
showed V6 (1.0-internal-library-billing) available to internal testers
and the One-time products creation page unlocked. Device V6 update and
offline acceptance are not separately reported.

The real app's product was created as a draft, not activated. Console
screenshot confirms `occasion_379`, `occasion-379-buy`, Buy, Switzerland
only, Draft, with the author-approved Syriac + English display name
(Veneration of the Cross) and English description of the Good Friday
afternoon rite. CHF 1.00 is an operator-reported temporary test price,
not a final business decision. No real purchase, checkout, entitlement,
or publication. Merchant payments profile was confirmed Switzerland
(CH), individual, existing verified identity/address, CHF balance zero,
no payout method configured. The phone's consumer Play country was
Lebanon with an existing Switzerland profile; these are independent
of the merchant profile. No account migration or payout setup is needed
for this milestone. Before a live test confirm the purchasing account's
actual Swiss Play region and license tester membership (internal testing
membership alone does not prevent real charges).

Author priority: complete the real application and its technical
commerce/distribution workflow now, defer final product prices,
availability, translations, content editing and publication until the
author approves release. Keep the fixed catalog product/option identities,
fetch localized prices from Play rather than hardcoding the test amount,
and preserve the V5 reader and installation registry across updates.
The planned next milestone is a scoped no-charge test on the same
org.syriacplatform app, no additional diagnostic APK. Use a separate
test-only authority and entitlement/receipt decision domain, verify
Google's authoritative test purchase context, never allow test evidence
to become a production paid receipt. Keep the production purchase gate
closed, and prohibit checkout/acknowledgement until the scoped runtime,
grant, test account, and temporary activation are reviewed. Confirm a
Play test payment method and absence of real charges before any purchase.
The draft is not returned by the Billing Library until activated; leave
it in Draft until ready. No real commercial launch or live financial
operation is authorized. Source: official Play Billing test guidance
(https://developer.android.com/google/play/billing/test), one-time
product options (https://support.google.com/googleplay/android-developer/answer/16430488).

### MO.6.17a — real-app license tester confirmed; isolated test reader (2026-12-30)

The author confirmed that the one email in the selected
SyriacPlatform Commerce Testers license-testing list is the same account
used on the phone; the console showed RESPOND_NORMALLY. Do not create
another tester list or diagnostic APK. The Swiss consumer Play selection
and actual V6 update on device are not yet confirmed. Leave the one-time
product draft inactive, and leave the merchant bank settings and protected
production gate unchanged.

Prepared the first source-only component for the real M'ad'dono no-charge
checkout: createInternalTestGooglePlayPurchaseReader in google-play-read.mjs.
It accepts only the real application org.syriacplatform, occasion 379,
occasion_379, occasion-379-buy, one nonconsumed unit, an explicitly
approved single installation and an operator-approved lease of at most
24 hours. No other product, client-selected price or app ID is accepted.
The exact Google ProductPurchaseV2 test marker must be present with
fopType TEST. Purchased/refunded units must have the expected CH billing
region; a missing region for pending/cancelled purchases is not positive
ownership evidence. Pending, cancelled, unacknowledged, acknowledged,
refunded and uncertain states remain distinct. The test correlation and
HMAC source identifier use independent domains; the former binds the
entire fixed test identity, including the enrolled installation. Test
observations have a distinct reader-local evidence brand, have no
production entitlement scope, and lose their verification status after
the lease. Neither production nor sandbox verification brands accept them.
The pre-existing production reader still rejects every test context.
A future server caller must authenticate the installation and consume a
one-use challenge before reading; this component does not itself provide
an HTTP admission boundary.

Synthetic local Node tests: 45 passed across the new reader tests and
existing purchase integration, restore, sandbox authority and production
paid delivery composition. This includes wrong product/option/region,
wrong correlation, non-test payment, lease expiration before and during
I/O, provider failure, production rejection, and the existing isolated
production receipt and restoration flow. No Google API calls, credentials,
new key, ledger mutation, deployment, app build or Play changes were made.
Reference: https://developers.google.com/android-publisher/api-ref/rest/v3/purchases.productsv2
and https://developer.android.com/google/play/billing/test.

Remaining source work before the single combined real-app checkout update:
authenticated test-only admission/replay protection, separate durable
test receipt and acknowledgement authority, scoped private archive
delivery, online recheck and offline registry/restore handling, and the
real Android billing port using live localized product details and the
matching test correlation. Preserve V5/V6 presentation and existing
installed free occasion. No test purchase, activation of the draft, real
entitlement or public launch until the combined flow is reviewed and
the no-charge test instrument is visible in the Play checkout.

### MO.6.17b — V6 accepted on phone; internal test purchase authority (2026-12-31)

The author confirmed switching the consumer Google Play country to
Switzerland, updating the already installed real M'ad'dono application to
V6 (1.0-internal-library-billing) from Google Play, and successfully opening
the previously downloaded free occasion while disconnected from the
internet. This is operator-reported in-place update/offline acceptance,
not new device telemetry. No uninstall, factory reset, free gate reopening,
real paid checkout, product activation or payout setup is needed here.
Keep occasion_379 and occasion-379-buy in Draft; V6 deliberately has no
live purchasing flow. Existing presentation, installed free 370 and local
installation registry remain the baseline.

Source-only work: `internal-test-purchase-authority.mjs` composes the
previous isolated real-app test reader with a dedicated P-256 test receipt
authority, a configuration-pinned, separately provisioned durable primary
test DB, and explicit admission/window functions. All tables are in the
new maddono_internal_test_v1 namespace; no production or fixture schema
is used. Source identifiers are HMACs, raw opaque purchase tokens are not
stored, and an already acknowledged token cannot create an initial owned
receipt without an earlier committed unacknowledged observation. The
fixed product/single-installation proof uses separate signed issue and
submission domains, token digest, random two-minute challenge, fresh nonce
and atomic durable one-use consumption. At most 512 challenges per lease;
the consumed rows remain for audit/replay prevention. No external reader
call before authenticated submission. Configuration pin rejects changing
the key, installation, source secret, lease or acknowledgement mode while
reusing a test DB. No automatic adoption, rekey or reset.

The server records confirmed test observations before considering the
official acknowledgement endpoint. READ_ONLY remains available, with
acknowledgement disabled unless explicitly approved and a separate
credential supplier and fixed transport are configured. The optional
adapter reserves a durable attempt after a second fresh test read, requires
the still-open window before POST, allows only the exact real app/product,
and re-reads Google after each attempt; POST success alone cannot grant.
A 30-second cooldown and per-source limit of eight attempts bound retries;
the finite lease and active host gate continue to apply. Refund/cancellation
are terminal for the exact source; an unrelated cancellation cannot revoke
an independently owned test source. Signed results use the independent
InternalTestEntitlementDecision/v1 domain, key ID
occasion-internal-test-entitlement-v1, TEST_OWNED/TEST_DENIED, test-only
identity, source ID, aggregate sequence, nonce and explicit lease expiry.
These cannot be interpreted as an ordinary production entitlement receipt.

`internal-test-purchase-http.mjs` is a source-only HTTP boundary with
exact HTTPS host, two test-only POST paths, explicit ingress budget
admission before parsing, existing bounded/duplicate-rejecting JSON parser,
no cached responses, and only fixed test states/decision wire. Neither
normal commerce nor download paths are exposed by this adapter. The trusted
deployment must later validate the actual separate test database ID,
installation admission, receipt public pin, secret/credential provisioning,
ingress budget and runtime/window; none are provisioned or deployed here.
The initial authority intentionally admits only the previously approved
installation. Same-key online recheck survives a server restart; actual
new-installation restore is not implemented by this stage, and must not
skip the original purchase correlation or key proof.

Local Node results: 59 passed (nine new authority/HTTP tests, seven prior
isolated reader tests and existing purchase, restoration, sandbox,
production paid composition and HTTP regression cases). Tested: exact
signed challenge and replay/refusal, durable commit before acknowledgement,
provider re-read, pending/invalid/payment context rejection, wrong key/DB
pin, lease/window closure, failures, bounded retry and lost HTTP response,
refund terminality, no unrelated cancellation denial, test-only signed wire
and isolation of routes. The positive cases used synthetic provider
responses, ephemeral test keys and a local SQLite implementation of atomic
batch, not Google Play, D1, R2 or live credentials. No cloud/Play writes,
new production entitlement, content release, native build, signed AAB or
app deployment in this checkpoint.
Official acknowledgement contract:
https://developers.google.com/android-publisher/api-ref/rest/v3/purchases.products/acknowledge

Next source milestone: integrate private exact-archive test grant and
signed checkout readiness, the accepted native Android billing/library
ports with the test receipt verifier and separate test cache, and the
server-owned scoped runtime/admission configuration. Do not upload an
intermediate app or activate the store item to test an incomplete flow.

### Exact paid test archive and checkout readiness (source checkpoint)

V6 remains the installed accepted baseline: the user confirmed the Swiss
Play profile, V6 Play update and offline reopening of previously downloaded
occasion 370. The store product remains a Swiss-only CHF 1 **draft**, not
approved for activation or a real charge. No additional Android candidate
is requested until the purchase and download flow is integrated.

The new internal-test-archive-delivery module requires the authentic
publisher review, the exact sequence-one compact catalog digest and the
existing content-addressed private 379 archive (76,775,490 bytes). It
derives the exact canonical target, never accepts an arbitrary object key
or URL, and deliberately cannot create a production publication-policy
brand. An explicitly approved operator can generate a finite pool of
120-second exact GET capabilities with the existing read signer; the
parent R2 secret does not enter the runtime pool. The pool is sensitive
and must be treated as a short-lived secret. Before issuing any readiness
or grant, a trusted host must independently stream the complete exact
private object and check size and SHA-256, with the current reviewed
catalog and bounded lease (at most 24 hours); the runtime capability must
have at least 30 seconds remaining. That readback is point-in-time, not
a proof of subsequent immutability. The Android installer must also
validate the signed catalog, exact archive digest and expanded content.
No real object was opened during this source checkpoint.

Purchase authority now optionally accepts only the branded verified
delivery policy, with its pool digest and readiness flag in the test DB
pin. It refuses the known production DB ID and both real publisher and
production receipt keys. Checkout readiness requires explicit separate
approval, acknowledgement capability, an admitted installation, a live
checkout-specific window, an exact current archive target and no
unacknowledged or acknowledged source in the test ledger. Readiness is
a 30-second signed observation (not a purchase guarantee); the client
must independently check Play inventory including pending purchases,
prevent concurrent billing launches, verify the test proof, and use
a licence tester/test payment instrument only. No live consumer checkout
is authorized by this source change.

Six exact test-only HTTP POST paths are supported when explicitly enabled:
purchase/challenge, purchase/reconcile, checkout-ready/challenge,
checkout-ready/check, download/challenge, download/grant, all under
/internal-test/v1/. The two new pairs default to disabled (HTTP 404);
all paths require the existing bounded admission and no-store handling.
Delivery challenge requests have publicKeySpki, target, requestNonce,
signature, plus tokenHash for DOWNLOAD. Submissions have the same
identity and target, challenge and signature, plus token for DOWNLOAD
(instead of tokenHash). Checkout uses 64 zero hex digits as its token
digest. Both share the durable global nonce budget and one-use challenge
storage, with the distinct InternalTestDeliveryIssue/v1 and
InternalTestDeliveryRequest/v1 signature domains. Their ordered LF-separated
ASCII fields are the usual test identity fields (kind, store app, product,
option, package, occasion, entitlement, region, installation fingerprint),
operation, eight canonical targetParts from paid-download.mjs, nonce,
token digest and (submission only) challenge. There is no trailing LF.
The response domains InternalTestCheckoutReady/v1 and
InternalTestDownloadGrant/v1 use the same dedicated test key ID but
cannot be verified as an entitlement or ordinary production decision.
The hex-encoded signed readiness payload fields are version "1", test
identity, exact targetParts, request nonce, issuedAtMs, expiresAtMs.
Grant payload fields are version "1", test identity, targetParts, sourceId,
decision sequence, request nonce, SHA-256 of exact returned URL, issuedAtMs,
expiresAtMs. Each signature input prefixes its domain and key ID followed
by LF and payload. Response is TEST_CHECKOUT_READY/testReady (proof)
or TEST_DOWNLOAD_GRANTED/testGrant (target, url, expiresAtMs, proof);
refused requests contain no URL or credential.

The download path performs an independently fresh test-only
Google Play provider read after consuming the signed challenge. It
requires an existing committed ACK source and aggregate TEST_OWNED;
it cannot acknowledge, create ownership or accept a production token.
Cancellation/refund can revoke the source, and stale ACK cannot revive
it. An already issued short GET URL cannot be recalled until expiry.
The client must authenticate the grant fields and check the exact signed
catalog before using it; ordinary production receipt/cache semantics
are unchanged.

Local verification: all 103 Node service tests passed, including 62
selected purchase/restoration/HTTP integration tests and three new
archive/readiness/delivery tests. Synthetic positive coverage uses an
ephemeral publisher only in a disposable copied module tree and synthetic
archive bytes and provider responses, with atomic local SQLite batches.
Coverage includes invalid archive/target/capability, readiness gate and
owned-source refusal, changed signed request, replay, pre-purchase,
acknowledgement and fresh grant, wrong/unbound token, refund and stale
ACK, catalog invalidation, disabled paths and lease expiry. No live Play
API call, real archive access, new entitlement, D1/R2/cloud change,
product activation, build or deployment.

Remaining work: native one-time product checkout with test proof
verification, an isolated local receipt/cache and the existing strict
archive installer; then the actual scoped runtime, operator capability
provisioning, test DB/identity and credential admission; new-installation
restore needs its own reviewed binding (same-key recheck already exists).
A real Google Play licence-test transaction and downloaded 379 offline
acceptance still remain. Do not open the production gate or upload an
intermediate build.


### Complimentary permanent occasion access — additional release requirement

The owner requested a way to grant collaborators free permanent access to
selected paid occasions, and to access the entire authored library without
paying for it personally. This is a requirement for delivery, not yet an
implemented entitlement mechanism or approval to open a gate. Preserve the
previous no-mandatory-separate-account decision for ordinary customers.

Preferred first release mechanism: official Google Play one-time-product
promo codes for individual selected occasions, including the owner's own
initial access. A code is single-use and its redemption period is finite;
after successful verified acquisition of a non-consumable product the
app must provide the same permanent, restorable, offline-capable right
as ordinary purchase, not a subscription or temporary receipt. Google
requires an active Buy option for promo-code creation/redemption. Support
purchases redeemed outside the app through reviewed provider verification
and secure restore/association; do not weaken the existing installation
correlation checks, fabricate purchases, consume non-consumables, or
interpret a missing correlation as an automatic entitlement. Test
redemption, reuse rejection, reconciliation, reinstall/restore, separate
occasion scope and offline reading. No actual activation or promotion
creation now. Official references:
https://support.google.com/googleplay/android-developer/answer/6321495
https://developer.android.com/google/play/billing/promo

For the longer-term owner workflow, investigate a distinct, authenticated
and audited owner-only administrative complimentary grant (all published
occasions, including future ones) and per-occasion collaborator grants if
needed. This would avoid repeated owner redemptions, but requires explicit
review of store policy, installation recovery, issuer identity and grant
authority, revocation and cross-platform semantics before implementation.
Never authorize from a client email string, a hardcoded password, a
public shared code, a price override, or the licence-tester list. No
alternate payment route. Keep complimentary grants distinguishable from
real sales and do not alter the public price. For launch, use the official
promo-code path unless a separately reviewed owner grant is ready.

### Held next real-app native paid-test adapters (source-only)

V6 remains installed and the existing downloaded free 370 remains untouched.
The next candidate now has a separate Android internal-test client and
signed-proof verifier for exactly 379, product occasion_379, regular Buy
option occasion-379-buy and temporary CHF 1.00. The client signs the six
isolated challenge/submit routes with the existing installation key,
requires the independently pinned test verification key and lease, and
validates exact target, decision sequence/source, request nonce and short
GET capability before handing it to the existing strict archive stager.
It cannot convert test-only decisions into production entitlement objects.
The isolated attempt marker and Android no-backup receipt cache + distinct
AndroidKeyStore ordering markers preserve fail-closed state across normal
process restarts; a partial write, changed identity, denial, stale proof or
expired lease cannot be treated as new ownership. This is temporary test
access, not the final permanent offline customer entitlement; the local
wall clock and OS are not a hardware-backed trusted clock. Allow up to five
seconds of issuance-time clock skew but never extend a signed expiry.
The SDK adapter requires one fresh exact price and empty inventory,
explicit foreground checkout and a signed short readiness statement,
with the distinct internal-test account correlation and durable reservation.
Only fresh native inventory enters server reconciliation; no SDK consume,
acknowledge or callback-derived ownership. The operator must see the
Google test payment instrument and cancel otherwise.

The source-only Android paid port now composes the local test verifier,
receipt cache, price/inventory/checkout and exact R2 staging. No runtime
or release launcher calls it. Its eventual serialized owner must check
the current authenticated catalog and access on reader/media reopening,
and recheck canCommit just before guarded install publication. No
production/free route is opened, no credentials/pins/lease are provisioned,
no product activated and no version built, signed, or uploaded here.

Validation performed: 103 existing Node commerce service tests passed;
3 new Node golden-vector tests passed against the Kotlin fixtures (request
hashes, correlation and synthetic ECDSA signed receipt/readiness/grant
payloads). No genuine receipt or usable R2 capability in fixtures. The
new Kotlin Android host test also covers expiry, tamper, scope and cache
floor ordering/partial write, but has NOT been compiled or executed in
this environment (no Android SDK/Kotlin toolchain). Required next: wire
the test port to the existing reader/management owner with dedicated
test-only configuration and deployment/admission, keep installed 370
and the closed primary gate intact, then run native compile and host
tests before preparing a single combined candidate. Do not upload this
source checkpoint or activate the draft product yet. Gift redemption and
permanent production restore remain separate release acceptance items.

### Held real-library paid-test composition (source-only)

The existing real Android library runtime and management dialog now have an
explicit opt-in isolated test port. The ordinary V4–V6 entrypoint remains
unchanged. The proposed V7 factory `openInternalPaidLibraryReader` accepts
only the observed tester installation, unchanged reviewed Play signer and
version 7, the existing production package, a separately supplied public
test receipt key/pin and finite lease. It selects the dedicated proposed
host `syriac-occasion-library-paid-test-879756913301.europe-west1.run.app`,
which is NOT deployed yet. No real key/pin or lease is provided here.
The factory deliberately has no default, no new enrollment, and no
alternate application identity. V7's release launcher has NOT been wired
to this factory yet; the later guarded launch/build must supply the
reviewed deployment's public configuration and the current activity.

The actual retained reader, same catalog history, registry and snapshot
storage participate in this mode. V6 and its saved free 370 are preserved.
Free history/read access remains separate, including after the test lease
expires; new free acquisitions are refused because the previous free gate
and temporary host were retired. Only exact authenticated paid 379 can
take the test path. The usual paid coordinator, signed production
entitlement decisions, restore and ordinary paid grant are not consulted.
The shared rights gate checks the isolated receipt at reader and media
opening; the guarded installer rechecks exact target, scope, archive hash,
size and owned access just before publication. The port does not reacquire
the catalog owner's lock during this final check. Expiry blocks further
guarded reads and media resolutions, but cannot withdraw a URI or bytes
already delivered or guarantee a hardware-trusted clock. The test receipt
is deliberately NOT a permanent paid entitlement.

Management offers an explicit test checkout only while an exact active
test scope is eligible, queries the native price, requires a second user
confirmation, and performs at most one fresh RECHECK after checkout
invocation. It never automatically opens checkout again. All supported UI
languages warn against actual payment. Primary gate, ordinary paid
authority, production ledger, archive/catalog and active V6 remain
unchanged. The product remains a CHF 1 draft restricted to CH; no Play
write or actual purchase was performed at this checkpoint.

Validation: 103 Node commerce service tests passed, and 19 Node/Java
source-contract, synthetic native wire and retained V4–V6 checks passed
(3 new source checks, 3 wire vectors, 13 existing build/signing checks).
Added a real installer/reader Kotlin host test with synthetic snapshots
for free preservation, no ordinary coordinator, denial before staging,
lease expiry before guarded publication, successful staging and later
reader/media denial without deleting registered files. This new test and
the actual Android compile have NOT run: the current executor does not
have the Android SDK/Gradle/Kotlin toolchain. These are mandatory before
V7 is prepared. Next: complete bounded test-host deployment and exact
operator configuration, wire the V7 release launcher and guarded compile
target, run native checks, then prepare ONE in-place real-app bundle.
Do not activate the draft, build/sign/upload this checkpoint, reopen the
primary gate, or transition temporary test rights to permanent rights.
Permanent ownership, restore and gifts/promo codes are still separate
release acceptance items.

### V7 isolated launch and durable test host (source checkpoint)

V7 now has an explicit release launcher, using the existing real reader
and a foreground activity for Google Play's checkout UI. V6 remains
unchanged. A guarded V7 bundle requires the exact seven-line public config
from the isolated host, its SHA-256, an independent P-256 receipt key pin,
the existing installation subject and a finite test lease. No private
receipt key, R2 parent credential or purchase token belongs in an APK.

The separate paid-test host implementation uses a single private GCS
object, containing a test-only SQLite state, with generation-conditional
writes. Each operation durably commits before returning; acknowledgement
is only allowed after a recorded verified test observation is persisted.
There is no bridge to the primary D1 ledger. Host access is limited to
the enrolled tester, occasion 379 and a maximum 24-hour lease. The
operator deploy tool is source-only and has NOT been executed against
Google Cloud. It is designed to create a dedicated identity, finite
conditional grants, private ledger/config, and isolated Cloud Run
service. It does NOT activate the draft product or perform Play purchases.
The operator can close the exact test service ingress using its retained
receipt and `--close`; conditional IAM grants also expire. Evidence and
test resources remain retained pending separately reviewed cleanup.

Validation on the local source mirror: 122 tests passed, zero failed
(107 commerce service tests and 15 V6/V7/native wire/source/composition
checks), including durable test ledger restart and write failure, router
isolation, public config validation and service configuration/source
closure. The cloud deployment command was syntax checked, not executed.
Actual Android native host tests and Kotlin release compilation still
require the Windows Android toolchain. First operator action is only
`tools/occasion-production/Check-HeldRealAppV7.ps1`; no install, bundle,
signing, cloud or Play write. After native checks pass, review/deploy the
isolated service and prepare one audited V7 bundle from preserved V6.
Do not activate the draft before the checkout path is ready and the
licence tester/test payment method are confirmed. The CHF 1 price is
temporary. No paid production admission or permanent ownership is
established here; restore/gifts and final production launch remain
separate acceptance items.

### V7 native-test correction: synchronous media access

The first actual Windows native run completed 148 host tests, 147 passed.
The single failure was `isolatedPaidRightsGuardActualReaderAndPublicationWithoutProductionCoordinator`
at the former line 327: an existing synchronous media lease still returned
a URI when isolated paid access expired. The earlier tests of archive
publication and installed session access in that test had reached this
assertion successfully. This exposed a real missing check in the native
media bridge, not a Gradle issue or an incorrect assertion.

The bridge now captures the authenticated exact isolated-paid scope/target
under the catalog lock and synchronously consults live local test receipt
and installation state before and after resolving every new URI.
An atomic identity token invalidates a captured paid target on catalog
mutation or disable. No coroutine blocking or production coordinator is
introduced in this callback. Ordinary/free media keep their existing
lifetime fence; owner retirement and stopping existing playback remain
required (already delivered URI/bytes are not revoked by this check).
The original regression is retained and extended to cover denial before
lookup, expiry during lookup, no URI resolver invocation after expiry,
free media availability, and invalidation on catalog disable.

This is a source correction with static contract checks, not a claim of
a successful rerun on the Windows Android toolchain. Run the same V7 native
check again; no bundle, key operation, Play write or cloud deployment is
authorized by this correction. Keep the paid product draft and main gate
closed until native acceptance and subsequent isolated candidate review.

### V7 native acceptance and held release packaging

Operator Windows result for the corrected source checkpoint
`abf921784166485227ea099ca3638c309670c612`: Android host tests completed
successfully (the previously failing 148-test suite), then
`:androidApp:compileReleaseKotlin` completed successfully. Operator
reported the exact terminal marker `MADDONO V7 NATIVE TESTS AND RELEASE
KOTLIN VERIFIED / NO APK AAB SIGNING OR CLOUD CHANGE`.

The new V7 release tools pin this tested platform tree (any platform
diff from the accepted commit stops both build and signing), exact
retained unsigned V6 SHA-256
`fd71fa3c3d15c3f70731af44e9a6827130685bd168b8178064dd2d8b5012955b`
(15437341 bytes), the original accepted parchment, and the exact
canonical, time-limited seven-line public config downloaded from the
new dedicated host. The Java binary audit independently verifies the
version-only manifest delta, exact prior non-DEX entries except reviewed
VCS/profile changes, the new public config, the real paid startup/port
classes and Integrity/Billing dependencies. The local signing tool
repeats the binary and payload checks, uses the existing pinned upload
certificate, and independently verifies every signed payload entry.
No signing key/password or server private config is transferred.
The synthetic Java public-config and manifest comparator test and
source checks pass; these release tools have not yet been run with
the user's actual V6/V7 artifacts or Windows PowerShell.

Next operator action is the existing interactive Cloud Shell command
`node tools/occasion-production/deploy-internal-paid-test.mjs`. It
rechecks the prior retirement, exact production project, private
authority and isolated inventory before confirmation, then rehearses
the local ledger seed and static source before any cloud writes.
It creates one independent paid test host and ledger with expiring
scoped privileges, no production gate/D1/R2/Worker write, no Play API
purchase or activation. Cloud usage may incur charges. On STOP preserve
the receipt and do not retry writes blindly. When ready, download ONLY
`$HOME/.syriac-occasion-production-v1/internal-paid-test-v1/maddono-internal-paid.properties`.
Record the public config SHA-256 and expiry; build via
`Build-HeldRealAppInternalV7.ps1 -PublicConfigPath <downloaded-path>
-PublicConfigSha256 <printed-pin>`, audit the result, and sign with
`Sign-HeldRealAppV7.ps1`. Publish only to the existing internal track.
Do not activate the product before the tester is on V7 and the reviewed
test-payment path is ready. The lease is deliberately short (23 hours
from configuration generation); if it expires, do not use stale config
or extend it blindly. Permanent ownership, restore, gifts and actual
sale readiness remain separate.

### V7 retained host startup recovery (31 December 2026)

Operator readback confirmed the dedicated identity, ledger seed and sole test
secret exist; receipt status DEPLOYING, no service UID or public config
recorded. Exact original Cloud Run revision
`syriac-occasion-library-paid-test-test-v1` exists without a ready revision;
its Ready/ConfigurationsReady/RoutesReady conditions report
HealthCheckContainerError and the container logged only its generic startup
refusal. Therefore do not repeat the first-run command or increase access.
The actual failing initialization phase was not identifiable from those
logs.

The guarded `deploy-internal-paid-test.mjs --resume` reopens the retained
private secret in memory only, verifies the configuration against all three
receipt pins and the original expiry, exact account, two roles, provider
grants, private ledger and unchanged production baseline. It permits only the
operator-observed first failed private revision to be replaced by one
`test-v2` revision of the same service, never recreating any existing
resources or extending the lease. No Play or production mutation. An
exclusive recovery lock and checks for concurrent processes protect the
retained state. If the secret access binding had not been completed, only
the original exact conditional grant may be completed after confirmation.
A READY private existing revision can be verified and completed without
redeployment. An unready recovery revision is not retried automatically.
The updated process logs fixed safe startup phases (no provider bodies,
signed URLs or credentials); private gcloud deployment failure diagnostics
are retained under the existing receipt directory. The first full staged
host integration rehearsal with synthetic catalog/bytes, actual SQLite
adapter, and simulated R2/metadata/IAM/GCS HTTPS passed. Live cloud startup
has not yet been validated; recovery is a bounded attempt, not proof that
the cause has been repaired. Preserve both revisions and receipts.

Run in the existing Cloud Shell checkout after fetching this recovery commit,
with terminal recording (`script -q -e -c`) and private file permissions.
Confirm exactly `RESUME MADDONO INTERNAL PAID TEST` if all preflight checks
pass. If STOP appears, preserve logs, do not run again. Only download the
public properties after the original READY marker appears.

### V7 ready recovery revision: retain instead of redeploy

Operator verified `test-v2` is both latest created and latest ready revision,
Ready/ConfigurationsReady/RoutesReady are all True, traffic 100% to test-v2,
and the service remains private. The original service configuration check
refused the update because Cloud Run preserved an extra, unmounted volume
definition from test-v1. Both volume definitions reference the identical
existing test-only secret, version 1, path config.json. Only the new volume
is mounted, at the exact approved path. No additional secret or mount was
created. The updated verifier allows precisely this duplicate definition for
the exact recovery revision only; it still refuses an extra mount, distinct
secret/version/path, duplicate name, extra third volume, wrong config pin, or
any production authority delta. The live service was not modified to remove
the unused definition; no deployment is required. Existing receipt remains
DEPLOYING until authenticated readiness and signed-request refusal, final
test-only activation, and exact public config export all succeed. The resume
command must report PRIVATE_READY, never trigger a new deployment. Per-field
safe mismatch names and progress markers make any future stop diagnosable.
