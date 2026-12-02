# Phase 10.8 — Shared Search UI
Status: user-approved UX requirements; implementation pending.

## Entry and layout
Shared standalone search page. Search icon in the upper toolbar on applicable application pages, excluding the musical notation image viewer. Return to the originating page and reading position when leaving search without selecting a result. Preserve ongoing audio during search.
Search input, explicit search action, language selector (all by default), content scope selector (all by default), collapsed advanced options, and results below the controls.
Support whole word, substring, contiguous phrase (default), all words; normal precision by default, precise mode optional. Support contextual results by default and canonical results as an alternative. Page size 50.

## Results and navigation
Contextual results retain authored sequence, item and occurrence identities and ordered positions. Canonical results allow exploration of their liturgical uses. Opening a result should navigate to the correct content and verse where applicable. Returning to search restores query, filters, results and scroll position; leaving search restores the originating page. Weekly tone resolution must be application-aware, not hard-coded into the shared UI.
Highlight matching spans in original text with a subtle background, preserving original letters, diacritics and punctuation. Normalized offsets cannot be assumed to equal original offsets; design and test explicit mapping before implementation.

## Presentation
Reuse platform typography, locale, RTL behavior, user font size and portrait/landscape behavior. Shared UI must support future applications, not just Occasions and Shhimo.

## Next work
Inspect current toolbar, screen navigation, scroll state and playback ownership. Design search session state, original-text match mapping and result navigation adapters before modifying application screens. Verify device behavior and audio continuity. No application UI implementation yet.


## Technical study — application integration
Reviewed App.kt, HymnDetailsScreen.kt, AppSessionState, DefaultNavigationService, ShhimoDailyScreen, ShhimoHymnDetails, ShhimoActivity and ShhimoSessionViewModel.
Occasions uses PlatformContext and destination-based navigation; Shhimo has separate navigation and retained Android ViewModel audio/queue ownership. ShhimoHymnDetails and prayer queue preparation currently instantiate repositories separately. Search integration must explicitly share a session-owned validated repository where practical; do not assume PlatformContext registration already integrates Shhimo. Preserve weekly qinto-scoped resolution and existing playback ownership.
Proposed full-screen search layer above originating content; retain composition/state where feasible, ensure modal input/accessibility/back handling, and test rotation and audio. Existing hymn back action explicitly stops audio; opening/closing search must not invoke it. Existing hymn scroll resets on item changes. Toolbar implementations differ; add reusable search entry without redesigning existing bars.
SearchSessionController should retain query, submitted filters, paged results, scroll anchor, request status and origin; cancel superseded requests and reject stale responses. Do not persist large result lists to disk.

## Result presentation design
SearchHit remains identity-based. Add a platform-independent presentation resolver using the same validated runtime snapshot/index; resolve only requested page hits, preserving order and all matching languages. Return original matched strings with language tags, typed identity, optional contextual labels (prayer, location, qolo, melody where authored), and exact navigation identity. Do not fabricate missing labels or choose an arbitrary melody or occasion. Multiple occasion/day associations must remain distinguishable or be resolved by the app adapter. Canonical results can expose contextual uses on demand. Standalone text and unresolved qolo must remain representable. Distinguish missing references from empty results.
Compute highlight ranges on demand for displayed strings, using shared matching semantics and normalization-to-original mapping; do not allocate mapping arrays for entire corpus. Test NFC, combining marks, punctuation, whitespace, case and repeated matches. Keep original text unchanged.
Next: implement/test presentation resolver independently, then highlight mapping, session controller and UI. App-specific navigation, shared repository ownership in Shhimo, system back and device audio continuity still require implementation and verification.


## Verified presentation and session checkpoint — 2026-12-03

Implementation checkpoint: `87a5f004dce702b991cf7b607f8e476b72406cbc` on `feature/search-domain`.

- SearchResultPresenter resolves original content and contextual labels from the runtime identity index.
- SearchMatchHighlighter maps normalized matches to original UTF-16 ranges on demand. If cluster reconstruction differs from authoritative normalization, highlighting is omitted rather than emitting incorrect offsets.
- SearchDisplayText carries original strings and highlight ranges.
- SearchSessionController retains draft and submitted queries separately, paginates, retries failed requests, rejects stale results, stores scroll coordinates and clears session state on close.
- PlatformSearchService exposes raw search and presentation search separately. ApplicationPackageContentRepository supplies its existing validated RuntimeContentStore; alternate sources have a compatibility fallback.
- Presentation preparation runs within the search service's background operation and lifecycle.
- The session controller accepts the platform search service directly.

User-verified Android host results:
- Presenter/highlighter tests and full search test selection: BUILD SUCCESSFUL.
- Eight session controller tests: BUILD SUCCESSFUL in 14s.
- Real Shhimo package integration: BUILD SUCCESSFUL in 14s.
  `SEARCH_SESSION reads=19 first=50 total=100 sharedStore=true highlights=true scrollRetained=true`
- General `:shared:testAndroidHostTest`: BUILD SUCCESSFUL in 3s (2 tasks executed, 33 up-to-date).

The real-package test verifies shared store identity, unchanged package read count, raw/presentation result agreement, original text, contextual labels, highlight availability, pagination and stored scroll coordinates. These are host checks, not actual Compose scrolling or device measurements.

Next: implement shared Search Screen using the approved design, then entry points and application-specific navigation. Actual UI restoration, weekly tone resolution, canonical context expansion, exact verse navigation, audio continuity, device performance and regression checks remain pending. No application UI or playback changes at this checkpoint; no merge into the stable branch.
