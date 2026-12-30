#!/usr/bin/env bash
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
report=${OUT:-"$here/results"}
mkdir -p "$report"
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT

cp "$here"/../../build/native-bigint/{baseline,candidate}.{kexe,ref} "$work/"
OUT="$work" "$here/run.sh"
cp "$work"/{baseline.ref,candidate.ref,samples.tsv,summary.json,summary.tsv} "$report/"
