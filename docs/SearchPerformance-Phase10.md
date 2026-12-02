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
