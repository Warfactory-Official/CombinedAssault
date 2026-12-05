package com.wf.combinedassault.uav.autonomy;

import com.wf.combinedassault.aircraft.AircraftAerodynamics;
import com.wf.combinedassault.aircraft.RotaryWingVehicle;
import com.wf.combinedassault.dynamics.PhysicsEngine;
import com.wf.combinedassault.uav.multirotor.MultirotorFlight;
import com.wf.combinedassault.vehicle.control.ControlUnit;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.pojo.AutonomyInfo;
import com.wf.combinedassault.vehicle.remote.Mobility;
import com.wf.wflib.geom.api.flight.Airframe;
import com.wf.wflib.geom.api.flight.FlightAttitude;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Turns a wflib guidance setpoint into controls, server side, no driver aboard. The controls are the ones a
 * driver writes, chosen by {@link AbstractVehicle#mobility()}.
 * <p>
 * SURFACE: steer to heading, bang-bang speed (TowDriver pattern). TODO: no ground path planning.
 * FIXED_WING: setpoint slower than {@code minSpeed/4} => orbit (cannot hover); ground roll rotates at
 * 0.9 x {@code minSpeed}. TODO: no runway approach: LANDING = descending orbit to touchdown.
 * ROTARY: hover loop with a velocity target, or {@code Multirotor.step} (same controller as the STABILIZED stick).
 */
public final class Autopilot {

    private static final float STEER_DEADBAND = 4.0f;
    private static final double STOP = 0.02;
    private static final float ORBIT_RATE = 3.0f;
    private static final float ROTATE_PITCH = -8.0f;
    private static final float MAX_CLIMB_PITCH = -20.0f;
    private static final float MAX_DIVE_PITCH = 15.0f;

    private final Mobility mobility;
    private final double minSpeed;

    private Autopilot(Mobility mobility, double minSpeed) {
        this.mobility = mobility;
        this.minSpeed = minSpeed;
    }

    public static Autopilot of(AbstractVehicle vehicle, AutonomyInfo info) {
        Mobility mobility = vehicle.mobility();
        if (mobility == Mobility.NONE) {
            throw new IllegalStateException(vehicle.getVehicleId() + ": autonomy needs a vehicle that moves, "
                    + vehicle.getClass().getSimpleName() + " has no mobility");
        }
        return new Autopilot(mobility, info.minSpeed);
    }

    /** Never leaves the ground: cruise altitude 0, so TAKEOFF/LANDING complete at once. */
    public boolean grounded() {
        return mobility == Mobility.SURFACE;
    }

    /** Limits the planner (stopping distance, approach speed, range) works to. */
    public Airframe envelope(AbstractVehicle vehicle) {
        return switch (mobility) {
            case SURFACE -> new Airframe(PhysicsEngine.G, 1.0, Math.toRadians(10.0), Math.toRadians(5.0),
                    0.02, 0.01, 0.5, 0.0, 0.0, 0.0, 0.0);
            case FIXED_WING -> new Airframe(PhysicsEngine.G, 2.0, Math.toRadians(25.0), Math.toRadians(2.0),
                    0.01, 0.005, 0.3, 0.1, 0.4, 0.4, 0.0);
            case ROTARY -> {
                RotaryWingVehicle rotor = (RotaryWingVehicle) vehicle;
                if (rotor.multirotor != null) {
                    yield rotor.multirotor.airframe(vehicle, 1.0, false);
                }
                AircraftAerodynamics a = rotor.aerodynamics();
                yield new Airframe(PhysicsEngine.G, 2.0, Math.toRadians(a.hoverMaxTilt), Math.toRadians(3.0),
                        0.02, 0.01, 0.5, 0.2, a.hoverClimbRate, a.hoverClimbRate, 0.0);
            }
            case NONE -> throw new IllegalStateException();
        };
    }

    public FlightAttitude attitude(AbstractVehicle vehicle) {
        return switch (mobility) {
            case SURFACE -> FlightAttitude.LEVEL;
            case FIXED_WING -> MultirotorFlight.attitudeOf(vehicle.relativeRotDirection(new Vec3(0, 1, 0), false), 1.0);
            case ROTARY -> {
                RotaryWingVehicle rotor = (RotaryWingVehicle) vehicle;
                yield rotor.multirotor != null ? rotor.multirotor.attitude()
                        : MultirotorFlight.attitudeOf(vehicle.relativeRotDirection(new Vec3(0, 1, 0), false),
                        rotor.getCollectivePitch() / 100.0);
            }
            case NONE -> throw new IllegalStateException();
        };
    }

    /**
     * @param desired blocks/tick
     * @param feedForward blocks/tick²
     * @param yaw MC degrees
     */
    public void fly(AbstractVehicle vehicle, Vec3 desired, Vec3 feedForward, float yaw) {
        switch (mobility) {
            case SURFACE -> surface(vehicle, desired);
            case FIXED_WING -> fixedWing(vehicle, desired);
            case ROTARY -> rotary((RotaryWingVehicle) vehicle, desired, feedForward, yaw);
            case NONE -> throw new IllegalStateException();
        }
    }

    private static void surface(AbstractVehicle vehicle, Vec3 desired) {
        ControlUnit c = vehicle.controlUnit;
        c.reset();
        double want = Math.sqrt(desired.x * desired.x + desired.z * desired.z);
        if (want < STOP) {
            c.up = true;
            return;
        }
        float heading = (float) Math.toDegrees(Math.atan2(-desired.x, desired.z));
        float error = Mth.wrapDegrees(heading - vehicle.getYRot());
        if (error > STEER_DEADBAND) {
            c.right = true;
        } else if (error < -STEER_DEADBAND) {
            c.left = true;
        }
        c.yRot = heading;
        Vec3 look = vehicle.getLookAngle();
        double speed = vehicle.getDeltaMovement().dot(new Vec3(look.x, 0, look.z).normalize());
        if (speed < want) {
            c.forward = true;
        } else if (speed > want + 0.08) {
            c.backward = true;
        }
    }

    private void fixedWing(AbstractVehicle vehicle, Vec3 desired) {
        ControlUnit c = vehicle.controlUnit;
        c.reset();
        double horizontal = Math.sqrt(desired.x * desired.x + desired.z * desired.z);
        double speed = vehicle.getDeltaMovement().length();
        boolean ground = vehicle.groundedOrOnDeck();
        double want = Math.max(this.minSpeed, desired.length());
        if (horizontal < this.minSpeed * 0.25) {
            c.yRot = ground ? vehicle.getYRot() : vehicle.getYRot() + ORBIT_RATE;
        } else {
            c.yRot = (float) Math.toDegrees(Math.atan2(-desired.x, desired.z));
        }
        if (ground) {
            c.xRot = speed < this.minSpeed * 0.9 ? 0.0f : ROTATE_PITCH;
        } else {
            c.xRot = Mth.clamp((float) -Math.toDegrees(Math.atan2(desired.y, want)), MAX_CLIMB_PITCH, MAX_DIVE_PITCH);
        }
        if (speed < want) {
            c.forward = true;
        } else if (speed > want * 1.15) {
            c.backward = true;
        }
    }

    private static void rotary(RotaryWingVehicle rotor, Vec3 desired, Vec3 feedForward, float yaw) {
        if (rotor.multirotor != null) {
            rotor.multirotor.command(desired, feedForward, yaw);
            return;
        }
        ControlUnit c = rotor.controlUnit;
        c.reset();
        c.yRot = yaw;
        rotor.hoverMode = true;
        rotor.autopilotVelocity = desired;
    }
}
