#!/usr/bin/env bash
# Compile a Tier-4 synthetic fixture (Java source -> .class -> .dex)
# and regenerate its androguard golden in one shot.
#
# Layout:
#   scripts/fixtures/sources/<Name>.java      <- the fixture source
#   src/test/resources/data/APK/<Name>.dex    <- compiled fixture (committed)
#   src/test/resources/decompile-golden/<Name>/<Name>.java
#                                             <- androguard's per-class output
#
# Once .dex + golden are committed, DecompileGoldenParityTest auto-
# discovers the new case via filename pairing – no Java wiring needed.
#
# Usage:
#   ./scripts/fixtures/build_fixtures.sh                 # build all
#   ./scripts/fixtures/build_fixtures.sh TryFinally      # one fixture
#   ./scripts/fixtures/build_fixtures.sh TryFinally Synchronized
#
# Prerequisites on PATH (or pointed at via env vars):
#   javac        – any JDK 11+ works.  We compile -source 1.8 -target 1.8
#                  to keep the produced classfile within d8's accepted
#                  bytecode level regardless of the local JDK version.
#   d8           – Android Build Tools (>=29).  Set ANDROID_BUILD_TOOLS
#                  to the directory containing `d8` if it isn't on PATH:
#                    export ANDROID_BUILD_TOOLS=$ANDROID_HOME/build-tools/34.0.0
#   androguard   – `pip install androguard` so generate_decompile_goldens.py
#                  can shell out and produce the per-class .java goldens.

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT="$(cd "$SCRIPT_DIR/../.." && pwd)"
SOURCE_DIR="$SCRIPT_DIR/sources"
APK_DIR="$ROOT/src/test/resources/data/APK"
GOLDEN_DIR="$ROOT/src/test/resources/decompile-golden"
GOLDEN_GEN="$ROOT/scripts/parity/generate_decompile_goldens.py"

# ---- Tool resolution ------------------------------------------------------

if ! command -v javac >/dev/null 2>&1; then
    echo "error: javac not on PATH (need any JDK 11+)" >&2
    exit 1
fi

D8="${D8:-}"
if [[ -z "$D8" ]]; then
    if command -v d8 >/dev/null 2>&1; then
        D8="$(command -v d8)"
    elif [[ -n "${ANDROID_BUILD_TOOLS:-}" && -x "$ANDROID_BUILD_TOOLS/d8" ]]; then
        D8="$ANDROID_BUILD_TOOLS/d8"
    else
        cat >&2 <<'EOF'
error: d8 not found.  Install Android Build Tools and either put d8 on PATH
or point at it explicitly, e.g.:

    export ANDROID_BUILD_TOOLS="$ANDROID_HOME/build-tools/34.0.0"
    # or
    D8=/path/to/d8 ./scripts/fixtures/build_fixtures.sh

(macOS sdkmanager: `sdkmanager "build-tools;34.0.0"`.)
EOF
        exit 1
    fi
fi

if ! command -v androguard >/dev/null 2>&1; then
    echo "error: androguard CLI not on PATH (run 'pip install androguard')" >&2
    exit 1
fi

# ---- Argument parsing -----------------------------------------------------

declare -a TARGETS
if [[ $# -eq 0 ]]; then
    # Default: every .java under sources/.
    while IFS= read -r f; do
        TARGETS+=("$(basename "$f" .java)")
    done < <(find "$SOURCE_DIR" -maxdepth 1 -name '*.java' | sort)
else
    TARGETS=("$@")
fi

if [[ "${#TARGETS[@]}" -eq 0 ]]; then
    echo "no .java fixtures found under $SOURCE_DIR" >&2
    exit 1
fi

# ---- Per-fixture build ----------------------------------------------------

TMP_ROOT="$(mktemp -d -t jandroguard-fixtures.XXXXXX)"
trap 'rm -rf "$TMP_ROOT"' EXIT

for name in "${TARGETS[@]}"; do
    src="$SOURCE_DIR/$name.java"
    if [[ ! -f "$src" ]]; then
        echo "error: $src does not exist" >&2
        exit 1
    fi

    echo "[build] $name"
    classes_dir="$TMP_ROOT/$name/classes"
    dex_dir="$TMP_ROOT/$name/dex"
    mkdir -p "$classes_dir" "$dex_dir"

    # `--release 8` keeps the produced classfile within d8's accepted
    # bytecode level on any JDK 9+, and avoids the
    #   "warning: [options] bootstrap class path not set in conjunction
    #    with -source 8"
    # noise that `-source 1.8 -target 1.8` triggers under modern JDKs.
    javac --release 8 -d "$classes_dir" "$src"

    # d8 walks every .class under classes_dir (handles synthetic inner
    # classes too) and emits classes.dex into dex_dir.  --release strips
    # DBG_LINE / DBG_LOCAL info so the .dex is deterministic and the
    # generated goldens stay byte-for-byte stable across rebuilds.
    #
    # Avoid bash-4 `mapfile` so the script runs under macOS's stock
    # bash 3.2 (Apple won't ship GPLv3 updates).
    class_files=()
    while IFS= read -r f; do
        class_files+=("$f")
    done < <(find "$classes_dir" -name '*.class' | sort)
    "$D8" --release --output "$dex_dir" "${class_files[@]}"

    out_dex="$APK_DIR/$name.dex"
    mkdir -p "$APK_DIR"
    cp "$dex_dir/classes.dex" "$out_dex"
    echo "       wrote $out_dex"
done

# ---- Golden regeneration --------------------------------------------------

echo "[goldens] regenerating via $GOLDEN_GEN"
ONLY_ARGS=()
for name in "${TARGETS[@]}"; do
    ONLY_ARGS+=(--only "$name.dex")
done
python3 "$GOLDEN_GEN" --clean "${ONLY_ARGS[@]}"

echo "[done] fixtures built and goldens refreshed:"
for name in "${TARGETS[@]}"; do
    echo "       - $name.dex  +  decompile-golden/$name/"
done
