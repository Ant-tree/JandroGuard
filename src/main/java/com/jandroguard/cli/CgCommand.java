package com.jandroguard.cli;

import com.jandroguard.JandroGuard;
import com.jandroguard.export.CallGraphExporter;

import java.io.PrintStream;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * {@code java -jar JandroGuard.jar cg <APK> [options]}.
 *
 * <p>One-to-one with {@code androguard cg}: same option names, same
 * defaults, same dispatch table for output formats.  See {@link #printUsage}
 * for the full flag list.</p>
 */
final class CgCommand implements Subcommand {

    @Override
    public String shortDescription() {
        return "Build a call graph from an APK / DEX and export it to GML / GraphML / GEXF / DOT.";
    }

    @Override
    public void printUsage(PrintStream out) {
        out.println("Usage: java -jar JandroGuard.jar cg [options] <APK_OR_DEX>");
        out.println();
        out.println("Options (mirrored from `androguard cg`):");
        out.println("  -o, --output PATH         Output file (default: callgraph.gml).");
        out.println("      --output-type TYPE    Output format: gml | graphml | gexf | dot");
        out.println("                            (default: gml; auto-detected from -o suffix).");
        out.println("      --classname REGEX     Filter methods by class name (default: .*).");
        out.println("      --methodname REGEX    Filter methods by method name (default: .*).");
        out.println("      --descriptor REGEX    Filter methods by descriptor (default: .*).");
        out.println("                            Note: descriptor uses the unspaced JVM form,");
        out.println("                            e.g. (ILandroid/view/MenuItem;)Z .");
        out.println("      --accessflag REGEX    Filter methods by access-flag string (default: .*).");
        out.println("      --no-isolated         Drop methods with no outgoing calls.");
        out.println("      --canonical           Sort nodes by (className, name, descriptor) before");
        out.println("                            assigning ids so the GML output is deterministic and");
        out.println("                            independent of internal iteration order.  Off by default");
        out.println("                            so the layout follows androguard's discovery order.");
        out.println("  -h, --help                Show this help.");
    }

    @Override
    public int run(String[] args, PrintStream out, PrintStream err) throws Exception {
        // Defaults match `androguard cg`.
        String output = "callgraph.gml";
        String outputType = null;        // null → infer from filename
        String classname = ".*";
        String methodname = ".*";
        String descriptor = ".*";
        String accessflag = ".*";
        boolean noIsolated = false;
        boolean canonical = false;
        String input = null;

        for (int i = 0; i < args.length; i++) {
            String a = args[i];
            switch (a) {
                case "-h":
                case "--help":
                    printUsage(out);
                    return 0;
                case "-o":
                case "--output":
                    output = takeValue(args, ++i, a);
                    break;
                case "--output-type":
                    outputType = takeValue(args, ++i, a);
                    break;
                case "--classname":
                    classname = takeValue(args, ++i, a);
                    break;
                case "--methodname":
                    methodname = takeValue(args, ++i, a);
                    break;
                case "--descriptor":
                    descriptor = takeValue(args, ++i, a);
                    break;
                case "--accessflag":
                    accessflag = takeValue(args, ++i, a);
                    break;
                case "--no-isolated":
                    noIsolated = true;
                    break;
                case "--canonical":
                    canonical = true;
                    break;
                default:
                    if (a.startsWith("-")) {
                        throw new UsageException("Unknown option: " + a);
                    }
                    if (input != null) {
                        throw new UsageException(
                                "Multiple positional arguments; only one APK/DEX path is accepted.");
                    }
                    input = a;
                    break;
            }
        }
        if (input == null) {
            throw new UsageException("Missing input file (APK or DEX).");
        }

        CallGraphExporter.Format format = (outputType != null)
                ? CallGraphExporter.Format.fromToken(outputType)
                : CallGraphExporter.Format.fromFilename(output);

        Path inputPath = Paths.get(input);
        Path outputPath = Paths.get(output);

        out.println("Loading " + inputPath + " ...");
        JandroGuard jg = inputPath.getFileName().toString().toLowerCase().endsWith(".apk")
                ? JandroGuard.fromAPK(inputPath)
                : JandroGuard.fromDEX(inputPath);

        out.println("Writing " + format.token() + " call graph to " + outputPath
                + (canonical ? " (canonical order)" : "") + " ...");
        jg.exportCallGraph(outputPath, format,
                classname, methodname, descriptor, accessflag, noIsolated, canonical);
        out.println("Done.");
        return 0;
    }

    private static String takeValue(String[] args, int idx, String flag) {
        if (idx >= args.length) {
            throw new UsageException("Flag " + flag + " expects a value.");
        }
        return args[idx];
    }
}
