package com.wf.combinedassault.weapon.seeker;

import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.util.VectorUtil;
import com.wf.wflib.core.api.Ground;
import com.wf.wflib.grenade.api.SightBlocker;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

final class SightLine {

    private SightLine() {
    }

    /** {@code target}: level position. An opaque block or a {@link SightBlocker} lies between. */
    static boolean hidden(AbstractVehicle vehicle, Vec3 from, Vec3 target) {
        Ground ground = Ground.of(vehicle.level());
        for (Ground.Leg leg : ground.legs(from, ground.seen(from, target))) {
            if (blocked(vehicle, leg.from(), leg.to())) {
                return true;
            }
            EntityHitResult hit = VectorUtil.hitEntity(vehicle, leg.from(), leg.to());
            if (hit != null && hit.getEntity() instanceof SightBlocker) {
                return true;
            }
        }
        return false;
    }

    static boolean blocked(AbstractVehicle vehicle, Vec3 from, Vec3 to) {
        Level level = vehicle.level();
        BlockHitResult hit = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, vehicle));
        if (hit.getType() == HitResult.Type.MISS) {
            return false;
        }
        BlockPos pos = hit.getBlockPos();
        BlockState state = level.getBlockState(pos);
        return !state.getCollisionShape(level, pos).isEmpty() && state.canOcclude();
    }
}
