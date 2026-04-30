package com.jandroguard.cli;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.jandroguard.core.apk.APK;
import com.jandroguard.core.apk.APKApiRegistry;

import java.io.PrintStream;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * {@code java -jar JandroGuard.jar apk [options] <APK>}
 *
 * <p>Calls every public no-arg accessor on {@link APK} listed in
 * {@link APKApiRegistry} and emits the result as a single JSON
 * document.  Keys are the python-side {@code snake_case} names used
 * by androguard, so the output is directly comparable to the parity
 * ground-truth JSONs and to {@code androguard}'s own scripted
 * outputs.</p>
 *
 * <p>Diverges intentionally from python's CLI surface – upstream has
 * no single "dump everything on the APK class" subcommand.  This
 * command is meant to expose JandroGuard's full public APK API in
 * one shot so users (and shell scripts) don't have to call individual
 * subcommands one by one.</p>
 */
final class ApkCommand implements Subcommand {

    @Override
    public String shortDescription() {
        return "Dump every public APK accessor (mirrors python parity surface) as JSON.";
    }

    @Override
    public void printUsage(PrintStream out) {
        out.println("Usage: java -jar JandroGuard.jar apk [options] <APK>");
        out.println();
        out.println("Calls every accessor in APKApiRegistry on the APK and prints");
        out.println("the result as JSON keyed by the python snake_case method name.");
        out.println();
        out.println("Options:");
        out.println("  --method NAME      Output only the named method (snake_case or camelCase).");
        out.println("                     May be repeated to pick a subset.");
        out.println("  --list-methods     Print the full registry (one method per line) and exit.");
        out.println("      --compact      Single-line JSON instead of pretty-printed.");
        out.println("  -o, --output PATH  Write to a file instead of stdout.");
        out.println("  -h, --help         Show this help.");
    }

    @Override
    public int run(String[] args, PrintStream out, PrintStream err) throws Exception {
        String input = null;
        Set<String> wantMethods = null; // null → all
        boolean compact = false;
        boolean listMethods = false;
        String output = null;
        for (int i = 0; i < args.length; i++) {
            String a = args[i];
            switch (a) {
                case "-h":
                case "--help":          printUsage(out); return 0;
                case "--list-methods":  listMethods = true; break;
                case "--compact":       compact = true; break;
                case "-o":
                case "--output":        output = takeValue(args, ++i, a); break;
                case "--method":
                    if (wantMethods == null) wantMethods = new LinkedHashSet<>();
                    wantMethods.add(takeValue(args, ++i, a));
                    break;
                default:
                    if (a.startsWith("-")) throw new UsageException("Unknown option: " + a);
                    if (input != null) throw new UsageException("Only one APK path accepted.");
                    input = a;
            }
        }

        if (listMethods) {
            for (Map.Entry<String, String> e : APKApiRegistry.METHODS.entrySet()) {
                out.println(e.getKey() + "\t" + e.getValue());
            }
            return 0;
        }

        if (input == null) throw new UsageException("Missing APK path.");

        APK apk = new APK(Files.readAllBytes(Paths.get(input)));

        Map<String, Object> dump = new LinkedHashMap<>();
        for (Map.Entry<String, String> e : APKApiRegistry.METHODS.entrySet()) {
            String pyName = e.getKey();
            String javaName = e.getValue();
            if (wantMethods != null
                    && !wantMethods.contains(pyName)
                    && !wantMethods.contains(javaName)) {
                continue;
            }
            Method m = findNoArgMethod(APK.class, javaName);
            if (m == null) {
                Map<String, Object> err1 = new LinkedHashMap<>();
                err1.put("__missing_in_java__", javaName);
                dump.put(pyName, err1);
                continue;
            }
            Object value;
            try {
                value = m.invoke(apk);
            } catch (InvocationTargetException ite) {
                Throwable cause = ite.getCause() != null ? ite.getCause() : ite;
                Map<String, Object> errMap = new LinkedHashMap<>();
                errMap.put("__error__", cause.getClass().getSimpleName());
                errMap.put("message", String.valueOf(cause.getMessage()));
                dump.put(pyName, errMap);
                continue;
            }
            dump.put(pyName, normalise(pyName, value));
        }

        // If the user asked for a single method, unwrap the
        // single-entry map for terser shell-script consumption.
        Object root = (wantMethods != null && wantMethods.size() == 1 && dump.size() == 1)
                ? dump.values().iterator().next()
                : dump;

        Gson gson = compact
                ? new Gson()
                : new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
        String json = gson.toJson(root);
        if (output != null) {
            Files.writeString(Paths.get(output), json + (compact ? "\n" : "\n"));
        } else {
            out.println(json);
        }
        return 0;
    }

    // ---- helpers (kept consistent with APKApiParityTest) ---------------------

    private static String takeValue(String[] args, int idx, String flag) {
        if (idx >= args.length) throw new UsageException("Flag " + flag + " expects a value.");
        return args[idx];
    }

    private static Method findNoArgMethod(Class<?> cls, String name) {
        for (Method m : cls.getMethods()) {
            if (m.getName().equals(name) && m.getParameterCount() == 0) return m;
        }
        return null;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Object normalise(String pythonName, Object value) {
        // Bytes-ish accessors → SHA-256 hex.
        if (pythonName.endsWith("_sha256")) {
            if (value instanceof List) {
                List src = (List) value;
                List<String> hashes = new ArrayList<>(src.size());
                for (Object o : src) {
                    hashes.add(o instanceof byte[] ? sha256Hex((byte[]) o) : null);
                }
                return hashes;
            }
            if (value instanceof byte[]) return sha256Hex((byte[]) value);
            return null;
        }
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
        if (value instanceof List) {
            List src = (List) value;
            List copy = new ArrayList<>(src);
            if (copy.stream().allMatch(o -> o instanceof Comparable)) {
                copy.sort(null);
            }
            return copy;
        }
        if (value instanceof Map) {
            Map src = (Map) value;
            TreeMap sorted = new TreeMap();
            for (Object k : src.keySet()) sorted.put(k.toString(), src.get(k));
            return sorted;
        }
        return value;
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
