package com.wf.combinedassault.rail.station.client;

import com.wf.combinedassault.rail.station.Lifting;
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
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;

/** Slings to the load; clips {@code run_loop} (beacon), {@code bridge}, {@code trolley}, {@code lower}, {@code sway_x} and {@code sway_z}. */
public class CraneVisual<T extends BlockEntity & Lifting.Machine> extends StationVisual<T> {

    private static final int RINGS = 4, SIDES = 4;
    private static final float RADIUS = 0.04F, TILING = 0.5F;

    private final RopeInstance[] legs = new RopeInstance[TowLinks.SLING_LEGS];
    private float ran;

    public CraneVisual(VisualizationContext context, T machine, float partial, ModelCache.Handle<GemRenderGltfModel> handle) {
        super(context, machine, partial, handle, "run_loop", "bridge", "trolley", "lower", "sway_x", "sway_z");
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

    /** From each upper corner of the load's hull to the nearest pad. */
    @Override
    protected void items(float partial) {
        Lifting lifting = blockEntity.lifting();
        AbstractVehicle load = lifting.load(level);
        if (load == null || load.getMainCubeOBB() == null) {
            dropItems();
            return;
        }
        Vec3i origin = renderOrigin();
        for (int i = 0; i < legs.length; i++) {
            if (legs[i] == null) {
                legs[i] = instancerProvider().instancer(GemRenderRopeTypes.ROPE, RopeModels.cutout(TowCable.TEXTURE, RINGS, SIDES)).createInstance();
                legs[i].colorArgb(0xFFFFFFFF);
            }
            Vec3 to = TowCable.point(load, TowLinks.slingLegOffset(load, i), partial), from = null;
            for (int pad = 0; pad < 4; pad++) {
                Vec3 at = lifting.pad(blockEntity.middle(), blockEntity.lift(), pad / 2 * 2 - 1, pad % 2 * 2 - 1, partial);
                from = from == null || at.distanceToSqr(to) < from.distanceToSqr(to) ? at : from;
            }
            legs[i].between((float) (from.x - origin.getX()), (float) (from.y - origin.getY()), (float) (from.z - origin.getZ()),
                            (float) (to.x - origin.getX()), (float) (to.y - origin.getY()), (float) (to.z - origin.getZ()))
                    .radius(RADIUS)
                    .tiling((float) (from.distanceTo(to) / TILING))
                    .litUniformly(light())
                    .refresh();
            legs[i].setChanged();
        }
    }

    @Override
    protected void dropItems() {
        for (int i = 0; i < legs.length; i++) {
            if (legs[i] != null) {
                legs[i].delete();
                legs[i] = null;
            }
        }
    }
}
