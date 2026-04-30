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
- Python 3.9+ if you intend to regenerate parity ground truth.

Common tasks:

```bash
# Default (fast) test suite.  Includes the in-tree decompile-parity check
# in strict mode, so any drift from androguard's golden output fails the build.
./gradlew test

# Decompile-output parity, run as its own task with verbose per-class diff.
# Pass -PdecompileGoldenStrict=false to fall back to the soft-fail mode for
# interactive debugging.
./gradlew testDecompileParity

# Analysis parity against the full TestAPK corpus (slow; opt-in).
./gradlew testParityCorpus

# Build the runnable jar.
./gradlew shadowJar
```

### Regenerating parity ground truth

The parity tests compare JandroGuard's output against JSON snapshots produced by upstream Python AndroGuard. Refresh them when upstream evolves or when the test corpus changes:

```bash
# In-tree fixtures (small, committed alongside the test classes).
python3 scripts/parity/generate_ground_truth.py

# External corpus (large, lives outside this repo).
python3 scripts/parity/generate_ground_truth.py \
    --inputs ../TestAPK \
    --outputs src/test/resources/parity-corpus \
    --skip-existing -j 8
```

`--skip-existing` resumes interrupted runs; `-j N` runs N analyses in parallel.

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

The project is held to two levels of parity:

- **Decompile output**: byte-for-byte against `androguard decompile` on the committed golden corpus (196/196 lines, 9 cases, 100% as of the last build). Enforced by `DecompileGoldenParityTest` in strict mode.
- **APK accessor surface**: `APKApiParityTest` calls every accessor registered in `APKApiRegistry` (40+ methods covering metadata, components, permissions, DEX listing, signing artifacts, file map) and asserts the result equals upstream's, normalised through SHA-256 hashes for byte-typed fields and sorted lists for sets.

Two fields are deliberately listed as JandroGuard-only or python-only and not asserted:

- The `apk` CLI emits `{"__missing_in_java__": "<name>"}` when a registered accessor isn't yet implemented on the Java side. The parity test treats this as a skip rather than a hard failure.
- Conversely, when upstream raised an exception during ground-truth capture (`{"__error__": "..."}`), the parity test skips that entry. Java is not asserted to throw the same way.

The pentest helpers (`AnalyzeAPK` shortcuts, taint analysis, manifest fuzzing) and the GUI / REPL surface are intentionally out of scope per the project charter.

## Acknowledgements

This project is a Java port of [androguard](https://github.com/androguard/androguard) (Apache 2.0) by Anthony Desnos and contributors. All design decisions, opcode tables, and structural behaviours are taken directly from upstream; any divergence is treated as a bug.
