package com.jandroguard.parity;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.jandroguard.JandroGuard;
import com.jandroguard.core.apk.APK;
import com.jandroguard.core.apk.APKApiRegistry;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.fail;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Comprehensive parity test that calls every public no-arg method on
 * {@link APK} and compares the result against the corresponding python
 * AndroGuard call captured in the {@code apk_api} section of the
 * ground-truth JSON.
 *
 * <p>The motivation: bugs like the {@code getAppName()} resource-key vs
 * resource-data confusion or the MUTF-8 surrogate-pair decoding glitch
 * went unnoticed because the existing parity tests only inspected ten
 * manifest fields.  This harness widens the safety net to the entire
 * APK accessor surface in a single sweep.</p>
 *
 * <p>Method coverage mirrors {@code _collect_apk_api} in
 * {@code scripts/parity/generate_ground_truth.py}.  Bytes-typed values
 * are compared by SHA-256 hex digest so the ground-truth JSON stays
 * small.  A python-side accessor that raised on a particular APK is
 * captured as {@code {"__error__": "...", "message": "..."}} – the
 * Java side simply skips that entry rather than asserting "Java should
 * also throw the same exception type" (which would be a flaky contract).</p>
 */
@DisplayName("APK accessor parity vs python AndroGuard")
class APKApiParityTest {

    /** Where the small in-tree fixture ground-truth JSONs live. */
    private static final Path PARITY_DIR =
            Path.of("src/test/resources/parity");

    /** Where the test APKs live. */
    private static final Path APK_DIR =
            Path.of("src/test/resources/data/APK");

    /**
     * snake_case python name → Java method name.  Pulled from the
     * shared {@link APKApiRegistry} so the CLI {@code apk} subcommand
     * and this parity test stay in lockstep.
     */
    private static final Map<String, String> NAME_MAP = APKApiRegistry.METHODS;

    /** A single (apk fixture, python-method-name) pair. */
    static final class Case {
        final String apkName;     // "TestActivity.apk"
        final String pythonName;  // "get_app_name"
        final JsonElement expected;
        Case(String apkName, String pythonName, JsonElement expected) {
            this.apkName = apkName;
            this.pythonName = pythonName;
            this.expected = expected;
        }
        @Override public String toString() {
            return apkName + " :: " + pythonName;
        }
    }

    static Stream<Case> cases() {
        if (!Files.isDirectory(PARITY_DIR)) return Stream.empty();
        List<Case> out = new ArrayList<>();
        try (Stream<Path> jsons = Files.list(PARITY_DIR)) {
            for (Path j : jsons.sorted().collect(Collectors.toList())) {
                String fn = j.getFileName().toString();
                if (!fn.endsWith(".parity.json")) continue;
                String stem = fn.substring(0, fn.length() - ".parity.json".length());
                Path apkPath = APK_DIR.resolve(stem + ".apk");
                if (!Files.exists(apkPath)) continue; // skip DEX-only fixtures
                JsonObject root = JsonParser.parseString(Files.readString(j)).getAsJsonObject();
                if (!root.has("apk_api")) continue;
                JsonObject api = root.getAsJsonObject("apk_api");
                for (String key : api.keySet()) {
                    out.add(new Case(stem + ".apk", key, api.get(key)));
                }
            }
        } catch (IOException e) {
            throw new AssertionError("Failed to enumerate parity ground truth", e);
        }
        return out.stream();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("cases")
    void apkAccessorMatchesPython(Case c) throws Exception {
        // Skip entries the python side flagged as either:
        //   __missing__ – the python AndroGuard installed when the
        //                 ground-truth was regenerated didn't expose
        //                 this method (e.g. is_signed_v31 on 3.x).
        //   __error__   – calling the method raised on python; we
        //                 don't assert Java throws the same way.
        if (c.expected.isJsonObject()) {
            JsonObject obj = c.expected.getAsJsonObject();
            if (obj.has("__missing__") || obj.has("__error__")) {
                return;
            }
        }
        String javaName = NAME_MAP.get(c.pythonName);
        if (javaName == null) {
            fail("Unmapped python accessor: " + c.pythonName + " – add to NAME_MAP");
        }

        Path apkPath = APK_DIR.resolve(c.apkName);
        assumeTrue(Files.exists(apkPath), "APK fixture missing: " + apkPath);
        JandroGuard jg = JandroGuard.fromAPK(apkPath);
        APK apk = jg.getAPK();

        Method m = findNoArgMethod(APK.class, javaName);
        if (m == null) {
            fail("APK." + javaName + " not found (mapped from " + c.pythonName + ")");
        }
        Object actual = m.invoke(apk);

        Object actualNorm = normalise(c.pythonName, actual);
        Object expectedNorm = jsonToPlain(c.expected);

        assertEquals(expectedNorm, actualNorm,
                "Mismatch on " + c + " (java method APK." + javaName + ")");
    }

    // ---- helpers ----

    /** Pick the unique no-arg method with the given name; null if none. */
    private static Method findNoArgMethod(Class<?> cls, String name) {
        for (Method m : cls.getMethods()) {
            if (m.getName().equals(name) && m.getParameterCount() == 0) return m;
        }
        return null;
    }

    /** Convert a Java return value to a JSON-comparable shape. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Object normalise(String pythonName, Object value) {
        // Bytes -> SHA-256 hex.
        if (pythonName.endsWith("_sha256")) {
            // List<byte[]>?  e.g. getCertificatesDerV2 returns List<byte[]>.
            if (value instanceof List) {
                List src = (List) value;
                List<String> hashes = new ArrayList<>(src.size());
                for (Object o : src) {
                    if (o instanceof byte[]) hashes.add(sha256Hex((byte[]) o));
                    else if (o == null) hashes.add(null);
                    else hashes.add(null); // unknown shape – record as null
                }
                return hashes;
            }
            if (value == null) return null;
            if (value instanceof byte[]) return sha256Hex((byte[]) value);
            return null;
        }
        // Set -> sorted List<String>.  The python side does the same.
        if (value instanceof Set) {
            List<String> sorted = new ArrayList<>();
            for (Object o : (Set) value) sorted.add(o == null ? null : o.toString());
            sorted.sort((a, b) -> {
                if (a == null) return b == null ? 0 : -1;
                if (b == null) return 1;
                return a.compareTo(b);
            });
            return sorted;
        }
        // List of strings/integers – sort to match python's `sorted(...)`.
        if (value instanceof List) {
            List src = (List) value;
            List copy = new ArrayList<>(src);
            // Only sort homogenous comparable lists.
            if (copy.stream().allMatch(o -> o instanceof Comparable)) {
                copy.sort(null);
            }
            return copy;
        }
        // Map – keep keys, sort by key.
        if (value instanceof Map) {
            Map src = (Map) value;
            TreeMap sorted = new TreeMap();
            for (Object k : src.keySet()) sorted.put(k.toString(), src.get(k));
            return sorted;
        }
        // Scalars (incl. null, Boolean, Number, String).
        if (value instanceof Number) return ((Number) value).longValue();
        return value;
    }

    /** Recursively convert a parsed JSON value into plain Java types
     *  comparable with the {@link #normalise} output. */
    private static Object jsonToPlain(JsonElement e) {
        if (e == null || e.isJsonNull()) return null;
        if (e.isJsonPrimitive()) {
            if (e.getAsJsonPrimitive().isString()) return e.getAsString();
            if (e.getAsJsonPrimitive().isBoolean()) return e.getAsBoolean();
            if (e.getAsJsonPrimitive().isNumber()) return e.getAsNumber().longValue();
            return e.getAsString();
        }
        if (e.isJsonArray()) {
            List<Object> out = new ArrayList<>();
            for (JsonElement it : e.getAsJsonArray()) out.add(jsonToPlain(it));
            return out;
        }
        if (e.isJsonObject()) {
            TreeMap<String, Object> out = new TreeMap<>();
            for (Map.Entry<String, JsonElement> en : e.getAsJsonObject().entrySet()) {
                out.put(en.getKey(), jsonToPlain(en.getValue()));
            }
            return out;
        }
        return null;
    }

    private static String sha256Hex(byte[] data) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] h = md.digest(data);
            StringBuilder sb = new StringBuilder(h.length * 2);
            for (byte b : h) sb.append(String.format(Locale.ROOT, "%02x", b & 0xFF));
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new AssertionError("SHA-256 not available", e);
        }
    }
}
