package com.wf.combinedassault.render.model;

import com.wf.combinedassault.render.gem.DirectCargo;
import com.wf.combinedassault.render.gem.VehicleMount;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;

import java.util.List;

/** Client-side drawing state of one vehicle entity, held by it: a model instance refers back to its vehicle. */
public final class VehicleRenderState {

    /** Hull model; null until the display is known. */
    public VehicleModelInstance hull;
    /** Cabin model from inside, null without a cabin display. */
    public VehicleModelInstance cabin;
    /** Epoch ms of the last draw, 0 before the first. */
    public long lastRenderTime;

    /** {@link com.wf.combinedassault.render.gem.DirectHull}'s; null before its first draw. */
    public List<VehicleMount> mounts;
    public final DirectCargo cargo = new DirectCargo();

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
        VehicleRenderState state = (VehicleRenderState) vehicle.renderState;
        if (state == null) {
            state = new VehicleRenderState();
            vehicle.renderState = state;
        }
        return state;
    }
}
