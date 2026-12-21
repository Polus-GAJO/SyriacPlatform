# SyriacPlatform --- Current State

> **Latest checkpoint: 2026-12-18 (MO.5.1 common management foundation; author verification pending).** Active isolated branch `feature/occasions-library`. Previous three-occasion Android and Surface signing acceptance are preserved. See final sections for evidence and restart priorities. Phase 12A acceptance and Phase 13/12B roadmap remain in force. Earlier metadata is historical.

> **2026-11-19 supplemental checkpoint:** Interface localization (Arabic, English, French, German), Android RTL/LTR navigation, playback controls, dropdown anchoring, and regression guidance are documented in [InterfaceLocalizationAndDirection.md](InterfaceLocalizationAndDirection.md). This supplemental record does not retroactively change the historical baseline or branch metadata below.

**Document:** CurrentState\
**Status:** Active implementation reference\
**Last updated:** 2026-10-14\
**Repository:** SyriacPlatform\
**Branch:** `main`\
**Current milestone:** Phase 9 PERFORMANCE/timing Android playback verified; initial Notes package/runtime foundation and Occasion 378 package verification completed\
**Verified functional milestone:** PERFORMANCE/timing Android playback `0e98ca3`; initial Notes package/runtime `97fac38`\
**Author Database schema checkpoint:** `d4cd41b`

------------------------------------------------------------------------

# 1. Purpose of This Document

This document records the current implementation state of
SyriacPlatform.

Its purpose is to provide a reliable restart point for future
development sessions and to prevent architectural decisions already
established during implementation from being accidentally reinterpreted
or lost.

This document describes:

-   what is currently implemented;
-   the current content architecture;
-   the Application Package loading path;
-   runtime content resolution;
-   the current navigation hierarchy;
-   important domain decisions established during implementation;
-   what has been verified by tests and runtime execution;
-   the recommended next implementation areas.

This is not a replacement for the Platform Blueprint or Application
Package Specification.

It records the current implementation state.

------------------------------------------------------------------------

# 2. Platform Goal

SyriacPlatform is being developed as a reusable platform capable of
powering multiple Syriac liturgical applications from a common
architecture.

The intended structure remains:

``` text
Texso / SyriacPlatform

├── Author Database
│
├── Build Tools
│
├── Core Engine
│
├── Shhima App
│
├── Occasions App
│
└── Full Library App
```

The platform is not responsible for authoring or inferring liturgical
relationships.

The Author Database is the authoritative source in which content
relationships are established.

The platform receives prepared Application Packages and is responsible
for:

-   loading them;
-   validating them;
-   resolving their relationships;
-   exposing them through stable runtime APIs;
-   presenting them to consuming applications.

------------------------------------------------------------------------

# 3. Architectural Principle: Content vs. Presentation

A fundamental platform principle remains:

> Content structure must remain independent from presentation.

The Author Database determines the canonical content and its established
relationships.

The Application Package transports that content.

The Core validates and resolves it.

The application UI consumes the resolved runtime representation.

The platform must not infer relationships that should have been
established by the Author Database.

------------------------------------------------------------------------

# 4. Current Package Pipeline

The implemented content pipeline is now approximately:

``` text
Application Package JSON
        │
        ▼
Package DTOs
        │
        ▼
Domain Mapping
        │
        ▼
ParsedApplicationPackage
        │
        ▼
Package Validation
        │
        ▼
ApplicationPackageLoader
        │
        ▼
RuntimeContentStore
        │
        ├── Parsed content
        │
        └── RuntimeContentIndex
                │
                ▼
        RuntimeContentResolver
                │
                ▼
        Resolved Runtime Content
                │
                ▼
        ContentRepository
                │
                ▼
        ContentService
                │
                ▼
        PlatformContext
                │
                ▼
              UI
```

The Application Package is loaded and validated before being exposed to
the consuming application.

The package is cached by `ApplicationPackageContentRepository` after
successful loading.

------------------------------------------------------------------------

# 5. Application Package

The platform now uses an Application Package rather than loading
isolated JSON collections directly from application code.

The current sample package contains content files including:

``` text
manifest.json

content/
├── entry-points.json
├── occasions.json
├── prayers.json
├── prayer-sequences.json
├── liturgical-items.json
├── texts.json
└── melodies.json
```

Additional canonical collections supported by the domain and validation
architecture may also be present as required by package content.

The package structure is expected to evolve only through explicit
specification/version changes.

------------------------------------------------------------------------

# 6. Compatibility

Core/package compatibility is represented explicitly.

The compatibility layer includes:

``` text
CoreCompatibility
CoreCompatibilityDefaults
```

`CoreCompatibilityDefaults` is the canonical location for the default
compatibility values used by the current Core.

Compatibility checks are part of the package loading/validation process.

Compatibility information must not be scattered as unrelated hard-coded
values throughout the platform.

------------------------------------------------------------------------

# 7. Runtime Content Layer

A dedicated runtime layer now exists above `ParsedApplicationPackage`.

The main runtime components include:

``` text
RuntimeContentStore
RuntimeContentIndex
RuntimeContentResolver
```

The purpose of this layer is to prevent consuming applications from
manually traversing raw package relationships.

The runtime layer provides indexed and resolved access to package
content.

------------------------------------------------------------------------

# 8. RuntimeContentStore

`RuntimeContentStore` represents the validated package prepared for
runtime use.

Conceptually:

``` text
RuntimeContentStore
├── content
└── index
```

The original ordered collections remain available through the parsed
content.

Fast identity-based lookup is provided by the runtime index.

This distinction is intentional.

Ordered source collections must not automatically be replaced by maps
because ordering can carry semantic meaning.

------------------------------------------------------------------------

# 9. RuntimeContentIndex

The runtime index provides identity-based lookup for canonical entities.

Examples include indexes for:

``` text
EntryPoint
Occasion
PrayerSequence
Prayer
LiturgicalItem
TextContent
Petgomo
Qolo
Melody
```

and other supported package entities.

The index is a runtime optimization and relationship-resolution
mechanism.

It does not redefine canonical ordering.

------------------------------------------------------------------------

# 10. Runtime Resolution

`RuntimeContentResolver` resolves package references into structures
that are directly usable by application code.

The implemented traversal includes the hierarchy:

``` text
EntryPoint
    │
    ▼
Occasion
    │
    ▼
PrayerSequence
    │
    ├── Prayer
    │
    └── ordered LiturgicalItems
```

The resolver deliberately traverses original lists when order and
repetition are meaningful.

It must not convert ordered liturgical usages into sets.

------------------------------------------------------------------------

# 11. Canonical Entity vs. Liturgical Occurrence

One of the most important architectural distinctions established during
implementation is the difference between:

``` text
canonical entity
```

and:

``` text
liturgical occurrence
```

For example, `TextContent` represents a canonical reusable text.

A liturgical occurrence determines where and how that text is used.

Likewise, `Qolo` is a canonical entity.

A particular occurrence of that Qolo inside a prayer contains contextual
information that does not belong permanently to the canonical Qolo
itself.

This distinction must be preserved throughout future implementation.

------------------------------------------------------------------------

# 12. Prayer and PrayerSequence

`Prayer` represents the persistent identity of a known prayer.

It does not itself own the ordered liturgical contents used in every
context.

`PrayerSequence` represents the contextual ordered realization of a
prayer.

Conceptually:

``` text
Prayer
└── canonical identity

PrayerSequence
├── prayerId
└── liturgicalItemIds[]
```

The ordered `liturgicalItemIds` determine the liturgical components
appearing in that sequence.

Order is significant.

Repeated usage is legal.

------------------------------------------------------------------------

# 13. LiturgicalItem

`LiturgicalItem` represents one liturgical occurrence inside a sequence.

It has its own identity:

``` text
LiturgicalItemId
```

This identity is important because two occurrences may reference the
same canonical content while carrying different contextual information.

Current supported targets include:

``` text
LiturgicalItemTarget.Text

LiturgicalItemTarget.Qolo
```

------------------------------------------------------------------------

# 14. Text Liturgical Occurrence

A text occurrence currently has the conceptual form:

``` text
LiturgicalItemTarget.Text
├── textId
└── petgomoId?
```

`textId` points to the canonical `TextContent`.

`petgomoId` belongs to the liturgical occurrence.

A Petgomo therefore must not be treated as a permanent property of
`TextContent`.

------------------------------------------------------------------------

# 15. Contextual Qolo / Hymn Model

The Qolo model was extended during the current milestone to represent a
complete contextual hymn occurrence.

The conceptual structure is now:

``` text
LiturgicalItemTarget.Qolo
├── qoloId
├── effectiveMelodyId: MelodyId?
├── melodyCandidateIds: List<MelodyId>
└── verses: List<LiturgicalTextRef>
```

This is an important architectural decision.

The canonical `Qolo` does not own the selected verses used in a
particular prayer.

The selected verses belong to the liturgical occurrence of that Qolo.

------------------------------------------------------------------------

# 16. LiturgicalTextRef

`LiturgicalTextRef` represents one contextual occurrence of a canonical
text inside a hymn.

Conceptually:

``` text
LiturgicalTextRef
├── textId
└── petgomoId?
```

Important rules:

1.  `textId` references canonical `TextContent`.

2.  The same `textId` may appear more than once.

3.  The order of the list is significant.

4.  Repetition must be preserved.

5.  `petgomoId` belongs to this occurrence of the text.

6.  The same canonical text may therefore appear multiple times with
    different contextual Petgomo relationships.

Example:

``` text
Qolo occurrence
│
├── verse occurrence 1
│   ├── Text 601
│   └── Petgomo 701
│
└── verse occurrence 2
    ├── Text 601
    └── no Petgomo
```

Both occurrences refer to the same canonical text.

They are nevertheless distinct liturgical usages.

------------------------------------------------------------------------

# 17. What the Platform Does Not Decide

The platform must not attempt to infer why a text belongs to a Qolo.

In particular, poetic-meter relationships are outside the responsibility
of this runtime organizational layer.

A text may be associated with one or multiple Qolos in the Author
Database for authorial or poetic reasons.

Those relationships are established before package generation.

The platform's responsibility here is narrower:

> Where and how was this text used liturgically?

The platform consumes the relationships already established by the
Author Database.

It does not choose verses or infer poetic compatibility.

------------------------------------------------------------------------

# 18. Package Representation of Hymn Verses

The package format now supports contextual verses inside a Qolo
liturgical item.

Conceptually:

``` json
{
  "id": 2,
  "type": "qolo",
  "targetId": 438,
  "effectiveMelodyId": 1,
  "petgomoId": null,
  "verses": [
    {
      "textId": 1,
      "petgomoId": null
    },
    {
      "textId": 1,
      "petgomoId": null
    }
  ]
}
```

The repeated `textId` is intentional and legal.

This structure represents repeated usage, not duplicated canonical
content.

------------------------------------------------------------------------

# 19. Package DTO and Mapping Support

The package-format layer now includes support for contextual hymn
verses.

Relevant structures include:

``` text
LiturgicalItemJsonDto
LiturgicalTextRefJsonDto
LiturgicalItemMapper
```

The mapper converts physical JSON representation into strongly typed
domain objects.

For Qolo targets it resolves the physical verse records into:

``` text
List<LiturgicalTextRef>
```

For Text targets, declaring Qolo verses is invalid.

For Qolo targets, top-level Petgomo usage remains invalid; contextual
Petgomo belongs to individual verse occurrences.

------------------------------------------------------------------------

# 20. Reference Validation

Reference validation was extended to understand references inside Qolo
verses.

The validation layer now checks not only direct
`LiturgicalItemTarget.Text` references but also contextual references
contained inside:

``` text
LiturgicalItemTarget.Qolo.verses
```

This includes validation of:

``` text
verse.textId
verse.petgomoId?
```

against the canonical package collections.

Missing references are fatal package-validation issues.

The validation architecture continues to use explicit rules coordinated
by `ReferenceValidator`.

------------------------------------------------------------------------

# 21. Repetition Is Legal

Repetition is a first-class supported behavior.

The same:

``` text
LiturgicalItemId
TextId
```

may legally appear repeatedly where the model permits repeated
liturgical usage.

The runtime must preserve these repetitions.

Code that transforms liturgical sequences or hymn verses into `Set`
structures would therefore be incorrect unless uniqueness is explicitly
required for a separate operation.

------------------------------------------------------------------------

# 22. ResolvedLiturgicalItem

The runtime representation of a liturgical item is:

``` text
ResolvedLiturgicalItem
├── item
└── target
```

The resolved target provides actual domain entities instead of forcing
the UI to manually resolve identifiers.

------------------------------------------------------------------------

# 23. Resolved Text Target

A resolved text occurrence has the conceptual form:

``` text
ResolvedLiturgicalItemTarget.Text
├── text: TextContent
└── petgomo: Petgomo?
```

This representation is directly consumable by the UI.

------------------------------------------------------------------------

# 24. Resolved Hymn Target

A resolved Qolo occurrence now has the conceptual form:

``` text
ResolvedLiturgicalItemTarget.Qolo
├── qolo
├── effectiveMelody: Melody?
├── melodyCandidates: List<Melody>
└── verses
    ├── ResolvedLiturgicalText
    ├── ResolvedLiturgicalText
    └── ...
```

Each `ResolvedLiturgicalText` contains:

``` text
ResolvedLiturgicalText
├── text: TextContent
└── petgomo: Petgomo?
```

This means the runtime UI does not need to resolve `TextId` or
`PetgomoId` manually.

------------------------------------------------------------------------

# 25. Qolo Name Collision

During implementation, Kotlin name shadowing occurred between:

``` text
org.syriacplatform.content.models.Qolo
```

and:

``` text
ResolvedLiturgicalItemTarget.Qolo
```

The resolved runtime model uses an explicit alias for the canonical
content type:

``` kotlin
import org.syriacplatform.content.models.Qolo as ContentQolo
```

This distinction should be preserved unless the runtime target is
renamed in a future deliberate refactoring.

------------------------------------------------------------------------

# 26. ContentRepository

`ContentRepository` is the abstraction used by the content service.

The current repository API has expanded beyond the original Qolo-only
proof of concept.

It now supports runtime access required by the current application flow,
including:

``` text
loadQolo(...)
loadAllQolos()

loadEntryPoints()
loadDefaultEntryPoint()

loadOccasions()
loadOccasion(...)

loadLiturgicalItem(...)
```

The exact API should continue to evolve only when required by stable
application use cases.

------------------------------------------------------------------------

# 27. ApplicationPackageContentRepository

`ApplicationPackageContentRepository` is the production repository
implementation backed by the Application Package.

Its responsibilities include:

1.  loading the Application Package;
2.  applying Core compatibility;
3.  receiving validated package data;
4.  constructing `RuntimeContentStore`;
5.  caching the store;
6.  serving content through runtime indexes and resolvers.

The repository must not bypass package validation.

------------------------------------------------------------------------

# 28. ContentService

`ContentService` provides the official service-level access to content.

`DefaultContentService` delegates content operations to
`ContentRepository`.

The service remains exposed through `PlatformContext`.

The UI should consume platform services rather than directly opening
package JSON files.

------------------------------------------------------------------------

# 29. PlatformContext

`PlatformContext` remains the official high-level interface exposed to
consuming applications.

Conceptually:

``` text
PlatformContext
├── content
└── navigation
```

It hides direct kernel/service-registry details from application UI
code.

This boundary should remain stable.

------------------------------------------------------------------------

# 30. Current Navigation Model

The current navigation destinations include:

``` text
HOME
OCCASION_DETAILS
PRAYER_DETAILS
HYMN_DETAILS
QOLO_DETAILS
```

The important distinction is that:

``` text
QOLO_DETAILS
```

represents information about the canonical Qolo entity,

while:

``` text
HYMN_DETAILS
```

represents one contextual liturgical occurrence of a Qolo.

These must not be treated as equivalent.

------------------------------------------------------------------------

# 31. Current UI Hierarchy

The current tested application flow is:

``` text
HOME
│
│  list of occasions
▼
OCCASION_DETAILS
│
│  list of prayers / prayer sequences
▼
PRAYER_DETAILS
│
│  ordered liturgical components
▼
HYMN_DETAILS
```

The screens have been manually verified in the Android emulator.

------------------------------------------------------------------------

# 32. HOME

The current HOME screen displays available occasions.

The sample package currently provides a minimal test occasion.

Selecting the occasion opens:

``` text
OCCASION_DETAILS
```

------------------------------------------------------------------------

# 33. OCCASION_DETAILS

The occasion screen displays the prayer sequences belonging to the
selected occasion.

Selecting a prayer opens:

``` text
PRAYER_DETAILS
```

The UI must not prematurely expand the contents of every prayer on the
occasion screen.

------------------------------------------------------------------------

# 34. PRAYER_DETAILS

The prayer-details screen displays the ordered liturgical components of
the selected prayer sequence.

For a Qolo/hymn occurrence, this screen displays the hymn as a
component.

It may display identifying information such as:

``` text
Qolo name
effective melody
```

but it must not expand the hymn verses inline.

This separation was explicitly verified during UI testing.

The correct conceptual behavior is:

``` text
Prayer
├── component
├── hymn
└── component
```

not:

``` text
Prayer
├── hymn title
├── hymn verse
├── hymn verse
└── ...
```

The hymn verses belong to the next navigation level.

------------------------------------------------------------------------

# 35. HYMN_DETAILS

`HYMN_DETAILS` displays one contextual hymn occurrence.

It receives the identity of the liturgical occurrence rather than
relying only on `QoloId`.

The current selection is represented by:

``` text
LiturgicalItemId
```

This is necessary because `QoloId` alone does not identify the complete
liturgical context.

For example, the same canonical Qolo may appear in different places
with:

``` text
different effective melody
different selected verses
different verse ordering
different Petgomo relationships
```

Therefore:

``` text
QoloId
```

is insufficient to identify a contextual hymn occurrence.

`LiturgicalItemId` identifies the occurrence that owns the contextual
data.

------------------------------------------------------------------------

# 36. Hymn Details Runtime Flow

The current flow is:

``` text
User selects hymn component
        │
        ▼
selectedLiturgicalItemId
        │
        ▼
HYMN_DETAILS
        │
        ▼
ContentService.loadLiturgicalItem(...)
        │
        ▼
ContentRepository
        │
        ▼
RuntimeContentResolver.resolveLiturgicalItem(...)
        │
        ▼
ResolvedLiturgicalItemTarget.Qolo
        │
        ├── Qolo
        ├── effective Melody?
        ├── Melody candidates
        └── resolved verses
```

This is the preferred runtime flow for contextual hymn presentation.

------------------------------------------------------------------------

# 37. Sample Package

The current sample package is intentionally minimal.

It exists to exercise the architecture end-to-end.

The sample hymn currently contains repeated use of the same canonical
text.

This is intentional.

It verifies that:

-   repeated verse occurrences survive JSON parsing;
-   mapping preserves them;
-   validation accepts legal repetition;
-   runtime resolution preserves order;
-   UI displays both occurrences.

The sample package should not be mistaken for production liturgical
content.

------------------------------------------------------------------------

# 38. Sample Prayer Cleanup

During UI testing, the sample prayer sequence temporarily contained:

``` text
[1, 2, 1]
```

which represented:

``` text
Text
Qolo
Text
```

This was useful for verifying ordering and repetition.

For the current visual hymn test, the sample sequence was simplified to:

``` text
[2]
```

so that the prayer contains only the test hymn occurrence.

This is sample-data cleanup, not a change in platform semantics.

Standalone Text liturgical items remain supported.

------------------------------------------------------------------------

# 39. UI Issue Discovered and Corrected

During visual testing, hymn verses initially appeared directly on
`PRAYER_DETAILS`.

This was incorrect because it collapsed two navigation levels into one.

The problem was not in runtime resolution.

The runtime had correctly resolved the hymn verses.

The issue was presentation logic in `ResolvedLiturgicalItemView`, where
`target.verses` were still being rendered inline.

That rendering was removed.

The resulting separation is now:

``` text
PRAYER_DETAILS
→ hymn component only

HYMN_DETAILS
→ hymn verses
```

This distinction should be preserved in future UI refactoring.

------------------------------------------------------------------------

# 40. Validation and Tests

The shared module test suite has been repeatedly executed throughout
this implementation phase.

The latest development cycle included successful execution after:

-   adding contextual verses;
-   updating DTO mapping;
-   updating reference validation;
-   updating runtime resolution;
-   updating repository/service access;
-   updating UI navigation.

The test count increased as the new functionality was added.

Tests cover areas including:

``` text
Package mapping
Package validation
Reference validation
Semantic validation
Allowed duplicates
Runtime content resolution
Repository behavior
Service behavior
Kernel/bootstrap behavior
Navigation behavior
```

Tests should continue to be treated as required before committing
architectural changes.

------------------------------------------------------------------------

# 41. Current Verification Workflow

The standard verification commands currently used are:

``` powershell
.\platform\gradlew.bat -p .\platform :shared:allTests
```

``` powershell
.\platform\gradlew.bat -p .\platform :shared:check
```

``` powershell
.\platform\gradlew.bat -p .\platform :androidApp:assembleDebug
```

Visual UI changes should additionally be verified in the Android
emulator.

------------------------------------------------------------------------

# 42. Git State

The latest milestone described by this document was pushed successfully
to:

``` text
main
```

at commit:

``` text
0872227
```

This milestone includes the contextual Qolo verse model and hymn
runtime/UI flow.

The commit represents a coherent vertical feature spanning:

``` text
Domain
→ Package DTO
→ Mapper
→ Validation
→ Runtime
→ Repository
→ Service
→ Navigation
→ UI
→ Tests
```

------------------------------------------------------------------------

# 43. Major Completed Milestone

The major completed milestone can be summarized as:

> Contextual Qolo verses and hymn runtime flow.

Implemented capabilities include:

-   `LiturgicalTextRef`;
-   contextual Qolo verses;
-   ordered verse preservation;
-   legal repeated text usage;
-   contextual Petgomo per verse occurrence;
-   package DTO support;
-   package mapping support;
-   text reference validation inside hymn verses;
-   Petgomo reference validation inside hymn verses;
-   runtime verse resolution;
-   `ResolvedLiturgicalText`;
-   resolved Qolo runtime target;
-   repository access to resolved LiturgicalItem;
-   service access to resolved LiturgicalItem;
-   `HYMN_DETAILS`;
-   LiturgicalItem-based hymn selection;
-   separation of prayer and hymn presentation;
-   end-to-end sample-package execution;
-   Android emulator visual verification.

------------------------------------------------------------------------

# 44. Important Invariants

The following invariants should be treated as established unless
deliberately changed through an architectural decision.

## 44.1 Canonical content is reusable

Canonical entities such as `TextContent`, `Qolo`, and `Petgomo` are not
duplicated merely because they are used more than once.

------------------------------------------------------------------------

## 44.2 Occurrences carry context

Contextual information belongs to the occurrence that uses canonical
content.

------------------------------------------------------------------------

## 44.3 Order matters

Prayer liturgical items and hymn verses are ordered lists.

Their order must be preserved.

------------------------------------------------------------------------

## 44.4 Repetition is allowed

Repeated identifiers in contextual ordered lists can be legal and
meaningful.

Do not automatically deduplicate them.

------------------------------------------------------------------------

## 44.5 Petgomo belongs to usage

Petgomo association belongs to the contextual text occurrence.

It is not an intrinsic property of canonical `TextContent`.

------------------------------------------------------------------------

## 44.6 Qolo does not own contextual verses

Canonical `Qolo` does not permanently contain the verses selected for
every liturgical use.

The contextual Qolo occurrence owns the ordered verse references.

------------------------------------------------------------------------

## 44.7 QoloId is not enough for hymn navigation

A contextual hymn must be identified through its liturgical occurrence
when contextual information is required.

The current implementation uses `LiturgicalItemId`.

------------------------------------------------------------------------

## 44.8 Runtime resolves; UI consumes

The UI should not manually reconstruct package relationships.

Runtime resolution should prepare structures suitable for application
consumption.

------------------------------------------------------------------------

## 44.9 Author DB decides content relationships

The platform consumes established relationships.

It does not infer poetic or liturgical relationships that belong to the
Author Database/build process.

------------------------------------------------------------------------

# 45. Architectural Direction

The current implementation has moved beyond the original Qolo-only proof
of concept.

The platform now has the beginnings of a real vertical content path:

``` text
Author-established relationships
        ↓
Application Package
        ↓
Validation
        ↓
Runtime indexes
        ↓
Runtime relationship resolution
        ↓
Service API
        ↓
Context-aware application navigation
        ↓
UI
```

Future work should continue extending this path rather than creating
parallel content-loading mechanisms.

------------------------------------------------------------------------

# 46. Documentation That May Require Synchronization

Because the Application Package representation has evolved, package
documentation should be reviewed before significantly expanding
implementation.

In particular, the formal package specification should be checked for
the current Qolo liturgical-item structure:

``` text
verses[]
├── textId
└── petgomoId?
```

If the existing Application Package specification does not yet describe
this structure, it should be updated.

The implementation and package specification must not be allowed to
diverge.

------------------------------------------------------------------------

# 47. Recommended Next Review

Before adding substantially more UI, review the current package-format
documentation against the implementation.

Priority review areas:

1.  `LiturgicalItemTarget.Qolo`
2.  `LiturgicalTextRef`
3.  Qolo `verses`
4.  contextual `petgomoId`
5.  legal repetition
6.  ordering guarantees
7.  package validation rules
8.  LiturgicalItem occurrence identity

If the specification already represents these decisions correctly,
implementation can continue without changing it.

If not, update the specification first.

------------------------------------------------------------------------

# 48. Likely Next Implementation Areas

After documentation synchronization, likely next areas include one or
more of:

``` text
A. Continue extending runtime content traversal

B. Expand real package content

C. Build additional liturgical component types

D. Improve application navigation state

E. Begin replacing temporary test UI with reusable presentation components

F. Prepare the package/build boundary for Author Database export
```

The exact next area should be chosen after reviewing the package
specification and current repository state.

------------------------------------------------------------------------

# 49. What Should Not Be Done Yet

Avoid prematurely:

-   building production UI styling;
-   embedding Author Database logic into runtime;
-   inferring poetic relationships in the Core;
-   bypassing package validation;
-   creating alternate JSON-loading paths;
-   flattening contextual occurrences into canonical entities;
-   deduplicating ordered liturgical usages;
-   treating Qolo and contextual Hymn occurrence as the same object;
-   coupling applications directly to physical JSON DTOs.

The current architecture should be extended rather than bypassed.

------------------------------------------------------------------------

# 50. Restart Point

When development resumes, use this sequence:

``` text
1. Read CurrentState.md.

2. Confirm repository main is at or beyond commit 0872227.

3. Run:
   :shared:allTests

4. Review the Application Package specification against
   contextual Qolo verses.

5. Synchronize documentation if necessary.

6. Select the next platform layer deliberately.

7. Continue from the Runtime / Package architecture,
   not from an isolated UI feature.
```

------------------------------------------------------------------------

# 51. Current State Summary

At the current milestone, SyriacPlatform has:

``` text
Platform Kernel
        │
        ▼
Platform Bootstrap
        │
        ▼
PlatformContext
        │
        ├── ContentService
        │
        └── NavigationService
                │
                ▼
Application Package Loader
        │
        ▼
Package Validation
        │
        ▼
RuntimeContentStore
        │
        ▼
RuntimeContentIndex
        │
        ▼
RuntimeContentResolver
        │
        ▼
Resolved Liturgical Content
        │
        ▼
Repository / Service API
        │
        ▼
HOME
        │
        ▼
OCCASION_DETAILS
        │
        ▼
PRAYER_DETAILS
        │
        ▼
HYMN_DETAILS
```

The platform now correctly distinguishes:

``` text
canonical content
```

from:

``` text
contextual liturgical usage
```

and has demonstrated that distinction end-to-end for contextual Qolo
verses.

This is the current implementation baseline for the next development
phase.

------------------------------------------------------------------------

# 52. Phase 7 --- Real Author Database Vertical Slice

Phase 7 has reached its first complete real-content milestone.

The verified path is:

``` text
Author Database
        ↓
controlled CSV export
        ↓
Build Tools
        ↓
Schema-v1 package
        ↓
ApplicationPackageLoader / PackageValidator
        ↓
RuntimeContentStore / RuntimeContentResolver
        ↓
Repository / ContentService / PlatformContext
        ↓
Reference Application
```

No parallel loading path is used.

## 52.1 Representative slice

For `OccN = 1`, all 52 Qolo occurrences are preserved:

``` text
20 resolved effective-Melody occurrences
29 unresolved occurrences
 3 ambiguous Melody occurrences
----------------------------------
52 total Qolo occurrences
```

Runtime states:

``` text
resolved   → effectiveMelody != null, melodyCandidates = []
unresolved → effectiveMelody = null, melodyCandidates = []
ambiguous  → effectiveMelody = null, melodyCandidates contains candidates
```

An unresolved or ambiguous Melody does not remove the Qolo occurrence.

## 52.2 Package and Core contract

`liturgical-items.json` contains all 52 real Qolo occurrences and may
carry:

``` text
effectiveMelodyId: Long?
melodyCandidateIds: List<Long>
verses: ordered contextual text references
```

Core validation checks every Melody reference actually supplied and
ensures effective/candidate Melodies belong to the referenced Qolo.
Runtime preserves unresolved and ambiguous states and does not choose a
candidate arbitrarily.

## 52.3 End-to-end verification

The generated package has successfully passed Build Tools tests, Core
Loader/Validator integration, Runtime integration, synchronization into
the Reference Application, Android debug build, and emulator visual
verification.

The emulator verifies the correct Occasion, ordered Prayers, all Qolo
occurrences, ordered contextual verses, and Petgomo displayed before its
associated Text.

------------------------------------------------------------------------

# 53. Current Restart Point

The Occasion-1 proof is complete. The immediate engineering objective is
to generalize Build Tools so generation is not tied to one representative
Occasion.

``` text
selected OccN / build configuration
        ↓
controlled export
        ↓
generic Build Tools mapping
        ↓
Schema-v1 package
        ↓
existing Core
        ↓
Reference Application
```

Next, deliberately selected additional Occasions should be used to expose
new real-domain cases before Audio, Search, or production UI work expands.

------------------------------------------------------------------------

# 54. Immediate Engineering Priorities

1. Generalize Occasion selection/configuration in Build Tools.
2. Preserve deterministic generation and stable source identities.
3. Run several representative real Occasions through the full pipeline.
4. Classify newly discovered cases at the correct architectural boundary.
5. Extend Content Domain/schema rules only when real requirements demand it.
6. Keep the Reference Application primarily as a visual smoke-test surface.


------------------------------------------------------------------------

# Implementation Alignment Update â€” 2026-08-20

This section records the verified implementation delta established after
the previous CurrentState milestone. It supplements the preceding
sections; it does not replace or reinterpret them.

## Verified baseline

The current verified repository baseline for this update is:

```text
2eac9db
```

This baseline includes the generalized real-Occasion build workflow and
end-to-end support for unresolved Qolo occurrences.

## Generalized real-Occasion build workflow

The Build Tools workflow is no longer tied to a single hard-coded
development Occasion.

A real Occasion export can be selected by `occasionId`, built into a
preview Application Package, and synchronized to the reference
application.

The verified development command is:

```powershell
.\gradlew.bat :buildtools:syncDevelopmentPreviewToReferenceApp -PoccasionId=<ID>
```

The build workflow uses the corresponding Author Database export
directory:

```text
author-database/exports/occasion-<ID>
```

and produces the generated preview under:

```text
buildtools/build/generated/occasion-<ID>-preview
```

The Gradle workflow was also verified with Configuration Cache reuse.
A repeated build with unchanged inputs can complete as up-to-date while
reusing the configuration cache.

The synchronized Compose resources may require Android Studio's
"Sync Project with Gradle Files" before an already-running development
environment reflects a newly selected Occasion. This is a development
workflow concern, not an Application Package semantic rule.

## Long text export

Long Syriac texts are now verified end-to-end without the earlier
truncation.

The failure was traced to the Author Database export path rather than to
the runtime text model. After correction, full text values were verified
in the exported `Texts.csv`, generated package JSON, and reference
application.

Long text content must therefore remain untruncated through:

```text
Author Database
    -> CSV export
    -> Build Tools mapping
    -> Application Package JSON
    -> Runtime
    -> UI
```

## Unresolved Qolo occurrences

A source occurrence with:

```text
QoloN = 0
```

has an explicit domain meaning.

It is not automatically corrupt data and it must not be silently
discarded.

It represents a real liturgical position reserved for a Qolo whose
canonical identity has not yet been established in the Author Database.
The occurrence may legitimately have no contextual texts yet.

The platform therefore supports an unresolved Qolo occurrence as a
distinct occurrence type.

Important invariants are:

1. `QoloN = 0` is a source sentinel for an unresolved Qolo occurrence.
2. It does not create canonical Qolo entity `0`.
3. It preserves the liturgical position and occurrence ordering.
4. It does not invent a Qolo name, text, melody, or canonical identity.
5. It remains distinguishable from an ordinary resolved Qolo.
6. Package validation, runtime resolution, and UI handling understand
   the unresolved occurrence explicitly.

This behavior is implemented across Build Tools, package representation,
mapping, validation, runtime resolution, and the reference UI.

## Source integrity and orphan references

Real-content testing exposed stale `ExistsInText` records whose
`TextID` values no longer existed in the Author Database.

These records resulted from an authoring-history operation in which old
long texts were deleted after being replaced by newly divided texts,
while corresponding linking records remained.

The package build correctly rejected this condition with the invariant
that every contextual Text referenced by a LiturgicalItem must exist in
canonical content.

The correct response is to repair the Author Database relationships.
Build Tools must not silently drop or synthesize missing canonical
content merely to make the package build succeed.

This failure therefore remains useful source-integrity detection.

## Verified real-content coverage

The generalized pipeline has been exercised against multiple real
Occasions with different content characteristics.

Verified results include:

- ordinary Occasion structures already used during the vertical-slice
  work;
- Occasion 84 after unresolved-Qolo support;
- Occasion 370;
- Occasion 41 after stale `ExistsInText` references were removed from
  the Author Database.

For Occasion 41, the platform successfully extracted and transported
the real content after source cleanup.

This establishes an important boundary:

> The remaining problem for Occasion 41 is not content extraction.

## Day-aware composition gap

Occasion 41 represents Holy Week and contains repeated prayer structures
across multiple days.

The current composition path groups occurrences by prayer without yet
preserving the required day-level separation represented by source
`DayN`.

The observed result is that, for example, the liturgical items belonging
to the same prayer across the week can appear together under one prayer
presentation.

The content itself is present; the missing semantic dimension is the
day-aware composition/navigation layer.

Therefore the next architectural task is:

```text
Day-aware Composition and Navigation
```

The implementation must determine how `DayN` is represented through the
generated package, runtime composition, and application navigation
without introducing a parallel content-loading path or encoding
presentation decisions into canonical content.

## Current restart point

At baseline `2eac9db`, the next development session should treat the
following as established:

```text
Author Database export       verified
Parameterized Occasion build verified
Long-text transport          verified
Unresolved Qolo occurrence   supported
Source orphan detection      verified
Real Occasion extraction     verified
Day-aware composition        next architectural task
```

The next work should extend the existing pipeline rather than replace it.


------------------------------------------------------------------------

# Architecture Planning Update â€” 2026-08-21

<!-- AUDIO-INTEGRATION-CURRENT-STATE-2026-08-21 -->

Architecture review baseline:

``` text
eabb3c9
```

Audio Integration is now the active design and implementation stage.

Day-aware Composition and Navigation remains a confirmed architectural
requirement, including the previously established `DayN` findings, but
is intentionally deferred to a later broader contextual-organization
phase.

At this documentation point no Audio implementation has yet been added
to the Core, Application Package, Build Tools, or Reference Application.

The approved Audio architecture is documented in:

- `ApplicationContentModel.md`;
- `AuthorDatabaseMapping.md`;
- `EngineeringNotebook v1.4.md`;
- `Roadmap v1.4.md`.

The physical Application Package media contract remains intentionally
open until the Author Database media schema and source mapping are
designed in detail.

------------------------------------------------------------------------

# 17. Verified Author Database -> Media Package Integration (2026-08-25)

The first complete audio-media build/package vertical slice is implemented and verified against the current Author Database.

## 17.1 Author Database and export

The Author Database now contains the physical media architecture and its indexes and relationships. For the initial audio model:

- `RECORDING` = recording of the melody itself.
- `PERFORMANCE` = recording of the complete liturgical occurrence.
- `MelodyMedia` is the authoritative melody-to-`MediaAsset` relationship for media-aware builds.
- the legacy `Melody.Record` field is no longer the recording source of truth in that path.

`modSchemaExporter.bas` now emits the official Media export under:

```text
author-database/exports/media/
â”œâ”€â”€ MediaAsset.csv
â”œâ”€â”€ MelodyMedia.csv
â”œâ”€â”€ ExistsInMedia.csv
â”œâ”€â”€ MediaTimingSet.csv
â”œâ”€â”€ MediaSegment.csv
â””â”€â”€ ExistsInTextMediaSegment.csv
```

The physical media library remains outside Git. The verified development root is `D:\SyriacPlatformMedia`; it is a build-time input only and is never serialized as an absolute package path.

## 17.2 Build Tools media path

The implemented path is:

```text
MediaSourceDataLoader
 -> MediaSourceMapper / MediaSourceData
 -> SchemaV1MediaMapper
 -> SchemaV1CanonicalMedia
 -> SchemaV1PackageMediaSelector
 -> SchemaV1CanonicalMapper
```

`SchemaV1Melody` now exposes `hasRecording` and `recordingIds[]`. In media-aware builds these are derived from canonical `MelodyMedia` relationships.

Only MediaAssets required by melodies selected for the package are retained.

## 17.3 Physical package output

An authoring relative path such as:

```text
audio/melodies/media-000217.mp3
```

becomes:

```text
media/audio/melodies/media-000217.mp3
```

The package writer emits `content/media-assets.json`, writes `recordingIds` in `content/melodies.json`, and copies only selected physical media under `media/`.

The media-aware build entry point is integrated with `:buildtools:buildOccasionPreview`. The media root can be overridden by `-PmediaLibraryRoot=<path>` or `SYRIACPLATFORM_MEDIA_ROOT`.

## 17.4 Real end-to-end verification

Occasion 2 was freshly exported from the current Microsoft Access Author Database using `ExportOccasionData 2`, then explicitly rebuilt with:

```text
.\gradlew.bat :buildtools:buildOccasionPreview -PoccasionId=2 --rerun-tasks
```

Verified result:

```text
Occasion 2 package built successfully.
Mode: media-aware
Packaged media assets: 13
Prayers: 6
Liturgical items: 51
BUILD SUCCESSFUL
```

Package integrity checks established:

- 13 packaged MediaAssets;
- 13 copied physical media files;
- every `recordingIds` reference resolved to a packaged MediaAsset;
- every packaged MediaAsset path resolved to an existing package file;
- no broken media references;
- no missing physical package files.

Thus the verified path is now:

```text
Current Author Database
 -> Occasion + Media Export
 -> Build Tools
 -> Canonical Media
 -> package-specific selection
 -> recordingIds + media-assets.json
 -> physical packaged media
```

## 17.5 Current boundary

The Build Tools / Application Package side of melody audio is implemented and verified. Core/runtime media ingestion, validation, lookup, resource resolution, reusable playback state, and Android playback are now also implemented and verified; the details are recorded in the following update.

Occurrence-level `PERFORMANCE` integration and `MediaTimingSet` / `MediaSegment` / `ExistsInTextMediaSegment` package/runtime behavior remain future work.
------------------------------------------------------------------------

<!-- RUNTIME-AUDIO-ANDROID-VERIFIED-2026-08-26 -->

# 18. Verified Core / Runtime / Android Audio Integration (2026-08-26)

Phase 9 has now crossed the Core/runtime boundary and reached verified real-content playback on Android.

The verified end-to-end path is:

```text
Author Database
        â†“
Occasion + Media Export
        â†“
Build Tools
        â†“
recordingIds + media-assets.json
        â†“
physical packaged media
        â†“
ApplicationPackageLoader
        â†“
MediaAsset + Melody.recordingIds
        â†“
Package Validation
        â†“
RuntimeContent / RuntimeContentIndex
        â†“
ContentRepository / RuntimeContentResolver
        â†“
ContentService.loadMelodyRecordings(...)
        â†“
effectiveMelody.id from the contextual hymn
        â†“
MediaAsset
        â†“
ComposeResourceMediaResourceResolver
        â†“
MediaResource URI
        â†“
DefaultAudioService
        â†“
AndroidAudioPlayerBackend
        â†“
Media3 / ExoPlayer
        â†“
audible playback
```

## 18.1 Core media ingestion

The Core now loads packaged media metadata as canonical runtime content.

Implemented support includes:

```text
MediaAsset
MediaAssetJsonDto
MediaAssetMapper
Melody.recordingIds
PackagePaths.MEDIA_ASSETS
ParsedApplicationPackage.mediaAssets
RuntimeContent.mediaAssets
RuntimeContentIndex media lookup
```

The package loader recognizes `content/media-assets.json` and preserves melody recording references through the Core.

The generated Occasion 2 package was used as the real integration fixture. It contains:

```text
51 LiturgicalItems
13 MediaAssets
13 physical media files
```

## 18.2 Media package validation

Media validation is part of normal package validation.

The implemented validation rules cover:

- MediaAsset canonical-ID uniqueness;
- melody recording references;
- consistency between recording declarations and referenced MediaAssets;
- package-relative media paths;
- invalid or unavailable media-reference states detectable at package-validation time.

Media validation is not delegated to the playback backend.

The playback layer may still report physical runtime failures, but structurally invalid package media must be rejected earlier.

## 18.3 Runtime media lookup

Runtime media lookup is exposed through the content architecture.

The repository/runtime APIs include:

```text
loadMediaAsset(MediaAssetId)
loadMelodyRecordings(MelodyId)

resolveMediaAsset(MediaAssetId)
resolveMelodyRecordings(MelodyId)
```

`ContentService` now exposes:

```text
loadMelodyRecordings(MelodyId)
```

for application-facing content traversal.

This preserves the responsibility boundary:

```text
Content/runtime
    -> decides which MediaAsset belongs to the selected content

AudioService
    -> plays the MediaAsset it receives
```

AudioService does not interpret Qolo, Melody, LiturgicalItem, Text, or Petgomo relationships.

## 18.4 Audio domain contracts

The shared Core now contains reusable audio contracts and state.

Implemented structures include:

```text
AudioService
MediaResourceResolver
AudioPlayerBackend

MediaResource
PlaybackState
PlaybackStatus
AudioPlayerEvent
```

`DefaultAudioService` is platform-neutral.

It owns command validation and canonical observable playback state.

The native backend performs actual playback operations.

## 18.5 Asynchronous player state

Native player readiness is asynchronous.

Therefore:

```text
load(MediaAsset)
        â†“
PlaybackStatus.Loading
        â†“
backend prepare
        â†“
AudioPlayerEvent.Ready(durationMs)
        â†“
PlaybackStatus.Ready
```

Likewise, actual native-player events drive:

```text
Playing
Paused
Ended
Error
```

A successful command call means that the backend accepted the command; it does not fabricate a native playback state before the player reports it.

The service lifecycle remains recoverable after a playback failure:

```text
RuntimeState.Ready
```

can coexist with:

```text
PlaybackStatus.Error
```

so another media resource may subsequently be loaded.

## 18.6 Media resource resolution

Canonical package media paths remain independent from playback-engine details.

`ComposeResourceMediaResourceResolver` maps:

```text
MediaAsset.path
    = media/audio/...

to:

files/media/audio/...
    â†“
Res.getUri(...)
    â†“
MediaResource.uri
```

The resolver does not load complete audio binaries into Core memory.

Resource resolution and playback are separate responsibilities.

This allows future Android, iOS, desktop, local, remote, or hybrid strategies without changing canonical media identity.

## 18.7 Android playback backend

Android now has a real platform implementation:

```text
AndroidAudioPlayerBackend
```

implemented with:

```text
AndroidX Media3 / ExoPlayer
```

The dependency is isolated to `androidApp`.

No Android type is introduced into `shared/commonMain`.

The backend translates player callbacks into Core events including:

```text
Ready(durationMs)
Playing
Paused
Ended
Error
```

It also provides Android-side player release behavior.

The verified Android backend milestone is:

```text
f707940
```

## 18.8 Real-content application playback

The temporary hard-coded audio smoke harness was removed after verification.

The Reference Application now derives playback from the real contextual hymn:

```text
ResolvedLiturgicalItemTarget.Qolo
        â†“
effectiveMelody
        â†“
effectiveMelody.id
        â†“
ContentService.loadMelodyRecordings(...)
        â†“
first available MediaAsset
        â†“
AudioService.load(...)
        â†“
AudioService.play()
```

The UI does not contain a hard-coded MediaAsset identity for the verified production path.

Manual verification established all of the following:

1. the original Reference Application navigation was restored;
2. the hymn-details screen displayed `Play recording`;
3. playback started successfully;
4. the played recording matched the effective Melody represented in the Author Database.

The verified real-content playback milestone is:

```text
4e0e599
```

## 18.9 Verification

The completed path passed:

```text
:shared:allTests
:shared:check
:androidApp:assembleDebug
```

as well as manual Android execution and audible playback verification.

The real Occasion 2 media package was synchronized into the local Reference Application resources for runtime testing.

Those generated package/media files are development build output and were intentionally kept separate from the code commits.

## 18.10 Current Phase 9 boundary

The following are now implemented and verified:

```text
Author Database media relationships
Build Tools media export and packaging
physical selected-media packaging
Core MediaAsset ingestion
media package validation
runtime media lookup
Melody -> recording MediaAsset resolution
Compose resource URI resolution
platform-neutral AudioService contracts
observable playback state
asynchronous backend event bridge
Android Media3 / ExoPlayer backend
real contextual Melody -> recording playback
```

Phase 9 remains active.

Important remaining work includes:

- stabilize application-facing Play / Pause / Stop controls;
- expose useful continuous playback-position updates;
- define behavior when a Melody has more than one recording;
- decide the final AudioService ownership / bootstrap integration point;
- strengthen lifecycle handling beyond the current Android activity owner;
- add additional focused runtime/player integration tests where practical;
- implement an iOS backend during the planned cross-platform phase;
- later implement occurrence-level `PERFORMANCE` media;
- later integrate authoritative timing sets, segments, and verse synchronization;
- later implement queue / Play All behavior from application requirements.

The current Android wiring deliberately does not yet register AudioService in `PlatformContext`.

`MainActivity` constructs the Android backend and passes an initialized `AudioService` into the shared `App` entry point.

This is an explicit intermediate boundary while the playback contract is stabilized, not a final statement that Audio must remain outside the platform service context.

## 18.11 Representative implementation commits

The runtime audio implementation was developed through small verified commits, including:

```text
4298f01  Integrate media assets into Core runtime ingestion
fad9df7  Fix UTF-8 encoding in Core media files
556a41f  Add Core media package validation
92dd2a0  Add runtime media lookup APIs
e789c9a  Add Core audio domain contracts
e70cd6c  Add default audio service state machine
bb3e7d9  Add audio player backend boundary
16526ad  Add Compose resource media resolver
f67d438  Add asynchronous audio backend events
f707940  Add Android Media3 audio backend
4e0e599  Wire runtime melody recordings to Android audio playback
```

These commits build on the previously verified Author Database / Build Tools media milestone:

```text
40acabd  Integrate audio media into Author Database and Build Tools
```

## 18.12 Restart point

The next development session should treat this as established:

```text
real package media              verified
Core media ingestion            verified
Core media validation           verified
runtime media lookup            verified
content-driven recording lookup verified
Android native playback         verified
real Melody recording match     verified
```

The next work should improve reusable playback behavior rather than create a second audio-loading path.

------------------------------------------------------------------------

<!-- PHASE-9-AUDIO-PAUSE-CHECKPOINT-2026-08-27 -->

# 19. Phase 9 Audio Stabilization and Multiple-Recording Checkpoint (2026-08-27)

This section is the authoritative restart checkpoint for the current development pause.

Verified implementation baseline:

```text
eda3274
```

The earlier real-content Android playback path remains intact and has now been extended through application-facing playback stabilization and explicit multiple-recording selection.

## 19.1 Playback command semantics

`DefaultAudioService` now has verified stable command behavior:

```text
play while Playing  -> success without duplicate backend play
pause while Paused  -> success without duplicate backend pause
stop while Idle     -> success without backend stop
play after Ended    -> seek(0) then play
```

Focused service tests, `:shared:allTests`, and `:shared:check` passed after this stabilization.

Representative implementation milestone:

```text
b376a09  Stabilize audio playback command semantics
```

## 19.2 Continuous Android playback position

`AndroidAudioPlayerBackend` now reports playback position continuously while Playing.

Verified behavior:

```text
Playing -> immediate position + periodic updates
Pause   -> final position, polling stops
Buffer  -> polling stops until Playing resumes
Seek    -> current native position emitted immediately
Ended   -> final position, polling stops
Error   -> polling stops
Stop    -> polling stops
Release -> polling stops
```

The current Android polling interval is 250 ms.

The Reference Application displays live `PlaybackState.positionMs` and the value was manually verified to increase during playback, stop during Pause, resume during Play, and return to 0 after Stop.

Representative milestones:

```text
10738f7  Add continuous Android audio position reporting
e0a8b92  Show live audio playback position
```

## 19.3 Application-facing playback controls

`HYMN_DETAILS` now provides state-aware Play / Pause / Stop controls.

Verified behavior:

```text
Idle / Error -> Play loads the selected recording and auto-plays
Loading      -> disabled Loading state
Ready        -> Play
Playing      -> Pause + Stop
Paused       -> Play + Stop
Ended        -> replay is available; obsolete Stop is not retained
```

Manual Android verification confirmed:

- Pause freezes playback position;
- Play resumes from the paused position;
- Stop returns position to 0;
- replay after Stop starts correctly.

Representative milestones:

```text
1eb943c  Add audio playback controls to hymn details
d00d8cc  Fix audio controls formatting
```

## 19.4 Seek bar

`HYMN_DETAILS` now exposes a seek slider driven by canonical `PlaybackState`.

The slider uses local drag state while the user is dragging so native position updates do not fight the thumb.

When dragging finishes, `seekTo(...)` is issued once.

Manual Android verification confirmed seeking while both Playing and Paused:

- Playing -> audio jumps to the selected position and continues;
- Paused  -> position changes while playback remains paused;
- the slider direction is left-to-right;
- end-of-recording control state was verified and cleaned up.

Representative milestones:

```text
43a9040  Add audio seek bar to hymn details
1e2590e  Clean up audio seek bar formatting
```

## 19.5 Performer metadata

A real multiple-recording case was selected from Occasion 107.

The Author Database `MediaAsset` source now carries optional descriptive performer metadata.

The verified source values are:

```text
MediaAsset 370 -> روفو عطالله
MediaAsset 371 -> ياسر عطالله
```

Both recordings belong to:

```text
Melody 1067
Qolo 46
```

The two physical package resources are:

```text
370 -> media/audio/melodies/media-000370.mp3
371 -> media/audio/melodies/media-000371.m4a
```

`performer` is optional metadata. It does not participate in MediaAsset identity.

The verified transport path is:

```text
Author Database MediaAsset.Performer
    -> MediaAsset.csv
    -> MediaAssetSource
    -> Schema-v1 canonical/package media
    -> content/media-assets.json
    -> MediaAssetJsonDto
    -> MediaAsset
    -> runtime/service/UI
```

UTF-8 Arabic performer names were verified directly in generated `media-assets.json`.

## 19.6 Multiple recordings for one Melody

The existing content API already supported:

```text
ContentService.loadMelodyRecordings(MelodyId)
    -> List<MediaAsset>
```

No new service contract was required.

A regression fixture verifies that Melody 1067 returns both recordings in authored order:

```text
370 -> روفو عطالله
371 -> ياسر عطالله
```

The service/runtime path preserves all recordings and performer metadata.

## 19.7 Explicit recording selection in HYMN_DETAILS

The earlier temporary policy:

```text
first available recording
```

has been replaced for multi-recording Melodies by explicit user selection.

Current behavior:

- one recording -> the existing playback flow remains simple;
- multiple recordings -> performer choices are displayed;
- the first recording is the initial selection;
- selecting another performer changes the active `MediaAsset`;
- previous playback is stopped before switching;
- selection itself does not auto-play;
- Play / Pause / Stop / Seek operate on the selected recording.

Manual Android verification with Occasion 107 and Melody 1067 confirmed that switching between the two performer recordings is smooth and that all playback controls continue to work correctly.

## 19.8 Verification status at pause

Immediately before this checkpoint, the implementation passed:

```text
:shared:allTests
:shared:check
:androidApp:assembleDebug
```

Manual Android verification also passed for:

```text
Occasion 107
Melody 1067
two recordings
two performer names
recording switching
Play
Pause
Stop
continuous position
Seek
replay
```

Occasion 2 was rebuilt when the generated integration-test baseline had become stale; its package/runtime integration tests returned to green. That failure was unrelated to `performer`.

## 19.9 Current architectural boundary

The following Phase 9 items are now considered implemented and verified:

```text
real contextual Melody -> recording playback
stable Play / Pause / Stop semantics
continuous Android position reporting
live position presentation
seek bar
optional performer metadata
multiple recordings per Melody
explicit performer-based recording selection
```

The next deliberate Phase 9 task after the pause is:

> Finalize AudioService lifecycle / ownership integration.

The current intermediate ownership remains:

```text
MainActivity
    -> constructs AndroidAudioPlayerBackend
    -> constructs/initializes AudioService
    -> passes AudioService into shared App
```

This should be reviewed before expanding into queue / Play All, iOS playback, PERFORMANCE media, or timing/segment synchronization.

## 19.10 Restart procedure

When development resumes:

```text
1. Read this section of CurrentState.md.
2. Confirm main is at or beyond eda3274.
3. Run :shared:allTests.
4. Run :shared:check.
5. Run :androidApp:assembleDebug.
6. If a visual smoke test is desired, synchronize Occasion 107.
7. Verify Melody 1067 still exposes both performer recordings.
8. Resume with AudioService lifecycle / ownership integration.
```

Do not redesign the recording-selection contract on restart unless a new real requirement demands it. The current multiple-recording path is already verified end-to-end.

<!-- PHASE-9-LIFECYCLE-AUTHORDB-CHECKPOINT-2026-09-01 -->

------------------------------------------------------------------------

# Phase 9 Completion Checkpoint --- 2026-09-01

This checkpoint supersedes earlier restart statements where they conflict
with the verified implementation state recorded below.

## Verified repository baseline

```text
b56fdeacce12c98068e623610e55c3cf9a66c40e
```

The two latest functional milestones are:

```text
336be6776870e0ae041ba45d79e59fa4bf48e515
Integrate audio service lifecycle with platform bootstrap

b56fdeacce12c98068e623610e55c3cf9a66c40e
Sync performer metadata in author database schema
```

Both commits are present on `main` and were pushed to `origin/main`.

## AudioService lifecycle and ownership

The temporary Activity-owned AudioService wiring has been replaced by
platform-owned service lifecycle management.

The verified ownership path is now:

```text
MainActivity
    |
    -> AndroidAudioPlayerBackend
            |
            v
       PlatformDependencies
            |
            v
       DefaultPlatformServices
            |
            +-> ContentService
            +-> NavigationService
            +-> AudioService
                    |
                    v
              PlatformBootstrap
                    |
                    v
               PlatformKernel
             initialize / shutdown
                    |
                    v
              PlatformContext
                    |
                    v
                   App
```

Established rules:

1. Android creates the platform-specific `AndroidAudioPlayerBackend`.
2. The backend is injected through `PlatformDependencies`.
3. `DefaultPlatformServices` creates `DefaultAudioService` only when an
   audio backend is supplied.
4. `PlatformBootstrap` registers AudioService with the Platform Kernel.
5. `PlatformContext` exposes the optional AudioService to the
   application.
6. `App` consumes the supplied PlatformContext and does not construct a
   second platform instance internally.
7. `PlatformContext.shutdown()` delegates to `PlatformKernel.shutdown()`.
8. `DefaultAudioService.shutdown()` detaches the backend listener,
   releases the backend, resets playback state, and returns the service
   runtime state to `NotInitialized`.
9. Shutdown is idempotent.
10. Platforms with no audio backend continue to construct a valid
    PlatformContext with `audio = null`.

The verified platform shutdown path is:

```text
PlatformContext.shutdown()
    -> PlatformKernel.shutdown()
    -> AudioService.shutdown()
    -> AudioPlayerBackend.release()
    -> ExoPlayer.release()
```

## Audio behavior currently verified

The reusable Android audio path now includes:

```text
content-driven recording resolution
Play / Pause / Stop command semantics
continuous position reporting
seek interaction
Ended-state replay behavior
performer metadata
multiple recordings per Melody
explicit recording selection
platform-owned lifecycle
backend release through platform shutdown
```

For multiple recordings:

- canonical `Melody.recordingIds` order is preserved;
- `ContentService.loadMelodyRecordings(...)` returns every recording in
  that order;
- the first recording is the initial selection;
- performer metadata is used as the human-readable selector label when
  available;
- selecting another recording stops previous playback;
- selection itself does not auto-play;
- Play / Pause / Stop / Seek operate on the selected recording.

The first real multiple-recording verification case remains:

```text
Occasion 107
Melody 1067

MediaAsset 370 -> روفو عطالله
MediaAsset 371 -> ياسر عطالله
```

Manual Android verification confirmed smooth switching and correct
playback controls for both recordings.

## Author Database performer synchronization

The authoritative Microsoft Access Author Database now contains:

```text
MediaAsset.Performer
Short Text
size 255
nullable
```

The official media export now selects:

```text
MediaAssetID, MediaType, SourceRelativePath, Performer
```

`Performer` is preserved through:

```text
Author Database
    -> MediaAsset.csv
    -> Build Tools source model
    -> Schema-v1 canonical/package model
    -> media-assets.json
    -> Core MediaAsset
    -> ContentService
    -> Reference Application
```

The version-controlled Author Database schema snapshot was regenerated
from the same authoritative database.

Two consecutive executions of `ExportAuthorDatabaseSchema()` produced
identical SHA-256 values for:

```text
tables.json
relationships.json
indexes.json
```

This established that the current generated schema snapshot is
deterministic for the current database state.

The committed snapshot also records the current Access relationship and
index names and the current `AllowZeroLength` state of existing fields.
These are schema-state observations, not effects of adding content rows
to Occasion 107.

## Verification

After lifecycle integration, the following completed successfully:

```text
:shared:allTests
:shared:check
:androidApp:assembleDebug
```

The Android Reference Application was then manually tested and retained
the previously verified behavior.

The multiple-recording Occasion 107 path had already passed the same
shared/build verification and manual Android execution before lifecycle
ownership was changed.

## Local generated fixture policy

The working tree may intentionally contain generated Occasion 107
Compose resources under:

```text
platform/shared/src/commonMain/composeResources/files/
```

These generated development resources are not part of the functional
source commits described above and must not be staged accidentally.

Do not use `git add .` while this fixture is present.

## Current restart point

When development resumes:

```text
1. Read CurrentState.md.

2. Confirm main is at or beyond:
   b56fdea

3. Preserve the generated Occasion 107 fixture unless deliberately
   replacing or removing it.

4. Run:
   :shared:allTests
   :shared:check
   :androidApp:assembleDebug
   before the next architectural commit.

5. Treat the following as complete:
   - stable playback commands
   - continuous position reporting
   - seek behavior
   - performer metadata transport
   - multiple-recording selection
   - AudioService lifecycle / ownership integration
   - Author Database performer/schema synchronization

6. Do not re-open Day-aware Composition, iOS playback,
   PERFORMANCE/timing/segment integration, verse synchronization,
   queue/Play All, or multiple-Melody-per-Qinto behavior unless the
   next roadmap decision explicitly selects that work.
```

## Next engineering step

The immediate task is no longer lifecycle ownership.

The next session should select the next implementation milestone from
the remaining roadmap items deliberately, using the now-stable Phase 9
Android audio foundation as the baseline.

No parallel playback path or application-specific media architecture
should be introduced.

------------------------------------------------------------------------

<!-- MULTIPLE-MELODY-SELECTION-CHECKPOINT-2026-09-02 -->

------------------------------------------------------------------------

# Phase 9 Multiple-Melody Selection Checkpoint --- 2026-09-02

This checkpoint extends the verified Phase 9 Android audio foundation.

## Verified repository baseline

```text
03014abccd705d38d646637d20523d03797e5be3
```

The two implementation milestones covered by this checkpoint are:

```text
88d0efc  Scope occasion melodies by Qinto
03014ab  Support multiple melody selection in hymn details
```

Both commits are present on `main` and pushed to `origin/main`.

## Occasion Melody export scoping

The Author Database exporter now scopes Melody export by the contextual
Qinto relationship carried by `ExistsIn`.

Established export behavior:

```text
if ExistsIn.QintoN > 0:
    include Melody rows where:
        Melody.QoloN  = ExistsIn.QoloN
        Melody.QintoN = ExistsIn.QintoN

if ExistsIn.QintoN = 0 or Null:
    include all Melody rows where:
        Melody.QoloN = ExistsIn.QoloN
```

`Melody.QintoN = 0` is not automatically added when a concrete
`ExistsIn.QintoN > 0` is present.

This prevents unrelated Melody variants of the same Qolo from leaking
into an Occasion package while preserving the deliberately unresolved
Qinto case.

## Runtime multiple-Melody representation

The existing contextual hymn model already carries:

```text
effectiveMelodyId: MelodyId?
melodyCandidateIds: List<MelodyId>
```

and runtime resolution exposes:

```text
effectiveMelody: Melody?
melodyCandidates: List<Melody>
```

The runtime preserves candidate order and does not choose among multiple
candidates arbitrarily.

## Application selection behavior

`HYMN_DETAILS` now supports the ambiguous real-content case where a Qolo
has more than one valid Melody candidate.

Established behavior:

```text
effective Melody exists
    -> use it directly

no effective Melody + exactly one candidate
    -> use the unique candidate

no effective Melody + multiple candidates
    -> require explicit user selection
```

For multiple candidates:

- the application presents the Melody choices;
- no candidate is selected arbitrarily;
- selecting a Melody stops prior playback;
- recording selection is reset;
- seek state is reset;
- selection itself does not auto-play;
- the existing recording-selection and Play / Pause / Stop / Seek flow
  operates on the selected Melody.

## Real verification case

The first verified real multiple-Melody case is:

```text
Occasion 64
Qolo 224
Qinto 2

Melody 294
Melody 295
```

The generated package preserves both candidates in
`melodyCandidateIds`.

Manual Android verification confirmed:

- both Melody names are displayed;
- neither is chosen automatically;
- either Melody can be selected;
- playback controls work after selection;
- switching Melody preserves the previously established playback
  semantics.

Verification also passed:

```text
:shared:allTests
:shared:check
:androidApp:assembleDebug
```

## Current Phase 9 boundary

The reusable Android audio/content-selection path now includes:

```text
contextual Melody resolution
multiple Melody candidates
explicit Melody selection
multiple recordings per Melody
explicit recording selection
Play / Pause / Stop
continuous position reporting
Seek
platform-owned AudioService lifecycle
Android Media3 / ExoPlayer backend
```

The next selected Phase 9 milestone is:

```text
Playback Queue / Play All
```

This work must extend the existing content-driven playback path rather
than introduce a second application-specific audio architecture.

Occurrence-level PERFORMANCE media, timing/segment synchronization,
verse synchronization, iOS playback, and Day-aware Composition remain
deferred unless explicitly selected by a later roadmap decision.

------------------------------------------------------------------------

------------------------------------------------------------------------

## Prayer Play All Checkpoint — 2026-09-02

**Verified implementation commit:** `4fc1e44`
**Source cleanup commit:** `fb78b17`

Prayer-scoped continuous playback is now implemented and verified in the Android Reference Application.

Runtime path:

``` text
RuntimePrayerSequence
        ↓
ordered ResolvedLiturgicalItems
        ↓
PrayerPlaybackQueueBuilder
        ↓
ordered PlaybackQueueEntry list
        ↓
PlaybackQueueController
        ↓
existing AudioService
        ↓
AndroidAudioPlayerBackend
```

Established behavior:

- Play All operates on one Prayer, not on an entire Occasion.
- Liturgical item order is preserved.
- An effective Melody is queued when present.
- Without an effective Melody, all author-valid Melody candidates are queued in runtime order.
- Exactly one recording is queued per Melody.
- A previously selected recording is preferred when applicable; otherwise the first available recording is used.
- Melodies without recordings are skipped.
- `AudioService` remains a single-`MediaAsset`, content-agnostic playback service.
- Pause All, Resume All, Stop All, automatic advancement, and completion are implemented.
- Opening an individual hymn or leaving the Prayer stops the active queue.

Verification completed:

- `:shared:allTests`
- `:shared:check`
- `:androidApp:assembleDebug`
- manual Android playback across consecutive recordings
- manual transition across the two valid Melodies of Qolo 224
- manual skipping of Melodies without recordings
- manual Pause All / Resume All / Stop All behavior
- automatic completion after the final queue entry

Focused automated tests cover ordering, multiple Melody candidates, recording preference/fallback, missing recordings, pause/resume, stop, completion, and unrelated playback-state filtering.

The Prayer Play All foundation is complete for the current Android runtime scope.

------------------------------------------------------------------------

# 2026-09-02 Update --- Generated Content Separation and Reference App Development Content

## Generated Content Is No Longer a Source Resource

Generated Application Package content is no longer stored under:

``` text
platform/shared/src/commonMain/composeResources/files/
```

The source tree contains software and stable presentation resources, while
generated package data is produced outside tracked source resources.

The development pipeline is now:

``` text
Author Database
        ↓
Build Tools / Exporter
        ↓
Generated Occasion Package
        ↓
Build-time Compose Resource Staging
        ↓
Reference Application
```

This preserves the architectural boundary between software and generated
content.

Generated package files and copied media are build inputs/outputs, not
canonical source-code resources and not version-controlled application
content.

## Development Content Configuration

Local Reference Application development uses:

``` text
development-content.properties
```

at the repository root.

The local file is intentionally ignored by Git. A tracked template is
provided as:

``` text
development-content.properties.example
```

The current configuration supports:

``` properties
occasionId=<positive Occasion ID>
mediaLibraryRoot=<local media library path>
```

A command-line Gradle property remains an explicit override when needed.

For normal Android Studio development, changing `occasionId` in the local
configuration selects the Occasion to build and run without copying its
generated package into the source tree.

## Software-Only Builds Remain Independent

The presence of local development configuration does not make ordinary
shared-module tests depend on Author Database exports or generated
content.

Verified:

``` text
:shared:clean :shared:allTests
```

completed successfully without executing:

``` text
:buildtools:buildOccasionPreview
:shared:prepareDevelopmentContentResources
```

This is an intentional property of the development architecture.

## Android Reference App Build

When an Android Reference Application build is requested, the local
development Occasion configuration activates the generated-content path.

The verified build path includes:

``` text
:buildtools:buildOccasionPreview
        ↓
:shared:prepareDevelopmentContentResources
        ↓
Compose resource preparation/accessor generation
        ↓
:androidApp:assembleDebug
```

Occasion 64 was used for the verified development run on 2026-09-02.

## Static Resources and Generated Package Staging

Static software resources remain tracked under:

``` text
platform/shared/src/commonMain/composeResources/
├── font/
└── drawable/
```

Generated package content remains separate.

During an activated Reference Application build,
`prepareDevelopmentContentResources` creates a build-only staging resource
tree that combines the static Compose resources with the generated package:

``` text
shared/build/generated/developmentComposeResources/
├── font/
├── drawable/
└── files/
    ├── manifest.json
    ├── content/
    └── media/
```

The two resource categories are therefore separate in their authoritative
source locations and meet only in generated build output.

This staging rule is important because Compose resource accessor generation
must continue to see static resources such as the Syriac font while the
generated package is attached for the development build.

## Verification

The separation and development workflow have been verified through:

- byte-for-byte comparison of the previous source package and generated
  staging package before removal of the source copy;
- successful shared software-only tests without generated-content tasks;
- successful generated Occasion package preparation;
- successful Android application build with automatically selected local
  development content;
- successful Android Studio emulator smoke test;
- verification that the Reference Application content, navigation, and
  previously working behavior continue to operate after the separation.

The Application Package Schema-v1 contract was not changed by this work.
The change concerns package supply, development configuration, and build
resource staging.



------------------------------------------------------------------------

# 2026-09-28 Update --- Author Database PERFORMANCE Recordings and Timing Authoring

## Scope of this checkpoint

The Author Database now has a verified authoring workflow for complete
liturgical-occurrence recordings (`PERFORMANCE`) and reusable text-level
timing.

This checkpoint is deliberately separated from the already verified
runtime Melody-recording path. It establishes the source-authoring facts
that the next Build Tools / package / runtime work can consume; it does
not claim that occurrence-level PERFORMANCE timing is already available
in the Android runtime.

The machine-readable Author Database schema was refreshed and committed
at:

``` text
d4cd41b  Update Author Database schema snapshot
```

The mapping and domain documentation were then synchronized with the
verified implementation.

## Authoritative recording relationships

The Author Database now uses the central `MediaAsset` model for both
melody recordings and contextual liturgical performances.

``` text
Melody
  -> MelodyMedia (Role = RECORDING)
  -> MediaAsset

ExistsIn
  -> ExistsInMedia (Role = PERFORMANCE)
  -> MediaAsset
```

For `ExistsInMedia`, `publicationStatus` is required and currently
accepts:

``` text
PUBLISHED
ARCHIVE
```

A MediaAsset may be reused by more than one liturgical occurrence when
the same recording is valid in those contexts. The physical file is not
duplicated merely because several relationships use it.

The current schema also contains required
`MediaAsset.ContentHash` with a unique index for authoring-side
duplicate protection.

## Reusable timing structure

The implemented timing model is:

``` text
ExistsInMedia
      |
      +---- MediaTimingSet
                |
                +---- ordered MediaSegment
                           |
                           +---- ExistsInTextMediaSegment
                                      |
                                      +---- ExistsInText
```

Established semantics:

- one `ExistsInMedia` recording references at most one timing set;
- one timing set belongs to one `MediaAsset`;
- several `ExistsInMedia` rows may share a timing set when they use
  the same recording and segmentation;
- `MediaSegment.Sequence` preserves segment order;
- `StartMs` and `EndMs` are nullable, allowing incomplete timing
  authoring;
- the text mapping uses `ExistsInText.ID`, not reusable `TextID`;
- timing identity therefore follows the contextual text occurrence.

The Access timing form is verified with the correct number of text
segments for the selected recording. Timing values can be entered
manually, cleared back to Null, and completed progressively.

Entering an End value copies it to the next segment Start only when that
next Start is Null. Existing authored Start values are not overwritten.

## Current Access timing representation

Despite the historical field names `StartMs` and `EndMs`, the current
Access authoring database does not store canonical elapsed milliseconds.

The Long value preserves the manually entered display shape
`MM:SS.mmm` as numeric `MMSSmmm`.

Verified example:

``` text
stored 319104 -> 03:19.104 -> elapsed 199104 ms
stored 420690 -> 04:20.690 -> elapsed 260690 ms
```

The Access playback helper converts this representation to true elapsed
milliseconds before seeking.

This is an Author Database implementation detail. It must not be
silently treated as canonical milliseconds by Build Tools.

## Timing invalidation when text structure changes

Timing segmentation depends on the structure of contextual text
occurrences.

The verified authoring rule is:

``` text
Add ExistsInText    -> invalidate affected timing
Delete ExistsInText -> invalidate affected timing
Edit SortInPra      -> do not automatically invalidate timing
Petgomo assignment  -> do not invalidate timing
```

When actual Start/End timing values exist, the author receives a warning
before a structural text edit proceeds.

Invalidation of a shared timing set:

1. detaches every `ExistsInMedia` row referencing that timing set;
2. deletes the `MediaTimingSet`;
3. relational cascade removes its segments and text-segment mappings;
4. preserves the recording relationships;
5. preserves the `MediaAsset`;
6. preserves the physical audio file.

This behavior was manually verified both for a single recording use and
for a timing set shared by several liturgical occurrences.

The distinction between an empty timing structure and actual authored
timing is also explicit: a timing set may exist with all Start/End
values Null, while the user warning is concerned with real entered
timing data.

## Recording deletion lifecycle

Recording deletion now respects shared-media ownership.

When one of several relationships to the same recording is removed, the
remaining uses and physical media are retained.

When the last applicable use is removed, associated timing data is
cleaned up and the MediaAsset/physical file is deleted only when no
other media relationship still requires it.

This prevents orphan timing data without destroying legitimately shared
media.

## Authoring text-level playback

The Author Database now has verified text/verse preview playback.

The general playback operation identifies:

``` text
ExistsInMediaID
+
ExistsInText.ID
```

and resolves the corresponding MediaAsset and MediaSegment through the
authoritative relationships.

`TextID` is intentionally not used as the playback occurrence
identity, and editable `SortInPra` is not used as the timing key.

The `TextsForQolo` authoring form now supports:

- selection among available PERFORMANCE recordings;
- playback of the current text occurrence using its authored segment;
- switching between recordings;
- stopping timed playback.

## Access preview player and MP3 seeking

The current Author Database preview uses the legacy Windows MCI API.

Testing with real timed material established that Audacity
Preset/Standard variable-bit-rate MP3 exports can seek inaccurately
through MCI, with error becoming noticeable farther into the recording.

A controlled Constant Bit Rate export corrected the observed problem.

The verified convention for recordings requiring precise timing preview
in the current Access tool is therefore:

``` text
MP3
44100 Hz
Constant Bit Rate (CBR)
192 kbps
```

This convention belongs only to the current Access/MCI authoring preview.
It is not a SyriacPlatform domain requirement and does not constrain the
modern runtime playback architecture. Android runtime audio continues to
use its existing Media3 / ExoPlayer backend.

## Verified boundary after this checkpoint

The following are now established and verified in the Author Database:

``` text
central MediaAsset reuse
MelodyMedia RECORDING relationships
ExistsInMedia PERFORMANCE relationships
publication status
media content-hash uniqueness
manual reusable timing sets
ordered timing segments
TextOccurrence-to-segment mapping
shared timing-set semantics
timing invalidation on structural text changes
timing cleanup during recording deletion
text-level authoring preview playback
CBR convention for reliable Access/MCI timed preview
```

The existing platform/runtime baseline remains verified for Melody
recordings, recording selection, AudioService lifecycle, Android
playback, seek, and Prayer Play All.

The following remains deliberately unimplemented at the package/runtime
boundary:

``` text
ExistsInMedia PERFORMANCE package projection
MediaTimingSet package projection
MediaSegment package projection
ExistsInTextMediaSegment package projection
runtime occurrence-recording resolution
runtime text/verse segment playback
runtime verse synchronization
```

These should extend the existing content-driven media architecture rather
than create a parallel playback system.

## Current restart point

The next platform work should begin from the stable Phase 9 audio
foundation and the newly verified Author Database PERFORMANCE/timing
source model.

Before implementation, the remaining official documentation should be
synchronized, especially the Engineering Notebook and Roadmap. The next
runtime milestone should then be selected explicitly from the roadmap.

No redesign of the existing Melody recording, recording-selection,
AudioService, or Prayer Play All paths is required merely to introduce
PERFORMANCE/timing support.


------------------------------------------------------------------------

# 2026-10-08 Checkpoint --- PERFORMANCE Media and Timing End-to-End Runtime Integration

<!-- PERFORMANCE-TIMING-RUNTIME-CHECKPOINT-2026-10-08 -->

This checkpoint supersedes earlier restart statements that describe
occurrence-level PERFORMANCE media and timing as Author Database-only or
deferred runtime work.

## Verified end-to-end path

The contextual PERFORMANCE path is now implemented through the complete
development pipeline:

``` text
Author Database
    |
    +-- ExistsInMedia (Role = PERFORMANCE, publicationStatus)
    +-- MediaTimingSet
    +-- MediaSegment
    +-- ExistsInTextMediaSegment
    |
    v
controlled CSV export
    |
    v
Build Tools source loading and Schema-v1 mapping
    |
    v
package media selection
    |
    +-- performance-media.json
    +-- media-timing-sets.json
    +-- media-segments.json
    +-- text-occurrence-media-segments.json
    |
    v
ApplicationPackageLoader / PackageValidator
    |
    v
RuntimeContentResolver
    |
    v
ContentRepository / ContentService
    |
    v
PerformanceTextOccurrencePlaybackController
    |
    v
AudioService.playInterval(...)
    |
    v
Android Media3 / ExoPlayer
    |
    v
verse/text-occurrence playback
```

Real Android emulator testing with Occasion 379 verified that selecting a
PERFORMANCE recording and pressing contextual hymn verses plays the
authored intervals correctly.

The UI keeps the earlier Melody `RECORDING` path and the contextual
`PERFORMANCE` path separate. PERFORMANCE selection uses
`PerformanceMediaId`; it must not reuse Melody recording identity.

## Publication filtering

`ExistsInMedia.publicationStatus` is exported through the controlled
media export.

The supported authoring values are:

``` text
PUBLISHED
ARCHIVE
```

Package selection publishes PERFORMANCE rows that are eligible for the
selected package. An ARCHIVE performance is not made available as a
runtime playable performance merely because its source media/timing rows
exist in the Author Database.

Real testing confirmed this behavior: a performance left as ARCHIVE was
correctly absent from runtime playback until its publication state was
changed deliberately.

## Timing representation boundary

The Author Database continues to store timing Long values in display-shaped
`MMSSmmm` form despite the historical `StartMs` / `EndMs` names.

Build Tools now performs the required conversion at the Author Database
mapping boundary:

``` text
MMSSmmm author value
    -> elapsed milliseconds
    -> Schema/Application Package
    -> Runtime
```

Example:

``` text
123456 -> 01:23.456 -> 83456 ms
```

This conversion must remain upstream in Build Tools. AudioService and the
runtime package model consume canonical elapsed milliseconds and must not
learn the Access-specific storage representation.

Real Occasion 379 emulator testing verified timing beyond the first minute
after this correction.

## Runtime timing semantics

The runtime preserves contextual text-occurrence identity.

The playback key is conceptually:

``` text
selected PerformanceMediaId
+
selected TextOccurrenceId
```

The current playback contract is:

``` text
0 complete playable intervals -> Success(Unit), no playback
1 complete playable interval  -> play that interval
>1 complete playable intervals -> INVALID_PACKAGE_DATA ambiguity failure
```

A reusable Text may occur more than once; those uses remain distinct
`TextOccurrenceId` values.

Null or incomplete segment boundaries are not playable intervals and are
filtered rather than fabricated.

No rule has been introduced requiring
`PerformanceMedia.mediaAssetId == MediaTimingSet.mediaAssetId`.
Do not add that semantic constraint without an explicit Author Database
decision.

## Author Database development workflow

The current verified authoring/development workflow is:

``` text
EditPra
    |
    +-- BtnExport
            |
            +-- ExportOccasionForPlatform OccN
                    +-- ExportOccasionData
                    +-- ExportMediaData

PowerShell
    |
    +-- .\preview.ps1 <OccN>

Android Studio
    |
    +-- Run / emulator verification
```

`BtnExport` uses the current `OccN` and exports both Occasion content
and controlled media data.

## Occasion switching and stale Compose resources

A real regression was found when switching from Occasion 379, which has
PERFORMANCE/timing collections, to Occasion 64, which does not require
those optional collections.

The generated Occasion 64 preview was correct, but incremental
Compose/Android build output retained PERFORMANCE JSON resources from the
previous Occasion. The resulting APK therefore mixed current Occasion 64
content with stale Occasion 379 PERFORMANCE resources and runtime package
validation correctly reported 86 fatal invalid-reference issues.

The diagnosis was verified by:

- confirming the generated Occasion 64 package did not contain the
  PERFORMANCE/timing JSON collections;
- confirming stale PERFORMANCE/timing JSON collections were still present
  in the APK;
- confirming a clean build removed the validation failures.

The permanent development-workflow fix is in root `preview.ps1`.
Before building a newly selected Occasion preview it now runs:

``` text
:shared:clean
:androidApp:clean
```

and then:

``` text
:buildtools:buildOccasionPreview
```

The transition `379 -> 64` was manually retested after this change and
both Occasions loaded successfully in the emulator.

Do not remove this targeted cleanup unless the underlying Compose resource
staleness is eliminated and the transition from a package with optional
PERFORMANCE collections to one without them is regression-tested.

## Restart point

When work resumes after this checkpoint:

1. treat PERFORMANCE package/runtime/timed verse playback as implemented,
   not as deferred architecture;
2. preserve the separate Melody RECORDING and liturgical PERFORMANCE
   identities;
3. preserve contextual `TextOccurrenceId` timing identity;
4. preserve the Build Tools `MMSSmmm -> elapsed milliseconds` boundary;
5. use `BtnExport` followed by `.\preview.ps1 <OccN>` for real-content
   preview work;
6. retain the targeted preview cleanup required for safe Occasion
   switching;
7. continue from UI/product integration and additional real-content
   coverage rather than rebuilding the PERFORMANCE foundation.

Verified real-content regression pair:

``` text
Occasion 379 -> PERFORMANCE + timing playback verified
Occasion 64  -> no stale PERFORMANCE validation failures
379 -> 64    -> switching verified after preview cleanup fix
```


------------------------------------------------------------------------

# 2026-10-14 Checkpoint --- Notes Package Foundation and Occasion 378 Verification

<!-- NOTES-PACKAGE-CHECKPOINT-2026-10-14 -->

This checkpoint supplements the 2026-10-08 PERFORMANCE/timing checkpoint. The earlier verified Android verse/timing playback functionality remains implemented; Notes work does not replace or redesign it.

## Implemented Notes scope

Notes originate in the Author Database `Notes` table, whose relevant fields are `NoteN`, `Note`, and `publicationStatus` (`PUBLISHED` or `ARCHIVE`). The controlled Occasion export includes `Notes.csv` for published Notes referenced by the selected Occasion or its related `ExistsIn` records.

The initial Build Tools / Schema-v1 Notes support has been implemented and committed, including Notes source loading and mapping, optional `content/notes.json`, and an optional `noteId` in `content/occasions.json`. The runtime package/domain support for Occasion Notes is implemented and covered by automated tests. The verified code checkpoint for this initial Notes work is commit `97fac38` ("Add initial notes support to Schema V1 packages and runtime").

Three distinct contextual Notes scopes must be preserved:

1. **Occasion note:** `Occasion.NoteN` -> package `Occasion.noteId`. This is the scope currently projected into the generated package.
2. **Prayer notes:** Author Database `ExistsIn` pseudo-records with `ItemType = "PRAYER_NOTE"`, linked to a prayer through `PrayerN` and to the Occasion through `OccaExis`. A prayer can have multiple notes. Projection and UI consumption are not yet implemented.
3. **Liturgical-item occurrence note:** `ExistsIn.NoteN` on an ordinary liturgical occurrence. This is contextual to the occurrence, not a permanent property of its reusable canonical text or Qolo. Projection and UI consumption are not yet implemented.

Do not conflate prayer-note pseudo-records with liturgical items or infer note relationships outside the Author Database.

## Real package verification: Occasion 378

Occasion `378` was exported from Access and built with:

```powershell
.\platform\gradlew.bat -p .\platform :buildtools:buildOccasionPreview -PoccasionId=378
```

The build completed successfully in media-aware mode: 1 prayer, 2 liturgical items, 2 packaged media assets. Output: `buildtools/build/generated/occasion-378-preview`.

The generated `content/occasions.json` contains Occasion `378` with `"noteId": 347`. The generated `content/notes.json` contains Note `347` and its complete Arabic text. This verifies the Access -> CSV -> Build Tools -> Schema-v1 package boundary for an Occasion note. It does **not** establish that Note 347 is already displayed by the Android UI.

The same fixture also includes Prayer Note `346` and liturgical-item occurrence Note `349` in the authoring data; their absence from the current package projection is expected until their respective scopes are implemented.

## Export troubleshooting and Access source sync

An earlier `Occasion.csv` for Occasion 378 contained a second all-empty record (`,,,,,`), causing `AuthorSourceDataLoader` to reject the input ("Expected exactly one Occasion row, but found 2"). The Author Database query confirmed exactly one Occasion 378 row. Re-exporting Occasion 378 through `ExportOccasionData 378`, and again through the Access button invoking `ExportOccasionForPlatform CLng(Me!OccN)`, produced a correct one-record CSV in both cases. The empty-row anomaly could not be reproduced; no speculative exporter fix was applied.

The Access VBA module `modSchemaExporter` was exported from Access and copied into the local tracked path `author-database/tools/modSchemaExporter.bas`. Local changes include `ExportOccasionForPlatform` and `ExportNotes`; a backup and Access-exported comparison copy were also made locally. **At this checkpoint, these VBA changes were not yet committed/pushed to GitHub.** Stage only the intended tracked `.bas` file when synchronizing; avoid committing backup/comparison copies.

## Android reference UI and preview workflow

A functional, deliberately simple Android Reference Application already exists. The documented navigation is `HOME -> OCCASION_DETAILS -> PRAYER_DETAILS -> HYMN_DETAILS`; the UI will be improved later. The next Notes UI task is to inspect and extend the existing Occasion details flow to retrieve and present its note, rather than inventing a separate application UI. Do not mark UI Notes display as implemented until verified in the emulator.

For generating a package only, the direct Gradle `-PoccasionId=378` command above is appropriate. For **switching the Occasion actually embedded in the Android reference app**, use the root `preview.ps1 <OccN>` workflow, which cleans `:shared` and `:androidApp` to prevent stale optional Compose resources from contaminating a different Occasion's APK. Note that `preview.ps1` also updates the development-content selection.

## Tests and next steps

The initial Notes Kotlin work previously passed `:buildtools:test` and `:shared:allTests`. The real Occasion 378 package build and JSON inspection also passed. An Android emulator display test for Notes has **not** yet been performed.

Recommended next sequence:

1. Commit and push the synchronized Access exporter `modSchemaExporter.bas` after reviewing the local diff; keep local backup/comparison files out of the commit.
2. Inspect the existing Android Occasion details UI and its ContentService/runtime API; implement a minimal, contextual Occasion note display and verify it with Occasion 378 in the emulator.
3. Extend package/runtime and then UI support for multiple Prayer Notes, preserving their authored prayer context.
4. Extend package/runtime and UI support for liturgical-item occurrence Notes, preserving occurrence identity.
5. Update `docs/Roadmap v1.4.md` and other applicable documentation as milestones are verified.

Development preference: make small, reviewable changes directly on GitHub where practical, then synchronize locally and run the relevant Gradle/Android tests. Do not treat a GitHub edit as locally tested until those tests run.


------------------------------------------------------------------------

# 2026-10-14 Checkpoint --- Three Contextual Notes Scopes Verified

<!-- NOTES-THREE-SCOPES-VERIFIED-2026-10-14 -->

This checkpoint supersedes the earlier 2026-10-14 Notes checkpoint wherever it describes Prayer Notes or liturgical-occurrence Notes as pending. The earlier checkpoint remains as implementation history. The Phase 9 PERFORMANCE/timing implementation and preview cleanup remain in force.

## Verified content contract

Author Database `Notes(NoteN, Note, publicationStatus)` remains authoritative. Only `PUBLISHED` referenced Notes are selected for package output. Three independent relationships are now implemented:

1. **Occasion:** `Occasion.NoteN` -> `Occasion.noteId: Long?`. The Occasion Details screen shows this note.
2. **Prayer sequence:** `ExistsIn` pseudo-records with `ItemType = "PRAYER_NOTE"`, `PrayerN`, `NoteN`, and `OccaExis` linkage -> `PrayerSequence.noteIds: List<Long>`. Multiple notes are supported, ordered by source `Sort` then `ExistsIn.ID`. These pseudo-records are excluded from liturgical items. Notes are shown only after opening the corresponding Prayer Details screen.
3. **Liturgical occurrence:** `ExistsIn.NoteN` on an ordinary `ExistsIn` occurrence -> `LiturgicalItem.noteId: Long?`. The relationship belongs to the occurrence ID, not to canonical `Qolo` or reusable text. The note is shown only in that occurrence's Hymn Details screen.

Schema-v1 JSON DTOs and runtime domain models accept optional note references, with defaults preserving compatibility with packages lacking them. `content/notes.json` carries the published note text. UI retrieval uses `ContentService.loadNote()`, not direct JSON access.

## Real Occasion 378 verification

The user ran:

```powershell
git pull --ff-only origin main
.\platform\gradlew.bat -p .\platform :shared:allTests :buildtools:test
```

and reported `BUILD SUCCESSFUL`. The generated media-aware Occasion 378 package contains 1 prayer, 2 liturgical items and 2 media assets.

The user inspected generated JSON and confirmed:

- Occasion 378 -> Note 347.
- Prayer 13, PrayerSequence 1623497637901 -> `noteIds: [346]`.
- Liturgical occurrence 4132 (Qolo target 426) -> `noteId: 349`.
- Liturgical occurrence 4133 (Qolo target 208) -> no note reference.
- `notes.json` includes the full text for Notes 346, 347 and 349.

The user also confirmed successful Android emulator display of all three scopes. The Occasion note remains on Occasion Details; Prayer Notes appear only on the selected Prayer Details page; the occurrence note appears only on its Hymn Details page. The final occurrence-note UI commit is `9f887b2`. Earlier integration commits include `eaa59b8` (PrayerSequence note model), `ed17fb0` (Prayer Notes package projection), `4445493` (Prayer Notes screen placement), `7e673dd` (LiturgicalItem note model), and `59e882f` (occurrence package projection).

## Remaining work and limits

- **UI polish deferred:** move the occurrence note from the top of Hymn Details to immediately before the hymn/verse texts. This is a presentation task, not a blocker for content relationships.
- Add targeted automated regression tests for published/archived note filtering, multiple Prayer Notes and authored ordering, and occurrence identity; the successful existing test suites and real-package/emulator checks do not by themselves prove every edge case.
- Review/update the applicable Schema-v1 package specification for the optional `noteId` and `noteIds` contracts.
- Broaden representative Occasion coverage when a real-content requirement warrants it.
- Author Database editorial Notes are **not** Phase 11 personal/user-authored Notes; keep these domains separate.
- Preserve the verified PERFORMANCE/timing contracts and `preview.ps1` cleanup behavior.

## Restart point

Treat all three contextual editorial Notes scopes as implemented and Android-verified for Occasion 378. Do not rebuild this foundation. First close focused test/specification gaps, then select the next requirement-driven milestone from the roadmap. Keep changes small, commit through GitHub, pull locally, and verify with Gradle and emulator when applicable.


------------------------------------------------------------------------

# 2026-10-14 Checkpoint — Editorial Notes focused regression tests

<!-- NOTES-FOCUSED-TESTS-2026-10-14 -->

Four focused Kotlin regression tests individually passed on the user's Windows checkout:

1. Published-only note selection across Occasion, Prayer, and occurrence; excludes ARCHIVE and unreferenced notes (b5324b6).
2. One Prayer Note with ExistsIn.Sort = NULL correctly maps to its PrayerSequence (c629906).
3. Two occurrences of the same canonical Qolo preserve separate occurrence Note IDs (9e6dcaa).
4. Missing optional Notes across all three scopes produce no packaged Notes (75fd9e1).

Authoring clarification: Access VBA currently allows only one Prayer Note per prayer per Occasion; the Prayer Note form disables ExistsIn.Sort, normally leaving it NULL. The platform's PrayerSequence.noteIds list supports future multiplicity, but ordering of multiple authored Prayer Notes is not yet an approved contract. Existing Sort-then-ExistsIn.ID ordering is a technical fallback, not an agreed future authoring rule. This clarification supersedes earlier statements implying Access permits multiple Prayer Notes or that their authored order has been settled.

Focused tests passed individually. A fresh complete buildtools:test suite after these changes has not yet been reported. Next: full Build Tools suite, Schema-v1 package specification update, and roadmap prioritization. UI note placement polish remains deferred; editorial Notes remain distinct from Phase 11 user Notes.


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

## 2026-10-15 — Occasion 379 non-melodic text navigation checkpoint

- Access exporter now emits `Location.csv` for the occasion's linked `ExistsIn` occurrences. The user confirmed 14 Syriac Location labels in the occasion 379 export.
- Build Tools load optional `Location.csv` and map `ExistsIn.locationId` to optional `locationTitle` on non-melodic liturgical items. The field travels through Schema-v1 JSON DTO and domain `LiturgicalItem` without changing occurrence identity (`ExistsIn.ID`). Older packages without this field remain representable.
- Empty non-melodic placeholders remain excluded; authored prayer ordering, repeated occurrence identity, contextual verses, and Petgomo references remain intact.
- Prayer UI now renders non-melodic occurrences as clickable Location-title buttons; the existing item-ID navigation opens the details view with verses and contextual Petgomo. Qolo buttons retain their behavior. Fallback label is `Text` when a location title is unavailable.
- User-reported verification: `SchemaV1CompositionMapperTest` passed; generated occasion 379 preview built with 1 prayer / 16 liturgical items; `GeneratedAuthorPackageRuntimeIntegrationTest` passed after removing its obsolete all-Qolo assumption.
- Not yet independently verified in this checkpoint: the full `:shared:testAndroidHostTest` suite after that test fix, and a new emulator build after UI commit `cd282da`. Do not claim these tests passed without their logs.
- Editorial decision: postpone further visual formatting and ordering polish; current Syriac text presentation is satisfactory. Next milestone is translation authoring/identity/linking design, not UI styling.
- Translation design investigation: see `docs/TranslationArchitectureStudy.md`. No translation database schema change has been approved or implemented yet.


---

## 2026-10-22 — Access translation authoring and published-only occasion export (user verified)

The earlier 2026-10-15 statement that translations were not modeled in Access is **superseded** for the Author Database. This checkpoint covers Access and its CSV export only; it does **not** claim Build Tools, package JSON, runtime, or UI integration.

### Author Database schema and editorial contract

- Existing canonical Syriac sources remain `Texts(TextID)` and `Petgomo(PetN)`; neither table was merged or replaced.
- `Languages(LanguageID, LanguageCode, LanguageName)`, seeded with `ar`, `en`, `fr`.
- `Translations(TranslationID, LanguageID, Translation, Translator, Source, ReviewStatus)`; editorial statuses `Draft`, `Reviewed`, `Approved`.
- `TranslationLinks(LinkID, TranslationID, TextID NULL, PetN NULL, IsPublished)`. Exactly one of `TextID` and `PetN` must be populated per link. A single canonical translation may have multiple links to different Texts/Petgomo. A translation edit affects all its linked sources.
- `IsPublished` belongs to the **link**, not the translation, and is independent of `ReviewStatus`. At most one published link per source/language is allowed by the publishing workflow; Build Tools must validate this invariant independently.
- User enabled both **Cascade Update Related Fields** and **Cascade Delete Related Records** for the relationship `Translations.TranslationID -> TranslationLinks.TranslationID`. The final-delete button checks cascade and deletes one Translations record; Access removes all links. `Remove link` deletes only the current association.
- Distinguish **Author DB alternatives/drafts** from **publishable app data**: only published links and their referenced translations should leave Access in the occasion export.

### Forms and VBA (user tested)

- `frmTextTranslations` opens for a canonical `TextID` or `PetN` and filters by selected content language (Arabic default). Available workflows: inline Edit/Save/Cancel, New translation, Link existing translation, Publish/Unpublish, Remove link, and permanent Delete with affected-link warning.
- The same translation browser opens from `TextsChoose` and `TextsForQolo`; the user verified the latter and will polish its visual layout.
- Runtime VBA modules to retain: `modContextTranslations`, `modTranslationPublishing`, `modTranslationInlineUpgrade`, `modTranslationNewInline`, `modTranslationLinkExistingInline`, `modTranslationPermanentDelete`, `modTextsForQoloTranslations`. Several contain both one-time installation procedures and live button callbacks; do not delete them based on the word Upgrade/Install.

### Occasion CSV export (user tested)

`author-database/tools/modSchemaExporter.bas` now calls `ExportPublishedTranslations` from `ExportOccasionDataToFolder` (commit `8903ca6`). Each `author-database/exports/occasion-<id>/` additionally contains:

- `Languages.csv`: languages referenced by eligible exported translations;
- `Translations.csv`: distinct canonical translation rows referenced by eligible published links;
- `TranslationLinks.csv`: published links only, scoped to TextID/PetN included by the occasion's `ExistsIn -> ExistsInText` and `PetExis` relationships.

No unpublished translation or unrelated occasion links are exported. Shared translations appear once with multiple eligible links. The user explicitly verified successful export, published-only filtering, and correct link counts in Access on 2026-10-22. This is verification of **CSV files**, not of application package contents.

### Next milestone — buildtools to app

1. Inspect current CSV loader/source DTOs, composition mapper, Schema-v1 text/Petgomo translation arrays, package writer, validator, runtime resolver, and UI.
2. Add focused tests for CSV parsing and published-only source/link association, language codes, shared translations, and missing/duplicate references; do not expose unpublished records.
3. Wire Access CSVs through Build Tools into existing Schema-v1 `texts` and `petgomo` translation arrays where compatible, with deterministic ordering and explicit validation of at most one published translation per source/language.
4. Test generated occasion package, shared runtime access, and language selection/display in the app; keep **content translation language** distinct from **UI localization language**.
5. Ask user to run focused Gradle tests on Windows after each small commit. Do not claim platform-side success before those tests.


---

## 2026-10-22 — Translation integration and Access editor handoff

<!-- TRANSLATIONS-APP-ACCESS-HANDOFF-2026-10-22 -->

### Implemented and user-verified

- Access source model remains canonical and independent: `Texts(TextID)`, `Petgomo(PetN)`, `Languages`, `Translations`, and `TranslationLinks`. Published links determine what is exported; drafts and unpublished alternatives remain editorial data.
- Access occasion CSV export produces `Languages.csv`, `Translations.csv`, `TranslationLinks.csv` scoped to published links of the occasion's included Texts/Petgomo. Earlier user verification covered publication filtering and link counts.
- Build Tools / package integration now places language-tagged translation arrays on the corresponding canonical Text and Petgomo content. For occasion 379, the user inspected `petgomos.json`: Petgomo ID 3 has Arabic and English translations; IDs 1 and 2 have none. Text translations are also available in the Android reference UI.
- Android `HymnDetailsScreen` now combines the available Petgomo translation **first** and associated Text translation **second** into one popup, separated by a blank line. Either translation may be absent; the translation trigger is absent when neither exists in the selected language. The content-language selector derives available languages from both entities. Android implementation: `platform/shared/src/commonMain/kotlin/org/syriacplatform/App.kt`, commit `12ce3b8`.
- **User verified in the Android app** that all three cases work: Text-only, Petgomo-only, and both combined in a single translation popup. Visual styling, colors, and popup formatting are explicitly deferred.
- The suggested Gradle task `:shared:compileKotlinAndroid` does not exist in this project. The applicable test task is `:shared:testAndroidHostTest`; do not cite the missing task as a Kotlin compilation failure. The user reported app behavior as verified, but no explicit successful Gradle log for the latest translation UI commit was provided in this conversation.

### Access translation editor navigation and controls

- `frmTextTranslations` must **close and reopen** for every new selected `TextID` or `PetN`, passing fresh `OpenArgs` of the form `Text|<id>` or `Petgomo|<id>`. The attempt to keep the form open and switch context through `Tag` was rejected in practice: the source preview changed but stale translations remained. Plain `Requery` did not correct the stale association. This is a **data-integrity-critical** behavior; do not restore in-place context switching without a comprehensive verified rebind of all controls and data operations.
- `modContextTranslations.OpenContextTranslations` was restored to close/reopen behavior in commit `01a95cc`. It refuses navigation when the translation form is Dirty to avoid silently discarding edits. `CurrentTranslationContext()` remains available for the inline editor helpers; fresh `OpenArgs` is authoritative after reopening.
- `TextsForQolo` has buttons for Text translations and optional Petgomo translations. `modTextsForQoloPetgomoTranslations` now includes `UpdateQoloPetgomoTranslationButton` and `InstallQoloPetgomoButtonState` (commit `365e02a`): the Petgomo button is enabled for a selected saved row with `PetN > 0`, and disabled otherwise. In a continuous Access form, button Enabled is per control, not independently per visible row. Installer preserves an existing OnCurrent event rather than overwriting it. Installation/testing of this specific event hook has not been independently confirmed.
- The user **removed** the Petgomo translation button from Access form `PetExist2` because it produced undesirable results. This removal was made locally in Access, **not** via a GitHub form commit. Do not reinstall the button on `PetExist2` or run `InstallPetgomoTranslationsButton "PetExist2"` unless explicitly requested. Keep the reusable `modPetgomoTranslations` VBA module: its presence alone does not cause behavior, and other callers may use it.
- Access inline helper modules `modTranslationNewInline` and `modTranslationLinkExistingInline` were updated to use `CurrentTranslationContext()` (commits `87f9587`, `6dea36d`). Preserve other established edit/publish/unpublish/unlink/delete workflows.

### Deferred work and restart point

1. Translation display behavior is accepted as complete for now; defer UI visual polish, layout, and colors.
2. Treat Access `frmTextTranslations` close/reopen navigation as the safe baseline. If investigating future stale-data bugs, test switching to a source with zero translations, switching Text ↔ Petgomo, and all edit/link/publish actions before accepting changes.
3. Preserve the removal of the `PetExist2` button and the user's choice to leave that form without a translation launcher.
4. For a new platform phase, first ask which functionality the user wants next. Read the latest `docs/CurrentState.md` and `docs/Roadmap v1.4.md`, then scope a small testable change; do not reopen completed translation integration without a new requirement.
5. Remote GitHub commits and user-verified app behavior are distinct from an independently logged full Gradle suite. Do not claim full suite success unless logs are supplied.

---

## 2026-11-07 — Occasion 379 translation and liturgical-label verification

- **Published canonical translations:** The refreshed Occasion 379 author export includes published Arabic (`ar`) and English (`en`) translations for TextIDs **6064, 6065, 6066, and 6067**. The generated package and runtime verse occurrences are checked by `GeneratedAuthorPackageRuntimeIntegrationTest.publishedTranslationsFromGeneratedPreviewReachRuntimeVerses`. The previous assertion that 6067 was unpublished was removed because the authoring data now marks both translations as published (commit `0f0955b`).
- **Liturgical labels:** Qolo occurrence labels use the liturgical `Location` title before the Qolo name, when present, rather than the Melody name. The separator was changed from an em dash to a colon and space (`: `) in the Android/Compose UI (commit `edc9571`). This is presentation formatting, not a change to source identifiers or mapping.
- **User verification:** The user ran the Occasion 379 preview and checked the application on a connected Samsung Android phone. They confirmed the Location/Qolo label and the colon separator visually. This does **not** constitute a separate visual verification of every translation or other UI feature.
- **Automated verification:** The user reported `BUILD SUCCESSFUL` for `./gradlew.bat :buildtools:test :shared:testAndroidHostTest` and for the targeted published-translation runtime integration test. The full-suite run preceded the separator-only UI change; no later full-suite run has been reported.
- **Repository checkpoint:** The user confirmed synchronization of the translation-test commit `0f0955b`; the subsequent label-formatting commit is `edc9571`. The documentation checkpoint should not be confused with a new application release.

---

## 2026-11-13 — Notation media and Android reference-viewer checkpoint

**Branch:** `feature/notation-media-selection`. **Latest implementation commit:** `7e36791` (rotation handling). This checkpoint supplements earlier milestones; historical “next” sections above may be superseded.

### Implemented and observed

- Author-export / Build Tools / Schema-v1 package path now includes ordered Melody-to-MediaAsset notation links (`MelodyMedia` role `NOTATION`) and selected physical notation images. Occasion 379 development preview previously showed 20 notation links, 19 image assets, 6 recordings, and 11 melodies; these are fixture-specific counts, not a universal content contract.
- Shared runtime indexes and resolves `resolveMelodyNotations(MelodyId)`, filtering the `NOTATION` role and retaining authored order. The lookup is available through `ContentRepository`, `ContentService`, and `PlatformContext.content.loadMelodyNotations(...)`.
- `HymnDetailsScreen` uses the selected effective/candidate Melody and offers `View notation` only when notation assets exist. It reads image bytes from packaged Compose resources (`files/<MediaAsset.path>`), displays ordered pages with Previous/Next, pinch zoom, reset, and Close.
- The notation viewer now uses a full-size Compose `Dialog` with `DialogProperties(usePlatformDefaultWidth = false)`, not a small `AlertDialog`; system-safe drawing insets remain respected. This is **not** Android immersive mode.
- `androidApp/src/main/AndroidManifest.xml` declares `configChanges="orientation|screenSize"` for `MainActivity`. This prevents the usual Activity recreation on rotation, preserving the in-memory `PlatformContext`, navigation, and open notation viewer. It does **not** restore state after process death or other Activity recreation.
- The user explicitly confirmed that notation images appeared in the Android UI, and later confirmed rotation now works correctly. The user also reported `:shared:testAndroidHostTest` BUILD SUCCESSFUL after updating the test service fakes. A complete post-rotation Gradle log was not supplied in this exchange; do not claim one.

### Important implementation boundaries / follow-up

- The image decoder and `Res.readBytes` currently live in the experimental Compose UI; the canonical content service returns metadata, not decoded images. Keep that distinction.
- Notation image-load failure currently shares the same placeholder as loading. Improve explicit error/loading handling and zoom/pan usability when the viewer is polished.
- `configChanges` is a pragmatic Android prototype fix, not a substitute for saved navigation and selection state. Long-term restoration should cover destination, selected Occasion/Prayer/LiturgicalItem, Melody, notation page and viewer visibility after recreation.
- Do not infer that all Android sizes/orientations, iOS, or process-death restoration have been verified.
- Maintain authored media ordering, existing audio behavior, translations, Notes, non-melodic texts and canonical-vs-occurrence identity.

### Proposed next priority

**Application state restoration and navigation lifecycle**, implemented incrementally and tested across Activity recreation, rather than further notation styling. First inventory `App.kt` remembered selections and `NavigationController` state; define a minimal saved-state contract and focused tests. Keep rotation working. After that, revisit reading usability (image pan/zoom and loading states), then broader representative-content and cross-platform verification.


---

## 2026-11-18 — Android liturgical reading, notation, translation and prayer playback checkpoint

<!-- ANDROID-READING-PLAYBACK-ACCEPTED-2026-11-18 -->

**Branch:** `feature/notation-media-selection`. **Implementation through:** `2e052d0` (prayer playback toolbar order). This checkpoint supersedes the 2026-11-13 proposal to prioritize viewer styling/state restoration immediately: the user now considers the current hymn, notation, audio, and translation experience satisfactory and explicitly wants to return to database services. Earlier milestones remain historical.

### User-accepted Android behavior

- The contextual hymn-details view and non-melodic-text view share verse rendering and translation interaction. Each verse shows a number and, when a translation exists in the selected language, a compact adjacent trigger; its spacing and vertical placement were adjusted for Syriac readability. The Arabic trigger remains `ع` and English `en`.
- The translation selector is independent of UI localization. Translation content combines contextual Petgomo first and canonical Text second, where present. Translation popup placement accounts for the audio mini-player: it sits above the player when visible, and at the bottom when no player is visible. Translation selection and popup state are retained across ordinary rotation.
- The hymn view presents selected melody recordings and notation media without confusing them with contextual prayer-performance recordings. The notation reader supports multiple pages, zoom and rotation continuity. Contextual Notes and non-melodic text grouping remain available. The user explicitly reported satisfaction with the hymn, notation, playback and translation pages.
- The prayer-details `تشغيل الكل` action now builds its queue from `ContentService.loadPerformanceMedia(liturgicalItemId)` rather than `loadMelodyRecordings(melodyId)`. In authored prayer-item order, it takes the first returned contextual performance recording for each item and skips items with no performance recording. This deliberately selects **one performance per liturgical occurrence**, not every melody candidate or every performance alternative.
- The prayer queue uses `PlaybackQueueController` and `AudioService` to start the first available recording, advance automatically on completion, pause/resume, stop, and jump to previous/next recordings. The compact playback toolbar is right-aligned; the user approved the RTL-oriented symbols and final order (left-to-right): next, stop, pause/resume, previous. The previous control is at the far right.
- Opening an individual hymn or leaving the prayer stops the prayer queue, avoiding overlapping playback sessions.

### Implementation locations and decisions

- `platform/shared/src/commonMain/kotlin/org/syriacplatform/App.kt`: `PrayerDetailsScreen`, `HymnDetailsScreen`, shared verse/translation UI and notation viewer.
- `platform/shared/src/commonMain/kotlin/org/syriacplatform/audio/queue/PrayerPlaybackQueueBuilder.kt`: contextual performance queue selection, no melody-based fallback.
- `platform/shared/src/commonMain/kotlin/org/syriacplatform/audio/queue/PlaybackQueueController.kt`: queue lifecycle and previous/next navigation.
- `platform/shared/src/commonMain/kotlin/org/syriacplatform/audio/queue/PlaybackQueueEntry.kt`: queue entry owns a `LiturgicalItemId` and `MediaAsset`; optional legacy `melodyId` is retained for source compatibility and is not the basis of the new prayer queue.
- `platform/shared/src/commonTest/kotlin/org/syriacplatform/audio/queue/PrayerPlaybackQueueBuilderTest.kt`: updated focused scenarios for first contextual recording, ordered items, and missing recordings.
- Do not replace contextual `PERFORMANCE` relationships with `RECORDING` links to melodies; the two have different purposes. Do not silently choose a different performance when the first is available.

### Verification boundaries

- The user confirmed the latest Android prayer playback and toolbar arrangement work well, and approved the current hymn/notation/translation experience.
- The user has **no liturgical occurrence with multiple performance recordings** in the current test data. Selection of the first among multiple contextual recordings is implemented and covered by a focused test case, but has **not** been visually verified on a real multi-performance occurrence.
- No independent Gradle execution was available to the assistant. Do not infer a fresh full-suite success from GitHub commits or user acceptance alone. Before substantial database-service changes, run `:shared:testAndroidHostTest`, `:buildtools:test`, and `:androidApp:assembleDebug` as applicable.
- Ordinary Android rotation is handled via manifest `configChanges`; process-death restoration, all device sizes, and iOS remain unverified. These are deferred, not declared complete.

### Next engineering focus — database and content services

The user explicitly requests a return to improving **database services** rather than more UI polishing. Before implementing anything, inspect the current `ContentService`, `ContentRepository`, runtime index/resolver, package-loading boundaries, and relevant tests; distinguish platform database/content-service improvements from Access Author Database editorial changes. Agree on a narrow requirement, preserve canonical content vs. liturgical occurrence identity and authored ordering, add focused tests, and use small commits. Do not assume the next task is translation UI or notation styling.

---

## 2026-11-23 — Shared hymn navigation and Occasion/Shhimo UI parity

**Branch:** `feature/notation-media-selection`. **Latest implementation commit:** `73b9281`.

- Both applications use the shared `HymnDetailsScreen` and its optional `onNextItem` callback. A subtle downward arrow at the bottom of the scrollable reading content navigates directly to the next liturgical occurrence within the current prayer, if one exists. The arrow is absent on the last navigable occurrence. Navigation stops active audio, clears selected melody and notation state, and resets the reading scroll to the top on item change.
- Occasion navigation resolves the ordered current prayer from `ContentService.loadOccasion`; its navigable list now includes both `ResolvedLiturgicalItemTarget.Qolo` and `ResolvedLiturgicalItemTarget.NonMelodicText`. Commit `73b9281` fixed missing arrows for non-melodic texts and transitions between those types. It does **not** currently include `Text` or `UnresolvedQolo` targets in this next-item list; revisit if those are intended to be openable reading pages.
- Shhimo passes the current prayer's ordered `itemIds` through `ShhimoDailyScreen` into `ShhimoSessionViewModel`; both the standalone `shhimoApp` and Shhimo entry point in `androidApp` support sequential navigation, including non-melodic items. The Android entry point's callback-signature compilation error was corrected in commit `73462f8`.
- Occasion's first three screens (occasion list, occasion prayer list, prayer liturgical-item list) now follow the accepted Shhimo reading style: centered headings, quiet back navigation and divider, text rows rather than filled buttons, `6.dp` list spacing and `10.dp` row vertical padding. Their backgrounds now use `MaterialTheme.colorScheme.surface`, matching the Shhimo navigation screens (commit `587b0f2`). The Occasion landing heading is localized in Arabic, English, French and German.
- Shared rendering is established for the hymn page, but the first three navigation screens remain separate composables with aligned styling. Do not claim they are already extracted into a single cross-app component. Preserve each application's distinct navigation and content loading.
- The user tested and approved the Occasion navigation restyling/background and subsequently confirmed the non-melodic next-item fix as satisfactory. These approvals are not a substitute for a fresh full Gradle test run; the assistant did not execute a local build.

**Next agreed focus:** investigate the eight-qine / eight-melody association and import from the Access authoring data through exports, Build Tools, package, runtime and selection UI. Preserve one liturgical occurrence and its text while resolving alternative melodies by qinto; first inspect actual data and existing mapping before choosing a fix.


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


## 2026-12-02 — Shared recording timing data repair and handoff

No platform runtime code change in this investigation. Authoring fix: SyriacAuthorDB branch `cleanup/access-stabilization-20261105`, code checkpoint `7685ded`; see [authoring stabilization notes](https://github.com/Polus-GAJO/SyriacAuthorDB/blob/cleanup/access-stabilization-20261105/docs/access-stabilization-20261105.md).
- New verse playback failure was traced to missing ExistsInMedia.MediaTimingSetID in Access, not Android clipping. CSV and package faithfully reproduced the missing values. Qolo 236 had 11/56 populated weekly tone links; authoring repair restored 59 eligible links across the database, including the 45 missing for Qolo 236. Repeat audit returned zero eligible links.
- Authoring now synchronizes compatible shared recordings on linking and timing creation, preserving timestamps and distinct occurrence IDs. User confirmed rebuilt Shhimo plays verses across seven days/eight tones and a separate single-recording final Vespers hymn newly linked across the week works.
- Earlier compressDebugAssets failure was cleared by clean/install; it was not the cause of missing timings. Earlier report of missing occurrences 10330/10331/10332 remains unverified after repair; generated package contained all three. Do not mark this separate issue resolved without confirmation.
- Next agreed milestone remains Phase 10 Search Domain inventory and design. No search implementation yet. Preserve approved UI/audio baseline. No independent device or full automated suite executed for this checkpoint.

**Final user verification (2026-12-02):** The user explicitly confirmed that all three previously questioned liturgical occurrences (10330, 10331, 10332) now appear with their recordings and associated verse timings. This closes the outstanding occurrence-visibility observation for these examples; its separate root cause was not isolated. Both repositories were fast-forward synchronized at e86a597 (authoring) and 8f90e08 (platform) before this documentation-only addendum, with no tracked local changes; known untracked local files were retained. Proceed to Phase 10 Search Domain inventory. No independent device or automated regression test was performed.


## 2026-12-03 — Phase 10 Android search checkpoint

Code/test checkpoint `50e1061` on `feature/search-domain`; original stable branch remains unchanged. User confirmed practical search UI and navigation in both Android apps, including selected Shhimo qinto preservation, canonical name grouping and contextual display. Latest weekly relationship correction verified by full Android host task (BUILD SUCCESSFUL in 1m 4s); device verification of that last correction remains pending. No iOS validation or merge claimed.

Shared offline prepared linear search uses the validated runtime store, lazy normal/precise corpora, authored reverse relationships, cancellation and lifecycle ownership. UI defaults to substring and contextual results, with 50-result pages; raw API default remains phrase. Canonical presentation groups identical trimmed names across name fields before pagination, retains underlying IDs and distinct contextual positions; independent text IDs are not merged. Search opens actual liturgical reading pages, retains search session for reopening, and preserves selected weekly qinto. Matched verse/translation highlighting is temporary (8 seconds). Arabic normal matching removes vowel marks and folds carrier hamza/madda to base letters, preserves standalone hamza, ta marbuta and alif maqsura; Arabic originals stored in Syriac field also normalize, but original language tagging remains a limitation. French/German accents retained. No fuzzy search or server dependency.

Weekly melody lookup includes authored candidates assigned to qintos 1–8; navigation validation accepts those candidates. Audit: 132 weekly items; resolved item/melody links per qinto 196,130,128,127,127,203,127,137 (1175 total), missing search links zero for all eight. Five items per qinto have no resolved melody; not repaired or inferred by search. Search covers all eight qintos, not only the selected one; a matching melody may belong to another qinto while reading retains the selected qinto.

Host performance: maximum warm P95 real 0.6782 ms; first common 23.1189 ms; synthetic 1x/2x/5x/10x maximum P95 3.4574/4.0069/8.7854/14.4469 ms. Median retained heap real 1831536 bytes; synthetic 1x 5544552, 2x 10904032, 5x 26893760, 10x 53670072 bytes. These measure core host search, not end-to-end presentation/device latency, peak or native memory. Synthetic translations are not production translations. No new indexing justified by host results.

Remaining verification: rebuild both Android apps and smoke-test latest weekly melody change on device; quantitative device performance/peak memory, iOS, and remaining inline prayer highlighting/translation and original-language tagging limitations are deferred or unverified. Do not claim full cross-platform closure. See SearchDomain-Phase10.md, SearchUI-Phase10.md and SearchPerformance-Phase10.md.


**Final Android acceptance — 2026-12-03:** Following the final weekly melody relationship correction and documentation checkpoint `143829a`, the user confirmed that current practical use works without observed errors. Phase 10 is accepted as complete for the current Android scope at code checkpoint `50e1061`. Quantitative device profiling, iOS validation and previously documented secondary limitations remain deferred; no merge into the earlier stable branch is claimed. Review the roadmap before starting the next phase.

## Phase 11 Android acceptance — 2026-12-05

Code checkpoint d4798d6; pre-acceptance documentation checkpoint a646106; branch feature/search-domain. Author reported successful full shared Android host regression and both debug builds: `./gradlew.bat :shared:testAndroidHostTest :androidApp:assembleDebug :shhimoApp:assembleDebug`, BUILD SUCCESSFUL in 32s, 109 tasks (20 executed, 10 from cache, 79 up-to-date). Existing Kotlin/Compose/Android deprecation and redundancy warnings remain non-blocking. Individual XML test reports and a post-refresh device run were not supplied. Earlier practical acceptance of favorites and service menu in both apps was reported by the author.

Phase 11 accepted for current Android functional scope: contextual favorites with stable authored identities, versioned local JSON and atomic Android persistence adapter, current liturgical ordering and display labels, shared service menu and localized direction-aware controls. Existing preferences retained; no qinto in favorite identity. Missing/ambiguous targets retained without silent remapping. See UserDomain-Phase11.md for design and limitations.

Deferred verification: actual package replacement and multi-day Occasion coverage, Android persistence instrumentation, iOS, process-death, and inline prayer-only favorites. Final About/version/rights/privacy metadata and backup policy belong to production readiness. No release, beta increment, tag or merge. Next: Phase 12A content audit, package sizes and release/update compatibility, then Phase 13 iOS foundation, then Phase 12B production policies and distribution.

## Phase 12A.1 — Baseline and Inventory — 2026-12-08

Phase 12A.1 baseline verification and architectural inventory
completed on Surface Pro 11.

Platform baseline: a41f02b6, branch feature/search-domain.
AuthorDB baseline: 2e2260f, branch
cleanup/access-stabilization-20261105.

The author confirmed successful execution of:
- Shared Android host tests.
- Both Android debug application builds.
- Build Tools tests.

A local Shhimo APK packaging issue was identified:
three backup directories were included in debug assets.
The directories were moved outside the repository,
and a targeted clean rebuild reduced the APK size
from 2378.94 MiB to 952.50 MiB.

Final APK inspection confirmed zero backup entries.

The architectural review identified 17 audit findings,
including existing validation coverage, content selection
differences, media timing integrity, exporter synchronization,
package metadata and distribution artifact verification.

See ProductionReadiness-Phase12A.md for the complete
baseline, audit register, architectural decisions,
implementation plan and review limitations.

Phase 12A will reuse existing validation infrastructure.
Audit operations are read-only by default.
Shhimo remains the initial reference application.

No production code, database schema, application version,
release, tag or branch merge was changed.

Next implementation step:
12A.2.1 — Audit result model.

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

## Shared hymn Liquid Glass visual trial — 2026-12-16

Branch: feature/hymn-liquid-glass; code checkpoint 3054567.
Author accepted the shared hymn visual trial (floating glass toolbar, readable
tint, 5 dp shadow, transparent Android navigation background, glass compact
audio player and musical notation icon). Device observations reported by
author; the instructed trial was Shhimo Android. LG.7 remains pending:
full shared Android host/build regression and equivalent Occasions device
verification. No iOS verification, profiling, release, version increment
or branch merge.

Agreed forward visual design: the first page of each application has its
own background/content and meaningful content icon. Prayer and hymn lists
will reuse the approved hymn parchment and glass components. This is a
future visual migration, not implemented by this checkpoint. The existing
audio player on list pages retains its previous style until migration.
Actual backdrop blur deferred to avoid unmeasured performance cost.
See PlatformVisualDesign.md for the design decision, checkpoints and scope.

## Shared hymn Liquid Glass acceptance — 2026-12-16

Branch: feature/hymn-liquid-glass; code checkpoint 3054567;
pre-acceptance documentation checkpoint 38c05d5.

The author reported device testing of both Shhimo and Occasions, confirmed
that the visual changes are good and do not adversely affect application
operation, and explicitly accepted the result. LG.1–LG.7 accepted within
the reported Android device-functional and visual scope. Approved design
is the shared baseline for the hymn page and future internal list pages.
Separate Gradle output and test reports were not supplied; no claim of
independent automated regression, exhaustive coverage, quantitative
performance/memory profiling or iOS validation. No code change, release,
version increment, tag or merge.

Next UI scope: migrate the prayer and hymn lists to the shared parchment
and glass components, with a separately designed first/home page for
each application. Maintain content/navigation semantics and existing
roadmap. See PlatformVisualDesign.md.

## Shared internal-page visual acceptance — 2026-12-16

Branch: `feature/shared-navigation-ui`; accepted code checkpoint
`fd5ccc70f7cf744f944e62156e55f8782c427be4` (SN.4).
Parent visual acceptance: `feature/hymn-liquid-glass`, code `3054567`,
documentation `1e77920`. Phase 12A implementation/documentation
checkpoints remain `171985f` / `3f7201f` on `feature/search-domain`.

The author accepted the shared internal-page visual baseline for Shhimo
and Occasions. SN.1 extends parchment and floating glass navigation/playback
controls to prayer and hymn lists; SN.2 and SN.3 refine capsule size and
color but are visually superseded. SN.4 removes list capsules completely:
clickable centered text directly on the parchment, with a subtle warm
glyph shadow. Glass toolbar, independent controls, compact audio player
and notation icon remain approved; first/home pages retain separate
future designs. Use `PlatformVisualDesign.md` as the current design
authority, superseding the earlier planned glass treatment of list entries.

Earlier device testing of both apps was reported by the author, followed
by visual feedback and explicit final design acceptance. Final separate
build/test logs, per-device test matrix, quantitative profiling and iOS
validation were not supplied. The parchment asset remains local and is
not tracked in Git. Preserve it and other untracked local files.

Handoff to the existing SyriacPlatform 7 development session: resume
Phase 13 iOS Foundation and cross-platform validation, then Phase 12B.
Inspect the active working branch before explicit integration of the
accepted shared UI branch; do not assume any local iOS changes are already
included. Home-page visual design remains pending. No merge, tag, release,
version increment, signing or package-format change. This acceptance
commit is documentation only.

## Shhimo home visual checkpoint — 2026-12-17

Branch: `feature/shared-navigation-ui`; author-accepted HP.5 cover
checkpoint `d70e1be` (HP.4 test checkpoint `9439a82`).
The author confirmed the portrait/landscape cover, revised Shhimo day
and prayer pages, and subsequent book-title spacing. The shared list
viewport has floating controls; hymn detail remains unchanged. HP.6
adds visual emphasis to the device-local civil weekday only, pending
build/device verification. See PlatformVisualDesign.md and
ShhimoHomeVisualTrial.md. Occasions home design is next, separately.
No independent build log, HP.4 Occasions test, iOS verification,
version change, or branch merge is claimed. Phase 13 remains deferred.

## Shhimo HP.6 author acceptance and search finish — 2026-12-17

The author confirmed the current-day highlight at `67c85c2`, following
HP.5 home acceptance. The accepted Shhimo cover remains unchanged.
The final search visual trial uses the shared direction-aware back
arrow and warm yellow-ivory paper background, without changing search
logic, saved scroll state, playback or navigation. Because SearchScreen
is shared, both applications receive the refinement. Search device
verification is pending; Occasions home remains the next design scope.
No release, version, merge, independent test log or iOS claim.

## Shhimo launcher artwork trial — 2026-12-17

The author accepted the shared search visual refinement at `37b0a62`
and requested a Shhimo-only launcher design: two gold Syriac words on
the approved burgundy velvet. New Android launcher layers, legacy
square/round variants and a store artwork candidate are prepared;
image formats, dimensions and adaptive safe area checked, with Android
build/device and author icon confirmation pending. No independent
search regression log, iOS validation, release, version or merge.
Occasions home remains the next visual design scope.

## Shhimo visual design acceptance — 2026-12-17

The author explicitly declared the Shhimo visual design complete after
the launcher artwork checkpoint `3233524` and authorized moving to
Occasions visual design. The home cover, adaptive orientation layouts,
weekday highlight, day/prayer lists, shared search finish and launcher
identity constitute the accepted design baseline. Earlier practical
Android testing was author-reported. No new independent build logs,
launcher-mask/device matrix, iOS validation or production release
are claimed. Begin Occasions home visual discussion before implementation;
preserve the approved shared internal UI and Phase 13 deferral.

## MO.1 — Occasions Library architecture (2026-12-17)

The author approved dark-green velvet and a table-of-contents home, then
confirmed the long-term target: users select/download individual
occasions into their own offline library. The current preview selects
one package at build time. Begin with independent local packages and
a library/session boundary rather than a monolithic package merge;
preserve existing single-occasion generation and accepted Shhimo.
See `OccasionsLibrary-MO.md` for static source inventory, identity and
media boundaries, user-data retention and the MO.1–MO.6 gates.
No runtime changes, test executions, version/merge/release or actual
download implementation. Next: select two real exports and MO.2 local
prototype, then MO.3 search/favorites before MO.4 visual home.
Phase 13 remains temporarily deferred; Phase 12B unchanged.

## MO.2.1 — local Occasion library foundation (2026-12-17)

Branch `feature/occasions-library` from MO.1 `d6ae2c9`.
Author reported exports; choose 378 and 379 for the initial trial,
370 for later addition. Implement in-memory LocalOccasionLibrary
with isolated validated repository/store/source sessions, expected
logical and authored identity checks, duplicate rejection and scoped
media bytes. The repository caches manifest and runtime store from
one validated load. Add collision/failure common tests and optional
read-only two-real-package Android host integration. No actual
persistent installs, app UI integration or global search yet.
See OccasionsLibrary-MO.md section 10 for Windows test commands.
Tests/build/device verification pending; accepted Shhimo visuals,
single-occasion preview, package schema, versions and visual branch
remain unchanged. No release or merge.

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

## 2026-12-17 — Both book identities accepted; local-library Android handoff

Active isolated branch `feature/occasions-library`; accepted visual
artwork checkpoint `97cee8c6617236caab5287b2bef6e7be3b65bd25`; label-only code checkpoint
`4d6fb7290530957d1e7d558acc900de24f80056e`. The author confirmed the final green cover
and launcher looked wonderful and requested only the visible label
`ܡܥܕܥܕܢܐ`. The Android app_name resource now supplies that exact
label; device confirmation of the new label is pending. Shhimo
`ܫܚܝܡܐ` remains unchanged. Both app-specific book-cover visual
designs are accepted within the author-reported Android scope, as
are the shared LG/SN presentation and the local two-package functions
tested in MO.2/MO.3.

Current preview: real independent packages OccN 378/379, A/B/A verified
without replacing packages (host BUILD SUCCESSFUL 1m 19s,
33 tasks: 7 executed/26 up-to-date); opt-in Android build 58s,
59 tasks; scoped search host build 25s, 33 tasks. Author additionally
reported successful on-phone search across both packages, navigation,
favorites persistence, settings/menu, green cover and launcher. See
[OccasionsLibrary-MO.md](OccasionsLibrary-MO.md) for exact evidence,
checkpoint references, limits, label verification commands and restart
priorities. [PlatformVisualDesign.md](PlatformVisualDesign.md) records
the accepted artistic specification, including Shhimo
`3233524` and previously approved shared internal-page UI `fd5ccc7`.

This is a meaningful Android visual and local-library milestone, not
production or iOS acceptance. No independent new build output for
MO.4.3, full ordinary single-Occasion/Shhimo regression, quantitative
profiling, exhaustive accessibility or Apple test has been supplied.
MO.5 durable installation/catalogue/order/revision/removal UX,
MO.6 actual remote distribution, Phase 13 iOS and Phase 12B production
readiness remain open. Resume only after discussing priority; the
Phase 13 Mac prerequisite and explicit branch reconciliation remain.
No application/version ID change, merge, release, tag, user-data reset
or deletion of existing local sources or assets.

## 2026-12-18 — Three-occasion extension and Surface Pro handoff

The author confirmed the unchanged Android library code
(`4d6fb72`, previous docs `5826bad`) now displays OccN 370, 378, 379
in that explicitly selected order on the green cover, and all
requested phone tests were good. The successful extension required
no application code changes. An initial ordinary single-occasion
screen was corrected by explicit opt-in rebuild and installation;
the exact underlying cause was not conclusively established.
See OccasionsLibrary-MO.md for the build command and evidence limits.
MO.5/MO.6, full ordinary Android regression and iOS remain pending.

The author is continuing on Surface Pro 11. First synchronize all
remote branches by fetch/fast-forward, preserving local commits,
untracked/ignored files and existing feature branch separation.
The working branch for continuing the library is
`feature/occasions-library`. Git synchronization does not transfer
ignored local author exports, media library, generated packages or
parchment artwork; check them independently. No merge, release,
version change, reset, cleanup or new implementation.

## Surface Pro debug signing continuity — 2026-12-18

The author reported successful construction of the three-occasion
debug APK but an update rejection on the phone because the new and
installed certificates differ. Introduce optional Occasions-only
`occasionsDebugKeystore` (same technique as Shhimo's
`shhimoBetaKeystore`), keeping the original key outside Git,
otherwise leaving default debug signing unchanged. Verify candidate
certificate against the installed APK, never uninstall to fix this
mismatch. Build and same-signature install remain unverified.
See OccasionsLibrary-MO.md. No release, version, ID or data change.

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
