package com.jandroguard.core.apk;

/**
 * Exception thrown when a requested file is not present inside the APK.
 */
public class FileNotPresent extends RuntimeException {

    public FileNotPresent(String message) {
        super(message);
    }

    public FileNotPresent(String message, Throwable cause) {
        super(message, cause);
    }
}
