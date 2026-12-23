package com.wf.combinedassault.rail.client;

import com.wf.combinedassault.rail.RailLevel;
import com.wf.combinedassault.rail.TrackItem;
import com.wf.combinedassault.rail.geom.TrackPath;
import com.wf.combinedassault.rail.geom.TrackSample;
import com.wf.combinedassault.rail.map.Pose;
import com.wf.combinedassault.rail.map.RailMap;
import com.wf.gemrender.direct.DirectRenderer;
import com.wf.gemrender.direct.DrawLook;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.Optional;

/** The piece a click would lay, and why not if it would not. */
public final class TrackGhost {

    private static final DrawLook LOOK = DrawLook.of(true, true, -1, false);
    private static final int VALID = 0x9E50E8FF;
    private static final int INVALID = 0x9EFF4040;
    private static final int REFRESH = 10;
    /** Still aiming at the start: nothing to report. */
    private static final double AT_START = 2;

    private static Pose start;
    private static Vec3 target;
    private static long planned;
    private static TrackMesh mesh;
    private static boolean valid;

    private TrackGhost() {
    }

    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        RailMap map = ClientRails.map();
        ItemStack stack = player == null ? ItemStack.EMPTY : player.getMainHandItem();
        Pose from = map != null && stack.getItem() instanceof TrackItem ? TrackItem.start(stack) : null;
        if (from == null || !(minecraft.hitResult instanceof BlockHitResult hit) || hit.getType() == HitResult.Type.MISS) {
            drop();
            return;
        }
        long now = minecraft.level.getGameTime();
        Vec3 at = hit.getLocation();
        if (!from.equals(start) || target == null || target.distanceToSqr(at) > 1e-4 && now != planned || now - planned >= REFRESH) {
            drop();
            start = from;
            target = at;
            planned = now;
            plan(minecraft, player, map);
        }
        if (mesh != null) {
            TrackRenderer.submit(mesh, event.getCamera().getPosition(), TrackRenderer.IDENTITY, LightTexture.FULL_BRIGHT, valid ? VALID : INVALID, LOOK);
        }
    }

    private static void plan(Minecraft minecraft, LocalPlayer player, RailMap map) {
        if (target.distanceToSqr(start.x(), start.y(), start.z()) < AT_START * AT_START) {
            return;
        }
        Optional<TrackPath> path = TrackItem.plan(map, start, target);
        if (path.isEmpty()) {
            player.displayClientMessage(Component.translatable("rail.combinedassault.no_curve"), true);
            return;
        }
        TrackPath piece = path.get();
        Component refusal = RailLevel.refusal(minecraft.level, map, piece, RailMap.bed(piece));
        valid = refusal == null;
        mesh = TrackMesh.bake(piece, 0, piece.length(), s -> false, new double[4]);
        player.displayClientMessage(valid ? describe(piece) : refusal, true);
    }

    private static Component describe(TrackPath piece) {
        TrackSample s = new TrackSample();
        double curvature = 0;
        double grade = 0;
        for (int i = 0, n = (int) Math.ceil(piece.length()); i <= n; i++) {
            piece.sample(piece.length() * i / n, s);
            curvature = Math.max(curvature, Math.abs(s.curvature));
            grade = Math.max(grade, Math.abs(s.grade));
        }
        String slope = String.format("%.1f", grade * 100);
        long length = Math.round(piece.length());
        return curvature < 1e-6 ? Component.translatable("rail.combinedassault.plan_straight", length, slope)
                : Component.translatable("rail.combinedassault.plan_curve", length, Math.round(1 / curvature), slope);
    }

    private static void drop() {
        if (mesh != null) {
            DirectRenderer.release(mesh.model);
            mesh = null;
        }
        start = null;
        target = null;
    }
}
