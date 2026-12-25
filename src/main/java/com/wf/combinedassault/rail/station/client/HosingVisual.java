package com.wf.combinedassault.rail.station.client;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.rail.station.Hosing;
import com.wf.gemrender.asset.ModelCache;
import com.wf.gemrender.gltf.GemRenderGltfModel;
import com.wf.gemrender.gltf.GltfAnimation;
import com.wf.gemrender.render.GemRenderInstance;
import com.wf.gemrender.render.GemRenderInstanceTypes;
import com.wf.gemrender.render.PoseCache;
import com.wf.gemrender.rope.GemRenderRopeTypes;
import com.wf.gemrender.rope.RopeInstance;
import com.wf.gemrender.rope.RopeModels;
import dev.engine_room.flywheel.api.model.Model;
import dev.engine_room.flywheel.api.visualization.VisualizationContext;
import dev.engine_room.flywheel.lib.instance.InstanceTypes;
import dev.engine_room.flywheel.lib.instance.TransformedInstance;
import net.minecraft.core.Vec3i;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** Clips {@code run_loop} (pump) and {@code reel} (hose drum), the hose with its nozzle, the fluid in the sight glass. */
public class HosingVisual<T extends BlockEntity & Hosing.Machine> extends StationVisual<T> {

    private static final ResourceLocation HOSE = CombinedAssault.modLocation("textures/entity/fuel_hose.png");
    private static final GltfAnimation[] STILL = {};
    private static final float[] NO_TIMES = {};
    private static final int RINGS = 20, SIDES = 6;
    private static final float RADIUS = 0.075F, TILING = 0.5F;
    /** Rope: droop in the cradle and on the car; how far a full pump swings it. */
    private static final float SLACK = 0.55F, THROB = 0.02F;
    /** Of the nozzle, mouth to hose. */
    private static final double NOZZLE = 0.4;
    /** Of the drawn sight glass. */
    private static final float GLASS_X = 6.487F, GLASS_Y = 1.6F, GLASS_HIGH = 2.8F, GLASS_Z = -1;

    private final ModelCache.Handle<GemRenderGltfModel> nozzleModel;
    @Nullable
    private GemRenderInstance nozzle;
    @Nullable
    private RopeInstance rope;
    @Nullable
    private TransformedInstance glass;
    @Nullable
    private Model glassModel;
    private float level;
    private float passed;
    private float ran;

    public HosingVisual(VisualizationContext context, T machine, float partial, ModelCache.Handle<GemRenderGltfModel> handle, ModelCache.Handle<GemRenderGltfModel> nozzle) {
        super(context, machine, partial, handle, "run_loop", "reel");
        nozzleModel = nozzle;
        level = machine.hosing().filled();
    }

    @Override
    protected ItemFall fall() {
        return null;
    }

    @Override
    protected void pose(float partial, float passed, float[] times) {
        Hosing hosing = blockEntity.hosing();
        this.passed = Math.max(0, passed);
        if (hosing.pumping()) {
            ran = (ran + this.passed) % clips[0].duration();
        }
        times[0] = ran;
        times[1] = hosing.reach(partial) * clips[1].duration();
    }

    @Override
    protected void items(float partial) {
        hose(partial);
        glass();
    }

    private void hose(float partial) {
        GemRenderGltfModel model = nozzleModel.get();
        if (model == null) {
            return;
        }
        if (nozzle == null) {
            nozzle = instancerProvider().instancer(GemRenderInstanceTypes.SKINNED, model.model()).createInstance();
            nozzle.colorArgb(0xFFFFFFFF);
            rope = instancerProvider().instancer(GemRenderRopeTypes.ROPE, RopeModels.cutout(HOSE, RINGS, SIDES)).createInstance();
            rope.colorArgb(0xFFFFFFFF);
        }
        PoseCache.Pose posed = PoseCache.getInstance().pose(model.layout(), model.bounds(), model.morphs(), STILL, NO_TIMES, 0);
        nozzle.boneBase = posed.boneBase();
        nozzle.morphBase = posed.morphBase();
        nozzle.boneSphere.set(posed.sphere());
        Hosing hosing = blockEntity.hosing();
        Vec3 rest = local(Hosing.REST), mouth = rest;
        float reach = hosing.reach(partial);
        if (reach > 0) {
            Vec3 car = hosing.coupling(blockEntity.getLevel(), blockEntity.middle(), blockEntity.lift(), partial);
            if (car != null) {
                float eased = reach * reach * (3 - 2 * reach);
                mouth = rest.lerp(car, eased).add(0, 0.25 * Mth.sin(eased * Mth.PI), 0);
            }
        }
        Vec3i origin = renderOrigin();
        Vec3 from = local(Hosing.DRUM), to = mouth.relative(blockEntity.lift(), NOZZLE);
        nozzle.pose.translation((float) (mouth.x - origin.getX()), (float) (mouth.y - origin.getY()), (float) (mouth.z - origin.getZ())).rotateY(turn());
        nozzle.light(light());
        nozzle.setChanged();
        rope.between((float) (from.x - origin.getX()), (float) (from.y - origin.getY()), (float) (from.z - origin.getZ()),
                        (float) (to.x - origin.getX()), (float) (to.y - origin.getY()), (float) (to.z - origin.getZ()))
                .sag(SLACK)
                .sway(hosing.pumping() ? THROB : 0, 9, 0, 3)
                .radius(RADIUS)
                .tiling((float) (from.distanceTo(to) / TILING))
                .litUniformly(light())
                .refresh();
        rope.setChanged();
    }

    private void glass() {
        Hosing hosing = blockEntity.hosing();
        level += (hosing.filled() - level) * Math.min(1, 3 * passed);
        if (hosing.fluid().isEmpty() || level < 0.01F) {
            dropGlass();
            return;
        }
        Model model = FluidMesh.of(hosing.fluid());
        if (glass == null) {
            glass = instancerProvider().instancer(InstanceTypes.TRANSFORMED, model).createInstance();
        } else if (model != glassModel) {
            instancerProvider().instancer(InstanceTypes.TRANSFORMED, model).stealInstance(glass);
        }
        glassModel = model;
        place(glass);
        glass.translate(GLASS_X, GLASS_Y, GLASS_Z).scale(1, GLASS_HIGH * level, 1);
        glass.setChanged();
    }

    private Vec3 local(Vec3 at) {
        return blockEntity.middle().relative(blockEntity.lift(), at.x).add(0, at.y, 0);
    }

    private void dropGlass() {
        if (glass != null) {
            glass.delete();
            glass = null;
        }
    }

    @Override
    protected void dropItems() {
        dropGlass();
        if (nozzle != null) {
            nozzle.delete();
            rope.delete();
            nozzle = null;
            rope = null;
        }
    }
}
