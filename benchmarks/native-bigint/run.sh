#!/usr/bin/env bash
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
cd "${OUT:-$here/results}"
rounds=${ROUNDS:-8}
ms=${MS:-80}
(( rounds > 0 && rounds % 2 == 0 && ms > 0 ))
for arm in ionspin native; do
    "./$arm.kexe" 0 > "$arm.values"
done
cmp ionspin.values native.values
[[ -s native.values ]]
printf 'All %s results matched.\n' "$(wc -l < ionspin.values)"
printf 'round\tarm\toperation\tcount\tcpu_ns\twall_ns\tchecksum\n' > samples.tsv
for ((i=1; i<=rounds; ++i)); do
    arms=(ionspin native)
    if (( i % 2 == 0 )); then arms=(native ionspin); fi
    for arm in "${arms[@]}"; do
        "./$arm.kexe" "$ms" | awk -v r="$i" -v arm="$arm" 'BEGIN{OFS="\t"} {print r,arm,$0}' >> samples.tsv
    done
    echo "Completed pair $i of $rounds"
done
jq -Rn --argjson rounds "$rounds" -f "$here/summary.jq" samples.tsv > summary.json
diff -u <(cut -f1 native.values | LC_ALL=C sort -u) <(jq -r '.[].operation' summary.json | LC_ALL=C sort)
jq -r '(["operation","ionspin_cpu_ns","native_cpu_ns","cpu_speedup","cpu_wins","wall_speedup"],
    (.[]|[.operation,.ionspin,.native,.cpuSpeedup,.wins,.wallSpeedup])) | @tsv' summary.json | tee summary.tsv
