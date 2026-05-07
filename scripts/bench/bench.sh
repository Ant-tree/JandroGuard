#!/usr/bin/env bash
# Compare JandroGuard (Java) vs AndroGuard (Python) wall-time for the
# four CLI surfaces that have parity coverage: apkid, sign, cg, axml.
#
# Each workload runs N iterations per side; the median wall time is
# what gets reported.  JVM warm-up overhead is included on purpose –
# it's a real cost a CLI user pays.  If you want to factor it out,
# bump --iters and visually discard the first run.
#
# Usage:
#   ./scripts/bench/bench.sh path/to/app.apk [--iters 5]
#
# Requirements:
#   * `androguard` on PATH (`pip install androguard`).
#   * `JandroGuard-0.1.0-all.jar` built (`./gradlew shadowJar`).
#   * `python3 -m timeit`-compatible bash; tested with bash 4 / 5.

set -euo pipefail

if [[ $# -lt 1 ]]; then
    echo "usage: $0 <APK> [--iters N] [--decompile-limit N]" >&2
    exit 1
fi

APK="$1"
shift
ITERS=3
DECOMPILE_LIMIT=50
while [[ $# -gt 0 ]]; do
    case "$1" in
        --iters)            ITERS="$2"; shift 2 ;;
        --decompile-limit)  DECOMPILE_LIMIT="$2"; shift 2 ;;
        *) echo "unknown option: $1" >&2; exit 1 ;;
    esac
done

if [[ ! -f "$APK" ]]; then
    echo "no such APK: $APK" >&2
    exit 1
fi

JAR="build/libs/JandroGuard-0.1.0-all.jar"
if [[ ! -f "$JAR" ]]; then
    echo "Building JandroGuard jar..." >&2
    ./gradlew shadowJar -q
fi

PY_BIN="${PYTHON:-python3}"
if ! "$PY_BIN" -c "import androguard" 2>/dev/null; then
    echo "androguard not importable; install it first (pip install androguard)" >&2
    exit 1
fi

# ----- helpers -----

# bench_one <label> <command...>
# Runs the command $ITERS times, prints "label  median(s)".
bench_one() {
    local label="$1"; shift
    local times=()
    for ((i = 0; i < ITERS; i++)); do
        local t
        # Suppress stdout (the work, not the timing) but keep stderr.
        # `</dev/null` closes stdin – androguard 4.1.x's CLI hangs in
        # some non-TTY scenarios when stdin is inherited but stdout
        # is suppressed; closing stdin keeps this safe regardless of
        # whether the caller hands us a python or java workload.
        t=$( { TIMEFORMAT='%R'; time "$@" >/dev/null </dev/null; } 2>&1 )
        times+=("$t")
    done
    local sorted
    sorted=$(printf '%s\n' "${times[@]}" | sort -n)
    local median
    median=$(echo "$sorted" | awk -v n="$ITERS" 'NR == int((n+1)/2)')
    printf '  %-32s %s s\n' "$label" "$median"
}

# ratio <python_seconds> <java_seconds>
ratio() {
    local p="$1" j="$2"
    awk -v p="$p" -v j="$j" 'BEGIN {
        if (j > 0) {
            printf "%.2fx (java %s× faster than python)\n", p/j, p/j >= 1 ? sprintf("%.2f", p/j) : sprintf("1/%.2f", j/p)
        } else { print "n/a" }
    }'
}

# ----- the workloads -----

run_pair() {
    local subname="$1"
    shift
    local py_cmd=( "$@" )
    # Capture python median.  `</dev/null` closes stdin – without it,
    # androguard 4.1.x's CLI (Click + loguru) hangs indefinitely in
    # the non-TTY path when stdout/stderr are suppressed but stdin is
    # still attached to the terminal.
    local py_times=()
    for ((i = 0; i < ITERS; i++)); do
        local t
        t=$( { TIMEFORMAT='%R'; time "${py_cmd[@]}" >/dev/null 2>&1 </dev/null; } 2>&1 )
        py_times+=("$t")
    done
    local py_median
    py_median=$(printf '%s\n' "${py_times[@]}" | sort -n | awk -v n="$ITERS" 'NR == int((n+1)/2)')
    printf '  %-32s %s s\n' "androguard $subname" "$py_median"
}

echo "[bench] APK: $APK"
echo "[bench] iterations per side: $ITERS"
echo

# 1) apkid – tiny workload, dominated by startup overhead.
echo "=== apkid (metadata only, no DEX parsing) ==="
run_pair "apkid" androguard apkid "$APK"
bench_one "JandroGuard apkid"   java -jar "$JAR" apkid "$APK"
echo

# 2) sign – APK signing inspection.
echo "=== sign (V1/V2/V3 signing details) ==="
run_pair "sign" androguard sign "$APK"
bench_one "JandroGuard sign"   java -jar "$JAR" sign "$APK"
echo

# 3) axml – decode AndroidManifest.xml.
echo "=== axml (AndroidManifest.xml decode) ==="
run_pair "axml" androguard axml "$APK"
bench_one "JandroGuard axml"   java -jar "$JAR" axml "$APK"
echo

# 4) cg – full call graph (loads every DEX, builds xrefs).  This is the
# meaty workload that minimises JVM-startup bias.
echo "=== cg (full-program call graph; the heavy workload) ==="
TMP_DIR=$(mktemp -d)
trap 'rm -rf "$TMP_DIR"' EXIT
run_pair "cg" androguard cg "$APK" -o "$TMP_DIR/py.gml"
bench_one "JandroGuard cg"   java -jar "$JAR" cg "$APK" -o "$TMP_DIR/java.gml" --canonical

py_size=$(wc -c <"$TMP_DIR/py.gml" 2>/dev/null || echo 0)
java_size=$(wc -c <"$TMP_DIR/java.gml" 2>/dev/null || echo 0)
echo
echo "  output bytes (sanity check)  python=$py_size  java=$java_size"

# 5) decompile – the heaviest workload.  Capped at --decompile-limit
# classes (default 50) so the python side finishes in finite time;
# bump the limit when you want a more representative number on a real
# APK.  Output goes into per-side temp directories so we can sanity
# check that both produced roughly the same volume of source.
echo
echo "=== decompile (limit=$DECOMPILE_LIMIT classes; hardest workload) ==="
PY_OUT="$TMP_DIR/py-src"
JV_OUT="$TMP_DIR/java-src"
mkdir -p "$PY_OUT" "$JV_OUT"
run_pair "decompile" androguard decompile -i "$APK" -o "$PY_OUT" --limit "$DECOMPILE_LIMIT"
bench_one "JandroGuard decompile" \
    java -jar "$JAR" decompile "$APK" -o "$JV_OUT" -l "$DECOMPILE_LIMIT" --no-warning

py_files=$(find "$PY_OUT" -name '*.java' 2>/dev/null | wc -l | tr -d ' ')
jv_files=$(find "$JV_OUT" -name '*.java' 2>/dev/null | wc -l | tr -d ' ')
py_lines=$(find "$PY_OUT" -name '*.java' -exec cat {} + 2>/dev/null | wc -l | tr -d ' ')
jv_lines=$(find "$JV_OUT" -name '*.java' -exec cat {} + 2>/dev/null | wc -l | tr -d ' ')
echo
echo "  files (sanity check) python=$py_files  java=$jv_files"
echo "  total .java lines    python=$py_lines  java=$jv_lines"

echo
echo "[bench] done"
