package com.wf.combinedassault.render.gem;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import com.wf.combinedassault.cargo.fill.CargoHeap;
import com.wf.combinedassault.cargo.fill.CargoSummary;
import com.wf.combinedassault.render.item.ItemMesh;
import dev.engine_room.flywheel.api.model.Model;
import dev.engine_room.flywheel.api.vertex.MutableVertexList;
import dev.engine_room.flywheel.lib.material.CutoutShaders;
import dev.engine_room.flywheel.lib.material.SimpleMaterial;
import dev.engine_room.flywheel.lib.model.QuadMesh;
import dev.engine_room.flywheel.lib.model.SingleMeshModel;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemDisplayContext;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.joml.Vector4fc;
import com.mojang.blaze3d.vertex.PoseStack;

import java.util.ArrayList;
import java.util.List;

/** All items of one {@code cargo_fill} box as one mesh, box frame of {@link CargoHeap}. */
@OnlyIn(Dist.CLIENT)
final class CargoFillMesh implements QuadMesh {

    /** Equal by model and tints: some models bake new quads on every call. A reload bakes new models. */
    private record Look(BakedModel model, List<ItemMesh.Tinted> quads, List<Integer> tints, int share) {

        @Override
        public boolean equals(Object other) {
            return other instanceof Look look && look.model == model && look.share == share && look.tints.equals(tints);
        }

        @Override
        public int hashCode() {
            return 31 * (31 * System.identityHashCode(model) + tints.hashCode()) + share;
        }
    }

    private record Key(Vector3f size, int level, List<Look> looks) {
    }

    /** Weak: a mesh lives as long as a visual draws it. */
    private static final Cache<Key, Model> MODELS = CacheBuilder.newBuilder().weakValues().build();
    /** x y z, nx ny nz, u v, r g b. */
    private static final int STRIDE = 11;
    /** Ints of one vertex in a {@link BakedQuad}. */
    private static final int BAKED = 8;
    private static final float CUBE_ASPECT = 0.75f;
    /** Depth over width below this: a sprite, laid on its back. */
    private static final float SPRITE_DEPTH = 0.25f;
    private static final float FILLER_SHADE = 0.6f;

    /** One item's quads about its middle, size 1 on every axis; {@code dims} what that 1 was. */
    private record Unit(float[] data, Vector3f dims, CargoHeap.Shape shape, float fillerU, float fillerV, int fillerRgb) {
    }

    private final float[] data;
    private final Vector4fc sphere;

    /** Box centre at the model origin. */
    static Model of(Vector3f size, CargoSummary summary, ClientLevel level) {
        List<Look> looks = new ArrayList<>();
        for (CargoSummary.Kind kind : summary.kinds()) {
            ItemMesh.Look look = ItemMesh.look(kind.item(), level);
            looks.add(new Look(look.model(), look.quads(), look.quads().stream().map(ItemMesh.Tinted::rgb).toList(), kind.share()));
        }
        Key key = new Key(new Vector3f(size), summary.level(), looks);
        Model model = MODELS.getIfPresent(key);
        if (model == null) {
            model = new SingleMeshModel(new CargoFillMesh(key),
                    SimpleMaterial.builder().texture(InventoryMenu.BLOCK_ATLAS).cutout(CutoutShaders.ONE_TENTH)
                            .backfaceCulling(false).mipmap(false).build());
            MODELS.put(key, model);
        }
        return model;
    }

    private static Unit unit(Look look) {
        PoseStack pose = new PoseStack();
        look.model.applyTransform(ItemDisplayContext.GROUND, pose, false);
        Matrix4f ground = pose.last().pose();
        List<ItemMesh.Tinted> quads = look.quads;
        Vector3f[] points = new Vector3f[quads.size() * 4];
        Vector3f min = new Vector3f(Float.MAX_VALUE), max = new Vector3f(-Float.MAX_VALUE);
        for (int q = 0; q < quads.size(); q++) {
            int[] baked = quads.get(q).quad().getVertices();
            for (int i = 0; i < 4; i++) {
                Vector3f p = ground.transformPosition(Float.intBitsToFloat(baked[i * BAKED]),
                        Float.intBitsToFloat(baked[i * BAKED + 1]), Float.intBitsToFloat(baked[i * BAKED + 2]), new Vector3f());
                points[q * 4 + i] = p;
                min.min(p);
                max.max(p);
            }
        }
        Vector3f dims = max.sub(min, new Vector3f());
        float wide = Math.max(dims.x, dims.y);
        boolean sprite = dims.z < SPRITE_DEPTH * wide;
        float largest = Math.max(wide, dims.z);
        boolean cube = !sprite && Math.min(dims.x, Math.min(dims.y, dims.z)) >= CUBE_ASPECT * largest;
        Vector3f middle = min.add(max, new Vector3f()).mul(0.5f);
        for (Vector3f p : points) {
            p.sub(middle);
            if (sprite) {
                p.set(p.x, p.z, -p.y);
            }
        }
        if (sprite) {
            dims.set(dims.x, dims.z, dims.y);
        }
        float[] data = new float[points.length * STRIDE];
        Vector3f normal = new Vector3f(), edge = new Vector3f();
        int at = 0;
        for (int q = 0; q < quads.size(); q++) {
            ItemMesh.Tinted tinted = quads.get(q);
            int[] baked = tinted.quad().getVertices();
            for (int i = 0; i < 4; i++) {
                points[q * 4 + i].div(dims);
            }
            points[q * 4 + 2].sub(points[q * 4], normal).cross(points[q * 4 + 3].sub(points[q * 4 + 1], edge));
            if (normal.lengthSquared() > 0) {
                normal.normalize();
            }
            for (int i = 0; i < 4; i++) {
                Vector3f p = points[q * 4 + i];
                at = vertex(data, at, p.x, p.y, p.z, normal, Float.intBitsToFloat(baked[i * BAKED + 4]),
                        Float.intBitsToFloat(baked[i * BAKED + 5]), tinted.rgb(), 1);
            }
        }
        // Solid colour under strewn items: the opaque pixel of the first quad's sprite nearest its middle.
        ItemMesh.Tinted first = quads.getFirst();
        TextureAtlasSprite texture = first.quad().getSprite();
        int w = texture.contents().width(), h = texture.contents().height();
        int bestX = w / 2, bestY = h / 2, best = Integer.MAX_VALUE;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int far = (2 * x - w) * (2 * x - w) + (2 * y - h) * (2 * y - h);
                if (far < best && (texture.getPixelRGBA(0, x, y) >>> 24) > 200) {
                    best = far;
                    bestX = x;
                    bestY = y;
                }
            }
        }
        float footprint = Math.max(dims.x, dims.z);
        return new Unit(data, dims, new CargoHeap.Shape(cube, dims.x / footprint, dims.z / footprint),
                texture.getU((bestX + 0.5f) / w), texture.getV((bestY + 0.5f) / h), first.rgb());
    }

    private static int vertex(float[] data, int at, float x, float y, float z, Vector3f normal, float u, float v,
                              int rgb, float shade) {
        data[at++] = x;
        data[at++] = y;
        data[at++] = z;
        data[at++] = normal.x;
        data[at++] = normal.y;
        data[at++] = normal.z;
        data[at++] = u;
        data[at++] = v;
        data[at++] = (rgb >> 16 & 255) / 255f * shade;
        data[at++] = (rgb >> 8 & 255) / 255f * shade;
        data[at++] = (rgb & 255) / 255f * shade;
        return at;
    }

    private CargoFillMesh(Key key) {
        List<Unit> units = key.looks.stream().map(CargoFillMesh::unit).toList();
        List<CargoHeap.Piece> pieces = CargoHeap.lay(key.size, key.level,
                units.stream().map(Unit::shape).toArray(CargoHeap.Shape[]::new),
                key.looks.stream().mapToInt(Look::share).toArray());
        float[] out = new float[4096];
        int at = 0;
        Vector3f p = new Vector3f(), n = new Vector3f();
        for (CargoHeap.Piece piece : pieces) {
            Unit unit = units.get(piece.kind());
            float[] source = piece.filler() ? filler(unit) : unit.data;
            if (at + source.length > out.length) {
                out = java.util.Arrays.copyOf(out, Math.max(out.length * 2, at + source.length));
            }
            Matrix3f turn = piece.turn();
            float y = piece.y() - key.size.y / 2;
            for (int quad = 0; quad < source.length; quad += 4 * STRIDE) {
                // Undersides are never seen.
                turn.transform(n.set(source[quad + 3] / piece.w(), source[quad + 4] / piece.h(), source[quad + 5] / piece.d()));
                if (n.lengthSquared() > 0 && n.normalize().y < -0.7f) {
                    continue;
                }
                for (int from = quad; from < quad + 4 * STRIDE; from += STRIDE) {
                    turn.transform(p.set(source[from] * piece.w(), source[from + 1] * piece.h(), source[from + 2] * piece.d()));
                    out[at++] = p.x + piece.x();
                    out[at++] = p.y + y;
                    out[at++] = p.z + piece.z();
                    out[at++] = n.x;
                    out[at++] = n.y;
                    out[at++] = n.z;
                    System.arraycopy(source, from + 6, out, at, 5);
                    at += 5;
                }
            }
        }
        data = java.util.Arrays.copyOf(out, at);
        sphere = new Vector4f(0, 0, 0, key.size.length() / 2);
    }

    /** Unit box without its floor. */
    private static float[] filler(Unit unit) {
        float[][][] faces = {
                {{-1, 1, -1}, {-1, 1, 1}, {1, 1, 1}, {1, 1, -1}, {0, 1, 0}},
                {{-1, 1, 1}, {-1, -1, 1}, {1, -1, 1}, {1, 1, 1}, {0, 0, 1}},
                {{1, 1, -1}, {1, -1, -1}, {-1, -1, -1}, {-1, 1, -1}, {0, 0, -1}},
                {{1, 1, 1}, {1, -1, 1}, {1, -1, -1}, {1, 1, -1}, {1, 0, 0}},
                {{-1, 1, -1}, {-1, -1, -1}, {-1, -1, 1}, {-1, 1, 1}, {-1, 0, 0}}};
        float[] out = new float[faces.length * 4 * STRIDE];
        Vector3f normal = new Vector3f();
        int at = 0;
        for (float[][] face : faces) {
            normal.set(face[4][0], face[4][1], face[4][2]);
            for (int i = 0; i < 4; i++) {
                at = vertex(out, at, face[i][0] / 2, face[i][1] / 2, face[i][2] / 2, normal, unit.fillerU, unit.fillerV,
                        unit.fillerRgb, FILLER_SHADE);
            }
        }
        return out;
    }

    @Override
    public int vertexCount() {
        return data.length / STRIDE;
    }

    @Override
    public void write(MutableVertexList to) {
        for (int i = 0, at = 0; i < vertexCount(); i++, at += STRIDE) {
            to.x(i, data[at]);
            to.y(i, data[at + 1]);
            to.z(i, data[at + 2]);
            to.normalX(i, data[at + 3]);
            to.normalY(i, data[at + 4]);
            to.normalZ(i, data[at + 5]);
            to.u(i, data[at + 6]);
            to.v(i, data[at + 7]);
            to.r(i, data[at + 8]);
            to.g(i, data[at + 9]);
            to.b(i, data[at + 10]);
            to.a(i, 1);
            to.overlay(i, OverlayTexture.NO_OVERLAY);
            to.light(i, 0);
        }
    }

    @Override
    public Vector4fc boundingSphere() {
        return sphere;
    }
}
