package com.jandroguard.core.config;

/**
 * Thrown when a requested API-specific resource cannot be found.
 */
public class InvalidResourceException extends RuntimeException {
    public InvalidResourceException(String message) {
        super(message);
    }
}
