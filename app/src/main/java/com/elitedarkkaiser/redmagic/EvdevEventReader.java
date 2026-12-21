package com.elitedarkkaiser.redmagic;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Blocking reader for the NX809J's arm64 Linux input_event ABI.
 * /system/bin/cat exits on a revoked evdev descriptor instead of repeatedly
 * polling a disconnected device as getevent can. No polling or EVIOCGRAB.
 */
final class EvdevEventReader {
    private static final int EVENT_SIZE = 24;
    private final InputStream input;
    private final byte[] bytes = new byte[EVENT_SIZE];
    private final ByteBuffer buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);

    EvdevEventReader(InputStream input) {
        this.input = input;
    }

    /** Returns null at clean EOF; a partial terminal event is never dispatched. */
    Event readEvent() throws IOException {
        int offset = 0;
        while (offset < EVENT_SIZE) {
            int n = input.read(bytes, offset, EVENT_SIZE - offset);
            if (n < 0) {
                if (offset == 0) return null;
                throw new EOFException("Truncated evdev event");
            }
            if (n == 0) {
                // Defend against a nonconforming stream without busy-looping.
                throw new IOException("Zero-length evdev read");
            }
            offset += n;
        }
        return new Event(Short.toUnsignedInt(buffer.getShort(16)),
                Short.toUnsignedInt(buffer.getShort(18)), buffer.getInt(20));
    }

    static final class Event {
        final int type;
        final int code;
        final int value;

        Event(int type, int code, int value) {
            this.type = type;
            this.code = code;
            this.value = value;
        }
    }
}
