package com.wf.combinedassault.uav.multirotor;

import com.wf.wflib.geom.api.flight.FlightAttitude;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MultirotorAttitudeTest {
    @Test
    void attitudeOfInvertsThrustAxis() {
        for (double[] t : new double[][]{{0, 0}, {0.3, 0}, {0, -0.5}, {0.4, 0.7}, {-1.1, 0.2}}) {
            FlightAttitude a = new FlightAttitude(t[0], t[1], 0.5);
            FlightAttitude back = MultirotorFlight.attitudeOf(a.thrustAxis(), 0.5);
            assertEquals(t[0], back.tiltX(), 1e-9);
            assertEquals(t[1], back.tiltZ(), 1e-9);
            assertEquals(0.5, back.throttle(), 0.0);
        }
    }

    @Test
    void levelAxisIsZeroTilt() {
        FlightAttitude a = MultirotorFlight.attitudeOf(new Vec3(0, 1, 0), 1.0);
        assertEquals(0.0, a.tiltX(), 0.0);
        assertEquals(0.0, a.tiltZ(), 0.0);
    }
}
