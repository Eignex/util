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
    # Older revisions put the API in hostMain and the implementation in nativeMain.
    git -C "$root" archive "$revision" util/src | tar -x -C "$src"
    common=("$src"/util/src/commonMain/"$ns"/*.kt)
    if [[ -d "$src/util/src/nonJvmMain/$ns" ]]; then
        platform=("$src"/util/src/nonJvmMain/"$ns"/*.kt)
    else
        common+=("$src"/util/src/hostMain/"$ns"/*.kt)
        platform=("$src"/util/src/nativeMain/"$ns"/*.kt)
    fi
    extra=()
    if grep -q '^import com\.ionspin\.' "${platform[@]}"; then
        klib=${IONSPIN_KLIB:-${ionspin[0]}}
        if [[ ! -f $klib ]]; then
            echo "Set IONSPIN_KLIB to the Linux x64 bignum 0.3.10 KLIB." >&2
            exit 1
        fi
        extra=(-library "$klib")
    fi
    "$compiler" -opt -Xmulti-platform -Xexpect-actual-classes \
        "-Xcommon-sources=$(IFS=,; echo "${common[*]}")" "${extra[@]}" \
        "${common[@]}" "${platform[@]}" "$here/Bench.kt" -o "$src/$arm"
    mv "$src/$arm.kexe" "$arm.kexe"
    echo "$revision" > "$arm.ref"
done
