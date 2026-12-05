package com.wf.combinedassault.vehicle.control;

import com.wf.combinedassault.vehicle.entity.AbstractVehicle;

/** Attitude set directly by the operator's input, not through the vehicle's control surfaces. */
public interface DirectAttitude {

    /** Degrees the lens sits above the body's forward axis. */
    double cameraTilt();

    /** Operator client, at input sample, before the new keys land in {@code vehicle.controlUnit}. */
    void clientStep(AbstractVehicle vehicle, float turnX, float turnY);
}
