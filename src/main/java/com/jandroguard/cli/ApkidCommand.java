package com.jandroguard.cli;

import com.jandroguard.core.apk.APK;

import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

/**
 * {@code java -jar JandroGuard.jar apkid <apk> [<apk> ...]}
 *
 * <p>Mirrors {@code androguard apkid} but appends the resolved
 * application label as a fourth element so a single CLI invocation
 * is enough to round-trip an APK through resource resolution:
 * {@code [package, versionCode, versionName, label]}.  Python's
 * {@code androguard apkid} emits a 3-tuple – this is a deliberate,
 * documented divergence (see the project README's CLI section).</p>
 */
final class ApkidCommand implements Subcommand {

    @Override
    public String shortDescription() {
        return "Print {packageName, versionCode, versionName, label} per APK as JSON.";
    }

    @Override
    public void printUsage(PrintStream out) {
        out.println("Usage: java -jar JandroGuard.jar apkid <APK> [<APK> ...]");
        out.println();
        out.println("Reads each APK and prints a JSON object keyed by filename.");
    }

    @Override
    public int run(String[] args, PrintStream out, PrintStream err) throws Exception {
        List<String> inputs = new ArrayList<>();
        for (String a : args) {
            if ("-h".equals(a) || "--help".equals(a)) {
                printUsage(out);
                return 0;
            }
            if (a.startsWith("-")) {
                throw new UsageException("Unknown option: " + a);
            }
            inputs.add(a);
        }
        if (inputs.isEmpty()) {
            throw new UsageException("Missing APK argument(s).");
        }

        // Lightweight path: just parse the APK container + manifest.
        // Skipping JandroGuard.fromAPK() avoids loading every DEX and
        // running createXref(), which is wasted work when all we need
        // is package + version metadata.
        StringBuilder sb = new StringBuilder();
        sb.append("{");
        for (int i = 0; i < inputs.size(); i++) {
            String p = inputs.get(i);
            APK apk = new APK(Files.readAllBytes(Paths.get(p)));
            String pkg   = apk.getPackage();
            String code  = apk.getAndroidVersionCode();
            String name  = apk.getAndroidVersionName();
            String label = apk.getAppName();

            if (i > 0) sb.append(",");
            sb.append("\n  ").append(jsonString(p)).append(": [")
              .append(jsonString(pkg)).append(", ")
              .append(jsonString(code)).append(", ")
              .append(jsonString(name)).append(", ")
              .append(jsonString(label)).append("]");
        }
        sb.append("\n}");
        out.println(sb.toString());
        return 0;
    }

    /** JSON-encode a string (handles null and embedded quotes/backslashes). */
    private static String jsonString(String s) {
        if (s == null) return "null";
        StringBuilder b = new StringBuilder(s.length() + 2);
        b.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"': b.append("\\\""); break;
                case '\\': b.append("\\\\"); break;
                case '\n': b.append("\\n"); break;
                case '\r': b.append("\\r"); break;
                case '\t': b.append("\\t"); break;
                default:
                    if (c < 0x20) b.append(String.format("\\u%04x", (int) c));
                    else b.append(c);
            }
        }
        b.append('"');
        return b.toString();
    }
}
