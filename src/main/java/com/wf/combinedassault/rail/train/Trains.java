package com.wf.combinedassault.rail.train;

import com.wf.combinedassault.rail.consist.CarSpec;
import com.wf.combinedassault.rail.consist.Consist;
import com.wf.combinedassault.rail.consist.Controls;
import com.wf.combinedassault.rail.geom.TrackSample;
import com.wf.combinedassault.rail.map.TrackKind;
import com.wf.combinedassault.rail.net.Occupancy;
import com.wf.combinedassault.rail.net.RailNetwork;
import com.wf.combinedassault.rail.net.TrackCursor;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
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

    /** Sine of the angle a bogie turns under its car at most. */
    private static final double TURNS = Math.sin(Math.toRadians(15));
    /** Bogies closer to the car's middle turn on every curve that can be laid. */
    private static final double SHORT = TURNS * TrackKind.RAILS.minRadius;

    /** Track a bogie needs beyond its centre, m: the rocket erector at the end of a launch pad's track stands in line with the pad. */
    private static final double WHEELS = 2.4;

    /** Track under a point, facing {@code heading}; null when none runs there that way. */
    public interface Ground {
        TrackCursor at(double x, double y, double z, double heading);
    }

    /** Why a train cannot go on along laid track. */
    public enum Refusal { TIGHT, NO_TRACK }

    private final RailNetwork net;
    private final Occupancy occupancy = new Occupancy();
    private final Map<Integer, Train> trains = new TreeMap<>();
    private final Map<UUID, Train> byCar = new HashMap<>();
    private final Set<UUID> thrown = new HashSet<>();
    private final Set<Integer> rammed = new TreeSet<>();
    private final Map<UUID, Bump> bumps = new HashMap<>();
    private IntPredicate buffered = end -> false;
    private BiPredicate<UUID, Boolean> blocked = (car, front) -> false;
    private Ground ground = (x, y, z, heading) -> null;
    private final Map<UUID, Refusal> refused = new HashMap<>();

    public Trains(RailNetwork net) {
        this.net = net;
    }

    /** Whether something on the track holds a car's front, or its rear. */
    public void blocked(BiPredicate<UUID, Boolean> end) {
        blocked = end;
    }

    /** Where the other tracks of a car on several are looked for. */
    public void ground(Ground ground) {
        this.ground = ground;
        for (Train train : trains.values()) {
            train.besideAt = Double.NaN;
            settle(train);
        }
    }

    /** Cars at which a train stopped before track they cannot take, since the last call. */
    public Map<UUID, Refusal> refused() {
        Map<UUID, Refusal> out = Map.copyOf(refused);
        refused.clear();
        return out;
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
        return trains.values().stream().anyMatch(t -> t.path.holds(edge) || t.beside.stream().anyMatch(s -> s.edge == edge));
    }

    public void edgeCut(int edge, double cut, int rest) {
        for (Train train : trains.values()) {
            train.path.edgeCut(edge, cut, rest);
            train.besideAt = Double.NaN;
            settle(train);
        }
    }

    public boolean room(CarSpec spec, TrackCursor middle) {
        return spec.tracks() == 1 && free(new TrainPath(net, middle, 0), spec);
    }

    private boolean free(TrainPath path, CarSpec spec) {
        double half = spec.length() / 2;
        path.cover(-half, half);
        return half - path.to() <= over(path, spec.length(), spec.bogies(), true) && path.from() + half <= over(path, spec.length(), spec.bogies(), false)
                && path.taken(occupancy, -1, -half, half) == -1;
    }

    /** A car alone, its middle at {@code middle}; null when the track there is too short, too tight or taken, or lacks one beside it that the car needs. */
    public Train place(UUID car, CarSpec spec, double load, TrackCursor middle) {
        double half = spec.length() / 2;
        TrainPath path = new TrainPath(net, middle, 0);
        if (!free(path, spec)) {
            return null;
        }
        Train.Car stands = null;
        for (int lead = 0; lead < spec.tracks() && stands == null; lead++) {
            Train.Car tried = new Train.Car(car, false, spec.bogies(), spec.tracks(), lead);
            if (refusal(path, tried, spec.bogies()) == null && refusal(path, tried, -spec.bogies()) == null
                    && beside(path, tried, 0, half).stream().noneMatch(s -> occupancy.occupant(s.edge, s.from, s.to, -1) != -1)) {
                stands = tried;
            }
        }
        if (stands == null) {
            return null;
        }
        Consist consist = new Consist(new CarSpec[] {spec}, half, 0);
        consist.setLoad(0, load);
        return add(consist, path, List.of(stands));
    }

    /** How far an end of a long car may hang out past the end of its track: its wheels stay on. Not through a buffer stop. */
    private double over(TrainPath path, double length, double bogies, boolean front) {
        double over = length / 2 - bogies - WHEELS;
        if (bogies <= SHORT || over <= 0) {
            return 0;
        }
        int end = endOfTrack(path.cursor(front ? path.to() : path.from()));
        return end == -1 || buffered.test(end) && !rammed.contains(end) ? 0 : over;
    }

    /** Extends a train's path under it; how far its front, or else its rear, is past where it can stand: 0 = on track, rear negative. */
    private double past(Train train) {
        Consist c = train.consist;
        TrainPath path = train.path;
        if (path.cover(c.tail(), c.head())) {
            return 0;
        }
        int last = train.cars.size() - 1;
        double front = c.head() - path.to();
        if (front > 0) {
            front = Math.max(0, front - over(path, c.length(0), train.cars.getFirst().bogies(), true));
        }
        if (front > 0) {
            return front;
        }
        double rear = path.from() - c.tail();
        return rear > 0 ? Math.min(0, over(path, c.length(last), train.cars.getLast().bogies(), false) - rear) : 0;
    }

    /** Null when a bogie at train chainage {@code s} runs there. */
    private Refusal refusal(TrainPath path, Train.Car car, double s) {
        if (car.bogies() <= SHORT && car.tracks() == 1) {
            return null;
        }
        path.sample(s, sample);
        if (Math.abs(sample.curvature) * car.bogies() > TURNS) {
            return Refusal.TIGHT;
        }
        for (int track = 0; track < car.tracks(); track++) {
            if (track != car.lead() && across(car.aside(track)) == null) {
                return Refusal.NO_TRACK;
            }
        }
        return null;
    }

    private final TrackSample sample = new TrackSample();

    /** From {@link #sample}. */
    private TrackCursor across(double aside) {
        return ground.at(sample.x - Math.sin(sample.heading) * aside, sample.y, sample.z + Math.cos(sample.heading) * aside, sample.heading);
    }

    static final class Span {
        final int edge;
        double from, to;

        Span(int edge, double at) {
            this.edge = edge;
            from = to = at;
        }
    }

    /** What a car holds of its other tracks, its middle at train chainage {@code middle}. */
    private List<Span> beside(TrainPath path, Train.Car car, double middle, double half) {
        List<Span> out = new ArrayList<>();
        for (int track = 0; track < car.tracks(); track++) {
            if (track == car.lead()) {
                continue;
            }
            Span last = null;
            for (double at : new double[] {-half, -car.bogies(), 0, car.bogies(), half}) {
                double s = middle + at;
                if (s < path.from() || s > path.to()) {
                    continue;
                }
                path.sample(s, sample);
                TrackCursor on = across(car.aside(track));
                if (on == null) {
                    continue;
                }
                if (last == null || last.edge != on.edge) {
                    Span next = new Span(on.edge, on.chainage);
                    if (last != null) {
                        toNearerEnd(last);
                        toNearerEnd(next);
                    }
                    out.add(last = next);
                } else {
                    last.from = Math.min(last.from, on.chainage);
                    last.to = Math.max(last.to, on.chainage);
                }
            }
        }
        out.removeIf(span -> !(span.from < span.to));
        return out;
    }

    private void toNearerEnd(Span span) {
        double length = net.shape(span.edge).length();
        if (length - span.to < span.from) {
            span.to = length;
        } else {
            span.from = 0;
        }
    }

    private List<Span> beside(Train train) {
        if (train.cars.getFirst().tracks() > 1 && train.besideAt != train.consist.head()) {
            train.beside = new ArrayList<>();
            for (int i = 0; i < train.cars.size(); i++) {
                train.beside.addAll(beside(train.path, train.cars.get(i), train.consist.position(i), train.consist.length(i) / 2));
            }
            train.besideAt = train.consist.head();
        }
        return train.beside;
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
        train.besideAt = Double.NaN;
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
        Map<Train, double[]> before = new HashMap<>();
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
            before.put(train, new double[] {head, train.consist.head() - head});
            for (int gap = train.consist.partedAt(); gap != -1; gap = train.consist.partedAt()) {
                split(train, gap);
            }
        }
        for (Train train : trains.values()) {
            settle(train);
            double[] was = before.get(train);
            if (was != null && was[1] != 0 && struck(train)) {
                if (Math.abs(train.consist.speed(0)) > JOLT) {
                    thrown.add((was[1] > 0 ? train.cars.getFirst() : train.cars.getLast()).id());
                }
                train.consist.stopShifted(was[0] - train.consist.head());
                settle(train);
            }
        }
        for (Train train : List.copyOf(trains.values())) {
            while (trains.get(train.id) == train && meet(train)) {
                // One join can bring the next train into reach.
            }
        }
    }

    /** Whether it stands in a train that it cannot couple to. */
    private boolean struck(Train train) {
        int other = train.path.taken(occupancy, train.id, train.consist.tail(), train.consist.head());
        if (other != -1 && !alike(train, trains.get(other))) {
            return true;
        }
        for (Span s : beside(train)) {
            other = occupancy.occupant(s.edge, s.from, s.to, train.id);
            if (other != -1 && !alike(train, trains.get(other))) {
                return true;
            }
        }
        return false;
    }

    /** Whether two trains in contact run on the same tracks. */
    private boolean alike(Train a, Train b) {
        if (a.cars.getFirst().tracks() != b.cars.getFirst().tracks()) {
            return false;
        }
        if (a.cars.getFirst().tracks() == 1) {
            return true;
        }
        double closest = Double.POSITIVE_INFINITY, aside = 0;
        for (double of : new double[] {a.consist.head(), a.consist.tail()}) {
            middle(a, of);
            double x = sample.x, z = sample.z, heading = sample.heading;
            for (double to : new double[] {b.consist.head(), b.consist.tail()}) {
                middle(b, to);
                double away = Math.hypot(sample.x - x, sample.z - z);
                if (away < closest) {
                    closest = away;
                    aside = (sample.z - z) * Math.cos(heading) - (sample.x - x) * Math.sin(heading);
                }
            }
        }
        return Math.abs(aside) < CarSpec.SPACING / 4;
    }

    /** {@link #sample} = the middle of a train's cars at its chainage {@code s}. */
    private void middle(Train train, double s) {
        train.path.sample(s, sample);
        double aside = train.cars.getFirst().middle();
        sample.x -= Math.sin(sample.heading) * aside;
        sample.z += Math.cos(sample.heading) * aside;
    }

    /** {@code train}'s path goes over to that of its tracks that {@code onto} follows; false when none does. */
    private boolean cross(Train train, Train onto) {
        Train.Car first = train.cars.getFirst();
        for (double s : new double[] {train.consist.head(), train.consist.tail()}) {
            for (int track = 0; track < first.tracks(); track++) {
                train.path.sample(s, sample);
                TrackCursor on = track == first.lead() ? null : across(first.aside(track));
                if (on == null || !onto.path.holds(on.edge)) {
                    continue;
                }
                TrainPath path = new TrainPath(net, on, s);
                if (!path.cover(train.consist.tail(), train.consist.head())) {
                    continue;
                }
                int toRight = first.turned() ? first.lead() - track : track - first.lead();
                train.path = path;
                train.cars = train.cars.stream().map(car -> car.leadBy(car.lead() + (car.turned() ? -toRight : toRight))).toList();
                train.revision++;
                train.besideAt = Double.NaN;
                settle(train);
                return true;
            }
        }
        return false;
    }

    /** Undoes a step into something on the track, or onto track a car cannot take. */
    private void hold(Train train, double head, double tail) {
        Consist c = train.consist;
        boolean ahead = c.head() > head;
        if (!ahead && !(c.tail() < tail)) {
            return;
        }
        boolean covered = past(train) == 0;
        for (int i = 0; i < train.cars.size(); i++) {
            Train.Car car = train.cars.get(i);
            double leading = c.position(i) + (ahead ? car.bogies() : -car.bogies());
            Refusal refusal = covered ? refusal(train.path, car, leading) : null;
            if (refusal != null && Math.abs(c.speed(i)) > ROLLS_OVER_GAP) {
                thrown.add(car.id());
            } else if (refusal != null || blocked.test(car.id(), ahead != car.turned())) {
                if (refusal != null) {
                    refused.put(car.id(), refusal);
                }
                c.stopShifted(ahead ? head - c.head() : tail - c.tail());
                return;
            }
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
        double past = past(train);
        if (past != 0) {
            boolean ahead = past > 0;
            double by = -past;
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
        for (Span s : beside(train)) {
            occupancy.occupy(train.id, s.edge, s.from, s.to);
        }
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
        if (!alike(a, b)) {
            return false;
        }
        if (a.cars.getFirst().tracks() > 1 && Double.isNaN(a.path.locate(b.path.cursor(b.consist.head()))) && Double.isNaN(a.path.locate(b.path.cursor(b.consist.tail())))
                && !cross(b, a)) {
            return false;
        }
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
            b.besideAt = Double.NaN;
            List<Train.Car> cars = new ArrayList<>();
            for (Train.Car car : b.cars) {
                cars.add(0, car.turn());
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
        front.besideAt = Double.NaN;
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

    /** Track ahead that has been looked over for what a train cannot take. */
    static final class Survey {
        private final int way;
        private final int revision;
        private final long version;
        private double seen;
        private double barrier = Double.NaN;

        private Survey(int way, int revision, long version, double seen) {
            this.way = way;
            this.revision = revision;
            this.version = version;
            this.seen = seen;
        }
    }

    /** Train chainage of the first track it cannot take up to {@code end}, or NaN. */
    private double survey(Train train, int way, TrainPath ahead, double end) {
        Survey s = train.survey;
        if (s == null || s.way != way || s.revision != train.revision || s.version != net.version()) {
            s = train.survey = new Survey(way, train.revision, net.version(), way > 0 ? train.consist.head() : train.consist.tail());
        }
        Train.Car widest = Collections.max(train.cars, Comparator.comparingDouble(Train.Car::bogies));
        while (Double.isNaN(s.barrier) && (end - s.seen) * way >= 4) {
            s.seen += 4 * way;
            if (refusal(ahead, widest, s.seen) != null) {
                s.barrier = s.seen;
            }
        }
        return s.barrier;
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
        int leading = way > 0 ? 0 : train.cars.size() - 1;
        double end = (way > 0 ? ahead.to() - c.head() : c.tail() - ahead.from()) + over(ahead, c.length(leading), train.cars.get(leading).bogies(), way > 0);
        from = Math.max(from, ahead.from());
        to = Math.min(to, ahead.to());
        double allowed = CURVE_MARGIN * c.lateralLimit();
        double limit = open ? Double.POSITIVE_INFINITY : Math.sqrt(2 * WARNING_BRAKE * Math.max(0, end));
        TrackSample s = new TrackSample();
        double barrier = survey(train, way, ahead, way > 0 ? to : from);
        if (!Double.isNaN(barrier)) {
            limit = Math.min(limit, Math.sqrt(2 * WARNING_BRAKE * Math.max(0, way > 0 ? barrier - c.head() : c.tail() - barrier)));
        }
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
            ByteBuffer b = ByteBuffer.allocate(12 + consist.length + path.length + 33 * t.cars.size());
            b.putInt(consist.length).put(consist).putInt(path.length).put(path).putInt(t.cars.size());
            for (Train.Car car : t.cars) {
                b.putLong(car.id().getMostSignificantBits()).putLong(car.id().getLeastSignificantBits());
                b.put((byte) (car.turned() ? 1 : 0)).putDouble(car.bogies()).putInt(car.tracks()).putInt(car.lead());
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
                cars.add(new Train.Car(new UUID(in.getLong(), in.getLong()), in.get() != 0, in.getDouble(), in.getInt(), in.getInt()));
            }
            trains.add(Consist.fromBytes(consist), TrainPath.fromBytes(path, net), List.copyOf(cars));
        }
        return trains;
    }
}
