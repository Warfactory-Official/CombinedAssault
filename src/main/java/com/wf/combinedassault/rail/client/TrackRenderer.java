package com.wf.combinedassault.rail.client;

import com.wf.combinedassault.rail.geom.TrackPath;
import com.wf.combinedassault.rail.geom.TrackSample;
import com.wf.combinedassault.rail.map.RailMap;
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
    private static final Matrix4f POSE = new Matrix4f();

    private TrackRenderer() {
    }

    /** Meshes built when first seen. */
    private static final class Edge {
        final TrackPath path;
        final AABB[] bounds;
        final TrackMesh[] meshes;
        final boolean[] baked;
        final AABB whole;

        Edge(TrackPath path) {
            this.path = path;
            int n = Math.max(1, (int) Math.round(path.length() / STRETCH));
            bounds = new AABB[n];
            meshes = new TrackMesh[n];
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
                bounds[i] = box;
                all = all == null ? box : all.minmax(box);
            }
            whole = all;
        }

        void release() {
            for (TrackMesh mesh : meshes) {
                if (mesh != null) {
                    DirectRenderer.release(mesh.model);
                }
            }
        }
    }

    static void clear() {
        EDGES.values().forEach(Edge::release);
        EDGES.clear();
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
                edge = new Edge(map.path(id));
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
                    edge.baked[i] = true;
                }
                TrackMesh mesh = edge.meshes[i];
                if (mesh != null) {
                    submit(mesh, camera, LevelRenderer.getLightColor(minecraft.level, BlockPos.containing(mesh.x, mesh.y + 0.5, mesh.z)),
                            -1, DrawLook.BODY);
                }
            }
        }
    }

    static void submit(TrackMesh mesh, Vec3 camera, int light, int argb, DrawLook look) {
        POSE.translation((float) (mesh.x - camera.x), (float) (mesh.y - camera.y), (float) (mesh.z - camera.z));
        DirectRenderer.submit(mesh.model, null, 0, POSE, light, OverlayTexture.NO_OVERLAY, argb, DirectPass.LEVEL,
                VariantUv.NONE, TrackMesh.SLOTS, look);
    }
}
