package com.wf.combinedassault.tow;

import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.wflib.core.api.Turn;
import com.wf.wflib.physics.api.Coupling;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

/** Towed vehicle holds the coupling (not tractor: many hitches, one trailer-side link) => train = chain. */
public final class TowLink implements Coupling {

    private final AbstractVehicle tractor;
    private final String hitchId;
    private final TowMode mode;

    /** Paid out, blocks. */
    private volatile double cable;

    /** {@link Winch#IN} .. {@link Winch#OUT}. */
    private int reel;
    /** Consecutive ticks the winch could not take rope in. */
    private int stalledTicks;
    private Vec3 loadAt = Vec3.ZERO;
    @Nullable
    private Vec3 joint;

    /** Consecutive ticks over the strain threshold; feeds the break check. */
    private int strainTicks;

    /** Coupling open past its length after the last step; reported, and what breaks the link past a threshold. */
    private double strain;

    /** Last step's joint impulses (ball x/y/z or rope x, yaw stop, axle, roll): next step's warm start. */
    private final Vector3f impulse = new Vector3f();
    private final Vector3f[] ropeImpulses = {new Vector3f(), new Vector3f(), new Vector3f()};
    private float yawImpulse, axleImpulse, rollImpulse;

    TowLink(AbstractVehicle tractor, String hitchId, TowMode mode, double cable) {
        this.tractor = tractor;
        this.hitchId = hitchId;
        this.mode = mode;
        this.cable = cable;
    }

    @Override
    public AbstractVehicle tractor() {
        return tractor;
    }

    public String hitchId() {
        return hitchId;
    }

    public TowMode mode() {
        return mode;
    }

    public double cable() {
        return cable;
    }

    void cable(double cable) {
        this.cable = cable;
    }

    public int reel() {
        return reel;
    }

    void reel(int direction) {
        reel = direction;
        stalledTicks = 0;
    }

    int stall(boolean stalled) {
        return stalledTicks = stalled ? stalledTicks + 1 : 0;
    }

    /** Since the last call. */
    Vec3 loadMoved(Vec3 at) {
        Vec3 moved = at.subtract(loadAt);
        loadAt = at;
        return moved;
    }

    /** Joint, tractor frame, differs from the last call's. */
    boolean jointMoved(Vec3 at) {
        boolean moved = !at.equals(joint);
        joint = at;
        return moved;
    }

    public double strain() {
        return strain;
    }

    public int strainTicks() {
        return strainTicks;
    }

    @Nullable
    public HitchInfo hitch() {
        return tractor.towing.hitch(hitchId);
    }

    /** Step task: one island holds both ends. */
    @Override
    public boolean axle() {
        return mode != TowMode.SLING;
    }

    @Override
    public Vector3f impulse() {
        return impulse;
    }

    @Override
    public Vector3f[] ropeImpulses() {
        return ropeImpulses;
    }

    @Override
    public float yawImpulse() {
        return yawImpulse;
    }

    @Override
    public float axleImpulse() {
        return axleImpulse;
    }

    @Override
    public float rollImpulse() {
        return rollImpulse;
    }

    @Override
    public void impulses(float yaw, float axle, float roll) {
        yawImpulse = yaw;
        axleImpulse = axle;
        rollImpulse = roll;
    }

    /** Both ends went over an edge of the ground. */
    public void crossed(Turn turn) {
        loadAt = turn.point(loadAt);
        if (!mode.rope()) {
            impulse.set((float) turn.directionX(impulse.x, impulse.z), impulse.y, (float) turn.directionZ(impulse.x, impulse.z));
        }
    }

    void recordStrain(double distance, boolean straining) {
        this.strain = distance;
        this.strainTicks = straining ? strainTicks + 1 : 0;
    }

}
