package com.wf.combinedassault.rocket.flight;

/**
 * One joinable part, standing on its origin, +y to the nose. SI units.
 *
 * @param thrust   N at full throttle, along the whole rocket's axis whatever the part's own lean; 0 = no engine
 * @param burnRate kg/s at full throttle
 * @param gimbal   rad the engine swings either way
 * @param dragArea m^2 x coefficient, met nose first
 */
public record Stage(String id, double dryMass, double fuelMass, double length, double radius, double thrust,
                    double burnRate, double gimbal, double dragArea) {

    public Stage {
        if (!(dryMass > 0) || !(fuelMass >= 0) || !(length > 0) || !(radius > 0) || !(thrust >= 0) || !(burnRate >= 0)
                || !(gimbal >= 0) || !(dragArea >= 0)) {
            throw new IllegalArgumentException("rocket stage " + id);
        }
        if (thrust > 0 && burnRate == 0) {
            throw new IllegalArgumentException("rocket stage " + id + ": thrust without burn rate");
        }
    }
}
