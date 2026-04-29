package com.jandroguard.core.apk;

/**
 * Exception thrown when an APK file is broken or malformed.
 */
public class BrokenAPKError extends RuntimeException {

    public BrokenAPKError(String message) {
        super(message);
    }

    public BrokenAPKError(String message, Throwable cause) {
        super(message, cause);
    }
}
