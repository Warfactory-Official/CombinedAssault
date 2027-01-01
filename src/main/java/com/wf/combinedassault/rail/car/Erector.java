package com.wf.combinedassault.rail.car;

import com.wf.combinedassault.deck.VehicleHarness;
import com.wf.combinedassault.deck.VehicleMounts;
import com.wf.combinedassault.deck.pojo.MountPointInfo;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.wflib.physics.api.DeckFrame;
import com.wf.wflib.platform.nbt.Nbt;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * A car's boom: what is mounted at {@link #POINT} lies as the pack says at 0 degrees and turns with the boom about its
 * hinge, nose up toward 90.
 */
public final class Erector {

    public static final String POINT = "rocket";
    public static final float RAISED = 90;
    /** Degrees a tick. */
    private static final float RATE = 0.45F;
    /** Ticks between weighings: a load's own parts join it after it joins the car. */
    private static final int WEIGH = 20;

    private final RailCar car;
    private final Vec3 hinge;
    private float angle;
    private float target;
    private float jaws;

    Erector(RailCar car, Vec3 hinge) {
        this.car = car;
        this.hinge = hinge;
    }

    /** Server. Degrees. */
    public float angle() {
        return angle;
    }

    /** Server: where the boom is going. */
    public float target() {
        return target;
    }

    public void raise(boolean up) {
        target = up ? RAISED : 0;
    }

    /** 0..1: the clamps' jaws forced open with the boom down, to take a load from above. */
    public float jaws() {
        return jaws;
    }

    public void jaws(float open) {
        jaws = Math.clamp(open, 0F, 1F);
    }

    public boolean loaded() {
        return VehicleMounts.isOccupied(car, POINT);
    }

    void tick() {
        angle = Mth.approach(angle, target, RATE);
        if (car.harnessedVehicles().isEmpty()) {
            return;
        }
        AbstractVehicle load = VehicleMounts.occupantOf(car, POINT);
        if (load == null) {
            return;
        }
        pose(load);
        if (car.tickCount % WEIGH == 0) {
            weigh(load);
            car.refreshMass();
        }
    }

    private void pose(AbstractVehicle load) {
        MountPointInfo lying = VehicleHarness.mountPointOf(load);
        Quaternionf turn = new Quaternionf().rotationX((float) Math.toRadians(angle));
        Vector3f from = turn.transform(lying.offset.subtract(hinge).toVector3f());
        VehicleHarness.repose(load, hinge.add(from.x, from.y, from.z),
                turn.mul(DeckFrame.fromEulerYXZ(lying.yaw, lying.pitch, lying.roll, new Quaternionf())));
    }

    private static void weigh(AbstractVehicle load) {
        load.harnessedVehicles().forEach(Erector::weigh);
        load.refreshMass();
    }

    void save(CompoundTag tag) {
        tag.putFloat("Boom", angle);
        tag.putFloat("BoomTarget", target);
        tag.putFloat("Jaws", jaws);
    }

    void load(CompoundTag tag) {
        angle = Nbt.getFloat(tag, "Boom");
        target = Nbt.getFloat(tag, "BoomTarget");
        jaws = Nbt.getFloat(tag, "Jaws");
    }
}
