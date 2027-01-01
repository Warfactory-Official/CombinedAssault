package com.wf.combinedassault.mine;

import com.wf.combinedassault.tow.TowLinks;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.part.SwitchableUnit;
import com.wf.wflib.compat.api.WarforgeCompat;
import com.wf.wflib.core.api.Turn;
import com.wf.wflib.mine.api.MineEntity;
import com.wf.wflib.recon.api.ReconOwners;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Mine plough: on = raised. Lowered and pulled forward, it buries mines from the vehicle's storage in a row. */
public class MinePloughUnit extends SwitchableUnit<MinePloughData> {

    /** Blocks/tick along the hull. */
    private static final double MOVING = 0.02;
    private static final double REACH_UP = 1.0;
    private static final double REACH_DOWN = 1.5;

    /** Last mine, or where the plough went in. */
    private Vec3 last;
    private BlockPos refused;

    public MinePloughUnit(int index, AbstractVehicle vehicle, MinePloughData data) {
        super(index, vehicle, data);
    }

    @Override
    public boolean defaultOpen() {
        return true;
    }

    @Override
    public void tick() {
        super.tick();
        if (!(vehicle.level() instanceof ServerLevel level)) {
            return;
        }
        if (isOn() || !settled()) {
            last = null;
            refused = null;
            return;
        }
        if (vehicle.getDeltaMovement().dot(Vec3.directionFromRotation(0, vehicle.getYRot())) < MOVING) {
            return;
        }
        Vec3 chute = TowLinks.worldPoint(vehicle, getData().chute);
        if (last == null) {
            last = chute;
        }
        BlockPos cell = BlockPos.containing(chute);
        if (chute.subtract(last).horizontalDistance() < getData().spacing || cell.equals(refused)) {
            return;
        }
        if (lay(level, chute)) {
            last = chute;
            refused = null;
        } else {
            refused = cell;
        }
    }

    @Override
    public void crossed(Turn turn) {
        super.crossed(turn);
        if (last != null) {
            last = turn.point(last);
        }
    }

    private boolean lay(ServerLevel level, Vec3 chute) {
        int slot = stocked();
        Player operator = TowLinks.head(vehicle).getDriver() instanceof Player player ? player : null;
        if (slot < 0) {
            if (operator != null) {
                operator.displayClientMessage(Component.translatable("tips.mine_plough.empty"), true);
            }
            return false;
        }
        BlockHitResult ground = level.clip(new ClipContext(chute.add(0, REACH_UP, 0), chute.add(0, -REACH_DOWN, 0),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, vehicle));
        if (ground.getType() == HitResult.Type.MISS || !WarforgeCompat.excavationVerdict(level,
                operator == null ? null : WarforgeCompat.factionOfPlayer(operator.getUUID()), ground.getBlockPos()).allowed()) {
            return false;
        }
        MineEntity mine = getData().mine.preset().build(level, vehicle.getYRot());
        Vec3 at = ground.getLocation();
        mine.moveTo(at.x, at.y, at.z, vehicle.getYRot(), 0);
        if (!mine.digIn()) {
            return false;
        }
        if (operator != null) {
            mine.setOwnerId(operator.getUUID());
            mine.setTeamId(ReconOwners.owningEntity(operator));
        }
        level.addFreshEntity(mine);
        vehicle.removeItem(slot, 1);
        level.playSound(null, at.x, at.y, at.z, SoundEvents.SHOVEL_FLATTEN, SoundSource.BLOCKS, 0.8f, 0.8f);
        return true;
    }

    private int stocked() {
        for (int i = 0; i < vehicle.getContainerSize(); i++) {
            if (vehicle.getItem(i).is(getData().mine)) {
                return i;
            }
        }
        return -1;
    }
}
