package com.wf.combinedassault.mine;

import com.wf.combinedassault.tow.TowLinks;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.part.SwitchableUnit;
import com.wf.wflib.core.api.Ground;
import com.wf.wflib.mine.api.MineEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/** Mine flail: on = lowered, its drum turning while the engine runs. Lowered, it sets off every mine its chains reach. */
public class MineFlailUnit extends SwitchableUnit<MineFlailData> {

    private static final int CLODS = 5;
    private static final int BEAT_TICKS = 3;

    public MineFlailUnit(int index, AbstractVehicle vehicle, MineFlailData data) {
        super(index, vehicle, data);
    }

    public boolean spinning() {
        return isOn() && vehicle.isEngineOn();
    }

    @Override
    public void tick() {
        super.tick();
        if (!spinning() || !settled()) {
            return;
        }
        if (vehicle.level() instanceof ServerLevel level) {
            beat(level, Ground.of(level));
        } else {
            throwEarth(vehicle.level());
        }
    }

    public void beat(ServerLevel level, Ground ground) {
        AABB strike = getData().strike;
        double reach = strike.getSize() * 1.5;
        Player driver = vehicle.getDriver() instanceof Player player ? player : null;
        Vec3 here = vehicle.position();
        Vec3 drum = TowLinks.worldPoint(vehicle, strike.getCenter());
        AABB search = ground.leaving(here.x, here.z, drum.x, drum.z).box(AABB.ofSize(drum, reach, reach, reach));
        for (AABB area : ground.areas(search)) {
            for (MineEntity mine : level.getEntitiesOfClass(MineEntity.class, area)) {
                Vector3f at = vehicle.rotYXZ().transformInverse(
                        ground.seen(here, mine.position()).subtract(here.add(vehicle.centerOffset)).toVector3f());
                if (strike.contains(vehicle.centerOffset.add(at.x, at.y, at.z))) {
                    mine.detonateOnCommand(level, driver);
                }
            }
        }
    }

    private void throwEarth(Level level) {
        AABB strike = getData().strike;
        RandomSource random = level.random;
        Vec3 ahead = Vec3.directionFromRotation(0, vehicle.getYRot());
        for (int i = 0; i < CLODS; i++) {
            Vec3 at = TowLinks.worldPoint(vehicle, new Vec3(strike.minX + strike.getXsize() * random.nextDouble(), 0,
                    strike.minZ + strike.getZsize() * random.nextDouble()));
            BlockPos ground = BlockPos.containing(at.x, at.y - 0.3, at.z);
            BlockState state = level.getBlockState(ground);
            if (!state.isAir()) {
                double push = 0.1 + 0.25 * random.nextDouble();
                level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, state), at.x, ground.getY() + 1.05, at.z,
                        ahead.x * push, 0.2 + 0.35 * random.nextDouble(), ahead.z * push);
            }
        }
        if (vehicle.tickCount % BEAT_TICKS == 0) {
            Vec3 at = TowLinks.worldPoint(vehicle, strike.getCenter());
            level.playLocalSound(at.x, at.y, at.z, random.nextBoolean() ? SoundEvents.CHAIN_HIT : SoundEvents.ROOTED_DIRT_BREAK,
                    SoundSource.NEUTRAL, 0.9f, 0.6f + 0.3f * random.nextFloat(), false);
        }
    }
}
