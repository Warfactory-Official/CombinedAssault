package com.wf.combinedassault.rail.station.client;

import com.wf.combinedassault.rail.station.StationMachine;
import com.wf.gemrender.asset.ModelCache;
import com.wf.gemrender.gltf.GemRenderGltfModel;
import com.wf.gemrender.gltf.GltfAnimation;
import com.wf.gemrender.particle.GemRenderParticleTypes;
import com.wf.gemrender.particle.ParticlePool;
import com.wf.gemrender.render.GemRenderInstance;
import com.wf.gemrender.render.GemRenderInstanceTypes;
import com.wf.gemrender.render.PoseCache;
import com.wf.gemrender.render.PoseLod;
import dev.engine_room.flywheel.api.instance.Instance;
import dev.engine_room.flywheel.api.visualization.VisualizationContext;
import dev.engine_room.flywheel.lib.instance.InstanceTypes;
import dev.engine_room.flywheel.lib.instance.TransformedInstance;
import dev.engine_room.flywheel.lib.visual.AbstractBlockEntityVisual;
import dev.engine_room.flywheel.lib.visual.SimpleDynamicVisual;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** A machine over the track drawn from its core, posed by clips, and the items in it. */
public abstract class StationVisual<T extends BlockEntity & StationMachine> extends AbstractBlockEntityVisual<T> implements SimpleDynamicVisual {

    protected static final GltfAnimation[] STILL = {};
    protected static final float[] NO_TIMES = {};

    private final ModelCache.Handle<GemRenderGltfModel> handle;
    private final String[] names;
    protected final GltfAnimation[] clips;
    private final float[] times;
    private final List<ParticlePool> pools = new ArrayList<>();
    private List<ItemFall.Stream> streams = List.of();
    private GemRenderGltfModel model;
    private GemRenderInstance instance;
    private int light;
    private float last = -1;
    private double along;

    protected StationVisual(VisualizationContext context, T machine, float partial, ModelCache.Handle<GemRenderGltfModel> handle, String... clips) {
        super(context, machine, partial);
        this.handle = handle;
        names = clips;
        this.clips = new GltfAnimation[clips.length];
        times = new float[clips.length];
    }

    /** Clip times, s. {@code passed}: s since the last frame, -1 on the first. */
    protected abstract void pose(float partial, float passed, float[] times);

    /** The items lying in the machine. */
    protected abstract void items(float partial);

    protected abstract void dropItems();

    @Nullable
    protected abstract ItemFall fall();

    /** The model came or went. */
    protected void shown(boolean shown) {
    }

    protected final List<ItemFall.Stream> streams() {
        return streams;
    }

    @Override
    public void beginFrame(Context context) {
        GemRenderGltfModel now = blockEntity.assembled() ? handle.get() : null;
        if (now == null) {
            clear();
            return;
        }
        if (model != now) {
            model = now;
            if (instance != null) {
                instance.delete();
            }
            for (int i = 0; i < names.length; i++) {
                clips[i] = model.animations().get(names[i]);
            }
            instance = instancerProvider().instancer(GemRenderInstanceTypes.SKINNED, model.model()).createInstance();
            instance.colorArgb(0xFFFFFFFF);
            along = Double.NaN;
            light = -1;
            shown(true);
        }
        // at the core it is dark: a controller block is solid
        int bright = LevelRenderer.getLightColor(level, BlockPos.containing(blockEntity.middle().add(0, 3, 0)));
        if (bright != light) {
            light = bright;
            instance.light(bright);
            instance.setChanged();
        }
        float partial = context.partialTick(), clock = level.getGameTime() + partial;
        double to = along(partial);
        if (to != along) {
            along = to;
            stand(instance, along);
        }
        pose(partial, last < 0 ? -1 : Math.max(0, clock - last) / 20, times);
        last = clock;
        PoseCache.Pose posed = PoseCache.getInstance().pose(model.layout(), model.bounds(), model.morphs(), clips, times,
                PoseLod.getInstance().levelAt(pos.distToCenterSqr(context.camera().getPosition())));
        if (instance.boneBase != posed.boneBase() || instance.morphBase != posed.morphBase() || !instance.boneSphere.equals(posed.sphere())) {
            instance.boneBase = posed.boneBase();
            instance.morphBase = posed.morphBase();
            instance.boneSphere.set(posed.sphere());
            instance.setChanged();
        }
        List<ItemFall.Stream> falling = fall() == null ? List.of() : fall().streams();
        if (falling != streams) {
            pools.forEach(ParticlePool::delete);
            pools.clear();
            dropItems();
            streams = falling;
            streams.forEach(stream -> pools.add(new ParticlePool(visualizationContext, stream.emitter(), GemRenderParticleTypes.BODY, stream.model())));
        }
        items(partial);
    }

    /** Of the model, off the middle along the track. */
    protected double along(float partial) {
        return 0;
    }

    private void stand(GemRenderInstance part, double along) {
        Vec3 at = blockEntity.middle().relative(blockEntity.lift().getClockWise(), along);
        Vec3i origin = renderOrigin();
        part.pose.translation((float) (at.x - origin.getX()), (float) (at.y - origin.getY()), (float) (at.z - origin.getZ())).rotateY(turn());
        part.setChanged();
    }

    /** Unmoving model beside the machine's own, {@code along} the track; every frame. Null: not loaded yet. */
    @Nullable
    protected final GemRenderInstance still(@Nullable GemRenderInstance old, ModelCache.Handle<GemRenderGltfModel> handle, double along) {
        GemRenderGltfModel model = handle.get();
        if (model == null) {
            return old;
        }
        if (old == null) {
            old = instancerProvider().instancer(GemRenderInstanceTypes.SKINNED, model.model()).createInstance();
            old.colorArgb(0xFFFFFFFF);
            stand(old, along);
        }
        old.light(LevelRenderer.getLightColor(level, BlockPos.containing(blockEntity.middle().relative(blockEntity.lift().getClockWise(), along).add(0, 3, 0))));
        PoseCache.Pose posed = PoseCache.getInstance().pose(model.layout(), model.bounds(), model.morphs(), STILL, NO_TIMES, 0);
        old.boneBase = posed.boneBase();
        old.morphBase = posed.morphBase();
        old.boneSphere.set(posed.sphere());
        old.setChanged();
        return old;
    }

    protected final float turn() {
        return (float) Math.toRadians(-90 - blockEntity.lift().toYRot());
    }

    /** {@code old} as an item of kind {@code k}, in the machine's own axes. */
    protected final TransformedInstance item(@Nullable TransformedInstance old, int k) {
        var instancer = instancerProvider().instancer(InstanceTypes.TRANSFORMED, streams.get(k % streams.size()).model());
        if (old == null) {
            old = instancer.createInstance();
        } else {
            instancer.stealInstance(old);
        }
        place(old);
        return old;
    }

    /** Into the machine's own axes and light. */
    protected final void place(TransformedInstance part) {
        Vec3 at = blockEntity.middle();
        Vec3i origin = renderOrigin();
        part.setIdentityTransform()
                .translate((float) (at.x - origin.getX()), (float) (at.y - origin.getY()), (float) (at.z - origin.getZ()))
                .rotateY(turn());
        part.light(light);
    }

    protected final int light() {
        return light;
    }

    protected static void drop(TransformedInstance[] items) {
        for (int i = 0; i < items.length; i++) {
            drop(items, i);
        }
    }

    protected static void drop(TransformedInstance[] items, int i) {
        if (items[i] != null) {
            items[i].delete();
            items[i] = null;
        }
    }

    @Override
    public void updateLight(float partial) {
    }

    @Override
    public void collectCrumblingInstances(Consumer<Instance> consumer) {
        if (instance != null) {
            consumer.accept(instance);
        }
    }

    private void clear() {
        if (instance != null) {
            instance.delete();
            instance = null;
            shown(false);
        }
        model = null;
        dropItems();
        pools.forEach(ParticlePool::delete);
        pools.clear();
        streams = List.of();
    }

    @Override
    protected void _delete() {
        clear();
    }
}
