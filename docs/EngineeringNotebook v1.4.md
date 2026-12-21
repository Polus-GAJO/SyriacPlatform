# SyriacPlatform

## Engineering Notebook v1.4

**Status:** Official Engineering Record\
**Updated:** 2026-09-28\
**Repository:** `SyriacPlatform`\
**Branch:** `main`\
**Implementation baseline:** `b56fdea`\
**Author Database schema checkpoint:** `d4cd41b`

------------------------------------------------------------------------

# Purpose

This document records important engineering decisions made during the
development of SyriacPlatform.

Each decision includes:

-   Decision
-   Reason
-   Impact

The Engineering Notebook records **why** important architectural
decisions were made.

It is intentionally different from:

-   `CurrentState.md`, which records the current implementation state;
-   `ApplicationPackageSpecification.md`, which defines the physical
    package contract;
-   `DomainModel.md`, which defines conceptual domain structure;
-   `Roadmap`, which records planned implementation stages.

Historical decisions are preserved even when later decisions supersede
or refine them.

------------------------------------------------------------------------

# Decision 001

## Project Vision

### Decision

SyriacPlatform is developed as a reusable platform, not as a single
application.

### Reason

The project will support multiple applications sharing the same
liturgical foundation.

Examples:

-   Prayer applications
-   Occasion applications
-   Complete library applications

### Impact

Applications consume the platform instead of rebuilding independent
systems.

------------------------------------------------------------------------

# Decision 002

## Kotlin Multiplatform Adoption

### Decision

SyriacPlatform uses Kotlin Multiplatform (KMP).

### Reason

The platform must support Android and iOS while sharing the majority of
business logic.

### Impact

Shared logic is implemented in:

``` text
commonMain
```

Platform-specific implementations remain isolated.

------------------------------------------------------------------------

# Decision 003

## Platform Kernel Architecture

### Decision

Platform services are coordinated through the Platform Kernel.

### Reason

This creates:

-   clear responsibilities;
-   independent platform domains;
-   centralized service lifecycle;
-   easier maintenance.

### Impact

Platform domains expose contracts and services rather than allowing
application code to construct internal infrastructure directly.

------------------------------------------------------------------------

# Decision 004

## Domain Architecture

### Decision

The platform is divided into independent domains.

Initial domains include:

-   Content
-   Navigation
-   Audio
-   Search
-   User

### Reason

Each responsibility should have a clear architectural location.

### Impact

Future expansion can add capabilities without restructuring the whole
platform.

------------------------------------------------------------------------

# Decision 005

## Content and User Data Separation

### Decision

Content data and user data are separated.

### Reason

Liturgical content is shared and maintained as platform/application
content, while user information belongs to each user.

### Impact

Content updates do not require mutation of user data.

User-specific state can evolve independently from canonical liturgical
content.

------------------------------------------------------------------------

# Decision 006

## Hybrid Data Architecture

### Historical Decision

The original architecture proposed:

Build format:

``` text
JSON
```

Runtime format:

``` text
SQLite
```

### Original Reason

JSON is suitable for building and transferring packages.

SQLite can be suitable for runtime access and search when large local
datasets require database-backed indexing.

### Status

**Superseded for the current runtime architecture by Decision 014.**

SQLite is not currently the canonical runtime representation used by the
implemented Core.

It remains a possible future optimization or storage implementation if
later requirements justify it.

### Impact

The historical decision is preserved because it may remain relevant to
future large-package or search-performance work, but current application
runtime behavior must follow the validated Application Package
architecture rather than assuming SQLite.

------------------------------------------------------------------------

# Decision 007

## Build Tools Separation

### Decision

Build Tools are a separate development system.

### Reason

Data preparation, editorial processing, package generation, and
authoring logic should not exist inside runtime applications.

### Impact

Applications remain focused on consuming validated content and
presenting it to users.

The Author Database and Build Tools may evolve independently from the
runtime Core.

------------------------------------------------------------------------

# Decision 008

## Reference Application

### Decision

A Reference Application is created to validate the platform.

### Reason

The platform needs a real application environment for end-to-end
testing.

### Impact

The Reference Application demonstrates integration between:

-   package loading;
-   validation;
-   runtime content;
-   navigation;
-   services;
-   presentation.

It is also used as a visual smoke test for architectural changes.

------------------------------------------------------------------------

# Decision 009

## Documentation as Project Source

### Decision

Official engineering decisions are stored inside project documentation.

### Reason

Conversation history is not a permanent technical reference.

### Impact

The project must remain understandable independently of the conversation
in which a decision was made.

Important architectural changes should therefore be synchronized with
the relevant documentation.

------------------------------------------------------------------------

# Decision 010

## Kernel-Owned Service Initialization

### Decision

`PlatformKernel` owns initialization of all registered platform
services.

### Reason

Service lifecycle is a platform responsibility.

Applications and tests should not need to initialize each service
manually.

The registry retains ownership of its internal storage and exposes
internal iteration rather than leaking the collection of service
instances.

### Impact

The runtime flow becomes:

``` text
Register services
        ↓
PlatformKernel.initialize()
        ↓
Each registered service initializes
```

This makes service startup consistent and prepares the platform for
multiple services.

Implemented in commit:

``` text
646cc44 — Let PlatformKernel initialize registered services
```

------------------------------------------------------------------------

# Decision 011

## Central Platform Bootstrap

### Decision

Platform construction is centralized in `PlatformBootstrap`.

`PlatformBootstrap.create()`:

1.  creates `PlatformKernel`;
2.  creates platform services;
3.  registers services;
4.  calls `PlatformKernel.initialize()`;
5.  returns a ready-to-use platform context.

### Reason

Platform construction must have one authoritative location.

Without a bootstrap, each application could assemble and initialize the
platform differently.

### Impact

Applications consume a ready platform and do not need to know concrete
service implementations or startup order.

Implemented in commit:

``` text
9ebab26 — Introduce platform bootstrap
```

------------------------------------------------------------------------

# Decision 012

## Presentation Does Not Own Platform Startup

### Decision

The application UI must not create, register, or initialize platform
services.

### Reason

Compose UI is responsible for presentation.

Platform construction and lifecycle are separate responsibilities.

### Impact

The UI consumes the platform through bootstrap/context contracts and no
longer depends on direct construction of `DefaultContentService`,
repositories, or `PlatformKernel`.

Implemented in commit:

``` text
d5804a3 — Move platform startup out of App
```

------------------------------------------------------------------------

# Decision 013

## PlatformContext as the Application Boundary

### Decision

`PlatformContext` is the official high-level interface exposed to
consuming applications.

Conceptually:

``` text
PlatformContext
├── content
└── navigation
```

### Reason

Applications should consume stable platform capabilities without
knowing:

-   service registry implementation;
-   kernel internals;
-   concrete repositories;
-   package-loading details.

### Impact

Application UI code interacts with platform services through
`PlatformContext`.

Infrastructure implementation remains hidden behind platform contracts.

------------------------------------------------------------------------

# Decision 014

## Application Package as the Canonical Runtime Content Source

### Decision

The validated Application Package is the canonical source of runtime
content.

The implemented runtime path is:

``` text
Package Source
        ↓
ApplicationPackageLoader
        ↓
DTO decoding
        ↓
Domain mapping
        ↓
ParsedApplicationPackage
        ↓
Package Validation
        ↓
Runtime Content
```

### Reason

Runtime applications must not depend on the Author Database or
reconstruct editorial relationships.

The package provides a portable, deterministic, offline-capable
representation of the content prepared by Build Tools.

### Impact

The previous direct-JSON repository path was removed.

Runtime content is no longer loaded by individual feature-specific JSON
readers.

The Core consumes the package through one controlled loading path.

This decision supersedes the assumption in Decision 006 that SQLite is
the immediate runtime representation.

------------------------------------------------------------------------

# Decision 015

## Package Validation Before Runtime Availability

### Decision

A package must successfully pass validation before its content becomes
available to runtime services.

### Reason

Runtime code should be able to rely on package invariants instead of
repeatedly defending against malformed package structure.

### Impact

The conceptual path is:

``` text
Physical Package
        ↓
Parsing
        ↓
ParsedApplicationPackage
        ↓
PackageValidator
        ↓
Validated Package
        ↓
RuntimeContentStore
```

A validation failure prevents the package from becoming runtime content.

Validation issues are collected into a report rather than stopping at
the first issue.

------------------------------------------------------------------------

# Decision 016

## Layered Package Validation

### Decision

Package validation is divided into explicit validation layers.

Current layers include:

``` text
PackageValidator
├── ManifestValidator
├── CompatibilityValidator
├── ProfileValidator
├── ReferenceValidator
├── IntegrityValidator
└── SemanticValidator
```

### Reason

Different validation questions are conceptually distinct.

Examples:

-   Is the manifest structurally valid?
-   Is the package compatible with the Core?
-   Does the profile contain the required physical collections?
-   Do references resolve?
-   Are canonical IDs structurally legal?
-   Are domain relationships semantically valid?

### Impact

Validation rules remain small, testable, and composable.

New package rules should be added to the correct validation layer rather
than placed in one monolithic validator.

------------------------------------------------------------------------

# Decision 017

## Physical Collection Presence Is Distinct from Empty Content

### Decision

The package model preserves whether a canonical collection file is
physically present.

`PackageCollectionPresence` distinguishes:

``` text
present + empty list
```

from:

``` text
absent + empty list
```

### Reason

Package Profiles define required and optional physical collections.

An empty required collection can be valid, while an absent required
collection is not.

### Impact

Profile validation must not infer physical presence only from collection
size.

Package loading records physical collection presence during loading.

------------------------------------------------------------------------

# Decision 018

## Package Profiles Do Not Force Content That Does Not Exist

### Decision

Profile requirements describe package structure, not artificial content
requirements.

Examples:

-   Required means the collection file must physically exist.
-   Required does not mean the collection must be non-empty.
-   Optional collections may be absent.
-   Qinto classification is not forced for melodies that do not belong
    to the eight-Qinto system.
-   Presence of `petgomos.json` does not require every hymn or text to
    have a Petgomo.

### Reason

The package must represent real liturgical data rather than satisfy
arbitrary non-empty requirements.

### Impact

Profiles can support different application categories without distorting
the authored content.

------------------------------------------------------------------------

# Decision 019

## Central Core Compatibility Defaults

### Decision

Default Core compatibility values are centralized in:

``` text
CoreCompatibilityDefaults.CURRENT
```

### Reason

Compatibility values must not be duplicated across loaders, validators,
tests, or applications.

### Impact

Schema/Core compatibility has one authoritative default definition.

Current compatibility validation includes:

-   supported schema version;
-   target schema compatibility;
-   minimum Core version;
-   semantic version parsing.

------------------------------------------------------------------------

# Decision 020

## RuntimeContentStore and RuntimeContentIndex

### Decision

A structured runtime layer exists above `ParsedApplicationPackage`.

The runtime store conceptually contains:

``` text
RuntimeContentStore
├── RuntimeContent
└── RuntimeContentIndex
```

### Reason

Package collections are useful as canonical ordered data, but repeated
runtime lookup should not require scanning lists.

### Impact

Canonical entities can be retrieved efficiently by typed ID.

Examples include indexes for:

-   EntryPoint
-   Occasion
-   Prayer
-   PrayerSequence
-   LiturgicalItem
-   TextContent
-   Petgomo
-   Qolo
-   Melody
-   Qinto

Ordered canonical collections remain available separately.

The index does not redefine semantic ordering.

------------------------------------------------------------------------

# Decision 021

## Runtime Resolver Owns Relationship Resolution

### Decision

`RuntimeContentResolver` resolves validated package references into
structures ready for application consumption.

### Reason

UI and feature code should not repeatedly implement traversal such as:

``` text
OccasionId
→ PrayerSequenceId
→ PrayerId
→ LiturgicalItemId
→ TextId / QoloId / MelodyId
```

### Impact

Runtime resolution produces high-level structures such as:

``` text
RuntimeEntryPoint
RuntimeOccasion
RuntimePrayerSequence
ResolvedLiturgicalItem
```

The UI consumes resolved content rather than manually traversing raw
package identifiers.

------------------------------------------------------------------------

# Decision 022

## Canonical Entity and Liturgical Occurrence Are Different Concepts

### Decision

Canonical content identity is separated from contextual liturgical
usage.

Examples:

``` text
TextContent
```

is a canonical reusable text, while:

``` text
LiturgicalItemTarget.Text
```

represents one contextual use of that text.

Likewise:

``` text
Qolo
```

is a canonical entity, while:

``` text
LiturgicalItemTarget.Qolo
```

represents one contextual liturgical occurrence of that Qolo.

### Reason

The same canonical entity can appear:

-   in multiple prayers;
-   in multiple occasions;
-   multiple times in one sequence;
-   with different contextual metadata.

### Impact

Contextual information must not be moved into the canonical entity
merely because one occurrence needs it.

This distinction is a core invariant of the Content Domain.

------------------------------------------------------------------------

# Decision 023

## Liturgical Repetition Is Legal and Must Be Preserved

### Decision

Repeated use of the same canonical entity or occurrence reference can be
liturgically meaningful.

Ordered runtime traversal preserves repetition.

### Reason

Liturgical structure may intentionally repeat:

-   the same `LiturgicalItem`;
-   the same `TextContent`;
-   the same Qolo occurrence reference.

Deduplicating such lists would alter the authored liturgical structure.

### Impact

Ordered liturgical lists must not be converted to sets as part of
ordinary traversal or presentation.

Canonical ID uniqueness applies to entity definitions, not to usage
frequency.

------------------------------------------------------------------------

# Decision 024

## Contextual Qolo Verses Belong to the Liturgical Occurrence

### Decision

A contextual Qolo occurrence carries its selected ordered verses.

The domain structure is:

``` text
LiturgicalItemTarget.Qolo
├── qoloId
├── effectiveMelodyId
└── verses: List<LiturgicalTextRef>
```

Each verse reference contains:

``` text
LiturgicalTextRef
├── textId
└── petgomoId?
```

### Reason

A canonical Qolo may be reused in different liturgical contexts.

The selection, order, repetition, and contextual metadata of the verses
belong to the particular liturgical occurrence, not permanently to the
canonical Qolo.

### Impact

The same canonical Qolo may appear with:

-   different selected verses;
-   different verse order;
-   repeated verses;
-   different contextual Petgomo associations;
-   a contextually effective Melody.

`Qolo` remains reusable canonical content.

------------------------------------------------------------------------

# Decision 025

## A Verse Reference Is an Occurrence Reference, Not a Canonical Entity

### Decision

`LiturgicalTextRef` does not receive its own canonical ID.

### Reason

It represents one occurrence of an already-canonical `TextContent`
inside an ordered hymn occurrence.

Its identity is contextual:

``` text
position in the ordered occurrence
+ textId
+ contextual metadata
```

### Impact

The same `textId` may legally appear multiple times in `verses`.

For example:

``` text
verses
├── Text 601 + Petgomo 701
└── Text 601 + no Petgomo
```

Both references point to the same canonical text but represent different
liturgical usages.

------------------------------------------------------------------------

# Decision 026

## Petgomo Belongs to the Text Occurrence

### Decision

A Petgomo associated with a text belongs to the contextual occurrence of
that text.

It is not an intrinsic property of canonical `TextContent`.

### Reason

The same canonical text may appear:

-   without a Petgomo;
-   with one Petgomo;
-   elsewhere with another Petgomo.

### Impact

For a standalone text occurrence:

``` text
LiturgicalItemTarget.Text
├── textId
└── petgomoId?
```

For a hymn verse occurrence:

``` text
LiturgicalTextRef
├── textId
└── petgomoId?
```

The top-level Qolo occurrence does not own one Petgomo for all verses.

------------------------------------------------------------------------

# Decision 027

## Author Database Is Authoritative for Liturgical Relationships

### Decision

The Core does not infer which texts belong in a hymn or how they should
be ordered.

Those relationships are established before package generation by the
authoritative content source and Build Tools.

### Reason

The platform runtime is not an editorial engine.

Poetic analysis, authorial classification, and verse selection do not
belong in application runtime logic.

### Impact

The Core:

-   validates relationships;
-   resolves relationships;
-   preserves relationships;
-   exposes relationships.

The Core does not:

-   select verses;
-   infer poetic compatibility;
-   reconstruct missing liturgical relationships;
-   reinterpret Author Database decisions.

------------------------------------------------------------------------

# Decision 028

## Hymn Runtime Resolution Includes Verses

### Decision

`ResolvedLiturgicalItemTarget.Qolo` resolves the complete contextual
hymn occurrence.

Conceptually:

``` text
ResolvedLiturgicalItemTarget.Qolo
├── qolo
├── effectiveMelody
└── verses
    ├── ResolvedLiturgicalText
    ├── ResolvedLiturgicalText
    └── ...
```

Each resolved verse contains:

``` text
ResolvedLiturgicalText
├── text
└── petgomo?
```

### Reason

Presentation code should receive usable domain objects rather than
resolve IDs itself.

### Impact

Hymn details can be displayed without additional manual lookup of:

-   Text IDs;
-   Petgomo IDs;
-   Melody IDs.

Runtime traversal preserves verse order and repetition.

------------------------------------------------------------------------

# Decision 029

## Contextual Hymn Navigation Uses LiturgicalItemId

### Decision

When navigating to a contextual hymn occurrence, the application uses
`LiturgicalItemId`, not only `QoloId`.

### Reason

`QoloId` identifies the canonical Qolo but does not identify the
complete liturgical occurrence.

The same Qolo may appear with different:

-   effective Melody;
-   selected verses;
-   verse ordering;
-   Petgomo associations.

### Impact

The contextual hymn-details flow is:

``` text
LiturgicalItemId
        ↓
ContentService.loadLiturgicalItem(...)
        ↓
RuntimeContentResolver.resolveLiturgicalItem(...)
        ↓
ResolvedLiturgicalItemTarget.Qolo
```

`QOLO_DETAILS` and contextual `HYMN_DETAILS` are therefore distinct
concepts.

------------------------------------------------------------------------

# Decision 030

## UI Navigation Mirrors Liturgical Hierarchy

### Decision

The Reference Application reveals one logical level of liturgical
structure at a time.

Current flow:

``` text
HOME
        ↓
OCCASION_DETAILS
        ↓
PRAYER_DETAILS
        ↓
HYMN_DETAILS
```

### Reason

Displaying all nested content at the prayer level collapses domain
boundaries and makes contextual structure unclear.

### Impact

The UI behaves as follows:

-   HOME lists Occasions.
-   OCCASION_DETAILS lists prayers/prayer sequences.
-   PRAYER_DETAILS displays ordered liturgical components.
-   HYMN_DETAILS displays the selected contextual hymn and its ordered
    verses.

A Qolo component on `PRAYER_DETAILS` does not expand all its verses
inline.

------------------------------------------------------------------------

# Decision 031

## Runtime Discovery and Traversal Are Separate Use Cases

### Decision

The Content API distinguishes discovery from resolved traversal.

Discovery examples:

``` text
loadEntryPoints()
loadOccasions()
```

Resolved traversal examples:

``` text
loadDefaultEntryPoint()
loadOccasion(id)
loadLiturgicalItem(id)
```

### Reason

Applications may need to list available starting points without
immediately resolving every nested relationship.

### Impact

The Core does not force one UI start behavior.

Different consuming applications may:

-   open a default EntryPoint directly;
-   display available Occasions;
-   choose another discovery flow.

------------------------------------------------------------------------

# Decision 032

## Sample Package Is a Runtime Smoke-Test Asset

### Decision

The embedded sample package is retained as a minimal development package
instead of being returned to completely empty collections after each
test.

### Reason

A small valid package provides a fast end-to-end verification path:

``` text
Package
→ Loading
→ Validation
→ Runtime
→ Repository
→ Service
→ Navigation
→ UI
```

### Impact

The sample package may contain intentionally simplified content used to
verify architecture.

It must not be confused with final production liturgical content.

------------------------------------------------------------------------

# Decision 033

## Schema Documentation Must Follow Structural Runtime Decisions

### Decision

A change to the physical Application Package structure is not complete
until the package specification is synchronized.

### Reason

Code and schema documentation must not become separate sources of truth.

The contextual Qolo `verses` change modified the physical structure of
`liturgical-items.json`.

### Impact

`ApplicationPackageSpecification.md` was updated to document:

-   contextual Qolo verses;
-   `LiturgicalTextRef` physical representation;
-   ordering;
-   legal repetition;
-   contextual Petgomo;
-   referential-integrity requirements;
-   responsibility boundaries between Author Database, Build Tools,
    Core, and applications.

Documentation synchronization is part of completing a schema-level
engineering change.

------------------------------------------------------------------------

# Current Architecture Snapshot

The current content path is:

``` text
Author Database
        ↓
Build Tools
        ↓
Application Package
        ↓
PackageSource
        ↓
ApplicationPackageLoader
        ↓
DTO decoding
        ↓
Domain mapping
        ↓
ParsedApplicationPackage
        ↓
PackageValidator
        ↓
RuntimeContentStore
        ↓
RuntimeContentIndex
        ↓
RuntimeContentResolver
        ↓
ApplicationPackageContentRepository
        ↓
DefaultContentService
        ↓
PlatformContext
        ↓
Reference Application
```

The current liturgical presentation path is:

``` text
Occasion
        ↓
PrayerSequence
        ↓
Prayer
        ↓
LiturgicalItem
        ↓
Contextual Qolo occurrence
        ↓
Ordered resolved verses
```

------------------------------------------------------------------------

# Current Engineering Status

Completed major engineering stages include:

-   Repository foundation
-   Kotlin Multiplatform Android foundation
-   Shared common foundation
-   Platform Kernel
-   Central Bootstrap
-   PlatformContext application boundary
-   Reactive Navigation
-   Canonical Content Domain
-   Application Package Specification v1
-   Package Profiles v1
-   Package Loading v1
-   Manifest Validation
-   Compatibility Validation v1
-   Profile Validation v1
-   Reference Validation v1
-   Integrity Validation v1
-   Semantic Validation v1
-   Package Validator integration
-   RuntimeContent
-   RuntimeContentIndex
-   RuntimeContentStore
-   RuntimeContentResolver
-   Runtime discovery API
-   Runtime traversal API
-   Contextual Qolo verse model
-   Contextual Petgomo handling
-   Hymn runtime resolution
-   Occasion → Prayer → Hymn UI flow
-   End-to-end Android emulator verification
-   Application Package specification synchronization

Current documentation baseline:

``` text
d3bf4b9
```

The next engineering stage should be selected only after reviewing the
Roadmap against this completed runtime/package milestone.

------------------------------------------------------------------------

# Verification Discipline

Architectural changes should continue to be verified with:

``` powershell
.\platform\gradlew.bat -p .\platform :shared:allTests
```

``` powershell
.\platform\gradlew.bat -p .\platform :shared:check
```

``` powershell
.\platform\gradlew.bat -p .\platform :androidApp:assembleDebug
```

UI-flow changes should additionally be verified in the Android emulator.

------------------------------------------------------------------------

# Restart Guidance

When a new development conversation or implementation phase begins:

1.  Read `CurrentState.md`.
2.  Read this Engineering Notebook when architectural reasoning is
    needed.
3.  Consult `ApplicationPackageSpecification.md` for package-format
    rules.
4.  Confirm `main` is at or beyond the documented baseline.
5.  Run the shared test suite before major changes.
6.  Extend existing architecture rather than creating parallel loading
    or runtime paths.

------------------------------------------------------------------------

End of Engineering Notebook v1.2

------------------------------------------------------------------------

# Decision 034

## Build Tools Must Target the Existing Schema-v1/Core Path

### Decision

The first Author Database integration is implemented as a separate Build
Tools pipeline whose output is the existing Schema-v1 Application
Package.

Build Tools must not create a second runtime content model or bypass the
existing loader, validator, runtime store, resolver, repository, or
service layers.

### Reason

The package/runtime architecture was already validated before Author
Database integration began. A parallel path would create two competing
definitions of runtime content and would undermine the Application
Package as the canonical runtime boundary.

### Impact

The implementation direction is:

``` text
Author Database export
        ↓
Build Tools
        ↓
Schema-v1 package
        ↓
existing Core
```

------------------------------------------------------------------------

# Decision 035

## Qolo Occurrence Identity Is Independent from Melody Resolution

### Decision

A contextual Qolo occurrence remains valid even when one effective Melody
has not been resolved.

### Reason

Legitimate source states include undetermined Qinto and multiple Melody
candidates. Removing the Qolo would destroy valid liturgical structure.

### Impact

`LiturgicalItemTarget.Qolo` now carries nullable `effectiveMelodyId`,
`melodyCandidateIds`, and ordered `verses`.

------------------------------------------------------------------------

# Decision 036

## Melody Resolution Has Three Explicit States

### Decision

The package/runtime preserve resolved, unresolved, and ambiguous states.

``` text
resolved   → effectiveMelodyId != null, candidates empty
unresolved → effectiveMelodyId = null, candidates empty
ambiguous  → effectiveMelodyId = null, candidates preserved
```

### Impact

Runtime exposes `effectiveMelody: Melody?` and
`melodyCandidates: List<Melody>` and never selects a candidate by an
arbitrary heuristic.

This refines Decision 028: verse resolution remains, while Melody
cardinality is now explicit.

------------------------------------------------------------------------

# Decision 037

## Schema v1 Preserves Unresolved and Ambiguous Melody State

### Decision

Qolo Liturgical Items support nullable `effectiveMelodyId` and
`melodyCandidateIds`.

### Impact

Every supplied effective/candidate Melody must resolve and belong to the
same Qolo. A missing effective Melody does not invalidate the occurrence.
Candidate order does not imply preference.

This corrects the temporary documentation assumption that every Qolo
required one non-null effective Melody.

------------------------------------------------------------------------

# Decision 038

## Occasion-1 Package Preserves All 52 Qolo Occurrences

### Decision

The generated Occasion-1 package contains every mapped Qolo occurrence,
not only the 20 with one resolved effective Melody.

### Impact

``` text
20 resolved
29 unresolved
 3 ambiguous
------------
52 total
```

`DevelopmentPreviewSlice` no longer means a resolved-only subset; its
name may be revisited when Build Tools are generalized.

------------------------------------------------------------------------

# Decision 039

## Generated Real Content Must Pass the Existing Core Unchanged

### Decision

Build Tools output must enter the existing loader, validator, runtime,
repository, service, PlatformContext, and Reference Application path.

### Impact

That full path has now been verified for Occasion 1, including the 52
Qolo occurrences and all three Melody-resolution states.

------------------------------------------------------------------------

# Decision 040

## Reference Application Remains a Visual Smoke-Test Surface

### Decision

Presentation work at this stage should primarily improve inspection of
real content, not begin final production UI design.

### Impact

Right alignment, readable Syriac fonts, and correct Petgomo-before-Text
presentation are useful verification aids. Final styling should later be
centralized in a presentation/theme layer rather than accumulated in
`App.kt`.

------------------------------------------------------------------------

# Current Architecture Snapshot

``` text
Author Database
        ↓
controlled export
        ↓
Build Tools
        ↓
Schema-v1 Application Package
        ↓
ApplicationPackageLoader / PackageValidator
        ↓
RuntimeContentStore / RuntimeContentResolver
        ↓
Repository / ContentService / PlatformContext
        ↓
Reference Application
```

The verified representative package contains all 52 Qolo occurrences and
preserves resolved, unresolved, and ambiguous Melody states.

------------------------------------------------------------------------

# Current Engineering Status

Phase 7 now includes controlled Author Database export, Build Tools
mapping, physical package generation, nullable/candidate Melody state,
Core integration tests, Runtime integration tests, Reference Application
synchronization, and Android emulator verification.

The next major stage is Build Tools generalization across multiple
Occasions.

------------------------------------------------------------------------

# Restart Guidance

1. Read `CurrentState.md`.
2. Consult this notebook for architectural reasoning.
3. Consult `ApplicationPackageSpecification.md` for physical package rules.
4. Consult `AuthorDatabaseMapping.md` for source interpretation.
5. Run relevant Build Tools/shared tests before major changes.
6. Extend the existing package/runtime path rather than creating a parallel path.

------------------------------------------------------------------------

End of Engineering Notebook v1.3


------------------------------------------------------------------------

# Engineering Update â€” 2026-08-20

## Baseline

Verified repository baseline:

```text
2eac9db
```

This update records the engineering work completed after the previous
notebook revision.

## Generalized Occasion preview workflow

The development preview workflow was generalized so that a real
Occasion can be selected by Gradle property instead of being fixed to a
single sample.

Verified command:

```powershell
.\gradlew.bat :buildtools:syncDevelopmentPreviewToReferenceApp -PoccasionId=<ID>
```

The workflow builds from:

```text
author-database/exports/occasion-<ID>
```

through the unified `OccasionPackageBuilder`, writes a generated preview,
and synchronizes it to the reference application.

The Gradle tasks were corrected so that Configuration Cache can be
stored and reused. Consecutive unchanged runs were verified as
successful and up-to-date.

## Long-text investigation

Real Occasion testing exposed truncated Syriac text.

The investigation separated the pipeline into stages:

```text
Access
-> exported Texts.csv
-> generated package
-> synchronized Compose resources
-> runtime/UI
```

The truncation was ultimately corrected at the export path. Full text
was then verified in `Texts.csv`, generated JSON, and the running
reference application.

This confirmed the value of diagnosing the earliest stage at which data
changes rather than assuming the runtime/UI is responsible.

## Unresolved Qolo design

Occasion 84 exposed a source row with `QoloN = 0`.

Initial mapping treated every Qolo row as a canonical Qolo and failed
because canonical fields such as `QoloSerch` were absent.

Author Database semantics clarified that `QoloN = 0` is deliberate: it
reserves a real liturgical position for a Qolo whose identity has not
yet been established.

The implementation was therefore extended with an explicit unresolved
Qolo occurrence rather than deleting the occurrence or creating fake
canonical content.

The support now crosses:

```text
Build Tools composition
-> preview package
-> package JSON mapping
-> package validation
-> runtime resolver
-> reference UI
```

The canonical Qolo collection does not gain Qolo `0`.

Relevant implementation commit:

```text
2eac9db Support unresolved Qolo occurrences across package runtime
```

## Real source-integrity failure

Holy Week testing exposed contextual Text IDs that were referenced by
`ExistsInText` but no longer existed in `Texts`.

The missing IDs were traced to stale relationship rows left after older
long texts had been divided into smaller texts and the old canonical
texts deleted.

The Author Database was cleaned by removing the invalid relationship
rows.

After cleanup, package generation successfully transported the real
content.

The existing failure:

```text
Not every contextual Text referenced by LiturgicalItems exists in canonical content.
```

is therefore retained as correct validation behavior.

## Real Occasion results

The generalized pipeline has now been exercised beyond the initial
sample Occasions.

Verified examples include Occasion 84 and Occasion 370.

Occasion 41 (Holy Week) also successfully exports and transports its
content after source cleanup.

The remaining Holy Week defect is structural presentation/composition:
items from the same prayer across several days are currently grouped
under one prayer because `DayN` is not yet represented in the
composition/navigation model.

## Engineering conclusion

The tests establish that the platform does not need a separate import
mechanism for complex multi-day Occasions.

The next task is to extend the existing composition model with the
missing day dimension.

Next engineering target:

```text
Day-aware Composition and Navigation
```

The design must preserve:

- one Author Database export pipeline;
- one Application Package pipeline;
- canonical entity versus liturgical occurrence separation;
- ordered/repeated liturgical usage;
- explicit validation rather than silent repair.


------------------------------------------------------------------------

# Audio Integration Architecture Update â€” 2026-08-21

<!-- AUDIO-INTEGRATION-ENGINEERING-2026-08-21 -->

## Baseline

Architecture review baseline:

``` text
eabb3c9
```

No Audio implementation change is implied by this documentation update.

The purpose of this update is to establish the media architecture before
modifying the Author Database, Application Package, Core, or Reference
Application.

# Decision 041

## MediaAsset Is a Reusable Platform Entity

### Decision

MediaAsset is an independent reusable platform entity.

It is not owned by Melody, Qolo, LiturgicalItem, or application UI.

### Reason

The same physical/logical media resource may legitimately be reused by
multiple content entities and multiple applications.

Embedding file paths or audio fields directly in content entities would
couple content identity to storage and distribution.

### Impact

Content-to-media association is represented through explicit
relationships.

Media binaries can evolve independently from canonical liturgical
entities.

# Decision 042

## Melody-to-Media Is Many-to-Many

### Decision

Melody and MediaAsset use an explicit many-to-many relationship.

Conceptually:

``` text
Melody
   *
   â”‚ MelodyMedia
   *
MediaAsset
```

### Reason

Several Melody identities may use the same actual recorded performance.

Duplicating the media file for each Melody would create unnecessary
storage duplication and inconsistent media identity.

### Impact

`MelodyMedia` owns relationship-specific properties such as `role` and
`sort`.

MediaAsset does not contain `MelodyId`.

# Decision 043

## Media Role Belongs to the Relationship

### Decision

The semantic purpose of a media resource in relation to content belongs
to the relationship rather than MediaAsset itself.

### Reason

Media type answers what kind of resource exists.

Relationship role answers why that resource is associated with this
content.

The same MediaAsset may potentially have different relationship roles in
different contexts.

### Impact

Concepts such as `RECORDING`, future teaching/reference roles, and
relationship ordering are modeled on media relationships.

# Decision 044

## Authoring Media Location Is Relative

### Decision

The Author Database stores a source-relative media path rather than an
absolute workstation path or deployment URL.

### Reason

Authoring media roots vary between computers and environments.

Deployment locations may also change independently from authored
content.

### Impact

Authoring resolution follows:

``` text
environment-specific media root
        +
SourceRelativePath
        =
authoring source file
```

Absolute local paths and cloud-provider URLs do not become canonical
media identity.

# Decision 045

## Media Distribution Is Independent from Authoring

### Decision

Local, embedded, remote, and hybrid media access are runtime/distribution
policies rather than Author Database relationships.

### Reason

Moving media between package storage, device cache, CDN, or another
cloud provider must not require rewriting content relationships.

### Impact

The same MediaAsset identity can be resolved through different physical
resource strategies.

A future hybrid resolver may prefer a valid local resource and fall back
to a remote source when required.

# Decision 046

## MediaAsset Identity Is Independent from Exact Binary Bytes

### Decision

MediaAsset identifies the logical media resource rather than one exact
binary encoding.

### Reason

Noise reduction, normalization, metadata correction, re-encoding, or
replacement of a damaged copy should not require rebuilding all content
relationships.

### Impact

The same MediaAssetId may remain while the physical file changes.

A materially different performance or resource receives a new
MediaAssetId.

Build-derived checksum metadata distinguishes physical binary revisions.

# Decision 047

## Checksums Detect Physical Media Changes

### Decision

Physical media changes are detected through build-derived cryptographic
checksums rather than by changing MediaAsset identity.

### Reason

A media file may be replaced under the same source-relative path while
remaining the same logical resource.

Installed or cached applications need a deterministic way to determine
whether their local binary is current.

### Impact

Conceptually:

``` text
same MediaAssetId
+
same checksum
    -> same physical revision

same MediaAssetId
+
different checksum
    -> updated physical revision
```

A manual media revision number is not required solely for binary-change
detection.

# Decision 048

## Contextual Media Is Separate from Melody Media

### Decision

Media associated with a reusable Melody is distinct from media associated
with one contextual LiturgicalItem.

### Reason

A teaching/reference recording of a Melody and a performance of one
specific liturgical occurrence represent different relationships even
when both are audio.

### Impact

The architecture distinguishes `MelodyMedia` from
`LiturgicalItemMedia`.

Both may reference reusable MediaAsset entities.

# Decision 049

## Media Timing Is Not a MediaAsset Property

### Decision

Verse/text playback timing does not belong to MediaAsset itself.

### Reason

Timing describes how structured content maps onto temporal regions of a
media resource.

The same MediaAsset may be used in several liturgical contexts.

### Impact

`startMs` and `endMs` are modeled through reusable timing structures
rather than as MediaAsset fields.

# Decision 050

## Timing Sets and Segments Are Reusable

### Decision

Temporal segmentation is represented through reusable MediaTimingSet and
MediaSegment entities.

Conceptually:

``` text
MediaAsset
    â†“
MediaTimingSet
    â†“
ordered MediaSegments
```

### Reason

The same recording and the same temporal divisions may be reused by
different liturgical occurrences.

Duplicating start/end values for every `ExistsIn` occurrence would create
redundant authoring data and synchronization risk.

### Impact

Multiple contextual media relationships may reference the same
MediaTimingSet.

Timing is authored once and reused where semantically valid.

# Decision 051

## Contextual Text Occurrences Map to Reusable Media Segments

### Decision

The association between a contextual text occurrence and a temporal
segment is represented explicitly.

Conceptually:

``` text
contextual Text occurrence
        â†“
LiturgicalTextMediaSegment
        â†“
MediaSegment
```

### Reason

Different contextual text occurrences may use the same canonical Text,
the same recording, and the same timing segment while remaining distinct
liturgical occurrences.

### Impact

Different `ExistsInText` identities can reference the same
MediaSegment.

This preserves contextual identity without duplicating authoritative
timing information.

# Decision 052

## AudioService Does Not Interpret Liturgical Structure

### Decision

The future AudioService is responsible for playback, not for resolving
liturgical relationships.

### Reason

Audio playback and content interpretation are separate platform
responsibilities.

### Impact

Content/runtime resolution determines a MediaAsset and optional
`startMs` / `endMs`.

AudioService performs operations such as play, pause, resume, seek, and
stop and exposes playback state.

The AudioService does not select Melody, Qolo, Text, Petgomo, or
MediaSegment relationships.

# Decision 053

## Hybrid Media Resolution Is a Supported Architectural Direction

### Decision

The media architecture must permit local and remote resource resolution,
including a hybrid strategy.

### Reason

Applications may require offline media while also benefiting from
cloud-hosted updates and selective downloads.

### Impact

A future runtime may conceptually resolve media as:

``` text
valid local resource
    -> use local

otherwise remote resource available
    -> retrieve/cache/use remote

otherwise
    -> unavailable
```

Content identity and media relationships remain unchanged regardless of
the physical resolution strategy.

# Decision 054

## Legacy RofMP3 Is a Migration Source, Not the Target Model

### Decision

The existing `Rof mp3.accdb` Attachment-based storage is treated as a
legacy migration source.

### Reason

Embedding audio binaries in an auxiliary Access database couples
authoring storage to Access and prevents clean local/cloud/hybrid media
distribution.

### Impact

Existing attachments will eventually be extracted into an external media
library and represented through MediaAsset and MelodyMedia records.

Migration must be verified before the legacy source is retired.

# Decision 055

## Day-Aware Composition Is Deferred to Broader Contextual Organization

### Decision

Day-aware Composition and Navigation is intentionally deferred.

Audio Integration becomes the active architecture stage.

### Reason

The `DayN` requirement remains valid, but it belongs to a broader
contextual-organization design rather than needing to block the now
well-defined Audio Integration work.

The real-content pipeline has already established the stable content
identities and contextual occurrence boundaries required by media.

### Impact

Audio design must not introduce Day-specific assumptions.

The existing `DayN` findings remain authoritative and must not be lost.

A later contextual-organization phase will address Day-aware composition
together with the broader contextual model.

## Audio Architecture Snapshot

``` text
Author Database
â”œâ”€â”€ MediaAsset
â”œâ”€â”€ MelodyMedia
â”œâ”€â”€ LiturgicalItemMedia
â”œâ”€â”€ MediaTimingSet
â”œâ”€â”€ MediaSegment
â””â”€â”€ LiturgicalTextMediaSegment
        â†“
Build Tools
        â†“
Application Package media representation
        â†“
Package Validation
        â†“
Runtime media resolution
        â†“
Content / Media relationship resolution
        â†“
AudioService
        â†“
platform playback backend
        â†“
Application UI
```

The physical Application Package representation remains a separate
schema decision and must be documented before implementation publishes
new canonical media collections.

------------------------------------------------------------------------

# Decision 056

## Canonical Audio Media Source

### Decision

For media-aware builds, `MelodyMedia` is the authoritative source of melody-recording relationships.

The legacy `Melody.Record` Boolean must not determine published recording availability when canonical Media data is available.

`SchemaV1Melody` exposes:

```text
hasRecording
recordingIds[]
```

where `recordingIds` reference packaged MediaAsset identities.

### Reason

A Boolean cannot represent multiple recordings, stable media identity, media type, ordering, shared recordings, or future media metadata.

### Impact

The authoritative media-aware path is:

```text
MediaAsset + MelodyMedia
        v
MediaSourceData
        v
SchemaV1CanonicalMedia
        v
package-specific media selection
        v
SchemaV1Melody.recordingIds[]
```

The legacy non-media path remains temporarily available for compatibility, but it is not authoritative for published audio media.

------------------------------------------------------------------------

# Decision 057

## Physical Media Root Is Build-Time State

### Decision

Physical source media remains outside the Git repository and is supplied through a configurable media-library root.

`MediaAsset.SourceRelativePath` is relative to that root.

Build Tools convert that source path into a package-relative `media/...` path.

Absolute workstation paths must never enter Application Package JSON.

### Reason

The authoring filesystem is a build concern. Application Packages must remain portable across Android, iOS, desktop, tests, and future distribution mechanisms.

### Impact

The currently verified development root is:

```text
D:\SyriacPlatformMedia
```

This path is not part of the package contract.

The root may be overridden by:

```text
-PmediaLibraryRoot=<path>
```

or:

```text
SYRIACPLATFORM_MEDIA_ROOT
```

------------------------------------------------------------------------

# Decision 058

## Media References, Metadata, and Files Are Emitted Together

### Decision

`recordingIds`, `media-assets.json`, and their selected physical media files must enter the package as one build operation.

Only MediaAssets required by the current package are copied.

### Reason

Publishing recording references without corresponding MediaAsset metadata and physical files would create dangling runtime references.

Copying the complete authoring media library would make packages unnecessarily large and would weaken package isolation.

### Impact

The verified package shape now includes:

```text
content/
|-- melodies.json
`-- media-assets.json

media/
`-- ...
```

A fresh Occasion 2 build produced 13 selected MediaAssets and 13 physical media files with no broken references or missing files.

------------------------------------------------------------------------

# Decision 059

## Initial Media Role Semantics

### Decision

The initial media-role semantics are:

```text
RECORDING
= recording of the melody itself

PERFORMANCE
= recording of the complete liturgical occurrence
```

### Reason

A melody recording and a complete liturgical performance are different domain relationships even when both are represented by audio or video files.

### Impact

The currently completed Build Tools vertical slice implements melody `RECORDING`.

Occurrence-level `PERFORMANCE` and timing/segment integration remain future work.
------------------------------------------------------------------------

<!-- AUDIO-RUNTIME-DECISIONS-060-065 -->

# Decision 060

## Packaged Media Is Canonical Runtime Content

### Decision

`MediaAsset` and Melody `recordingIds` are loaded, validated, indexed, and resolved through the existing Application Package and runtime content architecture.

Audio media must not be loaded through an application-specific side channel.

### Reason

The platform already has one authoritative path for canonical content:

```text
Application Package
    -> validation
    -> RuntimeContent
    -> RuntimeContentIndex
    -> RuntimeContentResolver
    -> repository/service APIs
```

Creating a second media-loading path would bypass package validation and separate media identity from the content relationships that select it.

### Impact

The Core now includes canonical MediaAsset ingestion and runtime lookup.

Melody recording resolution is available through runtime/repository/service APIs.

Applications request recordings through content identity rather than opening package JSON or selecting physical files directly.

------------------------------------------------------------------------

# Decision 061

## Media Resource Resolution Is Separate from Playback

### Decision

Canonical `MediaAsset` identity and package-relative path resolution are separated from native playback through `MediaResourceResolver`.

### Reason

A MediaAsset is a logical package resource.

A native playback engine requires a platform-usable resource reference such as a URI.

These are different responsibilities and may vary independently across embedded, local-cache, remote, or hybrid distribution strategies.

### Impact

The current embedded-package path is:

```text
MediaAsset.path
    -> ComposeResourceMediaResourceResolver
    -> Res.getUri(...)
    -> MediaResource.uri
```

`AudioPlayerBackend` consumes `MediaResource`.

Future iOS, remote, cached, or hybrid resolvers may be introduced without changing canonical MediaAsset identity.

------------------------------------------------------------------------

# Decision 062

## AudioService Owns Canonical Playback State; Native Backends Execute Playback

### Decision

`DefaultAudioService` owns command validation and canonical observable `PlaybackState`.

`AudioPlayerBackend` executes platform playback operations.

### Reason

Shared application logic must not depend on ExoPlayer, AVFoundation, or another platform-specific player API.

At the same time, native playback engines must retain control over actual device playback.

### Impact

The shared Audio domain exposes:

```text
AudioService
PlaybackState
PlaybackStatus
AudioPlayerBackend
```

Android-specific Media3 types remain outside `commonMain`.

The same service contract can later be backed by an iOS implementation.

------------------------------------------------------------------------

# Decision 063

## Native Playback Readiness Is Asynchronous

### Decision

A successful backend command does not itself prove that the native player has reached the requested playback state.

Native state transitions are reported through `AudioPlayerEvent`.

### Reason

Real playback engines prepare media asynchronously.

Treating `prepare()` return as immediate `Ready` would make Core state incorrect and would prevent reliable handling of duration, end-of-media, and asynchronous player errors.

### Impact

The state path is:

```text
load(MediaAsset)
    -> Loading
    -> backend prepare accepted
    -> AudioPlayerEvent.Ready(duration)
    -> Ready
```

Likewise, actual backend events drive:

```text
Playing
Paused
Ended
Error
```

A playback error changes `PlaybackStatus` without permanently destroying the AudioService lifecycle state.

------------------------------------------------------------------------

# Decision 064

## Android Playback Uses Media3 Behind the Platform Boundary

### Decision

The verified Android backend is implemented with AndroidX Media3 / ExoPlayer inside `androidApp`.

### Reason

Media3 provides the native Android playback lifecycle required by the platform while preserving a clean separation from shared Core contracts.

### Impact

`AndroidAudioPlayerBackend` is platform-specific.

Media3 is an Android dependency only.

No Android Media3 type is exposed by `AudioService`, `MediaResource`, or other common contracts.

The Android backend translates native callbacks into `AudioPlayerEvent`.

------------------------------------------------------------------------

# Decision 065

## Recording Selection Follows the Resolved Effective Melody

### Decision

Application playback for a contextual hymn derives recording availability from the hymn's resolved `effectiveMelody`.

The application must not hard-code a MediaAsset identity as the production selection path.

### Reason

The Author Database and Build Tools determine the canonical Melody relationships.

The runtime already resolves the effective Melody for the contextual hymn occurrence.

AudioService must play the MediaAsset selected by content/runtime resolution rather than interpreting liturgical relationships itself.

### Impact

The verified application path is:

```text
ResolvedLiturgicalItemTarget.Qolo
    -> effectiveMelody.id
    -> ContentService.loadMelodyRecordings(...)
    -> MediaAsset
    -> AudioService
```

A temporary hard-coded MediaAsset smoke test was used only to verify the first Android backend and was then removed.

Manual Android verification confirmed that the recording selected by this real-content path matches the Melody represented in the Author Database.

The current UI uses the first available recording as the initial verified behavior.

A future explicit policy is still required when more than one recording is available.

------------------------------------------------------------------------

## Runtime Audio Verification Baseline

The real-content Android playback milestone is:

```text
4e0e599
```

The supporting Android backend milestone is:

```text
f707940
```

The runtime audio architecture remains deliberately incomplete in the following areas:

- final AudioService registration/ownership through PlatformContext;
- continuous playback-position reporting;
- multiple-recording selection policy;
- queue / Play All;
- iOS backend;
- occurrence-level PERFORMANCE media;
- timing/segment-driven verse synchronization.

These are follow-on requirements and must extend the verified path rather than bypass it.

------------------------------------------------------------------------

<!-- AUDIO-DECISIONS-066-067-2026-08-27 -->

# Decision 066

## Performer Is Optional Descriptive Media Metadata

### Decision

`MediaAsset` may carry an optional `performer` string for human-readable identification of a recording.

The performer string does not participate in `MediaAssetId` identity and does not require a separate performer entity at the current stage.

### Reason

The immediate real requirement is to distinguish multiple recordings of the same Melody for application selection.

A free text performer value is sufficient for the verified data and avoids introducing an identity/catalog subsystem before a real requirement exists.

If two performers later require disambiguation, the authored display value may include additional descriptive information such as a year.

### Impact

The verified path preserves `performer` through:

```text
Author Database
    -> controlled Media export
    -> Build Tools source/canonical/package models
    -> media-assets.json
    -> Core MediaAsset
    -> ContentService
    -> Reference Application
```

The field remains nullable so older or unnamed media assets remain valid.

------------------------------------------------------------------------

# Decision 067

## Multiple Melody Recordings Are Selected Explicitly by the Application

### Decision

When the resolved effective Melody has more than one recording, the application presents the available recordings and allows the user to choose the active `MediaAsset`.

The current Reference Application uses performer metadata as the human-readable choice label when available.

### Reason

`Melody.recordingIds` is already an ordered list and `ContentService.loadMelodyRecordings(...)` already returns all corresponding `MediaAsset` values.

Selecting only the first recording would discard valid authored alternatives.

The AudioService should not choose among Melody recordings because interpreting Melody relationships belongs to content/runtime/application selection, not playback execution.

### Impact

The verified selection path is:

```text
Resolved contextual Qolo
    -> effectiveMelody
    -> ContentService.loadMelodyRecordings(...)
    -> ordered List<MediaAsset>
    -> user selects recording
    -> selected MediaAsset
    -> AudioService
```

For one recording, the existing simple playback behavior remains.

For multiple recordings:

- the first item is the initial selection;
- performer choices are displayed;
- changing selection stops previous playback;
- changing selection does not automatically start playback;
- the existing Play / Pause / Stop / Seek behavior operates on the selected recording.

Occasion 107 / Melody 1067 was the first real end-to-end verification case:

```text
MediaAsset 370 -> روفو عطالله
MediaAsset 371 -> ياسر عطالله
```

Manual Android verification confirmed smooth switching and correct playback controls for both recordings.

This decision supersedes the temporary statement in Decision 065 that the UI uses the first available recording as the final behavior. The first recording remains only the initial selection when several are available.

------------------------------------------------------------------------

## Phase 9 Pause Checkpoint

Verified implementation baseline:

```text
eda3274
```

Before the development pause, all of the following were verified:

```text
stable playback commands
continuous Android position reporting
state-aware playback controls
seek bar
performer metadata
multiple recordings per Melody
explicit recording selection
Android real-content execution
```

Verification passed:

```text
:shared:allTests
:shared:check
:androidApp:assembleDebug
```

The next engineering decision should address `AudioService` lifecycle and ownership.

The existing platform-neutral playback contracts and the now-verified multiple-recording behavior should be preserved while that ownership boundary is finalized.

<!-- AUDIO-DECISIONS-068-069-2026-09-01 -->

------------------------------------------------------------------------

# Decision 068

## AudioService Lifecycle Is Owned by the Platform Service Graph

### Decision

`AudioService` lifecycle is owned by the platform bootstrap/kernel
architecture rather than directly by the Android Activity.

The Android application host creates the platform-specific
`AndroidAudioPlayerBackend` and injects it through
`PlatformDependencies`.

`DefaultPlatformServices` creates `DefaultAudioService` when an audio
backend is available.

`PlatformBootstrap` registers the AudioService with `PlatformKernel`.

`PlatformContext.shutdown()` is the application-facing shutdown boundary.

### Reason

The previous Activity-owned service construction was sufficient for
proving Android playback but left ownership outside the platform service
architecture.

That intermediate arrangement weakened the intended boundary:

```text
platform-specific host
    -> supplies platform-specific dependency

platform
    -> owns reusable service construction and lifecycle
```

AudioService already implements `PlatformService`, so its initialization
and shutdown should follow the same platform lifecycle discipline as
other services.

### Impact

The verified ownership path is:

```text
MainActivity
    -> AndroidAudioPlayerBackend
    -> PlatformDependencies
    -> DefaultPlatformServices
    -> AudioService
    -> PlatformBootstrap
    -> PlatformKernel
    -> PlatformContext
    -> App
```

The shutdown path is:

```text
PlatformContext.shutdown()
    -> PlatformKernel.shutdown()
    -> DefaultAudioService.shutdown()
    -> AudioPlayerBackend.release()
    -> ExoPlayer.release()
```

`PlatformService` now has a default `shutdown()` hook.

`PlatformKernel` forwards shutdown to registered services.

`AudioPlayerBackend` has a common `release()` contract.

`DefaultAudioService.shutdown()` detaches its event listener, releases
the backend, clears loaded-resource state, resets canonical
`PlaybackState`, and returns its runtime lifecycle state to
`NotInitialized`.

Repeated shutdown is safe and does not repeatedly release the backend.

Platforms without an audio backend remain valid and expose
`PlatformContext.audio = null`.

The verified implementation commit is:

```text
336be6776870e0ae041ba45d79e59fa4bf48e515
Integrate audio service lifecycle with platform bootstrap
```

Verification passed:

```text
:shared:allTests
:shared:check
:androidApp:assembleDebug
```

Manual Android testing confirmed that previously verified playback,
seeking, performer selection, and multiple-recording behavior remained
unchanged after lifecycle ownership moved into the platform.

------------------------------------------------------------------------

# Decision 069

## Author Database Schema Snapshot Must Reflect the Authoritative Database State

### Decision

The version-controlled Author Database schema snapshot is regenerated
from the same authoritative Access database used for current authoring
and media export.

The optional `MediaAsset.Performer` field and the official media-export
query are part of that authoritative source state.

Generated `tables.json`, `relationships.json`, and `indexes.json` are
accepted as a unit when they are reproducible from that database rather
than manually editing only the newly desired field.

### Reason

Adding `Performer` exposed that the previously committed schema snapshot
predated other structural state already present in the current Access
database.

A selective hand-edited snapshot would no longer be an honest export of
the authoritative schema.

At the same time, generated Access relationship/index names needed to be
shown stable rather than assumed stable.

Therefore `ExportAuthorDatabaseSchema()` was executed twice without
modifying the database and SHA-256 hashes were compared.

The hashes were identical for all three generated schema files.

This established deterministic output for the current database state.

### Impact

`MediaAsset` now includes:

```text
Performer
Short Text
size 255
nullable
```

The official `ExportMediaAssets` query now exports:

```text
MediaAssetID, MediaType, SourceRelativePath, Performer
```

The source/snapshot synchronization commit is:

```text
b56fdeacce12c98068e623610e55c3cf9a66c40e
Sync performer metadata in author database schema
```

The committed snapshot also records the current Access-generated
relationship/index names and the current `AllowZeroLength` state visible
in the authoritative database.

These schema changes must not be attributed to adding ordinary content
rows, such as additional texts in Occasion 107.

Future schema synchronization should follow the same rule:

```text
authoritative Access schema
    -> official exporter
    -> deterministic generated snapshot
    -> review
    -> selective Git staging of schema/exporter files
```

Generated reference-application packages remain a separate development
fixture and must not be swept into schema commits.

------------------------------------------------------------------------

## Phase 9 Verified Checkpoint

Current repository baseline:

```text
b56fdeacce12c98068e623610e55c3cf9a66c40e
```

The reusable Android audio foundation has now verified:

```text
content-driven MediaAsset resolution
stable playback command semantics
continuous position reporting
seek behavior
performer metadata
multiple recordings per Melody
explicit recording selection
platform-owned AudioService lifecycle
backend release through PlatformContext shutdown
Author Database performer/schema synchronization
```

The next engineering task is no longer AudioService ownership.

The next implementation milestone must be selected deliberately from the
remaining Roadmap items while preserving this verified architecture.

------------------------------------------------------------------------

<!-- DECISION-070-MULTIPLE-MELODY-SELECTION-2026-09-02 -->

------------------------------------------------------------------------

# Decision 070

## Ambiguous Melody Candidates Require Explicit Application Selection

### Decision

When a contextual Qolo resolves to more than one valid Melody candidate
and no single `effectiveMelody` is established, the application must
present those candidates and require explicit user selection.

The runtime must preserve the authored candidate set and must not choose
one arbitrarily.

### Reason

The Author Database and Build Tools establish which Melodies are valid
for the contextual Qolo/Qinto relationship.

More than one valid candidate is therefore meaningful authored data, not
an error state and not permission for the application or AudioService to
select the first item silently.

The responsibility boundary is:

```text
Author Database / Build Tools
    -> determine valid contextual Melody candidates

Runtime
    -> preserve and resolve the candidates

Application
    -> obtain the user's explicit Melody choice

ContentService
    -> resolve recordings for the selected Melody

AudioService
    -> play the selected MediaAsset
```

AudioService must not interpret Qolo, Qinto, or Melody-candidate
relationships.

### Export scoping rule

For Occasion export, Melody rows are scoped by the contextual Qinto when
that Qinto is known:

```text
ExistsIn.QintoN > 0
    -> same QoloN and same QintoN only

ExistsIn.QintoN = 0 or Null
    -> all Melodies for that QoloN
```

A concrete Qinto must not implicitly receive `Melody.QintoN = 0`
variants.

### Application behavior

The verified UI policy is:

```text
effectiveMelody != null
    -> use effectiveMelody

effectiveMelody == null and one candidate
    -> use the unique candidate

effectiveMelody == null and multiple candidates
    -> require explicit selection
```

Changing the selected Melody:

- stops previous playback;
- clears pending auto-play;
- clears the selected recording;
- resets seek state;
- does not itself start playback.

After Melody selection, the existing multiple-recording policy from
Decision 067 remains in force.

### Verification

The first real end-to-end case is:

```text
Occasion 64
Qolo 224
Qinto 2
Melody candidates: 294, 295
```

The generated package preserved both candidates. Runtime resolution
preserved both candidates. Android manual testing verified explicit
selection and correct playback behavior for either Melody.

The implementation milestones are:

```text
88d0efc  Scope occasion melodies by Qinto
03014ab  Support multiple melody selection in hymn details
```

Verification passed:

```text
:shared:allTests
:shared:check
:androidApp:assembleDebug
```

### Next consequence

With Melody choice, recording choice, playback controls, seek behavior,
position reporting, and AudioService lifecycle now stabilized, the next
selected audio milestone is a reusable Playback Queue / Play All flow.

That queue must extend the existing content-driven selection path rather
than create a parallel media-selection mechanism.

------------------------------------------------------------------------

------------------------------------------------------------------------

# Decision — Prayer Play All Queue Boundary

## Decision

Prayer Play All is orchestration above the existing `AudioService`.

The queue is built from the ordered resolved contents of one `RuntimePrayerSequence`.

For each playable Qolo occurrence:

1. use `effectiveMelody` when it exists;
2. otherwise enqueue all author-valid Melody candidates in runtime order;
3. for each queued Melody, enqueue exactly one recording;
4. prefer the user's selected recording when applicable, otherwise use the first available recording;
5. skip a Melody that has no recording.

`PlaybackQueueController` receives already-resolved `PlaybackQueueEntry` values and advances them through the existing single-resource `AudioService`.

## Reason

Prayer Play All is a liturgical/content orchestration concern, while `AudioService` is a reusable playback capability for one `MediaAsset`.

Multiple Melody candidates represent author-valid musical alternatives or sequential parts. In hands-off Prayer Play All, they must not be arbitrarily reduced to one candidate.

Multiple recordings of the same Melody have different semantics: they are alternate performances/recordings, so automatic playback chooses one rather than playing every recording.

Keeping these decisions outside `AudioService` prevents Prayer, Qolo, and Melody semantics from leaking into the audio domain.

## Impact

``` text
Prayer / ordered resolved liturgical items
        ↓
PrayerPlaybackQueueBuilder
        ↓
ordered PlaybackQueueEntry list
        ↓
PlaybackQueueController
        ↓
selected MediaAsset
        ↓
AudioService
        ↓
Ended
        ↓
next queue entry
```

Interactive Hymn Details may still require explicit Melody selection when multiple candidates exist. Prayer Play All follows the separate hands-off policy of playing all author-valid candidates in order.

Pause/resume preserve queue position. Stop cancels the queue session. Completion occurs after the final queue entry.

Implemented and verified in:

``` text
4fc1e44 — Add prayer Play All playback queue
fb78b17 — Remove BOM from App source
```

------------------------------------------------------------------------

# Decision --- Generated Content Must Remain Outside Source Resources

**Date:** 2026-09-02

## Decision

Generated Application Package content and copied package media must not be
stored as tracked resources under the shared source tree.

The authoritative development flow is:

``` text
Author Database
        ↓
Build Tools
        ↓
Generated Content Package
        ↓
Build-time staging
        ↓
Reference Application
```

Stable software resources such as fonts and drawables remain source
resources. Generated liturgical content remains generated data.

## Reason

The generated package is derived from the Author Database and Build Tools.
Keeping a generated copy inside `src` creates two apparent authorities for
the same content and risks stale data being committed with software changes.

Separating generated content from source resources provides a clearer
boundary:

``` text
Git / source tree
    = software, contracts, tests, documentation, stable UI resources

Author Database + media library
    = authoritative authored content and physical media

build/
    = generated package and development resource staging
```

## Development Configuration Decision

The Reference Application needs a convenient way to select real content
during development without reintroducing generated data into Git.

A repository-root local file is therefore used:

``` text
development-content.properties
```

It is ignored by Git. A tracked example file documents the supported
settings.

The selected `occasionId` is a build-time concern, not an in-application
runtime selection. The Reference Application therefore does not own an
Occasion-selection screen for choosing which package is compiled into a
development build.

An explicit Gradle `occasionId` property may still override the local
configuration for command-line or controlled build use.

## Software-Only Build Isolation

Local development configuration must not cause ordinary shared-module tests
to require Author Database exports or the media library.

Generated development content is activated for the Android Reference
Application build, or when explicitly requested through the Gradle
Occasion property.

This preserves the ability to test the platform software independently of
local authored data.

## Compose Resource Staging

Compose Multiplatform resource generation requires static resource
accessors and generated package files to be visible in the activated
development resource tree.

The build therefore stages:

``` text
src/commonMain/composeResources/
        +
generated Occasion package -> files/
        ↓
build/generated/developmentComposeResources/
```

This is a build-output merge only.

It does not make generated content a source resource and does not move
static software resources out of their tracked source location.

## Impact

- Generated package data is no longer committed as shared source resources.
- The Author Database / Build Tools path remains authoritative for generated
  application content.
- Developers select the Reference App Occasion through local build
  configuration.
- Shared software tests remain usable without generated development data.
- Android Studio Run can build and stage the selected real Occasion
  automatically.
- Static fonts and drawables remain version-controlled software resources.
- The Application Package physical contract is unchanged.
- A future development chooser may edit the local configuration, but package
  selection remains a build-time responsibility rather than application UI
  state.

## Verification

The architecture was verified with Occasion 64 through Gradle build tasks
and a successful Android Studio emulator run. Existing Reference Application
behavior continued to operate after removal of the tracked generated package
from `src`.



------------------------------------------------------------------------

<!-- AUTHOR-DB-PERFORMANCE-TIMING-DECISIONS-2026-09-28 -->

# Decision 071

## Contextual Recordings Use Reusable Media Assets

### Decision

A complete liturgical performance is attached to a contextual
`LiturgicalItem` occurrence through a recording-use relationship rather
than by making the physical recording belong exclusively to that
occurrence.

In the current Author Database this relationship is implemented by:

``` text
ExistsIn
    -> ExistsInMedia (Role = PERFORMANCE)
    -> MediaAsset
```

The same `MediaAsset` may be referenced by several `ExistsInMedia`
rows when the recording is genuinely the same reusable performance.

### Reason

Physical media identity and liturgical usage are different concerns.

Duplicating a MediaAsset for every liturgical occurrence would duplicate
the same resource, complicate file lifecycle management, and make shared
timing unnecessarily difficult.

This follows the same architectural principle already used for melody
recordings: relationships describe usage while `MediaAsset` identifies
the reusable media resource.

### Impact

`ExistsInMedia` carries contextual concerns such as authored order,
role, publication state, and timing-set reference.

For PERFORMANCE media, `publicationStatus` is required and currently
uses `PUBLISHED` or `ARCHIVE`.

Deleting one usage must not destroy a MediaAsset still used elsewhere.

The Author Database schema also uses required unique
`MediaAsset.ContentHash` metadata for duplicate protection; the hash
does not replace `MediaAssetID` as logical relationship identity.


------------------------------------------------------------------------

# Decision 072

## Recording Timing Is a Reusable Segmentation

### Decision

Text-level timing is modeled as a reusable segmentation of a recording:

``` text
MediaAsset
    -> MediaTimingSet
    -> ordered MediaSegment
    -> ExistsInTextMediaSegment
    -> ExistsInText
```

An `ExistsInMedia` recording use references one timing set when timing
is available. Several recording uses may share that timing set only when
they use the same recording and the same segmentation.

The text-side mapping uses the contextual occurrence
`ExistsInText.ID`, not reusable `TextID`.

### Reason

Timing describes where a performed occurrence appears inside one
recording. It therefore belongs to neither the reusable Text alone nor
the liturgical occurrence alone.

Separating the reusable segmentation from its consumers allows one
authoritative timing map to serve several legitimate uses of the same
performance.

Using `TextID` would be incorrect because the same reusable Text may
occur in different liturgical contexts with different performance
relationships.

### Impact

`MediaSegment.Sequence` defines segment order.

`StartMs` and `EndMs` are nullable in the Author Database so timing
may be authored progressively.

A timing structure can therefore exist before actual timing values have
been entered. Authoring logic distinguishes this from a timing set that
already contains real Start/End values.


------------------------------------------------------------------------

# Decision 073

## Structural Text Changes Invalidate Recording Segmentation

### Decision

Adding or deleting a contextual text occurrence invalidates timing
segmentation associated with that text structure.

When a timing set is shared, invalidation applies to every recording use
that references that timing set.

Invalidation removes the timing structure but preserves the recording
relationship, MediaAsset, and physical audio file.

Direct correction of `SortInPra` does not automatically invalidate
timing. Petgomo assignment also does not invalidate timing.

### Reason

A timing map is meaningful only relative to the sequence of contextual
text occurrences for which it was authored.

Keeping an old segmentation after adding or deleting a verse would
silently associate timestamps with the wrong textual structure.

A shared timing set is one authoritative segmentation. It cannot remain
valid for one consumer while the same shared object is considered
invalid for another.

By contrast, an author may correct an erroneous sort value without
changing the actual performed/text segmentation. Automatically deleting
timing on every sort edit would therefore destroy valid authoring work.

Petgomo assignment does not alter the recorded stanza segmentation.

### Impact

The verified Author Database workflow warns the author when actual
timing values exist before a structural text edit.

When the edit proceeds:

1. all `ExistsInMedia` references to the affected timing set are
   detached;
2. the `MediaTimingSet` is deleted;
3. relational cascade removes its MediaSegments and text-segment
   mappings;
4. recordings and physical media remain intact.

The same rule is used whether the timing set has one consumer or several.


------------------------------------------------------------------------

# Decision 074

## Recording Deletion Must Respect Shared Ownership and Remove Orphan Timing

### Decision

Deleting a recording-use relationship removes only resources that are no
longer legitimately referenced.

Timing associated exclusively with the deleted final use must not remain
as orphan authoring data.

A MediaAsset and its physical file are deleted only when no remaining
media relationship requires them.

### Reason

The media model deliberately supports reuse.

Unconditionally deleting the underlying file would break other
liturgical or melody relationships. Conversely, retaining timing sets
after their final relevant recording relationship disappears would leave
invalid authoring state.

### Impact

Deletion logic checks remaining references before deciding whether the
MediaAsset/file can be removed.

This lifecycle was manually verified for both shared and final-use
cases.


------------------------------------------------------------------------

# Decision 075

## Access Timing Storage Is an Authoring Representation, Not the Platform Time Contract

### Decision

The current Access timing fields retain their historical names
`StartMs` and `EndMs`, but their stored Long values are interpreted
as display-shaped `MMSSmmm`, not as canonical elapsed milliseconds.

Example:

``` text
319104 -> 03:19.104 -> 199104 elapsed milliseconds
420690 -> 04:20.690 -> 260690 elapsed milliseconds
```

The Author Database playback helper converts the stored representation
to elapsed milliseconds before seeking.

The platform domain treats timing as elapsed media time. Build/package
code must convert source representation explicitly when its contract
requires canonical milliseconds.

### Reason

Manual Access entry is optimized around the human-readable
`MM:SS.mmm` form. Changing the existing storage representation solely
to match the field name would require unnecessary data migration and
risk working authoring behavior.

At the same time, silently treating `MMSSmmm` as milliseconds produces
incorrect playback positions.

The source representation and the platform/runtime time contract must
therefore remain explicitly separated.

### Impact

Author Database code may preserve the current storage convention.

Build Tools must not copy these numeric values into a millisecond-based
package field without conversion.

Future platform storage is free to use canonical elapsed milliseconds or
another explicitly specified representation without changing the domain
model.


------------------------------------------------------------------------

# Decision 076

## Access Timed Preview Uses MCI with a CBR Authoring Convention, Not a Platform Codec Rule

### Decision

The current Access authoring preview continues to use Windows MCI because
it is simple, already integrated, and adequate for the authoring task
when timed MP3 material is exported as Constant Bit Rate.

The verified timed-preview convention is:

``` text
MP3
44100 Hz
Constant Bit Rate (CBR)
192 kbps
```

This convention applies to the Access/MCI preview workflow only.

It is not a SyriacPlatform domain rule, Application Package rule, or
permanent runtime codec requirement.

### Reason

Real testing showed that an original MP3 could follow the authored
timestamps while a newly exported Audacity Preset/Standard VBR file
produced progressively inaccurate MCI seeking.

Exporting the test material as CBR corrected the observed seeking
problem.

Replacing the Access player at this stage would add implementation
complexity without improving the authoritative content model.

The production platform already has a modern playback boundary:
platform-neutral `AudioService` plus platform-specific backends such as
Android Media3 / ExoPlayer. It must not inherit a limitation of the
legacy Access preview mechanism.

### Impact

Authoring staff can use the verified CBR convention when precise
text-level preview is required in Access.

VBR is not classified as invalid media by the domain.

MCI does not enter Core contracts, package identity, or runtime media
architecture.

A future Author Database preview implementation may replace MCI without
requiring a domain or package migration.


------------------------------------------------------------------------

# Decision 077

## PERFORMANCE Timing Must Extend the Existing Runtime Media Architecture

### Decision

When occurrence-level PERFORMANCE recordings and text timing are brought
into Build Tools and runtime, they must extend the existing canonical
media path rather than introduce a second playback architecture.

The existing boundaries remain authoritative:

``` text
content/runtime resolves media relationships
        ->
MediaAsset
        ->
AudioService
        ->
platform playback backend
```

Timing/segment resolution belongs above the native player boundary.

### Reason

Phase 9 already established canonical MediaAsset ingestion, content-based
recording resolution, platform-owned AudioService lifecycle, Android
Media3 playback, recording selection, and Prayer Play All.

PERFORMANCE media changes how content selects a MediaAsset and which
interval is requested; it does not create a different kind of playback
engine.

A parallel PERFORMANCE player would duplicate lifecycle, state, error,
resource-resolution, and native backend behavior.

### Impact

The newly verified Author Database timing model is a source-model
checkpoint, not permission to bypass existing Core media contracts.

Future implementation should add explicit package/runtime representations
for:

``` text
ExistsInMedia PERFORMANCE semantics
MediaTimingSet
MediaSegment
TextOccurrence-to-segment mapping
```

and then expose resolved interval playback through the established media
architecture.

Verse synchronization and interval playback remain future runtime work
until deliberately selected in the Roadmap.

---

# Decision 078 — Shared Reading Navigation and Authored Occurrence Order (2026-11-23)

The next-occurrence arrow belongs at the bottom of the shared `HymnDetailsScreen` and is driven by an optional callback provided by each application's navigation layer. The shared reading component does not own prayer ordering or app destinations. Both melody-linked Qolo and non-melodic text occurrences are valid navigation targets; a missing melody must not suppress the arrow. The arrow is hidden when there is no next navigable occurrence. Switching occurrences stops audio, clears occurrence-specific melody/notation selection, and resets scroll to the beginning.

The Occasion application currently obtains the ordered prayer items via `loadOccasion` and filters to `Qolo` and `NonMelodicText`. Shhimo retains the current prayer's item IDs in its session ViewModel. Both Android entry points must be updated when the shared Shhimo callback contract changes; omission caused and then fixed a Kotlin compile error.

The first three Occasion navigation screens were aligned visually with Shhimo (centered headers, thin divider, unobtrusive text rows, surface background). They are **not yet one shared composable**: only the hymn reader is shared. Keep the distinct Occasion and Shhimo content/navigation logic separate from reusable presentation components.

Implementation through `73b9281`; user approved the current UI and reported satisfactory behavior. A fresh automated build/test result is not independently recorded.

------------------------------------------------------------------------

# Decision 079 — Eight Qine Must Resolve Melody Alternatives Without Duplicating Text (Verified 2026-11-24)

The next requested task is to inspect how the Author Database indicates that a liturgical item can use any of eight melodies according to `qinto` (ܩܝܢܬܐ). Follow Access tables/relationships and exported CSVs through Build Tools, package DTOs, runtime content resolution and melody/recording/notation selection. Do not assume all eight alternatives are exported or that the current mapping is correct. Preserve the identity and order of the liturgical occurrence and its canonical text; do not manufacture eight copies of the text. Record the observed source representation and root cause before implementing or changing schema.

------------------------------------------------------------------------

## Resolution and verified implementation (2026-11-24)

- `ExistsIn.QintoN = 22` (ܐ - ܚ) denotes a weekly choice among ordinary qine 1–8, not a ninth melody or a recording classification. QintoN 9 and other fixed qine remain distinct.
- Preserve the authored occurrence ID, verse IDs and order. Build Tools export melody groups/members, qinto definitions and melody-to-qinto assignments; weekly candidates are resolved at runtime for the selected qinto.
- `ExistsInMedia.QintoN` is an optional classification of a contextual PERFORMANCE relationship. Weekly performance selection matches the selected qinto; null is not implicitly all eight. Melody recordings and notation follow the selected melody.
- The Shhimo session owns weekly selection. The eight-button selector is a temporary testing UI, not the final design.
- Runtime resolves the display title from the selected qinto dictionary entry on a copy of the item, leaving authored data and fixed-qinto occurrences unchanged (3c8cf98).
- The author confirmed correct weekly melody, recording, notation and qinto-title behavior on Android. Earlier package correction ec1dfa0 supplied the missing qinto dictionary and melody assignments. The final title correction was manually verified; no fresh automated regression result is recorded for it.

------------------------------------------------------------------------

# Decision 080 — Weekly Shhimo Membership Is an Explicit Occasion Relationship (2026-11-24)

## Decision

Book provenance and liturgical usage must remain separate. Do not move occurrences to another book or deduplicate by text merely to make weekly navigation work.

For the current Shhimo book (BookN = 1), weekly content requires DayN 1–7 and an explicit OccaExis relationship with OccN = 0. The Access join is ExistsIn.ID = OccaExis.ExistInID (not ExistsInID). DayN = 0 represents non-weekday-specific usage, including date-based or general services.

## Evidence

The investigation found identical ordered text references in pairs 314/10215, 315/10216 and 7815/10217. Each pair shares book, day, prayer, sort and qolo; the first member has OccN = 0 and the second OccN = 39. These are distinct contextual occurrences, not duplicated melody alternatives.

The Access grouped query for BookN = 1 and DayN 1–7 returned 406 membership rows for OccN = 0 and 25 for other occasions (34: 1; 36: 3; 37: 4; 39: 11; 40: 4; 380: 2), with no null group. These are relationship counts, not independently verified distinct occurrence counts.

## Implementation and verification

- e7dae0e: export OccaExis.csv with book data without narrowing the general book export.
- 40011c3: require that CSV in the Shhimo daily package CLI and select occurrence IDs having OccN = 0 before invoking the package builder. A set prevents repeated membership rows from multiplying occurrences. Existing book/day planning remains in place.
- The author confirmed that unintended liturgical repetitions disappeared and weekly media selection continued to work. No Access data migration was needed for this fix. The actual final package item count was not reported.
- Scope: the membership filter currently lives in the Shhimo CLI, not every possible direct invocation of the package builder. Future entry points must preserve this policy.

## Next work

Design the final weekly qinto selector and Shhimo presentation. Add targeted automated regression coverage for membership filtering and selected qinto titles. Review authoring recording move/link workflows for preservation of optional QintoN before declaring that lifecycle fully verified.

------------------------------------------------------------------------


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

## Phase 11 Android acceptance — 2026-12-05

Code checkpoint d4798d6; pre-acceptance documentation checkpoint a646106; branch feature/search-domain. Author reported successful full shared Android host regression and both debug builds: `./gradlew.bat :shared:testAndroidHostTest :androidApp:assembleDebug :shhimoApp:assembleDebug`, BUILD SUCCESSFUL in 32s, 109 tasks (20 executed, 10 from cache, 79 up-to-date). Existing Kotlin/Compose/Android deprecation and redundancy warnings remain non-blocking. Individual XML test reports and a post-refresh device run were not supplied. Earlier practical acceptance of favorites and service menu in both apps was reported by the author.

Phase 11 accepted for current Android functional scope: contextual favorites with stable authored identities, versioned local JSON and atomic Android persistence adapter, current liturgical ordering and display labels, shared service menu and localized direction-aware controls. Existing preferences retained; no qinto in favorite identity. Missing/ambiguous targets retained without silent remapping. See UserDomain-Phase11.md for design and limitations.

Deferred verification: actual package replacement and multi-day Occasion coverage, Android persistence instrumentation, iOS, process-death, and inline prayer-only favorites. Final About/version/rights/privacy metadata and backup policy belong to production readiness. No release, beta increment, tag or merge. Next: Phase 12A content audit, package sizes and release/update compatibility, then Phase 13 iOS foundation, then Phase 12B production policies and distribution.

## 2026-12-08 — Phase 12A.1 baseline and architectural inventory

Baseline repositories:
- SyriacPlatform: a41f02b6, feature/search-domain.
- SyriacAuthorDB: 2e2260f,
  cleanup/access-stabilization-20261105.

The author synchronized both repositories on Surface Pro 11
and preserved all existing untracked local files.

Baseline Android host tests, both debug application builds
and Build Tools tests completed successfully.

### Distribution artifact observation

APK inspection confirmed that three local backup directories
under Shhimo debug assets were included in the APK.

The directories were relocated outside the repository
without deletion.

An incremental rebuild removed their ZIP entries but did
not materially reduce the APK file size.

A targeted Shhimo clean rebuild reduced the APK size
from 2378.94 MiB to 952.50 MiB.

Final verification:
- 818 total APK entries.
- 575 Shhimo package entries.
- Zero backup entries.
- Five residual intermediate backup directories were empty.

The exact internal cause of retained incremental APK size
was not established.

Engineering decision: distribution verification must inspect
the actual APK or other distribution artifact, not only
the source package directory.

### Architectural review

Reviewed relevant source validation, package validation,
canonical mapping, media selection, package writing,
package loading, AuthorDB export procedures and Gradle
host-test infrastructure.

Existing validation mechanisms will be reused rather
than duplicated.

Four independent audit responsibilities were established:
- Integrity.
- Coverage.
- Compatibility.
- Distribution.

Audit operations must not modify source content or packages.

Shhimo-specific completeness requirements must remain
separate from shared package integrity rules.

Missing content must not automatically be classified
as invalid content.

Existing stable authored identities and contextual
favorite identities must be preserved.

The Access exporter snapshots in the two repositories
differ. The live Access module must be verified before
any exporter synchronization or replacement.

No standalone JVM target or additional architectural
dependency is currently justified without further evidence.

### Handoff

The detailed findings AUD-001 through AUD-017,
coverage matrix, implementation sequence and acceptance
criteria are recorded in:

ProductionReadiness-Phase12A.md

Phase 12A.1 is complete for planning purposes.
The review was targeted, not an exhaustive review
of every source file or test body.

Next: 12A.2.1 — Audit result model.

No production code changes or release actions were
performed during this baseline phase.

## Phase 12A.2 — Content Integrity Audit acceptance — 2026-12-08

Accepted within implemented Build Tools and Android host scope.
Platform checkpoint ab77b74; AuthorDB a8cf87b.
Source and media audits, shared package integrity and standalone package audit
implemented. Old/new Shhimo and Occasion 379 passed real package audits;
missing-media negative test failed as intended. Media audit retained
14 incomplete findings and one extension warning, with zero errors.
New Shhimo package preserved separately (469 items, 2503 occurrences).
Live Access exporter synchronized in both repositories; author confirmed
local normalized text equality. No database mutation.

Final full regression with --rerun-tasks: BUILD SUCCESSFUL in 1m 25s,
112 tasks executed, including Build Tools, shared Android host tests and
both debug builds. Individual test reports and device tests not inspected.
See ProductionReadiness-Phase12A.md section 15 for commands, checkpoints,
audit register dispositions and limitations. No release, merge or version change.

Next: 12A.3 — Content Coverage Audit.

## Phase 12A acceptance — 2026-12-09

Code checkpoint 171985fa955c94f06f39c02a890bca5e692d57f1;
branch feature/search-domain; AuthorDB a8cf87b. All eight steps accepted
within current Build Tools, Android host and tested Shhimo device scope.
See ProductionReadiness-Phase12A.md sections 16–20 for evidence, limitations
and deferred findings. Same-version signed APK update retained user data;
subsequent explicit uninstall reset it. Local signing property configured.
Device functional tests passed as reported; historical bitmap drawing crashes
only in supplied log, memory snapshots from different PIDs. No claim of
leak-free operation, universal image safety, installed size or iOS readiness.
Occasion 379 shared audits passed; equivalent device update not tested.
Size optimization deferred by author decision. No release, version increment,
tag or merge. Next: Phase 13 iOS Foundation, then Phase 12B.

Engineering rationale: compare contextual authored identities rather than
generated sequence IDs; keep audits read-only; fingerprint package bytes for
traceability rather than authentication. Preserve original media and both
melody/performance relationships; defer compression and hosting. Separate
local beta signing configuration from production policy. Treat device snapshots
as observations rather than proof of absence of leaks.

## Shared internal-page visual design acceptance — 2026-12-16

### Decision

Retain the accepted LG.1–LG.7 glass treatment for action controls and the
shared parchment reading surface. Extend both to the internal lists of
Shhimo and Occasions but do not put clickable liturgical list titles in
decorative glass containers. Use centered, directly clickable titles
with a subtle warm glyph shadow and consistent touch target sizing.
Keep each application's first/home page separately designed.

### Reason

Testing SN.1–SN.3 established that full-width capsules were visually
busy, content-sized capsules improved proportions but appeared gray,
and even warm translucent capsules did not harmonize with bare
manuscript parchment. The author preferred SN.4's quiet manuscript-like
text presentation and explicitly accepted it. Glass is appropriate for
actions rather than every piece of navigable content. Shared tokens
and components avoid parallel divergent implementations. No backdrop
blur or extra rendering dependency is justified by the accepted effect.

### Impact and verification

Branch `feature/shared-navigation-ui`, code `fd5ccc70f7cf744f944e62156e55f8782c427be4`.
See `PlatformVisualDesign.md` for exact visual tokens, intermediate
checkpoints, Android page scope and the local parchment asset.
Earlier both-app device-functional testing and final visual acceptance
are author-reported; automated final logs, profiling and iOS
verification are separate pending checks. Preserve the accepted
Phase 12A base and the Phase 13 / Phase 12B sequence. Do not infer
a production release, version increment, merge or home-page acceptance.

## Shhimo home design and current-weekday hint — 2026-12-17

The author accepted HP.5 (`d70e1be`) after checking the portrait and
landscape home, day and prayer pages, then requested current-day
emphasis. Preserve the approved static weekly design: flat burgundy
velvet, original medallion, gold Syriac names and book inscriptions.
The date hint is presentation-only and must not infer liturgical
rollover, qinto or selected-session state. Share the style and refresh
logic; obtain local civil weekday from a platform date adapter. HP.6
verification is pending; do not treat this as an iOS or production
acceptance. Occasions home remains a separate design.

## Search visual finish — 2026-12-17

After author acceptance of the Shhimo weekday highlight (`67c85c2`),
reuse the existing directional BackNavigationButton on SearchScreen,
and scope a pale yellow-ivory surface and readable ink to that shared
screen. Do not modify search behavior or session restoration; preserve
accent colors and match highlighting. Both apps share this presentation.
The user-requested cosmetic trial remains pending device confirmation.

## Shhimo launcher identity — 2026-12-17

Following the author's approval of the search visual refinement
(`37b0a62`), reuse the approved Shhimo cover velvet and font in an
independent static Android launcher artwork: only the two requested
Syriac words in normal cover gold. Keep separate adaptive background
and transparent text layers and existing themed declaration; retain
legacy density variants and a 512 px store artwork candidate.
The composition is platform-independent as visual artwork, not a
duplicated runtime rendering implementation. Validate actual launcher
masks and installation on Android before final author acceptance.
See ShhimoHomeVisualTrial.md for resource and image checks.
No versions, releases, merges, or Occasions artwork changed.

## Final Shhimo visual acceptance — 2026-12-17

The author explicitly accepted the completed Shhimo visual design
following `3233524` and authorized moving to the Occasions design.
Earlier author-reported device tests and the generated icon checks
remain the available evidence, not an independent final regression
or iOS test report. Preserve the accepted UI and separate visual
identity of each application; discuss Occasions home before code
changes. No merge, tag, version increment, release, or Phase 13 change.

## MO.1 — Independent Occasion packages and library ownership (2026-12-17)

The author chose a downloadable offline library, not a fixed bundled
book. Preserve each Occasion's independently generated Schema-v1
package, validation, default entry point and runtime index. Add
orchestration above isolated package sessions; scoped source/media/
navigation/search prevent collisions and stale references. Preserve
authored favorite identities in the existing single author namespace,
enforce one active mapping per Occasion and retain unavailable favorites.
Do not deduplicate by ID/path or claim current fingerprint authenticates
a download. See `OccasionsLibrary-MO.md` for the complete source audit,
decision rationale and staged tests. This is static design, no
implementation, independent runtime test, version change or merge.

## MO.2.1 — validated local package sessions (2026-12-17)

The selected real package fixtures are 378 and 379 (author-reported
exports); 370 remains a candidate third occasion. Preserve the
manifest together with the repository's already cached runtime store,
rather than rereading it or putting package metadata inside
RuntimeContent. Library admission is explicit and serialized at commit,
rejects duplicate mappings, keeps one source per session; same bare
item ID and media path cannot cause A/B crossover. Added common
synthetic tests and opt-in host verification of two prepared package
directories, without generating or replacing packages during the test.
This first step is not an installed library on the device or an
implemented global search, atomic update, media URI or UI flow.
See OccasionsLibrary-MO.md section 10. Compile and test pending Windows
results, no version, merge, release or changes to Shhimo UI.

## MO.2.1 confirmation and MO.2.2 Android preview — 2026-12-17

The author supplied successful focused Windows host test output for
checkpoint `5426677`: 378 (1 prayer, 2 items, 2 media), 379 (1 prayer,
23 items, 43 media), item/media overlaps 0/0; LIBRARY A/B/A OK,
BUILD SUCCESSFUL in 1m 19s (33 tasks: 7 executed, 26 up-to-date).
This confirms host isolation, not device playback or universal collision
coverage; the common fixture deliberately overlaps IDs/paths.

MO.2.2 adds a debug-only opt-in packaged local library with an independent
asset root and validated session per Occasion, neutral common index,
shared reading App, scoped native audio URI and notation bytes adapters,
and one active reader/audio owner. No changes to author package inputs;
no search/favorites in library trial, no persistent installation or download.
Rotation retains the preview reader; process death returns to the index.
The original single preview and Shhimo remain on their existing paths.
See OccasionsLibrary-MO.md sections 11–12 for evidence, command and device
acceptance gate. New compilation, install and A/B/A device reading/media
checks are pending author verification. Green cover design awaits MO.4;
no merge, version, production release, source file deletion or iOS claim.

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

## Engineering decision — Final visual identity and local-library milestone (2026-12-17)

**Decision:** keep one shared KMP internal reading and search UI, two
distinct book covers in commonMain, independent package ownership
and one local library coordinator for installed Occasions. Keep
platform-specific system bar and launcher resources as adapters.
Use the actual common textile resource, exact Syriac authored text
and shared typography rather than duplicated rendering or generated
placeholder content. The Occasions launcher label is the unvocalized
`ܡܥܕܥܕܢܐ`; the home title is the vocalized `ܡܥܰܕܥܕܳܢܳܐ`.

**Reason:** the author approved the independent devotional identities
and tested both book designs and local-library navigation; separating
the package/reader lifecycle from appearance prevents visual changes
or adding another occasion from rewriting stable content/user data.
A label-only Android resource change should not change application
identity or user persistence.

**Impact and evidence:** Shhimo visual baseline `3233524`;
approved shared internal-page baseline `fd5ccc7`; Occasions artwork
`97cee8c6617236caab5287b2bef6e7be3b65bd25` accepted by the author and final launcher label
`4d6fb7290530957d1e7d558acc900de24f80056e` pending install confirmation. MO.2 actual host validation
and author-reported device A/B/A, MO.3 cross-library search, favorites
and shared menu acceptance are recorded with exact checkpoint and
build evidence in [OccasionsLibrary-MO.md](OccasionsLibrary-MO.md).
No new automated full regression or iOS claim follows from visual
acceptance. No package schema/ID/version, user data, signing,
release, branch merge or local source deletion. Durable install,
catalogue and remote distribution remain MO.5/MO.6; Phase 13 and
12B remain the agreed separate milestones. CurrentState is the
restart authority, PlatformVisualDesign the visual reference.

## Engineering evidence — growing the local library without code changes (2026-12-18)

The author confirmed the same Android library implementation supports
three actual occasions in explicit catalog order 370, 378, 379
and reported all requested phone tests successful. This supports the
independence of prepared package selection from presentation.
The initial single-occasion screen demonstrates the need to distinguish
the opt-in library build from the ordinary preview and verify the
packaged catalog before installation; exact cause was not proven.
No code, package contract, version or identity change. The test is
author-reported, not a new host suite or proof of durable installation
or automatic ordering. See OccasionsLibrary-MO.md for commands,
limits and Surface Pro development handoff.

## Engineering decision — Occasions debug signing continuity (2026-12-18)

Use optional per-app `occasionsDebugKeystore` Gradle property for
the verified existing Android debug key, following the established
Shhimo pattern. This separates workstation-default keys from
application update continuity and prevents a forced uninstall
when development moves between computers. The author reported
the Surface APK was rejected for incompatible signatures; no
new install success is claimed. Verify the installed/candidate
certificate fingerprints, keep keys outside Git, retain regular
debug behavior without the property, and keep production signing
separate. No private-key material, version, app ID or user data
change.

## Surface Pro same-signature update accepted — 2026-12-18

Code `da0f73b`: author supplied matching SHA-256 certificate
fingerprints from Gradle signingReport and the actual installed
Occasions APK. The existing local Shhimo beta debug keystore is also
the correct Occasions signing identity. Author subsequently confirmed
the rebuilt APK fingerprint and successful in-place installation.
No uninstall, key transfer, release, version or app ID change was
needed. See OccasionsLibrary-MO.md for the exact evidence and local
Gradle property setup. Persistent property setup, explicit user-data
retention recheck, full regression and iOS remain unverified.

## 2026-12-18 — MO.5.1 common library management foundation

The author confirmed final Surface signing/property and synchronization
commands succeeded, then approved MO.5. Introduce shared available
catalog metadata and a versioned, atomic-storage-backed installed
registry contract, separate from content/runtime sessions and user
favorites. Validate exact identity/revision/root token, reject duplicate
or stale operations, retain previous committed records on persistence
failure, distinguish installed-only/offline and conflicting catalog
entries, and avoid inferring revision ordering or liturgical order.
Add focused common tests and include them in the existing library test
filter. See OccasionsLibrary-MO.md for MO.5.1–MO.5.4 sequence, test
command and limitations. Current green cover, three-package APK preview
and user data remain unchanged. No actual platform installer, physical
file removal, new selection UI, remote download, full regression or
iOS claim; new tests await the author's Surface build.

## 2026-12-18 — MO.5.2A local directory installation foundation

The author confirmed the MO.5.1 focused host test passed. Introduce
a common staged install/reopen coordinator, Android/host private
directory snapshots with streaming Build Tools-compatible SHA-256
verification, and durable atomic registry-file adapter. Exact
identity/profile/revision, runtime references and declared media are
checked before publication; duplicate and corrupt packages are
refused without substituting a different package. Unregistered
roots/pending files are retained pending an explicit lifecycle
policy. See OccasionsLibrary-MO.md for limits, scope, and the two
real-package installation/reopen/negative tests. Await Surface host
suite; no phone bootstrap, visual change or iOS verification yet.
The accepted bundled three-Occasion path is unchanged. Next MO.5.2B
app-private start/recovery and runtime integration, then MO.5.3
management selection after agreement on first-run policy. No
application/package schema or version change, merge, release,
user-data reset or deletion of local author files.

## 2026-12-18 — MO.5.2A evidence and MO.5.2B durable device preview

Author provided both installer test success logs for real 370/379,
including exact SHA-256 revisions, duplicate/corrupt-copy rejection,
independent reopen and registry retention. The paste ends at a later
LIBRARY ADMITTED line, without overall build result/time. See
OccasionsLibrary-MO.md for exact evidence. Add an explicit debug-only
libraryDurablePreview flag: stream bundled inventory into unique
app-private snapshots, publish only after verified copy, skip existing
identities, restore only committed validated snapshots into the same
shared live library; no fallback or implicit replacement. Existing
reader/search/favorites/preferences and green cover preserved, native
media resolved only within the registered root. Ordinary preview,
Shhimo and release unchanged. Extend host test, await host and phone
results. Debug auto-seeding is not final product bootstrap; agree
first-run selection before MO.5.3. No remote download, removal or
cleanup, app version/ID change, merge, release, data reset or iOS claim.

## 2026-12-18 — MO.5.2B partial phone acceptance

At code 92b023d, author confirmed successful phone checks for 370
and 379 and supplied first install and two process-restart logs:
SEED SKIPPED and RESTORED on restart with identical private snapshot
tokens. 378 is absent from the green cover because it was explicitly
rejected before staging: "Local install requires a SHA-256 content
revision." This is evidence of independent failure isolation, not
three-package acceptance. Inspect the local 378 manifest; likely a
legacy generated revision. Preserve old generated directory by moving
to a unique backup and regenerate only 378 from current existing
source export/media with buildOccasionPreview, verify fingerprint and
focused host test, same-signature APK update without uninstall or
data clear, then verify the three-package restart and content. See
OccasionsLibrary-MO.md. No code change or integrity bypass; no merge,
version change, deletion or iOS claim. MO.5.3 pending.

## 2026-12-18 — MO.5.2B three-occasion Android recovery accepted

The author's manifest table confirmed 378 carried legacy
contentVersion `occasion-378-preview`, unlike the valid SHA-256
revisions for 370 and 379. After following the preservation and
rebuild procedure, the author reported the app opens all three
occasions and all operations work well. Accept MO.5.2B for the
author-tested durable Android preview; restart evidence for 370/379
was already recorded. No post-rebuild 378 fingerprint, token/restart
log or final build/test stdout supplied. No installer code change
or validation bypass. Next agree fresh-install/catalog UX, then
MO.5.3 user-controlled library management; no reset of existing
data. MO.5.4, MO.6 and Phase 13 remain open. See OccasionsLibrary-MO.md.
No release, version/ID change, merge or local deletion.

## 2026-12-18 — MO.5.3A user-selected library foundation

Author agreed fresh libraries start empty, with already installed
records retained. Add shared common manager/Compose management
dialog, explicit catalog-order admission and refreshed live search
owner; an opt-in Android asset-backed management preview uses the
existing private registry but does not auto-seed. Existing three
Occasion records stay installed; a new uninstalled prepared entry
(e.g. 380 if exported) enables safe user-add device testing. Host
empty-start/B-then-A/duplicate/restore test added. See
OccasionsLibrary-MO.md for exact behavior, flag and verification.
Static review only; Surface host and device/build acceptance pending.
No physical deletion, remote download, replacement, merge,
application/version/schema change, release or iOS verification.

Author also requested near-term shared audio access restriction in
both Shhimo and Occasions: keep only liturgical occurrence-linked
recordings, remove access to melody-linked recordings including
fallback. Schedule separately after library management acceptance;
retain melody metadata, notation and original audio files; review and
test both apps. No audio changes in this increment.

## 2026-12-19 — MO.5.3A existing-library UI check

Author confirmed code 84137b8 shows all three prior occasions and the
menu's management dialog lists them all as Installed. User-controlled
addition remains to be demonstrated with a fourth prepared package,
e.g. 380; no reset of the existing library. Host test stdout and
fresh-install device verification remain unreported. See
OccasionsLibrary-MO.md. No code or version/ID change or merge.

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

## 2026-12-19 — Shhimo Android beta.3 export and author verification

The author reported the shared liturgical audio/notation revision works well,
and exported Shhimo through the established local `shhimo-export.ps1`
workflow on Surface Pro 11. The initial combined Gradle invocation was
rejected by the existing library-preview guard: use separate individual
`:androidApp:assembleDebug` (explicit library flags) and
`:shhimoApp:assembleDebug` invocations instead. No guard change required.
The author removed the existing Shhimo app voluntarily and installed the
archived APK directly on the phone, reporting that it works well. This is
positive confirmation of a fresh installation; an in-place update from beta.2
and preservation of that installation's user data were not tested in this run.
Detailed automated-test output and exhaustive device checklist results were
not supplied; no iOS or public store acceptance is implied.

Recorded from the author-provided release-info.txt:

- Version name `0.1.0-beta.3`, versionCode `4`; previous beta.2/code 3.
- Application ID `org.syriacplatform.shhimo`; Debug build; external review beta.
- Exported 2026-12-19 01:11:12 +01:00; APK size 1157.76 MB as reported by script.
- APK `Shhimo-0.1.0-beta.3.apk`; SHA-256
  `859608CD3C0BAA54D9BCDDD43ABF61FE907CFBBB46F79CB7CF02C09973CC5FB6`.
- Signing certificate SHA-256
  `2b983f9ae746954c8d2aa3fda2556f3466025206f990eeee7403f8aaee4ffdba`;
  signature verification PASSED against the previous release.
- Base commit `c088df4c5025bf95e6efadf40cffaaf5d4361653` on
  `feature/occasions-library`; the export modified only the tracked Shhimo
  Gradle version fields per supplied diff. The reported working tree also had
  existing untracked author preview/tools, debug assets and parchment image.
  Do not stage these unrelated paths. No APK, media, signing key or local
  artifacts are uploaded. The version fields are to be committed separately
  by the author on Surface after syncing this documentation-only checkpoint.
- Archive `D:/ShhimoReleases/0.1.0-beta.3/` includes APK, SHA256.txt,
  release-info.txt and package-manifest.json. Existing beta.1/beta.2 archives
  remain intact. Partner review is intended, not yet confirmed completed.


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


## 2026-12-19 — Shared hymn UI icon refinement (discussion / pending)

Author proposes replacing the visually heavy black play triangle in the
hymn reader with the supplied ear-and-sound-wave reference; also asks for a
more elegant previous/next hymn control, suggesting monochrome pointing hands
(up/down) rather than the current stiff arrows. Suggested direction for
review: simplified monochrome line-art ear with discreet sound waves in
keeping with manuscript/approved glass palette, distinct pause/playing and
disabled states; compare small elegant hand/manicule outlines against soft
rounded chevrons for previous/next. Keep accessibility labels, hit areas,
direction semantics, RTL and contrast, and the shared existing behaviors
including verse and full-hymn playback. Confirm icon artwork and where it
applies before implementation. Both apps share the hymn reader; no separate
platform-dependent icon logic. Not an approval of a new icon design, and no
changes to approved cover, release or shared navigation in this checkpoint.

## 2026-12-19 — Shared hymn-reader icon refinement, implementation pending Android verification

The author approved the suggested monochrome listening ear with two sound
waves, distinct rounded pause bars, and outline pointing hands (manicule)
for previous/next hymns. Draw these in common Compose Canvas, not emoji,
platform fonts or duplicated Android/iOS resources. Use warm dark-brown
ink for dark inherited content colors, retain a light inherited color and
disabled alpha when required for contrast. Localized accessibility descriptions
(EN/AR/FR/DE) distinguish listening/pause and previous/next liturgical items;
vertical hand direction does not mirror in RTL. Keep 48dp minimum navigation
height and original placement, playback decisions, availability, verse taps,
seek/close and adjacent-item callbacks. The shared compact player opts into
this icon set only on the hymn screen. No change to prayer-list playback,
notation, book-cover or launcher appearance. The author-approved drawings
are implemented as line art; no Android rendering/build or iOS test has
been performed by the coding agent. Check both apps on the phone before
final visual acceptance, including disabled, playing/paused, rotation,
first/last hymn, notation and translation. No version increment or release.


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
