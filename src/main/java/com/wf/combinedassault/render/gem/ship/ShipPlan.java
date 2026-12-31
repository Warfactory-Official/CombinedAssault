package com.wf.combinedassault.render.gem.ship;

import com.wf.combinedassault.naval.ShipBerth;
import it.unimi.dsi.fastutil.floats.FloatArrayList;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import net.minecraft.util.Mth;
import org.joml.Vector3f;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * How a ship goes together in a floating dock: keel girders on blocks, frames, the hull in blocks, all else on top of
 * what carries it; one crane a stretch of the ship. Any thread. Coordinates: the ship's own, bow +z.
 */
public final class ShipPlan {

    /** xyz, normal, uv. */
    public static final int STRIDE = 8;
    public static final int TRIANGLE = 3 * STRIDE;
    /** {@link Piece#sources} of keel and frames. */
    public static final int STEEL = -1;

    /** Progress: last part is on, paint is dry. */
    public static final float BUILT = 0.80f;
    public static final float PAINTED = 0.92f;

    /** One node's triangles of one mesh, posed. */
    public record Part(int node, int source, float[] triangles) {
    }

    public enum Kind {
        /** Until the hull hides them. */
        KEEL, FRAMES,
        /** Lifted in by a crane. */
        BLOCK,
        /** Small, grows out of what it sits on. */
        FITTING
    }

    public static final class Piece {
        public final Kind kind;
        /** {@link #STRIDE} floats a corner. */
        public final FloatArrayList triangles = new FloatArrayList();
        /** Per triangle. */
        public final IntArrayList sources = new IntArrayList();
        /** Per triangle, node; -1 = steelwork. */
        public final IntArrayList nodes = new IntArrayList();
        public final Vector3f lo = new Vector3f(Float.MAX_VALUE);
        public final Vector3f hi = new Vector3f(-Float.MAX_VALUE);
        /** Crane that brings it / whose stretch it is in. */
        public int crane;
        /** Progress: work on it begins, it is in its place, crane lets go. */
        public float start, placed, end;
        /** Progress at which it is hidden for good; > 1 = stays. */
        public float gone = 2;
        /** Lifted by this point. */
        public final Vector3f grip = new Vector3f();
        /** Side it comes from: 1 = +x. */
        public int side;
        /** Blocks over its place at which it crosses the ship. */
        public float over;
        /** Welded here, on built skin. */
        public List<Vector3f> seam = List.of();
        /** Fitting: height it grows from. */
        public float root;
        /** Lies on the dock's blocks. */
        public boolean grounded;
        /** Distance to what it was put on, blocks; 0 = touches it. */
        public float gap;
        /** Stands on legs of its own. */
        public boolean posted;
        int[] comps;
        int id;

        Piece(Kind kind) {
            this.kind = kind;
        }

        void corner(float x, float y, float z, float nx, float ny, float nz, float u, float v) {
            triangles.add(x);
            triangles.add(y);
            triangles.add(z);
            triangles.add(nx);
            triangles.add(ny);
            triangles.add(nz);
            triangles.add(u);
            triangles.add(v);
            lo.min(new Vector3f(x, y, z));
            hi.max(new Vector3f(x, y, z));
        }
    }

    /**
     * Ship axes, blocks.
     *
     * @param deck   top of the pontoon
     * @param inner  half the width between the walls
     * @param wall   a wall's thickness; {@code top}: its height
     * @param bridge underside of the cranes' bridges
     * @param from   ends of the pontoon; the ship's own + {@link #park} for the idle cranes
     */
    public record Dock(float deck, float inner, float wall, float top, float bridge, float from, float to, float park) {
    }

    /** Pontoon to keel. */
    public record Block(float x, float z, float top) {
    }

    public final List<Piece> pieces = new ArrayList<>();
    public final List<Block> blocks = new ArrayList<>();
    public final Dock dock;
    /** Progress at which the dock is up. */
    public final float risen;
    public final int cranes;
    public final Vector3f lo = new Vector3f(Float.MAX_VALUE);
    public final Vector3f hi = new Vector3f(-Float.MAX_VALUE);
    /** Half breadth of the ship below the dock's wall top, per z step of the length. */
    public final float[] breadth = new float[128];

    /** Share of a lift: hook on its way back, up out of the store, across, down; the rest = weld. */
    public final float fetch, raised, across, lowered;
    /** Hook lets go. */
    public final float freed;
    /** Whole build. */
    public final int ticks;

    /** The same where a lift has no time to spare. */
    private static final float FETCH = 0.24f, RAISED = 0.42f, ACROSS = 0.64f, LOWERED = 0.82f, FREED = 0.88f;

    private static final Pattern INSIDE = Pattern.compile("interior|room|helm|screen|grip_|lever|pedal|yoke|seat|glazing");
    private static final Pattern BRIGHT = Pattern.compile("propeller|prop_|_prop|screw");
    private static final Pattern PAINTWORK = Pattern.compile("marking|marker_paint|decal");
    private static final Pattern HULL = Pattern.compile("(?<!inner_)hull|^body$");

    /** Ticks a lift should get, up to this length and per block over it; lifts of one stretch of hull. */
    private static final float LIFT = 180;
    private static final float SHORT = 40;
    private static final float LIFT_A_BLOCK = 1.2f;
    private static final int LEAST_LIFTS = 8;
    private static final float RISE = 200;
    private static final int LIFTS_A_BAY = 12;

    private final String[] path;
    private final int[] group;
    private final float reach;
    private final float weld;
    private final int bays;
    private final float bay;
    private final int tiers;
    private float hullLow = Float.MAX_VALUE;
    private float hullHigh = -Float.MAX_VALUE;
    private final Set<Integer> hullGroups = new HashSet<>();

    /**
     * @param names   node names, {@code parents} alongside
     * @param ticks   the whole build takes
     */
    public ShipPlan(String[] names, int[] parents, List<Part> parts, int ticks) {
        this.ticks = ticks;
        path = new String[names.length];
        for (int i = 0; i < names.length; i++) {
            StringBuilder all = new StringBuilder();
            for (int at = i, depth = 0; at >= 0 && depth < 64; at = parents[at], depth++) {
                all.append(names[at] == null ? "" : names[at].toLowerCase(Locale.ROOT)).append('/');
            }
            path[i] = all.toString();
        }
        group = groups(parents, parts);
        Map<Integer, Vector3f[]> boxes = new HashMap<>();
        for (Part part : parts) {
            Vector3f[] box = boxes.computeIfAbsent(group[part.node], k ->
                    new Vector3f[]{new Vector3f(Float.MAX_VALUE), new Vector3f(-Float.MAX_VALUE)});
            for (int at = 0; at < part.triangles.length; at += STRIDE) {
                Vector3f p = new Vector3f(part.triangles[at], part.triangles[at + 1], part.triangles[at + 2]);
                box[0].min(p);
                box[1].max(p);
            }
        }
        boxes.values().forEach(box -> {
            lo.min(box[0]);
            hi.max(box[1]);
        });
        float length = hi.z - lo.z;
        boxes.forEach((id, box) -> {
            if (HULL.matcher(own(id)).find() && Math.max(box[1].z - box[0].z, box[1].x - box[0].x) > 0.15f * length) {
                hullGroups.add(id);
                hullLow = Math.min(hullLow, box[0].y);
                hullHigh = Math.max(hullHigh, box[1].y);
            }
        });
        if (hullGroups.isEmpty()) {
            Map.Entry<Integer, Vector3f[]> largest = boxes.entrySet().stream().max(Comparator.comparingDouble(e ->
                    e.getValue()[0].distanceSquared(e.getValue()[1]))).orElseThrow();
            hullGroups.add(largest.getKey());
            hullLow = largest.getValue()[0].y;
            hullHigh = largest.getValue()[1].y;
        }
        reach = Math.clamp(length / 700, 0.12f, 0.35f);
        weld = Math.max(1e-3f, length * 2e-5f);
        cranes = ShipBerth.cranes(length);
        risen = Math.clamp(RISE / ticks, 0.03f, 0.12f);
        float lift = LIFT + LIFT_A_BLOCK * Math.max(0, length - SHORT), lifts = ticks * (BUILT - risen) / lift;
        bays = cranes * Math.clamp(Math.round(lifts / LIFTS_A_BAY), 1, 3);
        bay = length / bays;
        tiers = Math.clamp(Math.round((hullHigh - hullLow) / (0.9f + length / 45)), 1, 3);

        List<Comp> comps = cut(parts, boxes);
        steel(parts);
        assemble(comps, Math.round(cranes * Math.max(lifts, LEAST_LIFTS)));
        // A crane with little to lift has time to spare: spent on welding.
        float queue = (float) pieces.stream().filter(p -> p.kind != Kind.FITTING).count() / cranes;
        float real = Math.min(1, lift * queue / (ticks * (BUILT - risen)));
        fetch = FETCH * real;
        raised = RAISED * real;
        across = ACROSS * real;
        lowered = LOWERED * real;
        freed = 1 - (1 - FREED) * real;
        float beam = 0;
        for (Piece piece : pieces) {
            beam = Math.max(beam, Math.max(piece.hi.x, -piece.lo.x));
        }
        float wall = Math.clamp(beam * 0.3f, 1.2f, 6), park = ShipBerth.apron(length);
        float inner = beam + Math.clamp(beam * 0.18f, 1.2f, 5);
        float deck = lo.y - Math.clamp(length / 90, 0.45f, 2.5f);
        float top = Math.max(deck + 1.2f, Mth.lerp(0.55f, hullLow, Math.min(hullHigh, hullLow + beam)));
        blocks();
        breadths(top);
        float bridge = schedule(top, inner + wall * 0.5f);
        dock = new Dock(deck, inner, wall, top, bridge, lo.z - park, hi.z + park, park);
    }

    private String own(int node) {
        return path[node].substring(0, path[node].indexOf('/'));
    }

    /** Fitted in its own colours. */
    public boolean finished(int node) {
        return node >= 0 && (INSIDE.matcher(path[node]).find() || BRIGHT.matcher(own(node)).find());
    }

    /** Only there once painted. */
    public boolean paintwork(int node) {
        return node >= 0 && PAINTWORK.matcher(own(node)).find();
    }

    /** Per node: the highest one over it that is not just a frame round the ship. */
    private static int[] groups(int[] parents, List<Part> parts) {
        int n = parents.length;
        long[] all = new long[n];
        boolean[] drawn = new boolean[n];
        long total = 0;
        for (Part part : parts) {
            total += part.triangles.length;
            drawn[part.node] = true;
            for (int at = part.node; at >= 0; at = parents[at]) {
                all[at] += part.triangles.length;
            }
        }
        int[] out = new int[n];
        for (int i = 0; i < n; i++) {
            out[i] = i;
            for (int at = i; at >= 0; at = parents[at]) {
                if (drawn[at] || all[at] * 2 <= total) {
                    out[i] = at;
                }
            }
        }
        return out;
    }

    // Cut

    /** One connected bit of skin. */
    private static final class Comp {
        final int group;
        final FloatArrayList v;
        final int[] triangles;
        final IntArrayList sources;
        final IntArrayList nodes;
        float[] points;
        final Vector3f lo = new Vector3f(Float.MAX_VALUE);
        final Vector3f hi = new Vector3f(-Float.MAX_VALUE);
        float area;
        Piece piece;
        float root;

        Comp(int group, Cell cell, int[] triangles) {
            this.group = group;
            this.v = cell.v;
            this.sources = cell.sources;
            this.nodes = cell.nodes;
            this.triangles = triangles;
            Vector3f a = new Vector3f(), b = new Vector3f(), c = new Vector3f();
            for (int t : triangles) {
                int at = t * TRIANGLE;
                a.set(v.getFloat(at), v.getFloat(at + 1), v.getFloat(at + 2));
                b.set(v.getFloat(at + STRIDE), v.getFloat(at + STRIDE + 1), v.getFloat(at + STRIDE + 2));
                c.set(v.getFloat(at + 2 * STRIDE), v.getFloat(at + 2 * STRIDE + 1), v.getFloat(at + 2 * STRIDE + 2));
                lo.min(a).min(b).min(c);
                hi.max(a).max(b).max(c);
                area += b.sub(a).cross(c.sub(a)).length() * 0.5f;
            }
        }

        float extent() {
            return Math.max(hi.x - lo.x, Math.max(hi.y - lo.y, hi.z - lo.z));
        }
    }

    private static final class Cell {
        final FloatArrayList v = new FloatArrayList();
        final IntArrayList sources = new IntArrayList();
        final IntArrayList nodes = new IntArrayList();
    }

    private record Place(int group, int bay, int tier) {
    }

    private List<Comp> cut(List<Part> parts, Map<Integer, Vector3f[]> boxes) {
        Map<Place, Cell> cells = new HashMap<>();
        float step = 2.2f * (hullHigh - hullLow) / tiers;
        for (Part part : parts) {
            int id = group[part.node];
            Vector3f[] box = boxes.get(id);
            boolean hull = hullGroups.contains(id);
            boolean along = hull || Math.max(box[1].z - box[0].z, box[1].x - box[0].x) > bay * 1.4f;
            float base = hull ? hullLow : box[0].y;
            float rise = hull ? (hullHigh - hullLow) / tiers : step;
            boolean up = hull ? tiers > 1 : box[1].y - box[0].y > 1.5f * step;
            for (int t = 0; t < part.triangles.length; t += TRIANGLE) {
                float[] tri = Arrays.copyOfRange(part.triangles, t, t + TRIANGLE);
                if (!along && !up) {
                    add(cells, new Place(id, 0, 0), part, tri);
                    continue;
                }
                float[] z = range(tri, 2), y = range(tri, 1);
                int b0 = along ? bayOf(z[0]) : 0, b1 = along ? bayOf(z[1]) : 0;
                for (int b = b0; b <= b1; b++) {
                    float[] strip = tri;
                    if (b > b0) {
                        strip = half(strip, 2, lo.z + b * bay, 1);
                    }
                    if (b < b1) {
                        strip = half(strip, 2, lo.z + (b + 1) * bay, -1);
                    }
                    int t0 = up ? tierOf(y[0], base, rise, hull) : 0, t1 = up ? tierOf(y[1], base, rise, hull) : 0;
                    for (int k = t0; k <= t1; k++) {
                        float[] piece = strip;
                        if (k > t0) {
                            piece = half(piece, 1, base + k * rise, 1);
                        }
                        if (k < t1) {
                            piece = half(piece, 1, base + (k + 1) * rise, -1);
                        }
                        if (piece.length >= TRIANGLE) {
                            add(cells, new Place(id, along ? b + 1 : 0, k), part, piece);
                        }
                    }
                }
            }
        }
        List<Comp> out = new ArrayList<>();
        cells.entrySet().stream().sorted(Comparator.comparing((Map.Entry<Place, Cell> e) -> e.getKey().group)
                .thenComparing(e -> e.getKey().bay).thenComparing(e -> e.getKey().tier)).forEach(e -> {
            Cell cell = e.getValue();
            List<int[]> bits = Touching.welded(cell.v, weld);
            List<float[]> points = bits.stream().map(bit -> Touching.sample(cell.v, bit, reach * 0.6f)).toList();
            // A turret and all that moves with it stays one piece across small gaps.
            Touching near = new Touching(points, e.getKey().bay == 0 && e.getKey().tier == 0 ? Math.max(0.3f, reach) : reach * 0.5f);
            int[] root = new int[bits.size()];
            Arrays.setAll(root, i -> i);
            near.pairs((a, b, at) -> Touching.union(root, a, b));
            for (int[] set : Touching.sets(root)) {
                Comp comp = new Comp(e.getKey().group, cell, Arrays.stream(set).flatMap(i -> Arrays.stream(bits.get(i))).toArray());
                FloatArrayList own = new FloatArrayList();
                for (int i : set) {
                    own.addElements(own.size(), points.get(i));
                }
                comp.points = own.toFloatArray();
                if (comp.area > 0) {
                    out.add(comp);
                }
            }
        });
        return out;
    }

    private int bayOf(float z) {
        return Math.clamp((int) ((z - lo.z) / bay), 0, bays - 1);
    }

    private int tierOf(float y, float base, float rise, boolean hull) {
        return Math.clamp((int) ((y - base) / rise), 0, hull ? tiers - 1 : 255);
    }

    private static float[] range(float[] tri, int axis) {
        float a = tri[axis], b = tri[STRIDE + axis], c = tri[2 * STRIDE + axis];
        return new float[]{Math.min(a, Math.min(b, c)), Math.max(a, Math.max(b, c))};
    }

    private static void add(Map<Place, Cell> cells, Place place, Part part, float[] polygon) {
        Cell cell = cells.computeIfAbsent(place, k -> new Cell());
        for (int i = STRIDE; i + STRIDE < polygon.length; i += STRIDE) {
            cell.v.addElements(cell.v.size(), polygon, 0, STRIDE);
            cell.v.addElements(cell.v.size(), polygon, i, 2 * STRIDE);
            cell.sources.add(part.source);
            cell.nodes.add(part.node);
        }
    }

    /** Sutherland-Hodgman against {@code sign * (x[axis] - at) >= 0}. */
    static float[] half(float[] v, int axis, float at, int sign) {
        int n = v.length / STRIDE, size = 0;
        float[] out = new float[(n + 1) * STRIDE];
        for (int i = 0; i < n; i++) {
            int p = i * STRIDE, q = (i + 1) % n * STRIDE;
            float dp = sign * (v[p + axis] - at), dq = sign * (v[q + axis] - at);
            if (dp >= 0) {
                System.arraycopy(v, p, out, size, STRIDE);
                size += STRIDE;
            }
            if (dp >= 0 != dq >= 0) {
                float t = dp / (dp - dq);
                for (int k = 0; k < STRIDE; k++) {
                    out[size + k] = v[p + k] + (v[q + k] - v[p + k]) * t;
                }
                size += STRIDE;
            }
        }
        return Arrays.copyOf(out, size);
    }

    // Keel and frames

    private void steel(List<Part> parts) {
        float length = hi.z - lo.z;
        int each = Math.max(2, Math.round(bay / Math.clamp(length / 45, 0.5f, 5)));
        float depth = Math.clamp(length * 0.004f, 0.07f, 0.8f), pitch = bay / each;
        float top = tiers == 1 ? hullHigh : hullLow + (hullHigh - hullLow) * (tiers - 0.6f) / tiers;
        int planes = bays * each;
        List<float[]>[] cuts = sections(parts, planes, pitch, top);
        int bins = 24;
        // Outline per frame: half breadth by height, bottom by x.
        float[][] wide = new float[planes][bins], under = new float[planes][bins];
        float half = Math.max(hi.x, -lo.x);
        for (int f = 0; f < planes; f++) {
            Arrays.fill(under[f], Float.MAX_VALUE);
            for (float[] s : cuts[f]) {
                for (int k = 0; k <= 8; k++) {
                    float x = Math.abs(Mth.lerp(k / 8f, s[0], s[2])), y = Mth.lerp(k / 8f, s[1], s[3]);
                    int h = Math.clamp((int) ((y - hullLow) / (top - hullLow) * bins), 0, bins - 1);
                    int w = Math.clamp((int) (x / half * bins), 0, bins - 1);
                    wide[f][h] = Math.max(wide[f][h], x);
                    under[f][w] = Math.min(under[f][w], y);
                }
            }
        }
        float[] keel = new float[planes];
        for (int f = 0; f < planes; f++) {
            keel[f] = Math.min(under[f][0], under[f][1]);
        }
        for (int b = 0; b < bays; b++) {
            Piece girder = new Piece(Kind.KEEL), ribs = new Piece(Kind.FRAMES);
            for (int f = b * each; f < (b + 1) * each; f++) {
                float z = lo.z + (f + 0.5f) * pitch;
                for (float[] s : cuts[f]) {
                    float mx = (s[0] + s[2]) * 0.5f, my = (s[1] + s[3]) * 0.5f;
                    int h = Math.clamp((int) ((my - hullLow) / (top - hullLow) * bins), 0, bins - 1);
                    int w = Math.clamp((int) (Math.abs(mx) / half * bins), 0, bins - 1);
                    if (Math.abs(mx) >= wide[f][h] * 0.93f - depth || my <= under[f][w] + depth) {
                        rib(ribs, s, z, room(cuts[f], s, depth));
                    }
                }
                int next = Math.min(f + 1, planes - 1);
                float to = f + 1 < planes ? z + pitch : z + pitch * 0.4f;
                float from = f == 0 ? z - pitch * 0.4f : z;
                if (keel[f] < Float.MAX_VALUE && keel[next] < Float.MAX_VALUE) {
                    beam(girder, 0, keel[f], from, 0, keel[next], to, depth * 0.8f, depth * 1.8f);
                }
                for (int h : new int[]{bins / 3, bins * 2 / 3, bins - 2}) {
                    float a = wide[f][h], c = wide[next][h], y = hullLow + (h + 0.5f) / bins * (top - hullLow);
                    if (a > 2 * depth && c > 2 * depth) {
                        for (int side = -1; side <= 1; side += 2) {
                            beam(ribs, side * (a - depth), y, from, side * (c - depth), y, to, depth * 0.35f, depth * 0.7f);
                        }
                    }
                }
            }
            for (Piece piece : List.of(girder, ribs)) {
                if (!piece.triangles.isEmpty()) {
                    piece.grounded = piece.kind == Kind.KEEL;
                    pieces.add(piece);
                }
            }
        }
    }

    /** Per frame: the hull's section, x y x y, how far the skin faces up. */
    @SuppressWarnings("unchecked")
    private List<float[]>[] sections(List<Part> parts, int planes, float pitch, float top) {
        List<float[]>[] out = new List[planes];
        Arrays.setAll(out, i -> new ArrayList<>());
        for (Part part : parts) {
            if (!hullGroups.contains(group[part.node]) || finished(part.node)) {
                continue;
            }
            for (int t = 0; t < part.triangles.length; t += TRIANGLE) {
                float[] v = part.triangles;
                float z0 = Math.min(v[t + 2], Math.min(v[t + STRIDE + 2], v[t + 2 * STRIDE + 2]));
                float z1 = Math.max(v[t + 2], Math.max(v[t + STRIDE + 2], v[t + 2 * STRIDE + 2]));
                int first = Math.max(0, (int) Math.ceil((z0 - lo.z) / pitch - 0.5f));
                int last = Math.min(planes - 1, (int) Math.floor((z1 - lo.z) / pitch - 0.5f));
                for (int f = first; f <= last; f++) {
                    float z = lo.z + (f + 0.5f) * pitch;
                    float[] s = new float[5];
                    s[4] = v[t + 4];
                    int n = 0;
                    for (int k = 0; k < 3 && n < 4; k++) {
                        int p = t + k * STRIDE, q = t + (k + 1) % 3 * STRIDE;
                        float dp = v[p + 2] - z, dq = v[q + 2] - z;
                        if (dp >= 0 != dq >= 0) {
                            float at = dp / (dp - dq);
                            s[n++] = Mth.lerp(at, v[p], v[q]);
                            s[n++] = Mth.lerp(at, v[p + 1], v[q + 1]);
                        }
                    }
                    if (n == 4 && Math.min(s[1], s[3]) < top && Math.hypot(s[2] - s[0], s[3] - s[1]) > 1e-4) {
                        if (Math.max(s[1], s[3]) > top) {
                            int high = s[1] > s[3] ? 0 : 2, low = 2 - high;
                            float at = (top - s[low + 1]) / (s[high + 1] - s[low + 1]);
                            s[high] = Mth.lerp(at, s[low], s[high]);
                            s[high + 1] = top;
                        }
                        out[f].add(s);
                    }
                }
            }
        }
        return out;
    }

    /** Web's depth on a bottom: none of it may show through the deck above. */
    private static float room(List<float[]> cuts, float[] s, float depth) {
        if (s[4] > -0.7f) {
            return depth;
        }
        float x = (s[0] + s[2]) * 0.5f, y = (s[1] + s[3]) * 0.5f, least = depth;
        for (float[] deck : cuts) {
            if (deck[4] > 0.7f && Math.min(deck[0], deck[2]) <= x && Math.max(deck[0], deck[2]) >= x) {
                float over = Mth.lerp((x - deck[0]) / (deck[2] - deck[0]), deck[1], deck[3]) - y;
                least = over > 0 && over < least ? over * 0.8f : least;
            }
        }
        return least;
    }

    /** Web and flange inside of the skin. */
    private void rib(Piece out, float[] s, float z, float depth) {
        Vector3f along = new Vector3f(s[2] - s[0], s[3] - s[1], 0).normalize();
        Vector3f in = new Vector3f(-along.y, along.x, 0);
        float mx = (s[0] + s[2]) * 0.5f, my = (s[1] + s[3]) * 0.5f;
        // A deck over an open bottom carries its frames underneath.
        float up = s[4] > 0.7f ? -1 : (hullLow + hullHigh) * 0.5f - my;
        if (in.x * -mx + in.y * up < 0) {
            in.negate();
        }
        Vector3f a = new Vector3f(s[0], s[1], z), b = new Vector3f(s[2], s[3], z);
        Vector3f c = new Vector3f(b).fma(depth, in), d = new Vector3f(a).fma(depth, in);
        Vector3f w = new Vector3f(0, 0, depth * 0.3f);
        quad(out, a, b, c, d);
        quad(out, new Vector3f(d).sub(w), new Vector3f(c).sub(w), new Vector3f(c).add(w), new Vector3f(d).add(w));
    }

    /** Box girder standing on its line. */
    private void beam(Piece out, float x0, float y0, float z0, float x1, float y1, float z1, float half, float height) {
        Vector3f[] p = new Vector3f[8];
        for (int k = 0; k < 8; k++) {
            boolean far = (k & 1) != 0;
            p[k] = new Vector3f((far ? x1 : x0) + ((k & 2) != 0 ? half : -half), (far ? y1 : y0) + ((k & 4) != 0 ? height : 0), far ? z1 : z0);
        }
        quad(out, p[0], p[1], p[5], p[4]);
        quad(out, p[2], p[3], p[7], p[6]);
        quad(out, p[4], p[5], p[7], p[6]);
        quad(out, p[0], p[1], p[3], p[2]);
        quad(out, p[0], p[2], p[6], p[4]);
        quad(out, p[1], p[3], p[7], p[5]);
    }

    /** Both faces; one texture tile a block. */
    private static void quad(Piece out, Vector3f a, Vector3f b, Vector3f c, Vector3f d) {
        Vector3f n = new Vector3f(b).sub(a).cross(new Vector3f(d).sub(a));
        if (n.lengthSquared() < 1e-14f) {
            return;
        }
        n.normalize();
        float u = Math.min(1, a.distance(b)), v = Math.min(1, a.distance(d));
        Vector3f[] p = {a, b, c, d};
        float[][] uv = {{0, 0}, {u, 0}, {u, v}, {0, v}};
        for (int face = 0; face < 2; face++) {
            for (int k : face == 0 ? new int[]{0, 1, 2, 0, 2, 3} : new int[]{0, 2, 1, 0, 3, 2}) {
                float s = face == 0 ? 1 : -1;
                out.corner(p[k].x, p[k].y, p[k].z, s * n.x, s * n.y, s * n.z, uv[k][0], uv[k][1]);
            }
            for (int k = 0; k < 2; k++) {
                out.sources.add(STEEL);
                out.nodes.add(-1);
            }
        }
    }

    // Pieces

    private Touching touch;
    /** Per comp, then per steel piece. */
    private List<IntArrayList> near;

    private void assemble(List<Comp> comps, int budget) {
        List<float[]> points = new ArrayList<>();
        comps.forEach(comp -> points.add(comp.points));
        int steel = pieces.size();
        for (Piece piece : pieces) {
            piece.comps = new int[]{points.size()};
            piece.id = points.size() - comps.size();
            int[] all = new int[piece.sources.size()];
            Arrays.setAll(all, i -> i);
            points.add(Touching.sample(piece.triangles, all, reach * 0.6f));
        }
        touch = new Touching(points, reach);
        near = new ArrayList<>();
        points.forEach(p -> near.add(new IntArrayList()));
        Map<Long, Vector3f> contact = new HashMap<>();
        touch.pairs((a, b, at) -> {
            near.get(a).add(b);
            near.get(b).add(a);
            contact.put((long) a << 32 | b, new Vector3f(at));
        });

        float length = hi.z - lo.z, large = Math.clamp(length / 45, 0.6f, 5);
        List<Integer> big = java.util.stream.IntStream.range(0, comps.size()).filter(i -> comps.get(i).extent() >= large).boxed()
                .sorted(Comparator.comparingDouble(i -> -weight(comps.get(i)))).limit(Math.max(bays, budget - steel)).toList();
        ArrayDeque<Integer> open = new ArrayDeque<>();
        Set<Integer> roots = new HashSet<>(big);
        for (int i : big) {
            lift(comps, i);
            open.add(i);
        }
        // Everything smaller hangs on what it touches, through others if need be.
        Map<List<Integer>, Piece> groups = new HashMap<>();
        while (true) {
            while (!open.isEmpty()) {
                int at = open.poll();
                for (int k : near.get(at)) {
                    if (k >= comps.size() || comps.get(k).piece != null) {
                        continue;
                    }
                    fit(comps, k, at, contact.get((long) Math.min(at, k) << 32 | Math.max(at, k)).y, 0, groups);
                    open.add(k);
                }
            }
            int left = -1;
            for (int i = 0; i < comps.size(); i++) {
                if (comps.get(i).piece == null && (left < 0 || weight(comps.get(i)) > weight(comps.get(left)))) {
                    left = i;
                }
            }
            if (left < 0) {
                break;
            }
            if (comps.get(left).extent() >= large) {
                lift(comps, left);
                open.add(left);
                continue;
            }
            boolean[] there = new boolean[points.size()];
            for (int i = 0; i < comps.size(); i++) {
                there[i] = comps.get(i).piece != null;
            }
            float[] best = touch.nearest(left, there);
            fit(comps, left, (int) best[0], comps.get(left).lo.y, best[1], groups);
            open.add(left);
        }
    }

    private void lift(List<Comp> comps, int i) {
        Piece piece = new Piece(Kind.BLOCK);
        piece.comps = new int[]{i};
        comps.get(i).piece = piece;
        take(piece, comps.get(i));
        piece.id = pieces.size();
        pieces.add(piece);
    }

    /** Fittings on each piece. */
    private final Map<Piece, List<Piece>> riders = new HashMap<>();

    private static float weight(Comp comp) {
        return comp.extent() * (float) Math.sqrt(comp.area);
    }

    private void fit(List<Comp> comps, int k, int on, float contact, float gap, Map<List<Integer>, Piece> groups) {
        Comp comp = comps.get(k), carrier = comps.get(on);
        float cell = Math.max(1, (hi.z - lo.z) / 24), rise = reach * 2;
        comp.root = Math.clamp(contact, comp.lo.y, comp.hi.y);
        List<Integer> key = List.of(carrier.piece.id, Mth.floor(comp.root / rise), Mth.floor((comp.lo.x + comp.hi.x) * 0.5f / cell),
                Mth.floor((comp.lo.z + comp.hi.z) * 0.5f / cell), gap > 0 ? k : -1);
        Piece piece = groups.computeIfAbsent(key, x -> {
            Piece made = new Piece(Kind.FITTING);
            made.root = comp.root;
            made.gap = gap;
            made.comps = new int[0];
            made.id = pieces.size();
            pieces.add(made);
            riders.computeIfAbsent(carrier.piece, y -> new ArrayList<>()).add(made);
            return made;
        });
        piece.comps = Arrays.copyOf(piece.comps, piece.comps.length + 1);
        piece.comps[piece.comps.length - 1] = k;
        comp.piece = piece;
        take(piece, comp);
    }

    private static void take(Piece piece, Comp comp) {
        for (int t : comp.triangles) {
            piece.triangles.addElements(piece.triangles.size(), comp.v.elements(), t * TRIANGLE, TRIANGLE);
            piece.sources.add(comp.sources.getInt(t));
            piece.nodes.add(comp.nodes.getInt(t));
        }
        piece.lo.min(comp.lo);
        piece.hi.max(comp.hi);
    }

    /** Legs down to the hull under a room the model hangs free inside it. */
    private void posts(Piece piece) {
        float thick = Math.clamp((hi.z - lo.z) * 0.0015f, 0.05f, 0.3f);
        for (int k = 0; k < 4; k++) {
            float x = Mth.lerp((k & 1) == 0 ? 0.15f : 0.85f, piece.lo.x, piece.hi.x);
            float z = Mth.lerp((k & 2) == 0 ? 0.15f : 0.85f, piece.lo.z, piece.hi.z);
            float foot = -Float.MAX_VALUE;
            for (Piece under : pieces) {
                if (under == piece || under.kind != Kind.BLOCK || under.placed == 0 || under.lo.x > x || under.hi.x < x || under.lo.z > z || under.hi.z < z) {
                    continue;
                }
                float[] p = touch.of(under.comps[0]);
                for (int i = 0; i < p.length; i += 3) {
                    if (p[i + 1] < piece.lo.y && Math.abs(p[i] - x) < 2 * reach && Math.abs(p[i + 2] - z) < 2 * reach) {
                        foot = Math.max(foot, p[i + 1]);
                    }
                }
            }
            if (foot > -Float.MAX_VALUE) {
                quads(piece, x, z, foot, piece.lo.y + thick, thick);
                piece.gap = 0;
                piece.posted = true;
            }
        }
    }

    private static void quads(Piece out, float x, float z, float from, float to, float half) {
        Vector3f[] ring = {new Vector3f(-half, 0, -half), new Vector3f(half, 0, -half), new Vector3f(half, 0, half), new Vector3f(-half, 0, half)};
        for (int k = 0; k < 4; k++) {
            Vector3f a = ring[k], b = ring[(k + 1) % 4];
            quad(out, new Vector3f(x + a.x, from, z + a.z), new Vector3f(x + b.x, from, z + b.z), new Vector3f(x + b.x, to, z + b.z),
                    new Vector3f(x + a.x, to, z + a.z));
        }
    }

    // Dock

    private void blocks() {
        float half = Math.max(hi.x, -lo.x);
        int rows = Math.max(3, Math.round((hi.z - lo.z) / Math.clamp((hi.z - lo.z) / 14, 1.4f, 12)));
        float side = 0.42f * half, find = Math.max(0.35f, half * 0.06f);
        for (int r = 0; r < rows; r++) {
            float z = lo.z + (r + 0.5f) / rows * (hi.z - lo.z);
            for (int k = -1; k <= 1; k++) {
                float least = Float.MAX_VALUE;
                for (Piece piece : pieces) {
                    if (piece.kind != Kind.BLOCK || piece.lo.z > z + find || piece.hi.z < z - find) {
                        continue;
                    }
                    float[] p = touch.of(piece.comps[0]);
                    for (int i = 0; i < p.length; i += 3) {
                        if (Math.abs(p[i] - k * side) < find && Math.abs(p[i + 2] - z) < find) {
                            least = Math.min(least, p[i + 1]);
                        }
                    }
                }
                if (least < hullLow + (hullHigh - hullLow) * 0.55f) {
                    blocks.add(new Block(k * side, z, least));
                }
            }
        }
    }

    private void breadths(float top) {
        for (Piece piece : pieces) {
            for (int c : piece.kind == Kind.BLOCK ? piece.comps : new int[0]) {
                float[] p = touch.of(c);
                for (int i = 0; i < p.length; i += 3) {
                    if (p[i + 1] < top) {
                        int at = Math.clamp((int) ((p[i + 2] - lo.z) / (hi.z - lo.z) * breadth.length), 0, breadth.length - 1);
                        breadth[at] = Math.max(breadth[at], Math.abs(p[i]));
                    }
                }
            }
        }
    }

    // Order

    /** One unit of time = one lift. Returns the bridges' height. */
    private float schedule(float top, float store) {
        float length = hi.z - lo.z, middle = (lo.z + hi.z) * 0.5f;
        List<List<Piece>> queue = new ArrayList<>();
        for (int c = 0; c < cranes; c++) {
            queue.add(new ArrayList<>());
        }
        for (Piece piece : pieces) {
            float z = (piece.lo.z + piece.hi.z) * 0.5f;
            piece.crane = Math.clamp((int) ((z - lo.z) / length * cranes), 0, cranes - 1);
            float low = hullLow + (hullHigh - hullLow) * 0.03f + reach;
            piece.grounded |= piece.kind == Kind.BLOCK && piece.lo.y < low && piece.hi.z - piece.lo.z > bay * 0.5f;
            if (piece.kind != Kind.FITTING) {
                queue.get(piece.crane).add(piece);
            }
        }
        Comparator<Piece> order = Comparator.<Piece>comparingInt(p -> p.kind.ordinal())
                .thenComparingDouble(p -> p.lo.y + 0.02f * Math.abs((p.lo.z + p.hi.z) * 0.5f - middle));
        queue.forEach(q -> q.sort(order));

        Piece[] of = new Piece[near.size()];
        pieces.forEach(p -> Arrays.stream(p.comps).forEach(c -> of[c] = p));
        Heights heights = new Heights();
        boolean[] there = new boolean[near.size()];
        float[] free = new float[cranes];
        List<Piece> built = new ArrayList<>();
        float bridge = top + 2;
        while (queue.stream().anyMatch(q -> !q.isEmpty())) {
            // The lift that can come down soonest; an idle crane waits for what its next part stands on.
            Piece next = null;
            float when = Float.MAX_VALUE;
            for (int c = 0; c < cranes; c++) {
                for (Piece piece : queue.get(c)) {
                    float held = piece.grounded ? 0 : held(piece, of, there);
                    if (held < Float.MAX_VALUE) {
                        float start = Math.max(free[c], held - lowered);
                        if (start < when) {
                            when = start;
                            next = piece;
                        }
                        if (held - lowered <= free[c]) {
                            break;
                        }
                    }
                }
            }
            if (next == null) {
                Piece nearest = null;
                float least = Float.MAX_VALUE;
                Piece on = null;
                for (List<Piece> q : queue) {
                    for (Piece piece : q) {
                        float[] best = touch.nearest(piece.comps[0], there);
                        if (best[0] >= 0 && best[1] < least) {
                            least = best[1];
                            nearest = piece;
                            on = of[(int) best[0]];
                        }
                    }
                }
                next = nearest == null ? queue.stream().filter(q -> !q.isEmpty()).findFirst().orElseThrow().getFirst() : nearest;
                next.gap = nearest == null ? 0 : least;
                next.grounded |= nearest == null;
                if (next.gap > 0) {
                    posts(next);
                }
                when = Math.max(free[next.crane], on == null ? 0 : on.placed - lowered);
            }
            queue.get(next.crane).remove(next);
            next.start = when;
            next.placed = when + lowered;
            next.end = when + 1;
            free[next.crane] = next.end;
            hang(next);
            seam(next, there);
            float x = (next.lo.x + next.hi.x) * 0.5f;
            next.side = Math.abs(x) > 0.05f * (hi.x - lo.x) ? (x > 0 ? 1 : -1) : built.size() % 2 * 2 - 1;
            next.over = Math.max(0, Math.max(heights.over(next, next.side * store), top + 0.4f - next.lo.y));
            bridge = Math.max(bridge, next.grip.y + next.over + 0.6f);
            grow(next, there, heights);
            built.add(next);
        }

        float last = 0;
        for (Piece piece : pieces) {
            last = Math.max(last, piece.end);
        }
        float scale = (BUILT - risen) / last;
        for (Piece piece : pieces) {
            piece.start = risen + piece.start * scale;
            piece.placed = risen + piece.placed * scale;
            piece.end = risen + piece.end * scale;
        }
        for (Piece steel : pieces) {
            if (steel.kind == Kind.KEEL || steel.kind == Kind.FRAMES) {
                steel.gone = (float) built.stream().filter(p -> p.kind == Kind.BLOCK && p.lo.z < steel.hi.z && p.hi.z > steel.lo.z
                        && p.lo.y < hullHigh + reach).mapToDouble(p -> p.placed).max().orElse(2);
            }
        }
        return bridge + Math.clamp(length / 80, 0.5f, 3);
    }

    /** When the first of what it touches is in place; never => {@link Float#MAX_VALUE}. */
    private float held(Piece piece, Piece[] of, boolean[] there) {
        float first = Float.MAX_VALUE;
        for (int c : piece.comps) {
            for (int k : near.get(c)) {
                if (there[k]) {
                    first = Math.min(first, of[k].placed);
                }
            }
        }
        return first;
    }

    /** What sits on a part grows once that is in place, what sits on this later. */
    private void grow(Piece on, boolean[] there, Heights heights) {
        heights.add(on);
        for (int c : on.comps) {
            there[c] = true;
        }
        for (Piece piece : riders.getOrDefault(on, List.of())) {
            piece.start = on.placed + (on.kind == Kind.FITTING ? 0 : 0.05f);
            piece.placed = piece.end = piece.start + (on.kind == Kind.FITTING ? 0.2f : 0.6f);
            grow(piece, there, heights);
        }
    }

    /** By what is highest over its middle. */
    private void hang(Piece piece) {
        float x = (piece.lo.x + piece.hi.x) * 0.5f, z = (piece.lo.z + piece.hi.z) * 0.5f, least = Float.MAX_VALUE;
        float[] p = touch.of(piece.comps[0]);
        for (int i = 0; i < p.length; i += 3) {
            float d = (float) Math.hypot(p[i] - x, p[i + 2] - z);
            if (d < least) {
                least = d;
                piece.grip.set(p[i], p[i + 1], p[i + 2]);
            }
        }
        float magnet = Math.clamp((hi.z - lo.z) / 160, 0.3f, 1.5f);
        for (int i = 0; i < p.length; i += 3) {
            if (Math.max(Math.abs(p[i] - piece.grip.x), Math.abs(p[i + 2] - piece.grip.z)) < magnet) {
                piece.grip.y = Math.max(piece.grip.y, p[i + 1]);
            }
        }
    }

    private void seam(Piece piece, boolean[] there) {
        float[] p = touch.of(piece.comps[0]);
        int step = Math.max(1, p.length / 3 / 600) * 3;
        List<Vector3f> at = new ArrayList<>();
        for (int i = 0; i < p.length; i += step) {
            if (touch.touches(p[i], p[i + 1], p[i + 2], there)) {
                at.add(new Vector3f(p[i], p[i + 1], p[i + 2]));
            }
        }
        List<Vector3f> out = new ArrayList<>();
        while (out.size() < Math.min(8, at.size())) {
            out.add(at.stream().max(Comparator.comparingDouble(a -> out.stream().mapToDouble(a::distanceSquared).min().orElse(a.y)))
                    .orElseThrow());
        }
        piece.seam = out;
    }

    /** What stands so far, from above. */
    private final class Heights {
        final int nx = 64, nz = 256;
        final float[] top = new float[nx * nz];

        Heights() {
            Arrays.fill(top, -Float.MAX_VALUE);
        }

        int x(float x) {
            return Math.clamp((int) ((x - lo.x) / (hi.x - lo.x) * nx), 0, nx - 1);
        }

        int z(float z) {
            return Math.clamp((int) ((z - lo.z) / (hi.z - lo.z) * nz), 0, nz - 1);
        }

        void add(Piece piece) {
            for (int c : piece.comps) {
                float[] p = touch.of(c);
                for (int i = 0; i < p.length; i += 3) {
                    int at = x(p[i]) * nz + z(p[i + 2]);
                    top[at] = Math.max(top[at], p[i + 1]);
                }
            }
        }

        /** How far up the piece must be to pass from its side to its place. */
        float over(Piece piece, float store) {
            float before = piece.side > 0 ? store - piece.grip.x + piece.lo.x : store - piece.grip.x + piece.hi.x;
            float station = lo.z + (piece.crane + 0.5f) / cranes * (hi.z - lo.z) - piece.grip.z;
            float most = most(piece.side > 0 ? piece.lo.x : lo.x, piece.side > 0 ? hi.x : piece.hi.x, piece.lo.z, piece.hi.z);
            if (piece.side > 0 ? before < hi.x : before > lo.x) {
                most = Math.max(most, most(piece.side > 0 ? before : lo.x, piece.side > 0 ? hi.x : before,
                        piece.lo.z + Math.min(0, station), piece.hi.z + Math.max(0, station)));
            }
            return most + 2 * reach - piece.lo.y;
        }

        private float most(float x0, float x1, float z0, float z1) {
            float most = -Float.MAX_VALUE;
            for (int x = x(x0); x <= x(x1); x++) {
                for (int z = z(z0); z <= z(z1); z++) {
                    most = Math.max(most, top[x * nz + z]);
                }
            }
            return most;
        }
    }

    /**
     * Pieces put down with nothing under or beside them, by the contacts alone.
     *
     * @return {touching nothing at all, touching something only later}
     */
    public int[] floating() {
        Piece[] of = new Piece[near.size()];
        pieces.forEach(p -> Arrays.stream(p.comps).forEach(c -> of[c] = p));
        int never = 0, early = 0;
        for (Piece piece : pieces) {
            for (int c : piece.comps) {
                float first = Float.MAX_VALUE;
                for (int k : near.get(c)) {
                    if (of[k] != piece) {
                        first = Math.min(first, of[k].placed);
                    }
                }
                if (piece.grounded || piece.posted || first <= (piece.kind == Kind.FITTING ? piece.start : piece.placed) + 1e-5f) {
                    continue;
                }
                if (piece.gap > 0) {
                    never++;
                } else {
                    early++;
                }
            }
        }
        return new int[]{never, early};
    }
}
