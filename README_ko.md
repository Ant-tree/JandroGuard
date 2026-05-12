[English](README.md) | [한국어](README_ko.md)

# JandroGuard

[AndroGuard](https://github.com/androguard/androguard) 의 Java 11 포트입니다. 

같은 입력을 넣으면 같은 출력이 나오는 것 — androguard 의 pentest / UI 스택을 빼고 나머지 기능 전체에서 upstream 과 라인 단위로 똑같이 맞추는 게 목표입니다.

## 프로젝트 개요

- Android `.apk` / `.dex` / `.aab` 파일을 정적 분석하는 라이브러리.
- androguard 의 분석 primitive — APK 메타데이터, AXML / ARSC 파싱, DEX 디스어셈블리, 콜 그래프, DAD 디컴파일러 — 를 Java 로 그대로 옮긴 것.
- `androguard` 의 서브커맨드를 동일하게 따라가는 CLI 번들. 추가로 모든 APK accessor 를 한 번의 호출로 JSON 으로 뽑는 `apk` 명령.

## 다루지 않는 것

- 포크가 아닙니다. upstream 을 감싸는 wrapper 가 아니라 처음부터 새로 짠 별도 구현입니다.
- 도구 포트도 아닙니다. 대화형 REPL (`androguard analyze`), GUI, pentest 헬퍼는 일부러 빼두었습니다.

## 빠른 시작 (CLI)

실행 가능한 self-contained jar 부터 빌드합니다:

```
./gradlew shadowJar
```

결과물이 `build/libs/JandroGuard-[VERSION]-all.jar` 에 떨어집니다. 지원하는 서브커맨드:

| 서브커맨드         | python 매칭              | 설명                                                                          |
|---------------|------------------------|-----------------------------------------------------------------------------|
| `apk`         | (JandroGuard 확장)       | 모든 public APK accessor 를 JSON 으로 dump. `--method NAME` 으로 단일 메서드만 뽑는 것도 가능. |
| `apkid`       | `androguard apkid`     | APK 당 `[package, versionCode, versionName, label]` 출력.                      |
| `arsc`        | `androguard arsc`      | `resources.arsc` 를 직접 또는 APK 안에서 디코드. `--id 0x7f...` 로 단일 id 만 해석할 수도 있음.   |
| `axml`        | `androguard axml`      | 바이너리 AndroidManifest.xml 을 텍스트로 디코드.                                        |
| `cg`          | `androguard cg`        | 콜 그래프를 만들어 GML / GEXF / GraphML / DOT 으로 export.                            |
| `decompile`   | `androguard decompile` | DAD 파이프라인 포트로 클래스를 Java 소스로 디컴파일.                                           |
| `disassemble` | (upstream 의 일부)        | 선택한 클래스 / 메서드의 Dalvik 바이트코드 출력.                                             |
| `sign`        | `androguard sign`      | APK signing 정보 (V1 / V2 / V3 / V3.1, 인증서, 공개키) 출력.                          |

예시:

```bash
# APK 클래스가 노출하는 모든 accessor 를 한 JSON 문서로 dump.
java -jar JandroGuard-0.1.0-all.jar apk app.apk

# 단일 accessor 만 (snake_case 와 camelCase 둘 다 됩니다).
java -jar JandroGuard-0.1.0-all.jar apk app.apk --method get_app_name

# androguard 와 호환되는 apkid 출력 (해석된 앱 라벨까지 붙임).
java -jar JandroGuard-0.1.0-all.jar apkid app.apk

# 리소스 id 하나를 로컬라이즈된 문자열로 해석.
java -jar JandroGuard-0.1.0-all.jar arsc app.apk --id 0x7f110001

# androguard 와 byte-for-byte 일치하는 결정론적 콜 그래프 export.
java -jar JandroGuard-0.1.0-all.jar cg app.apk -o callgraph.gml --canonical

# 디코드된 AndroidManifest.xml 출력.
java -jar JandroGuard-0.1.0-all.jar axml app.apk
```

`apk --list-methods` 를 통해 등록된 (snake_case → camelCase) 메서드 맵을 출력할 수 있습니다.

## 라이브러리 사용

번들 의존성 없는 일반 jar 를 프로젝트에 끌어옵니다:

```groovy
dependencies {
    implementation files('libs/JandroGuard-0.1.0.jar')
    // ... Maven repo 에 publish 된 경우:
    // implementation 'com.jandroguard:JandroGuard:0.1.0'
}
```

코드 예시:

```java
import com.jandroguard.JandroGuard;
import com.jandroguard.core.analysis.ClassAnalysis;
import com.jandroguard.core.analysis.MethodAnalysis;
import java.nio.file.Path;

public class Demo {
    public static void main(String[] args) throws Exception {
        JandroGuard jg = JandroGuard.fromAPK(Path.of("app.apk"));

        // APK 레벨 메타데이터 (androguard 의 APK 클래스와 1:1 매칭).
        String label = jg.getAPK().getAppName();
        String pkg   = jg.getAPK().getPackage();

        // 클래스 / 메서드 단위 분석.
        for (ClassAnalysis cls : jg.getClasses()) {
            if (cls.isExternal()) continue;
            for (MethodAnalysis ma : cls.getMethods()) {
                System.out.println(ma.getName());
            }
        }

        // DAD 파이프라인 포트로 클래스를 Java 소스로 디컴파일.
        ClassAnalysis first = jg.getClasses().iterator().next();
        String source = jg.decompileClass(first);
    }
}
```

`JandroGuard` 에는 `fromDEX(Path)`, `decompileMethod(MethodAnalysis)`, `exportCallGraph(...)`, `getAnalysis()` 를 통한 분석 facade 도 있습니다. 전체 목록은 소스 javadoc 에서 확인하세요.

## 소스에서 빌드와 테스트

요구사항:

- JDK 11 이상.
- Gradle 8.10 — `./gradlew` wrapper
- Python 3.9+ — (TEST) parity ground truth 나 Tier 2.B corpus decompile golden 을 다시 만들 일이 있을 때 필요.
- macOS 사용자: corpus golden generator 가 자동으로 마운트하는 case-sensitive APFS 이미지 때문에 `hdiutil` (내장) 이 필요합니다. 자세한 건 아래 "On-disk corpus golden 재생성" 참고.

### 기본 스위트

```bash
./gradlew test
```

빠른 (1분 이내) 안전망. 외부 corpus 나 multi-GB on-disk golden 이 필요하지 않은 검사를 모두 돌립니다:

- 작은 in-tree fixture 에 대한 분석 parity (`PythonParityTest`, `APKApiParityTest`)
- commit 된 `decompile-golden/` fixture 에 대한 strict 모드 decompile golden parity (`DecompileGoldenParityTest`)

외부 `TestAPK` corpus 전체를 도는 작업, on-disk corpus golden 을 쓰는 작업, 단일 클래스 진단 dump — 이런 무거운 것들은 모두 별도 task 로 opt-in 입니다. 아래 참고.

### Verification task (opt-in, 느림)

> *Corpus postfix의 test는 비용이 매우 큼

```bash
# ../TestAPK 의 모든 APK 에 대한 분석 parity. 각 fixture 를 한 번만 로드해서
# 7개의 parameterized assertion 이 공유하므로, JVM 힙이 corpus 전체를 동시에
# 들고 있어야 함 — 현재 20 APK 참조 셋이면 12g 로 충분.
./gradlew testParityCorpus

# 작은 in-tree fixture 에 대한 decompile golden parity. per-class diff 를 stdout
# 으로 dump. 기본은 strict; 회귀를 디버깅할 때만 -PdecompileGoldenStrict=false
# 로 soft-fail 모드로 전환.
./gradlew testDecompileParity

# Tier-1 dad/ 파이프라인 crash gate. TestAPK 의 모든 APK 를 돌며 모든 internal
# 클래스를 decompile 하고, top-level Throwable 이나 method-level swallowed-WARN
# 이 새로 생기면 빌드를 깨뜨림.
./gradlew testDecompileCrashCorpus

# Tier-2.A silent-failure baseline. 같은 corpus 를 돌며 모든 concrete internal
# 메서드에 decompileMethod 를 호출하고, 빈 / trivial body 카운트 + 라인 분포를
# 출력. 항상 통과 — 출력 자체가 baseline.
./gradlew testDecompileBodyDensityCorpus

# Tier-2.B line-parity baseline. JG 가 디컴파일한 각 클래스를
# `parity-corpus-goldens/` 의 매칭 androguard golden 과 line-diff. golden 은
# `regenerateCorpusGoldens` 로 미리 채워둬야 하고, golden 없는 APK 는 skip.
# 항상 통과 — matched/expected % 가 헤드라인 parity 수치.
./gradlew testDecompileLineParityCorpus

# 단일 클래스 decompile 진단. 한 클래스의 JG 출력 dump 또는 missing/extra-line
# diff. 두 property 모두 안 주면 skip 처리되어 옵션 없는 호출은 녹색 유지.
# 모드별 호출은 아래 참고.
./gradlew testDecompileDiagnostics

# 실행 가능한 self-contained jar 빌드.
./gradlew shadowJar
```

corpus test 4개 (Tier 1 / 2.A / 2.B / `testParityCorpus`) 는 launcher 에서 forked test JVM 으로 전달되는 다음 system property 다이얼을 공유합니다:

| 다이얼                        | 기본값                          | 효과                                         |
| ----------------------------- | ------------------------------- | -------------------------------------------- |
| `-DcorpusApkDir=/path`        | `../TestAPK`                    | corpus APK 가 있는 디렉터리.                  |
| `-DcorpusApkLimit=N`          | 무제한                          | 정렬 순서 첫 N 개 APK 만.                     |
| `-DcorpusApkTimeoutMin=N`     | 5 (Tier 1/2.A) / 15 (Tier 2.B)  | APK 당 timeout (분).                          |
| `-DcorpusGoldenDir=/path`     | `parity-corpus-goldens`         | Tier 2.B 가 읽을 on-disk golden 위치.         |
| `-DcorpusWorstN=N`            | 20                              | Tier 2.B 가 출력하는 worst-matching 클래스 수. |

### On-disk corpus golden 재생성 (Tier 2.B 사전조건)

`testDecompileLineParityCorpus` 가 읽는 per-class `.java` 파일은 corpus 의 각 APK 에 대해 `androguard decompile` 이 만든 출력입니다. 합치면 multi-GB 에 달해 commit 하지 않고 필요할 때마다 다시 만듭니다:

```bash
./gradlew regenerateCorpusGoldens
```

스크립트가 결과를 `parity-corpus-goldens/` (최상위, gitignore) 에 씁니다. macOS 에서는 case-sensitive APFS sparseimage (`parity-corpus-goldens.sparseimage`) 를 자동으로 만들고 같은 경로에 mount 합니다. 그래야 d8 / desugar 가 만든 case-distinct 클래스 이름 (예: `Lj$/util/stream/n4;` 와 `Lj$/util/stream/N4;`) 이 host 의 기본 case-insensitive APFS 에서 같은 파일로 뭉개지지 않습니다. 20 APK 참조 셋 전체를 다시 만들면 wall-time 약 3시간. 재부팅 후 mount 가 풀리면 task 를 다시 돌리는 것만으로도 re-mount 되고, 수동 attach 도 가능합니다:

```bash
hdiutil attach -mountpoint parity-corpus-goldens -nobrowse \
    parity-corpus-goldens.sparseimage
```

Linux 에서는 case-insensitive 우회가 필요 없어서 스크립트가 그냥 일반 디렉터리만 만듭니다.

### 단일 클래스 진단

`testDecompileLineParityCorpus` 의 worst-N 에 특정 클래스가 떴을 때, corpus 전체를 다시 안 돌리고 그 클래스만 들여다볼 수 있습니다:

```bash
# 한 클래스의 JG 디컴파일 출력 (golden lookup 없음).
./gradlew testDecompileDiagnostics \
    -DcorpusDiagnosticsApk=../TestAPK/app.apk \
    -DcorpusDumpJgClass='Lcom/foo/Bar;'

# 한 클래스를 그 golden 과 missing/extra-line diff.
./gradlew testDecompileDiagnostics \
    -DcorpusDiagnosticsApk=../TestAPK/app.apk \
    -DcorpusDiffClass='Lcom/foo/Bar;'
```

두 모드 다 system property 가 비어 있으면 `Assumptions.abort` 로 처리되니, 옵션 없이 그냥 `./gradlew testDecompileDiagnostics` 만 부르면 녹색이 유지됩니다.

### Analysis parity ground truth 재생성

Analysis parity test 는 JandroGuard 의 결과를 upstream Python AndroGuard 가 만들어둔 JSON snapshot 과 비교합니다. upstream 이 바뀌거나 test corpus 가 바뀔 때 다시 만들면 됩니다:

```bash
# In-tree fixture (크기 작고, 테스트 클래스 옆에 commit).
python3 scripts/parity/generate_ground_truth.py

# 외부 corpus (크고, 이 repo 밖에 있음).
python3 scripts/parity/generate_ground_truth.py \
    --inputs ../TestAPK \
    --outputs src/test/resources/parity-corpus \
    --skip-existing -j 8
```

`--skip-existing` 은 중단된 run 을 그 자리에서 이어가고, `-j N` 은 분석을 N 개 병렬로 돌립니다.

## 프로젝트 구조

```
JandroGuard/
├── src/
│   ├── main/java/com/jandroguard/
│   │   ├── JandroGuard.java            # 라이브러리 facade.
│   │   ├── cli/                        # 서브커맨드 구현.
│   │   ├── core/
│   │   │   ├── apk/                    # APK / AAB 컨테이너 파싱.
│   │   │   │   └── APKApiRegistry      # python ↔ java 메서드 맵 공유.
│   │   │   ├── analysis/               # 클래스 / 메서드 / xref 분석.
│   │   │   ├── axml/                   # 바이너리 XML + ARSC 문자열 풀.
│   │   │   └── dex/                    # DEX 파일 포맷.
│   │   ├── decompiler/dad/             # androguard DAD 디컴파일러의 1:1 포트.
│   │   └── export/                     # 콜 그래프 export (GML / GEXF / DOT).
│   └── test/                           # JUnit 5 테스트 + parity ground truth.
└── scripts/parity/                     # Python ground-truth generator.
```

## Parity 보장과 Known issue

이 프로젝트의 parity 는 두 단계로 관리합니다 — 작은 in-tree fixture 는 strict 로 default suite 를 게이팅, 외부 `TestAPK` corpus 전체는 baseline 추적 형태로 verification task 에서 opt-in.

**Strict (default suite, fail-on-drift):**

- **Decompile 출력, in-tree fixture**: commit 된 golden corpus 와 `androguard decompile` 출력을 byte-for-byte 비교 (마지막 빌드 기준 fixture 10개 / 215 라인 / 100% 매치). `DecompileGoldenParityTest` 가 strict 모드로 강제합니다.
- **APK accessor**: `APKApiParityTest` 가 `APKApiRegistry` 에 등록된 모든 accessor (메타데이터 / 컴포넌트 / 권한 / DEX 목록 / signing 아티팩트 / 파일 맵을 다루는 40+ 메서드) 를 호출해 결과가 upstream 과 같은지 확인합니다. byte 타입은 SHA-256 해시로, 집합은 정렬된 리스트로 정규화한 다음 비교.

**Baseline 추적 (corpus test, opt-in):**

- **Tier 1 — `testDecompileCrashCorpus`**: hard-fail gate. `TestAPK` 의 모든 APK 에서 모든 internal 클래스를 decompile 하다가, top-level Throwable 이나 method-level swallowed-WARN 이 새로 생기면 빌드를 깨뜨립니다. 현재 20 APK / ~25만 클래스에 대해 0 / 0 / 0.
- **Tier 2.A — `testDecompileBodyDensityCorpus`**: silent-failure baseline. 같은 corpus 를 돌며 모든 concrete 메서드의 decompile 출력에서 빈 / trivial body 를 카운트하고 라인 수 분포를 추적합니다. 항상 통과 — 출력된 숫자가 게이지입니다. 참조 baseline (concrete 메서드 1.64 M): 0 empty / 0 trivial / median 6 라인 / 메서드당 평균 11.3 라인.
- **Tier 2.B — `testDecompileLineParityCorpus`**: line-parity baseline. on-disk androguard golden (필요할 때마다 `regenerateCorpusGoldens` 로 다시 생성) 과 multiset line-overlap diff. 항상 통과 — matched/expected % 가 헤드라인 parity 수치입니다. 참조 baseline (11 APK / ~10만 클래스 / ~8.36 M expected 라인): **약 99.1 %** 매칭, 86,000+ 클래스 (85 %+) 가 100 % 매칭. `-DparityNormaliseSwitchTable=true`, `-DparityNormaliseNativeDecl=true`, `-DparityNormaliseNullValue=true` 로 잔존 mismatch 를 알려진 upstream-divergence cluster 로 분리해 측정할 수 있고, `-DparityNormaliseVars=true` / `Indent=true` 는 register-rename / nesting-depth 노이즈용입니다 (`BasicReachDef` 의 param key 수정, `CatchBlock` 의 move-exception capture, F21h 의 64-bit literal 보존 fix 후로는 거의 쓸 일 없음).

**JandroGuard-only 또는 python-only 로 일부러 분리된** 두 필드는 단언하지 않습니다:

- `apk` CLI 는 등록된 accessor 가 Java 측에 아직 구현되지 않았으면 `{"__missing_in_java__": "<name>"}` 을 내보냅니다. parity test 는 이걸 hard failure 가 아니라 skip 으로 처리.
- 반대로 upstream 이 ground-truth 수집 도중 예외를 던지면 (`{"__error__": "..."}`), parity test 가 그 entry 를 skip 합니다. Java 가 같은 방식으로 throw 하는지까지는 검증하지 않습니다.

### Parity 우선으로 의미론적 정확성을 양보한 부분

다음 내부 동작은 JandroGuard 가 upstream 의 quirk 를 일부러 따라가는 곳입니다.

각 항목은 dalvik / dex 스펙이 정의하는 것보다 덜 정확하지만, golden 과 byte-for-byte 정렬을 유지하기 위해 의도적으로 맞춘 것이고, 추후 별도 "fix-forward" 패치로 분리하거나 upstream 에 PR 로 반영할 수 있도록 여기에 기록해둡니다.

| # | 항목 | 위치 | upstream / spec 와의 차이 | 비고 |
|---|------|------|--------------------------|------|
| 1 | DEX `encoded_value` sign-extension | `core/dex/EncodedValue.java` | DEX 스펙은 little-endian + 최상위 바이트 MSB 로 sign-extension. androguard 4.x 는 unsigned 로만 읽음. | `static final int X = -1;` 같은 필드가 큰 양수로 디컴파일됨. 의도적 일치. |
| 2 | `var_map` 의 loose key typing | `decompiler/dad/instruction/IRForm.java` | Python 후속 패스가 같은 map 에 `int` register 와 `str` tmp 를 섞어 키로 사용. | `Map<Object, IRForm>` 으로 옮겨 Java 의 정적 타입 안전성 일부 포기. 의미론적 손실 없음. |
| 3 | `splitVariables` 후 tmp variable null sentinel | `decompiler/dad/decompile/DvMethod.java` | Python 은 비정수 tmp 를 `var_to_name` 에 `var.upper()` 로 재바인딩. | 우리는 `null` 을 sentinel 로. 동작 동일, Java 측 debug 출력만 정보량 떨어짐. |

### Upstream 보다 더 정확하게 처리하는 부분

다음 내부 동작은 JandroGuard 가 androguard 4.x 보다 의도적으로 더 정확합니다.

corpus 측정 결과 글로벌 line-parity 비용은 무시해도 될 수준 (≪ 0.05 %, 11 APK 기준 645 라인 / 8.36 M) 이고, 그 대가로 dalvik / dex 스펙에 충실한 출력이 회복됩니다.

| # | 항목 | 위치 | upstream 동작 | JG 동작 |
|---|------|------|--------------|---------|
| 1 | `filled-new-array/range` (F3rc) used-vars 집합 | `decompiler/dad/instruction/FilledArrayExpression.java` | IR 의 `args` 에 boundary `[c, n]` 만 보유. DCE 가 range 중간으로 들어가는 const-string 정의를 모두 제거해 빈 `new String[] {}` 만 남음. | `getUsedVars` 에서 range 를 `c..n-1` 로 풀어 const-string 정의가 살아남고 배열 literal 이 실제 내용으로 렌더링됨. 합성 fixture 41/41 (100%) 매칭. |
| 2 | DAD control-flow structuring 종료 | `decompiler/dad/control/ControlFlow.java` (graph) + `decompiler/dad/writer/Writer.java` visitNode guard, line 265-268 | 특정 메소드 shape (단일 statement 루프 body 가 무조건 `return` 으로 이어지는 경우, 깊게 중첩된 if-else 가 try-catch 안에 있는 경우 등) 에서 upstream 의 `visit_node` 가 return-typed 노드에 대해 `visited_nodes` 검사를 건너뜀 (multiple return path 를 emit 하기 위함). `LoopBlock` 이 `is_return` 을 상속하면 (예: `while(true) { return X; }` 의 obfuscated 형태에서 body 가 단일 return block 인 경우) 이 bypass 가 무한 재귀가 됨: `visit_loop_node → visit_node → visit_loop_node`. writer 가 동일 body 를 점점 더 깊은 `while(true)` 안에 반복 emit, 한 줄짜리 메소드가 8000+ 줄로 폭주. 12-APK 참조 corpus 에서 발견된 사례: `Ljg/c;` (47/8333 매칭), `Lcom/facebook/stetho/common/Util;` (147/15064 매칭 — 한 클래스 안에서 `awaitUninterruptibly`, `getUninterruptibly(Future)`, `joinUninterruptibly` 세 sibling 메소드가 각각 ≈ 4977 줄로 동시에 폭주), `Le/h/b/e/i0/a;` (251 missing / 66 extra), `Le/w/h/b/v$b;` (140 missing / 1 extra), `Le/q/a/j/i/e;` (201 missing / 1 extra). | `Writer.visitNode` 가 visited-check 면제 조건에 `instanceof LoopBlock` 절을 추가: return-typed `BasicBlock` 은 여전히 re-emit 가능 (multiple return path 정상 작동) 하지만 `LoopBlock` 은 re-visit 시 무조건 cycle break. structuring pass 가 정상 종료되어 JG 는 같은 메소드를 자연스러운 (3-50 줄) 분량으로 출력. 그 대가로 upstream 폭주에 걸린 worst-N corpus 클래스가 line-parity baseline 에서 낮은 매칭률로 보임 — 빠진 라인은 우리가 빠뜨린 게 아니라 upstream 이 만들어낸 노이즈임. |
| 3 | `Interval.computeEnd` deterministic latch 선택 | `decompiler/dad/Interval.java` | interval 의 `content` set 을 hash-bucket 순으로 iterate 하면서 외부 successor 가진 노드마다 `self.end` 를 덮어씀 — last winner 가 latch. 결과가 `PYTHONHASHSEED` 에 의존하기 때문에 같은 DEX 라도 실행마다 `do { … } while (cond)` 가 `while(true) { … }` 으로 뒤집힐 수 있음. upstream 은 자연스러운 `CondBlock` latch 를 대체로 잡지만 항상 그런 것은 아님. | end 노드를 결정적으로 선택: 외부 successor 가진 노드 중 `type.is_cond=true` 인 것 중 가장 큰 num (do-while / posttest loop 의 자연스러운 latch) 을, 없으면 외부 successor 가진 노드 중 가장 큰 num 을 선택. 실행 / 플랫폼 간 동일 결과 보장. `do { … } while (cond)` 형태가 upstream writer 의 `posttest` 분류로 복원됨. |
| 4 | Enum switch-table 의 array-store emit | `decompiler/dad/writer/Writer.java` (ArrayStoreInstruction 경로) | `javac` 가 `switch (enum)` 컴파일 시 생성하는 per-class `int[]` 필드의 static initializer 에 대한 `aput` 출력. upstream 은 각 `aput` 을 `Enum.VALUE.ordinal()[int v_reg] = N;` 형태로 emit — array / index / 저장 값 위치가 뒤섞여 Java 로 컴파일 불가능한 구문 (`ordinal()` 메소드 호출 결과에 `[int reg]` 인덱서를 붙일 수 없음). 11-APK 참조 corpus 에서 발견된 사례: `Lcom/google/protobuf/u$a;`, `Lcom/google/android/gms/internal/measurement/x1;`, `Lcom/google/android/gms/internal/ads/cr;` 등 20+ 클래스. | spec 에 맞는 `arr[Enum.VALUE.ordinal()] = N;` 형태로 emit — 그대로 다시 컴파일하면 같은 DEX 가 나오는 정상 Java. 비용: 영향받는 모든 static initializer 가 upstream 과 line 단위로 어긋나 worst-N corpus 클래스가 30-50 % 매칭으로 떨어짐. corpus baseline 측정 시 `-DparityNormaliseSwitchTable=true` 를 주면 두 표현을 canonical key 로 일치시켜 multiset diff 가 영향을 분리 (Writer 자체를 손대지 않고 ROI 정량화 가능). |
| 5 | Native 메소드 선언 시그니처 emit | `decompiler/dad/writer/Writer.java` (method-prototype emit 경로) | 모든 `native` 메소드를 *빈 인자 리스트* 로 emit — `public static final native void foo();` — 실제 `proto_id` 가 인자를 가지고 있음에도 무시함. 결과는 컴파일 불가능 (`native` 메소드는 인자와 반환 타입을 모두 선언해야 함) 하고, SWIG 로 생성된 JNI binding (예: `Lcom/frostwire/jlibtorrent/swig/libtorrent_jni;`) 의 시그니처가 모두 사라짐. 위 클래스 단독 2475 줄 차이로 corpus top-impact 1위 (61.89% 매칭). | spec 에 맞는 풀 시그니처로 emit: `public static final native void foo(long p1, com.frostwire.jlibtorrent.swig.X p2);`. 비용: 모든 native 메소드 라인이 upstream 과 어긋나 한 라이브러리에 수천 줄 mismatch 가 누적되지만, 출력 자체는 다시 컴파일하면 같은 DEX 가 나오는 정상 Java. corpus baseline 측정 시 `-DparityNormaliseNativeDecl=true` 를 주면 두 표현을 canonical key 로 일치시켜 헤드라인 매칭률에서 영향이 빠짐. |
| 6 | Nullable static-field init value emit | `decompiler/dad/decompile/DvClass.java` (static-value emit 경로) | reference 타입 static field 의 DEX init value 가 null 일 때 `… = None;` 으로 emit — Python source-language 의 `None` literal 이 Java 출력으로 그대로 새어 나옴. 정상 Java 가 아님 (round-trip 시 컴파일 불가). 같은 패턴이 실제 APK 마다 수백 번 반복됨 (모든 nullable static array / cache / tag table). cluster 의 발자국이 한 클래스에 집중되지 않고 long-tail 에 분산. `com.apkpure.aegon.apk` 한 APK 만 1,001 줄, 11 APK corpus 추정 5,000-15,000 줄. | spec 에 맞는 `= null;` 로 emit. 다른 항목들과 동일한 cosmetic vs parity trade-off — 영향받는 모든 라인이 upstream 과 어긋나 헤드라인 매칭률을 낮추지만 JG 출력만 실제 컴파일 가능. corpus 측정 시 `-DparityNormaliseNullValue=true` 를 주면 `None`/`null` 을 canonical key 로 일치시킴. |

pentest 헬퍼 (`AnalyzeAPK` shortcut, taint 분석, manifest fuzzing) 와 GUI / REPL 은 프로젝트 헌장에서 처음부터 범위 밖으로 빼두었습니다.
