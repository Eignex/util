# Kotlin/Native BigInt comparison

Run from the util repository on Linux x86-64 with Bash, jq, Git and the Kotlin/Native 2.5.0 compiler.
The default baseline is the last util revision with ionspin and the signed high-word comparison
optimization, `919ddba`. The candidate defaults to the current commit. Both binaries use the
same benchmark source, deterministic inputs and `-opt`.

For an eignex-lab profile use build task `nativeBigIntAgainst_<baseline commit>` with the full
40-character commit ID and script `benchmarks/native-bigint/compare.sh` on Linux x86-64.
Preparation builds the baseline and HEAD together. The script runs both binaries and keeps
the revision IDs and raw samples in `OUT` (default `benchmarks/native-bigint/results`).
Execution workers need no jq. Check the retained pairs and generate the summary locally with
`jq -Rn --argjson rounds 8 -f benchmarks/native-bigint/summary.jq samples.tsv > summary.json`.

```sh
benchmarks/native-bigint/build.sh
benchmarks/native-bigint/run.sh
```

Set `KONANC` to an absolute compiler path if the compiler lives outside the default Konan directory.
Revisions that import ionspin need the Linux x64 KLIB from `com.ionspin.kotlin:bignum-linuxx64:0.3.10`. Supply its
absolute path in `IONSPIN_KLIB` if it is missing from the Gradle cache. Use `BASE`, `CANDIDATE`
and `OUT` to select other committed revisions or an output directory. Set `OUT` for both scripts.
The build takes numeric sources from Git, so uncommitted library edits are excluded.
To compare against the first merged util Native backend, run `BASE=9bac0b7 benchmarks/native-bigint/build.sh`
before the runner. Both builds use util's own integer implementation for that comparison.

The runner compares each output before measuring. It alternates process order across eight pairs
by default. Each operation runs over 128 inputs, warms up for one third of the measurement duration
and then loops for at least 80 ms of process CPU. Override these with an even `ROUNDS` and positive
`MS`. CPU time includes the runtime's GC threads. Input generation, result checks and output formatting
are outside the timer except when formatting is the operation being measured. The shared object
buffer includes boxing costs for comparisons and floating-point bit patterns.

- `samples.tsv` contains raw operation counts, elapsed process CPU and wall nanoseconds, and checksums.
- `summary.tsv` gives median CPU ns/op for each arm, median paired speedups and CPU wins.
  Each speedup divides baseline time per operation by candidate time per operation. Above one favors
  the candidate. A ratio of medians can differ from the median of ratios.
- Widths refer to the generated odd magnitudes before normalization. Division uses a product plus two
  as dividend. The `divrem` rows measure `floorDiv`, which requests a remainder for opposite signs.
- Mixed GCD and `rem-64` use a wide dividend and an unsigned 64-bit divisor. The multiple and equal
  GCD rows use a factor of 45 and the same operand twice, respectively.
- The compact addition, 48-bit comparison and 48-bit conversion are controls that can avoid BigInt.
  Adding or multiplying two 48-bit fractions can promote to arbitrary precision.

These synthetic operations do not model a solver's workload mix. Measure end-to-end effects with
separate paired solver jobs using the same node budget and input in each arm.
