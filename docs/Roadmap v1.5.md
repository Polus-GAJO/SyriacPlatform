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
| 11 | User Domain | Active |
| 12 | Production applications | Existing Android apps advanced; production readiness pending |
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
