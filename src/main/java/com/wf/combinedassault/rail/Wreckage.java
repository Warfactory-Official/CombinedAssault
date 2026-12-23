package com.wf.combinedassault.rail;

import com.wf.combinedassault.rail.consist.Consist;
import com.wf.combinedassault.rail.train.Train;
import com.wf.combinedassault.rail.train.Trains;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Couplers with a derailed car at one end or both: they pull until they break. Pushing is contact. */
final class Wreckage {

    private static final double SLACK = 0.04;
    /** N per kg block/tick of impulse a tick. */
    private static final double NEWTONS = 400;
    private static final double STRENGTH = 1.0e6 / NEWTONS;
    /** Blocks open at which it is gone whatever the load. */
    private static final double PARTED = 1.5;
    /**
     * Share of the stretch and of the parting speed taken out a tick. Pulls land a tick late: stable for one coupler while
     * {@code 2 * STOPS + CLOSES < 4}, half that for a car pulled at both ends.
     */
    private static final double CLOSES = 0.2;
    private static final double STOPS = 0.6;

    private static final class Link {
        final UUID a, b;
        final boolean aFront, bFront;
        RailTraffic.Loose lastA, lastB;
        /** Steps each end's train has made since. */
        int stepsA, stepsB;

        Link(UUID a, boolean aFront, UUID b, boolean bFront) {
            this.a = a;
            this.aFront = aFront;
            this.b = b;
            this.bFront = bFront;
        }
    }

    private final List<Link> links = new ArrayList<>();
    /** Cars pulled over, and which way. */
    private final Map<UUID, Vector3d> toppled = new HashMap<>();

    /** Car {@code i} is about to leave its train. */
    void derailed(Train train, int i) {
        List<Train.Car> cars = train.cars();
        if (i > 0) {
            links.add(link(cars.get(i - 1), cars.get(i)));
        }
        if (i + 1 < cars.size()) {
            links.add(link(cars.get(i), cars.get(i + 1)));
        }
    }

    private static Link link(Train.Car ahead, Train.Car behind) {
        return new Link(ahead.id(), ahead.turned(), behind.id(), !behind.turned());
    }

    void forget(UUID car) {
        links.removeIf(l -> l.a.equals(car) || l.b.equals(car));
        toppled.remove(car);
    }

    void uncouple(UUID car, boolean front) {
        links.removeIf(l -> l.a.equals(car) && l.aFront == front || l.b.equals(car) && l.bFront == front);
    }

    /** Which way it was pulled over, or null. */
    Vector3d toppled(UUID car) {
        return toppled.remove(car);
    }

    /** Bits as {@link com.wf.combinedassault.rail.car.RailCar#coupled}. */
    Map<UUID, Integer> coupled() {
        Map<UUID, Integer> out = new HashMap<>();
        for (Link l : links) {
            out.merge(l.a, l.aFront ? 1 : 2, (x, y) -> x | y);
            out.merge(l.b, l.bFront ? 1 : 2, (x, y) -> x | y);
        }
        return Map.copyOf(out);
    }

    /** After the trains have moved. */
    void stepped(Trains trains) {
        for (Link l : links) {
            l.stepsA += trains.stepped(l.a) ? 1 : 0;
            l.stepsB += trains.stepped(l.b) ? 1 : 0;
        }
    }

    void tick(RailTraffic traffic, Trains trains) {
        links.removeIf(l -> !holds(traffic, trains, l));
    }

    private boolean holds(RailTraffic traffic, Trains trains, Link l) {
        RailTraffic.Loose a = trains.of(l.a) == null ? traffic.loose.get(l.a) : null;
        RailTraffic.Loose b = trains.of(l.b) == null ? traffic.loose.get(l.b) : null;
        if (a == null && b == null) {
            return trains.of(l.a) == null || trains.of(l.b) == null;
        }
        if (a != null && a.car().isRemoved() || b != null && b.car().isRemoved()) {
            return false;
        }
        if (a != null && a == l.lastA || b != null && b == l.lastB || a == null && trains.of(l.a) == null || b == null && trains.of(l.b) == null) {
            return true;
        }
        l.lastA = a;
        l.lastB = b;
        End from = a != null ? new End(a, l.aFront) : new End(trains.of(l.a), l.a, traffic.place(l.a), l.aFront);
        End to = b != null ? new End(b, l.bFront) : new End(trains.of(l.b), l.b, traffic.place(l.b), l.bFront);
        // Regions run at their own pace: the end that is ahead goes back to the other's step.
        int ahead = l.stepsA + (a == null ? 0 : a.age()) - l.stepsB - (b == null ? 0 : b.age());
        End later = ahead > 0 ? from : to;
        later.at.sub(new Vector3d(later.velocity).mul(Math.abs(ahead)));
        Vector3d parting = new Vector3d(to.velocity).sub(from.velocity);
        Vector3d way = new Vector3d(to.at).sub(from.at).add(parting);
        double open = way.length() - SLACK;
        if (open <= 0) {
            return true;
        }
        if (open > PARTED) {
            return false;
        }
        way.normalize();
        double take = CLOSES * open + STOPS * parting.dot(way);
        if (take <= 0) {
            return true;
        }
        double pull = take / (from.give(way) + to.give(way));
        if (pull > STRENGTH) {
            return false;
        }
        pull(traffic, trains, from, l.a, way.mul(pull));
        pull(traffic, trains, to, l.b, way.negate());
        return true;
    }

    private void pull(RailTraffic traffic, Trains trains, End end, UUID car, Vector3d impulse) {
        if (end.loose != null) {
            Vector3d spin = new Vector3d(end.arm).cross(impulse).mul(end.loose.inverseInertia());
            traffic.pulls.merge(car, new RailTraffic.Pull(new Vector3d(impulse).mul(end.loose.inverseMass()), spin), RailTraffic.Pull::plus);
            return;
        }
        Train train = trains.of(car);
        int i = train.indexOf(car);
        Consist c = train.consist();
        double along = impulse.dot(end.forward);
        c.nudge(i, along / c.mass(i) * 20 * (train.cars().get(i).turned() ? -1 : 1));
        Vector3d side = new Vector3d(end.forward).mul(-along).add(impulse);
        double up = side.y;
        side.y = 0;
        if (!c.stands(i, side.length() * NEWTONS, up * NEWTONS, RailTraffic.COUPLER)) {
            toppled.put(car, side.normalize());
            trains.derail(car);
        }
    }

    /** One car's end of a coupler; blocks, ticks. */
    private static final class End {
        final RailTraffic.Loose loose;
        final Vector3d at = new Vector3d();
        final Vector3d velocity = new Vector3d();
        /** Loose: from its centre of mass. */
        final Vector3d arm = new Vector3d();
        /** Railed: toward the car's front, the one way it can give. */
        final Vector3d forward = new Vector3d();
        final double inverseMass;

        End(RailTraffic.Loose loose, boolean front) {
            this.loose = loose;
            this.inverseMass = loose.inverseMass();
            at.set(front ? loose.front() : loose.rear());
            arm.set(at).sub(loose.centre());
            velocity.set(loose.spin()).cross(arm).add(loose.velocity());
        }

        End(Train train, UUID car, RailTraffic.Place place, boolean front) {
            this.loose = null;
            int i = train.indexOf(car);
            this.inverseMass = 1 / train.consist().mass(i);
            double yaw = Math.toRadians(place.yaw());
            double pitch = Math.toRadians(place.pitch());
            forward.set(-Math.sin(yaw) * Math.cos(pitch), -Math.sin(pitch), Math.cos(yaw) * Math.cos(pitch));
            at.set(forward).mul(train.consist().length(i) / 2 * (front ? 1 : -1)).add(place.x(), place.y() + RailTraffic.COUPLER, place.z());
            velocity.set(place.vx(), place.vy(), place.vz());
        }

        /** Speed gained along {@code way} per unit of impulse along it. */
        double give(Vector3d way) {
            if (loose == null) {
                double share = way.dot(forward);
                return share * share * inverseMass;
            }
            return inverseMass + new Vector3d(arm).cross(way).mul(loose.inverseInertia()).cross(arm).dot(way);
        }
    }
}
