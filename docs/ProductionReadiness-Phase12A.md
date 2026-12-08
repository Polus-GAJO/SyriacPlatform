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
