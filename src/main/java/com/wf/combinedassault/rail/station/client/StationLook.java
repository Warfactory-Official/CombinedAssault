package com.wf.combinedassault.rail.station.client;

import com.wf.combinedassault.rail.station.StationMachine;
import com.wf.gemrender.asset.ModelCache;
import com.wf.gemrender.gltf.GemRenderGltfModel;
import com.wf.gemrender.gltf.GltfAnimation;
import dev.engine_room.flywheel.api.model.Model;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

import java.util.List;

/**
 * What one machine over the track looks like, its model posed by clips and the items in it.
 * Never keeps the machine: {@link StationRenderer} holds looks by weak machine.
 */
public abstract class StationLook<T extends BlockEntity & StationMachine> {

    protected static final GltfAnimation[] STILL = {};
    protected static final float[] NO_TIMES = {};

    private final ModelCache.Handle<GemRenderGltfModel> handle;
    private final String[] names;
    protected final GltfAnimation[] clips;
    private final float[] times;
    private List<ItemFall.Stream> streams = List.of();
    private GemRenderGltfModel model;
    private float last = -1;

    protected StationLook(ModelCache.Handle<GemRenderGltfModel> handle, String... clips) {
        this.handle = handle;
        names = clips;
        this.clips = new GltfAnimation[clips.length];
        times = new float[clips.length];
    }

    /** Clip times, s. {@code passed}: s since the last frame, -1 on the first. */
    protected abstract void pose(T machine, float partial, float passed, float[] times);

    /** All but the model. */
    protected abstract void items(T machine, Stage stage, float partial, int light);

    @Nullable
    protected ItemFall fall(T machine) {
        return null;
    }

    /** The model came or went. */
    protected void shown(T machine, boolean shown) {
    }

    /** Of the model, off the middle along the track. */
    protected double along(T machine, float partial) {
        return 0;
    }

    final void draw(T machine, Stage stage, float partial) {
        GemRenderGltfModel now = machine.assembled() ? handle.get() : null;
        if (now == null) {
            clear(machine);
            return;
        }
        if (model != now) {
            model = now;
            for (int i = 0; i < names.length; i++) {
                clips[i] = model.animations().get(names[i]);
            }
            shown(machine, true);
        }
        float clock = machine.getLevel().getGameTime() + partial;
        pose(machine, partial, last < 0 ? -1 : Math.max(0, clock - last) / 20, times);
        last = clock;
        int light = light(machine, 0);
        stage.model(model, clips, times, at(machine, stage, along(machine, partial)), light);
        ItemFall fall = fall(machine);
        streams = fall == null ? List.of() : fall.poured();
        if (fall != null) {
            stage.falling(fall);
        }
        items(machine, stage, partial, light);
    }

    final void clear(T machine) {
        if (model != null) {
            model = null;
            last = -1;
            streams = List.of();
            shown(machine, false);
        }
    }

    /** At the core it is dark: a controller block is solid. */
    private int light(T machine, double along) {
        return LevelRenderer.getLightColor(machine.getLevel(), BlockPos.containing(machine.middle().relative(machine.lift().getClockWise(), along).add(0, 3, 0)));
    }

    /** The machine's own axes, {@code along} the track. */
    protected final Matrix4f at(T machine, Stage stage, double along) {
        return at(machine, stage, machine.middle().relative(machine.lift().getClockWise(), along));
    }

    protected final Matrix4f at(T machine, Stage stage, Vec3 at) {
        Vec3i origin = stage.origin();
        return new Matrix4f().translation((float) (at.x - origin.getX()), (float) (at.y - origin.getY()), (float) (at.z - origin.getZ()))
                .rotateY((float) Math.toRadians(-90 - machine.lift().toYRot()));
    }

    /** Unmoving model beside the machine's own. */
    protected final void still(T machine, Stage stage, ModelCache.Handle<GemRenderGltfModel> handle, double along) {
        GemRenderGltfModel model = handle.get();
        if (model != null) {
            stage.model(model, STILL, NO_TIMES, at(machine, stage, along), light(machine, along));
        }
    }

    protected final boolean empty() {
        return streams.isEmpty();
    }

    /** Item of kind {@code k}. */
    protected final void item(Stage stage, int k, Matrix4f at, int light) {
        stage.mesh(kind(k), at, light);
    }

    protected final Model kind(int k) {
        return streams.get(k % streams.size()).model();
    }
}
