package com.wf.combinedassault.render.model;

import com.google.common.collect.MapMaker;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;

import java.util.Map;

/** Client-side drawing state of one vehicle entity; identity-keyed (entity equality is by id). */
public final class VehicleRenderState {

    private static final Map<AbstractVehicle, VehicleRenderState> STATES = new MapMaker().weakKeys().makeMap();

    /** Hull model; null until the display is known. */
    public VehicleModelInstance hull;
    /** Cabin model from inside, null without a cabin display. */
    public VehicleModelInstance cabin;
    /** Epoch ms of the last draw, 0 before the first. */
    public long lastRenderTime;

    private int preparedTick = -1;
    private float preparedPartial;
    private boolean preparedCabin;

    /** True when this frame was already prepared; otherwise records it. */
    public boolean prepared(int tick, float partialTick, boolean cabin) {
        if (tick == preparedTick && partialTick == preparedPartial && cabin == preparedCabin) {
            return true;
        }
        preparedTick = tick;
        preparedPartial = partialTick;
        preparedCabin = cabin;
        return false;
    }

    public static VehicleRenderState of(AbstractVehicle vehicle) {
        return STATES.computeIfAbsent(vehicle, v -> new VehicleRenderState());
    }
}
