package com.jandroguard.core.dex;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

/**
 * Low-level byte reader for DEX file parsing.
 * Wraps a ByteBuffer with convenient read methods for DEX structures.
 */
public class DexReader {

    private final ByteBuffer buffer;

    public DexReader(byte[] data) {
        this.buffer = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
    }

    public DexReader(ByteBuffer buffer) {
        this.buffer = buffer;
    }

    // --- Position ---

    public int position() {
        return buffer.position();
    }

    public void seek(int offset) {
        buffer.position(offset);
    }

    public int remaining() {
        return buffer.remaining();
    }

    public int size() {
        return buffer.capacity();
    }

    // --- Primitive reads ---

    public byte readByte() {
        return buffer.get();
    }

    public int readUByte() {
        return buffer.get() & 0xFF;
    }

    public short readShort() {
        return buffer.getShort();
    }

    public int readUShort() {
        return buffer.getShort() & 0xFFFF;
    }

    public int readInt() {
        return buffer.getInt();
    }

    public long readUInt() {
        return buffer.getInt() & 0xFFFFFFFFL;
    }

    public long readLong() {
        return buffer.getLong();
    }

    public byte[] readBytes(int count) {
        byte[] data = new byte[count];
        buffer.get(data);
        return data;
    }

    // --- LEB128 reads ---

    public int readULEB128() {
        return LEB128.readULEB128(buffer);
    }

    public int readULEB128P1() {
        return LEB128.readULEB128P1(buffer);
    }

    public int readSLEB128() {
        return LEB128.readSLEB128(buffer);
    }

    // --- Utility reads ---

    /**
     * Read bytes at a specific offset without changing the current position.
     */
    public byte[] readAt(int offset, int size) {
        int saved = buffer.position();
        buffer.position(offset);
        byte[] data = new byte[size];
        buffer.get(data);
        buffer.position(saved);
        return data;
    }

    /**
     * Read a null-terminated byte string from the current position.
     */
    public byte[] readNullTerminatedBytes() {
        int start = buffer.position();
        while (buffer.hasRemaining()) {
            if (buffer.get() == 0) {
                int end = buffer.position() - 1;
                byte[] result = new byte[end - start];
                buffer.position(start);
                buffer.get(result);
                buffer.get(); // consume the null byte
                return result;
            }
        }
        // Reached end without null terminator
        int end = buffer.position();
        byte[] result = new byte[end - start];
        buffer.position(start);
        buffer.get(result);
        return result;
    }

    /**
     * Set byte order based on endian tag from DEX header.
     */
    public void setByteOrder(int endianTag) {
        if (endianTag == DexConstants.ENDIAN_CONSTANT) {
            buffer.order(ByteOrder.LITTLE_ENDIAN);
        } else if (endianTag == DexConstants.REVERSE_ENDIAN_CONSTANT) {
            buffer.order(ByteOrder.BIG_ENDIAN);
        } else {
            throw new IllegalArgumentException(
                    "Unknown endian tag: 0x" + Integer.toHexString(endianTag));
        }
    }

    public ByteOrder getByteOrder() {
        return buffer.order();
    }

    /**
     * Get the underlying ByteBuffer.
     */
    public ByteBuffer getBuffer() {
        return buffer;
    }
}
