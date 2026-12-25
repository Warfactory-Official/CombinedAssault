package com.wf.combinedassault.rail.station.client;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.rail.station.Hosing;
import com.wf.gemrender.asset.ModelCache;
import com.wf.gemrender.gltf.GemRenderGltfModel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;

/** Clips {@code run_loop} (pump) and {@code reel} (hose drum), the hose with its nozzle, the fluid in the sight glass. */
public class HosingLook<T extends BlockEntity & Hosing.Machine> extends StationLook<T> {

    private static final ResourceLocation HOSE = CombinedAssault.modLocation("textures/entity/fuel_hose.png");
    private static final int RINGS = 20, SIDES = 6;
    private static final float RADIUS = 0.075F;
    /** Rope: droop in the cradle and on the car; how far a full pump swings it. */
    private static final float SLACK = 0.55F, THROB = 0.02F;
    /** Of the nozzle, mouth to hose. */
    private static final double NOZZLE = 0.4;
    /** Of the drawn sight glass. */
    private static final float GLASS_X = 6.487F, GLASS_Y = 1.6F, GLASS_HIGH = 2.8F, GLASS_Z = -1;

    private final ModelCache.Handle<GemRenderGltfModel> nozzle;
    private float level = -1;
    private float passed;
    private float ran;

    public HosingLook(ModelCache.Handle<GemRenderGltfModel> handle, ModelCache.Handle<GemRenderGltfModel> nozzle) {
        super(handle, "run_loop", "reel");
        this.nozzle = nozzle;
    }

    @Override
    protected void pose(T machine, float partial, float passed, float[] times) {
        Hosing hosing = machine.hosing();
        this.passed = Math.max(0, passed);
        if (hosing.pumping()) {
            ran = (ran + this.passed) % clips[0].duration();
        }
        times[0] = ran;
        times[1] = hosing.reach(partial) * clips[1].duration();
    }

    @Override
    protected void items(T machine, Stage stage, float partial, int light) {
        hose(machine, stage, partial, light);
        glass(machine, stage, light);
    }

    private void hose(T machine, Stage stage, float partial, int light) {
        GemRenderGltfModel model = nozzle.get();
        if (model == null) {
            return;
        }
        Hosing hosing = machine.hosing();
        Vec3 rest = local(machine, Hosing.REST), mouth = rest;
        float reach = hosing.reach(partial);
        if (reach > 0) {
            Vec3 car = hosing.coupling(machine.getLevel(), machine.middle(), machine.lift(), partial);
            if (car != null) {
                float eased = reach * reach * (3 - 2 * reach);
                mouth = rest.lerp(car, eased).add(0, 0.25 * Mth.sin(eased * Mth.PI), 0);
            }
        }
        stage.model(model, STILL, NO_TIMES, at(machine, stage, mouth), light);
        stage.rope(HOSE, RINGS, SIDES, local(machine, Hosing.DRUM), mouth.relative(machine.lift(), NOZZLE), SLACK, hosing.pumping() ? THROB : 0, RADIUS, light);
    }

    private void glass(T machine, Stage stage, int light) {
        Hosing hosing = machine.hosing();
        if (level < 0) {
            level = hosing.filled();
        }
        level += (hosing.filled() - level) * Math.min(1, 3 * passed);
        if (!hosing.fluid().isEmpty() && level >= 0.01F) {
            stage.mesh(FluidMesh.of(hosing.fluid()), at(machine, stage, 0).translate(GLASS_X, GLASS_Y, GLASS_Z).scale(1, GLASS_HIGH * level, 1), light);
        }
    }

    private Vec3 local(T machine, Vec3 at) {
        return machine.middle().relative(machine.lift(), at.x).add(0, at.y, 0);
    }
}
