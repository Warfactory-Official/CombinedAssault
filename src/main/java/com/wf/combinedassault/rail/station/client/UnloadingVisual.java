package com.wf.combinedassault.rail.station.client;

import com.wf.combinedassault.rail.station.Unloading;
import com.wf.gemrender.asset.ModelCache;
import com.wf.gemrender.gltf.GemRenderGltfModel;
import dev.engine_room.flywheel.api.visualization.VisualizationContext;
import dev.engine_room.flywheel.lib.instance.TransformedInstance;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.entity.BlockEntity;

/** Clips {@code run_loop} (beacon), {@code travel}, {@code lower} and {@code jaws}. */
public class UnloadingVisual<T extends BlockEntity & Unloading.Machine> extends StationVisual<T> {

    /** Shut jaws of the drawn grab: height of the heap in them. */
    private static final float HEAP = 5.62F;
    private static final int ITEMS = 24;

    private final TransformedInstance[] carried = new TransformedInstance[ITEMS];
    private float ran;

    public UnloadingVisual(VisualizationContext context, T machine, float partial, ModelCache.Handle<GemRenderGltfModel> handle) {
        super(context, machine, partial, handle, "run_loop", "travel", "lower", "jaws");
    }

    @Override
    protected ItemFall fall() {
        return (ItemFall) blockEntity.unloading().fx;
    }

    @Override
    protected void pose(float partial, float passed, float[] times) {
        Unloading unloading = blockEntity.unloading();
        if (passed > 0 && unloading.running()) {
            ran = (ran + passed) % clips[0].duration();
        }
        times[0] = ran;
        times[1] = unloading.travel(partial) * clips[1].duration();
        times[2] = unloading.lowered(partial) * clips[2].duration();
        times[3] = unloading.jaws(partial) * clips[3].duration();
    }

    @Override
    protected void items(float partial) {
        Unloading unloading = blockEntity.unloading();
        if (!unloading.carrying() || streams().isEmpty()) {
            drop(carried);
            return;
        }
        float x = Unloading.TRAVEL * unloading.travel(partial), y = HEAP - Unloading.DEPTH * unloading.lowered(partial);
        for (int i = 0; i < ITEMS; i++) {
            // three layers of 2 x 4, wider to the top
            int layer = i / 8, across = i % 2, along = i / 2 % 4;
            float wide = 0.17F + 0.12F * layer;
            carried[i] = item(carried[i], i * 7 / 3);
            carried[i].translate(x + (across * 2 - 1) * wide + 0.05F * Mth.sin(i * 5.1F), y + 0.17F * layer, (along - 1.5F) * 0.42F + 0.07F * Mth.sin(i * 3.7F))
                    .rotateY(i * 2.4F).rotateX(0.5F + 0.9F * Mth.sin(i * 1.9F)).scale(0.8F);
            carried[i].setChanged();
        }
    }

    @Override
    protected void dropItems() {
        drop(carried);
    }
}
