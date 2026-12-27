package com.wf.combinedassault.render.gem.ship;

import com.wf.gemrender.gltf.GemRenderGltfModel;
import com.wf.gemrender.gltf.GltfMesh;
import com.wf.gemrender.gltf.MeshGeometry;
import com.wf.gemrender.gltf.NodeTable;
import com.wf.gemrender.gltf.skin.BoneAttributeCodec;
import dev.engine_room.flywheel.api.material.Material;
import dev.engine_room.flywheel.api.model.Mesh;
import dev.engine_room.flywheel.api.model.Model;
import it.unimi.dsi.fastutil.floats.FloatArrayList;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** A ship's model cut to its {@link ShipPlan}, baked. Any thread but for {@link SlotMesh}'s own rules. */
@OnlyIn(Dist.CLIENT)
public final class ShipCut {

    /** Skin of keel and frames in {@link #pieces}. */
    public static final int STEEL = -1;
    /** Skin of the dock's hull in {@link #dock}; others = cranes. */
    public static final int DOCK = DockMesh.HULL;

    /** Paint's edge moves by this share of the ship, at least so many blocks. */
    private static final int SLICES = 240;
    private static final float SLICE = 0.15f;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int REVERSE = 0xFF8C8C8C;
    private static final int OXIDE = 0xFFC07858;

    record Source(MeshGeometry geometry, List<Material> materials) {
        boolean twoSided() {
            return materials.stream().anyMatch(material -> !material.backfaceCulling());
        }
    }

    private final List<Source> sources;
    private final ShipPlan plan;
    private final DockMesh docks;
    private final float width;
    public final ShipMotion motion;
    /** A slot a piece: to be painted; fitted in its own colours. */
    public final SlotMesh pieces;
    public final SlotMesh fitted;
    /** Skin of {@link #pieces}, a slot a slice from the stern. */
    public final SlotMesh slices;
    public final SlotMesh dock;

    ShipCut(List<Source> sources, ShipPlan plan, ShipMotion motion) {
        this.sources = sources;
        this.plan = plan;
        this.motion = motion;
        float length = plan.hi.z - plan.lo.z;
        width = Math.max(SLICE, length / SLICES);
        int count = Mth.ceil(length / width);
        pieces = new SlotMesh(plan.pieces.size());
        fitted = new SlotMesh(plan.pieces.size());
        slices = new SlotMesh(count);
        boolean[] twoSided = new boolean[sources.size()];
        for (int i = 0; i < twoSided.length; i++) {
            twoSided[i] = sources.get(i).twoSided();
        }
        int stride = ShipPlan.STRIDE;
        for (int slot = 0; slot < plan.pieces.size(); slot++) {
            ShipPlan.Piece piece = plan.pieces.get(slot);
            float[] v = piece.triangles.elements();
            for (int t = 0; t < piece.sources.size(); t++) {
                int at = t * ShipPlan.TRIANGLE, source = piece.sources.getInt(t), node = piece.nodes.getInt(t);
                if (source == ShipPlan.STEEL) {
                    pieces.triangle(slot, STEEL, v, at, at + stride, at + 2 * stride, OXIDE, false);
                    continue;
                }
                boolean paintwork = plan.paintwork(node), finished = plan.finished(node);
                if (finished) {
                    fitted.triangle(slot, source * 2, v, at, at + stride, at + 2 * stride, WHITE, false);
                } else if (!paintwork) {
                    pieces.triangle(slot, source * 2, v, at, at + stride, at + 2 * stride, WHITE, false);
                }
                if (!paintwork && !twoSided[source]) {
                    (finished ? fitted : pieces).triangle(slot, source * 2, v, at, at + stride, at + 2 * stride, REVERSE, true);
                }
                if (!finished) {
                    slice(v, at, source * 2 + (paintwork ? 1 : 0), count);
                }
            }
        }
        pieces.bake();
        fitted.bake();
        slices.bake();
        docks = new DockMesh(plan);
        dock = docks.bake();
    }

    private void slice(float[] v, int at, int skin, int count) {
        int stride = ShipPlan.STRIDE;
        float a = v[at + 2], b = v[at + stride + 2], c = v[at + 2 * stride + 2];
        int first = sliceOf(Math.min(a, Math.min(b, c)), count), last = sliceOf(Math.max(a, Math.max(b, c)), count);
        if (first == last) {
            slices.triangle(first, skin, v, at, at + stride, at + 2 * stride, WHITE, false);
            return;
        }
        float[] rest = Arrays.copyOfRange(v, at, at + ShipPlan.TRIANGLE);
        for (int s = first; s <= last && rest.length >= ShipPlan.TRIANGLE; s++) {
            float edge = plan.lo.z + (s + 1) * width;
            float[] part = s == last ? rest : ShipPlan.half(rest, 2, edge, -1);
            for (int k = stride; k + stride < part.length; k += stride) {
                slices.triangle(s, skin, part, 0, k, k + stride, WHITE, false);
            }
            if (s < last) {
                rest = ShipPlan.half(rest, 2, edge, 1);
            }
        }
    }

    private int sliceOf(float z, int count) {
        return Math.clamp((int) ((z - plan.lo.z) / width), 0, count - 1);
    }

    /**
     * @param pose  per joint, as the ship is drawn at rest
     * @param reach of an arm at its own size, blocks
     */
    public static ShipCut of(GemRenderGltfModel model, Matrix4f[] pose, int ticks, float waterline, float reach) {
        List<Source> sources = sources(model);
        NodeTable table = model.layout().nodeTable();
        String[] names = new String[pose.length];
        for (int i = 0; i < names.length; i++) {
            names[i] = table.nodeName(i);
        }
        ShipPlan plan = new ShipPlan(names, table.parentSlots(), parts(sources, pose), ticks);
        return new ShipCut(sources, plan, new ShipMotion(plan, waterline, reach));
    }

    private static List<Source> sources(GemRenderGltfModel model) {
        List<Source> sources = new ArrayList<>();
        Map<Mesh, Source> byMesh = new IdentityHashMap<>();
        for (Model.ConfiguredMesh configured : model.model().meshes()) {
            if (configured.mesh() instanceof GltfMesh gltf) {
                byMesh.computeIfAbsent(gltf, mesh -> {
                    Source made = new Source(gltf.geometry(), new ArrayList<>());
                    sources.add(made);
                    return made;
                }).materials.add(configured.material());
            }
        }
        return sources;
    }

    /** Ships are rigid: a triangle goes with its first corner's first joint. */
    private static List<ShipPlan.Part> parts(List<Source> sources, Matrix4f[] pose) {
        List<ShipPlan.Part> out = new ArrayList<>();
        Matrix3f[] turn = new Matrix3f[pose.length];
        for (int i = 0; i < turn.length; i++) {
            // Scaled to nothing = hidden.
            turn[i] = Math.abs(pose[i].determinant3x3()) > 1e-9f ? pose[i].normal(new Matrix3f()) : null;
        }
        Vector3f p = new Vector3f();
        for (int s = 0; s < sources.size(); s++) {
            MeshGeometry g = sources.get(s).geometry;
            Map<Integer, FloatArrayList> nodes = new TreeMap<>();
            for (int t = 0; t + 2 < g.indexCount(); t += 3) {
                int joint = BoneAttributeCodec.unpackJoint(g.packedJoints(g.index(t)), 0);
                if (turn[joint] == null) {
                    continue;
                }
                FloatArrayList v = nodes.computeIfAbsent(joint, k -> new FloatArrayList());
                for (int k = 0; k < 3; k++) {
                    int c = g.index(t + k);
                    add(v, pose[joint].transformPosition(p.set(g.position(c, 0), g.position(c, 1), g.position(c, 2))));
                    turn[joint].transform(p.set(g.normal(c, 0), g.normal(c, 1), g.normal(c, 2)));
                    add(v, p.lengthSquared() > 0 ? p.normalize() : p);
                    v.add(g.texCoord(c, 0));
                    v.add(g.texCoord(c, 1));
                }
            }
            int source = s;
            nodes.forEach((node, v) -> out.add(new ShipPlan.Part(node, source, v.toFloatArray())));
        }
        return out;
    }

    private static void add(FloatArrayList out, Vector3f v) {
        out.add(v.x);
        out.add(v.y);
        out.add(v.z);
    }

    public List<Material> materials() {
        return sources.stream().flatMap(source -> source.materials.stream()).toList();
    }

    public List<Material> materials(int skin) {
        return sources.get(skin >> 1).materials;
    }

    /** Skin is lettering, on fresh paint only. */
    public boolean paintwork(int skin) {
        return (skin & 1) != 0;
    }

    public float built() {
        return ShipPlan.BUILT;
    }

    public float dry() {
        return ShipPlan.PAINTED;
    }

    /** Of {@link #slices}. */
    public boolean painted(int slice, float progress) {
        return motion.painted(plan.lo.z + (slice + 0.5f) * width, progress);
    }

    /** Of {@link #dock}. */
    public boolean place(int slot, float progress, Matrix4f out) {
        return docks.place(slot, motion, progress, out);
    }
}
