# Decompile parity goldens

For every fixture under `src/test/resources/data/APK/<stem>.{dex,apk}`,
`androguard decompile` produces one `.java` file per top-level class.
We capture those files here as the byte-for-byte target JandroGuard's
own decompiler is being ported towards.

## Layout

    decompile-golden/
        Test/Test.java
        FillArrays/FillArrays.java
        ExceptionHandling/ExceptionHandling.java
        ExceptionHandling/SomeException.java
        ExceptionHandling/AnotherException.java
        ...

Each subdirectory name is the fixture stem (no extension).  The files
inside are exactly the bytes androguard wrote.

## Regenerating

When androguard is upgraded or a new fixture lands, regenerate:

    python3 scripts/parity/generate_decompile_goldens.py \
        --inputs src/test/resources/data/APK \
        --outputs src/test/resources/decompile-golden

Use `--only <filename>` to refresh just one fixture, and `--clean` to
wipe the per-fixture subdir before writing.

## Adding a new synthetic fixture

For Tier-4 (control-flow-targeted) fixtures – small hand-written
.java probes that exercise a specific DAD-pipeline shape – drop
the source under `scripts/fixtures/sources/<Name>.java` and run:

    ./scripts/fixtures/build_fixtures.sh <Name>

The script compiles the source with javac, packages it via Android
Build Tools' `d8`, drops the resulting `<Name>.dex` into
`data/APK/`, and regenerates the matching golden tree.  Once the
.dex and goldens are committed, `DecompileGoldenParityTest` picks
the case up automatically – no Java-side wiring needed.

Prereqs (PATH or env var):
* `javac` from any JDK 11+
* `d8` from Android Build Tools (or `$ANDROID_BUILD_TOOLS/d8`)
* `androguard` CLI (`pip install androguard`)

## How they're consumed

`DecompileGoldenParityTest` runs JandroGuard's `decompileClass` against
each golden and reports a per-class match percentage plus a total.
Today most cases will report ~0% match – that's expected while the DAD
pipeline is still being ported.  Track the trend:

    ./gradlew testDecompileParity

`-PdecompileGoldenStrict=true` flips it into hard-fail mode for CI once
a milestone reaches 100%.
