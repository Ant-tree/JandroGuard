[English](README.md) | [한국어](README_ko.md)

# JandroGuard

A Java 11 port of the [AndroGuard](https://github.com/androguard/androguard) Python library. Same input, same output: the goal is line-for-line parity with upstream on every feature that isn't part of androguard's pentest / UI stack.

## What this is

- A static-analysis library for Android `.apk` / `.dex` / `.aab` artifacts.
- A 1:1 port of androguard's analysis primitives (APK metadata, AXML / ARSC parsing, DEX disassembly, call graph, DAD decompiler) into Java.
- A CLI bundle that mirrors `androguard`'s subcommand surface plus a comprehensive `apk` command that exposes the entire APK accessor surface as JSON in a single invocation.

## What this is not

- Not a fork. JandroGuard is a separate implementation, not a wrapper around upstream.
- Not a tooling port. The interactive REPL (`androguard analyze`), the GUI, and the pentest helpers were intentionally left out.

## Quick start (CLI)

Build the runnable, self-contained jar:

```
./gradlew shadowJar
```

The output is `build/libs/JandroGuard-0.1.0-all.jar`. Subcommands available today:

| Subcommand    | Mirrors python              | Description                                                                                  |
| ------------- | --------------------------- | -------------------------------------------------------------------------------------------- |
| `apk`         | (JandroGuard extension)     | Dump every public APK accessor as JSON; supports `--method NAME` for single-method extraction. |
| `apkid`       | `androguard apkid`          | Print `[package, versionCode, versionName, label]` per APK.                                  |
| `arsc`        | `androguard arsc`           | Decode `resources.arsc` directly or from an APK; resolve a single id with `--id 0x7f...`.     |
| `axml`        | `androguard axml`           | Decode the binary AndroidManifest.xml back to text.                                          |
| `cg`          | `androguard cg`             | Build and export a call graph (GML / GEXF / GraphML / DOT).                                  |
| `decompile`   | `androguard decompile`      | Decompile classes to Java source via the DAD pipeline port.                                  |
| `disassemble` | (subset of upstream)        | Print Dalvik bytecode for selected classes / methods.                                        |
| `sign`        | `androguard sign`           | Print APK signing details (V1 / V2 / V3 / V3.1, certificates, public keys).                  |

Examples:

```bash
# Everything the APK class exposes, as one JSON document.
java -jar JandroGuard-0.1.0-all.jar apk app.apk

# A single accessor (snake_case or camelCase both work).
java -jar JandroGuard-0.1.0-all.jar apk app.apk --method get_app_name

# androguard-compatible apkid output (with the resolved app label appended).
java -jar JandroGuard-0.1.0-all.jar apkid app.apk

# Resolve one resource id back to its localized string.
java -jar JandroGuard-0.1.0-all.jar arsc app.apk --id 0x7f110001

# Export a deterministic call graph in androguard byte-for-byte format.
java -jar JandroGuard-0.1.0-all.jar cg app.apk -o callgraph.gml --canonical

# Print the decoded AndroidManifest.xml.
java -jar JandroGuard-0.1.0-all.jar axml app.apk
```

`apk --list-methods` prints the registered (snake_case → camelCase) method map so the CLI surface is discoverable without reading source.

## Library usage

Add the standard jar (without bundled dependencies) to your project:

```groovy
dependencies {
    implementation files('libs/JandroGuard-0.1.0.jar')
    // ... when published to a Maven repo:
    // implementation 'com.jandroguard:JandroGuard:0.1.0'
}
```

Programmatic example:

```java
import com.jandroguard.JandroGuard;
import com.jandroguard.core.analysis.ClassAnalysis;
import com.jandroguard.core.analysis.MethodAnalysis;
import java.nio.file.Path;

public class Demo {
    public static void main(String[] args) throws Exception {
        JandroGuard jg = JandroGuard.fromAPK(Path.of("app.apk"));

        // APK-level metadata (mirrors androguard's APK class one-to-one).
        String label = jg.getAPK().getAppName();
        String pkg   = jg.getAPK().getPackage();

        // Per-class / per-method analysis.
        for (ClassAnalysis cls : jg.getClasses()) {
            if (cls.isExternal()) continue;
            for (MethodAnalysis ma : cls.getMethods()) {
                System.out.println(ma.getName());
            }
        }

        // Decompile a class to Java source via the DAD pipeline port.
        ClassAnalysis first = jg.getClasses().iterator().next();
        String source = jg.decompileClass(first);
    }
}
```

`JandroGuard` also exposes `fromDEX(Path)`, `decompileMethod(MethodAnalysis)`, `exportCallGraph(...)`, and the analysis facade via `getAnalysis()`. See the source javadoc for the full list.

## Build and test from source

Requirements:

- JDK 11 or newer.
- Gradle 8.10 — the `./gradlew` wrapper auto-downloads it.
- Python 3.9+ if you intend to regenerate parity ground truth or the
  Tier 2.B corpus decompile goldens.
- macOS users: `hdiutil` (built-in) for the case-sensitive APFS image
  the corpus golden generator auto-mounts; see "Regenerating the
  on-disk corpus goldens" below.

### Default suite

```bash
./gradlew test
```

Fast (sub-minute) safety net.  Runs everything that doesn't depend on
an external corpus or on multi-GB on-disk goldens:

- analysis parity on the small in-tree fixtures (`PythonParityTest`,
  `APKApiParityTest`),
- strict-mode decompile golden parity on the committed
  `decompile-golden/` fixtures (`DecompileGoldenParityTest`).

Anything that walks the full external `TestAPK` corpus, the on-disk
corpus goldens, or the single-class diagnostic dumps is opt-in via its
own task – see below.

### Verification tasks (opt-in, slow)

```bash
# Analysis parity against every APK in ../TestAPK.  Loads each fixture
# once and shares it across the seven parameterised assertions, so the
# JVM heap holds the entire corpus at once – currently 12g suffices for
# the 20-APK reference set.
./gradlew testParityCorpus

# Decompile golden parity (small in-tree fixtures), with the per-class
# diff dumped to stdout.  Strict-by-default; pass
# -PdecompileGoldenStrict=false to switch to soft-fail mode while
# iterating on a regression.
./gradlew testDecompileParity

# Tier-1 dad/ pipeline crash gate.  Walks every APK in TestAPK,
# decompiles every internal class, fails the build on any new
# top-level Throwable or method-level swallowed-WARN.
./gradlew testDecompileCrashCorpus

# Tier-2.A silent-failure baseline.  Walks the same corpus, calls
# decompileMethod on every concrete internal method, prints empty /
# trivial body counts plus the line-count distribution.  Always passes
# – read the run output as the baseline.
./gradlew testDecompileBodyDensityCorpus

# Tier-2.B line-parity baseline.  Line-diffs every class JG decompiles
# against the matching androguard golden in `parity-corpus-goldens/`.
# Needs `regenerateCorpusGoldens` to have populated the goldens first;
# the test skips APKs whose goldens are missing.  Always passes – the
# matched/expected % is the headline parity number.
./gradlew testDecompileLineParityCorpus

# Single-class decompile diagnostics: dump JG output for one class, or
# show the missing/extra-line diff for one class.  Skips when neither
# property is set (so a bare run stays green).  See the per-mode
# invocation recipes below.
./gradlew testDecompileDiagnostics

# Build the runnable, self-contained jar.
./gradlew shadowJar
```

The four corpus tests (Tier 1 / 2.A / 2.B / `testParityCorpus`) share
the following system-property knobs, forwarded from the launcher to
the forked test JVM:

| Knob                          | Default                 | Effect                                               |
| ----------------------------- | ----------------------- | ---------------------------------------------------- |
| `-DcorpusApkDir=/path`        | `../TestAPK`            | Directory holding the corpus APKs.                   |
| `-DcorpusApkLimit=N`          | unlimited               | Walk only the first N APKs (sorted).                 |
| `-DcorpusApkTimeoutMin=N`     | 5 (Tier 1/2.A) / 15 (Tier 2.B) | Per-APK timeout in minutes.                   |
| `-DcorpusGoldenDir=/path`     | `parity-corpus-goldens` | Where Tier 2.B reads on-disk goldens.                |
| `-DcorpusWorstN=N`            | 20                      | Worst-matching class count printed by Tier 2.B.      |

### Regenerating the on-disk corpus goldens (Tier 2.B prerequisite)

`testDecompileLineParityCorpus` reads per-class `.java` files generated by
`androguard decompile` for every APK in the corpus.  These goldens are
multi-GB in aggregate so we never commit them; regenerate on demand:

```bash
./gradlew regenerateCorpusGoldens
```

The script writes into `parity-corpus-goldens/` (top-level, gitignored).
On macOS it auto-creates a case-sensitive APFS sparseimage
(`parity-corpus-goldens.sparseimage`) and mounts it at the same path,
so d8 / desugar's case-distinct class names (e.g.
`Lj$/util/stream/n4;` vs `Lj$/util/stream/N4;`) don't collapse into one
file on the host's default case-insensitive APFS.  A full regeneration
on the 20-APK reference set takes ~3 hours wall.  After a reboot the
mount goes away – re-run the task to re-mount, or attach manually:

```bash
hdiutil attach -mountpoint parity-corpus-goldens -nobrowse \
    parity-corpus-goldens.sparseimage
```

On Linux the case-insensitivity workaround is unnecessary and the
script just makes a regular directory.

### Single-class diagnostics

When `testDecompileLineParityCorpus`'s worst-N output flags a specific class,
inspect just that class without re-running the whole corpus:

```bash
# Print JG's decompile output for one class (no golden lookup).
./gradlew testDecompileDiagnostics \
    -DcorpusDiagnosticsApk=../TestAPK/app.apk \
    -DcorpusDumpJgClass='Lcom/foo/Bar;'

# Print the missing/extra-line diff for one class against its golden.
./gradlew testDecompileDiagnostics \
    -DcorpusDiagnosticsApk=../TestAPK/app.apk \
    -DcorpusDiffClass='Lcom/foo/Bar;'
```

Both modes `Assumptions.abort` when their property is unset, so a bare
`./gradlew testDecompileDiagnostics` invocation stays green.

### Regenerating analysis parity ground truth

The analysis parity tests compare JandroGuard against JSON snapshots
produced by upstream Python AndroGuard.  Refresh them when upstream
evolves or when the test corpus changes:

```bash
# In-tree fixtures (small, committed alongside the test classes).
python3 scripts/parity/generate_ground_truth.py

# External corpus (large, lives outside this repo).
python3 scripts/parity/generate_ground_truth.py \
    --inputs ../TestAPK \
    --outputs src/test/resources/parity-corpus \
    --skip-existing -j 8
```

`--skip-existing` resumes interrupted runs; `-j N` runs N analyses in
parallel.

## Project layout

```
JandroGuard/
├── src/
│   ├── main/java/com/jandroguard/
│   │   ├── JandroGuard.java            # Library facade.
│   │   ├── cli/                        # Subcommand implementations.
│   │   ├── core/
│   │   │   ├── apk/                    # APK / AAB container parsing.
│   │   │   │   └── APKApiRegistry      # Shared python ↔ java method map.
│   │   │   ├── analysis/               # Class / method / xref analysis.
│   │   │   ├── axml/                   # Binary XML + ARSC string pools.
│   │   │   └── dex/                    # DEX file format.
│   │   ├── decompiler/dad/             # 1:1 port of androguard's DAD decompiler.
│   │   └── export/                     # Call-graph export (GML / GEXF / DOT).
│   └── test/                           # JUnit 5 tests + parity ground truth.
└── scripts/parity/                     # Python ground-truth generator.
```

## Parity guarantees and known divergences

The project is held to parity at two scales – small in-tree fixtures
(strict, gating the default suite) and the full external `TestAPK`
corpus (baseline-tracking, opt-in via the verification tasks).

**Strict (default suite, fail-on-drift):**

- **Decompile output, in-tree fixtures**: byte-for-byte against
  `androguard decompile` on the committed golden corpus (215/215 lines
  across 10 fixtures, 100% as of the last build).  Enforced by
  `DecompileGoldenParityTest` in strict mode.
- **APK accessor surface**: `APKApiParityTest` calls every accessor
  registered in `APKApiRegistry` (40+ methods covering metadata,
  components, permissions, DEX listing, signing artifacts, file map)
  and asserts the result equals upstream's, normalised through SHA-256
  hashes for byte-typed fields and sorted lists for sets.

**Baseline-tracking (corpus tests, opt-in):**

- **Tier 1 — `testDecompileCrashCorpus`**: hard-fail gate.
  Decompiles every internal class in every `TestAPK` APK and rejects
  the build on any new top-level Throwable or method-level
  swallowed-WARN.  Currently at 0 / 0 / 0 across 20 APKs / ~250 k
  classes.
- **Tier 2.A — `testDecompileBodyDensityCorpus`**: silent-failure baseline.
  Walks the same corpus, checks every concrete method's decompile
  output for empty / trivial bodies and tracks the line-count
  distribution.  Always passes; the printed numbers are the gauge.
  Reference baseline (1.64 M concrete methods): 0 empty / 0 trivial
  / median 6 lines / avg 11.3 lines per method.
- **Tier 2.B — `testDecompileLineParityCorpus`**: line-parity baseline.
  Multiset line-overlap diff against on-disk androguard goldens
  (regenerated on demand via `regenerateCorpusGoldens`).  Always
  passes; the matched/expected % is the headline parity number.

**Two fields deliberately listed as JandroGuard-only or python-only**
and not asserted:

- The `apk` CLI emits `{"__missing_in_java__": "<name>"}` when a
  registered accessor isn't yet implemented on the Java side. The
  parity test treats this as a skip rather than a hard failure.
- Conversely, when upstream raised an exception during ground-truth
  capture (`{"__error__": "..."}`), the parity test skips that entry.
  Java is not asserted to throw the same way.

The pentest helpers (`AnalyzeAPK` shortcuts, taint analysis, manifest
fuzzing) and the GUI / REPL surface are intentionally out of scope per
the project charter.

## Acknowledgements

This project is a Java port of [androguard](https://github.com/androguard/androguard) (Apache 2.0) by Anthony Desnos and contributors. All design decisions, opcode tables, and structural behaviours are taken directly from upstream; any divergence is treated as a bug.
