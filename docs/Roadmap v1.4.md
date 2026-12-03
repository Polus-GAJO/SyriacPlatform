# SyriacPlatform

## Roadmap v1.4

**Status:** Official Development Plan\
**Updated:** 2026-10-14\
**Verified implementation baseline:** `b56fdea`\
**Author Database schema checkpoint:** `d4cd41b`

------------------------------------------------------------------------

# Purpose

This document defines the implementation phases of SyriacPlatform.

The roadmap focuses on building a stable reusable platform before
expanding production features.

It records completed implementation phases, active engineering stages,
deferred work, and the intended order of future development.

Detailed implementation state belongs in `CurrentState.md`.
Architectural reasoning belongs in `EngineeringNotebook`. Physical
package rules belong in `ApplicationPackageSpecification.md`.

------------------------------------------------------------------------

# Phase 1 --- Repository Foundation

**Status:** Completed

## Objectives

-   Create project structure
-   Create official documentation
-   Establish development rules

## Completed

-   Project folders created
-   Platform Blueprint created
-   Development Guide created
-   Engineering Notebook created
-   Roadmap created
-   Project conventions introduced
-   Documentation stored with the repository
-   Documentation update discipline established

## Output

A version-controlled project foundation with official engineering
documentation.

------------------------------------------------------------------------

# Phase 2 --- Kotlin Multiplatform Foundation

**Status:** Android Foundation Completed; iOS Deferred

## Objectives

Create the real Kotlin Multiplatform project.

## Completed

-   KMP project created inside the platform module
-   Android target configured
-   Shared module created
-   Android reference application created
-   Android build process verified
-   Shared test execution verified

## Deferred

-   Configure and verify the iOS target when the project reaches the
    planned cross-platform stage

## Output

A working SyriacPlatform shared library with an active Android reference
application.

------------------------------------------------------------------------

# Phase 3 --- Platform Common Foundation

**Status:** Completed

## Objectives

Implement shared basic components.

## Completed Components

-   `Result<T>`
-   `PlatformError`
-   `ErrorCode`
-   `PlatformId`
-   Typed IDs
-   `RuntimeState`
-   `Version`

## Output

The reusable common foundation used by platform domains and runtime
infrastructure.

------------------------------------------------------------------------

# Phase 4 --- Platform Kernel and Startup

**Status:** Foundation Completed

## Objectives

Implement the central runtime and application startup boundary.

## Completed

-   `PlatformService`
-   `ServiceMetadata`
-   `ServiceRegistry`
-   `PlatformKernel`
-   Registration and resolution by `KClass`
-   Kernel-managed service initialization
-   Registry encapsulation
-   `PlatformBootstrap`
-   Centralized platform construction
-   `PlatformContext`
-   UI decoupled from service construction

## Deferred Until Required

-   Command dispatcher
-   Event dispatcher
-   Extended lifecycle behavior
-   Failure orchestration across multiple service initializations

## Output

A reusable platform startup architecture in which applications consume a
ready `PlatformContext`.

------------------------------------------------------------------------

# Phase 5 --- Navigation and Reference Application Foundation

**Status:** Completed for Current Runtime Scope

## Objectives

Create the first reusable navigation architecture and connect it to the
Reference Application.

## Completed

-   `AppDestination`
-   `NavigationState`
-   `NavigationController`
-   Navigation service contract
-   Reactive navigation state
-   Navigation tests
-   Navigation exposed through `PlatformContext`
-   Reference Application connected to platform navigation
-   Contextual destinations added as required by real content traversal

Current verified flow includes:

``` text
HOME
    ↓
OCCASION_DETAILS
    ↓
PRAYER_DETAILS
    ↓
HYMN_DETAILS
```

The earlier minimal Qolo flow was a development milestone and no longer
defines the current application architecture.

## Output

A working navigation layer capable of representing real liturgical
hierarchy without placing platform construction logic in the UI.

------------------------------------------------------------------------

# Phase 6 --- Content Domain and Application Package Runtime

**Status:** Core Runtime Foundation Completed

## Objectives

Implement real liturgical content handling using a validated Application
Package.

## Completed --- Canonical Content Domain

The implemented content foundation includes canonical entities and typed
identifiers required by the current package/runtime flow, including:

-   Entry Points
-   Occasions
-   Prayers
-   Prayer Sequences
-   Liturgical Items
-   Text Content
-   Petgomos
-   Qolos
-   Melodies
-   Qinto-related content used by the current schema

## Completed --- Application Package

-   Application Package Specification v1
-   Canonical collection format
-   Package manifest
-   Package profiles
-   Package source abstraction
-   DTO decoding
-   Domain mapping
-   Parsed package representation
-   Physical collection-presence tracking

## Completed --- Package Validation

-   Manifest validation
-   Compatibility validation
-   Profile validation
-   Reference validation
-   Integrity validation
-   Semantic validation
-   Validation-report aggregation

## Completed --- Runtime Layer

-   `RuntimeContent`
-   `RuntimeContentIndex`
-   `RuntimeContentStore`
-   `RuntimeContentResolver`
-   Resolved Entry Point
-   Resolved Occasion
-   Resolved Prayer Sequence
-   Resolved Liturgical Item
-   Runtime discovery API
-   Runtime traversal API

## Completed --- Contextual Hymn Model

-   Canonical Qolo separated from contextual Qolo occurrence
-   `LiturgicalItemTarget.Qolo`
-   Contextual `effectiveMelodyId`
-   Ordered `verses`
-   `LiturgicalTextRef`
-   Contextual `petgomoId`
-   Legal repeated verse references
-   Runtime resolution of contextual hymn verses
-   Reference validation for verse Text and Petgomo references
-   Package specification synchronized with the implementation

## Completed --- End-to-End Sample Flow

The embedded sample package verifies:

``` text
Application Package
        ↓
Loading
        ↓
Validation
        ↓
Runtime Store
        ↓
Runtime Resolver
        ↓
Repository
        ↓
Content Service
        ↓
PlatformContext
        ↓
Reference Application
```

The Android Reference Application has been visually verified through:

``` text
Occasion
    ↓
Prayer
    ↓
Liturgical components
    ↓
Hymn
    ↓
Ordered verses
```

## Remaining Before Production Content

-   Define additional content relationships only when driven by real
    application requirements
-   Expand package/runtime support as production content exposes missing
    domain cases
-   Replace or complement sample package data with Build Tools-generated
    packages when Build Tools reaches integration stage
-   Add performance-oriented runtime mechanisms only when package size
    and measurements justify them

## Output

A validated package-to-runtime content architecture capable of
representing and displaying contextual liturgical hierarchy.

------------------------------------------------------------------------

# Phase 7 --- Build Tools and Author Database Integration

**Status:** Completed --- First Real End-to-End Content Slice Verified

## Completed

- controlled Author Database export;
- Build Tools source loading and Schema-v1 mapping;
- contextual Qolo verses and Petgomo mapping;
- physical package generation;
- nullable effective-Melody state;
- `melodyCandidateIds` preservation;
- Loader/Validator and Runtime integration;
- Repository/Service/PlatformContext integration;
- Android Reference Application verification.

Representative `OccN = 1`:

``` text
20 resolved
29 unresolved
 3 ambiguous
------------
52 total Qolo occurrences
```

All 52 remain in authored liturgical order.

## Success Criteria

Achieved: Author Database → Build Tools → Schema v1 → existing Core →
Reference Application, with no manual package rewriting or arbitrary
Melody selection.

------------------------------------------------------------------------

# Phase 8 --- Generalize Build Tools and Broaden Real-Content Coverage

**Status:** Next Major Engineering Stage

## Objectives

Turn the Occasion-1 proof into a reusable workflow for arbitrary selected
Occasions.

## Planned Work

- remove `OccN = 1` assumptions from generation;
- define explicit Occasion/build-configuration input;
- preserve stable IDs, ordering, and all Melody-resolution states;
- produce actionable diagnostics;
- run 3--5 deliberately different representative Occasions end-to-end;
- classify new cases at the Author Database, Build Tools, Schema, Core,
  or application boundary;
- extend Content Domain only when real cases require it.

## Success Criteria

The same generation workflow can build and validate multiple Occasion
packages without Occasion-specific mapper code or manual JSON editing.

------------------------------------------------------------------------

# Phase 9 --- Audio Integration

**Status:** In Progress --- Real-Content Android Playback Vertical Slice Completed and Verified

## Objective

Integrate audio as a reusable platform capability connected to canonical content rather than as an application-specific feature.

## Completed --- Author Database and Build Tools

- Created the Author Database physical media tables, indexes, and relationships.
- Established `RECORDING` and `PERFORMANCE` role semantics.
- Audited, dry-ran, migrated, and verified useful legacy audio links.
- Added official Media export support to `modSchemaExporter.bas`.
- Regenerated the version-controlled Author Database schema snapshot.
- Added Build Tools media source models, loader, mapper, canonical media models, and package media selection.
- Made `MelodyMedia` authoritative over legacy `Melody.Record` in media-aware builds.
- Added `recordingIds[]` to package melody data.
- Added `media-assets.json`.
- Added package-relative media paths.
- Added selective copying of physical media.
- Added a media-aware Occasion package build entry point while preserving legacy non-media compatibility.
- Freshly exported and rebuilt Occasion 2 through the complete media-aware pipeline.
- Verified 13 packaged MediaAssets and 13 physical media files with no broken references or missing files.

## Completed --- Core / Runtime / Android Playback

- Added Core `MediaAsset` ingestion through the Application Package loader.
- Added media package validation and canonical-ID validation.
- Added runtime lookup for MediaAssets and Melody recordings.
- Added reusable `AudioService`, `MediaResourceResolver`, and `AudioPlayerBackend` contracts.
- Added observable `PlaybackState` / `PlaybackStatus`.
- Added asynchronous `AudioPlayerEvent` handling so native readiness is not fabricated synchronously.
- Added `ComposeResourceMediaResourceResolver` using package-relative Compose resource URIs.
- Added Android Media3 / ExoPlayer backend isolated to `androidApp`.
- Exposed Melody recording lookup through `ContentService`.
- Wired `HYMN_DETAILS` to `effectiveMelody.id -> loadMelodyRecordings(...)`.
- Removed the temporary hard-coded MediaAsset playback proof after verification.
- Verified audible real-content playback on Android.
- Verified that the played recording matches the effective Melody represented in the Author Database.
- Verified `:shared:allTests`, `:shared:check`, and `:androidApp:assembleDebug`.

## Verified Runtime Playback Path

```text
contextual hymn
        â†“
effectiveMelody.id
        â†“
ContentService.loadMelodyRecordings(...)
        â†“
MediaAsset
        â†“
ComposeResourceMediaResourceResolver
        â†“
DefaultAudioService
        â†“
AndroidAudioPlayerBackend
        â†“
Media3 / ExoPlayer
        â†“
audible playback
```

## Next Work --- Playback Stabilization

- Stabilize application-facing Play / Pause / Stop behavior.
- Add useful continuous playback-position reporting.
- Define selection behavior when a Melody has more than one recording.
- Decide the final AudioService ownership / PlatformContext integration point.
- Strengthen Android lifecycle handling around the player owner.
- Add additional focused integration tests where practical.
- Preserve the current content-driven media-selection path; do not introduce direct file-ID selection in application code.

## Deferred Within Audio Integration

- Occurrence-level `PERFORMANCE` package/runtime integration.
- `MediaTimingSet`, `MediaSegment`, and `ExistsInTextMediaSegment`.
- Verse synchronization once authoritative timing data is populated.
- Author Database form/workflow modernization for future media editing.
- Equivalent media migration for notation images.
- iOS native playback backend until the planned cross-platform phase.
- Queue / Play All behavior until playback contracts are stabilized.

## Output

The verified Phase 9 path now extends from the Author Database through Build Tools, the Application Package, Core/runtime media resolution, and real Android playback.

Phase 9 remains active while reusable playback behavior, lifecycle ownership, multiple-recording selection, position reporting, and later cross-platform playback are stabilized.

------------------------------------------------------------------------
# Phase 10 --- Search Domain

**Status:** Planned

## Objectives

Implement content discovery across real package content.

## Planned Work

-   Text search
-   Syriac-aware search behavior
-   Indexed search
-   Relationship search
-   Search result navigation into runtime content

## Entry Condition

Search architecture should be designed against representative real
content volume rather than the small sample package.

## Output

A reusable search capability driven by measured content requirements.

------------------------------------------------------------------------

# Phase 11 --- User Domain

**Status:** Planned

## Objectives

Implement user-specific application capabilities while keeping them
separate from canonical content.

## Planned Work

-   Preferences
-   Language
-   Font scaling
-   Favorites
-   Notes

## Output

A user-data layer that can evolve independently from Application Package
content.

------------------------------------------------------------------------

# Phase 12 --- First Production Application

**Status:** Planned

## Objectives

Build the first production application using SyriacPlatform rather than
implementing its own independent content engine.

## Candidate Direction

A liturgical prayer/occasion application based on the content and
runtime capabilities validated in earlier phases.

The exact production target should be confirmed when the real content
slice and required platform domains are sufficiently mature.

## Success Criteria

The production application consumes platform services and generated
packages without duplicating Core content logic.

------------------------------------------------------------------------

# Phase 13 --- iOS and Cross-Platform Verification

**Status:** Planned / Deferred Until Platform Maturity

## Objectives

Verify that the shared platform architecture works across the second
primary mobile target.

## Planned Work

-   Configure and verify the iOS target
-   Resolve platform-specific integration requirements
-   Run shared tests against the supported target configuration
-   Verify package loading
-   Verify navigation integration
-   Verify content presentation
-   Verify audio integration when available

## Reason for Timing

Cross-platform verification is intentionally delayed until the shared
runtime and content architecture are stable enough that the work
validates a meaningful platform rather than an early prototype.

## Output

A verified shared SyriacPlatform foundation for Android and iOS.

------------------------------------------------------------------------

# Deferred / Requirement-Driven Infrastructure

The following capabilities are intentionally not assigned an early
implementation phase.

They should be introduced only when a concrete requirement justifies
them:

-   Command dispatcher
-   Event dispatcher
-   Advanced service lifecycle orchestration
-   Runtime SQLite materialization
-   Additional caching layers
-   Large-package optimization
-   Background update infrastructure
-   Additional platform services

This prevents speculative infrastructure from becoming a dependency
before its actual requirements are known.

------------------------------------------------------------------------

# Development Principle

The roadmap follows:

``` text
Foundation
    ↓
Kernel and startup
    ↓
Validated content package
    ↓
Runtime resolution
    ↓
Build Tools integration
    ↓
Real production content
    ↓
Requirement-driven domains
    ↓
Production applications
    ↓
Cross-platform expansion
```

New features are added only when the previous layer provides a real
requirement and a stable contract.

The platform does not infer editorial or liturgical relationships that
belong to the Author Database.

Build Tools prepares authoritative content.

The Application Package transports it.

The Core validates, resolves, and exposes it.

Applications consume it.

------------------------------------------------------------------------

# Immediate Next Milestone

``` text
selected OccN / build configuration
        ↓
controlled Author Database export
        ↓
generic Build Tools mapping
        ↓
Schema-v1 package
        ↓
existing Core
        ↓
Reference Application
```

Use several deliberately chosen Occasions to broaden real-content
coverage. Production UI styling is not the immediate milestone; the
Reference Application remains a visual smoke-test surface.

------------------------------------------------------------------------

End of Roadmap v1.3

------------------------------------------------------------------------

# Roadmap Update â€” 2026-08-20

This section supersedes earlier roadmap statements only where they
conflict with the verified implementation state below. All other roadmap
content remains in force.

## Current verified baseline

```text
2eac9db
```

The real-content pipeline is now verified for:

- parameterized Occasion package generation;
- synchronization to the reference application;
- complete long-text transport;
- resolved Qolo occurrences;
- unresolved Qolo occurrences originating from `QoloN = 0`;
- strict detection of missing canonical Text references;
- multiple real Occasions, including complex content extraction from
  Holy Week after Author Database cleanup.

## Completed milestone: generalized real-Occasion pipeline

The earlier single-Occasion vertical slice has become a reusable
development workflow.

This milestone is considered complete for the current phase.

It does not imply that every liturgical composition dimension is already
modeled.

## Next milestone: Day-aware Composition and Navigation

### Goal

Represent the day dimension required by multi-day Occasions without
creating a parallel import or package-loading path.

### Proven need

Occasion 41 contains prayer structures repeated across several days.

The existing pipeline retrieves the content correctly, but composition
currently groups occurrences sharing the same prayer identity without
preserving the required `DayN` separation.

### Required design work

The next implementation should determine:

1. the semantic role and identity rules for a day occurrence;
2. how source `DayN` enters Build Tools composition;
3. how day grouping is represented in Schema v1 or an explicitly
   versioned compatible extension;
4. how runtime resolution exposes day-aware structure;
5. how navigation traverses Occasion -> Day -> Prayer where applicable;
6. how ordinary single-day Occasions remain simple and compatible;
7. how ordering and repetition are preserved;
8. what validation rules are required for day references/grouping.

### Constraints

The implementation must not:

- introduce a second content-import pipeline for Holy Week;
- infer liturgical day relationships that the Author Database has not
  supplied;
- merge distinct day occurrences merely because they use the same
  canonical Prayer;
- move presentation-only decisions into canonical content entities;
- weaken existing canonical-reference validation.

### Acceptance criteria

The milestone is complete when:

- ordinary previously verified Occasions still build and run;
- unresolved Qolo behavior remains intact;
- a multi-day Occasion such as Occasion 41 preserves separate day
  groupings;
- prayers and liturgical items appear under the correct day;
- content remains complete and ordered;
- package validation and runtime tests cover the new day-aware path;
- the reference application can navigate the resulting structure without
  a special-case Holy Week loader.

## Subsequent work

After day-aware composition is stable, continue the existing roadmap for
broader application behavior and UI development.

The reference UI should remain primarily a verification surface until
the underlying content/composition contracts are stable.


------------------------------------------------------------------------

# Roadmap Update â€” 2026-08-21

<!-- AUDIO-INTEGRATION-ROADMAP-2026-08-21 -->

This update supersedes the 2026-08-20 roadmap update only where the
immediate milestone order has changed.

## Architecture review baseline

``` text
eabb3c9
```

## Immediate milestone: Audio Integration

Audio Integration is now the active next platform stage.

The real-content pipeline has established the canonical and contextual
identities required for media relationships.

The Audio Integration architecture shall be designed and implemented as
a reusable platform capability rather than an application-specific
player.

### Architecture scope

The stage includes:

- reusable MediaAsset identity;
- many-to-many Melody-to-media relationships;
- contextual LiturgicalItem-to-media relationships;
- relationship roles and authored ordering;
- authoring source-relative media paths;
- Build Tools media discovery and physical metadata derivation;
- reusable MediaTimingSet and MediaSegment structures;
- contextual Text-occurrence-to-segment mapping;
- Application Package media representation;
- media reference and timing validation;
- runtime media resolution;
- AudioService;
- playback state;
- play/pause/resume/seek/stop behavior;
- interval playback for contextual text occurrences;
- support for future playback-position-to-text synchronization;
- local resource resolution;
- architecture compatible with future remote/cloud and hybrid media
  resolution.

### Architectural constraints

Audio Integration must not:

- embed Author Database logic in runtime applications;
- make application UI construct media filesystem paths;
- use Melody IDs as implicit media filenames;
- duplicate a media resource merely because several Melodies or
  liturgical occurrences use it;
- place contextual timing data inside MediaAsset;
- couple canonical media identity to one cloud provider;
- change MediaAsset identity merely because the same logical resource is
  re-encoded or physically corrected;
- bypass the existing Application Package validation/runtime path;
- introduce Day-specific composition assumptions.

### Implementation order

The intended implementation order is:

``` text
formal media architecture
        â†“
Author Database physical media schema
        â†“
legacy RofMP3 migration design
        â†“
controlled media export
        â†“
Build Tools media mapping
        â†“
Application Package media contract
        â†“
package validation
        â†“
runtime media resolution
        â†“
AudioService
        â†“
platform playback backend
        â†“
Reference Application verification
```

### Acceptance direction

The Audio Integration milestone is not complete merely when an audio file
plays.

Completion requires demonstrating that:

- media identity is reusable;
- one recording can serve multiple Melodies;
- one recording and timing set can serve multiple contextual liturgical
  occurrences;
- contextual text selection can start playback at the correct segment;
- playback can stop at the authoritative segment end;
- applications do not need Author Database or physical-path knowledge;
- media passes through the same package/runtime architectural discipline
  as other platform content.

## Deferred milestone: Contextual Organization

The previously planned Day-aware Composition and Navigation work remains
required but is deferred.

The verified `DayN` findings from multi-day Occasion testing remain
authoritative.

They will be addressed later as part of a broader contextual-organization
design rather than as the immediate next implementation stage.

The future design must still preserve:

- distinct day occurrences;
- authored ordering;
- canonical-versus-contextual separation;
- one Author Database export path;
- one Application Package path;
- explicit validation;
- no Holy-Week-specific loader.

Deferral does not mean that `DayN` is semantically unimportant.

It means only that the broader contextual organization model will be
designed in a later dedicated stage.
------------------------------------------------------------------------

<!-- PHASE-9-RUNTIME-AUDIO-UPDATE-2026-08-26 -->

# Roadmap Update --- 2026-08-26

## Current verified baseline

```text
4e0e599
```

Phase 9 has reached a new verified milestone:

> Real-content Melody recording playback through the existing package/runtime architecture on Android.

This milestone does not create a parallel media path.

The application uses the same canonical content chain already established by the platform:

```text
Author Database relationship
    -> package recordingIds
    -> Core MediaAsset
    -> runtime Melody lookup
    -> AudioService
    -> platform backend
```

## Immediate next milestone

The immediate Phase 9 objective is now playback stabilization rather than first playback.

Priority order:

```text
1. stable Play / Pause / Stop behavior
2. continuous position reporting
3. multiple-recording selection policy
4. final AudioService lifecycle / ownership integration
5. focused integration verification
6. later iOS backend
7. later queue / Play All
8. later PERFORMANCE and timing/segment integration
```

The Reference Application should continue to act as a real-content verification surface while these contracts stabilize.

Production styling remains secondary to correct reusable platform behavior.

------------------------------------------------------------------------

<!-- PHASE-9-AUDIO-STABILIZATION-ROADMAP-2026-08-27 -->

# Roadmap Update --- 2026-08-27

## Verified baseline

```text
eda3274
```

The Phase 9 stabilization priorities documented on 2026-08-26 have advanced substantially.

The following items are now complete and verified:

```text
1. stable Play / Pause / Stop behavior       COMPLETE
2. continuous position reporting             COMPLETE
3. seek interaction                          COMPLETE
4. multiple-recording selection policy       COMPLETE
5. performer metadata transport/display      COMPLETE
```

Real-content verification used Occasion 107, Melody 1067, with two distinct recordings and two performer names.

## Immediate next milestone

The next Phase 9 milestone is now:

> Final AudioService lifecycle / ownership integration.

The current Android Activity-owned wiring is an explicit intermediate boundary and should be reviewed without weakening the platform-neutral `AudioService` / `AudioPlayerBackend` separation.

The intended near-term order is:

```text
1. finalize AudioService lifecycle / ownership
2. strengthen focused lifecycle/integration verification
3. later add iOS playback backend
4. later add queue / Play All behavior
5. later add occurrence-level PERFORMANCE media
6. later integrate MediaTimingSet / MediaSegment
7. later add authoritative verse synchronization
```

The verified performer-based multiple-recording selection should remain intact while lifecycle ownership is changed.

Production UI styling is still not the immediate milestone.

Day-aware contextual organization remains deferred as previously documented and is not superseded by this update.

<!-- PHASE-9-LIFECYCLE-COMPLETE-ROADMAP-2026-09-01 -->

------------------------------------------------------------------------

# Roadmap Update --- 2026-09-01

## Verified baseline

```text
b56fdeacce12c98068e623610e55c3cf9a66c40e
```

Phase 9 playback stabilization and Android lifecycle ownership have now
reached a verified reusable-platform checkpoint.

The previously documented immediate priorities are now:

```text
1. stable Play / Pause / Stop behavior       COMPLETE
2. continuous position reporting             COMPLETE
3. seek interaction                          COMPLETE
4. multiple-recording selection policy       COMPLETE
5. performer metadata transport/display      COMPLETE
6. AudioService lifecycle / ownership         COMPLETE
7. focused lifecycle/integration verification COMPLETE
```

Lifecycle ownership is no longer Activity-specific.

The application host creates only the platform-specific playback backend.
The platform service graph owns `DefaultAudioService`, initialization,
shutdown, and backend release through `PlatformContext` /
`PlatformKernel`.

The Author Database source and version-controlled schema snapshot are
also synchronized with the optional `MediaAsset.Performer` metadata used
by the verified multiple-recording UI.

## Phase 9 current status

**Status:** Reusable Android audio foundation completed and verified for
the current scope.

The verified scope includes:

```text
Author Database media relationship
    -> controlled media export
    -> Build Tools
    -> recordingIds + performer metadata
    -> Application Package
    -> Core/runtime media lookup
    -> ContentService
    -> explicit recording selection
    -> AudioService
    -> Android Media3 / ExoPlayer
    -> platform-owned shutdown
```

This does not mean every future audio feature is complete.

The following remain deferred or requirement-driven:

- iOS native playback backend;
- queue / Play All;
- occurrence-level `PERFORMANCE` media;
- `MediaTimingSet` / `MediaSegment`;
- authoritative verse synchronization;
- broader Author Database media-editing workflow;
- equivalent notation-image migration.

Day-aware contextual organization remains deferred and is not changed by
this checkpoint.

The separate case in which one Qinto exposes multiple Melody choices is
also not part of the completed multiple-recording feature and must not be
conflated with multiple recordings of one Melody.

## Immediate next milestone

The previous immediate milestone,
`Final AudioService lifecycle / ownership integration`, is complete.

The next implementation milestone should now be selected explicitly from
the remaining roadmap requirements rather than inferred automatically.

The selection should preserve these constraints:

```text
no parallel content-loading path
no application-specific media identity
no premature iOS work unless selected deliberately
no timing/segment implementation before authoritative data requires it
no Day-aware redesign unless that deferred milestone is explicitly resumed
```

Until that selection is made, the verified baseline for new work is
`b56fdea`.

------------------------------------------------------------------------

<!-- ROADMAP-MULTIPLE-MELODY-PLAY-ALL-2026-09-02 -->

------------------------------------------------------------------------

# Phase 9 Roadmap Update --- 2026-09-02

**Verified implementation baseline:** `03014abccd705d38d646637d20523d03797e5be3`

The following Phase 9 items are now completed and verified:

- stable Play / Pause / Stop semantics;
- continuous Android playback-position reporting;
- seek behavior;
- performer metadata transport;
- multiple recordings per Melody;
- explicit recording selection;
- platform-owned AudioService lifecycle and backend release;
- Author Database performer/schema synchronization;
- Qinto-scoped Occasion Melody export;
- preservation of multiple Melody candidates for a contextual Qolo;
- explicit application selection when multiple Melody candidates are
  valid;
- Android manual verification of the real Occasion 64 / Qolo 224 /
  Qinto 2 case.

The active next milestone is:

```text
Playback Queue / Play All
```

The first implementation goal is a reusable ordered playback queue that
can advance to the next playable item after the current item reaches
`Ended`, while preserving the existing single-recording playback path.

The queue must remain content-driven. It must not hard-code MediaAsset
identities or bypass Melody and recording resolution.

The following remain deferred:

- Day-aware Composition and Navigation;
- occurrence-level PERFORMANCE media;
- MediaTimingSet / MediaSegment integration;
- verse synchronization;
- iOS native playback;
- production UI styling;
- unrelated search/user-domain expansion until deliberately selected.

------------------------------------------------------------------------

------------------------------------------------------------------------

## Phase 9 Checkpoint — Prayer Play All

**Status:** Completed for current Android runtime scope
**Verified implementation:** `4fc1e44`
**Source cleanup:** `fb78b17`

The previously deferred queue / Play All work is now implemented after stabilization of the underlying playback contracts.

Completed:

- prayer-scoped queue construction from ordered `RuntimePrayerSequence` items;
- sequential playback through `PlaybackQueueController`;
- all author-valid Melody candidates are played in order when an occurrence has no single effective Melody;
- exactly one recording is selected per Melody;
- user-preferred recording is honored when available, otherwise the first recording is used;
- Melodies without recordings are skipped;
- Play All / Pause All / Resume All / Stop All are integrated into Prayer Details;
- individual hymn navigation and Prayer exit stop the active queue;
- focused queue-builder and queue-controller tests pass;
- Android build and manual runtime playback are verified.

The queue layer remains above the content-agnostic `AudioService`; Prayer/Qolo/Melody resolution is not moved into the audio service.

Remaining deferred audio work includes occurrence-level `PERFORMANCE` integration, media timing/segments and verse synchronization, notation-image media migration, and the iOS native playback backend at the planned cross-platform stage.

The reusable Android audio foundation, lifecycle ownership, multiple-recording selection, multiple-Melody handling, playback controls/position, and Prayer Play All queue are now verified.

------------------------------------------------------------------------

# Roadmap Update --- 2026-09-02

This update records implementation completed after the 2026-09-01
documentation baseline.

## Phase 8 Status Correction

**Status:** Core Generalization and Development Package Workflow Completed;
broader representative-content coverage remains ongoing.

The earlier Phase 8 plan described explicit Occasion/build configuration
and reusable package generation as future work. Those foundations are now
implemented.

Completed capabilities include:

- parameterized Occasion package generation;
- reusable Build Tools generation without restoring Occasion-specific
  package data to source resources;
- local development Occasion selection;
- media-library configuration;
- generated package staging for the Android Reference Application;
- preservation of a software-only shared test path;
- removal of tracked generated Application Package files from shared source
  resources;
- Android Studio development runs using generated content selected at build
  time.

The current development path is:

``` text
selected Occasion
        ↓
local development configuration
        ↓
Author Database export
        ↓
Build Tools
        ↓
generated Schema-v1 package
        ↓
build-time Compose resource staging
        ↓
existing Core/runtime
        ↓
Reference Application
```

## Generated Content Separation

Generated Application Package data is now treated as generated build data,
not source-code resources.

The repository keeps:

``` text
software
contracts
tests
documentation
stable UI resources
```

while generated package content and package media remain outside tracked
source resources.

This removes the previous development synchronization model in which a
generated package could be copied into:

``` text
platform/shared/src/commonMain/composeResources/files/
```

The Reference Application instead consumes the generated package through a
build-only staging directory.

## Development Configuration

A local ignored configuration file selects the development Occasion and
media-library root.

A tracked example configuration documents the expected fields.

This is intentionally a build-time mechanism. A small development chooser
may be added later if manual editing becomes inconvenient, but it should
write development configuration rather than turn package selection into
runtime application state.

## Verified 2026-09-02

The new workflow has been verified with Occasion 64 through:

``` text
software-only shared tests
        ↓
Android Reference App build
        ↓
generated-content staging
        ↓
Android Studio emulator smoke test
```

The Reference Application continued to operate with its previously verified
content and behavior.

## Documentation / Contract Boundary

No Schema-v1 Application Package format change was required.

The completed work changes:

- where generated content lives;
- how development content is selected;
- how generated content is supplied to Compose Resources during a Reference
  Application build.

It does not change the physical package contract.

## Near-Term Engineering Priority

With the generated-content development path established, the next major
workflow concern can return to authoritative content production and
maintenance.

The Author Database authoring workflow should be modernized so table
relationships and media records can be safely created, edited, and removed
through controlled forms/workflows rather than depending on manual physical
data management.

Media authoring work should distinguish:

``` text
relationship removal
database MediaAsset deletion
physical media-file deletion
physical media-file replacement
```

because these operations have different integrity consequences.

Search Domain work remains planned and should continue to be driven by
representative real-content requirements rather than by the old embedded
sample-package workflow.



------------------------------------------------------------------------

<!-- PHASE-9-PERFORMANCE-TIMING-AUTHORING-ROADMAP-2026-09-28 -->

# Roadmap Update --- 2026-09-28

## Author Database media-authoring milestone completed

The near-term Author Database workflow priority recorded on 2026-09-02
has now been completed for the current PERFORMANCE-recording and timing
scope.

The following authoring capabilities are implemented and manually
verified:

- controlled creation and reuse of central `MediaAsset` records;
- contextual `ExistsInMedia` relationships with
  `Role = PERFORMANCE`;
- required PERFORMANCE publication state using `PUBLISHED` /
  `ARCHIVE`;
- media duplicate protection through required unique
  `MediaAsset.ContentHash`;
- recording replacement while preserving the logical MediaAsset and
  correct media-library folder;
- recording relationship deletion with shared-resource checks;
- physical media deletion only when the MediaAsset is no longer used;
- ordering and movement of contextual recording relationships;
- linking an existing recording to another valid liturgical occurrence;
- manual creation and editing of reusable `MediaTimingSet` /
  `MediaSegment` timing;
- contextual `ExistsInText` to MediaSegment mapping;
- shared timing-set reuse;
- automatic invalidation of affected timing when contextual text
  structure is added or deleted;
- preservation of recordings and physical media during timing
  invalidation;
- cleanup of timing data when its final applicable recording use is
  removed;
- text-level timed preview from the Author Database;
- explicit selection among multiple PERFORMANCE recordings during
  authoring preview.

The authoritative schema snapshot for this checkpoint is:

``` text
d4cd41b  Update Author Database schema snapshot
```

The source authoring milestone is therefore no longer an open prerequisite
for deciding how PERFORMANCE/timing enters the platform.

## Phase 9 status after Author Database timing work

The already verified runtime audio foundation remains unchanged:

``` text
Application Package MediaAsset
        ↓
Core/runtime media resolution
        ↓
content-driven recording selection
        ↓
AudioService
        ↓
platform playback backend
        ↓
Android Media3 / ExoPlayer
```

Completed runtime capabilities continue to include:

- canonical MediaAsset ingestion and validation;
- Melody recording resolution;
- multiple Melody candidates and explicit Melody selection;
- multiple recordings and explicit recording selection;
- platform-owned AudioService lifecycle;
- Play / Pause / Stop / Seek;
- continuous playback position;
- Prayer Play All queue and orchestration.

The newly completed Author Database work does not replace any of these
layers.

## Completed source side / remaining platform side

The PERFORMANCE/timing feature now has a clear implementation boundary.

### Completed and verified in the Author Database

``` text
ExistsInMedia PERFORMANCE authoring
MediaTimingSet authoring
MediaSegment authoring
ExistsInTextMediaSegment mapping
shared timing semantics
timing invalidation
recording/timing cleanup
text-level timed authoring preview
```

### Not yet implemented through package/runtime

``` text
PERFORMANCE projection from Author Database export into canonical package data
MediaTimingSet package representation
MediaSegment package representation
TextOccurrence-to-segment package representation
package validation for PERFORMANCE/timing relationships
Core/runtime ingestion of occurrence recordings
runtime resolution of PERFORMANCE recording by LiturgicalItem
runtime resolution of a TextOccurrence segment
interval playback through the existing AudioService/backend architecture
optional verse synchronization behavior
```

This distinction is intentional. Author Database completion must not be
mistaken for runtime completion.

## Next selected Phase 9 milestone

The next platform milestone is:

> **PERFORMANCE Media and Timing Package/Runtime Integration**

The implementation should proceed incrementally through the existing
architecture rather than jump directly to UI synchronization.

Recommended order:

``` text
1. Review controlled media export for current PERFORMANCE/timing fields
2. Define/extend canonical Build Tools source models
3. Define Schema-v1 package representation for occurrence recordings and timing
4. Add deterministic package mapping/selection
5. Add package validation and reference validation
6. Add Core DTO/domain ingestion
7. Add runtime indexes/resolution APIs
8. Resolve LiturgicalItem -> PERFORMANCE recording
9. Resolve TextOccurrence -> MediaSegment
10. Add interval playback through the existing AudioService boundary
11. Verify with real Author Database content
12. Only then add verse-level UI playback/synchronization behavior
```

Each step should be covered by focused tests before advancing to the
next layer.

## Architectural constraints for the next milestone

PERFORMANCE/timing integration must preserve the established decisions:

- do not create a second media-loading path;
- do not create a second native audio backend;
- do not make the UI traverse Author Database relationships;
- do not identify timed text by reusable `TextID`;
- preserve contextual TextOccurrence identity;
- preserve reusable MediaAsset identity;
- preserve shared timing-set semantics where the source legitimately
  shares one segmentation;
- convert the Author Database timing representation explicitly rather
  than assuming its `StartMs` / `EndMs` Long values are already
  canonical elapsed milliseconds;
- keep MCI and the Access CBR preview convention outside the runtime
  architecture;
- keep `AudioService` content-agnostic;
- keep Prayer Play All behavior intact unless an explicit later
  requirement extends its queue semantics.

## Acceptance criteria for PERFORMANCE/timing integration

The milestone is complete only when a real generated package can prove
the full path:

``` text
Author Database PERFORMANCE relationship
        ↓
controlled export
        ↓
Build Tools canonical mapping
        ↓
Application Package
        ↓
Core/runtime validation and resolution
        ↓
LiturgicalItem recording selection
        ↓
TextOccurrence segment resolution
        ↓
existing AudioService/backend
        ↓
play from authoritative segment start
        ↓
stop at authoritative segment end
```

Verification must include at least:

- a PERFORMANCE recording attached to a real LiturgicalItem;
- valid package references for its MediaAsset and timing data;
- more than one text segment;
- correct contextual TextOccurrence mapping;
- correct conversion to elapsed runtime time;
- segment start and end playback behavior;
- no regression in existing Melody recording playback;
- no regression in Prayer Play All;
- shared timing behavior where representative source data uses it.

## Work that remains deferred

The following remain outside this immediate milestone unless a concrete
requirement changes priority:

- automatic visual verse highlighting beyond the first verified
  segment-playback path;
- iOS native audio backend and cross-platform playback verification;
- notation-image media migration;
- Search Domain implementation;
- User Domain implementation;
- production UI styling;
- broader cloud/remote media distribution;
- Day-aware Composition unless selected again by representative
  application requirements.

## Restart point

After documentation synchronization, development should resume at the
first step of **PERFORMANCE Media and Timing Package/Runtime
Integration**:

> Review the current controlled media export and existing Schema-v1 media
> contract, then design the smallest compatible package extension for
> `ExistsInMedia` PERFORMANCE relationships and reusable timing.

The existing Phase 9 audio architecture is the baseline. It should be
extended, not replaced.


------------------------------------------------------------------------

# Phase 9 Roadmap Update --- 2026-10-08

<!-- ROADMAP-PERFORMANCE-TIMING-RUNTIME-2026-10-08 -->

**Status:** PERFORMANCE Media and Timing Package/Runtime Integration completed and verified for the current Android reference-app scope.

This update supersedes earlier Phase 9 entries that list occurrence-level
PERFORMANCE package/runtime integration, MediaTimingSet/MediaSegment
consumption, or verse timing playback as deferred work.

## Completed and verified

- `ExistsInMedia.publicationStatus` is included in the controlled media
  export and PUBLISHED/ARCHIVE behavior is preserved into package
  selection.
- PERFORMANCE media is mapped from the Author Database through Build Tools
  into Schema-v1 package content.
- `MediaTimingSet`, ordered `MediaSegment`, and
  text-occurrence/segment links are transported into the package.
- Package validation checks PERFORMANCE, media asset, timing set, segment,
  and contextual text-occurrence references.
- Runtime indexes/resolvers preserve PERFORMANCE and contextual
  `TextOccurrenceId` identity.
- ContentRepository and ContentService expose resolved PERFORMANCE media
  and timing required by application playback.
- `AudioService.playInterval(mediaAsset, startMs, endMs)` provides
  reusable interval playback without making AudioService content-aware.
- `PerformanceTextOccurrencePlaybackController` implements the current
  0/1/>1 playable-interval contract.
- Hymn details can select contextual PERFORMANCE media and play individual
  verse/text-occurrence intervals on Android.
- Author Database display-shaped `MMSSmmm` timing values are converted
  to canonical elapsed milliseconds at the Build Tools mapping boundary.
- Real Occasion 379 was verified in the Android emulator with correct
  timed verse playback, including intervals beyond one minute.
- Root `preview.ps1` provides the normal Occasion-preview workflow.
- Occasion switching now performs targeted `:shared:clean` and
  `:androidApp:clean` before preview generation to prevent stale
  Compose/Android package resources.
- The regression transition `379 -> 64` was manually verified after the
  cleanup change.

## Preserved architectural contracts

``` text
MelodyMedia Role=RECORDING
    !=
ExistsInMedia Role=PERFORMANCE
```

PERFORMANCE identity is `PerformanceMediaId`, not MediaAssetId and not
the selected Melody recording identity.

Timing identity is contextual `TextOccurrenceId`, not reusable TextID.

The Author Database timing representation is not a runtime concern:

``` text
Author DB MMSSmmm
    -> Build Tools conversion
    -> canonical elapsed milliseconds
    -> package/runtime/audio
```

Do not impose a new equality constraint between
`PerformanceMedia.mediaAssetId` and `MediaTimingSet.mediaAssetId`
without an explicit semantic decision.

## Current development workflow

``` text
EditPra / BtnExport
    -> controlled Occasion + media export
    -> .\preview.ps1 <OccN>
    -> Android Studio Run
```

The targeted cleanup inside `preview.ps1` is currently part of the
verified workflow, not an optional troubleshooting step.

## Next Phase 9 direction

The PERFORMANCE/timing foundation should not be rebuilt.

The next work should build on the verified contracts and focus on
application/UI integration, additional representative real-content
coverage, and the next deliberately selected product capability.

Older Phase 9 sections remain historical implementation checkpoints where
useful, but this 2026-10-08 update is authoritative when their
"deferred" or "next" statements conflict with the completed state above.


------------------------------------------------------------------------

# Notes Integration Roadmap Update --- 2026-10-14

<!-- ROADMAP-NOTES-2026-10-14 -->

**Status:** Initial Occasion Notes package/runtime foundation implemented and real-package output verified; Android Notes UI and the remaining contextual Notes scopes are pending.

This update supplements the 2026-10-08 Phase 9 PERFORMANCE/timing completion checkpoint. It does not reopen or supersede the verified PERFORMANCE, verse interval playback, or preview-resource cleanup work. Earlier roadmap passages that describe PERFORMANCE runtime integration as future work are historical.

## Completed and verified

- Author Database Notes source uses `NoteN`, `Note`, and `publicationStatus`; controlled Occasion export selects published referenced Notes into `Notes.csv`.
- Build Tools source loading/mapping and Schema-v1 output support optional `content/notes.json` and Occasion `noteId`.
- Package/runtime support for Occasion Notes is implemented and covered by Kotlin automated tests. Initial Notes implementation checkpoint: `97fac38`; `:buildtools:test` and `:shared:allTests` passed for that work.
- The Access exporter was synchronized to the repository, including `ExportNotes` and `ExportOccasionForPlatform`, in commit `92d0fe7`.
- A real media-aware package for Occasion 378 built successfully with 1 prayer, 2 liturgical items, and 2 packaged media assets.
- Inspection of the generated package confirmed `occasions.json` references Note 347 and `notes.json` contains its complete Arabic text.
- The documentation restart checkpoint was updated in `docs/CurrentState.md` (commit `16eac95`).

**Verification boundary:** The real-package test proves the Access -> CSV -> Build Tools -> Schema-v1 Occasion Note path. It does not prove that the note is currently rendered in the Android Reference Application.

## Contextual Notes scopes

1. **Occasion:** `Occasion.NoteN` -> `Occasion.noteId`; initial package/runtime implementation complete.
2. **Prayer:** `ExistsIn` rows with `ItemType = "PRAYER_NOTE"`, related through `PrayerN` and `OccaExis`; multiple notes per prayer are permitted. Package/runtime/UI projection pending.
3. **Liturgical-item occurrence:** `ExistsIn.NoteN` on ordinary contextual occurrences; must remain attached to the occurrence, not the reusable canonical text or Qolo. Package/runtime/UI projection pending.

The Occasion 378 authoring fixture includes Note 347 (Occasion), Note 346 (Prayer), and Note 349 (liturgical occurrence). Only Note 347 is currently expected in the generated package.

## Next implementation order

1. Inspect the existing Android Reference Application `OCCASION_DETAILS` screen and current runtime/ContentService Notes access.
2. Add a minimal, optional display for the Occasion Note using existing navigation and service boundaries; test in the Android emulator with Occasion 378. Keep visual styling provisional.
3. Extend Build Tools, package DTOs, validation, runtime, and application consumption to support **multiple Prayer Notes** without turning `PRAYER_NOTE` source records into liturgical items.
4. Extend the same layers for **liturgical-item occurrence Notes**, preserving contextual occurrence identity and authored ordering.
5. Run focused automated tests and representative real-content package/emulator checks for each incremental step. Update the relevant package specification and implementation documents as contracts change.

## Development and verification discipline

For package-only tests, direct `:buildtools:buildOccasionPreview -PoccasionId=378` is suitable. For switching content in the Android reference app, retain the root `preview.ps1 <OccN>` workflow and its `:shared:clean` / `:androidApp:clean` steps, which prevent stale optional resources.

Prefer small, reviewed GitHub changes followed by local synchronization and test execution. A remote commit alone does not count as local build or emulator verification.

See `docs/CurrentState.md`, checkpoint `2026-10-14`, for exact implemented state and restart instructions.


------------------------------------------------------------------------

# Notes Integration Roadmap Completion --- 2026-10-14

<!-- ROADMAP-NOTES-THREE-SCOPES-VERIFIED-2026-10-14 -->

**Status:** Three contextual editorial Notes scopes implemented and verified end-to-end with real Occasion 378 and Android emulator. This section supersedes the earlier 2026-10-14 Notes roadmap update wherever it describes Prayer Notes, occurrence Notes, or their Android UI consumption as pending. PERFORMANCE/timing Phase 9 completion remains unchanged.

## Completed and verified

- Occasion Notes: `Occasion.NoteN` -> `Occasion.noteId` -> package/runtime -> Occasion Details.
- Prayer Notes: `ExistsIn.ItemType = "PRAYER_NOTE"`, linked by `PrayerN` and `OccaExis` -> ordered `PrayerSequence.noteIds[]` -> package/runtime -> selected Prayer Details. Multiple Prayer Notes are supported; pseudo-records are not emitted as liturgical items.
- Liturgical-occurrence Notes: ordinary `ExistsIn.NoteN` -> `LiturgicalItem.noteId` -> package/runtime -> corresponding Hymn Details, preserving contextual occurrence identity.
- Published-only package note selection; optional references and compatibility defaults for existing packages; `ContentService.loadNote()` used by the UI.
- Occasion 378 package inspection: Note 347 (Occasion), Note 346 (Prayer 13), Note 349 (occurrence 4132); occurrence 4133 has no note.
- User-reported successful `:shared:allTests :buildtools:test` and Android emulator verification of all three note placements.
- Latest verified Notes UI change: `9f887b2`.

## Next focused tasks

1. Add focused automated tests for publication filtering, multiple ordered Prayer Notes, and distinct liturgical-occurrence Notes; preserve existing audio/timing behavior.
2. Synchronize Schema-v1 package specification documentation with the optional Notes fields and publication semantics.
3. Defer UI styling: move occurrence Notes immediately before verse/text content rather than displaying them at the top of Hymn Details.
4. Choose the next feature based on representative real content and the existing roadmap, rather than speculative infrastructure.

Editorial Notes imported from the Author Database are distinct from Phase 11 personal/user Notes.

For the detailed restart point and verified JSON identities, see `docs/CurrentState.md`, checkpoint `NOTES-THREE-SCOPES-VERIFIED-2026-10-14`.


------------------------------------------------------------------------

# Editorial Notes focused regression closure — 2026-10-14

<!-- ROADMAP-NOTES-FOCUSED-TESTS-2026-10-14 -->

Four focused tests passed individually on the user's Windows checkout: PUBLISHED/ARCHIVE and referenced-note selection (b5324b6), a single Prayer Note with null ExistsIn.Sort (c629906), independent Notes for repeated Qolo occurrences (9e6dcaa), and absent optional Notes (75fd9e1).

Current Access VBA allows only one Prayer Note per prayer per Occasion and disables its ExistsIn.Sort field. Platform PrayerSequence.noteIds remains multi-value capable for future use, but the authoritative order for multiple Prayer Notes has not been decided. Existing Sort-then-ExistsIn.ID code is a fallback, not an agreed authoring contract. This supersedes earlier statements suggesting that Access currently permits multiple Prayer Notes or that their order is settled.

Next: run the complete buildtools:test suite; synchronize ApplicationPackageSpecification.md with the optional editorial Notes fields and published-only selection; review roadmap remaining priorities and select one small functional milestone. Keep cosmetic UI placement deferred, Phase 11 personal Notes separate, and verified PERFORMANCE/timing contracts intact.


------------------------------------------------------------------------

# 2026-10-15 Checkpoint — Non-melodic liturgical text Runtime (handoff)

<!-- NON-MELODIC-TEXT-RUNTIME-2026-10-15 -->

**Latest user-verified state:** On Windows checkout `D:\SyriacPlatform`, after `git pull --ff-only origin main` through commit **c6326cb**, the user ran:

```powershell
.\platform\gradlew.bat -p .\platform :shared:testAndroidHostTest
```

and reported **BUILD SUCCESSFUL** (15 seconds, 34 actionable tasks). Earlier RED run had **243 tests, 1 failure** specifically in `PrayerSequenceAndLiturgicalItemTest.nonMelodicTextWithContextualOccurrencesIsAccepted`; after implementation the suite succeeded. Do **not** claim an Android emulator test of non-melodic text, a fresh `:buildtools:test` after these runtime commits, or end-to-end real non-melodic content verification: none has yet been reported.

## Authoring contract and rationale

Non-melodic liturgical texts (prayers/readings/sedros) already exist in Author DB `Texts`, related by `ExistsIn -> ExistsInText -> Texts`. `ExistsIn.QoloN = NULL` identifies **non-melodic text**; `QoloN = 0` identifies unresolved Qolo; `QoloN > 0` identifies a Qolo. `ExistsIn.ItemType = "PRAYER_NOTE"` is a pseudo-record for prayer editorial notes, not a liturgical item. Preserve each `ExistsIn.ID` as liturgical-item identity, all ordered `ExistsInText` occurrence IDs and `TextId` references, optional per-verse Petgomo, repeated canonical TextIds, and `ExistsIn.NoteN` as `LiturgicalItem.noteId`. Never collapse verses to a single text or deduplicate repeated TextIds.

## Implemented commits and JSON/domain contract

- Build Tools mapper regression and `SchemaV1TextLiturgicalItem(id, verses, noteId)`: commits `7aeac92`, `e0c0bda`, `e2c0d5d`. Package writer support: `1ead935`, import fix `6c8221b`. User previously reported successful full `:buildtools:test` after the writer fix.
- New Schema-v1 `liturgical-items.json` representation: `{"id":4132,"type":"text","targetId":0,"effectiveMelodyId":null,"melodyCandidateIds":[],"petgomoId":null,"verses":[{"id":9001,"textId":1001,"petgomoId":null},...],"noteId":349}`. `targetId=0` is a compatibility placeholder, **not** a canonical TextId.
- Existing legacy `type="text"` with positive `targetId` and no verses remains `LiturgicalItemTarget.Text(textId,petgomoId)`; this backward compatibility must remain intact.
- New multi-occurrence text maps to **`LiturgicalItemTarget.NonMelodicText(verses: List<LiturgicalTextRef>)`**, separate from legacy `Text`; the mapper requires `targetId=0` and no top-level petgomo for nonempty verses. New regression test initially RED `94bdcc2`, model `3251d51`, mapper `8247e3c`, strengthened test `78a2f52`. Test checks item ID, note ID, occurrence order [9001,9002,9003] and TextIds [1001,1002,1001].
- Runtime and validation additions through `f320c4d`: `RuntimeContentIndex` indexes new text occurrences; `TextOccurrenceIdUniquenessRule` and `TextOccurrenceMediaSegmentReferenceRule` include them; `LiturgicalItemTextReferenceRule` and `LiturgicalItemPetgomoReferenceRule` validate their contextual references; `ResolvedLiturgicalItemTarget.NonMelodicText(verses: List<ResolvedTextOccurrence>)` and `RuntimeContentResolver` resolve texts and per-occurrence Petgomo in order. The Android reference UI `App.kt` required a new exhaustive `when` branch, added in commit `c6326cb` (user pulled and tested successfully).

## Restart instructions / immediate next work

1. Inspect `docs/CurrentState.md` latest checkpoint and `docs/Roadmap v1.4.md`, then current code and tests. Do not redo completed editorial Notes, media/timing or non-melodic package/runtime foundations.
2. Add **focused runtime resolver test(s)** asserting ordered resolved occurrences, duplicate TextId preservation, optional contextual Petgomo, note retention and missing-reference behavior. Add focused validation tests for non-melodic missing Text/Petgomo and duplicate occurrence IDs, ideally extending existing suites rather than adding broad infrastructure.
3. Verify full `:shared:testAndroidHostTest` and `:buildtools:test` after new tests/changes. Consider a representative real non-melodic Occasion package and Android emulator only when suitable authoring data exists; no such verification yet.
4. Inspect and update `docs/ApplicationPackageSpecification.md` (or actual Schema-v1 specification path) for the new `type="text", targetId=0, verses[]` semantics and legacy compatibility. Check the `App.kt` display branch behavior before declaring UI ready.
5. Next larger goal: shared Syriac texts, translations and language choice across Occasion, Shhima and Full Library. **Translations are not yet modeled or populated in Access/platform**; design them after closing the current text-runtime regression/validation checks. Keep UI language separate from content/translation language.
6. Workflow: assistant makes small, reviewable edits directly in private GitHub repo `Polus-GAJO/SyriacPlatform` branch `main`; user pulls to `D:\SyriacPlatform` and executes local Gradle tests. Ask only for needed tests/results; do not imply remote commits are locally tested.

**Latest verified commit:** `c6326cb`. **Latest verified command:** `:shared:testAndroidHostTest` -> BUILD SUCCESSFUL.


---

## 2026-10-22 — Translation milestone: Access and CSV export complete; platform integration next

**Verified by user:** Access now contains `Languages`, `Translations`, `TranslationLinks`; shared translations can be attached to multiple canonical `Texts.TextID` and/or `Petgomo.PetN` sources. Editorial alternatives remain in Access. Exactly one published link per source/language is selected via `modTranslationPublishing`. `frmTextTranslations` supports edit, new, link existing, publish/unpublish, unlink and permanent delete; it opens from `TextsChoose` and `TextsForQolo`. Cascade delete from Translations to TranslationLinks is enabled in Access.

**Export completed and user tested:** `modSchemaExporter.ExportOccasionDataToFolder` exports `Languages.csv`, `Translations.csv`, `TranslationLinks.csv` alongside the existing occasion files. Only links marked `IsPublished=True` and pointing to the occasion's exported canonical texts/Petgomo are included; only their referenced translations and languages are included. User confirmed unpublished alternatives are absent and link counts are correct. Access export commit: `8903ca6`.

**Not yet completed:** loading these three CSVs in Build Tools, resolving shared translations to existing Schema-v1 Text/Petgomo translation arrays, validation/tests, runtime presentation and app language choice. No platform build or UI test has been reported for translations.

**Next sequence:** (1) inspect existing Build Tools and Schema-v1 translation support; (2) add focused loader/mapper/writer tests and implementation; (3) validate source/language uniqueness and shared translation IDs; (4) verify generated package and shared runtime; (5) expose content-language selection and translated text in UI independently of UI localization. Preserve the working non-melodic text and Qolo flows.

---

## 2026-11-13 — Notation viewer checkpoint and priority review

**Verified user-visible milestone:** Melody-linked notation images are displayed in the Android Reference Application; the user also confirmed that switching portrait/landscape now preserves the current view. Full-screen notation viewer includes ordered page navigation and pinch zoom. Related implementation is on branch `feature/notation-media-selection`, through commit `7e36791`.

**Engineering interpretation:** The real-content vertical slice now spans notation authoring/export, media-aware package generation, runtime lookup, ContentService, and Android presentation. This does not mean the notation reader or the application lifecycle is production-complete.

**Recommended immediate milestone: durable navigation/viewer state.** Current `MainActivity` handles `orientation|screenSize` itself, so ordinary rotation no longer recreates the in-memory platform. Other Activity recreation or process termination may still reset the app. Introduce state restoration for the current destination and selected contextual IDs, then the selected Melody and notation viewer/page, using a small testable change sequence. Keep source content identities separate from UI state.

**Acceptance criteria:** navigating to a hymn and opening a specific notation page survives an Android Activity recreation; ordinary rotation continues to work; returning Back remains correct; existing shared tests and Android build pass. Verify process-death behavior separately if included; do not conflate it with configuration-change handling.

**After this milestone:** improve notation image loading/errors and zoom/pan; verify representative content cases and regressions; defer cosmetic styling, immersive mode and speculative infrastructure. Earlier roadmap sections remain historical references unless superseded by newer verified checkpoints.


---

## 2026-11-18 — Accepted Android reading/playback milestone and next priority

<!-- ROADMAP-ANDROID-READING-PLAYBACK-2026-11-18 -->

**Status:** Current Android reference-app experience accepted by the user; next focus is database/content services. **Branch:** `feature/notation-media-selection`; implementation through `2e052d0`. See `docs/CurrentState.md`, checkpoint `ANDROID-READING-PLAYBACK-ACCEPTED-2026-11-18`, for implementation details and verification limits.

### Completed for the current Android reference scope

- Hymn and non-melodic text presentation, contextual verse numbers, optional Arabic/English translation triggers and translation popup.
- Melody notation media viewing, multiple notation pages and pinch zoom, with ordinary rotation preserving the current UI.
- Melody audio controls on hymn details, distinct from occurrence-level performance audio.
- Prayer `تشغيل الكل`: one first contextual `PERFORMANCE` recording per liturgical item, in prayer order, skipping unavailable recordings; automatic advance; pause/resume, previous/next and stop; right-aligned Arabic/RTL-oriented controls. The user verified the working behavior and accepted the final toolbar layout.

### Remaining verification and deferred work

- Verify first-of-multiple `PERFORMANCE` selection with real multi-recording author data when such a case becomes available.
- Run appropriate Gradle regression suites for future changes; the latest complete suite is not independently established by this checkpoint.
- Durable restoration after Activity recreation/process death, iOS, broader device/layout checks, and advanced notation viewer error/zoom polish remain deferred.
- Do not interpret completion of the Android reading UI as completion of all Phase 9 media lifecycle, timing, or cross-platform work.

### Immediate next milestone — database/content-service review

1. Review existing `ContentService`, `ContentRepository`, runtime indexes/resolvers and Author Database/export boundaries; identify the specific service improvement desired before changing contracts.
2. Preserve authored ordering, contextual `LiturgicalItemId`, published translation rules, `RECORDING` vs. `PERFORMANCE` semantics, and package validation.
3. Select one small, testable database-service improvement; add focused tests and verify with the user's Windows Gradle workflow.
4. Defer further Android UI refinements unless a functional regression is discovered.

This newer priority supersedes the 2026-11-13 immediate recommendation to implement saved navigation/viewer state first. It does not erase that deferred requirement.

---

## 2026-11-23 — Navigation/UI acceptance and next milestone: eight qine

**Accepted on device by the user:** The first three Occasion screens now visually match Shhimo's quiet navigation layout and surface background. The shared hymn page supports a subtle bottom-of-page arrow to the next liturgical occurrence, in both apps, including occurrences without a melody. The last item has no next arrow. Changes through commit `73b9281`; the Android Shhimo callback compilation regression was corrected in `73462f8`. The shared hymn reader is reused, while the three navigation screens are still separate implementations with matching style.

**Next milestone — eight-qine melodic alternatives:**
1. Inspect the Access authoring schema and actual exported data for `qinto`, melody groups, and liturgical item references.
2. Trace Build Tools ingestion, validation and package writing, then runtime decoding/resolution and UI selection for all eight melodic variants.
3. Identify whether alternatives are missing in export, packaging, runtime association or presentation; document the actual root cause.
4. Implement a focused fix without duplicating canonical text or changing authored occurrence order; preserve existing single-melody and recording/notation flows.
5. Add focused tests and verify both Android applications with representative real data, including a single-melody control and an eight-qine occurrence.

**Verification boundary:** User approval reflects device observation, not a recorded independent full-suite Gradle result. Avoid treating the eight-qine problem as solved before investigation.


---

## 2026-11-26 — Shhimo beta, weekly selection, prayer playback and notation lifecycle

**Branch:** `feature/notation-media-selection`. **Code checkpoint:** `410d8c9` (before documentation updates). Supersedes earlier pending eight-qine and selector milestones; see EngineeringNotebook decisions 079–080 for the already archived authoring and membership contracts.

- Weekly qinto selector replaced temporary eight buttons with a bottom sheet (9a8aee2); selection persists and selector is limited to navigation screens (2db31ca). Header divider, neutral clickable text and balanced Back/qinto placement respect interface direction (bfdb625, a6d5b384, 865cbc5, 1842c65). Preserve fixed qine and authored occurrence identity; weekly selection is not text duplication.
- Shhimo non-melodic titles centered independently of playback button (f5a3448). The user explicitly confirmed on 2026-11-26 that the corresponding Occasion non-melodic title alignment is also satisfactory; this regression is closed by device observation.
- Shhimo prayer playback: shared queue builder accepts ordered item IDs (62ed5a1); controls on prayer list, qinto-aware queue retained across rotation, localized progress/navigation and compact player integration (b80d4e6, 5b65902, f45c25e, cb33053); cancellation and loading failures guarded (c861f6b). Preserve contextual PERFORMANCE semantics and authored order.
- First Shhimo beta version and launcher icons committed (33d50a8 through ca0e373); XML declaration fixes (f2fbcc8, fd75cad, ece3bd1); package backups moved outside APK assets (c131c4f). Do not infer store publication or successful release build from these commits.
- Notation navigation bug: after closing notation on one occurrence and navigating to another, especially one without notation, stale requests could survive. Reset requests on item navigation (550fc8e). User reported the defect disappeared. Rotation then visibly reloaded the image; session metadata/image reuse and bounded cache added (bd20c4c, e30f953, 6e56a1e, 7ee0a88), and Shhimo composition preserved during rotation (459e970). User reported rotation acceptable in both apps. Keep cache bounded and occurrence-specific state reset; do not equate ordinary rotation with process-death restoration.
- Latest code commit 410d8c9 fits notation to available landscape width with bounded panning. The user explicitly confirmed on 2026-11-26 that landscape width fitting and bounded panning work well. Broader device and automated regression coverage remains separate.

**Restart priority:** both previously pending UI checks are now user-verified and closed. Agree on the next functional milestone before changing code. Retain the approved shared hymn UI and weekly membership policy. Focused regression tests for membership, qinto titles, playback and notation lifecycle remain advisable; no fresh full Gradle suite, iOS or process-death verification is established here. Local assets and package contents were not independently inspected. This checkpoint reconciles GitHub commit history and available prior conversation excerpts, not an exhaustive transcript.

**User verification addendum (2026-11-26):** Windows fast-forward synchronization through `af162bc` succeeded; tracked files were clean and the branch matched origin. Existing untracked local assets, previews and exporter backups were reported and left untouched. No new full Gradle suite was reported.


## 2026-12-01 — Approved landscape presentation, previous item navigation and native verse clipping

Code checkpoint: `36c5929` on `feature/notation-media-selection`.

- Landscape font multiplier finalized at 1.80 (5c13876), superseding 1.15 above. Preserve saved user scale independently.
- Shhimo landscape system bar transparency reapplied on configuration changes (54f5df1); hymn content moved closer to screen edge (2cf0d07). User approved the navigation and presentation changes.
- Previous-item arrow added to shared hymn details, before the title inside scrollable content; hidden for first item. Existing next arrow retained. Navigation stops audio, resets melody/notation state and scrolls to top. Both apps supported (2956bf1 through 2cf0d07).
- Landscape notation uses full-window image viewport with transparent top/bottom controls overlaid, safe insets applied to controls rather than image (676bf42). Portrait layout retained. User explicitly approved image presentation. Preserve bounded pan, aspect ratio, background #F8F2E4 alpha 0.80.
- User observed a high-resolution 8656×5477 PNG (1200 dpi) and same-size JPG causing app closure; 300 dpi re-export worked. Exact cause unconfirmed; future defensive image decoding and memory limits remain advisable.
- Verse playback previously stopped on position polling at 250 ms, allowing audible spill into next verse. Both Android ExoPlayer backends now use MediaItem.ClippingConfiguration with authored start/end times. Shared backend contract exposes native interval support; shared service bypasses polling-based end enforcement for native backends. Position and seek mapping use source-relative timestamps at service boundary. Non-native backends retain fallback behavior. Commits a3c596b, 083bfd0, 1dca83a, 36c5929.
- Position reporting remains 250 ms; no author database timing changes or artificial offsets. Full recording preparation remains unclipped. User approved result in conversation. No independent build, automated suite, measured audio boundary accuracy, or Apple validation established. Verify pause/resume, replay, seek, interval switching and prayer queue regression; clipped duration semantics warrant further regression coverage.
- Intermittent locale issue remains under observation; no explicit closure reported. Preserve rollback baseline.
- Next functional milestone must be reconciled with official roadmap before implementation; continue authoritative Access source, shared Core Engine, incremental testing and documentation.


## Next agreed milestone — Phase 10 Search Domain

User explicitly approved starting shared Search Domain on 2026-12-01. Begin by inventorying existing search contracts, services, indexes, tests and package/content access; reconcile against Phase 10 roadmap. Design offline multilingual lookup, Syriac vocalization-insensitive matching and contextual result navigation while preserving original text, canonical IDs and distinct liturgical occurrence identities. These are design targets, not completed functionality. No new implementation or test execution in this documentation checkpoint.


## 2026-12-03 — Phase 10 Android search checkpoint

Code/test checkpoint `50e1061` on `feature/search-domain`; original stable branch remains unchanged. User confirmed practical search UI and navigation in both Android apps, including selected Shhimo qinto preservation, canonical name grouping and contextual display. Latest weekly relationship correction verified by full Android host task (BUILD SUCCESSFUL in 1m 4s); device verification of that last correction remains pending. No iOS validation or merge claimed.

Shared offline prepared linear search uses the validated runtime store, lazy normal/precise corpora, authored reverse relationships, cancellation and lifecycle ownership. UI defaults to substring and contextual results, with 50-result pages; raw API default remains phrase. Canonical presentation groups identical trimmed names across name fields before pagination, retains underlying IDs and distinct contextual positions; independent text IDs are not merged. Search opens actual liturgical reading pages, retains search session for reopening, and preserves selected weekly qinto. Matched verse/translation highlighting is temporary (8 seconds). Arabic normal matching removes vowel marks and folds carrier hamza/madda to base letters, preserves standalone hamza, ta marbuta and alif maqsura; Arabic originals stored in Syriac field also normalize, but original language tagging remains a limitation. French/German accents retained. No fuzzy search or server dependency.

Weekly melody lookup includes authored candidates assigned to qintos 1–8; navigation validation accepts those candidates. Audit: 132 weekly items; resolved item/melody links per qinto 196,130,128,127,127,203,127,137 (1175 total), missing search links zero for all eight. Five items per qinto have no resolved melody; not repaired or inferred by search. Search covers all eight qintos, not only the selected one; a matching melody may belong to another qinto while reading retains the selected qinto.

Host performance: maximum warm P95 real 0.6782 ms; first common 23.1189 ms; synthetic 1x/2x/5x/10x maximum P95 3.4574/4.0069/8.7854/14.4469 ms. Median retained heap real 1831536 bytes; synthetic 1x 5544552, 2x 10904032, 5x 26893760, 10x 53670072 bytes. These measure core host search, not end-to-end presentation/device latency, peak or native memory. Synthetic translations are not production translations. No new indexing justified by host results.

Remaining verification: rebuild both Android apps and smoke-test latest weekly melody change on device; quantitative device performance/peak memory, iOS, and remaining inline prayer highlighting/translation and original-language tagging limitations are deferred or unverified. Do not claim full cross-platform closure. See SearchDomain-Phase10.md, SearchUI-Phase10.md and SearchPerformance-Phase10.md.


**Final Android acceptance — 2026-12-03:** Following the final weekly melody relationship correction and documentation checkpoint `143829a`, the user confirmed that current practical use works without observed errors. Phase 10 is accepted as complete for the current Android scope at code checkpoint `50e1061`. Quantitative device profiling, iOS validation and previously documented secondary limitations remain deferred; no merge into the earlier stable branch is claimed. Review the roadmap before starting the next phase.
