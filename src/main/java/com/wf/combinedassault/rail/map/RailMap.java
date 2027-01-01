package com.wf.combinedassault.rail.map;

import com.wf.combinedassault.rail.geom.TrackFit;
import com.wf.combinedassault.rail.geom.TrackPath;
import com.wf.combinedassault.rail.geom.TrackSample;
import com.wf.combinedassault.rail.geom.TrackShape;
import com.wf.combinedassault.rail.net.RailNetwork;
import com.wf.combinedassault.rail.net.TrackCursor;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/** The network on the ground: laying, joining and finding track. */
public final class RailMap {

    public static final double MAX_GRADE = TrackKind.RAILS.maxGrade;
    public static final double MAX_LENGTH = 256;
    /** Half the width of the bed, blocks. */
    public static final double HALF_WIDTH = 1.25;

    /** Most a track is off its place under a car on several, m, and the cosine of its turn. */
    private static final double OFF_GAUGE = 0.25;
    private static final double ALONG = Math.cos(0.03);

    /** A switch turning less leads straight on, rad. */
    public static final double STRAIGHT = 0.02;

    private static final double[] EASEMENTS = {20, 10, 5, 0};
    private static final double SAME_PLACE = 0.02;
    private static final double SAME_ANGLE = 2e-3;
    private static final double SHORTEST = 1;
    private static final int CELL = 16;
    /** Monorail pieces keep this far apart but for their joints. */
    private static final double CLEAR = 2.5;
    /** How far below a girder something counts as under it. */
    private static final double UNDER = 64;

    public enum Refusal { TOO_SHORT, TOO_LONG, TOO_STEEP, TOO_TIGHT, ANGLE, DOUBLE_SWITCH, BUFFERED, CROSSING }

    public record Laid(int edge, Refusal refusal) {
    }

    /** A point on existing track. */
    public record Hit(int edge, double chainage, double distance) {
    }

    /** One bed block: {@code layer} eighths high. */
    public record Bed(int x, int y, int z, int layer) {
    }

    private static final RailNetwork.ShapeCodec CODEC = new RailNetwork.ShapeCodec() {
        @Override
        public byte[] write(TrackShape s) {
            return ((TrackPath) s).toBytes();
        }

        @Override
        public TrackShape read(byte[] b) {
            return TrackPath.fromBytes(b);
        }
    };

    private final RailNetwork net;
    private final Map<Long, Set<Integer>> cells = new HashMap<>();
    private final Map<Integer, Pose> nodes = new HashMap<>();
    private final Map<Integer, Mark> marks = new TreeMap<>();
    /** Null after a change to {@link #marks}. */
    private Map<Integer, List<Mark>> marksByEdge;
    /** Edge -> {@link Supply} bits. */
    private final Map<Integer, Integer> supplies = new TreeMap<>();
    private final Set<Integer> monorail = new TreeSet<>();
    private int nextMark;
    private int version;

    /** Told when laying cuts an edge; the rest of it goes on as {@code rest}. */
    public interface CutListener {
        void cut(int edge, double chainage, int rest);
    }

    private CutListener cuts = (edge, chainage, rest) -> {
    };

    public void onCut(CutListener listener) {
        cuts = listener;
    }

    public RailMap() {
        this(new RailNetwork());
    }

    private RailMap(RailNetwork net) {
        this.net = net;
        for (int e = 0; e < net.edgeLimit(); e++) {
            if (net.isLive(e)) {
                index(e);
            }
        }
    }

    public static RailMap fromBytes(byte[] data) {
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(data))) {
            RailMap map = new RailMap(RailNetwork.fromBytes(in.readNBytes(in.readInt()), CODEC));
            map.nextMark = in.readInt();
            for (int left = in.readInt(); left > 0; left--) {
                Mark mark = Mark.read(in);
                map.marks.put(mark.id(), mark);
            }
            for (int left = in.readInt(); left > 0; left--) {
                map.supplies.put(in.readInt(), in.readInt());
            }
            // Networks saved before there were monorails end here.
            for (int left = in.available() > 0 ? in.readInt() : 0; left > 0; left--) {
                map.monorail.add(in.readInt());
            }
            return map;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public byte[] toBytes() {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(bytes)) {
            byte[] track = net.toBytes(CODEC);
            out.writeInt(track.length);
            out.write(track);
            out.writeInt(nextMark);
            out.writeInt(marks.size());
            for (Mark mark : marks.values()) {
                mark.write(out);
            }
            out.writeInt(supplies.size());
            for (Map.Entry<Integer, Integer> each : supplies.entrySet()) {
                out.writeInt(each.getKey());
                out.writeInt(each.getValue());
            }
            out.writeInt(monorail.size());
            for (int edge : monorail) {
                out.writeInt(edge);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return bytes.toByteArray();
    }

    public TrackKind kind(int edge) {
        return monorail.contains(edge) ? TrackKind.MONORAIL : TrackKind.RAILS;
    }

    /** Changes with everything but the switches. */
    public int version() {
        return version;
    }

    public Collection<Mark> marks() {
        return Collections.unmodifiableCollection(marks.values());
    }

    public List<Mark> marksOn(int edge) {
        if (marksByEdge == null) {
            marksByEdge = marks.values().stream().collect(Collectors.groupingBy(Mark::edge));
        }
        return marksByEdge.getOrDefault(edge, List.of());
    }

    /** Returns its id; the one given is ignored. */
    public int mark(Mark mark) {
        if (!(mark.at() >= 0 && mark.at() <= path(mark.edge()).length())) {
            throw new IllegalArgumentException("mark at " + mark.at());
        }
        version++;
        marks.put(nextMark, mark.withId(nextMark));
        marksByEdge = null;
        return nextMark++;
    }

    public void unmark(int id) {
        version++;
        marks.remove(id);
        marksByEdge = null;
    }

    /** The buffer stop at an edge end, or null. */
    public Mark buffer(int end) {
        for (Mark m : marksOn(RailNetwork.edgeOf(end))) {
            if (m.kind() == Mark.Kind.BUFFER && m.rising() == RailNetwork.atTo(end)) {
                return m;
            }
        }
        return null;
    }

    /** Closest end of track nearer than {@code reach}, or -1. */
    public int openEnd(double x, double y, double z, double reach) {
        return openEnd(TrackKind.RAILS, x, y, z, reach);
    }

    public int openEnd(TrackKind kind, double x, double y, double z, double reach) {
        int best = -1;
        double limit = reach;
        for (int edge : near(kind, x, z)) {
            for (boolean atTo : new boolean[] {false, true}) {
                int end = RailNetwork.end(edge, atTo);
                double d = distance(outOf(end), x, y, z);
                if (d < limit && net.exitAt(end) == -1) {
                    limit = d;
                    best = end;
                }
            }
        }
        return best;
    }

    /** Pose at an edge end, facing off the edge. */
    public Pose leaving(int end) {
        return outOf(end).turned();
    }

    public boolean supplied(int edge, Supply supply) {
        return (supplies.getOrDefault(edge, 0) & supply.bit()) != 0;
    }

    public void supply(int edge, Supply supply, boolean on) {
        version++;
        int bits = supplies.getOrDefault(edge, 0);
        supplies.put(edge, on ? bits | supply.bit() : bits & ~supply.bit());
    }

    /** Every edge that hangs together with {@code edge}, itself included. */
    public Set<Integer> connected(int edge) {
        Map<Integer, List<Integer>> atNode = new HashMap<>();
        for (int e = 0; e < net.edgeLimit(); e++) {
            if (net.isLive(e)) {
                atNode.computeIfAbsent(net.from(e), n -> new ArrayList<>()).add(e);
                atNode.computeIfAbsent(net.to(e), n -> new ArrayList<>()).add(e);
            }
        }
        Set<Integer> found = new TreeSet<>(Set.of(edge));
        List<Integer> open = new ArrayList<>(found);
        while (!open.isEmpty()) {
            int e = open.removeLast();
            for (int node : new int[] {net.from(e), net.to(e)}) {
                for (int next : atNode.get(node)) {
                    if (found.add(next)) {
                        open.add(next);
                    }
                }
            }
        }
        return found;
    }

    public void damage(int edge, double from, double to) {
        version++;
        marks.values().removeIf(m -> m.kind() == Mark.Kind.BUFFER && m.edge() == edge && m.at() >= from && m.at() <= to);
        marksByEdge = null;
        net.breakSpan(edge, from, to);
    }

    public void repair(int edge, double from, double to) {
        version++;
        net.repairSpan(edge, from, to);
    }

    public RailNetwork net() {
        return net;
    }

    public TrackPath path(int edge) {
        return (TrackPath) net.shape(edge);
    }

    /** Track from {@code start} to a point, ending in the heading one arc gives. */
    public static Optional<TrackPath> toPoint(Pose start, double x, double y, double z) {
        return toPoint(TrackKind.RAILS, start, x, y, z);
    }

    public static Optional<TrackPath> toPoint(TrackKind kind, Pose start, double x, double y, double z) {
        double dx = x - start.x();
        double dz = z - start.z();
        double bearing = Math.atan2(dz, dx);
        double turn = 2 * Math.IEEEremainder(bearing - start.heading(), 2 * Math.PI);
        if (Math.abs(turn) >= Math.PI) {
            return Optional.empty();
        }
        double straight = Math.hypot(dx, dz);
        double slope = straight == 0 ? 0 : (y - start.y()) / Math.hypot(straight, y - start.y());
        return toPose(kind, start, new Pose(x, y, z, start.heading() + turn, slope));
    }

    /** Track from {@code start} to {@code end}, both facing the direction of laying; the longest easement that fits. */
    public static Optional<TrackPath> toPose(Pose start, Pose end) {
        return toPose(TrackKind.RAILS, start, end);
    }

    public static Optional<TrackPath> toPose(TrackKind kind, Pose start, Pose end) {
        for (double easement : EASEMENTS) {
            Optional<TrackPath> path = TrackFit.join(start.x(), start.y(), start.z(), start.heading(), start.grade(),
                    end.x(), end.y(), end.z(), end.heading(), end.grade(), kind.minRadius, easement);
            if (path.isPresent()) {
                return path;
            }
        }
        return Optional.empty();
    }

    /** Null when {@link #lay} would accept the piece. */
    public Refusal check(TrackPath path) {
        return check(TrackKind.RAILS, path);
    }

    public Refusal check(TrackKind kind, TrackPath path) {
        double length = path.length();
        if (length < SHORTEST) {
            return Refusal.TOO_SHORT;
        }
        if (length > MAX_LENGTH) {
            return Refusal.TOO_LONG;
        }
        TrackSample s = new TrackSample();
        for (int i = 0, n = (int) Math.ceil(length); i <= n; i++) {
            path.sample(length * i / n, s);
            if (Math.abs(s.grade) > kind.maxGrade + 1e-9) {
                return Refusal.TOO_STEEP;
            }
            if (Math.abs(s.curvature) > 1 / kind.minRadius + 1e-9) {
                return Refusal.TOO_TIGHT;
            }
            if (kind == TrackKind.MONORAIL && crosses(s, Math.min(length * i / n, length - length * i / n))) {
                return Refusal.CROSSING;
            }
        }
        Refusal start = checkEnd(kind, startOf(path));
        return start != null ? start : checkEnd(kind, endOf(path).turned());
    }

    /** {@code in}: from the nearer end of the new piece. */
    private boolean crosses(TrackSample s, double in) {
        return in > CLEAR && nearest(TrackKind.MONORAIL, s.x, s.y, s.z, Math.min(CLEAR, in - 0.1)) != null;
    }

    /** {@code out} leaves the junction along the new piece. */
    private Refusal checkEnd(TrackKind kind, Pose out) {
        int node = nodeAt(kind, out);
        if (node == -1) {
            Hit hit = nearest(kind, out.x(), out.y(), out.z(), SAME_PLACE);
            if (hit == null) {
                return null;
            }
            if (kind == TrackKind.MONORAIL) {
                return Refusal.CROSSING;
            }
            TrackSample s = new TrackSample();
            net.shape(hit.edge()).sample(hit.chainage(), s);
            return along(Pose.of(s), out) || along(Pose.of(s).turned(), out) ? null : Refusal.ANGLE;
        }
        int same = 1;
        int opposite = 0;
        for (int end : endsAt(node, out)) {
            if (buffer(end) != null) {
                return Refusal.BUFFERED;
            }
            Pose there = outOf(end);
            if (along(there, out)) {
                same++;
            } else if (along(there.turned(), out)) {
                opposite++;
            } else {
                return Refusal.ANGLE;
            }
        }
        // FIXME a monorail has no switches
        return kind == TrackKind.MONORAIL && same > 1 ? Refusal.CROSSING : Math.min(same, opposite) > 1 ? Refusal.DOUBLE_SWITCH : null;
    }

    /** Adds a piece and joins both ends to the track they touch, cutting that track where they touch it midway. */
    public Laid lay(TrackPath path) {
        return lay(TrackKind.RAILS, path);
    }

    public Laid lay(TrackKind kind, TrackPath path) {
        Refusal refusal = check(kind, path);
        if (refusal != null) {
            return new Laid(-1, refusal);
        }
        version++;
        Pose start = startOf(path);
        Pose end = endOf(path);
        int from = junction(kind, start);
        int to = junction(kind, end);
        int edge = net.addEdge(path, from, to);
        if (kind == TrackKind.MONORAIL) {
            monorail.add(edge);
            supplies.put(edge, Supply.THIRD_RAIL.bit());
        }
        index(edge);
        join(from, RailNetwork.end(edge, false));
        join(to, RailNetwork.end(edge, true));
        return new Laid(edge, null);
    }

    public void remove(int edge) {
        version++;
        marks.values().removeIf(m -> m.edge() == edge);
        marksByEdge = null;
        supplies.remove(edge);
        monorail.remove(edge);
        int from = net.from(edge);
        int to = net.to(edge);
        cells.values().forEach(c -> c.remove(edge));
        net.removeEdge(edge);
        for (int node : new int[] {from, to}) {
            Pose at = nodes.get(node);
            if (at != null && endsAt(node, at).isEmpty()) {
                nodes.remove(node);
            }
        }
    }

    /** Closest switch within {@code reach}, or -1. */
    public int switchNear(double x, double y, double z, double reach) {
        int best = -1;
        double limit = reach;
        for (int edge : near(x, z)) {
            for (int node : new int[] {net.from(edge), net.to(edge)}) {
                Pose at = nodes.get(node);
                double d = distance(at, x, y, z);
                if (d <= limit && net.switchEnds(node).length > 0) {
                    limit = d;
                    best = node;
                }
            }
        }
        return best;
    }

    /** Sets the switch to its next leg. */
    public void throwSwitch(int node) {
        int[] ends = net.switchEnds(node);
        int now = net.selected(node, ends[0]);
        for (int i = 1; i < ends.length; i++) {
            if (ends[i] == now) {
                net.setSwitch(node, ends[0], ends[i + 1 < ends.length ? i + 1 : 1]);
                return;
            }
        }
    }

    /** Which way the switch leads, seen from its trunk: signed turn over the first metres of the leg set, radians. */
    public double switchTurn(int node) {
        int leg = net.selected(node, net.switchEnds(node)[0]);
        TrackPath path = path(RailNetwork.edgeOf(leg));
        double in = Math.min(15, path.length());
        TrackSample s = new TrackSample();
        path.sample(RailNetwork.atTo(leg) ? path.length() - in : in, s);
        double there = RailNetwork.atTo(leg) ? s.heading + Math.PI : s.heading;
        return Math.IEEEremainder(there - outOf(leg).heading(), 2 * Math.PI);
    }

    private int junction(TrackKind kind, Pose at) {
        int node = nodeAt(kind, at);
        if (node != -1) {
            return node;
        }
        node = net.addNode();
        Hit hit = nearest(kind, at.x(), at.y(), at.z(), SAME_PLACE);
        if (hit != null) {
            cells.values().forEach(c -> c.remove(hit.edge()));
            TrackPath[] parts = path(hit.edge()).split(hit.chainage());
            int rest = net.splitEdge(hit.edge(), hit.chainage(), parts[0], parts[1], node);
            index(hit.edge());
            index(rest);
            marks.replaceAll((id, m) -> m.edge() == hit.edge() && m.at() > hit.chainage()
                    ? m.on(rest, Math.min(m.at() - hit.chainage(), parts[1].length())) : m);
            marksByEdge = null;
            if (supplies.containsKey(hit.edge())) {
                supplies.put(rest, supplies.get(hit.edge()));
            }
            cuts.cut(hit.edge(), hit.chainage(), rest);
        }
        nodes.put(node, at);
        return node;
    }

    private void join(int node, int newEnd) {
        Pose out = outOf(newEnd);
        for (int end : endsAt(node, out)) {
            if (end != newEnd && along(outOf(end).turned(), out)) {
                net.connect(node, end, newEnd);
            }
        }
    }

    private static boolean along(Pose a, Pose b) {
        return Math.abs(Math.IEEEremainder(a.heading() - b.heading(), 2 * Math.PI)) < SAME_ANGLE
                && Math.abs(a.grade() - b.grade()) < SAME_ANGLE;
    }

    /** Pose at an edge end, facing into the edge. */
    private Pose outOf(int end) {
        TrackPath path = path(RailNetwork.edgeOf(end));
        return RailNetwork.atTo(end) ? endOf(path).turned() : startOf(path);
    }

    private static Pose startOf(TrackPath path) {
        TrackSample s = new TrackSample();
        path.sample(0, s);
        return Pose.of(s);
    }

    private static Pose endOf(TrackPath path) {
        TrackSample s = new TrackSample();
        path.sample(path.length(), s);
        return Pose.of(s);
    }

    private int nodeAt(TrackKind kind, Pose at) {
        for (int edge : near(kind, at.x(), at.z())) {
            for (boolean atTo : new boolean[] {false, true}) {
                int node = atTo ? net.to(edge) : net.from(edge);
                Pose p = nodes.get(node);
                if (distance(p, at.x(), at.y(), at.z()) < SAME_PLACE) {
                    return node;
                }
            }
        }
        return -1;
    }

    private List<Integer> endsAt(int node, Pose at) {
        List<Integer> ends = new ArrayList<>();
        for (int edge : near(at.x(), at.z())) {
            if (net.from(edge) == node) {
                ends.add(RailNetwork.end(edge, false));
            }
            if (net.to(edge) == node) {
                ends.add(RailNetwork.end(edge, true));
            }
        }
        return ends;
    }

    /**
     * Where a new piece starts when the player points at {@code (x, y, z)} looking along {@code heading}: the end of a
     * track within {@code reach} (continuing it), else a point on it (branching off), else null.
     */
    public Pose snap(double x, double y, double z, double heading, double reach) {
        return snap(TrackKind.RAILS, x, y, z, heading, reach);
    }

    public Pose snap(TrackKind kind, double x, double y, double z, double heading, double reach) {
        int end = openEnd(kind, x, y, z, reach);
        return end != -1 ? leaving(end) : kind == TrackKind.RAILS ? midway(x, y, z, heading, reach) : null;
    }

    /** Where a piece coming in along {@code heading} joins the track near {@code (x, y, z)}, or null. */
    public Pose snapTarget(TrackKind kind, double x, double y, double z, double heading, double reach) {
        int end = openEnd(kind, x, y, z, reach);
        return end != -1 ? outOf(end) : kind == TrackKind.RAILS ? midway(x, y, z, heading, reach) : null;
    }

    private Pose midway(double x, double y, double z, double heading, double reach) {
        Hit hit = nearest(x, y, z, reach);
        if (hit == null) {
            return null;
        }
        TrackSample s = new TrackSample();
        double length = net.shape(hit.edge()).length();
        double at = hit.chainage() < SHORTEST ? 0 : hit.chainage() > length - SHORTEST ? length : hit.chainage();
        net.shape(hit.edge()).sample(at, s);
        Pose along = Pose.of(s);
        return Math.cos(along.heading() - heading) >= 0 ? along : along.turned();
    }

    /** Track at a point that runs along {@code heading}, for a car on several; null when there is none. */
    public TrackCursor beside(double x, double y, double z, double heading) {
        Hit hit = nearest(x, y, z, OFF_GAUGE);
        if (hit == null) {
            return null;
        }
        TrackSample s = new TrackSample();
        path(hit.edge()).sample(hit.chainage(), s);
        double along = Math.cos(s.heading - heading);
        return Math.abs(along) < ALONG ? null : new TrackCursor(hit.edge(), hit.chainage(), along > 0);
    }

    /** Closest point of any track within {@code reach}, or null. */
    public Hit nearest(double x, double y, double z, double reach) {
        return nearest(TrackKind.RAILS, x, y, z, reach);
    }

    public Hit nearest(TrackKind kind, double x, double y, double z, double reach) {
        Hit best = null;
        double limit = reach;
        TrackSample s = new TrackSample();
        for (int edge : near(kind, x, z)) {
            TrackPath path = path(edge);
            double length = path.length();
            double at = 0;
            double closest = Double.MAX_VALUE;
            for (double c = 0; c < length + 1; ) {
                path.sample(c, s);
                double d = distance(Pose.of(s), x, y, z);
                if (d < closest) {
                    closest = d;
                    at = Math.min(c, length);
                }
                c += Math.max(1, d - limit);
            }
            if (closest > limit + 1) {
                continue;
            }
            for (int i = 0; i < 8; i++) {
                path.sample(at, s);
                double flat = Math.sqrt(1 - s.grade * s.grade);
                double along = ((x - s.x) * Math.cos(s.heading) + (z - s.z) * Math.sin(s.heading)) * flat + (y - s.y) * s.grade;
                at = Math.max(0, Math.min(length, at + along));
            }
            path.sample(at, s);
            double d = distance(Pose.of(s), x, y, z);
            if (d <= limit) {
                limit = d;
                best = new Hit(edge, at, d);
            }
        }
        return best;
    }

    /** The lowest girder above {@code (x, y, z)}, or around it, whose middle passes within {@code reach} of it on the map; null when there is none. */
    public Hit overhead(double x, double y, double z, double reach) {
        Hit best = null;
        double lowest = y + UNDER;
        TrackSample s = new TrackSample();
        for (int edge : near(TrackKind.MONORAIL, x, z)) {
            TrackPath path = path(edge);
            double limit = reach;
            int n = (int) Math.ceil(path.length() * 4);
            Hit here = null;
            double height = 0;
            for (int i = 0; i <= n; i++) {
                path.sample(path.length() * i / n, s);
                double d = Math.hypot(s.x - x, s.z - z);
                if (d <= limit && s.y > y - TrackKind.GIRDER - 0.5) {
                    limit = d;
                    here = new Hit(edge, path.length() * i / n, d);
                    height = s.y;
                }
            }
            if (here != null && (height < lowest - 1 || height < lowest + 1 && (best == null || here.distance() < best.distance()))) {
                lowest = height;
                best = here;
            }
        }
        return best;
    }

    private static double distance(Pose p, double x, double y, double z) {
        return Math.sqrt((p.x() - x) * (p.x() - x) + (p.y() - y) * (p.y() - y) + (p.z() - z) * (p.z() - z));
    }

    public static List<Bed> bed(TrackKind kind, TrackPath path) {
        return kind == TrackKind.RAILS ? bed(path) : girder(path);
    }

    /** Blocks a girder fills. */
    private static List<Bed> girder(TrackPath path) {
        Map<Long, Bed> columns = new HashMap<>();
        TrackSample s = new TrackSample();
        int n = (int) Math.ceil(path.length() * 4);
        for (int i = 0; i <= n; i++) {
            path.sample(path.length() * i / n, s);
            int y = (int) Math.round(s.y - TrackKind.UNDERSIDE);
            for (double side = 0.25 - TrackKind.HALF_GIRDER; side < TrackKind.HALF_GIRDER; side += 0.25) {
                int x = (int) Math.floor(s.x - Math.sin(s.heading) * side);
                int z = (int) Math.floor(s.z + Math.cos(s.heading) * side);
                columns.putIfAbsent(key(x, z), new Bed(x, y, z, 8));
            }
        }
        return columns.values().stream().flatMap(b -> IntStream.range(0, TrackKind.GIRDER).mapToObj(up -> new Bed(b.x(), b.y() + up, b.z(), 8))).toList();
    }

    /** Bed blocks under a piece, one per column. */
    public static List<Bed> bed(TrackPath path) {
        Map<Long, Bed> columns = new HashMap<>();
        TrackSample s = new TrackSample();
        int n = (int) Math.ceil(path.length() * 4);
        for (int i = 0; i <= n; i++) {
            path.sample(path.length() * i / n, s);
            int y = (int) Math.floor(s.y + 1e-6);
            int layer = Math.min(8, (int) ((s.y + 1e-6 - y) * 8) + 1);
            for (double side = -HALF_WIDTH; side <= HALF_WIDTH; side += 0.25) {
                int x = (int) Math.floor(s.x - Math.sin(s.heading) * side);
                int z = (int) Math.floor(s.z + Math.cos(s.heading) * side);
                Bed bed = new Bed(x, y, z, layer);
                columns.merge(key(x, z), bed, (a, b) -> a.y() * 8 + a.layer() >= b.y() * 8 + b.layer() ? a : b);
            }
        }
        return List.copyOf(columns.values());
    }

    private void index(int edge) {
        TrackPath path = path(edge);
        TrackSample s = new TrackSample();
        int n = (int) Math.ceil(path.length() / 4);
        for (int i = 0; i <= n; i++) {
            path.sample(path.length() * i / n, s);
            cells.computeIfAbsent(cell(s.x, s.z, 0, 0), k -> new HashSet<>()).add(edge);
        }
        nodes.putIfAbsent(net.from(edge), startOf(path));
        nodes.putIfAbsent(net.to(edge), endOf(path));
    }

    /** Edges with track in the cells around a point, in id order. */
    public Set<Integer> near(double x, double z) {
        Set<Integer> out = new TreeSet<>();
        for (int i = -1; i <= 1; i++) {
            for (int j = -1; j <= 1; j++) {
                out.addAll(cells.getOrDefault(cell(x, z, i, j), Set.of()));
            }
        }
        return out;
    }

    private List<Integer> near(TrackKind kind, double x, double z) {
        return near(x, z).stream().filter(edge -> kind(edge) == kind).toList();
    }

    private static long cell(double x, double z, int i, int j) {
        return key(Math.floorDiv((int) Math.floor(x), CELL) + i, Math.floorDiv((int) Math.floor(z), CELL) + j);
    }

    static long key(int x, int z) {
        return (long) x << 32 | z & 0xFFFFFFFFL;
    }
}
