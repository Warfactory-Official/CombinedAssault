package com.wf.combinedassault.hud.widget;

import com.wf.combinedassault.vehicle.LocalVehiclePlayer;
import com.wf.combinedassault.weapon.AbstractVehicleWeapon;
import com.wf.combinedassault.weapon.barrel.GunBarrel;
import com.wf.combinedassault.weapon.ordnance.Munitions;
import com.wf.wflib.round.api.KineticPreset;
import com.wf.wflib.ui.api.ScreenProjection;
import com.wf.wflib.ui.api.UiEval;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** Sight arm gap: spread cone at the current zoom, kick per shot, open while reloading. */
final class SightGap {
    private static final float MIN = 4.5f;
    private static final float MAX = 15;
    /** Clears the reload rings. */
    private static final float RELOADING = 9;
    private static final float KICK = 3;
    private static final float KICK_SECONDS = 0.12f;
    private static final float SETTLE_SECONDS = 0.07f;

    private final float[] at = new float[2];
    private final float[] offset = new float[2];
    private AbstractVehicleWeapon<?> weapon;
    private ItemStack round;
    private float dispersion;
    private int ammo;
    private float kick;
    private float gap = MIN;

    float next(UiEval ev, AbstractVehicleWeapon<?> current, Vec3 hit) {
        float dt = (float) ev.dt();
        kick *= (float) Math.exp(-dt / KICK_SECONDS);
        if (current == null) {
            weapon = null;
            return gap = MIN;
        }
        int left = current.getRemainAmmo();
        if (current == weapon && left < ammo) {
            kick = KICK;
        }
        weapon = current;
        ammo = left;
        float target = current.isReloading() ? RELOADING : MIN;
        target = Math.min(MAX, Math.max(target, spread(ev, current, hit)));
        gap += (target - gap) * (1 - (float) Math.exp(-dt / SETTLE_SECONDS));
        return Math.min(MAX, gap + kick);
    }

    /** Layout units. */
    private float spread(UiEval ev, AbstractVehicleWeapon<?> current, Vec3 hit) {
        if (hit == null || !ScreenProjection.project(hit, at)) {
            return 0;
        }
        GunBarrel barrel = current.barrel();
        float degrees = current.getData().getInaccuracy() + dispersion(current.getLoadedRound())
                + (barrel == null ? 0 : barrel.state().spread(barrel.spec()));
        Vec3 eye = LocalVehiclePlayer.instance().viewOrigin();
        double dx = hit.x - eye.x;
        double dz = hit.z - eye.z;
        double flat = Math.max(1e-6, Math.hypot(dx, dz));
        double r = hit.distanceTo(eye) * degrees * Mth.DEG_TO_RAD / flat;
        if (!ScreenProjection.project(hit.x - dz * r, hit.y, hit.z + dx * r, offset)) {
            return 0;
        }
        return ev.fromHost((float) Math.hypot(offset[0] - at[0], offset[1] - at[1]));
    }

    private float dispersion(ItemStack loaded) {
        if (loaded != round) {
            round = loaded;
            KineticPreset preset = Munitions.kinetic(loaded);
            dispersion = preset == null ? 0 : preset.dispersion();
        }
        return dispersion;
    }
}
