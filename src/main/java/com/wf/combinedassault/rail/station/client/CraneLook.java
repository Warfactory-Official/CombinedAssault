package com.wf.combinedassault.rail.station.client;

import com.wf.combinedassault.rail.station.Lifting;
import com.wf.combinedassault.tow.MissileSling;
import com.wf.combinedassault.tow.TowLinks;
import com.wf.combinedassault.tow.client.TowCable;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.gemrender.asset.ModelCache;
import com.wf.gemrender.gltf.GemRenderGltfModel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;

/** Slings to the load; clips {@code run_loop} (beacon), {@code bridge}, {@code trolley}, {@code lower}, {@code sway_x} and {@code sway_z}. */
public class CraneLook<T extends BlockEntity & Lifting.Machine> extends StationLook<T> {

    private static final int RINGS = 4, SIDES = 4;
    /** Rope pieces from a flank to the belly. */
    private static final int ARC = 3;
    /** Missile's middle to a sling, along it. */
    private static final double HOLD = 1.6;
    private static final float RADIUS = 0.04F;

    /** Of {@code held} at each sling. */
    private final double[] girth = new double[2];
    private ItemStack held = ItemStack.EMPTY;
    private float ran;

    public CraneLook(ModelCache.Handle<GemRenderGltfModel> handle) {
        super(handle, "run_loop", "bridge", "trolley", "lower", "sway_x", "sway_z");
    }

    @Override
    protected double along(T machine, float partial) {
        return machine.lifting().ahead(partial);
    }

    @Override
    protected void pose(T machine, float partial, float passed, float[] times) {
        Lifting lifting = machine.lifting();
        if (passed > 0 && lifting.moving()) {
            ran = (ran + passed) % clips[0].duration();
        }
        times[0] = ran;
        for (int axis = 0; axis < 3; axis++) {
            times[1 + axis] = lifting.share(axis, partial) * clips[1 + axis].duration();
        }
        times[4] = lifting.lean(0, partial) * clips[4].duration();
        times[5] = lifting.lean(1, partial) * clips[5].duration();
    }

    /** Load: from each upper corner of its hull to the nearest pad. Missile: two slings under its belly. */
    @Override
    protected void items(T machine, Stage stage, float partial, int light) {
        Lifting lifting = machine.lifting();
        AbstractVehicle load = lifting.load(machine.getLevel());
        MissileSling missile = lifting.missile();
        if (missile.loaded()) {
            belly(machine, stage, missile, partial, light);
        } else if (load != null && load.getMainCubeOBB() != null) {
            for (int i = 0; i < TowLinks.SLING_LEGS; i++) {
                fromPad(machine, stage, TowCable.point(load, TowLinks.slingLegOffset(load, i), partial), partial, light);
            }
        }
    }

    private void belly(T machine, Stage stage, MissileSling missile, float partial, int light) {
        Lifting lifting = machine.lifting();
        if (held != missile.round()) {
            held = missile.round();
            for (int end = 0; end < 2; end++) {
                girth[end] = MissileSling.depth(held, (end == 1 ^ missile.turned() ? 1 : -1) * HOLD) + RADIUS;
            }
        }
        double middle = MissileSling.below(held);
        for (int i = 0; i < 4; i++) {
            int side = i / 2 * 2 - 1, end = i % 2;
            Vec3 last = null;
            for (int k = 0; k <= ARC; k++) {
                double turn = Math.PI / 2 * k / ARC;
                Vec3 at = lifting.hanging(machine.middle(), machine.lift(), side * girth[end] * Math.cos(turn), middle + girth[end] * Math.sin(turn), (end * 2 - 1) * HOLD, partial);
                if (last == null) {
                    fromPad(machine, stage, at, partial, light);
                } else {
                    rope(stage, last, at, light);
                }
                last = at;
            }
        }
    }

    private void fromPad(T machine, Stage stage, Vec3 to, float partial, int light) {
        Vec3 from = null;
        for (int pad = 0; pad < 4; pad++) {
            Vec3 at = machine.lifting().pad(machine.middle(), machine.lift(), pad / 2 * 2 - 1, pad % 2 * 2 - 1, partial);
            from = from == null || at.distanceToSqr(to) < from.distanceToSqr(to) ? at : from;
        }
        rope(stage, from, to, light);
    }

    private static void rope(Stage stage, Vec3 from, Vec3 to, int light) {
        stage.rope(TowCable.TEXTURE, RINGS, SIDES, from, to, 0, 0, RADIUS, light);
    }
}
