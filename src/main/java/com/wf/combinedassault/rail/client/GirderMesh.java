package com.wf.combinedassault.rail.client;

import com.wf.combinedassault.rail.client.TrackMesh.Frame;
import com.wf.combinedassault.rail.geom.TrackPath;
import com.wf.combinedassault.rail.geom.TrackSample;
import com.wf.combinedassault.rail.map.Pose;
import com.wf.gemrender.direct.StaticMesh;
import org.joml.Vector3f;

import java.util.function.DoublePredicate;

/** A monorail's box girder, open below; heights from the running surface inside it. */
final class GirderMesh {

    private static final float UNDER = -0.12F, OVER = 1.88F, HALF = 1, SLOT = 0.125F, PLATE = 0.1F;
    private static final double RIBS = 2;
    private static final double STEP = 1;
    /** Outline of the section, right half, side and height in turn: around it from the slot to the middle of the top, and back inside. */
    private static final float[][] SECTION = {{SLOT, UNDER}, {HALF, UNDER}, {HALF, OVER}, {0, OVER}};
    private static final float[][] INSIDE = {{0, OVER - PLATE}, {HALF - PLATE, OVER - PLATE}, {HALF - PLATE, 0}, {SLOT, 0}, {SLOT, UNDER}};

    static final int STEEL = 0xFF7C8894;
    static final int RIB = 0xFF66717C;
    private static final int INNER = 0xFF4A5058;
    private static final int POWER = 0xFFC79A3A;
    private static final int INSULATOR = 0xFF6E3325;
    static final int YELLOW = 0xFFD0A02C;
    static final int DARK = 0xFF2E3134;
    private static final int LAMP = 0xFFFF4A36;

    private GirderMesh() {
    }

    /** {@code gone}: chainages without a girder; null when nothing is left of the stretch. */
    static TrackMesh bake(TrackPath path, double from, double to, DoublePredicate gone) {
        TrackSample origin = new TrackSample();
        path.sample((from + to) / 2, origin);
        StaticMesh.Builder mesh = StaticMesh.builder("girder");
        mesh.section("steel", StaticMesh.Alpha.OPAQUE, false);
        boolean any = false;
        int steps = Math.max(1, (int) Math.ceil((to - from) / STEP));
        Frame a = TrackMesh.frame(path, from, origin);
        for (int i = 0; i < steps; i++) {
            Frame b = TrackMesh.frame(path, from + (to - from) * (i + 1) / steps, origin);
            if (!gone.test(from + (to - from) * (i + 0.5) / steps)) {
                shell(mesh, a, b);
                any = true;
            }
            a = b;
        }
        for (long i = (long) Math.ceil(from / RIBS - 0.5); (i + 0.5) * RIBS < to; i++) {
            double at = (i + 0.5) * RIBS;
            if (!gone.test(at)) {
                rib(mesh, TrackMesh.frame(path, at, origin));
            }
        }
        return any ? new TrackMesh(mesh.build(), origin) : null;
    }

    private static void shell(StaticMesh.Builder mesh, Frame a, Frame b) {
        for (int side = -1; side <= 1; side += 2) {
            outline(mesh, STEEL, SECTION, a, b, side);
            outline(mesh, INNER, INSIDE, a, b, side);
            float wall = side * (HALF - PLATE);
            BufferMesh.bar(mesh, POWER, a, b, wall - side * 0.28F, wall - side * 0.18F, 1.15F, 1.31F);
            BufferMesh.bar(mesh, INSULATOR, a, b, wall - side * 0.18F, wall, 1.19F, 1.27F);
        }
    }

    /** Every line of it a strip; the metal is to the left of the way round on the right half. */
    private static void outline(StaticMesh.Builder mesh, int argb, float[][] line, Frame a, Frame b, int side) {
        float length = a.at.distance(b.at);
        for (int i = 1; i < line.length; i++) {
            float dx = line[i][0] - line[i - 1][0];
            float dy = line[i][1] - line[i - 1][1];
            Vector3f normal = new Vector3f(a.right).mul(side * dy).fma(-dx, a.up).normalize();
            TrackMesh.strip(mesh, argb, normal, a, b, length, side * line[i - 1][0], line[i - 1][1], side * line[i][0], line[i][1]);
        }
    }

    private static void rib(StaticMesh.Builder mesh, Frame f) {
        for (int side = -1; side <= 1; side += 2) {
            BufferMesh.box(mesh, RIB, f, -0.07F, 0.07F, side > 0 ? HALF : -HALF - 0.18F, side > 0 ? HALF + 0.18F : -HALF, UNDER, OVER + 0.14F);
        }
        BufferMesh.box(mesh, RIB, f, -0.07F, 0.07F, -HALF, HALF, OVER, OVER + 0.14F);
    }

    /** Closes a girder's end. */
    static TrackMesh stop(Pose end) {
        TrackSample s = new TrackSample();
        s.x = end.x();
        s.y = end.y();
        s.z = end.z();
        s.heading = end.heading();
        s.grade = end.grade();
        Frame f = new Frame(s, s);
        StaticMesh.Builder mesh = StaticMesh.builder("girder_stop");
        mesh.section("steel", StaticMesh.Alpha.OPAQUE, false);
        float side = HALF + 0.18F;
        BufferMesh.box(mesh, RIB, f, 0, 0.12F, -side, side, UNDER - 0.06F, OVER + 0.14F);
        int stripes = 8;
        for (int i = 0; i < stripes; i++) {
            float from = -side + 2 * side * i / stripes;
            BufferMesh.box(mesh, i % 2 == 0 ? YELLOW : DARK, f, 0.12F, 0.2F, from, from + 2 * side / stripes, 0.62F, 0.98F);
        }
        for (float at : new float[] {-0.6F, 0.6F}) {
            BufferMesh.box(mesh, STEEL, f, 0.12F, 0.26F, at - 0.08F, at + 0.08F, UNDER, 0.62F);
            BufferMesh.box(mesh, STEEL, f, 0.12F, 0.26F, at - 0.08F, at + 0.08F, 0.98F, OVER);
        }
        BufferMesh.box(mesh, DARK, f, 0.12F, 0.2F, -0.16F, 0.16F, 1.22F, 1.54F);
        BufferMesh.box(mesh, LAMP, f, 0.2F, 0.24F, -0.1F, 0.1F, 1.28F, 1.48F);
        return new TrackMesh(mesh.build(), s);
    }
}
