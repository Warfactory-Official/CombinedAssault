package com.wf.combinedassault.rail.station.client;

import com.wf.combinedassault.rail.station.Charging;
import com.wf.gemrender.asset.ModelCache;
import com.wf.gemrender.gltf.GemRenderGltfModel;
import net.minecraft.world.level.block.entity.BlockEntity;

/** Clips {@code run_loop} (fans, beacon), {@code reach} (contact arm, by height) and {@code level} (gauge). */
public class ChargingLook<T extends BlockEntity & Charging.Machine> extends StationLook<T> {

    private float ran;
    private float level = -1;

    public ChargingLook(ModelCache.Handle<GemRenderGltfModel> handle) {
        super(handle, "run_loop", "reach", "level");
    }

    @Override
    protected void pose(T machine, float partial, float passed, float[] times) {
        Charging charging = machine.charging();
        float since = Math.max(0, passed);
        if (charging.flowing()) {
            ran = (ran + since) % clips[0].duration();
        }
        level = level < 0 ? charging.filled() : level + (charging.filled() - level) * Math.min(1, 3 * since);
        times[0] = ran;
        times[1] = charging.lowered(partial) / Charging.DOWN * clips[1].duration();
        times[2] = level * clips[2].duration();
    }

    @Override
    protected void items(T machine, Stage stage, float partial, int light) {
    }
}
