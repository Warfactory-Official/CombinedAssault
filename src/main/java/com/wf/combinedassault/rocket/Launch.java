package com.wf.combinedassault.rocket;

import com.wf.combinedassault.rocket.desk.ControlDeskBlockEntity;
import com.wf.combinedassault.rocket.flight.Orbit;
import com.wf.combinedassault.satellite.SatelliteVehicle;
import com.wf.wflib.orbital.api.OrbitElements;
import com.wf.wflib.orbital.api.OrbitalNet;
import com.wf.wflib.orbital.api.SatSpec;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/** A satellite vehicle becomes an orbital record. */
final class Launch {

    private Launch() {
    }

    /** One tick: the record exists and the vehicle is gone, or neither. */
    static void hand(ServerLevel level, SatelliteVehicle vehicle, Orbit orbit, Mission mission, @Nullable Player operator) {
        String callsign = vehicle.payload().getPath().toUpperCase(Locale.ROOT).replace("_RADAR", "") + "-" + (OrbitalNet.all(level).size() + 1);
        SatSpec spec = SatSpec.of(vehicle.payload()).netId(mission.netId()).owner(mission.owner()).station(mission.station())
                .callsign(callsign).body(vehicle.getDisplayId());
        long now = level.getGameTime();
        Vec3 at = vehicle.position();
        OrbitElements elements = switch (orbit.tier()) {
            case LEO -> OrbitElements.leo(now, at.x, at.z, orbit.heading());
            case MEO -> OrbitElements.meo(now, at.x, at.z, orbit.heading());
            case HEO -> OrbitElements.heo(now, at.x, at.z, orbit.heading());
        };
        OrbitalNet.orbit(level, spec, elements, vehicle.report(), orbit.fuel());
        vehicle.discard();
        tell(level, mission, operator, Component.translatable("tips.combinedassault.rocket.orbit", callsign, orbit.tier().name(),
                Math.round(Math.toDegrees(orbit.heading()) + 450) % 360, Math.round(orbit.fuel() * 100)));
    }

    /** To the operator, and kept at their desk. */
    static void tell(ServerLevel level, Mission mission, @Nullable Player operator, Component report) {
        if (operator != null) {
            operator.sendSystemMessage(report);
        }
        if (mission.desk() != null && level.getBlockEntity(mission.desk()) instanceof ControlDeskBlockEntity desk) {
            desk.report(report);
        }
    }
}
