package com.wf.combinedassault.rail.train;

import com.wf.combinedassault.rail.consist.Consist;
import com.wf.combinedassault.rail.consist.Controls;
import com.wf.combinedassault.rail.map.Mark;
import com.wf.combinedassault.rail.map.RailChange;
import com.wf.combinedassault.rail.map.RailMap;
import com.wf.combinedassault.rail.net.RailNetwork;
import com.wf.combinedassault.rail.net.RoutePlanner;
import com.wf.combinedassault.rail.net.TrackCursor;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;

/** Drives scheduled trains with a driver's levers: routes, blocks, switches, stops. A schedule belongs to a car. */
public final class Dispatcher {

    /** {@code HELD} by a signal, {@code BEHIND} another train, {@code FULL}: every stop it could go to has its trains. */
    public enum State { WAITING, RUNNING, HELD, BEHIND, NO_WAY, FULL }

    /** What the trains carry and what the stops are told. */
    public interface Yard {
        /** 0..1, NaN for a car without a hold. */
        double fill(UUID car);

        boolean powered(long post);
    }

    /** Planned deceleration, m/s^2, and the time the brakes take to bite, s. */
    private static final double BRAKE = 0.5;
    private static final double DELAY = 3;
    private static final double SIGNAL_GAP = 1;
    private static final double TRAIN_GAP = 5;
    /** A train this close to its stop has arrived, m. */
    private static final double AT_STOP = 1.5;
    /** Signals facing both ways within this make two-way track, m. */
    private static final double PAIR = 3;
    private static final double BUSY = 300;
    private static final double TURN_BACK = 30;
    /** For every other train at a stop or on its way there. */
    private static final double TAKEN = 1000;
    /** Ticks a train stands before it asks for more than time. */
    private static final int SETTLE = 20;
    private static final int RETRY = 20;
    private static final int SHARED = -2;

    private final RailMap map;
    private final Trains trains;
    private final Consumer<RailChange> changes;
    private final Yard yard;
    private final Map<UUID, Run> runs = new LinkedHashMap<>();
    private final RoutePlanner planner = new RoutePlanner();
    private final Map<Integer, Integer> occupied = new HashMap<>();
    private final Map<Integer, Run> claimed = new HashMap<>();
    private Blocks blocks;
    private int seen = -1;

    private static final class Run {
        Schedule schedule;
        int next;
        /** Ticks stood at the stop, -1 on the way to it. */
        int waited = -1;
        /** Where it goes or stands. */
        long post;
        /** Counts at {@link #post}: from setting out for it until it has a way to the next one. */
        boolean booked;
        int idle;
        boolean behind;
        double cargo;
        State state = State.RUNNING;
        int retry;
        Route route;
        Train train;
        int revision;
        final Map<Integer, Double> held = new HashMap<>();
    }

    /** Distances {@code s} run the way the train goes: its own chainage, or minus that when it backs. */
    private static final class Route {
        int way;
        int[] edges;
        boolean[] rising;
        double[] starts;
        int[] nodes;
        int[] leave;
        double goal;
        final List<Gate> gates = new ArrayList<>();
        int open;
    }

    /** A signal on the way and the blocks from it to the next one, each with where it ends. */
    private record Gate(double s, boolean chain, Map<Integer, Double> beyond) {
    }

    /** {@code changes} must be applied to {@code map} at once. */
    public Dispatcher(RailMap map, Trains trains, Consumer<RailChange> changes, Yard yard) {
        this.map = map;
        this.trains = trains;
        this.changes = changes;
        this.yard = yard;
    }

    /** Null or empty takes the schedule away; an edited one goes on from the stop it was at. */
    public void schedule(UUID car, Schedule schedule) {
        if (schedule != null && schedule.equals(schedule(car))) {
            return;
        }
        Run old = runs.remove(car);
        if (old != null) {
            release(old);
        }
        if (schedule != null && !schedule.stops().isEmpty()) {
            Run run = new Run();
            run.schedule = schedule;
            if (old != null) {
                run.next = schedule.resume(old.schedule, old.next);
                run.post = old.post;
                run.booked = old.booked;
                if (old.waited >= 0 && schedule.stops().get(run.next).name().equals(old.schedule.stops().get(old.next).name())) {
                    run.waited = old.waited;
                    run.idle = old.idle;
                    run.cargo = old.cargo;
                    run.state = old.state;
                }
            }
            runs.put(car, run);
        }
    }

    public Schedule schedule(UUID car) {
        Run run = runs.get(car);
        return run == null ? null : run.schedule;
    }

    public State state(Train train) {
        return train.cars.stream().map(car -> state(car.id())).filter(Objects::nonNull).findFirst().orElse(null);
    }

    /** Null without a schedule. */
    public State state(UUID car) {
        Run run = runs.get(car);
        return run == null ? null : run.state;
    }

    /** Index of the stop it goes to or stands at. */
    public int next(UUID car) {
        return runs.get(car).next;
    }

    /** Before the trains move. */
    public void tick() {
        if (seen != map.version()) {
            seen = map.version();
            blocks = new Blocks(map);
            runs.values().forEach(this::release);
        }
        occupied.clear();
        for (Train train : trains.all()) {
            train.path.stretches(train.consist.tail(), train.consist.head(), (edge, from, to) ->
                    blocks.along(edge, from, to, block -> occupied.merge(block, train.id, (a, b) -> a.equals(b) ? a : SHARED)));
        }
        runs.forEach((car, run) -> {
            if (trains.of(car) == null) {
                release(run);
                run.booked = false;
            }
        });
    }

    /** Nobody is in the block behind the signal, and none is let into it. */
    public boolean clear(Mark signal) {
        if (seen != map.version()) {
            return false;
        }
        double by = Math.min(0.01, length(signal.edge()) / 2);
        double beyond = signal.at() + (signal.rising() ? by : -by);
        boolean[] clear = {true};
        if (beyond > 0 && beyond < length(signal.edge())) {
            blocks.along(signal.edge(), signal.at(), beyond, block -> clear[0] &= !occupied.containsKey(block) && !claimed.containsKey(block));
        }
        return clear[0];
    }

    /** Someone else drives it. */
    public void suspend(Train train) {
        for (Train.Car car : train.cars) {
            Run run = runs.get(car.id());
            if (run != null) {
                release(run);
                run.booked &= run.waited >= 0;
            }
        }
    }

    /** Null for a train without a schedule. */
    public Controls drive(Train train) {
        for (int i = 0; i < train.cars.size(); i++) {
            Run run = runs.get(train.cars.get(i).id());
            if (run != null) {
                Controls controls = new Controls();
                controls.lead = i;
                controls.trainBrake = 1;
                drive(train, run, controls);
                return controls;
            }
        }
        return null;
    }

    private void drive(Train train, Run run, Controls out) {
        if (run.waited >= 0) {
            run.state = State.WAITING;
            run.booked = true;
            if (!served(train, run)) {
                return;
            }
            run.waited = -1;
            run.next = (run.next + 1) % run.schedule.stops().size();
        }
        if (run.train != train || run.revision != train.revision) {
            release(run);
            run.train = train;
            run.revision = train.revision;
        }
        Consist c = train.consist;
        if (run.route == null && (run.retry-- > 0 || !plan(train, run))) {
            return;
        }
        Route route = run.route;
        double lead = route.way > 0 ? c.head() : -c.tail();
        double rear = route.way > 0 ? c.tail() : -c.head();
        double v = Math.abs(c.speed(0));
        double limit = authority(train, run, lead, v * v / (2 * BRAKE) + v * DELAY + 30);
        run.held.entrySet().removeIf(e -> {
            if (e.getValue() > rear) {
                return false;
            }
            claimed.remove(e.getKey(), run);
            return true;
        });
        run.state = limit == route.goal ? State.RUNNING : run.behind ? State.BEHIND : State.HELD;
        if (v == 0 && Math.abs(route.goal - lead) < AT_STOP) {
            release(run);
            run.waited = 0;
            run.idle = 0;
            run.state = State.WAITING;
            return;
        }
        double left = limit - lead;
        double slack = BRAKE * DELAY;
        double target = left < AT_STOP / 3 ? 0
                : Math.min(Math.min(c.maxSpeed(), trains.permitted(train, route.way)), Math.sqrt(2 * BRAKE * left + slack * slack) - slack);
        out.reverser = route.way;
        double faster = target - v;
        if (target == 0) {
            out.trainBrake = 1;
        } else if (faster > 0) {
            out.throttle = Math.min(1, 0.05 + faster * 0.5);
            out.trainBrake = 0;
        } else {
            out.trainBrake = faster > -0.3 ? 0 : Math.min(0.8, -faster * 0.25);
        }
    }

    private boolean served(Train train, Run run) {
        Schedule.Stop stop = run.schedule.stops().get(run.next);
        run.waited++;
        if (stop.until() == Schedule.Until.TIME) {
            return run.waited > stop.ticks();
        }
        if (stop.until() == Schedule.Until.REDSTONE) {
            return yard.powered(run.post) && run.waited > SETTLE;
        }
        double sum = 0;
        boolean full = true;
        for (Train.Car car : train.cars) {
            double fill = yard.fill(car.id());
            if (!Double.isNaN(fill)) {
                sum += fill;
                full &= fill > 1 - 1e-6;
            }
        }
        run.idle = sum == run.cargo ? run.idle + 1 : 0;
        run.cargo = sum;
        return run.waited > SETTLE && switch (stop.until()) {
            case FULL -> full;
            case EMPTY -> sum == 0;
            default -> run.idle >= stop.ticks();
        };
    }

    /** How far the train may go; opens gates and sets switches up to {@code look} ahead. */
    private double authority(Train train, Run run, double lead, double look) {
        Route route = run.route;
        double limit = route.goal;
        for (; route.open < route.gates.size(); route.open++) {
            Gate gate = route.gates.get(route.open);
            if (gate.s - lead > look) {
                break;
            }
            if (!open(train, run, route.open)) {
                limit = Math.min(limit, gate.s - SIGNAL_GAP);
                break;
            }
        }
        double trainLimit = trainAhead(train, route, lead, look) - TRAIN_GAP;
        run.behind = trainLimit < limit;
        limit = Math.min(limit, trainLimit);
        for (int i = 0; i < route.nodes.length; i++) {
            double at = route.starts[i + 1];
            if (at < lead || at > limit || at - lead > look) {
                continue;
            }
            int[] ends = map.net().switchEnds(route.nodes[i]);
            if (ends.length > 0 && ends[0] != route.leave[i] && map.net().selected(route.nodes[i], ends[0]) != route.leave[i]
                    && ends[0] == RailNetwork.end(route.edges[i], route.rising[i])) {
                changes.accept(RailChange.setSwitch(route.nodes[i], route.leave[i]));
            }
        }
        return limit;
    }

    private boolean open(Train train, Run run, int first) {
        List<Gate> gates = run.route.gates;
        Map<Integer, Double> wanted = new HashMap<>();
        for (int i = first; i < gates.size(); i++) {
            for (Map.Entry<Integer, Double> block : gates.get(i).beyond.entrySet()) {
                Integer there = occupied.get(block.getKey());
                Run holder = claimed.get(block.getKey());
                if (there != null && there != train.id || holder != null && holder != run) {
                    return false;
                }
                wanted.merge(block.getKey(), block.getValue(), Math::max);
            }
            if (!gates.get(i).chain) {
                break;
            }
        }
        wanted.forEach((block, end) -> {
            claimed.put(block, run);
            run.held.merge(block, end, Math::max);
        });
        return true;
    }

    private double trainAhead(Train train, Route route, double lead, double look) {
        double nearest = Double.POSITIVE_INFINITY;
        for (int i = 0; i < route.edges.length; i++) {
            double length = length(route.edges[i]);
            double from = Math.max(lead, route.starts[i]);
            double to = Math.min(lead + look, route.starts[i] + length);
            if (from >= to) {
                continue;
            }
            int edge = route.edges[i];
            boolean up = route.rising[i];
            double start = route.starts[i];
            double a = up ? from - start : length - (to - start);
            double b = up ? to - start : length - (from - start);
            if (trains.occupant(edge, Math.max(0, a), Math.min(length, b), train.id) == -1) {
                continue;
            }
            for (Train other : trains.all()) {
                if (other == train) {
                    continue;
                }
                double[] near = {Double.POSITIVE_INFINITY};
                other.path.stretches(other.consist.tail(), other.consist.head(), (e, lo, hi) -> {
                    double s = up ? start + lo : start + length - hi;
                    double end = up ? start + hi : start + length - lo;
                    if (e == edge && end > from) {
                        near[0] = Math.min(near[0], Math.max(s, from));
                    }
                });
                nearest = Math.min(nearest, near[0]);
            }
        }
        return nearest;
    }

    private boolean plan(Train train, Run run) {
        Consist c = train.consist;
        String name = run.schedule.stops().get(run.next).name();
        double best = Double.POSITIVE_INFINITY;
        RoutePlanner.Route found = null;
        TrackCursor start = null;
        Mark goal = null;
        int way = 0;
        boolean full = false;
        double speed = c.speed(0);
        for (int w = 1; w >= -1; w -= 2) {
            if (speed * w < 0) {
                continue;
            }
            TrackCursor at = train.path.cursor(w > 0 ? c.head() : c.tail());
            TrackCursor from = w > 0 ? at : new TrackCursor(at.edge, at.chainage, !at.forward);
            for (Mark mark : map.marks()) {
                if (mark.kind() != Mark.Kind.STOP || !mark.name().equals(name)) {
                    continue;
                }
                long there = runs.values().stream().filter(o -> o != run && o.booked && o.post == mark.post()).count();
                if (mark.limit() > 0 && there >= mark.limit() && !(run.booked && run.post == mark.post())) {
                    full = true;
                    continue;
                }
                RoutePlanner.Route r = planner.plan(map.net(), from, mark.edge(), mark.at(), mark.rising() ? 1 : -1,
                        (edge, rising) -> cost(train, from, edge, rising), false).orElse(null);
                double length = r == null ? Double.POSITIVE_INFINITY : r.length() + (w > 0 ? 0 : TURN_BACK)
                        + TAKEN * there;
                if (length < best) {
                    best = length;
                    found = r;
                    start = from;
                    goal = mark;
                    way = w;
                }
            }
        }
        if (found == null) {
            run.state = full ? State.FULL : State.NO_WAY;
            run.retry = RETRY;
            return false;
        }
        run.post = goal.post();
        run.booked = true;
        run.route = route(found, start, goal, way, way > 0 ? c.head() : -c.tail());
        return true;
    }

    private double cost(Train train, TrackCursor from, int edge, boolean rising) {
        for (Mark mark : map.marksOn(edge)) {
            boolean behind = edge == from.edge && rising == from.forward && (rising ? mark.at() < from.chainage : mark.at() > from.chainage);
            if (mark.signal() && mark.rising() != rising && !behind && map.marksOn(edge).stream().noneMatch(m ->
                    m.signal() && m.rising() == rising && Math.abs(m.at() - mark.at()) <= PAIR)) {
                return Double.POSITIVE_INFINITY;
            }
        }
        boolean[] busy = new boolean[1];
        blocks.along(edge, 0, length(edge), block -> {
            Integer there = occupied.get(block);
            busy[0] |= there != null && there != train.id;
        });
        return busy[0] ? BUSY : 0;
    }

    private Route route(RoutePlanner.Route found, TrackCursor from, Mark goal, int way, double lead) {
        Route r = new Route();
        int n = found.nodes().length;
        r.way = way;
        r.nodes = found.nodes();
        r.leave = found.throughEnd();
        r.edges = new int[n + 1];
        r.rising = new boolean[n + 1];
        r.starts = new double[n + 1];
        r.edges[0] = from.edge;
        r.rising[0] = from.forward;
        r.starts[0] = lead - (from.forward ? from.chainage : length(from.edge) - from.chainage);
        for (int i = 0; i < n; i++) {
            r.edges[i + 1] = RailNetwork.edgeOf(r.leave[i]);
            r.rising[i + 1] = !RailNetwork.atTo(r.leave[i]);
            r.starts[i + 1] = r.starts[i] + length(r.edges[i]);
        }
        r.goal = r.starts[n] + (goal.rising() ? goal.at() : length(goal.edge()) - goal.at());
        for (int i = 0; i <= n; i++) {
            for (Mark mark : map.marksOn(r.edges[i])) {
                double s = r.starts[i] + (r.rising[i] ? mark.at() : length(r.edges[i]) - mark.at());
                if (mark.signal() && mark.rising() == r.rising[i] && s >= lead && s < r.goal) {
                    r.gates.add(new Gate(s, mark.kind() == Mark.Kind.CHAIN, new HashMap<>()));
                }
            }
        }
        r.gates.sort((a, b) -> Double.compare(a.s, b.s));
        for (int g = 0; g < r.gates.size(); g++) {
            Gate gate = r.gates.get(g);
            double until = g + 1 < r.gates.size() ? r.gates.get(g + 1).s : r.goal;
            for (int i = 0; i <= n; i++) {
                double length = length(r.edges[i]);
                double a = Math.max(gate.s, r.starts[i]) - r.starts[i];
                double b = Math.min(until, r.starts[i] + length) - r.starts[i];
                if (a < b) {
                    double end = r.starts[i] + b;
                    blocks.along(r.edges[i], r.rising[i] ? a : length - a, r.rising[i] ? b : length - b,
                            block -> gate.beyond.merge(block, end, Math::max));
                }
            }
        }
        return r;
    }

    private void release(Run run) {
        run.held.keySet().forEach(block -> claimed.remove(block, run));
        run.held.clear();
        run.route = null;
    }

    private double length(int edge) {
        return map.net().shape(edge).length();
    }

    public byte[] toBytes() {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(bytes)) {
            out.writeInt(runs.size());
            for (Map.Entry<UUID, Run> each : runs.entrySet()) {
                Run run = each.getValue();
                out.writeLong(each.getKey().getMostSignificantBits());
                out.writeLong(each.getKey().getLeastSignificantBits());
                out.writeInt(run.next);
                out.writeInt(run.waited);
                out.writeLong(run.post);
                out.writeBoolean(run.booked);
                run.schedule.write(out);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return bytes.toByteArray();
    }

    public void read(byte[] data) {
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(data))) {
            for (int left = in.readInt(); left > 0; left--) {
                UUID car = new UUID(in.readLong(), in.readLong());
                Run run = new Run();
                run.next = in.readInt();
                run.waited = in.readInt();
                run.post = in.readLong();
                run.booked = in.readBoolean();
                run.schedule = Schedule.read(in);
                runs.put(car, run);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
