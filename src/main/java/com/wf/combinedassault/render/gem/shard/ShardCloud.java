package com.wf.combinedassault.render.gem.shard;

import com.wf.gemrender.direct.DirectPass;
import com.wf.gemrender.direct.DirectRenderer;
import com.wf.gemrender.direct.TextureSlots;
import com.wf.gemrender.direct.DrawLook;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import com.wf.gemrender.gltf.GemRenderGltfModel;
import com.wf.gemrender.gltf.GltfMesh;
import com.wf.gemrender.gltf.morph.GltfMorphLayout;
import com.wf.gemrender.gltf.GltfPaletteLayout;
import com.wf.gemrender.gltf.MeshGeometry;
import com.wf.gemrender.gltf.NodeTable;
import com.wf.gemrender.gltf.skin.BoneAttributeCodec;
import com.wf.gemrender.gltf.skin.SkinnedBounds;
import com.wf.gemrender.gltf.skin.VertexSkinning;
import com.wf.gemrender.texture.Paint;
import com.wf.gemrender.texture.SpriteUv;
import com.wf.gemrender.texture.VariantUv;
import dev.engine_room.flywheel.api.material.Material;
import dev.engine_room.flywheel.api.model.Mesh;
import dev.engine_room.flywheel.api.model.Model;
import dev.engine_room.flywheel.lib.model.SimpleModel;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * A glTF model at one pose broken into rigid slabs, each its own palette joint: a triangle, or two coplanar triangles
 * forming a rectangle ({@link #MAX_TRIANGLES}); front face, back face and side walls:
 * the direct path poses them like bones, with the model's paint and variants. Vertices hold the rest pose; each
 * shard's {@code lead} matrix takes them to the death pose about the shard centre, the caller's placement then
 * moves that centre.
 *
 * <p>Palette {@code k} of {@code group} = placement(shard) x lead(shard). Client, render thread for {@link #draw}.
 */
@OnlyIn(Dist.CLIENT)
public final class ShardCloud {

    public static final int MAX_TRIANGLES = 2;
    /** Palette slots per group; vertex encoding holds {@link BoneAttributeCodec#MAX_JOINTS}. */
    private static final int GROUP = 255;
    /** Corner cosine below which a triangle pair counts as a right-angled quad; coplanar above the normal dot. */
    private static final float RIGHT = 0.2f;
    private static final float COPLANAR = 0.98f;
    /** Chunk tier: mesh cells of this edge (model units) per source mesh and joint stay whole. */
    private static final float CELL = 2.5f;
    private static final int MIN_CHUNK_TRIANGLES = 30;
    /** Odds a qualifying cell stays a chunk; the rest shreds into slabs. */
    private static final float CHUNK_SHARE = 0.55f;
    /** Slab depth = {@code THICKNESS * sqrt(face area)}, clamped (model units). */
    private static final float THICKNESS = 0.25f;
    private static final float MIN_DEPTH = 0.04f;
    private static final float MAX_DEPTH = 0.12f;

    /** Receives each shard's index and writes its placement into {@code out}. */
    @FunctionalInterface
    public interface Placement {
        void place(int shard, Matrix4f out);
    }

    private record Group(GemRenderGltfModel model, int first, int count, Matrix4f[] palette, Matrix4f[] rest) {
    }

    private final List<Group> groups;
    private final Vector3f[] centre;
    private final boolean[] big;
    private final float[] extent;
    private final int[] parent;
    private final Matrix4f[] lead;
    private final int paintReference;
    private final Matrix4f scratch = new Matrix4f();

    private ShardCloud(List<Group> groups, Vector3f[] centre, boolean[] big, float[] extent, int[] parent,
                       Matrix4f[] lead, int paintReference) {
        this.groups = groups;
        this.centre = centre;
        this.big = big;
        this.extent = extent;
        this.parent = parent;
        this.lead = lead;
        this.paintReference = paintReference;
    }

    /** Frees the groups' GPU meshes; render thread. The cloud draws nothing after. */
    public void release() {
        for (Group group : groups) {
            DirectRenderer.release(group.model);
        }
        groups.clear();
    }

    public int size() {
        return centre.length;
    }

    /** Chunk-tier shard: a whole mesh cell, double-sided, no slab. */
    public boolean big(int shard) {
        return big[shard];
    }

    /** Chunk a piece breaks off ({@code -1}: not a piece). Pieces start hidden; the chunk's own geometry is theirs. */
    public int parent(int shard) {
        return parent[shard];
    }

    /** Largest distance of the shard's vertices from its centre, model units. */
    public float extent(int shard) {
        return extent[shard];
    }

    /** Shard centre at the death pose, model space. */
    public Vector3f centre(int shard) {
        return centre[shard];
    }

    /**
     * @param death   palette the vehicle was drawn with
     * @param rest    {@code model.restPalette()}
     * @param budget  most slab shards; triangles beyond {@code budget * MAX_TRIANGLES} are left out, evenly
     * @param chunks  most chunk-tier shards (cells with the most triangles win; the rest shred into slabs)
     * @return null when the model has no triangles
     */
    public static ShardCloud of(GemRenderGltfModel model, Matrix4f[] death, Matrix4f[] rest, int budget, int chunks,
                               long seed) {
        List<Source> sources = new ArrayList<>();
        Map<Mesh, Source> bySource = new IdentityHashMap<>();
        long triangles = 0;
        for (Model.ConfiguredMesh configured : model.model().meshes()) {
            if (!(configured.mesh() instanceof GltfMesh gltf)) {
                continue;
            }
            Source source = bySource.get(gltf);
            if (source == null) {
                source = new Source(gltf.geometry());
                bySource.put(gltf, source);
                sources.add(source);
                triangles += gltf.geometry().indexCount() / 3;
            }
            source.materials.add(configured.material());
        }
        if (triangles == 0) {
            return null;
        }

        List<Shard> candidates = new ArrayList<>();
        for (Source source : sources) {
            source.fragment = new boolean[source.geometry.indexCount() / 3];
            java.util.Arrays.fill(source.fragment, true);
            cells(source, rest, seed, candidates);
        }
        candidates.sort((a, b) -> Integer.compare(b.triangles.size(), a.triangles.size()));
        List<Shard> head = new ArrayList<>();
        for (int i = 0; i < Math.min(chunks, candidates.size()); i++) {
            Shard chunk = candidates.get(i);
            for (int t : chunk.triangles) {
                chunk.source.fragment[t] = false;
            }
            head.add(chunk);
        }
        int chunkCount = head.size();
        for (int c = 0; c < chunkCount; c++) {
            head.addAll(pieces(head.get(c), c, rest));
        }
        List<Shard> fragments = new ArrayList<>();
        for (Source source : sources) {
            cluster(source, fragments);
        }
        List<Shard> shards = head;
        int base = head.size();
        if (fragments.size() > budget) {
            Random random = new Random(seed);
            for (int i = 0; i < fragments.size(); i++) {
                // Reservoir: each shard kept with budget / remaining odds.
                int remaining = fragments.size() - i;
                if (random.nextInt(remaining) < budget - (shards.size() - base)) {
                    shards.add(fragments.get(i));
                }
            }
        } else {
            shards.addAll(fragments);
        }
        int[] parents = new int[shards.size()];
        for (int i = 0; i < parents.length; i++) {
            parents[i] = shards.get(i).parent;
        }

        int total = shards.size();
        Vector3f[] centre = new Vector3f[total];
        boolean[] bigs = new boolean[total];
        float[] extents = new float[total];
        Matrix4f[] lead = new Matrix4f[total];
        List<Group> groups = new ArrayList<>();
        for (int first = 0; first < total; first += GROUP) {
            int count = Math.min(GROUP, total - first);
            Map<Source, Builder> builders = new IdentityHashMap<>();
            for (int local = 0; local < count; local++) {
                Shard shard = shards.get(first + local);
                Builder builder = builders.computeIfAbsent(shard.source, s -> new Builder());
                lead[first + local] = new Matrix4f();
                centre[first + local] = new Vector3f();
                bigs[first + local] = shard.big;
                extents[first + local] = builder.add(shard, local, rest, death, centre[first + local],
                        lead[first + local]);
            }
            groups.add(group(model, first, count, builders));
        }
        return new ShardCloud(groups, centre, bigs, extents, parents, lead, model.paintReference());
    }

    /** {@code placement} per shard, then every group drawn at {@code pose}. */
    public void draw(Placement placement, Matrix4f pose, int light, int argb, VariantUv variant, Paint paint) {
        Matrix4f place = scratch;
        for (Group group : groups) {
            for (int local = 0; local < group.count; local++) {
                int shard = group.first + local;
                placement.place(shard, place.identity());
                group.palette[local].set(place).mul(lead[shard]);
            }
            DirectRenderer.submitPalette(group.model, group.palette, null, pose, light, OverlayTexture.NO_OVERLAY, argb,
                    DirectPass.LEVEL, variant, TextureSlots.NONE, DrawLook.BODY, paint, paintReference, group.rest);
        }
    }

    private static Group group(GemRenderGltfModel source, int first, int count, Map<Source, Builder> builders) {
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
        GltfPaletteLayout layout = GltfPaletteLayout.ofNodes(NodeTable.ofNodes(names, parents, trs));

        SkinnedBounds.Builder bounds = new SkinnedBounds.Builder();
        List<Model.ConfiguredMesh> configured = new ArrayList<>();
        for (Map.Entry<Source, Builder> entry : builders.entrySet()) {
            Builder builder = entry.getValue();
            MeshGeometry geometry = builder.geometry();
            bounds.add(geometry.positions(), geometry.vertexCount(), builder.skinning());
            GltfMesh mesh = new GltfMesh(geometry);
            for (Material material : entry.getKey().materials) {
                configured.add(new Model.ConfiguredMesh(material, mesh));
            }
        }
        GemRenderGltfModel model = new GemRenderGltfModel(new SimpleModel(configured), layout, bounds.build(),
                GltfMorphLayout.NONE, Map.of(), source.atlas(), source.textures(), source.variants(),
                source.paintReference(), List.of());
        return new Group(model, first, count, model.newPalette(), model.newPalette());
    }

    private static void cluster(Source source, List<Shard> out) {
        MeshGeometry g = source.geometry;
        int tris = g.indexCount() / 3;
        for (int t = 0; t < tris; t++) {
            if (!source.fragment[t]) {
                continue;
            }
            Shard shard = new Shard(source);
            shard.triangles.add(t);
            if (t + 1 < tris && source.fragment[t + 1] && rectangle(g, t, t + 1)) {
                shard.triangles.add(++t);
            }
            out.add(shard);
        }
    }

    /** Rest-pose centroid of triangle {@code t}. */
    private static Vector3f centroid(MeshGeometry g, int t, Matrix4f[] rest) {
        Vector3f c = new Vector3f();
        for (int k = 0; k < 3; k++) {
            int v = g.index(t * 3 + k);
            c.add(g.position(v, 0), g.position(v, 1), g.position(v, 2));
        }
        return rest[dominantJoint(g, g.index(t * 3))].transformPosition(c.div(3));
    }

    /** The chunk's triangles split by octant about their mean: medium shells that replace it when it breaks. */
    private static List<Shard> pieces(Shard chunk, int parent, Matrix4f[] rest) {
        MeshGeometry g = chunk.source.geometry;
        List<Vector3f> centres = new ArrayList<>();
        Vector3f mean = new Vector3f();
        for (int t : chunk.triangles) {
            Vector3f c = centroid(g, t, rest);
            centres.add(c);
            mean.add(c);
        }
        mean.div(centres.size());
        Shard[] octants = new Shard[8];
        for (int i = 0; i < centres.size(); i++) {
            Vector3f c = centres.get(i);
            int octant = (c.x > mean.x ? 1 : 0) | (c.y > mean.y ? 2 : 0) | (c.z > mean.z ? 4 : 0);
            if (octants[octant] == null) {
                octants[octant] = new Shard(chunk.source);
                octants[octant].big = true;
                octants[octant].parent = parent;
            }
            octants[octant].triangles.add(chunk.triangles.get(i));
        }
        List<Shard> out = new ArrayList<>();
        for (Shard piece : octants) {
            if (piece != null) {
                out.add(piece);
            }
        }
        return out;
    }

    /**
     * Triangles bucketed by (dominant joint, rest-pose cell): a cell with {@link #MIN_CHUNK_TRIANGLES}+ triangles
     * stays whole with odds {@link #CHUNK_SHARE} (seeded per cell). Candidates only; {@code fragment} untouched.
     */
    private static void cells(Source source, Matrix4f[] rest, long seed, List<Shard> out) {
        MeshGeometry g = source.geometry;
        int tris = g.indexCount() / 3;
        Map<Long, Shard> byCell = new java.util.HashMap<>();
        Vector3f c = new Vector3f();
        for (int t = 0; t < tris; t++) {
            int joint = dominantJoint(g, g.index(t * 3));
            c.zero();
            for (int k = 0; k < 3; k++) {
                int v = g.index(t * 3 + k);
                c.add(g.position(v, 0), g.position(v, 1), g.position(v, 2));
            }
            rest[joint].transformPosition(c.div(3));
            long key = ((long) joint * 73856093L) ^ ((long) Math.floor(c.x / CELL) * 19349663L)
                    ^ ((long) Math.floor(c.y / CELL) * 83492791L) ^ ((long) Math.floor(c.z / CELL) * 2654435761L);
            Shard cell = byCell.computeIfAbsent(key, k -> {
                Shard shard = new Shard(source);
                shard.big = true;
                return shard;
            });
            cell.triangles.add(t);
        }
        for (Map.Entry<Long, Shard> entry : byCell.entrySet()) {
            Shard cell = entry.getValue();
            if (cell.triangles.size() >= MIN_CHUNK_TRIANGLES
                    && new Random(entry.getKey() ^ seed).nextFloat() < CHUNK_SHARE) {
                out.add(cell);
            }
        }
    }

    /** Triangles {@code a}, {@code b} share an edge, are coplanar, and together make a right-angled quad. */
    private static boolean rectangle(MeshGeometry g, int a, int b) {
        Vector3f[] pa = corners(g, a), pb = corners(g, b);
        int[] shared = new int[2];
        int[] sharedB = new int[2];
        int n = 0;
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                if (pa[i].distanceSquared(pb[j]) < 1e-8f) {
                    if (n == 2) {
                        return false;
                    }
                    shared[n] = i;
                    sharedB[n++] = j;
                }
            }
        }
        if (n != 2 || shared[0] == shared[1] || sharedB[0] == sharedB[1]) {
            return false;
        }
        Vector3f p = pa[shared[0]], q = pa[shared[1]];
        Vector3f r = pa[3 - shared[0] - shared[1]], s = pb[3 - sharedB[0] - sharedB[1]];
        Vector3f na = new Vector3f(pa[1]).sub(pa[0]).cross(new Vector3f(pa[2]).sub(pa[0]));
        Vector3f nb = new Vector3f(pb[1]).sub(pb[0]).cross(new Vector3f(pb[2]).sub(pb[0]));
        if (na.lengthSquared() < 1e-12f || nb.lengthSquared() < 1e-12f || na.normalize().dot(nb.normalize()) < COPLANAR) {
            return false;
        }
        Vector3f[] ring = {p, r, q, s};
        for (int i = 0; i < 4; i++) {
            Vector3f u = new Vector3f(ring[(i + 3) % 4]).sub(ring[i]);
            Vector3f v = new Vector3f(ring[(i + 1) % 4]).sub(ring[i]);
            float lengths = u.length() * v.length();
            if (lengths < 1e-8f || Math.abs(u.dot(v)) > RIGHT * lengths) {
                return false;
            }
        }
        return true;
    }

    private static Vector3f[] corners(MeshGeometry g, int t) {
        Vector3f[] out = new Vector3f[3];
        for (int k = 0; k < 3; k++) {
            int v = g.index(t * 3 + k);
            out[k] = new Vector3f(g.position(v, 0), g.position(v, 1), g.position(v, 2));
        }
        return out;
    }

    private static final class Source {
        final MeshGeometry geometry;
        final List<Material> materials = new ArrayList<>();
        boolean[] fragment;

        Source(MeshGeometry geometry) {
            this.geometry = geometry;
        }
    }

    private static final class Shard {
        final Source source;
        final List<Integer> triangles = new ArrayList<>(MAX_TRIANGLES);
        boolean big;
        int parent = -1;

        Shard(Source source) {
            this.source = source;
        }
    }

    /** Vertex streams of the shards of one source mesh in one group. */
    private static final class Builder {
        private final List<float[]> vertices = new ArrayList<>();
        private final List<Integer> slots = new ArrayList<>();

        /** @return largest vertex distance from the shard centre at the death pose */
        float add(Shard shard, int slot, Matrix4f[] rest, Matrix4f[] death, Vector3f centreOut, Matrix4f leadOut) {
            MeshGeometry g = shard.source.geometry;
            int dominant = dominantJoint(g, g.index(shard.triangles.get(0) * 3));
            leadOut.set(death[dominant]).mul(new Matrix4f(rest[dominant]).invert());

            Vector3f deathSum = new Vector3f();
            Vector3f p = new Vector3f();
            List<float[][]> front = new ArrayList<>();
            List<Vector3f> points = new ArrayList<>();
            for (int t : shard.triangles) {
                float[][] tri = new float[3][];
                for (int k = 0; k < 3; k++) {
                    tri[k] = skin(g, g.index(t * 3 + k), rest);
                    leadOut.transformPosition(p.set(tri[k][0], tri[k][1], tri[k][2]));
                    deathSum.add(p);
                    points.add(new Vector3f(p));
                }
                front.add(tri);
            }
            centreOut.set(deathSum).div(points.size());
            float extent = 0;
            for (Vector3f point : points) {
                extent = Math.max(extent, point.distance(centreOut));
            }
            // Lead: rest -> death pose, shifted so the shard centre is the origin placement acts on.
            leadOut.translateLocal(-centreOut.x, -centreOut.y, -centreOut.z);
            int before = vertices.size();
            if (shard.big) {
                twoSided(front, vertices);
            } else {
                slab(front, vertices);
            }
            for (int i = before; i < vertices.size(); i++) {
                slots.add(slot);
            }
            return extent;
        }

        MeshGeometry geometry() {
            int n = vertices.size();
            float[] positions = new float[n * 3];
            float[] normals = new float[n * 3];
            float[] uvs = new float[n * 2];
            int[] indices = new int[n];
            for (int i = 0; i < n; i++) {
                float[] v = vertices.get(i);
                System.arraycopy(v, 0, positions, i * 3, 3);
                System.arraycopy(v, 3, normals, i * 3, 3);
                System.arraycopy(v, 6, uvs, i * 2, 2);
                indices[i] = i;
            }
            return MeshGeometry.of(positions, normals, uvs, indices, skinning(), SpriteUv.IDENTITY, 0);
        }

        VertexSkinning skinning() {
            int n = vertices.size();
            int[] jointSlots = new int[n * 4];
            float[] weights = new float[n * 4];
            for (int i = 0; i < n; i++) {
                int slot = slots.get(i);
                for (int k = 0; k < 4; k++) {
                    jointSlots[i * 4 + k] = slot;
                }
                weights[i * 4] = 1.0f;
            }
            return VertexSkinning.weighted(n, jointSlots, weights);
        }
    }

    /**
     * Front triangles as given, a back face {@code depth} behind them (reversed), and a wall on each boundary edge
     * (an edge owned by one triangle). Behind = against the first triangle's winding normal.
     */
    private static void slab(List<float[][]> front, List<float[]> out) {
        float[][] first = front.get(0);
        Vector3f n = new Vector3f(first[1][0] - first[0][0], first[1][1] - first[0][1], first[1][2] - first[0][2])
                .cross(first[2][0] - first[0][0], first[2][1] - first[0][1], first[2][2] - first[0][2]);
        float area = 0;
        for (float[][] tri : front) {
            area += 0.5f * new Vector3f(tri[1][0] - tri[0][0], tri[1][1] - tri[0][1], tri[1][2] - tri[0][2])
                    .cross(tri[2][0] - tri[0][0], tri[2][1] - tri[0][1], tri[2][2] - tri[0][2]).length();
        }
        if (n.lengthSquared() < 1e-12f) {
            for (float[][] tri : front) {
                for (float[] v : tri) {
                    out.add(v);
                }
            }
            return;
        }
        n.normalize();
        float depth = Math.max(MIN_DEPTH, Math.min(MAX_DEPTH, THICKNESS * (float) Math.sqrt(area)));
        Vector3f back = new Vector3f(n).mul(-depth);
        for (float[][] tri : front) {
            for (float[] v : tri) {
                out.add(v);
            }
        }
        for (float[][] tri : front) {
            out.add(moved(tri[0], back, n, -1));
            out.add(moved(tri[2], back, n, -1));
            out.add(moved(tri[1], back, n, -1));
        }
        Map<Long, Integer> owners = new java.util.HashMap<>();
        for (float[][] tri : front) {
            for (int k = 0; k < 3; k++) {
                owners.merge(edge(tri[k], tri[(k + 1) % 3]), 1, Integer::sum);
            }
        }
        for (float[][] tri : front) {
            for (int k = 0; k < 3; k++) {
                float[] a = tri[k], b = tri[(k + 1) % 3];
                if (owners.get(edge(a, b)) != 1) {
                    continue;
                }
                Vector3f wall = new Vector3f(b[0] - a[0], b[1] - a[1], b[2] - a[2]).cross(n);
                if (wall.lengthSquared() < 1e-12f) {
                    continue;
                }
                wall.normalize();
                float[] pa = withNormal(a, wall), pb = withNormal(b, wall);
                float[] pa2 = moved(pa, back, wall, 0), pb2 = moved(pb, back, wall, 0);
                out.add(pa);
                out.add(pa2);
                out.add(pb);
                out.add(pb);
                out.add(pa2);
                out.add(pb2);
            }
        }
    }

    /** Undirected edge key of two vertices by position, 1/1000 block grid. */
    private static long edge(float[] a, float[] b) {
        long ka = key(a), kb = key(b);
        return ka < kb ? ka * 31 + kb : kb * 31 + ka;
    }

    private static long key(float[] v) {
        long x = Math.round(v[0] * 1000), y = Math.round(v[1] * 1000), z = Math.round(v[2] * 1000);
        return (x * 73856093L) ^ (y * 19349663L) ^ (z * 83492791L);
    }

    private static float[] withNormal(float[] v, Vector3f n) {
        float[] out = v.clone();
        out[3] = n.x;
        out[4] = n.y;
        out[5] = n.z;
        return out;
    }

    /** {@code v} shifted by {@code offset}; normal = {@code sign * n} (0 keeps its own). */
    private static float[] moved(float[] v, Vector3f offset, Vector3f n, int sign) {
        float[] out = v.clone();
        out[0] += offset.x;
        out[1] += offset.y;
        out[2] += offset.z;
        if (sign != 0) {
            out[3] = n.x * sign;
            out[4] = n.y * sign;
            out[5] = n.z * sign;
        }
        return out;
    }

    /** Front triangles plus the same reversed with flipped normals: a shell seen from either side. */
    private static void twoSided(List<float[][]> front, List<float[]> out) {
        for (float[][] tri : front) {
            for (float[] v : tri) {
                out.add(v);
            }
        }
        for (float[][] tri : front) {
            for (int k : new int[]{0, 2, 1}) {
                float[] v = tri[k].clone();
                v[3] = -v[3];
                v[4] = -v[4];
                v[5] = -v[5];
                out.add(v);
            }
        }
    }

    private static int dominantJoint(MeshGeometry g, int vertex) {
        int packed = g.packedJoints(vertex);
        int best = BoneAttributeCodec.unpackJoint(packed, 0);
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

    /** {@code {x, y, z, nx, ny, nz, u, v}} of vertex {@code v} skinned by {@code palette}. */
    private static float[] skin(MeshGeometry g, int v, Matrix4f[] palette) {
        int packed = g.packedJoints(v);
        float sum = 0;
        for (int k = 0; k < BoneAttributeCodec.INFLUENCES; k++) {
            sum += weight(g, v, k);
        }
        Matrix4f skin = new Matrix4f();
        if (sum <= 0) {
            skin.identity();
        } else {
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
        return new float[]{p.x, p.y, p.z, n.x, n.y, n.z, g.texCoord(v, 0), g.texCoord(v, 1)};
    }
}
