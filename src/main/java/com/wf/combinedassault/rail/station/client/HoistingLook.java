package com.wf.combinedassault.rail.station.client;

import com.wf.combinedassault.rail.station.Hoisting;
import com.wf.gemrender.asset.ModelCache;
import com.wf.gemrender.gltf.GemRenderGltfModel;
import com.wf.gemrender.gltf.GltfAnimation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.entity.BlockEntity;

/** The hall, and one hoist drawn twice: clips {@code run_loop} (beacon), {@code roll}, {@code trolley}, {@code lower} and {@code shoes}. */
public class HoistingLook<T extends BlockEntity & Hoisting.Machine> extends StationLook<T> {

    private static final String[] CLIPS = {"run_loop", "roll", "trolley", "lower", "shoes"};

    private final ModelCache.Handle<GemRenderGltfModel> hoist;
    private final GltfAnimation[] moves = new GltfAnimation[CLIPS.length];
    private final float[] at = new float[CLIPS.length];
    private GemRenderGltfModel drawn;
    private float ran;

    public HoistingLook(ModelCache.Handle<GemRenderGltfModel> hall, ModelCache.Handle<GemRenderGltfModel> hoist) {
        super(hall);
        this.hoist = hoist;
    }

    @Override
    protected void pose(T machine, float partial, float passed, float[] times) {
        if (machine.hoisting().busy()) {
            ran += Math.max(0, passed);
        }
    }

    @Override
    protected void items(T machine, Stage stage, float partial, int light) {
        GemRenderGltfModel model = hoist.get();
        if (model == null) {
            return;
        }
        if (drawn != model) {
            drawn = model;
            for (int i = 0; i < CLIPS.length; i++) {
                moves[i] = model.animations().get(CLIPS[i]);
            }
        }
        Hoisting hoisting = machine.hoisting();
        at[0] = ran % moves[0].duration();
        at[2] = hoisting.share(Hoisting.TROLLEY, partial) * moves[2].duration();
        at[3] = hoisting.share(Hoisting.HOIST, partial) * moves[3].duration();
        at[4] = hoisting.share(Hoisting.SHOES, partial) * moves[4].duration();
        for (int k = 0; k < 2; k++) {
            double along = hoisting.bridge(k, partial);
            at[1] = (float) Mth.positiveModulo(along / (Hoisting.FAR - Hoisting.NEAR), 1) * moves[1].duration();
            stage.model(model, moves, at, at(machine, stage, along), light);
        }
    }
}
