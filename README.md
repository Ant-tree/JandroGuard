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
  Reference baseline (11-APK / ~100 k classes / ~8.36 M expected
  lines): **~99.1 %** matched, 86,000+ classes (85 %+) at 100 %
  match.  Toggle `-DparityNormaliseSwitchTable=true`,
  `-DparityNormaliseNativeDecl=true`, `-DparityNormaliseNullValue=true`
  to attribute residual mismatch to documented upstream-divergence
  clusters; toggle `-DparityNormaliseVars=true` / `Indent=true` for
  register-rename / nesting-depth noise (rarely useful since
  `BasicReachDef` keys params by register int, `CatchBlock` captures
  the move-exception ins before popping it, and F21h preserves
  64-bit literals).

**Two fields deliberately listed as JandroGuard-only or python-only**
and not asserted:

- The `apk` CLI emits `{"__missing_in_java__": "<name>"}` when a
  registered accessor isn't yet implemented on the Java side. The
  parity test treats this as a skip rather than a hard failure.
- Conversely, when upstream raised an exception during ground-truth
  capture (`{"__error__": "..."}`), the parity test skips that entry.
  Java is not asserted to throw the same way.

### Deliberate divergences favoring parity over semantic correctness

The following internal behaviours are upstream quirks JandroGuard
mirrors on purpose so the goldens stay byte-for-byte aligned.  Each
one is semantically less precise than what dalvik / dex actually
specifies; tracked here so they can be lifted later as separate
"fix-forward" patches (and proposed back to upstream).

| # | Item | Location | upstream / spec gap | Cost |
|---|------|----------|---------------------|------|
| 1 | DEX `encoded_value` sign-extension | `core/dex/EncodedValue.java` | DEX spec: little-endian + sign-extend from high-byte MSB.  androguard 4.x reads them as unsigned. | `static final int X = -1;` decompiles as a large positive integer.  Intentionally matched. |
| 2 | `var_map` loose key typing | `decompiler/dad/instruction/IRForm.java` | Python downstream uses both `int` register IDs and `str` tmp names as keys against the same map. | Mirrored as `Map<Object, IRForm>`, giving up Java's static type safety.  Cosmetic / refactorable; no semantic loss. |
| 3 | tmp-variable null sentinel after `splitVariables` | `decompiler/dad/decompile/DvMethod.java` | Python re-binds non-int tmp variables in `var_to_name` to `var.upper()`. | We put `null` under the same key as a sentinel.  Equivalent behaviour, but Java-side debug output is less informative. |
| 4 | Variable type-inference miscarry | `decompiler/dad/instruction/Variable.java` (`type` propagation across register reuse) | When a register is reused across instructions with different declared types, upstream's `Variable.set_type` last-writer-wins picks whichever happened to fire last in the iteration order.  The result is the literal Java `String v = new StringBuilder();` / `int v = new StringBuilder();` / `catch (java.util.concurrent.locks.ReentrantLock v)` patterns that show up in big classes like `Le/w/h/b/l0;` (43 + 14 SB-mismatches in 3591 lines), `Lflipboard/service/b7;` (9 SB→String), `Lcom/google/android/gms/internal/ads/bg;` (25 catch + 5 SB mismatches).  Not valid Java – a real round-trip refuses to compile. | JG mirrors the upstream behaviour byte-for-byte so the parity goldens stay aligned.  Lifting it requires either a proper SSA-aware type lattice (each version of a register tracks its own type) or a per-instruction type-rebind right before the writer pass; both are larger structural changes than the other entries.  Tracked as a follow-up; flagged here so users of the source output don't trust the declared types blindly. |

### Deliberate enhancements over upstream

A handful of internal behaviours are intentionally MORE precise than
androguard 4.x.  Each one was measured to cost negligible line-parity
on the corpus (≪ 0.05 % global, 645 lines on 8.36 M across the 11-APK
reference set) while restoring fidelity to the dalvik / dex spec.

| # | Item | Location | upstream behaviour | JG behaviour |
|---|------|----------|--------------------|--------------|
| 1 | `filled-new-array/range` (F3rc) used-vars set | `decompiler/dad/instruction/FilledArrayExpression.java` | Keeps only boundary `[c, n]` in the IR's `args`.  DCE strips every const-string feeding the middle of the range and emits an empty `new String[] {}` literal. | `getUsedVars` expands the range to `c..n-1` so the const-string defs stay live and the array literal renders with its real contents.  Synthetic fixture 41/41 (100 %) match. |
| 2 | DAD control-flow structuring termination | `decompiler/dad/control/ControlFlow.java` (graph) + `decompiler/dad/writer/Writer.java` visitNode guard, line 265-268 | On certain method shapes (single-statement loop bodies feeding an unconditional `return`, deeply-nested if-else inside try-catch) upstream's `visit_node` skips the `visited_nodes` check for any return-typed node so every return path gets emitted.  When a `LoopBlock` inherits `is_return` (e.g. an obfuscated `while(true) { return X; }` whose body is the single return block), that bypass becomes infinite recursion: `visit_loop_node → visit_node → visit_loop_node`.  The writer keeps re-emitting the body inside an ever-deeper `while(true)` chain, blowing the method up to 8000+ lines for a one-liner.  Known instances: `Ljg/c;` (47/8333 match), `Lcom/facebook/stetho/common/Util;` (147/15064 match – the same pattern fires on three sibling methods `awaitUninterruptibly`, `getUninterruptibly(Future)`, `joinUninterruptibly`, each blowing up to ≈ 4977 lines inside the one class), `Le/h/b/e/i0/a;` (251 missing / 66 extra), `Le/w/h/b/v$b;` (140 missing / 1 extra), `Le/q/a/j/i/e;` (201 missing / 1 extra). | `Writer.visitNode` adds an `instanceof LoopBlock` clause to the visited-check exemption: return-typed `BasicBlock`s still get re-emitted (multiple return paths through one method work), but `LoopBlock`s always cycle-break on re-visit.  The structuring pass terminates cleanly and JG emits the same method in its natural (3-50 lines) form.  The cost is that any worst-N corpus class hit by upstream's blow-up looks like a low match% in our line-parity baseline – the missing lines are upstream's noise, not ours. |
| 3 | `Interval.computeEnd` deterministic latch choice | `decompiler/dad/Interval.java` | Iterates the interval's `content` set in hash-bucket order and overwrites `self.end` on every node that has an out-of-interval successor – last winner wins.  Outcome depends on `PYTHONHASHSEED`, so the same DEX can flip a `do { … } while (cond)` into an endless `while(true) { … }` between runs.  Upstream happens to land on the natural `CondBlock` latch most of the time but not always. | Pick the end node deterministically: prefer the highest-num node whose `type.is_cond` is true (the natural latch for `do-while` / `posttest` loops), else the highest-num node with any external successor.  Identical iteration result across runs and platforms; recovers the `do { … } while (cond)` form upstream's writer needs for `posttest` classification. |
| 4 | Enum switch-table array-store emit | `decompiler/dad/writer/Writer.java` (ArrayStoreInstruction path) | The static initializer that `javac` generates for `switch (enum)` writes the ordinal-to-case-number map into a per-class `int[]` field.  Upstream renders each `aput` as `Enum.VALUE.ordinal()[int v_reg] = N;` – the array, index, and stored value are scrambled so the result is not valid Java (you cannot subscript a method call's return value with an `[int reg]` literal).  Known instances in the 11-APK reference corpus include 20+ classes in the `Lcom/google/protobuf/u$a;`, `Lcom/google/android/gms/internal/measurement/x1;`, `Lcom/google/android/gms/internal/ads/cr;` clusters. | Emits the spec-correct `arr[Enum.VALUE.ordinal()] = N;` form – valid Java that recompiles to the same DEX.  Cost: every affected static initializer mismatches upstream line-for-line, dragging the worst-N corpus classes down to 30-50 % match.  Pass `-DparityNormaliseSwitchTable=true` to the corpus baseline test to collapse the two representations to a canonical key before the multiset diff (handy for quantifying ROI without rewriting the writer). |
| 5 | Native method declaration signature emit | `decompiler/dad/writer/Writer.java` (method-prototype emit path) | Renders every `native` method with an *empty* parameter list — `public static final native void foo();` — even though the underlying `proto_id` carries real arguments.  The result fails to compile (`native` methods must declare both arguments and a return type) and silently loses the JNI binding signature for SWIG-generated wrappers like `Lcom/frostwire/jlibtorrent/swig/libtorrent_jni;` (2475-line single divergence on the corpus, dominating the top-impact list at 61.89 % match). | Emits the spec-correct full signature: `public static final native void foo(long p1, com.frostwire.jlibtorrent.swig.X p2);`.  Cost: every native method line mismatches upstream (one full library = thousands of lines), but the resulting source is valid Java that recompiles to the same DEX.  Pass `-DparityNormaliseNativeDecl=true` to collapse the two representations to a canonical key during the corpus diff so the ROI doesn't drown the headline parity number. |
| 6 | Nullable static-field init value emit | `decompiler/dad/decompile/DvClass.java` (static-value emit path) | Renders a reference-typed static field whose DEX-stored init value is null as `… = None;` — the Python source-language `None` literal leaks straight into the Java output.  Not valid Java; trips up any tool that round-trips the source.  The same field is repeated hundreds of times per real-world APK (every nullable static array / cache / tag table), so the cluster's footprint is spread across the long-tail rather than concentrated in any one class.  `com.apkpure.aegon.apk` alone shows 1,001 `= None;` lines; 11-APK corpus estimate 5,000-15,000 lines. | Emits the spec-correct `= null;`.  Same cosmetic vs parity trade-off as the other entries — every affected line mismatches upstream and drags the headline number down even though the JG output is the one that compiles.  Pass `-DparityNormaliseNullValue=true` to collapse `None`/`null` to a canonical key in the corpus diff. |

The pentest helpers (`AnalyzeAPK` shortcuts, taint analysis, manifest
fuzzing) and the GUI / REPL surface are intentionally out of scope per
the project charter.

## Acknowledgements

This project is a Java port of [androguard](https://github.com/androguard/androguard) (Apache 2.0) by Anthony Desnos and contributors. All design decisions, opcode tables, and structural behaviours are taken directly from upstream; any divergence is treated as a bug.
