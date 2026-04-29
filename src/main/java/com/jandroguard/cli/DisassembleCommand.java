package com.jandroguard.cli;

import com.jandroguard.core.dex.DEX;
import com.jandroguard.core.dex.Instruction;

import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.List;

/**
 * {@code java -jar JandroGuard.jar disassemble [options] <DEX>}
 *
 * <p>Mirrors {@code androguard disassemble}: dumps Dalvik instructions
 * starting at {@code --offset} for {@code --size} bytes.  The DEX file's
 * full bytecode stream is decoded once and a slice is returned, which
 * lines up with what the upstream tool prints when invoked with the
 * same options.</p>
 */
final class DisassembleCommand implements Subcommand {

    @Override
    public String shortDescription() {
        return "Disassemble a slice of Dalvik bytecode at a given offset.";
    }

    @Override
    public void printUsage(PrintStream out) {
        out.println("Usage: java -jar JandroGuard.jar disassemble [options] <DEX>");
        out.println();
        out.println("Options (mirrored from `androguard disassemble`):");
        out.println("      --offset N         Start byte offset within the DEX file (default 0).");
        out.println("                         Hex (0x...) or decimal accepted.");
        out.println("      --size N           How many bytes to disassemble (default: until EOF).");
        out.println("  -h, --help             Show this help.");
    }

    @Override
    public int run(String[] args, PrintStream out, PrintStream err) throws Exception {
        long offset = 0;
        long size = -1;
        String input = null;

        for (int i = 0; i < args.length; i++) {
            String a = args[i];
            switch (a) {
                case "-h":
                case "--help":   printUsage(out); return 0;
                case "--offset": offset = parseLong(takeValue(args, ++i, a)); break;
                case "--size":   size   = parseLong(takeValue(args, ++i, a)); break;
                default:
                    if (a.startsWith("-")) throw new UsageException("Unknown option: " + a);
                    if (input != null) throw new UsageException("Only one DEX accepted.");
                    input = a;
            }
        }
        if (input == null) throw new UsageException("Missing DEX argument.");

        byte[] dexBytes = Files.readAllBytes(Paths.get(input));
        DEX dex = new DEX(dexBytes);

        // Walk every method, decode its instruction list, and print
        // those whose absolute file offset lies within the requested
        // window.  This mirrors what androguard does behind the scenes.
        long sliceEnd = (size < 0) ? Long.MAX_VALUE : offset + size;
        boolean printedAny = false;

        for (com.jandroguard.core.dex.ClassDefItem cls : dex.getClasses()) {
            for (com.jandroguard.core.dex.EncodedMethod m : cls.getMethods()) {
                com.jandroguard.core.dex.DalvikCode code = m.getCode();
                if (code == null) continue;
                long methodStart = code.getOffset() + dexHeaderOffsetToBytecode(code);
                List<Instruction> instructions = m.getInstructions();
                long pos = methodStart;
                for (Instruction ins : instructions) {
                    long insStart = pos;
                    long insEnd = pos + ins.getLength();
                    pos = insEnd;
                    if (insEnd <= offset) continue;
                    if (insStart >= sliceEnd) break;

                    if (!printedAny) {
                        out.printf("[disassembly @ 0x%x .. 0x%x]%n",
                                offset, sliceEnd == Long.MAX_VALUE ? methodStart + dexBytes.length : sliceEnd);
                        printedAny = true;
                    }
                    out.printf("0x%08x  %s -> %s%s%n",
                            insStart,
                            cls.getName(),
                            m.getName(),
                            renderInstruction(ins));
                }
            }
        }
        if (!printedAny) {
            out.println("(no instructions in the requested range)");
        }
        return 0;
    }

    /**
     * Compute the byte offset between a DalvikCode header and the start of
     * its bytecode array.  In the standard DEX layout this is 16 bytes
     * (registers/ins/outs/tries + debug_info_off + insns_size).
     */
    private static long dexHeaderOffsetToBytecode(com.jandroguard.core.dex.DalvikCode code) {
        return 16;
    }

    private static String renderInstruction(Instruction ins) {
        StringBuilder sb = new StringBuilder();
        sb.append("  ").append(ins.getName());
        int[] regs = ins.getRegisters();
        if (regs != null && regs.length > 0) {
            sb.append(" v").append(regs[0]);
            for (int i = 1; i < regs.length; i++) sb.append(", v").append(regs[i]);
        }
        long literal = ins.getLiteral();
        if (literal != 0) sb.append(", #").append(literal);
        String s = ins.getString();
        if (s != null) sb.append(", \"").append(s).append("\"");
        return sb.toString();
    }

    private static long parseLong(String value) {
        String v = value.trim();
        if (v.startsWith("0x") || v.startsWith("0X")) {
            return Long.parseLong(v.substring(2), 16);
        }
        return Long.parseLong(v);
    }

    private static String takeValue(String[] args, int idx, String flag) {
        if (idx >= args.length) throw new UsageException("Flag " + flag + " expects a value.");
        return args[idx];
    }
}
