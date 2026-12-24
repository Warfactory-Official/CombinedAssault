package com.wf.combinedassault.rail.client;

import com.wf.combinedassault.rail.geom.TrackPath;
import com.wf.combinedassault.rail.geom.TrackSample;
import com.wf.gemrender.direct.StaticMesh;
import com.wf.gemrender.direct.TextureSlots;
import com.wf.gemrender.gltf.GemRenderGltfModel;
import com.wf.wflib.platform.ids.Ids;
import net.minecraft.resources.ResourceLocation;
import org.joml.Vector3f;

import java.util.function.DoublePredicate;

/** Rails and sleepers of one stretch, relative to {@link #origin}. */
final class TrackMesh {

    private static final double GAUGE = 1.435;
    private static final double SLEEPER_GAP = 0.6;
    private static final float SLEEPER_TOP = 0.2F;
    private static final float RAIL_TOP = 0.36F;
    private static final float HEAD = 0.036F;
    /** Rail from the centre line. */
    static final float RAIL = (float) GAUGE / 2 + HEAD;
    private static final double STEP = 1;
    private static final ResourceLocation STEEL = Ids.of("minecraft", "textures/block/iron_block.png");
    private static final ResourceLocation CONCRETE = Ids.of("minecraft", "textures/block/andesite.png");
    private static final ResourceLocation WEBBING = Ids.of("minecraft", "textures/block/white_wool.png");
    static final TextureSlots SLOTS = slot -> switch (slot) {
        case "steel" -> STEEL;
        case "webbing" -> WEBBING;
        default -> CONCRETE;
    };
    private static final int POLISHED = 0xFFC9CDD2;
    private static final int RUST = 0xFF7A5642;
    private static final int SLEEPER = 0xFFD8D4CC;

    final GemRenderGltfModel model;
    final double x;
    final double y;
    final double z;

    TrackMesh(GemRenderGltfModel model, TrackSample origin) {
        this.model = model;
        this.x = origin.x;
        this.y = origin.y;
        this.z = origin.z;
    }

    /**
     * @param gone   chainages without track
     * @param blades how much of the left and right rail from the start, then from the end, belongs to a switch
     * @return null when nothing is left of the stretch
     */
    static TrackMesh bake(TrackPath path, double from, double to, DoublePredicate gone, double[] blades) {
        TrackSample origin = new TrackSample();
        path.sample((from + to) / 2, origin);
        StaticMesh.Builder mesh = StaticMesh.builder("track");
        TrackSample s = new TrackSample();
        boolean any = false;
        mesh.section("concrete", StaticMesh.Alpha.OPAQUE, false);
        for (long i = (long) Math.ceil(from / SLEEPER_GAP - 0.5); (i + 0.5) * SLEEPER_GAP < to; i++) {
            double at = (i + 0.5) * SLEEPER_GAP;
            if (!gone.test(at)) {
                path.sample(at, s);
                sleeper(mesh, new Frame(s, origin));
                any = true;
            }
        }
        mesh.section("steel", StaticMesh.Alpha.OPAQUE, false);
        int steps = Math.max(1, (int) Math.ceil((to - from) / STEP));
        path.sample(from, s);
        Frame a = new Frame(s, origin);
        for (int i = 0; i < steps; i++) {
            double end = from + (to - from) * (i + 1) / steps;
            path.sample(end, s);
            Frame b = new Frame(s, origin);
            if (!gone.test(from + (to - from) * (i + 0.5) / steps)) {
                double start = from + (to - from) * i / steps;
                for (int side = 0; side < 2; side++) {
                    double low = Math.max(start, blades[side]);
                    double high = Math.min(end, path.length() - blades[2 + side]);
                    if (low < high) {
                        rail(mesh, POLISHED, low == start ? a : frame(path, low, origin), high == end ? b : frame(path, high, origin),
                                side == 0 ? -RAIL : RAIL);
                    }
                }
                any = true;
            }
            a = b;
        }
        return any ? new TrackMesh(mesh.build(), origin) : null;
    }

    private static Frame frame(TrackPath path, double at, TrackSample origin) {
        TrackSample s = new TrackSample();
        path.sample(at, s);
        return new Frame(s, origin);
    }

    /** Axes at one chainage: along, right, up. */
    static final class Frame {
        final Vector3f at;
        final Vector3f along;
        final Vector3f right;
        final Vector3f up;

        Frame(TrackSample s, TrackSample origin) {
            at = new Vector3f((float) (s.x - origin.x), (float) (s.y - origin.y), (float) (s.z - origin.z));
            double flat = Math.sqrt(1 - s.grade * s.grade);
            along = new Vector3f((float) (Math.cos(s.heading) * flat), (float) s.grade, (float) (Math.sin(s.heading) * flat));
            right = new Vector3f((float) -Math.sin(s.heading), 0, (float) Math.cos(s.heading));
            up = new Vector3f(right).cross(along);
        }

        Vector3f point(float forward, float side, float height) {
            return new Vector3f(at).fma(forward, along).fma(side, right).fma(height, up);
        }
    }

    private static void sleeper(StaticMesh.Builder mesh, Frame f) {
        Vector3f[] p = new Vector3f[8];
        for (int i = 0; i < 8; i++) {
            boolean top = (i & 4) != 0;
            p[i] = f.point((i & 1) == 0 ? -0.13F : 0.13F, (i & 2) == 0 ? -1.2F : 1.2F, top ? SLEEPER_TOP : 0);
        }
        Vector3f back = new Vector3f(f.along).negate();
        Vector3f left = new Vector3f(f.right).negate();
        quad(mesh, SLEEPER, f.up, 2.4F, 0.26F, p[4], p[6], p[7], p[5]);
        quad(mesh, SLEEPER, f.along, 2.4F, SLEEPER_TOP, p[1], p[5], p[7], p[3]);
        quad(mesh, SLEEPER, back, 2.4F, SLEEPER_TOP, p[0], p[2], p[6], p[4]);
        quad(mesh, SLEEPER, f.right, 0.26F, SLEEPER_TOP, p[2], p[3], p[7], p[6]);
        quad(mesh, SLEEPER, left, 0.26F, SLEEPER_TOP, p[0], p[4], p[5], p[1]);
    }

    static void rail(StaticMesh.Builder mesh, int top, Frame a, Frame b, float side) {
        float length = a.at.distance(b.at);
        strip(mesh, top, a.up, a, b, length, side - HEAD, RAIL_TOP, side + HEAD, RAIL_TOP);
        strip(mesh, RUST, a.right, a, b, length, side + HEAD, RAIL_TOP, side + HEAD, SLEEPER_TOP);
        strip(mesh, RUST, new Vector3f(a.right).negate(), a, b, length, side - HEAD, SLEEPER_TOP, side - HEAD, RAIL_TOP);
    }

    private static void strip(StaticMesh.Builder mesh, int argb, Vector3f normal, Frame a, Frame b, float length,
                              float side0, float height0, float side1, float height1) {
        quad(mesh, argb, normal, Math.abs(side1 - side0) + Math.abs(height1 - height0), length, a.point(0, side0, height0),
                a.point(0, side1, height1), b.point(0, side1, height1), b.point(0, side0, height0));
    }

    static void quad(StaticMesh.Builder mesh, int argb, Vector3f n, float width, float height, Vector3f... p) {
        Vector3f face = new Vector3f(p[1]).sub(p[0]).cross(new Vector3f(p[2]).sub(p[0]));
        boolean flip = face.dot(n) < 0;
        int first = -1;
        for (int i = 0; i < 4; i++) {
            int k = flip ? 3 - i : i;
            int index = mesh.vertex(p[k].x, p[k].y, p[k].z, k == 1 || k == 2 ? width : 0, k >= 2 ? height : 0, n.x, n.y, n.z, argb);
            first = i == 0 ? index : first;
        }
        mesh.quad(first, first + 1, first + 2, first + 3);
    }
}
