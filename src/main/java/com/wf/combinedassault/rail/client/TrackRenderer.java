package com.wf.combinedassault.rail.client;

import com.wf.combinedassault.rail.geom.TrackPath;
import com.wf.combinedassault.rail.geom.TrackSample;
import com.wf.combinedassault.rail.map.Blades;
import com.wf.combinedassault.rail.map.Mark;
import com.wf.combinedassault.rail.map.Pose;
import com.wf.combinedassault.rail.map.RailMap;
import com.wf.combinedassault.rail.map.Supply;
import com.wf.combinedassault.rail.map.TrackKind;
import com.wf.combinedassault.rail.net.RailNetwork;
import com.wf.gemrender.direct.DirectPass;
import com.wf.gemrender.direct.DirectRenderer;
import com.wf.gemrender.direct.DrawLook;
import com.wf.gemrender.texture.VariantUv;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class TrackRenderer {

    private static final double STRETCH = 16;
    private static final Map<Integer, Edge> EDGES = new HashMap<>();
    /** By mark. */
    private static final Map<Integer, TrackMesh> BUFFERS = new HashMap<>();
    /** By edge end. */
    private static final Map<Integer, TrackMesh> STOPS = new HashMap<>();
    /** By node; null = to be looked up. */
    private static Map<Integer, Switch> switches;
    static final Matrix4fc IDENTITY = new Matrix4f();
    private static final Matrix4f POSE = new Matrix4f();

    private TrackRenderer() {
    }

    /** Meshes built when first seen. */
    private static final class Edge {
        final TrackPath path;
        final AABB[] bounds;
        final TrackMesh[] meshes;
        final TrackMesh[] wires;
        final TrackMesh[] powerRails;
        final boolean wired;
        final TrackKind kind;
        final boolean[] baked;
        final double[] blades;
        final boolean[] open;
        final AABB whole;

        Edge(TrackPath path, TrackKind kind, boolean wired, double[] blades, boolean[] open) {
            this.path = path;
            this.blades = blades;
            this.open = open;
            this.wired = wired;
            this.kind = kind;
            int n = Math.max(1, (int) Math.round(path.length() / STRETCH));
            bounds = new AABB[n];
            meshes = new TrackMesh[n];
            wires = new TrackMesh[n];
            powerRails = new TrackMesh[n];
            baked = new boolean[n];
            TrackSample s = new TrackSample();
            AABB all = null;
            for (int i = 0; i < n; i++) {
                AABB box = null;
                for (int k = 0; k <= 4; k++) {
                    path.sample(path.length() * (i + k / 4.0) / n, s);
                    AABB point = new AABB(s.x - 2, s.y - 1, s.z - 2, s.x + 2, s.y + 1, s.z + 2);
                    box = box == null ? point : box.minmax(point);
                }
                box = kind == TrackKind.MONORAIL ? box.expandTowards(0, 1.2, 0) : box;
                box = wired ? box.inflate(2, 0, 2).expandTowards(0, 7, 0) : box;
                bounds[i] = box;
                all = all == null ? box : all.minmax(box);
            }
            whole = all;
        }

        void release() {
            for (TrackMesh[] kind : new TrackMesh[][] {meshes, wires, powerRails}) {
                for (TrackMesh mesh : kind) {
                    if (mesh != null) {
                        DirectRenderer.release(mesh.model);
                    }
                }
            }
        }
    }

    /** Meshes built when first seen. */
    private static final class Switch {
        final int node;
        final AABB bounds;
        TrackMesh blades;
        TrackMesh arrow;

        Switch(RailMap map, int node) {
            this.node = node;
            Pose at = map.leaving(map.net().switchEnds(node)[0]);
            double reach = 3;
            for (int leg : map.net().switchEnds(node)) {
                if (leg != map.net().switchEnds(node)[0]) {
                    reach = Math.max(reach, Math.max(Blades.length(map, node, leg, false), Blades.length(map, node, leg, true)) + 1);
                }
            }
            bounds = new AABB(at.x(), at.y(), at.z(), at.x(), at.y(), at.z()).inflate(reach, 2, reach);
        }

        void release() {
            if (blades != null) {
                DirectRenderer.release(blades.model);
                DirectRenderer.release(arrow.model);
            }
        }
    }

    /** Of the left and right rail from the start of {@code edge}, then from its end. */
    private static double[] blades(RailMap map, int edge) {
        double[] out = new double[4];
        for (boolean atTo : new boolean[] {false, true}) {
            int end = RailNetwork.end(edge, atTo);
            int node = atTo ? map.net().to(edge) : map.net().from(edge);
            int[] ends = map.net().switchEnds(node);
            for (int i = 1; i < ends.length; i++) {
                if (ends[i] == end) {
                    out[atTo ? 2 : 0] = Blades.length(map, node, end, atTo);
                    out[atTo ? 3 : 1] = Blades.length(map, node, end, !atTo);
                }
            }
        }
        return out;
    }

    /** Whether the overhead wire of {@code edge} ends at its start and at its end. */
    private static boolean[] open(RailMap map, int edge) {
        boolean[] out = new boolean[2];
        for (int end = 0; map.supplied(edge, Supply.OVERHEAD) && end < 2; end++) {
            out[end] = map.net().from(edge) != map.net().to(edge);
            for (int other : neighbours(map, edge, end == 1)) {
                out[end] &= !map.supplied(other, Supply.OVERHEAD);
            }
        }
        return out;
    }

    private static List<Integer> neighbours(RailMap map, int edge, boolean atTo) {
        int node = atTo ? map.net().to(edge) : map.net().from(edge);
        TrackSample s = new TrackSample();
        map.path(edge).sample(atTo ? map.path(edge).length() : 0, s);
        return map.near(s.x, s.z).stream().filter(other -> other != edge && (map.net().from(other) == node || map.net().to(other) == node)).toList();
    }

    /** Wire strung or taken down on {@code edge}. */
    static void supplied(int edge) {
        forget(edge);
        for (boolean atTo : new boolean[] {false, true}) {
            neighbours(ClientRails.map(), edge, atTo).forEach(TrackRenderer::forget);
        }
    }

    /** Track came or went: rails elsewhere may have become blades. */
    static void relaid() {
        RailMap map = ClientRails.map();
        EDGES.entrySet().removeIf(e -> {
            boolean same = map.net().isLive(e.getKey()) && Arrays.equals(e.getValue().blades, blades(map, e.getKey()))
                    && Arrays.equals(e.getValue().open, open(map, e.getKey()));
            if (!same) {
                e.getValue().release();
            }
            return !same;
        });
        forgetStops();
        forgetSwitches();
    }

    static void forgetSwitches() {
        if (switches != null) {
            switches.values().forEach(Switch::release);
            switches = null;
        }
    }

    static void clear() {
        EDGES.values().forEach(Edge::release);
        EDGES.clear();
        forgetBuffers();
        forgetStops();
        forgetSwitches();
        Straps.clear();
    }

    private static void forgetStops() {
        STOPS.values().forEach(mesh -> DirectRenderer.release(mesh.model));
        STOPS.clear();
    }

    static void forgetBuffers() {
        BUFFERS.values().forEach(mesh -> DirectRenderer.release(mesh.model));
        BUFFERS.clear();
    }

    static void forget(int edge) {
        Edge old = EDGES.remove(edge);
        if (old != null) {
            old.release();
        }
    }

    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
            draw(event.getCamera().getPosition(), event.getFrustum(), IDENTITY);
        }
    }

    /** @param view what {@code RenderSystem}'s model view lacks: the sun's in a shaderpack's shadow pass */
    public static void draw(Vec3 camera, Frustum frustum, Matrix4fc view) {
        Straps.draw(camera, frustum, view);
        BufferWreck.draw(camera, frustum, view);
        RailMap map = ClientRails.map();
        if (map == null) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        double range = minecraft.options.getEffectiveRenderDistance() * 16;
        for (int id = 0; id < map.net().edgeLimit(); id++) {
            if (!map.net().isLive(id)) {
                continue;
            }
            Edge edge = EDGES.get(id);
            if (edge == null || edge.path != map.path(id)) {
                forget(id);
                edge = new Edge(map.path(id), map.kind(id), map.supplied(id, Supply.OVERHEAD), blades(map, id), open(map, id));
                EDGES.put(id, edge);
            }
            if (edge.whole.distanceToSqr(camera) > range * range || !frustum.isVisible(edge.whole)) {
                continue;
            }
            for (int i = 0; i < edge.meshes.length; i++) {
                if (edge.bounds[i].distanceToSqr(camera) > range * range || !frustum.isVisible(edge.bounds[i])) {
                    continue;
                }
                if (!edge.baked[i]) {
                    int at = id;
                    double length = edge.path.length();
                    edge.meshes[i] = edge.kind == TrackKind.MONORAIL ? GirderMesh.bake(edge.path, length * i / edge.meshes.length,
                            length * (i + 1) / edge.meshes.length, s -> map.net().broken(at, s)) : TrackMesh.bake(edge.path, length * i / edge.meshes.length,
                            length * (i + 1) / edge.meshes.length, s -> map.net().broken(at, s), edge.blades);
                    if (edge.wired) {
                        edge.wires[i] = WireMesh.bake(edge.path, length * i / edge.meshes.length,
                                length * (i + 1) / edge.meshes.length, edge.open, s -> map.net().broken(at, s));
                    }
                    if (edge.kind == TrackKind.RAILS && map.supplied(id, Supply.THIRD_RAIL)) {
                        edge.powerRails[i] = WireMesh.thirdRail(edge.path, length * i / edge.meshes.length,
                                length * (i + 1) / edge.meshes.length, s -> map.net().broken(at, s));
                    }
                    edge.baked[i] = true;
                }
                for (TrackMesh mesh : new TrackMesh[] {edge.meshes[i], edge.wires[i], edge.powerRails[i]}) {
                    if (mesh != null) {
                        submit(mesh, camera, view, light(mesh.x, mesh.y, mesh.z), -1, DrawLook.BODY);
                    }
                }
            }
        }
        switches(map, frustum, camera, view, range);
        stops(map, frustum, camera, view, range);
        for (Mark mark : map.marks()) {
            if (mark.kind() != Mark.Kind.BUFFER && mark.kind() != Mark.Kind.PILLAR) {
                continue;
            }
            boolean pillar = mark.kind() == Mark.Kind.PILLAR;
            TrackMesh mesh = BUFFERS.computeIfAbsent(mark.id(), id -> pillar ? PillarMesh.bake(map.path(mark.edge()), mark)
                    : BufferMesh.bake(map.leaving(RailNetwork.end(mark.edge(), mark.rising()))));
            AABB box = new AABB(mesh.x, mesh.y, mesh.z, mesh.x, mesh.y, mesh.z).inflate(2.6);
            box = pillar ? box.inflate(3, 2, 3).expandTowards(0, -mark.limit(), 0) : box;
            if (box.distanceToSqr(camera) <= range * range && frustum.isVisible(box)) {
                submit(mesh, camera, view, light(mesh.x, mesh.y, mesh.z), -1, DrawLook.BODY);
            }
        }
    }

    /** Every open end of a girder has one. */
    private static void stops(RailMap map, Frustum frustum, Vec3 camera, Matrix4fc view, double range) {
        if (STOPS.isEmpty()) {
            for (int id = 0; id < map.net().edgeLimit(); id++) {
                for (boolean atTo : new boolean[] {false, true}) {
                    int end = RailNetwork.end(id, atTo);
                    if (map.net().isLive(id) && map.kind(id) == TrackKind.MONORAIL && map.net().exitAt(end) == -1) {
                        STOPS.put(end, GirderMesh.stop(map.leaving(end)));
                    }
                }
            }
        }
        for (TrackMesh mesh : STOPS.values()) {
            AABB box = new AABB(mesh.x, mesh.y, mesh.z, mesh.x, mesh.y, mesh.z).inflate(2.6);
            if (box.distanceToSqr(camera) <= range * range && frustum.isVisible(box)) {
                submit(mesh, camera, view, light(mesh.x, mesh.y, mesh.z), -1, DrawLook.BODY);
            }
        }
    }

    private static void switches(RailMap map, Frustum frustum, Vec3 camera, Matrix4fc view, double range) {
        if (switches == null) {
            switches = new HashMap<>();
            for (int id = 0; id < map.net().edgeLimit(); id++) {
                if (map.net().isLive(id)) {
                    for (int node : new int[] {map.net().from(id), map.net().to(id)}) {
                        if (!switches.containsKey(node) && map.net().switchEnds(node).length > 0) {
                            switches.put(node, new Switch(map, node));
                        }
                    }
                }
            }
        }
        for (Switch each : switches.values()) {
            if (each.bounds.distanceToSqr(camera) > range * range || !frustum.isVisible(each.bounds)) {
                continue;
            }
            if (each.blades == null) {
                each.blades = SwitchMesh.blades(map, each.node);
                each.arrow = SwitchMesh.arrow(map, each.node);
            }
            submit(each.blades, camera, view, light(each.blades.x, each.blades.y, each.blades.z), -1, DrawLook.BODY);
            submit(each.arrow, camera, view, LightTexture.FULL_BRIGHT, -1, DrawLook.BODY);
        }
    }

    static int light(double x, double y, double z) {
        return LevelRenderer.getLightColor(Minecraft.getInstance().level, BlockPos.containing(x, y + 0.5, z));
    }

    static void submit(TrackMesh mesh, Vec3 camera, Matrix4fc view, int light, int argb, DrawLook look) {
        submit(mesh, POSE.set(view).translate((float) (mesh.x - camera.x), (float) (mesh.y - camera.y), (float) (mesh.z - camera.z)), light, argb, look);
    }

    static void submit(TrackMesh mesh, Matrix4f pose, int light, int argb, DrawLook look) {
        DirectRenderer.submit(mesh.model, null, 0, pose, light, OverlayTexture.NO_OVERLAY, argb, DirectPass.LEVEL,
                VariantUv.NONE, TrackMesh.SLOTS, look);
    }
}
