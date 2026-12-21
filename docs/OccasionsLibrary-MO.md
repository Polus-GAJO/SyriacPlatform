# Occasions Library — MO.1 architecture and verification plan

> **Latest status (2026-12-18):** MO.1 agreed, local MO.2 and MO.3 tested/accepted in the documented Android scope, now extended to OccN 370/378/379 by author report; MO.4 visual design accepted. MO.5/MO.6 remain open. See the final verification ledger and three-occasion handoff. The MO.1 inventory and gate definitions below are historical/planned context.

Date: 2026-12-17. Source inspection checkpoint: `23f2ecb7475f7a4eda2e42700842f1254b2dcc58`,
branch `feature/shared-navigation-ui`. Status: MO.1 design and static
inventory; implementation and runtime verification are pending.

## 1. Author decisions and scope

The author approved a dark-green velvet book cover with gold Syriac
typography, a title and an expandable table of contents. Before drawing
the home, the author identified that changing the configured Occasion
ID replaces the single preview. The agreed target is one Occasions app
in which users select, download and add individual occasions to their
own offline library. The existing single-occasion standalone preview
(and potential single-occasion application) must remain possible.
Start with two local packages, without a server or store integration.
Do not infer approval of purchase, licensing, hosting, catalog order,
exact Syriac title or commercial release decisions.

Preserve the accepted Shhimo visual baseline (code `3233524`,
acceptance docs `23f2ecb`), LG/SN internal presentation, Phase 12A
baseline, application IDs and versions. Phase 13 is deferred for the
Mac; MO is an additional bounded scope, not a renumbering of Phase 13
or 12B. No branch merge, file deletion, publication, package format
version bump, or Author Database migration is authorized by MO.1.

## 2. Evidence from the inspected source

| Area | Current boundary | Consequence |
| --- | --- | --- |
| Author export | `author-database/tools/modSchemaExporter.bas`: ExportOccasionForPlatform/ExportOccasionData selects OccN and exports one directory | Keep independently exported complete source slices. |
| Source and package generation | `AuthorSourceDataLoader.load` requires exactly one Occasion row; `OccasionPackageBuilder`, `OccasionPackageBuildConfig.developmentPreview`, `SchemaV1NavigationMapper` and `SchemaV1PreviewPackageAssembler` build one occasion | Reuse existing per-occasion pipeline. Do not turn it into a bulk JSON concatenator. |
| Gradle staging | `buildtools/build.gradle.kts` buildOccasionPreview selects one occasion ID and writes generated/occasion-<id>-preview; `platform/shared/build.gradle.kts` stages that package into Compose resources files/ | Changing occasionId substitutes a package at build time. This is not a device library or install manager. Preserve the single-preview task and software-only builds. |
| Manifest and package | `PackageManifest` contains packageId, packageVersion, contentVersion, profile and compatibility; `PackageProfile.OCCASION`; existing preview packageId is org.syriacplatform.preview.occasion<id> | Independent logical package identity and content revision are already expressible. A Library app is not required to use a monolithic FULL_LIBRARY profile. |
| Package loader | `PackageSource.readBytesOrNull`, `ApplicationPackageLoader` and existing compatibility/validation chain | Reuse an isolated source per package; ResourcePackageSource currently reads Res files/ paths. |
| Runtime | `ApplicationPackageContentRepository` caches a single RuntimeContentStore under a mutex; RuntimeContentIndex maps bare typed IDs; RuntimeContentSource exposes a single snapshot | No unrestricted global lookup across stores. Keep package ownership and revision explicit at the library/session boundary. |
| Validation | CanonicalIdUniquenessRule, TextOccurrenceIdUniquenessRule, DefaultEntryPointUniquenessRule require uniqueness within one package; navigation mapper gives each preview a default entry point | Two individually valid packages can fail if naively concatenated (duplicate IDs, defaults, paths). |
| Navigation | ContentService/ContentRepository accept bare item, melody, note and performance IDs; AppSessionState carries occasion, sequence, item, melody, notation position, not package ID; MainActivity saves these fields | Route through the exact open package; qualify navigation/session restoration before adding a second live package. |
| Audio and timing | DefaultPlatformServices creates ComposeResourceMediaResourceResolver; MediaResourceResolver receives MediaAsset, uses Res.getUri; Android backend consumes URI; PerformanceTextOccurrencePlaybackController accesses the bound ContentService | Inject a source-bound media resolver and preserve one player/backend owner. No fallback to a same-named file in another package. |
| Notation | App.kt MelodyNotationSection has a loadNotationBytes injection, otherwise Res.readBytes("files/..."); NotationSessionCache keys images by path and notation lists by MelodyId; cache documented as per session | Pass source-bound reader; recreate/revision-scope cache on switch. Same path or melody ID cannot serve stale bytes from A to B. |
| Search | RepositorySearchService holds one prepared delegate and one store; SearchNavigationResolver uses that store's index, SearchLiturgicalContext has contextual IDs/positions | Build library search above existing per-package services; pin result scope/revision and invalidate stale results on library changes. |
| Favorites | FavoriteTarget.OccasionPrayer = occasionId/prayerId/ExistsIn.ID; FavoriteNavigationResolver uses one index; JsonFavoritesStore is versioned and atomic | Reuse existing persistence for the single author namespace; route through registry and retain missing targets. No favorite deletion, overwrite or schema bump for MO.1. |
| Audit | PackageTraceability fingerprints content/media; StandalonePackageAuditTest and existing source/media/package audits exercise one package | Audit each package separately before admission; add cross-package and lifecycle checks. Traceability hash is not publisher authentication. |

Existing specification alignment: ApplicationPackageSpecification
sections 16.1 and 33 describe stable logical package identity and the
Occasion profile (selected occasions); principles 3–6 require stable
identity, explicit structure, self-contained immutable snapshots.
CoreEngineArchitecture v1.0 sections 5.6–5.10, 5.14–5.15 and 6.46
already abstract bundled/local/downloaded sources, media resolver and
package switching. Section 6.46 and runtime-session separation explicitly
do not allow cross-package entity visibility without a future
architecture. MO adds a library orchestration layer outside the
isolated sessions, not a relaxation of per-package validation.
The approved Phase 11 identity policy records the author's confirmation
that ExistsIn.ID is stable during edits and deleted IDs are not reused;
actual two-package fixtures and multi-day Occasion navigation remain
unverified.

## 3. Architecture decision — independent package sessions

One app, many immutable packages. Initially one independently exported
Occasion per installed package, one active reading context, one local
library catalog. Do not merge packages, flatten all RuntimeContentIndex
maps, force a FULL_LIBRARY profile, or switch the global Gradle property
to add content. Keep the existing single-occasion build and current
Schema-v1 JSON shape.

```text
SyriacAuthorDB
  |-- Export Occasion A --> existing Build Tools --> Package A
  |-- Export Occasion B --> existing Build Tools --> Package B
                                                    |
      Catalog (available) ---- Package Manager ---- local registry
                                                    |
                                          Library Coordinator
                                          /                 \\
                               Package A session       Package B session
                               source/store/index      source/store/index
                               search/media access     search/media access
                                          \\                 /
                            shared reading UI, search orchestrator,
                       one preferences/favorites owner, one audio owner
```

These are proposed responsibilities, not existing implemented class APIs:

- Catalog: stable logical package ID, authored Occasion ID, author-chosen
  name/order, available revision and compatibility, declared package size
  and later trusted download metadata. Distinguish available from
  installed; only installed items are readable/searchable offline.
- Installed registry: durable mapping of admitted package identities and
  revisions to app-managed content roots. The registry, not directory
  names or resume state, determines which packages are installed.
- Package Manager: imports a local package through an adapter first;
  remote fetch/installation is later. Validate before publishing an
  installed record; never reconfigure an existing package by mutating
  its files in place.
- Library Coordinator: supplies the catalog/home list and opens a
  specific validated package snapshot. Package sessions own source,
  repository/store/index and scoped reading/search/media services.
  They do not create competing audio engines, favorites stores or
  preferences for each occasion.
- One reading UI using the approved shared components (commonMain).
  Bind the current package at composition/navigation boundaries; do not
  duplicate page logic for Android and iOS or for each occasion.
  App-private filesystem/atomic operations/native audio URI/transport
  are platform adapters. The embedded ResourcePackageSource remains
  usable for Shhimo and single-occasion previews.

The local prototype can use two separate PackageSource adapters
(in-memory fixtures for common tests, separate app-private prepared
package roots for device tests). No real download transport, archive
format, server or payment dependency is needed in MO.2. Preserve
ordinary software-only tests and the existing development task.
Keep generated media and exported data out of Git.

## 4. Identity, ownership and revision rules

| Identity | Rule for this milestone |
| --- | --- |
| Logical package | Manifest packageId: unique and stable through content revisions. Use the existing preview scope only for local tests; decide production ID mapping explicitly before distributing. |
| Snapshot | (packageId, contentVersion). PackageTraceability's SHA-256 is an equality/fingerprint value, not an ordinal; do not compare hashes to determine newer/older. A future authenticated catalog needs a release ordering/revision policy. |
| Authored occasion | One author-data namespace in this app initially; unique OccN. The registry may not admit two active packages for the same Occasion ID in this scope. Explicit replacements only. A later additional namespace or authored context variant requires an identity migration decision, not guessing. |
| Contextual prayer | Existing ProjectionIdFactory combines Occasion and Prayer IDs into deterministic sequence ID; generated sequence IDs and positions are runtime navigation, not stored favorite identity. |
| Liturgical item/verse | Preserve ExistsIn.ID and ExistsInText.ID, exact authored membership and ordering. Same bare IDs can occur in different valid package snapshots; never assume the payloads are identical or silently remap. |
| Runtime references | Owning package/snapshot plus typed ID, then resolve relations within that store. Contextual navigation must check occasion/sequence/item/verse membership; reject missing or ambiguous context. |
| User data | One favorites store for Occasions; retain existing authored (OccN, Prayer ID, ExistsIn.ID) targets under single namespace. Resolve registry by unique OccN, then exact context. Content version, package path, text/title, melody and order are not favorite keys. Missing/uninstalled/changed targets remain saved and explicitly unavailable. Shhimo targets unchanged. |
| Resources | Logical MediaAsset ID is not binary fingerprint. Resolve asset path only relative to owning validated source. Cache keys are package/revision scoped (or isolated cache per session); no cross-package path or ID fallback. |

An update must be treated as replacement of an immutable snapshot for
the *same* logical package. Persisted favorites resolve against current
content, not old sequence numbers. Open search results and playback
queues are snapshot-bound; on switch/update/remove stop playback and
cancel/release affected operations, then re-resolve explicitly or
return to an available parent/home. Never combine a new index with an
old media resolver. For MO.2 explicit switch/load is sufficient;
MO.3 defines exact restored-session fallback and cache invalidation.

Do not remove duplicated bytes based on equal authored IDs or file names.
Separate packages may legitimately contain overlapping canonical texts
or revised binary recordings. Physical deduplication, if measurements
justify it, is a later verified content-addressed blob store with
per-package references and safe lifetime accounting; hash equality for
byte reuse does not merge authored identities or change media ownership.
Until then duplication across isolated local packages is intentional.
No global deduplication claim. Reuse within each current package remains.

## 5. Search, presentation and lifecycle

- MO.2: list two local valid occasions, select A/B/A using the same
  reading screens, retain distinct content and media bindings. Make
  empty registry and invalid/incompatible package behavior explicit.
  Scope any search/favorites available during this trial to the active
  package, or disable library-wide features clearly until MO.3; do not
  present partial results as a complete library search.
- MO.3: search all installed packages with the existing normal/precise,
  multilingual matching logic. Search result ownership includes
  package/snapshot; contextual hits remain distinct even when text or
  IDs match. Decide canonical grouping with exact identity and declared
  namespace, retain all context paths, never merge by bare display text
  across packages. Define consistent global result ordering,
  pagination and cancellation before presenting a merged page. Do not
  concatenate individually paginated results and call them one global
  page. A library snapshot change invalidates stale results/prepared
  caches; explicit package-level failure is not an empty success.
- MO.3: integrate favorites through registry; opening a saved result
  selects its package, revalidates authored membership and opens the
  correct reading location. Removing or updating content does not
  remove favorites. Keep search and favorites independent of catalog
  network availability.
- Measure retained store/search caches and playback/notation memory;
  bound or lazily load inactive sessions; no eager decoding of all
  media. Release old sessions and stop one owned audio queue on invalid
  context. Device rotation/recreation must not change source package.
- MO.4: apply author-approved flat dark-green velvet background, gold
  Syriac title and scrollable real table of contents (no decorative
  capsules), search/menu shared glass. Final title, ordering, add
  screen and visual details await author input. The source Occasion
  row has OccSort/day/month fields but current runtime Occasion does
  not expose them; do not infer calendar or ordering from IDs. Define
  explicit catalog ordering from approved author metadata. Preserve
  portraits/landscape, accessibility and accepted shared internals.

## 6. Future install/update boundary (MO.5–MO.6)

Design local states for available, acquiring, validating, installed,
update available and failed; removed items retain user data. Catalog
may be cached, but offline reading never requires an online catalog.
Only one active revision per package in the local registry, with a
previous-good snapshot retained until a validated replacement and
registry commit. A failed/canceled import cannot corrupt the old
installation or expose a partial package. Use app-owned storage,
write/extract to separate staging, verify manifest identity, expected
byte sizes/integrity, package compatibility and references, media
availability, then atomically publish/install. Recover from interrupted
operations and out-of-space safely; no automatic deletion of external
or author files. Validate canonical path containment; reject traversal,
absolute paths, symlinks/unsafe archive entries, duplicate paths,
oversized or excessive entries. Authentication for remote catalog
and package metadata/download hashes, transport/security threat model,
entitlements and policy are separate design/implementation tasks
before remote distribution. Existing content hash is not a signature.
Do not claim online security or purchase readiness at MO.1.

## 7. Staged implementation and acceptance gates

| Step | Deliverable | Gate |
| --- | --- | --- |
| MO.1 | Architecture, inventory, scope and test plan (this document) | Static inspection; author agreement and choose two real Occasion exports. No code/runtime tests claimed. |
| MO.2 | Local independent packages, source/session boundary, registry/list, shared reading entry | Two isolated fixture stores; collision and invalid-package tests; build/audit both actual packages; A/B/A device reading, correct audio and notation resource when available. Single preview/Shhimo regression. |
| MO.3 | Cross-library navigation/search/favorites, revision lifecycle | Exact contextual identity, installed-only search, deterministic pagination, stale/cancel behavior, shared favorite persistence, missing/reappearing item, update/remove safety; memory and device checks. |
| MO.4 | Book cover and real index | Author approval, Android portrait/landscape/accessibility, no internal visual regressions. |
| MO.5 | Catalog/selection and package lifecycle UX + safe staged local installation/update | Atomic publication, failure/cancel/no-space/restart, unchanged user data, no destructive external effects; explicitly separate real remote source. |
| MO.6 | Actual distribution source | Choose hosting/authentication/rights/entitlements/catalog policy; verified remote download and offline use; security, sizing and production regression; align dependencies with Phase 13/12B. |

Common tests should deliberately fabricate packages A/B where a
canonical ID, media path and even an occurrence ID overlap but payload
or bytes differ, and two distinct Occasion IDs produce unique sequence
IDs. Assert correct package scope, separate validators/defaults, exact
route, no stale cache or cross-source fallback, and safe refusal of a
duplicate Occasion mapping. Real author packages should complement the
synthetic adversarial fixtures: two nonempty distinct occasions,
preferably one containing audio/notation and both with shared text or
melody membership. Include invalid manifest, broken reference, missing
media, unsupported compatibility and interrupted import negative tests.
Test available/empty library, no audio, no notation, missing/future
content, each relevant existing reading mode, landscape, process
recreation, preferences and Shhimo unsupported-library behavior.
Do not infer real package validity from source inspection.

## 8. Preparation on the author's Windows workspace

The known prior preview is Occasion 379 (Phase 12A audit); current
files are local and not available in the Git source inspection.
First list existing exported occasion directories and select a distinct
second ID. Read-only PowerShell:

```powershell
Get-ChildItem 'D:\SyriacPlatform\author-database\exports' -Directory -Filter 'occasion-*' |
    ForEach-Object {
        $csv = Join-Path $_.FullName 'Occasion.csv'
        if (Test-Path -LiteralPath $csv) {
            Import-Csv -LiteralPath $csv | Select-Object OccN, Occasion, OccSort
        }
    } | Format-Table -AutoSize
```

If necessary, use the established Access single-occasion export workflow
to prepare a second export, without replacing the first. Later generate
both preview outputs in their existing separate build directories and
audit them individually with the established Phase 12A commands. Do
not copy packages over the currently installed Shhimo or reference
assets or modify development-content.properties at this checkpoint.
Do not run a destructive cleanup. Final two fixture IDs,
local media completeness and device/build outputs still need the author.

## 9. MO.1 verification limits and handoff

Inspected GitHub source at the immutable checkpoint above, including
package source/loader, validators, content runtime, media/audio,
notation cache, search, favorite store, session and current roadmap.
This confirms current code boundaries, not successful multi-package
behavior. No build/test/device execution, no local export inspection,
no package format/version change, no runtime code change, no iOS test.
PlatformBlueprint v1.0 could not be decoded as UTF-8 via the connector;
the architecture/specification, content model, domain/roadmap and
actual source were used. Preserve reference documentation versions.
Next: choose two real exports and create a dedicated implementation
branch from this accepted visual baseline (when agreed), then MO.2
small tested changes. Keep author-visible verification separate from
automated results.

## 10. MO.2.1 — Local validated session foundation (2026-12-17)

The author reported existing exports for 107, 127, 2, 3, 370, 378, 379,
4, 41, 64, 79, 84, and identified 370/378/379 (380 export possible) as
appropriate candidates. Use 378 (cross procession rite) and 379 (cross
veneration rite) as the first distinct packages, retain 370 as a
possible subsequent addition; actual relationship/overlap and freshness
are not yet verified. Occasion 378 has OccSort 74; 379 has OccSort 85.
Start separate branch `feature/occasions-library` from MO.1
`d6ae2c9`; the visual branch remains unchanged.

Implemented a small, in-memory `LocalOccasionLibrary` in commonMain:
admit a prepared immutable PackageSource with expected manifest ID
and authored Occasion ID; require OCCASION profile, exactly one matching
Occasion, stable nonblank content revision and no duplicate logical
package/Occasion mapping. It uses the existing repository/loader/
validator. Repository caches a validated manifest/store snapshot
together, preserving one canonical read per source and existing
repository APIs; no schema change. Duplicate, unreadable, invalid
or mismatched sources leave earlier admissions intact. Two concurrent
admissions cannot overwrite each other. Open by Occasion ID returns
the per-package session with its original repository, store and
source-bound small media reads; no cross-package fallback.
The registry is in memory, retains the two test stores, and validates
metadata only. It is not a persistent installer or a physical media
integrity guarantee; streaming audio, Android source/URI adapter,
navigation/UI switching, cache/eviction, cross-library search,
favorites, updates/removal and remote transport are later work.

Added four common tests (same item/media IDs and path with different
content; A/B/A and single manifest read; mismatch/duplicate/broken
reference; missing media/read failure; concurrent duplicate checks).
Added an opt-in Android host test for two actual generated preview
directories, which admits independently, resolves all prayer/items,
checks declared media presence/nonempty beneath its owning root,
reports actual overlaps and tests A/B/A with no replacement. This is
read-only file/path availability, not decode/playback/byte authentication.
Host integration Gradle properties select the two test classes and
avoid the default preview generation dependency; all existing modes
and default task behavior are retained.

Run from the author's Windows platform directory after preparing both
existing individual previews. Do not replace an existing generated
directory or application assets without author agreement.
```powershell
.\gradlew.bat :buildtools:buildOccasionPreview -PoccasionId=378 --console=plain
.\gradlew.bat :buildtools:buildOccasionPreview -PoccasionId=379 --console=plain
.\gradlew.bat :shared:testAndroidHostTest "-PlibraryPackageA=D:\SyriacPlatform\buildtools\build\generated\occasion-378-preview" "-PlibraryPackageB=D:\SyriacPlatform\buildtools\build\generated\occasion-379-preview" -PlibraryOccasionA=378 -PlibraryOccasionB=379 --console=plain
```
Only run a preview build when the corresponding output directory does
not already exist or the author explicitly agrees to rebuilding it.
The host test deliberately does not regenerate the directories.
An old existing preview is an immutable test snapshot, not evidence
of the latest AuthorDB export. Full baseline test and debug builds
after the focused test will be separate checks.

Verification: static source consistency review only. The execution
environment has no configured Gradle/Android workspace or actual
author/media data; no local compile, test run, APK or device verification
claimed. Pending author logs and then MO.2.2 Android local-source and
navigation integration, with one shared reading UI. No Shhimo UI,
version, release, merges or local file deletion.

## 11. MO.2.1 host test confirmation — 2026-12-17

The author ran the focused Windows integration command against the two
prepared directories on checkpoint `5426677` and confirmed successful
completion. Supplied output:

```text
LIBRARY VERIFIED: OccN=378; prayers=1; items=2; media=2
LIBRARY VERIFIED: OccN=379; prayers=1; items=23; media=43
LIBRARY OVERLAP: item IDs=0; media IDs=0
LIBRARY A/B/A OK: two independent validated sources; no package replacement.
BUILD SUCCESSFUL in 1m 19s
33 actionable tasks: 7 executed, 26 up-to-date
Configuration cache entry stored.
```

This establishes host-level independent validation, declared media
availability and A/B/A identity for the two real snapshots. No real ID
overlap was observed, so deliberate collision coverage remains in the
synthetic common test. No device decode/playback, installation, download,
full regression or iOS success follows from this output.

## 12. MO.2.2 — Android two-package reading preview (2026-12-17)

An explicit opt-in debug build stages existing generated packages into
separate Android asset roots, writes a small ID catalog and bypasses the
reference app's single-Occasion Compose content staging for this build
only. No regeneration or modification of source packages, author data,
development-content.properties, existing favorites, or Shhimo assets.
The build's own derived staging directory and debug APK can be replaced
by the build task. Without the property, existing single preview and
Shhimo routes are unchanged. The property is restricted to an exact
:androidApp:assembleDebug request, not a release or combined build.

The Android adapter validates each catalog entry through LocalOccasionLibrary;
only admitted entries may be selected. The neutral scrolling common UI
lists all admitted occasions. Each selection opens the same shared App
at Occasion Details with the selected package's repository and a new
scope for media and notation. Direct audio URIs use the selected Android
asset root; notation bytes use explicitly declared package-relative paths;
no Compose media fallback when a library resolver is supplied. On return
to the library the active reader is withdrawn, audio stopped and platform
shutdown attempted before allowing another reader. No second playback
owner is deliberately kept alive. Navigation/notation caches remain scoped
to the active composition, and the Android ViewModel retains the selected
reader/snapshot through rotation. Process death deliberately returns to
the library list. Common tests add scoped path and media ownership assertions.
A failed package admission is shown as an error while valid entries remain.

This is a local APK-bundled smoke test only; not the intended distribution
experience. The listing is not yet the approved green cover; cross-library
search and favorites are intentionally not wired in the preview, and no
existing favorite records are modified. No global catalog, download,
installer, removal, revision switching or purchase service. Those remain
MO.3–MO.6. The prior single-occasion preview retains its existing search
and favorites. iOS is not implemented or verified here; the library and
reader presentation are common, native source/media adaptors platform-specific.

### Author Windows verification

From `D:\\SyriacPlatform\\platform` on feature/occasions-library after
fast-forwarding to the new checkpoint, using the already verified folders:

```powershell
.\\gradlew.bat :androidApp:assembleDebug "-PlibraryPreviewOccasionIds=378,379" --console=plain
```

After successful build, optionally install the debug APK over the existing
reference Android app (not Shhimo); compatible signing is needed to retain
existing app data. Do not uninstall if installation is refused.

```powershell
adb install -r .\\androidApp\\build\\outputs\\apk\\debug\\androidApp-debug.apk
```

Verify the index has both names; open 378 and its prayer/items, return
using the shared visible navigation arrow, open 379 and test its reading,
recording and notation when available; return to 378 and check the same
content, no stale audio or notation. Test rotation while in the index and
in a reader, back arrows, and restart. Report build and install output plus
observations; then rerun the focused MO.2.1 host test (section 10), single
preview and shared/Shhimo regression separately. Existing device-local
preferences are reused for the trial; no new favorite data written.

Verification at implementation checkpoint: source consistency review
only; the assistant cannot run Gradle/Android against the author's local
packages/workspace. Build, installation, A/B/A navigation and media device
observations remain pending. No version change, merge, release, source
package deletion or claimed iOS verification.

### MO.2.2 build wiring correction — 2026-12-17

The author's first opt-in Android build on checkpoint `1745d2a` failed
at configuration (2 seconds), before staging or Kotlin compilation. AGP
9.0.1 rejects passing a Provider to the legacy Android SourceSet API.
Replace the legacy source-set registration and manual merge-task hook
with a typed Gradle staging task (declared input IDs/directories, generated
DirectoryProperty output) and the debug variant's
`sources.assets.addGeneratedSourceDirectory` API. Keep each prepared package
read-only as an input; only the task-owned generated output is synchronized.
No opt-out property, schema/asset changes, app version or branch merge.
The build command is unchanged. New Windows compile/device results pending.

## MO.2.2 successful build and initial device navigation — 2026-12-17

Code checkpoint `f923599` on `feature/occasions-library`. After the AGP
9 generated-assets correction, the author supplied:

```text
BUILD SUCCESSFUL in 58s
59 actionable tasks: 16 executed, 4 from cache, 39 up-to-date
Configuration cache entry stored.
```

The initial installation command did not find adb in Windows PATH;
this was a workstation command-resolution issue, not an APK or Gradle
failure. The author subsequently reported testing the application on the
phone and easy switching between the two occasions. The precise adb
invocation/install output was not supplied. This confirms the successful
opt-in debug build and author-reported initial device navigation. Explicit
observations of recording/notation isolation, rotation, restart and the
separate common host and original single-preview/Shhimo regression remain
pending. No claim of completed full MO.2 regression, persistent download,
iOS validation or release readiness. No code, version or branch merge in
this documentation checkpoint.

## MO.2 device-functional acceptance — 2026-12-17

On code `f923599` (documentation `6b5b495`), the author explicitly
confirmed successful phone testing of the two-Occasion selection,
recording playback, musical notation, and switches in portrait and
landscape, without observed faults. Combined with the earlier two-real-
package host results and debug-build output, MO.2 is accepted within
this author-reported local Android prototype scope. No independent
exhaustive test matrix, memory profiling, restart/process-death result,
new full Shhimo/single-preview regression or iOS result is claimed.
Preserve the accepted reading screens; real download/install remains
future work. No release, merge or version change.

## MO.3.1 — Common scoped library search foundation — 2026-12-17

Add an immutable registry snapshot with membership revision, and a
common OccasionLibrarySearchSource implementing the existing
SearchPresentationSource contract. Search admits only the snapshot's
validated sessions using one lazy RepositorySearchService per package.
Keep package/revision/Occasion/membership scope on each result and
canonical use, including identical canonical IDs from different packages.
Reuse existing lexical engine, filters, precision, translations, result
presenter and navigation resolver; do not merge runtime indexes or
change Shhimo/single-preview behavior. The shared result card can display
the owning Occasion name, including canonical results.

Global result streams are concatenated in captured library admission
order (not authored calendar order), preserving each package's existing
presentation ordering. Apply one offset/limit globally, with one result
of lookahead and bounded per-package requests (at most 200); preceding
pages are re-scanned for arbitrary offsets. This is a correctness-first
prototype, not a scalability or ranking claim. Do not deduplicate by
bare IDs. A source failure propagates rather than being treated as an
empty package. Cancellation is propagated and closing the source shuts
down its owned repository search services. Membership change invalidates
the old snapshot and old results cannot resolve in a newer revision.
Before opening, re-resolve hit and exact selected path in the owning
repository; canonical results require an exact contextual use. No
physical media or second audio backend is created by searching.

The existing LocalOccasionLibraryTest adds global page boundaries,
non-ID admission order, identity collision, canonical contextual uses,
wrong scope/path rejection, empty library and stale/closed snapshot
checks. Existing real-package test remains unchanged. New code was
statically inspected only; compile and test output pending author run.
MO.3.2 will attach this source to the library's retained search session
and reuse the existing screen and exact reading navigation. Favorites,
revision/removal lifecycle, and full performance/profiling remain
separate. No green cover changes yet. No external package changes,
release, version increment, branch merge, or iOS verification.

### Focused Windows verification

The two already prepared real package directories remain inputs only.
From `D:\\SyriacPlatform\\platform`, run the same focused host test:

```powershell
.\\gradlew.bat :shared:testAndroidHostTest "-PlibraryPackageA=D:\\SyriacPlatform\\buildtools\\build\\generated\\occasion-378-preview" "-PlibraryPackageB=D:\\SyriacPlatform\\buildtools\\build\\generated\\occasion-379-preview" -PlibraryOccasionA=378 -PlibraryOccasionB=379 --console=plain
```

This invokes the expanded LocalOccasionLibraryTest and the actual
package integration test without regenerating package directories.
The app is unchanged in behavior at this step; the library search UI
will be testable after the separate coordinator integration checkpoint.

## MO.3.1 host confirmation and MO.3.2 reading integration — 2026-12-17

For checkpoint `a3552da`, the author reported the focused Windows host
build/test command succeeded: BUILD SUCCESSFUL in 25s; 33 actionable
tasks (6 executed, 27 up-to-date), configuration cache entry stored.
No individual new test report or stdout was supplied, so record the
reported successful command, not independently inspected assertions.

MO.3.2 adds one retained SearchSessionController backed by the shared
OccasionLibrarySearchSource for the admitted Android preview library.
The neutral library index and shared internal reader toolbars open the
same existing SearchScreen/Overlay and canonical context-choice dialog.
The common presentation preserves the current typography, direction,
font scale and paper design; each result displays its owning Occasion.
Search draft/submitted query, results, global pagination and scroll
position remain with the controller while navigating between packages
or rotating. The temporary choice dialog may be dismissed by recreation;
process death deliberately returns to a fresh library index/search.

Common prepareReading revalidates a scoped contextual result and exact
path, resolves its item through the owning repository, and creates the
existing AppSessionState plus SearchReadingArrival (item position,
query, matching field and translation tag). Text/unresolved qolo enters
Prayer Details and melodic/nonmelodic reading enters Hymn Details using
the same destination rule as single-package App search. The shared App
accepts an optional externally supplied search handler and initial anchor;
other apps and single-package preview use existing defaults. The reader
publishes an active anchor to its retained owner for orientation changes.
Reader replacement retires and shuts down the previous audio/context
before creating a new one, including a search selection in the same
package; the new reader has its own resource/notation binding. Resolve
before replacement and reject a result if its submitted query was changed
during preparation. Only the preview search owner prepares search
services; per-reader search remains disabled. Source closure occurs with
ViewModel teardown. Favorites and package install/update/remove remain
unimplemented in the library preview. Green cover remains MO.4.

Add assertions to the existing focused host test for prepared reading
route, correct session/context/query and rejection of a foreign path.
No new build or device result claimed before author verification.
No version change, branch merge, changes to authored assets or iOS claim.

### MO.3.2 author test commands and device gate

After fast-forwarding the existing feature branch, run the focused host
command from section MO.3.1 (unchanged, does not regenerate inputs).
Then build and install the opt-in Android preview as before:
```powershell
.\\gradlew.bat :androidApp:assembleDebug "-PlibraryPreviewOccasionIds=378,379" --console=plain
$adb = "$env:LOCALAPPDATA\\Android\\Sdk\\platform-tools\\adb.exe"
& $adb install -r .\\androidApp\\build\\outputs\\apk\\debug\\androidApp-debug.apk
```

On the device, search from the index for a term found in both packages;
verify results show their correct Occasion labels, click a result from
378 then reopen search and choose a result from 379. Verify exact prayer
or hymn, notation/recording ownership and no old audio. Open search from
inside a reader, including in landscape; verify results/query/scroll
retention on reopening and rotation, canonical context selection and
ordinary back arrows. Test no matches and repeated search; where results
have more than one page, load more across an Occasion boundary. Check
source-conditioned search and existing shared typography. Favorites are
still not wired in the library prototype; ordinary single preview and
Shhimo continue to require separate regression checking.

## MO.3.2 device search acceptance — 2026-12-17

Code checkpoint `2ffeec7`. The author confirmed that library search
works well on the resources of both occasions from any location in the
app. Accept the scoped library search in this author-reported functional
scope. No new individual host-test/build output, exhaustive scroll and
rotation matrix, profiling or iOS verification was supplied for this
checkpoint. Keep search behavior, source isolation and shared design.

## MO.3.3 — Unified library favorites — 2026-12-17

Reuse a single retained DefaultFavoritesService and JsonFavoritesStore
with the existing Android Occasions favorites-v1.json persistence. Do
not migrate, replace, clear or automatically delete existing entries.
The Shhimo app uses its own app-private store as before. The same service
is passed into each scoped shared reader; the existing star control
adds/removes authored OccasionPrayer identities. The neutral library
index opens the shared favorites dialog for the whole library. No new
star placement inside text/prayer lists or change to the Shhimo UI.

Common OccasionLibraryFavoriteNavigator resolves the saved (OccN,
Prayer ID, ExistsIn.ID) through the current admitted session instead of
an unrestricted bare ID or a saved package revision. It uses the existing
FavoriteNavigationResolver for exact authored membership and display
refresh. Available entries follow admission order, then existing prayer
and item ordering; unavailable or foreign targets remain at the end with
their stored display snapshots, labeled unavailable and not openable.
Only an explicit user remove action writes a removal. Read/display refresh
does not rewrite storage. A later admission can make an existing saved
favorite available without any stored-identity mutation. A changed
library during a resolution is rejected; a fresh request resolves the
current registry. Search remains revision-bound, unlike durable favorites.

Opening a saved favorite revalidates its current exact package and
sequence/item before replacing the reader; no second audio owner is
created while the old reader is active. The shared reading destination
rule serves both search and favorites. Retained AppSessionState optionally
carries a contextual item position for precise reader entry/rotation,
not a new stored favorite key. Existing App callers retain default
behavior; no version/schema change. The shared favorites dialog keeps
its original call contract and adds an opt-in unavailable/busy state
for library use. No automatic data cleanup, archive/import/download,
revision replacement/removal installer or actual remote catalog.

Extend the focused LocalOccasionLibraryTest with same item IDs in two
occasions, display refresh without storage mutation, exact routing,
missing/wrong prayer handling, later admission recovering an unavailable
favorite, duplicate/idempotent add, memory-persistence reopen and explicit
single-target deletion. These are synthetic tests of existing JSON storage
and the navigator; real Android persistence and UI tests remain needed.
Code consistency review only at this checkpoint; new Windows build,
focused test and device verification pending. Separate full regression
of the original single preview/Shhimo and later platform validation are
not claimed. No branch merge, version change or source-package deletion.

### MO.3.3 author verification

Fast-forward the existing feature branch. Run the unchanged focused
host verification command (MO.3.1), then the unchanged opt-in debug
build and adb install -r (MO.3.2). On the phone, open a hymn in each
occasion, add a new favorite using the existing star, navigate to the
library index and open Favorites. Verify both entries show the correct
Occasion/context and open the correct hymn, including when IDs overlap.
Close/reopen the app and check the entries are still present. Remove
only a test favorite that the author intends to remove; confirm the
other persists and its star state matches. If older unavailable
favorites are present, confirm they are retained and labeled, not
silently deleted. Test rotation and search-to-favorite navigation.
The green cover and final menu arrangement remain MO.4. After functional
acceptance, run the separate original single-preview and Shhimo regression
before final visual integration.

## MO.3.3 device acceptance and MO.3.4 shared library menu — 2026-12-17

At code checkpoint `56ab50c`, the author reported all requested phone
favorites tests successful, including adding in both occasions, unified
list/navigation, persistence on reopening and explicit test removal.
Accept MO.3.3 within the author-reported Android device scope. No new
individual build/host report or exhaustive baseline regression log was
supplied in that message. The author requested the same menu as Shhimo:
Favorites, Settings, Contact us, About the application.

MO.3.4 replaces the neutral library index's standalone Favorites text
button with the existing UserServiceMenuButton alongside SearchEntryButton,
grouped in the approved shared GlassFloatingToolbar/GlassSurface treatment.
Use the existing UserServiceMenu, UserSettingsDialog and common reading
settings controls, including their existing localized contact/About text
and site link. No separate settings/menu rendering implementation.
Favorites still opens the unified library list. Language and font scale
settings use the one retained AndroidUserPreferencesStore already used by
all Occasions readers; the menu preserves the current translation-language
preference and writes only when the user saves. Saving is serialized by
an in-flight guard, with localized error feedback and no forced reset.
Settings/menu presentation can be restored across configuration changes.
No stored favorite or preference migration; Shhimo UI/source path,
package roots and accepted internal pages are preserved. The library index
remains a neutral trial; the dark-green cover and exact title/menu
placement await MO.4 visual acceptance.

New code was statically inspected; compile and phone verification pending.
Test the menu, Favorites, switch UI language, font-size save and persistence
after closing/reopening, confirm settings apply in search/index/reader,
contact/About navigation, and both orientations. Separate ordinary
single-Occasion/Shhimo full regression and future iOS validation remain
pending. No release, merge, version change or author-source deletion.

### Author verification

In `D:\\SyriacPlatform\\platform` after fast-forwarding to this checkpoint,
use the same opt-in debug build and install:
```powershell
.\\gradlew.bat :androidApp:assembleDebug "-PlibraryPreviewOccasionIds=378,379" --console=plain
$adb = "$env:LOCALAPPDATA\\Android\\Sdk\\platform-tools\\adb.exe"
& $adb install -r .\\androidApp\\build\\outputs\\apk\\debug\\androidApp-debug.apk
```

After confirming the menu we will verify the ordinary shared host suite
and both non-library debug builds separately; the command may regenerate
ordinary configured build output and therefore is not run as part of this
read-only input preview. Keep the verified original source packages and
local assets intact. Do not interpret successful menu testing as a full
cross-platform regression.

### MO.3.4 build follow-up — 2026-12-17

The first author Android build compiled shared successfully but failed at
`androidApp:compileDebugKotlin`: its library preview coordinator directly
referenced the Material 3 LinearProgressIndicator, which is not exposed
by the shared module's implementation dependency. Move the entire library
settings-dialog presentation (including the saving indicator and dismissal
guard) into the common UserReadingSettingsDialog composable. The coordinator
now supplies only preference state and callbacks; no new dependency,
preference migration, navigation change or Shhimo call-site change.
Rebuild and device verification of the corrected checkpoint remain pending.

## MO.3.4 device acceptance and MO.4.1 green library cover trial — 2026-12-17

At corrected checkpoint `7ed0a09`, the author reported that everything
was verified and worked, and requested the green home page. Accept
MO.3.4 in that reported Android functional scope; no separate new build
log, full ordinary single-preview/Shhimo regression or iOS verification
was supplied. The Material 3 progress UI fix is documented in
OccasionsLibrary-MO.md.

MO.4.1 makes the admitted library index an independent dark-green
book-cover presentation in commonMain. Reuse the actual approved
Shhimo flat velvet image with a static color-matrix mapping of its
red-channel luminance into forest green (R=0.26R+1, G=0.79R+3,
B=0.54R+2 in 8-bit channels); no additional bitmap or alteration of the
Shhimo asset. The background continues beneath native system bars.
Use the same cover gold #C5A05D, the bundled Syriac font, a provisional
Syriac title ܛܟܣ̈ܐ (pending the author's exact wording), and a thin gold
divider plus localized Contents / الفهرست / Sommaire / Inhaltsverzeichnis.
Only the actual admitted entries are shown, in their existing registry
order, with original names and optional descriptions. OccSort is not
currently carried in the runtime Occasion model; canonical catalogue
ordering is a separate future task, not inferred from IDs.

Use a single adaptive scrolling LazyColumn with a compact landscape
heading and bounded reading width, minimum 48 dp tappable rows, wrapping
names and no cards, numbering or simulated download actions. Reuse the
accepted floating search/menu glass capsule over the content, measure
its clearance and allow content to scroll through the transparent gaps.
Honor saved user font scale and system accessibility scale without the
extra landscape reading magnification on the cover; search/reader
presentation retains that magnification. Generalize the existing Android
light-system-bar adapter for dark covers while preserving the Shhimo
call site and parchment policy. No new domain, preference, audio, search,
favorites, catalogue/install or navigation logic. The downloadable
catalogue/add action awaits a real implementation; do not imply that
this opt-in packaged preview already supports downloading.

The first green variant and exact book title await author visual approval
in both orientations. Verify long/short names, scrolling, menu/search,
font/language settings, opening both existing packages and returning,
status/navigation icon contrast on dark cover and on internal parchment.
Static code/resource review only; Windows build, device verification,
full regression and future iOS verification pending. No version change,
merge, release, local file deletion or modification of authored packages.

## MO.4.1 visual feedback and MO.4.2 final heading / launcher trial — 2026-12-17

At `88e83a1` the author supplied portrait and landscape screenshots
and confirmed the green cover, layout and remaining visual details
looked excellent. The requested changes are exact title
`ܡܥܰܕܥܕܳܢܳܐ` (replacing the provisional title), the index label
`الرتب الطقسية` (localized equivalents: Liturgical rites, Rites
liturgiques, Liturgische Riten), and moving the thin gold line beneath
that label to introduce the actual contents. Keep all other cover
layout, texture, navigation, and reading behavior unchanged.

The author also requested the Occasions phone launcher to follow the
accepted Shhimo model: the unvocalized text `ܡܥܕܥܕܢܐ` above
`ܣܘܪܝܝܐ`, in cover gold #C5A05D over the same green cloth.
Use the shared original velvet source and the exact green-cover
channel mapping from MO.4.1, center square crop, and the bundled
Serto Jerusalem OTF. Shape each logical-order Syriac string RTL using
RAQM; no manually reversed glyphs. Static Android-only launcher
resources use an opaque texture and transparent lettering on a 108 dp
adaptive canvas, a central 72 dp legacy/store composition, and a
monochrome lettering layer for themed launchers. The lines are centered
at 43.5 and 64.4 dp, both 22 dp font size; measured ink radius 29.5 dp
within the 33 dp central safe circle. Legacy and round icons are
provided at the existing five density levels. The 512 px opaque PNG
in androidApp/src/main is the store artwork candidate, not a store
submission. Existing manifest resource names remain unchanged.

Verified icon decoding, pixel dimensions, transparency, safe-area
measurement and square/round small-size visual previews. New artwork
and heading require an Android build and author device verification;
the previous screenshots confirm MO.4.1 visually, not a complete
regression or iOS result. No Shhimo artwork, content, app identifiers,
versions, release or merge changes; no package or local file deletion.

## MO.4.2 author visual acceptance and MO.4.3 launcher label — 2026-12-17

**Branch:** `feature/occasions-library`.
**Accepted artwork checkpoint:** `97cee8c6617236caab5287b2bef6e7be3b65bd25`.
**Final label-only code checkpoint:** `4d6fb7290530957d1e7d558acc900de24f80056e`.

The author reported that the final green cover/heading and launcher
artwork looked wonderful, with the sole remaining request to change the
visible Android launcher label from SyriacPlatform to the exact
unvocalized `ܡܥܕܥܕܢܐ`. MO.4.3 changes only
`platform/androidApp/src/main/res/values/strings.xml` (`app_name`).
The manifest already references this resource for the application label;
no replacement app, package ID, version code, version name, signing,
user-data migration, icon artwork or runtime UI change. The label may
also be displayed by Android wherever it uses the application label.
Shhimo's launcher label remains `ܫܚܝܡܐ`. The author has accepted
the MO.4.2 visual design; install/launcher confirmation of the final
label-only change remains pending. No independent new Gradle result
is claimed for this final label.

### Accepted scope and verification ledger

- LG.1–LG.7 / SN.1–SN.4: previously approved Android shared glass
  controls, transparent toolbar gaps and parchment internal pages;
  accepted internal-page checkpoint `fd5ccc7`.
- Shhimo: final visual acceptance at launcher code `3233524` and
  acceptance docs `23f2ecb`: burgundy flat velvet, cross medallion,
  seven fixed Syriac day labels (current civil day brighter), adaptive
  portrait/landscape, and matching two-line gold launcher artwork.
  Preserve the shared warm-paper search and back-arrow treatment.
- MO.1: architecture agreed; one app, independently prepared immutable
  packages, no flattening of IDs or transfer of authored relationships
  to presentation.
- MO.2.1: author-provided actual two-package host output at `5426677`:
  OccN 378 (1 prayer, 2 items, 2 media), OccN 379 (1 prayer, 23 items,
  43 media); actual item/media ID overlap 0/0, `LIBRARY A/B/A OK`,
  BUILD SUCCESSFUL in 1m 19s (33 tasks: 7 executed, 26 up-to-date).
  Synthetic collision tests are separate; the real inputs do not
  establish a collision case. Preserve the local source directories.
- MO.2.2: build correction checkpoint `f923599`; author reported
  BUILD SUCCESSFUL in 58s (59 tasks: 16 executed, 4 from cache,
  39 up-to-date) and successful on-phone navigation/reading across both
  packages, including A/B/A and the requested functional checks.
- MO.3.1: focused host checkpoint `a3552da`; author reported
  BUILD SUCCESSFUL in 25s (33 tasks: 6 executed, 27 up-to-date).
  MO.3.2 `2ffeec7`: cross-library search accepted from any place in
  the app. MO.3.3 `56ab50c`: unified favorites and persistence accepted
  by author device testing. MO.3.4 corrected `7ed0a09`: shared menu,
  settings and save flow accepted by author device testing; prior
  Material 3 module-boundary issue corrected in shared presentation.
- MO.4.1 `88e83a1`: author supplied portrait/landscape screenshots
  and accepted dark-green velvet, gold text, scrollable index of real
  admitted entries and glass search/menu. MO.4.2 `97cee8c`: title
  `ܡܥܰܕܥܕܳܢܳܐ`, localized Liturgical rites / الرتب الطقسية
  heading, divider below heading, and gold two-line launcher artwork
  (`ܡܥܕܥܕܢܐ` / `ܣܘܪܝܝܐ`) accepted by author report.
  MO.4 visual design is accepted within that reported Android scope;
  final device confirmation of MO.4.3 launcher label is a small
  outstanding validation, not a redesign.

Earlier reference regression reported at the opening of the visual
design session: BUILD SUCCESSFUL, 112 tasks, 23 seconds. This is a
historical baseline, not a post-MO.4 full regression result. No new
individual test XML, exhaustive device/large-font matrix, profiling or
iOS build was supplied for MO.4.2/MO.4.3.

### Handoff and remaining work

The opt-in preview still bundles independently prepared local packages
378 and 379; it is not the final install/download system. The author
also identified 370 and 380 as candidates (380 can be exported); they
are not part of the above two-package verification. MO.3 search,
favorites and service menu are accepted in the tested scope; durable
installed revision/update/removal lifecycle remains MO.5. Canonical
catalogue ordering (including authored OccSort), the actual catalog/add
flow and safe staged local installation are pending MO.5; authenticated
remote source/download, hosting/distribution and policy are pending
MO.6. Do not mock download behavior or claim content publication.

Preserve this branch and all accepted checkpoints. Run the dedicated
ordinary single-Occasion and Shhimo Android regression separately
before broader integration; ordinary builds may regenerate their
configured build output and must not overwrite author sources or
purge local assets. Phase 13 iOS Foundation remains deferred until
the author is ready to use the Mac; reconcile this branch with the
existing Phase 13 work explicitly before cross-platform validation.
Phase 12B remains a separate production gate. Confirm priority of
MO.5/MO.6 versus resuming Phase 13 with the author before new work.
No merge, tag, release, version increment, exported-content deletion
or application-data cleanup is authorized.

### Label-only author verification

From `D:\SyriacPlatform\platform` after fast-forwarding this branch:

```powershell
.\gradlew.bat :androidApp:assembleDebug "-PlibraryPreviewOccasionIds=378,379" --console=plain
$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
& $adb install -r .\androidApp\build\outputs\apk\debug\androidApp-debug.apk
```

Verify the launcher now displays `ܡܥܕܥܕܢܐ` under the green icon and
that both admitted occasions still open. No uninstall, clean, or
preference/favorites reset is needed. Record the new build/device
result when supplied.

## Three-occasion Android extension accepted — 2026-12-18

On unchanged code checkpoint `4d6fb72` (previous documentation
`5826bad`), the author attempted adding the previously identified
OccN 370 (ܛܶܟܣܳܐ ܕܬܶܗܪܳܐ). The initial screenshot showed the
legacy single-occasion home without the green library artwork. Source
inspection confirmed MainActivity selects the library only if
`assets/occasion-library/catalog.txt` is packaged; the specific cause
of the initial missing library mode was not established. No code
change was made. The author was guided to build the opt-in library
explicitly in the desired order, check the catalog inside the APK
before installation, and install that APK over the existing app
rather than trigger an ordinary single-occasion build:

```powershell
cd D:\SyriacPlatform\platform
.\gradlew.bat :androidApp:assembleDebug "-PlibraryPreviewOccasionIds=370,378,379" --no-configuration-cache --console=plain
$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
& $adb install -r .\androidApp\build\outputs\apk\debug\androidApp-debug.apk
```

The author confirmed all three entries appeared in the correct
requested order (370, 378, 379) and all requested phone tests succeeded,
including testing the new occasion and continued operation of the
previous two. This is an author-reported three-package Android
functional acceptance, not an independently inspected catalog,
Gradle log, per-test report or formal three-package host test. No
new exact launcher-label result was supplied separately. Order is
the explicit build catalog order, not automatic OccSort; MO.5 real
catalog/install/revision/removal and MO.6 remote download remain open.

The author now moves development to the Surface Pro 11 and requests
synchronizing all GitHub branches. Fetch and fast-forward eligible
local branches only after checking local status and divergence; do
not merge distinct feature branches, force-reset, clean, delete
local files or assume ignored/generated assets and content exports
are transferred by Git. The new workstation must independently
verify its local content roots, prepared manifests/media and
parchment asset before reproducing this build. No change to application
code, versions, IDs, package schemas, release status or iOS status.

## Surface Pro signing compatibility follow-up — 2026-12-18

The author reported that the three-Occasion opt-in debug APK was
built on Surface Pro 11, but `adb install -r` refused the update:
`INSTALL_FAILED_UPDATE_INCOMPATIBLE` (existing package
`org.syriacplatform` certificate mismatch). Git synchronization and
package generation do not transfer the workstation's private debug
key. The correct fix is signing continuity, not uninstall or data
reset. The exact installed certificate and candidate private-key
certificate must be compared before installation.

Mirror the already established Shhimo debug signing pattern:
`androidApp` accepts optional Gradle property
`occasionsDebugKeystore`, an absolute path to the original debug
keystore outside Git. With the property absent, the normal local
debug key remains unchanged. Only the Occasions debug signing config
is affected, with the standard Android debug alias/password; this
is not production signing or a new key. No app ID, version,
source package, Shhimo signing policy or user-data modification.
Do not replace the Surface default debug keystore or upload private
keys. The existing Shhimo beta-debug keystore may be a candidate
only if its certificate matches the installed Occasions APK.
If not, securely transfer the original Occasions debug keystore from
the primary computer, without overwriting existing keys. Add the
verified path to user-level Gradle properties if desired for IDE
builds. Use `:androidApp:signingReport` and Android apksigner SHA-256
for certificate comparison; then repeat the opt-in library build
with the same explicit key and `adb install -r`. Build/install and
preference/favorite retention verification remain pending.

## Surface Pro 11 same-signature update verified — 2026-12-18

At code checkpoint `da0f73b`, the author supplied the actual
`:androidApp:signingReport` output using
`-PoccasionsDebugKeystore=D:/SyriacPlatformSigning/shhimo-beta.keystore`:
BUILD SUCCESSFUL in 13s (1 actionable task executed). The candidate
debug certificate SHA-256 (normalized) was
`2b983f9ae746954c8d2aa3fda2556f3466025206f990eeee7403f8aaee4ffdba`.
The author pulled the existing installed Occasions APK (294937695
bytes) and supplied Android apksigner output with the identical
SHA-256, SHA-1 and MD5 fingerprints. Thus the already available
Shhimo beta debug key is also the original Occasions debug signing
identity; no second key transfer or change of the default key was
needed. Release signing was unconfigured in the report, as expected.

The author then confirmed the newly built three-Occasion APK
certificate was correct and `adb install -r` succeeded. No new
assemble task count/duration, detailed install stdout, explicit
post-update favorites/settings check, ordinary two-app regression or
iOS test was supplied; do not infer those results. The reported
same-signature update did not require uninstall; no data reset was
requested. This confirms the workstation-specific signing barrier is
resolved within the reported development scope.

Recommended local persistence on Surface (append the exact one
property to the existing user-level Gradle properties, preserving
the Shhimo property and other contents; not a project-file change):

```properties
occasionsDebugKeystore=D:/SyriacPlatformSigning/shhimo-beta.keystore
```

Verify `:androidApp:signingReport` without the CLI override after
saving, then use the explicit `-PlibraryPreviewOccasionIds=370,378,379`
for the library debug build as usual. Persistent property setup
remains pending author confirmation. Keep the private debug key
outside Git; no release, ID/version change, merge, or deletion.

## MO.5.1 — Common catalogue and installed-registry foundation (2026-12-18)

The author confirmed all final Surface synchronization/signing commands
succeeded, including the user-level Gradle property setup, and approved
moving to MO.5. Preserve the accepted three-package preview and both
book covers, shared search/favorites, and prior stable IDs. This is
local library management, not remote download, release or Phase 13.

### Bounded sequence

1. MO.5.1: independent catalog metadata and versioned installed-registry
   contract, with common tests. No runtime UI or filesystem changes.
2. MO.5.2: platform-owned immutable local snapshot roots, streaming
   staged copy, validation of content/media and safe registry commit;
   restore registry on process start, surface errors without silently
   resetting it. File/path containment and interruption/failure tests.
3. MO.5.3: shared catalog selection/management presentation on the
   approved green cover; actual local add, selected-only reading/search
   and favorites navigation, including offline and empty library.
   Agree the first-run/bootstrap policy and catalog source before
   connecting the existing bundled preview to durable installations.
   Do not describe a bundled package as remotely downloaded.
4. MO.5.4: explicit replace/remove, previous-good snapshot/lifecycle
   and reader/audio/cache leases, restart recovery, capacity/failure
   tests and author device acceptance. Do not silently delete user
   favorites or preferences. No physical deletion until an explicit
   app-owned snapshot lifecycle is specified and validated.
5. MO.6 remains authenticated remote catalog/download, distribution,
   rights, security/hosting policy and production verification.

### MO.5.1 implementation and invariants

- `OccasionPackageRevision` identifies a logical package plus authored
  Occasion ID and exact content revision; contentVersion remains an
  equality fingerprint, not an inferred older/newer version. The
  `OccasionCatalogEntry` deliberately represents available metadata,
  not a validated installed package. It carries an optional authored
  sort value and byte size supplied by the source; projection preserves
  the explicit catalog order, with no inference from IDs or hashes.
  The runtime package schema is unchanged; future catalog generation
  can carry the authoritative OccSort independently.
- `InstalledOccasionRecord` carries exact package identity, an opaque
  32-character lowercase-hex snapshot root token and cached title.
  The future platform manager generates a new unique token per
  immutable app-owned root and must independently verify manifest,
  data and files before publication. The token is not a filesystem
  path or URL. The registry alone is not proof of installed content.
- `InstalledOccasionRegistryPersistence` specifies an atomic full
  document write and a distinction between missing and unreadable.
  The shared `InstalledOccasionRegistry` owns a separate internal
  registry document schema (initial schema 1, not a package/app version
  change). It serializes mutations under one mutex, validates document
  schema/positive IDs/identity/root uniqueness, rejects malformed
  persisted state without resetting it, and publishes in-memory state
  only after atomic persistence succeeds. One owner per document;
  no cross-process contract. A platform adapter must guarantee old
  document remains authoritative on failed write and resolve ambiguous
  commit outcomes. Cancel before commit prevents publication; once a
  commit begins, finish disk/memory consistency and re-read to discover
  its outcome if the calling coroutine cancels.
- Install only adds a new identity; replacement requires exact old
  record, same logical identity, different content revision and
  distinct root, preserving position. Remove only withdraws exact
  committed metadata. No file operations or favorite/preferences
  mutations are implemented here. The later manager must retain
  previous roots until no reader/cache lease uses them.
- `occasionCatalogRows` distinguishes Available, Installed,
  DifferentRevision (not assumed to be an update), IdentityConflict,
  and InstalledNotListed. Offline installed rows are still present
  when no catalog is available; mismatched package/Occasion identity
  is not silently matched or replaced. Do not use a remote catalog
  as a prerequisite for local reading.
- The current `LocalOccasionLibrary` and APK opt-in 370/378/379
  path are intentionally untouched. The new registry is not wired
  to production or preview state yet; Android/iOS filesystem adapter,
  package manager, and management UI are pending.

### Verification

Added seven common tests in InstalledOccasionRegistryTest: ordered
round trip and exact mutation, duplicate/stale/cross-identity refusal,
failed write retains previously committed state, invalid document
and unsafe token refusal without overwrites, concurrent additions,
cancellation during atomic commit, and catalog/installed/offline
projection. Include this test in the existing focused library host
filter together with LocalOccasionLibraryTest and the real two-package
integration test. Tests use an in-memory persistence adapter only;
not an Android AtomicFile or physical package-install test.

Static code review only; the assistant environment has no configured
Kotlin/Android Gradle build. Run the established read-only package
integration test against prepared 370 and 379 roots on Surface:

```powershell
cd D:\SyriacPlatform\platform
.\gradlew.bat :shared:testAndroidHostTest "-PlibraryPackageA=D:\SyriacPlatform\buildtools\build\generated\occasion-370-preview" "-PlibraryPackageB=D:\SyriacPlatform\buildtools\build\generated\occasion-379-preview" -PlibraryOccasionA=370 -PlibraryOccasionB=379 --console=plain
```

This does not regenerate the prepared input packages. Confirm full
successful test run and logs before implementing the filesystem
adapter/installer. Do not claim user-driven installation or remote
download from this checkpoint. No version change, branch merge,
release, local-file deletion or iOS verification.

## MO.5.2A — Local staged installation and durable registry adapter (2026-12-18)

The author confirmed the focused MO.5.1 test passed on Surface;
no new task count, timing or detailed stdout was provided. MO.5.1
accepted within that reported scope. Divide MO.5.2 into an independently
testable directory installer (A) and subsequent app-private bootstrap,
restart and runtime integration (B), before MO.5.3 management UI.

- Shared `LocalOccasionInstaller` uses the existing validated
  LocalOccasionLibrary/repository, not a second decoder. It refuses
  duplicate logical identity before preparing, requires the exact
  SHA-256 content revision, validates the copied package profile,
  manifest identity, authored Occasion ID, runtime references and all
  declared nonempty media, promotes a unique immutable directory, then
  publishes the registry record. Failed or cancelled installation
  before publication cannot make an unregistered candidate available.
  Reopen requires an exact committed record and revalidates the source,
  rejecting corrupt copies without resetting the registry or silently
  substituting another package.
- Android/host directory adapter in androidMain (minimum API 26):
  trusted single-process private root, distinct staging/snapshots
  directories, random opaque token, streaming file copy and SHA-256
  framing identical to Build Tools PackageTraceability (relative UTF-8
  names, lengths, bytes in sorted path order, content/media only).
  Reject source/storage overlap, nonregular entries, unsafe paths,
  missing manifest and unsupported top-level entries. Initial defensive
  limits are configurable (100,000 entries, 16 GiB total, 64 MiB
  individual byte reads); these are implementation ceilings, not
  measured production capacity. Sources must be stable during copy.
  Integrity fingerprint is not publisher authentication or a signature.
- Registry adapter stores one document next to the private snapshot
  folders, writes a unique adjacent temporary file, forces file bytes
  and requires atomic rename (no non-atomic fallback). Reconcile an
  I/O exception against the target content where readable; discard
  stale in-memory registry cache if persistence fails. This is a
  single-owner local filesystem contract, not proof of full power-loss
  durability or hostile/concurrent filesystem safety. Interrupted or
  rejected candidates may leave unregistered roots or pending files;
  no automatic physical removal or cleanup policy is introduced.
- Host test copies the real prepared 370 and 379 package directories
  into a new test-owned temporary root, verifies exact revisions,
  order, duplicate refusal, independent reopen through fresh
  registry/storage instances, and isolation after deliberately
  corrupting one copied media file. Separate invalid-package test
  rejects overlap before creating any directory and refuses an
  incorrect fingerprint without publishing a snapshot. Tests clean
  up only the temporary trees they create; source exports, original
  generated inputs and app user data are not removed or overwritten.
  Existing focused Gradle command above now includes
  LocalOccasionInstallerIntegrationTest. Expect two
  LOCAL INSTALL VERIFIED, two LOCAL REOPEN VERIFIED lines and
  LOCAL INSTALL RESTART/ISOLATION OK plus LOCAL INSTALL REJECTION OK
  and BUILD SUCCESSFUL.

Static review in assistant environment only; run focused host suite
on Surface before proceeding. No app bootstrap/actual device install
or UI integration yet, and no native streaming URI adapter, remote
catalog/download, package replacement/removal policy, full ordinary
regression or iOS build. Existing three-occasion APK and accepted
book covers are untouched. No application/version ID change, merge,
release, production distribution or removal of local author files.

## MO.5.2A — Surface host verification (2026-12-18)

At checkpoint `f96590b`, author supplied actual test stdout:
LOCAL INSTALL REJECTION OK; LOCAL INSTALL VERIFIED for 370
(`sha256:c41765d9becb086e3fad061f76fe823592450003763a762a9af0a3a756094a80`)
and 379
(`sha256:9e0b21752f0f78ec1463dd2f713c3d8d11b26823e8a4f7a744af8938e8a862d9`);
LOCAL REOPEN VERIFIED for both; LOCAL INSTALL RESTART/ISOLATION OK.
The pasted log ends at the subsequent LIBRARY ADMITTED line; final
overall BUILD SUCCESSFUL, task count and timing were not provided.
The new two installer integration tests are evidenced by their
success markers; do not infer the complete suite or device verification.

## MO.5.2B — Opt-in durable Android preview bootstrap (2026-12-18)

Preserve ordinary and already accepted bundled-preview paths. With the
**explicit debug-only** property `-PlibraryDurablePreview=true` in
addition to `libraryPreviewOccasionIds`, stage a trusted local APK
inventory (relative paths and exact file sizes). Seed missing selected
identities one time from APK assets into app-private
`noBackupFilesDir/occasion-library-preview-v1`, streaming directly into
the existing staging/validation/atomic publication mechanism; no
intermediate extracted package or network download. A process mutex
serializes preview bootstraps. Use the same staged copier for directory
inputs and trusted inventories, rejecting invalid sizes/paths/duplicate
paths and incomplete streams. Empty directories are immaterial to the
content/media fingerprint. No Android-specific content parser or
second runtime library implementation.

On restart, registry is authoritative: skip seeding existing identity,
report different revisions without replacement, restore each registered
snapshot through common LocalOccasionInstaller and LocalOccasionLibrary
admission. Catalog order first, registry-only records after it. No
fallback to APK bytes for a corrupt registered record; other valid
records can open. An unreadable registry is an error, not an empty
registry. Preserve one session's media ownership and resolve audio via
contained, nonempty private snapshot file URI, notation via the same
session's declared byte interface. Search, navigation, favorites and
preferences are the previous existing library-wide paths. No change to
green cover, Shhimo or ordinary/release startup.

Device preview seeds each missing APK-selected identity when started;
this is deliberately **not** the final first-run selection or download
policy. No explicit add/remove/update interface yet. It retains private
snapshots across in-place updates and process death (not uninstall/data
clear), potentially increasing storage by the size of the copied
packages while the APK also contains them. No automatic deletion or
cleanup; interrupted candidates may remain unregistered. No remote
source, publisher signature, archive extraction, final capacity or
power-loss claim. iOS adapter and device testing still pending.

Extend the focused real-package host test to admit the restored
sessions into the live shared library, verify ordered membership and
contained native media paths, reject path traversal and short streams,
and show corrupt records do not enter a new library. Run the previous
host command again. Expected added marker LOCAL LIVE LIBRARY RESTORE OK.

Then build on Surface with the known same-signature debug key:

```powershell
cd D:\SyriacPlatform\platform
.\gradlew.bat :androidApp:assembleDebug "-PlibraryPreviewOccasionIds=370,378,379" "-PlibraryDurablePreview=true" --console=plain
$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
& $adb install -r .\androidApp\build\outputs\apk\debug\androidApp-debug.apk
```

Keep the established user Gradle property occasionsDebugKeystore;
if not present, add the verified explicit CLI property used earlier.
No uninstall or app data clear. On first start allow time for copy
and validation. Open and test all three routines, audio, notation,
search across installed content, favorites, settings, both orientations
and offline use. Inspect `adb logcat -d -s OccasionDurablePreview:I '*:S'`:
first launch SEED INSTALLED and RESTORED for each new identity, existing
ones SEED SKIPPED; force-stop and start again, then only SEED SKIPPED
and RESTORED for each, with unchanged root tokens. No claim of phone
acceptance until author confirms. After confirming, agree first-run
policy/catalog UI before MO.5.3. No versions/IDs, merge, release, local
author-file deletion or user-data reset.

## MO.5.2B — Partial Android device acceptance and legacy package rejection (2026-12-18)

At code `92b023d`, author supplied a phone screenshot and logcat.
The durable preview installed and restored 370 and 379; two later
process launches reported SEED SKIPPED and RESTORED for both, with
unchanged snapshot tokens (370: ac94fb0a677f4f8dbb4e83e2c3b1fe43;
379: 23f9a5a9084547b48875ee25632a658f). The author confirmed all
requested phone checks passed for the two working occasions.
The green cover showed two entries and the explicit error
`Occasion 378: Local install requires a SHA-256 content revision.`
This is evidence that a rejected package does not prevent valid
independent snapshots from being opened; three-package acceptance
is pending. No new host-test stdout or measured performance provided.

The error is raised before staging by the common installer when
manifest contentVersion is not precisely sha256: followed by 64
lowercase hexadecimal characters. The likely cause is an old locally
generated 378 package from before Build Tools traceability
finalization; inspect its manifest to confirm. Do not relax the
integrity guard or invent a hash. Current buildOccasionPreview invokes
OccasionPackageBuildMain and PackageTraceability.finalizePackage.
Rebuild only 378 from the existing current export and media after
preserving its old generated directory by moving it to a uniquely named
backup outside the repository. Stop if the current manifest already
has a valid revision or source export is absent; investigate the APK
instead of blindly replacing files. Build from platform:
`.\gradlew.bat :buildtools:buildOccasionPreview -PoccasionId=378 --console=plain`.
Validate its manifest and use the existing host integration test for
378/379; then rebuild the explicit 370,378,379 durable preview and
install in place with the existing debug signing key.
Expected next launch: SEED SKIPPED for 370 and 379, SEED INSTALLED for
378, RESTORED for all three in explicit catalog order, same previous
tokens for 370 and 379. Restart again to confirm the new 378 token
remains constant. Check prayers/media, search and favorites for 378.
No code workaround, branch merge, version/ID change, uninstall,
data clear or deletion of local author/export/generated originals.

## MO.5.2B — Three-occasion Android preview recovery accepted (2026-12-18)

The author inspected the pre-rebuild local manifests and supplied
the exact table: 370 and 379 have the SHA-256 revisions recorded
above; 378 has the legacy literal `occasion-378-preview`. This
confirms the reason for the integrity guard's refusal; it was not a
shared reader, navigation or visual failure. Following the provided
preservation/rebuild/in-place update procedure, the author reported
the app now opens all three occasions and all operations work well.
Accept MO.5.2B within this author-tested Android preview scope,
including the previously supplied restart logs for 370 and 379.
No post-rebuild 378 fingerprint, full host/build stdout, new
snapshot token/restart log or performance measurement was supplied;
do not infer those precise results. No installer guard was relaxed,
no new implementation change needed for the recovery.

Next MO.5.3: agree fresh-install library population and catalog
selection UX before implementation. Preserve already installed
records and accepted green cover; distinguish available content from
installed, keep local APK-backed test installs separate from actual
remote downloads. Verify user-controlled addition without resetting
existing application data. MO.5.4 replacement/removal/cleanup,
MO.6 remote distribution and Phase 13 iOS remain pending. No version,
app ID, schema change, merge, release or deletion.

## MO.5.3A — User-selected local library management preview (2026-12-18)

The author approved an initially empty library for a fresh install:
the user chooses which occasions to add, without automatic seeding.
Existing installed records must remain intact. Preserve the green
book cover as the installed-only index, adding an empty-library
management action and a management entry in the existing shared menu.
No separate menu or cover for iOS. Shared Compose management dialog
uses the existing locale/theme and Syriac title typography; statuses
distinguish available, installed, installed but unavailable, different
revision and identity conflict. Only available exact revisions have an
Add action; no replacement/removal/download action in this increment.

Add `OccasionLibraryManager` in commonMain. The manager restores only
committed records, validates a selected exact catalog entry before
calling the existing LocalOccasionInstaller, and admits the validated
committed session into LocalOccasionLibrary. Explicit catalog order is
applied irrespective of installation order; unavailable/unlisted
records are retained without fallback. After membership changes the
previous search snapshot/controller is closed and rebuilt from the
live library, while favorites and preferences stay in their original
stores. Management is accessible only at the home index without an
active reader or open search/favorites; one user addition at a time,
with progress and errors. No automatic retry or removal of a committed
but unreadable record. Add an actual host integration test for empty
start, B then A selection, refusal of duplicate/uncatalogued revision,
correct displayed order and stable registry/root identities on reopen.

Android debug-only `-PlibraryManagementPreview=true` requires both
the previously explicit library and durable preview flags. The build
adds management.txt to the same asset catalog; adapter reads just
Occasion metadata and file inventory from that APK, then stages on
explicit Add only. No new network transport. The prior durable test
mode remains available without the management flag (auto-seeds only
that earlier test mode). Existing private preview registry and
snapshots are reused; no reset. All three currently installed should
appear as Installed and none are reinstalled. A new fourth prepared
package (e.g. 380, after export/build if available) allows verification
of a genuinely available row and user installation on the existing
phone without losing its three current records. Use a fresh test-owned
temporary root in host test for empty-registry behavior; do not clear
phone data. Shared UI and management policy are future iOS-ready
commonMain, but iOS adapter/compiler/device validation not done.

Run the existing focused host integration command with 370/379;
new marker LOCAL USER SELECTION OK. Then build in place:
```powershell
cd D:\SyriacPlatform\platform
.\gradlew.bat :androidApp:assembleDebug "-PlibraryPreviewOccasionIds=370,378,379" "-PlibraryDurablePreview=true" "-PlibraryManagementPreview=true" --console=plain
```
Install via the same existing debug key and adb install -r. Verify
three existing records, menu, dialogue, rotation, favorites and
search, restart without new USER INSTALLED log. Once 380 is prepared
and verified, include it in catalog IDs, but ensure it is not shown in
the home until explicit Add, then verify new USER INSTALLED log,
restored fixed tokens and search spanning all installed content.
No APK download behavior, remote hosting, delete or replace in
MO.5.3A; production selection/download UI follows MO.6. Static code
review only, Surface build/device tests pending.

### Near-term shared audio policy — author request

The author specifically requests removal of **access to recordings
linked to the melody itself** in both Shhimo and Occasions, retaining
only recordings linked to the particular liturgical occurrence
(tواجد ليتورجي). Keep the correction as a separate bounded shared
task following MO.5.3 acceptance, before further release work;
review existing occurrence/media resolution, playback controls and
fallback precedence, and test both apps, unavailable occurrence
recording, multiple melodies/qine, and sequential playback.
This request concerns exposed playback access/source selection,
not deletion of the original recordings, melody entities, notation,
liturgical content or user-data, nor schema migration. Do not
silently fall back from missing occurrence audio to melody audio.
No audio implementation change in MO.5.3A.

## MO.5.3A — Existing-library Android UI check (2026-12-19)

At code `84137b8` the author reported that the three existing
occasions 370, 378 and 379 display correctly, the management item
appears in the menu, and all three management rows say Installed.
This establishes the existing-library UI/read-back check, not yet
the user-selected install or blank first-run device check. New
host stdout, restart tokens, and search/favorites regression details
were not supplied in this report. Next prepare a fourth independent
Occasion (380 if available), without replacing any existing generated
package, and add its ID to the explicit management preview catalog.
Before Add it must be catalog-only, absent from the green cover;
after Add it must be admitted, searchable, readable and retained after
restart, with the prior three records intact. No application code change,
no reset/uninstall, merge, version change, deletion or remote download.

## 2026-12-19 — MO.5.3A selected-install Android acceptance

The author reported all fourth-occasion preparation, explicit selection and
verification steps succeeded on the phone. Accept MO.5.3A within the
author-tested Android management preview, including addition of 380 to the
existing library of 370/378/379. Detailed new host stdout/install tokens
were not provided; fresh-install device behavior and remote delivery remain
separate. Preserve the installed library and existing package roots.

## 2026-12-19 — Shared liturgical audio and notation policy

Author decision for Shhimo (ܫܚܝܡܐ) and Occasions (ܡܥܕܥܕܢܐ): melody-linked recordings
and selection of individual melody names belong in a future Beth Gazo app,
not in the liturgical reader. Present the Qolo title and relevant qinto only.
Retain whole-hymn and verse playback from the contextual PerformanceMedia,
including optional choice of contextual performers, and existing sequential
prayer playback; no fallback to a melody-linked recording.

The shared HymnDetailsScreen no longer selects a melody or a melody recording.
One common notation list collects the effective melody and all resolved eligible
candidates in the liturgical context (weekly qinto filtering and authored group
constraints remain in the resolver). Preserve candidate order and each melody's
page order, omit empty notation lists, deduplicate identical MediaAsset IDs,
and propagate lookup failures. The shared numbered notation menu/viewer use the
same list, with previous/next, zoom, rotation and restored page independent of
a selected melody. Do not expose alternative qine outside the resolved context.
No change to the accepted glass, book covers, library registry, user data,
recording entities, source exports, media files or package schema. The lower-level
melody recording API remains for future Beth Gazo use; nothing is removed from
existing packages in this task. Both Android adapters call the common UI; iOS
build/device verification remains deferred.

Added common tests for four eligible melodies in one qinto, another qinto,
ordered/duplicate notation pages, no notation and invalid references, notation
session without selected melody and prayer queue refusal of melody recording
fallback. Include these in the existing opt-in library host integration run.
Surface Gradle compilation and real Android checks of both apps are pending;
verify multiple and single melody hymns, no contextual audio, contextual audio
and verse timing, sequential playback, notation navigation and rotation, and
search/favorites/library regression. No version/ID change, merge or release.

## 2026-12-19 — Follow-up: removal and storage (MO.5.4 / MO.6)

Author requests the ability to remove an installed Occasion from the user's
library when no longer useful. This is explicitly in planned MO.5.4, not omitted.
Design an explicit confirmed removal that withdraws the exact registry record,
updates the live cover/search projection, stops or releases affected readers,
audio and caches safely, and reclaims app-owned package storage when no active
lease remains. Preserve other packages, author originals and source exports;
retain favorites and settings, with unavailable/reinstall behavior to be agreed.
Never delete shared assets still used by another installed package. Validate
restart, offline operation, interrupted removals and reinstall, including
storage size reporting. The current bundled APK management preview duplicates
packages into private snapshots; removing a snapshot cannot shrink the APK
that embeds those packages. Actual on-demand delivery in MO.6 permits a
small base app and per-Occasion downloadable, removable resources. Explicit
removal/replacement, physical cleanup and remote delivery are still pending;
no deletion or implementation change authorized by this documentation.


## 2026-12-19 — Follow-up: publication-specific media filtering

Author observes that APK size did not fall after removing melody-recording
controls. The shared UI policy in c088df4 removed access only; the package
builder and existing packaged media were intentionally not pruned. For a
future dedicated task, separate author/canonical Beth Gazo assets from the
liturgical distribution profile for Shhimo and Occasions. Omit audio/video
assets exclusively linked to Melody from those liturgical distribution
packages, but preserve media referenced by any included liturgical
PerformanceMedia or other required relationship, all eligible notation
pages, texts, translations and notes. Keep the source audio, melody metadata
and associations/intended Beth Gazo publication intact; derive a filtered
package with consistent references and validate manifests, content revision,
all playback and notation, deduplication and before/after sizes. Do not
assume all melody-linked files are removable or promise a size reduction
before measuring. Current beta.3 remains unchanged and approved for review;
no package/schema alteration or deletion in this documentation checkpoint.

## 2026-12-19 — Author daily preview workflow alongside durable stored library

The author asks how to view ongoing changes made in Access. Shhimo's tracked
`shhimo-preview.ps1` remains the daily preview workflow: export Book 1 and
updated shared media metadata/files, use the trusted Shhimo signing property
and run the script; it rebuilds the complete book and installs without version
increment. `shhimo-export.ps1` remains for a deliberately numbered beta release.
Legacy `preview.ps1 <OccasionId>` selects and cleans a single-Occasion build;
it is not the multi-Occasion workflow.

New author-only root script `occasions-preview.ps1` uses existing Gradle
single-package builder per changed ID, keeps catalog order as explicitly
provided and archives previous generated packages to a unique sibling backup
root outside the repo. On a failed package build it preserves partial output
and restores that package's old generated directory. Other generated roots
are untouched unless explicitly refreshed. It stages a non-durable APK-backed
multi-Occasion preview and optionally installs in-place with the established
signing key. The direct catalog reader admits the freshly bundled packages,
so text/media changes are visible without replacing durable installed records.
The script leaves app ID, version, favorites/preferences, author sources,
media originals and durable private package registry untouched; management
is intentionally absent in direct preview mode. The existing management
mode is still used to test install/restart; once reinstalled with both
`libraryDurablePreview=true` and `libraryManagementPreview=true`, it restores
previous registered revisions (a differing revision is not auto-replaced).
MO.5.4 must implement explicit safe package replacement before individual
edits become visible there. No uninstall or app-data reset to see changes.

From repo root (after the Access export):

~~~powershell
$env:ORG_GRADLE_PROJECT_shhimoBetaKeystore = "D:/SyriacPlatformSigning/shhimo-beta.keystore"
.\shhimo-preview.ps1
.\occasions-preview.ps1 -OccasionIds 370,378,379,380 -RefreshIds 378
~~~

Omit RefreshIds to rebuild all listed packages when shared media/content has
changed; use -BuildOnly to skip phone installation. The catalog can include
new IDs after exporting their CSVs. Do not run this script alongside a
concurrent Gradle build/export. Use project-local media root configuration
as before; no new transport or APK release. Script and common icons require
Surface PowerShell/Gradle and phone verification; static review only.

## 2026-12-19 — MO.5.4A explicit replacement of an installed Occasion

The author reported the new shared listening/pause and manicule previous/next
icons work well on the phone; accept their appearance within that reported
scope (code 18ea8ee). The author-preview script's independent test result was
not supplied. Proceed with the first bounded MO.5.4 increment: explicit
replacement by a different catalog revision of the same logical package and
Occasion identity. A fingerprint is an equality token, not proof of a newer
version. Keep the menu, green home and existing reading UI unchanged.

The management row offers an Update action only for DifferentRevision,
including a registered but unavailable old snapshot; the localized confirmation
names the rite and states that other rites, favorites and settings are retained.
Confirm the exact prior record and selected catalog revision again in the
shared manager; duplicate/same revision, absent or stale record and identity
conflict refuse before copying. Only at the home management dialog with no
active reader, search or favorites, and one operation at a time. The UI marks
Updating, blocks dismiss while working, retires search, then refreshes search
and the affected native media resolver after success.

Installer stages a unique immutable candidate, validates fingerprint, manifest
identity, runtime references and every declared media asset before promotion,
reopens/validates the final root (staging paths are obsolete after the atomic
move), then uses registry compare-and-replace. The shared library holds its
membership lock across the verified replacement and publishes that validated
session in the old position (or admits a recovered unavailable record).
The confirmed operation completes registry/live transition even on coroutine
cancellation; process restarts restore the registry as authority. Keep both
old and failed/promoted-unregistered roots intact for safety. No automatic
replacement, physical deletion, removal action, cleanup or reclaim claim yet;
MO.5.4B will address explicit removal/lease-safe storage policy. No version,
app ID, schema change, merge, release or iOS build. Original exports and
media remain untouched.

Added real-package host test using test-owned copy of A with a changed title
and recalculated valid SHA-256 content fingerprint. It tests rejection of a
wrong candidate, injected promoted-root open failure and stale/incorrect selection,
unchanged previous and other
record/session, exact replacement with a new token and content title, correct
native media root, previous-root retention and restored new revision on restart.
Run the existing focused host integration command for 370/379 and expect
LOCAL REPLACEMENT OK. Test copies are temporary; actual source packages are
never modified. Static review only; no Surface compilation or device test
performed by the coding agent.

For device verification, use an actual new Access correction to an already
installed Occasion (e.g. 378), export its data/media, then from repo root run
`./occasions-preview.ps1 -OccasionIds 370,378,379,380 -RefreshIds 378 -BuildOnly`
(PowerShell accepts .\\ paths). This preserves the old generated root in a
unique backup; no phone install by that command. Build the explicit durable
management preview separately and install -r with the known signature:

~~~powershell
cd D:\SyriacPlatform\platform
.\gradlew.bat :androidApp:assembleDebug "-PlibraryPreviewOccasionIds=370,378,379,380" "-PlibraryDurablePreview=true" "-PlibraryManagementPreview=true" "-PoccasionsDebugKeystore=D:/SyriacPlatformSigning/shhimo-beta.keystore" --console=plain
$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
& $adb install -r .\androidApp\build\outputs\apk\debug\androidApp-debug.apk
~~~

Before Update verify old text is still shown, the changed row shows a different
revision and other rows Installed. Cancel confirmation once and verify old
content remains; then confirm update, verify correct new text/media/search,
other occasions and favorites/preferences unchanged, restart and use
`adb logcat -d -s OccasionDurablePreview:I '*:S'` (with configured adb path)
for USER UPDATED old/new tokens, followed by MANAGEMENT RESTORED of the new
and other unchanged tokens. No update possible if available content revision
is the same; a successful build alone does not demonstrate replacement.


## 2026-12-19 — MO.5.4A accepted; MO.5.4B explicit removal and deferred storage reclamation

Author host integration output confirmed LOCAL REPLACEMENT OK (370), invalid
candidate/final-root failure refused, unrelated record and old root preserved;
other installation, restore, selection and isolation checks passed. On Android
the author changed a real text in 379, exported/refreshed its package using
occasions-preview.ps1 -BuildOnly, installed the durable preview (the initial
adb relative path mistake was corrected), verified the old text before Update
and the corrected text after Update. This accepts the reported update behavior,
not unreported restart/token or favorite checks.

MO.5.4B adds a localized explicit Remove action for an exact installed record
(including offline/unavailable), confirmation, and busy-state gating. Removal
withdraws only that record and its live session from the library immediately,
refreshes search and drops its resolver; other rites, favorites and preferences
remain untouched. A removed rite can be added again from the catalog. A favorite
for an absent rite remains stored but cannot open the absent content.

The shared registry commits removal plus its exact opaque snapshot token in one
atomic document. Optional pendingRemovals metadata uses existing schemaVersion 1
and is omitted when empty. No package schema or application version change;
do not downgrade to an older APK while cleanup is pending (old decoder may reject
the optional field). During the current process retain old immutable files to
protect existing readers. At the next full process start, before opening any
durable preview session, a one-time bootstrap cleanup processes only queued
tokens. Android private-directory adapter validates the path/entries without
following symbolic links, deletes only the exact snapshot subtree, acknowledges
only after the root is absent, logs bytes reclaimed, and retains failed or
partially completed queue items for retry next cold start. Reinstallation uses
a distinct token, including before cleanup. No scan or deletion of unrelated
roots, replacement-retired roots, orphan staging folders, source exports,
author media, APK assets, favorites, or preferences. Bytes in the preview APK
remain embedded; removal reclaims its private installed copy, not the APK itself.
Old replacement roots and abandoned staging require a separate lifetime policy.
Use management mode, not the legacy auto-seeding durable preview, for this test.

Added common registry atomicity/restart tests and real-package Android host
integration covering stale removal, exact withdrawal, membership, old-root
retention, re-add, cleanup failure/retry, invalid token, exact bytes and
unrelated-root safety. All destructive test operations are confined to new
temporary test directories. Common policy/UI remains shared for future iOS;
only physical directory operations and process bootstrap are Android-specific.
Run host integration with A=370/B=379 and expect LOCAL REMOVAL OK. Rebuild the
durable management APK with 370,378,379,380 and the existing signing key.
Install -r from platform directory; no uninstall or data clear. In Manage
Library cancel removal once, confirm removal of a selected test rite, check
home/search and unaffected rites/favorites/preferences, then force-stop and
reopen. Check USER REMOVED and REMOVED SNAPSHOT CLEANED (same token; bytes > 0)
in OccasionDurablePreview log; then re-add from the catalog and verify reopening.
No merge, version bump, release or author-data deletion. Code reviewed statically;
Surface compilation and device acceptance pending.

## 2026-12-19 — MO.5.4B Android acceptance

Accepted on the author's Android phone (code checkpoint `aa35dc36f55124f66f9dad8a8d7885ee637d53da`). Author reports all requested checks succeeded; supplied OccasionDurablePreview log provides direct evidence of the following:

- Initial restore included 370, 378, 379 and 380.
- Removed 378 (token `f41154535c8d4e2d9c2fecaaadeb2c50`), re-added it in the same process with distinct token `6cd79a74433e45de92f7c21b905a99f8`, then removed the new installation too. Both exact retired roots were cleaned on the next process start at 13:45:21, each reporting 9,571,796 bytes. Other three installed tokens were unchanged.
- Re-added 378 with token `c8207899b2574b9fb6b8da6be2d99992`. Removed 370 (token `ba9cb7c88715460bb4f19a1775982174`), then restarted. At 13:46:48 exact cleanup reported 61,025,703 bytes; 378, 379 and 380 restored with their unchanged tokens. The log ends with 370 absent; no subsequent reinstall of 370 is asserted.
- Total logical file bytes reported cleaned across the three retired snapshots: 80,169,295 bytes (about 76.46 MiB). This is not an OS free-space measurement and does not shrink embedded APK resources.

MO.5.4B device acceptance complete. Explicit addition, replacement and removal are now accepted for the local durable management preview. Author reported all checks successful; raw host-test summary was not included in this acceptance message. Future work remains separate: safe retirement of superseded replacement roots and abandoned staging, remote catalog/download transport and distribution, and iOS Foundation/runtime verification. Never infer permission to delete original exports or author resources. No versions, branch merges or release changes in this documentation checkpoint.


## 2026-12-19 — MO.5.4C deferred cleanup after successful replacement

After the accepted MO.5.4B removal milestone, extend the same exact-token
cold-start cleanup to verified replacements. A successful compare-and-replace
of the exact currently committed record now writes the new record and the old
root token to pendingRemovals in ONE atomic registry-document commit. Only
after full candidate validation, promotion, final-root reopening/validation and
successful commit may the old root be queued. Failed validation, promotion,
stale selection or failed registry write must not retire the current root.
The old bytes remain readable in the current process; even successive updates
before restart accumulate only their actually committed retired tokens.
The new token cannot be any registered or queued token; the registry also
validates this on commit. No revision ordering or separate deletion mechanism.

At next full process start reuse the already accepted MO.5.4B startup cleanup
and private-directory adapter; check the same exact-token log, retry failed
cleanup on another cold start, preserve all registered roots. The update
confirmation now explains that the previous installed files are cleaned after
full restart; log USER UPDATED includes old/new tokens and cleanup pending.
Common logic and localized presentation remain shared; no additional Android
or iOS-specific deletion implementation.

Scope deliberately prospective: prior updates (before MO.5.4C) left
unregistered roots without persistent retirement evidence. Do not automatically
scan/delete those roots, failed candidates, staging directories, author data,
generated packages/backups or embedded APK assets. A separate read-only audit
and evidence-based migration can be considered later. This does not recover
all historical storage immediately. No package schema, app version, signing,
release or branch merge change. Do not downgrade while pendingRemovals is present.

Enhanced registry tests for atomic failure, stale selection, reserved token,
successive replacements, restart and acknowledgement safety; enhanced the
existing real-package replacement integration test to prove that refused
candidates never queue the live root, successful replacement queues it and
retains its files while running, failed cleanup is retryable, cold-start
cleanup reports exact retired bytes, preserves the failed promoted candidate
and other/new installed roots, and restores the updated content. All physical
test deletion is restricted to new test-owned temporary directories.
Expect LOCAL REPLACEMENT OK and LOCAL REPLACEMENT CLEANUP OK in the existing
370/379 Android host test run, plus existing LOCAL REMOVAL OK. Device test:
make/export an intended correction in a presently installed rite, refresh
only that package with occasions-preview.ps1 -BuildOnly, separately assemble
durable management preview with existing signing key, install -r, confirm
old text before Update and new text afterwards. Force-stop/reopen, then
confirm USER UPDATED old/new; REMOVED SNAPSHOT CLEANED for the old token only;
MANAGEMENT RESTORED for the exact new token and unchanged other tokens.
No uninstall or app-data clear. Host compilation/device tests pending; code
reviewed statically and not built by the coding agent.


## 2026-12-19 — MO.5.4C Android acceptance and MO.6 handoff

Author confirms successful on-phone testing of the replacement workflow after
an actual authored correction. Code checkpoint b02844892d13785bc6949c4f855a2b5170dd515b.
The supplied OccasionDurablePreview log restores four exact installed tokens
initially, then shows USER UPDATED for OccN=379 at 17:30:34 with old token
c5c4c4484d88458a82e54bd85744843f and new token
378196e3fbe0492f834fb6a01c5b74ce, cleanup pending. On full process restart at
17:31:08 the exact old token is cleaned, reporting 102,534,351 logical file
bytes (102.53 MB / 97.78 MiB); at 17:31:09 the new 379 token is restored.
OccN=370 (4e144fff7cf246f3ad95dca226a9291b), 378
(c8207899b2574b9fb6b8da6be2d99992) and 380
(c2f551021c49459dbeacd4658fac8498) retain their initial tokens.
No new or unrelated token was reported cleaned. The log directly demonstrates
cold-start retirement and independent installed identities; author reports the
content/UI tests succeeded. Raw host-test output is not included in this report.

Accept MO.5.4C within the tested Android scope. MO.5 local durable management
now has user-selected addition, validated replacement, removal and exact-token
cleanup for removed/superseded snapshots. Do not infer recovery of untracked
historical roots or actual filesystem free-space from logical bytes; those
roots remain untouched. No source data deletion, app version change, merge,
release, or new runtime code in this documentation checkpoint.

Next proposed milestone MO.6: actual on-demand delivery. First agree the
distribution model (hosting, content rights, public versus entitled access,
trusted catalog and package authentication), then design/test remote metadata
and transport against the existing common staged validation/registry logic.
Installed reading must stay offline-capable. Retain the existing book-cover,
management, search and reader UI, and avoid duplicating common lifecycle
policy on iOS. Plan the liturgical distribution media filter separately so
unused melody-only recordings do not inflate downloadable packages. No remote
content publication or hosting decision is implied by this acceptance.


## 2026-12-19 — MO.6 distribution decisions: R2 and per-Occasion access

Author explicitly approves Cloudflare R2 as the proposed storage provider and
a free Ma'da'dono/Occasions application with individually priced digital
Occasions and the ability to offer some free of charge. The rationale is that
the rites vary substantially in scope and resource volume. Neither specific
prices, price tiers, publication dates nor a live deployment are approved yet.
This decision concerns Occasions; no change to Shhimo or Beth Gazo business
models is implied. No subscription is selected.

Proposed implementation policy (to be confirmed in detailed MO.6 design):
- A stable product/entitlement identity per logical Occasion, independent of
  snapshot token, content revision/hash, title, ordering and price changes.
  Paid rites use non-consumable one-time in-app purchases, with a persistent
  entitlement separate from installation. A valid purchase should permit
  updates and redownload after removal without another payment; a refund/
  revocation and restoration policy must be designed and verified separately.
- Free, not-owned paid, owned-not-installed, acquiring, installed, update
  available and failed are distinct commerce/catalog/lifecycle states.
  Display localized store-provided pricing for paid products, never infer
  purchase from local installation or a price string in a remote catalog.
  Paid product identity mapping is stable across content revisions.
- Apple StoreKit and Google Play Billing are the intended platform purchase
  mechanisms. Authorize paid download on a trusted backend after checking
  store transaction evidence; use separate native commerce adapters and
  shared entitlement/catalog and install policy. No real checkout before
  sandbox verification. Do not assume purchases automatically transfer
  between Google and Apple accounts; cross-store entitlement/account
  recovery/sync and any independent sign-in are explicit later decisions.
- R2 storage stays private by default; approved catalog metadata may be
  publicly discoverable. Authorize download using short-lived scoped URLs
  or an authenticated endpoint; do not embed upload/storage credentials
  in application binaries. A URL is not a DRM system or proof of purchase.
  Preserve offline reading/playback for installed authorized content under
  a defined entitlement/revocation policy; no continuous network dependence.
- Maintain development versus published content separation; publish only
  validated, explicitly approved editions and distribution-authorized media.
  Catalog authentication, integrity and archive safety gates remain required.
  Keep content identity and download artifact immutable per revision; preserve
  existing staged install/atomic registry/retirement logic and accepted UI.
  Proposed production endpoint content.polusgajo.com is not yet configured;
  do not modify existing website/DNS or expose real media without approval.

Next recommended incremental gate MO.6.1: specify the common remote catalog,
artifact metadata and download authorization boundary; exercise with synthetic
or author-approved private fixtures, no real payment or public publishing.
Then test streaming/staging/validation, configure private R2 sandbox under
author control, and integrate verified store-specific purchases in test
environments before production distribution. Pricing, author rights, regional
availability, account/restore policy, commercial compliance and store reviews
must be settled before launch. No live R2 account/bucket/charge, DNS change,
content publication, purchase product, version change, branch merge, release,
or runtime implementation in this documentation-only checkpoint.

Official implementation references (consulted 2026-12-19):
- https://developer.apple.com/help/app-store-connect/reference/in-app-purchases-and-subscriptions/in-app-purchase-types/
- https://developer.android.com/google/play/billing/lifecycle/one-time
- https://developers.cloudflare.com/r2/api/s3/presigned-urls/


## 2026-12-19 — MO.6.1A approval and MO.6.1B common distribution contract

Author approves no mandatory independent account, indefinite offline use
of verified installed content, manual content updates, device-bound
authorization, and automatic opportunistic entitlement reconciliation when
online. Distinguish confirmed revocation/loss of right from unavailable or
ambiguous verification. Suspend access only on confirmed denial; retain
files/settings/favorites and allow verified restoration. Same-store legitimate
device replacement/multiple devices are supported in principle; no fixed
device limit initially. Cross-store identity and actual account-change
behavior require later verification. Offline revocation cannot be immediate;
no absolute DRM protection is promised.

See [ContentDistribution-MO6.md](ContentDistribution-MO6.md) for the catalog
contract, immutable artifact identity, author publication workflow, trust
boundaries and security gates. Added isolated commonMain metadata, catalog
successor/target helpers and pure paid-entitlement/device-license policy,
with synthetic common tests and explicit host test mode
`-PremoteCatalogContractTest=true`. No runtime wiring, network, cryptographic
verification, protected device keys, payment, real R2 bucket, publication,
versions, merge, DNS, author-data or visual change. Existing MO.5 lifecycle
remains unchanged. The production ID convention and free/paid conversion
policy must be agreed before production. Next gate: Surface host run
`:shared:testAndroidHostTest -PremoteCatalogContractTest=true --console=plain`,
then review results before MO.6.2. No Gradle or device run by coding agent.


## 2026-12-19 — MO.6.1 host acceptance and MO.6.2A authenticated catalog fixtures

Author's Surface Pro run of `:shared:testAndroidHostTest -PremoteCatalogContractTest=true --console=plain`
at checkpoint 2a4ddf8 reported all five expected output markers,
BUILD SUCCESSFUL in 3m 16s (33 actionable tasks: 7 executed, 26 up-to-date).
Accept MO.6.1 within the reported host scope; no paid runtime/device/iOS
verification is asserted. Proceed with MO.6.2A, then B (archive verification
and bounded staging) and C (existing installer integration).

Added common authenticated catalog acceptance, a native Android/JVM P-256
SHA-256 DER signature verifier using explicitly supplied public-key pins,
bounded strict UTF-8 JSON preflight and single-owner in-memory sequence/
identity/artifact history including omitted entries. Five Android host
tests use temporary asymmetric keys and exercise signed fixtures and
rejection cases. No production key, network transport, persistent trusted
history or first-install replay protection, runtime license or service
integration; these remain explicit future gates. No installed content,
approved UI, app version, real purchases, R2, DNS or author data changes.
See [ContentDistribution-MO6.md](ContentDistribution-MO6.md) for detailed
signing contract and limitations. Same opt-in host command now runs both
MO.6.1 and MO.6.2A tests; new compilation/tests pending on Surface.


## 2026-12-19 — MO.6.2A host acceptance and MO.6.2B archive staging

Author reports combined opt-in test at fcc1160 passed all five signed
catalog and five earlier output markers, BUILD SUCCESSFUL in 1m,
33 actionable tasks (7 executed, 26 up-to-date), configuration cache stored.
Accept MO.6.2A within reported host scope. No device/remote verification.

Proceed with isolated MO.6.2B. Exact authenticated catalog selection,
bounded streaming to unique private temporary archive, compressed length
and full SHA-256 before inspecting ZIP, strict file-only UTF-8 ZIP32 profile
and local/central inventory, portable path/duplicate/link rejection,
expanded bounds and per-entry length/CRC checks, then existing
stageFiles adapter without promotion/registry mutation. Five host tests
exercise only synthetic signed metadata and byte streams. Same opt-in
`-PremoteCatalogContractTest=true` mode now includes these tests.
Transfer cleanup touches only the newly created compressed file; existing
failed staged roots remain unregistered. No real HTTP/R2, persistent trusted
catalog, server rights/grants, device/iOS security, installer integration or
production publication. See [ContentDistribution-MO6.md](ContentDistribution-MO6.md)
for strict ZIP profile, defensive ceilings, limitations and test markers.
No code agent build/device run; Surface test pending before MO.6.2C.
No version, ID, merge, DNS, UI, author data or original package changes.

 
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


### MO.6.3D isolated device build installed; diagnostic fallback

At `25a91b9` the author reported the corrected separate APK built and
opened on the connected Android phone, with no bundled occasion visible.
The empty sandbox and absent ordinary library management option are
intentional. The tampered one-object grant handoff reported success;
`adb get-state` returned `device`, the sandbox process was running, and
the private pending grant file was absent. Both tag-filtered logcat
queries returned no output. This alone does not prove tamper rejection
or preservation of an empty registry; do not accept the device security
test yet.

Add a debug-only private no-backup `r2-sandbox-status.txt` trace for each
restore attempt, with the existing safe markers plus grant consumption,
initial/final empty registry, and trace start/finish. Never write the
URL, credentials or raw exceptions. Retain normal logcat diagnostics.
Read the file using `adb shell run-as org.syriacplatform.r2sandbox cat no_backup/r2-sandbox-status.txt`
before restarting, since a new restore replaces the test-owned trace.
Rebuild/reinstall only the isolated APK using the existing prepare
wrapper and repeat the tampered grant before attempting a genuine grant.
No local data clearance, content changes, release/version bump, R2
write, or DNS modifications. Rebuild and actual Android result pending.


### MO.6.3D — 2026-12-20 Android private R2 download and initial reopen verified

The author rebuilt the isolated sandbox using checkpoint `3946e79`.
The private status trace now works independently of logcat. With the
intentionally tampered grant, the sandbox consumed the grant, verified
the signed target, confirmed an initially empty registry, started the
direct HTTPS install, refused it with `STORAGE_ERROR`, confirmed the
registry was preserved and empty, and finished. This proves the failed
attempt did not publish an installed record; the generic error code
does not establish the exact HTTP status. The earlier private R2 probe
separately established HTTP 403 for its tampered and expired URLs.

Next, without rebuilding or clearing data, the author supplied a genuine
short-lived grant to the same separate app. The actual phone trace was:

```text
R2 DEVICE SANDBOX TRACE STARTED
R2 DEVICE GRANT CONSUMED
R2 DEVICE SIGNED SANDBOX TARGET OK: OccN=370
R2 DEVICE REGISTRY INITIALLY EMPTY
R2 DEVICE DIRECT HTTPS INSTALL STARTED
R2 DEVICE DIRECT HTTPS / VERIFIED INSTALL OK: OccN=370
R2 DEVICE RESTORED: OccN=370; declaredMedia=39
R2 DEVICE SANDBOX TRACE FINISHED
```

Author confirmed the downloaded rite appeared on the home page and its
information was updated. This validates the approved private R2 object,
direct Android HTTPS acquisition, verified installation and immediate
reopen within the isolated sandbox. The ordinary library management menu
is deliberately not enabled in this test APK; the accepted MO.5.4 UI is
unchanged and must be integrated with remote distribution in a later
step. No production authorization broker, purchase, entitlement,
cross-device restore or remote update was exercised.

Remaining MO.6.3D checks: disable both Wi-Fi and mobile data, force-stop
and reopen the sandbox with no grant, confirm restored OccN=370 and
39 media, and test updated text, notation and recording playback offline.
Reconnect, send a fresh genuine grant to the installed sandbox, and
confirm existing record retained/no automatic replacement. Do not
accept MO.6.3D in full until these checks pass. No app rebuild, version,
R2 write, public access, DNS, source content or branch merge change in
this documentation checkpoint.


### MO.6.3D — 2026-12-20 Android device acceptance

The author confirmed the downloaded 370 rite continued to work well on
the phone with Internet disconnected. A full sandbox app restart without
a new grant reported:

```text
R2 DEVICE SANDBOX TRACE STARTED
R2 DEVICE SIGNED SANDBOX TARGET OK: OccN=370
R2 DEVICE RESTORED: OccN=370; declaredMedia=39
R2 DEVICE SANDBOX TRACE FINISHED
```

After reconnecting and supplying a fresh genuine grant to the same
installed sandbox, the author reported:

```text
R2 DEVICE SANDBOX TRACE STARTED
R2 DEVICE GRANT CONSUMED
R2 DEVICE SIGNED SANDBOX TARGET OK: OccN=370
R2 DEVICE EXISTING RECORD RETAINED; NO AUTOMATIC REPLACEMENT
R2 DEVICE RESTORED: OccN=370; declaredMedia=39
R2 DEVICE SANDBOX TRACE FINISHED
```

Accept MO.6.3D within the controlled Android sandbox scope: private R2
real archive downloaded and verified from an initially empty registry,
tampered grant install refused without publishing a record (generic
STORAGE_ERROR, not proof of the exact HTTP status), approved updated
content visible, offline full-process restart restored the installed
rite and declared 39 media, and a fresh grant did not automatically
replace the installed record. The reported offline functional check
was positive; no individual playback/notation inventory or iOS test
was supplied. This is not acceptance of a production authorization
broker, remote catalog publication, purchase/restore rights, or actual
remote replacement of one installed revision by another.

Next proposed MO.6.3E (design/author approval pending): connect the
existing approved personal-library management UI to the verified remote
catalog and installer in an isolated sandbox, with explicit user
selection of downloads, status/progress/error, removal and manual
updates (not automatic replacement); keep ownership separate from
installation. First validate UI flows using the controlled test grant
mechanism; then design and test a sandbox server-side grant issuer so
no R2 access key or secret is embedded in the app. The current manually
supplied grant and locally embedded signed sandbox catalog are testing
mechanisms only. Any additional actual package or remotely published
catalog requires the author's explicit approval; no production DNS,
public bucket access, purchase products, accounts, release, version,
original data or branch merge changes. Preserve the accepted shared
visual and library baseline. MO.6.4/6.5 payment and rights work remains
pending.


### MO.6.3E.1 — 2026-12-20 explicit remote management integration (implementation pending tests)

Author approved proceeding after MO.6.3D device acceptance at `2ae19ab`.
Reuse the existing shared OccasionLibraryManagementDialog and
OccasionLibraryManager; do not fork the accepted ordinary UI or duplicate
reader, favorite, search, registry or installer logic. The remote strategy
projects only available FREE entries from the authenticated SANDBOX
catalog, acquires an exact selected target through the existing
RemoteOccasionSandboxInstaller and retains catalog rechecks immediately
before staging and registry publication. Use the same locked live
replacement transaction for guarded remote replacements and same exact
record removal/retired-root queue as MO.5.4. Local public constructor
retains its existing acquisition behavior.

The existing isolated APK/application ID and private storage remain
unchanged: installed 370 from MO.6.3D must reopen on upgrade. The debug
launcher now displays the management menu and signed 370 row whether
installed or not; it consumes and unlinks the author-supplied private
pending grant at startup, retains it only in the manager's in-memory
one-use closure, and NEVER installs merely from receipt of a grant.
Discard a grant if the pinned revision is already installed. After an
explicit Download selection, consume the grant once even on failure;
no grant/expired/tampered grant must fail safely without publishing an
installation. New remote-only dialog state displays download size,
byte-based progress and verification/install status, with separate
manual removal/update actions. Existing favorites/settings/search and
ordinary design remain; no storage sweep. At a cold process start,
clean only queued retired tokens before admission, retaining failures
for retry. Diagnostics write safe markers only to the existing private
status trace, never credential, bearer URL or raw transport exception.

Added synthetic Android host tests to the existing remote contract test
suite: empty/no automatic acquisition; paid/withdrawn and wrong/stale
selection refusal; missing grant; explicit two-package addition;
failed guarded replacement preserves registry and live session;
successful manual update changes only selected live/registry identity
and queues exact old root; removal isolates other rite; local strategy
constructor add/replace/remove regression. No host build or tests were
run by the coding agent (Windows/Gradle environment unavailable).
The existing Prepare-R2SandboxDevice370 script runs the suite and
identity/no-bundled-package gates before installing only the isolated APK.

Device smoke test: sync the branch and run Prepare-R2SandboxDevice370.
Confirm 370 remains installed and management is available. Explicitly
remove only 370 via management confirmation, then verify it disappears
from the home page and becomes downloadable; favorites/settings should
remain. Try Download without a grant to confirm refusal. Use
Send-R2SandboxDeviceGrant with -TamperSignature, then open management
and press Download; check R2 DEVICE USER ACTION REFUSED and empty
registry. Send a genuine grant, confirm the home remains empty until
explicit Download, select within five minutes, observe progress, then
verify R2 DEVICE USER VERIFIED INSTALL OK, reopened 39 media and
installed status. Read the private status trace after each action
before restarting. The next cold process after removal must report
exact retired-root cleanup. Check offline restart and reading/playback.
The 370 device sandbox is intentionally pinned to one approved
revision: real manual update and multi-package downloads require an
additional explicitly approved signed candidate/catalog; only the
synthetic host tests exercise the new remote manual-update logic now.

The grant issuer and remotely fetched catalog remain MO.6.3E.2 design
work; no R2 write, purchase, publication, version increment, new
account, DNS, ordinary APK install, original database/media changes,
or branch merge. Do not accept E.1 until the Windows host suite, build
and author Android device checks are successful.


### MO.6.3E.1 — 2026-12-20 initial device checks and authored catalog title correction

Author reported all requested initial checks successful at `9475bbc`:
the host-suite gated build passed, isolated sandbox APK identity/no
bundled package gate passed, APK installed, 370 restored with 39 media,
management was available, explicit removal queued exact root token
and yielded an empty available registry. Three Download attempts with
no grant were refused as STORAGE_ERROR, leaving the registry empty.
The supplied screenshot shows the installed row in the existing
management dialog, but its title incorrectly reads
"Occasion 370 Development Preview". Actual host test log markers were
not included; the successful wrapper gates and author report are recorded.
Do not yet accept E.1: explicit tampered/genuine-grant UI tests still
remain, as do title verification and fresh-process cleanup/reopen.

Root cause: candidate preparation used manifest packageName as the
remote entry title rather than the authored single Occasion name in
content/occasions.json. Correct new candidate preparation to read
the authored name (matching the exact Occasion ID) and assert it
matches the independently opened installed record. Historical
downloaded-candidate host tests derive the title in memory and verify
it against installed content, without rewriting retained metadata.

For the existing approved 370 artifact, the isolated Gradle signer
now reads the retained candidate ZIP as an input only. Check exact
object key, length, SHA-256, anchor identity and metadata sizes;
extract the bounded single content/occasions.json from the verified
ZIP and require exactly the matching Occasion ID with nonempty name.
Produce fresh local signed sandbox metadata with that authored title
and catalogSequence 2 (previous retained candidate metadata sequence 1
stays untouched). Only display metadata and the local sandbox catalog
sequence change; package ID/contentVersion/release number/archive
hash/size/object and entitlement ID do not change. The debug reader
expects sequence 2 and verifies the opened authored name against the
signed title. Add metadata-only title correction contract test
asserting Unicode round trip, available and installed rows, exact
artifact and unchanged installation. No ordinary dialog or visual
style change, no new ZIP, no source DB/media change, no R2 write,
publication, app version change or branch merge. Windows build
and device outcome of the correction remain pending.

Next: sync, rebuild the isolated APK (retained local ZIP required),
confirm the not-installed 370 row displays its authored name without
a grant. Check exact retired-root cleanup on startup. Send tampered
grant and explicitly select Download; verify refusal and empty
registry. Send genuine grant; verify no auto-install, explicitly
select Download before expiry, check progress and committed/reopened
39 media and authored title. Then offline force-stop/reopen and check
library/reading. Use the status trace before restarting. No purchase
or real remote update test is claimed in this checkpoint.


### MO.6.3E.1 — 2026-12-20 scoped Android management acceptance

Author reported successful corrected build at `6dd6f1a`, isolated APK
identity/no-bundled-content gate and install. The screenshot confirmed
the available 370 row now displays its authored Syriac name and
56.6 MB size. The tampered grant was supplied via the controlled
handoff; startup retained an empty registry, waited for explicit
selection, then refused the selected operation (generic STORAGE_ERROR).
Subsequent clicks required a fresh grant and the registry stayed
empty. Do not conclude a precise HTTP status from the device error.

With a genuine grant, the author explicitly selected Download via
management, observed the download percentage and approved the
experience. The supplied final trace was:

```text
R2 DEVICE SANDBOX TRACE STARTED
R2 DEVICE SIGNED SANDBOX TARGET OK: OccN=370
R2 DEVICE GRANT READY; WAITING FOR USER SELECTION
R2 DEVICE REGISTRY EMPTY; NO AUTOMATIC INSTALL
R2 DEVICE MANAGEMENT READY: OccN=370
R2 DEVICE SANDBOX TRACE FINISHED
R2 DEVICE USER SELECTED HTTPS INSTALL; GRANT CONSUMED
R2 DEVICE USER VERIFIED INSTALL OK: OccN=370; token=8f467efc46e84517ad101314bc8d54df
R2 DEVICE AUTHORED TITLE VERIFIED: OccN=370
R2 DEVICE RESTORED: OccN=370; declaredMedia=39
R2 DEVICE REGISTRY INSTALLED
R2 DEVICE USER ACTION FINISHED
```

The author also reported that the app works without Internet. A
separate post-restart offline trace and the exact retired-root cleanup
marker for this specific E.1 run were not supplied; earlier D and
MO.5.4 tests verified those mechanisms in their own scopes. Accept
E.1 within the author-tested one-rite isolated Android management
scope: explicit removal, no-grant/tampered-grant refusal, correct
authored title, real explicit verified download with progress,
installed registry and reopened 39 media, reported offline use.
Host-suite wrapper/build gates succeeded; the individual test
markers were not supplied. The real device catalog is still pinned
to a single revision; actual remote multi-package/update and iOS
device workflows, entitlement issuance/purchase/restore remain
unverified and must not be implied by this acceptance.

Next proposed MO.6.3E.2, design before implementation/deployment:
retain direct R2 GET with short-lived server-generated presigned URL,
while the Worker validates exact approved SANDBOX target and its
availability/access policy. Use a separate read-only R2 S3 credential
scoped to the sandbox bucket, held in Cloudflare Worker secrets;
never embed credentials in an APK or commit them. Keep the bucket
private. During the controlled sandbox, gate grant issuance with
an operator-provisioned high-entropy test-only access token (separate
from R2 credentials, no permanent app account, no compiled token),
restrict to the exact approved 370 object, HTTPS POST, no URL/secret
logging or caching and bounded requests; a test token and presigned
URL are bearer capabilities, not store entitlements, and presigned
URLs can be reused until expiry even if consumed only once by this
app. Use a temporary workers.dev endpoint if approved; no DNS
change or public catalog/package publication. The production policy
for free items and verified paid rights remains a later design.
First implement and verify grant issuer locally; only deploy or
configure secrets after explicit author approval. No code, source
content, versions, branches, Cloudflare settings or purchases changed
in this documentation checkpoint.


### MO.6.3E.2(a) — 2026-12-20 local sandbox grant issuer

Author approved proceeding with local implementation following the
scoped E.1 acceptance at `578ebaa`. Added the standalone Cloudflare
Worker module and Node test suite in `workers/r2-sandbox-grants/`;
the adjacent README records the schema-1 wire/configuration contract
and separate future deployment gate. No changes to Kotlin/Android/iOS
code, existing visual design, installed content, original database,
retained archive/catalog or app version.

The single HTTPS POST /v1/download-grants accepts a bounded
unambiguous UTF-8 JSON request (2048 bytes), with the exact
RemoteOccasionDownloadTarget descriptor for approved 370: SANDBOX,
catalogSequence 2, releaseNumber 1, sandbox-preview-370 and the
identities/fingerprints in the retained anchor. Server-side allowlist
and fixed bucket/object path, never caller-provided storage paths;
only AVAILABLE/FREE 370, no production or paid rights. Reject missing,
invalid or mismatched config/authorization/target/format and issues
no grant on refusal. The test gate is a temporary random 32-byte
hex operator token (digest held in a Worker secret), not a user
account or entitlement. Dedicated sandbox-scoped read-only S3
credentials are server secrets, not shipped to the app. Issuer is
off unless configured and explicitly enabled. Uses Web Crypto
SHA-256/HMAC SigV4 framing consistent with the previously verified
PowerShell signer; gives a 300-second GET URL, server target and
expiry metadata. Both errors and successes use no-store; no request
logging, raw error details, network fetch or R2 writes. A presigned
URL may be reused until expiry and cannot enforce device entitlement
on its own. Client must still perform exact target verification and
all authenticated archive/content/installation validation; existing
offline/manual-update policies continue unchanged.

Local test executed by coding agent on Node 24.24.0:
`node --test workers/r2-sandbox-grants/worker.test.mjs`.
8 tests passed, 0 failed: public AWS reference signature,
independent Node HMAC and exact approved anchor/target/GET/expiry,
missing/wrong credentials, disabled/incomplete configuration,
production/stale/future/identity/paid-claim and arbitrary-path
refusals, malformed/duplicate/UTF-8/oversized body refusal, HTTP
method/path/type rejection and Worker entry fail-closed.
No actual Cloudflare runtime, network, live R2 signing credential,
deployment or device test occurred. No Worker or API tokens have
been created by this step. Next, after explicit author approval:
configure isolated Worker and separate credentials/temporary token
securely; switch on only controlled endpoint after validating
configuration, preview/logging and abuse controls; test real grant
and exact R2 download/refusal/expiry, then separately wire the
isolated Android explicit-selection flow to it. Remote catalog
publication, paid verification, iOS, device transfer and real
remote multi-rite/update remain future scope. No DNS, public
bucket/catalog/package publication, purchase, merge, deletion or
version change. Not an acceptance of the live E.2 workflow.


### MO.6.3E.2(b) — 2026-12-20 controlled Worker deployment and initial refusal

Author explicitly approved the controlled sandbox deployment, manually
created the named sandbox Worker on a workers.dev endpoint and pasted
the module from `da6e300` into the dashboard. Author's live POST to
/v1/download-grants returned HTTP 503 with SANDBOX_UNAVAILABLE before
configuration; no-store/private JSON response confirmed the deployed
fail-closed code. Dashboard screenshots showed the canonical workers.dev
route enabled, preview route disabled, no custom domain or route, and
the two text variables plus three encrypted secrets. Observability was
disabled in the dashboard. Author was instructed to create a separate
Object Read only R2 Account API token restricted to syriacplatform-sandbox
and a random 32-byte local operator token with only its hash stored in
the Worker. No secret values were shared. These credential scope/expiry
settings are author-configured; not independently inspected by agent.
Author set SANDBOX_ENABLED=true for the controlled test. Live POST
without credentials returned HTTP 401 with UNAUTHORIZED and no-store,
establishing the enabled request gate, not successful R2 authorization.

Added `tools/Test-R2SandboxWorkerGrant.ps1` (Windows PowerShell 5.1+)
for the next author-run live test. Explicit Worker and expected R2
account endpoints, operator token supplied as SecureString from the
author's existing PowerShell session; never print token or grant URI.
No R2 credentials in the script/client. Test missing/wrong token,
wrong Occasion, stale sequence and production target, direct unsigned
R2 refusal, exact authorized grant/300-second scope and expiry,
tampered signature refusal, bounded direct HTTPS GET without redirects,
exact byte count/SHA-256 against approved anchor, expired reuse of
the same URL, then existing independent downloaded-archive host test.
Only safe diagnostics, fresh uniquely named retained local download
run and existing isolated host tests; no local deletion, upload,
APK installation or production publication. This script was statically
reviewed against the existing tested transfer code; PowerShell runtime
was unavailable to the coding agent and live test remains pending.
Disable SANDBOX_ENABLED after controlled testing; the temporary token/
credential must not be used in production, and a production abuse/
rate-limiting design is still required. No version increment, merge,
DNS change, database/content mutation, or store purchase. Do not
accept E.2(b) until successful real grant and independent download/
host verification results are recorded.


### MO.6.3E.2(b) first live verification attempt — 2026-12-20

Author ran the new live smoke test at `297e114`. Missing/wrong operator
token was rejected HTTP 401; wrong Occasion/stale catalog/production
target rejected HTTP 403 using the correct operator token; unsigned
R2 GET rejected HTTP 400. All three gates passed. Script stopped at
EXACT WORKER GRANT before download. That aggregate marker does not
establish whether the valid POST returned an issued grant or which
local validation failed. Do not mark this workflow accepted.

Refine only the PowerShell verifier: report numeric HTTP status and
separate safe stages for HTTP/JSON, root schema, target shape and
identity, exact URI prefix/components, raw SigV4 query and expiry
consistency. Explicitly delimit string interpolation next to '?' and
validate the original query rather than relying on URI normalization;
handle date objects/ISO strings with invariant parsing. No relaxation
of identity/scope/expiry/size/digest checks and no secret or URL
output. The actual Worker source/deployment is unchanged. Retest
the same command. No PowerShell runtime available to coding agent;
Windows run pending. No source content, release, DNS or purchase changes.


### MO.6.3E.2(b) — 2026-12-20 live Worker/host acceptance

Author reported that the corrected verification script at `aa7f448`
completed successfully. Supplied Gradle test output verified approved
OccN=370, 56 files, 39 media files, expandedBytes=61028863,
archiveBytes=56616790, independently reopened 39 declared media and
R2 DOWNLOADED ARCHIVE / SIGNED TARGET / INSTALL / REOPEN OK. The author
redacted digest values in chat. BUILD SUCCESSFUL in 2m 4s, 33 tasks
(10 executed, 23 up-to-date), and the final
R2 WORKER LIVE GRANT / DOWNLOAD / HOST INSTALL TEST COMPLETE marker
were supplied. In the committed script that final marker is reached
only after all preceding gates (missing/wrong token, wrong/stale/
production target, unsigned R2 GET, exact authorized grant scope/TTL,
tampered GET refusal, exact byte count and SHA-256, expiry refusal
of the same URL) and successful independent downloaded-archive host
test. The individual gate markers/numeric refusal codes from this
second run were not supplied; infer completion from the explicit
final marker and build result, not an independently observed network
trace. The first-run 401/403/400 refusal markers were supplied earlier.
The precise first-run local grant-check failure substage is unknown.
Accept E.2(b) within this one-rite controlled Worker-to-R2-to-Windows
host scope. No changes to deployed Worker source were required for
the successful rerun. No Android Worker request, production purchase,
iOS device or remote multi-package/update acceptance yet.

Author should return SANDBOX_ENABLED to false after the host test,
until the next controlled device test; this dashboard change has not
been independently confirmed. Preserve private bucket, temporary
operator gate, disabled preview/observability and scoped temporary
read credential. Do not treat sandbox authorization as an account,
payment proof or production device entitlement. Production rate
limiting and entitlement verification remain future scope.

Next proposed MO.6.3E.2(c), subject to author approval: keep the
isolated Android sandbox and the approved design/management dialog;
introduce a common exact-target grant request/response contract,
using a native HTTPS transport adapter rather than duplicating
policy across Android/iOS. Replace the pre-generated URL handoff for
normal sandbox selection with a POST to the exact approved Worker
only when Download is explicitly selected, then use the existing
direct R2 GET/stager/verified installation and progress path.
Provision the temporary operator test token separately from R2
credentials, once per test process through the existing author-only
ADB/private handoff pattern (no plaintext token in APK, source,
command line, logs or durable app preferences; consume the pending
handoff and retain only in process memory). No network request merely
because of app startup, offline reading, or receipt of the token.
Reject missing/wrong token, mismatching response target, stale/
withdrawn selection, wrong host/path/TTL and unsafe redirects; do
not publish failed installs or alter existing records. Retain manual
updates, offline use of installed content, and explicit removal.
No R2 keys on phone, production release, DNS change, remote catalog
publication, actual purchases, DB/media mutation, version change
or branch merge. Device integration is a separate verification gate.

### MO.6.3E.2(c) — 2026-12-20 Android selection-to-Worker implementation

Author confirmed SANDBOX_ENABLED returned to false, and approved E.2(c).
The isolated debug sandbox now requests schema-1 grants only during an
explicit selected acquisition, through the common exact-target request/
response validator and Android native pinned HTTPS POST adapter. It
validates a bounded strict JSON response, exact target and exact
digest-addressed R2 host/path/SigV4 query, 300-second lifetime and
expiry consistency (up to 30 seconds future clock skew). Non-200,
redirects, unsafe response headers or malformed/oversized data fail
closed with sanitized errors. Existing direct R2 streaming, verified
archive staging, registry protection, progress and reopening remain
unchanged. No new external dependency or public release.

Debug-only Worker and R2 hosts are the already tested account's
workers.dev and R2 S3 endpoints. The author provisions the temporary
64-hex operator token via Send-R2SandboxDeviceWorkerToken.ps1, using
ADB stdin, an exact private no-backup pending file and no command-line
secret. Startup consumes and removes that file; the token remains in
the current library session closure, not persistent preferences/APK.
No request at startup or mere receipt of the token. Multiple explicit
downloads may obtain fresh grants within the same session; cold
restart requires author reprovisioning. The historical manual URL
handoff is kept only as a separate explicit regression mode; ambiguous
dual handoffs are refused, and a failed Worker grant never falls back
to it. The token and URL are bearer material; this sandbox is not
production purchase verification or a device entitlement. No R2 keys
on mobile or in code. No Worker deployment or DNS changes made.

Added common contract and Android fake HTTPS transport tests to the
remoteCatalogContractTest gate. Kotlin/Android/PowerShell execution
requires the author's Windows environment; results not yet accepted.
Build via tools/Prepare-R2SandboxDevice370.ps1 with service disabled.
Inspect cold startup and installed record; explicitly remove the rite
if installed. Test valid operator with service disabled (HTTP 503),
wrong token with service enabled (HTTP 401), correct token and explicit
Download (HTTP 200, verified grant, progress, install/reopen, 39 media).
Verify failed attempts preserve empty registry; select removal and
same-session Download again without PC handoff; disable service
after controlled tests and cold-start offline to verify installed
content. Check private status markers, not raw headers or URLs.
No automatic replacement, changes to DB/media, publishing, purchases,
app version change, merge, public bucket or production enablement.

### MO.6.3E.2(c) — 2026-12-20 controlled Android Worker/device acceptance

Author tested implementation at `d9e9e72` using the isolated Android
debug APK and the preapproved private R2 Occasion 370 object.
Prepare-R2SandboxDevice370.ps1 completed: BUILD SUCCESSFUL in 1m 50s,
59 tasks (21 executed, 38 up-to-date), APK identity verified as
org.syriacplatform.r2sandbox with no bundled occasion package, adb
install succeeded and the separate sandbox launched. The committed
script runs the remoteCatalogContractTest host gate before assembly
and stops on failure; reaching APK READY supports passage of that
gate. Individual host-test case output was not supplied.

Author-provided private device status traces show:
- With SANDBOX_ENABLED=false and a valid operator token: signed target
  accepted, session ready, no automatic install, explicit selection
  requested the Worker, HTTP 503, action refused (STORAGE_ERROR),
  empty registry remained available.
- With SANDBOX_ENABLED=true and intentionally wrong token: no automatic
  install; explicit selection received HTTP 401, action refused
  (STORAGE_ERROR), empty registry preserved.
- With correct temporary operator token: explicit selection received
  HTTP 200, R2 DEVICE WORKER GRANT VERIFIED: OccN=370, R2 DEVICE USER
  VERIFIED INSTALL OK: OccN=370, authored title verified, R2 DEVICE
  RESTORED: OccN=370; declaredMedia=39, registry installed, user
  action finished. No secret, grant URL or local root identifier is
  recorded here.
- Author confirmed returning SANDBOX_ENABLED to false after the real
  install. For the requested offline restart test the next trace
  shows signed target, authored title, restored 39 declared media,
  management ready and trace finished, without operator-session-ready
  or Worker-request markers. This is evidence of local restoration
  without a new grant; it is not a separate playback/notation audit
  of every asset or an independently observed network capture.

Accept the explicit Android Worker-to-private-R2 grant, verified
installation, unauthorized/disabled refusal and offline restoration
path for the single approved sandbox target. The two authorization
failures are still rendered through the generic STORAGE_ERROR
mapping, not distinct production-facing messages. No production
entitlement or purchase validation is claimed. A second explicit
download after removal in the same running Worker session, without
a new PC handoff, was included in the implementation test plan but
has not yet been evidenced; keep this focused regression open before
closing the entire E.2(c) test checklist. Do not enable the service
again except for an agreed controlled test; leave private R2 and
SANDBOX_ENABLED=false otherwise. No code, UI baseline, app version,
database, media, DNS, public content, purchase or branch merge changes
in this documentation checkpoint.

Next after the remaining regression: review the complete MO.6.3
sandbox scope and agree the production distribution/entitlement
boundary before MO.6.4 store-purchase implementation. Keep manual
content updates and offline verified ownership independent of
short-lived download grants. Remote multi-package/update device
acceptance, production authentication and store-right restoration,
device/account-change verification and iOS integration remain
separate work; no user account system or production policy is
implicitly approved by these sandbox tests.

### MO.6.3E.2(c) — 2026-12-20 repeated acquisition gate and scoped closure

Author performed two explicit removal/reinstall cycles for Occasion 370
in a single running Android sandbox session with SANDBOX_ENABLED=true,
following one operator-token handoff. Supplied status trace has one
startup/session-ready sequence (restored the initially installed rite)
followed by two independent cycles:
- USER REMOVED / cleanup pending; REGISTRY EMPTY; AVAILABLE.
- USER REQUESTED WORKER GRANT: OccN=370; WORKER HTTP 200;
  WORKER GRANT VERIFIED; USER VERIFIED INSTALL OK.
- AUTHORED TITLE VERIFIED; RESTORED declaredMedia=39; REGISTRY INSTALLED;
  USER ACTION FINISHED.
The successive installation root identifiers in the supplied trace
differ, and the second removal references the first newly installed
root. No identifiers, operator token or signed URL reproduced here.
No additional startup or operator handoff occurred in this trace.
Both download actions made their own successful Worker requests;
this does not claim that grants obtained within the same signing
second have distinct URL bytes or are single-use at the R2 layer.
Both retired roots were queued for cleanup; physical reclamation on
subsequent cold restart was not part of this particular trace.
Earlier MO.5.4C/MO.6.3E.1 cleanup behavior remains separately covered.

The final missing E.2(c) same-session acquisition check passed.
Accept MO.6.3E.2(c) and close MO.6.3 (A–E) in its agreed controlled
sandbox/author-test scope. The author stated they would return
SANDBOX_ENABLED to false after this test; actual dashboard change not
independently verified. Keep it disabled between controlled tests.
MO.6.3 established private R2 hosting, author-reviewed artifact
preparation, secure grant contract, live private retrieval, explicit
Android selection, independent local installation/removal and
offline restoration for the approved real Occasion 370. The real
two-package local/host validation is separately accepted; this
is not a remote multi-package Android/iOS or production release
acceptance. Generic refusal error presentation, production remote
catalog publishing/refresh, authenticated paid grants, device/account
change, purchase restoration/revocation and iOS device integration
remain outstanding work.

Recommended next gate MO.6.4A: design and author agreement on the
production entitlement/store boundary before implementation. Preserve
the already agreed free base app, independently free/paid occasions,
one-time purchase direction, no initial SyriacPlatform user account,
manual content update, and indefinite offline use following verified
ownership with revalidation when connected. Examine official store
verification and restoration mechanisms, safe local entitlement
binding/backup exclusion, reliable server verification and refund/
revocation handling, and explicitly distinguish a short-lived R2 grant
from durable store ownership and device installation. Do not assume
an account change or missing network is proof of revocation; do not
promise DRM or cross-store transfer. Keep prices, multi-device limits,
cross-store portability, restoration/account policy, release catalog
publication and real purchases subject to explicit decisions.
Propose isolated Android test-store work first, shared contracts for
iOS, and later production acceptance only after separate security,
multi-package/update and real-device checks. No code or design changes,
version increment, production publication, DNS change or purchases
at this documentation-only checkpoint.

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
