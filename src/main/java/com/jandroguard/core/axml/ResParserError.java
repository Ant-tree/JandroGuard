package com.jandroguard.core.axml;

/**
 * Exception thrown when parsing Android resource files (AXML/ARSC) fails.
 */
public class ResParserError extends RuntimeException {

    public ResParserError(String message) {
        super(message);
    }

    public ResParserError(String message, Throwable cause) {
        super(message, cause);
    }
}
