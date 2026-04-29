package com.jandroguard.cli;

import com.jandroguard.JandroGuard;
import com.jandroguard.core.analysis.ClassAnalysis;

import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.regex.Pattern;

/**
 * {@code java -jar JandroGuard.jar decompile [options] <APK_OR_DEX>}
 *
 * <p>Goal-state: byte-identical output to {@code androguard decompile}.
 * <strong>Not there yet.</strong>  The androguard reference uses the DAD
 * pipeline (CFG construction → data-flow analysis → control-flow
 * structuring → AST/text emission) and JandroGuard's port of that
 * pipeline is still a work-in-progress – {@code DvMethod.process()},
 * {@code Writer.writeMethod()} and {@code JSONWriter.getAst()} are
 * stubs.  Until that work lands, this command emits a structural
 * placeholder produced by
 * {@link JandroGuard#decompileClass(ClassAnalysis)}: class skeleton +
 * per-method literal / string / payload markers + {@code return;}
 * statements.  It is useful for sanity checks and for spotting
 * regressions in the analyser, but it is <em>not</em> Java source you
 * can compile and it does not match upstream output.  The CLI prints
 * a banner on every run to make this unambiguous, and the API call
 * it routes through is unchanged so flipping to real Java source
 * later requires no re-tooling on the caller side.</p>
 */
final class DecompileCommand implements Subcommand {

    /** Banner printed to stderr to keep callers honest. */
    private static final String PARITY_BANNER =
            "[decompile] WARNING: output is JandroGuard's structural placeholder, "
            + "not androguard-equivalent Java source.  The DAD pipeline port is "
            + "still in progress; treat the result as a marker dump, not a "
            + "decompiled .java file.  See: "
            + "https://github.com/anttree-dev/JandroGuard (decompile parity "
            + "tracking task #35).";

    @Override
    public String shortDescription() {
        return "Decompile classes in an APK / DEX (PLACEHOLDER – not androguard-equivalent yet).";
    }

    @Override
    public void printUsage(PrintStream out) {
        out.println("Usage: java -jar JandroGuard.jar decompile [options] <APK_OR_DEX>");
        out.println();
        out.println("Options (mirrored from `androguard decompile`):");
        out.println("  -o, --output DIR        Directory to write per-class source files into.");
        out.println("                          When omitted, source is printed to stdout.");
        out.println("      --classname REGEX   Only decompile classes whose name matches.");
        out.println("                          Default \".*\" – every class.");
        out.println("  -l, --limit N           Stop after N classes (useful for sampling).");
        out.println("      --no-warning        Suppress the decompile-parity banner.");
        out.println("  -h, --help              Show this help.");
        out.println();
        out.println("PARITY STATUS");
        out.println("  androguard's `decompile` runs the full DAD pipeline; this CLI");
        out.println("  currently emits a structural placeholder while that pipeline is");
        out.println("  being ported.  See task #35 in the project tracker for progress.");
    }

    @Override
    public int run(String[] args, PrintStream out, PrintStream err) throws Exception {
        String input = null;
        String outputDir = null;
        String classnameFilter = ".*";
        int limit = -1;
        boolean noWarning = false;

        for (int i = 0; i < args.length; i++) {
            String a = args[i];
            switch (a) {
                case "-h":
                case "--help":      printUsage(out); return 0;
                case "-o":
                case "--output":    outputDir = takeValue(args, ++i, a); break;
                case "--classname": classnameFilter = takeValue(args, ++i, a); break;
                case "-l":
                case "--limit":     limit = Integer.parseInt(takeValue(args, ++i, a)); break;
                case "--no-warning": noWarning = true; break;
                default:
                    if (a.startsWith("-")) throw new UsageException("Unknown option: " + a);
                    if (input != null) throw new UsageException("Only one input accepted.");
                    input = a;
            }
        }
        if (input == null) throw new UsageException("Missing APK/DEX argument.");

        if (!noWarning) {
            // Goes to stderr so callers piping stdout into a file still see it.
            err.println(PARITY_BANNER);
        }

        Path inputPath = Paths.get(input);
        JandroGuard jg = inputPath.getFileName().toString().toLowerCase().endsWith(".apk")
                ? JandroGuard.fromAPK(inputPath)
                : JandroGuard.fromDEX(inputPath);

        Pattern p = Pattern.compile(classnameFilter);
        Path outDir = outputDir == null ? null : Paths.get(outputDir);
        if (outDir != null) Files.createDirectories(outDir);

        int processed = 0;
        for (ClassAnalysis ca : jg.getClasses()) {
            if (ca.isExternal()) continue;
            if (!p.matcher(ca.getName()).matches()) continue;

            String src = jg.decompileClass(ca);
            if (outDir != null) {
                Path file = outDir.resolve(filenameFor(ca.getName()));
                Files.writeString(file, src);
            } else {
                out.println("// === " + ca.getName() + " ===");
                out.println(src);
            }
            processed++;
            if (limit > 0 && processed >= limit) break;
        }
        out.println("Decompiled " + processed + " class(es)" + (outDir != null ? " into " + outDir : "") + ".");
        return 0;
    }

    /**
     * Map {@code Lcom/example/Foo$Bar;} to a filesystem-safe filename
     * {@code com.example.Foo$Bar.java}.
     */
    private static String filenameFor(String descriptor) {
        String d = descriptor;
        if (d.startsWith("L") && d.endsWith(";")) d = d.substring(1, d.length() - 1);
        d = d.replace('/', '.');
        return d + ".java";
    }

    private static String takeValue(String[] args, int idx, String flag) {
        if (idx >= args.length) throw new UsageException("Flag " + flag + " expects a value.");
        return args[idx];
    }
}
