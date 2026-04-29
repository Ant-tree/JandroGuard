# Parity corpus ground truth

This directory holds the Python-AndroGuard ground-truth JSON for the large
external APK corpus.  Each file is the deterministic structural snapshot of
exactly one APK and is consumed by `PythonCorpusParityTest` when you run
`./gradlew testParityCorpus`.

## Where the APKs live

By default the test loads APKs from `../TestAPK` (relative to the
`JandroGuard` module).  Override with:

    ./gradlew testParityCorpus -DparityCorpusApkDir=/absolute/path/to/apks

## Regenerating

The JSON files are reproducible from any APK / DEX in the corpus.  Run:

    python3 scripts/parity/generate_ground_truth.py \
        --inputs ../TestAPK \
        --outputs src/test/resources/parity-corpus \
        --skip-existing -j 8

Requires Python 3.9+ and the upstream `androguard` package; the generator
script prints install hints if either is missing.  Use `--only <filename>`
to refresh just one APK after a fixture change.

## Why it lives here (and not next to the APKs)

The JSON is small, deterministic, and ideal for diffing — committing it
under `src/test/resources/` means a regression that flips one byte will
show up the next time anyone runs the corpus suite, regardless of whether
the contributor has the binary APKs locally.


# cg parity 비교
이렇게 비교하지 않으면 정렬 순서 때문에 diff가 크게 달라진다.
## 1) androguard 출력 -> canonical 정렬
```bash
androguard cg src/test/resources/data/APK/TestActivity.apk
python3 scripts/parity/canonicalize_gml.py callgraph.gml > a.gml
```

## 2) JandroGuard도 canonical 모드로 출력
```bash
java -jar build/libs/JandroGuard-0.1.0-all.jar cg src/test/resources/data/APK/TestActivity.apk \
--canonical -o b.gml
```

## 3) 이제 byte-for-byte diff가 가능
```bash
diff a.gml b.gml
```