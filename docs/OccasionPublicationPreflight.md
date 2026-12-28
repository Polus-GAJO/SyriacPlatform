# Occasions — real-content publication preflight

Date: 2026-12-26. Branch: feature/occasions-library.
Accepted reader source: 30258597d682228e24f3969e0eaa22b41d82874a.

## What is already accepted

- Shared synthetic network path: Google Play license-tester purchase,
  acknowledgement, private R2 delivery and offline preservation; temporary
  order-management permission removed by the operator.
- Actual Occasions reader surface: free synthetic rite install, opening
  from its index, and persistence after offline restart reported by operator.
- Actual author-content archive/package pipeline previously tested with
  local previews and a private sandbox R2 candidate. No production publication
  follows from those tests.

## Next: select author-owned release candidates

Keep D:\SyriacPlatform-Occasions as the isolated code worktree.
Existing author exports are locally generated, not committed; the Access
exporter may still place them in D:\SyriacPlatform\author-database\exports.
Read the latter without switching its branch or touching the Shhimo app.

Optional inventory on Windows (no Gradle, installation, cloud, or writes):

```powershell
.\tools\Get-OccasionPublicationInventory.ps1 -SourceRoot D:\SyriacPlatform
```

The inventory counts selected CSV paths and reads only the Occasion identity
row. It reports candidate OccN/title/source-file presence, not media coverage,
export freshness, publishing permission, completed package validation, or
any price/entitlement. It ignores other folders and refuses symlink/junction
inputs. Missing exports can be regenerated in Access separately when needed.
Do not copy all author exports or media into GitHub.

Author chooses the initial actual occasions, their free/paid classification,
display order, and confirms the corresponding texts, translations and media
are approved for the intended distribution. Do not infer pricing or expose
unapproved content. A small initial pair (one free, one paid) is suggested
only for a local preparation checkpoint; neither is automatically published.

## Subsequent release preparation gates

1. Build a separate author-only candidate for the chosen export(s) with media.
   The existing builder emits org.syriacplatform.preview.occasion<OccN>.
   A dedicated reviewed publication build configuration must use stable real
   package identity, not merely relabel an unsigned SANDBOX catalog. Keep
   the existing preview pipeline unchanged. Verify complete package,
   manifest, content fingerprint, archive hash and exact read-back.
2. Review permanent package/entitlement/store product/purchase-option mapping
   and release history, including any withdrawn identities. Review prices
   separately; no product or entitlement is created by inventory.
3. Before any real delivery, independently approve production publisher
   identity/pins, service identities, private archive namespace, deployment
   targets and server catalog bindings. Existing test keys, D1, R2 objects,
   receipts, checkout permissions and apps must not be used as real authority.
4. Before enabling paid production access, verify legitimate account-free
   recovery across installations, refund/cancellation handling,
   reader/search/playback retirement, and ordinary app regression; review
   content rights and operational costs. No deployment, new purchase,
   app publication, permission changes or merge are implied by this plan.

iOS remains a separate later integration. The Shhimo branch is untouched.

## Author inventory and candidate selection

The operator reported four actual occasions already available in the app:
OccN 370 and 379 are nearly complete; 378 and 380 are smaller, with less
complete information. These are operator-reported source/content readiness,
not verified export completeness or rights. Recommend starting local
publication preparation with 370 and 379, subject to the author's choice of
free versus paid and review of the content. Keep 378 and 380 available for
future preparation; no change to the existing local preview.

The inventory script's first revision contained a corrupted regex line and
duplicated remainder due to a source-edit substitution error. It failed at
PowerShell parse time, before reading or changing any user data. The corrected
script restores one complete loop. No need for the operator to repeat the
optional inventory to identify these four occasions. Windows execution has
not yet been verified.

## Author approval and local draft build

The operator originally approved 370 as PAID and 379 as FREE for initial preparation,
with the possibility of changing that choice later. This original proposal was
superseded by the author after the translation inventory (see MO.6.5 below). The separate
`tools/OccasionPublicationDraftPlan.json` is a local proposal, not a catalog
or price/store binding. Content identity and ZIP bytes do not depend on that
file. The published catalog contract currently refuses access-type migration:
after a real release, changes require a separate policy that preserves
previously granted rights and avoids invalidating legitimate purchases.

Proposed stable real-content package IDs are
`org.syriacplatform.occasion370` and `org.syriacplatform.occasion379`. These
are for local draft review only; final deployment identity and SKU review
still require approval. The separate build configuration uses authored titles,
existing media and traceability code, and leaves the normal preview identities
unchanged. No author content is checked into GitHub.

Run from the separate Occasions worktree:

```powershell
.\tools\Prepare-OccasionPublicationDrafts.ps1 -SourceRoot D:\SyriacPlatform
```

It reads local author exports in the primary checkout without switching it,
uses the existing author media-root config (or explicit -MediaLibraryRoot),
runs buildtools tests, builds both packages under a distinct new
`buildtools/build/publication-drafts/<runId>` directory, and invokes one
Android host test to ZIP, hash, install and reopen both under isolated,
ephemeral SANDBOX validation. The temporary signed catalog treats both as
local test-accessible only to validate package contents; no key, catalog,
receipt, or actual entitlement is retained. The verified artifacts report
is deliberately not a deployable catalog. The script independently checks
retained archive lengths/SHA-256 before success. No APK, no install, no
Cloud Run/D1/R2/Play access, no upload or production content publication.
A failed run is not overwritten. A fresh build is required for an incomplete
package build; a completed package build may be resumed for archive verification
only when its run has both packages and no verified output directory.
The author must still review completeness and licensing before publication.

The new local build/test paths have been statically reviewed but not executed
on Windows or on Android by the agent. The operator should return the short
final DRAFT lines or the first failure. Do not send the actual archive or
private author data into chat.

### Isolated worktree build correction

The operator's first local draft build (77d26cf) compiled the builder and
test sources successfully. Of 223 tests, 222 passed and one failed at
Occasion2PackageBuilderTest.kt:23, which asserts existence of the untracked
local export `author-database/exports/occasion-2` in the isolated worktree.
The failure occurred before the actual 370/379 draft build and is not a
failure of those packages. For the explicit guarded publication-draft run,
exclude **only** that legacy local OccN 2 integration test, retaining all
other buildtools tests (including the authored media/publication draft
test), the actual 370 and 379 builds and the remote archive host test.
Ordinary buildtools:test still has its original selection. No test assertion
is weakened and no real export is copied or fabricated. Windows rerun and
actual archive verification remain pending.

### Draft package build passed; verifier compilation correction

Operator run `540eedf6267c4fab89ac7c411e898742` (8179524): BUILD SUCCESSFUL
in 17s for buildtools tests (legacy OccN 2 excluded) and both actual author
draft builds. OccN 370: 1 prayer, 17 items, 32 declared media assets; OccN
379: 1 prayer, 23 items, 43 declared media assets. These are source-package
counts, not verified archive inventory or editorial completeness. The
subsequent Android host test compilation failed on `Files.writeString` in
the newly added metadata report writer. Replace it with the already used
`Files.write` + UTF-8 bytes and CREATE_NEW. No archive verification ran;
the complete source packages remain available.

The script now accepts a separate resume parameter set which runs only the
archive host test and independent retained ZIP checks, without reading
author exports, rebuilding either package or overwriting an existing verified
directory. Use the exact run ID:

```powershell
.\tools\Prepare-OccasionPublicationDrafts.ps1 -ResumeRunId 540eedf6267c4fab89ac7c411e898742
```

The repaired Android host test and PowerShell resume still require operator
execution. No cloud actions or app installation.

## Verified local draft archive checkpoint

The operator reported BUILD SUCCESSFUL for the resumed archive verification
on 2026-12-26, with both actual archives verified and retained locally.
The exact anchors for this run are (access column is the superseded original proposal):

| OccN | Proposed access | Archive bytes | Media files | SHA-256 |
| --- | --- | ---: | ---: | --- |
| 370 | PAID | 51789439 | 32 | 90d2eac5777dedaed428e6fa388c56ab6d1f280cba68d9c328ed341e98cde572 |
| 379 | FREE | 100077586 | 43 | 5bf017205fda3d5b2b2227cfed831ff26b1ed9555de524ff1c9c30df2e0e6c31 |

Run: `540eedf6267c4fab89ac7c411e898742`. No upload, APK installation,
purchase or production entitlement took place. The agent did not receive
or independently inspect the actual author ZIPs; this checkpoint records
the operator's successful report.

### Unsigned local catalog review

From the isolated Occasions worktree, run:

```powershell
node .\tools\prepare-occasion-catalog-draft.mjs
```

This reads the retained report and the two exact verified ZIPs, checks
lengths, hashes, package identity, titles, compatibility, content versions,
file inventory and expanded sizes, then writes one new
`catalog-review/unsigned-publication-review.json` beside the verified
archives. It refuses mismatched input or an existing output directory.
There is no rebuild, upload, signing, Play API call, purchase or app install.
The review wrapper is not a deployable signed catalog.

Historical original mapping (now superseded), for review only: store app ID `org.syriacplatform`,
370 package `org.syriacplatform.occasion370`, entitlement `occasion-370`,
product `occasion_370`, purchase option `occasion-370-buy`;
379 package `org.syriacplatform.occasion379`, entitlement `occasion-379`,
no store product. Proposed display order 370 then 379, initial release
numbers and catalog sequence 1. Neither price nor registration is implied.
Author approval of final app identity, product bindings, display order,
content rights and release history remains required before any production
signing or deployment. Existing production history must be reconciled first.
The existing synthetic commerce authorities are not production authorities.

Agent validation: four Node tests passed using synthetic archives,
including tamper and mismatched report rejection, free/paid resolver
mapping, and stable package identities when the proposed access changes.
A separate synthetic Java ZipOutputStream round-trip also passed.
Actual Windows archive review remains to be executed by the operator.
No change to Shhimo or its branch.

### Operator acceptance — unsigned catalog review

The operator reported the exact expected successful marker on 2026-12-26:
`CATALOG REVIEW READY / EXACT ARCHIVES VERIFIED / NO SIGNATURE OR UPLOAD / NO PURCHASE`.
The retained local review is
`buildtools/build/publication-drafts/540eedf6267c4fab89ac7c411e898742/catalog-review/unsigned-publication-review.json`.
The tool matched both archive byte sizes and accepted the reported SHA-256
anchors, actual metadata and original proposed catalog/store binding. The
old review has OccN 370 PAID, product `occasion_370`; OccN 379 FREE, no product.
This original access mapping is superseded; do not use it for a release.
This establishes local package/catalog preparation, not distribution rights,
an authenticated publisher, or a live store offering. No rerun of the draft
builder, review tool, or successful synthetic checkout is requested.

## Production transition — remaining gates, not deployment authorization

Keep the currently approved account-free, non-consumable model; the signed
installation receipt must not become a permanent restriction to one device.
The current service reader checks the original installation-derived purchase
correlation (`google-play-read.mjs`); the ledger scopes each source to the
original installation (`occasion-ledger.mjs`, `commerce-sql.mjs`).
That deliberately strict proof is sufficient for the accepted single-install
fixture, not legitimate recovery on a second installation. Do not simply
remove correlation checks or allow unverified client claims. Design and test
purchase-source ownership independent of installation, authorization to issue
a new installation-bound license on independently verified store evidence,
and refund/revocation reconciliation across all authorized installations.
The existing Android reader device fixture has a FREE-only native media
resolver; paid media and the real lifecycle binding still require production
integration. These are implementation gates, not a reason to repeat the
successful one-device fixture purchase.

The next stages can be prepared locally, without switching the normal Shhimo
checkout:
1. Obtain author acceptance of the proposed permanent product/package/app
   identity and display order, and clearance of the exact author archives
   for their proposed free/paid distribution (including media and translations).
   Confirm a first release/no conflicting production history. Price and
   eventual store availability are a separate decision.
2. Prepare a dedicated offline production publisher key and public pin,
   independent of all existing fixture and Play upload keys; confirm
   encrypted private-key backup/recovery before reliance on the key. Bind
   the exact catalog signing input to PRODUCTION and a reserved key ID,
   and verify the signed payload with the real catalog contract. No key
   or signing material in Git, client, chat or log. Separate the content
   publisher key from the future entitlement authority key.
3. Prepare isolated production resource configuration and a guarded free
   distribution path before enabling sales. Keep the archives private.
   Review costs, actual app identity and server access before any cloud
   write. A paid entry in catalog metadata does not authorize checkout
   or a paid download; keep both disabled until the remaining gates pass.
4. Complete store-backed restoration/reconciliation and paid reader/media
   integration with regression coverage. Only then consider a controlled
   internal release, followed by separately approved production publication.
   Preserve offline access, manual updates, and existing rights.

No production trust, payment, upload, permission or cloud change is
authorized by this checkpoint. Existing synthetic resources remain separate.

### Author clarification — rights and app-only use

The author reported that the Syriac liturgical source texts derive from old
liturgical books with no continuing copyright protection, and that text
typesetting, musical transcriptions and recordings are his own work. Some
English translations are by Sebastian Brock; at this earlier checkpoint
his distribution permission had not yet been confirmed (see the later
author clarification and release hold). This is the author's description, not an independent
work-by-work legal determination. Do not assume that author attribution,
a FREE occasion, a source database's IsPublished flag, or possession of an
export constitutes permission to redistribute third-party translations.
Retain them in the private author database and local previews. Before real
publication, identify and review the applicable English translations and
include them only with a recorded lawful basis appropriate to the intended
distribution; otherwise omit them from the publication-specific build.
Other unclear third-party materials, if identified, require the same review.
Do not delete or edit original exports, and do not alter Shhimo.

The accepted draft ZIPs/catalog are still local REVIEW ONLY. In particular
do not sign, upload, or mark the exact current archives as cleared on the
basis of this clarification. If any translation or media is omitted, build
new release candidates, verify package and archive fingerprints, and prepare
a new catalog referencing the new exact bytes. Existing draft records remain
unchanged. At the source stage, `TranslationSource` has translation ID,
language ID, translator, source and review status, and the published-link
index has explicit canonical links. The package-side translation model
contains only language and content. Use the source-level identifiers and
provenance for a future release-specific approval/filter; do not attempt
to reliably infer authorship from packaged text or blanket-remove an
entire language. This clarification does not resolve the separate proposed
permanent app/product identity and production-history gate.

### App-only content access policy

The author expressly wants his personal work usable inside the application,
not freely reusable or transferable outside it. This applies to free and
paid Occasions. Payment grants access to that Occasion in the app, not
copyright ownership or a general redistribution licence. The user's
account-free restoration and indefinite offline use policies remain
unchanged. Distinguish the underlying public-domain liturgical texts from
the author's protected editorial work, notation, recordings and other
protectable contributions; do not claim exclusive rights over the old
texts themselves or prohibit uses that applicable law permits.

Production requirements:
- Keep all distributed ZIPs in private R2, including free packages. No public
  permanent object URLs, exposed raw storage credentials, or content export
  endpoint. Deliver exact signed-catalog artifacts via controlled temporary
  transfer, with paid deliveries additionally authorized by validated store
  ownership and installation proof. A temporary download capability alone
  is not DRM.
- Keep installed content, temporary archives and ownership material inside
  app-controlled private storage. Exclude them from transferable backups;
  allow legitimate restoration/re-download in the app, not transfer of
  private package/license files. The ordinary main Android manifest currently
  has allowBackup=true; review release-specific backup exclusions and the
  production build, rather than changing all existing app/preview behavior.
- Use internal reader/audio/notation playback and the already reviewed
  entitlement/media-lifetime boundaries. Do not expose shared file chooser,
  export/share/print actions or public content-provider access for protected
  source materials. Audit existing production UI and Android/iOS components,
  and verify these restrictions without breaking offline reading, playback,
  ordinary accessibility or favorites. Preserve private author tooling.
- Add a short copyright and permitted-use notice identifying Jalal Polus
  Gajo's contributions and reserving applicable rights, with relevant
  third-party attribution/required licence terms. Draft wording and placement
  need author review. No blanket ownership statement for public-domain
  liturgical works.
- No absolute extraction prevention: app-private storage and installation
  signatures protect normal access, not a compromised/rooted device, external
  audio recording or screenshots; encryption/secure display controls can
  add friction but need separate necessity, accessibility and performance
  review. Do not add blanket screenshot blocking or disruptive DRM by default
  without the author's review. Offline use must not require periodic online
  validation solely to deter copying.

This is a documented author requirement and proposed technical enforcement
plan. Existing sandbox success does not establish all these safeguards in the
actual production app. No app code, source content, keys, cloud resources,
prices, store products or real publication were changed by this update.

References:
- Swiss Federal Institute of Intellectual Property: copyright on the internet
  (https://www.ige.ch/en/protecting-your-ip/copyright/using-a-work/copyright-on-the-internet)
  and exploitation rights
  (https://www.ige.ch/en/protecting-your-ip/copyright/protecting-a-work/the-tangible-benefits).
- Android app-specific storage guidance
  (https://developer.android.com/training/data-storage/use-cases).

## Dedicated offline content publisher key preparation

After the author confirmed the app-only distribution policy and asked to
continue, prepare only a new **content publisher** identity. This is separate
from the Google Play bundle upload/signing identity, the installation key,
and the eventual online entitlement authority. It does not depend on the
unresolved third-party translations, SKU approval, production catalog
history, or price, and must not authorize any actual content distribution.

Run on the author's Windows machine from the isolated Occasions worktree:

```powershell
.\tools\Initialize-OccasionProductionPublisher.ps1
```

The operator explicitly confirms CREATE OCCASION PUBLISHER KEY. The script
uses the installed JDK's interactive keytool to generate a new reserved
P-256 key in an encrypted PKCS12 keystore under
`%LOCALAPPDATA%\SyriacPlatform\OccasionProductionPublisher-v1`.
Choose a new strong password and keep it securely outside the repository,
scripts, chat and command line. Enter it at the interactive keytool prompts
and once again at the Java helper's hidden console prompt. Never send the
private key or password. Do not reuse any existing fixture or Play upload
key/password. No keys are embedded in the app, built, or uploaded.
The public pin file is
`occasion-production-publisher-v1-public.json` (SPKI hex plus SHA-256).
The helper checks the exact reserved certificate identity, single private
key entry, P-256 parameters, self-signature and possession via a random
domain-separated proof. It does NOT sign a catalog. Its public pin is
marked productionTrustEnabled=false. No trust configuration is activated.

Refuse an existing key/pin rather than replacing it; if the key was created
but the public pin was not exported, preserve the file and, after reviewing
the failure, use the narrowly scoped `-ResumePublicPin` command. Do not
auto-generate a second key. Retain the encrypted keystore and verify an
identical encrypted backup in a separate secure location, preferably
offline, before relying on this identity. Keep the password separately.
Do not copy to Git, Cloud Shell, email, a shared folder, or any app assets.
The provisioning script does not confirm backup completion. Only the public
pin/fingerprint may later be provided for reviewed app trust configuration.

Expected last marker:
`PRODUCTION CONTENT PUBLISHER KEY PREPARED / NO CATALOG SIGNED / NO CLOUD WRITE / BACKUP NOT YET CONFIRMED`.
Report the marker and public SPKI digest only, never keystore or secret.
No archive rebuild, Gradle, phone, cloud service, Play Console or purchase
is required. The local author machine is the only place this production
candidate key should be generated. Confirm the original key and backup
before activating the pin or signing any real catalog.

Agent verification: using throwaway synthetic PKCS12 keys deleted after
testing on Linux/JDK 21, the Java helper passed seven checks: P-256
possession with independently parsed SPKI curve/digest; existing pin
not overwritten; wrong password, P-384 curve, alias and certificate
subject refused; noninteractive password pipe refused. No actual
production key was generated by the agent. PowerShell 5.1 wrapper is
ASCII, statically reviewed, and awaits Windows execution. No Windows
build or phone test needed for this operator step. The accepted real-content
draft archives and their hold are unchanged. The Shhimo branch is untouched.

### Operator publisher key preparation accepted

The operator reported successful key possession verification and the expected
local-only preparation marker. The accepted public SPKI SHA-256 is
`sha256:65a269838b6e7f301fe95284387d9386a564678911382325369746bf51338dbc`.
The reserved production CONTENT publisher key ID is
`occasion-production-publisher-v1`. The encrypted PKCS12 and public pin
remain in the author's local profile. This accepts generation and possession
as operator-reported; no catalog signing, private-key transfer, cloud write,
backup, or app trust activation occurred. Do not generate a replacement.

### Verified separate backup (local only)

From the isolated Occasions worktree, once a separate secure offline USB
drive or external disk is connected, run:

```powershell
node .\tools\backup-occasion-production-publisher.mjs
```

Enter the full existing directory on that disk (such as E:\). Use a
different physical storage device, not merely a partition on the original
disk; software can check the drive letter and reject network-drive types
but cannot reliably establish physical independence. Do not use a shared
or cloud-synchronized folder. The operator can also pass the existing folder
as a single quoted argument instead of the prompt. The tool creates only
`SyriacPlatform-PrivatePublisherBackup-v1` under the selected folder; it
copies the existing encrypted PKCS12 and public JSON without asking for
a password or decrypting the key. It checks the exact previously reported
SPKI digest, reserved key ID and canonical P-256 key encoding, candidate
trust flag, and verifies both retained backup files byte-for-byte against
the original after copying. It refuses differing existing files, Git
destinations, linked paths, same drive and mapped network drives;
matching partial or already completed backup can be verified again without
replacement. No cloud API or Git write from the tool. On the author machine
keep the password separate from the backup. Disconnect the backup disk and
store it securely when done.

Expected marker:
`ENCRYPTED PUBLISHER BACKUP BYTE-IDENTICAL / NO CATALOG SIGNED / NO CLOUD WRITE`.
The output also includes the PUBLIC SPKI hex and SHA-256. These may be
returned to establish the candidate public pin for later reviewed integration;
do not share the encrypted PKCS12, private key or password. The byte comparison
demonstrates an identical copy of the current encrypted file, not a new
password-unlock/restoration exercise or confirmation of the physical
security of the selected drive. Actual signing must verify the private
key against this pin. If no secure independent backup disk is available,
defer the backup and keep the candidate inactive; other local development
may continue without a new key.

Agent tests: six Node tests with synthetic SPKI and dummy encrypted-file
bytes passed: exact copy/idempotence, mismatch refusal without overwrite,
wrong public digest/tamper refusal, active/wrong pin refusal, Git/link
destination refusal, and interrupted backup resume. Windows drive selection
and copy of the actual author key still require operator execution.
No change to real content, the release hold, Shhimo or production resources.

### Operator backup accepted and public pin reconciled

The operator reported on the Windows author station
`ENCRYPTED PUBLISHER BACKUP BYTE-IDENTICAL / NO CATALOG SIGNED / NO CLOUD WRITE`,
with a separate external E: drive. The public SPKI was returned and the
agent independently parsed the canonical P-256 public key and recalculated
the exact previously accepted SHA-256. This confirms the operator-reported
byte-identical encrypted backup and the public identity; it is not a new
password-unlock test or independent inspection of the external drive. Keep
the disk offline, the password separate, and retain the original encryption
and backups. No further key generation or repeated backup is requested.
Only the public candidate is recorded in Git:
`services/occasion-commerce/production-publisher-pin.json`.
The private key and password have not been received or transferred.

### Offline server-side authenticated catalog history review

Prepare the server-side equivalent of the existing Kotlin authenticated
catalog/history contract in `services/occasion-commerce/production-catalog-review.mjs`.
The actual production candidate pin is checked against the accepted
fingerprint and reserved key ID, canonical P-256 SPKI, and inactive trust flag.
Use the existing exact domain-separated ECDSA-SHA256 DER signature frame.
Never accept an envelope's self-declared public key. The production-specific
review entry point always selects this pinned candidate; the synthetic
test primitive accepts explicitly provided trusted configuration only.

For this future offline publication pipeline, require exact compact
UTF-8 JSON emitted by JSON.stringify (not a claim of RFC 8785 canonical
JSON). This deliberately narrow subset of the Kotlin accepted payloads
rejects duplicate member names, aliases, trailing data, alternate encodings,
and invalid UTF-8. Validate complete schema, safe integer bounds, IDs,
archive metadata, compatibility, access and availability, unique mappings,
and production exclusion of preview/sandbox package IDs. An accepted
history must contain contiguous publisher-signed snapshots from an
explicit trusted initial sequence through a trusted minimum current
sequence; bounded total bytes, entries and retained identities. Remember
identity, product mapping, release and content/archive metadata across
omission/withdrawal, including attempts to reassign an earlier fingerprint.
Access conversion still requires a separate policy. No signing of the
current, uncleared author archives. The verifier does not establish its
own freshness, trusted sequence floor, persistent history, rights review,
store identity or service authorization. Future production composition
must supply these from a reviewed server-owned publication state, never
a client request.

The review exposes immutable authenticated metadata and selects only the
exact current available FREE archive descriptor. PAID, withdrawn, stale or
mismatched targets are refused; even the resulting free descriptor has
grantsDownload=false and no URL, credential, or download authorization.
This is not a live delivery service. No Android app trust pin, runtime
startup, Cloud Run/D1/R2 resources, Play product, checkout or route has
been activated. The operator's backup is accepted and no additional phone,
Gradle, Cloud Shell or key operation is required for this checkpoint.

Validation: 9 new Node tests with throwaway synthetic signatures passed
including independent actual public SPKI digest/curve verification, forged
real-key-ID rejection, exact UTF-8 signature domain, signed malformed
metadata and duplicate name rejection, production preview-ID exclusion,
current FREE selection only, monotonic history and retained identity/
archive/product checks. All 30 tests in the repository's existing
occasion-commerce service test group (including those 9 new tests)
passed using synthetic/mocked evidence and fixture assets on Node 24.
No real signing, purchase, cloud action or author asset was tested by
the agent. The real archives remain REVIEW ONLY pending third-party
translation clearance/selection and final app, SKU and release mapping.
Shhimo remains untouched.


### Separate free-artifact delivery candidate (sandbox only)

The new `free-download.mjs` gate bridges authenticated current catalog
metadata to a tightly scoped synthetic private-archive download capability.
It accepts only SANDBOX, a sandbox/test app namespace and the existing
sandbox bucket name. The production publisher candidate and production
channel cannot enable it. A verified catalog review is recognized by
internal object identity; a fabricated metadata object is not sufficient.
The trusted host must supply the cached immutable current review, its own
publisher pin and independently maintained history/sequence floor. It must
also independently approve the exact publication artifact and admit the
specific installation. There is no default or client-supplied approval.
Key possession is not proof of official app installation.

The free path contains no store purchase token, Play read/write, ownership
record, paid receipt or acknowledgement. The distinct ASCII
`SyriacPlatform/Occasions/FreeDownloadRequest/v1` signing frame covers the
configured store app ID, installation SPKI fingerprint, channel, exact
catalog sequence, package/occasion/content revision, entitlement ID,
release, archive hash, fresh server challenge and client nonce. Request
integers are canonical decimal strings. Both policies must pass at issue
and redemption; a changed current snapshot stops the operation.
A separate bounded SQL challenge table uses atomic one-time consumption
with a 120-second challenge lifetime. No existing migration or remote D1
adapter has been changed. Only the exact selected available FREE ZIP is
eligible, within the archive size bounds already used for paid delivery.
Successful redemption returns FREE_DOWNLOAD_GRANTED with a 120-second
private R2 GET capability for the content-addressed object; never a paid
right or a permanent URL. The URL is a temporary bearer capability, not
non-transferable DRM. No claims of absolute copy protection.

The existing transport candidate now accepts an optional free gate at
`/v1/free-download/challenge` and `/v1/free-download/grant` (POST JSON,
HTTPS, bounded body, no-store response, trusted host admission). These
routes return 404 by default. There is no actual listener or deployment.
The eventual composition must provide reviewed durable publication and
installation admission, ingress limits, request deadlines, cost/rate
controls, isolated D1 SQL allowlist, private storage credentials, and
matching Android signed-request/staging and media boundaries. Production
will require a separately approved activation and exact cleared artifacts.
No client proof or real grant is enabled by this change.

Validation: 38 Node service tests passed (30 existing + 8 new), using
throwaway keys, synthetic catalog entries, in-memory SQLite and dummy
R2 credentials without fetching any signed URL. Tests include exact frame,
current free selection, paid/withdrawn/stale/forged refusal, production
and namespace refusal, missing/revoked publication or installation approval,
wrong key/app/nonce and expiry, atomic replay and storage cap, catalog
change during asynchronous policy validation, and disabled/default versus
explicit HTTP routing. No live D1/R2/Play, author data, Android build or
device operation was performed. No user action is needed now. Actual
account-free restoration after a new installation remains an independent
ownership design/verification task; do not weaken the existing
installation binding to simulate restoration. The real publication hold
and Shhimo branch remain unchanged.

### Android-side free-delivery composition (still opt-in sandbox)

The common client now uses the distinct FreeDownloadRequest/v1 frame from
the server, with the configured sandbox store app ID, already enrolled
installation fingerprint, exact free catalog target, fresh nonce and
server challenge. It rejects non-FREE selections, production scope,
changed/missing keys and unsafe wire integers before any outbound request.
Archive selections now carry the access type from the authenticated
catalog. No billing, purchase token, receipt or ownership path is involved.
The response parser shares the existing exact digest-addressed R2 shape
and 120-second time checks but accepts only FREE_DOWNLOAD_GRANTED on the
free route and DOWNLOAD_GRANTED on the paid route. It rejects mismatched
targets, key, nonce, host, path, extra query data and expired grants.
Cancellation propagates and a failed grant cannot reach the stager.

AndroidOccasionCommerceHttps exposes a separate free-only endpoint on
the two paths reviewed in the previous checkpoint. The bounded HTTPS
transport and exact ZIP stager are shared. The sandbox runtime may
explicitly opt in through usePrivateFreeArchiveDelivery (default false);
only the corrected isolated network sandbox and sandbox bucket may use it.
The selected callback is wired into the existing management add/replace
path. Refusal is terminal for that attempt, never a trigger to fall back
to the old embedded free ZIP. The existing catalog/ownership check still
runs at guarded commit, after exact compressed bytes, ZIP inventory and
installed content have been checked. Existing offline reader and network
test hosts retain their previously accepted behavior without opt-in.
No actual app startup, manifest, new fixture configuration, production
trust, store permission, or server deployment was activated.

Validation: all 39 Node service tests passed locally with mocked/synthetic
data, including a new fixed wire-frame SHA-256 vector shared with the
Android host test (sha256:e5c4c6a325beac107fec96a1477c6805ce67275d5d410e58a03e2a545d6e8bee).
Four new Android host test cases cover the same canonical frame and
bounds, real throwaway EC installation proof with a mocked authority,
exact synthetic ZIP staging, refusal/expiry/path/status/nonce/key mismatch,
paid/missing/replaced key refusal before network, and cancellation.
The agent environment lacks Gradle, Kotlin compiler and Android SDK, so
these Android host tests and full Kotlin compilation have NOT yet been
executed. Run the combined isolated check once on the author's machine
from the Occasions worktree platform directory:

```powershell
.\gradlew.bat :shared:testAndroidHostTest :androidApp:compileDebugKotlin -PremoteCatalogContractTest=true -PoccasionReaderCompileCheck=true
```

This does not install an APK or deploy/pay/download real content. No
private key, user author files, Shhimo code, old fixture state or production
resource was accessed/modified. Actual production use still needs the
independent server admission/current signed publication state, Android
official-app composition and legitimate reinstall restoration policy,
plus rights-cleared archives and final product mapping. The old
installation-bound paid behavior has not been weakened.


### Android compile accepted; account-free restoration policy selected

The author reported BUILD SUCCESSFUL (2m 27s, 39 actionable tasks) for the
combined isolated Android host tests and compile at e44d338. The three
navigationBarColor deprecation warnings were not compilation failures.
This is operator-reported host/build acceptance, not a new phone download
test. In the separate detached Occasions worktree, keep Shhimo's branch
and the author's original source tree unchanged.

The author explicitly selected automatic Google Play restoration with
app/device integrity checks, rather than a SyriacPlatform account,
passkey or recovery code. Preserve non-consumable, no-repurchase
semantics and offline use without expiry, with authoritative verification
when online. A reinstall/new phone requires a fresh installation key,
online verification and a new receipt, not copying a previous receipt.
Play Billing queryPurchasesAsync provides candidates currently held by
the store account; an empty/failed query alone must not erase an already
verified offline right. The store's server purchase read, exact product
and app mapping, purchase state and original checkout correlation
continue to be required. Google Play Integrity LICENSED is licensing
of the application, NOT a buyer identity or proof of purchase of a rite.
Attestation binds the request to the app/device and reduces arbitrary
token submission, but cannot independently prove the same buyer or
prevent all token theft or relays. The selected usability/security
tradeoff is explicit; do not equate an integrity verdict with ownership.

Restore design for the next isolated phase (not implemented here):
keep the original source ID and original checkout scope immutable.
Persist the original binding and its checkout correlation; read the
same store token under that exact original product/app/environment and
correlation, not the new installation's derived correlation. Require a
known committed acknowledged source, fresh authoritative read, a signed
request by the newly enrolled installation key, one-time durable
challenge and a fresh verified app/device integrity verdict. Maintain
separate per-installation associations to the same source, never replace
the old source binding, duplicate a purchase, or acknowledge it again.
All future restore/download/recheck decisions must validate the exact
association, authoritative catalog and state; confirmed source revocation
must propagate to associated installations on a trustworthy online
check, without revoking unrelated valid sources. Indeterminate network
or store responses do not grant new rights and do not erase validated
offline rights. A disconnected device cannot receive remote revocation.
The protocol still needs durable replay/race/concurrency, cross-product,
wrong-account candidate, copied-token, revocation, reinstall and real
Google Play test coverage before activation. No new arbitrary device
limit or compulsory user account is chosen.

### Standalone sandbox Google Play Integrity restore admission

Implement play-integrity-admission.mjs as an unconnected server candidate.
The sole allowed package is org.syriacplatform.sandbox.commerce, in the
SANDBOX channel only. Require explicit server-owned approved Play App
Signing certificate digests and version codes. No upload/publisher key
substitution, no default pins, defaults for production, or client-supplied
expected verdict. Recompute the restore-specific SHA-256 requestHash from
the exact canonical scope, RESTORE operation, challenge, client nonce
and candidate purchase token hash (not a plaintext token in requestHash).
Use the fixed Google's Play Integrity decodeIntegrityToken HTTPS API,
a host-provided OAuth token with playintegrity scope, no redirects, a
15-second HTTP timeout and 64 KiB response cap. Refuse incorrect
package/hash, stale/future timestamp, classic rather than standard
request, missing signals, unrecognized app, wrong version or certificate
set, unlicensed app or absence of MEETS_DEVICE_INTEGRITY. Proposed token
freshness policy: 120 seconds maximum age and 15 seconds future clock
skew. Require exact trusted certificate set (app-signing key rotation
needs reviewed configuration). These are sandbox policies, not a
production support guarantee. Failure is generic and never echoes secrets
or provider response bodies. The resulting frozen, in-memory proof is
bound to the exact request, expires, and can be consumed once by its
issuing adapter. It explicitly grants no entitlement; it is not a
durable anti-replay store. Future authenticated host must verify the
installation signature, resolve trusted scope, enforce issuance limits
and consume a persisted challenge atomically BEFORE decoding; only then
may a reviewed restore coordinator check the original purchase and
ledger. The new admission is not wired into the existing routes,
Google read/acknowledgement, ledger, Android app or cloud deployment.

Reference contracts (Google official docs):
- https://developer.android.com/google/play/integrity/standard
- https://developer.android.com/google/play/integrity/verdicts
- https://developer.android.com/reference/com/android/billingclient/api/BillingClient
- https://developer.android.com/google/play/billing/integrate

Validation: 47 Node service tests passed locally, including eight new
synthetic/mocked integrity tests (canonical frame, exact endpoint and
body, scope/certificate/version pins, wrong request/package/time,
device/application licensing, no entitlement, malformed/network
refusal, proof substitution/replay and expiry). No real Play Integrity
token, Google OAuth, device call, new D1 table, cloud or production
operation was tested or performed. No additional operator Gradle build
or Cloud Shell command is needed at this checkpoint. Rights clearance
and current real archive publication hold remain unchanged.


### Opt-in durable restore association exercise (no entitlement yet)

Implement the selected account-free Google Play restoration protocol's internal
association step in purchase-restore.mjs. This is limited to the exact
SANDBOX app org.syriacplatform.sandbox.commerce. The original per-installation
ledger remains the authority for the original source. The new opt-in
enableRestoreOrigins option defaults false; only the pinned sandbox app
can use it. When an authoritative unacknowledged original receipt is
recorded, persist its installation fingerprint and original scope ID in
the same transaction, with source ID as the immutable key. The independent
HMAC source identity is still computed exactly as before (same persistent
secret, application, channel and purchase token); the original checkout
correlation is rederived from the verified original fingerprint and exact
reviewed scope. No plaintext token, order number or buyer account is
stored in new tables. Do not infer origins for previously acknowledged
rows lacking the new evidence; such old rows refuse restoration pending a
separate reviewed migration. No actual production purchases exist in this
new candidate. The ordinary source, decision, and download SQL behavior
is unchanged. New statements are in a separate RESTORE_SQL export so the
old transport allowlist does not expand by default. No remote adapter is
configured to use the new statements.

A distinct signed request domain commits to the exact current available
paid scope, new installation fingerprint, RESTORE operation, server
challenge, request nonce and SHA-256 of the candidate purchase token.
Store a 120-second challenge in a separate bounded table and consume it
atomically before fetching the standard Integrity verdict. Then locate
the source internally via HMAC, require its known original ACKNOWLEDGED
state and verified origin, recompute the original scope and require all
non-installation fields to match. A new installation cannot substitute
another product, manufacture an already-acknowledged source, or replace
the original correlation. Re-read Google under the ORIGINAL scope, never
the new installation correlation; require branded, matching fresh
observation. Consume the in-process Integrity admission after the read,
with a proposed maximum 60-second elapsed time from challenge consumption
to verification completion, and confirm the current mapping again.
A confirmed terminal cancellation/full refund is recorded against the
original source, not as a new source. Indeterminate responses yield a
generic refusal without modifying rights.

The association insert is conditional on the original source and original
decision being acknowledged/owned, with the matching stored origin;
insert and read occur in one transaction. Concurrent revocation refuses
new positive association, and the projection of existing associations
joins their current original source state. Multiple installs can point to
one source; repeating the same association cannot duplicate the source
or reset its acknowledgement counter. The association does not create a
normal entitlement aggregate, signed receipt, download grant, or write
to Play. RESTORE_TEST_ASSOCIATED explicitly has signedDecision=null and
all grant/ack/download flags false. It must not be interpreted as a
production ownership decision. Different authoritative valid sources
remain separate. A stale acknowledgement cannot resurrect a revoked
source. The ordinary ledger stays installation-bound. In particular,
the new association alone does not allow an R2 download, or issue a
signed denial to another installation.

Operator chose Play Integrity assisted auto-restore rather than an
independent user identity or recovery secret. A valid attestation and
known token reduce risk but cannot independently identify its buyer;
a leaked genuine purchase token supplied from an otherwise admitted
app/device remains a residual risk of this policy. Do not promise
absolute copy protection. Real integration still requires durable
source-associated entitlement aggregate/sequence and signing,
protected recheck and paid archive authorization for the new binding,
current trusted catalog, official app Play Billing and Play Integrity
implementation, carefully scoped ingress/issuance limits, isolated D1
allowlist/composition and live Google/license tester validation.
No real deployment, acknowledgement, publication, Android change,
author asset or permission change occurs at this checkpoint.

Validation: all 58 Node service tests passed (47 earlier + 11 new)
using Node 24, real ephemeral EC signatures, synthetic purchases,
mocked Google HTTP, SQLite transactions and a temporary on-disk restart
test. Cases cover original correlation, repeated/new-device association,
idempotence, original ack counter and source immutability, exact proof,
challenge replay across instances, expiry, scope/token/key substitution,
app/device/license refusal, unbound or unacknowledged token, absent
historical origin, wrong product, provider uncertainty, catalog
withdrawal, terminal revocation projection for multiple installations,
unrelated source retention, race with concurrent revocation, restart,
and production/default path refusal. No actual Google service, D1 or
R2 network request or Play Integrity device token was exercised.
No Windows build or Cloud Shell action needed. The rights clearance
hold for real packages and Shhimo branch stay unchanged.


### Opt-in unified restore receipts and protected archive grant candidate

The sandbox restore association now has a separately explicit entitlement
mode; default diagnostic association continues returning no signed receipt
or right. The new ledger flag enableRestoreEntitlements requires
enableRestoreOrigins and the exact SANDBOX Google Play test app. Pin
DIRECT versus RESTORED mode in a singleton table before serving ledger
operations. The RESTORED pin may first be created only on an empty
source/decision ledger. Existing DIRECT or nonempty unpinned databases
cannot be silently promoted. Require a separate new sandbox database and
a consistently configured host; never operate older deployed code on it.
Three new common fixed SQL statements create/read/insert the immutable
mode pin (default ledger semantics remain direct-only). The additional
entitled link and shared aggregate SQL stay in RESTORE_SQL, independent
of the default SQL set. No remote allowlist or D1 binding is modified.

A distinct entitled association table prevents earlier diagnostic links
from becoming actual sandbox rights just by changing a flag. The restore
gate requires explicit receiptAuthority (dedicated P-256 sandbox signing
key and key ID) and a matching ledger mode. A new or previously restored
installation must still authenticate its signature, consume a durable
challenge, satisfy Play Integrity, resolve the exact reviewed scope and
obtain a fresh verified Google read of the original source. On positive
restore, insert the entitled association and recompute the affected
aggregates in the same SQL transaction. Never change the original
source, re-acknowledge it or create another purchase. Read the exact
association and aggregate immediately before signing with the existing
EntitlementDecision/v1 frame, including the new installation's key,
request nonce and monotonic sequence. A diagnostic link, missing/forged
evidence, unknown source, or a revoked source cannot create a right.
Signed results explicitly testOnly=true, SANDBOX scope, no Play write,
and no immediate archive permission. Future host must use one stable,
reviewed sandbox authority, separately from production publisher or
production entitlement keys; key pinning/rotation and actual Android
trust composition remain deployment tasks.

Within RESTORED mode, a single decision row per scope aggregates direct
and entitled restored sources, and changes the sequence only when the
confirmed verdict changes. State updates and all affected original/
linked aggregates commit atomically. One revoked source cannot deny a
scope that still has another valid source, and a revoked source cannot
be used as fresh proof of a different still-valid source. When the
last valid source is authoritatively revoked, associated scopes are
denied at the next sequence; a subsequently verified valid source
returns them to owned at the next sequence. Fresh terminal observations
may sign a denial only for an existing entitled association whose
aggregate is denied. The signed restore path may recheck a retained
withdrawn mapping for a terminal denial but may not grant ownership
from a withdrawn entry. On uncertainty (network error, missing candidate
or incomplete/inconsistent provider evidence), no new receipt/grant is
issued and prior verified offline rights are retained. Actual offline
receipt consumption and online recheck on Android are not implemented
by this server-only step.

The paid download gate has a separate enableRestoredDownloads option,
default false, permitted only in RESTORED mode, SANDBOX, the exact sandbox
app and sandbox bucket. The existing exact revision/nonce/new-key signed
challenge remains mandatory. Locate the internal source and require
either its original scope or the exact existing entitled association;
a third unassociated key cannot download. Re-read the original scope
with the purchase token; require matching branded evidence, source,
association and current confirmed aggregate. Confirm the same current
catalog target again. Refuse grants when a source is revoked, a refund
races the final authoritative read, requests replay, mapping changes,
or elapsed verification exceeds the proposed 60-second sandbox window.
On terminal observations record the original revocation. The returned
private R2 URL remains a 120-second exact-content bearer capability
generated using dummy test credentials in tests; it is not absolute
DRM or irrevocably linked to the key. A later revocation cannot invalidate
an already issued bearer URL retroactively or reach a disconnected
device. Do not weaken the existing offline unlimited-use policy or
promise independent buyer identity from Play Integrity.

Validation: all 68 Node tests passed locally (58 previous + 10 new).
Real ephemeral P-256 signatures with verified frames/new-key and nonce,
unified direct/restored sequence and multiple valid sources, multi-device
terminal revocation, withdrawn recheck, exact private sandbox URL and
new-key proof, replay/unassociated key/uncertainty/race refusal, elapsed
window, durable restart, immutable mode pin and old-database refusal
are tested against local SQLite and mocked provider HTTP. No real
provider call, D1, R2 access, purchase, acknowledgement, APK, key
provisioning or deployment. No production trust nor author assets
changed. The author need not run Windows or Cloud Shell commands now.
Before a live test, create a reviewed isolated RESTORED composition,
explicit allowlist, stable sandbox signing/authentication configuration,
bounded restore HTTP and Android adapter with Play Integrity + Billing
inventory, and test the exact phone restore/offline/recheck flow. Real
publication still awaits rights clearance and final catalog/product
mapping; the Shhimo branch is untouched.


### Sandbox restore HTTP and Android bridge (2026-12-27)

Opt-in transport only: the existing HTTPS boundary can now admit
`/v1/restore/challenge` and `/v1/restore/submit` via a separately
supplied restore gate. Both routes return 404 when disabled and use
the existing trusted admission hook. Only the submit path permits
an 80 KiB request (to accommodate the bounded, JSON-escaped integrity
token and purchase token); all existing request and response caps are
unchanged. No internal status, raw token, provider verdict, source ID,
or diagnostic restore association crosses the decision response boundary.
The client uses exact HTTPS paths, the existing TLS/no-redirect/no-store
transport, and the existing signed-decision verifier.

The common protected-installation transport constructs two distinct
server-compatible frames for ECDSA and the standard Play Integrity
requestHash. SHA-256 binds the exact purchase token to both frames;
the full catalog scope, server challenge and fresh coordinator nonce
are bound as well. A changed/missing local key or invalid proof refuses
submission. The new integrity provider is an injected opaque-token
port, NOT the native Play Integrity SDK or a verified local verdict.
No host currently opts in. The Android network composition only permits
that port in the corrected SANDBOX app/bucket, never ordinary apps.
Using the existing inventory and management verification path, a
neutral direct response may try restore with a NEW nonce if the exact
candidate is reported acknowledged. An accepted or refused coordinator
decision does not trigger another path. No automatic purchase launch,
acknowledgement, or permission from empty inventory. The same existing
durable coordinator/fence and paid exact-archive acquirer are reused;
a server-signed new-installation decision must still pass all local
scope/order/key checks. This does not implement automatic background
negative reconciliation after Google stops returning a token.

Validation: all 70 local Node tests pass (68 previous + two HTTP tests),
including actual signed receipt and replay refusal via the opt-in
boundary with local SQLite and fake Google HTTP. Added Android host
coverage of both server golden frame digests, acknowledged candidate
gating, separate nonces, valid signed restore receipt and offline reopen
with a synthetic independent fence, unavailable integrity, key
replacement, wrong app/operation and signed terminal decision.
Android/Gradle tests require the author's Windows environment; the
Android SDK/Gradle toolchain was not available here. No native SDK,
live Play Integrity request, purchase, D1/R2/Cloud Run write or new APK
has been produced. Next: native standard Integrity provider and
explicit isolated host composition/deployment, then a phone restore
test (rather than another real-content publication). Retain the
production content rights review and separate Shhimo branch.

### Native sandbox Integrity provider and keyless decoder adapter (2026-12-27)

Author confirmed the preceding Android host tests and actual reader compile
both succeeded (BUILD SUCCESSFUL, 39 tasks). Add the official standard Play
Integrity SDK 1.6.0 to the checkout host test and to explicitly opted-in
network fixture builds (`occasionCommerceRestoreSdk=true` requires the
network fixture mode). Ordinary Occasions/Shhimo, the read-only billing
fixture and the existing network v3 build do not include this SDK by default.
Native invocation requires a marked, non-debuggable, Play-installed exact
`org.syriacplatform.sandbox.commerce` app; it is not called by any currently
released fixture. The test project number is 686953482788, already used
by syriacplatform-commerce-test, and the native SDK prepares a provider
before the one-use restore challenge, then requests a token for the exact
requestHash. There is no client-side decision, fallback token, automatic
retry, background warm-up, or token persistence. A local per-owner
60-second warm-up cooldown and 60/15-second prepare/request timeouts avoid
repeated SDK work; a failed/expired handle is dropped. If preparation or
proof fails, no restore submission or local rights mutation is attempted.

The new network fixture Integrity credential adapter requires the host's
existing dedicated metadata identity-checking supplier, impersonates only
the verifier service identity in the test project via IAM Credentials,
requests only the playintegrity OAuth scope for 600 seconds, and restricts
the subsequent fetch to the exact sandbox application's decodeIntegrityToken
endpoint. Its allowed app version is the proposed v4 only. Require the
actual Play App Signing certificate SHA-256 from this sandbox app; never
use the earlier upload certificate. The independently verified token
verdict is checked by the existing restore admission gate, not the client.
Both are opt-in components, not a complete deployed restore authority.

Validation: 72 Node tests pass locally (70 previous + 2 credential/decode
tests), no actual Google API calls. Added host tests exercising the native
provider lifecycle, exact hash, refusal, timeout and cooldown, plus
preparation-before-challenge in the signed transport. The new Android
SDK code still requires a Windows Gradle compile/host test. Reference:
https://developer.android.com/google/play/integrity/setup
and https://developer.android.com/google/play/integrity/standard .
The operator must link the existing test app to the existing test Cloud
project via Play Integrity and collect the public App Signing certificate
digest. If already linked to a different project, stop rather than relink.
No production app or Cloud resource, test purchase, old ledger or signing
key modified. The v3 purchase lives in the existing direct-mode D1; the
new RESTORED ledger deliberately cannot silently adopt it. Before activating
v4, implement and verify an explicitly bounded migration of an already
acknowledged test source with its original verified scope/correlation,
or request approval for a distinct fresh test. Do not erase the app or
its old ledger, do not open acknowledgement, and do not ask the user to
purchase again while that decision is unresolved.


### Operator-confirmed sandbox signing certificate inventory (2026-12-27)

The author linked the **Syriac Commerce Network Test** app
(`org.syriacplatform.sandbox.commerce`, Play Console app ID
`4972911228917342172`) to the existing **SyriacPlatform Commerce Test**
Cloud project (`syriacplatform-commerce-test`, number `686953482788`).
The supplied Console screenshot shows a 10,000/day limit, with app licensing,
application integrity and device integrity ON. No simulated verdict was requested.

Public SHA-256 Play App Signing certificate fingerprints, normalized from
the author's Console copies (not upload, installation, content publisher or
private keys):

| Console source | SHA-256 (hex) |
| --- | --- |
| Current classical | `8c69246d1cfe1bc8e1cc8178acacd5488e748db29be8bf7d4fad3d04b33a070f` |
| Current post-quantum | `a6a9fbcbe800595252634044fc892b6de12116862abdf0491abe0b5af7e96e74` |
| Additional unique digest in previous app signing keys | `61d8fe25144ed9125982c2834295291dfe54d1b05062e2992f5a934a0190a51d` |

The previous-key section was reported to contain all three values; the two
current values were repeated. Record the third as an additional candidate,
not as independently proven active on a specific OS. Google's Play App
Signing documentation explains the separate classical and hybrid signing
paths: https://support.google.com/googleplay/android-developer/answer/9842756 .

**Not an active trust configuration.** The current admission code checks an
exact certificate set, not membership in a union of individual digests.
Passing the three entries together would require all three simultaneously.
Before composing the v4 authority, independently verify the applicable set
from the Play-delivered APK and a genuine decoded standard Integrity verdict
for that exact sandbox package/version, without granting any entitlement.
Do not infer the returned digest array from the Console display. If multiple
device-specific sets are eventually supported, admit explicit reviewed sets
only; do not accept arbitrary subsets, duplicates, unknown keys or a
client-selected certificate. Preserve all existing licensing, recognition,
device, freshness, request binding and purchase verification checks.
The native SDK host test from the preceding commit is still awaiting its
reported Windows result. No app release, acknowledgement permission, purchase,
ledger migration or cloud deployment has been performed by this inventory step.

### V3 acknowledged test-source migration candidate (2026-12-27)

Author confirmed the Windows checkout host test on the current native Integrity
SDK build: BUILD SUCCESSFUL (10s, 33 tasks). The previous v3 app, purchase,
corrected v2 D1 (`445d1ac4-8d31-4160-96bc-540cf79015b6`) and its active
read-only service must remain intact.

Add an internal, non-deployed one-shot migration candidate for precisely the
single acknowledged synthetic source. The old primary is only read; it must
be independently pinned and quiesced before a future trusted host invokes
migration. The host must recompute the v3 config pin from the original signed
catalog, original installation key, stable authority and source key, and
verify the retained database identity. Refuse multiple sources/decisions,
unknown/changed legacy pin, any missing acknowledgement reservation, revoked
source, mismatched original scope or anything except the original owned
sequence 1. An already authenticated original installation's inventory token
must produce a fresh branded acknowledged test observation from Google using
the original correlation, and its source HMAC must exactly match the retained
row. Re-read the old primary and bound the elapsed verification window.

On a separately provisioned, identity-pinned RESTORED primary only, one
atomic batch checks the mode and empty source/decision/origin/association/
challenge state, consumes a singleton migration marker and inserts the exact
original source, acknowledgement count, origin fingerprint and sequence.
Any failure rolls the batch back; a repeated import is refused. No Play
acknowledgement, client-selected source, new purchase, signed decision,
download grant or production entitlement. Migration does not restore a new
installation by itself; the separate existing restore gate must still
authenticate the new device, verify genuine Integrity and re-read Google.
Future host composition, durable D1 allowlist, old-primary quiescence and
the actual server-side Integrity certificate set still require review.

The current direct-only network transport was missing the newer common
ledger's mode-pin initialization/read patterns. Repair those exact patterns
and permit DIRECT only in that existing wire contract, never RESTORED or
migration SQL. No deployed worker or Cloud Run service was changed; do not
redeploy the old services from this branch to test the change.

Validation: 70 selected Node tests across all occasion-commerce services
and network-library suites passed (six new migration exercises, one new
legacy RPC check). New tests use real SQLite transactions, branded mock
Google reads, retained source/ack/sequence checks, wrong source/identity/
correlation/refund/forgery/expiry, rollback, repeated import refusal,
race refusal and DIRECT-only wire constraints. No live provider read or
remote migration was performed.

`tools/Inspect-NetworkRestoreSource.ps1` checks only aggregate counts on
the exact existing corrected D1, never outputs source ID, token or pin,
never writes cloud data. The SQL was tested against synthetic ACK/revoked
rows; Windows PowerShell execution and actual remote counts await author
confirmation. A successful shape check is not a verified migration or proof
of purchase. Keep Play acknowledgement permission removed. Do not uninstall
the phone app or clear its data. Keep work in the separate Occasions worktree;
Shhimo remains unchanged.

### Isolated restore seed transport candidate (2026-12-27)

Author confirmed the read-only Windows remote inspection: one v3 source,
one acknowledged source, one decision, one owned sequence 1. This is a
shape check, not proof that the original installation/token still match.

A separate version-2 seed RPC now connects the reviewed migration coordinator
to two bounded D1 adapters. Its proposed Worker endpoint is
`syriac-commerce-network-restore-ledger`; it has not been deployed. It has
a fixed legacy SELECT-only batch and a separate identity-pinned target.
The old primary receives only the four fixed SELECT statements; even
legacy reads consume a nonce and persistent request budget on the new
primary. The old worker/wire remains unchanged. The new RPC uses the
existing verified runtime subject, a Google-signed exact body-bound JWT,
fresh timestamps, atomic nonces and bounded typed projections. It refuses
known previous DB IDs, mixed or arbitrary SQL, cross-adapter prepared
statements, DIRECT initialization (including atomic rollback), unreviewed
batch patterns, mismatched migration binds, replay and anonymous calls.
Only schema initialization, one-shot migration, and limited readback
are available; no ordinary purchase, acknowledgement, entitlement
association or archive download operations are allowed.

The seed Worker trusts the authenticated runtime as the caller of the
migration coordinator; it does not independently contact Google or prove
the original phone's possession. A future reviewed host must authenticate
the original installation, quiesce the old primary, recompute the exact
legacy config pin and use the branded fresh Google read before invoking
the one-shot seed. Keep the existing v3 application/data and all keys in
place. Do not deploy the migration Worker alone, alter the source ledger,
or reset the device. The isolated restore host, production of a fresh
Integrity verdict, and live migration/restore test remain outstanding.

Validation: all eleven migration/transport tests passed using Node
24.24.0, real SQLite transactions, RSA-signed simulated metadata ID tokens,
the actual JWT verifier and branded simulated Google reads. This does
not demonstrate live Cloudflare D1, Google Play or Integrity behavior.
No cloud configuration, production catalog, Play release, purchase,
acknowledgement permission or other branch was changed.

### Isolated seed and restore host composition candidate (2026-12-27)

The one-shot migration now has an original-installation admission gate:
a separate signed domain binds the original pinned P-256 installation,
synthetic SKU, nonce, durable single-use challenge and exact inventory
token hash. The seed host recomputes the historical authority pin from
the retained signed corrected catalog, original installation SPKI,
decision key, source key and bucket/account. It never obtains the pin
from the old D1 as its expected value. It requires an explicit operator
confirmation of old-primary quiescence. The token is transported only
in the signed HTTPS submission, never printed, copied to the operator,
stored, or included in the response. Migration gives only a redacted
test status, not a receipt or a download grant. The new challenge
table resides on the new target, is limited to 16 outstanding challenges,
has 120-second validity, and refuses new challenges once a source exists.

After a successful migration, replace the seed Worker entrypoint with
`restore-runtime-worker.mjs` for the same proposed Worker name and new
target D1; remove the legacy binding altogether. It has a distinct
body-bound endpoint and RPC version. The atomic nonce guard requires
the migration marker, RESTORED mode, exactly one existing original
source/origin and acknowledgement reservation. No legacy reads, seeding,
new source insertion or acknowledgement reservation can run in this
mode. The only source-state write is an exact UPDATE of the existing
migrated source to REVOKED after an authoritative terminal observation.
Original scope and source identity are immutable. The restore gate
requires native Integrity, proof of possession of the new key, and a
fresh Play read against the original correlation; the restored
association and signed decision precede the exact R2 grant. The grant
uses a further signed challenge and fresh provider read, never a new
purchase. Ordinary purchase/readiness endpoints are absent in both
phases. These are synthetic-only rights.

The isolated Cloud Run entrypoint `restore-phase-server.mjs` and
`Dockerfile.restore` are separate from the currently deployed host.
They require an explicitly selected MIGRATION or RUNTIME phase and
dedicated target ID. No default, production path or acknowledgement
window is accepted. The runtime configuration receives an exact,
independently reviewed certificate set (no automatic union/subsets
and no client-controlled digest). The host checks the retained corrected
catalog digest, decision key and private R2 object digest. The runtime
host does not auto-initialize an unseeded ledger. No Docker build or
actual deploy was performed.

Validation: 74 selected Node tests passed (occasion-commerce services
and network-library suites) including full simulated flow of original
phone admission and migration, new-key signed challenge, native
Integrity decode adapter with mock Google response, real JWT signature
verification at the Worker boundary, SQLite atomic migration/association,
signed restored receipt, exact private archive grant, replay refusal,
unlicensed device refusal, terminal refund propagation and rejection
of new sources, legacy binding or pre-seed runtime. Also tested request
size limits and phase separation. These are local integration tests,
not live Google, Cloudflare, Android or Cloud Run evidence. Existing
legacy source and authorization data remain untouched.

Remaining before a live test: finish the isolated Android v4 screen
and original-device migration request path; capture the actual
Play-delivered v4 certificate-set verdict using a non-granting
diagnostic; review/provision the new D1 and phased Worker/Cloud Run
deployment (operator approval for cloud writes required). Recheck
actual old-primary quiescence, do the authenticated one-time seed,
then switch to the runtime phase. Do not clear phone data until the
one-shot seed is confirmed remotely and a safe restore exercise is
ready. Do not restore Manage orders and subscriptions permission.

### Restore-only Android v4 candidate and actual certificate diagnostic (2026-12-27)

The opt-in internal release now has version code 4, name
`1.3-restore-internal`, and a distinct build output root. The existing
v3 release/build remains unchanged by default. No real content is included.
On an in-place upgrade the same installation key, corrected config pin,
catalog history, decision floor and installed synthetic archive roots are
retained. The one-shot original migration action uses the current Play
inventory's one acknowledged candidate, the existing keystore signature
and the distinct server challenge domain. It displays only a migration
status; nothing is granted locally. On a genuinely blank installation
only, the user may explicitly initialize a fresh test installation. Missing
key with retained state, a partial enrollment or incomplete old history is
refused, not silently reset. The v4 network composition has no checkout
port and never calls the old purchase/reconciliation endpoint. Its
existing restore/management path uses the native Integrity provider and
signed decisions. Old local receipts remain readable offline.

A separate original-key-signed certificate diagnostic is available only
during the migration host phase. A timestamp, random nonce, sandbox
package/version and original fingerprint are bound into the native
standard requestHash. The host verifies the signature, freshness, exact
hash, app/version, genuine decoded Play recognition, app licensing and
device integrity. It returns ONLY the actual sorted public SHA-256
certificate set and a diagnostic-only status; no provider/token data,
proof, receipt, purchase read/write, entitlement or download grant.
Diagnostic replay is bounded in memory (not a durable nonce ledger);
there is also standard Integrity token replay protection and the existing
host admission budget. The runtime still requires an explicitly reviewed
exact certificate set, not a union of the console's previous/current keys.

Validation: all 77 selected Node tests passed locally with Node 24.24.0
(three new diagnostic tests), including exact native decode HTTP schema,
signature, freshness, replay, package version, licensing, device,
certificate set and diagnostic-only route separation. Added three Android
host tests for the canonical migration/diagnostic frame digests and
strict response parsing. Android/Gradle and PowerShell execution are NOT
validated here (Windows/Android SDK unavailable). The build/sign script
uses the same previously verified upload certificate and bundletool,
checks the actual nondebug manifest and exact fixture assets, and stops
before upload. It can read the retained bundletool from the original
worktree without writing there.

First build only, from the separate Windows Occasions worktree:
```powershell
cd D:\SyriacPlatform-Occasions
git fetch origin
git switch --detach origin/feature/occasions-library
.\tools\Prepare-NetworkCommerceInternalRelease.ps1 -RestoreV4
```
Keep the v3 phone installation and both test packages intact, do not clear
data, do not create another purchase, and keep Manage orders and
subscriptions removed. Review the bundle build results before uploading
to Internal testing (never Production). New target D1/Worker provisioning,
old service quiescence, phased Cloud Run deployment and author approval
for cloud writes remain required. No new cloud resources were created
and no cloud, Play or actual phone changes were performed here. Do not
change the unrelated Shhimo worktree.

## MO.6.4 — account-free Android restore fixture: device acceptance (2026-12-27)

Operator-reported results, following the v4 immutable-image rollout and
explicit no-traffic revision activation (code checkpoints `a05e3f7`,
`e0dbe0a`):

- Google Play Internal testing v4 (`org.syriacplatform.sandbox.commerce`)
  was installed over v3; both synthetic packages were retained. The
  native Play Integrity certificate diagnostic returned the exact three
  previously reviewed public app-signing certificate fingerprints, and
  the phone displayed `V3 TEST SOURCE MIGRATED`. No private key or token
  was sent to the conversation.
- The dedicated restore D1 `155c7abb-b471-4a74-b1e9-5d9b80135c07`
  and runtime Worker deployed with only the restore D1 binding. Operator
  output verified anonymous HTTP 401 and disabled seed endpoint HTTP 400.
  Prior D1 and Worker were retained. Cloud Run revision
  `syriac-commerce-network-library-restore-v4-runtime` received 100 percent
  of traffic, confirmed exact reviewed certificates and anonymous HTTP 403,
  with checkout closed and no Play write or real entitlement.
- The operator had no second Android handset. With explicit consent, only
  the isolated test application (launcher label Occasions — Network Test)
  was uninstalled, then downloaded and installed again from Google Play
  Internal testing using the approved account. The operator reported
  completing fresh initialization, Verify ownership, installation of both
  free and paid synthetic rites, closing the app, cutting Internet access
  and reopening it; both rites remained available. No new checkout was
  required or performed by the operator's reported procedure.
- This is successful physical-device acceptance of restore after reinstall
  and offline reopening, not a second-device test or production coverage.
  The 89 local selected Node tests in the runtime rollout also passed;
  refund/revocation has mock coverage, not a new live refund in this run.
  Independent read-only final aggregate ledger inspection via
  `tools/Inspect-NetworkRestoreResult.ps1` was executed by the operator
  and reported `FRESH RESTORE LEDGER VERIFIED / ONE ACKNOWLEDGED PURCHASE /
  ONE DISTINCT RESTORED INSTALLATION`. Old corrected D1: one acknowledged
  source, one owned decision at sequence 1. Restore D1: one acknowledged
  source, one origin, two owned decisions, one restored binding with
  verified distinct scope. No new purchase, Play write or real entitlement;
  old D1 retained. The earlier source-shape-only line about fresh Google
  read is the prerequisite check, not a refusal of the final restore
  verification. The synthetic restore fixture is accepted and closed.

**Next implementation boundary:** review the production Occasions wiring
and separate publisher, catalog, real app identity and SKU scope before
author-approved rollout. Do not reuse the sandbox authority, receipt,
keys or archive for real content. Keep the original app/other branches
unchanged. The author subsequently confirmed OccN 370 FREE and 379 PAID
(see the MO.6.5 correction below), subject to content-rights review (including
third-party English translations) and publication. Offline app-only use
and practical extraction resistance remain design requirements, not a
guarantee against all copying. No permission change, real purchase, real
content publication, production deployment, or branch merge authorized
by this test acceptance.


### MO.6.5 — local translation provenance inventory (2026-12-27)

Before any real-content signature or upload, inspect only the published
translation links in the two proposed initial author exports (370 and 379).
The author has identified third-party English translations as requiring
a separate publication decision. No automatic rights clearance is inferred
from an editorial review status or the existence of source metadata.

From the isolated Windows Occasions worktree, against the original author
data directory:

```powershell
node .\tools\inspect-occasion-translation-publication.mjs D:\SyriacPlatform
```

The Node utility checks identity and the three linked translation CSVs,
reports counts by language, translator and editorial review status, and
counts missing source metadata; it does not print translation or source
text, change any exports, generate archives, sign or upload anything.
It distinguishes old exports without translation CSVs from incomplete ones
and rejects malformed or inconsistent links. Six synthetic Node tests pass;
actual author exports have not been accessed from this environment. The
result is a review aid, not a legal clearance or proof of exact archived
content. Review the metadata and agree how to treat third-party or unknown
items before creating a new reviewed publication draft. Retain the earlier
drafts and publisher backup. No change to the Shhimo branch.

### Operator inventory result and corrected access proposal

The operator completed the local inventory: OccN 370 has 132 published
translation links (61 Arabic, 71 English); OccN 379 has 131 (59 Arabic,
70 English, 2 French). All links resolve to translations; no unlinked
translations were reported. Across the two exports, 72 links are
attributed to Sebastian / Sebastian Brock (70 English and 2 Arabic),
31 lack a translator name, 87 are attributed to Yaser, 65 to Veronique,
7 to Polus and 1 to Google Translate. These are counts of linked
translations per archive candidate, not necessarily distinct works across
both occasions. At the time of this inventory, translation permission and the intended
public display of Draft status were still unresolved; the author gave
subsequent clarification below. Neither Draft nor Approved establishes
distribution permission by itself.

The author explicitly corrected the proposed access:
- OccN 370: FREE, no Android product, stable package and entitlement IDs
  unchanged (`org.syriacplatform.occasion370`, `occasion-370`).
- OccN 379: PAID, proposed product `occasion_379`, purchase option
  `occasion-379-buy`, stable package and entitlement IDs unchanged
  (`org.syriacplatform.occasion379`, `occasion-379`).

The local draft plan now reflects this correction. Existing verified ZIPs
and the original unsigned catalog review remain intact; the original
review is superseded and must not be used for a release. The review tool
still verifies exact retained anchors and now writes a separate
access-specific review directory, e.g.
`catalog-review-370-free-379-paid/unsigned-publication-review.json`,
refusing any existing output. The revised plan/resolver/path and inventory
tests passed (11 synthetic Node tests). No real archive or revised review
has been generated by this change. Do not run a new review against the
old anchors for publication until the content provenance decision is made;
a changed content selection needs a fresh verified draft. No source data
change, signing, upload, product registration, payment or branch merge.


### Author translation decisions and repeatable fresh draft review (2026-12-28)

The author reported:
- Yaser and Veronique have permitted distribution of their translations
  within both free and paid versions of the app.
- Translations without a recorded translator are the author's own work,
  in some cases with prior AI assistance.
- Sebastian Brock has verbally agreed; the author intends to obtain a
  written confirmation. Do not omit his translations from local preparation.
  Keep that confirmation pending as a separate final release check.
- Include linked translations marked Draft as well as Approved: the author
  explained that these translations had actually been published on a
  hymns disc some years ago. Editorial status is not a release filter.
- Yaser translates into Arabic and Sebastian into English. Some source
  language assignments appear erroneous. The author has corrected some
  errors and intends to review all translations before launch, potentially
  replacing some Arabic translations with his own more accessible versions.
  No automatic language reassignment, filtering, deletion, or change to
  translator attribution. The preceding counts describe the older export;
  do not assume they still match the newly edited database.

These are author-reported permissions and editorial decisions, not an
independent determination of distribution rights for exact files. Retain
all linked translations in private working drafts. Before public release,
complete the author review of the exact fresh exported content, record
Sebastian's written confirmation and resolve any remaining uncertain
attributions/materials. The final publication, signing, actual app and
product identities, pricing, and production resource activation remain
separate approval gates. Do not publish the previous review or assume
that a source database correction has already been exported.

The local draft preparation can now produce a new unsigned catalog review
in one operation, using the current author exports and the corrected
370 FREE / 379 PAID plan:

```powershell
cd D:\SyriacPlatform-Occasions
git fetch origin
git switch --detach origin/feature/occasions-library
.\tools\Prepare-OccasionPublicationDrafts.ps1 -SourceRoot D:\SyriacPlatform -PrepareCatalogReview
```

Use the normal author export workflow first if recent database corrections
are not present in the CSV exports. The optional switch runs only after
both freshly built archives have passed the Android host verifier and
PowerShell independently checked each retained ZIP length and SHA-256.
It passes the explicit run ID and both digests to the Node catalog
review tool. That tool matches them to the exact local report, checks
the retained ZIPs and metadata again and writes a separate access-specific
review folder inside this new run. The review is marked
LOCAL_BUILD_VERIFICATION_ONLY, authorApprovalRequired=true,
publisherSignaturePresent=false, productionEnabled=false.
No Git-stored historical digest is silently substituted. The no-argument
review command now refuses implicit reuse of the old run; the old pinned
checkpoint is only available via explicit --historical-checkpoint and
remains historical, not a release candidate. Existing review folders
are never overwritten. This is preparation, not an authorization to sign
or publish, even if content passes computer checks. If the author will
edit again, repeat the fresh draft workflow near the final review.

Seven synthetic Node catalog tests passed (five existing, two added),
including current SKU mapping, unchanged identities on access swap,
explicit fresh-run digest binding, malformed or mismatched run refusal,
and no implicit historical fallback. Windows PowerShell, actual author
exports, Gradle build and Android host verification must still be run by
the operator; the agent did not inspect the corrected author content.
No branch switch in the normal author checkout, cloud write, real
purchase, app installation or production signing occurred.


### Operator acceptance — fresh local draft and catalog review

The operator reported BUILD SUCCESSFUL in 2m 10s for fresh run
`aaba63e28bad47adbc700b0fcbd5de9e`, with the host verifier reopening
both archives (32 and 43 declared media assets), independent local
verification, corrected FREE/PAID mapping and explicit local-only unsigned
review. Exact operator-reported anchors for this draft checkpoint:

| OccN | Proposed access | Files | Media | Expanded bytes | Archive bytes | Archive SHA-256 |
| --- | --- | ---: | ---: | ---: | ---: | --- |
| 370 | FREE | 49 | 32 | 52604159 | 51789443 | 48416c605b9137b9f7eaf63aded9927c818dd02520c408f94e8c6af5edde8fd9 |
| 379 | PAID | 60 | 43 | 102534812 | 100077701 | 077481d19ff94c8f1a587d679f3f224d13b723a5b5de2823bcb836f3cf1f5c02 |

Content versions respectively:
`sha256:ba25d4ff1e6bb4e8e78dd5703d3727be2d4d1e28c584a1a44c27b84311b1ed21`
and
`sha256:b0b1c389508e93c453793de31d2f4a85b471a2caf182d807c768b1fb2d1e1918`.
The retained catalog is
`buildtools/build/publication-drafts/aaba63e28bad47adbc700b0fcbd5de9e/catalog-review-370-free-379-paid/unsigned-publication-review.json`.
It reported LOCAL_BUILD_VERIFICATION_ONLY, AUTHOR APPROVAL REQUIRED,
370 FREE / no SKU, 379 PAID / occasion_379, NO SIGNATURE OR UPLOAD /
NO PURCHASE. Earlier draft anchors remain historical; no additional
draft build or checkout is needed for this engineering checkpoint.
The actual ZIPs and review are not in Git; the agent did not inspect
the exact files. The author will refine translations and content before
launch and will rebuild/review the final exports then. No sign or upload.

### MO.6.6 — production Occasions Android backup isolation

The ordinary Occasions release variant previously inherited allowBackup=true
with no explicit transfer rules. Add release-only manifest/resource rules
in platform/androidApp/src/release. Do not apply them to Shhimo, debug
preview or isolated fixture variants. Legacy Android fullBackupContent
and Android 12+ dataExtractionRules both use exact file allowlists.
The latter explicitly defines both cloud-backup and device-transfer
with the same two files:
- sharedpref/syriacplatform.user.preferences.v1.xml (language/font settings)
- file/favorites-v1.json (favorite targets and display snapshots, not packages).

No directory or broad wildcard is included, so protected package bytes,
temporary archives, installation keys, receipts, entitlement records and
catalog/history are outside these allowlists. The isolated Android
commerce runtime, checkout marker, catalog history and entitlement
decision stores already use noBackupFilesDir; keep this when composing
the real release. The allowlist preserves existing user's favorites and
UI settings without relying on Android backup for purchase portability.
Restoration of rights/content continues via store verification and
app-controlled re-download, not a transferred installation secret.
No change to ordinary offline use or screenshot behavior. This is a
standard Android backup policy, not DRM or a promise against third-party
device/root extraction. Android-to-iOS migration is not configured here
and requires separate review before iOS release.

Reference: Android Developers, Auto Backup include/exclude and
platform-specific data extraction rules:
https://developer.android.com/identity/data/autobackup

Three Node source-contract tests passed against the exact checked
source files and all three XML files were parsed successfully. The
tests are in tools/occasion-release-backup-policy.test.mjs.
This source change still requires Android build/merged manifest and
resource validation and a representative real backup/restore check
before release. The optional source-only check on Windows is:
```powershell
node --test .\tools\occasion-release-backup-policy.test.mjs
```
Do not assemble/install the current release as if it were the
production commerce app: its standard MainActivity has not yet been
composed with the reviewed production download and ownership authority.
The author-content hold, all existing fixture resources and keys,
and the Shhimo branch remain unchanged.


### Operator acceptance — release manifest processing

The author reported BUILD SUCCESSFUL in 5s for
`:androidApp:processReleaseMainManifest -PoccasionId=370` after backup
policy commit `b5affc8`. Release manifest processing succeeded; this
does not by itself inspect the generated manifest's exact merged
attributes, compile both rule resources or exercise cloud/device
transfer behavior. Preserve these as the final release-verification
checks, not a reason to repeat the accepted checkout/restore fixture.

### MO.6.7 — keep the Occasions release artifact on hold; clean compile check

Audit: ordinary androidApp Gradle requests currently enable
developmentContentEnabled in shared and stage a selected local author
preview into Compose resources. The current MainActivity starts the
development reader, not the reviewed production commerce owner.
Consequently the existing ordinary release APK/AAB must not be used as
the production application. This checkpoint adds two distinct controls:

- A guarded `occasionProductionCompileCheck=true` mode allows exactly
  `:androidApp:compileReleaseKotlin`, rejecting combined tasks and
  author, draft and fixture properties. shared explicitly disables its
  development content resource override for this mode, even if an
  author occasion is configured locally. It uses only the normal
  checked-in resources; no author preview task is requested. This is a
  compile check, not a runnable production composition or artifact.
- Standard Occasions release packaging, signing, assemble, bundle and
  install tasks depend on an unconditionally failing Gradle task until
  a later reviewed production activation. This also catches normal
  aggregate task graphs; a prior up-to-date package task cannot satisfy
  an always-failing dependency. It is an accidental-build safeguard
  in this checkout, not a security control against a developer
  deliberately modifying/excluding build tasks or uploading an old APK.
  Do not use older artifacts either. Manifest/resource and compile
  tasks remain available, ordinary debug and Shhimo are unaffected.

Validation: three new source-contract tests passed. Gradle/Android SDK
are unavailable in the agent environment, so actual compile, resolved
task graph and release hold still need Windows validation. Next
isolated Windows command:

```powershell
cd D:\SyriacPlatform-Occasions
git fetch origin
git switch --detach origin/feature/occasions-library
cd platform
.\gradlew.bat :androidApp:compileReleaseKotlin -PoccasionProductionCompileCheck=true
```

No `-PoccasionId`, no assembly, installation, publication, billing,
author data correction or external service change. At final delivery,
verified exact release resources/manifest/APK/AAB contents, real
production owner/lifecycle, signing and distribution must still be
reviewed before removing this temporary packaging hold. The separate
commerce sandbox apps and normal Shhimo development branch are not
changed by this guard.

The author subsequently reported BUILD SUCCESSFUL in 1m 8s (21 tasks,
7 executed, 14 up-to-date) for the isolated clean release Kotlin compile
at `df6469c`. This confirms clean compilation before the next changes,
not a production APK, runtime acceptance or publication.

### MO.6.7 — installed reader native media and retirement foundation

The existing reader integration was free-only. Introduce a shared
installed reader media owner that admits an exact live guarded session,
checks its authenticated revision access (FREE or, when explicitly
allowed, locally verified OWNED), and captures only its exact registered
private snapshot root. Its resolver accepts only declared metadata from
that session, without a path or package fallback. No new grant, checkout,
network call, key or entitlement is made when opening installed content.
All Android runtime catalog publication, reconciliation and management
mutation paths now retire outstanding native reader media before the
state change, including direct add/replace/remove; opening another reader
also retires the previous lease. The UI still must stop/release a player
before mutation because a previously delivered URI cannot be revoked.
Existing guarded repository and notation byte access remain unchanged.

The isolated offline integration remains free-only. The existing guarded
network sandbox runtime can prepare owned reader media internally, but
no new network reader UI factory or production host is enabled. The
release packaging hold remains unchanged. This does not provide DRM or
prevent copying by a compromised device.

Expanded `RemoteOccasionInstallerIntegrationTest` exercises actual
synthetic installed roots, wrong/unadmitted/stale sessions, free-only
refusal, distinct roots for matching media IDs, metadata mismatch,
retirement, signed denial, and restoration/re-removal. The test models
the same owner serialization explicitly; device playback and production
lifecycle integration remain to be verified. Gradle is not available here.
Run on the isolated Windows worktree:

```powershell
cd D:\SyriacPlatform-Occasions
git fetch origin
git switch --detach origin/feature/occasions-library
cd platform
.\gradlew.bat :shared:testAndroidHostTest :androidApp:compileDebugKotlin -PremoteCatalogContractTest=true -PoccasionReaderCompileCheck=true
```

No APK install, author data read, real publication or cloud write.
The real publication candidates remain 370 FREE and 379 PAID
(`occasion_379`), unsigned and not uploaded; final author review,
translation permissions and production trust configuration remain gates.

### Operator acceptance — installed reader native media

The author reported BUILD SUCCESSFUL in 56s after `3ae5a58`, 39 tasks
(12 executed, 27 up-to-date). This is the isolated remote-catalog host
suite and debug reader compilation. No new phone or production checkout
test was performed or required.

### MO.6.7 — release startup separation and offline first-catalog signature path

Move the existing activity unchanged to the debug variant. The release
variant has a separate MainActivity of the same manifest class name,
which does not open development content, inspect preview markers or
initialize the sandbox owner. Until a production runtime is configured
it displays an unavailable-library state. The release packaging hold
remains. Shared UI code, debug preview, fixture manifests and Shhimo
remain unchanged.

Prepare the real CONTENT publisher path without using the private key:
- The Android verifier pins the exact backed-up public P-256 SPKI and
  fingerprint already in the repository, and verifies only production
  catalog envelopes against that pin. Strict envelope format, size/hex
  checks, contiguous signed history and a separately trusted sequence
  floor. This is a verifier, not production startup or entitlement trust.
- `tools/sign-occasion-production-catalog.mjs` has a preparation-only
  mode which re-hashes both retained ZIPs, reconstructs their exact
  fresh review, compares the saved review, requires 370 FREE / 379 PAID
  (`occasion_379`) and sequence 1, validates the exact compact JSON
  signing payload, and creates a new local signing-request directory.
  No key access in this mode. Never select historical approval.
- The separate explicit sign mode requires the prepared payload digest,
  re-verifies that review and both ZIPs, checks the local public pin
  against the accepted repository pin, and requires interactive Windows
  consent and the existing CONTENT publisher password (not Play upload
  credentials). Java signs the exact production domain frame after
  matching the key SPKI, with a local immutable first-catalog digest
  reservation. Only identical reserved payload bytes may be signed
  again. No overwrite of signature/output. The Node verifier checks
  the signed envelope and writes only public signature/payload bytes.
  A refused/interrupted sign must be reviewed before retrying; do not
  delete the reservation or generate a different publisher. Reservation
  is local, not proof that no prior history exists in a different
  location; the operator must confirm first production publication.
- Do not run signing yet. Final review of author content, translations
  and written third-party permissions remains outstanding; build a fresh
  final local review then. The signing command consumes a fresh run ID
  and both independently reported archive SHA256 values. The explicit
  `--prepare RUN_ID SHA370 SHA379` creates the exact signing request.
  Later separately approved `--sign RUN_ID SHA370 SHA379 PAYLOAD_SHA256`
  requires the final rights and first-history confirmation. Neither
  operation uploads, deploys, creates Play products or activates purchase.

Local verification: 23 Node tests passed (draft, catalog verification,
startup/pin and packaging source checks). Java source launcher compiled
and rejected missing inputs. A separate temporary copy with an ephemeral
synthetic pin/key verified the actual JCA signing frame and rejected a
different genesis payload after reservation. The real publisher/key and
author archives were not accessed. No Android SDK/Gradle here;
Android host/variant compilation remains required on Windows.
Do not package/install a release yet; actual production runtime, private
download/authority, reconciliation and user-facing startup are still gates.

```powershell
cd D:\SyriacPlatform-Occasions
git fetch origin
git switch --detach origin/feature/occasions-library
cd platform
.\gradlew.bat :shared:testAndroidHostTest :androidApp:compileDebugKotlin -PremoteCatalogContractTest=true -PoccasionReaderCompileCheck=true
.\gradlew.bat :androidApp:compileReleaseKotlin -PoccasionProductionCompileCheck=true
```

### MO.6.8 — explicit signed catalog history delivery and safe update path

Author reported successful release compilation (7s, 21 tasks; 2 executed). The latest separate host-test result was not reported.

- Read-only production metadata response candidate: GET /v1/catalog/history, exact bounded SOC1 history framing, independently trusted publication approval, pinned publisher, sequence 1 and trusted current floor. No listener, deployment, production endpoint, archive URLs, receipts or rights.
- Android explicit HTTPS metadata transport: no redirects, normal TLS, exact media type, no-store, identity encoding, size/time bounds and actual pinned history authentication. A failed refresh yields no candidate and does not write storage.
- Full exact-prefix verification reused by sandbox owner and production transport. Durable commit once before verified suffix publication under catalog mutex; retire media leases and pending quote. Refuse rollback, altered prefix, gaps and forks before storage. Ambiguous publication failure disables owner until full private-history replay. Whole-file local rollback remains subject to the independent-floor limitation.
- No production host or startup enabled; no ZIP or cloud state modified. 370 FREE / 379 PAID (occasion_379) unchanged. Packaging and publication held for reviewed production composition and final author review.

Local verification: 33 server Node tests and 5 release/startup checks passed. Includes exact shared binary frame, bounds and refusal of unrelated signer/unapproved delivery. No actual signed production history exists, so a real successful production HTTP exchange is not tested. New Android host tests exercise history prefix and synthetic HTTPS failures; execution requires Windows Android SDK.

```powershell
cd D:\SyriacPlatform-Occasions
git fetch origin
git switch --detach origin/feature/occasions-library
cd platform
.\gradlew.bat :shared:testAndroidHostTest :androidApp:compileDebugKotlin -PremoteCatalogContractTest=true -PoccasionReaderCompileCheck=true
```

### Operator acceptance — catalog history delivery and safe refresh
The author reported BUILD SUCCESSFUL in 45s, 39 actionable tasks (8 executed, 31 up-to-date), after 7cd35e2. Android host tests and the isolated debug compile succeeded. No real production catalog, phone install or upload was performed.

### MO.6.9 — production free archive proof and readback gate

- Keep the existing sandbox free-download factory sandbox-only. A distinct production candidate requires exact app ID org.syriacplatform, independently approved publication, the fixed real publisher's verified contiguous history from sequence one, the exact current publication readback policy, separately supplied installation admission, and a separate production R2 bucket. Proposed bucket identifier: syriacplatform-occasions-production (not created or configured); retain separate read-only runtime credentials and production-only D1 when eventually deployed. No caller can substitute a generic production-shaped review or arbitrary approval callback for the branded readback policy.
- Production archive publication policy reads every available exact content-addressed private object through a trusted read-only adapter, checks declared size, bounded streamed byte count and SHA-256, and binds the result to the current verified review, exact target, R2 account and bucket. This is point-in-time verification, not an immutable-object guarantee; actual private R2 adapter, infrastructure, independent installation admission and final publication approval still need configuration. The old test bucket and ledger remain untouched. A newer catalog requires a new matching audit and reviewed owner; no automatic grant on update.
- Android explicitly distinguishes production and sandbox free proof and exact grant bucket. The default remains sandbox-only. The production grant client path rejects wrong app/channel/bucket, paid selections and wrong response status; no new native startup host or endpoint is configured. Existing release packaging hold remains. A short-lived URL only permits exact archive acquisition, not ownership, and protected installed files remain app-private as before.
- This is source engineering only: 370 FREE, 379 PAID (occasion_379); real author ZIPs, translation permissions, publisher private key, storage and Play configuration untouched. No staging/actual signed production catalog or real grant was created. Existing real signed content and a reviewed private archive read-back adapter are prerequisites to production admission.

Local execution: all 77 Node commerce tests and 5 release/startup source checks passed. A positive integration test copied the verifier and modules to a disposable directory with an ephemeral synthetic publisher pin, read back synthetic bytes, and issued a synthetic URL; rejected paid, replay, obsolete publication and wrong account. The real pin cannot be overridden by runtime configuration. Android tests compare the exact shared proof vector and exercise synthetic production grant refusal/acceptance without any network. Actual Android host/compile testing is required on Windows.

```powershell
cd D:\SyriacPlatform-Occasions
git fetch origin
git switch --detach origin/feature/occasions-library
cd platform
.\gradlew.bat :shared:testAndroidHostTest :androidApp:compileDebugKotlin -PremoteCatalogContractTest=true -PoccasionReaderCompileCheck=true
```


### Operator acceptance — production free archive proof and readback
The author reported BUILD SUCCESSFUL in 42s (39 actionable tasks, 7 executed, 32 up-to-date) after 0aaff7f. The reported Android host/debug check passed; no real production download or packaging was performed.

### MO.6.10a — paid archive and restore server policy (offline engineering)
- New production-only policy requires the fixed publisher-verified signed history, current independently supplied review, exact private archive readback policy, explicit approval, and all retained Android paid identities (including omitted/withdrawn products) with separately reviewed purchase option IDs. A stale review, unrelated signer, arbitrary callback, missing/extra mapping, synthetic SKU substitute or wrong account/bucket cannot enable it.
- Separate branded Google purchase reader, Integrity admission, receipt ledger, restore and download factories require the same policy; production observations cannot be replaced by a generic reader's observations. The new immutable ledger mode PRODUCTION_RESTORED refuses the existing sandbox/direct modes. Provision a distinct production-only DB and source HMAC key; no migration is implemented here.
- Standard Integrity restore request frame now accepts exact production app/channel scope as well as the existing sandbox scope. Actual native Android Integrity provider remains sandbox-only and must be wired separately. Production Integrity configuration requires exact trusted certificate set/app version and explicit provider transport; no real cert or project configured. Restoration still requires an existing acknowledged original source, fresh Google read correlated to its original installation, exact new installation proof, one-use durable challenge, recognized/licensed app and device integrity. This is app/device attestation, not independent proof of buyer identity.
- Paid download requires previously committed ownership, fresh Google verification, exact authenticated audited archive and separate installation admission; no grant can create ownership or acknowledge. Production restore signs with a separate dedicated receipt authority ID, rejects the content publisher key, and can issue a denial after refund. Actual production authority key/pin, separately reviewed purchase/acknowledgement composition, production native transport, trusted installation admission, restricted D1 adapter, deployment and environment configuration remain outstanding. The fixed review must be retired/recomposed on update; authoritative currentReview is required, not a client-supplied value.
- Local tests: 78 commerce tests and 8 release/startup/backup source checks passed. The new integration test uses disposable modules, an ephemeral synthetic publisher, in-memory SQLite, fake Google responses and synthetic archive bytes. It verifies signed restore on a distinct installation, replay rejection, wrong app and test purchase rejection, exact private grant, no duplicate acknowledgement reservation, refund projection and stale review refusal. No actual payment, Google write, production R2, D1, receipt signing key, app installation or real catalog signature. Production packaging and activation remain blocked. 370 FREE / 379 PAID (occasion_379) unchanged; Shhimo and other branches unaffected.


### Operator acceptance — production paid/restore policy
The operator's Windows run after 5953b5e reported 78 tests, 78 pass, 0 fail (684.681ms). No cloud write, real purchase or actual production receipt was reported.

### MO.6.10b — compose production authority and match the Android restore wire
- New explicit production host composition combines the reviewed paid policy, the production ledger/reader and Integrity restore, direct purchase reconciliation, and both exact private download gates behind the bounded HTTPS commerce handler. Fixture readiness is not exposed. The production composer is not invoked by any real host, and no real URL or credentials are supplied.
- The dedicated DB authority pin binds the exact reviewed policy snapshot, configured DB ID, endpoint, stable source HMAC digest, receipt public key, R2 identity, trusted Play signing certificate set and application versions. A wrong pin or populated unpinned ledger is refused; the initial authority intentionally requires an explicit future catalog/cert/version transition rather than silently repinning. The future actual D1 adapter must independently verify its real primary database identity, not merely pass a string property.
- Trusted host admission is required for every commerce route. Direct purchase challenges recheck installation admission after a consumed signed proof; restore and downloads also require independent admitted installation and exact policy. The separate trusted installation admission implementation and native enrollment/attestation flow are still outstanding. No buyer account identity or automatic new-device authorization is inferred from the Integrity verdict.
- Checkout CLAIM is refused by default. RECHECK can read authoritative observations but cannot acknowledge unless an explicit approved adapter AND a live independently managed approval callback are provided. The callback is checked before the second read, reservation and acknowledgement invocation. A closed window before reservation leaves no attempt; a closure after reservation does not silently retry. The test injects a mock acknowledgement adapter only, not a real Play write adapter. Fresh verified read after the single reservation remains mandatory. A future production checkout offer/readiness gate must prevent opening a native checkout when the actual service is not ready.
- Common Kotlin restore frame now permits the exact production app/channel pair; existing sandbox native transport defaults to SANDBOX and refuses production up front. A production transport requires an explicit expected channel and a separately supplied Integrity provider. Added host tests for exact Node/Kotlin vector and protected-key signing with a fake provider/endpoint. The real Android owner/launcher, Play Integrity production project, receipt public key pin, BillingClient and checkout controls remain disabled/unconfigured.
- Local verification: 80 Node commerce tests (including the HTTPS composition subtest) and 8 release/startup/backup source checks pass. Mock service tests cover read-only default, closed approval window, single explicit mock acknowledgement, immutable DB pin/rekey refusal, both exact grants, fresh-installation restore, replay, refund and stale review. Kotlin Android host test/compile execution requires the operator's SDK. No real production payment, cloud change, signed catalog or app packaging. 370 FREE, 379 PAID (occasion_379). Shhimo and other branches unchanged.

### Operator acceptance — production HTTPS composition and restore wire
The author reported BUILD SUCCESSFUL in 46s (39 actionable tasks: 7 executed, 32 up-to-date; configuration cache reused) after 4a646c8. This was the Android host/debug compilation check, not actual production deployment.

### MO.6.10c — independent production installation admission
- The composed production HTTPS authority now requires a fresh, separately branded Google Play Integrity verdict tied to a one-use production installation challenge, nonce, P-256 installation public-key fingerprint and exact installation signature. Exact recognized app ID, reviewed certificate set, trusted version, LICENSED and MEETS_DEVICE_INTEGRITY are checked server-side. The existing additional operator-controlled installation deny gate is retained and cannot itself admit an installation. Admission is not buyer identity, ownership, payment, receipt, or download authority.
- Durable primary storage atomically consumes the challenge before Google verification; challenge validity is 120 seconds. The short reviewed online admission is 900 seconds, bounded and cleaned up on online issuance/submit. Stored data is limited to challenge/binding digests and fingerprint, authority configuration hash and timestamps; no raw integrity token, public key, buyer identifier or purchase data is persisted by this gate. Every production purchase, restore and download route requires admission, independently of its other proof, ownership and archive checks. Offline signed rights and already installed content do not expire with admission.
- The production candidate authority pin domain changes to production-authority-installation-v1, so a prior candidate pin cannot be silently adopted. No production authority is deployed, and no migration/reset is performed. Actual restricted primary adapter, host ingress rate budget, provider credentials and reviewed live production policy still need provisioning. The sandbox routes remain unchanged and installation endpoints are off by default.
- Android now has an opt-in common signed admission client with a distinct protocol frame, exact injected existing key and fresh nonce, provider preparation before challenge, local signature verification, key continuity checks, and a bounded HTTPS adapter that accepts only the exact admission response. No automatic native provider/owner or production project, endpoint, signing configuration or checkout readiness is connected yet. The next stage must wire an explicit production Integrity provider and enforce admission before live checkout, restore and download, without treating admission as entitlement or creating user accounts. The real Android SDK check remains required on Windows.
- Local verification: 82 Node commerce tests and 8 release/startup/backup source checks passed. Synthetic positive/negative coverage includes distinct installation restore, wrong key/nonce/cert/version/license/device/hash/timestamp, single consumption of concurrent proof, expiry/refusal and renewed admission, no purchase or decision created by enrollment, and exact HTTP isolation. Host Kotlin tests cover exact cross-language vector, protected-key signing, key replacement, denied response and strict schema/expiry. No actual app installation, cloud write, paid content upload, real payment or catalog signature performed. 370 FREE / 379 PAID (occasion_379) unchanged. Shhimo and all other branches remain untouched.

### Operator acceptance - installation admission wire
The operator reported BUILD SUCCESSFUL in 2m 24s (39 actionable tasks: 8 executed, 31 up-to-date; configuration cache reused) after e733a7d. The prior filtered host suite did not select the two new production wire test classes; do not count those as executed. The following change corrects that selection.

### MO.6.10d - isolated native production owner and online admission
- Production composition now requires the exact non-debug Play-installed app ID org.syriacplatform, explicit reviewed version codes and exact current APK signer digest set, a separately reviewed non-test Cloud project, fixed publisher verifier, independent decision fence, separate receipt authority public pin, exact configured HTTPS hosts and production-only private R2 bucket. No reviewed real configuration is supplied yet. Actual Play Integrity still independently verifies the verdict; local installer/signature checks are defense in depth and not purchaser identity. Future reviewed configuration must account for platform signing-key transitions.
- An explicit production owner is available only in the non-packaging compile check. The existing native SDK lifecycle is shared with the sandbox factory; the sandbox retains its exact test project/host restriction. Standard Integrity is not warmed on cold start and no account, purchase or new installation key is created. Normal debug applications do not acquire the SDK.
- Production uses the existing protected installation key, separate no-backup runtime directory, authenticated signed catalog history and exact private grants with no bundled free-archive fallback. First startup may fetch signed metadata; existing history, installed reading and removal do not require network admission. Explicit signed metadata refresh does not create grants or rights.
- Every production Download, Update and Verify/Restore action requires fresh installation admission with the same key and host before inventory or archive work; no local admission lease cache, silent retry or fallback. Cold start and existing offline access are unaffected by admission expiry. This intentionally conservative per-action verification may add latency/provider usage; review caching separately if needed. Checkout quote and launch remain refused, and the production verification action uses RECHECK only. The real native inventory and checkout/readiness adapter, explicit protected-key enrollment, independent local decision fence, reviewed production configuration and launcher remain outstanding. Production packaging and publication remain held.
- Local verification: 82 Node commerce tests and 10 release/startup/backup source checks pass. The host-test selection now includes OccasionProductionRestoreWireTest, OccasionProductionInstallationAdmissionTest, and new ProductionOccasionOnlineAdmissionTest (exact local host policy, fresh action admission, failures and key/host continuity). Android SDK compilation and host-test execution remain required on the operator's Windows checkout; no production APK/AAB, installation, cloud write, signature, or purchase was made. Real author content untouched; 370 FREE / 379 PAID (occasion_379). Shhimo and other branches unchanged.

```powershell
cd D:\SyriacPlatform-Occasions
git fetch origin
git switch --detach origin/feature/occasions-library
cd platform
.\gradlew.bat :shared:testAndroidHostTest :androidApp:compileDebugKotlin -PremoteCatalogContractTest=true -PoccasionReaderCompileCheck=true
.\gradlew.bat :androidApp:compileReleaseKotlin -PoccasionProductionCompileCheck=true
```

### Operator acceptance - isolated native owner and online admission
The operator reported BUILD SUCCESSFUL for both checks after 41114e5: host/debug check in 1m 19s (39 tasks, 8 executed, 31 up-to-date) and held production compilation in 10s (21 tasks, 4 executed, 17 up-to-date). This includes selection of the previously excluded protocol test classes; no production APK/AAB or real integrity exchange was performed.

### MO.6.10e - explicit local enrollment and protected decision frontier
- A production-only first-library initialization function can explicitly create the existing dedicated nonexportable P-256 AndroidKeyStore installation key only on a reviewed Play-installed host and only if all known commerce roots and the production marker namespace are absent. Prove actual possession, pin its canonical public fingerprint in a new app-private no-backup file, force file and directory sync and read back. A valid matching existing pin is read-only; missing/changed/unreadable key, invalid pin or unpinned existing commerce state refuses use. An interrupted initial key-only creation can resume on explicit action with the same verified key only while no other commerce state exists. No silent replacement, key removal, account, server admission, receipt or ownership. A genuinely fresh reinstall can establish a separate installation; restoration still needs independent server verification.
- Production runtime requires the pinned installation identity before creating library/history storage. Online admission also checks the current local pin and key before and after the proof. The fixed production configuration now supplies the scoped OS fence instead of trusting an externally injected fence implementation. Existing sandbox config and key namespaces unchanged.
- Each exact production paid scope (including installation fingerprint) uses its own domain-hashed OS marker namespace. A nonexportable AndroidKeyStore HMAC key records the highest signed sequence/verdict independently of the two app-private signed decision slots; actual key usability, exact readback and conflicts are checked. The fence does NOT establish ownership. The coordinator publishes the new frontier before either file, then may retire only strictly lower markers in that scope after both signed slots and frontier agree; recheck before/after each deletion. This avoids unbounded normal marker accumulation. Max 32 retained markers per scope; repeated interrupted retirement may require connected recovery/review, not deletion or regeneration of the current frontier. Local OS state is not a hardware monotonic counter or defence against full OS compromise/rollback; if a newer revocation cannot be durably recorded before process loss, offline old-access prevention cannot be guaranteed. Existing offline access has no time expiry.
- New host tests model explicit enrollment, partial initial enrollment, existing-data/key-loss/mismatch refusals, real synthetic ECDSA statements, denial frontier after reopen, conflict/rollback/refusal, scoped retirement and interrupted marker publication/retirement. Fake marker storage is not a real AndroidKeyStore test. Local execution: 82 Node commerce tests and 12 release/startup/backup source checks passed. Android host tests and guarded release compilation require operator Windows SDK; actual keystore/file durability and phone restore on the eventual production package need further device validation. No launcher, real inventory/checkout wiring, actual production project, authority pin/hosts, real signing/publishing, purchase or cloud write. 370 FREE, 379 PAID (occasion_379); Shhimo and other branches unchanged.

```powershell
cd D:\SyriacPlatform-Occasions
git fetch origin
git switch --detach origin/feature/occasions-library
cd platform
.\gradlew.bat :shared:testAndroidHostTest :androidApp:compileDebugKotlin -PremoteCatalogContractTest=true -PoccasionReaderCompileCheck=true
.\gradlew.bat :androidApp:compileReleaseKotlin -PoccasionProductionCompileCheck=true
```

### Operator acceptance - local enrollment and protected decision frontier
Both previous Windows checks after 0dbb4a6 succeeded: host/debug in 29s (39 tasks, 8 executed, 31 up-to-date) and held production release compile in 9s (21 tasks, 4 executed, 17 up-to-date). This verifies compilation/host model behavior, not a live production device or actual AndroidKeyStore enrollment.

### MO.6.10f - production native read-only Play inventory
- The isolated production native owner now creates its own read-only Play inventory port (no caller-supplied inventory callback at that owner). The reviewed production host and current pinned protected installation must match before a native client is created, before the query, after the response and before returning. Native SDK connection and query run on the main dispatcher; local key/identity reads run on IO. Runtime still requires fresh server admission before entering inventory/download. Signed retained catalog supplies the exact non-consumable scope.
- The port exposes only connect, query INAPP, close; no product quote, checkout, acknowledgement, consumption, automatic reconnection, account ID, account or purchase-token persistence. The existing SDK row and response projection is extracted unchanged and compiled in the sandbox SDK paths and isolated production compile path. The sandbox read-only/checkout implementation is not included in the guarded production compile. No ordinary debug or Shhimo entry point changes.
- Each request owns one bounded session (20 seconds); update or disconnection invalidates that session; duplicate setup/query callbacks, malformed replies, timeout, cancellation, wrong scope/host/key, close failure, ambiguous or pending results cannot publish a candidate. All late callbacks are retired, with no reuse on a later request. Return only one unambiguous acknowledged matching purchased token to the existing signed server reconciliation/grant path. The acknowledgment flag is a local hint and never evidence of ownership. Unacknowledged inventory is intentionally not forwarded at this restore-only stage; it needs a separately reviewed checkout and server acknowledgment flow. Empty inventory does not mean authoritative refund/revocation; only a newer signed server denial can revoke local access. The server still must independently read Google purchase state and correlate source, scope and installation before signing. Refund notification/online authoritative reconciliation coverage and actual native device tests remain outstanding.
- Local verification: 82 Node commerce tests, 14 release/startup/backup source checks passed. New Kotlin host tests cover exact acknowledged scope, repeat fresh query, wrong app/channel/store/key, duplicate/ambiguous/pending/unacknowledged queries, disconnect/update/error/duplicate callback, timeout/cancellation/close failure and late callback isolation. These use a fake client, not live BillingClient. Android compilation/host execution remain required; run the separate existing checkout host-test flag to exercise the extracted SDK projection and existing sandbox bridges too. The actual production checkout, launcher, catalog signature/upload, production credentials and real purchase remain held. 370 FREE / 379 PAID (occasion_379); no changes to Shhimo, other branches, phone data, Google Play or cloud.

```powershell
cd D:\SyriacPlatform-Occasions
git fetch origin
git switch --detach origin/feature/occasions-library
cd platform
.\gradlew.bat :shared:testAndroidHostTest -PremoteCatalogContractTest=true -PoccasionCommerceCheckoutHostTest=true
.\gradlew.bat :androidApp:compileReleaseKotlin -PoccasionProductionCompileCheck=true
```

### Operator acceptance — production native inventory
The author reported BUILD SUCCESSFUL after c9e0dc5 for the flagged Android host tests (2m 2s; 33 tasks, 17 executed, 2 from cache, 14 up-to-date) and held release compile (34s; 21 tasks, 8 executed, 13 up-to-date). No live production purchase, package or server change.

### MO.6.10g — localized production price, display only
- The held native production owner now composes a separate read-only price port. Its explicitly reviewed immutable binding-to-purchase-option policy must match the exact current signed paid catalog binding, app, channel, store and nonconsumable product. No option mapping is supplied by UI, raw Play results or the catalog alone, and no real option or price is configured in this commit. The production composition must eventually supply the same reviewed purchase option as the authority policy.
- Each explicit read requires a current available/uninstalled/unknown paid revision, pinned installation and fresh server installation admission. Read exact INAPP product details from Google Play; return only one matching regular buy option, with no promotional, rental, preorder, limited quantity/time or unfetched/ambiguous results. No price fallback, fixed CHF price, SDK detail cache, offer token storage, entitlement decision or checkout approval. Currency, integer price micros and localized formatted label must pass the existing price validation. The bounded 20-second read closes its client; setup/query failure, duplicate callbacks, disconnection, cancellation, changed pin and close failure refuse display. Local price is informational, not proof of eligibility/ownership or a server readiness decision.
- Production management has a distinct display-only View price action, a localized informational dialog with Close only (Arabic/English/French/German), and unavailable status. The sandbox View test price, confirmation and one-shot checkout remain separate. Production checkout targets remain empty and both quoteCheckout and launchCheckout still reject production. No new start-up SDK use, actual production launcher, packaging, publication, signing, purchase, Play writes or cloud changes. 370 FREE, 379 PAID (occasion_379). No other branch changes.
- Local verification: 82 Node commerce tests; 15 production source/backup/compile checks passed. Added five Kotlin host test methods for localized fresh pricing, exact immutable mapping, missing/wrong/non-base replies, invalid prices, admission/SDK failure, duplicate callbacks, timeout/cancellation and late callback isolation. Actual Android host tests and guarded native release compilation require operator Windows SDK. The production price UI is not yet reachable from a released application. Before enabling checkout: signed server readiness, fresh local inventory and re-quote/confirmation, exact correlation and durable retry/uncertainty policy, production acknowledgement and reconciliation review. Real price and supported regions must be separately selected by the author in Play Console.

```powershell
cd D:\SyriacPlatform-Occasions
git fetch origin
git switch --detach origin/feature/occasions-library
cd platform
.\gradlew.bat :shared:testAndroidHostTest -PremoteCatalogContractTest=true -PoccasionCommerceCheckoutHostTest=true
.\gradlew.bat :androidApp:compileReleaseKotlin -PoccasionProductionCompileCheck=true
```

### Operator acceptance — production native price
Both checks after d68b21b succeeded: Android host tests 1m 50s (33 tasks, 10 executed, 23 up-to-date), held production compilation 48s (21 tasks, 8 executed, 13 up-to-date). No live pricing or production transaction was exercised.

### MO.6.10h — signed production checkout readiness, held
- Default production composition exposes neither readiness route. Explicit separate checkout-readiness approval, acknowledgement approval and live windows are required. The host checks the immutable authority/ledger identity, current authenticated catalog and archive, exact reviewed paid product and buy option, admitted installation and no existing direct source, decision or restored association for that installation scope. Any known prior state conservatively blocks a new checkout; repurchase policy remains to be reviewed.
- The server issues a 60-second, one-use, bounded D1 challenge. The protected installation signs a canonical frame binding the complete paid scope, exact catalog/revision/ZIP digest, reviewed buy option, challenge and nonce. A consumed challenge cannot be reused after the window closes/reopens, and parallel submits produce at most one response. The distinct authority signature binds the request hash and a 30-second interval. No Google purchase read/write, entitlement, receipt, object grant or actual checkout is performed by this protocol. It is a readiness snapshot, not a reservation or a guarantee of purchase eligibility. Native fresh inventory, re-quote/confirmation and durable launch/correlation/reconciliation still need review.
- The held Android config can construct the matching production-only client with the existing key, local pin/identity check, bounded exchange, exact HTTPS paths, strict signed-response schema, verified request hash, time interval and distinct authority-signing domain. No invocation from runtime startup or price UI; no persisted response, checkout approval or native checkout port. Release launcher and packaging remain blocked. No real configuration, deployment, catalogue signing/upload, new purchase, permission changes or real entitlement. 370 FREE / 379 PAID (occasion_379); other branches unchanged.
- Local verification: 83 Node commerce tests and 16 production startup/compile/backup source checks passed; isolated SQLite/synthetic signatures only. New selected Android host tests check the cross-language wire vector, real synthetic ECDSA validation, wrong domain/digest/signer/expiry, exact request and local installation-key changes. Android host execution and guarded release compilation still require the Windows SDK. Cloud D1 behavior and actual Android device behavior not yet validated for this production-only protocol.

```powershell
cd D:\SyriacPlatform-Occasions
git fetch origin
git switch --detach origin/feature/occasions-library
cd platform
.\gradlew.bat :shared:testAndroidHostTest -PremoteCatalogContractTest=true -PoccasionCommerceCheckoutHostTest=true
.\gradlew.bat :androidApp:compileReleaseKotlin -PoccasionProductionCompileCheck=true
```

### Operator acceptance — production signed readiness
Both Windows checks after 70faad7 succeeded: 1m 31s (33 tasks, 11 executed, 22 up-to-date) and 27s (21 tasks, 8 executed, 13 up-to-date). This is host/compile acceptance only.

### MO.6.10i — held native checkout and purchase recovery
- Extend the isolated production native owner with a default-off checkout port; an explicitly approved composition must provide a foreground Activity. The existing price display remains available when no checkout port is configured. Reuse the reviewed regular non-consumable option and fresh Play price for a distinct localized confirmation. Before launching, require an unchanged exact current target, unknown access, freshly matching localized price and option, complete empty matching inventory, protected installation, signed authority readiness and a resumed Activity. No fallback price or cached SDK details.
- Write a small scope-specific private durable attempt marker before opening the Play UI. The production correlation is the same canonical SHA-256 value as the server read adapter. SDK callbacks are notification only, not evidence of payment or ownership; one fresh inventory read after launch can enter signed RECHECK. A subsequent explicit Verify action can recover a single exact unacknowledged or acknowledged candidate; pending, ambiguous and failed observations do not create rights. Explicit fresh complete empty inventory may remove the local uncertainty hold so the author can initiate a new quote; it does not revoke ownership or prove that a prior payment cannot complete later. Google Play remains the authority for non-consumable inventory. Paid archive delivery still requires acknowledged inventory and fresh server authorization. No client acknowledgement, consumption or automatic repeated checkout.
- Local verification: 100 Node tests passed, including the production authority composition recovery through RECHECK and release/startup/backup source checks. New selected Kotlin tests cover exact confirmation binding, price change, inventory refusal, attempt hold, recovery and shared server correlation vector. Actual Kotlin compilation and Android host execution still require the Windows SDK; native checkout and lifecycle behavior remain untested on a real production device. The release launcher, actual acknowledgement transport and recovery after a failed acknowledgement reservation, production configuration, deployment and catalog publication remain held. No real purchase, Google Play permission/write, cloud write or app install. 370 FREE / 379 PAID (occasion_379); no changes to Shhimo or other branches.

```powershell
cd D:\SyriacPlatform-Occasions
git fetch origin
git switch --detach origin/feature/occasions-library
cd platform
.\gradlew.bat :shared:testAndroidHostTest -PremoteCatalogContractTest=true -PoccasionCommerceCheckoutHostTest=true
.\gradlew.bat :androidApp:compileReleaseKotlin -PoccasionProductionCompileCheck=true
```

### Operator acceptance — held native checkout
Both Windows checks after bb4f206 passed: Android host tests in 13s (33 tasks, 2 executed, 31 up-to-date), and held production release compilation in 29s (21 tasks, 8 executed, 13 up-to-date). This is not a native production checkout/device result.

### MO.6.10j — production acknowledgement and recovery, held
- Implement the fixed one-time-product Google Play Developer API POST (https://developers.google.com/android-publisher/api-ref/rest/v3/purchases.products/acknowledge) in the production authority, using the independent dedicated credential supplier and transport only with explicit acknowledgement approval and a live write window. Reject the old arbitrary acknowledgement callback. Match exact production app and reviewed product, independently verified purchase evidence, scope and installation; reserve durably before POST and repeat live admission/window checks after credential acquisition. Refuse late starts (more than 30 seconds after reservation), no redirects, 15-second HTTP deadline, no payload or provider response retained. HTTP status is never entitlement evidence; only the subsequent fresh ProductPurchaseV2 read and committed acknowledgement can yield a signed owned decision.
- Production-only source schema adds an atomic per-source acknowledgement timestamp and count. Each additional explicit authenticated RECHECK requires two fresh matching unacknowledged provider reads, an existing durable receipt, live write approval and at least 60 seconds since the committed previous reservation. There is no autonomous retry loop or arbitrary three-attempt lifetime lockout; a transient outage must not permanently strand a still-valid purchase. Already acknowledged or revoked sources cannot reserve again. Reconciliation after a response is lost does not repeat a POST if Google already confirms acknowledgement. Keep the sandbox single-attempt SQL and bridge allowlist unchanged. No migration of the earlier prototype schema; startup refuses it without altering old data. A fresh production-only DB is required.
- Local execution: 101 Node commerce/source checks passed. Extended synthetic HTTP integration verifies refusal of test purchases and disabled write config, exact fixed POST and headers, concurrent neutral 204 response, durable cooldown across host restart, failed POST, closing the window during credential acquisition, late credential acquisition, successful provider acknowledgement followed by lost response, no duplicate POST after acknowledgement, fresh restore/download and refund. Added a no-migration test for the prior production candidate schema. No Android code changed so the accepted previous Windows host/compile checks remain applicable.
- Remaining release work: actual primary D1 binding/transport and host runtime/startup, separate production resources and keys, reviewed catalog/archive data, real Play application credentials and integrity configuration, held Android launcher/package integration, end-to-end production-intended internal testing. A fresh installation cannot restore an unacknowledged purchase that has not yet been tied to an acknowledged original source; Google may refund if confirmation never completes. Current readiness conservatively blocks repurchase once a prior source/decision is known. No background acknowledgement job yet. Resolve these operational/policy limitations before broad public paid availability. No actual cloud write, production permissions, catalog signature/upload, payment, phone data or other branch changes. 370 FREE / 379 PAID (occasion_379).
