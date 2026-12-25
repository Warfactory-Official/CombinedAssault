package com.wf.combinedassault.rail.station.client;

import com.wf.combinedassault.rail.station.Unloading;
import com.wf.gemrender.asset.ModelCache;
import com.wf.gemrender.gltf.GemRenderGltfModel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.entity.BlockEntity;

/** Clips {@code run_loop} (beacon), {@code travel}, {@code lower} and {@code jaws}. */
public class UnloadingLook<T extends BlockEntity & Unloading.Machine> extends StationLook<T> {

    /** Shut jaws of the drawn grab: height of the heap in them. */
    private static final float HEAP = 5.62F;
    private static final int ITEMS = 24;

    private float ran;

    public UnloadingLook(ModelCache.Handle<GemRenderGltfModel> handle) {
        super(handle, "run_loop", "travel", "lower", "jaws");
    }

    @Override
    protected ItemFall fall(T machine) {
        return (ItemFall) machine.unloading().fx;
    }

    @Override
    protected void pose(T machine, float partial, float passed, float[] times) {
        Unloading unloading = machine.unloading();
        if (passed > 0 && unloading.running()) {
            ran = (ran + passed) % clips[0].duration();
        }
        times[0] = ran;
        times[1] = unloading.travel(partial) * clips[1].duration();
        times[2] = unloading.lowered(partial) * clips[2].duration();
        times[3] = unloading.jaws(partial) * clips[3].duration();
    }

    @Override
    protected void items(T machine, Stage stage, float partial, int light) {
        Unloading unloading = machine.unloading();
        if (!unloading.carrying() || empty()) {
            return;
        }
        float x = Unloading.TRAVEL * unloading.travel(partial), y = HEAP - Unloading.DEPTH * unloading.lowered(partial);
        for (int i = 0; i < ITEMS; i++) {
            // three layers of 2 x 4, wider to the top
            int layer = i / 8, across = i % 2, along = i / 2 % 4;
            float wide = 0.17F + 0.12F * layer;
            item(stage, i * 7 / 3, at(machine, stage, 0).translate(x + (across * 2 - 1) * wide + 0.05F * Mth.sin(i * 5.1F), y + 0.17F * layer, (along - 1.5F) * 0.42F + 0.07F * Mth.sin(i * 3.7F))
                    .rotateY(i * 2.4F).rotateX(0.5F + 0.9F * Mth.sin(i * 1.9F)).scale(0.8F), light);
        }
    }
}
