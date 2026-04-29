package com.jandroguard.cli;

import com.jandroguard.core.apk.APK;
import com.jandroguard.core.axml.AXMLPrinter;

import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * {@code java -jar JandroGuard.jar axml [options] [<input>]}
 *
 * <p>Mirrors {@code androguard axml}: decodes an Android binary XML file
 * (typically AndroidManifest.xml) to text.  The input can be either a
 * raw AXML file on disk, or an APK from which a specific AXML resource
 * is extracted via {@code --resource}.</p>
 */
final class AxmlCommand implements Subcommand {

    private static final String DEFAULT_RESOURCE = "AndroidManifest.xml";

    @Override
    public String shortDescription() {
        return "Decode AndroidManifest.xml (or any AXML asset) to text XML.";
    }

    @Override
    public void printUsage(PrintStream out) {
        out.println("Usage: java -jar JandroGuard.jar axml [options] [<INPUT>]");
        out.println();
        out.println("Options (mirrored from `androguard axml`):");
        out.println("  -i, --input PATH         Input AXML or APK file.  If omitted,");
        out.println("                           a positional argument is used instead.");
        out.println("  -o, --output PATH        Write the decoded XML to this file");
        out.println("                           instead of stdout.");
        out.println("  -r, --resource NAME      When the input is an APK, decode this");
        out.println("                           resource (default: AndroidManifest.xml).");
        out.println("  -h, --help               Show this help.");
    }

    @Override
    public int run(String[] args, PrintStream out, PrintStream err) throws Exception {
        String input = null;
        String output = null;
        String resource = DEFAULT_RESOURCE;
        String positional = null;

        for (int i = 0; i < args.length; i++) {
            String a = args[i];
            switch (a) {
                case "-h":
                case "--help":     printUsage(out); return 0;
                case "-i":
                case "--input":    input = takeValue(args, ++i, a); break;
                case "-o":
                case "--output":   output = takeValue(args, ++i, a); break;
                case "-r":
                case "--resource": resource = takeValue(args, ++i, a); break;
                default:
                    if (a.startsWith("-")) throw new UsageException("Unknown option: " + a);
                    if (positional != null) throw new UsageException(
                            "Multiple positional arguments; only one input is accepted.");
                    positional = a;
            }
        }

        String chosen;
        if (input != null && positional != null) {
            throw new UsageException("Use either --input PATH or a positional argument, not both.");
        }
        chosen = (input != null) ? input : positional;
        if (chosen == null) {
            throw new UsageException("Missing input file (AXML or APK).");
        }

        Path path = Paths.get(chosen);
        byte[] axmlBytes;
        if (looksLikeApk(path)) {
            // Pull the requested resource (default: AndroidManifest.xml) out of the APK.
            APK apk = new APK(Files.readAllBytes(path));
            axmlBytes = apk.getFile(resource);
            if (axmlBytes == null) {
                err.println("Resource not found in APK: " + resource);
                return 1;
            }
        } else {
            axmlBytes = Files.readAllBytes(path);
        }

        AXMLPrinter printer = new AXMLPrinter(axmlBytes);
        if (!printer.isValid()) {
            err.println("File is not valid AXML: " + path);
            return 1;
        }
        byte[] xml = printer.getXml(true);

        if (output != null) {
            Files.write(Paths.get(output), xml);
        } else {
            out.write(xml);
            out.flush();
            // Ensure trailing newline so terminal does not eat the last line.
            if (xml.length == 0 || xml[xml.length - 1] != '\n') {
                out.println();
            }
        }
        return 0;
    }

    private static boolean looksLikeApk(Path path) {
        String n = path.getFileName().toString().toLowerCase();
        if (n.endsWith(".apk") || n.endsWith(".aab")) return true;
        // Otherwise sniff the first 4 bytes for ZIP magic (0x504B0304).
        try {
            byte[] head = new byte[4];
            int read = Files.newInputStream(path).read(head);
            if (read != 4) return false;
            return head[0] == 0x50 && head[1] == 0x4B
                    && (head[2] == 0x03 || head[2] == 0x05 || head[2] == 0x07);
        } catch (Exception e) {
            return false;
        }
    }

    private static String takeValue(String[] args, int idx, String flag) {
        if (idx >= args.length) throw new UsageException("Flag " + flag + " expects a value.");
        return args[idx];
    }

    // Suppressed: no fields, but keep StandardCharsets import for future use.
    @SuppressWarnings("unused")
    private static final String UTF8 = StandardCharsets.UTF_8.name();
}
