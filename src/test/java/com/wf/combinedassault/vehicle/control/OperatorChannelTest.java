package com.wf.combinedassault.vehicle.control;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OperatorChannelTest {
    private final OperatorChannel channel = new OperatorChannel(null);
    private final ControlUnit live = new ControlUnit();
    private int sent;

    private void send(boolean forward) {
        ControlUnit input = new ControlUnit();
        input.seq = sent++;
        input.forward = forward;
        input.yRot = sent;
        channel.queue(live, input);
    }

    private void drive(int ticks) {
        for (int i = 0; i < ticks; i++) {
            send(true);
            channel.consume(live);
        }
    }

    @Test
    void clientHitchRepeatsNoStep() {
        drive(20);
        int waiting = channel.queued();
        for (int i = 0; i < 4; i++) {
            channel.consume(live);
        }
        for (int i = 0; i < 4; i++) {
            send(true);
        }
        assertEquals(waiting, channel.queued());
        drive(1);
        assertEquals(sent - 1 - waiting, live.seq);
    }

    @Test
    void keyChangedInTheHitchStillTakesEffect() {
        drive(20);
        for (int i = 0; i < 4; i++) {
            channel.consume(live);
        }
        for (int i = 0; i < 4; i++) {
            send(false);
        }
        assertTrue(channel.consume(live));
        assertFalse(live.forward);
    }

    @Test
    void ticksLostForGoodAreCaughtUpWith() {
        drive(20);
        for (int i = 0; i < 100; i++) {
            channel.consume(live);
        }
        int acked = 0;
        for (int i = 0; i < 40; i++) {
            send(true);
            acked += channel.consume(live) ? 1 : 0;
        }
        assertTrue(acked >= 30, "acked " + acked);
        assertTrue(live.seq < sent, "ahead of the client");
    }
}
