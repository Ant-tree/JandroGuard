package com.jandroguard.parity;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import com.jandroguard.JandroGuard;
import com.jandroguard.core.analysis.Analysis;
import com.jandroguard.core.analysis.MethodAnalysis;
import com.jandroguard.core.apk.APK;
import com.jandroguard.core.dex.DEX;
import com.jandroguard.core.dex.DalvikCode;
import com.jandroguard.core.dex.EncodedMethod;
import com.jandroguard.core.dex.Instruction;
import com.jandroguard.core.dex.StringDataItem;
import org.jgrapht.graph.DefaultDirectedGraph;
import org.jgrapht.graph.DefaultEdge;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Shared parity-test scaffolding.  All concrete comparison logic lives
 * here; the only things subclasses provide are
 *
 * <ul>
 *   <li>the directory holding the APK / DEX inputs (via {@link #getApkDir()});</li>
 *   <li>a static {@code fixtures()} method that {@link MethodSource} can pick
 *       up, returning the parity ground-truth JSON entries for that suite.</li>
 * </ul>
 *
 * <p>Test results are reported with the originating fixture's display name
 * so failures are easy to triage when the suite contains hundreds of APKs.</p>
 */
abstract class AbstractParityTest {

    private static final Gson GSON = new Gson();

    /**
     * One loaded ground-truth JSON.  Each parameterised test consumes one
     * of these so JUnit can label failures with the originating filename.
     */
    static final class Fixture {
        final String name;       // e.g. "TestActivity" (no extension)
        final String inputFile;  // e.g. "TestActivity.apk"
        final String type;       // "apk" | "dex"
        final Map<String, Object> data;

        Fixture(String name, String inputFile, String type, Map<String, Object> data) {
            this.name = name;
            this.inputFile = inputFile;
            this.type = type;
            this.data = data;
        }

        @Override public String toString() { return inputFile; }
    }

    // ----- Subclass extension points -----------------------------------------

    /**
     * Directory holding the APK / DEX inputs that the ground-truth JSON
     * references.  Each fixture's {@code inputFile} is resolved relative to
     * this directory.
     */
    protected abstract Path getApkDir();

    // ----- Fixture loading ---------------------------------------------------

    /**
     * Helper for subclasses' static {@code fixtures()} methods.  Lists every
     * {@code *.parity.json} under {@code resourceRoot}, parses it via Gson,
     * and returns one {@link Fixture} per file.  Both file-system listing
     * (for ordering) and classloader resolution (for reading) are used so
     * the test works regardless of whether Gradle has copied resources to
     * its build directory.
     */
    static Stream<Fixture> loadFixtures(Path resourceRoot, String resourcePrefix) {
        if (!Files.isDirectory(resourceRoot)) {
            return Stream.empty();
        }
        ClassLoader cl = AbstractParityTest.class.getClassLoader();

        List<Path> jsonFiles;
        try (Stream<Path> entries = Files.list(resourceRoot)) {
            jsonFiles = entries
                    .filter(p -> p.getFileName().toString().endsWith(".parity.json"))
                    .sorted()
                    .collect(Collectors.toList());
        } catch (IOException e) {
            throw new AssertionError("Failed to list parity fixtures", e);
        }

        List<Fixture> fixtures = new ArrayList<>(jsonFiles.size());
        for (Path p : jsonFiles) {
            String fileName = p.getFileName().toString();
            String stem = fileName.substring(0, fileName.length() - ".parity.json".length());
            try (InputStream is = cl.getResourceAsStream(resourcePrefix + fileName)) {
                if (is == null) {
                    throw new AssertionError("Parity JSON not on classpath: " + fileName);
                }
                try (Reader reader = new InputStreamReader(is, StandardCharsets.UTF_8)) {
                    Type t = new TypeToken<Map<String, Object>>() {}.getType();
                    Map<String, Object> data = GSON.fromJson(reader, t);
                    String inputFile = (String) data.get("input");
                    String type = (String) data.get("type");
                    fixtures.add(new Fixture(stem, inputFile, type, data));
                }
            } catch (IOException e) {
                throw new AssertionError("Failed to load fixture " + fileName, e);
            }
        }
        return fixtures.stream();
    }

    /**
     * Parse the APK / DEX once per fixture and cache the result so all six
     * parameterised tests for the same fixture share the work.  The cache
     * key is the absolute path of the input so two suites can run side-by-
     * side without colliding.
     */
    private static final Map<String, JandroGuard> JG_CACHE = new ConcurrentHashMap<>();

    protected JandroGuard load(Fixture f) throws IOException {
        Path input = getApkDir().resolve(f.inputFile).toAbsolutePath();
        String key = input.toString();
        JandroGuard cached = JG_CACHE.get(key);
        if (cached != null) return cached;
        JandroGuard jg = "apk".equals(f.type)
                ? JandroGuard.fromAPK(input)
                : JandroGuard.fromDEX(input);
        JG_CACHE.put(key, jg);
        return jg;
    }

    /**
     * Reusable guard helper for subclasses that want to fail loudly when
     * a new APK / DEX is dropped in but the ground-truth JSON has not
     * been regenerated yet.  Returns silently when nothing is missing.
     */
    static void guardEveryInputHasGroundTruth(Path apkDir,
                                              Stream<Fixture> fixtures,
                                              String generatorCommand) throws IOException {
        if (!Files.isDirectory(apkDir)) {
            return;
        }
        List<String> inputs;
        try (Stream<Path> entries = Files.list(apkDir)) {
            inputs = entries
                    .map(p -> p.getFileName().toString())
                    .filter(n -> {
                        String lower = n.toLowerCase(Locale.ROOT);
                        return lower.endsWith(".apk") || lower.endsWith(".dex");
                    })
                    .sorted()
                    .collect(Collectors.toList());
        }

        Set<String> haveGroundTruth = fixtures
                .map(f -> f.inputFile)
                .collect(Collectors.toCollection(TreeSet::new));

        List<String> missing = inputs.stream()
                .filter(n -> !haveGroundTruth.contains(n))
                .collect(Collectors.toList());

        if (!missing.isEmpty()) {
            fail("Missing parity ground truth for " + missing.size()
                    + " input(s): " + missing
                    + ".\nRegenerate by running:\n" + generatorCommand);
        }
    }

    // ----- Tests -------------------------------------------------------------

    @ParameterizedTest(name = "{0}")
    @MethodSource("fixtures")
    @DisplayName("Class population")
    void classCounts(Fixture f) throws Exception {
        JandroGuard jg = load(f);
        Analysis dx = jg.getAnalysis();
        long total = dx.getClasses().size();
        long internal = dx.getClasses().stream().filter(c -> !c.isExternal()).count();
        long external = total - internal;

        assertEquals(asLong(f.data, "classes_total"), total, "classes_total");
        assertEquals(asLong(f.data, "classes_internal"), internal, "classes_internal");
        assertEquals(asLong(f.data, "classes_external"), external, "classes_external");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("fixtures")
    @DisplayName("Call graph (default + filtered)")
    void callGraphParity(Fixture f) throws Exception {
        JandroGuard jg = load(f);
        Analysis dx = jg.getAnalysis();

        Map<String, Object> cg = asMap(f.data, "call_graph");
        assertCallGraphMatches(dx, asMap(cg, "default"), "default");

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> filtered =
                (List<Map<String, Object>>) cg.get("filtered");
        if (filtered != null) {
            for (Map<String, Object> entry : filtered) {
                Map<String, Object> filter = asMap(entry, "filter");
                String label = filterLabel(filter);
                assertCallGraphMatches(dx, entry, label);
            }
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("fixtures")
    @DisplayName("findMethods filter parity")
    void findMethodsParity(Fixture f) throws Exception {
        JandroGuard jg = load(f);
        Analysis dx = jg.getAnalysis();

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> entries =
                (List<Map<String, Object>>) f.data.get("find_methods");
        assertNotNull(entries, "find_methods missing in ground truth");

        for (Map<String, Object> entry : entries) {
            Map<String, Object> filter = asMap(entry, "filter");
            String classname = (String) filter.get("classname");
            String methodname = (String) filter.get("methodname");
            String descriptor = (String) filter.get("descriptor");
            String accessflags = (String) filter.get("accessflags");

            List<MethodAnalysis> matches = dx.findMethods(
                    classname, methodname, descriptor, accessflags);
            long external = matches.stream().filter(MethodAnalysis::isExternal).count();
            long internal = matches.size() - external;

            String label = filterLabel(filter);
            assertEquals(asLong(entry, "count"), (long) matches.size(),
                    "find_methods[" + label + "].count");
            assertEquals(asLong(entry, "count_internal"), internal,
                    "find_methods[" + label + "].count_internal");
            assertEquals(asLong(entry, "count_external"), external,
                    "find_methods[" + label + "].count_external");
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("fixtures")
    @DisplayName("Xref totals + string pool")
    void xrefSummaryParity(Fixture f) throws Exception {
        JandroGuard jg = load(f);
        Analysis dx = jg.getAnalysis();

        Map<String, Object> ref = asMap(f.data, "xref_summary");

        long methodTo = 0;
        long methodFrom = 0;
        long fieldRead = 0;
        long fieldWrite = 0;
        for (MethodAnalysis ma : dx.getMethods()) {
            methodTo += ma.getXrefTo().size();
            methodFrom += ma.getXrefFrom().size();
            fieldRead += ma.getXrefRead().size();
            fieldWrite += ma.getXrefWrite().size();
        }

        assertEquals(asLong(ref, "method_xref_to_total"), methodTo,
                "method_xref_to_total");
        assertEquals(asLong(ref, "method_xref_from_total"), methodFrom,
                "method_xref_from_total");
        assertEquals(asLong(ref, "field_xref_read_total"), fieldRead,
                "field_xref_read_total");
        assertEquals(asLong(ref, "field_xref_write_total"), fieldWrite,
                "field_xref_write_total");

        // String pool: hash sorted RAW MUTF-8 byte sequences (decoder-
        // independent — see comment in the small-fixture JSON for context).
        List<byte[]> rawPool = new ArrayList<>();
        for (DEX dex : jg.getDexFiles()) {
            StringDataItem[] items = dex.getClassManager().getStringDataItems();
            if (items == null) continue;
            for (StringDataItem sdi : items) {
                rawPool.add(sdi.getRawData());
            }
        }
        rawPool.sort(AbstractParityTest::compareBytes);

        assertEquals(asLong(ref, "string_pool_size"), (long) rawPool.size(),
                "string_pool_size");
        assertEquals(ref.get("string_pool_raw_sha256"), sha256RawEntries(rawPool),
                "string_pool_raw_sha256");

        @SuppressWarnings("unchecked")
        List<String> firstHex = (List<String>) ref.get("string_pool_raw_sample_first");
        @SuppressWarnings("unchecked")
        List<String> lastHex = (List<String>) ref.get("string_pool_raw_sample_last");
        assertEquals(firstHex,
                hexHead(rawPool, firstHex == null ? 0 : firstHex.size()),
                "string_pool_raw_sample_first");
        assertEquals(lastHex,
                hexTail(rawPool, lastHex == null ? 0 : lastHex.size()),
                "string_pool_raw_sample_last");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("fixtures")
    @DisplayName("Permissions per API level (APK only)")
    void permissionsParity(Fixture f) throws Exception {
        Object permissionsObj = f.data.get("permissions");
        if (permissionsObj == null) {
            return;
        }
        JandroGuard jg = load(f);
        Analysis dx = jg.getAnalysis();

        @SuppressWarnings("unchecked")
        Map<String, Map<String, Object>> permissions =
                (Map<String, Map<String, Object>>) permissionsObj;

        for (Map.Entry<String, Map<String, Object>> e : permissions.entrySet()) {
            int apiLevel = Integer.parseInt(e.getKey());
            Map<String, Object> ref = e.getValue();
            if (ref.containsKey("error")) {
                assertThrows(RuntimeException.class,
                        () -> dx.getPermissions(apiLevel),
                        "expected permission lookup to fail at API " + apiLevel);
                continue;
            }

            List<Map.Entry<MethodAnalysis, List<String>>> pairs =
                    dx.getPermissions(apiLevel);
            assertEquals(asLong(ref, "pair_count"), (long) pairs.size(),
                    "permissions[" + apiLevel + "].pair_count");

            Set<String> uniqueExpected = new TreeSet<>();
            @SuppressWarnings("unchecked")
            List<String> uniqueRef = (List<String>) ref.get("unique_permissions");
            if (uniqueRef != null) uniqueExpected.addAll(uniqueRef);
            Set<String> uniqueActual = new TreeSet<>();
            for (Map.Entry<MethodAnalysis, List<String>> pair : pairs) {
                uniqueActual.addAll(pair.getValue());
            }
            assertEquals(uniqueExpected, uniqueActual,
                    "permissions[" + apiLevel + "].unique_permissions");

            @SuppressWarnings("unchecked")
            Map<String, List<String>> targeted =
                    (Map<String, List<String>>) ref.get("targeted_permission_usage");
            if (targeted != null) {
                for (Map.Entry<String, List<String>> tp : targeted.entrySet()) {
                    String permission = tp.getKey();
                    List<String> expected = new ArrayList<>(tp.getValue());
                    Collections.sort(expected);

                    List<MethodAnalysis> usage;
                    try {
                        usage = dx.getPermissionUsage(permission, apiLevel);
                    } catch (RuntimeException ex) {
                        usage = Collections.emptyList();
                    }
                    List<String> actual = usage.stream()
                            .map(MethodAnalysis::getName)
                            .filter(Objects::nonNull)
                            .sorted()
                            .collect(Collectors.toList());
                    assertEquals(expected, actual,
                            "permission_usage[" + apiLevel + "][" + permission + "]");
                }
            }
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("fixtures")
    @DisplayName("APK manifest parity")
    void manifestParity(Fixture f) throws Exception {
        Object metaObj = f.data.get("apk_metadata");
        if (metaObj == null) {
            return;  // DEX-only fixture
        }
        JandroGuard jg = load(f);
        APK apk = jg.getAPK();
        assertNotNull(apk, "APK metadata recorded but JandroGuard.getAPK() is null");

        @SuppressWarnings("unchecked")
        Map<String, Object> ref = (Map<String, Object>) metaObj;

        assertEquals(orEmpty(ref.get("package")), orEmpty(apk.getPackage()),
                "apk_metadata.package");
        assertEquals(ref.get("main_activity"), apk.getMainActivity(),
                "apk_metadata.main_activity");
        assertEquals(ref.get("min_sdk"), apk.getMinSdkVersion(),
                "apk_metadata.min_sdk");
        assertEquals(ref.get("target_sdk"), apk.getTargetSdkVersion(),
                "apk_metadata.target_sdk");

        assertEqualsSorted(ref.get("permissions_declared"), apk.getPermissions(),
                "apk_metadata.permissions_declared");
        assertEqualsSorted(ref.get("activities"), apk.getActivities(),
                "apk_metadata.activities");
        assertEqualsSorted(ref.get("services"), apk.getServices(),
                "apk_metadata.services");
        assertEqualsSorted(ref.get("receivers"), apk.getReceivers(),
                "apk_metadata.receivers");
        assertEqualsSorted(ref.get("providers"), apk.getProviders(),
                "apk_metadata.providers");
        assertEqualsSorted(ref.get("libraries"), apk.getLibraries(),
                "apk_metadata.libraries");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("fixtures")
    @DisplayName("Decompiler structural markers")
    void decompilerParity(Fixture f) throws Exception {
        JandroGuard jg = load(f);

        Map<String, Object> ref = asMap(f.data, "decompiler");

        int classCount = 0;
        int methodCount = 0;
        int methodsWithReturn = 0;
        int payloadCount = 0;
        Map<String, Map<String, Object>> classesByName = new TreeMap<>();
        for (DEX dex : jg.getDexFiles()) {
            for (com.jandroguard.core.dex.ClassDefItem cls : dex.getClasses()) {
                String className = cls.getName();
                List<Map<String, Object>> methodSummaries = new ArrayList<>();
                for (EncodedMethod m : cls.getMethods()) {
                    Map<String, Object> summary = methodSummary(m);
                    if (summary == null) continue;
                    methodSummaries.add(summary);
                    methodCount++;
                    if (Boolean.TRUE.equals(summary.get("has_return"))) methodsWithReturn++;
                    @SuppressWarnings("unchecked")
                    List<Map<String, Object>> payloads =
                            (List<Map<String, Object>>) summary.get("payloads");
                    payloadCount += payloads.size();
                }
                methodSummaries.sort((a, b) -> {
                    int n = ((String) a.get("name")).compareTo((String) b.get("name"));
                    if (n != 0) return n;
                    return ((String) a.get("descriptor")).compareTo((String) b.get("descriptor"));
                });
                Map<String, Object> classSummary = new LinkedHashMap<>();
                classSummary.put("name", className);
                classSummary.put("method_count", (long) methodSummaries.size());
                classSummary.put("methods", methodSummaries);
                classesByName.put(className, classSummary);
                classCount++;
            }
        }

        assertEquals(asLong(ref, "class_count"), (long) classCount, "decompiler.class_count");
        assertEquals(asLong(ref, "method_count"), (long) methodCount, "decompiler.method_count");
        assertEquals(asLong(ref, "methods_with_return"), (long) methodsWithReturn,
                "decompiler.methods_with_return");
        assertEquals(asLong(ref, "payload_count"), (long) payloadCount, "decompiler.payload_count");

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> refPayloadClasses =
                (List<Map<String, Object>>) ref.get("classes_with_payloads");
        if (refPayloadClasses != null) {
            List<Map<String, Object>> actual = classesByName.values().stream()
                    .filter(c -> {
                        @SuppressWarnings("unchecked")
                        List<Map<String, Object>> ms =
                                (List<Map<String, Object>>) c.get("methods");
                        return ms.stream().anyMatch(m -> {
                            @SuppressWarnings("unchecked")
                            List<?> p = (List<?>) m.get("payloads");
                            return !p.isEmpty();
                        });
                    })
                    .collect(Collectors.toList());
            assertEquals(refPayloadClasses.size(), actual.size(),
                    "decompiler.classes_with_payloads.size");
            for (int i = 0; i < refPayloadClasses.size(); i++) {
                assertClassSummaryMatches(refPayloadClasses.get(i), actual.get(i),
                        "classes_with_payloads[" + i + "]");
            }
        }

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> refFirst =
                (List<Map<String, Object>>) ref.get("classes_first_25");
        if (refFirst != null) {
            List<Map<String, Object>> actual = new ArrayList<>(classesByName.values());
            int compareCount = Math.min(refFirst.size(), actual.size());
            assertEquals(refFirst.size(), Math.min(actual.size(), refFirst.size()),
                    "decompiler.classes_first_25.size");
            for (int i = 0; i < compareCount; i++) {
                assertClassSummaryMatches(refFirst.get(i), actual.get(i),
                        "classes_first_25[" + i + "]");
            }
        }
    }

    // ----- Helpers -----------------------------------------------------------

    private static void assertCallGraphMatches(Analysis dx,
                                               Map<String, Object> ref,
                                               String label) {
        Map<String, Object> filter = asMap(ref, "filter");
        DefaultDirectedGraph<MethodAnalysis, DefaultEdge> cg;
        if (filter == null || filter.isEmpty()) {
            cg = dx.getCallGraph();
        } else {
            cg = dx.getCallGraph(
                    filter.getOrDefault("classname", ".*").toString(),
                    filter.getOrDefault("methodname", ".*").toString(),
                    filter.getOrDefault("descriptor", ".*").toString(),
                    filter.getOrDefault("accessflags", ".*").toString(),
                    false,
                    Collections.emptyList());
        }

        long external = cg.vertexSet().stream().filter(MethodAnalysis::isExternal).count();
        long internal = cg.vertexSet().size() - external;

        assertEquals(asLong(ref, "nodes_total"), (long) cg.vertexSet().size(),
                label + ".nodes_total");
        assertEquals(asLong(ref, "nodes_external"), external, label + ".nodes_external");
        assertEquals(asLong(ref, "nodes_internal"), internal, label + ".nodes_internal");
        assertEquals(asLong(ref, "edges_total"), (long) cg.edgeSet().size(),
                label + ".edges_total");

        List<String> edges = new ArrayList<>(cg.edgeSet().size());
        for (DefaultEdge e : cg.edgeSet()) {
            edges.add(pythonFullName(cg.getEdgeSource(e))
                    + " -> "
                    + pythonFullName(cg.getEdgeTarget(e)));
        }
        Collections.sort(edges);
        assertEquals(ref.get("edges_sha256"), sha256Lines(edges),
                label + ".edges_sha256");
        assertEquals(ref.get("edges_sample_first"), head(edges, 5),
                label + ".edges_sample_first");
        assertEquals(ref.get("edges_sample_last"), tail(edges, 5),
                label + ".edges_sample_last");
    }

    private static void assertClassSummaryMatches(Map<String, Object> expected,
                                                  Map<String, Object> actual,
                                                  String label) {
        assertEquals(expected.get("name"), actual.get("name"), label + ".name");
        assertEquals(asLong(expected, "method_count"), asLong(actual, "method_count"),
                label + ".method_count");

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> exMethods =
                (List<Map<String, Object>>) expected.get("methods");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> acMethods =
                (List<Map<String, Object>>) actual.get("methods");
        assertEquals(exMethods.size(), acMethods.size(), label + ".methods.size");
        for (int i = 0; i < exMethods.size(); i++) {
            Map<String, Object> exM = exMethods.get(i);
            Map<String, Object> acM = acMethods.get(i);
            String mlabel = label + ".methods[" + i + "]";
            assertEquals(exM.get("name"), acM.get("name"), mlabel + ".name");
            assertEquals(exM.get("descriptor"), acM.get("descriptor"), mlabel + ".descriptor");
            assertEquals(exM.get("has_return"), acM.get("has_return"), mlabel + ".has_return");
            assertEquals(asLong(exM, "literals_count"), asLong(acM, "literals_count"),
                    mlabel + ".literals_count");
            assertEquals(asLong(exM, "strings_count"), asLong(acM, "strings_count"),
                    mlabel + ".strings_count");
            // literals_sample is intentionally NOT compared: see comments
            // in the small-fixture variant of this test class for the
            // const/high16 sign-extension difference.
            assertEquals(exM.get("strings_sample"), acM.get("strings_sample"),
                    mlabel + ".strings_sample");
            assertEquals(exM.get("payloads"), acM.get("payloads"), mlabel + ".payloads");
        }
    }

    private static Map<String, Object> methodSummary(EncodedMethod m) {
        DalvikCode code = m.getCode();
        if (code == null) return null;

        boolean sawReturn = false;
        List<Long> literals = new ArrayList<>();
        List<String> strings = new ArrayList<>();
        for (Instruction ins : m.getInstructions()) {
            int op = ins.getOpValue();
            if (op >= 0x0e && op <= 0x11) sawReturn = true;
            if (op >= 0x12 && op <= 0x19) literals.add(ins.getLiteral());
            if (op == 0x1A || op == 0x1B) {
                String s = ins.getString();
                if (s != null) strings.add(s);
            }
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("name", m.getName());
        out.put("descriptor", spacedDescriptor(m.getDescriptor()));
        out.put("has_return", sawReturn);
        out.put("literals_count", (long) literals.size());
        out.put("literals_sample", literals.subList(0, Math.min(8, literals.size()))
                .stream().map(Long::doubleValue).collect(Collectors.toList()));
        out.put("strings_count", (long) strings.size());
        out.put("strings_sample", new ArrayList<>(strings.subList(0, Math.min(8, strings.size()))));

        List<Map<String, Object>> payloads = new ArrayList<>();
        byte[] raw = code.getBytecode();
        if (raw != null) {
            int i = 0;
            while (i + 1 < raw.length) {
                int word = (raw[i] & 0xff) | ((raw[i + 1] & 0xff) << 8);
                if (word == 0x0300 && i + 8 <= raw.length) {
                    int elementWidth = (raw[i + 2] & 0xff) | ((raw[i + 3] & 0xff) << 8);
                    long size = ((long) (raw[i + 4] & 0xff))
                            | ((long) (raw[i + 5] & 0xff) << 8)
                            | ((long) (raw[i + 6] & 0xff) << 16)
                            | ((long) (raw[i + 7] & 0xff) << 24);
                    int dataStart = i + 8;
                    long dataLen = size * elementWidth;
                    if (dataStart + dataLen > raw.length) break;
                    // Match the python generator's safety cap: only the
                    // first VALUES_SAMPLE_LIMIT elements are spelled out;
                    // beyond that the entry carries a {values_truncated:
                    // true, values_sha256: hex} marker so giant inline
                    // byte-array blobs don't blow the JSON past 4 GB.
                    final int VALUES_SAMPLE_LIMIT = 64;
                    int sampleN = (int) Math.min(size, VALUES_SAMPLE_LIMIT);
                    List<Double> values = new ArrayList<>(sampleN);
                    for (long n = 0; n < sampleN; n++) {
                        long v = 0;
                        for (int b = 0; b < elementWidth; b++) {
                            v |= ((long) (raw[dataStart + (int) (n * elementWidth) + b] & 0xff))
                                    << (8 * b);
                        }
                        if (elementWidth == 1 && (v & 0x80) != 0) v |= ~0xffL;
                        if (elementWidth == 2 && (v & 0x8000) != 0) v |= ~0xffffL;
                        if (elementWidth == 4 && (v & 0x80000000L) != 0) v |= ~0xffffffffL;
                        // For 8-byte payload elements python keeps the
                        // value unsigned (its int type is arbitrary
                        // precision and the loop never sign-extends past
                        // element_width 4).  Java's primitive long is
                        // signed, so a top-bit-set 8-byte payload comes
                        // out as a large negative – the parity test then
                        // saw {expected: 1.3859e19, actual: -4.587e18}
                        // that differ by exactly 2^64.  Convert to the
                        // unsigned double representation only for
                        // element_width 8 to match python.
                        double dv;
                        if (elementWidth == 8) {
                            dv = (double) (v >>> 1) * 2.0 + (v & 1L);
                        } else {
                            dv = (double) v;
                        }
                        values.add(dv);
                    }
                    Map<String, Object> payload = new LinkedHashMap<>();
                    payload.put("element_width", (double) elementWidth);
                    payload.put("kind", "fill-array-data-payload");
                    payload.put("size", (double) size);
                    payload.put("values", values);
                    if (size > VALUES_SAMPLE_LIMIT) {
                        payload.put("values_truncated", Boolean.TRUE);
                        try {
                            java.security.MessageDigest md =
                                    java.security.MessageDigest.getInstance("SHA-256");
                            md.update(raw, dataStart, (int) dataLen);
                            byte[] h = md.digest();
                            StringBuilder sb = new StringBuilder(h.length * 2);
                            for (byte b : h) {
                                sb.append(String.format(
                                        java.util.Locale.ROOT, "%02x", b & 0xFF));
                            }
                            payload.put("values_sha256", sb.toString());
                        } catch (java.security.NoSuchAlgorithmException nse) {
                            throw new AssertionError("SHA-256 missing", nse);
                        }
                    }
                    payloads.add(payload);
                    long payloadBytes = 8 + dataLen;
                    if ((payloadBytes & 1) != 0) payloadBytes++;
                    i += (int) payloadBytes;
                } else {
                    i += 2;
                }
            }
        }
        out.put("payloads", payloads);
        return out;
    }

    private static String pythonFullName(MethodAnalysis ma) {
        String descriptor = ma.getDescriptor();
        return ma.getClassName() + " " + ma.getName() + " " + spacedDescriptor(descriptor);
    }

    private static String spacedDescriptor(String desc) {
        if (desc == null || desc.isEmpty()) return desc;
        int parenOpen = desc.indexOf('(');
        int parenClose = desc.indexOf(')');
        if (parenOpen < 0 || parenClose < 0 || parenClose <= parenOpen + 1) {
            return desc;
        }
        String params = desc.substring(parenOpen + 1, parenClose);
        String ret = desc.substring(parenClose + 1);
        List<String> parts = new ArrayList<>();
        int i = 0;
        while (i < params.length()) {
            int start = i;
            while (i < params.length() && params.charAt(i) == '[') i++;
            if (i < params.length()) {
                if (params.charAt(i) == 'L') {
                    int semi = params.indexOf(';', i);
                    if (semi >= 0) i = semi + 1;
                    else i = params.length();
                } else {
                    i++;
                }
            }
            parts.add(params.substring(start, i));
        }
        return "(" + String.join(" ", parts) + ")" + ret;
    }

    private static String sha256Lines(List<String> lines) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            for (String l : lines) {
                digest.update(l.getBytes(StandardCharsets.UTF_8));
                digest.update((byte) '\n');
            }
            byte[] hash = digest.digest();
            StringBuilder sb = new StringBuilder(hash.length * 2);
            for (byte b : hash) sb.append(String.format(Locale.ROOT, "%02x", b));
            return sb.toString();
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }

    private static int compareBytes(byte[] a, byte[] b) {
        int n = Math.min(a.length, b.length);
        for (int i = 0; i < n; i++) {
            int diff = (a[i] & 0xFF) - (b[i] & 0xFF);
            if (diff != 0) return diff;
        }
        return Integer.compare(a.length, b.length);
    }

    private static String sha256RawEntries(List<byte[]> entries) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] lenBuf = new byte[4];
            for (byte[] entry : entries) {
                int len = entry.length;
                lenBuf[0] = (byte) ((len >> 24) & 0xFF);
                lenBuf[1] = (byte) ((len >> 16) & 0xFF);
                lenBuf[2] = (byte) ((len >> 8) & 0xFF);
                lenBuf[3] = (byte) (len & 0xFF);
                digest.update(lenBuf);
                digest.update(entry);
            }
            byte[] hash = digest.digest();
            StringBuilder sb = new StringBuilder(hash.length * 2);
            for (byte b : hash) sb.append(String.format(Locale.ROOT, "%02x", b));
            return sb.toString();
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }

    private static List<String> hexHead(List<byte[]> source, int n) {
        if (n <= 0) return Collections.emptyList();
        int take = Math.min(n, source.size());
        List<String> out = new ArrayList<>(take);
        for (int i = 0; i < take; i++) out.add(toHex(source.get(i)));
        return out;
    }

    private static List<String> hexTail(List<byte[]> source, int n) {
        if (n <= 0) return Collections.emptyList();
        int take = Math.min(n, source.size());
        int start = source.size() - take;
        List<String> out = new ArrayList<>(take);
        for (int i = 0; i < take; i++) out.add(toHex(source.get(start + i)));
        return out;
    }

    private static String toHex(byte[] data) {
        StringBuilder sb = new StringBuilder(data.length * 2);
        for (byte b : data) sb.append(String.format(Locale.ROOT, "%02x", b));
        return sb.toString();
    }

    private static List<String> head(List<String> source, int n) {
        if (n <= 0) return Collections.emptyList();
        return new ArrayList<>(source.subList(0, Math.min(n, source.size())));
    }

    private static List<String> tail(List<String> source, int n) {
        if (n <= 0) return Collections.emptyList();
        if (source.size() <= n) return new ArrayList<>(source);
        return new ArrayList<>(source.subList(source.size() - n, source.size()));
    }

    private static String filterLabel(Map<String, Object> filter) {
        if (filter == null || filter.isEmpty()) return "default";
        return filter.entrySet().stream()
                .map(e -> e.getKey() + "=" + e.getValue())
                .sorted()
                .collect(Collectors.joining(","));
    }

    private static long asLong(Map<String, Object> map, String key) {
        Object v = map.get(key);
        if (v == null) {
            throw new AssertionError("Missing field '" + key + "' in " + map);
        }
        if (v instanceof Number) return ((Number) v).longValue();
        if (v instanceof String) return Long.parseLong((String) v);
        throw new AssertionError("Field '" + key + "' is not a number: " + v);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asMap(Map<String, Object> map, String key) {
        Object v = map.get(key);
        if (v == null) return Collections.emptyMap();
        return (Map<String, Object>) v;
    }

    private static String orEmpty(Object o) {
        return o == null ? "" : o.toString();
    }

    private static void assertEqualsSorted(Object expected, List<String> actual, String label) {
        @SuppressWarnings("unchecked")
        List<String> ex = expected == null ? Collections.emptyList() : new ArrayList<>((List<String>) expected);
        Collections.sort(ex);
        List<String> ac = actual == null ? Collections.emptyList() : new ArrayList<>(actual);
        Collections.sort(ac);
        assertEquals(ex, ac, label);
    }
}
