package com.jandroguard.cli;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Smoke tests for the {@code cg} CLI subcommand.  We feed it the same
 * tiny multidex.apk fixture that {@code androguard cg} is known to
 * handle and check the produced GML for the structural markers the
 * upstream tool always emits (graph header, node attributes, edge
 * blocks).
 */
@DisplayName("cg CLI subcommand")
class CgCommandTest {

    private static final Path APK =
            Path.of("src/test/resources/data/APK/multidex.apk");

    @Test
    @DisplayName("Default invocation produces a valid GML call graph")
    void defaultInvocationWritesGml(@TempDir Path tmp) throws Exception {
        Path out = tmp.resolve("multidex.gml");

        int exit = run("cg", APK.toString(), "-o", out.toString());
        assertEquals(0, exit, "cg should exit 0 on success");

        assertTrue(Files.size(out) > 0, "GML output should be non-empty");
        String body = Files.readString(out, StandardCharsets.UTF_8);

        // Top-level GML scaffolding.
        assertTrue(body.contains("graph"), "GML should declare a graph block");
        assertTrue(body.contains("node"), "GML should contain at least one node");
        assertTrue(body.contains("edge"), "GML should contain at least one edge");

        // Node attributes that match `androguard cg` byte-for-byte.
        assertTrue(body.contains("external"), "GML should expose 'external' attribute");
        assertTrue(body.contains("entrypoint"), "GML should expose 'entrypoint' attribute");
        assertTrue(body.contains("methodname"), "GML should expose 'methodname' attribute");
        assertTrue(body.contains("descriptor"), "GML should expose 'descriptor' attribute");
        assertTrue(body.contains("accessflags"), "GML should expose 'accessflags' attribute");
        assertTrue(body.contains("classname"), "GML should expose 'classname' attribute");

        // Internal-method labels carry the `[access_flags=…] @ 0x<offset>`
        // suffix that androguard adds; external ones don't.  multidex.apk's
        // Foobar/Blafoo classes give us at least one of each.
        assertTrue(body.contains("Lcom/foobar/foo/Foobar;"),
                "GML should reference Foobar, defined in classes.dex");
        assertTrue(body.contains("Lcom/blafoo/bar/Blafoo;"),
                "GML should reference Blafoo, defined in classes2.dex");
        assertTrue(body.contains("[access_flags="),
                "GML should preserve androguard's `[access_flags=…]` label suffix");
        assertTrue(body.contains("@ 0x"),
                "GML should preserve androguard's `@ 0x<offset>` label suffix");
    }

    @Test
    @DisplayName("--output-type is honoured even when the filename has another suffix")
    void outputTypeOverride(@TempDir Path tmp) throws Exception {
        Path out = tmp.resolve("graph.bin");

        int exit = run("cg", APK.toString(),
                "-o", out.toString(),
                "--output-type", "graphml");
        assertEquals(0, exit);

        String body = Files.readString(out, StandardCharsets.UTF_8);
        assertTrue(body.contains("graphml"),
                "GraphML output should contain the 'graphml' XML namespace");
    }

    @Test
    @DisplayName("Filtering flags pass through to MethodAnalysis")
    void filterFlagsApply(@TempDir Path tmp) throws Exception {
        Path out = tmp.resolve("filtered.gml");

        int exit = run("cg", APK.toString(),
                "-o", out.toString(),
                "--methodname", "<init>");
        assertEquals(0, exit);

        String body = Files.readString(out, StandardCharsets.UTF_8);
        // Only init nodes should appear after the filter.
        List<String> lines = List.of(body.split("\\R"));
        long methodNameLines = lines.stream()
                .filter(l -> l.trim().startsWith("methodname "))
                .count();
        long nonInitLines = lines.stream()
                .filter(l -> l.trim().startsWith("methodname "))
                .filter(l -> !l.contains("\"<init>\""))
                .count();
        assertTrue(methodNameLines > 0, "expected at least one methodname attribute");
        assertEquals(0, nonInitLines,
                "expected every node to be an <init>; saw something else");
    }

    @Test
    @DisplayName("Missing input shows usage and exits non-zero")
    void missingInputShowsUsage() {
        ByteArrayOutputStream errBytes = new ByteArrayOutputStream();
        int exit = Main.run(
                new String[]{"cg"},
                new PrintStream(new ByteArrayOutputStream()),
                new PrintStream(errBytes));
        assertEquals(2, exit);
        String err = errBytes.toString(StandardCharsets.UTF_8);
        assertTrue(err.contains("Missing input"), "error: " + err);
        assertTrue(err.contains("Usage:"), "error: " + err);
    }

    @Test
    @DisplayName("Unknown subcommand surfaces helpful message")
    void unknownSubcommand() {
        ByteArrayOutputStream errBytes = new ByteArrayOutputStream();
        int exit = Main.run(
                new String[]{"definitely-not-a-command"},
                new PrintStream(new ByteArrayOutputStream()),
                new PrintStream(errBytes));
        assertEquals(2, exit);
        String err = errBytes.toString(StandardCharsets.UTF_8);
        assertTrue(err.contains("Unknown subcommand"));
    }

    // ----- helpers -----------------------------------------------------------

    /** Invoke {@link Main} with the given argv and return its exit code. */
    private int run(String... argv) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        int exit = Main.run(argv,
                new PrintStream(out, true, StandardCharsets.UTF_8),
                new PrintStream(err, true, StandardCharsets.UTF_8));
        if (exit != 0) {
            // Helpful when a test fails: dump captured output.
            System.out.write(out.toByteArray(), 0, out.size());
            System.err.write(err.toByteArray(), 0, err.size());
        }
        return exit;
    }
}
