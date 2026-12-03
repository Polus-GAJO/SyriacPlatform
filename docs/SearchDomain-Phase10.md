# Phase 10 — Search Domain
Decision date: 2026-12-02
Baseline: SyriacPlatform 7504d3a; SyriacAuthorDB 2e2260f.
Status: Android implementation and host validation complete; latest device smoke test pending (see final checkpoint).

## Scope and decisions
Mobile first, offline, application-independent Kotlin Multiplatform search. Future web implementations may use different storage or engines while preserving query semantics and content identities. No Access search reuse, database migration, package schema change, external search dependency or server requirement. Start with prepared linear scanning; revisit inverted indexing only if measurements justify it. No fuzzy matching, spelling correction, stemming or automatic letter insertion/deletion/substitution.
Support whole word, literal substring, contiguous phrase and all words within one searchable unit. Support canonical and contextual results, contextual by default. Search texts, petgomos, translations, qolo and melody names and liturgical location titles; relationship filters and navigation must use authored IDs. Do not infer relationships or hard-code Shhimo weekdays in the core.

## Measured reference corpus
Local Shhimo debug source assets, audited 2026-12-02. Manifest identifies shhimo-book-1-daily-preview; manifest generation timestamp is not the audit date.
1448 texts, 101 petgomos, 110 qolos, 285 melodies, 416 liturgical items (409 qolo, 7 text), 77 sequences, 11 prayers, 24 qintos.
2431 text references and distinct occurrence IDs; 2431 expanded sequence-level text uses; mean 1.68 references per text, maximum 22. 22 distinct location titles.
Syriac texts: 238644 UTF-16 code units, 29527 tokens, 9009 distinct raw token forms, 426.81 KiB UTF-8. Experimental mark stripping and punctuation normalization: 156926 code units, 29527 tokens, 8034 distinct forms, 279.17 KiB. Petgomos: 621 tokens, 8.16 KiB raw, 5.49 KiB normalized. Total content JSON 1.353 MiB (excluding media files).
Experimental normalization reduced text UTF-8 size 34.59%, vocabulary 10.82%; not a heap measurement. Experiment did not remove join controls: 62 U+200C and 36 U+200D observed across texts and petgomos.
Translation coverage for texts: ar 9, en 3, fr 2; petgomos ar 5, en 3, fr 0. German is a supported design language, not measured in this corpus.
Use 12% growth allowance (planning assumption, not observed growth). At full five-language coverage, roughly 8680 text/petgomo language units and 169k tokens if translations have equal token counts. Rough normalized UTF-8 payload 1.56 MiB under equal byte-size assumption; excludes names, object overhead and indexes. Stress scenarios 2x, 5x, 10x; synthetic data must be labeled.

## Normalization
Preserve original strings. Apply identical language-specific normalization to queries and corpus. Support syr, ar, en, fr, de and extensibility. Ordinary Syriac search ignores vocalization and diacritic marks, including observed U+0304, U+0307, U+0308, U+0323 and Syriac vowel marks; cover Eastern traditions too. Remove join controls and tatweel from search forms only. Treat punctuation as boundaries and collapse whitespace. Preserve letters (including silent letters) and digits. Precise linguistic mode preserves diacritics and punctuation but may normalize canonical Unicode, whitespace and formatting controls. German case-insensitive, preserve umlauts and sharp s; no ss equivalence initially. Arabic and French detailed equivalence rules require explicit tests; do not silently introduce spelling equivalences. Experimental blanket mark removal is not a final multilingual rule.

## Architecture and lifecycle
SearchService contract independent of engine; prepared corpus derived from validated RuntimeContentStore, not a second package loader. Normalize once on demand in background, reuse for queries, invalidate with content lifecycle. Avoid loading media or duplicating canonical strings per occurrence. Reverse relationship lookup retains ordered sequence and verse positions, repeated uses and effective context. Canonical IDs and occurrence IDs are distinct. App-specific navigation adapters resolve search results; do not assume existing navigation supports verse focus.
Cancellation, deterministic ordering, bounded result pages, and no main-thread blocking. Empty normalized queries must not return the entire corpus by accident.

## Validation and next steps
Review Gradle and existing tests; design contracts; implement normalization and isolated core tests; implement prepared linear engine; measure actual corpus and synthetic expansion; integrate only after verification. Initial targets (not measured): warm query P95 <100 ms, preparation <1 s, additional retained memory <10 MiB for completed Shhimo, first page 50 results. Measure on representative Android and iOS devices, cold/warm separately, with playback regression checks. Reconsider engine only if necessary.
No application integration or performance claims at this checkpoint.


## Core implementation checkpoint — 2026-12-03

Verified implementation through `03292c9` on `feature/search-domain` (stable application branch unchanged).

- Prepared normal/precise corpora, multilingual lexical matching, contextual relationship expansion, pagination, and multilingual hit deduplication are implemented.
- Runtime store initialization is serialized. The real Shhimo package concurrency test reported 16 requests, 19 unique paths, 19 reads, shared identity and cached reuse.
- RuntimeContentSource exposes the existing validated snapshot. RepositorySearchService lazily creates the search delegate, propagates package failures, and supports cache release without reloading the package. Integration test: 8 concurrent queries, 50 hits, 19 reads, shared snapshot and clear/reuse verified.
- Search-owned coroutine lifetime supports caller cancellation and terminal non-blocking shutdown. PlatformSearchService is registered through bootstrap and exposed as optional PlatformContext.search for compatible repositories.
- Platform integration test: 19 reads, 50 hits, lazy startup and shutdown verified; BUILD SUCCESSFUL in 14s.
- Full search suite with real package benchmarks: BUILD SUCCESSFUL in 1m 14s. Maximum warm P95: real package 0.5945 ms; synthetic 10x 19.7281 ms. Median retained heap: real 1,802,608 bytes; synthetic 1x 5,526,288 bytes; synthetic 10x 53,616,696 bytes. Cleared residuals 56–2008 bytes. These are host core measurements, not end-to-end device measurements.
- General shared host test task: BUILD SUCCESSFUL in 3s (2 executed, 33 up-to-date). Existing compiler warnings unchanged.

Phase 10.7 core implementation and host verification complete. Next: Phase 10.8 application integration design, including shared search UI, result presentation, contextual navigation, weekly tone handling and audio continuity. No application UI changes yet. Phase 10.9 device performance and regression validation remain pending. No merge into the stable branch.


## 2026-12-03 — Phase 10 Android search checkpoint

Code/test checkpoint `50e1061` on `feature/search-domain`; original stable branch remains unchanged. User confirmed practical search UI and navigation in both Android apps, including selected Shhimo qinto preservation, canonical name grouping and contextual display. Latest weekly relationship correction verified by full Android host task (BUILD SUCCESSFUL in 1m 4s); device verification of that last correction remains pending. No iOS validation or merge claimed.

Shared offline prepared linear search uses the validated runtime store, lazy normal/precise corpora, authored reverse relationships, cancellation and lifecycle ownership. UI defaults to substring and contextual results, with 50-result pages; raw API default remains phrase. Canonical presentation groups identical trimmed names across name fields before pagination, retains underlying IDs and distinct contextual positions; independent text IDs are not merged. Search opens actual liturgical reading pages, retains search session for reopening, and preserves selected weekly qinto. Matched verse/translation highlighting is temporary (8 seconds). Arabic normal matching removes vowel marks and folds carrier hamza/madda to base letters, preserves standalone hamza, ta marbuta and alif maqsura; Arabic originals stored in Syriac field also normalize, but original language tagging remains a limitation. French/German accents retained. No fuzzy search or server dependency.

Weekly melody lookup includes authored candidates assigned to qintos 1–8; navigation validation accepts those candidates. Audit: 132 weekly items; resolved item/melody links per qinto 196,130,128,127,127,203,127,137 (1175 total), missing search links zero for all eight. Five items per qinto have no resolved melody; not repaired or inferred by search. Search covers all eight qintos, not only the selected one; a matching melody may belong to another qinto while reading retains the selected qinto.

Host performance: maximum warm P95 real 0.6782 ms; first common 23.1189 ms; synthetic 1x/2x/5x/10x maximum P95 3.4574/4.0069/8.7854/14.4469 ms. Median retained heap real 1831536 bytes; synthetic 1x 5544552, 2x 10904032, 5x 26893760, 10x 53670072 bytes. These measure core host search, not end-to-end presentation/device latency, peak or native memory. Synthetic translations are not production translations. No new indexing justified by host results.

Remaining verification: rebuild both Android apps and smoke-test latest weekly melody change on device; quantitative device performance/peak memory, iOS, and remaining inline prayer highlighting/translation and original-language tagging limitations are deferred or unverified. Do not claim full cross-platform closure. See SearchDomain-Phase10.md, SearchUI-Phase10.md and SearchPerformance-Phase10.md.
