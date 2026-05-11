package com.jandroguard.parity.decompile;

import com.jandroguard.JandroGuard;
import com.jandroguard.core.analysis.ClassAnalysis;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Single-class decompile diagnostics – one-off investigations the
 * Tier-2.B baseline test ({@link DecompileLineParityCorpusTest}) used
 * to bake into its measurement loop.  Lifted into a dedicated class
 * so the line-parity test can stay focused on aggregate numbers
 * while the diagnostic routes (per-class diff, per-class JG dump)
 * live somewhere they can be invoked on their own without re-running
 * the whole corpus.
 *
 * <p>Both modes are opt-in via system properties.  Run from gradle:</p>
 *
 * <pre>{@code
 * # Show JG's decompile output for one specific class.  Useful when
 * # the path-based golden lookup is unreliable (case-collisions,
 * # obfuscated names) and you want to compare manually against a
 * # known golden body fetched out-of-band.
 * ./gradlew testDecompileDiagnostics \
 *     -DcorpusDiagnosticsApk=/path/to/app.apk \
 *     -DcorpusDumpJgClass='Lj$/util/stream/e1;'
 *
 * # Show missing/extra-line diff for one specific class against its
 * # golden under -DcorpusGoldenDir/<apk-stem>/<path>.java.  Same
 * # multi-set strategy DecompileGoldenParityTest uses on small
 * # fixtures, scoped to one class.
 * ./gradlew testDecompileDiagnostics \
 *     -DcorpusDiagnosticsApk=/path/to/app.apk \
 *     -DcorpusGoldenDir=parity-corpus-goldens \
 *     -DcorpusDiffClass='Lj$/util/stream/e1;'
 * }</pre>
 *
 * <p>Both tests {@code Assumptions.abort} when their property is unset
 * so the suite stays green when nothing is asked of it.</p>
 */
@DisplayName("Decompile diagnostics (single-class, opt-in)")
class DecompileDiagnosticsTest {

    private static final String APK_PROP        = "corpusDiagnosticsApk";
    private static final String GOLDEN_DIR_PROP = "corpusGoldenDir";
    private static final String DIFF_CLASS      = System.getProperty("corpusDiffClass", "");
    private static final String DUMP_JG_CLASS   = System.getProperty("corpusDumpJgClass", "");

    private static Path resolveApk() {
        String v = System.getProperty(APK_PROP, "");
        if (v.isEmpty()) {
            return null;
        }
        return Path.of(v);
    }

    private static Path resolveGoldenDir() {
        String v = System.getProperty(GOLDEN_DIR_PROP, "");
        if (v.isEmpty()) {
            return Path.of("parity-corpus-goldens");
        }
        return Path.of(v);
    }

    // ----- dump mode ----------------------------------------------------------

    @Test
    @DisplayName("JG-side dump for one DEX class (corpusDumpJgClass)")
    void dumpJgClass() throws IOException {
        Assumptions.assumeFalse(DUMP_JG_CLASS.isEmpty(),
                "set -DcorpusDumpJgClass=L<descriptor>; (and -D" + APK_PROP
                        + "=/path/to.apk) to dump JG's decompile output for one class");

        Path apk = resolveApk();
        Assumptions.assumeTrue(apk != null && Files.isRegularFile(apk),
                "set -D" + APK_PROP + "=/path/to.apk to point the diagnostic at an APK");

        JandroGuard jg = JandroGuard.fromAPK(apk);
        ClassAnalysis target = findClassByDescriptor(jg, DUMP_JG_CLASS);
        if (target == null) {
            System.out.printf(Locale.ROOT,
                    "%n[diag] === JG dump for %s :: %s ===%n"
                            + "[diag] (descriptor not found in this APK's internal classes – "
                            + "check spelling / case)%n"
                            + "[diag] === end JG dump ===%n%n",
                    apk.getFileName(), DUMP_JG_CLASS);
            return;
        }
        String src;
        try {
            src = jg.decompileClass(target);
        } catch (Throwable t) {
            src = "// dad/ threw " + t.getClass().getSimpleName() + ": " + t.getMessage();
        }
        System.out.printf(Locale.ROOT,
                "%n[diag] === JG dump for %s :: %s ===%n",
                apk.getFileName(), DUMP_JG_CLASS);
        System.out.println(src);
        System.out.printf(Locale.ROOT,
                "[diag] === end JG dump for %s ===%n%n", DUMP_JG_CLASS);
    }

    // ----- diff mode ----------------------------------------------------------

    @Test
    @DisplayName("Missing/extra-line diff for one class (corpusDiffClass)")
    void diffClass() throws IOException {
        Assumptions.assumeFalse(DIFF_CLASS.isEmpty(),
                "set -DcorpusDiffClass=L<descriptor>; (and -D" + APK_PROP
                        + "=/path/to.apk + -D" + GOLDEN_DIR_PROP
                        + "=/path/to/goldens) to dump per-class diff");

        Path apk = resolveApk();
        Assumptions.assumeTrue(apk != null && Files.isRegularFile(apk),
                "set -D" + APK_PROP + "=/path/to.apk to point the diagnostic at an APK");

        JandroGuard jg = JandroGuard.fromAPK(apk);
        ClassAnalysis target = findClassByDescriptor(jg, DIFF_CLASS);
        Assumptions.assumeTrue(target != null,
                "descriptor " + DIFF_CLASS + " not found in this APK's internal classes");

        // Reconstruct the golden's expected on-disk path from the descriptor.
        // Mirrors DecompileLineParityCorpusTest's path<->descriptor mapping.
        String goldenRel = descriptorToPath(DIFF_CLASS);
        Path goldenDir   = resolveGoldenDir();
        Path apkGoldens  = goldenDir.resolve(stripExt(apk.getFileName().toString()));
        Path goldenFile  = apkGoldens.resolve(goldenRel);
        Assumptions.assumeTrue(Files.isRegularFile(goldenFile),
                "golden missing at " + goldenFile + " – run regenerateCorpusGoldens first");

        String expected = Files.readString(goldenFile, StandardCharsets.UTF_8);
        String actual;
        try {
            actual = jg.decompileClass(target);
        } catch (Throwable t) {
            actual = "";
        }
        dumpDiff(apk.getFileName().toString(), DIFF_CLASS, expected, actual);
    }

    // ----- shared helpers -----------------------------------------------------

    private static ClassAnalysis findClassByDescriptor(JandroGuard jg, String descriptor) {
        for (ClassAnalysis ca : jg.getClasses()) {
            if (ca.isExternal()) continue;
            if (descriptor.equals(ca.getName())) return ca;
        }
        return null;
    }

    /** {@code "Lcom/foo/Bar;"} → {@code "com/foo/Bar.java"}. */
    private static String descriptorToPath(String descriptor) {
        String s = descriptor;
        if (s.startsWith("L") && s.endsWith(";")) {
            s = s.substring(1, s.length() - 1);
        }
        return s + ".java";
    }

    private static String stripExt(String filename) {
        int dot = filename.lastIndexOf('.');
        return dot < 0 ? filename : filename.substring(0, dot);
    }

    /**
     * Multi-set line subtraction: for each expected line, count how
     * many copies are missing from actual and vice versa.  Same
     * primitive {@link DecompileGoldenParityTest} uses for its small-
     * fixture per-class dumps.
     *
     * <p>When {@code -DparityNormaliseVars=true} is set, both sides
     * pass through
     * {@link DecompileLineParityCorpusTest#normaliseVars(String)} first
     * so the missing/extra dump only surfaces real divergences and
     * doesn't get drowned in {@code v0_2} ↔ {@code v17} register-rename
     * noise – matches the corpus baseline test's behaviour with the
     * same flag.</p>
     */
    private static void dumpDiff(String apk, String descriptor,
                                 String expected, String actual) {
        boolean normaliseVars =
                Boolean.parseBoolean(System.getProperty("parityNormaliseVars", "false"));
        Map<String, Integer> exp = new HashMap<>();
        Map<String, Integer> act = new HashMap<>();
        for (String l : expected.split("\\R", -1)) {
            exp.merge(normaliseVars
                    ? DecompileLineParityCorpusTest.normaliseVars(l) : l,
                    1, Integer::sum);
        }
        for (String l : actual.split("\\R", -1)) {
            act.merge(normaliseVars
                    ? DecompileLineParityCorpusTest.normaliseVars(l) : l,
                    1, Integer::sum);
        }

        List<String> missing = new ArrayList<>();
        List<String> extra   = new ArrayList<>();
        for (Map.Entry<String, Integer> e : exp.entrySet()) {
            int diff = e.getValue() - act.getOrDefault(e.getKey(), 0);
            for (int i = 0; i < diff; i++) missing.add(e.getKey());
        }
        for (Map.Entry<String, Integer> e : act.entrySet()) {
            int diff = e.getValue() - exp.getOrDefault(e.getKey(), 0);
            for (int i = 0; i < diff; i++) extra.add(e.getKey());
        }

        System.out.printf(Locale.ROOT,
                "%n[diag] === diff for %s :: %s ===%n", apk, descriptor);
        System.out.printf(Locale.ROOT,
                "[diag] missing (in golden, not in actual) – %d line(s):%n", missing.size());
        for (String l : missing) System.out.printf("  | %s%n", l);
        System.out.printf(Locale.ROOT,
                "[diag] extra   (in actual, not in golden) – %d line(s):%n", extra.size());
        for (String l : extra) System.out.printf("  | %s%n", l);
        System.out.printf(Locale.ROOT,
                "[diag] === end diff for %s ===%n%n", descriptor);
    }
}
