package com.wf.combinedassault.vehicle;

import com.wf.combinedassault.radar.RadarConfig;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.entity.RemoteTickEntity;
import com.wf.combinedassault.vehicle.part.PartUnit;
import com.wf.combinedassault.vehicle.util.VectorUtil;
import com.wf.wflib.missile.api.MissileEntity;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.apache.commons.lang3.tuple.Pair;

import java.util.concurrent.ConcurrentHashMap;

/** Client-side lookups for the HUD and radar: what the camera points at, radar contacts, own missiles. */
public final class ClientTracking {

    private static final double OWN_MISSILE_RANGE = 1024.0;
    private static final ClientTracking instance = new ClientTracking();

    public static ClientTracking get() {
        return instance;
    }

    public AbstractVehicle lookAtVehicle;
    public PartUnit<?> lookAtPartUnit;
    public final ConcurrentHashMap<Integer, ServerEntity> serverEntities = new ConcurrentHashMap<>();
    /** Own guided rounds in flight (HUD "homing"), last tick seen. */
    public final ConcurrentHashMap<MissileEntity, Integer> missiles = new ConcurrentHashMap<>();

    /** Server's {@code ServerBroadcastEntities} reach of a contact; 1 when it sent none. */
    public float reach(Entity entity) {
        ServerEntity known = serverEntities.get(entity.getId());
        return known == null ? 1 : known.reach;
    }

    public static class ServerEntity {
        public Entity entity;
        public Integer updateTick;
        public float reach = 1;
    }

    /** @param viewPitchOffset camera pitch the view adds on top of the aim, degrees */
    public void tick(Player player, float viewPitchOffset) {
        lookAt(player, viewPitchOffset);
        serverEntities.values().forEach(serverEntity -> {
            if (serverEntity.entity instanceof RemoteTickEntity entity) {
                entity.remoteTick();
            }
        });
    }

    private void lookAt(Player player, float viewPitchOffset) {
        Camera camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        Vec3 start = camera.getPosition();
        Vec3 end = start.add(VectorUtil.rotToVec(camera.getXRot() - viewPitchOffset, camera.getYRot())
                .normalize().scale(LocalVehiclePlayer.renderDistance()));
        Pair<Entity, Vec3> hit = VectorUtil.hitObbPosition(player, start, end);
        if (hit != null) {
            if (hit.getLeft() instanceof AbstractVehicle vehicle && !vehicle.equals(player.getVehicle())) {
                lookAtVehicle = vehicle;
                lookAtPartUnit = VectorUtil.pickPartUnit(vehicle, start, end);
            }
        } else {
            lookAtVehicle = null;
            lookAtPartUnit = null;
        }
    }

    public void prune(Player player) {
        serverEntities.values().removeIf(serverEntity -> serverEntity.updateTick + RadarConfig.get().broadcastInterval() * 5 < player.tickCount);
        for (MissileEntity missile : player.level().getEntitiesOfClass(MissileEntity.class,
                player.getBoundingBox().inflate(OWN_MISSILE_RANGE), m -> m.getOwner() == player)) {
            missiles.put(missile, player.tickCount);
        }
        missiles.values().removeIf(tickCount -> tickCount + 2 < player.tickCount);
    }

    public void clear() {
        serverEntities.clear();
        missiles.clear();
    }
}
