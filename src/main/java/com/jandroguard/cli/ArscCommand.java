package com.jandroguard.cli;

import com.jandroguard.core.apk.APK;
import com.jandroguard.core.axml.ARSCParser;
import com.jandroguard.core.axml.ARSCResTableConfig;
import com.jandroguard.core.axml.ARSCResTableEntry;

import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Map;

/**
 * {@code java -jar JandroGuard.jar arsc [options] <INPUT>}
 *
 * <p>Mirrors {@code androguard arsc}: decode {@code resources.arsc}
 * either directly from a raw .arsc file or from inside an APK, with
 * filtering and listing options identical to the upstream CLI.</p>
 */
final class ArscCommand implements Subcommand {

    @Override
    public String shortDescription() {
        return "Decode resources.arsc directly or from inside an APK.";
    }

    @Override
    public void printUsage(PrintStream out) {
        out.println("Usage: java -jar JandroGuard.jar arsc [options] <INPUT>");
        out.println();
        out.println("Options (mirrored from `androguard arsc`):");
        out.println("  -i, --input PATH       Input .arsc or APK file (or use a positional arg).");
        out.println("  -o, --output PATH      Write the decoded resource table to this file.");
        out.println("  -p, --package NAME     Restrict output to one package.");
        out.println("  -l, --locale LOC       Restrict output to one locale (e.g. \"en\" or \"\\\\x00\\\\x00\").");
        out.println("  -t, --type TYPE        Restrict output to a single resource type (e.g. string).");
        out.println("      --id ID            Inspect one resource id (hex like 0x7f010001 or decimal).");
        out.println("      --list-packages    Print every package name in the table and exit.");
        out.println("      --list-locales     Print every locale (per package) and exit.");
        out.println("      --list-types       Print every resource type (per package + locale) and exit.");
        out.println("  -h, --help             Show this help.");
    }

    @Override
    public int run(String[] args, PrintStream out, PrintStream err) throws Exception {
        String input = null;
        String positional = null;
        String output = null;
        String pkgFilter = null;
        String localeFilter = null;
        String typeFilter = null;
        String idStr = null;
        boolean listPackages = false;
        boolean listLocales = false;
        boolean listTypes = false;

        for (int i = 0; i < args.length; i++) {
            String a = args[i];
            switch (a) {
                case "-h":
                case "--help":          printUsage(out); return 0;
                case "-i":
                case "--input":         input = takeValue(args, ++i, a); break;
                case "-o":
                case "--output":        output = takeValue(args, ++i, a); break;
                case "-p":
                case "--package":       pkgFilter = takeValue(args, ++i, a); break;
                case "-l":
                case "--locale":        localeFilter = takeValue(args, ++i, a); break;
                case "-t":
                case "--type":          typeFilter = takeValue(args, ++i, a); break;
                case "--id":            idStr = takeValue(args, ++i, a); break;
                case "--list-packages": listPackages = true; break;
                case "--list-locales":  listLocales = true; break;
                case "--list-types":    listTypes = true; break;
                default:
                    if (a.startsWith("-")) throw new UsageException("Unknown option: " + a);
                    if (positional != null) throw new UsageException("Only one input accepted.");
                    positional = a;
            }
        }
        if (input != null && positional != null) {
            throw new UsageException("Use either --input PATH or a positional argument, not both.");
        }
        String chosen = input != null ? input : positional;
        if (chosen == null) throw new UsageException("Missing input file.");

        byte[] arscBytes = readArsc(Paths.get(chosen));
        ARSCParser parser = new ARSCParser(arscBytes);
        List<String> packages = parser.getPackageNames();

        StringBuilder body = new StringBuilder();

        if (listPackages) {
            for (String pkg : packages) body.append(pkg).append('\n');
        } else if (listLocales) {
            for (String pkg : packages) {
                if (pkgFilter != null && !pkgFilter.equals(pkg)) continue;
                body.append("package: ").append(pkg).append('\n');
                for (String l : parser.getLocales(pkg)) {
                    body.append("  ").append(l.isEmpty() ? "(default)" : l).append('\n');
                }
            }
        } else if (listTypes) {
            for (String pkg : packages) {
                if (pkgFilter != null && !pkgFilter.equals(pkg)) continue;
                body.append("package: ").append(pkg).append('\n');
                for (String l : parser.getLocales(pkg)) {
                    if (localeFilter != null && !localeFilter.equals(l)) continue;
                    body.append("  locale: ").append(l.isEmpty() ? "(default)" : l).append('\n');
                    for (String t : parser.getTypes(pkg, l)) {
                        if (typeFilter != null && !typeFilter.equals(t)) continue;
                        body.append("    type: ").append(t).append('\n');
                    }
                }
            }
        } else if (idStr != null) {
            int id = parseInt(idStr);
            List<Map.Entry<ARSCResTableConfig, ARSCResTableEntry>> configs = parser.getResConfigs(id);
            if (configs.isEmpty()) {
                body.append("Specified resource was not found!\n");
            } else {
                // Mirrors python `androguard arsc --id`:
                //   @<id> resolves to '<name>'
                //
                //   <qualifier> = '<value>'
                //   ...
                ARSCResTableEntry first = configs.get(0).getValue();
                body.append(String.format("@%08x resolves to '%s'%n%n", id, first.getValue()));
                for (Map.Entry<ARSCResTableConfig, ARSCResTableEntry> e : configs) {
                    ARSCResTableConfig cfg = e.getKey();
                    String qualifier = (cfg == null || cfg.isDefault())
                            ? "<default>"
                            : cfg.getQualifier();
                    body.append(qualifier)
                        .append(" = '")
                        .append(e.getValue().getKeyData())
                        .append("'\n");
                }
            }
        } else {
            // Default: a structural dump (package / locale / type / count).
            for (String pkg : packages) {
                if (pkgFilter != null && !pkgFilter.equals(pkg)) continue;
                body.append("package: ").append(pkg).append('\n');
                for (String l : parser.getLocales(pkg)) {
                    if (localeFilter != null && !localeFilter.equals(l)) continue;
                    body.append("  locale: ").append(l.isEmpty() ? "(default)" : l).append('\n');
                    for (String t : parser.getTypes(pkg, l)) {
                        if (typeFilter != null && !typeFilter.equals(t)) continue;
                        body.append("    ").append(t).append('\n');
                    }
                }
            }
        }

        if (output != null) {
            Files.writeString(Paths.get(output), body.toString());
        } else {
            out.print(body.toString());
        }
        return 0;
    }

    private static byte[] readArsc(Path path) throws java.io.IOException {
        String name = path.getFileName().toString().toLowerCase();
        if (name.endsWith(".apk") || name.endsWith(".aab")) {
            APK apk = new APK(Files.readAllBytes(path));
            byte[] bytes = apk.getFile("resources.arsc");
            if (bytes == null) {
                throw new java.io.IOException("APK does not contain resources.arsc: " + path);
            }
            return bytes;
        }
        return Files.readAllBytes(path);
    }

    private static int parseInt(String value) {
        String v = value.trim();
        if (v.startsWith("0x") || v.startsWith("0X")) {
            return (int) Long.parseLong(v.substring(2), 16);
        }
        return Integer.parseInt(v);
    }

    private static String describeConfig(ARSCResTableConfig cfg) {
        return cfg == null ? "(default config)" : cfg.toString();
    }

    private static String takeValue(String[] args, int idx, String flag) {
        if (idx >= args.length) throw new UsageException("Flag " + flag + " expects a value.");
        return args[idx];
    }
}
