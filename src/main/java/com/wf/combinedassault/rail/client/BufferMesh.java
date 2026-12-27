package com.wf.combinedassault.rail.client;

import com.wf.combinedassault.rail.client.TrackMesh.Frame;
import com.wf.combinedassault.rail.geom.TrackSample;
import com.wf.combinedassault.rail.map.Pose;
import com.wf.gemrender.direct.StaticMesh;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/** Buffer stop past the end of the track; its rams meet a car's buffers (tools/internal/model_rail.py draw_gear). */
final class BufferMesh {

    private static final float RAIL = 0.755F;
    private static final float RAIL_TOP = 0.36F;
    private static final float RAM = 0.875F;
    private static final float RAM_HEIGHT = 1.06F;
    private static final float BEAM_FRONT = 0.62F;
    private static final int ROUND = 12;

    private static final int SLEEPER = 0xFFD8D4CC;
    private static final int RUST = 0xFF7A5642;
    private static final int FRAME = 0xFF565C5A;
    private static final int DARK = 0xFF34383A;
    private static final int STEEL = 0xFFB4B9BD;
    private static final int RED = 0xFFB5322A;
    private static final int WHITE = 0xFFE6E3DA;
    private static final int LAMP = 0xFFFF4A36;

    private BufferMesh() {
    }

    /** Of one part; {@code foot}: height sleepers start at. */
    private interface Shape {
        void add(StaticMesh.Builder mesh, Frame f, float foot);
    }

    /** What stays in one piece when a train runs it down. Corners: along the track, up, right. */
    record Part(String slot, Vector3f low, Vector3f high, Shape shape) {

        Vector3f middle() {
            return new Vector3f(low).add(high).mul(0.5F);
        }

        Vector3f half() {
            return new Vector3f(high).sub(low).mul(0.5F);
        }
    }

    static final List<Part> PARTS = parts();

    private static List<Part> parts() {
        List<Part> parts = new ArrayList<>();
        for (float at : new float[] {0.3F, 1.05F, 1.8F}) {
            parts.add(new Part("concrete", new Vector3f(at - 0.13F, 0, -1.2F), new Vector3f(at + 0.13F, 0.2F, 1.2F),
                    (mesh, f, foot) -> box(mesh, SLEEPER, f, at - 0.13F, at + 0.13F, -1.2F, 1.2F, foot, 0.2F)));
        }
        for (int side = -1; side <= 1; side += 2) {
            float rail = side * RAIL, ram = side * RAM;
            parts.add(new Part("steel", new Vector3f(0, 0.19F, rail - 0.1F), new Vector3f(2.1F, RAIL_TOP + 0.05F, rail + 0.1F), (mesh, f, foot) -> {
                box(mesh, RUST, f, 0, 2.1F, rail - 0.036F, rail + 0.036F, 0.19F, RAIL_TOP);
                box(mesh, DARK, f, 0.62F, 1.08F, rail - 0.1F, rail + 0.1F, 0.19F, RAIL_TOP + 0.05F);
                box(mesh, DARK, f, 1.62F, 2.0F, rail - 0.1F, rail + 0.1F, 0.19F, RAIL_TOP + 0.05F);
            }));
            parts.add(new Part("steel", new Vector3f(0.8F, RAIL_TOP, rail - 0.08F), new Vector3f(1.86F, 1.28F, rail + 0.08F), (mesh, f, foot) -> {
                box(mesh, FRAME, f, 0.8F, 0.98F, rail - 0.08F, rail + 0.08F, RAIL_TOP, 1.28F);
                strut(mesh, FRAME, f, rail, 0.94F, 1.2F, 1.8F, RAIL_TOP + 0.04F);
            }));
            parts.add(new Part("steel", new Vector3f(0, RAM_HEIGHT - 0.21F, ram - 0.21F), new Vector3f(BEAM_FRONT + 0.02F, RAM_HEIGHT + 0.21F, ram + 0.21F), (mesh, f, foot) -> {
                ram(mesh, FRAME, f, ram, 0.3F, BEAM_FRONT + 0.02F, 0.13F);
                ram(mesh, STEEL, f, ram, 0.05F, 0.32F, 0.085F);
                ram(mesh, DARK, f, ram, 0, 0.06F, 0.21F);
            }));
        }
        parts.add(new Part("steel", new Vector3f(0.82F, 0.56F, -RAIL), new Vector3f(0.96F, 0.7F, RAIL),
                (mesh, f, foot) -> box(mesh, FRAME, f, 0.82F, 0.96F, -RAIL, RAIL, 0.56F, 0.70F)));
        parts.add(new Part("steel", new Vector3f(BEAM_FRONT, 0.88F, -1.2F), new Vector3f(0.84F, 1.24F, 1.2F), (mesh, f, foot) -> {
            int stripes = 8;
            for (int i = 0; i < stripes; i++) {
                float from = -1.2F + 2.4F * i / stripes;
                box(mesh, i % 2 == 0 ? RED : WHITE, f, BEAM_FRONT, 0.84F, from, from + 2.4F / stripes, 0.88F, 1.24F);
            }
        }));
        parts.add(new Part("steel", new Vector3f(0.64F, 1.23F, -0.11F), new Vector3f(0.84F, 1.58F, 0.11F), (mesh, f, foot) -> {
            box(mesh, DARK, f, 0.70F, 0.80F, -0.04F, 0.04F, 1.23F, 1.36F);
            box(mesh, DARK, f, 0.66F, 0.84F, -0.11F, 0.11F, 1.35F, 1.58F);
            box(mesh, LAMP, f, 0.64F, 0.67F, -0.075F, 0.075F, 1.39F, 1.54F);
        }));
        return List.copyOf(parts);
    }

    static TrackMesh bake(Pose end) {
        TrackSample s = new TrackSample();
        s.x = end.x();
        s.y = end.y();
        s.z = end.z();
        s.heading = end.heading();
        s.grade = end.grade();
        Frame f = new Frame(s, s);
        StaticMesh.Builder mesh = StaticMesh.builder("buffer_stop");
        for (String slot : List.of("concrete", "steel")) {
            mesh.section(slot, StaticMesh.Alpha.OPAQUE, false);
            for (Part part : PARTS) {
                if (part.slot.equals(slot)) {
                    // Down to ground up to a block under the track's line.
                    part.shape.add(mesh, f, -1);
                }
            }
        }
        return new TrackMesh(mesh.build(), s);
    }

    /** About its middle; along the track = x, right = z. */
    static TrackMesh loose(Part part) {
        TrackSample middle = new TrackSample();
        Vector3f at = part.middle();
        middle.x = at.x;
        middle.y = at.y;
        middle.z = at.z;
        StaticMesh.Builder mesh = StaticMesh.builder("buffer_stop_part").section(part.slot, StaticMesh.Alpha.OPAQUE, false);
        part.shape.add(mesh, new Frame(new TrackSample(), middle), 0);
        return new TrackMesh(mesh.build(), middle);
    }

    static void box(StaticMesh.Builder mesh, int argb, Frame f, float back, float front, float left, float right, float low, float high) {
        Vector3f[] p = new Vector3f[8];
        for (int i = 0; i < 8; i++) {
            p[i] = f.point((i & 1) == 0 ? back : front, (i & 2) == 0 ? left : right, (i & 4) == 0 ? low : high);
        }
        hexahedron(mesh, argb, p);
    }

    /** From one chainage to another. */
    static void bar(StaticMesh.Builder mesh, int argb, Frame a, Frame b, float left, float right, float low, float high) {
        Vector3f[] p = new Vector3f[8];
        for (int i = 0; i < 8; i++) {
            p[i] = ((i & 1) == 0 ? a : b).point(0, (i & 2) == 0 ? left : right, (i & 4) == 0 ? low : high);
        }
        hexahedron(mesh, argb, p);
    }

    /** Triangular web, {@code half} thick each way: upright at {@code root} from {@code foot} to {@code top}, along the top out to {@code tip}. */
    static void wedge(StaticMesh.Builder mesh, int argb, Frame f, float half, float root, float tip, float top, float foot) {
        Vector3f[] p = new Vector3f[8];
        for (int i = 0; i < 8; i++) {
            p[i] = f.point((i & 1) == 0 ? -half : half, (i & 2) == 0 ? root : tip, (i & 4) != 0 ? top : (i & 2) == 0 ? foot : top - 0.05F);
        }
        hexahedron(mesh, argb, p);
    }

    /** From a post down and back to the rail. */
    private static void strut(StaticMesh.Builder mesh, int argb, Frame f, float side, float topAt, float top, float footAt, float foot) {
        Vector3f[] p = new Vector3f[8];
        for (int i = 0; i < 8; i++) {
            float out = (i & 1) == 0 ? -0.06F : 0.06F;
            float across = side + ((i & 2) == 0 ? -0.055F : 0.055F);
            p[i] = (i & 4) == 0 ? f.point(footAt + out, across, foot) : f.point(topAt + out, across, top);
        }
        hexahedron(mesh, argb, p);
    }

    /** Corner bits: 1 along, 2 right, 4 up. */
    private static void hexahedron(StaticMesh.Builder mesh, int argb, Vector3f[] p) {
        Vector3f middle = new Vector3f();
        for (Vector3f each : p) {
            middle.add(each);
        }
        middle.div(8);
        for (int[] c : new int[][] {{0, 2, 6, 4}, {1, 3, 7, 5}, {0, 1, 5, 4}, {2, 3, 7, 6}, {0, 1, 3, 2}, {4, 5, 7, 6}}) {
            Vector3f n = new Vector3f(p[c[1]]).sub(p[c[0]]).cross(new Vector3f(p[c[2]]).sub(p[c[0]])).normalize();
            if (n.dot(new Vector3f(p[c[0]]).sub(middle)) < 0) {
                n.negate();
            }
            TrackMesh.quad(mesh, argb, n, p[c[0]].distance(p[c[1]]), p[c[1]].distance(p[c[2]]), p[c[0]], p[c[1]], p[c[2]], p[c[3]]);
        }
    }

    /** Cylinder along the track. */
    private static void ram(StaticMesh.Builder mesh, int argb, Frame f, float side, float front, float back, float radius) {
        Vector3f hub = f.point(front, side, RAM_HEIGHT);
        cap(mesh, argb, f, new Vector3f(f.along).negate(), front, side, radius);
        cap(mesh, argb, f, new Vector3f(f.along), back, side, radius);
        for (int i = 0; i < ROUND; i++) {
            Vector3f a = rim(f, front, side, radius, i);
            Vector3f b = rim(f, front, side, radius, i + 1);
            Vector3f n = new Vector3f(a).add(b).mul(0.5F).sub(hub).normalize();
            TrackMesh.quad(mesh, argb, n, a.distance(b), back - front, a, b, rim(f, back, side, radius, i + 1), rim(f, back, side, radius, i));
        }
    }

    private static void cap(StaticMesh.Builder mesh, int argb, Frame f, Vector3f n, float at, float side, float radius) {
        Vector3f hub = f.point(at, side, RAM_HEIGHT);
        for (int i = 0; i < ROUND; i += 2) {
            TrackMesh.quad(mesh, argb, n, radius, radius, hub, rim(f, at, side, radius, i), rim(f, at, side, radius, i + 1),
                    rim(f, at, side, radius, i + 2));
        }
    }

    private static Vector3f rim(Frame f, float forward, float side, float radius, int i) {
        double angle = 2 * Math.PI * i / ROUND;
        return f.point(forward, side + (float) Math.cos(angle) * radius, RAM_HEIGHT + (float) Math.sin(angle) * radius);
    }
}
