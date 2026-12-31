# IndexedMaxHeap study

**Keep the binary tie order.** Use `IndexedMaxHeap.fullWithUniformKey(n, key)`
for a dense heap that starts full with a common priority. It gives the same layout
as inserting IDs in ascending order, including CHB's zero and activity-based
search's one. For VSIDS, `fullWithZeroKeys` selects dense arrays through 65,536 IDs
and lazy pages above that. Dom/Wdeg needs separate treatment for varying weights.

## Zero-key storage cutoff

The cutoff limits eager array payload to 1 MiB per heap (two Ints and a Double
per ID). It covers the 42,000-ID workload in [#78](https://github.com/Eignex/util/issues/78).
Choosing once at construction avoids tracking edits and copying pages during a solve.
`HeapAllocation` measured 1,048,760 bytes at construction for 65,536 IDs and
3,280 bytes for 65,537 IDs, including the benchmark wrapper.

The table compares the same zero-key factory on `564b91e` and with the cutoff.
Each pair is **paged baseline / dense candidate**. A short run includes construction
and 64 events. The last two columns measure continued use of an existing heap.

| IDs | Short run, µs | Short run, KiB allocated | VSIDS, ns/event | Skip and restore, ns/event |
| ---: | ---: | ---: | ---: | ---: |
| 42,000 | 110 / 83 | 430 / 656 | 1,661 / 518 | 1,426 / 294 |
| 65,536 | 115 / 147 | 530 / 1,024 | 1,880 / 539 | 1,329 / 323 |

Both ongoing traces were faster in both forks. At 65,536 IDs, dense construction
and 64 events cost more time and nearly doubled allocation. The cutoff favors
repeated operations. These synthetic traces cannot predict end-to-end solver time.

Results are medians of ten measured iterations per case on Temurin 17.0.20.1,
JMH 1.37, CPUs 4–5. Use the classpath setup below with each library JAR in
baseline, candidate, candidate, baseline order. The historical `paged=true`
parameter selects `fullWithZeroKeys` for `stock`. Only the Java prototypes force
paging at every size.

```sh
taskset -c 4,5 java -cp "$cp" org.openjdk.jmh.Main 'bench.IndexedMaxHeapBench.(shortSolve|vsids|skipRestore)$' \
  -jvmArgs "-Xms384m -Xmx384m -XX:ActiveProcessorCount=2" -foe true -f 1 -wi 4 -w 300ms -i 5 -r 300ms \
  -p size=42000,65536 -p paged=true -p variant=stock -prof gc
```

## Kotlin factory measurements

The follow-up run compared `fullWithUniformKey` against constructing a dense
heap and inserting each ID. Times are median µs per heap across eight measured
iterations in two JVM forks. Both methods allocate approximately 16 bytes per ID.

| IDs | Insert zero | Factory zero | Insert one | Factory one |
| ---: | ---: | ---: | ---: | ---: |
| 1,024 | 8.72 | 3.47 | 5.99 | 1.97 |
| 65,536 | 493 | 209 | 380 | 171 |
| 1,048,576 | 7,541 | 3,286 | 4,818 | 3,548 |

The factory had lower median initialization time in all six comparisons.
Host load varied between runs. Compare each factory case with its matching
insertion case in this table. The earlier prototype measurements below used
a separate run. Neither run measures end-to-end solver time.

## What compatibility requires

Klause at `f8eacfb2ed` lets heap layout decide ties. An equal key never passes its parent,
sift-down picks the first maximum child, and extraction moves the last ID to the root.
The policy is history-dependent. Sorting by ID would change it.

* Start with four zero keys, then add one to ID 3. Binary extracts **3, 1, 2, 0**.
  Both wider heaps extract **3, 0, 2, 1**, even with the same strict comparisons.
* Insert weights **0, 0, 1, 1** in ID order. Binary insertion picks ID 2 first.
  Binary bottom-up heapify picks ID 3. Dom/Wdeg starts with occurrence counts, so it
  cannot use this construction as a transparent replacement.
* On the two seeded traces, both wider heaps first differed at the ninth extraction.
  Both binary update specializations matched stock for all 23,276 extractions per trace,
  including the final drain. Dense and paged matched within each variant.

`HeapOrderCheck` checks each pop against a separate live-score array, checks cached bumps
even for absent IDs and compares the full ID sequences. It uses 521 IDs, a partial last
page and five batches to include a VSIDS rescale. Re-run it for any candidate.

## Local results

Exploratory run on util `c76222d`, Temurin 17.0.20.1, JMH 1.37, one benchmark thread
on an i9-12900H (affinity CPUs 4–5). Times are medians of all measured iterations
across two forks. Allocation is JMH's mean normalized allocation, rounded. The host
was busy. For example, the two fork medians for dense VSIDS at 65,536 IDs were 1.46
and 3.24 µs/event. These results help prioritize experiments. They do not predict solver
speedups or establish a fixed capacity cutoff.

### Production storage

Each pair is **dense / paged**. The short runs include initialization and
64 events. The last two columns measure continued use of the constructed heap.

| IDs | Short run, ms | Short run, KiB allocated | VSIDS, µs/event | Skip and restore, µs/event |
| ---: | ---: | ---: | ---: | ---: |
| 1,024 | 0.54 / 0.68 | 16.2 / 16.4 | 1.22 / 3.37 | 0.90 / 3.80 |
| 65,536 | 3.58 / 1.60 | 1,024 / 530 | 1.77 / 8.45 | 1.10 / 3.85 |
| 1,048,576 | 13.07 / 4.13 | 16,385 / 1,417 | 2.99 / 15.47 | 3.99 / 7.47 |

Paging saved about 91% of allocation for the largest short run. The same trace
touched enough pages at 1,024 IDs to erase the saving. Dense storage had lower
median time in both ongoing workloads at every size. A representative distribution
of solve lengths and touched pages matters more than variable count alone.

### Candidates at 65,536 IDs

Each pair is again **dense / paged**. Times for the mixed workloads include extraction,
restoration and key updates. Only the last column isolates the update workload.

| Implementation | VSIDS, µs/event | Skip and restore, µs/event | Bumps, ns/update |
| --- | ---: | ---: | ---: |
| Production | 1.77 / 8.45 | 1.10 / 3.85 | 85.9 / 280.5 |
| Binary prototype | 1.45 / 9.57 | 1.12 / 4.53 | 69.1 / 198.8 |
| 4-ary | 1.41 / 4.87 | 0.81 / 3.75 | — |
| 8-ary | 1.68 / 5.07 | 0.85 / 3.38 | — |
| Binary `increaseKey` | 1.71 / 10.73 | 0.94 / 4.94 | 64.5 / 202.2 |
| Binary `addToKey` | 1.65 / 8.87 | 0.86 / 4.71 | 69.7 / 174.0 |

The wider heaps looked promising for repeated removals, but changed solver-visible
ties. In isolation, dense `increaseKey` took 64.5 versus 69.1 ns for the binary
prototype. The paged `addToKey` medians varied from 162 to 212 ns across forks.
Neither specialization consistently improved the mixed workloads. A public API
change needs confirmation in Kotlin with representative solver traces.

### Prototype initialization

Median time per heap in µs. Equal keys are zero. The weighted input has many ties.

| IDs | Insert | Dense bulk | Paged factory | Weighted insert | Weighted heapify |
| ---: | ---: | ---: | ---: | ---: | ---: |
| 1,024 | 15.2 | 5.59 | 0.051 | 15.4 | 22.4 |
| 65,536 | 644 | 268 | 0.53 | 3,329 | 3,243 |
| 1,048,576 | 12,731 | 4,259 | 7.01 | 57,380 | 46,565 |

At the largest size, both forks favored uniform dense bulk construction by a wide
margin. At 65,536 IDs the bulk fork medians were 1,612 and 223 µs, so the aggregate
alone is misleading. The paged factory only allocates directories at construction.
The cost of filling pages appears in the short-run measurements.

### How long the allocation saving lasted

`HeapAllocation` counts bytes allocated on the replay thread from construction through
the requested number of events. Each cell is the median of three fresh replays in KiB,
including the benchmark wrapper. Peak memory can differ.

| IDs | Dense at all lengths | Paged at start | 64 events | 1,024 events | 4,096 events | 16,384 events |
| ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| 1,024 | 16.2 | 0.23 | 16.4 | 16.4 | 16.4 | 16.4 |
| 65,536 | 1,024 | 3.18 | 530 | 1,039 | 1,039 | 1,039 |
| 1,048,576 | 16,384 | 48.2 | 1,417 | 8,516 | 15,024 | 16,624 |

## Workloads

`stock` delegates to util. The Java prototypes use the same Kotlin `HeapIndices` and
`HeapKeys` storage classes through their JVM package. Compare candidates with `binary`,
the two-child version of the same Java sift loop. `four` and `eight` only change the
branching factor. `increase` validates an absolute nondecreasing value and `add` reads
the key once and adds a nonnegative delta. Both preserve cached keys while absent.
CHB can decrease a key and still needs the general update.

All traces are synthetic, generated outside timing with seed 42. Each batch contains
1,024 events, with 1–8 pops per event. Six of eight reason IDs come from the first
256 IDs and two from the full range, sampled with replacement. The update stream
cycles after 32 batches. These choices model locality and varying skip lengths.
They do not estimate the frequency of these operations in a real solve.

| Benchmark | Timed work | Unit |
| --- | --- | --- |
| `initialize` | Uniform inserts, dense bulk initialization, paged zero factory, or insertion vs heapify for precomputed weights in 0–15 | Whole heap |
| `shortSolve` | Fresh heap and first 64 VSIDS-style events, including page allocation | Whole run |
| `vsids` | Pop, bump reasons and the absent last decision, restore in reverse order, grow increment by 1/0.95 and rescale above 1e100 | Event |
| `skipRestore` | Pop, restore in pop order as in the domain selectors, then apply unit bumps | Event |
| `bumps` | Positive updates and VSIDS decay without pops | Update |

The ongoing workloads reuse the heap across invocations. Dense stock uses individual
inserts and dense prototypes use bulk construction, so compare `shortSolve` storage
costs within one variant. The replay omits solver computation, multi-conflict trails,
and domain checks. Changing arity also changes which IDs get bumped as decisions.

## Reproduce

From the repository root with Java 17 and Bash or Zsh, build the library and opt in
to the study. For matching CPU affinity on Linux, prefix the JMH command with
`taskset -c 4,5` on a host with the same topology.

```sh
./gradlew :util:jvmJar -PciVersion=0.0.0-ci
jar="$PWD/util/build/libs/util-jvm-0.0.0-ci.jar"
./gradlew -p benchmarks/collections writeBenchmarkClasspath -PutilJar="$jar" -PheapStudy
cp=$(cat benchmarks/collections/build/benchmark-classpath.txt)
java -cp "$cp" bench.HeapOrderCheck
java -Xms512m -Xmx512m -XX:ActiveProcessorCount=2 -cp "$cp" bench.HeapAllocation
heap_bench() {
    java -cp "$cp" org.openjdk.jmh.Main "bench.IndexedMaxHeapBench.$1$" \
        -jvmArgs "-Xms512m -Xmx512m -XX:ActiveProcessorCount=2" -f 2 -foe true \
        -rf json -rff "/tmp/$2.json" "${@:3}"
}
heap_bench '(vsids|skipRestore)' variants -p size=65536 -wi 3 -w 250ms -i 4 -r 250ms
heap_bench '(vsids|skipRestore)' sizes -p variant=stock -p size=1024,1048576 -wi 3 -w 250ms -i 4 -r 250ms
heap_bench shortSolve short -p variant=stock -prof gc -wi 3 -w 200ms -i 3 -r 200ms
heap_bench initialize build -p init=insert,bulk,paged,weightedInsert,heapify -prof gc -wi 3 -w 200ms -i 3 -r 200ms
heap_bench initialize uniform -p init=insert,denseZero,insertOne,denseOne -prof gc -wi 3 -w 250ms -i 4 -r 250ms
heap_bench bumps bumps -p variant=stock,binary,increase,add -p size=65536 -wi 4 -w 300ms -i 4 -r 300ms
```
