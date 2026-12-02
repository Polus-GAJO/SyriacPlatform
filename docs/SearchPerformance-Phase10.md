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
