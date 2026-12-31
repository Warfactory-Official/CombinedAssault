package com.wf.combinedassault.indirect;

import com.wf.combinedassault.weapon.AbstractVehicleWeapon;
import com.wf.combinedassault.weapon.VehicleMissile;
import com.wf.combinedassault.weapon.ordnance.Munitions;
import com.wf.combinedassault.weapon.part.WeaponUnit;
import com.wf.combinedassault.weapon.pojo.AimContext;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import com.wf.wflib.core.api.Ground;

/** Package boundary: world-facing calls in, pure arithmetic out. */
public final class IndirectFire {

    /** Degrees. */
    public static final double LAID_TOLERANCE = 0.05;

    /** Traverse axis != trunnion: 1.7 blocks apart at 1024 = 0.1 deg, all of the bearing at 89.9 deg. */
    private static final double AIM_DISTANCE = 1.0E6;

    private IndirectFire() {
    }

    /**
     * Aims at a far point along the laid direction rather than setting mount angles directly, so the gun
     * goes through the normal slew/clamp/sync path and stops at its stop if it can't elevate far enough.
     */
    public static void lay(WeaponUnit unit) {
        GunLaying laying = unit.indirectFire();
        if (!laying.isIndirect()) {
            return;
        }
        unit.aimAlong(laying.direction(), AIM_DISTANCE);
    }

    /**
     * Lay on a point: ballistic solution, or for a self-guided round the bearing at the station's launch
     * elevation. {@code target}: level position. False if unreachable or the station has no indirect fire.
     */
    public static boolean solveTo(WeaponUnit unit, Vec3 target) {
        IndirectFireSpec station = unit.getIndirectFireSpec();
        if (station == null) {
            return false;
        }
        Vec3 muzzle = muzzleOf(unit);
        Vec3 seen = Ground.of(unit.getVehicle().level()).seen(muzzle, target);
        if (selfGuided(unit)) {
            unit.indirectFire().designate(muzzle, seen, station.launchElevation());
            return true;
        }
        RoundSpec spec = specOf(unit);
        return spec != null && unit.indirectFire().solveTo(spec, muzzle, seen);
    }

    /** Round flies its own guidance to the point: nothing to solve. */
    public static boolean selfGuided(WeaponUnit unit) {
        return unit.getCurrentWeapon().orElse(null) instanceof VehicleMissile;
    }

    /** Null if the current weapon's round isn't one the solver understands. */
    @Nullable
    public static RoundSpec specOf(WeaponUnit unit) {
        AbstractVehicleWeapon<?> weapon = unit.getCurrentWeapon().orElse(null);
        if (weapon == null) {
            return null;
        }
        return Munitions.spec(weapon.solutionRound());
    }

    public static Vec3 muzzleOf(WeaponUnit unit) {
        AimContext context = unit.aimContext();
        return context.from;
    }

}
