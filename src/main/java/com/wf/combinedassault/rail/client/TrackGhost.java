package com.wf.combinedassault.rail.client;

import com.wf.combinedassault.rail.RailLevel;
import com.wf.combinedassault.rail.TrackItem;
import com.wf.combinedassault.rail.geom.TrackPath;
import com.wf.combinedassault.rail.geom.TrackSample;
import com.wf.combinedassault.rail.map.Pose;
import com.wf.combinedassault.rail.map.RailMap;
import com.wf.combinedassault.rail.map.TrackKind;
import com.wf.gemrender.direct.DirectRenderer;
import com.wf.gemrender.direct.DrawLook;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The piece a player's click would lay, and why not if it would not. Others' from their held stack and look. */
public final class TrackGhost {

    private static final DrawLook LOOK = DrawLook.of(true, true, -1, false);
    private static final int VALID = 0x9E50E8FF;
    private static final int INVALID = 0x9EFF4040;
    private static final int REFRESH = 10;
    /** Still aiming at the start: nothing to report. */
    private static final double AT_START = 2;
    private static final double SEEN = 128;
    private static final Map<Player, TrackGhost> GHOSTS = new HashMap<>();

    private Pose start;
    private Vec3 target;
    private TrackKind kind;
    private long planned;
    private final List<TrackMesh> meshes = new ArrayList<>();
    private int tracks;
    private boolean valid;

    private TrackGhost() {
    }

    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        RailMap map = ClientRails.map();
        Vec3 camera = event.getCamera().getPosition();
        List<AbstractClientPlayer> players = map == null || minecraft.level == null ? List.of() : minecraft.level.players();
        GHOSTS.entrySet().removeIf(each -> {
            boolean gone = !players.contains(each.getKey());
            if (gone) {
                each.getValue().drop();
            }
            return gone;
        });
        for (AbstractClientPlayer player : players) {
            ItemStack stack = player.getMainHandItem();
            Pose from = stack.getItem() instanceof TrackItem ? TrackItem.start(stack) : null;
            HitResult aim = from == null || player.distanceToSqr(camera) > SEEN * SEEN ? null
                    : player == minecraft.player ? minecraft.hitResult : player.pick(player.blockInteractionRange(), 1, false);
            if (aim instanceof BlockHitResult hit && hit.getType() != HitResult.Type.MISS) {
                GHOSTS.computeIfAbsent(player, p -> new TrackGhost()).show(minecraft, player, map, ((TrackItem) stack.getItem()).kind, TrackItem.tracks(stack), from, hit.getLocation(), camera);
            } else if (GHOSTS.containsKey(player)) {
                GHOSTS.remove(player).drop();
            }
        }
    }

    private void show(Minecraft minecraft, AbstractClientPlayer player, RailMap map, TrackKind with, int count, Pose from, Vec3 at, Vec3 camera) {
        long now = minecraft.level.getGameTime();
        if (with != kind || count != tracks || !from.equals(start) || target == null || target.distanceToSqr(at) > 1e-4 && now != planned || now - planned >= REFRESH) {
            drop();
            kind = with;
            tracks = count;
            start = from;
            target = at;
            planned = now;
            plan(minecraft, player, map);
        }
        for (TrackMesh mesh : meshes) {
            TrackRenderer.submit(mesh, camera, TrackRenderer.IDENTITY, LightTexture.FULL_BRIGHT, valid ? VALID : INVALID, LOOK);
        }
    }

    private void plan(Minecraft minecraft, AbstractClientPlayer player, RailMap map) {
        if (Math.hypot(target.x - start.x(), target.z - start.z()) < AT_START) {
            return;
        }
        boolean own = player == minecraft.player;
        List<TrackPath> pieces = TrackItem.plan(kind, map, start, target, tracks);
        if (pieces.isEmpty()) {
            if (own) {
                player.displayClientMessage(Component.translatable("rail.combinedassault.no_curve"), true);
            }
            return;
        }
        Component refusal = null;
        for (TrackPath piece : pieces) {
            if (refusal == null) {
                refusal = RailLevel.refusal(minecraft.level, map, kind, piece, RailMap.bed(kind, piece));
            }
            meshes.add(kind == TrackKind.RAILS ? TrackMesh.bake(piece, 0, piece.length(), s -> false, new double[4])
                    : GirderMesh.bake(piece, 0, piece.length(), s -> false));
        }
        valid = refusal == null;
        if (own) {
            player.displayClientMessage(valid ? describe(pieces.getFirst()) : refusal, true);
        }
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

    public static void clear() {
        GHOSTS.values().forEach(TrackGhost::drop);
        GHOSTS.clear();
    }

    private void drop() {
        meshes.forEach(mesh -> DirectRenderer.release(mesh.model));
        meshes.clear();
        start = null;
        target = null;
    }
}
