package com.wf.combinedassault.rail.station.client;

import com.wf.combinedassault.rail.station.StationMachine;
import com.wf.combinedassault.render.gem.DirectRopes;
import com.wf.gemrender.gltf.GemRenderGltfModel;
import com.wf.gemrender.gltf.GltfAnimation;
import com.wf.gemrender.particle.GemRenderParticleTypes;
import com.wf.gemrender.particle.ParticlePool;
import com.wf.gemrender.render.GemRenderInstance;
import com.wf.gemrender.render.GemRenderInstanceTypes;
import com.wf.gemrender.render.PoseCache;
import com.wf.gemrender.render.PoseLod;
import com.wf.gemrender.rope.GemRenderRopeTypes;
import com.wf.gemrender.rope.RopeInstance;
import com.wf.gemrender.rope.RopeModels;
import dev.engine_room.flywheel.api.instance.Instance;
import dev.engine_room.flywheel.api.model.Model;
import dev.engine_room.flywheel.api.visualization.VisualizationContext;
import dev.engine_room.flywheel.lib.instance.InstanceTypes;
import dev.engine_room.flywheel.lib.instance.TransformedInstance;
import dev.engine_room.flywheel.lib.visual.AbstractBlockEntityVisual;
import dev.engine_room.flywheel.lib.visual.SimpleDynamicVisual;
import net.minecraft.core.Vec3i;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** {@link StationLook} drawn by Flywheel. */
public final class StationVisual<T extends BlockEntity & StationMachine> extends AbstractBlockEntityVisual<T> implements SimpleDynamicVisual {

    private static final float TILING = 0.5F;

    private final StationLook<T> look;
    private final Instances instances = new Instances();

    public StationVisual(VisualizationContext context, T machine, float partial, StationLook<T> look) {
        super(context, machine, partial);
        this.look = look;
    }

    @Override
    public void beginFrame(Context context) {
        instances.lod = PoseLod.getInstance().levelAt(pos.distToCenterSqr(context.camera().getPosition()));
        look.draw(blockEntity, instances, context.partialTick());
        instances.end();
    }

    @Override
    public void updateLight(float partial) {
    }

    @Override
    public void collectCrumblingInstances(Consumer<Instance> consumer) {
        instances.shelves.values().forEach(shelf -> shelf.instances.stream().filter(GemRenderInstance.class::isInstance).forEach(consumer));
    }

    @Override
    protected void _delete() {
        look.clear(blockEntity);
        instances.end();
    }

    private static final class Shelf {

        final List<Instance> instances = new ArrayList<>();
        int used;
    }

    private record Rope(ResourceLocation texture, int rings, int sides) {
    }

    /** Instances by model, handed out again every frame in the order they are drawn. */
    private final class Instances implements Stage {

        private final Map<Object, Shelf> shelves = new HashMap<>();
        private final Map<ItemFall.Stream, ParticlePool> pools = new HashMap<>();
        private List<ItemFall.Stream> streams = List.of();
        private List<ItemFall.Stream> falling = List.of();
        private int lod;

        @SuppressWarnings("unchecked")
        private <I extends Instance> I next(Object key, Supplier<I> made) {
            Shelf shelf = shelves.computeIfAbsent(key, k -> new Shelf());
            if (shelf.used == shelf.instances.size()) {
                shelf.instances.add(made.get());
            }
            return (I) shelf.instances.get(shelf.used++);
        }

        private void end() {
            for (Iterator<Shelf> all = shelves.values().iterator(); all.hasNext(); ) {
                Shelf shelf = all.next();
                List<Instance> spare = shelf.instances.subList(shelf.used, shelf.instances.size());
                spare.forEach(Instance::delete);
                spare.clear();
                if (shelf.used == 0) {
                    all.remove();
                }
                shelf.used = 0;
            }
            if (falling != streams) {
                streams = falling;
                pools.entrySet().removeIf(pool -> {
                    boolean gone = !streams.contains(pool.getKey());
                    if (gone) {
                        pool.getValue().delete();
                    }
                    return gone;
                });
                streams.forEach(stream -> pools.computeIfAbsent(stream,
                        made -> new ParticlePool(visualizationContext, made.emitter(), GemRenderParticleTypes.BODY, made.model())));
            }
            falling = List.of();
        }

        @Override
        public Vec3i origin() {
            return renderOrigin();
        }

        @Override
        public void model(GemRenderGltfModel model, GltfAnimation[] clips, float[] times, Matrix4f at, int light) {
            GemRenderInstance instance = next(model, () -> {
                GemRenderInstance made = instancerProvider().instancer(GemRenderInstanceTypes.SKINNED, model.model()).createInstance();
                made.colorArgb(0xFFFFFFFF);
                return made;
            });
            PoseCache.Pose posed = PoseCache.getInstance().pose(model.layout(), model.bounds(), model.morphs(), clips, times, lod);
            if (instance.boneBase != posed.boneBase() || instance.morphBase != posed.morphBase() || !instance.boneSphere.equals(posed.sphere())
                    || instance.light != light || !instance.pose.equals(at)) {
                instance.boneBase = posed.boneBase();
                instance.morphBase = posed.morphBase();
                instance.boneSphere.set(posed.sphere());
                instance.light(light);
                instance.pose.set(at);
                instance.setChanged();
            }
        }

        @Override
        public void mesh(Model model, Matrix4f at, int light) {
            TransformedInstance instance = next(model, () -> instancerProvider().instancer(InstanceTypes.TRANSFORMED, model).createInstance());
            instance.pose.set(at);
            instance.light(light);
            instance.setChanged();
        }

        @Override
        public void rope(ResourceLocation texture, int rings, int sides, Vec3 from, Vec3 to, float sag, float throb, float radius, int light) {
            RopeInstance rope = next(new Rope(texture, rings, sides), () -> {
                RopeInstance made = instancerProvider().instancer(GemRenderRopeTypes.ROPE, RopeModels.cutout(texture, rings, sides)).createInstance();
                made.colorArgb(0xFFFFFFFF);
                return made;
            });
            Vec3i origin = renderOrigin();
            rope.between((float) (from.x - origin.getX()), (float) (from.y - origin.getY()), (float) (from.z - origin.getZ()),
                            (float) (to.x - origin.getX()), (float) (to.y - origin.getY()), (float) (to.z - origin.getZ()))
                    .sag(sag)
                    .sway(throb, DirectRopes.THROB_RATE, 0, DirectRopes.THROB_WAVES)
                    .radius(radius)
                    .tiling((float) (from.distanceTo(to) / TILING))
                    .litUniformly(light)
                    .refresh();
            rope.setChanged();
        }

        @Override
        public void falling(ItemFall fall) {
            falling = fall.streams();
        }
    }
}
