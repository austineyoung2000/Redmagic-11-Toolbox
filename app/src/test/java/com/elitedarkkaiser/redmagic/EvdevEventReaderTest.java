package com.elitedarkkaiser.redmagic;

import static org.junit.Assert.*;
import java.io.ByteArrayInputStream;
import java.io.EOFException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.junit.Test;

public class EvdevEventReaderTest {
    @Test public void decodesPartialReadsAndUnsignedTrackingId() throws Exception {
        byte[] bytes = ByteBuffer.allocate(48).order(ByteOrder.LITTLE_ENDIAN)
                .putLong(1).putLong(2).putShort((short) 3).putShort((short) 0x39).putInt(-1)
                .putLong(3).putLong(4).putShort((short) 1).putShort((short) 65).putInt(1)
                .array();
        EvdevEventReader reader = new EvdevEventReader(new ByteArrayInputStream(bytes) {
            @Override public synchronized int read(byte[] b, int off, int len) {
                return super.read(b, off, Math.min(len, 5));
            }
        });
        EvdevEventReader.Event released = reader.readEvent();
        assertEquals(3, released.type);
        assertEquals(0x39, released.code);
        assertEquals(0xffffffffL, Integer.toUnsignedLong(released.value));
        EvdevEventReader.Event pressed = reader.readEvent();
        assertEquals(1, pressed.type);
        assertEquals(65, pressed.code);
        assertEquals(1, pressed.value);
        assertNull(reader.readEvent());
    }

    @Test(expected = EOFException.class)
    public void rejectsTruncatedEvent() throws Exception {
        new EvdevEventReader(new ByteArrayInputStream(new byte[23])).readEvent();
    }
}
