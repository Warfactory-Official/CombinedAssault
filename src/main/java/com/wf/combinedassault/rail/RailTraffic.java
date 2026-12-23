package com.wf.combinedassault.rail;

import com.wf.combinedassault.rail.car.RailCar;
import net.minecraft.server.level.ServerLevel;

import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Consumer;

/** What passes between a dimension's rail tick (main thread) and its cars (the threads of their regions). */
public final class RailTraffic {

    private static final Map<ServerLevel, RailTraffic> LEVELS = new ConcurrentHashMap<>();

    /**
     * A car's place this tick, immutable. Velocity in blocks/tick; {@code speed} m/s toward the car's own front;
     * {@code permitted} m/s, infinite when nothing ahead limits it.
     */
    public record Place(double x, double y, double z, float yaw, float pitch, float roll, double vx, double vy, double vz,
                        double speed, double permitted, double brake, boolean coupledFront, boolean coupledRear) {
    }

    /** What a car asks of its train, in the car's own direction. {@code output}: share of full traction it can give; {@code fill}: 0..1, NaN without a hold; {@code wants}: FE from the track. */
    public record Order(boolean driven, double throttle, int reverser, double trainBrake, double locoBrake, boolean sand,
                        double output, double load, double fill, int wants) {
        static final Order NONE = new Order(false, 0, 0, 1, 1, false, 0, 0, Double.NaN, 0);
    }

    volatile Map<UUID, Place> places = Map.of();
    /** Cars of trains running by schedule and the throttle set there. */
    volatile Map<UUID, Double> automatic = Map.of();
    final Map<UUID, Order> orders = new ConcurrentHashMap<>();
    final Map<UUID, RailCar> live = new ConcurrentHashMap<>();
    /** Steps a car's train has made less the car's own ticks: a region may tick slower than the railway. */
    final Map<UUID, Integer> ahead = new ConcurrentHashMap<>();
    /** Speed a car left the track at, m/s; taken by the car. */
    final Map<UUID, Double> thrown = new ConcurrentHashMap<>();
    /** Drills at work on the ground. */
    public volatile Set<UUID> digging = Set.of();
    /** Drones each pylon car has out. */
    public volatile Map<UUID, Integer> away = Map.of();
    /** Cars under power. */
    public volatile Set<UUID> collecting = Set.of();
    /** FE from the track; taken by the car. */
    public final Map<UUID, Integer> granted = new ConcurrentHashMap<>();
    final Queue<Consumer<RailLevel>> inbox = new ConcurrentLinkedQueue<>();

    private RailTraffic() {
    }

    public static RailTraffic of(ServerLevel level) {
        return LEVELS.computeIfAbsent(level, l -> new RailTraffic());
    }

    static void forget(ServerLevel level) {
        LEVELS.remove(level);
    }

    /** Null off the rails. */
    public Place place(UUID car) {
        return places.get(car);
    }

    /** Throttle of its train when that runs by schedule, else null. */
    public Double automatic(UUID car) {
        return automatic.get(car);
    }

    /** Null unless the car has just left the track. */
    public Double thrown(UUID car) {
        return thrown.remove(car);
    }

    public void order(RailCar car, Order order) {
        ahead.computeIfPresent(car.getUUID(), (id, steps) -> steps > 1 ? steps - 1 : null);
        orders.put(car.getUUID(), order);
        live.put(car.getUUID(), car);
    }

    /** Runs {@code work} in the next rail tick. */
    public void ask(Consumer<RailLevel> work) {
        inbox.add(work);
    }
}
