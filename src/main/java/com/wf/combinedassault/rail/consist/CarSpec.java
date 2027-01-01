package com.wf.combinedassault.rail.consist;

/**
 * One car of a train. A car with startTraction, power and adhesiveMass all zero is not a locomotive.
 * {@code bogies}: their centres from the car's middle, m; {@code tracks}: how many it runs on side by side.
 */
public record CarSpec(double length, double emptyMass, double comHeight, double gauge,
                      double maxBrakeForce, double startTraction, double power, double maxSpeed,
                      double adhesiveMass, double bogies, int tracks) {

    public static final int MOST_TRACKS = 16;
    /** Between the centre lines of tracks side by side, m. */
    public static final double SPACING = 7;

    public CarSpec {
        validate(length, emptyMass, comHeight, gauge, maxBrakeForce, startTraction, power, maxSpeed, adhesiveMass);
        if (!(bogies > 0 && bogies <= length / 2)) {
            throw new IllegalArgumentException("bogies=" + bogies);
        }
        if (tracks < 1 || tracks > MOST_TRACKS) {
            throw new IllegalArgumentException("tracks=" + tracks);
        }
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
