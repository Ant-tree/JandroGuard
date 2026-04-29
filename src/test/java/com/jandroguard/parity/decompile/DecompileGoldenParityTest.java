package com.jandroguard.parity.decompile;

import com.jandroguard.JandroGuard;
import com.jandroguard.core.analysis.ClassAnalysis;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.fail;

/**
 * Measures how close JandroGuard's decompiler output is to androguard's.
 *
 * <p>For every committed golden under
 * {@code src/test/resources/decompile-golden/<fixture>/<class>.java}
 * this test:</p>
 *
 * <ol>
 *   <li>Runs {@link JandroGuard#decompileClass(ClassAnalysis)} on the
 *       matching class in the matching DEX/APK.</li>
 *   <li>Computes a line-level diff against the golden.</li>
 *   <li>Reports per-class match% and a total parity-percentage to stdout
 *       so the number visibly trends towards 100% as the DAD pipeline
 *       port progresses.</li>
 * </ol>
 *
 * <p>By default the test class is <em>not</em> wired into
 * {@code ./gradlew test} – it is run on demand via
 * {@code ./gradlew testDecompileParity}.  Pass
 * {@code -DdecompileGoldenStrict=true} on top of that to make any diff
 * a hard failure (useful in CI once a milestone is reached).</p>
 */
@DisplayName("Decompile output parity vs androguard")
class DecompileGoldenParityTest {

    private static final Path APK_DIR = Path.of("src/test/resources/data/APK");
    private static final Path GOLDEN_DIR = Path.of("src/test/resources/decompile-golden");
    private static final boolean STRICT =
            Boolean.parseBoolean(System.getProperty("decompileGoldenStrict", "false"));

    /** A single (fixture, expected-class-file) pair. */
    static final class Case {
        final String fixture;     // "Test.dex"
        final String className;   // "Test"
        final Path goldenPath;
        Case(String fixture, String className, Path goldenPath) {
            this.fixture = fixture;
            this.className = className;
            this.goldenPath = goldenPath;
        }
        @Override public String toString() {
            return fixture + " :: " + className;
        }
    }

    /**
     * Yield one Case per (fixture, golden .java).  The harness picks up
     * goldens from the source tree so adding a new fixture just requires
     * dropping its .java file into {@code decompile-golden/<stem>/}.
     */
    static Stream<Case> cases() {
        if (!Files.isDirectory(GOLDEN_DIR)) return Stream.empty();
        List<Case> cases = new ArrayList<>();
        try (Stream<Path> fixtureDirs = Files.list(GOLDEN_DIR)) {
            for (Path d : fixtureDirs.sorted().collect(Collectors.toList())) {
                if (!Files.isDirectory(d)) continue;
                String fixtureStem = d.getFileName().toString();
                String inputName = inputFileFor(fixtureStem);
                if (inputName == null) continue;
                try (Stream<Path> javas = Files.list(d)) {
                    for (Path jp : javas.sorted().collect(Collectors.toList())) {
                        String n = jp.getFileName().toString();
                        if (!n.endsWith(".java")) continue;
                        String className = n.substring(0, n.length() - ".java".length());
                        cases.add(new Case(inputName, className, jp));
                    }
                }
            }
        } catch (IOException e) {
            throw new AssertionError("Failed to enumerate decompile goldens", e);
        }
        return cases.stream();
    }

    /** Find the matching APK/DEX next to a fixture-stem golden directory. */
    private static String inputFileFor(String stem) {
        for (String ext : new String[]{".dex", ".apk"}) {
            Path p = APK_DIR.resolve(stem + ext);
            if (Files.exists(p)) return stem + ext;
        }
        return null;
    }

    private static final Map<String, JandroGuard> CACHE = new HashMap<>();

    private static synchronized JandroGuard load(String fixtureFile) throws IOException {
        JandroGuard cached = CACHE.get(fixtureFile);
        if (cached != null) return cached;
        Path p = APK_DIR.resolve(fixtureFile);
        JandroGuard jg = fixtureFile.toLowerCase(Locale.ROOT).endsWith(".apk")
                ? JandroGuard.fromAPK(p)
                : JandroGuard.fromDEX(p);
        CACHE.put(fixtureFile, jg);
        return jg;
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("cases")
    @DisplayName("Per-class decompile diff against androguard golden")
    void decompileMatchesGolden(Case c) throws Exception {
        JandroGuard jg = load(c.fixture);

        // androguard writes goldens with the simple class name; map back to
        // the DEX class descriptor "L<simple>;" or any class whose simple
        // name (last "/" segment) equals our golden filename.
        ClassAnalysis target = findClass(jg, c.className);
        String actual = target == null ? "" : jg.decompileClass(target);
        String expected = Files.readString(c.goldenPath, StandardCharsets.UTF_8);

        DiffStats stats = lineDiff(expected, actual);
        recordCase(c, stats, target == null);

        if (STRICT && stats.pctMatching() < 100.0) {
            fail("Strict-mode mismatch: " + c + " (" + stats + ")"
                 + (target == null ? " [class not found in JandroGuard analysis]" : ""));
        }
    }

    private static ClassAnalysis findClass(JandroGuard jg, String simpleName) {
        for (ClassAnalysis ca : jg.getClasses()) {
            if (ca.isExternal()) continue;
            String name = ca.getName();
            // Strip "L" prefix and ";" suffix, then take the last "/".
            String simple = name;
            if (simple.startsWith("L") && simple.endsWith(";")) {
                simple = simple.substring(1, simple.length() - 1);
            }
            int slash = simple.lastIndexOf('/');
            if (slash >= 0) simple = simple.substring(slash + 1);
            if (simple.equals(simpleName)) return ca;
        }
        return null;
    }

    // ---- diff metric ----

    static final class DiffStats {
        int expectedLines;
        int matchingLines;
        double pctMatching() {
            return expectedLines == 0 ? 100.0 : 100.0 * matchingLines / expectedLines;
        }
        @Override public String toString() {
            return String.format(Locale.ROOT,
                    "%d/%d lines match (%.1f%%)",
                    matchingLines, expectedLines, pctMatching());
        }
    }

    /**
     * Order-insensitive line-overlap metric: count expected lines that
     * appear (with the same number of occurrences) in the actual output.
     * Cheap to compute and good enough as a coarse parity gauge while
     * the DAD pipeline is still in progress – the test harness's job is
     * to surface trend, not to enforce a precise diff.
     */
    private static DiffStats lineDiff(String expected, String actual) {
        DiffStats s = new DiffStats();
        Map<String, Integer> bag = new HashMap<>();
        for (String line : actual.split("\\R", -1)) {
            bag.merge(line, 1, Integer::sum);
        }
        for (String line : expected.split("\\R", -1)) {
            s.expectedLines++;
            Integer cnt = bag.get(line);
            if (cnt != null && cnt > 0) {
                s.matchingLines++;
                bag.put(line, cnt - 1);
            }
        }
        return s;
    }

    // ---- aggregate reporting ----

    private static int totalCases = 0;
    private static int classesNotFound = 0;
    private static int totalExpected = 0;
    private static int totalMatching = 0;

    private static synchronized void recordCase(Case c, DiffStats stats, boolean classMissing) {
        totalCases++;
        if (classMissing) classesNotFound++;
        totalExpected += stats.expectedLines;
        totalMatching += stats.matchingLines;
        System.out.printf(Locale.ROOT,
                "[decompile-parity] %-50s  %s%s%n",
                c.toString(),
                stats,
                classMissing ? "  (class not in analysis)" : "");
    }

    @org.junit.jupiter.api.AfterAll
    static void summary() {
        if (totalCases == 0) return;
        double pct = totalExpected == 0 ? 100.0 : 100.0 * totalMatching / totalExpected;
        System.out.printf(Locale.ROOT,
                "%n[decompile-parity] TOTAL: %d case(s), %d class(es) not found, "
                + "overall %d/%d lines (%.2f%%)%n",
                totalCases, classesNotFound, totalMatching, totalExpected, pct);
    }
}
