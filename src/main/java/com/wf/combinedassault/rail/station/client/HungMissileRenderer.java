package com.wf.combinedassault.rail.station.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.wf.combinedassault.rail.station.Lifting;
import com.wf.combinedassault.tow.MissileSling;
import com.wf.combinedassault.weapon.ordnance.RackedMissiles;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

/** Missile on a crane's pads; the crane itself: {@link CraneVisual}. */
public final class HungMissileRenderer<T extends BlockEntity & Lifting.Machine> implements BlockEntityRenderer<T> {

    private static final int VIEW = 128;

    @Override
    public void render(T machine, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        MissileSling missile = machine.lifting().missile();
        if (!machine.assembled() || !missile.loaded()) {
            return;
        }
        Vec3 at = machine.lifting().hanging(machine.middle(), machine.lift(), 0, MissileSling.below(missile.round()), 0, partial);
        BlockPos core = machine.getBlockPos();
        pose.pushPose();
        pose.translate(at.x - core.getX(), at.y - core.getY(), at.z - core.getZ());
        pose.mulPose(new Quaternionf().rotateY((float) Math.toRadians(-90 - machine.lift().toYRot())).mul(machine.lifting().leaning(partial))
                .rotateY(missile.turned() ? (float) Math.PI : 0));
        RackedMissiles.renderCentered(missile.round(), Float.POSITIVE_INFINITY, pose, buffers, LevelRenderer.getLightColor(machine.getLevel(), BlockPos.containing(at)));
        pose.popPose();
    }

    @Override
    public int getViewDistance() {
        return VIEW;
    }

    @Override
    public AABB getRenderBoundingBox(T machine) {
        return AABB.ofSize(machine.lifting().hanging(machine.middle(), machine.lift(), 0, 0, 0, 1), 24, 24, 24);
    }

    @Override
    public boolean shouldRenderOffScreen(T machine) {
        return true;
    }
}
