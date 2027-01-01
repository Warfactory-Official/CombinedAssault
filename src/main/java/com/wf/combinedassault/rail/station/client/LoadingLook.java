package com.wf.combinedassault.rail.station.client;

import com.wf.combinedassault.rail.station.Loading;
import com.wf.gemrender.asset.ModelCache;
import com.wf.gemrender.gltf.GemRenderGltfModel;
import dev.engine_room.flywheel.api.model.Model;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.Arrays;

/** Clips {@code run_loop} (bucket lift) and {@code chute}. */
public class LoadingLook<T extends BlockEntity & Loading.Machine> extends StationLook<T> {

    /** Of the drawn lift, tools/internal/model_station.py: bucket spacing, its time, lowest bucket. */
    private static final int BUCKETS = 15;
    private static final float PITCH = 0.6F, PITCH_TIME = 0.5F, LOWEST = 1.2F;
    /** Bucket loads that differ; whole number of them in the loop. */
    private static final int LOADS = 4;
    /** Items on a bucket: two on its closed top, one over them. */
    private static final int HEAP = 3;

    /** By bucket from the bottom, {@value #HEAP} each; null: empty. */
    private final Model[] carried = new Model[BUCKETS * HEAP];
    private boolean loaded;
    private boolean refill;
    private int step;
    private float ran;

    public LoadingLook(ModelCache.Handle<GemRenderGltfModel> handle) {
        super(handle, "run_loop", "chute");
    }

    @Override
    protected ItemFall fall(T machine) {
        return (ItemFall) machine.loading().fx;
    }

    @Override
    protected void pose(T machine, float partial, float passed, float[] times) {
        float chute = machine.loading().chute(partial);
        if (passed < 0 && machine.loading().pouring()) {
            refill = true;
        }
        if (passed > 0 && (chute > 0 || loaded)) {
            ran = (ran + passed) % clips[0].duration();
        }
        times[0] = ran;
        times[1] = chute * clips[1].duration();
    }

    @Override
    protected void items(T machine, Stage stage, float partial, int light) {
        boolean feeding = machine.loading().chute(partial) > 0;
        int now = (int) (ran / PITCH_TIME);
        for (; step != now; step = (step + 1) % LOADS) {
            System.arraycopy(carried, 0, carried, HEAP, carried.length - HEAP);
            for (int place = 0; place < HEAP; place++) {
                carried[place] = feeding && !empty() ? kind(load(0, step + 1, place)) : null;
            }
        }
        if (refill && !empty()) {
            refill = false;
            Arrays.setAll(carried, i -> kind(load(i / HEAP, step, i % HEAP)));
        }
        loaded = false;
        for (int i = 0; i < carried.length; i++) {
            int bucket = i / HEAP, place = i % HEAP, load = load(bucket, step, place);
            if (carried[i] != null) {
                loaded = true;
                stage.mesh(carried[i], at(machine, stage, 0)
                        .translate(3.04F, LOWEST + (place == 2 ? 0.49F : 0.40F) + PITCH * (bucket + ran / PITCH_TIME - now), place == 2 ? 0 : 0.3F * place - 0.15F)
                        .rotateY(load * 2.4F).rotateX(1.1F + 0.3F * (load % 3)).scale(0.7F), light);
            }
        }
    }

    private static int load(int bucket, int step, int place) {
        return Math.floorMod(bucket - step, LOADS) * HEAP + place;
    }
}
