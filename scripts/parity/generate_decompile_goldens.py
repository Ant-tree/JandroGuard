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
import platform
import shutil
import subprocess
import sys
import tempfile
from typing import Iterable, List, Optional

SCRIPT_DIR = os.path.dirname(os.path.abspath(__file__))
JANDROGUARD_ROOT = os.path.abspath(os.path.join(SCRIPT_DIR, "..", ".."))
DEFAULT_INPUT_DIR = os.path.join(JANDROGUARD_ROOT, "src", "test", "resources", "data", "APK")
DEFAULT_OUTPUT_DIR = os.path.join(JANDROGUARD_ROOT, "src", "test", "resources", "decompile-golden")

# Suffix for the case-sensitive APFS sparseimage that holds the corpus
# goldens on macOS.  Sits next to the mount point (e.g. the image at
# `parity-corpus-goldens.sparseimage` is mounted at `parity-corpus-goldens/`).
_CASE_SENSITIVE_IMAGE_SUFFIX = ".sparseimage"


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


def _ensure_case_sensitive_volume(target_dir: str, max_size: str = "30g") -> int:
    """Make sure {@code target_dir} sits on a case-sensitive filesystem.

    macOS APFS volumes are case-insensitive by default.  d8 / desugar
    can emit two distinct DEX classes whose simple names differ only in
    case (e.g. ``Lj$/util/stream/n4;`` vs ``Lj$/util/stream/N4;``);
    androguard's CLI writes one .java file per class, so on a case-
    insensitive filesystem the second write silently overwrites the
    first.  The surviving file ends up with the case of the FIRST
    creation but the content of the SECOND – every parity comparison
    against that file then compares two different classes and reports
    a near-zero match by accident, not because dad/ produced bad
    output.

    To avoid the collision we mount a case-sensitive APFS sparseimage
    at ``target_dir``.  The image file lives next to the mount point
    (e.g. ``parity-corpus-goldens.sparseimage`` for a mount at
    ``parity-corpus-goldens/``) and is gitignored.  After a reboot
    the mount disappears – re-running this script (or running
    ``hdiutil attach`` directly) re-mounts it.

    On non-macOS hosts this function just makes the target directory:
    ext4, btrfs, and friends are case-sensitive by default so the
    workaround is unnecessary.

    Returns 0 on success, non-zero exit code on user-visible failure
    (caller should propagate as the script's own exit code).
    """
    if platform.system() != "Darwin":
        os.makedirs(target_dir, exist_ok=True)
        return 0

    target_dir = os.path.abspath(target_dir)
    image_path = target_dir + _CASE_SENSITIVE_IMAGE_SUFFIX

    if os.path.ismount(target_dir):
        # Already attached – assume it's the right (case-sensitive)
        # volume.  Cheap to verify by writing a probe file with two
        # cases, but we keep it simple and trust the user's setup once
        # the mount exists.
        return 0

    if os.path.isdir(target_dir) and os.listdir(target_dir):
        # Existing regular dir with content (likely a previous run on
        # the host's default case-insensitive APFS).  Move it aside so
        # we can mount a fresh case-sensitive volume on the same path
        # without losing the old data.  The user can verify the new
        # run, then delete the .bak directory at their leisure – we
        # never auto-delete potentially-useful goldens.
        import time as _time  # local import: only needed in fallback path
        backup = f"{target_dir}.bak-{int(_time.time())}"
        sys.stderr.write(
            f"[setup] {os.path.relpath(target_dir, JANDROGUARD_ROOT)} is a regular "
            f"directory; moving aside to "
            f"{os.path.relpath(backup, JANDROGUARD_ROOT)} so a fresh "
            f"case-sensitive volume can be mounted on the same path "
            f"(delete the backup once you've verified the new goldens).\n"
        )
        try:
            os.rename(target_dir, backup)
        except OSError as e:
            sys.stderr.write(
                f"error: could not move {target_dir} to {backup}: {e}.\n"
                f"  Manually move or remove the directory and re-run.\n"
            )
            return 2

    if not os.path.exists(image_path):
        sys.stderr.write(
            f"[setup] creating case-sensitive APFS sparseimage "
            f"{os.path.relpath(image_path, JANDROGUARD_ROOT)} "
            f"(max {max_size}, sparse – grows on demand)\n"
        )
        proc = subprocess.run(
            [
                "hdiutil", "create",
                "-size", max_size,
                "-fs", "Case-sensitive APFS",
                "-volname", "parity-corpus-goldens",
                "-type", "SPARSE",
                image_path,
            ],
            stdin=subprocess.DEVNULL,
        )
        if proc.returncode != 0:
            sys.stderr.write(
                f"error: hdiutil create failed (exit {proc.returncode}).\n"
                f"  Confirm hdiutil is on PATH (it ships with macOS).\n"
            )
            return proc.returncode
        # hdiutil with -type SPARSE always names the resulting file
        # ``<path>.sparseimage``.  We pre-included the suffix in
        # image_path so the on-disk name matches; assert just in case.
        if not os.path.exists(image_path):
            alt = image_path + _CASE_SENSITIVE_IMAGE_SUFFIX
            if os.path.exists(alt):
                os.replace(alt, image_path)

    os.makedirs(target_dir, exist_ok=True)

    sys.stderr.write(
        f"[setup] mounting {os.path.relpath(image_path, JANDROGUARD_ROOT)} "
        f"at {os.path.relpath(target_dir, JANDROGUARD_ROOT)}\n"
    )
    proc = subprocess.run(
        [
            "hdiutil", "attach",
            "-mountpoint", target_dir,
            "-nobrowse",       # don't show the volume in Finder sidebar
            "-noverify",       # skip integrity check (large sparseimages are slow)
            image_path,
        ],
        stdin=subprocess.DEVNULL,
    )
    if proc.returncode != 0:
        sys.stderr.write(
            f"error: hdiutil attach failed (exit {proc.returncode}).\n"
            f"  Try mounting manually:\n"
            f"    hdiutil attach -mountpoint {target_dir} -nobrowse {image_path}\n"
        )
        return proc.returncode

    return 0


def _remove_if_empty(path: str) -> None:
    """Remove ``path`` (and any now-empty parent dirs up to the goldens
    root) when it is an empty directory.  Used to clean up after a
    failed or no-output androguard invocation so the parity test sees
    "no goldens" rather than an empty subdir scoring 0/0.
    """
    try:
        if os.path.isdir(path) and not os.listdir(path):
            os.rmdir(path)
    except OSError:
        pass  # best-effort; leave the dir alone if anything goes wrong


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
    parser.add_argument("--case-sensitive", action="store_true",
                        help="On macOS, auto-create + mount a case-sensitive APFS "
                             "sparseimage at --outputs so d8 / desugar's case-distinct "
                             "class names don't collapse into one file.  Required for "
                             "the full TestAPK corpus golden tree but NOT for the small "
                             "in-tree fixtures (the committed `decompile-golden/` "
                             "directory must stay a regular dir).")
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

    # macOS: when explicitly requested via --case-sensitive, ensure the
    # goldens land on a case-sensitive APFS volume so d8/desugar's
    # case-distinct class names (e.g. j$/util/stream/n4 vs N4) don't
    # collapse into one file.  No-op on Linux (default filesystems are
    # case-sensitive).  Off by default because the small in-tree
    # fixtures live in a committed regular directory that must NOT be
    # turned into a mount point.
    if args.case_sensitive:
        rc = _ensure_case_sensitive_volume(args.outputs)
        if rc != 0:
            return rc
    else:
        os.makedirs(args.outputs, exist_ok=True)
    for fx in inputs:
        stem = os.path.splitext(os.path.basename(fx))[0]
        target_dir = os.path.join(args.outputs, stem)
        if args.clean and os.path.isdir(target_dir):
            shutil.rmtree(target_dir)
        elif os.path.isdir(target_dir) and os.listdir(target_dir):
            # Resume mode: a previous run already populated this APK's
            # goldens, leave it alone.  Use --clean to force a refresh
            # (or remove the per-APK subdir manually for surgical
            # regeneration).
            print(f"[skip] {os.path.basename(fx)}: goldens already present at "
                  f"{os.path.relpath(target_dir, JANDROGUARD_ROOT)}")
            continue
        os.makedirs(target_dir, exist_ok=True)

        # androguard writes into a directory of its own choosing; run it
        # in a temp dir and then sweep the .java files into our target.
        #
        # NOTE 1: androguard 4.1.x's `decompile` CLI prompts
        #   "Do you want to clean the directory <path>? (Y/N):"
        # when the output path already exists – even if it is empty.
        # ``tempfile.TemporaryDirectory()`` creates an empty directory,
        # which trips that prompt; combined with our ``stdin=DEVNULL``
        # (kept on purpose to keep the other CLI hang from coming back)
        # the prompt EOFs and androguard "Aborted!"s before doing
        # anything.  Hand it a path one level deeper that does NOT yet
        # exist so it just creates the directory without prompting.
        #
        # NOTE 2: in --case-sensitive mode we keep the tempdir on the
        # same case-sensitive volume as the goldens.  macOS' system
        # tempdir (/var/folders/...) is the host's default
        # case-insensitive APFS, so without this override androguard
        # would emit both ``Jd.java`` and ``jd.java`` into a
        # case-insensitive scratch and the second write would
        # overwrite the first BEFORE our downstream copy ran.  The
        # case-sensitive sparseimage we mount at args.outputs only
        # protects the final destination; we have to extend that
        # protection to androguard's working directory too.  In
        # default mode (small in-tree fixtures) the system tempdir is
        # fine because curated fixtures don't have case-distinct
        # class pairs.
        #
        # NOTE 3: ``ignore_cleanup_errors=True`` survives sparseimage
        # rmdir flakiness on huge GMS / lifecycle dir trees.  rmtree
        # races with APFS metadata flushes there occasionally
        # ("Directory not empty: 'gms'") even though every visible
        # entry was already deleted.  Harmless on the smaller default
        # tempdir, but no reason to keep cleanup strict.  Only set on
        # Python >= 3.10 – the kwarg doesn't exist before that and
        # passing it crashes the constructor.  Pre-3.10 hosts retain
        # the strict-cleanup behaviour; the only consequence is an
        # occasional teardown-time error on the largest fixtures.
        tmp_kwargs = {}
        if sys.version_info >= (3, 10):
            tmp_kwargs["ignore_cleanup_errors"] = True
        if args.case_sensitive:
            tmp_kwargs["dir"] = args.outputs
        with tempfile.TemporaryDirectory(**tmp_kwargs) as tmp:
            out = os.path.join(tmp, "androguard-out")
            rc = _run_androguard(fx, out)
            if rc != 0:
                sys.stderr.write(f"[fail] {os.path.basename(fx)}: androguard exit {rc}\n")
                # We pre-created target_dir above so --clean / overwrite
                # behaves consistently; remove it again on failure so the
                # parity test sees "no goldens for this APK" cleanly
                # (Files.isDirectory() would still be true for an empty
                # dir and the test would otherwise score the APK 0/0).
                _remove_if_empty(target_dir)
                continue
            collected = 0
            for root, _, files in os.walk(out):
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
                    rel = os.path.relpath(src, out)
                    dst = os.path.join(target_dir, rel)
                    os.makedirs(os.path.dirname(dst), exist_ok=True)
                    shutil.copyfile(src, dst)
                    collected += 1
            if collected == 0:
                # androguard reported success but emitted no .java files
                # (rare; some packed APKs trip it).  Same cleanup as the
                # [fail] branch so the parity test treats this APK as
                # un-measured rather than 0/0.
                sys.stderr.write(
                    f"[skip] {os.path.basename(fx)}: androguard produced no .java files\n")
                _remove_if_empty(target_dir)
                continue
            print(f"[ok]   {os.path.basename(fx)} -> {os.path.relpath(target_dir, JANDROGUARD_ROOT)}  ({collected} class file(s))")

    return 0


if __name__ == "__main__":
    raise SystemExit(main())
