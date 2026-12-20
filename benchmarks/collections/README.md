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
