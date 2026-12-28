package com.wf.combinedassault.render.gem;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.render.model.BoneIndexProvider;
import com.wf.combinedassault.render.model.VehicleModel;
import com.wf.combinedassault.render.model.VehicleModelInstance;
import com.wf.gemrender.asset.ModelCache;
import com.wf.gemrender.gltf.GemRenderGltfModel;
import com.wf.gemrender.gltf.NodeTable;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A display model held by GemRender.
 *
 * <p>Bone index allocated on first name lookup, before import: scripts/controllers compile pre-import,
 * numbering can't be the importer's. Unknown name still indexed (compiler can't be told "no"); never moves.
 * Index -> palette slot map built once asset arrives.
 */
@OnlyIn(Dist.CLIENT)
final class GemRenderVehicleModel implements VehicleModel {

    private final ResourceLocation modelPath;
    private final ModelCache.Handle<GemRenderGltfModel> handle;

    private final Map<String, Integer> indices = new ConcurrentHashMap<>();
    private final List<String> names = new ArrayList<>();

    /** Bone index to palette slot, -1 for a name the model does not have. Rebuilt on reload. */
    private volatile int[] slots = new int[0];
    private volatile GemRenderGltfModel mapped;

    GemRenderVehicleModel(ResourceLocation modelPath, ModelCache.Handle<GemRenderGltfModel> handle) {
        this.modelPath = modelPath;
        this.handle = handle;
    }

    @Override
    public ResourceLocation modelPath() {
        return modelPath;
    }

    @Override
    public BoneIndexProvider boneIndexProvider() {
        return this::index;
    }

    @Override
    public VehicleModelInstance createInstance() {
        return new GemRenderModelInstance(this);
    }

    /** Null until GemRender has imported the asset, and again after every failed import. */
    @Nullable
    GemRenderGltfModel gltf() {
        return handle.get();
    }

    /** Index for this bone name; allocated on first use. */
    int index(String boneName) {
        Integer existing = indices.get(boneName);
        if (existing != null) {
            return existing;
        }
        synchronized (names) {
            return indices.computeIfAbsent(boneName, name -> {
                names.add(name);
                return names.size() - 1;
            });
        }
    }

    int boneCount() {
        synchronized (names) {
            return names.size();
        }
    }

    /** Palette slot for a bone index; -1 if absent or not posable. Recomputed on reload or new name. */
    int slot(int boneIndex) {
        int[] current = slots;
        if (boneIndex < 0) {
            return -1;
        }
        if (boneIndex >= current.length || mapped != handle.get()) {
            current = remap();
        }
        return boneIndex < current.length ? current[boneIndex] : -1;
    }

    private volatile Vector3f[] storeSizes = new Vector3f[0];

    @Override
    public Vector3f storeSize(int bone) {
        int slot = slot(bone);
        Vector3f[] sizes = storeSizes;
        return slot < 0 || slot >= sizes.length || sizes[slot] == null ? new Vector3f() : sizes[slot];
    }

    private synchronized int[] remap() {
        GemRenderGltfModel model = handle.get();
        List<String> snapshot;
        synchronized (names) {
            snapshot = List.copyOf(names);
        }
        int[] built = new int[snapshot.size()];
        if (model == null) {
            Arrays.fill(built, -1);
            slots = built;
            mapped = null;
            return built;
        }
        NodeTable table = model.layout().nodeTable();
        // The stock meshes remain in the skin bounds even while their display is hidden.
        if (mapped != model) {
            var bounds = model.bounds();
            int maxSlot = -1;
            for (int i = 0; i < bounds.size(); i++) maxSlot = Math.max(maxSlot, bounds.slot(i));
            Vector3f[] sizes = new Vector3f[maxSlot + 1];
            float[] box = new float[6];
            for (int i = 0; i < bounds.size(); i++) {
                bounds.box(i, box);
                sizes[bounds.slot(i)] = new Vector3f(box[3] - box[0], box[4] - box[1], box[5] - box[2]);
            }
            storeSizes = sizes;
        }
        int missing = 0;
        for (int i = 0; i < snapshot.size(); i++) {
            int slot = table.slotOfName(snapshot.get(i));
            if (slot >= 0 && !table.isPosable(slot)) {
                CombinedAssault.LOGGER.warn("{} bone '{}' is declared as a matrix, which glTF forbids animating; "
                        + "it will not move", modelPath, snapshot.get(i));
                slot = -1;
            }
            if (slot < 0) {
                missing++;
            }
            built[i] = slot;
        }
        if (missing > 0) {
            CombinedAssault.LOGGER.warn("{}: {} of {} animated bone names are not in the model", modelPath,
                    missing, snapshot.size());
        }
        slots = built;
        mapped = model;
        return built;
    }
}
