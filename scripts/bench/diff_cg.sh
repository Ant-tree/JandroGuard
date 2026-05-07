#!/usr/bin/env bash
# Compare androguard's vs JandroGuard's `cg` GML output structurally.
#
# Usage:
#   ./scripts/bench/diff_cg.sh path/to/app.apk [--out-dir DIR]
#
# What it does:
#   1. Runs both sides into separate temp files (or --out-dir if given).
#   2. Reports node/edge counts on each side.
#   3. Compares sorted node-label sets (ignoring graph ordering).
#   4. Compares sorted edge-endpoint sets.
#   5. Shows the first 30 raw-byte diff lines so any subtle formatting
#      drift surfaces.

set -euo pipefail

if [[ $# -lt 1 ]]; then
    echo "usage: $0 <APK> [--out-dir DIR]" >&2
    exit 1
fi

APK="$1"; shift
OUT_DIR=""
while [[ $# -gt 0 ]]; do
    case "$1" in
        --out-dir) OUT_DIR="$2"; shift 2 ;;
        *) echo "unknown flag: $1" >&2; exit 1 ;;
    esac
done

if [[ -z "$OUT_DIR" ]]; then
    OUT_DIR=$(mktemp -d)
    trap 'rm -rf "$OUT_DIR"' EXIT
fi
mkdir -p "$OUT_DIR"

JAR="build/libs/JandroGuard-0.1.0-all.jar"
CANON_PY_SCRIPT="scripts/parity/canonicalize_gml.py"
PY_RAW="$OUT_DIR/py.raw.gml"
JV_RAW="$OUT_DIR/java.raw.gml"
PY="$OUT_DIR/py.canon.gml"
JV="$OUT_DIR/java.canon.gml"

echo "[diff_cg] generating python output..."
# `</dev/null` closes stdin – androguard 4.1.x's CLI (Click + loguru)
# can hang in non-TTY scenarios when stdin is inherited but stdout/
# stderr are suppressed; closing stdin makes any read fail-fast
# instead of dead-locking this script.
androguard cg "$APK" -o "$PY_RAW" >/dev/null 2>&1 </dev/null

echo "[diff_cg] generating java output..."
java -jar "$JAR" cg "$APK" -o "$JV_RAW" --canonical >/dev/null 2>&1 </dev/null

echo "[diff_cg] canonicalising both sides via $CANON_PY_SCRIPT..."
# Both are run through the same canonicaliser so any iteration-order
# difference between python's networkx export and java's --canonical
# emitter washes out, leaving only real semantic divergence (extra /
# missing nodes/edges, label-formatting drift).
"${PYTHON:-python3}" "$CANON_PY_SCRIPT" "$PY_RAW" >"$PY"
"${PYTHON:-python3}" "$CANON_PY_SCRIPT" "$JV_RAW" >"$JV"

echo "[diff_cg] sizes (raw → canonicalised):"
printf '  python: %12d  →  %12d bytes\n' "$(wc -c <"$PY_RAW")" "$(wc -c <"$PY")"
printf '  java:   %12d  →  %12d bytes\n' "$(wc -c <"$JV_RAW")" "$(wc -c <"$JV")"

# ---- node / edge counts ----------------------------------------------------
node_count() { grep -c '^  node ' "$1" || true; }
edge_count() { grep -c '^  edge ' "$1" || true; }

py_nodes=$(node_count "$PY")
jv_nodes=$(node_count "$JV")
py_edges=$(edge_count "$PY")
jv_edges=$(edge_count "$JV")

echo
echo "[diff_cg] structural counts:"
printf '  nodes:  python=%-7d java=%-7d delta=%d\n' "$py_nodes" "$jv_nodes" "$((jv_nodes - py_nodes))"
printf '  edges:  python=%-7d java=%-7d delta=%d\n' "$py_edges" "$jv_edges" "$((jv_edges - py_edges))"

# ---- node label sets -------------------------------------------------------
echo
echo "[diff_cg] node label set diff (lines unique to each side, capped at 20):"
extract_labels() {
    awk '/^    label /{
        sub(/^    label /, ""); gsub(/"/, ""); print
    }' "$1" | sort -u
}
py_labels=$(mktemp); jv_labels=$(mktemp)
extract_labels "$PY" >"$py_labels"
extract_labels "$JV" >"$jv_labels"

echo "  only in python (count: $(comm -23 "$py_labels" "$jv_labels" | wc -l | tr -d ' ')):"
comm -23 "$py_labels" "$jv_labels" | head -20 | sed 's/^/    | /'
echo "  only in java   (count: $(comm -13 "$py_labels" "$jv_labels" | wc -l | tr -d ' ')):"
comm -13 "$py_labels" "$jv_labels" | head -20 | sed 's/^/    | /'

rm -f "$py_labels" "$jv_labels"

# ---- raw byte diff (first chunk) ------------------------------------------
echo
echo "[diff_cg] first raw diff lines (head 30):"
diff -u "$PY" "$JV" | head -30 | sed 's/^/    | /' || true

echo
echo "[diff_cg] full files: $PY  and  $JV"
echo "[diff_cg] full diff:  diff -u \"$PY\" \"$JV\""
