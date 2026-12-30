#!/usr/bin/env bash
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
report=${OUT:-"$here/results"}
mkdir -p "$report"
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT

BASE=${1:?Supply the baseline revision} CANDIDATE=HEAD OUT="$work" "$here/build.sh"
OUT="$work" "$here/run.sh"
cp "$work"/{baseline.ref,candidate.ref,samples.tsv,summary.json,summary.tsv} "$report/"
