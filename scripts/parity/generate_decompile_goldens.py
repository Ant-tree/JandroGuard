#!/usr/bin/env python3
"""Regenerate the per-class .java goldens used by the decompile parity test.

For every fixture under ``src/test/resources/data/APK`` this script runs
``androguard decompile`` and copies the resulting one-file-per-class
output into ``src/test/resources/decompile-golden/<fixture-stem>/``.
The committed goldens are JandroGuard's ground truth – the harness in
``DecompileGoldenParityTest`` measures progress as the per-class diff
between JandroGuard's output and these files.

Run this whenever androguard is upgraded or a new DEX/APK fixture is
added::

    python3 scripts/parity/generate_decompile_goldens.py
"""
from __future__ import annotations

import argparse
import os
import shutil
import subprocess
import sys
import tempfile
from typing import Iterable, List, Optional

SCRIPT_DIR = os.path.dirname(os.path.abspath(__file__))
JANDROGUARD_ROOT = os.path.abspath(os.path.join(SCRIPT_DIR, "..", ".."))
DEFAULT_INPUT_DIR = os.path.join(JANDROGUARD_ROOT, "src", "test", "resources", "data", "APK")
DEFAULT_OUTPUT_DIR = os.path.join(JANDROGUARD_ROOT, "src", "test", "resources", "decompile-golden")


def _run_androguard(input_path: str, output_dir: str) -> int:
    """Invoke ``androguard decompile`` and return its exit code.

    NOTE: we deliberately do NOT pass ``capture_output=True`` here.
    androguard 4.1.x's CLI (Click + loguru) hangs indefinitely in some
    non-TTY scenarios when stdin is inherited but stdout/stderr are
    captured – ``ps`` shows the child sleeping (S+) at 0% CPU because
    it's blocked reading from a stdin nobody is going to write to.
    Two-part fix: redirect stdin to ``/dev/null`` so any read fails
    fast, and let stdout/stderr stream straight through to the
    parent's terminal so the user sees per-class progress instead of
    a silent multi-minute pause that looks like a deadlock.
    """
    cmd = [
        "androguard", "decompile",
        input_path,
        "-o", output_dir,
    ]
    proc = subprocess.run(cmd, stdin=subprocess.DEVNULL)
    return proc.returncode


def _list_fixtures(inputs_dir: str, only: Optional[Iterable[str]]) -> List[str]:
    out = []
    for name in sorted(os.listdir(inputs_dir)):
        lower = name.lower()
        if not (lower.endswith(".dex") or lower.endswith(".apk")):
            continue
        if only and name not in set(only):
            continue
        out.append(os.path.join(inputs_dir, name))
    return out


def main(argv=None) -> int:
    parser = argparse.ArgumentParser(description=__doc__,
                                     formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--inputs", default=DEFAULT_INPUT_DIR,
                        help="Directory holding the APK / DEX fixtures.")
    parser.add_argument("--outputs", default=DEFAULT_OUTPUT_DIR,
                        help="Where the goldens should land (one subdir per fixture).")
    parser.add_argument("--only", action="append", default=None,
                        help="Restrict to specific input filenames (may be repeated).")
    parser.add_argument("--clean", action="store_true",
                        help="Wipe the per-fixture golden subdir before regenerating.")
    args = parser.parse_args(argv)

    if shutil.which("androguard") is None:
        sys.stderr.write(
            "androguard CLI not found on PATH.  Install with `pip install androguard` "
            "(needs Python >= 3.9).\n")
        return 1

    inputs = _list_fixtures(args.inputs, args.only)
    if not inputs:
        sys.stderr.write("No matching fixtures.\n")
        return 1

    os.makedirs(args.outputs, exist_ok=True)
    for fx in inputs:
        stem = os.path.splitext(os.path.basename(fx))[0]
        target_dir = os.path.join(args.outputs, stem)
        if args.clean and os.path.isdir(target_dir):
            shutil.rmtree(target_dir)
        os.makedirs(target_dir, exist_ok=True)

        # androguard writes into a directory of its own choosing; run it
        # in a temp dir and then sweep the .java files into our target.
        with tempfile.TemporaryDirectory() as tmp:
            rc = _run_androguard(fx, tmp)
            if rc != 0:
                sys.stderr.write(f"[fail] {os.path.basename(fx)}: androguard exit {rc}\n")
                continue
            collected = 0
            for root, _, files in os.walk(tmp):
                for n in files:
                    if not n.endswith(".java"):
                        continue
                    src = os.path.join(root, n)
                    # Preserve androguard's package directory layout rather
                    # than flattening – on real APKs two classes in different
                    # packages can share a simple name (MainActivity, R, ...)
                    # and a flat copy silently overwrites them.  The Java-side
                    # parity test reconstructs the DEX descriptor from this
                    # relative path (``com/foo/Bar.java`` -> ``Lcom/foo/Bar;``)
                    # so the golden tree shape is the matching contract.
                    rel = os.path.relpath(src, tmp)
                    dst = os.path.join(target_dir, rel)
                    os.makedirs(os.path.dirname(dst), exist_ok=True)
                    shutil.copyfile(src, dst)
                    collected += 1
            print(f"[ok]   {os.path.basename(fx)} -> {os.path.relpath(target_dir, JANDROGUARD_ROOT)}  ({collected} class file(s))")

    return 0


if __name__ == "__main__":
    raise SystemExit(main())
