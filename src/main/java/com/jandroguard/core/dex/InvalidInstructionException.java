package com.jandroguard.core.dex;

/**
 * Thrown when an invalid Dalvik instruction is encountered during parsing.
 */
public class InvalidInstructionException extends RuntimeException {
    public InvalidInstructionException(String message) {
        super(message);
    }

    public InvalidInstructionException(String message, Throwable cause) {
        super(message, cause);
    }
}
