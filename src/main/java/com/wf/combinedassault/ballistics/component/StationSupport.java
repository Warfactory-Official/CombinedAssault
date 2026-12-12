package com.wf.combinedassault.ballistics.component;

import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.part.PartUnit;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec2;

/**
 * A station's weak points: SENSOR / AMMO / ELECTRICAL parts it carries ({@code sub_part_unit_ids}), plus the
 * vehicle's carried-by-nothing ones. Hit-model pools of these kinds are not read.
 */
public final class StationSupport {

    /** deg, aim wander at quality 0+ (just above BROKEN); 0 at full health. */
    public static final float MAX_AIM_ERROR = 3.0f;

    private StationSupport() {
    }

    /** 0..1: worst sensor's health ratio; BROKEN => 0; none => 1. */
    public static float sensor(PartUnit<?> station) {
        return worst(station.getVehicle(), station, ComponentKind.SENSOR);
    }

    public static boolean fed(PartUnit<?> station) {
        return worst(station.getVehicle(), station, ComponentKind.AMMO) > 0;
    }

    public static boolean powered(PartUnit<?> station) {
        return worst(station.getVehicle(), station, ComponentKind.ELECTRICAL) > 0;
    }

    /** Remote link ceiling: every sensor and electrical part of the vehicle, whoever carries it. */
    public static float link(AbstractVehicle vehicle) {
        return Math.min(worst(vehicle, null, ComponentKind.SENSOR),
                worst(vehicle, null, ComponentKind.ELECTRICAL) > 0 ? 1 : 0);
    }

    /** Laid-aim offset (x, y deg): two incommensurate sines on vehicle ticks => same on server and client. */
    public static Vec2 aimError(PartUnit<?> station, float quality) {
        if (quality >= 1) {
            return Vec2.ZERO;
        }
        float a = MAX_AIM_ERROR * (1 - quality);
        float t = station.getVehicle().tickCount + station.getVehicle().getId() * 37;
        return new Vec2(a * (0.6f * Mth.sin(t * 0.043f) + 0.4f * Mth.sin(t * 0.117f + 1.3f)),
                a * (0.6f * Mth.sin(t * 0.031f + 2.1f) + 0.4f * Mth.sin(t * 0.089f)));
    }

    /** station null => every part of {@code kind}. */
    private static float worst(AbstractVehicle vehicle, PartUnit<?> station, ComponentKind kind) {
        float worst = 1;
        for (PartUnit<?> part : vehicle.getPartUnits()) {
            if (part.getMaxHealth() <= 0 || ComponentDamage.kind(part) != kind) {
                continue;
            }
            PartUnit<?> carrier = part.getParentPartUnit();
            if (station != null && carrier != null && carrier != station) {
                continue;
            }
            worst = Math.min(worst, ComponentDamage.state(part) == ComponentState.BROKEN ? 0
                    : Mth.clamp(part.getHealth() / part.getMaxHealth(), 0, 1));
        }
        return worst;
    }
}
