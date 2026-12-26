package com.wf.combinedassault.render.gem.shard;

import com.wf.gemrender.gltf.GemRenderGltfModel;
import com.wf.gemrender.gltf.GltfMesh;
import com.wf.gemrender.gltf.GltfPaletteLayout;
import com.wf.gemrender.gltf.MeshGeometry;
import com.wf.gemrender.gltf.NodeTable;
import com.wf.gemrender.gltf.morph.GltfMorphLayout;
import com.wf.gemrender.gltf.skin.BoneAttributeCodec;
import com.wf.gemrender.gltf.skin.SkinnedBounds;
import com.wf.gemrender.gltf.skin.VertexSkinning;
import com.wf.gemrender.texture.SpriteUv;
import dev.engine_room.flywheel.api.material.Material;
import dev.engine_room.flywheel.api.model.Mesh;
import dev.engine_room.flywheel.api.model.Model;
import dev.engine_room.flywheel.lib.model.SimpleModel;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;

/**
 * An aircraft at one pose cut into square skin plates, independent of its triangulation. Any thread.
 *
 * <p>Triangles are clipped against a grid on their dominant axis; a plate = one grid cell of one joint, with the
 * opposite skin when both are closer than {@link #THIN}. Parts under {@link #SMALL} and scraps stay whole
 * ({@link Shard#core}). Every shard belongs to a section (nose, centre, tail, wing panels, rotors), so section seams
 * run along plate edges. Vertices hold the rest pose ({@link ShardCloud}).
 */
@OnlyIn(Dist.CLIENT)
public final class ShardCut {

    /** Palette slots per group; vertex encoding holds {@link BoneAttributeCodec#MAX_JOINTS}. */
    static final int GROUP = 255;
    /** Section index of the centre fuselage: every chain of {@link Section#parent} ends here. */
    public static final int CENTRE = 0;

    /** Plate edge (blocks): aims for {@link #PLATES} plates of the largest size, within the range. */
    private static final float EDGE_MIN = 0.9f;
    private static final float EDGE_MAX = 2.6f;
    private static final int PLATES = 420;
    /** Joints with a smaller extent (blocks) are not cut. */
    private static final float SMALL = 0.9f;
    /** Plates below this share of a full plate's area join the section's core. */
    private static final float SCRAP = 0.07f;
    /** Layers of one cell further apart (blocks) are separate plates. */
    private static final float LAYER = 0.3f;
    private static final float THIN = 0.12f;
    private static final float DEPTH = 0.08f;
    private static final float DEPTH_MIN = 0.012f;
    /** Gap (blocks) still counted as touching. */
    private static final float TOUCH = 0.06f;
    /** Torn edge and underside tint. */
    private static final int WALL = 0xFF8A8A8A;
    private static final int UNDERSIDE = 0xFF2C2C2E;

    /** rest xyz, normal xyz, uv, posed xyz. */
    private static final int STRIDE = 11;
    private static final int POSED = 8;
    /** {@link Plate#side}: skin only. */
    private static final int SLICE = -2;

    public record Section(int parent, Vector3f centre, int[] shards, float extent, Vector3f[] hull, boolean rotor) {
    }

    /** {@code centre}, {@code normal} (thinnest way through), {@code thick} (half, along it): posed, model space. {@code near}: adjacent shards;
     * {@code grip}: length shared with each; {@code held}: their sum. */
    public record Shard(int section, boolean core, Vector3f centre, Vector3f normal, float thick, float extent, float area,
                        boolean seam, int[] near, float[] grip, float held) {
    }

    record Group(GemRenderGltfModel model, int first, int count) {
    }

    public final Shard[] shards;
    public final Section[] sections;
    /** Section the killing hit tears off first, 0 = none; shard it struck, -1 = unknown. */
    public final int torn;
    public final int struck;
    /** Palette slot of the source model per shard. */
    public final int[] joints;
    final Matrix4f[] lead;
    final List<Group> groups;
    final int paintReference;
    /** Posed skin per shard; {@link #parts} only. */
    public final @Nullable SkinTouch touch;

    private ShardCut(Shard[] shards, Section[] sections, int torn, int struck, int[] joints, Matrix4f[] lead, List<Group> groups, int paintReference,
                     @Nullable SkinTouch touch) {
        this.shards = shards;
        this.sections = sections;
        this.torn = torn;
        this.struck = struck;
        this.joints = joints;
        this.lead = lead;
        this.groups = groups;
        this.paintReference = paintReference;
        this.touch = touch;
    }

    private record Poly(Source source, float[] v, float w) {
    }

    private record Cell(int joint, int side, int u, int v, int part) {
    }

    private static final class Source {
        final MeshGeometry geometry;
        final List<Material> materials = new ArrayList<>();
        boolean twoSided;

        Source(MeshGeometry geometry) {
            this.geometry = geometry;
        }
    }

    private static final class Plate {
        final int joint;
        /** Outward axis * 2 + (negative ? 1 : 0); -1 = core, {@link #SLICE}. */
        final int side;
        final List<Poly> polys = new ArrayList<>();
        final Vector3f centre = new Vector3f();
        float area;
        /** Negative: reverse side in front of the skin, where culling hides it; behind, it covers a second skin there. */
        float depth = DEPTH;
        int underside = UNDERSIDE;
        /** Opposite skin carried by the same plate. */
        List<Poly> back;
        boolean merged;
        int section;

        Plate(int joint, int side) {
            this.joint = joint;
            this.side = side;
        }

        float w() {
            return centre.get(side >> 1);
        }

        void measure() {
            centre.zero();
            area = 0;
            Vector3f a = new Vector3f(), b = new Vector3f();
            for (Poly poly : polys) {
                float[] v = poly.v;
                for (int i = STRIDE; i + STRIDE < v.length; i += STRIDE) {
                    a.set(v[i + POSED] - v[POSED], v[i + POSED + 1] - v[POSED + 1], v[i + POSED + 2] - v[POSED + 2]);
                    b.set(v[i + STRIDE + POSED] - v[POSED], v[i + STRIDE + POSED + 1] - v[POSED + 1],
                            v[i + STRIDE + POSED + 2] - v[POSED + 2]);
                    float s = a.cross(b).length() * 0.5f;
                    area += s;
                    for (int k = 0; k < 3; k++) {
                        centre.setComponent(k, centre.get(k) + s / 3
                                * (v[POSED + k] + v[i + POSED + k] + v[i + STRIDE + POSED + k]));
                    }
                }
            }
            if (area > 0) {
                centre.div(area);
            }
        }
    }

    /**
     * @param death palette the vehicle was drawn with; joints it scales to nothing are left out
     * @param rest  {@code model.restPalette()}
     * @param rotor per joint: 0 airframe, else the rotor's id
     * @param hit   killing hit, model space
     * @return null when nothing is drawn
     */
    public static ShardCut of(GemRenderGltfModel model, Matrix4f[] death, Matrix4f[] rest, int[] rotor,
                              @Nullable Vector3f hit, long seed) {
        return of(model, death, rest, rotor, hit, seed, UNDERSIDE, false);
    }

    /**
     * For putting together: every shard is one connected piece, {@link #touch} is kept.
     *
     * @param whole     joints != 0 stay in one shard
     * @param underside tint of every reverse side
     */
    public static ShardCut parts(GemRenderGltfModel model, Matrix4f[] pose, Matrix4f[] rest, int[] whole, int underside) {
        return of(model, pose, rest, whole, null, 0, underside, true);
    }

    private static ShardCut of(GemRenderGltfModel model, Matrix4f[] death, Matrix4f[] rest, int[] rotor,
                               @Nullable Vector3f hit, long seed, int underside, boolean apart) {
        List<Source> sources = sources(model);
        int joints = death.length;
        Matrix4f[] turn = turns(death, rest);
        List<Poly>[] byJoint = triangles(sources, rest, turn);
        float edge = edge(byJoint, rotor);
        List<Plate> plates = new ArrayList<>();
        Map<Cell, List<Poly>> cells = new HashMap<>();
        for (int j = 0; j < joints; j++) {
            if (byJoint[j] == null) {
                continue;
            }
            if (rotor[j] != 0 || extent(byJoint[j]) < SMALL) {
                Plate core = new Plate(j, -1);
                core.polys.addAll(byJoint[j]);
                plates.add(core);
                continue;
            }
            for (Poly poly : byJoint[j]) {
                clip(poly, j, edge, seed, cells);
            }
        }
        Map<Cell, List<Plate>> opposite = new HashMap<>();
        for (Map.Entry<Cell, List<Poly>> entry : cells.entrySet()) {
            Cell cell = entry.getKey();
            List<Poly> polys = entry.getValue();
            polys.sort(Comparator.comparingDouble(Poly::w));
            Plate plate = null;
            float last = 0;
            for (Poly poly : polys) {
                if (plate == null || poly.w - last > LAYER) {
                    plate = new Plate(cell.joint, cell.side);
                    plates.add(plate);
                    opposite.computeIfAbsent(new Cell(0, cell.side >> 1, cell.u, cell.v, cell.part),
                            k -> new ArrayList<>()).add(plate);
                }
                plate.polys.add(poly);
                last = poly.w;
            }
        }
        for (Plate plate : plates) {
            plate.measure();
        }
        if (!apart) {
            opposite.values().forEach(ShardCut::pair);
        }
        plates.removeIf(p -> p.merged || p.area <= 0);
        if (plates.isEmpty()) {
            return null;
        }
        if (apart) {
            plates = islands(plates, rotor);
        }

        Sections sections = Sections.of(plates.stream().map(p -> p.centre).toArray(Vector3f[]::new),
                areas(plates), plates.stream().mapToInt(p -> rotor[p.joint]).toArray(),
                hit == null ? -1 : nearest(plates, hit), seed);
        for (int i = 0; i < plates.size(); i++) {
            plates.get(i).section = sections.of()[i];
        }
        plates = scraps(plates, edge, rotor, apart);
        plates.sort(Comparator.comparingInt(p -> p.section));
        plates.forEach(plate -> plate.underside = underside);
        if (apart) {
            plates.forEach(plate -> plate.depth = -DEPTH_MIN);
        }
        return build(model, plates, sections, rotor, hit, turn, edge, apart);
    }

    /**
     * The same pose in slices, joints apart: section = slice, front (+z) or top = last. Skin only, no plate edges.
     *
     * @param width of a slice, blocks
     * @param axis  they are stacked along: 0..2 = x, y, z
     */
    public static ShardCut slices(GemRenderGltfModel model, Matrix4f[] pose, Matrix4f[] rest, float width, int axis) {
        Matrix4f[] turn = turns(pose, rest);
        List<Poly>[] byJoint = triangles(sources(model), rest, turn);
        Map<Cell, Plate> cells = new HashMap<>();
        int first = Integer.MAX_VALUE, last = Integer.MIN_VALUE;
        for (int j = 0; j < byJoint.length; j++) {
            if (byJoint[j] == null) {
                continue;
            }
            for (Poly poly : byJoint[j]) {
                float lo = Float.MAX_VALUE, hi = -Float.MAX_VALUE;
                for (int i = POSED + axis; i < poly.v.length; i += STRIDE) {
                    lo = Math.min(lo, poly.v[i]);
                    hi = Math.max(hi, poly.v[i]);
                }
                for (int s = (int) Math.floor(lo / width); s <= (int) Math.floor(hi / width); s++) {
                    float[] piece = half(half(poly.v, POSED + axis, s * width, 1), POSED + axis, (s + 1) * width, -1);
                    if (piece.length < 3 * STRIDE) {
                        continue;
                    }
                    int joint = j;
                    cells.computeIfAbsent(new Cell(j, 0, s, 0, 0), k -> new Plate(joint, SLICE)).polys
                            .add(new Poly(poly.source, piece, 0));
                    first = Math.min(first, s);
                    last = Math.max(last, s);
                }
            }
        }
        List<Plate> plates = new ArrayList<>();
        for (Map.Entry<Cell, Plate> entry : cells.entrySet()) {
            Plate plate = entry.getValue();
            plate.section = entry.getKey().u - first;
            plate.measure();
            if (plate.area > 0) {
                plates.add(plate);
            }
        }
        plates.sort(Comparator.comparingInt((Plate p) -> p.section).thenComparingInt(p -> p.joint));
        return build(model, plates, new Sections(new int[0], new int[last - first + 1], 0), new int[byJoint.length],
                null, turn, width, false);
    }

    /** Same shards on the same meshes, other materials; released apart. */
    public ShardCut reskinned(UnaryOperator<Material> skin) {
        List<Group> worn = new ArrayList<>();
        for (Group group : groups) {
            GemRenderGltfModel m = group.model;
            List<Model.ConfiguredMesh> meshes = m.model().meshes().stream()
                    .map(c -> new Model.ConfiguredMesh(skin.apply(c.material()), c.mesh())).toList();
            worn.add(new Group(new GemRenderGltfModel(new SimpleModel(meshes), m.layout(), m.bounds(), m.morphs(),
                    m.animations(), m.atlas(), m.textures(), m.variants(), m.paintReference(), List.of()), group.first, group.count));
        }
        return new ShardCut(shards, sections, torn, struck, joints, lead, worn, paintReference, touch);
    }

    private static List<Source> sources(GemRenderGltfModel model) {
        List<Source> sources = new ArrayList<>();
        Map<Mesh, Source> byMesh = new IdentityHashMap<>();
        for (Model.ConfiguredMesh configured : model.model().meshes()) {
            if (configured.mesh() instanceof GltfMesh gltf) {
                Source source = byMesh.computeIfAbsent(gltf, m -> {
                    Source made = new Source(gltf.geometry());
                    sources.add(made);
                    return made;
                });
                source.materials.add(configured.material());
                source.twoSided |= !configured.material().backfaceCulling();
            }
        }
        return sources;
    }

    /** Rest -> pose per joint; null = scaled to nothing. */
    private static Matrix4f[] turns(Matrix4f[] pose, Matrix4f[] rest) {
        Matrix4f[] turn = new Matrix4f[pose.length];
        for (int j = 0; j < turn.length; j++) {
            if (Math.abs(pose[j].determinant3x3()) > 1e-9f && Math.abs(rest[j].determinant3x3()) > 1e-9f) {
                turn[j] = new Matrix4f(pose[j]).mul(new Matrix4f(rest[j]).invert());
            }
        }
        return turn;
    }

    /** Nearest plate, whole small parts only when there is none. */
    private static int nearest(List<Plate> plates, Vector3f hit) {
        int best = 0;
        float least = Float.MAX_VALUE;
        for (int i = 0; i < plates.size(); i++) {
            float d = plates.get(i).centre.distanceSquared(hit) + (plates.get(i).side < 0 ? 1e6f : 0);
            if (d < least) {
                least = d;
                best = i;
            }
        }
        return best;
    }

    /** Thinnest axis into {@code normal}; half the size along it. */
    private static float flat(Plate plate, Vector3f normal) {
        float[] reach = new float[3];
        for (Poly poly : plate.polys) {
            for (int v = POSED; v < poly.v.length; v += STRIDE) {
                for (int k = 0; k < 3; k++) {
                    reach[k] = Math.max(reach[k], Math.abs(poly.v[v + k] - plate.centre.get(k)));
                }
            }
        }
        int thin = reach[1] <= reach[0] && reach[1] <= reach[2] ? 1 : reach[0] <= reach[2] ? 0 : 2;
        normal.setComponent(thin, 1);
        return reach[thin];
    }

    private static float[] areas(List<Plate> plates) {
        float[] out = new float[plates.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = plates.get(i).area;
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private static List<Poly>[] triangles(List<Source> sources, Matrix4f[] rest, Matrix4f[] turn) {
        List<Poly>[] out = new List[turn.length];
        Vector3f p = new Vector3f();
        for (Source source : sources) {
            MeshGeometry g = source.geometry;
            for (int t = 0; t + 2 < g.indexCount(); t += 3) {
                int joint = dominantJoint(g, g.index(t));
                if (turn[joint] == null) {
                    continue;
                }
                float[] v = new float[3 * STRIDE];
                for (int k = 0; k < 3; k++) {
                    skin(g, g.index(t + k), rest, v, k * STRIDE);
                    turn[joint].transformPosition(p.set(v[k * STRIDE], v[k * STRIDE + 1], v[k * STRIDE + 2]));
                    v[k * STRIDE + POSED] = p.x;
                    v[k * STRIDE + POSED + 1] = p.y;
                    v[k * STRIDE + POSED + 2] = p.z;
                }
                if (out[joint] == null) {
                    out[joint] = new ArrayList<>();
                }
                out[joint].add(new Poly(source, v, 0));
            }
        }
        return out;
    }

    private static float edge(List<Poly>[] byJoint, int[] rotor) {
        float area = 0;
        Vector3f n = new Vector3f();
        for (int j = 0; j < byJoint.length; j++) {
            if (byJoint[j] != null && rotor[j] == 0 && extent(byJoint[j]) >= SMALL) {
                for (Poly poly : byJoint[j]) {
                    area += normal(poly.v, n).length() * 0.5f;
                }
            }
        }
        return Math.clamp((float) Math.sqrt(area / PLATES), EDGE_MIN, EDGE_MAX);
    }

    private static float extent(List<Poly> polys) {
        float[] lo = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE};
        float[] hi = {-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
        for (Poly poly : polys) {
            for (int i = POSED; i < poly.v.length; i += STRIDE) {
                for (int k = 0; k < 3; k++) {
                    lo[k] = Math.min(lo[k], poly.v[i + k]);
                    hi[k] = Math.max(hi[k], poly.v[i + k]);
                }
            }
        }
        return Math.max(hi[0] - lo[0], Math.max(hi[1] - lo[1], hi[2] - lo[2]));
    }

    /** Twice the area, along the posed face normal. */
    private static Vector3f normal(float[] v, Vector3f out) {
        float ax = v[STRIDE + POSED] - v[POSED], ay = v[STRIDE + POSED + 1] - v[POSED + 1],
                az = v[STRIDE + POSED + 2] - v[POSED + 2];
        float bx = v[2 * STRIDE + POSED] - v[POSED], by = v[2 * STRIDE + POSED + 1] - v[POSED + 1],
                bz = v[2 * STRIDE + POSED + 2] - v[POSED + 2];
        return out.set(ay * bz - az * by, az * bx - ax * bz, ax * by - ay * bx);
    }

    /** Grid cell = {@code edge} square: whole, two halves either way, or four quarters, by hash. */
    private static void clip(Poly poly, int joint, float edge, long seed, Map<Cell, List<Poly>> out) {
        Vector3f n = normal(poly.v, new Vector3f());
        if (n.lengthSquared() < 1e-14f) {
            return;
        }
        int axis = n.maxComponent();
        int side = axis * 2 + (n.get(axis) < 0 ? 1 : 0);
        int a = POSED + (axis + 1) % 3, b = POSED + (axis + 2) % 3;
        float u0 = Float.MAX_VALUE, u1 = -Float.MAX_VALUE, v0 = Float.MAX_VALUE, v1 = -Float.MAX_VALUE;
        for (int i = 0; i < poly.v.length; i += STRIDE) {
            u0 = Math.min(u0, poly.v[i + a]);
            u1 = Math.max(u1, poly.v[i + a]);
            v0 = Math.min(v0, poly.v[i + b]);
            v1 = Math.max(v1, poly.v[i + b]);
        }
        for (int u = (int) Math.floor(u0 / edge); u <= (int) Math.floor(u1 / edge); u++) {
            for (int v = (int) Math.floor(v0 / edge); v <= (int) Math.floor(v1 / edge); v++) {
                long h = mix(seed ^ (u * 73856093L) ^ (v * 19349663L) ^ (axis * 83492791L));
                int roll = (int) (h & 0xFF);
                int nu = roll < 90 || roll >= 190 ? 1 : 2, nv = roll < 140 ? 1 : 2;
                for (int part = 0; part < nu * nv; part++) {
                    float ru = (u + (part % nu) / (float) nu) * edge, rv = (v + (part / nu) / (float) nv) * edge;
                    float[] piece = half(poly.v, a, ru, 1);
                    piece = half(piece, a, ru + edge / nu, -1);
                    piece = half(piece, b, rv, 1);
                    piece = half(piece, b, rv + edge / nv, -1);
                    if (piece.length < 3 * STRIDE) {
                        continue;
                    }
                    float w = 0;
                    for (int i = POSED + axis; i < piece.length; i += STRIDE) {
                        w += piece[i];
                    }
                    out.computeIfAbsent(new Cell(joint, side, u, v, part), k -> new ArrayList<>())
                            .add(new Poly(poly.source, piece, w * STRIDE / piece.length));
                }
            }
        }
    }

    /** Sutherland-Hodgman against {@code sign * (x[channel] - at) >= 0}. */
    private static float[] half(float[] v, int channel, float at, int sign) {
        int n = v.length / STRIDE;
        int inside = 0;
        for (int i = 0; i < n; i++) {
            if (sign * (v[i * STRIDE + channel] - at) >= 0) {
                inside++;
            }
        }
        if (inside == n) {
            return v;
        }
        if (inside == 0) {
            return new float[0];
        }
        float[] out = new float[(n + 1) * STRIDE];
        int size = 0;
        for (int i = 0; i < n; i++) {
            int p = i * STRIDE, q = (i + 1) % n * STRIDE;
            float dp = sign * (v[p + channel] - at), dq = sign * (v[q + channel] - at);
            if (dp >= 0) {
                System.arraycopy(v, p, out, size, STRIDE);
                size += STRIDE;
            }
            if (dp >= 0 != dq >= 0) {
                float t = dp / (dp - dq);
                for (int k = 0; k < STRIDE; k++) {
                    out[size + k] = v[p + k] + (v[q + k] - v[p + k]) * t;
                }
                size += STRIDE;
            }
        }
        return Arrays.copyOf(out, size);
    }

    /** Slab depths within one cell column, both facings; opposite skins under {@link #THIN} apart become one plate. */
    private static void pair(List<Plate> column) {
        for (Plate plate : column) {
            float sign = (plate.side & 1) == 0 ? 1 : -1;
            Plate behind = null;
            float gap = Float.MAX_VALUE;
            for (Plate other : column) {
                float d = sign * (plate.w() - other.w());
                if (other.side == (plate.side ^ 1) && d > -THIN && d < gap) {
                    gap = d;
                    behind = other;
                }
            }
            if (behind == null || plate.merged) {
                continue;
            }
            if (gap < THIN && behind.joint == plate.joint && !behind.merged && behind.back == null
                    && plate.back == null) {
                plate.back = behind.polys;
                plate.depth = Math.max(gap, 0);
                plate.area = Math.max(plate.area, behind.area);
                behind.merged = true;
            } else {
                plate.depth = Math.clamp(gap * 0.35f, DEPTH_MIN, DEPTH);
            }
        }
    }

    /** Cut hull plates that hang together only through others. */
    private static List<Plate> islands(List<Plate> plates, int[] whole) {
        List<Plate> out = new ArrayList<>();
        for (Plate plate : plates) {
            if (whole[plate.joint] != 0 || plate.polys.size() == 1) {
                out.add(plate);
                continue;
            }
            int[] of = SkinTouch.islands(plate.polys.stream().map(p -> skin(List.of(p))).toList());
            Map<Integer, Plate> pieces = new HashMap<>();
            for (int i = 0; i < of.length; i++) {
                pieces.computeIfAbsent(of[i], k -> {
                    Plate piece = new Plate(plate.joint, plate.side);
                    out.add(piece);
                    return piece;
                }).polys.add(plate.polys.get(i));
            }
            pieces.values().forEach(Plate::measure);
        }
        out.removeIf(p -> p.area <= 0);
        return out;
    }

    private static SkinTouch touch(List<Plate> plates) {
        List<float[]> skins = plates.stream().map(p -> skin(p.polys)).toList();
        return SkinTouch.of(skins).join(skins);
    }

    /** Posed triangles, 9 floats each. */
    private static float[] skin(List<Poly> polys) {
        int n = 0;
        for (Poly poly : polys) {
            n += poly.v.length / STRIDE - 2;
        }
        float[] out = new float[n * 9];
        int at = 0;
        for (Poly poly : polys) {
            for (int i = STRIDE; i + STRIDE < poly.v.length; i += STRIDE) {
                for (int corner : new int[]{0, i, i + STRIDE}) {
                    System.arraycopy(poly.v, corner + POSED, out, at, 3);
                    at += 3;
                }
            }
        }
        return out;
    }

    /**
     * Small plates and whole small parts of one joint and section, within one {@code edge} cube => one core shard;
     * {@code apart}: only those that touch, whole joints alone.
     */
    private static List<Plate> scraps(List<Plate> plates, float edge, int[] whole, boolean apart) {
        List<Plate> out = new ArrayList<>(), small = new ArrayList<>();
        for (Plate plate : plates) {
            (plate.side >= 0 && plate.area >= edge * edge * SCRAP || apart && whole[plate.joint] != 0 ? out : small).add(plate);
        }
        int[] island = new int[small.size()];
        Cell[] cube = small.stream().map(p -> new Cell(p.joint, p.section, (int) Math.floor(p.centre.x / edge),
                (int) Math.floor(p.centre.y / edge), (int) Math.floor(p.centre.z / edge))).toArray(Cell[]::new);
        if (apart) {
            Map<Cell, List<Integer>> cubes = new HashMap<>();
            for (int i = 0; i < cube.length; i++) {
                cubes.computeIfAbsent(cube[i], k -> new ArrayList<>()).add(i);
            }
            for (List<Integer> in : cubes.values()) {
                int[] of = SkinTouch.islands(in.stream().map(i -> skin(small.get(i).polys)).toList());
                for (int i = 0; i < of.length; i++) {
                    island[in.get(i)] = of[i];
                }
            }
        }
        Map<Map.Entry<Cell, Integer>, Plate> cores = new HashMap<>();
        for (int i = 0; i < island.length; i++) {
            Plate plate = small.get(i);
            Plate core = cores.computeIfAbsent(Map.entry(cube[i], island[i]), k -> {
                Plate made = new Plate(plate.joint, -1);
                made.section = plate.section;
                out.add(made);
                return made;
            });
            core.polys.addAll(plate.polys);
            if (plate.back != null) {
                core.polys.addAll(plate.back);
            }
        }
        for (Plate core : cores.values()) {
            core.measure();
        }
        return out;
    }

    private static ShardCut build(GemRenderGltfModel model, List<Plate> plates, Sections found, int[] rotor,
                                  @Nullable Vector3f hit, Matrix4f[] turn, float edge, boolean apart) {
        int[] parent = found.parent();
        int n = plates.size(), sectionCount = parent.length;
        Matrix4f[] lead = new Matrix4f[n];
        List<Group> groups = new ArrayList<>();
        for (int first = 0; first < n; first += GROUP) {
            int count = Math.min(GROUP, n - first);
            Map<Source, Vertices> builders = new IdentityHashMap<>();
            for (int slot = 0; slot < count; slot++) {
                Plate plate = plates.get(first + slot);
                lead[first + slot] = new Matrix4f(turn[plate.joint])
                        .translateLocal(-plate.centre.x, -plate.centre.y, -plate.centre.z);
                emit(plate, slot, turn[plate.joint], builders);
            }
            groups.add(new Group(model(model, first, count, builders), first, count));
        }

        Shard[] shards = new Shard[n];
        int[] near = new int[n];
        float[] grip = new float[n];
        Vector3f[][] box = plates.stream().map(ShardCut::box).toArray(Vector3f[][]::new);
        for (int i = 0; i < n; i++) {
            Plate plate = plates.get(i);
            int count = 0;
            boolean seam = false;
            float held = 0;
            float reach = edge * 1.25f;
            for (int k = 0; k < n; k++) {
                Plate other = plates.get(k);
                if (k != i && other.side >= 0 && other.centre.distanceSquared(plate.centre) < reach * reach) {
                    held += grip[count] = shared(box[i], box[k]);
                    near[count++] = k;
                    seam |= other.section != plate.section;
                }
            }
            float extent = 0;
            for (Poly poly : plate.polys) {
                for (int v = POSED; v < poly.v.length; v += STRIDE) {
                    extent = Math.max(extent, plate.centre.distance(poly.v[v], poly.v[v + 1], poly.v[v + 2]));
                }
            }
            Vector3f normal = new Vector3f();
            if (plate.side >= 0) {
                normal.setComponent(plate.side >> 1, (plate.side & 1) == 0 ? 1 : -1);
            }
            float thick = plate.side >= 0 ? 0.03f : flat(plate, normal);
            shards[i] = new Shard(plate.section, plate.side < 0, plate.centre, normal, thick, extent, plate.area, seam,
                    Arrays.copyOf(near, count), Arrays.copyOf(grip, count), held);
        }

        Section[] sections = new Section[sectionCount];
        for (int s = 0; s < sectionCount; s++) {
            int at = s;
            int[] own = java.util.stream.IntStream.range(0, n).filter(i -> shards[i].section == at).toArray();
            Vector3f centre = new Vector3f();
            float area = 0;
            for (int i : own) {
                centre.fma(shards[i].area, shards[i].centre);
                area += shards[i].area;
            }
            centre.div(Math.max(area, 1e-6f));
            float extent = 0;
            for (int i : own) {
                extent = Math.max(extent, shards[i].centre.distance(centre) + shards[i].extent);
            }
            sections[s] = new Section(parent[s], centre, own, extent, hull(own, plates), own.length > 0
                    && rotor[plates.get(own[0]).joint] != 0);
        }
        return new ShardCut(shards, sections, found.struck(), hit == null ? -1 : nearest(plates, hit),
                plates.stream().mapToInt(p -> p.joint).toArray(), lead, groups, model.paintReference(),
                apart ? touch(plates) : null);
    }

    private static Vector3f[] box(Plate plate) {
        Vector3f min = new Vector3f(Float.MAX_VALUE), max = new Vector3f(-Float.MAX_VALUE), at = new Vector3f();
        for (Poly poly : plate.polys) {
            for (int v = POSED; v < poly.v.length; v += STRIDE) {
                at.set(poly.v[v], poly.v[v + 1], poly.v[v + 2]);
                min.min(at);
                max.max(at);
            }
        }
        return new Vector3f[]{min, max};
    }

    /** Longest side of the overlap of two boxes: a shared edge = its length, a shared corner = 0. */
    private static float shared(Vector3f[] a, Vector3f[] b) {
        float longest = 0;
        for (int k = 0; k < 3; k++) {
            float side = Math.min(a[1].get(k), b[1].get(k)) - Math.max(a[0].get(k), b[0].get(k));
            if (side < -TOUCH) {
                return 0;
            }
            longest = Math.max(longest, side);
        }
        return longest;
    }

    /** Extreme posed vertices of a section along 26 directions. */
    private static Vector3f[] hull(int[] own, List<Plate> plates) {
        List<Vector3f> out = new ArrayList<>();
        for (int dir = 0; dir < 27; dir++) {
            float dx = dir % 3 - 1, dy = dir / 3 % 3 - 1, dz = dir / 9 - 1;
            if (dir == 13) {
                continue;
            }
            float best = -Float.MAX_VALUE;
            Vector3f point = new Vector3f();
            for (int i : own) {
                for (Poly poly : plates.get(i).polys) {
                    for (int v = POSED; v < poly.v.length; v += STRIDE) {
                        float d = poly.v[v] * dx + poly.v[v + 1] * dy + poly.v[v + 2] * dz;
                        if (d > best) {
                            best = d;
                            point.set(poly.v[v], poly.v[v + 1], poly.v[v + 2]);
                        }
                    }
                }
            }
            if (best > -Float.MAX_VALUE && out.stream().noneMatch(p -> p.distanceSquared(point) < 0.04f)) {
                out.add(point);
            }
        }
        return out.toArray(Vector3f[]::new);
    }

    /** Skin as drawn; plates add torn edges and an underside {@code depth} below, cores a dark reverse. */
    private static void emit(Plate plate, int slot, Matrix4f turn, Map<Source, Vertices> builders) {
        if (plate.depth < 0 && plate.side != SLICE) {
            for (Poly poly : plate.polys) {
                Vertices out = builders.computeIfAbsent(poly.source, s -> new Vertices());
                out.fan(poly.v, slot, false, null, -1);
                if (!poly.source.twoSided) {
                    out.fan(poly.v, slot, true, facing(poly.v).mul(-plate.depth), plate.underside);
                }
            }
            return;
        }
        if (plate.side < 0) {
            for (Poly poly : plate.polys) {
                Vertices out = builders.computeIfAbsent(poly.source, s -> new Vertices());
                out.fan(poly.v, slot, false, null, -1);
                if (!poly.source.twoSided && plate.side != SLICE) {
                    out.fan(poly.v, slot, true, null, plate.underside);
                }
            }
            return;
        }
        Vector3f out = new Vector3f();
        out.setComponent(plate.side >> 1, (plate.side & 1) == 0 ? 1 : -1);
        new Matrix4f(turn).invert().transformDirection(out).normalize();
        Vector3f down = new Vector3f(out).mul(-plate.depth);
        skin(plate.polys, slot, down, plate.back == null ? plate.underside : 0, builders);
        if (plate.back != null) {
            skin(plate.back, slot, null, 0, builders);
        }
    }

    /** Of the rest pose. */
    private static Vector3f facing(float[] v) {
        Vector3f a = new Vector3f(v[STRIDE] - v[0], v[STRIDE + 1] - v[1], v[STRIDE + 2] - v[2]);
        Vector3f n = a.cross(v[2 * STRIDE] - v[0], v[2 * STRIDE + 1] - v[1], v[2 * STRIDE + 2] - v[2]);
        return n.lengthSquared() < 1e-14f ? n.zero() : n.normalize();
    }

    private static void skin(List<Poly> polys, int slot, Vector3f down, int underside,
                             Map<Source, Vertices> builders) {
        Map<Long, Integer> owners = new HashMap<>();
        for (Poly poly : polys) {
            builders.computeIfAbsent(poly.source, s -> new Vertices()).fan(poly.v, slot, false, null, -1);
            if (underside != 0) {
                builders.get(poly.source).fan(poly.v, slot, true, down, underside);
            }
            for (int i = 0; i < poly.v.length; i += STRIDE) {
                owners.merge(edgeKey(poly.v, i, (i + STRIDE) % poly.v.length), 1, Integer::sum);
            }
        }
        if (down == null || down.lengthSquared() == 0) {
            return;
        }
        for (Poly poly : polys) {
            for (int i = 0; i < poly.v.length; i += STRIDE) {
                int k = (i + STRIDE) % poly.v.length;
                if (owners.get(edgeKey(poly.v, i, k)) == 1) {
                    builders.get(poly.source).wall(poly.v, i, k, down, slot);
                }
            }
        }
    }

    private static long edgeKey(float[] v, int a, int b) {
        long ka = pointKey(v, a), kb = pointKey(v, b);
        return ka < kb ? ka * 31 + kb : kb * 31 + ka;
    }

    private static long pointKey(float[] v, int at) {
        return Math.round(v[at] * 500f) * 73856093L ^ Math.round(v[at + 1] * 500f) * 19349663L
                ^ Math.round(v[at + 2] * 500f) * 83492791L;
    }

    private static long mix(long h) {
        h = (h ^ h >>> 33) * 0xff51afd7ed558ccdL;
        h = (h ^ h >>> 33) * 0xc4ceb9fe1a85ec53L;
        return h ^ h >>> 33;
    }

    private static final class Vertices {
        private float[] positions = new float[3072];
        private float[] normals = new float[3072];
        private float[] uvs = new float[2048];
        private int[] slots = new int[1024];
        private int[] colors = new int[1024];
        private int n;

        private void put(float[] v, int at, Vector3f shift, float nx, float ny, float nz, int slot, int color) {
            if (n == slots.length) {
                positions = Arrays.copyOf(positions, n * 6);
                normals = Arrays.copyOf(normals, n * 6);
                uvs = Arrays.copyOf(uvs, n * 4);
                slots = Arrays.copyOf(slots, n * 2);
                colors = Arrays.copyOf(colors, n * 2);
            }
            positions[n * 3] = v[at] + (shift == null ? 0 : shift.x);
            positions[n * 3 + 1] = v[at + 1] + (shift == null ? 0 : shift.y);
            positions[n * 3 + 2] = v[at + 2] + (shift == null ? 0 : shift.z);
            normals[n * 3] = nx;
            normals[n * 3 + 1] = ny;
            normals[n * 3 + 2] = nz;
            uvs[n * 2] = v[at + 6];
            uvs[n * 2 + 1] = v[at + 7];
            slots[n] = slot;
            colors[n++] = color;
        }

        void fan(float[] v, int slot, boolean reversed, Vector3f shift, int color) {
            float s = reversed ? -1 : 1;
            for (int i = STRIDE; i + STRIDE < v.length; i += STRIDE) {
                int b = reversed ? i + STRIDE : i, c = reversed ? i : i + STRIDE;
                put(v, 0, shift, s * v[3], s * v[4], s * v[5], slot, color);
                put(v, b, shift, s * v[b + 3], s * v[b + 4], s * v[b + 5], slot, color);
                put(v, c, shift, s * v[c + 3], s * v[c + 4], s * v[c + 5], slot, color);
            }
        }

        void wall(float[] v, int a, int b, Vector3f down, int slot) {
            Vector3f n = new Vector3f(v[b] - v[a], v[b + 1] - v[a + 1], v[b + 2] - v[a + 2]).cross(down).negate();
            if (n.lengthSquared() < 1e-14f) {
                return;
            }
            n.normalize();
            put(v, a, null, n.x, n.y, n.z, slot, WALL);
            put(v, a, down, n.x, n.y, n.z, slot, WALL);
            put(v, b, null, n.x, n.y, n.z, slot, WALL);
            put(v, b, null, n.x, n.y, n.z, slot, WALL);
            put(v, a, down, n.x, n.y, n.z, slot, WALL);
            put(v, b, down, n.x, n.y, n.z, slot, WALL);
        }

        VertexSkinning skinning() {
            int[] joints = new int[n * 4];
            float[] weights = new float[n * 4];
            for (int i = 0; i < n; i++) {
                Arrays.fill(joints, i * 4, i * 4 + 4, slots[i]);
                weights[i * 4] = 1;
            }
            return VertexSkinning.weighted(n, joints, weights);
        }

        MeshGeometry geometry(VertexSkinning skinning) {
            int[] indices = new int[n];
            Arrays.setAll(indices, i -> i);
            return MeshGeometry.of(Arrays.copyOf(positions, n * 3), Arrays.copyOf(normals, n * 3),
                    Arrays.copyOf(uvs, n * 2), indices, skinning, SpriteUv.IDENTITY, 0, Arrays.copyOf(colors, n));
        }
    }

    private static GemRenderGltfModel model(GemRenderGltfModel source, int first, int count,
                                            Map<Source, Vertices> builders) {
        String[] names = new String[count];
        int[] parents = new int[count];
        float[] trs = new float[count * NodeTable.TRS_STRIDE];
        for (int i = 0; i < count; i++) {
            names[i] = "shard" + (first + i);
            parents[i] = -1;
            trs[i * NodeTable.TRS_STRIDE + NodeTable.ROTATION + 3] = 1.0f;
            for (int axis = 0; axis < 3; axis++) {
                trs[i * NodeTable.TRS_STRIDE + NodeTable.SCALE + axis] = 1.0f;
            }
        }
        SkinnedBounds.Builder bounds = new SkinnedBounds.Builder();
        List<Model.ConfiguredMesh> configured = new ArrayList<>();
        for (Map.Entry<Source, Vertices> entry : builders.entrySet()) {
            VertexSkinning skinning = entry.getValue().skinning();
            MeshGeometry geometry = entry.getValue().geometry(skinning);
            bounds.add(geometry.positions(), geometry.vertexCount(), skinning);
            GltfMesh mesh = new GltfMesh(geometry);
            for (Material material : entry.getKey().materials) {
                configured.add(new Model.ConfiguredMesh(material, mesh));
            }
        }
        return new GemRenderGltfModel(new SimpleModel(configured),
                GltfPaletteLayout.ofNodes(NodeTable.ofNodes(names, parents, trs)), bounds.build(),
                GltfMorphLayout.NONE, Map.of(), source.atlas(), source.textures(), source.variants(),
                source.paintReference(), List.of());
    }

    private static int dominantJoint(MeshGeometry g, int vertex) {
        int packed = g.packedJoints(vertex);
        int best = 0;
        float bestWeight = -1;
        for (int k = 0; k < BoneAttributeCodec.INFLUENCES; k++) {
            float w = weight(g, vertex, k);
            if (w > bestWeight) {
                bestWeight = w;
                best = BoneAttributeCodec.unpackJoint(packed, k);
            }
        }
        return best;
    }

    private static float weight(MeshGeometry g, int vertex, int influence) {
        return BoneAttributeCodec.decodeWeight(BoneAttributeCodec.packNormU8(g.weightChannel(vertex, influence)));
    }

    private static void skin(MeshGeometry g, int v, Matrix4f[] palette, float[] out, int at) {
        int packed = g.packedJoints(v);
        float sum = 0;
        for (int k = 0; k < BoneAttributeCodec.INFLUENCES; k++) {
            sum += weight(g, v, k);
        }
        Matrix4f skin = new Matrix4f();
        if (sum > 0) {
            skin.zero();
            for (int k = 0; k < BoneAttributeCodec.INFLUENCES; k++) {
                float w = weight(g, v, k);
                if (w > 0) {
                    skin.fma4x3(palette[BoneAttributeCodec.unpackJoint(packed, k)], w / sum);
                }
            }
            skin.m33(1.0f);
        }
        Vector3f p = skin.transformPosition(new Vector3f(g.position(v, 0), g.position(v, 1), g.position(v, 2)));
        Vector3f n = skin.normal(new Matrix3f()).transform(new Vector3f(g.normal(v, 0), g.normal(v, 1), g.normal(v, 2)));
        if (n.lengthSquared() > 0) {
            n.normalize();
        }
        out[at] = p.x;
        out[at + 1] = p.y;
        out[at + 2] = p.z;
        out[at + 3] = n.x;
        out[at + 4] = n.y;
        out[at + 5] = n.z;
        out[at + 6] = g.texCoord(v, 0);
        out[at + 7] = g.texCoord(v, 1);
    }
}
