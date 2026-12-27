package com.wf.combinedassault.rail.train;

import com.wf.combinedassault.rail.consist.CarSpec;
import com.wf.combinedassault.rail.consist.Consist;
import com.wf.combinedassault.rail.consist.Controls;
import com.wf.combinedassault.rail.geom.TrackSample;
import com.wf.combinedassault.rail.net.Occupancy;
import com.wf.combinedassault.rail.net.RailNetwork;
import com.wf.combinedassault.rail.net.TrackCursor;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.IntPredicate;

/** Every train of one network. */
public final class Trains {

    private static final double TICK = 0.05;
    /** Overlap that counts as contact: freshly uncoupled cars stand closer than their couplers' slack. */
    private static final double CONTACT = 0.1;
    /** Deceleration assumed when warning of a curve ahead, m/s^2. */
    private static final double WARNING_BRAKE = 0.5;
    /** Share of the derailing lateral acceleration a curve's limit allows. */
    private static final double CURVE_MARGIN = 0.5;

    /** Below this a car stands in a gap instead of leaving the track, m/s. */
    private static final double ROLLS_OVER_GAP = 0.5;

    /** Speed a car can lose in one blow and stay on the track, m/s. */
    public static final double JOLT = 3;

    /** What a buffer stop takes before it gives way, J: 200 t at 5 m/s. */
    public static final double BUFFER = 2.5e6;

    private final RailNetwork net;
    private final Occupancy occupancy = new Occupancy();
    private final Map<Integer, Train> trains = new TreeMap<>();
    private final Map<UUID, Train> byCar = new HashMap<>();
    private final Set<UUID> thrown = new HashSet<>();
    private final Set<Integer> rammed = new TreeSet<>();
    private final Map<UUID, Bump> bumps = new HashMap<>();
    private IntPredicate buffered = end -> false;
    private BiPredicate<UUID, Boolean> blocked = (car, front) -> false;

    public Trains(RailNetwork net) {
        this.net = net;
    }

    /** Whether something on the track holds a car's front, or its rear. */
    public void blocked(BiPredicate<UUID, Boolean> end) {
        blocked = end;
    }

    /** Whether a buffer stop closes an edge end. */
    public void buffers(IntPredicate atEnd) {
        buffered = atEnd;
    }

    /** {@code lost} of {@code speed} went into a buffer stop, m/s. */
    public record Bump(double lost, double speed) {
    }

    /** Cars that ran into a buffer stop since the last call. */
    public Map<UUID, Bump> bumps() {
        Map<UUID, Bump> out = Map.copyOf(bumps);
        bumps.clear();
        return out;
    }

    /** Edge ends whose buffer stop gave way since the last call. */
    public List<Integer> rammed() {
        List<Integer> out = List.copyOf(rammed);
        rammed.clear();
        return out;
    }

    public Collection<Train> all() {
        return Collections.unmodifiableCollection(trains.values());
    }

    public Train of(UUID car) {
        return byCar.get(car);
    }

    public boolean holds(int edge) {
        return trains.values().stream().anyMatch(t -> t.path.holds(edge));
    }

    public void edgeCut(int edge, double cut, int rest) {
        for (Train train : trains.values()) {
            train.path.edgeCut(edge, cut, rest);
            settle(train);
        }
    }

    public boolean room(CarSpec spec, TrackCursor middle) {
        return free(new TrainPath(net, middle, 0), spec.length() / 2);
    }

    private boolean free(TrainPath path, double half) {
        return path.cover(-half, half) && path.taken(occupancy, -1, -half, half) == -1;
    }

    /** A car alone, its middle at {@code middle}; null when the track there is too short or taken. */
    public Train place(UUID car, CarSpec spec, double load, TrackCursor middle) {
        double half = spec.length() / 2;
        TrainPath path = new TrainPath(net, middle, 0);
        if (!free(path, half)) {
            return null;
        }
        Consist consist = new Consist(new CarSpec[] {spec}, half, 0);
        consist.setLoad(0, load);
        return add(consist, path, List.of(new Train.Car(car, false)));
    }

    /** Takes a car out; what was on either side of it goes on as separate trains. */
    public void remove(UUID car) {
        Train train = byCar.get(car);
        if (train == null) {
            return;
        }
        thrown.remove(car);
        int at = train.indexOf(car);
        if (at + 1 < train.cars.size()) {
            split(train, at);
        }
        Train last = train;
        if (at > 0) {
            last = split(train, at - 1);
        }
        drop(last);
    }

    /** A blow that takes {@code lost} m/s off a car. */
    public void jolt(UUID car, double lost) {
        Train train = byCar.get(car);
        if (train != null) {
            train.consist.slow(train.indexOf(car), lost);
            if (lost > JOLT) {
                thrown.add(car);
            }
        }
    }

    public void derail(UUID car) {
        if (byCar.containsKey(car)) {
            thrown.add(car);
        }
    }

    /** Uncouples behind car {@code gap}; the train keeps the front part. */
    public Train split(Train train, int gap) {
        train.revision++;
        Consist behind = train.consist.splitAt(gap);
        List<Train.Car> cars = train.cars;
        train.cars = List.copyOf(cars.subList(0, gap + 1));
        Train rest = add(behind, train.path.copy(), List.copyOf(cars.subList(gap + 1, cars.size())));
        settle(train);
        return rest;
    }

    /** A train other than {@code than} on the stretch, or -1. */
    int occupant(int edge, double from, double to, int than) {
        return occupancy.occupant(edge, from, to, than);
    }

    /** One tick; {@code controls} are in the train's own direction, null holds the train where it is. */
    public void tick(Function<Train, Controls> controls, double adhesion) {
        for (Train train : List.copyOf(trains.values())) {
            Controls set = controls.apply(train);
            train.stepped = set != null;
            if (set == null) {
                continue;
            }
            double head = train.consist.head();
            double tail = train.consist.tail();
            train.consist.step(train.path, set, adhesion, TICK);
            hold(train, head, tail);
            for (int gap = train.consist.partedAt(); gap != -1; gap = train.consist.partedAt()) {
                split(train, gap);
            }
        }
        for (Train train : trains.values()) {
            settle(train);
        }
        for (Train train : List.copyOf(trains.values())) {
            while (trains.get(train.id) == train && meet(train)) {
                // One join can bring the next train into reach.
            }
        }
    }

    /** Undoes a step into something on the track. */
    private void hold(Train train, double head, double tail) {
        Consist c = train.consist;
        Train.Car first = train.cars.getFirst();
        Train.Car last = train.cars.getLast();
        if (c.head() > head && blocked.test(first.id(), !first.turned())) {
            c.stopShifted(head - c.head());
        } else if (c.tail() < tail && blocked.test(last.id(), last.turned())) {
            c.stopShifted(tail - c.tail());
        }
    }

    /** Whether the train of {@code car} moved in the last tick; false off the track. */
    public boolean stepped(UUID car) {
        Train train = byCar.get(car);
        return train != null && train.stepped;
    }

    /** Cars that tip, climb the rail or run onto broken track; they are still in their trains. */
    public List<UUID> derailing() {
        List<UUID> out = new ArrayList<>();
        for (Train train : trains.values()) {
            Consist c = train.consist;
            for (int i = 0; i < train.cars.size(); i++) {
                TrackCursor at = train.path.cursor(c.position(i));
                if (thrown.contains(train.cars.get(i).id()) || c.tipRatio(i) > 1 || c.climbRatio(i) > 1 || Math.abs(c.speed(i)) > ROLLS_OVER_GAP && net.broken(at.edge, at.chainage)) {
                    out.add(train.cars.get(i).id());
                }
            }
        }
        return out;
    }

    /** Path and occupancy follow the consist; at the end of the track it stops, or its leading car leaves. */
    private void settle(Train train) {
        Consist c = train.consist;
        if (!train.path.cover(c.tail(), c.head())) {
            boolean ahead = c.head() > train.path.to();
            double by = ahead ? train.path.to() - c.head() : train.path.from() - c.tail();
            int leading = ahead ? 0 : train.cars.size() - 1;
            int end = endOfTrack(train.path.cursor(ahead ? train.path.to() : train.path.from()));
            if (end != -1 && !rammed.contains(end) && buffered.test(end)) {
                double energy = c.energy();
                double share = Math.sqrt(Math.max(0, 1 - BUFFER / energy));
                double speed = Math.abs(c.speed(leading));
                if (speed > 0) {
                    bumps.put(train.cars.get(leading).id(), new Bump(speed * (1 - share), speed));
                }
                c.keep(share);
                if (energy > BUFFER) {
                    rammed.add(end);
                }
            }
            if (Math.abs(c.speed(leading)) > ROLLS_OVER_GAP) {
                c.shift(by);
                thrown.add(train.cars.get(leading).id());
            } else {
                c.stopShifted(by);
            }
        }
        train.path.occupy(occupancy, train.id, c.tail(), c.head());
    }

    /** -1 where broken track stops the path. */
    private int endOfTrack(TrackCursor at) {
        double toEnd = net.shape(at.edge).length() - at.chainage;
        return Math.min(at.chainage, toEnd) > 1e-3 ? -1 : RailNetwork.end(at.edge, toEnd < at.chainage);
    }

    private boolean meet(Train a) {
        double tail = a.consist.tail();
        double head = a.consist.head();
        int other = a.path.taken(occupancy, a.id, tail, head);
        if (other == -1) {
            return false;
        }
        Train b = trains.get(other);
        double front = a.path.locate(b.path.cursor(b.consist.head()));
        double back = a.path.locate(b.path.cursor(b.consist.tail()));
        boolean frontIn = front > tail + CONTACT && front < head - CONTACT;
        boolean backIn = back > tail + CONTACT && back < head - CONTACT;
        if (!frontIn && !backIn) {
            return false;
        }
        double at = frontIn && (!backIn || Math.min(head - front, front - tail) < Math.min(head - back, back - tail)) ? front : back;
        boolean atHead = head - at < at - tail;
        if (atHead == (at == front)) {
            b.consist.reverse();
            b.path.reverse();
            List<Train.Car> cars = new ArrayList<>();
            for (Train.Car car : b.cars) {
                cars.add(0, new Train.Car(car.id(), !car.turned()));
            }
            b.cars = List.copyOf(cars);
            b.revision++;
        }
        join(atHead ? b : a, atHead ? a : b);
        return true;
    }

    private void join(Train front, Train behind) {
        double was = behind.consist.head();
        double shift = front.path.locate(behind.path.cursor(was)) - was;
        front.path.extendBack(behind.path, shift);
        front.revision++;
        front.consist.couple(behind.consist);
        List<Train.Car> cars = new ArrayList<>(front.cars);
        cars.addAll(behind.cars);
        front.cars = List.copyOf(cars);
        drop(behind);
        front.cars.forEach(car -> byCar.put(car.id(), front));
        settle(front);
    }

    private Train add(Consist consist, TrainPath path, List<Train.Car> cars) {
        int id = 0;
        while (trains.containsKey(id)) {
            id++;
        }
        Train train = new Train(id, consist, path, cars);
        trains.put(id, train);
        cars.forEach(car -> byCar.put(car.id(), train));
        settle(train);
        return train;
    }

    private void drop(Train train) {
        occupancy.clear(train.id);
        trains.remove(train.id);
        train.cars.forEach(car -> byCar.remove(car.id(), train));
    }

    /** Speed the curves within braking distance allow right now, m/s; infinite on clear track. */
    public double permitted(Train train) {
        return permitted(train, train.consist.speed(0) >= 0 ? 1 : -1);
    }

    double permitted(Train train, int way) {
        Consist c = train.consist;
        double v = c.speed(0);
        double reach = v * v / (2 * WARNING_BRAKE) + 50;
        TrainPath ahead = train.path.copy();
        double from = way > 0 ? c.tail() : c.tail() - reach;
        double to = way > 0 ? c.head() + reach : c.head();
        boolean open = ahead.cover(from, to);
        double end = way > 0 ? ahead.to() - c.head() : c.tail() - ahead.from();
        from = Math.max(from, ahead.from());
        to = Math.min(to, ahead.to());
        double allowed = CURVE_MARGIN * c.lateralLimit();
        double limit = open ? Double.POSITIVE_INFINITY : Math.sqrt(2 * WARNING_BRAKE * Math.max(0, end));
        TrackSample s = new TrackSample();
        for (double at = from; at <= to; at += 4) {
            ahead.sample(at, s);
            if (s.curvature != 0) {
                double away = Math.max(0, way > 0 ? at - c.head() : c.tail() - at);
                limit = Math.min(limit, Math.sqrt(allowed / Math.abs(s.curvature) + 2 * WARNING_BRAKE * away));
            }
        }
        return limit;
    }

    public byte[] toBytes() {
        List<byte[]> parts = new ArrayList<>();
        int size = 4;
        for (Train t : trains.values()) {
            byte[] consist = t.consist.toBytes();
            byte[] path = t.path.toBytes();
            ByteBuffer b = ByteBuffer.allocate(12 + consist.length + path.length + 17 * t.cars.size());
            b.putInt(consist.length).put(consist).putInt(path.length).put(path).putInt(t.cars.size());
            for (Train.Car car : t.cars) {
                b.putLong(car.id().getMostSignificantBits()).putLong(car.id().getLeastSignificantBits());
                b.put((byte) (car.turned() ? 1 : 0));
            }
            parts.add(b.array());
            size += b.capacity();
        }
        ByteBuffer out = ByteBuffer.allocate(size).putInt(parts.size());
        parts.forEach(out::put);
        return out.array();
    }

    public static Trains fromBytes(byte[] data, RailNetwork net) {
        Trains trains = new Trains(net);
        ByteBuffer in = ByteBuffer.wrap(data);
        for (int n = in.getInt(); n > 0; n--) {
            byte[] consist = new byte[in.getInt()];
            in.get(consist);
            byte[] path = new byte[in.getInt()];
            in.get(path);
            List<Train.Car> cars = new ArrayList<>();
            for (int k = in.getInt(); k > 0; k--) {
                cars.add(new Train.Car(new UUID(in.getLong(), in.getLong()), in.get() != 0));
            }
            trains.add(Consist.fromBytes(consist), TrainPath.fromBytes(path, net), List.copyOf(cars));
        }
        return trains;
    }
}
