#!/usr/bin/env bash
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
root=$(git -C "$here" rev-parse --show-toplevel)
out=${OUT:-"$here/results"}
compiler=${KONANC:-"$HOME/.konan/kotlin-native-prebuilt-linux-x86_64-2.5.0/bin/kotlinc-native"}
cache=${GRADLE_USER_HOME:-"$HOME/.gradle"}/caches/modules-2/files-2.1
ionspin=("$cache"/com.ionspin.kotlin/bignum-linuxx64/0.3.10/*/bignum.klib)
mkdir -p "$out"
cd "$out"
if (( $# == 0 )); then set -- baseline candidate; fi
for arm in "$@"; do
    case "$arm" in
        baseline|ionspin) arm=baseline; ref=${BASE:-919ddba894e556631f9515eb49880185cfd31a76} ;;
        candidate|native) arm=candidate; ref=${CANDIDATE:-HEAD} ;;
        *) echo "Use baseline or candidate" >&2; exit 1 ;;
    esac
    src=$(mktemp -d "$PWD/$arm.XXXXXXXX")
    revision=$(git -C "$root" rev-parse --verify "$ref^{commit}")
    ns=kotlin/com/eignex/util/numbers
    git -C "$root" archive "$revision" util/src/{hostMain,nativeMain,commonMain}/"$ns" | tar -x -C "$src"
    extra=()
    if grep -q '^import com\.ionspin\.' "$src"/util/src/nativeMain/"$ns"/*.kt; then
        klib=${IONSPIN_KLIB:-${ionspin[0]}}
        if [[ ! -f $klib ]]; then
            echo "Set IONSPIN_KLIB to the Linux x64 bignum 0.3.10 KLIB." >&2
            exit 1
        fi
        extra=(-library "$klib")
    fi
    common=("$src"/util/src/commonMain/"$ns"/*.kt "$src"/util/src/hostMain/"$ns"/*.kt)
    "$compiler" -opt -Xmulti-platform -Xexpect-actual-classes \
        "-Xcommon-sources=$(IFS=,; echo "${common[*]}")" "${extra[@]}" \
        "${common[@]}" "$src"/util/src/nativeMain/"$ns"/*.kt "$here/Bench.kt" -o "$src/$arm"
    mv "$src/$arm.kexe" "$arm.kexe"
    echo "$revision" > "$arm.ref"
done
