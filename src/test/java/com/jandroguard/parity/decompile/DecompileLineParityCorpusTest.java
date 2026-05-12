package com.jandroguard.parity.decompile;

import com.jandroguard.JandroGuard;
import com.jandroguard.core.analysis.ClassAnalysis;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Tier-2.B baseline.  For every APK in the TestAPK corpus, walks the
 * pre-generated androguard goldens and computes a line-level match
 * ratio against {@link JandroGuard#decompileClass}.  Where Tier 2.A
 * answered "did dad/ emit anything?" using only the Java side, this
 * one answers "is what it emitted byte-similar to androguard?" by
 * doing the same multiset line-overlap diff
 * {@code DecompileGoldenParityTest} already uses on small fixtures –
 * just scaled to the whole corpus.
 *
 * <p>The golden files are too large to commit (≈ multi-GB across the
 * corpus) so they are generated on demand into
 * {@code parity-corpus-goldens/} (top-level, gitignored, survives
 * {@code ./gradlew clean}).  Run the generator once per androguard
 * upgrade or corpus change:</p>
 *
 * <pre>{@code
 * ./gradlew regenerateCorpusGoldens     # ~30 min, one-off
 * ./gradlew testDecompileLineParityCorpus     # ~10-15 min, every dad/ change
 * }</pre>
 *
 * <p>Reported metrics (in {@code @AfterAll}):</p>
 * <ul>
 *   <li><b>matched / expected</b> – global ratio of golden lines that
 *       JandroGuard's output also contains (multiset overlap).  This
 *       is the headline parity-percentage for #35.</li>
 *   <li><b>classes at 100% match</b> – count of classes where every
 *       golden line was reproduced.  Trends up as port progresses.</li>
 *   <li><b>classes &lt; 50% match</b> – worst-offender count; useful
 *       for narrowing down regressions.</li>
 *   <li><b>goldens with no JG class</b> – sanity counter; non-zero
 *       means our class enumeration disagrees with androguard's, which
 *       is itself a parity issue worth flagging.</li>
 * </ul>
 *
 * <p>Excluded from the default {@code ./gradlew test} – run via
 * {@code ./gradlew testDecompileLineParityCorpus}.  Knobs:</p>
 * <ul>
 *   <li>{@code -DcorpusApkDir=/path}     override corpus location
 *       (default: {@code ../TestAPK}).</li>
 *   <li>{@code -DcorpusGoldenDir=/path}  override golden location
 *       (default: {@code parity-corpus-goldens}).</li>
 *   <li>{@code -DcorpusApkLimit=N}       only run on the first N APKs
 *       in sorted order – useful for quick iteration.</li>
 *   <li>{@code -DcorpusApkTimeoutMin=N}  per-APK timeout in minutes
 *       (default: 15).</li>
 *   <li>{@code -DcorpusWorstN=N}         worst-matching classes printed
 *       in the summary (default: 20, set to 0 to disable).</li>
 * </ul>
 *
 * <p>Single-class diagnostics (per-class diff dump, JG-side source
 * dump) are not part of this baseline test – see
 * {@link DecompileDiagnosticsTest} for those one-off tools.</p>
 */
@DisplayName("Decompile line-parity baseline (TestAPK corpus)")
class DecompileLineParityCorpusTest {

    private static final Path APK_DIR = CorpusFixtures.APK_DIR;
    private static final Path GOLDEN_DIR = resolveGoldenDir();
    private static final int APK_TIMEOUT_MIN =
            CorpusFixtures.parseIntProperty("corpusApkTimeoutMin", 15);
    /** Number of worst-matching classes to dump in the summary; 0 disables. */
    private static final int WORST_N =
            CorpusFixtures.parseIntProperty("corpusWorstN", 20);

    /**
     * Number of top-impact classes (sorted by absolute missing-line
     * count, not match-%) to additionally dump in the summary.  Useful
     * for finding mid-tier divergences that the match-% rank misses –
     * e.g. a 300-line class at 88 % match drops 36 lines into the
     * mismatch pile, which a 30-line class at 50 % match cannot match.
     * Set to 0 to disable.
     */
    private static final int TOP_IMPACT_N =
            CorpusFixtures.parseIntProperty("corpusTopImpactN", 0);

    /**
     * When {@code true}, normalise per-register variable names
     * ({@code v0_2}, {@code v17}, {@code p3_1} …) to position-relative
     * placeholders before the multiset line-overlap diff.  Splits the
     * "real dad/ divergence vs cosmetic register-renaming noise"
     * question that {@code uf}-style classes (variable-heavy method
     * bodies) introduce into the global parity number.  Off by default
     * – the headline metric still measures byte-for-byte parity – so
     * adding this knob doesn't change the historical baseline.
     * Enable with {@code -DparityNormaliseVars=true}.
     */
    private static final boolean NORMALISE_VARS =
            Boolean.parseBoolean(System.getProperty("parityNormaliseVars", "false"));

    /**
     * Strip leading whitespace from every line before the multiset
     * line-overlap diff.  Splits "the lines are the same but the
     * nesting depth is different" cases from "the lines are actually
     * different" cases – useful for narrowing down the long-tail of
     * worst-N classes where {@code uf}-style indent drift is suspected
     * to dominate.  Off by default to preserve the strict baseline;
     * enable with {@code -DparityNormaliseIndent=true}.
     */
    private static final boolean NORMALISE_INDENT =
            Boolean.parseBoolean(System.getProperty("parityNormaliseIndent", "false"));

    /**
     * Collapse the two syntactically-different representations of an
     * enum switch-table {@code aput} (the static initializer pattern
     * {@code javac} generates for {@code switch (enum) {}}) to a
     * canonical key before the multiset diff.  Upstream emits the
     * scrambled {@code Enum.VALUE.ordinal()[int v_reg] = N;}; JG
     * emits the spec-correct {@code arr[Enum.VALUE.ordinal()] = N;}.
     * Both encode the same {@code (enum-value, ordinal-target)} fact;
     * with this flag set the two collapse to a single key so the
     * line-parity number doesn't penalise JG for being more
     * correct.  Off by default to preserve the strict baseline;
     * enable with {@code -DparityNormaliseSwitchTable=true}.
     */
    private static final boolean NORMALISE_SWITCH_TABLE =
            Boolean.parseBoolean(System.getProperty("parityNormaliseSwitchTable", "false"));

    /**
     * Collapse the two representations of {@code native} method
     * declarations to a canonical key.  Upstream emits the broken
     * {@code public static final native T foo();} (parameter list
     * silently dropped); JG emits the spec-correct
     * {@code public static final native T foo(long p1, …);}.  Both
     * encode the same {@code method-id, return-type} fact; with this
     * flag set the two collapse so SWIG-style JNI bindings (libtorrent,
     * dex2jar, …) stop dominating the top-impact list.  Off by
     * default; enable with {@code -DparityNormaliseNativeDecl=true}.
     */
    private static final boolean NORMALISE_NATIVE_DECL =
            Boolean.parseBoolean(System.getProperty("parityNormaliseNativeDecl", "false"));

    /**
     * Collapse {@code = None;} / {@code = null;} static-field
     * initialisers to a canonical key.  Upstream's decompiler leaks
     * the Python source-language {@code None} literal into Java output
     * whenever a nullable reference field's DEX-stored init value is
     * null; JG emits the spec-correct {@code null}.  Same line
     * everywhere except for the literal token, so collapsing the two
     * lets the corpus diff see the field declarations as identical.
     * Off by default; enable with {@code -DparityNormaliseNullValue=true}.
     */
    private static final boolean NORMALISE_NULL_VALUE =
            Boolean.parseBoolean(System.getProperty("parityNormaliseNullValue", "false"));

    private static Path resolveGoldenDir() {
        String prop = System.getProperty("corpusGoldenDir");
        if (prop != null && !prop.isEmpty()) return Path.of(prop);
        return Path.of("parity-corpus-goldens");
    }

    // ----- Aggregates ---------------------------------------------------------

    private static int totalApks = 0;
    private static int totalClasses = 0;
    private static int classesAt100 = 0;
    private static int classesBelow50 = 0;
    private static int classesNotFound = 0;
    private static long totalExpectedLines = 0;
    private static long totalMatchedLines = 0;
    private static int caseIndex = 0;

    /**
     * Per-class result captured during {@link #measure}, sorted in
     * {@link #summary} to surface the worst-matching cases.  One
     * record per (apk, class) compared; with the full corpus this
     * peaks at ≈ 250 k records (~30 MB) which fits trivially under
     * the 4 GB heap.
     */
    static final class ClassResult {
        final String apk;
        final String descriptor;
        final int matched;
        final int expected;
        ClassResult(String apk, String descriptor, int matched, int expected) {
            this.apk = apk;
            this.descriptor = descriptor;
            this.matched = matched;
            this.expected = expected;
        }
        double pct() { return expected > 0 ? 100.0 * matched / expected : 100.0; }
    }

    private static final List<ClassResult> ALL_RESULTS =
            Collections.synchronizedList(new ArrayList<>(1 << 17));

    /** {@code apk filename -> golden relative path(s) with no JG class}. */
    private static final Map<String, List<String>> NO_CLASS_PATHS =
            Collections.synchronizedMap(new TreeMap<>());

    /**
     * Cross-APK tally of noClass failures by classification category
     * (see {@link #classifyNoClass}).  Surfaces the dominant failure
     * mode at a glance once the corpus diverges from the heuristic –
     * the original baseline ran with all 11 measured APKs at
     * {@code noClass=0}, so anything non-empty here is a regression
     * signal worth reading.
     */
    private static final Map<String, Integer> NO_CLASS_BY_CATEGORY =
            Collections.synchronizedMap(new TreeMap<>());

    // ----- Fixture stream -----------------------------------------------------

    static Stream<Path> corpusApks() {
        return CorpusFixtures.corpusApks();
    }

    // ----- Per-APK measurement ------------------------------------------------

    @ParameterizedTest(name = "{0}")
    @MethodSource("corpusApks")
    @DisplayName("Per-class line match against androguard golden")
    @Timeout(value = 60, unit = TimeUnit.MINUTES)
    void measure(Path apk) throws IOException {
        int caseNumber;
        synchronized (DecompileLineParityCorpusTest.class) {
            caseNumber = ++caseIndex;
        }

        String fileName = apk.getFileName().toString();
        String stem = stripExt(fileName);
        Path apkGoldenDir = GOLDEN_DIR.resolve(stem);
        if (!Files.isDirectory(apkGoldenDir)) {
            // Legacy fallback: older runs of generate_decompile_goldens.py
            // emitted the per-APK subdir with the .apk extension included
            // in the name (e.g. `net.cj.cjhv.gs.tving.apk/` instead of
            // `net.cj.cjhv.gs.tving/`).  The current generator strips the
            // extension, but we still want to pick up trees produced by
            // those older runs without forcing a full regenerate.
            Path withExt = GOLDEN_DIR.resolve(fileName);
            if (Files.isDirectory(withExt)) {
                apkGoldenDir = withExt;
            } else {
                // Don't fail the build – the test is opt-in, and the user
                // running it for the first time should be told what to run
                // rather than handed a stack trace.
                Assumptions.abort(String.format(Locale.ROOT,
                        "[line-parity] goldens missing for %s (expected at %s).%n"
                                + "Generate once via:%n"
                                + "    ./gradlew regenerateCorpusGoldens%n"
                                + "or directly:%n"
                                + "    python3 scripts/parity/generate_decompile_goldens.py "
                                + "--inputs %s --outputs %s",
                        stem, apkGoldenDir, APK_DIR, GOLDEN_DIR));
                return;
            }
        }

        long perApkDeadline = System.currentTimeMillis()
                + (long) APK_TIMEOUT_MIN * 60_000L;

        // Single JandroGuard live at a time – mirrors the corpus crash /
        // body-density tests so 4 GB heap is sufficient regardless of
        // corpus size.  The decompileClass cache inside dad/ is per
        // invocation; nothing leaks between APKs.
        JandroGuard jg = JandroGuard.fromAPK(apk);

        // Index internal classes by their DEX descriptor so the golden's
        // path-derived descriptor (see pathToDescriptor below) maps
        // straight to its ClassAnalysis – no simple-name collisions.
        Map<String, ClassAnalysis> byDescriptor = new HashMap<>();
        for (ClassAnalysis ca : jg.getClasses()) {
            if (ca.isExternal()) continue;
            byDescriptor.put(ca.getName(), ca);
        }

        int classesCompared = 0;
        int at100 = 0;
        int below50 = 0;
        int notFound = 0;
        long expected = 0;
        long matched = 0;
        boolean timedOut = false;

        try (Stream<Path> walk = Files.walk(apkGoldenDir)) {
            List<Path> javas = walk
                    .filter(p -> p.getFileName().toString().endsWith(".java"))
                    .sorted()
                    .collect(Collectors.toList());

            for (Path golden : javas) {
                if (System.currentTimeMillis() > perApkDeadline) {
                    timedOut = true;
                    break;
                }

                String descriptor = pathToDescriptor(apkGoldenDir.relativize(golden));
                ClassAnalysis ca = byDescriptor.get(descriptor);
                if (ca == null) {
                    notFound++;
                    String category = classifyNoClass(descriptor, byDescriptor);
                    synchronized (NO_CLASS_BY_CATEGORY) {
                        NO_CLASS_BY_CATEGORY.merge(category, 1, Integer::sum);
                    }
                    NO_CLASS_PATHS.computeIfAbsent(
                                    apk.getFileName().toString(),
                                    k -> Collections.synchronizedList(new ArrayList<>()))
                            .add("[" + category + "] " + apkGoldenDir.relativize(golden));
                    continue;
                }

                String exp;
                try {
                    exp = Files.readString(golden, StandardCharsets.UTF_8);
                } catch (IOException e) {
                    // Skip unreadable golden but don't crash the suite.
                    continue;
                }

                String act;
                try {
                    act = jg.decompileClass(ca);
                } catch (Throwable t) {
                    // dad/ catches its own throws and returns
                    // "// Decompilation failed: ..." – anything that
                    // escapes is StackOverflowError-class.  Treat as
                    // empty for line-diff purposes.
                    act = "";
                }

                DiffStats st = lineDiff(exp, act);
                classesCompared++;
                expected += st.expectedLines;
                matched += st.matchedLines;
                if (st.expectedLines > 0 && st.matchedLines == st.expectedLines) {
                    at100++;
                } else if (st.expectedLines > 0
                        && 2L * st.matchedLines < st.expectedLines) {
                    below50++;
                }
                // Always record the per-class result – three different
                // summary sections (match-% distribution, worst-N,
                // top-impact-N) each consume {@link #ALL_RESULTS} and
                // gating on WORST_N alone meant setting it to zero
                // silently killed the distribution histogram too.
                ALL_RESULTS.add(new ClassResult(
                        apk.getFileName().toString(), descriptor,
                        st.matchedLines, st.expectedLines));
            }
        }

        synchronized (DecompileLineParityCorpusTest.class) {
            totalApks++;
            totalClasses += classesCompared;
            classesAt100 += at100;
            classesBelow50 += below50;
            classesNotFound += notFound;
            totalExpectedLines += expected;
            totalMatchedLines += matched;
        }

        long denom = Math.max(1, expected);
        double pct = 100.0 * matched / denom;
        System.out.printf(Locale.ROOT,
                "[line-parity %3d] %-50s  classes=%-6d  matched/expected=%d/%d (%.2f%%)  "
                        + "100%%=%-5d  <50%%=%-5d  noClass=%-3d%s%n",
                caseNumber, apk.getFileName(), classesCompared, matched, expected, pct,
                at100, below50, notFound,
                timedOut ? "  [TIMED-OUT]" : "");
    }

    // ----- Helpers ------------------------------------------------------------

    private static String stripExt(String filename) {
        int dot = filename.lastIndexOf('.');
        return dot < 0 ? filename : filename.substring(0, dot);
    }

    /**
     * Reconstruct the DEX descriptor from a golden's relative path under
     * its APK directory.  {@code "Foo.java"} → {@code "LFoo;"};
     * {@code "com/foo/Bar.java"} → {@code "Lcom/foo/Bar;"}.  Tolerates
     * Windows path separators just in case.
     */
    private static String pathToDescriptor(Path rel) {
        String s = rel.toString().replace('\\', '/');
        if (s.endsWith(".java")) s = s.substring(0, s.length() - ".java".length());
        return "L" + s + ";";
    }

    /**
     * Categorise a {@code pathToDescriptor} result that didn't resolve
     * in {@code byDescriptor}.  Returns a short tag the summary uses
     * to break the {@code noClass} count down by failure mode.  The
     * categories form a hierarchy and the first match wins:
     *
     * <ul>
     *   <li>{@code case-mismatch} – a case-insensitive equal exists in
     *       {@code byDescriptor}.  Signals that the golden tree was
     *       generated on a case-insensitive APFS volume and two case-
     *       distinct DEX classes (typical d8 / desugar output:
     *       {@code j$/util/stream/n4} vs {@code N4}) collapsed into one
     *       file.  Fix: pass {@code --case-sensitive} to
     *       {@code generate_decompile_goldens.py}.</li>
     *   <li>{@code inner-only-mismatch} – the descriptor contains
     *       {@code $} and the outer class (everything up to the first
     *       {@code $}) IS in {@code byDescriptor}.  Signals that the
     *       inner class was elided by JG's class enumeration but the
     *       outer class is still there.  Worth pinning – an honest
     *       enumeration parity gap.</li>
     *   <li>{@code orphan} – none of the above.  Genuinely no JG class
     *       anywhere near this descriptor.  Suggests the golden was
     *       emitted for a DEX class that JG.getClasses() did not
     *       surface at all, or that {@code pathToDescriptor} mis-spelt
     *       the descriptor in a way the case / inner-class checks
     *       cannot recover.</li>
     * </ul>
     */
    static String classifyNoClass(String descriptor, Map<String, ClassAnalysis> byDescriptor) {
        for (String key : byDescriptor.keySet()) {
            if (key.equalsIgnoreCase(descriptor)) return "case-mismatch";
        }
        int dollar = descriptor.indexOf('$');
        if (dollar > 0 && descriptor.endsWith(";")) {
            String outer = descriptor.substring(0, dollar) + ";";
            if (byDescriptor.containsKey(outer)) return "inner-only-mismatch";
        }
        return "orphan";
    }

    /** Line-overlap stats between an expected and an actual source. */
    static final class DiffStats {
        int expectedLines;
        int matchedLines;
    }

    /**
     * Order-insensitive line-overlap metric (multi-set).  Same primitive
     * {@link com.jandroguard.parity.decompile.DecompileGoldenParityTest}
     * uses on small fixtures: cheap to compute, robust against trivial
     * re-ordering, and sensitive enough to catch real regressions.
     *
     * <p>When {@link #NORMALISE_VARS} is set, every line is run through
     * {@link #normaliseVars} before being inserted into / looked up in
     * the bag, so {@code v17_2} / {@code v41_0} / {@code p3} divergences
     * collapse to position-relative placeholders.  See the field's
     * javadoc for why this exists.</p>
     */
    private static DiffStats lineDiff(String expected, String actual) {
        DiffStats s = new DiffStats();
        Map<String, Integer> bag = new HashMap<>();
        for (String line : actual.split("\\R", -1)) {
            bag.merge(normaliseLine(line), 1, Integer::sum);
        }
        for (String line : expected.split("\\R", -1)) {
            s.expectedLines++;
            String key = normaliseLine(line);
            Integer cnt = bag.get(key);
            if (cnt != null && cnt > 0) {
                s.matchedLines++;
                bag.put(key, cnt - 1);
            }
        }
        return s;
    }

    /** Apply the active normalisation flags to a single source line. */
    private static String normaliseLine(String line) {
        String s = line;
        if (NORMALISE_NATIVE_DECL)  s = normaliseNativeDecl(s);
        if (NORMALISE_SWITCH_TABLE) s = normaliseSwitchTable(s);
        if (NORMALISE_NULL_VALUE)   s = normaliseNullValue(s);
        if (NORMALISE_VARS)         s = normaliseVars(s);
        if (NORMALISE_INDENT)       s = s.replaceFirst("^\\s+", "");
        return s;
    }

    /**
     * Pattern matching field-initialiser tail of the form
     * {@code = None;} or {@code = null;} (possibly with trailing
     * whitespace, no other characters between the token and the
     * semicolon).  We deliberately don't try to recognise the whole
     * field declaration – a leaf substitution on the rhs of {@code =}
     * is enough to collapse the two representations, and keeps the
     * pattern safe against other lines containing {@code null}
     * inside expressions.
     */
    static final Pattern NULL_OR_NONE_INIT =
            Pattern.compile("=\\s*(None|null)\\s*;\\s*$");

    /** Map {@code = None;} / {@code = null;} to a single canonical key. */
    static String normaliseNullValue(String line) {
        Matcher m = NULL_OR_NONE_INIT.matcher(line);
        if (!m.find()) return line;
        return line.substring(0, m.start()) + "= @null;";
    }

    /**
     * Pattern for a {@code native} method declaration's prototype.
     * Captures: leading-whitespace, modifiers-and-return-type, method
     * name; the rest (parameter list and trailing semicolon) is
     * discarded.  The pattern intentionally requires {@code native} to
     * appear in the modifier list so we don't accidentally collapse
     * concrete prototypes that share the same signature shape.
     */
    static final Pattern NATIVE_DECL = Pattern.compile(
            "^(\\s*)([A-Za-z_][A-Za-z0-9_\\.$\\[\\]<> ,?]*\\bnative\\b[A-Za-z0-9_\\.$\\[\\]<> ,?]*\\s+)"
                    + "([A-Za-z_][A-Za-z0-9_$]*)\\s*\\(.*\\)\\s*;\\s*$");

    /**
     * Collapse upstream's argument-stripped {@code native foo();} and
     * JG's full-signature {@code native foo(long p1, …);} to the same
     * canonical key {@code @native-decl <modifiers-and-return> <name>}.
     */
    static String normaliseNativeDecl(String line) {
        Matcher m = NATIVE_DECL.matcher(line);
        if (!m.matches()) return line;
        return m.group(1) + "@native-decl " + m.group(2).trim() + " " + m.group(3);
    }

    /**
     * Pattern for the scrambled upstream emit:
     * {@code     Some.Enum.VALUE.ordinal()[int v17_3] = 4;}
     * (no group escapes – ordinary class identifiers, an int register
     * literal subscript, and a numeric value.)
     */
    static final Pattern SWITCH_TABLE_GOLDEN = Pattern.compile(
            "^(\\s*)([\\w\\.$]+)\\.ordinal\\(\\)\\[int [vp]\\d+(?:_\\d+)?\\]\\s*=\\s*(\\d+);\\s*$");

    /**
     * Pattern for the JG / spec-correct emit:
     * {@code     com.foo.X.b[Some.Enum.VALUE.ordinal()] = 4;}
     * The array identifier may itself include {@code $} (inner-class
     * marker) and dots; we match it as a single chunk and recover the
     * enum-value identifier on the inside.
     */
    static final Pattern SWITCH_TABLE_JG = Pattern.compile(
            "^(\\s*)[\\w\\.$\\[\\]]+\\[([\\w\\.$]+)\\.ordinal\\(\\)\\]\\s*=\\s*(\\d+);\\s*$");

    /**
     * Collapse the two switch-table {@code aput} representations to a
     * canonical key so that {@code parityNormaliseSwitchTable=true}
     * lines them up across the multiset diff.
     */
    static String normaliseSwitchTable(String line) {
        Matcher m = SWITCH_TABLE_GOLDEN.matcher(line);
        if (m.matches()) {
            return m.group(1) + "@switch-table["
                    + m.group(2) + "]=" + m.group(3);
        }
        m = SWITCH_TABLE_JG.matcher(line);
        if (m.matches()) {
            return m.group(1) + "@switch-table["
                    + m.group(2) + "]=" + m.group(3);
        }
        return line;
    }

    /**
     * Variable-name agnostic line normaliser.  Replaces every register
     * token ({@code v\d+(?:_\d+)?}) and parameter token
     * ({@code p\d+(?:_\d+)?}) with a position-relative placeholder
     * ({@code @v0}, {@code @v1}, … and {@code @p0}, {@code @p1}, …)
     * assigned in order of first appearance within the line.  Two
     * lines that differ only in register IDs collapse to the same
     * normalised key, while lines that genuinely differ keep different
     * keys (because two distinct golden tokens still get two distinct
     * placeholders).  Cheap – allocates a small per-line map only when
     * a token actually fires; lines with no register tokens (most
     * declarations, braces, etc.) round-trip with no changes.
     */
    static final Pattern VAR_TOKEN = Pattern.compile(
            "\\b(?:v\\d+(?:_\\d+)?|p\\d+(?:_\\d+)?)\\b");

    static String normaliseVars(String line) {
        Matcher m = VAR_TOKEN.matcher(line);
        if (!m.find()) return line;
        StringBuilder out = new StringBuilder(line.length() + 8);
        Map<String, String> mapping = new LinkedHashMap<>();
        int vCount = 0, pCount = 0;
        int last = 0;
        do {
            out.append(line, last, m.start());
            String tok = m.group();
            String norm = mapping.get(tok);
            if (norm == null) {
                norm = tok.charAt(0) == 'v' ? "@v" + (vCount++) : "@p" + (pCount++);
                mapping.put(tok, norm);
            }
            out.append(norm);
            last = m.end();
        } while (m.find());
        out.append(line, last, line.length());
        return out.toString();
    }

    // ----- Baseline summary ---------------------------------------------------

    @AfterAll
    static void summary() {
        if (totalApks == 0) {
            System.out.println("[line-parity] no APKs found under " + APK_DIR
                    + " – set -DcorpusApkDir=/path or CORPUS_APK_DIR env var.");
            return;
        }

        long denom = Math.max(1, totalExpectedLines);
        double pct = 100.0 * totalMatchedLines / denom;

        java.util.List<String> flags = new ArrayList<>();
        if (NORMALISE_VARS)         flags.add("variable-name");
        if (NORMALISE_INDENT)       flags.add("indent");
        if (NORMALISE_SWITCH_TABLE) flags.add("switch-table");
        if (NORMALISE_NATIVE_DECL)  flags.add("native-decl");
        if (NORMALISE_NULL_VALUE)   flags.add("null-value");
        String normLabel = flags.isEmpty() ? "" : " (" + String.join(" + ", flags) + " normalised)";
        System.out.printf(Locale.ROOT,
                "%n[line-parity] BASELINE%s — %d APK(s), %d class(es) compared%n",
                normLabel, totalApks, totalClasses);
        System.out.printf(Locale.ROOT,
                "[line-parity]   total expected lines      : %d%n", totalExpectedLines);
        System.out.printf(Locale.ROOT,
                "[line-parity]   total matched lines       : %d (%.2f%%)%n",
                totalMatchedLines, pct);
        System.out.printf(Locale.ROOT,
                "[line-parity]   classes at 100%% match     : %d", classesAt100);
        if (totalClasses > 0) {
            System.out.printf(Locale.ROOT, "  (%.2f%% of compared)",
                    100.0 * classesAt100 / totalClasses);
        }
        System.out.println();
        System.out.printf(Locale.ROOT,
                "[line-parity]   classes < 50%% match       : %d%n", classesBelow50);
        if (classesNotFound > 0) {
            System.out.printf(Locale.ROOT,
                    "[line-parity]   goldens with no JG class  : %d  "
                            + "(class-enumeration parity issue – worth investigating)%n",
                    classesNotFound);
        }
        System.out.println("[line-parity] (baseline – aim for matched/expected and "
                + "100%-class-count to trend up.)");

        // ----- Match-% distribution diagnostic --------------------------------
        //
        // Bucket every compared class by its match-% so we can see at
        // a glance where the residual mismatch lives.  The worst-N
        // dump above surfaces individual offenders; this section
        // shows the long-tail shape (e.g. "lots of 80-90% classes"
        // versus "everything's 100% or near-zero").

        if (!ALL_RESULTS.isEmpty()) {
            int[] buckets = new int[11];     // 0=[0,10), 1=[10,20), ..., 9=[90,100), 10=[100,100]
            long[] missingPerBucket = new long[11];
            synchronized (ALL_RESULTS) {
                for (ClassResult r : ALL_RESULTS) {
                    double p = r.pct();
                    int idx = p >= 100.0 ? 10 : Math.min(9, (int) (p / 10.0));
                    buckets[idx]++;
                    missingPerBucket[idx] += (r.expected - r.matched);
                }
            }
            System.out.println();
            System.out.println("[line-parity] match-% distribution (classes × missing-lines per bucket):");
            String[] labels = {
                    "[ 0, 10)", "[10, 20)", "[20, 30)", "[30, 40)", "[40, 50)",
                    "[50, 60)", "[60, 70)", "[70, 80)", "[80, 90)", "[90,100)", "[100]   "
            };
            for (int i = 0; i < 11; i++) {
                if (buckets[i] == 0 && missingPerBucket[i] == 0) continue;
                System.out.printf(Locale.ROOT,
                        "  %s  classes=%6d   missing-lines=%8d%n",
                        labels[i], buckets[i], missingPerBucket[i]);
            }
        }

        // ----- Worst-N diagnostic ---------------------------------------------

        if (WORST_N > 0 && !ALL_RESULTS.isEmpty()) {
            List<ClassResult> sorted;
            synchronized (ALL_RESULTS) {
                sorted = new ArrayList<>(ALL_RESULTS);
            }
            // Order: worst match% first; on ties (e.g. lots of "0 matched
            // out of N" cases) put the larger expected-line counts first
            // so we look at the most-impactful gaps before tiny ones.
            sorted.sort(Comparator
                    .comparingDouble((ClassResult r) -> r.pct())
                    .thenComparing(Comparator.comparingInt((ClassResult r) -> r.expected).reversed()));
            int n = Math.min(WORST_N, sorted.size());
            System.out.printf(Locale.ROOT,
                    "%n[line-parity] worst %d classes by match%% (lowest first; "
                            + "ties broken by larger expected-line count first):%n", n);
            for (int i = 0; i < n; i++) {
                ClassResult r = sorted.get(i);
                System.out.printf(Locale.ROOT,
                        "  %-50s  %-65s  %5d/%-6d (%6.2f%%)%n",
                        r.apk, r.descriptor, r.matched, r.expected, r.pct());
            }
        }

        // ----- Top-impact diagnostic (mid-tier divergence finder) -------------
        //
        // Sort by absolute missing-line count instead of match-%.  This
        // surfaces classes the worst-N filter doesn't catch – e.g. a
        // 300-line class stuck at 88 % is 36 lines of mismatch, which
        // a 30-line class at 50 % can't compete with on rank but
        // contributes more to the global parity gap.  Off by default;
        // enable with -DcorpusTopImpactN=N.

        if (TOP_IMPACT_N > 0 && !ALL_RESULTS.isEmpty()) {
            List<ClassResult> sorted;
            synchronized (ALL_RESULTS) {
                sorted = new ArrayList<>(ALL_RESULTS);
            }
            sorted.sort(Comparator
                    .comparingInt((ClassResult r) -> -(r.expected - r.matched)));
            int n = Math.min(TOP_IMPACT_N, sorted.size());
            System.out.printf(Locale.ROOT,
                    "%n[line-parity] top %d classes by absolute missing lines "
                            + "(largest first):%n", n);
            for (int i = 0; i < n; i++) {
                ClassResult r = sorted.get(i);
                int miss = r.expected - r.matched;
                if (miss <= 0) break;
                System.out.printf(Locale.ROOT,
                        "  %-50s  %-65s  miss=%-5d  %5d/%-6d (%6.2f%%)%n",
                        r.apk, r.descriptor, miss, r.matched, r.expected, r.pct());
            }
        }

        // ----- noClass diagnostic --------------------------------------------

        if (!NO_CLASS_PATHS.isEmpty()) {
            int totalNoClass = 0;
            synchronized (NO_CLASS_PATHS) {
                for (List<String> v : NO_CLASS_PATHS.values()) {
                    synchronized (v) { totalNoClass += v.size(); }
                }
            }
            System.out.printf(Locale.ROOT,
                    "%n[line-parity] noClass goldens (%d total) – grouped by APK "
                            + "(file paths relative to that APK's golden dir, "
                            + "prefixed by failure category – see classifyNoClass "
                            + "javadoc for definitions):%n",
                    totalNoClass);
            // Headline category breakdown first so the dominant failure
            // mode is visible at a glance before the per-APK dump.
            synchronized (NO_CLASS_BY_CATEGORY) {
                if (!NO_CLASS_BY_CATEGORY.isEmpty()) {
                    System.out.println("[line-parity]   categories:");
                    for (Map.Entry<String, Integer> e
                            : NO_CLASS_BY_CATEGORY.entrySet()) {
                        System.out.printf(Locale.ROOT,
                                "    %-22s  %d%n", e.getKey(), e.getValue());
                    }
                }
            }
            synchronized (NO_CLASS_PATHS) {
                for (Map.Entry<String, List<String>> e : NO_CLASS_PATHS.entrySet()) {
                    List<String> paths;
                    synchronized (e.getValue()) {
                        paths = new ArrayList<>(e.getValue());
                    }
                    Collections.sort(paths);
                    System.out.printf(Locale.ROOT, "  %s  (%d):%n",
                            e.getKey(), paths.size());
                    for (String p : paths) {
                        System.out.printf("    %s%n", p);
                    }
                }
            }
        }
    }
}
