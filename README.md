<p align="center">
  <a href="https://eignex.com/">
    <picture>
      <source media="(prefers-color-scheme: dark)" srcset="https://raw.githubusercontent.com/Eignex/.github/refs/heads/main/profile/banner-white.svg">
      <source media="(prefers-color-scheme: light)" srcset="https://raw.githubusercontent.com/Eignex/.github/refs/heads/main/profile/banner.svg">
      <img alt="Eignex" src="https://raw.githubusercontent.com/Eignex/.github/refs/heads/main/profile/banner.svg" style="max-width: 100%; width: 22em;">
    </picture>
  </a>
</p>

# Util

[![Build](https://github.com/Eignex/util/actions/workflows/build.yml/badge.svg)](https://github.com/Eignex/util/actions/workflows/build.yml)

Shared Kotlin Multiplatform primitives for Eignex libraries and applications.

- Primitive collections: lists, deques, sets, maps, and fixed-size or growable packed bitsets.
- Linear-algebra containers: dense and sparse vectors (`DenseVector`, `SparseVector`) and dense column-major and CSC sparse matrices (`DenseMatrix`, `SparseMatrix`).
- Array algorithms: stable argsort, primitive binary search and allocation-free argmax.
- Concurrency primitives: synchronous locks, atomic cells and additive counters.
- Numeric primitives: checked and saturating Long arithmetic, a signed 128-bit accumulator, arbitrary-precision integers and exact rational numbers.
- Hashing: a deterministic SplitMix64 variant and stable 64-bit byte/string hashes.
- Random sampling: normal, Gamma, Beta and Poisson draws, counter-based streams and scrambled Sobol points.
- File and stream input: chunked character and byte sources, buffered character reading, streamed standard input and compressed streams.
- Host concurrency: ordered parallel execution on JVM threads and Native workers.
- Process support: properties/environment, standard output flushing, error output and process exit.
- Runtime identity and diagnostics: reference identity hashing, JVM heap samples and cumulative JIT compilation time.

Use the [local JMH microbenchmarks](benchmarks/collections/README.md) to measure changes to primitive collections.

Snapshot releases use a fresh `-ci.<run>.<attempt>-SNAPSHOT` version for each publication attempt.
The release job verifies that every target has the same immutable timestamped pin and records it in
the job summary. Consumers should use that one pin for the root module and every platform constraint.

## API notes

- `BigInt` and `BigFraction` are available in `commonMain`. `BigInt` uses `java.math.BigInteger` on JVM and util's signed-magnitude implementation on Native, JS and Wasm. Use the factories and arithmetic extensions in `com.eignex.util.numbers`. Recompile Native consumers when upgrading from the former type alias.
- Runtime helpers, process support and parallel execution require JVM or Native. File input requires JVM or POSIX Native.
- Collections are mutable and not thread-safe. Read-only views are not snapshots; swap removals reorder elements; map presence requires `containsKey`.
- `IntHashSet` and `MutableIntDoubleMap` expose `clearToInitialCapacity()` for scratch tables that need to release enlarged storage between operations.
- Storage access lives in `collections.storage`; budgeted/yielding operations live in `collections.cooperative`. Borrowed arrays remain container-owned; capacity accounting is not heap measurement.
- `CounterRandom` mixes each draw index before adding the seed. Seeded draws differ from releases that used `seed + index` directly. Child seed derivation is unchanged.
- Counters provide `add`/`load`; cells provide replacement and exact updates. Separate operations are not atomic.
- Callers close `CharSource` and `ByteSource` resources. Hashes and random generators are noncryptographic; `hash64` output is stable.
- Reference identity lives in `runtime`; heap and compiler diagnostics live in `runtime.diagnostics`. Detailed contracts live in KDoc.
