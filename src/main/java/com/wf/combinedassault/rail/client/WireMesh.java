package com.wf.combinedassault.rail.client;

import com.wf.combinedassault.rail.client.TrackMesh.Frame;
import com.wf.combinedassault.rail.geom.TrackPath;
import com.wf.combinedassault.rail.geom.TrackSample;
import com.wf.gemrender.direct.StaticMesh;
import org.joml.Vector3f;

import java.util.function.DoublePredicate;

/** Overhead wire and its masts, or the third rail, along one stretch of a piece. */
final class WireMesh {

    /** Above the track's line: rail head + the height a raised collector reaches (rail_electric.js). */
    private static final float CONTACT = 5.86F;
    private static final float SAG = 6.15F;
    private static final float CARRIER = 7.05F;
    private static final float MAST = 2.9F;
    private static final double SPACING = 40;
    /** Furthest a straight span may leave a curved track, m. */
    private static final double OFFSET = 0.4;

    /** Where the shoes run. */
    private static final float THIRD = 1.12F;
    private static final float THIRD_TOP = 0.44F;

    private static final int POWER_RAIL = 0xFFB9A98A;
    private static final int GALVANISED = 0xFF9AA19C;
    private static final int COPPER = 0xFF6B4B3A;
    private static final int INSULATOR = 0xFF6E3325;

    private WireMesh() {
    }

    /**
     * @param open whether the wire ends at the start and at the end of the piece
     * @param gone chainages without wire
     * @return null when nothing is left of the stretch
     */
    static TrackMesh bake(TrackPath path, double from, double to, boolean[] open, DoublePredicate gone) {
        TrackSample origin = new TrackSample();
        path.sample((from + to) / 2, origin);
        TrackSample s = new TrackSample();
        double bend = 0;
        for (double at = 0; at < path.length(); at++) {
            path.sample(at, s);
            bend = Math.max(bend, Math.abs(s.curvature));
        }
        double span = path.length() / Math.ceil(path.length() / Math.min(SPACING, Math.sqrt(8 * OFFSET / Math.max(bend, 1e-9))));
        StaticMesh.Builder mesh = StaticMesh.builder("wire");
        mesh.section("steel", StaticMesh.Alpha.OPAQUE, false);
        boolean any = false;
        int steps = Math.max(1, (int) Math.ceil((to - from) / 2));
        path.sample(from, s);
        Frame a = new Frame(s, origin);
        for (int i = 0; i < steps; i++) {
            double start = from + (to - from) * i / steps;
            double end = from + (to - from) * (i + 1) / steps;
            path.sample(end, s);
            Frame b = new Frame(s, origin);
            if (!gone.test((start + end) / 2)) {
                beam(mesh, COPPER, a.point(0, 0, CONTACT), b.point(0, 0, CONTACT), a.right, a.up, 0.02F);
                beam(mesh, COPPER, a.point(0, 0, carrier(start, span, path.length(), open)), b.point(0, 0, carrier(end, span, path.length(), open)), a.right, a.up, 0.022F);
                if (i % 2 == 0) {
                    beam(mesh, COPPER, a.point(0, 0, CONTACT), a.point(0, 0, carrier(start, span, path.length(), open)), a.right, a.along, 0.012F);
                }
                any = true;
            }
            a = b;
        }
        for (long i = (long) Math.ceil(from / span - 0.5); (i + 0.5) * span < to; i++) {
            double at = (i + 0.5) * span;
            if (!gone.test(at)) {
                path.sample(at, s);
                mast(mesh, new Frame(s, origin));
                any = true;
            }
        }
        for (int end = 0; end < 2; end++) {
            double at = end == 0 ? 0 : path.length();
            if (open[end] && (end == 0 ? from <= 0 : to >= at - 1e-6) && !gone.test(at)) {
                path.sample(at, s);
                mast(mesh, new Frame(s, origin));
                any = true;
            }
        }
        return any ? new TrackMesh(mesh.build(), origin) : null;
    }

    /** To the right of the piece; shoes are on both sides of a car. */
    static TrackMesh thirdRail(TrackPath path, double from, double to, DoublePredicate gone) {
        TrackSample origin = new TrackSample();
        path.sample((from + to) / 2, origin);
        TrackSample s = new TrackSample();
        StaticMesh.Builder mesh = StaticMesh.builder("third_rail");
        mesh.section("steel", StaticMesh.Alpha.OPAQUE, false);
        boolean any = false;
        int steps = Math.max(1, (int) Math.ceil(to - from));
        path.sample(from, s);
        Frame a = new Frame(s, origin);
        boolean before = false;
        for (int i = 0; i < steps; i++) {
            path.sample(from + (to - from) * (i + 1) / steps, s);
            Frame b = new Frame(s, origin);
            boolean here = !gone.test(from + (to - from) * (i + 0.5) / steps);
            if (here != before) {
                end(mesh, POWER_RAIL, a.point(0, THIRD, THIRD_TOP - 0.05F), new Vector3f(a.along).mul(here ? -1 : 1), a.right, a.up, 0.05F);
            }
            if (here && i == steps - 1) {
                end(mesh, POWER_RAIL, b.point(0, THIRD, THIRD_TOP - 0.05F), b.along, b.right, b.up, 0.05F);
            }
            before = here;
            if (here) {
                beam(mesh, POWER_RAIL, a.point(0, THIRD, THIRD_TOP - 0.05F), b.point(0, THIRD, THIRD_TOP - 0.05F), a.right, a.up, 0.05F);
                if (i % 3 == 0) {
                    beam(mesh, INSULATOR, a.point(0, THIRD, 0.1F), a.point(0, THIRD, THIRD_TOP - 0.1F), a.right, a.along, 0.045F);
                }
                any = true;
            }
            a = b;
        }
        return any ? new TrackMesh(mesh.build(), origin) : null;
    }

    private static float carrier(double at, double span, double length, boolean[] open) {
        double toMast = Math.abs(at / span - Math.floor(at / span) - 0.5) * 2;
        if (open[0] && at < span / 2 || open[1] && at > length - span / 2) {
            toMast = 1 - Math.abs(2 * toMast - 1);
        }
        return (float) (SAG + (CARRIER - SAG) * (1 - toMast) * (1 - toMast));
    }

    private static void mast(StaticMesh.Builder mesh, Frame f) {
        Vector3f up = new Vector3f(0, 1, 0);
        Vector3f flat = new Vector3f(f.along.x, 0, f.along.z).normalize();
        Vector3f foot = f.point(0, MAST, 0).sub(0, 1.5F, 0);
        Vector3f top = f.point(0, MAST, CARRIER + 0.35F);
        beam(mesh, GALVANISED, foot, top, f.right, flat, 0.11F);
        end(mesh, GALVANISED, top, up, f.right, flat, 0.11F);
        arm(mesh, f, up, CARRIER, CARRIER);
        arm(mesh, f, up, CONTACT + 0.35F, CARRIER);
        arm(mesh, f, up, CONTACT + 0.35F, CONTACT + 0.35F);
        beam(mesh, GALVANISED, f.point(0, 0.9F, CONTACT + 0.35F), f.point(0, 0, CONTACT + 0.02F), flat, up, 0.015F);
    }

    /** From the mast to over the track, insulated at the mast. */
    private static void arm(StaticMesh.Builder mesh, Frame f, Vector3f up, float atMast, float atTrack) {
        Vector3f root = f.point(0, MAST - 0.1F, atMast);
        Vector3f tip = f.point(0, 0, atTrack);
        Vector3f joint = new Vector3f(root).lerp(tip, 0.16F);
        beam(mesh, INSULATOR, root, joint, f.along, up, 0.055F);
        beam(mesh, GALVANISED, joint, tip, f.along, up, 0.028F);
        Vector3f out = new Vector3f(tip).sub(root).normalize();
        end(mesh, INSULATOR, joint, out, f.along, up, 0.055F);
        end(mesh, GALVANISED, tip, out, f.along, up, 0.028F);
    }

    private static void end(StaticMesh.Builder mesh, int argb, Vector3f at, Vector3f n, Vector3f u, Vector3f v, float half) {
        Vector3f a = new Vector3f(u).mul(half);
        Vector3f b = new Vector3f(v).mul(half);
        TrackMesh.quad(mesh, argb, n, half * 2, half * 2, new Vector3f(at).sub(a).sub(b), new Vector3f(at).add(a).sub(b),
                new Vector3f(at).add(a).add(b), new Vector3f(at).sub(a).add(b));
    }

    /** Square bar without ends; {@code u} and {@code v} are its sides' normals. */
    private static void beam(StaticMesh.Builder mesh, int argb, Vector3f a, Vector3f b, Vector3f u, Vector3f v, float half) {
        float length = a.distance(b);
        for (int side = 0; side < 4; side++) {
            Vector3f n = new Vector3f(side < 2 ? u : v).mul(side % 2 == 0 ? 1 : -1);
            Vector3f across = new Vector3f(side < 2 ? v : u).mul(half);
            Vector3f out = new Vector3f(n).mul(half);
            TrackMesh.quad(mesh, argb, n, half * 2, length, new Vector3f(a).add(out).sub(across), new Vector3f(a).add(out).add(across),
                    new Vector3f(b).add(out).add(across), new Vector3f(b).add(out).sub(across));
        }
    }
}
