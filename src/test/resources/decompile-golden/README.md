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

## How they're consumed

`DecompileGoldenParityTest` runs JandroGuard's `decompileClass` against
each golden and reports a per-class match percentage plus a total.
Today most cases will report ~0% match – that's expected while the DAD
pipeline is still being ported.  Track the trend:

    ./gradlew testDecompileParity

`-PdecompileGoldenStrict=true` flips it into hard-fail mode for CI once
a milestone reaches 100%.
