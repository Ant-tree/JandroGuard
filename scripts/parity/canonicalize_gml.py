#!/usr/bin/env python3
"""Re-emit an androguard / JandroGuard GML call graph in canonical order.

The two tools produce GML output with the *same* set of nodes / edges but
in different iteration order, which makes byte-level diffing painful.
This script reads a GML file, sorts nodes by ``(classname, methodname,
descriptor)``, renumbers their ids, sorts edges by the new
``(source, target)`` pair, and writes the result.  Run it on both the
androguard and JandroGuard outputs and the resulting files diff cleanly.

Usage::

    python3 scripts/parity/canonicalize_gml.py callgraph.gml > canon.gml

Or in place (compares two files cleanly)::

    python3 scripts/parity/canonicalize_gml.py androguard.gml > a.gml
    java -jar build/libs/JandroGuard-0.1.0-all.jar cg app.apk \\
        --canonical -o jandroguard.gml
    diff a.gml jandroguard.gml
"""
from __future__ import annotations

import argparse
import re
import sys
from typing import Dict, List, Tuple


_NODE_RE = re.compile(r"^\s*node\s*\[")
_EDGE_RE = re.compile(r"^\s*edge\s*\[")
_END_RE = re.compile(r"^\s*\]")
_KV_RE = re.compile(r'^\s*(\w+)\s+(.+?)\s*$')


def _parse(lines: List[str]) -> Tuple[List[Dict[str, str]], List[Dict[str, str]]]:
    """Return (nodes, edges) where each entry is a {key: raw_value} dict."""
    nodes: List[Dict[str, str]] = []
    edges: List[Dict[str, str]] = []
    i = 0
    while i < len(lines):
        line = lines[i]
        if _NODE_RE.match(line):
            block = {}
            i += 1
            while i < len(lines) and not _END_RE.match(lines[i]):
                m = _KV_RE.match(lines[i])
                if m:
                    block[m.group(1)] = m.group(2)
                i += 1
            i += 1  # consume ']'
            nodes.append(block)
        elif _EDGE_RE.match(line):
            block = {}
            i += 1
            while i < len(lines) and not _END_RE.match(lines[i]):
                m = _KV_RE.match(lines[i])
                if m:
                    block[m.group(1)] = m.group(2)
                i += 1
            i += 1
            edges.append(block)
        else:
            i += 1
    return nodes, edges


def _strip_quotes(v: str) -> str:
    if v.startswith('"') and v.endswith('"') and len(v) >= 2:
        return v[1:-1]
    return v


def _canonical_key(node: Dict[str, str]) -> Tuple[str, str, str]:
    return (
        _strip_quotes(node.get("classname", "")),
        _strip_quotes(node.get("methodname", "")),
        _strip_quotes(node.get("descriptor", "")),
    )


def canonicalize(text: str) -> str:
    lines = text.splitlines()
    nodes, edges = _parse(lines)

    # 1. Sort nodes by (classname, methodname, descriptor) and renumber
    indexed = sorted(enumerate(nodes), key=lambda p: _canonical_key(p[1]))
    old_to_new: Dict[int, int] = {}
    new_nodes: List[Dict[str, str]] = []
    for new_id, (old_idx, node) in enumerate(indexed):
        old_id_raw = node.get("id")
        if old_id_raw is None:
            raise ValueError(f"Node missing 'id' attribute: {node}")
        old_to_new[int(old_id_raw)] = new_id
        node = dict(node)
        node["id"] = str(new_id)
        new_nodes.append(node)

    # 2. Rewrite edges with the new ids and sort
    new_edges: List[Dict[str, str]] = []
    for e in edges:
        src = old_to_new[int(e["source"])]
        tgt = old_to_new[int(e["target"])]
        new_edges.append({"source": str(src), "target": str(tgt)})
    new_edges.sort(key=lambda e: (int(e["source"]), int(e["target"])))

    # 3. Emit in JandroGuard's hand-rolled GML form (2-space indent,
    #    no header, fixed key order).
    out: List[str] = []
    out.append("graph [")
    out.append("  directed 1")
    NODE_KEYS = ["id", "label", "external", "entrypoint",
                 "methodname", "descriptor", "accessflags", "classname"]
    for n in new_nodes:
        out.append("  node [")
        for k in NODE_KEYS:
            if k in n:
                out.append(f"    {k} {n[k]}")
        out.append("  ]")
    for e in new_edges:
        out.append("  edge [")
        out.append(f"    source {e['source']}")
        out.append(f"    target {e['target']}")
        out.append("  ]")
    out.append("]")
    return "\n".join(out) + "\n"


def main(argv=None) -> int:
    p = argparse.ArgumentParser(description=__doc__,
                                formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("input", help="Input GML file")
    p.add_argument("--in-place", "-i", action="store_true",
                   help="Rewrite the input file instead of stdout")
    args = p.parse_args(argv)

    with open(args.input, "r", encoding="utf-8") as f:
        text = f.read()
    canon = canonicalize(text)

    if args.in_place:
        with open(args.input, "w", encoding="utf-8") as f:
            f.write(canon)
    else:
        sys.stdout.write(canon)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
