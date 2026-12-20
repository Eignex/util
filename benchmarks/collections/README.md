# Local collection microbenchmarks

Use this standalone JMH build to measure a specific change on the JVM. It runs on Java 17
and stays outside the library build and CI.

From the repository root, build the library and list the available benchmarks:

```sh
./gradlew :util:jvmJar -PciVersion=0.0.0-ci
jar="$PWD/util/build/libs/util-jvm-0.0.0-ci.jar"
./gradlew -p benchmarks/collections benchmark -PutilJar="$jar" --args='-l'
```

For example, measure integer map lookups and save the samples:

```sh
./gradlew -p benchmarks/collections benchmark -PutilJar="$jar" \
  --args='bench.CollectionsBench.intLookup$ -f 2 -wi 3 -w 500ms -i 5 -r 500ms -rf json -rff /tmp/lookup.json'
```

`--args` replaces the default JMH arguments. Without it, the task runs all methods in
`CollectionsBench` and accepts `-Presult=/absolute/path/results.json` for JSON output.
Use `-prof gc` to investigate allocations.

For a comparison, save each revision's JAR before switching revisions. Use the same
benchmark sources, JVM and arguments for both JARs. Run them back to back, then repeat
in reverse order with new output paths. Check the spread across forks before drawing
conclusions about small differences.

## Primitive hash tables

`LongHashBench` times a complete batch. Divide lookup times by `size` for hits and
mixed lookup times by `2 * size` for shuffled queries with equal numbers of hits and misses.
The `pairs` case packs two related literal IDs in one key, as in Klause's implication graph.
The `clauses` case models the 128-step progression of binary clause keys in its shared pool tests.
`upper32` holds the low half fixed and `upper48` varies only the top 16 bits. Run both
because a mixer can be collision-free on the first input and collapse the second into one bucket.

```sh
./gradlew -p benchmarks/collections benchmark -PutilJar="$jar" \
  --args='bench.LongHashBench.(lookup|mixedLookup)$ -p size=32,1024,8192 -f 2 -wi 3 -w 500ms -i 5 -r 500ms'
```

Check the probe counts in `LongHashSetTest` alongside throughput. In Klause, a bounded
operation charges for each slot visited. An extra probe can use up the caller's work
budget even when the wall-clock difference is small.

The Long mixer uses two rounds of multiplication and XOR folding. The first fold
moves the top 32 bits into the low half. The second multiplication spreads those
bits before the final fold. The table below counts mean slots visited per successful
lookup after inserting the benchmark keys, in order, at 50% load.

```sh
./gradlew -p benchmarks/collections writeBenchmarkClasspath -PutilJar="$jar"
cp=$(cat benchmarks/collections/build/benchmark-classpath.txt)
java -cp "$cp" bench.LongHashBench 32 clauses
java -cp "$cp" bench.LongHashBench 8192 pairs random sequential upper32 upper48
```

| Key pattern | Entries | One round (`eb60d9d`) | Two rounds |
| --- | ---: | ---: | ---: |
| Binary clauses | 32 | 10.125 | 1.375 |
| Packed pairs | 8,192 | 1.435 | 1.497 |
| Random | 8,192 | 1.500 | 1.489 |
| Sequential | 8,192 | 1.549 | 1.512 |
| Upper 32 bits | 8,192 | 1.000 | 1.377 |
| Upper 16 bits | 8,192 | 4,096.500 | 1.351 |

The extra round costs one multiply, shift and XOR per hash. It gives up perfect
placement for consecutive IDs in the upper half to avoid long probe sequences
for strided keys. These counts measure table work only. Solver time also depends
on key frequencies, cache behavior and the order in which the solver visits entries.

## Indexed max heap

[Heap study](heap-study.md) covers construction, positive updates, extraction and restoration.
Use `-PheapStudy` to include these experiments. They reuse JVM implementation details that
are absent from older library JARs.
