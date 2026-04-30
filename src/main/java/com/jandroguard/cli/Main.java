package com.jandroguard.cli;

import java.io.PrintStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Entry point for {@code java -jar JandroGuard.jar}.
 *
 * <p>The dispatch model intentionally mirrors {@code androguard}'s click-
 * driven CLI ({@code androguard <subcommand> [opts] <args>}) so users
 * coming from the Python tool can reuse muscle memory.  Pentest /
 * frida-driven commands ({@code analyze}, {@code dtrace}, {@code dump},
 * {@code trace}) are intentionally <em>not</em> mirrored – the project
 * brief excludes them.  Everything else is here.</p>
 */
public final class Main {

    /** Subcommand registry: token → handler.  Order = help-text order. */
    private static final Map<String, Subcommand> COMMANDS = new LinkedHashMap<>();
    static {
        COMMANDS.put("apk",         new ApkCommand());
        COMMANDS.put("apkid",       new ApkidCommand());
        COMMANDS.put("arsc",        new ArscCommand());
        COMMANDS.put("axml",        new AxmlCommand());
        COMMANDS.put("cg",          new CgCommand());
        COMMANDS.put("decompile",   new DecompileCommand());
        COMMANDS.put("disassemble", new DisassembleCommand());
        COMMANDS.put("sign",        new SignCommand());
    }

    public static void main(String[] args) {
        int exit = run(args, System.out, System.err);
        if (exit != 0) System.exit(exit);
    }

    /** Test-friendly entry point. */
    public static int run(String[] args, PrintStream out, PrintStream err) {
        // Strip global flags ( -v / -vv / --verbose / --quiet ) before
        // dispatching, so per-subcommand parsers stay simple.  These set
        // a system property that the bundled logback.xml picks up via
        // its `${jandroguard.logLevel}` placeholder, and we also set the
        // root logger level live in case a logger has already cached the
        // previous threshold.
        List<String> remaining = new ArrayList<>(args.length);
        String requestedLevel = null;
        for (String a : args) {
            switch (a) {
                case "-v":
                case "--verbose": requestedLevel = "INFO";  break;
                case "-vv":       requestedLevel = "DEBUG"; break;
                case "-vvv":      requestedLevel = "TRACE"; break;
                case "-q":
                case "--quiet":   requestedLevel = "ERROR"; break;
                default:
                    remaining.add(a);
            }
        }
        if (requestedLevel != null) {
            System.setProperty("jandroguard.logLevel", requestedLevel);
            applyLogLevel(requestedLevel);
        }

        if (remaining.isEmpty()
                || "-h".equals(remaining.get(0))
                || "--help".equals(remaining.get(0))
                || "help".equals(remaining.get(0))) {
            printUsage(out);
            return remaining.isEmpty() ? 1 : 0;
        }

        String name = remaining.get(0);
        Subcommand cmd = COMMANDS.get(name);
        if (cmd == null) {
            err.println("Unknown subcommand: " + name);
            err.println();
            printUsage(err);
            return 2;
        }

        String[] rest = remaining.subList(1, remaining.size())
                .toArray(new String[0]);
        try {
            return cmd.run(rest, out, err);
        } catch (Subcommand.UsageException e) {
            err.println(e.getMessage());
            err.println();
            cmd.printUsage(err);
            return 2;
        } catch (Exception e) {
            e.printStackTrace();
            err.println("[" + name + "] failed: " + e.getMessage());
            return 1;
        }
    }

    /**
     * Best-effort runtime adjustment of the SLF4J root logger level.
     * Logback is the bundled binding; if a different binding is on the
     * classpath we silently no-op rather than fail the whole CLI.
     */
    private static void applyLogLevel(String level) {
        try {
            org.slf4j.Logger root = org.slf4j.LoggerFactory.getLogger(
                    org.slf4j.Logger.ROOT_LOGGER_NAME);
            // Reflection so the build still compiles when somebody swaps
            // logback for a different SLF4J binding.
            Class<?> levelClass = Class.forName("ch.qos.logback.classic.Level");
            Object levelValue = levelClass.getMethod("toLevel", String.class)
                    .invoke(null, level);
            root.getClass().getMethod("setLevel", levelClass)
                    .invoke(root, levelValue);
        } catch (Throwable ignore) {
            // Either logback isn't on the classpath, or the API changed.
            // Either way the system-property fallback above still kicks
            // in for the next logger that initialises.
        }
    }

    private static void printUsage(PrintStream out) {
        out.println("Usage: java -jar JandroGuard.jar [global-options] <subcommand> [options] [args]");
        out.println();
        out.println("Global options:");
        out.println("  -v, --verbose   Show INFO logs (default level is WARN, so the CLI is quiet).");
        out.println("  -vv             Show DEBUG logs.");
        out.println("  -vvv            Show TRACE logs.");
        out.println("  -q, --quiet     Show only ERROR logs.");
        out.println();
        out.println("Subcommands:");
        for (Map.Entry<String, Subcommand> e : COMMANDS.entrySet()) {
            out.printf("  %-12s %s%n", e.getKey(), e.getValue().shortDescription());
        }
        out.println();
        out.println("Run 'java -jar JandroGuard.jar <subcommand> --help' for per-command flags.");
    }

    private Main() {}
}
