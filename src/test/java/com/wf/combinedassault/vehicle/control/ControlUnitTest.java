package com.wf.combinedassault.vehicle.control;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ControlUnitTest {

    private static ControlUnit everything() {
        ControlUnit c = new ControlUnit();
        c.forward = true;
        c.leftYaw = true;
        c.functionalRight = true;
        c.xRot = -12.5f;
        c.yRotKeep = true;
        c.yRot = 91f;
        c.stick = true;
        c.stickX = 0.25f;
        c.stickY = -0.75f;
        c.reported = true;
        c.reportedXRot = 1f;
        c.reportedYRot = 2f;
        c.reportedZRot = 3f;
        c.gearRequest = 3;
        c.wheelSteer = true;
        c.wheel = -0.5f;
        c.seq = 42;
        return c;
    }

    private static ControlUnit roundTrip(ControlUnit in) {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        in.write(buf);
        ControlUnit out = ControlUnit.read(buf);
        assertEquals(0, buf.readableBytes(), "read consumed what write produced");
        return out;
    }

    private static void assertSame(ControlUnit a, ControlUnit b) {
        assertEquals(a.forward, b.forward);
        assertEquals(a.backward, b.backward);
        assertEquals(a.leftYaw, b.leftYaw);
        assertEquals(a.rightYaw, b.rightYaw);
        assertEquals(a.functionalRight, b.functionalRight);
        assertEquals(a.xRot, b.xRot);
        assertEquals(a.yRot, b.yRot);
        assertEquals(a.yRotKeep, b.yRotKeep);
        assertEquals(a.stick, b.stick);
        assertEquals(a.stickX, b.stickX);
        assertEquals(a.stickY, b.stickY);
        assertEquals(a.reported, b.reported);
        assertEquals(a.reportedXRot, b.reportedXRot);
        assertEquals(a.reportedYRot, b.reportedYRot);
        assertEquals(a.reportedZRot, b.reportedZRot);
        assertEquals(a.gearRequest, b.gearRequest);
        assertEquals(a.wheelSteer, b.wheelSteer);
        assertEquals(a.wheel, b.wheel);
        assertEquals(a.seq, b.seq);
    }

    @Test
    void wireRoundTripKeepsEveryField() {
        ControlUnit in = everything();
        assertSame(in, roundTrip(in));
    }

    @Test
    void optionalFloatsAreOmittedWhenTheirFlagIsOff() {
        ControlUnit plain = new ControlUnit();
        FriendlyByteBuf small = new FriendlyByteBuf(Unpooled.buffer());
        plain.write(small);
        FriendlyByteBuf full = new FriendlyByteBuf(Unpooled.buffer());
        everything().write(full);
        assertEquals(full.readableBytes() - small.readableBytes(), 4 * 6, "stick(2) + reported(3) + wheel(1) floats");
        assertSame(plain, roundTrip(plain));
    }

    @Test
    void copyFromCopiesTheWireFieldsButNotServerTurn() {
        ControlUnit from = everything();
        from.turnX = 9;
        ControlUnit into = new ControlUnit();
        into.turnX = 5;
        into.copyFrom(from);
        assertSame(from, into);
        assertEquals(5, into.turnX, "turn is a server-side input, not part of the copy");
    }

    @Test
    void sanitizeClampsAxesAndRejectsNonFinite() {
        ControlUnit c = new ControlUnit();
        c.stickX = 3;
        c.stickY = -3;
        c.wheel = 2;
        assertTrue(c.sanitize());
        assertEquals(1, c.stickX);
        assertEquals(-1, c.stickY);
        assertEquals(1, c.wheel);
        c.yRot = Float.NaN;
        assertFalse(c.sanitize());
        ControlUnit inf = new ControlUnit();
        inf.reportedZRot = Float.POSITIVE_INFINITY;
        assertFalse(inf.sanitize());
    }

    @Test
    void resetClearsEverythingExceptSequence() {
        ControlUnit c = everything();
        c.reset();
        assertFalse(c.forward);
        assertFalse(c.stick);
        assertEquals(ControlUnit.NO_GEAR, c.gearRequest);
        assertEquals(42, c.seq);
    }
}
