package com.wf.combinedassault.rail.client;

import com.wf.combinedassault.rail.client.TrackMesh.Frame;
import com.wf.combinedassault.rail.geom.TrackSample;
import com.wf.combinedassault.rail.map.Blades;
import com.wf.combinedassault.rail.map.Pose;
import com.wf.combinedassault.rail.map.RailMap;
import com.wf.combinedassault.rail.net.RailNetwork;
import com.wf.gemrender.direct.StaticMesh;
import org.joml.Vector3f;

/** Blades of one switch as it is set, and the sign beside it. */
final class SwitchMesh {

    /** Off the running rail when open. */
    private static final double OPEN = 0.13;
    /** The tip lies in the running rail's head. */
    private static final float SUNK = 0.004F;
    private static final double STEP = 0.5;
    private static final float ASIDE = 2;
    private static final float PLATE = 0.3F;
    private static final float MIDDLE = 1.3F;
    private static final float THICK = 0.035F;

    private static final int BLADE = 0xFFE2E6EA;
    private static final int SLEEPER = 0xFFD8D4CC;
    private static final int POST = 0xFF565C5A;
    private static final int DARK = 0xFF24282A;
    private static final int STRAIGHT = 0xFFDDE8F0;
    private static final int TURN = 0xFFFFB648;

    private SwitchMesh() {
    }

    static TrackMesh blades(RailMap map, int node) {
        TrackSample origin = new TrackSample();
        int[] ends = map.net().switchEnds(node);
        Blades.sample(map, ends[1], 0, origin);
        StaticMesh.Builder mesh = StaticMesh.builder("switch");
        mesh.section("concrete", StaticMesh.Alpha.OPAQUE, false);
        Frame f = new Frame(origin, origin);
        float aside = side(map, node) * ASIDE;
        for (float at : new float[] {-0.3F, 0.3F}) {
            BufferMesh.box(mesh, SLEEPER, f, at - 0.13F, at + 0.13F, Math.min(0, aside * 1.15F), Math.max(0, aside * 1.15F), 0, 0.195F);
        }
        mesh.section("steel", StaticMesh.Alpha.OPAQUE, false);
        for (int i = 1; i < ends.length; i++) {
            for (boolean right : new boolean[] {false, true}) {
                blade(mesh, map, node, ends[i], right, origin);
            }
        }
        BufferMesh.box(mesh, DARK, f, -0.36F, 0.36F, aside - 0.12F, aside + 0.12F, 0.19F, 0.25F);
        BufferMesh.box(mesh, POST, f, -0.04F, 0.04F, aside - 0.04F, aside + 0.04F, 0.25F, MIDDLE - PLATE);
        BufferMesh.box(mesh, DARK, f, -THICK, THICK, aside - PLATE, aside + PLATE, MIDDLE - PLATE, MIDDLE + PLATE);
        return new TrackMesh(mesh.build(), origin);
    }

    private static void blade(StaticMesh.Builder mesh, RailMap map, int node, int leg, boolean right, TrackSample origin) {
        double length = Blades.length(map, node, leg, right);
        double open = Blades.closed(map, node, leg, right) ? 0 : OPEN;
        double whole = map.path(RailNetwork.edgeOf(leg)).length();
        int steps = (int) Math.ceil(length / STEP);
        TrackSample s = new TrackSample();
        Frame a = null;
        for (int i = 0; i <= steps; i++) {
            double at = length * i / steps;
            Blades.sample(map, leg, at, s);
            double toHeel = 1 - at / length;
            double in = (right ? -1 : 1) * open * toHeel;
            s.x -= Math.sin(s.heading) * in;
            s.z += Math.cos(s.heading) * in;
            s.y -= SUNK * toHeel;
            Frame b = new Frame(s, origin);
            double middle = at - length / steps / 2;
            if (a != null && !map.net().broken(RailNetwork.edgeOf(leg), RailNetwork.atTo(leg) ? whole - middle : middle)) {
                TrackMesh.rail(mesh, BLADE, a, b, right ? TrackMesh.RAIL : -TrackMesh.RAIL);
            }
            a = b;
        }
    }

    /** Lit: an arrow on both faces, up = straight on. */
    static TrackMesh arrow(RailMap map, int node) {
        TrackSample origin = new TrackSample();
        Blades.sample(map, map.net().switchEnds(node)[1], 0, origin);
        Frame f = new Frame(origin, origin);
        float aside = side(map, node) * ASIDE;
        double turn = map.switchTurn(node);
        boolean straight = Math.abs(turn) < RailMap.STRAIGHT;
        int colour = straight ? STRAIGHT : TURN;
        // Pointing right, then turned.
        float ax = straight ? 0 : (float) Math.signum(turn);
        float ay = straight ? 1 : 0;
        StaticMesh.Builder mesh = StaticMesh.builder("switch_arrow");
        mesh.section("steel", StaticMesh.Alpha.OPAQUE, false);
        for (int face = -1; face <= 1; face += 2) {
            Vector3f n = new Vector3f(f.along).mul(face);
            float at = face * (THICK + 0.004F);
            Vector3f[] p = new Vector3f[7];
            float[][] shape = {{-0.22F, -0.055F}, {0.02F, -0.055F}, {0.02F, 0.055F}, {-0.22F, 0.055F}, {0.02F, -0.17F}, {0.23F, 0}, {0.02F, 0.17F}};
            for (int i = 0; i < p.length; i++) {
                p[i] = f.point(at, aside + shape[i][0] * ax - shape[i][1] * ay, MIDDLE + shape[i][0] * ay + shape[i][1] * ax);
            }
            TrackMesh.quad(mesh, colour, n, 0.24F, 0.11F, p[0], p[1], p[2], p[3]);
            TrackMesh.quad(mesh, colour, n, 0.2F, 0.2F, p[4], p[5], p[6], p[6]);
        }
        return new TrackMesh(mesh.build(), origin);
    }

    /** The side fewer legs turn to: 1 right, -1 left. */
    private static int side(RailMap map, int node) {
        int[] ends = map.net().switchEnds(node);
        Pose out = map.leaving(ends[0]);
        TrackSample s = new TrackSample();
        double sum = 0;
        for (int i = 1; i < ends.length; i++) {
            Blades.sample(map, ends[i], Math.min(10, map.path(RailNetwork.edgeOf(ends[i])).length()), s);
            sum += (s.z - out.z()) * Math.cos(out.heading()) - (s.x - out.x()) * Math.sin(out.heading());
        }
        return sum > 0 ? -1 : 1;
    }
}
