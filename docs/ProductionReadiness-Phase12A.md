# Phase 12A — Production Readiness

## 1. Purpose and scope

Phase 12A establishes reproducible content integrity,
coverage, package size and update compatibility audits
before production distribution.

Shhimo is the initial reference application.
Reusable audit mechanisms must subsequently be applied
to the Occasion application.

The approved sequence is:

- 12A.1 — Baseline and Inventory
- 12A.2 — Content Integrity Audit
- 12A.3 — Content Coverage Audit
- 12A.4 — Package Size and Media Audit
- 12A.5 — Package Compatibility
- 12A.6 — User Data Update Compatibility
- 12A.7 — Android Readiness Validation
- 12A.8 — Documentation and Acceptance

Phase 13 (iOS Foundation) follows Phase 12A.
Phase 12B covers licensing, production policies,
distribution and final release preparation.

No release or version increment is implied by this phase.

## 2. Baseline — 2026-12-08

### SyriacPlatform

- Branch: feature/search-domain
- Phase 11 code checkpoint: d4798d6
- Documentation baseline: a41f02b6
- Local repository: D:\SyriacPlatform

### SyriacAuthorDB

- Branch: cleanup/access-stabilization-20261105
- Baseline checkpoint: 2e2260f
- Local repository: D:\SyriacAuthorDB

Both repositories were synchronized on Surface Pro 11.
Existing untracked files were preserved.

The author reported that the local Access database
and exported content were already synchronized.

The previously distributed Shhimo beta remains
0.1.0-beta.2, versionCode 3.

No branch merge, release, tag or version increment
was performed during baseline verification.

## 3. Baseline verification

The author executed:

    .\gradlew.bat :shared:testAndroidHostTest :androidApp:assembleDebug :shhimoApp:assembleDebug

BUILD SUCCESSFUL in 6m 28s.
109 tasks: 53 executed, 56 up-to-date.

Occasion 379 preview was generated with:
- 1 prayer
- 23 liturgical items
- 43 packaged media assets

Additional verification:

    .\gradlew.bat :buildtools:test

BUILD SUCCESSFUL in 21s.
4 tasks: 3 executed, 1 up-to-date.

Existing compiler warnings were non-blocking.
Individual XML test reports were not independently reviewed.

## 4. Local package inventory

The current Shhimo debug package contains:
- 575 files
- 838.06 MiB of package files

The reference Android application also contains
an older Shhimo debug package:
- 9 files
- 0.93 MiB

The latter remains subject to distribution artifact review.

The current Shhimo manifest contains static preview
metadata, including:

- packageId: org.syriacplatform.shhimo.book1
- schemaVersion: 1.0
- packageVersion: 0.1.0
- contentVersion: shhimo-book-1-daily-preview
- generatedAt: 2026-08-18T00:00:00Z
- buildRevision: working-tree
- minimumCoreVersion: 1.0.0
- targetSchemaVersion: 1.0

Metadata traceability will be reviewed in 12A.5.

## 5. APK baseline incident and resolution

Three local Shhimo backup directories were present
under the application's debug assets directory.

Their inclusion in the APK was confirmed by inspecting
the APK ZIP entries.

Initial Shhimo debug APK size: 2378.94 MiB.

Compressed backup content:
- Backup 644fa2: 837.11 MiB
- Backup df6b37: 82.52 MiB
- Backup fa8017: 506.51 MiB
- Total: 1426.14 MiB

The backup directories were moved, not deleted, to:

    D:\SyriacPlatformLocalBackups\2026-12-08

An incremental rebuild removed the backup ZIP entries
but retained an APK size of 2378.78 MiB.

A targeted clean rebuild was then executed:

    .\gradlew.bat :shhimoApp:clean :shhimoApp:assembleDebug

BUILD SUCCESSFUL in 1m 2s.
59 tasks: 22 executed, 15 from cache, 22 up-to-date.

Final APK verification:

| Metric | Result |
|---|---:|
| APK size | 952.50 MiB |
| Total ZIP entries | 818 |
| Shhimo package entries | 575 |
| Backup entries | 0 |
| Files in residual backup directories | 0 |

Five residual intermediate backup directories were
confirmed empty.

APK size reduction: 1426.44 MiB, approximately 60%.

The exact internal cause of the retained incremental
APK size was not established.

No tracked source or build configuration was changed.

The final APK size is a local debug baseline,
not a production size target.

Shared Compose resources accounted for approximately
99.49 MiB of compressed APK content and require
separate review in 12A.4.

Future distribution audits must inspect the actual
distribution artifact, not only its source package.

## 6. Existing validation architecture

### Source validation

Existing mechanisms include:

- SourceValidator
- PublishedTranslationValidator
- AuthorSourceDataLoader
- MediaSourceDataLoader
- ShhimoDailySequencePlanner
- ShhimoDailySequenceValidationMain

These provide source reference checks, authoring-state
diagnostics, published translation validation, media
publication filtering and media identifier uniqueness.

### Package validation

PackageValidator coordinates:

- ManifestValidator
- CompatibilityValidator
- ProfileValidator
- ReferenceValidator
- IntegrityValidator
- MediaValidator
- SemanticValidator

ApplicationPackageLoader returns validation results
after package decoding and domain mapping.

The existing validators remain authoritative for
their established responsibilities.

### Shared package construction

Shhimo and Occasion builders reuse common canonical
mapping, media mapping, media selection, package
assembly and package writing components.

Package writing checks required source media files
and normalized source and destination paths.

Existing rules must be reused rather than duplicated.

## 7. Coverage and gap matrix

| Area | Assessment | Planned action |
|---|---|---|
| Core source references | Existing | Reuse |
| Canonical ID uniqueness | Existing | Reuse |
| Text occurrence ID uniqueness | Existing | Reuse |
| Source media ID uniqueness | Existing | Reuse |
| Published translation validation | Existing | Reuse |
| Media publication filtering | Existing | Reuse |
| Media path validation | Existing | Reuse |
| Required source media existence | Existing | Reuse |
| Schema and core compatibility | Existing | Reuse |
| Media timing bounds | Partial | Verify and extend |
| Package-level media ID uniqueness | Partial | Verify and extend |
| Export completeness | Inconsistent policies | Align |
| Preflight and builder content scope | Different selection | Align |
| Output directory protection | Different policies | Review |
| Shhimo notes propagation | Builder gap | Verify source and integrate |
| Content coverage metrics | Not established | Implement |
| Media size metrics | Not established | Implement |
| Distribution artifact audit | Not established | Implement |
| Content version traceability | Partial | Extend |
| Package comparison | Not established | Implement |
| Actual user data update compatibility | Deferred | Verify |

Assessments describe the reviewed paths and do not
constitute proof that every possible validation path
has been examined.

## 8. Audit register

| ID | Finding | Phase | Status |
|---|---|---|---|
| AUD-001 | Backup directories included in APK | 12A.1 | Locally resolved |
| AUD-002 | Retained APK size after incremental rebuild | 12A.1 | Locally resolved by clean build |
| AUD-003 | Residual intermediate backup directories | 12A.1 | Closed; empty directories |
| AUD-004 | Older Shhimo package in reference app | 12A.4 | Open |
| AUD-005 | Shared Compose resource size | 12A.4 | Open |
| AUD-006 | Static manifest and build metadata | 12A.5 | Open |
| AUD-007 | Media identifier uniqueness | 12A.2 | Source checks confirmed; package checks pending |
| AUD-008 | Media timing bounds and duration | 12A.2 | Partial validation confirmed |
| AUD-009 | Different preflight and builder selection | 12A.2 | Confirmed difference |
| AUD-010 | Seven-day Shhimo coverage | 12A.3 | Measurement required |
| AUD-011 | Sequence ID changes across packages | 12A.6 | Test required |
| AUD-012 | Performance asset and timing-set consistency | 12A.2 | Additional verification required |
| AUD-013 | Separate media coverage metrics | 12A.3 | Audit requirement |
| AUD-014 | Output directory protection | 12A.2 | Confirmed policy difference |
| AUD-015 | Shhimo notes propagation | 12A.2 | Confirmed builder gap; actual content impact unverified |
| AUD-016 | Translation export completeness | 12A.2 | Loader policy difference |
| AUD-017 | Divergent Access exporter snapshots | 12A.2 | Confirmed repository difference; live module unverified |

Locally resolved findings do not imply that automated
regression prevention has already been implemented.

## 9. AuthorDB integration findings

AuthorDB remains the authoritative content source.

Existing media management and shared recording timing
repair mechanisms must be preserved.

The source media loader already validates uniqueness
of media assets, melody media links, performance links,
timing sets, segments and occurrence-segment links.

It also validates source relative path uniqueness.

The current repository snapshots of modSchemaExporter
are not identical:

- SyriacAuthorDB: src/Modules/modSchemaExporter.txt
- SyriacPlatform: author-database/tools/modSchemaExporter.bas

The platform snapshot includes ExportBookData,
book notes export and QintoN in ExistsInMedia export.

The live Access module has not been independently
compared with these snapshots.

No exporter replacement or database modification
is authorized by this finding alone.

## 10. Architectural decisions

The audit architecture will distinguish:

1. Integrity: correctness of data and relationships.
2. Coverage: completeness of published content.
3. Compatibility: safe package replacement.
4. Distribution: correctness of the final artifact.

Proposed engineering tools:

- Source Audit
- Package Audit
- Package Comparison
- Distribution Artifact Audit

Audit execution is read-only by default.
Reports may be written to explicitly selected output
locations, but source data and packages are not modified.

Missing content is not automatically invalid content.
Unresolved authored relationships must not be inferred.

Shhimo-specific rules must remain separate from
shared package rules.

Preserve stable authored identities and contextual
favorite identities. Generated sequence IDs are not
durable user-data identities.

Build Tools currently use Kotlin/JVM.
Shared currently exposes an Android target and
Android host tests, without a standalone JVM target.

Prefer the existing host-side validation infrastructure
before introducing new Gradle targets or dependencies.

No new database, server, account, schema migration
or architectural restructuring is currently justified.

## 11. Phase 12A.2 implementation plan

### 12A.2.1 — Audit result model

Define a consistent diagnostic model with rule identity,
severity, entity identity, location and message.

Preserve the distinction between invalid data,
incomplete content and informational observations.

### 12A.2.2 — Content selection

Align Shhimo preflight and builder selection.

Reuse the authored weekly OccN = 0 selection policy.
Do not infer or alter liturgical relationships.

### 12A.2.3 — Source integrity

Review export completeness, source validation and
the differences between book and occasion loaders.

Verify the live exporter before synchronizing snapshots.

Review output protection and notes propagation.

### 12A.2.4 — Media and timing integrity

Reuse existing media validation.

Verify missing checks for timing bounds, identifier
uniqueness and asset/timing-set consistency.

Preserve nullable timing bounds and legitimate
shared recording relationships.

Do not prohibit timing overlap without a documented
semantic requirement.

### 12A.2.5 — Package integrity

Use the real application package loader and validator
from host-side infrastructure where practical.

Check package content, references and physical media
without modifying the audited package.

### 12A.2.6 — Real content verification

Run the audit against the current Shhimo package
and the reference Occasion package.

Classify findings and distinguish source corrections
from builder or validator defects.

## 12. Acceptance criteria for 12A.2

- Audit results are reproducible for identical inputs.
- Source audit and builder use consistent content scope.
- Existing validation rules are reused where practical.
- Missing content is distinguished from invalid data.
- Diagnostics identify affected entities and locations.
- Confirmed invalid cases have regression tests.
- Valid incomplete content remains supported.
- Audit execution does not mutate source content.
- Both Shhimo and Occasion packages are evaluated.
- Existing Build Tools and Android host tests pass.
- Both Android debug applications build successfully.
- Remaining findings and limitations are documented.

## 13. Review limitations

The baseline review covered relevant documentation,
selected source implementations and test inventories.

It was not an exhaustive line-by-line review of
both repositories or all test bodies.

The live Access module, actual media durations,
complete package contents and dedicated host audit
integration remain subject to verification.

Phase 10 and Phase 11 remain accepted within their
previously documented Android scope.

No iOS validation, production signing validation,
actual package replacement or release is claimed.

## 14. Phase 12A.1 handoff

Baseline verification and architectural inventory
are complete for planning purposes.

The next implementation step is 12A.2.1:
Audit result model.

No production code changes were made during 12A.1.

## 15. Phase 12A.2 acceptance — 2026-12-08

Accepted within the implemented Android host and Build Tools integrity scope.
Platform code checkpoint: ab77b74; AuthorDB checkpoint: a8cf87b.
Branches remain feature/search-domain and cleanup/access-stabilization-20261105.

### Implementation checkpoints

| Step | Commits | Result |
|---|---|---|
| 12A.2.1 | 62d675e | AuditReport, stable rule IDs, ERROR/WARNING/INCOMPLETE/INFO |
| 12A.2.2 | c145d0c | Shared weekly OccN=0 selector for preflight and build |
| 12A.2.3 | ebef1f3, 336c006, 5b2d102, 4c9bfeb, 58d0aab | Source inventory, identity, reference and semantic audits |
| 12A.2.4 | d79b74e, 9dad805, f7c8bf9, d2abcd4 | Media identity, author timing and physical library audits |
| 12A.2.5 | 1cbf725, afcbcf5, fdcd3d9, 9a52435, 8a3d071, 6d30281, 1642a87, fcb1c3e | Shared package integrity, navigation, notes, physical media and standalone host audit |
| 12A.2.6 | 5410b49, b483db6, ab77b74 | Real package verification, Occasion output safety, Shhimo notes and exporter synchronization |

Source timing fields use numeric MMSSmmm; package timing uses elapsed milliseconds.
Audit checks nonnegative bounds, valid source seconds, end greater than start,
positive unique sequence within a timing set and performance/timing asset consistency.
Nullable bounds and absent timing sets remain permitted incomplete content.
No inferred relationships, overlap prohibition or duration verification.

### Repeatable audit commands

Run from D:\SyriacPlatform\platform in PowerShell.

```powershell
.\gradlew.bat :buildtools:auditSourceExport -PauditProfile=SHHIMO "-PsourceDir=D:\SyriacPlatform\author-database\exports\book-1" --console=plain
.\gradlew.bat :buildtools:auditSourceExport -PauditProfile=OCCASION "-PsourceDir=D:\SyriacPlatform\author-database\exports\occasion-379" --console=plain
.\gradlew.bat :buildtools:auditMediaExport "-PmediaSourceDir=D:\SyriacPlatform\author-database\exports\media" "-PmediaLibraryRoot=D:\SyriacPlatformMedia" --console=plain
.\gradlew.bat :shared:testAndroidHostTest "-PauditPackageDir=D:\SyriacPlatformLocalBackups\Phase12A\shhimo-audit-20261208-194244" --console=plain
.\gradlew.bat :shared:testAndroidHostTest "-PauditPackageDir=D:\SyriacPlatform\buildtools\build\generated\occasion-379-preview" --console=plain
```

The standalone audit selects only its host test and does not regenerate
the input package. Normal host regression retains the Occasion preview dependency.

### Observed results

- Source Shhimo: 0 errors, 0 warnings, 0 incomplete, 1 information (empty Notes.csv).
- Source Occasion 379: all counts zero.
- Media: 0 errors, 1 warning, 14 incomplete, 0 information.
- Incomplete: MediaSegment 641 lacks bounds; published performance links
  77, 78, 79, 81, 82, 83, 84, 93, 144, 146, 190, 191, 225 lack timing sets.
- Warning: AUDIO MediaAsset 466 has .mp4 extension; actual codec not inspected.
- Old Shhimo, new Shhimo and Occasion 379 standalone package audits:
  zero fatal, recoverable, warning and information issues.
- Negative test: deleting media-000007.mp3 from a temporary Occasion copy
  correctly produced a fatal missing-file diagnostic and failed the audit.
- Occasion rebuild after output protection: 43 media assets, 1 prayer, 23 items.

New Shhimo package built separately, preserving existing app assets:
D:\SyriacPlatformLocalBackups\Phase12A\shhimo-audit-20261208-194244.
Seven days, 77 sequences, 469 items, 2503 text occurrences,
148 performance recordings, 558 melody media links, 598 media files,
615 total files, approximately 1048.5 MiB.
Previous package: 416 items, 2431 occurrences, 575 files, 838.06 MiB.
Size and content differences are not attributed solely to code changes.

### Exporter synchronization

Live Access module exported by the author on 2026-12-08.
All 18 book CSV files refreshed at 17:46:55–17:46:58;
ExistsInMedia.csv refreshed at 17:47:00 and includes QintoN.
Both repository copies replaced with the live module, with LF text normalization.
AuthorDB a8cf87b and Platform ab77b74 share Git blob
5abff16cd9e9d6f7c9f77ba93ddb061c8c284708.
Remote readback and author local normalized text comparison succeeded.
AuthorDB is the source-code reference; Platform keeps a synchronized exporter copy.
No Access module replacement or database mutation performed.

### Audit register disposition

AUD-007, AUD-009, AUD-012, AUD-014, AUD-015 and AUD-017 accepted within
implemented scope. AUD-008 timing integrity accepted; actual duration and
incomplete timing coverage remain open for later measurement.
AUD-016 accepted for current exports and implemented inventory/group checks.
AUD-004/005 remain for 12A.4; AUD-006 for 12A.5; AUD-010/013 for 12A.3;
AUD-011 for 12A.6. Earlier baseline dispositions remain historical.

### Final regression

Author reported on 2026-12-08:

```powershell
.\gradlew.bat :buildtools:test :shared:testAndroidHostTest :androidApp:assembleDebug :shhimoApp:assembleDebug --rerun-tasks --console=plain
```

BUILD SUCCESSFUL in 1m 25s; 112 actionable tasks, 112 executed.
Individual test XML and Problems report were not inspected.
No new device test, package installation, release, version increment or merge.

### Limitations and handoff

Source audit is not exhaustive: book membership and day/scope semantics,
all required field values, melody references, optional malformed values and
ordering rules are not comprehensively audited. No claim of complete source
validation or full multi-day Occasion support.
Physical audit checks path containment, existence, nonempty files and
initial readability, not full decoding, hashes, durations or dimensions.
Occasion output safety uses manifest presence as a heuristic, not proof of
ownership; junction/race protection is not exhaustively tested.
Shhimo note propagation covers linked published notes, not standalone PRAYER_NOTE.
Real package audits predate the final note fix; the actual book Notes.csv was
empty and synthetic note regression tests passed. Final full regression passed.
The 14 incomplete media findings and extension warning are retained, not repaired.
No iOS, production signing or actual user-data update acceptance claimed.

Next: 12A.3 Content Coverage Audit. Measure published coverage separately
from integrity, by language, day, prayer, qinto and media type, distinguishing
unique assets from user-visible coverage. No requirement for every translation
or recording to exist before a release decision.

## 16. Phase 12A.3 / 12A.4 — measured baseline and scope decision

Host coverage and size tools introduced in bdb9515; distribution inventory and
regression tests in 23640e0. Author reported all tests successful. Both real
package audits returned zero fatal, recoverable, warning and information issues.
Shhimo: 7 days, 77 sequences, 469 items, 1459 texts, 2503 nonblank text positions,
101 petgomos, 110 qolos, 285 melodies, 598 assets. Occasion 379: 23 items,
79 texts, 3 petgomos, 11 qolos, 11 melodies, 43 assets. Published nonblank text
translations (ar/en/fr/de): Shhimo 9/3/2/0; Occasion 56/67/2/0.
Initial candidate-availability counts must not be interpreted as resolved melodies.
Coverage labels now distinguish explicit resolution, candidate availability,
unknown Qolo, no candidate, single/multiple candidates and deferred weekly selection.
These are structural observations, not a replacement for runtime selection.

Package sizes: Shhimo approximately 1048.5 MiB; Occasion 102534116 bytes.
No byte-identical redundant registered media reported in either package.
Existing debug APKs (not rebuilt from the new Shhimo audit package):
androidApp 120671477 bytes; shhimoApp 998770023 bytes. Both contain
104325188 compressed bytes of shared composeResources; neither reports backup
name candidates. AUD-004/005 measured, optimization deferred. Distribution
aggregate array-length bug corrected in 27d5d2d; rerun pending.

Author decision: defer size optimization, audio compression, stereo-to-mono
conversion, image optimization and media hosting. Future Shhimo and Occasion
packages should retain liturgical-occurrence performance recordings rather than
melody recordings; Bethkazo will need melody recordings. Preserve both media
relationships and original assets in the shared architecture and author library.
No selection policy change now. Future online media access is a separate design
activity; no server or dependency introduced. Device memory and installed size
remain Phase 12A.7 measurements. No release or version increment.

Coverage label correction and distribution rerun pending local verification.
Proceed to package compatibility after verification; editorial completeness and
size reduction are not acceptance blockers for the current engineering scope.


## 17. Phase 12A.5 — compatibility and traceability acceptance (2026-12-08)

Comparison tooling: 61f3cb5 and be49120. Read-only validation and comparison
of existing packages; stable daily prayer context is book/day/prayer, not
sequence ID. Author reported successful real comparison. Prior comparison
summary records 11 changed daily sequence IDs and one removed context;
old item count 431, new 469 (63 added, 25 removed, 58 changed, 348 unchanged).
Earlier inventory counts are historical, not interchangeable with this baseline.
Distribution aggregate correction and coverage label regression reported successful.
AUD-004/005 optimization remains deferred by author decision.

Traceability implemented in 5dfad57 for main Occasion and Shhimo CLI paths.
SHA-256 over sorted relative content/media paths, lengths and bytes, excluding
manifest; generation UTC instant and Git HEAD with tracked dirty marker or
unknown fallback. No schema, package identity or application version change.
Not a signature, runtime verification or proof of clean build inputs; untracked
files are not included in dirty status. Other writer entry points are not covered.

Author reported general regression BUILD SUCCESSFUL (17s, shared host tests
from cache), Occasion rebuild successful (18s). Repeated Occasion generation
confirmed SameContentVersion=True, SamePackageId=True, NewGenerationTime=True.
Occasion 379 fingerprint:
sha256:9e0b21752f0f78ec1463dd2f713c3d8d11b26823e8a4f7a744af8938e8a862d9
Shhimo generation successful (14s), standalone audit successful (6s).
New package retained locally:
D:\SyriacPlatformLocalBackups\Phase12A\shhimo-traceability-20261208-223632
Fingerprint:
sha256:0437974aa8e166998a5d1df3e1ba57f60d9726800778ad13a3bf514c5730212c
Generated 2026-12-08T21:36:47.056186100Z; revision 5dfad57ab8cab0deec01a2eb30d9110692bdb5bd.
7 days, 77 sequences, 469 items, 2503 occurrences, 148 performance links,
558 melody media links, 598 assets; 302 notation headers inspected, none unreadable.
Full final audit severity counts were not supplied; successful test reported.
AUD-006 accepted within CLI traceability scope. 12A.5 accepted within read-only
comparison and generation scope, not actual package replacement.
Next 12A.6: stable contextual favorites and preferences across content updates,
missing/reappearing/ambiguous targets and Android update without uninstall.
Preserve old and new packages; no release/version change without author decision.

## 18. Phase 12A.6 — user data update acceptance (2026-12-08)

Host comparison at 841c185 and af37156: 431 saved contextual favorites,
406 retained, 25 missing, zero ambiguous, 54 renumbered and 110 reordered
(overlapping categories). Persistence unchanged; synthetic missing/ambiguous/
restored target and label refresh regression passed. Author reported successful
host tests (6s). This is in-memory persistence verification, not instrumentation.

The old installed APK was retained locally outside assets; its static manifest
does not establish byte equality with the old local comparison package.
The new traceability package from section 17 replaced debug assets; old assets
were backed up outside the repository. The installed APK certificate matched
the distributed beta certificate, whereas the Surface default debug key differed.
At 171985f Shhimo gained an optional shhimoBetaKeystore Gradle property; default
debug signing remains unchanged when absent. The author copied the approved
beta key outside the repository and verified the APK certificate with apksigner.
Build successful (17s); adb install -r succeeded. Version 0.1.0-beta.2/code 3
unchanged; firstInstallTime 2026-11-27 11:55:03 unchanged; lastUpdateTime
2026-12-08 23:41:58. Author observed favorites, language, qinto and font size
unchanged. This verifies a same-version Android APK update with changed content,
not a controlled beta.2-to-beta.3 export or independent qinto persistence test.

A subsequent Android Studio Run without the property prompted uninstall;
author accepted and local data reset. This is not an update failure. Signing
mismatch is the likely explanation, not independently verified for that APK.
Author configured the property in user-level Gradle properties and confirmed
success. Official exports remain on the primary computer. No release increment.

## 19. Phase 12A.7 — Android readiness acceptance (2026-12-09)

Author reported successful practical tests on Samsung SM-S938B: offline startup,
navigation, qinto, search, audio/timing, sequential playback, notation and stability.
No observed functional failure. Device memory snapshots (KiB):

| Metric | Initial | After exercises |
|---|---:|---:|
| PID | 26018 | 26545 |
| Total PSS | 134610 | 259926 |
| Total RSS | 242652 | 384880 |
| Heap allocated | 18194 | 83085 |
| Graphics PSS | 45084 | 97548 |
| Native heap PSS (App Summary) | 14584 | 54768 |
| Swap PSS | 66 | 58 |

Second snapshot includes eight malloced bitmaps, 48806 KiB. Different PIDs
prevent same-process retention conclusions; restart cause not established.
Not peak memory, leak analysis, installed size measurement or multi-device proof.

Crash log reviewed: 25 Shhimo process entries, all November 27, last
16:36:40.652. All Canvas too-large bitmap exceptions: 189635648 bytes (23),
386705200 (1), 556855488 (1). No current-test Shhimo crash entry in supplied
log. Historical failure is a drawing limit, not proof of heap exhaustion.
New package maximum estimated RGBA size 153278832 bytes; not a universal
safe limit. Retain bounded decoding/large-image resilience as future work,
preserving original assets. No new crash reproduced in current exercises.

## 20. Phase 12A.8 — acceptance and handoff (2026-12-09)

All eight steps accepted within current Build Tools, Android host and tested
Shhimo device scope. Shared audit mechanisms also exercised on Occasion 379;
no equivalent Occasion device update test or multi-day acceptance claimed.
Code checkpoint 171985fa955c94f06f39c02a890bca5e692d57f1;
AuthorDB checkpoint a8cf87b. Sections 16–19 supersede earlier pending labels
where verification was subsequently reported. AUD-004/005 remain deferred;
14 incomplete media findings and one extension warning remain editorial/
media follow-up. No mandatory completeness threshold imposed.
Installed size, AAB audit, peak/long-session memory, large-image resilience,
process death, instrumentation, multi-day Occasion and iOS remain unverified
or deferred. No production signing, licensing, controlled beta export,
store preparation, merge, tag, release or version change.
Next: Phase 13 iOS Foundation, beginning with actual KMP/Apple target inventory
and build environment verification; then Phase 12B production policies and
distribution. Preserve Access authority, stable identities, offline operation,
shared domain contracts and separation of user data. No speculative new
database, server or account infrastructure.
