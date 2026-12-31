package com.wf.combinedassault.render.gem;

import com.wf.combinedassault.render.gem.VehicleAssembly.Work;
import com.wf.combinedassault.render.gem.shard.ShardCut;
import com.wf.combinedassault.render.gem.shard.SkinTouch;
import com.wf.gemrender.gltf.NodeTable;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * Four arms, two a side, put a rail car together: every part rises from the pit beside the track, is carried to its place
 * by its edge and welded on. Pure function of ticks. Coordinates: the car's, body parts {@link Shop#raised} over their place.
 */
final class CarPlan {

    /**
     * @param floor  of the hall
     * @param raised body over its place while plates go on
     * @param spread hoist posts off the middle, along the car
     */
    record Shop(float floor, float raised, float spread) {
    }

    enum Stage {
        WHEELS, FRAME, FLOOR, INSIDE, SIDES, ROOF;

        boolean high() {
            return this != WHEELS && this != FRAME;
        }

        boolean flat() {
            return this == FRAME || this == FLOOR || this == ROOF;
        }
    }

    /** How a part stands on the lift: as in its place, turned about the upright, its outer side up. */
    private enum Stand { ALONG, ACROSS, TIPPED }

    /** One arm. {@code base}: its foot, on the mast. */
    static final class Pose {
        final Vector3f base = new Vector3f(), at = new Vector3f(), normal = new Vector3f();
        Work work = Work.MOVE;
        /** Tool wheel, quarter turns: 0 gripper, 1 welder, -1 nutrunner. */
        float tool;

        Pose set(Pose from) {
            base.set(from.base);
            at.set(from.at);
            normal.set(from.normal);
            work = from.work;
            tool = from.tool;
            return this;
        }

        void into(CarAssembly.Arm out) {
            out.base.set(base);
            out.at.set(at);
            out.normal.set(normal);
            out.work = work;
            out.tool = tool;
        }
    }

    /** Between two stands, half way: tool out from the car, mast down, foot off to the car's end; along the car first (> 0) or last. */
    private record Way(float aside, float dip, float lead, float slide) {
    }

    static final class Trip {
        final Stage stage;
        final int lane;
        final int[] plates;
        int round;
        private Stand stand;
        private boolean below;
        /** What it is joined with. */
        Work join = Work.WELD;
        private Way way;
        /** From the finished weld to where it waits. */
        private final Vector3f back = new Vector3f();
        /** To what is there already; 0 = touches it. */
        float gap;
        /** Edge it is held by, in its place; tool's side there. */
        final Vector3f clamp = new Vector3f(), normal = new Vector3f();
        /** On the lift: turn, clamp, extent below and above it, size. */
        final Quaternionf stood = new Quaternionf();
        final Vector3f from = new Vector3f(), size = new Vector3f();
        float under, over, lid;
        /** Ticks. */
        float fetch, carry, start, picked, placed, end;
        final Pose pick = new Pose(), seat = new Pose(), weld = new Pose();
        final List<Vector3f> seam = new ArrayList<>();
        /** Hold its loose pieces together on the way: both ends, the one nearer the last bead first. */
        final List<Vector3f[]> straps = new ArrayList<>();
        final Vector3f facing = new Vector3f();

        Trip(Stage stage, int lane, int[] plates) {
            this.stage = stage;
            this.lane = lane;
            this.plates = plates;
        }
    }

    /** Lane: bit 0 = the car's right (-x), bit 1 = its rear (-z). */
    static final int LANES = 4;
    /** Of AssemblyRig.arm in wfcore. */
    private static final float UPPER = 3, FORE = 2.7F, SHOULDER = 1.15F, TOOL = 0.65F;
    static final float REACH = UPPER + FORE - 0.02F;
    /** Of the drawn machinery, tools/rail_shop_models.py in wfcore: masts off the track's middle, their way and heights, the pit. */
    private static final float MAST = 3, NEAR = 0.65F, FAR = 8.5F, LOW = 1.4F, HIGH = 3.2F, PIT = 1.41F, PIT_END = 9.2F,
            PARKED = 2.2F;

    private static final Pattern WHEELS = Pattern.compile("^(axle|driver|pony)_\\w*$"), RODS = Pattern.compile("^(cross|rod|main)_\\w*$"),
            FRAME = Pattern.compile("^chassis$"), SHELL = Pattern.compile("^body$"), CUT = Pattern.compile("^(chassis|body|cab|glass\\w*)$"),
            WELDED = Pattern.compile("^(chassis|body)$"), OUTSIDE = Pattern.compile("^(glass|door|handle|window)\\w*$");

    /** Ticks, least and at leisure. */
    private static final float FETCH = 26, FETCH_MOST = 56, CARRY = 44, CARRY_MOST = 88, WELD = 16, UNHAND = 8, ROUND = 150;
    /** Spare time that makes smaller parts worth it. */
    private static final float AT_EASE = 1.25F;
    private static final float LEAD = 26, RISE = 42, WAIT = 8, SINK = 30, HOVER = 14;
    /** A strap's way into the tool. */
    static final float WIND = 24;
    /** After the last weld, to be out of the way of the hoists. */
    static final float PARK = 45;
    /** Lanes set off this far apart. */
    private static final float[] STAGGER = {0, 7, 10.5F, 3.5F};
    private static final float STAGGERED = 11;
    /** Clamp over the floor on the lift: frame, body. */
    private static final float PRESENT_LOW = 2, PRESENT = 2.9F;
    /** Largest part, blocks: across the pit, along it, high; thicker than {@link #SLIM} = not past the hoist posts, this far off them. */
    private static final float DEEP = 1.24F, LONG = 9.4F, TALL = 3.4F, SLIM = 0.62F, CLEAR = 0.3F;
    /** Weld from the clamp at most; blocks a tick of welding. */
    private static final float SEAM = 2.2F, ALONG = 0.03F;
    /** Least worth a trip, m2. */
    private static final float WORTH = 0.7F;
    /** Plate that is a wall of its own, m2; body lower than this is all floor. */
    private static final float WALL = 0.3F, DECK = 1.2F;
    /** Comes down on its place from; fingers past the edge. */
    private static final float OVER = 0.45F, BITE = 0.07F;
    private static final float DIAGONAL = Mth.SQRT_OF_TWO / 2;
    private static final int BEADS = 5;
    /** Gap that takes a strap, its thickness. */
    private static final float LOOSE = 0.35F, STRAP = 0.07F;

    final Shop shop;
    /** Until the car is whole. */
    final float ticks;
    final List<Trip> trips = new ArrayList<>();
    final List<List<Trip>> lanes = new ArrayList<>();
    private final List<Way> home = new ArrayList<>();
    /** Per plate. */
    final Trip[] of;
    int rounds;
    /** Over 1: too little time for arms at their speed. */
    float haste = 1;

    private final ShardCut cut;
    private final SkinTouch touch;
    private final String[] names;
    private Stage[] stages;
    /** Underside of the body at the hoists, front and rear. */
    private float[] sills;
    /** In slabs the lift just takes, fittings and all; else floor, fittings, walls, roof. */
    private boolean ready;
    private final Vector3f[] lo, hi;
    private final List<float[]> obstacles = new ArrayList<>();

    CarPlan(ShardCut cut, NodeTable table, Shop shop, float ticks) {
        this.cut = cut;
        this.shop = shop;
        this.ticks = ticks;
        touch = cut.touch;
        int n = cut.shards.length;
        of = new Trip[n];
        names = IntStream.range(0, n).mapToObj(i -> name(table, cut.joints[i])).toArray(String[]::new);
        lo = new Vector3f[n];
        hi = new Vector3f[n];
        for (int i = 0; i < n; i++) {
            lo[i] = new Vector3f(Float.MAX_VALUE);
            hi[i] = new Vector3f(-Float.MAX_VALUE);
            for (Vector3f p : touch.points[i]) {
                lo[i].min(p);
                hi[i].max(p);
            }
        }
        hall();
        IntStream.range(0, LANES).forEach(lane -> lanes.add(new ArrayList<>()));
        List<List<Trip>> order = arrange();
        rounds = order.size();
        for (List<Trip> round : order) {
            for (Trip trip : round) {
                trips.add(trip);
                lanes.get(trip.lane).add(trip);
                for (int i : trip.plates) {
                    of[i] = trip;
                }
            }
        }
        for (List<Trip> lane : lanes) {
            Pose before = park(lanes.indexOf(lane), shop.floor, new Pose());
            for (Trip trip : lane) {
                hold(trip, Math.abs(before.base.z));
                pace(trip, before.at);
                before = trip.seat;
            }
        }
        schedule(order);
        trips.forEach(this::seam);
        trips.forEach(this::strap);
        trips.forEach(this::back);
        trips.forEach(trip -> trip.way = way(before(trip), trip.pick));
        for (List<Trip> lane : lanes) {
            Pose park = park(lanes.indexOf(lane), shop.floor, new Pose());
            home.add(lane.isEmpty() ? null : way(after(lane.getLast(), ticks, new Pose()), park));
        }
    }

    /** Per joint: 0 = cut into plates, else one piece. */
    static int[] whole(NodeTable table, int joints) {
        return IntStream.range(0, joints).map(joint -> CUT.matcher(name(table, joint)).matches() ? 0 : joint + 1).toArray();
    }

    private static String name(NodeTable table, int slot) {
        String name = table.nodeName(slot);
        return name == null ? "" : name.toLowerCase(Locale.ROOT);
    }

    static float side(int lane) {
        return (lane & 1) == 0 ? 1 : -1;
    }

    static float end(int lane) {
        return (lane & 2) == 0 ? 1 : -1;
    }

    private static int lane(Vector3f at) {
        return (at.x >= 0 ? 0 : 1) + (at.z >= 0 ? 0 : 2);
    }

    // What goes together

    private Stage[] stages() {
        float low = Float.MAX_VALUE, top = -Float.MAX_VALUE, wide = 0;
        for (int i = 0; i < of.length; i++) {
            if (SHELL.matcher(names[i]).matches()) {
                low = Math.min(low, lo[i].y);
                top = Math.max(top, hi[i].y);
                wide = Math.max(wide, hi[i].x);
            }
        }
        Stage[] out = new Stage[of.length];
        for (int i = 0; i < out.length; i++) {
            Vector3f c = cut.shards[i].centre();
            boolean flat = Math.abs(cut.shards[i].normal().y) > 0.6F, shell = SHELL.matcher(names[i]).matches();
            float y = (c.y - low) / (top - low);
            out[i] = wheel(i) || !ready && RODS.matcher(names[i]).matches() ? Stage.WHEELS
                    : FRAME.matcher(names[i]).matches() || RODS.matcher(names[i]).matches() ? Stage.FRAME
                    : top - low < DECK ? Stage.FLOOR
                    : ready ? hi[i].y > top - DEEP && lo[i].y > low + DECK ? Stage.ROOF : Math.abs(c.x) > wide - SLIM ? Stage.SIDES
                            : hi[i].y < low + DEEP ? Stage.FLOOR : Stage.INSIDE
                    : flat && y < 0.3F ? Stage.FLOOR
                    : flat && y > (shell ? 0.6F : 0.75F) ? Stage.ROOF
                    : shell || OUTSIDE.matcher(names[i]).matches() ? Stage.SIDES : Stage.INSIDE;
        }
        return out;
    }

    private boolean wheel(int plate) {
        return WHEELS.matcher(names[plate]).matches();
    }

    private record Bundle(Stage stage, int lane, List<Integer> plates) {
    }

    private float area(List<Integer> plates) {
        float area = 0;
        for (int i : plates) {
            area += cut.shards[i].area();
        }
        return area;
    }

    private Vector3f[] box(List<Integer> plates) {
        Vector3f a = new Vector3f(Float.MAX_VALUE), b = new Vector3f(-Float.MAX_VALUE);
        for (int i : plates) {
            a.min(lo[i]);
            b.max(hi[i]);
        }
        return new Vector3f[]{a, b};
    }

    private List<Integer> plates(Stage stage) {
        return IntStream.range(0, of.length).filter(i -> stages[i] == stage).boxed().toList();
    }

    /** {@code shares[stage]}: parts a lane should make of it. */
    private List<Bundle> bundles(int[] shares) {
        List<Bundle> out = new ArrayList<>();
        int[] load = new int[LANES];
        plates(Stage.WHEELS).stream().filter(this::wheel).sorted(Comparator.comparingDouble(i -> -Math.abs(cut.shards[i].centre().z))).forEach(i -> {
            int half = cut.shards[i].centre().z >= 0 ? 0 : 2, lane = load[half] <= load[half + 1] ? half : half + 1;
            load[lane]++;
            out.add(new Bundle(Stage.WHEELS, lane, List.of(i)));
        });
        for (int side = 0; side < 2; side++) {
            int own = side;
            List<Integer> rods = plates(Stage.WHEELS).stream().filter(i -> !wheel(i) && (lane(cut.shards[i].centre()) & 1) == own).toList();
            if (!rods.isEmpty()) {
                out.add(new Bundle(Stage.WHEELS, load[side] <= load[side + 2] ? side : side + 2, rods));
            }
        }
        for (Stage stage : Stage.values()) {
            if (stage == Stage.WHEELS) {
                continue;
            }
            List<List<Integer>> quarters = new ArrayList<>();
            IntStream.range(0, LANES).forEach(lane -> quarters.add(new ArrayList<>()));
            float[] areas = new float[LANES];
            plates(stage).stream().sorted(Comparator.comparingDouble(i -> -Math.abs(cut.shards[i].centre().x))).forEach(i -> {
                Vector3f c = cut.shards[i].centre();
                int lane = lane(c), other = lane ^ 1;
                if (Math.abs(c.x) < 0.3F && areas[other] < areas[lane]) {
                    lane = other;
                }
                quarters.get(lane).add(i);
                areas[lane] += cut.shards[i].area();
            });
            for (int lane = 0; lane < LANES; lane++) {
                List<List<Integer>> walls = ready && !quarters.get(lane).isEmpty() ? List.of(quarters.get(lane)) : walls(stage, quarters.get(lane));
                float all = area(quarters.get(lane));
                List<List<Integer>> parts = new ArrayList<>();
                for (List<Integer> wall : walls) {
                    parts.addAll(split(stage, wall, Math.round(area(wall) / all * shares[stage.ordinal()])));
                }
                for (List<Integer> part : ready ? parts : tidy(parts)) {
                    out.add(new Bundle(stage, lane, part));
                }
            }
        }
        return out;
    }

    /** Walls that face one way, small pieces with the one they hang on. */
    private List<List<Integer>> walls(Stage stage, List<Integer> plates) {
        if (stage.flat() || plates.isEmpty()) {
            return plates.isEmpty() ? List.of() : List.of(plates);
        }
        int[] facing = new int[of.length];
        Arrays.fill(facing, -1);
        ArrayDeque<Integer> open = new ArrayDeque<>();
        plates.stream().sorted(Comparator.comparingDouble(i -> -cut.shards[i].area())).filter(i -> cut.shards[i].area() > WALL).forEach(i -> {
            facing[i] = cut.shards[i].normal().absolute(new Vector3f()).maxComponent();
            open.add(i);
        });
        List<Integer> large = List.copyOf(open);
        if (large.isEmpty()) {
            return List.of(plates);
        }
        boolean[] own = new boolean[of.length];
        plates.forEach(i -> own[i] = true);
        while (!open.isEmpty()) {
            int at = open.remove();
            for (int k : touch.near[at]) {
                if (own[k] && facing[k] < 0) {
                    facing[k] = facing[at];
                    open.add(k);
                }
            }
        }
        List<List<Integer>> out = List.of(new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
        for (int i : plates) {
            int to = facing[i] >= 0 ? facing[i] : facing[large.stream().min(Comparator.comparingDouble(k ->
                    cut.shards[k].centre().distanceSquared(cut.shards[i].centre()))).orElseThrow()];
            out.get(to).add(i);
        }
        return out.stream().filter(wall -> !wall.isEmpty()).toList();
    }

    private List<List<Integer>> split(Stage stage, List<Integer> plates, int count) {
        List<List<Integer>> out = new ArrayList<>();
        if (plates.isEmpty()) {
            return out;
        }
        out.add(plates);
        while (true) {
            List<Integer> next = null;
            int axis = -1;
            float most = 0;
            for (List<Integer> part : out) {
                int forced = part.size() < 2 ? -1 : tooLarge(stage, part);
                float area = area(part) + (forced >= 0 ? 1000 : 0);
                if (area > most && part.size() > 1 && (forced >= 0 || out.size() < count && area > 2 * WORTH)) {
                    most = area;
                    next = part;
                    axis = forced;
                }
            }
            if (next == null) {
                return out;
            }
            out.remove(next);
            out.addAll(halves(next, axis));
        }
    }

    /** Across the pit, high, along it: axes of the car. */
    private static int[] axes(Stand stand) {
        return switch (stand) {
            case ALONG -> new int[]{0, 1, 2};
            case ACROSS -> new int[]{2, 1, 0};
            case TIPPED -> new int[]{1, 0, 2};
        };
    }

    /** The first of the body, in one layer: comes up from under its place. */
    private boolean below(Stage stage) {
        return ready && stage == Stage.FLOOR;
    }

    /** Axis to cut a part across for the lift to take it; -1 = fits. */
    private int tooLarge(Stage stage, Vector3f size, Stand stand) {
        int[] axes = axes(stand);
        float deep = size.get(axes[0]);
        return deep > DEEP ? axes[0] : size.get(axes[1]) > TALL ? axes[1]
                : size.get(axes[2]) > (stage.high() && deep > SLIM && !below(stage) ? shop.spread - CLEAR : LONG) ? axes[2] : -1;
    }

    private Stand stand(Stage stage, Vector3f[] box) {
        Vector3f size = new Vector3f(box[1]).sub(box[0]);
        Stand usual = stage.flat() ? Stand.TIPPED : size.x > size.z ? Stand.ACROSS : Stand.ALONG;
        return tooLarge(stage, size, usual) < 0 ? usual : Arrays.stream(Stand.values()).min(Comparator
                .comparing((Stand stand) -> tooLarge(stage, size, stand) >= 0).thenComparingDouble(stand -> size.get(axes(stand)[0]))).orElseThrow();
    }

    private int tooLarge(Stage stage, List<Integer> part) {
        Vector3f[] box = box(part);
        Stand stand = stand(stage, box);
        return tooLarge(stage, box[1].sub(box[0]), stand);
    }

    private List<List<Integer>> halves(List<Integer> part, int axis) {
        Vector3f[] box = box(part);
        int along = axis >= 0 ? axis : box[1].sub(box[0]).maxComponent();
        List<Integer> sorted = part.stream().sorted(Comparator.comparingDouble(i -> cut.shards[i].centre().get(along))).toList();
        if (axis == 2) {
            List<List<Integer>> parts = Stream.of(true, false).map(within -> sorted.stream()
                    .filter(i -> Math.max(-lo[i].z, hi[i].z) < shop.spread - CLEAR == within).toList()).toList();
            if (parts.stream().noneMatch(List::isEmpty)) {
                return parts;
            }
        }
        float half = area(sorted) / 2, sum = 0;
        int k = 0;
        while (k < sorted.size() - 1 && (k == 0 || sum + cut.shards[sorted.get(k)].area() / 2 < half)) {
            sum += cut.shards[sorted.get(k++)].area();
        }
        return List.of(sorted.subList(0, k), sorted.subList(k, sorted.size()));
    }

    /** Pieces loose in their part go with one they touch. */
    private List<List<Integer>> tidy(List<List<Integer>> parts) {
        int[] owner = new int[of.length];
        Arrays.fill(owner, -1);
        for (int p = 0; p < parts.size(); p++) {
            for (int i : parts.get(p)) {
                owner[i] = p;
            }
        }
        for (int p = 0; p < parts.size(); p++) {
            int here = p;
            pieces(parts.get(p)).stream().sorted(Comparator.comparingDouble(piece -> -area(piece))).skip(1).forEach(piece -> piece.stream()
                    .flatMapToInt(i -> Arrays.stream(touch.near[i])).map(i -> owner[i]).filter(o -> o >= 0 && o != here).findFirst()
                    .ifPresent(to -> piece.forEach(i -> owner[i] = to)));
        }
        List<List<Integer>> out = new ArrayList<>();
        parts.forEach(part -> out.add(new ArrayList<>()));
        for (int i = 0; i < owner.length; i++) {
            if (owner[i] >= 0) {
                out.get(owner[i]).add(i);
            }
        }
        out.removeIf(List::isEmpty);
        return out;
    }

    private List<List<Integer>> pieces(List<Integer> part) {
        List<List<Integer>> out = new ArrayList<>();
        List<Integer> left = new ArrayList<>(part);
        while (!left.isEmpty()) {
            List<Integer> piece = new ArrayList<>();
            ArrayDeque<Integer> open = new ArrayDeque<>(List.of(left.removeLast()));
            while (!open.isEmpty()) {
                int at = open.remove();
                piece.add(at);
                for (int k : touch.near[at]) {
                    if (left.remove((Integer) k)) {
                        open.add(k);
                    }
                }
            }
            out.add(piece);
        }
        return out;
    }

    // Order

    private List<List<Trip>> arrange() {
        stages = stages();
        List<List<Trip>> full = parted();
        if (least(full) <= time()) {
            return full;
        }
        ready = true;
        stages = stages();
        return parted();
    }

    private float time() {
        return ticks - LEAD - STAGGERED;
    }

    private List<List<Trip>> parted() {
        sills = new float[]{sill(shop.spread), sill(-shop.spread)};
        Map<Stage, Float> weight = new EnumMap<>(Stage.class);
        for (Stage stage : Stage.values()) {
            float[] areas = new float[LANES];
            plates(stage).forEach(i -> areas[lane(cut.shards[i].centre())] += cut.shards[i].area());
            float most = Math.max(Math.max(areas[0], areas[1]), Math.max(areas[2], areas[3]));
            if (stage != Stage.WHEELS && most > 0) {
                weight.put(stage, most);
            }
        }
        float all = (float) weight.values().stream().mapToDouble(Float::doubleValue).sum();
        List<List<Trip>> best = null;
        for (int want = Math.max(weight.size(), (int) (time() / ROUND)); want >= weight.size(); want--) {
            int[] shares = new int[Stage.values().length];
            int total = want;
            weight.forEach((stage, area) -> shares[stage.ordinal()] = Math.max(1, Math.round(area / all * total)));
            List<Bundle> bundles = bundles(shares);
            List<List<Trip>> rounds = rounds(bundles);
            if (best == null || least(rounds) < least(best)) {
                best = rounds;
            }
            if (least(best) * AT_EASE <= time()) {
                break;
            }
            for (int most = rounds.size(); want == weight.size() && most > 1 && least(best) * AT_EASE > time(); most--) {
                rounds = rounds(joined(bundles, most));
                if (least(rounds) < least(best)) {
                    best = rounds;
                }
            }
        }
        return best;
    }

    /** At most so many parts a lane, as far as the lift takes them: those that touch first, then neighbours. */
    private List<Bundle> joined(List<Bundle> bundles, int most) {
        List<Bundle> out = new ArrayList<>();
        for (int lane = 0; lane < LANES; lane++) {
            int own = lane;
            List<Bundle> parts = new ArrayList<>(bundles.stream().filter(b -> b.lane == own).toList());
            while (parts.size() > most) {
                Bundle one = null, two = null;
                float least = Float.MAX_VALUE;
                for (int i = 0; i < parts.size(); i++) {
                    for (int k = 0; k < i; k++) {
                        Bundle a = parts.get(i), b = parts.get(k);
                        if (a.stage == Stage.WHEELS || b.stage == Stage.WHEELS || a.stage.high() != b.stage.high()) {
                            continue;
                        }
                        Vector3f[] p = box(a.plates), q = box(b.plates);
                        float loose = p[0].sub(q[1], new Vector3f()).max(q[0].sub(p[1], new Vector3f())).max(new Vector3f()).length();
                        float parted = volume(p) + volume(q);
                        p[0].min(q[0]);
                        p[1].max(q[1]);
                        float cost = volume(p) - parted + loose * 8 + Math.abs(a.stage.ordinal() - b.stage.ordinal()) + (area(a.plates) + area(b.plates)) * 0.1F;
                        Stage stage = joined(a, b);
                        if (cost < least && tooLarge(stage, p[1].sub(p[0]), stand(stage, p)) < 0) {
                            least = cost;
                            one = a;
                            two = b;
                        }
                    }
                }
                if (one == null) {
                    break;
                }
                parts.remove(one);
                parts.remove(two);
                parts.add(new Bundle(joined(one, two), lane, Stream.concat(one.plates.stream(), two.plates.stream()).toList()));
            }
            out.addAll(parts);
        }
        return out;
    }

    private Stage joined(Bundle a, Bundle b) {
        return area(a.plates) > area(b.plates) ? a.stage : b.stage;
    }

    private static float volume(Vector3f[] box) {
        Vector3f size = new Vector3f(box[1]).sub(box[0]).max(new Vector3f(0.1F));
        return size.x * size.y * size.z;
    }

    private static float least(List<List<Trip>> rounds) {
        return (float) rounds.stream().mapToDouble(CarPlan::shortest).sum();
    }

    private static float shortest(List<Trip> round) {
        return FETCH + CARRY + WELD;
    }

    /** Each lane one part a round; a part goes on only next to what is there. */
    private List<List<Trip>> rounds(List<Bundle> bundles) {
        List<Bundle> left = new ArrayList<>(bundles);
        boolean[] on = new boolean[of.length];
        List<List<Trip>> out = new ArrayList<>();
        while (!left.isEmpty()) {
            List<Bundle> round = new ArrayList<>();
            boolean high = left.stream().allMatch(b -> b.stage.high());
            Stage now = left.stream().filter(b -> b.stage.high() == high && held(b, on)).map(Bundle::stage).min(Comparator.naturalOrder()).orElse(null);
            for (int lane = 0; lane < LANES; lane++) {
                int own = lane;
                left.stream().filter(b -> b.lane == own && b.stage == now && held(b, on)).min(Comparator.comparingDouble(this::order)).ifPresent(round::add);
            }
            float gap = 0;
            if (round.isEmpty()) {
                Bundle nearest = left.stream().filter(b -> b.stage.high() == high).min(Comparator.comparingDouble(b -> gap(b, on))).orElseThrow();
                gap = gap(nearest, on);
                round.add(nearest);
            }
            left.removeAll(round);
            List<Trip> made = new ArrayList<>();
            for (Bundle b : round) {
                Trip trip = new Trip(b.stage, b.lane, b.plates.stream().mapToInt(Integer::intValue).toArray());
                trip.gap = gap;
                trip.below = below(b.stage);
                if (area(b.plates.stream().filter(i -> !WELDED.matcher(names[i]).matches()).toList()) > area(b.plates) / 2) {
                    trip.join = Work.BOLT;
                }
                trip.stand = stand(b.stage, box(b.plates));
                trip.round = out.size();
                made.add(trip);
                b.plates.forEach(i -> on[i] = true);
            }
            out.add(made);
        }
        return out;
    }

    /** Body: from the hoists' shoes to middle and ends, bottom first. */
    private float order(Bundle b) {
        if (b.stage == Stage.WHEELS) {
            return wheel(b.plates.getFirst()) ? -Math.abs(cut.shards[b.plates.getFirst()].centre().z) : 50;
        }
        Vector3f[] box = box(b.plates);
        return (b.stage.flat() ? 0 : box[0].y * 3) + Math.abs(Math.abs(box[0].z + box[1].z) / 2 - (b.stage.high() ? shop.spread : 8));
    }

    private boolean held(Bundle b, boolean[] on) {
        if (b.stage == Stage.WHEELS) {
            return wheel(b.plates.getFirst()) || b.plates.stream().anyMatch(i -> Arrays.stream(touch.near[i]).anyMatch(k -> on[k]));
        }
        for (int i : b.plates) {
            for (int k : touch.near[i]) {
                if (on[k] && stages[k].high() == b.stage.high()) {
                    return true;
                }
            }
            if (b.stage.high() ? shod(i, shop.spread) || shod(i, -shop.spread) : axled(i, on)) {
                return true;
            }
        }
        return false;
    }

    private boolean axled(int plate, boolean[] on) {
        return IntStream.range(0, of.length).anyMatch(k -> on[k] && wheel(k)
                && lo[plate].z < cut.shards[k].centre().z && hi[plate].z > cut.shards[k].centre().z);
    }

    private float sill(float z) {
        return (float) IntStream.range(0, of.length).filter(k -> stages[k].high() && lo[k].z < z && hi[k].z > z).mapToDouble(k -> lo[k].y).min().orElse(0);
    }

    /** On the hoist's shoes. */
    private boolean shod(int plate, float z) {
        return lo[plate].y < sills[z > 0 ? 0 : 1] + 0.35F && lo[plate].z < z + 0.3F && hi[plate].z > z - 0.3F;
    }

    private float gap(Bundle b, boolean[] on) {
        float least = Float.MAX_VALUE;
        for (int i : b.plates) {
            for (int k = 0; k < of.length; k++) {
                if (on[k] && stages[i].high() == stages[k].high()) {
                    Vector3f apart = new Vector3f(lo[i]).sub(hi[k]).max(new Vector3f(lo[k]).sub(hi[i])).max(new Vector3f());
                    if (apart.length() < least) {
                        least = Math.min(least, touch.gap(i, k));
                    }
                }
            }
        }
        return least;
    }

    /** At leisure, from where the lane's last trip ends. */
    private void pace(Trip trip, Vector3f before) {
        trip.fetch = Math.clamp(18 + 6 * before.distance(trip.pick.at), FETCH, FETCH_MOST);
        trip.carry = Math.clamp(28 + 8 * trip.from.distance(trip.clamp), CARRY, CARRY_MOST);
    }

    private static float length(List<Trip> round) {
        return (float) round.stream().mapToDouble(trip -> trip.fetch + trip.carry).max().orElseThrow() + WELD;
    }

    private void schedule(List<List<Trip>> order) {
        float time = time(), least = least(order), wanted = (float) order.stream().mapToDouble(CarPlan::length).sum();
        haste = Math.max(1, least / time);
        float leisure = wanted > least ? Math.clamp((time - least) / (wanted - least), 0, 1) : 1, spare = Math.max(0, time - wanted);
        float weights = (float) order.stream().mapToDouble(CarPlan::weight).sum(), at = LEAD;
        for (List<Trip> round : order) {
            float length = Mth.lerp(leisure, shortest(round), length(round)) / haste + spare * weight(round) / weights;
            for (Trip trip : round) {
                trip.start = at + STAGGER[trip.lane];
                trip.picked = trip.start + Mth.lerp(leisure, FETCH, trip.fetch) / haste;
                trip.placed = trip.picked + Mth.lerp(leisure, CARRY, trip.carry) / haste;
                trip.end = trip.start + length;
            }
            at += length;
        }
    }

    private static float weight(List<Trip> round) {
        return round.stream().allMatch(trip -> trip.stage == Stage.WHEELS) ? 0.35F : 1;
    }

    private Pose before(Trip trip) {
        List<Trip> lane = lanes.get(trip.lane);
        int index = lane.indexOf(trip);
        return index == 0 ? park(trip.lane, shop.floor, new Pose()) : after(lane.get(index - 1), trip.start, new Pose());
    }

    private void back(Trip trip) {
        Pose done = after(trip, trip.end, new Pose()), pose = new Pose();
        float side = side(trip.lane), best = Float.MAX_VALUE;
        for (Vector3f back : new Vector3f[]{new Vector3f(done.normal).mul(0.7F).add(side * 0.28F, 0, 0), new Vector3f(done.normal).mul(0.4F),
                new Vector3f(side * 0.35F, 0.2F, 0.4F), new Vector3f(side * 0.35F, 0.2F, -0.4F), new Vector3f(0, 0.25F, 0)}) {
            float sum = 0;
            for (int k = 1; k <= 4; k++) {
                pose.set(done).at.fma(k / 4F, back);
                sum += fouls(pose) + Math.max(0, stretch(pose) - REACH);
            }
            if (sum < best - 0.01F) {
                best = sum;
                trip.back.set(back);
            }
        }
    }

    /** Clear of the hall. */
    private Way way(Pose from, Pose to) {
        Pose pose = new Pose();
        float best = Float.MAX_VALUE;
        Way out = null;
        for (float dip : new float[]{0, 0.9F, 1.8F}) {
            for (float aside : new float[]{0.4F, 0, 0.8F, -0.6F, 1.2F, -1.2F}) {
                for (float lead : new float[]{0, 0.35F, -0.35F}) {
                    for (float slide : new float[]{0, 0.8F, -0.8F, 1.6F, -1.6F, 2.4F, -2.4F}) {
                        Way way = new Way(aside, dip, lead, slide);
                        float sum = Math.abs(aside) * 0.03F + Math.abs(lead) * 0.05F + dip * 0.03F + Math.abs(slide) * 0.03F;
                        for (int k = 1; k < 30 && sum < best; k++) {
                            travel(from, to, k / 30F, UNHAND, way, pose);
                            sum += fouls(pose) + Math.max(0, stretch(pose) - REACH) + Math.max(0, 1 - pose.at.distance(pose.base.x, pose.at.y, pose.base.z)) * 0.1F;
                        }
                        if (sum < best) {
                            best = sum;
                            out = way;
                        }
                    }
                }
            }
        }
        return out;
    }

    // Where the arms stand

    /** Of RailShopMachine.slices in wfcore; posts of its hoists. */
    private void hall() {
        box(-4.5F, 0, -10.5F, -3.5F, 1, 10.5F);
        box(-4.5F, 6, -10.5F, -3.5F, 7, 10.5F);
        box(-4.5F, 11, -10.5F, -3.5F, 12, 10.5F);
        box(-4.5F, 1, -1.5F, -3.5F, 3, 1.5F);
        box(3.5F, 2, -7.5F, 4.5F, 3, 7.5F);
        for (int z = -10; z <= 10; z += 5) {
            box(-4.5F, 1, z - 0.5F, -3.5F, 11, z + 0.5F);
            if (Math.abs(z) < 10) {
                box(3.5F, 0, z - 0.5F, 4.5F, 2, z + 0.5F);
            }
        }
        for (int lane = 0; lane < LANES; lane++) {
            float x = side(lane) * 2.17F, z = end(lane) * shop.spread;
            box(x - 0.17F, 5.25F, z - 0.26F, x + 0.17F, 11, z + 0.26F);
        }
    }

    private void box(float x0, float y0, float z0, float x1, float y1, float z1) {
        obstacles.add(new float[]{x0, y0 + shop.floor, z0, x1, y1 + shop.floor, z1});
    }

    private final Vector3f shoulder = new Vector3f(), elbow = new Vector3f(), wrist = new Vector3f(), probe = new Vector3f();

    /** Shoulder to wrist; more than {@link #REACH} = tool out of place. */
    float stretch(Pose pose) {
        shoulder.set(pose.base).add(0, SHOULDER, 0);
        return wrist.set(pose.at).fma(TOOL, pose.normal).distance(shoulder);
    }

    /** Depth the arm is in the hall or its hoists, summed over its links. */
    float fouls(Pose pose) {
        float stretch = stretch(pose), d = Math.clamp(stretch, 0.6F, REACH);
        elbow.set(wrist).sub(shoulder);
        float yaw = (float) Math.atan2(elbow.x, elbow.z);
        float upper = (float) (Math.atan2(Math.hypot(elbow.x, elbow.z), elbow.y) - Math.acos((UPPER * UPPER + d * d - FORE * FORE) / (2 * UPPER * d)));
        elbow.set(0, UPPER * (float) Math.cos(upper), UPPER * (float) Math.sin(upper)).rotateY(yaw).add(shoulder);
        return within(shoulder, elbow, 0.2F) + within(elbow, wrist, 0.17F) + within(wrist, pose.at, 0.24F);
    }

    private float within(Vector3f a, Vector3f b, float radius) {
        float sum = 0;
        for (float[] o : obstacles) {
            if (Math.max(a.x, b.x) + radius < o[0] || Math.min(a.x, b.x) - radius > o[3] || Math.max(a.y, b.y) + radius < o[1]
                    || Math.min(a.y, b.y) - radius > o[4] || Math.max(a.z, b.z) + radius < o[2] || Math.min(a.z, b.z) - radius > o[5]) {
                continue;
            }
            float most = 0;
            for (int k = 0; k <= 8; k++) {
                a.lerp(b, k / 8F, probe);
                float x = Math.max(0, Math.max(o[0] - probe.x, probe.x - o[3])), y = Math.max(0, Math.max(o[1] - probe.y, probe.y - o[4])),
                        z = Math.max(0, Math.max(o[2] - probe.z, probe.z - o[5]));
                most = Math.max(most, radius - Mth.sqrt(x * x + y * y + z * z));
            }
            sum += most;
        }
        return sum;
    }

    private float cost(Pose pose) {
        float foul = fouls(pose), stretch = stretch(pose), beyond = stretch - REACH + 0.06F;
        return foul * 60 + (beyond > 0 ? 20 + beyond * 200 : 0) + Math.max(0, 3.4F - stretch) * 0.6F;
    }

    private Pose stand(Pose pose, Trip trip, float along, float height) {
        pose.base.set(side(trip.lane) * MAST, shop.floor + height, end(trip.lane) * along);
        return pose;
    }

    private Vector3f up(Trip trip, Vector3f p) {
        return new Vector3f(p).add(0, trip.stage.high() ? shop.raised : 0, 0);
    }

    /** Grip, place in the pit and stands of the mast that keep the arm in reach and out of everything. */
    private void hold(Trip trip, float before) {
        float side = side(trip.lane), end = end(trip.lane);
        boolean flat = trip.stand == Stand.TIPPED, across = trip.stand == Stand.ACROSS, high = trip.stage.high();
        Vector3f a = new Vector3f(Float.MAX_VALUE), b = new Vector3f(-Float.MAX_VALUE);
        List<Vector3f> skin = new ArrayList<>();
        for (int i : trip.plates) {
            for (Vector3f p : touch.points[i]) {
                Vector3f at = up(trip, p);
                a.min(at);
                b.max(at);
                skin.add(at);
            }
        }
        if (flat) {
            trip.stood.rotationZ(side * Mth.HALF_PI);
        } else if (across) {
            trip.stood.rotationY(Mth.HALF_PI);
        }
        Vector3f upright = flat ? new Vector3f(side, 0.3F, 0) : new Vector3f(0, 1, 0), middle = new Vector3f(a).add(b).mul(0.5F);
        trip.normal.set(flat ? new Vector3f(side * DIAGONAL, DIAGONAL, 0) : upright);
        int along = across ? 0 : 2;
        List<Vector3f> grips = Stream.of(0F, -0.15F, 0.15F, -0.3F, 0.3F, -0.45F, 0.45F).map(share -> {
            float want = middle.get(along) + share * (b.get(along) - a.get(along));
            return skin.stream().min(Comparator.comparingDouble(p -> Math.abs(p.get(along) - want) * 0.7F - p.dot(upright) * 2.5F
                    + (flat ? 0 : Math.abs(p.get(2 - along) - middle.get(2 - along)) * 0.3F))).orElseThrow();
        }).distinct().toList();
        float best = Float.MAX_VALUE;
        Pose pick = new Pose(), seat = new Pose(), mid = new Pose();
        Trip tried = new Trip(trip.stage, trip.lane, trip.plates);
        tried.stood.set(trip.stood);
        tried.below = trip.below;
        tried.normal.set(trip.normal);
        for (Vector3f grip : grips) {
            tried.clamp.set(grip);
            tried.lid = lid(tried);
            Vector3f c = new Vector3f(Float.MAX_VALUE), d = new Vector3f(-Float.MAX_VALUE), off = new Vector3f();
            for (Vector3f p : skin) {
                p.sub(grip, off).rotate(trip.stood);
                c.min(off);
                d.max(off);
            }
            tried.under = -c.y;
            tried.over = d.y;
            d.sub(c, tried.size);
            float half = tried.size.z / 2, x = Math.max(PIT + tried.size.x / 2, high && tried.size.x < SLIM ? PIT : 1.95F);
            float y = shop.floor + Math.max(high ? PRESENT : PRESENT_LOW, tried.under + 0.03F);
            tool(tried, 1, seat);
            float[][] seats = stands(seat, tried);
            for (float step : new float[]{0, -0.8F, 0.8F, -1.6F, 1.6F, -2.6F, 2.6F, -4, 4}) {
                float z = Math.max(half, Math.min(Math.abs(middle.z) + step, PIT_END - half));
                float shut = high && tried.size.x >= SLIM ? Math.max(0, half + 0.3F - Math.abs(z - shop.spread)) : 0;
                tried.from.set(side * x - (c.x + d.x) / 2, y, end * z - (c.z + d.z) / 2);
                tool(tried, 0, pick);
                for (float[] p : stands(pick, tried)) {
                    for (float[] s : seats) {
                        float cost = p[1] + s[1] + shut * 30 + Math.abs(p[0] - before) * 0.12F + Math.abs(p[0] - s[0]) * 0.15F
                                + Math.abs(step) * 0.1F + Math.abs(grip.get(along) - middle.get(along)) * 0.1F;
                        for (int k = 1; k < 10 && cost < best; k++) {
                            tool(tried, k / 10F, mid);
                            cost += cost(stand(mid, tried, Mth.lerp(ease(k / 10F), p[0], s[0]), Mth.lerp(ease(k / 10F), p[2], s[2]))) * 0.4F;
                        }
                        if (cost < best) {
                            best = cost;
                            trip.clamp.set(grip);
                            trip.lid = tried.lid;
                            trip.from.set(tried.from);
                            trip.size.set(tried.size);
                            trip.under = tried.under;
                            trip.over = tried.over;
                            stand(trip.pick.set(pick), trip, p[0], p[2]);
                            stand(trip.seat.set(seat), trip, s[0], s[2]);
                        }
                    }
                }
            }
        }
    }

    /** Highest a clamp may pass over its place and still be in reach of the mast. */
    private float lid(Trip trip) {
        float across = trip.clamp.x + TOOL * trip.normal.x - side(trip.lane) * MAST;
        float high = shop.floor + HIGH + SHOULDER - TOOL * trip.normal.y + Mth.sqrt(Math.max(0, REACH * REACH - across * across));
        return Math.max(trip.clamp.y, high - 0.05F);
    }

    /** Best few of the mast's stands for a tool: {along, cost, height}. */
    private float[][] stands(Pose pose, Trip trip) {
        List<float[]> out = new ArrayList<>();
        for (float along = NEAR; along <= FAR; along += 0.45F) {
            for (float height : trip.stage.high() ? new float[]{HIGH, 2.3F, LOW} : new float[]{LOW}) {
                out.add(new float[]{along, cost(stand(pose, trip, along, height)) + (HIGH - height) * 0.1F, height});
            }
        }
        out.sort(Comparator.comparingDouble(s -> s[1]));
        return out.subList(0, 8).toArray(float[][]::new);
    }

    private void strap(Trip trip) {
        List<List<Integer>> loose = new ArrayList<>(pieces(Arrays.stream(trip.plates).boxed().toList()));
        loose.sort(Comparator.comparingDouble(piece -> -area(piece)));
        List<Vector3f> held = new ArrayList<>(points(loose.removeFirst()));
        while (!loose.isEmpty()) {
            List<Integer> next = null;
            Vector3f from = null, to = null;
            float least = Float.MAX_VALUE;
            for (List<Integer> piece : loose) {
                for (Vector3f p : points(piece)) {
                    for (Vector3f q : held) {
                        if (p.distanceSquared(q) < least) {
                            least = p.distanceSquared(q);
                            next = piece;
                            from = q;
                            to = p;
                        }
                    }
                }
            }
            loose.remove(next);
            held.addAll(points(next));
            if (least > LOOSE * LOOSE) {
                Vector3f last = trip.seam.getLast();
                boolean nearer = up(trip, from).distanceSquared(last) < up(trip, to).distanceSquared(last);
                trip.straps.add(nearer ? new Vector3f[]{from, to} : new Vector3f[]{to, from});
            }
        }
    }

    private List<Vector3f> points(List<Integer> plates) {
        return plates.stream().flatMap(i -> Arrays.stream(touch.points[i])).toList();
    }

    /** Let go: inside once the car is closed, else with the last bolt or weld. */
    float loosed(Trip trip) {
        return inside(trip) ? trips.getLast().placed : trip.end;
    }

    private static boolean inside(Trip trip) {
        return trip.stage == Stage.INSIDE || trip.stage == Stage.FLOOR;
    }

    /**
     * Unit bar along z; let go, wound in by the arm, inside the car along itself.
     *
     * @param place of the trip
     * @param tool  of its arm
     * @return false = wound in
     */
    boolean strap(Trip trip, Vector3f[] ends, float t, Matrix4f place, Vector3f tool, Matrix4f out) {
        float wound = Math.max(0, (t - loosed(trip)) * haste / WIND);
        if (wound >= 1) {
            return false;
        }
        Vector3f near = place.transformPosition(new Vector3f(ends[0])), far = place.transformPosition(new Vector3f(ends[1]));
        if (inside(trip)) {
            far.lerp(near, ease(wound));
        } else {
            far.lerp(tool, ease(wound / 0.8F));
            near.lerp(tool, ease((wound - 0.35F) / 0.65F));
        }
        Vector3f way = far.sub(near);
        float length = way.length(), thick = Math.min(STRAP, length);
        if (length < 1e-3F) {
            return false;
        }
        out.translation(near).rotate(new Quaternionf().rotationTo(new Vector3f(0, 0, 1), way)).scale(thick, thick, length);
        return true;
    }

    private static List<Vector3f> near(List<Vector3f> points, Vector3f at, float far) {
        return points.stream().filter(p -> p.distance(at) < far).toList();
    }

    private void seam(Trip trip) {
        trip.weld.set(trip.seat);
        boolean[] on = new boolean[of.length];
        for (int i = 0; i < on.length; i++) {
            on[i] = of[i] != trip && of[i].round <= trip.round && stages[i].high() == trip.stage.high();
        }
        float side = side(trip.lane);
        trip.facing.set(switch (trip.stage) {
            case WHEELS, SIDES -> new Vector3f(side, 0.35F, 0);
            case FRAME, ROOF -> new Vector3f(side * 0.7F, 0.8F, 0);
            default -> new Vector3f(side * 0.25F, 1, 0);
        }).normalize();
        List<Vector3f> met = new ArrayList<>(), any = new ArrayList<>();
        for (int i : trip.plates) {
            for (Vector3f p : touch.points[i]) {
                any.add(up(trip, p));
                if (touch.touches(p, on)) {
                    met.add(any.getLast());
                }
            }
        }
        float far = Math.min(SEAM, (trip.end - trip.placed) * ALONG);
        if (trip.stage == Stage.WHEELS) {
            float end = (float) any.stream().mapToDouble(p -> p.x * side).max().orElseThrow() - 0.1F;
            met = any.stream().filter(p -> p.x * side > end).toList();
        }
        List<Vector3f> along = near(met, trip.clamp, far), beads = new ArrayList<>();
        if (along.isEmpty()) {
            along = near(any, trip.clamp, Math.max(far, 0.3F));
        }
        float from = (float) along.stream().mapToDouble(p -> p.z).min().orElseThrow(), to = (float) along.stream().mapToDouble(p -> p.z).max().orElseThrow();

        for (int k = 0; k < BEADS; k++) {
            float a = Mth.lerp((float) k / BEADS, from, to), b = Mth.lerp((k + 1F) / BEADS, from, to);
            along.stream().filter(p -> p.z >= a && p.z <= b).max(Comparator.comparingDouble(p -> p.dot(trip.facing))).ifPresent(beads::add);
        }
        Vector3f outer = new Vector3f(trip.facing);
        float best = Float.MAX_VALUE, stand = 0, height = trip.seat.base.y - shop.floor;
        for (float aslant : new float[]{0, 0.7F, -0.7F, 1.4F, -1.4F}) {
            trip.weld.normal.set(outer).add(0, 0, aslant).normalize();
            for (int step = -5; step <= 5; step++) {
                float z = Math.clamp(Math.abs(trip.seat.base.z) + step * 0.32F, NEAR, FAR), sum = (Math.abs(step) + Math.abs(aslant)) * 0.05F;
                for (Vector3f bead : beads) {
                    trip.weld.at.set(bead);
                    sum += Math.min(8, cost(stand(trip.weld, trip, z, height)));
                }
                if (sum < best) {
                    best = sum;
                    stand = z;
                    trip.facing.set(trip.weld.normal);
                }
            }
        }
        trip.weld.normal.set(trip.facing);
        for (Vector3f bead : beads) {
            trip.weld.at.set(bead);
            if (cost(stand(trip.weld, trip, stand, height)) < 3) {
                trip.seam.add(bead);
            }
        }
        if (trip.seam.isEmpty()) {
            trip.seam.add(new Vector3f(trip.clamp));
            trip.facing.set(trip.normal);
            stand = Math.abs(trip.seat.base.z);
        } else if (trip.seam.getFirst().distanceSquared(trip.clamp) > trip.seam.getLast().distanceSquared(trip.clamp)) {
            Collections.reverse(trip.seam);
        }
        stand(trip.weld, trip, stand, height);
    }

    // Motion

    static float ease(float t) {
        t = Math.clamp(t, 0, 1);
        return t * t * (3 - 2 * t);
    }

    /** Clamp at share {@code e} of its way: up, across, down. */
    private static Vector3f clamp(Trip trip, float e, Vector3f out) {
        if (trip.below) {
            out.set(trip.from).lerp(trip.clamp, ease(e / 0.62F));
            out.y = Mth.lerp(ease((e - 0.3F) / 0.7F), trip.from.y, trip.clamp.y);
            return out;
        }
        float top = Math.max(Math.min(trip.clamp.y + OVER, trip.lid), trip.from.y + 0.2F), up = Mth.lerp(ease(e / 0.55F), trip.from.y, top);
        out.set(trip.from).lerp(trip.clamp, turned(trip, e));
        out.y = Mth.lerp(ease((e - 0.72F) / 0.28F), up, trip.clamp.y);
        return out;
    }

    private static float turned(Trip trip, float e) {
        return trip.below ? ease(e / 0.62F) : ease((e - 0.27F) / 0.53F);
    }

    private static Quaternionf turn(Trip trip, float e) {
        return new Quaternionf(trip.stood).slerp(new Quaternionf(), turned(trip, e));
    }

    private static void tool(Trip trip, float e, Pose out) {
        turn(trip, e).transform(trip.normal, out.normal);
        clamp(trip, e, out.at).fma(-BITE, out.normal);
        out.tool = 0;
        out.work = Work.CARRY;
    }

    private float rise(Trip trip, float t) {
        return ease((t - trip.picked) * haste / RISE + (WAIT + RISE) / RISE);
    }

    /** Way up to the lift's top. */
    private float sunk(Trip trip) {
        return trip.from.y - shop.floor + trip.over + 0.1F;
    }

    /** @return false = still under the floor */
    boolean place(Trip trip, float t, Matrix4f out) {
        if (t >= trip.placed) {
            out.identity();
            return true;
        }
        float up = rise(trip, t), e = Math.clamp((t - trip.picked) / (trip.placed - trip.picked), 0, 1);
        if (up <= 0) {
            return false;
        }
        Vector3f at = clamp(trip, e, new Vector3f());
        out.translation(at.x, at.y - (1 - up) * sunk(trip), at.z).rotate(turn(trip, e)).translate(-trip.clamp.x, -trip.clamp.y, -trip.clamp.z);
        return true;
    }

    /** What the lane's lift bears or has just given away; {@code top}: of the lift. null = down. */
    @Nullable
    Trip lift(int lane, float t, Vector3f top) {
        for (Trip trip : lanes.get(lane)) {
            float up = t < trip.picked ? rise(trip, t) : 1 - ease((t - trip.picked - 3) * haste / SINK);
            if (up > 0) {
                top.set(trip.from.x, trip.from.y - trip.under - (1 - up) * sunk(trip), trip.from.z);
                return trip;
            }
        }
        return null;
    }

    /** Stretched along the rail, low: hoists carry cars over it. */
    static Pose park(int lane, float floor, Pose out) {
        out.base.set(side(lane) * MAST, floor + LOW, end(lane) * PARKED);
        out.at.set(out.base).add(0, SHOULDER - TOOL + 0.1F, end(lane) * 5.55F);
        out.normal.set(0, 1, 0);
        out.work = Work.MOVE;
        out.tool = 0;
        return out;
    }

    /** From {@code ticks} on it leaves for its parking place. */
    Pose arm(int lane, float t, Pose out) {
        List<Trip> own = lanes.get(lane);
        int k = -1;
        while (k + 1 < own.size() && own.get(k + 1).start <= t) {
            k++;
        }
        if (k < 0) {
            return park(lane, shop.floor, out);
        }
        Trip trip = own.get(k);
        if (t < trip.picked) {
            return travel(before(trip), trip.pick, (t - trip.start) / (trip.picked - trip.start), t - trip.start, trip.way, out);
        }
        if (t < trip.placed) {
            float e = (t - trip.picked) / (trip.placed - trip.picked);
            tool(trip, e, out);
            out.base.set(trip.pick.base).lerp(trip.seat.base, ease(e));
            return out;
        }
        return t <= ticks ? after(trip, t, out) : travel(after(trip, ticks, new Pose()), park(lane, shop.floor, new Pose()), (t - ticks) / PARK, t - ticks, home.get(lane), out);
    }

    /** Off along one tool's side, in along the other's. */
    private Pose travel(Pose from, Pose to, float t, float since, Way way, Pose out) {
        float e = ease(t), w = 1 - e, away = Math.min(1, from.at.distance(to.at) * 0.3F);
        Vector3f p = new Vector3f(from.at).fma(away, from.normal), q = new Vector3f(to.at).fma(away, to.normal);
        out.at.set(from.at).mul(w * w * w).fma(3 * w * w * e, p).fma(3 * w * e * e, q).fma(e * e * e, to.at);
        out.at.x += Math.signum(from.base.x) * way.aside * 4 * e * w;
        float along = ease(way.lead > 0 ? t / (1 - way.lead) : (t + way.lead) / (1 + way.lead));
        out.at.z = Mth.lerp(along, from.at.z, to.at.z);
        out.normal.set(from.normal).lerp(to.normal, e).normalize();
        out.base.set(from.base).lerp(to.base, e);
        float end = Math.signum(from.base.z);
        out.base.z = end * Math.clamp(end * out.base.z + way.slide * 4 * e * w, NEAR, FAR);
        float down = out.base.y - Math.max(shop.floor + LOW, out.base.y - way.dip * 4 * e * w);
        out.base.y -= down;
        out.at.y -= down;
        out.tool = from.tool * (1 - ease(since / UNHAND));
        out.work = Work.MOVE;
        return out;
    }

    /** Its part in place: welds it, then waits. */
    private Pose after(Trip trip, float t, Pose out) {
        float since = t - trip.placed, all = Math.min(trip.end, ticks) - trip.placed;
        if (since < all) {
            return weld(trip, since, all, out);
        }
        weld(trip, all, all, out);
        out.at.fma(ease((since - all) / HOVER), trip.back);
        out.work = Work.MOVE;
        return out;
    }

    private static Pose weld(Trip trip, float since, float all, Pose out) {
        out.set(trip.weld);
        out.normal.set(trip.facing);
        out.work = VehicleAssembly.stitch(trip.seam, trip.seat.at, since, all, out.at, out.normal, trip.join);
        float reaching = all / Math.max(1, Math.round(all / VehicleAssembly.STITCH)) * VehicleAssembly.REACHING / VehicleAssembly.STITCH;
        float come = ease(since / reaching);
        out.normal.set(trip.seat.normal).lerp(trip.facing, come).normalize();
        out.base.set(trip.seat.base).lerp(trip.weld.base, come);
        out.tool = trip.join == Work.BOLT ? -come : come;
        return out;
    }
}
