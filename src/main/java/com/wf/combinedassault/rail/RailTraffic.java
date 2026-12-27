package com.wf.combinedassault.rail;

import com.wf.combinedassault.rail.car.RailCar;
import net.minecraft.server.level.ServerLevel;
import org.joml.Matrix3d;
import org.joml.Vector3d;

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
     * {@code permitted} m/s, infinite when nothing ahead limits it; {@code aside} unbalanced lateral m/s^2, toward its right;
     * {@code time} game time: a region may miss some; {@code frontBogie}, {@code rearBogie}: degrees they are turned under the car.
     */
    public record Place(long time, double x, double y, double z, float yaw, float pitch, float roll, double vx, double vy, double vz,
                        double speed, double aside, double permitted, double brake, boolean coupledFront, boolean coupledRear,
                        boolean underWire, float frontBogie, float rearBogie) {
    }

    /** What a car asks of its train, in the car's own direction. {@code output}: share of full traction it can give; {@code fill}: 0..1, NaN without a hold; {@code wants}: FE from the track. */
    public record Order(boolean driven, double throttle, int reverser, double trainBrake, double locoBrake, boolean sand,
                        double output, double load, double fill, int wants) {
        static final Order NONE = new Order(false, 0, 0, 1, 1, false, 0, 0, Double.NaN, 0);
    }

    /** Couplers above the rail head, as modelled. */
    public static final double COUPLER = 1.2;

    /** How and where a car left the track: world frame, blocks and radians a tick. */
    public record Throw(Place from, Vector3d velocity, Vector3d spin) {
    }

    /**
     * A coupled car off the track as its tick found it, world frame, blocks and ticks. {@code front}, {@code rear}: its
     * couplers; {@code age}: its ticks since it left.
     */
    public record Loose(RailCar car, int age, Vector3d front, Vector3d rear, Vector3d centre, Vector3d velocity, Vector3d spin,
                        double inverseMass, Matrix3d inverseInertia) {
    }

    /** What its couplers add to a derailed car's motion. */
    public record Pull(Vector3d velocity, Vector3d spin) {
        Pull plus(Pull other) {
            return new Pull(new Vector3d(velocity).add(other.velocity), new Vector3d(spin).add(other.spin));
        }
    }

    volatile Map<UUID, Place> places = Map.of();
    /** Cars of trains running by schedule and the throttle set there. */
    volatile Map<UUID, Double> automatic = Map.of();
    final Map<UUID, Order> orders = new ConcurrentHashMap<>();
    final Map<UUID, RailCar> live = new ConcurrentHashMap<>();
    /** Steps a car's train has made less the car's own ticks: a region may tick slower than the railway. */
    final Map<UUID, Integer> ahead = new ConcurrentHashMap<>();
    /** Taken by the car. */
    final Map<UUID, Throw> thrown = new ConcurrentHashMap<>();
    final Map<UUID, Loose> loose = new ConcurrentHashMap<>();
    /** Taken by the car. */
    final Map<UUID, Pull> pulls = new ConcurrentHashMap<>();
    /** Ends of cars held by a coupler with a derailed car on it: 1 front, 2 rear. */
    private volatile Map<UUID, Integer> dragging = Map.of();
    /** Free ends of cars with a block before them they cannot break: 1 front, 2 rear. */
    final Map<UUID, Integer> blocked = new ConcurrentHashMap<>();
    /** Cars of trains that stand at a stop of their schedule. */
    public volatile Set<UUID> atStop = Set.of();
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
    public Throw thrown(UUID car) {
        return thrown.remove(car);
    }

    /** Null when nothing pulled. */
    public Pull pulled(UUID car) {
        return pulls.remove(car);
    }

    public int dragging(UUID car) {
        return dragging.getOrDefault(car, 0);
    }

    public int blocked(UUID car) {
        return blocked.getOrDefault(car, 0);
    }

    public void blocked(UUID car, int ends) {
        if (ends == 0) {
            blocked.remove(car);
        } else {
            blocked.put(car, ends);
        }
    }

    void dragging(Map<UUID, Integer> ends) {
        dragging = ends;
        loose.keySet().retainAll(ends.keySet());
        pulls.keySet().retainAll(ends.keySet());
    }

    public void loose(Loose car) {
        loose.put(car.car().getUUID(), car);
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
