package com.wf.combinedassault.rail.station.client;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.rail.station.LoaderBlockEntity;
import com.wf.gemrender.asset.GemRenderModels;
import com.wf.gemrender.asset.ModelCache;
import com.wf.gemrender.gltf.GemRenderGltfModel;
import com.wf.gemrender.gltf.GltfAnimation;
import com.wf.gemrender.particle.GemRenderParticleTypes;
import com.wf.gemrender.particle.ParticleModels;
import com.wf.gemrender.particle.ParticlePool;
import com.wf.gemrender.particle.ParticleQuad;
import com.wf.gemrender.render.GemRenderInstance;
import com.wf.gemrender.render.GemRenderInstanceTypes;
import com.wf.gemrender.render.PoseCache;
import com.wf.gemrender.render.PoseLod;
import dev.engine_room.flywheel.api.instance.Instance;
import dev.engine_room.flywheel.api.visualization.VisualizationContext;
import dev.engine_room.flywheel.lib.visual.AbstractBlockEntityVisual;
import dev.engine_room.flywheel.lib.visual.SimpleDynamicVisual;
import net.minecraft.core.Vec3i;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** The whole loader from its core, and what falls out of it. */
final class LoaderVisual extends AbstractBlockEntityVisual<LoaderBlockEntity> implements SimpleDynamicVisual {

    static final ModelCache.Handle<GemRenderGltfModel> MODEL = GemRenderModels.handle(CombinedAssault.modLocation("models/station/rail_loader.glb"));

    private final GltfAnimation[] clips = new GltfAnimation[2];
    private final float[] times = new float[2];
    private final List<ParticlePool> pools = new ArrayList<>();
    private List<ItemFall.Stream> streams = List.of();
    private GemRenderGltfModel model;
    private GemRenderInstance instance;
    private float ran;
    private float last = -1;

    LoaderVisual(VisualizationContext context, LoaderBlockEntity loader, float partial) {
        super(context, loader, partial);
    }

    @Override
    public void beginFrame(Context context) {
        GemRenderGltfModel now = MODEL.get();
        if (now == null) {
            return;
        }
        if (model != now) {
            model = now;
            if (instance != null) {
                instance.delete();
            }
            clips[0] = model.animations().get("run_loop");
            clips[1] = model.animations().get("chute");
            instance = instancerProvider().instancer(GemRenderInstanceTypes.SKINNED, model.model()).createInstance();
            instance.colorArgb(0xFFFFFFFF);
            Vec3 at = blockEntity.middle();
            Vec3i origin = renderOrigin();
            instance.pose.translation((float) (at.x - origin.getX()), (float) (at.y - origin.getY()), (float) (at.z - origin.getZ()))
                    .rotateY((float) Math.toRadians(-90 - blockEntity.lift().toYRot()));
            relight(instance);
            instance.setChanged();
        }
        float clock = level.getGameTime() + context.partialTick();
        if (last >= 0 && blockEntity.pouring()) {
            ran = (ran + Math.max(0, clock - last) / 20) % clips[0].duration();
        }
        last = clock;
        times[0] = ran;
        times[1] = blockEntity.chute(context.partialTick()) * clips[1].duration();
        PoseCache.Pose posed = PoseCache.getInstance().pose(model.layout(), model.bounds(), model.morphs(), clips, times,
                PoseLod.getInstance().levelAt(pos.distToCenterSqr(context.camera().getPosition())));
        if (instance.boneBase != posed.boneBase() || instance.morphBase != posed.morphBase() || !instance.boneSphere.equals(posed.sphere())) {
            instance.boneBase = posed.boneBase();
            instance.morphBase = posed.morphBase();
            instance.boneSphere.set(posed.sphere());
            instance.setChanged();
        }
        List<ItemFall.Stream> falling = blockEntity.fx instanceof ItemFall fall ? fall.streams() : List.of();
        if (falling != streams) {
            pools.forEach(ParticlePool::delete);
            pools.clear();
            streams = falling;
            streams.forEach(stream -> pools.add(new ParticlePool(visualizationContext, stream.emitter(), GemRenderParticleTypes.BILLBOARD,
                    ParticleModels.sprite(ParticleQuad.ofUv(stream.sprite().getU0(), stream.sprite().getV0(), stream.sprite().getU1(), stream.sprite().getV1()),
                            stream.sprite().atlasLocation()))));
        }
    }

    @Override
    public void updateLight(float partial) {
        if (instance != null) {
            relight(instance);
        }
    }

    @Override
    public void collectCrumblingInstances(Consumer<Instance> consumer) {
        consumer.accept(instance);
    }

    @Override
    protected void _delete() {
        if (instance != null) {
            instance.delete();
        }
        pools.forEach(ParticlePool::delete);
    }
}
