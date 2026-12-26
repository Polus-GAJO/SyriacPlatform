# SyriacPlatform — Roadmap v1.5

Date: 2026-12-04
Baseline: feature/search-domain, 7ff4a44.
Supersedes forward priorities in Roadmap v1.4; historical decisions and detailed records remain in v1.4 and CurrentState.

## Phase status
| Phase | Scope | Status |
|---|---|---|
| 1 | Repository foundation | Complete |
| 2 | KMP foundation | Android complete; iOS deferred |
| 3 | Common foundation | Complete |
| 4 | Kernel | Current scope complete |
| 5 | Navigation | Current scope complete |
| 6 | Content/package runtime | Current scope complete |
| 7 | Author database integration | Complete for current scope |
| 8 | Generalized Build Tools | Complete for current scope |
| 9 | Audio | Android functional scope accepted; further regression and iOS pending |
| 10 | Search | Android accepted 2026-12-03; device profiling and iOS deferred |
| 11 | User Domain | Android functional scope accepted 2026-12-05; deferred verification recorded |
| 12 | Production applications | 12A accepted 2026-12-09 within Android scope; 12B pending |
| 13 | iOS | Pending |

## Agreed forward order
1. Phase 11 User Domain.
2. Phase 12A: content audit, package sizes, release/update compatibility.
3. Phase 13: iOS foundation and cross-platform validation before final production policies.
4. Phase 12B: licensing, distribution, release signing, final regression and store preparation.
5. Publish each app according to content readiness.

## Phase 11
11.1 Existing User Domain Inventory
11.2 User Data Requirements
11.3 Favorites Domain Design
11.4 Persistence Architecture
11.5 Content Update Compatibility
11.6 Core Implementation & Tests
11.7 Application Integration
11.8 Regression & Documentation

Keep user data independent of canonical content and package replacement. Reuse existing preferences contracts and preserve stored values. Decide favorite identity and navigation semantics before implementation. Personal notes deferred unless required. Offline first; no mandatory accounts, cloud sync, server, or speculative database migration.

## Parallel beta workflow
Shhimo 0.1.0-beta.2, version code 3, remains the distributed baseline. Controlled export workflow documented in ShhimoBetaReleaseWorkflow.md at 7ff4a44. Full export/archive/update test pending for beta.3. Daily previews do not increment version. Production signing policy remains separate. No release triggered by this roadmap.

## Deferred validation
Quantitative device profiling, iOS, process-death restoration, large notation image resilience, original language tagging and inline prayer search highlighting remain unverified or deferred. Preserve authoritative Access relationships, stable IDs and authored ordering. No stable branch merge implied.

## Phase 11 Android acceptance — 2026-12-05

Code checkpoint d4798d6; pre-acceptance documentation checkpoint a646106; branch feature/search-domain. Author reported successful full shared Android host regression and both debug builds: `./gradlew.bat :shared:testAndroidHostTest :androidApp:assembleDebug :shhimoApp:assembleDebug`, BUILD SUCCESSFUL in 32s, 109 tasks (20 executed, 10 from cache, 79 up-to-date). Existing Kotlin/Compose/Android deprecation and redundancy warnings remain non-blocking. Individual XML test reports and a post-refresh device run were not supplied. Earlier practical acceptance of favorites and service menu in both apps was reported by the author.

Phase 11 accepted for current Android functional scope: contextual favorites with stable authored identities, versioned local JSON and atomic Android persistence adapter, current liturgical ordering and display labels, shared service menu and localized direction-aware controls. Existing preferences retained; no qinto in favorite identity. Missing/ambiguous targets retained without silent remapping. See UserDomain-Phase11.md for design and limitations.

Deferred verification: actual package replacement and multi-day Occasion coverage, Android persistence instrumentation, iOS, process-death, and inline prayer-only favorites. Final About/version/rights/privacy metadata and backup policy belong to production readiness. No release, beta increment, tag or merge. Next: Phase 12A content audit, package sizes and release/update compatibility, then Phase 13 iOS foundation, then Phase 12B production policies and distribution.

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

## Shared hymn visual design acceptance — 2026-12-16

Parallel visual-design scope (not a new numbered platform phase).
Code checkpoint 3054567 on feature/hymn-liquid-glass. LG.1–LG.7 accepted
within author-reported Android visual and functional testing of Shhimo
and Occasions. Separate automated regression outputs, quantitative
profiling and iOS validation not supplied. See PlatformVisualDesign.md
for the accepted glass/transparent toolbar/notation/audio treatment and
the planned shared parchment and glass migration of prayer/hymn lists.
Each application's first/home page retains its own visual identity.
No merge, release, tag, version change or change to the agreed order of
Phase 13 and Phase 12B.

## Shared internal-page visual acceptance — 2026-12-16

SN.1–SN.4 accepted as a parallel Android visual-design scope.
Branch `feature/shared-navigation-ui`, code checkpoint `fd5ccc7`;
descends from LG.7 acceptance documentation `1e77920`.
The approved shared layout now includes parchment prayer and hymn
lists, glass navigation/playback controls and clickable list text with
light glyph shadows instead of capsules. Supersedes the preceding
planned glass list-item treatment. Individual Home designs remain
pending. See `PlatformVisualDesign.md` and `CurrentState.md`.
Final automated logs, quantitative profiling and iOS validation
remain separate from the author-approved visual result. Resume
Phase 13, review integration with active iOS work, then Phase 12B.
No merge, release, version change or alteration of the numbered roadmap.

## Shhimo visual acceptance and Occasions Library scope — 2026-12-17

Shhimo visual design accepted by the author at launcher code `3233524`
(acceptance docs `23f2ecb`). The author approved green velvet for
Occasions and requested a user-selected downloadable offline library
before completing its home. Add bounded MO.1–MO.6 work as specified in
`OccasionsLibrary-MO.md`: architecture; two independent local packages;
library search/favorites/lifecycle; visual home; catalog/install UX;
remote source. MO.1 is documentation/static inventory, not implementation
or runtime acceptance. No renumbering of Phase 13/12B, release, version
change or branch merge. MO.6 distribution policy depends on subsequent
production/security and hosting decisions; no publication authorized.

## Visual and local Occasions library handoff — 2026-12-17

`feature/occasions-library`: Shhimo and Occasions visual design
accepted in author-reported Android scope. Occasions artwork
`97cee8c`; label-only code checkpoint `4d6fb7290530957d1e7d558acc900de24f80056e` pending
device confirmation of the visible label. MO.1 architecture agreed;
MO.2 local independent 378/379 packages and MO.3 unified search,
favorites, navigation and shared menu accepted within documented
Android tests. MO.4 author visual acceptance recorded. MO.5 real
catalogue/order and durable local package installation/revision/
removal workflow, and MO.6 actual remote distribution, remain open.
See OccasionsLibrary-MO.md, PlatformVisualDesign.md and CurrentState.md
for tests, limits and restart guidance. Separate ordinary Android
regression, accessibility coverage, profiling and iOS validation
remain pending. Phase 13 iOS Foundation is deferred until the author's
Mac is ready; explicitly reconcile isolated branches and confirm the
next milestone with the author. The existing Phase 13 then Phase 12B
forward order is not renumbered or superseded. No release, tag, merge,
version change or cleanup.

## Local library expansion checkpoint — 2026-12-18

Three prepared occasions 370, 378, 379 displayed in the author's
requested order and all requested device tests reported good without
application code change. MO.2/MO.3 local Android scope and MO.4
visual acceptance now have a three-occasion extension observation.
MO.5/MO.6, ordinary regression, iOS and Phase 12B remain open.
Surface Pro 11 synchronization is a workstation handoff, not a new
implementation phase or branch integration.

## MO.5.1 start — 2026-12-18

Author confirmed Surface signing setup and approved MO.5. Start common
catalogue/installed-registry contract and tests; then implement safe
staged local source installation, shared management UI and explicit
replace/remove lifetime/recovery. See OccasionsLibrary-MO.md for bounded
steps and pending verification. No actual download, version change,
release, merge, or alteration to Phase 13/12B ordering.


## Corrected network commerce fixture acceptance — 2026-12-26

The author reported the complete internal Android v3 synthetic free and paid
library checkout/install/offline-reopen scenario successful, and temporary
Play order-management permission removed. See
`NetworkCommerceCorrectedTransition.md` for exact build/cloud identity,
operator evidence and unverified remote closeout details.
MO.6.4D.8 sandbox end-to-end gate accepted; next review ordinary Occasions
Android integration under a separate staging configuration. This is not
production readiness or authorization to publish real content, enable
ordinary purchases, reuse synthetic entitlements, or merge branches.
Account-free legitimate restoration, cancellation/refund reconciliation,
production identity/configuration/security and ordinary app regression remain
explicit gates. No alteration to the Phase 13/iOS and Phase 12B ordering.
