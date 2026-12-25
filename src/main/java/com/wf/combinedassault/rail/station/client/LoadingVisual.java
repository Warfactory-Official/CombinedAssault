package com.wf.combinedassault.rail.station.client;

import com.wf.combinedassault.rail.station.Loading;
import com.wf.gemrender.asset.ModelCache;
import com.wf.gemrender.gltf.GemRenderGltfModel;
import dev.engine_room.flywheel.api.visualization.VisualizationContext;
import dev.engine_room.flywheel.lib.instance.TransformedInstance;
import net.minecraft.world.level.block.entity.BlockEntity;

/** Clips {@code run_loop} (bucket lift) and {@code chute}. */
public class LoadingVisual<T extends BlockEntity & Loading.Machine> extends StationVisual<T> {

    /** Of the drawn lift, tools/internal/model_station.py: bucket spacing, its time, lowest bucket. */
    private static final int BUCKETS = 15;
    private static final float PITCH = 0.6F, PITCH_TIME = 0.5F, LOWEST = 1.2F;
    /** Bucket loads that differ; whole number of them in the loop. */
    private static final int LOADS = 4;
    /** Items on a bucket: two on its closed top, one over them. */
    private static final int HEAP = 3;

    private final TransformedInstance[] lifted = new TransformedInstance[HEAP * BUCKETS];
    /** Bit k: bucket k from the bottom carries something. */
    private int filled;
    private int step;
    private float ran;

    public LoadingVisual(VisualizationContext context, T machine, float partial, ModelCache.Handle<GemRenderGltfModel> handle) {
        super(context, machine, partial, handle, "run_loop", "chute");
    }

    @Override
    protected ItemFall fall() {
        return (ItemFall) blockEntity.loading().fx;
    }

    @Override
    protected void pose(float partial, float passed, float[] times) {
        float chute = blockEntity.loading().chute(partial);
        if (passed < 0 && blockEntity.loading().pouring()) {
            filled = (1 << BUCKETS) - 1;
        }
        if (passed > 0 && (chute > 0 || filled != 0)) {
            ran = (ran + passed) % clips[0].duration();
        }
        times[0] = ran;
        times[1] = chute * clips[1].duration();
    }

    @Override
    protected void items(float partial) {
        boolean feeding = blockEntity.loading().chute(partial) > 0;
        int now = (int) (ran / PITCH_TIME);
        for (; step != now; step = (step + 1) % LOADS) {
            filled = (filled << 1 | (feeding ? 1 : 0)) & (1 << BUCKETS) - 1;
        }
        if (filled == 0 || streams().isEmpty()) {
            drop(lifted);
            return;
        }
        for (int i = 0; i < lifted.length; i++) {
            int bucket = i / HEAP, place = i % HEAP, load = Math.floorMod(bucket - step, LOADS) * HEAP + place;
            if ((filled >> bucket & 1) == 0) {
                drop(lifted, i);
                continue;
            }
            lifted[i] = item(lifted[i], load);
            lifted[i].translate(3.04F, LOWEST + (place == 2 ? 0.49F : 0.40F) + PITCH * (bucket + ran / PITCH_TIME - now), place == 2 ? 0 : 0.3F * place - 0.15F)
                    .rotateY(load * 2.4F).rotateX(1.1F + 0.3F * (load % 3)).scale(0.7F);
            lifted[i].setChanged();
        }
    }

    @Override
    protected void dropItems() {
        drop(lifted);
    }
}
