package com.wf.combinedassault.crane.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.wf.combinedassault.crane.BoomCrane;
import com.wf.combinedassault.tow.MissileSling;
import com.wf.combinedassault.tow.TowLinks;
import com.wf.combinedassault.tow.client.TowCable;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.weapon.ordnance.RackedMissiles;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Slings from a crane's hook to its load, and the missile on them. */
public final class HungLoad {

    /** Slings from a missile's middle, blocks. */
    private static final double SPREAD = 1.2;

    private HungLoad() {
    }

    /** Pairs [hook, load]; null: nothing hangs. */
    @Nullable
    public static Vec3[] slings(AbstractVehicle carrier, float partialTick) {
        BoomCrane crane = carrier.crane();
        Vec3 hook = crane == null || crane.mass() == 0 ? null : BoomCranePose.hook(carrier, partialTick);
        if (hook == null) {
            return null;
        }
        AbstractVehicle load = crane.load();
        Vec3[] ends = new Vec3[load == null ? 4 : TowLinks.SLING_LEGS * 2];
        for (int i = 0; i < ends.length / 2; i++) {
            ends[i * 2] = hook;
            ends[i * 2 + 1] = load != null ? TowCable.point(load, TowLinks.slingLegOffset(load, i), partialTick)
                    : hook.subtract(0, crane.data().hook.sling + MissileSling.DROP, 0).add(way(carrier, partialTick).scale(i == 0 ? SPREAD : -SPREAD));
        }
        return ends;
    }

    private static Vec3 way(AbstractVehicle carrier, float partialTick) {
        Vector3f way = carrier.rotYXZ(partialTick).transform(carrier.crane().across(carrier.crane().pose(partialTick)));
        return new Vec3(way.x, 0, way.z).normalize();
    }

    /** {@code pose}: world axes at the carrier's drawn position. */
    public static void render(AbstractVehicle carrier, PoseStack pose, MultiBufferSource buffers, float partialTick) {
        MissileSling sling = carrier.crane().sling();
        Vec3 hook = sling.loaded() ? BoomCranePose.hook(carrier, partialTick) : null;
        if (hook == null) {
            return;
        }
        Vec3 at = hook.subtract(0, carrier.crane().data().hook.sling + MissileSling.below(sling.round()), 0);
        Vec3 off = at.subtract(carrier.getPosition(partialTick)), way = way(carrier, partialTick);
        pose.pushPose();
        pose.translate(off.x, off.y, off.z);
        pose.mulPose(new Quaternionf().rotateY((float) (Math.atan2(way.x, way.z) + (sling.turned() ? Math.PI : 0))));
        RackedMissiles.renderCentered(sling.round(), Float.POSITIVE_INFINITY, pose, buffers, LevelRenderer.getLightColor(carrier.level(), BlockPos.containing(at)));
        pose.popPose();
    }
}
