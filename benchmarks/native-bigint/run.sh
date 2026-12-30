#!/usr/bin/env bash
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
cd "${OUT:-$here/results}"
rounds=${ROUNDS:-8}
ms=${MS:-80}
(( rounds > 0 && rounds % 2 == 0 && ms > 0 ))
for arm in baseline candidate; do
    "./$arm.kexe" 0 > "$arm.values"
done
cmp baseline.values candidate.values
[[ -s candidate.values ]]
printf 'All %s results matched.\n' "$(wc -l < baseline.values)"
printf 'round\tarm\toperation\tcount\tcpu_ns\twall_ns\tchecksum\n' > samples.tsv
for ((i=1; i<=rounds; ++i)); do
    arms=(baseline candidate)
    if (( i % 2 == 0 )); then arms=(candidate baseline); fi
    for arm in "${arms[@]}"; do
        "./$arm.kexe" "$ms" | awk -v r="$i" -v arm="$arm" 'BEGIN{OFS="\t"} {print r,arm,$0}' >> samples.tsv
    done
    echo "Completed pair $i of $rounds"
done
if [[ ${1:-} == --samples-only ]]; then exit 0; fi
jq -Rn --argjson rounds "$rounds" -f "$here/summary.jq" samples.tsv > summary.json
diff -u <(cut -f1 candidate.values | LC_ALL=C sort -u) <(jq -r '.[].operation' summary.json | LC_ALL=C sort)
jq -r '(["operation","baseline_cpu_ns","candidate_cpu_ns","cpu_speedup","cpu_wins","wall_speedup"],
    (.[]|[.operation,.baseline,.candidate,.cpuSpeedup,.wins,.wallSpeedup])) | @tsv' summary.json | tee summary.tsv
