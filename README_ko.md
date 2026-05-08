[English](README.md) | [한국어](README_ko.md)

# JandroGuard

[AndroGuard](https://github.com/androguard/androguard) Python 라이브러리의 Java 11 포트입니다. 같은 입력에 같은 출력 — androguard 의 pentest / UI 스택을 제외한 모든 기능에 대해 upstream 과 라인 단위 동일성을 목표로 합니다.

## 무엇인가

- Android `.apk` / `.dex` / `.aab` 아티팩트를 위한 정적 분석 라이브러리.
- androguard 의 분석 primitive (APK 메타데이터, AXML / ARSC 파싱, DEX 디스어셈블리, 콜 그래프, DAD 디컴파일러) 의 Java 1:1 포트.
- `androguard` 의 서브커맨드 표면을 미러하는 CLI 번들 + 전체 APK accessor 표면을 한 번의 호출로 JSON 으로 dump 하는 종합 `apk` 명령 추가.

## 무엇이 아닌가

- 포크가 아닙니다. JandroGuard 는 upstream 을 감싸는 wrapper 가 아니라 별도 구현입니다.
- 도구 포트가 아닙니다. 대화형 REPL (`androguard analyze`), GUI, pentest 헬퍼는 의도적으로 제외했습니다.

## 빠른 시작 (CLI)

실행 가능한 self-contained jar 빌드:

```
./gradlew shadowJar
```

결과물은 `build/libs/JandroGuard-0.1.0-all.jar`. 현재 사용 가능한 서브커맨드:

| 서브커맨드     | python 매칭                 | 설명                                                                                                  |
| ------------- | --------------------------- | ----------------------------------------------------------------------------------------------------- |
| `apk`         | (JandroGuard 확장)          | 모든 public APK accessor 를 JSON 으로 dump; `--method NAME` 으로 단일 메서드 추출 지원.                      |
| `apkid`       | `androguard apkid`          | APK 당 `[package, versionCode, versionName, label]` 출력.                                              |
| `arsc`        | `androguard arsc`           | `resources.arsc` 를 직접 또는 APK 에서 디코드; `--id 0x7f...` 로 단일 id 해석.                          |
| `axml`        | `androguard axml`           | 바이너리 AndroidManifest.xml 을 텍스트로 디코드.                                                          |
| `cg`          | `androguard cg`             | 콜 그래프 빌드 + export (GML / GEXF / GraphML / DOT).                                                  |
| `decompile`   | `androguard decompile`      | DAD 파이프라인 포트로 클래스를 Java 소스로 디컴파일.                                                    |
| `disassemble` | (upstream 의 일부)          | 선택된 클래스 / 메서드의 Dalvik 바이트코드 출력.                                                          |
| `sign`        | `androguard sign`           | APK signing 정보 (V1 / V2 / V3 / V3.1, 인증서, 공개키) 출력.                                            |

예시:

```bash
# APK 클래스가 노출하는 모든 accessor 를 단일 JSON 문서로.
java -jar JandroGuard-0.1.0-all.jar apk app.apk

# 단일 accessor (snake_case 와 camelCase 둘 다 작동).
java -jar JandroGuard-0.1.0-all.jar apk app.apk --method get_app_name

# androguard 호환 apkid 출력 (해석된 앱 라벨 추가).
java -jar JandroGuard-0.1.0-all.jar apkid app.apk

# 하나의 리소스 id 를 로컬라이즈된 문자열로 해석.
java -jar JandroGuard-0.1.0-all.jar arsc app.apk --id 0x7f110001

# androguard byte-for-byte 형식의 결정론적 콜 그래프 export.
java -jar JandroGuard-0.1.0-all.jar cg app.apk -o callgraph.gml --canonical

# 디코드된 AndroidManifest.xml 출력.
java -jar JandroGuard-0.1.0-all.jar axml app.apk
```

`apk --list-methods` 는 등록된 (snake_case → camelCase) 메서드 맵을 출력해서 소스를 읽지 않고도 CLI 표면을 탐색할 수 있게 해줍니다.

## 라이브러리 사용

번들 의존성 없는 일반 jar 를 프로젝트에 추가:

```groovy
dependencies {
    implementation files('libs/JandroGuard-0.1.0.jar')
    // ... Maven repo 에 publish 된 경우:
    // implementation 'com.jandroguard:JandroGuard:0.1.0'
}
```

프로그램 예시:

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

`JandroGuard` 는 `fromDEX(Path)`, `decompileMethod(MethodAnalysis)`, `exportCallGraph(...)`, 그리고 `getAnalysis()` 를 통한 분석 facade 도 노출합니다. 전체 목록은 소스 javadoc 참고.

## 소스에서 빌드 및 테스트

요구사항:

- JDK 11 이상.
- Gradle 8.10 — `./gradlew` wrapper 가 자동 다운로드.
- Python 3.9+ — parity ground truth 또는 Tier 2.B corpus decompile golden 을 재생성할 경우.
- macOS 사용자: corpus golden generator 가 자동 마운트하는 case-sensitive APFS 이미지를 위해 `hdiutil` (내장) 필요. 아래 "On-disk corpus golden 재생성" 섹션 참고.

### 기본 스위트

```bash
./gradlew test
```

빠른 (1분 미만) 안전망. 외부 corpus 나 multi-GB on-disk golden 에 의존하지 않는 모든 것을 실행합니다:

- 작은 in-tree fixture 에 대한 분석 parity (`PythonParityTest`, `APKApiParityTest`)
- commit 된 `decompile-golden/` fixture 에 대한 strict 모드 decompile golden parity (`DecompileGoldenParityTest`)

외부 `TestAPK` corpus 전체를 walk 하거나 on-disk corpus golden 또는 단일 클래스 진단 dump 를 사용하는 작업은 모두 별도 task 로 opt-in — 아래 참고.

### Verification task (opt-in, 느림)

```bash
# ../TestAPK 의 모든 APK 에 대한 분석 parity.  각 fixture 를 한 번만 로드하고
# 7개의 parameterized assertion 에 공유하므로, JVM 힙이 corpus 전체를 동시에
# 보유 — 현재 20 APK 참조 셋에는 12g 가 충분.
./gradlew testParityCorpus

# Decompile golden parity (작은 in-tree fixture), per-class diff 를 stdout 으로 dump.
# strict-by-default; 회귀를 디버깅할 때는 -PdecompileGoldenStrict=false 로
# soft-fail 모드 전환.
./gradlew testDecompileParity

# Tier-1 dad/ 파이프라인 crash gate.  TestAPK 의 모든 APK 를 walk, 모든
# internal 클래스를 decompile, top-level Throwable 또는 method-level
# swallowed-WARN 이 새로 생기면 빌드 거부.
./gradlew testDecompileCrashCorpus

# Tier-2.A silent-failure baseline.  같은 corpus 를 walk, 모든 concrete
# internal 메서드에 대해 decompileMethod 호출, 빈 / trivial body 카운트 +
# 라인 카운트 분포 출력.  항상 통과 — 실행 출력이 baseline.
./gradlew testDecompileBodyDensityCorpus

# Tier-2.B line-parity baseline.  JG 가 디컴파일한 모든 클래스를
# `parity-corpus-goldens/` 의 매칭 androguard golden 과 line-diff.
# `regenerateCorpusGoldens` 가 golden 을 미리 채워둬야 하고, golden 이
# 없는 APK 는 test 가 skip.  항상 통과 — matched/expected % 가
# 헤드라인 parity 수치.
./gradlew testDecompileLineParityCorpus

# 단일 클래스 decompile 진단: 한 클래스에 대한 JG 출력 dump 또는
# missing/extra-line diff.  두 property 모두 미설정이면 skip (bare 호출 시 녹색).
# 아래의 모드별 호출 레시피 참고.
./gradlew testDecompileDiagnostics

# 실행 가능한 self-contained jar 빌드.
./gradlew shadowJar
```

4개의 corpus test (Tier 1 / 2.A / 2.B / `testParityCorpus`) 는 launcher 에서 forked test JVM 으로 전달되는 다음 system-property knob 들을 공유합니다:

| Knob                          | 기본값                  | 효과                                                  |
| ----------------------------- | ----------------------- | ---------------------------------------------------- |
| `-DcorpusApkDir=/path`        | `../TestAPK`            | corpus APK 가 있는 디렉터리.                          |
| `-DcorpusApkLimit=N`          | 무제한                  | 정렬된 첫 N 개 APK 만 walk.                            |
| `-DcorpusApkTimeoutMin=N`     | 5 (Tier 1/2.A) / 15 (Tier 2.B) | APK 당 timeout (분).                            |
| `-DcorpusGoldenDir=/path`     | `parity-corpus-goldens` | Tier 2.B 가 읽는 on-disk golden 위치.                 |
| `-DcorpusWorstN=N`            | 20                      | Tier 2.B 가 출력하는 worst-matching 클래스 수.        |

### On-disk corpus golden 재생성 (Tier 2.B 사전조건)

`testDecompileLineParityCorpus` 는 corpus 의 각 APK 에 대해 `androguard decompile` 이 생성한 per-class `.java` 파일을 읽습니다. 이 golden 들은 합쳐서 multi-GB 라 commit 하지 않으니 필요할 때마다 재생성합니다:

```bash
./gradlew regenerateCorpusGoldens
```

스크립트는 `parity-corpus-goldens/` (최상위, gitignore) 에 씁니다. macOS 에서는 case-sensitive APFS sparseimage (`parity-corpus-goldens.sparseimage`) 를 자동 생성하고 같은 경로에 마운트해서, d8 / desugar 의 case-distinct 클래스 이름 (예: `Lj$/util/stream/n4;` vs `Lj$/util/stream/N4;`) 이 host 의 기본 case-insensitive APFS 에서 한 파일로 collapse 되는 걸 방지합니다. 20 APK 참조 셋 풀 재생성은 wall-time 약 3시간. reboot 후 마운트가 사라지면 task 를 다시 실행해 re-mount 하거나 수동으로 attach:

```bash
hdiutil attach -mountpoint parity-corpus-goldens -nobrowse \
    parity-corpus-goldens.sparseimage
```

Linux 에서는 case-insensitivity 우회가 필요 없어서 스크립트가 일반 디렉터리만 만듭니다.

### 단일 클래스 진단

`testDecompileLineParityCorpus` 의 worst-N 출력에서 특정 클래스가 보일 때, corpus 전체를 다시 돌리지 않고 그 클래스만 들여다볼 수 있습니다:

```bash
# 한 클래스에 대한 JG 디컴파일 출력 (golden lookup 없음).
./gradlew testDecompileDiagnostics \
    -DcorpusDiagnosticsApk=../TestAPK/app.apk \
    -DcorpusDumpJgClass='Lcom/foo/Bar;'

# 한 클래스를 그 golden 과 missing/extra-line diff 출력.
./gradlew testDecompileDiagnostics \
    -DcorpusDiagnosticsApk=../TestAPK/app.apk \
    -DcorpusDiffClass='Lcom/foo/Bar;'
```

두 모드 모두 system property 가 미설정이면 `Assumptions.abort` 처리되므로 plain `./gradlew testDecompileDiagnostics` 호출은 녹색 유지.

### Analysis parity ground truth 재생성

Analysis parity test 들은 JandroGuard 를 upstream Python AndroGuard 가 만든 JSON snapshot 과 비교합니다. upstream 이 진화하거나 test corpus 가 바뀔 때 refresh:

```bash
# In-tree fixture (작고, 테스트 클래스 옆에 commit 됨).
python3 scripts/parity/generate_ground_truth.py

# 외부 corpus (큼, 이 repo 밖에 위치).
python3 scripts/parity/generate_ground_truth.py \
    --inputs ../TestAPK \
    --outputs src/test/resources/parity-corpus \
    --skip-existing -j 8
```

`--skip-existing` 은 중단된 run 을 재개; `-j N` 은 N 개의 분석을 병렬 실행.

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

## Parity 보장 및 알려진 차이

이 프로젝트는 두 가지 scale 의 parity 를 유지합니다 — 작은 in-tree fixture (strict, default suite gate) 과 외부 `TestAPK` corpus 전체 (baseline 추적, verification task 로 opt-in).

**Strict (default suite, fail-on-drift):**

- **Decompile 출력, in-tree fixture**: commit 된 golden corpus 에 대해 `androguard decompile` 과 byte-for-byte (마지막 빌드 기준 10 fixture / 215/215 라인 / 100%). `DecompileGoldenParityTest` 가 strict 모드로 강제.
- **APK accessor 표면**: `APKApiParityTest` 가 `APKApiRegistry` 에 등록된 모든 accessor (메타데이터 / 컴포넌트 / 권한 / DEX 목록 / signing 아티팩트 / 파일 맵을 다루는 40+ 메서드) 를 호출해 결과가 upstream 과 같은지 검증. byte 타입 필드는 SHA-256 해시로, 집합은 정렬된 리스트로 정규화.

**Baseline 추적 (corpus test, opt-in):**

- **Tier 1 — `testDecompileCrashCorpus`**: hard-fail gate. `TestAPK` 의 모든 APK 에서 모든 internal 클래스를 decompile, top-level Throwable 또는 method-level swallowed-WARN 이 새로 생기면 빌드 거부. 현재 20 APK / ~25만 클래스에 대해 0 / 0 / 0.
- **Tier 2.A — `testDecompileBodyDensityCorpus`**: silent-failure baseline. 같은 corpus 를 walk, 모든 concrete 메서드의 decompile 출력에서 빈 / trivial body 를 체크하고 라인 수 분포 추적. 항상 통과 — 출력된 숫자가 gauge. 참조 baseline (concrete 메서드 1.64 M): 0 empty / 0 trivial / median 6 라인 / 메서드당 평균 11.3 라인.
- **Tier 2.B — `testDecompileLineParityCorpus`**: line-parity baseline. on-disk androguard golden (필요할 때마다 `regenerateCorpusGoldens` 로 재생성) 에 대해 multiset line-overlap diff. 항상 통과 — matched/expected % 가 헤드라인 parity 수치.

**JandroGuard-only 또는 python-only 로 의도적으로 분류되어** 단언되지 않는 두 필드:

- `apk` CLI 는 등록된 accessor 가 Java 측에 아직 구현되지 않았을 때 `{"__missing_in_java__": "<name>"}` 을 emit. parity test 가 이를 hard failure 가 아닌 skip 으로 처리.
- 반대로, upstream 이 ground-truth 수집 중 예외를 발생시키면 (`{"__error__": "..."}`), parity test 는 해당 entry 를 skip. Java 가 같은 방식으로 throw 하는지는 단언하지 않음.

pentest 헬퍼 (`AnalyzeAPK` shortcut, taint 분석, manifest fuzzing) 와 GUI / REPL 표면은 프로젝트 헌장상 의도적으로 범위 밖.

## 감사

이 프로젝트는 Anthony Desnos 와 contributor 들이 만든 [androguard](https://github.com/androguard/androguard) (Apache 2.0) 의 Java 포트입니다. 모든 설계 결정, opcode 테이블, 구조적 동작은 upstream 에서 직접 가져왔으며, 차이는 버그로 취급합니다.
