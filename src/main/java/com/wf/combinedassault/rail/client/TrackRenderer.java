package com.wf.combinedassault.rail.client;

import com.wf.combinedassault.rail.geom.TrackPath;
import com.wf.combinedassault.rail.geom.TrackSample;
import com.wf.combinedassault.rail.map.Mark;
import com.wf.combinedassault.rail.map.RailMap;
import com.wf.combinedassault.rail.map.Supply;
import com.wf.combinedassault.rail.net.RailNetwork;
import com.wf.gemrender.direct.DirectPass;
import com.wf.gemrender.direct.DirectRenderer;
import com.wf.gemrender.direct.DrawLook;
import com.wf.gemrender.texture.VariantUv;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

import java.util.HashMap;
import java.util.Map;

public final class TrackRenderer {

    private static final double STRETCH = 16;
    private static final Map<Integer, Edge> EDGES = new HashMap<>();
    /** By mark. */
    private static final Map<Integer, TrackMesh> BUFFERS = new HashMap<>();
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
        final boolean[] baked;
        final AABB whole;

        Edge(TrackPath path, boolean wired) {
            this.path = path;
            this.wired = wired;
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

    static void clear() {
        EDGES.values().forEach(Edge::release);
        EDGES.clear();
        forgetBuffers();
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
        RailMap map = ClientRails.map();
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || map == null) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        Vec3 camera = event.getCamera().getPosition();
        double range = minecraft.options.getEffectiveRenderDistance() * 16;
        for (int id = 0; id < map.net().edgeLimit(); id++) {
            if (!map.net().isLive(id)) {
                continue;
            }
            Edge edge = EDGES.get(id);
            if (edge == null || edge.path != map.path(id)) {
                forget(id);
                edge = new Edge(map.path(id), map.supplied(id, Supply.OVERHEAD));
                EDGES.put(id, edge);
            }
            if (edge.whole.distanceToSqr(camera) > range * range || !event.getFrustum().isVisible(edge.whole)) {
                continue;
            }
            for (int i = 0; i < edge.meshes.length; i++) {
                if (edge.bounds[i].distanceToSqr(camera) > range * range || !event.getFrustum().isVisible(edge.bounds[i])) {
                    continue;
                }
                if (!edge.baked[i]) {
                    int at = id;
                    double length = edge.path.length();
                    edge.meshes[i] = TrackMesh.bake(edge.path, length * i / edge.meshes.length,
                            length * (i + 1) / edge.meshes.length, s -> map.net().broken(at, s));
                    if (edge.wired) {
                        edge.wires[i] = WireMesh.bake(edge.path, length * i / edge.meshes.length,
                                length * (i + 1) / edge.meshes.length, s -> map.net().broken(at, s));
                    }
                    if (map.supplied(id, Supply.THIRD_RAIL)) {
                        edge.powerRails[i] = WireMesh.thirdRail(edge.path, length * i / edge.meshes.length,
                                length * (i + 1) / edge.meshes.length, s -> map.net().broken(at, s));
                    }
                    edge.baked[i] = true;
                }
                for (TrackMesh mesh : new TrackMesh[] {edge.meshes[i], edge.wires[i], edge.powerRails[i]}) {
                    if (mesh != null) {
                        submit(mesh, camera, LevelRenderer.getLightColor(minecraft.level, BlockPos.containing(mesh.x, mesh.y + 0.5, mesh.z)),
                                -1, DrawLook.BODY);
                    }
                }
            }
        }
        for (Mark mark : map.marks()) {
            if (mark.kind() != Mark.Kind.BUFFER) {
                continue;
            }
            TrackMesh mesh = BUFFERS.computeIfAbsent(mark.id(), id -> BufferMesh.bake(map.leaving(RailNetwork.end(mark.edge(), mark.rising()))));
            AABB box = new AABB(mesh.x, mesh.y, mesh.z, mesh.x, mesh.y, mesh.z).inflate(2.6);
            if (box.distanceToSqr(camera) <= range * range && event.getFrustum().isVisible(box)) {
                submit(mesh, camera, LevelRenderer.getLightColor(minecraft.level, BlockPos.containing(mesh.x, mesh.y + 0.5, mesh.z)), -1, DrawLook.BODY);
            }
        }
    }

    static void submit(TrackMesh mesh, Vec3 camera, int light, int argb, DrawLook look) {
        POSE.translation((float) (mesh.x - camera.x), (float) (mesh.y - camera.y), (float) (mesh.z - camera.z));
        DirectRenderer.submit(mesh.model, null, 0, POSE, light, OverlayTexture.NO_OVERLAY, argb, DirectPass.LEVEL,
                VariantUv.NONE, TrackMesh.SLOTS, look);
    }
}
