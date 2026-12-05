package com.wf.combinedassault.radar;

import com.wf.combinedassault.ballistics.message.ServerVehicleWarn;
import com.wf.combinedassault.vehicle.ClientTracking;
import com.wf.combinedassault.vehicle.LocalVehiclePlayer;
import com.wf.combinedassault.vehicle.audio.VehicleSounds;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.pojo.WarnType;
import com.wf.combinedassault.vehicle.util.VectorUtil;
import com.wf.wflib.audio.api.AudioCategory;
import com.wf.wflib.audio.api.client.AlertChannel;
import com.wf.wflib.audio.api.client.Cue;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

import java.util.concurrent.ConcurrentHashMap;

public class WarningReceiver {

    public AbstractVehicle vehicle;
    /** Launch > lock; client only. */
    private AlertChannel alerts;
    public ConcurrentHashMap<Integer, WarnTarget> targets = new ConcurrentHashMap<>();

    public WarningReceiver(AbstractVehicle vehicle) {
        this.vehicle = vehicle;
    }

    @OnlyIn(Dist.CLIENT)
    public static void handle(ServerVehicleWarn message) {
        Level level = Minecraft.getInstance().level;
        if (level.getEntity(message.toEntityId) instanceof AbstractVehicle toVehicle
                && toVehicle.equals(LocalVehiclePlayer.instance().vehicle)) {
            // RWR vertical FOV: |pitch| > 45 deg ignored.
            Entity entity = level.getEntity(message.fromEntityId);
            if (entity == null) {
                ClientTracking.ServerEntity serverEntity = ClientTracking.get().serverEntities.get(message.fromEntityId);
                if (serverEntity == null || serverEntity.entity == null) {
                    return;
                }
                entity = serverEntity.entity;
            }
            Vec3 direction = toVehicle.relativeRotDirection(entity.position().subtract(toVehicle.position()), true);
            if (Math.abs(VectorUtil.vecToRot(direction).x) > 45) {
                return;
            }
            WarningReceiver warningReceiver = toVehicle.warningReceiver;
            if (warningReceiver != null) {
                if (message.warnType == WarnType.RADAR_SEARCH) {
                    WarnTarget warnTarget = warningReceiver.targets.get(message.fromEntityId);
                    if (warnTarget != null && warnTarget.warnType != WarnType.RADAR_SEARCH) {
                        return;
                    }
                    Minecraft.getInstance().getSoundManager().play(
                            new Cue(VehicleSounds.RADAR_SEARCH_WARN, AudioCategory.ALERTS, false));
                    warningReceiver.targets.put(message.fromEntityId, new WarnTarget(message.warnType, message.info, System.currentTimeMillis()));
                }
                warningReceiver.targets.put(message.fromEntityId, new WarnTarget(message.warnType, message.info, System.currentTimeMillis()));
            }
        }
    }

    public void tick() {
        targets.values().removeIf(warnTarget -> warnTarget.receivedTime + 500 < System.currentTimeMillis());
        if (alerts == null) {
            alerts = new AlertChannel();
        }
        for (WarnTarget t : targets.values()) {
            if (t.warnType == WarnType.MISSILE_LAUNCH) {
                alerts.want(VehicleSounds.MISSILE_LAUNCH_WARN, 2);
            } else if (t.warnType == WarnType.RADAR_LOCK) {
                alerts.want(VehicleSounds.RADAR_LOCK_WARN, 1);
            }
        }
        alerts.tick();
    }

    public void clear() {
        targets.clear();
        if (alerts != null) {
            alerts.stop();
        }
    }

    public record WarnTarget(WarnType warnType, String info, Long receivedTime) {}

}
