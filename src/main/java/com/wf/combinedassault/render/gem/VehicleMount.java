package com.wf.combinedassault.render.gem;

import com.wf.combinedassault.dynamics.part.PartClipTracks;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.part.PartUnit;
import com.wf.combinedassault.vehicle.part.data.PartMount;
import com.wf.gemrender.asset.ModelCache;
import com.wf.gemrender.gltf.GemRenderGltfModel;
import com.wf.gemrender.gltf.GltfPose;
import com.wf.gemrender.gltf.NodeTable;
import com.wf.gemrender.render.GemRenderInstance;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector4f;

import java.util.ArrayList;
import java.util.List;

/** One of a part's {@link PartMount}s: drawn at its bone's posed frame; rest palette, or its clips posed. */
@OnlyIn(Dist.CLIENT)
public final class VehicleMount {
    final PartUnit<?> part;
    final PartMount mount;
    final String bone;
    final ModelCache.Handle<GemRenderGltfModel> handle;
    GemRenderGltfModel bound;
    GemRenderInstance instance;
    Matrix4f[] rest;
    final Vector4f sphere = new Vector4f();
    PartClipTracks clipsTracks;
    @Nullable
    PartClips clips;
    @Nullable
    MountNodes nodes;
    int[] damageKeys;
    float[] damageUv;
    boolean damaged;
    int damageTick;
    float[] state = new float[0];
    Matrix4f[] palette;
    final GltfPose.Scratch scratch = new GltfPose.Scratch();

    /** Rest + clips at current progress. */
    Matrix4f[] posed(GemRenderGltfModel gltf, float partialTick) {
        NodeTable table = gltf.layout().nodeTable();
        if (state.length != table.scratchFloats()) {
            state = table.newScratch();
        }
        table.resetToRest(state);
        if (clips != null) {
            clips.advance(partialTick);
            clips.apply(state);
        }
        if (nodes != null) {
            nodes.apply(table, state, part);
        }
        int joints = gltf.jointCount();
        if (palette == null || palette.length != joints) {
            palette = new Matrix4f[joints];
            for (int i = 0; i < joints; i++) {
                palette[i] = new Matrix4f();
            }
        }
        GltfPose.evaluate(gltf.layout(), state, palette, gltf.morphs(), null, scratch);
        return palette;
    }

    private VehicleMount(PartUnit<?> part, PartMount mount) {
        this.part = part;
        this.mount = mount;
        this.bone = mount.node();
        this.handle = GemRenderModelLoader.mount(mount.model());
    }

    static List<VehicleMount> read(AbstractVehicle vehicle) {
        List<VehicleMount> mounts = new ArrayList<>();
        for (PartUnit<?> part : vehicle.getPartUnits()) {
            for (PartMount mount : part.getData().getMounts()) {
                mounts.add(new VehicleMount(part, mount));
            }
        }
        return mounts;
    }

    void bind(GemRenderGltfModel gltf) {
        bound = gltf;
        rest = RestPalettes.of(gltf);
        gltf.bounds().evaluate(rest, sphere);
        clipsTracks = null;
        nodes = MountNodes.of(gltf.layout().nodeTable());
    }

    void track(@Nullable PartClipTracks tracks) {
        if (clipsTracks != tracks) {
            clipsTracks = tracks;
            clips = tracks == null ? null : PartClips.bind(bound, tracks, part.getId());
        }
    }

    boolean still() {
        return clips == null && nodes == null;
    }
}
