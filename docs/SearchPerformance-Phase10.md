# Phase 10 — Search performance baseline

## 2026-12-02 — real Shhimo package, Android host JVM

User-reported successful execution of ShhimoSearchBenchmarkTest on Windows, using the local debug assets/shhimo package. 22 functional tests previously passed. Benchmark implementation checkpoint eee8eec.

Package: 1448 texts, 101 petgomos, 416 liturgical items, 77 prayer sequences. Current translations are incomplete.

Each case: first call, 10 warm-up calls, 50 measured calls. Times in milliseconds.

| Case | First | P50 | P95 | Max | Page hits | Next offset |
|---|---:|---:|---:|---:|---:|---:|
| common | 81.468 | 0.7861 | 1.5535 | 1.9295 | 50 | 50 |
| rare | 0.9071 | 0.3922 | 0.4539 | 0.5428 | 8 | none |
| absent | 0.8055 | 0.3611 | 0.3948 | 0.3968 | 0 | none |
| substring | 0.8509 | 0.4601 | 0.7703 | 1.0339 | 50 | 50 |
| canonical | 0.4722 | 0.4469 | 0.4846 | 0.838 | 50 | 50 |
| precise | 27.4028 | 0.3668 | 0.4899 | 0.6369 | 1 | none |

BUILD SUCCESSFUL in 9s (Gradle overall, not search latency).

First common call includes normal corpus and relationship preparation, search and dispatch; package loading is excluded. First precise call includes precise corpus preparation in an already warm JVM. Other first calls reuse prepared data. P95 is the 48th sorted sample of 50. Results support retaining prepared linear search provisionally. No device latency, memory, complete multilingual corpus, audio concurrency, or scalability claims can yet be made. Next: completed multilingual workload and 2x/5x/10x scaling, with synthetic data clearly distinguished from real translations; separate preparation timings and device memory profiling. No stable application changes.


## Synthetic multilingual scaling — 2026-12-02

User-reported BUILD SUCCESSFUL in 10s, benchmark checkpoint 0933a4f. Real package loaded and validated before creating search-only snapshots. Missing translations generated from small language-specific vocabularies; original Syriac and existing translations retained. Texts, petgomos, items, sequences and occurrence identities scaled; qolo and melody catalogs shared. No independent 12% growth allowance. 50 samples per case after 10 warm-ups, 1200 measured searches total.

| Factor | Text/petgomo documents including translations | Items | Sequences | First normal ms | First precise ms |
|---:|---:|---:|---:|---:|---:|
| 1 | 7745 | 416 | 77 | 166.1326 | 109.0743 |
| 2 | 15490 | 832 | 154 | 95.8142 | 49.9303 |
| 5 | 38725 | 2080 | 385 | 211.0605 | 111.4118 |
| 10 | 77450 | 4160 | 770 | 418.9178 | 211.3222 |

P95 milliseconds:

| Case | 1x | 2x | 5x | 10x |
|---|---:|---:|---:|---:|
| all languages | 1.7606 | 2.1433 | 5.1584 | 11.7507 |
| Arabic | 2.1876 | 1.6765 | 4.0038 | 6.1428 |
| French | 1.433 | 1.199 | 3.8968 | 7.5093 |
| German | 0.9796 | 1.8697 | 3.9425 | 7.4364 |
| absent | 3.6036 | 2.954 | 4.8339 | 7.671 |
| precise | 1.9043 | 2.3735 | 5.5033 | 16.1681 |

Highest measured warm sample 19.6786 ms (10x precise). All host latency targets met. Sequential factors in one JVM are affected by JIT and GC; not independent cold starts. Synthetic vocabulary and repeated Syriac strings limit representativeness. Keep prepared linear search; no lexical index justified by host timings. Memory, device performance, audio concurrency and integration remain unverified.


## Retained heap — corrected host benchmark

User-reported BUILD SUCCESSFUL in 52s at checkpoint 2c5375d. Initial benchmark had unstable baselines and large negative deltas; superseded by corrected synchronous sampling outside suspended benchmark continuations. Three trials per scenario; each stage uses median of five process-wide heap readings after GC requests. Median deltas across three trials, bytes:

| Scenario | Normal | Relationships | Precise | Total | Cleared residual |
|---|---:|---:|---:|---:|---:|
| Real | 622032 | 382856 | 797728 | 1802592 | 128 |
| Synthetic 1x | 2502832 | 382944 | 2638464 | 5524216 | 144 |
| Synthetic 2x | 4863968 | 754184 | 5205912 | 10824040 | 168 |
| Synthetic 5x | 12077064 | 1847000 | 12919808 | 26843872 | 144 |
| Synthetic 10x | 24119744 | 3679248 | 25817176 | 53613976 | 200 |

Independent medians need not sum exactly. Synthetic 1x total approximately 5.27 MiB, normal plus relationships approximately 2.75 MiB. All 15 cleared residuals between 56 and 2576 bytes. Supports cache release in tested host conditions, not proof of absence of leaks. At 12% growth, linear extrapolation of 1x total approximately 5.90 MiB, not measured. 10 MiB target provisionally met for completed Shhimo workload on host; 10x total approximately 51.13 MiB. Process-wide retained JVM heap estimate, not peak allocation, native memory, Android PSS or device measurement. Synthetic vocabulary and shared catalogs remain limitations.

Host study supports retaining prepared linear search and lazy per-precision preparation. Before integration review multilingual result deduplication and lifecycle ownership. Device profiling, peak memory, cancellation, playback concurrency and regression remain open. No production code changed by benchmarks.


## 2026-12-03 — Phase 10 Android search checkpoint

Code/test checkpoint `50e1061` on `feature/search-domain`; original stable branch remains unchanged. User confirmed practical search UI and navigation in both Android apps, including selected Shhimo qinto preservation, canonical name grouping and contextual display. Latest weekly relationship correction verified by full Android host task (BUILD SUCCESSFUL in 1m 4s); device verification of that last correction remains pending. No iOS validation or merge claimed.

Shared offline prepared linear search uses the validated runtime store, lazy normal/precise corpora, authored reverse relationships, cancellation and lifecycle ownership. UI defaults to substring and contextual results, with 50-result pages; raw API default remains phrase. Canonical presentation groups identical trimmed names across name fields before pagination, retains underlying IDs and distinct contextual positions; independent text IDs are not merged. Search opens actual liturgical reading pages, retains search session for reopening, and preserves selected weekly qinto. Matched verse/translation highlighting is temporary (8 seconds). Arabic normal matching removes vowel marks and folds carrier hamza/madda to base letters, preserves standalone hamza, ta marbuta and alif maqsura; Arabic originals stored in Syriac field also normalize, but original language tagging remains a limitation. French/German accents retained. No fuzzy search or server dependency.

Weekly melody lookup includes authored candidates assigned to qintos 1–8; navigation validation accepts those candidates. Audit: 132 weekly items; resolved item/melody links per qinto 196,130,128,127,127,203,127,137 (1175 total), missing search links zero for all eight. Five items per qinto have no resolved melody; not repaired or inferred by search. Search covers all eight qintos, not only the selected one; a matching melody may belong to another qinto while reading retains the selected qinto.

Host performance: maximum warm P95 real 0.6782 ms; first common 23.1189 ms; synthetic 1x/2x/5x/10x maximum P95 3.4574/4.0069/8.7854/14.4469 ms. Median retained heap real 1831536 bytes; synthetic 1x 5544552, 2x 10904032, 5x 26893760, 10x 53670072 bytes. These measure core host search, not end-to-end presentation/device latency, peak or native memory. Synthetic translations are not production translations. No new indexing justified by host results.

Remaining verification: rebuild both Android apps and smoke-test latest weekly melody change on device; quantitative device performance/peak memory, iOS, and remaining inline prayer highlighting/translation and original-language tagging limitations are deferred or unverified. Do not claim full cross-platform closure. See SearchDomain-Phase10.md, SearchUI-Phase10.md and SearchPerformance-Phase10.md.
