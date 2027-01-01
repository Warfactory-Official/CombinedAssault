package com.wf.combinedassault.rocket.flight;

import org.jetbrains.annotations.Nullable;

/**
 * Orbit bought by a cutoff state. With {@code vh} the speed over ground, {@code vy} the climb:
 * <pre>
 * miss = hypot(max(0, SPEED - vh), vy)
 * need = max(0, miss - min(trim, TRIM))          trim = m/s left in the upper stage
 * lost = y < EDGE || need >= SPARE
 * fuel = 1 - need / SPARE                        share of the satellite's tank
 * tier = (vh / SPEED)^2 : < 2 LEO, < 3 MEO, else HEO
 * </pre>
 *
 * @param heading radians, x = cos, z = sin
 * @param fuel    0..1
 */
public record Orbit(Tier tier, double heading, double fuel) {

    public static final double EDGE = 1900;
    public static final double SPEED = 300;
    public static final double TRIM = 20;
    public static final double SPARE = 60;

    public enum Tier {
        LEO, MEO, HEO
    }

    /** @return null = no orbit. Velocity in m/s. */
    @Nullable
    public static Orbit of(double y, double vx, double vy, double vz, double trim) {
        double flat = Math.hypot(vx, vz);
        double need = Math.max(0, Math.hypot(Math.max(0, SPEED - flat), vy) - Math.clamp(trim, 0, TRIM));
        if (y < EDGE || need >= SPARE) {
            return null;
        }
        double energy = flat * flat / (SPEED * SPEED);
        Tier tier = energy < 2 ? Tier.LEO : energy < 3 ? Tier.MEO : Tier.HEO;
        return new Orbit(tier, Math.atan2(vz, vx), 1 - need / SPARE);
    }

    /** m/s an upper stage of {@code stage} still has under {@code payload} kg. */
    public static double trim(Stage stage, double fuel, double payload) {
        if (stage.burnRate() <= 0 || fuel <= 0) {
            return 0;
        }
        return stage.thrust() / stage.burnRate() * Math.log1p(fuel / (stage.dryMass() + payload));
    }
}
