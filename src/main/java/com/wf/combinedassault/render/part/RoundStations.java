package com.wf.combinedassault.render.part;

import com.mojang.blaze3d.vertex.PoseStack;
import com.wf.combinedassault.render.model.VehicleModelInstance;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.part.PartUnit;
import com.wf.combinedassault.weapon.AbstractVehicleWeapon;
import com.wf.combinedassault.weapon.VehicleMissile;
import com.wf.combinedassault.weapon.ordnance.RackedMissiles;
import com.wf.combinedassault.weapon.part.MissileHolderUnit;
import com.wf.combinedassault.weapon.part.WeaponUnit;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

import java.util.List;

/**
 * Weapons with {@code round_bones}: bone i shows a round while {@code i >= bones - remaining}. Missiles use their
 * carried model even for the default load. Other weapons keep their baked default stores. The bone origin is the
 * round centre, +Z is the nose.
 */
@OnlyIn(Dist.CLIENT)
public final class RoundStations {

    private RoundStations() {
    }

    /** After the animation pose (scripts toggle the same bones), before publish. */
    public static void apply(AbstractVehicle vehicle, VehicleModelInstance model) {
        hideLoaded(vehicle, model);
        forEach(vehicle, (weapon, bones) -> {
            boolean own = drawsOwn(weapon);
            int fired = bones.size() - weapon.getRemainAmmo();
            for (int i = 0; i < bones.size(); i++) {
                String name = bones.get(i);
                boolean cap = own && tubeCap(model.model().storeSize(model.boneIndex(name)));
                model.setBoneVisible(name, (!own || cap) && i >= fired);
            }
        });
    }

    private static void hideLoaded(AbstractVehicle vehicle, VehicleModelInstance model) {
        for (PartUnit<?> part : vehicle.getPartUnits()) {
            if (part instanceof MissileHolderUnit holder && !part.isDetached()) {
                List<List<String>> hides = holder.getData().getHideLoaded();
                for (int slot = 0; slot < hides.size(); slot++) {
                    for (String node : hides.get(slot)) {
                        model.setBoneVisible(node, !holder.isLoaded(slot));
                    }
                }
            }
        }
    }

    /** Pose: vehicle render frame (model root). */
    public static void render(AbstractVehicle vehicle, VehicleModelInstance model, PoseStack poseStack,
                              MultiBufferSource buffers, int light) {
        if (!model.posed()) {
            return;
        }
        forEach(vehicle, (weapon, bones) -> {
            if (!drawsOwn(weapon)) {
                return;
            }
            ItemStack round = weapon.solutionRound();
            var reload = weapon.getData().getReload();
            int fired = bones.size() - weapon.getRemainAmmo();
            for (int i = Math.max(0, fired); i < bones.size(); i++) {
                int bone = model.boneIndex(bones.get(i));
                if (bone < 0) {
                    continue;
                }
                Vec3 size = model.model().storeSize(bone);
                if (tubeCap(size)) continue;
                float length = weapon instanceof VehicleMissile && reload != null
                        ? RackedMissiles.fittedLength(round, reload.defaultRound(), size) : Float.POSITIVE_INFINITY;
                poseStack.pushPose();
                model.mulGlobalTransform(poseStack, bone);
                RackedMissiles.renderCentered(round, length, poseStack, buffers, light);
                poseStack.popPose();
            }
        });
    }

    // Ka-52 and Mi-24 round bones are short covers at the tube mouth, not missile centres.
    private static boolean tubeCap(Vec3 size) {
        return size.z > 0 && size.z < 0.5;
    }

    private static boolean drawsOwn(AbstractVehicleWeapon<?> weapon) {
        ItemStack round = weapon.solutionRound();
        var reload = weapon.getData().getReload();
        return RackedMissiles.canRender(round)
                && (weapon instanceof VehicleMissile || reload == null
                || !ItemStack.isSameItemSameComponents(round, reload.defaultRound()));
    }

    private interface Visitor {
        void visit(AbstractVehicleWeapon<?> weapon, List<String> bones);
    }

    private static void forEach(AbstractVehicle vehicle, Visitor visitor) {
        for (PartUnit<?> part : vehicle.getPartUnits()) {
            if (part instanceof WeaponUnit unit && !part.isDetached()) {
                for (AbstractVehicleWeapon<?> weapon : unit.getIndexedWeapons()) {
                    if (!weapon.getRoundBones().isEmpty()) {
                        visitor.visit(weapon, weapon.getRoundBones());
                    }
                }
            }
        }
    }
}
