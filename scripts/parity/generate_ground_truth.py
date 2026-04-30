#!/usr/bin/env python3
"""Generate parity ground-truth JSON files from Python AndroGuard.

For every APK / DEX under the input directory, this script runs the
upstream `androguard` reference implementation and writes a JSON document
into the output directory capturing the structural facts that JandroGuard
must reproduce: class population, call graph counts + sorted edge SHA,
findMethods filter results, xref totals, raw MUTF-8 string-pool hash,
permissions per API level, decompiler markers and APK manifest fields.

Outputs are intentionally focused on *structural markers* (counts,
hashes, sorted samples, sets of method names) so that:

* the file stays small enough to commit without bloating the repo;
* renaming MethodAnalysis instances or reordering iteration does not cause
  spurious diffs;
* the JUnit harness can compare without re-running Python at test time.

The dictionaries are written with sorted keys / sorted lists so the generator
is deterministic.

Common usages::

    # Default: small in-tree fixtures
    python3 scripts/parity/generate_ground_truth.py

    # Refresh just one fixture
    python3 scripts/parity/generate_ground_truth.py --only TestActivity.apk

    # Large external corpus (TestAPK)
    python3 scripts/parity/generate_ground_truth.py \\
        --inputs ../TestAPK \\
        --outputs src/test/resources/parity-corpus \\
        --skip-existing -j 8

`--skip-existing` lets you resume an interrupted corpus run; `-j N` runs N
analyses in parallel via multiprocessing (each child process loads its own
androguard, so memory scales linearly with N).
"""

from __future__ import annotations

import argparse
import hashlib
import json
import logging
import os
import sys
from dataclasses import dataclass
from typing import Any, Dict, Iterable, List, Optional, Tuple

# Silence androguard's chatty loggers – the JSON we emit is the only thing we
# care about here.
os.environ.setdefault("ANDROGUARD_LOG_LEVEL", "ERROR")
logging.basicConfig(level=logging.ERROR)
for noisy in ("androguard", "loguru"):
    logging.getLogger(noisy).setLevel(logging.ERROR)

try:
    from loguru import logger as _loguru_logger  # type: ignore
except Exception:  # pragma: no cover - loguru optional
    _loguru_logger = None
else:
    try:
        _loguru_logger.remove()
    except Exception:
        pass

# androguard >= 4.x requires Python >= 3.9.  Surface that up front rather
# than letting pip choke later with a confusing "requires a different
# Python: 3.x not in '<4.0,>=3.9'" message.
if sys.version_info < (3, 9):  # pragma: no cover
    sys.stderr.write(
        "This script needs Python >= 3.9 (you are running {0}.{1}.{2}).\n"
        "androguard 4.x dropped 3.8 support.  Install a newer interpreter,\n"
        "for example:\n\n"
        "    brew install python@3.11      # macOS / Homebrew\n"
        "    pyenv install 3.11.9          # via pyenv\n\n"
        "and rerun this script with that interpreter.\n".format(*sys.version_info[:3])
    )
    raise SystemExit(1)

try:
    from androguard.core.analysis.analysis import (  # noqa: E402  (after env tweak)
        Analysis,
        ExternalMethod,
    )
    from androguard.core.apk import APK  # noqa: E402
    from androguard.core.dex import DEX  # noqa: E402
except ModuleNotFoundError as exc:  # pragma: no cover
    sys.stderr.write(
        "Could not import {0}. The parity ground-truth generator needs the\n"
        "upstream Python AndroGuard reference implementation. Install it with\n"
        "one of:\n\n"
        "    # using a virtualenv (recommended; needs Python >= 3.9)\n"
        "    python3 -m venv .parity-venv && source .parity-venv/bin/activate\n"
        "    pip install androguard\n\n"
        "    # or, on systems with PEP-668 protected interpreters\n"
        "    pip install --user --break-system-packages androguard\n\n"
        "    # or pull the local copy that ships next to JandroGuard\n"
        "    pip install -e ../AndroGuard\n".format(exc.name)
    )
    raise SystemExit(1) from exc

# ---------------------------------------------------------------------------
# Configuration
# ---------------------------------------------------------------------------

DEFAULT_API_LEVELS = (16, 21, 25)

# Permissions we want to track explicitly so the JSON contains the same
# stable keys that the JUnit assertions compare against.  These were lifted
# from AndroGuard's existing test suite (TestActivity.apk / multidex.apk).
TARGETED_PERMISSIONS = (
    "android.permission.BROADCAST_STICKY",
    "android.permission.ACCESS_NETWORK_STATE",
    "android.permission.INTERNET",
    "android.permission.READ_PHONE_STATE",
    "android.permission.WRITE_EXTERNAL_STORAGE",
)

# A handful of representative call-graph filters drawn from the existing
# CallGraphTest and from common heuristics used by analysts.
CALL_GRAPH_FILTERS: Tuple[Dict[str, str], ...] = (
    {
        "classname": "Ltests/androguard/.*",
        "methodname": ".*",
        "descriptor": ".*",
        "accessflags": ".*",
    },
    {
        "classname": ".*",
        "methodname": "Test.*",
        "descriptor": ".*",
        "accessflags": ".*",
    },
    {
        "classname": ".*",
        "methodname": "<init>",
        "descriptor": ".*",
        "accessflags": ".*",
    },
    {
        "classname": ".*",
        "methodname": "<clinit>",
        "descriptor": ".*",
        "accessflags": ".*",
    },
)

FIND_METHOD_PATTERNS: Tuple[Dict[str, str], ...] = (
    {"classname": ".*", "methodname": ".*", "descriptor": ".*", "accessflags": ".*"},
    {"classname": ".*", "methodname": "<init>", "descriptor": ".*", "accessflags": ".*"},
    {"classname": ".*", "methodname": "<clinit>", "descriptor": ".*", "accessflags": ".*"},
    {"classname": "Ltests/androguard/.*", "methodname": ".*", "descriptor": ".*", "accessflags": ".*"},
)

# ---------------------------------------------------------------------------
# Helpers
# ---------------------------------------------------------------------------


def _sha256_lines(lines: Iterable[str]) -> str:
    h = hashlib.sha256()
    for line in lines:
        h.update(line.encode("utf-8"))
        h.update(b"\n")
    return h.hexdigest()


def _edge_signature(method: Any) -> str:
    """Stable, descriptor-aware edge endpoint signature.

    Mirrors JandroGuard's ``MethodAnalysis.getFullName`` exactly – class +
    space + name + space + descriptor – but uses Python's spaced-descriptor
    convention which the Java implementation inherits.
    """
    return method.full_name


def _collect_call_graph(dx: Analysis, **kwargs: str) -> Dict[str, Any]:
    cg = dx.get_call_graph(**kwargs)
    nodes = list(cg.nodes())
    edges_str = sorted(
        f"{_edge_signature(s)} -> {_edge_signature(t)}"
        for s, t in cg.edges()
    )
    external = sum(1 for n in nodes if isinstance(n, ExternalMethod))
    return {
        "filter": kwargs,
        "nodes_total": len(nodes),
        "nodes_external": external,
        "nodes_internal": len(nodes) - external,
        "edges_total": len(edges_str),
        "edges_sha256": _sha256_lines(edges_str),
        # Sample so a JUnit failure can pinpoint at least one diverging edge
        # without dragging the entire 4 k+ list into the repo.
        "edges_sample_first": edges_str[:5],
        "edges_sample_last": edges_str[-5:],
    }


def _collect_find_methods(dx: Analysis) -> List[Dict[str, Any]]:
    out = []
    for pat in FIND_METHOD_PATTERNS:
        matches = list(dx.find_methods(**pat))
        external = sum(1 for m in matches if isinstance(m.get_method(), ExternalMethod))
        out.append({
            "filter": pat,
            "count": len(matches),
            "count_external": external,
            "count_internal": len(matches) - external,
        })
    return out


def _read_uleb128(data: bytes, off: int) -> Tuple[int, int]:
    val = 0
    shift = 0
    while True:
        b = data[off]
        off += 1
        val |= (b & 0x7F) << shift
        if (b & 0x80) == 0:
            return val, off
        shift += 7


def _raw_mutf8_strings(dex_bytes: bytes) -> List[bytes]:
    """Extract every string_data_item's raw MUTF-8 byte sequence from a
    DEX file.  We bypass androguard's decoder here because the Python
    `mutf8` module mis-decodes 6-byte surrogate-pair encodings for
    supplementary codepoints U+20000+.  Comparing raw bytes makes the
    SHA-256 over the string pool independent of any decoder bug on
    either side."""
    if dex_bytes[:4] not in (b"dex\n", b"dey\n"):
        # Some DEX containers (e.g. CDEX) we don't try to handle here
        # because the existing fixtures are all standard DEX.
        raise ValueError("Unsupported DEX magic: " + dex_bytes[:4].hex())
    string_ids_size = int.from_bytes(dex_bytes[0x38:0x3C], "little")
    string_ids_off = int.from_bytes(dex_bytes[0x3C:0x40], "little")
    out: List[bytes] = []
    for i in range(string_ids_size):
        sid_off = string_ids_off + i * 4
        sd_off = int.from_bytes(dex_bytes[sid_off : sid_off + 4], "little")
        _, off = _read_uleb128(dex_bytes, sd_off)
        end = dex_bytes.find(b"\x00", off)
        out.append(dex_bytes[off:end])
    return out


def _collect_xref_summary(dx: Analysis, dex_bytes: List[bytes]) -> Dict[str, Any]:
    # Total (sum across all methods) of method-to-method edges before dedup.
    xref_to_total = 0
    xref_from_total = 0
    field_read_total = 0
    field_write_total = 0
    for ma in dx.get_methods():
        xref_to_total += len(ma.get_xref_to())
        xref_from_total += len(ma.get_xref_from())
        field_read_total += len(ma.get_xref_read())
        field_write_total += len(ma.get_xref_write())

    # Hash sorted raw MUTF-8 byte sequences (one per string_id_item).
    # This is identical in Python and Java because both can read the bytes
    # straight off disk; we sidestep any decoder differences (notably the
    # Python `mutf8` module's bug for codepoints >= U+20000).
    raw_pool: List[bytes] = []
    for db in dex_bytes:
        raw_pool.extend(_raw_mutf8_strings(db))
    raw_pool.sort()

    h = hashlib.sha256()
    for entry in raw_pool:
        # Length-prefix so a truncation can't be hidden by padding.
        h.update(len(entry).to_bytes(4, "big"))
        h.update(entry)
    raw_sha = h.hexdigest()

    return {
        "method_xref_to_total": xref_to_total,
        "method_xref_from_total": xref_from_total,
        "field_xref_read_total": field_read_total,
        "field_xref_write_total": field_write_total,
        "string_pool_size": len(raw_pool),
        # Hash over the raw MUTF-8 bytes (decoder-independent).
        "string_pool_raw_sha256": raw_sha,
        # Hex-encoded byte samples for diagnostic output.  Hex is used so
        # the JSON stays valid even when a sample contains control bytes.
        "string_pool_raw_sample_first": [s.hex() for s in raw_pool[:5]],
        "string_pool_raw_sample_last": [s.hex() for s in raw_pool[-5:]],
    }


def _collect_permissions(dx: Analysis) -> Dict[str, Any]:
    out: Dict[str, Any] = {}
    for api_level in DEFAULT_API_LEVELS:
        per_level: Dict[str, Any] = {}
        try:
            pairs = list(dx.get_permissions(api_level))
        except Exception as exc:
            per_level["error"] = repr(exc)
            out[str(api_level)] = per_level
            continue

        all_permissions = sorted({p for _, perms in pairs for p in perms})
        per_level["pair_count"] = len(pairs)
        per_level["unique_permissions"] = all_permissions

        usage: Dict[str, List[str]] = {}
        for perm in TARGETED_PERMISSIONS:
            try:
                methods = list(dx.get_permission_usage(perm, api_level))
            except Exception:
                methods = []
            names = sorted(
                m.name for m in methods if m.name is not None
            )
            if names:
                usage[perm] = names
        per_level["targeted_permission_usage"] = usage

        out[str(api_level)] = per_level
    return out


# ---------- Decompiler structural markers --------------------------------


def _walk_payloads(bytecode: bytes) -> List[Dict[str, Any]]:
    """Locate payload pseudo-opcodes inside a method's bytecode and return
    the integer values they hold.  Matches the Java
    ``extractFillArrayPayloadValues`` logic (and the parity test's
    expectations)."""
    result: List[Dict[str, Any]] = []
    if not bytecode:
        return result
    i = 0
    while i + 1 < len(bytecode):
        word = bytecode[i] | (bytecode[i + 1] << 8)
        if word == 0x0300 and i + 8 <= len(bytecode):
            element_width = bytecode[i + 2] | (bytecode[i + 3] << 8)
            size = (
                bytecode[i + 4]
                | (bytecode[i + 5] << 8)
                | (bytecode[i + 6] << 16)
                | (bytecode[i + 7] << 24)
            )
            data_start = i + 8
            data_len = size * element_width
            if data_start + data_len > len(bytecode):
                break
            values: List[int] = []
            for n in range(size):
                v = 0
                for b in range(element_width):
                    v |= bytecode[data_start + n * element_width + b] << (8 * b)
                if element_width == 1 and (v & 0x80):
                    v |= ~0xFF
                if element_width == 2 and (v & 0x8000):
                    v |= ~0xFFFF
                if element_width == 4 and (v & 0x80000000):
                    v |= ~0xFFFFFFFF
                values.append(v)
            # Some APKs embed multi-megabyte byte-array blobs (icons,
            # resources, native data) inline as fill-array-data, which
            # historically caused this list to balloon to hundreds of
            # millions of entries and blew the parity JSON past the
            # 4 GB mark – breaking Gson and exhausting the disk.
            # Cap to a small sample plus a deterministic full-data hash
            # so the marker still detects content drift but the JSON
            # stays bounded.
            VALUES_SAMPLE_LIMIT = 64
            entry: Dict[str, Any] = {
                "kind": "fill-array-data-payload",
                "element_width": element_width,
                "size": size,
                "values": values if size <= VALUES_SAMPLE_LIMIT else values[:VALUES_SAMPLE_LIMIT],
            }
            if size > VALUES_SAMPLE_LIMIT:
                # Hash the original bytes so two payloads with the same
                # length but different content still diverge.  Using the
                # raw payload bytes keeps the value identical regardless
                # of element_width quirks.
                entry["values_truncated"] = True
                entry["values_sha256"] = hashlib.sha256(
                    bytes(bytecode[data_start : data_start + data_len])).hexdigest()
            result.append(entry)
            payload_bytes = 8 + data_len
            if payload_bytes & 1:
                payload_bytes += 1
            i += payload_bytes
        else:
            i += 2
    return result


def _decompile_summary_for_method(method: Any) -> Optional[Dict[str, Any]]:
    code = method.get_code()
    if code is None:
        return None
    bc = code.get_bc()
    raw = bytes(bc.get_raw())
    has_return = False
    literals: List[int] = []
    strings: List[str] = []
    for ins in bc.get_instructions():
        op = ins.get_op_value()
        if 0x0E <= op <= 0x11:
            has_return = True
        # const/4 .. const/wide/high16 cover the most common literal
        # carrying opcodes.  The lit8/lit16 family uses operand layouts
        # that AndroGuard's accessor names differ for, so we pick up the
        # primary const-* range only – good enough as a structural marker.
        # The attribute list spans every format used by 0x12-0x19 so that
        # every const-* instruction contributes one entry to ``literals``;
        # this lets the parity harness's literals_count check stay strict
        # while values themselves are skipped (Java sign-extends high16
        # opcodes differently from androguard but both encode the same bit
        # pattern).
        if 0x12 <= op <= 0x19:
            for attr in ("BBBB", "BBBBBBBB", "BBBBBBBBBBBBBBBB", "B"):
                value = getattr(ins, attr, None)
                if value is not None:
                    literals.append(int(value))
                    break
            else:
                # Defensive: a valid const-* opcode must have one of the
                # accessors above.  Append a sentinel so the count keeps
                # tracking the number of opcodes regardless.
                literals.append(0)
        # const-string / const-string/jumbo
        if op in (0x1A, 0x1B):
            try:
                strings.append(ins.get_string())
            except Exception:
                pass

    return {
        "name": method.get_name(),
        "descriptor": method.get_descriptor(),
        "has_return": has_return,
        "literals_count": len(literals),
        "literals_sample": literals[:8],
        "strings_count": len(strings),
        "strings_sample": strings[:8],
        "payloads": _walk_payloads(raw),
    }


def _collect_decompiler(dexes: List[DEX]) -> Dict[str, Any]:
    classes_out: List[Dict[str, Any]] = []
    total_methods = 0
    total_methods_with_return = 0
    total_payloads = 0
    for dex in dexes:
        for cls in dex.get_classes():
            cls_methods: List[Dict[str, Any]] = []
            for m in cls.get_methods():
                summary = _decompile_summary_for_method(m)
                if summary is None:
                    continue
                cls_methods.append(summary)
                total_methods += 1
                if summary["has_return"]:
                    total_methods_with_return += 1
                total_payloads += len(summary["payloads"])
            cls_methods.sort(key=lambda x: (x["name"], x["descriptor"]))
            classes_out.append({
                "name": cls.get_name(),
                "method_count": len(cls_methods),
                "methods": cls_methods,
            })
    classes_out.sort(key=lambda x: x["name"])
    return {
        "class_count": len(classes_out),
        "method_count": total_methods,
        "methods_with_return": total_methods_with_return,
        "payload_count": total_payloads,
        # Keep only classes that actually carry interesting markers so the
        # JSON does not explode for TestActivity.apk (340 classes).  We
        # always keep the first 25 sorted classes plus every class that has
        # any payload so parity assertions remain meaningful.
        "classes_with_payloads": [c for c in classes_out if any(m["payloads"] for m in c["methods"])],
        "classes_first_25": classes_out[:25],
    }


# ---------------------------------------------------------------------------
# Top-level analysis
# ---------------------------------------------------------------------------


@dataclass
class _Analyzed:
    dx: Analysis
    dexes: List[DEX]
    apk: Optional[APK]


def _analyze(path: str) -> Tuple["_Analyzed", List[bytes]]:
    with open(path, "rb") as fp:
        data = fp.read()

    raw_dex_blobs: List[bytes]
    if path.lower().endswith(".apk"):
        apk = APK(data, raw=True)
        raw_dex_blobs = list(apk.get_all_dex())
        dexes = [DEX(d) for d in raw_dex_blobs]
    else:
        apk = None
        raw_dex_blobs = [data]
        dexes = [DEX(data)]

    dx = Analysis()
    for d in dexes:
        dx.add(d)
    dx.create_xref()
    return _Analyzed(dx=dx, dexes=dexes, apk=apk), raw_dex_blobs


def _ground_truth_for(path: str) -> Dict[str, Any]:
    analyzed, raw_dex_blobs = _analyze(path)
    dx = analyzed.dx

    out: Dict[str, Any] = {
        "input": os.path.basename(path),
        "type": "apk" if path.lower().endswith(".apk") else "dex",
        "classes_total": len(dx.classes),
        "classes_internal": sum(1 for c in dx.classes.values() if not c.is_external()),
        "classes_external": sum(1 for c in dx.classes.values() if c.is_external()),
        "call_graph": {
            "default": _collect_call_graph(dx),
            "filtered": [_collect_call_graph(dx, **f) for f in CALL_GRAPH_FILTERS],
        },
        "find_methods": _collect_find_methods(dx),
        "xref_summary": _collect_xref_summary(dx, raw_dex_blobs),
        "decompiler": _collect_decompiler(analyzed.dexes),
    }

    if analyzed.apk is not None:
        out["permissions"] = _collect_permissions(dx)
        apk = analyzed.apk
        out["apk_metadata"] = {
            "package": apk.get_package(),
            "main_activity": apk.get_main_activity(),
            "min_sdk": apk.get_min_sdk_version(),
            "target_sdk": apk.get_target_sdk_version(),
            "permissions_declared": sorted(apk.get_permissions() or []),
            "activities": sorted(apk.get_activities() or []),
            "services": sorted(apk.get_services() or []),
            "receivers": sorted(apk.get_receivers() or []),
            "providers": sorted(apk.get_providers() or []),
            "libraries": sorted(apk.get_libraries() or []),
        }
        out["apk_api"] = _collect_apk_api(apk)
    return out


# ---------------------------------------------------------------------------
# Comprehensive APK-method ("apk_api") snapshot.
#
# Goal: call every public no-arg method on AndroGuard's APK object that has a
# JSON-serialisable, deterministic return, and capture the result so the Java
# parity test can verify JandroGuard returns the same shape.  Bytes-typed
# returns are reduced to SHA-256 hex digests so the JSON stays small.
#
# Methods that take arguments, return parser objects, or are side-effecting
# (parse_v2_v3_signature etc.) are deliberately omitted; if a regression in
# one of them surfaces, it should be added explicitly with the right args.
# ---------------------------------------------------------------------------


def _sha256_hex(data: Optional[bytes]) -> Optional[str]:
    if data is None:
        return None
    if not isinstance(data, (bytes, bytearray)):
        return None
    return hashlib.sha256(bytes(data)).hexdigest()


def _sha256_list(seq: Optional[Iterable[Any]]) -> List[Optional[str]]:
    if seq is None:
        return []
    out: List[Optional[str]] = []
    for item in seq:
        if isinstance(item, (bytes, bytearray)):
            out.append(_sha256_hex(item))
        else:
            out.append(None)
    return out


def _maybe_call(apk: Any, name: str) -> Any:
    """Resolve `name` on `apk` and invoke it.  If the attribute is missing
    (older androguard), the call raises, or returns garbage we record a
    {"__missing__": ...} / {"__error__": ...} marker.  The Java parity
    test treats both markers as "skip".
    """
    if not hasattr(apk, name):
        return {"__missing__": name}
    fn = getattr(apk, name)
    if not callable(fn):
        return {"__missing__": name + " (not callable)"}
    try:
        return fn()
    except Exception as exc:  # noqa: BLE001 – best-effort, keep going
        return {"__error__": type(exc).__name__, "message": str(exc)[:200]}


def _is_marker(v: Any) -> bool:
    return isinstance(v, dict) and ("__missing__" in v or "__error__" in v)


def _collect_apk_api(apk: Any) -> Dict[str, Any]:
    out: Dict[str, Any] = {}

    # Scalar / boolean accessors -------------------------------------------------
    scalar_methods = [
        "is_valid_APK",
        "get_filename",
        "get_package",
        "get_androidversion_code",
        "get_androidversion_name",
        "get_min_sdk_version",
        "get_max_sdk_version",
        "get_target_sdk_version",
        "get_effective_target_sdk_version",
        "get_main_activity",
        "is_wearable",
        "is_leanback",
        "is_signed",
        "is_signed_v1",
        "is_signed_v2",
        "is_signed_v3",
        # is_signed_v31 was added in androguard 4.x; the helper records a
        # {"__missing__": ...} marker on older versions so the snapshot
        # still completes.
        "is_signed_v31",
        "has_duplicate_apk_signature_ids",
        "is_multidex",
        "get_signature_name",
        # `get_app_name()` triggers the resource-resolution path the
        # MUTF-8 + getKeyData fixes both touched.  Capture it here so a
        # regression on either becomes a parity-test failure.
        "get_app_name",
    ]
    for name in scalar_methods:
        out[name] = _maybe_call(apk, name)

    # Sorted-list accessors ------------------------------------------------------
    list_methods = [
        "get_files",
        "get_dex_names",
        "get_activities",
        "get_services",
        "get_receivers",
        "get_providers",
        "get_libraries",
        "get_features",
        "get_permissions",
        "get_declared_permissions",
        "get_signature_names",
    ]
    for name in list_methods:
        v = _maybe_call(apk, name)
        if _is_marker(v):
            out[name] = v
        else:
            out[name] = sorted(v or [])

    # Set accessors (sorted to a list) -------------------------------------------
    for name in ("get_main_activities",):
        v = _maybe_call(apk, name)
        if _is_marker(v):
            out[name] = v
        else:
            out[name] = sorted(v or [])

    # Bytes accessors – stored as SHA-256 hex so the JSON stays small ------------
    for name in ("get_raw", "get_dex", "get_signature"):
        v = _maybe_call(apk, name)
        if _is_marker(v):
            out[name + "_sha256"] = v
        elif isinstance(v, (bytes, bytearray)):
            out[name + "_sha256"] = _sha256_hex(bytes(v))
        else:
            out[name + "_sha256"] = None

    for name in ("get_all_dex", "get_signatures",
                 "get_certificates_der_v2", "get_certificates_der_v3",
                 "get_certificates_der_v31",
                 "get_public_keys_der_v2", "get_public_keys_der_v3",
                 "get_public_keys_der_v31"):
        v = _maybe_call(apk, name)
        if _is_marker(v):
            out[name + "_sha256"] = v
        else:
            out[name + "_sha256"] = _sha256_list(v or [])

    # files_crc32 returns a {filename: crc} dict – serialise sorted by key.
    v = _maybe_call(apk, "get_files_crc32")
    if _is_marker(v):
        out["get_files_crc32"] = v
    else:
        crc = v or {}
        out["get_files_crc32"] = {k: crc[k] for k in sorted(crc)}

    return out


# ---------------------------------------------------------------------------
# CLI
# ---------------------------------------------------------------------------


SCRIPT_DIR = os.path.dirname(os.path.abspath(__file__))
JANDROGUARD_ROOT = os.path.abspath(os.path.join(SCRIPT_DIR, "..", ".."))
DEFAULT_INPUT_DIR = os.path.join(JANDROGUARD_ROOT, "src", "test", "resources", "data", "APK")
DEFAULT_OUTPUT_DIR = os.path.join(JANDROGUARD_ROOT, "src", "test", "resources", "parity")


def _is_target(path: str) -> bool:
    name = os.path.basename(path).lower()
    return name.endswith((".apk", ".dex"))


def _process_one(args: Tuple[str, str]) -> Tuple[str, Optional[str], Optional[str]]:
    """Worker used by both the serial and the multiprocessing paths.

    Returns ``(input_name, out_path_or_None, error_or_None)`` so callers
    can both report success and aggregate failures without bringing the
    whole run down for one bad APK.
    """
    path, out_dir = args
    name = os.path.basename(path)
    try:
        data = _ground_truth_for(path)
    except Exception as exc:  # noqa: BLE001 - best-effort
        return name, None, repr(exc)
    out_path = os.path.join(out_dir, os.path.splitext(name)[0] + ".parity.json")
    with open(out_path, "w") as fp:
        json.dump(data, fp, indent=2, sort_keys=True)
        fp.write("\n")
    return name, out_path, None


def main(argv: Optional[List[str]] = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--inputs", default=DEFAULT_INPUT_DIR, help="Directory with APK/DEX inputs")
    parser.add_argument("--outputs", default=DEFAULT_OUTPUT_DIR, help="Directory to write JSON ground truth")
    parser.add_argument("--only", action="append", default=None, help="Restrict to specific input filenames (may be repeated)")
    parser.add_argument("--skip", action="append", default=[], help="Skip specific input filenames (may be repeated)")
    parser.add_argument("--skip-existing", action="store_true",
                        help="Don't re-analyse inputs whose ground-truth JSON already exists")
    parser.add_argument("--jobs", "-j", type=int, default=1,
                        help="Number of parallel worker processes (default: 1)")
    args = parser.parse_args(argv)

    os.makedirs(args.outputs, exist_ok=True)

    inputs = sorted(
        os.path.join(args.inputs, n)
        for n in os.listdir(args.inputs)
        if _is_target(os.path.join(args.inputs, n))
    )
    if args.only:
        wanted = {n.lower() for n in args.only}
        inputs = [p for p in inputs if os.path.basename(p).lower() in wanted]
    if args.skip:
        unwanted = {n.lower() for n in args.skip}
        inputs = [p for p in inputs if os.path.basename(p).lower() not in unwanted]
    if args.skip_existing:
        def _has_json(p: str) -> bool:
            stem = os.path.splitext(os.path.basename(p))[0]
            return os.path.exists(os.path.join(args.outputs, stem + ".parity.json"))
        before = len(inputs)
        inputs = [p for p in inputs if not _has_json(p)]
        skipped = before - len(inputs)
        if skipped:
            print(f"[skip-existing] {skipped} input(s) already have JSON")

    if not inputs:
        sys.stderr.write("No inputs to process (after --only/--skip/--skip-existing).\n")
        return 1

    work = [(p, args.outputs) for p in inputs]
    successes: List[Tuple[str, str]] = []
    failures: List[Tuple[str, str]] = []

    if args.jobs > 1:
        # Use spawn to avoid inheriting the parent's androguard state.
        from multiprocessing import get_context
        ctx = get_context("spawn")
        with ctx.Pool(args.jobs) as pool:
            for name, out, err in pool.imap_unordered(_process_one, work):
                if err is None:
                    successes.append((name, out))
                    print(f"[ok]   {name} -> {os.path.relpath(out, JANDROGUARD_ROOT)}")
                else:
                    failures.append((name, err))
                    sys.stderr.write(f"[fail] {name}: {err}\n")
    else:
        for w in work:
            name, out, err = _process_one(w)
            if err is None:
                successes.append((name, out))
                print(f"[ok]   {name} -> {os.path.relpath(out, JANDROGUARD_ROOT)}")
            else:
                failures.append((name, err))
                sys.stderr.write(f"[fail] {name}: {err}\n")

    if failures:
        sys.stderr.write(
            f"\n{len(failures)} input(s) failed; {len(successes)} succeeded.\n")
        return 2 if successes else 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
