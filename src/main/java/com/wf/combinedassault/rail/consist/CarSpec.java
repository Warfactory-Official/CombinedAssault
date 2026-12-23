package com.wf.combinedassault.rail.consist;

/** One car of a train. A car with startTraction, power and adhesiveMass all zero is not a locomotive. */
public record CarSpec(double length, double emptyMass, double comHeight, double gauge,
                      double maxBrakeForce, double startTraction, double power, double maxSpeed,
                      double adhesiveMass) {

    public CarSpec {
        validate(length, emptyMass, comHeight, gauge, maxBrakeForce, startTraction, power, maxSpeed, adhesiveMass);
    }

    static void validate(double length, double emptyMass, double comHeight, double gauge,
                         double maxBrakeForce, double startTraction, double power, double maxSpeed,
                         double adhesiveMass) {
        if (!(length > 0.0) || !Double.isFinite(length)) {
            throw new IllegalArgumentException("length=" + length);
        }
        if (!(emptyMass > 0.0) || !Double.isFinite(emptyMass)) {
            throw new IllegalArgumentException("emptyMass=" + emptyMass);
        }
        if (!(comHeight > 0.0) || !Double.isFinite(comHeight)) {
            throw new IllegalArgumentException("comHeight=" + comHeight);
        }
        if (!(gauge > 0.0) || !Double.isFinite(gauge)) {
            throw new IllegalArgumentException("gauge=" + gauge);
        }
        if (!(maxBrakeForce >= 0.0) || !Double.isFinite(maxBrakeForce)) {
            throw new IllegalArgumentException("maxBrakeForce=" + maxBrakeForce);
        }
        if (!(startTraction >= 0.0) || !Double.isFinite(startTraction)) {
            throw new IllegalArgumentException("startTraction=" + startTraction);
        }
        if (!(power >= 0.0) || !Double.isFinite(power)) {
            throw new IllegalArgumentException("power=" + power);
        }
        if (!(maxSpeed >= 0.0) || !Double.isFinite(maxSpeed)) {
            throw new IllegalArgumentException("maxSpeed=" + maxSpeed);
        }
        if (!(adhesiveMass >= 0.0) || !Double.isFinite(adhesiveMass)) {
            throw new IllegalArgumentException("adhesiveMass=" + adhesiveMass);
        }
    }
}
