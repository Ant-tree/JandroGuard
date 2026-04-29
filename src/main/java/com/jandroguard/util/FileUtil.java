package com.jandroguard.util;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * File I/O utility functions.
 * Converted from androguard/util.py (file I/O portion).
 */
public final class FileUtil {

    private FileUtil() {}

    /**
     * Read bytes from a stream at a specific offset, then restore the position.
     *
     * @param raf    the RandomAccessFile
     * @param offset the offset to read from
     * @param size   number of bytes to read (-1 for all remaining)
     * @return the bytes read
     */
    public static byte[] readAt(RandomAccessFile raf, long offset, int size) throws IOException {
        long savedPos = raf.getFilePointer();
        raf.seek(offset);
        byte[] data;
        if (size < 0) {
            data = new byte[(int) (raf.length() - offset)];
        } else {
            data = new byte[size];
        }
        raf.readFully(data);
        raf.seek(savedPos);
        return data;
    }

    /**
     * Read an entire file as bytes.
     */
    public static byte[] readFile(String filename) throws IOException {
        return Files.readAllBytes(Path.of(filename));
    }

    /**
     * Read an entire file as a string.
     */
    public static String readFileAsString(String filename) throws IOException {
        return Files.readString(Path.of(filename));
    }
}
