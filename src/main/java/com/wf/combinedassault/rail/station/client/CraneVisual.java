package com.wf.combinedassault.rail.station.client;

import com.wf.combinedassault.rail.station.Lifting;
import com.wf.combinedassault.tow.MissileSling;
import com.wf.combinedassault.tow.TowLinks;
import com.wf.combinedassault.tow.client.TowCable;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.gemrender.asset.ModelCache;
import com.wf.gemrender.gltf.GemRenderGltfModel;
import com.wf.gemrender.rope.GemRenderRopeTypes;
import com.wf.gemrender.rope.RopeInstance;
import com.wf.gemrender.rope.RopeModels;
import dev.engine_room.flywheel.api.visualization.VisualizationContext;
import net.minecraft.core.Vec3i;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;

/** Slings to the load; clips {@code run_loop} (beacon), {@code bridge}, {@code trolley}, {@code lower}, {@code sway_x} and {@code sway_z}. */
public class CraneVisual<T extends BlockEntity & Lifting.Machine> extends StationVisual<T> {

    private static final int RINGS = 4, SIDES = 4;
    /** Rope pieces from a flank to the belly. */
    private static final int ARC = 3;
    /** Missile's middle to a sling, along it. */
    private static final double HOLD = 1.6;
    private static final float RADIUS = 0.04F, TILING = 0.5F;

    private final RopeInstance[] legs = new RopeInstance[TowLinks.SLING_LEGS + 4 * ARC];
    /** Of {@code held} at each sling. */
    private final double[] girth = new double[2];
    private ItemStack held = ItemStack.EMPTY;
    private float ran;

    public CraneVisual(VisualizationContext context, T machine, float partial, ModelCache.Handle<GemRenderGltfModel> handle) {
        super(context, machine, partial, handle, "run_loop", "bridge", "trolley", "lower", "sway_x", "sway_z");
    }

    @Override
    protected double along(float partial) {
        return blockEntity.lifting().ahead(partial);
    }

    @Override
    protected ItemFall fall() {
        return null;
    }

    @Override
    protected void pose(float partial, float passed, float[] times) {
        Lifting lifting = blockEntity.lifting();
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
    protected void items(float partial) {
        Lifting lifting = blockEntity.lifting();
        AbstractVehicle load = lifting.load(level);
        MissileSling missile = lifting.missile();
        if (missile.loaded()) {
            belly(lifting, missile, partial);
        } else if (load != null && load.getMainCubeOBB() != null) {
            for (int i = 0; i < TowLinks.SLING_LEGS; i++) {
                fromPad(i, TowCable.point(load, TowLinks.slingLegOffset(load, i), partial), partial);
            }
            drop(TowLinks.SLING_LEGS);
        } else {
            drop(0);
        }
    }

    private void belly(Lifting lifting, MissileSling missile, float partial) {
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
                Vec3 at = lifting.hanging(blockEntity.middle(), blockEntity.lift(), side * girth[end] * Math.cos(turn), middle + girth[end] * Math.sin(turn), (end * 2 - 1) * HOLD, partial);
                if (last == null) {
                    fromPad(i, at, partial);
                } else {
                    rope(4 + i * ARC + k - 1, last, at);
                }
                last = at;
            }
        }
    }

    private void fromPad(int i, Vec3 to, float partial) {
        Vec3 from = null;
        for (int pad = 0; pad < 4; pad++) {
            Vec3 at = blockEntity.lifting().pad(blockEntity.middle(), blockEntity.lift(), pad / 2 * 2 - 1, pad % 2 * 2 - 1, partial);
            from = from == null || at.distanceToSqr(to) < from.distanceToSqr(to) ? at : from;
        }
        rope(i, from, to);
    }

    private void rope(int i, Vec3 from, Vec3 to) {
        if (legs[i] == null) {
            legs[i] = instancerProvider().instancer(GemRenderRopeTypes.ROPE, RopeModels.cutout(TowCable.TEXTURE, RINGS, SIDES)).createInstance();
            legs[i].colorArgb(0xFFFFFFFF);
        }
        Vec3i origin = renderOrigin();
        legs[i].between((float) (from.x - origin.getX()), (float) (from.y - origin.getY()), (float) (from.z - origin.getZ()),
                        (float) (to.x - origin.getX()), (float) (to.y - origin.getY()), (float) (to.z - origin.getZ()))
                .radius(RADIUS)
                .tiling((float) (from.distanceTo(to) / TILING))
                .litUniformly(light())
                .refresh();
        legs[i].setChanged();
    }

    @Override
    protected void dropItems() {
        drop(0);
    }

    private void drop(int first) {
        for (int i = first; i < legs.length; i++) {
            if (legs[i] != null) {
                legs[i].delete();
                legs[i] = null;
            }
        }
    }
}
