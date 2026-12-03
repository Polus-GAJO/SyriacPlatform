# Phase 10.8 — Shared Search UI
Status: Android UI implemented and user-tested; see final checkpoint for revised behavior and limitations.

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


## 2026-12-03 — Phase 10 Android search checkpoint

Code/test checkpoint `50e1061` on `feature/search-domain`; original stable branch remains unchanged. User confirmed practical search UI and navigation in both Android apps, including selected Shhimo qinto preservation, canonical name grouping and contextual display. Latest weekly relationship correction verified by full Android host task (BUILD SUCCESSFUL in 1m 4s); device verification of that last correction remains pending. No iOS validation or merge claimed.

Shared offline prepared linear search uses the validated runtime store, lazy normal/precise corpora, authored reverse relationships, cancellation and lifecycle ownership. UI defaults to substring and contextual results, with 50-result pages; raw API default remains phrase. Canonical presentation groups identical trimmed names across name fields before pagination, retains underlying IDs and distinct contextual positions; independent text IDs are not merged. Search opens actual liturgical reading pages, retains search session for reopening, and preserves selected weekly qinto. Matched verse/translation highlighting is temporary (8 seconds). Arabic normal matching removes vowel marks and folds carrier hamza/madda to base letters, preserves standalone hamza, ta marbuta and alif maqsura; Arabic originals stored in Syriac field also normalize, but original language tagging remains a limitation. French/German accents retained. No fuzzy search or server dependency.

Weekly melody lookup includes authored candidates assigned to qintos 1–8; navigation validation accepts those candidates. Audit: 132 weekly items; resolved item/melody links per qinto 196,130,128,127,127,203,127,137 (1175 total), missing search links zero for all eight. Five items per qinto have no resolved melody; not repaired or inferred by search. Search covers all eight qintos, not only the selected one; a matching melody may belong to another qinto while reading retains the selected qinto.

Host performance: maximum warm P95 real 0.6782 ms; first common 23.1189 ms; synthetic 1x/2x/5x/10x maximum P95 3.4574/4.0069/8.7854/14.4469 ms. Median retained heap real 1831536 bytes; synthetic 1x 5544552, 2x 10904032, 5x 26893760, 10x 53670072 bytes. These measure core host search, not end-to-end presentation/device latency, peak or native memory. Synthetic translations are not production translations. No new indexing justified by host results.

Remaining verification: rebuild both Android apps and smoke-test latest weekly melody change on device; quantitative device performance/peak memory, iOS, and remaining inline prayer highlighting/translation and original-language tagging limitations are deferred or unverified. Do not claim full cross-platform closure. See SearchDomain-Phase10.md, SearchUI-Phase10.md and SearchPerformance-Phase10.md.
