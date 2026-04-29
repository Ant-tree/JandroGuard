package com.jandroguard.cli;

import java.io.PrintStream;

/**
 * Contract every {@link Main} subcommand implements.
 */
interface Subcommand {

    /** Human-readable one-liner shown by {@code Main}'s usage text. */
    String shortDescription();

    /** Print this subcommand's full {@code --help} output to the writer. */
    void printUsage(PrintStream out);

    /**
     * Execute the subcommand.
     *
     * @param args remaining argv after the subcommand name was consumed
     * @return process exit code (0 on success)
     * @throws UsageException when invocation flags are wrong; {@link Main}
     *                       turns this into an exit-2 with a usage banner
     * @throws Exception     for any other unrecoverable error
     */
    int run(String[] args, PrintStream out, PrintStream err) throws Exception;

    /**
     * Thrown by subcommands when the caller passed something this command
     * does not understand.  {@link Main} catches it and reprints help.
     */
    final class UsageException extends RuntimeException {
        UsageException(String message) { super(message); }
    }
}
