package com.wf.combinedassault.render.gem;

import com.wf.combinedassault.render.gem.AircraftAssembly.Shop;
import com.wf.combinedassault.render.gem.shard.ShardCut;
import com.wf.combinedassault.render.gem.shard.SkinTouch;
import com.wf.gemrender.gltf.GemRenderGltfModel;
import com.wf.gemrender.gltf.GltfMesh;
import com.wf.gemrender.gltf.MeshGeometry;
import com.wf.gemrender.gltf.NodeTable;
import com.wf.gemrender.gltf.skin.BoneAttributeCodec;
import dev.engine_room.flywheel.api.model.Model;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.IntStream;

/** What goes on an aircraft when, and by which bridge of the {@link Shop}. Vehicle axes: +x left, +z nose. Any thread. */
final class AircraftPlan {

    enum Stage {
        KEEL, GEAR, INTERIOR, SHELL, WINGS, POWER, SURFACES, OPENING, STORES;

        VehicleAssembly.Work join() {
            return this == KEEL || this == SHELL || this == WINGS ? VehicleAssembly.Work.WELD : VehicleAssembly.Work.BOLT;
        }
    }

    static final class Part {
        Stage stage;
        final List<Integer> plates = new ArrayList<>();
        final Vector3f lo = new Vector3f(Float.MAX_VALUE), hi = new Vector3f(-Float.MAX_VALUE);
        final Vector3f centre = new Vector3f(), normal = new Vector3f(), grip = new Vector3f();
        final List<Vector3f> seam = new ArrayList<>();
        float area;
        /** Skin, not a named node. */
        boolean skin;
        boolean hoisted;
        /** On a jack from the start. */
        boolean propped;
        /** Nothing touches it: what it goes on after, and how far off that is in the model, blocks. */
        @Nullable Part on;
        float gap;
        int bridge;
        /** 0 left, 1 right. */
        int side;
        int round;
        /** In {@link AircraftPlan#parts}. */
        int index;

        Part(Stage stage) {
            this.stage = stage;
        }
    }

    /** Share of the build before paint. */
    static final float PAINT = 0.88f;
    /** Bridges at least this far apart. */
    static final float GAP = 5;
    /** Partner's distance along the aircraft. */
    private static final float ABREAST = 3;
    /** Ticks a round should last, and per block between carts and centre line; share of it that will do. */
    private static final float ROUND = 150, WAY = 3, LEAST = 0.82f;
    /** {@link Shop#flown}: ticks a block, least, most. */
    private static final float FLIGHT = 15, SHORTEST = 170, LONGEST = 476;
    /** Named parts of one stage; more => those next to each other go on together. */
    private static final int NAMED = 12;
    /** Largest side of a named node carried in one piece; rotors always are. */
    private static final float WHOLE = 6;
    private static final float CRUMB = 0.3f;
    /** m2: a named part below it comes with what it sits on. */
    private static final float RIDER = 0.45f;
    /** Gap over which a part still counts as sitting on another. */
    private static final float SITS = 0.35f;
    private static final float FLOOR = 0.1f;
    private static final float CHORD = 7;
    private static final int WELDS = 4;
    /** Arm's working distance. */
    private static final float ARM = 4.6f;
    private static final float LOWEST = 1.2f;
    /** Elbow at least this far below the rails: girder, half an arm. */
    private static final float ELBOW = 0.95f;
    private static final int SETTLE = 12;
    private static final float CELL = 0.5f;
    private static final float SLOPE = 2;
    private static final int SMOOTH = 3;

    private static final Pattern BLADE = Pattern.compile("blade|rotor_arm");
    private static final Pattern ROTOR = Pattern.compile("rotor|prop(?!ped)|spinner");
    private static final Pattern STORES = Pattern.compile("gun|cannon|turret|missile|bomb|pylon|store|rocket|launcher|rail|(?<!tri|bi)pod");
    private static final Pattern OPENING = Pattern.compile("door|hatch|canopy|glass|window|windshield|ramp|visor|clamshell|brow|_lid");
    private static final Pattern INTERIOR = Pattern.compile(
            "interior|seat|stick|throttle|pedal|collective|cyclic|screen|dash|yoke|lever|steer|cabin|cockpit");
    private static final Pattern GEAR = Pattern.compile("gear|wheel(?!house)|strut|main leg|tyre|tire");
    private static final Pattern POWER = Pattern.compile("nacelle|nozzle|engine|cowling|exhaust");
    private static final Pattern SURFACE = Pattern.compile(
            "flap|aileron|elev|stab|rudder|slat|spoiler|canard|airbrake|ruddervator|tail");
    private static final Pattern WING = Pattern.compile("wing");
    /** Drawn in its own colours from the start. */
    private static final Pattern BARE = Pattern.compile(
            "rotor|prop|spinner|blade|wheel|tyre|tire|missile|bomb|store|rocket|glass|window|windshield|stick|throttle|pedal|collective|screen|seat");

    final ShardCut cut;
    final Shop shop;
    final List<Part> parts = new ArrayList<>();
    final Part[] partOf;
    /** Per plate: comes on once its part is in place. */
    final boolean[] loose;
    final boolean[] primed;
    final List<Vector3f> jacks = new ArrayList<>();
    /** Per round, per bridge: where it stands. */
    final List<float[]> stations = new ArrayList<>();
    final float[] home;
    final int ticks;
    /** Round after which nothing rests on the jacks. */
    int standing;
    final Vector3f lo = new Vector3f(Float.MAX_VALUE), hi = new Vector3f(-Float.MAX_VALUE);

    private final SkinTouch touch;
    /** Per plate: skin is that of the wings / the hull. */
    private final Stage[] pool;
    /** Highest skin by {@link #CELL}: rows along, right to left across. */
    private float[][] tops;
    private final float[][][] strokes;
    /** {@link Shop#flown}: by side, row, cell; the skin's height without steps. */
    private final float @Nullable [][][] slopes;

    /** Per joint: its stage, null = hull; node its part hangs on, -1 = none, cut into plates. */
    record Nodes(Stage[] stage, int[] root, int[] whole, boolean[] wing, boolean[] bare) {

        static Nodes of(GemRenderGltfModel model, Matrix4f[] pose) {
            NodeTable table = model.layout().nodeTable();
            int[] parents = table.parentSlots();
            int n = pose.length;
            Vector3f[][] box = boxes(model, pose);
            Nodes out = new Nodes(new Stage[n], new int[n], new int[n], new boolean[n], new boolean[n]);
            Map<Integer, Vector3f[]> size = new HashMap<>();
            for (int joint = 0; joint < n; joint++) {
                int top = -1, rotor = -1, blade = -1;
                for (int at = joint; at >= 0 && at < parents.length && parents[at] >= 0; at = parents[at]) {
                    String name = name(table, at);
                    if (BLADE.matcher(name).find()) {
                        blade = at;
                    } else if (ROTOR.matcher(name).find()) {
                        rotor = at;
                    }
                    if (stage(name) != null) {
                        top = at;
                    } else if (WING.matcher(name).find()) {
                        out.wing[joint] = true;
                    }
                }
                int root = blade >= 0 ? blade : rotor >= 0 ? rotor : top;
                out.root[joint] = root;
                out.wing[joint] &= root < 0;
                out.bare[joint] = joint < parents.length && BARE.matcher(name(table, joint)).find();
                if (root >= 0) {
                    out.stage[joint] = blade >= 0 || rotor >= 0 ? Stage.POWER : stage(name(table, root));
                    out.whole[joint] = joint + 1;
                    if (box[joint][0].x <= box[joint][1].x) {
                        Vector3f[] all = size.computeIfAbsent(root, k -> new Vector3f[]{new Vector3f(Float.MAX_VALUE), new Vector3f(-Float.MAX_VALUE)});
                        all[0].min(box[joint][0]);
                        all[1].max(box[joint][1]);
                    }
                }
            }
            for (int joint = 0; joint < n; joint++) {
                int root = out.root[joint];
                if (root >= 0 && size.containsKey(root) && !turns(name(table, root)) && longest(size.get(root)) > WHOLE) {
                    out.root[joint] = -1;
                    if (longest(box[joint]) > WHOLE / 2) {
                        out.whole[joint] = 0;
                    }
                }
            }
            return out;
        }

        private static boolean turns(String name) {
            return BLADE.matcher(name).find() || ROTOR.matcher(name).find();
        }

        private static float longest(Vector3f[] box) {
            Vector3f size = new Vector3f(box[1]).sub(box[0]);
            return size.get(size.maxComponent());
        }

        private static @Nullable Stage stage(String name) {
            return STORES.matcher(name).find() ? Stage.STORES : OPENING.matcher(name).find() ? Stage.OPENING
                    : INTERIOR.matcher(name).find() ? Stage.INTERIOR : GEAR.matcher(name).find() ? Stage.GEAR
                    : ROTOR.matcher(name).find() || POWER.matcher(name).find() ? Stage.POWER
                    : SURFACE.matcher(name).find() ? Stage.SURFACES : null;
        }

        private static String name(NodeTable table, int slot) {
            String name = table.nodeName(slot);
            return name == null ? "" : name.toLowerCase(Locale.ROOT);
        }

        private static Vector3f[][] boxes(GemRenderGltfModel model, Matrix4f[] pose) {
            Vector3f[][] box = new Vector3f[pose.length][];
            Arrays.setAll(box, i -> new Vector3f[]{new Vector3f(Float.MAX_VALUE), new Vector3f(-Float.MAX_VALUE)});
            Vector3f p = new Vector3f();
            for (Model.ConfiguredMesh configured : model.model().meshes()) {
                if (configured.mesh() instanceof GltfMesh mesh) {
                    MeshGeometry g = mesh.geometry();
                    for (int v = 0; v < g.vertexCount(); v++) {
                        int joint = BoneAttributeCodec.unpackJoint(g.packedJoints(v), 0);
                        pose[joint].transformPosition(p.set(g.position(v, 0), g.position(v, 1), g.position(v, 2)));
                        box[joint][0].min(p);
                        box[joint][1].max(p);
                    }
                }
            }
            return box;
        }
    }

    /** @param cut {@link ShardCut#parts} with {@link Nodes#whole} */
    static AircraftPlan of(ShardCut cut, Nodes nodes, Shop shop, int ticks) {
        float fill = 0.72f;
        while (true) {
            AircraftPlan plan = new AircraftPlan(cut, nodes, shop, ticks, fill);
            if (fill < 0.3f || PAINT * ticks / plan.rounds() > LEAST * round(shop)) {
                return plan;
            }
            fill *= 0.7f;
        }
    }

    private static float round(Shop shop) {
        if (shop.flown()) {
            return Math.clamp(FLIGHT * shop.hi().x, SHORTEST, LONGEST);
        }
        return ROUND + WAY * (shop.hi().x - shop.lo().x) / 2;
    }

    private AircraftPlan(ShardCut cut, Nodes nodes, Shop shop, int ticks, float fill) {
        this.cut = cut;
        this.shop = shop;
        this.ticks = ticks;
        touch = cut.touch;
        int n = cut.shards.length;
        partOf = new Part[n];
        loose = new boolean[n];
        primed = new boolean[n];
        pool = new Stage[n];
        home = new float[shop.bridges()];
        Map<Integer, Part> named = new LinkedHashMap<>();
        float height = 0, area = 0;
        for (int i = 0; i < n; i++) {
            int joint = cut.joints[i];
            primed[i] = !nodes.bare[joint];
            for (Vector3f p : touch.points[i]) {
                lo.min(p);
                hi.max(p);
            }
            if (nodes.root[joint] >= 0) {
                Part part = named.computeIfAbsent(nodes.root[joint], r -> new Part(nodes.stage[joint]));
                part.plates.add(i);
                partOf[i] = part;
            } else if (nodes.stage[joint] != null) {
                pool[i] = nodes.stage[joint];
            } else if (nodes.wing[joint]) {
                pool[i] = Stage.WINGS;
            } else {
                pool[i] = Stage.SHELL;
                height += cut.shards[i].area() * cut.shards[i].centre().y;
                area += cut.shards[i].area();
            }
        }
        height /= Math.max(area, 1e-6f);
        for (int i = 0; i < n; i++) {
            if (pool[i] == Stage.SHELL && cut.shards[i].centre().y < height) {
                pool[i] = Stage.KEEL;
            }
        }
        named.values().forEach(this::measure);
        roofs();
        strokes = strokes();
        slopes = shop.flown() ? new float[][][]{slope(0), slope(1)} : null;
        List<Part> bundled = new ArrayList<>();
        for (Stage stage : Stage.values()) {
            bundled.addAll(bundle(named.values().stream().filter(p -> p.stage == stage).toList()));
        }
        group(ticks, fill, bundled);
        ride();
        parts.removeIf(p -> p.plates.isEmpty());
        parts.forEach(this::loosen);
        jacks();
        link();
        schedule();
    }

    // Parts

    private void measure(Part part) {
        part.centre.zero();
        part.normal.zero();
        part.lo.set(Float.MAX_VALUE);
        part.hi.set(-Float.MAX_VALUE);
        part.area = 0;
        for (int i : part.plates) {
            ShardCut.Shard shard = cut.shards[i];
            part.area += shard.area();
            part.centre.fma(shard.area(), shard.centre());
            part.normal.fma(shard.core() ? 0 : shard.area(), shard.normal());
            for (Vector3f p : touch.points[i]) {
                part.lo.min(p);
                part.hi.max(p);
            }
        }
        part.centre.div(Math.max(part.area, 1e-6f));
    }

    private List<Part> bundle(List<Part> named) {
        List<Part> out = new ArrayList<>(named);
        while (out.stream().filter(p -> p.area >= RIDER).count() > NAMED) {
            Part one = null, other = null;
            float least = WHOLE;
            for (int i = 0; i < out.size(); i++) {
                for (int k = 0; k < i; k++) {
                    Part a = out.get(i), b = out.get(k);
                    if (Math.min(a.area, b.area) >= RIDER && a.centre.x * b.centre.x >= 0 && compact(a, b) < least) {
                        least = compact(a, b);
                        one = a;
                        other = b;
                    }
                }
            }
            if (one == null) {
                break;
            }
            out.remove(one);
            other.plates.addAll(one.plates);
            for (int i : one.plates) {
                partOf[i] = other;
            }
            measure(other);
        }
        return out;
    }

    private void group(int ticks, float fill, List<Part> named) {
        float rounds = PAINT * ticks / round(shop), taken = 0;
        for (Part part : named) {
            taken += part.area < RIDER ? 0 : (hoisted(part) ? 1 : 0.7f) / shop.bridges();
        }
        float slots = Math.max(rounds * 0.45f, rounds - taken) * shop.bridges() * 2 * fill;
        float[] areas = new float[Stage.values().length];
        float all = 0;
        for (int i = 0; i < pool.length; i++) {
            if (pool[i] != null) {
                areas[pool[i].ordinal()] += cut.shards[i].area();
                all += cut.shards[i].area();
            }
        }
        for (Stage stage : Stage.values()) {
            List<Integer> plates = IntStream.range(0, pool.length).filter(i -> pool[i] == stage).boxed().toList();
            if (!plates.isEmpty()) {
                int most = Math.max(stage == Stage.KEEL ? 4 * shop.bridges() : 1, Math.round(slots * areas[stage.ordinal()] / all));
                parts.addAll(stage == Stage.WINGS ? sections(plates, most) : merge(stage, plates, most));
            }
        }
        parts.addAll(named);
    }

    /** Wing nodes in slices across the span, both skins together. */
    private List<Part> sections(List<Integer> plates, int most) {
        Map<Integer, Vector3f[]> wings = new HashMap<>();
        for (int i : plates) {
            Vector3f[] box = wings.computeIfAbsent(cut.joints[i], k -> new Vector3f[]{new Vector3f(Float.MAX_VALUE), new Vector3f(-Float.MAX_VALUE)});
            box[0].min(cut.shards[i].centre());
            box[1].max(cut.shards[i].centre());
        }
        float span = 0;
        for (Vector3f[] box : wings.values()) {
            span += box[1].x - box[0].x;
        }
        float width = Math.clamp(span / Math.max(most, 1), 1.6f, 4);
        Map<List<Integer>, Part> slabs = new LinkedHashMap<>();
        for (int i : plates) {
            Vector3f[] box = wings.get(cut.joints[i]);
            Vector3f at = cut.shards[i].centre();
            int across = Math.max(1, Math.round((box[1].x - box[0].x) / width));
            int slab = Math.min(across - 1, (int) ((at.x - box[0].x) / (box[1].x - box[0].x + 1e-3f) * across));
            slabs.computeIfAbsent(List.of(cut.joints[i], slab), k -> new Part(Stage.WINGS)).plates.add(i);
        }
        List<Part> out = new ArrayList<>();
        for (Part slab : slabs.values()) {
            measure(slab);
            int along = Math.max(1, Mth.ceil((slab.hi.z - slab.lo.z) / CHORD));
            Part[] pieces = new Part[along];
            for (int i : slab.plates) {
                int k = Math.clamp((int) ((cut.shards[i].centre().z - slab.lo.z) / (slab.hi.z - slab.lo.z) * along), 0, along - 1);
                if (pieces[k] == null) {
                    out.add(pieces[k] = new Part(Stage.WINGS));
                }
                pieces[k].plates.add(i);
                partOf[i] = pieces[k];
            }
        }
        out.forEach(part -> {
            part.skin = true;
            measure(part);
        });
        return out;
    }

    /** Smallest into the neighbour it makes the most compact panel with, until {@code most} are left. */
    private List<Part> merge(Stage stage, List<Integer> plates, int most) {
        Set<Part> groups = new LinkedHashSet<>(), done = new HashSet<>();
        float area = 0;
        for (int i : plates) {
            Part part = new Part(stage);
            part.skin = true;
            part.plates.add(i);
            partOf[i] = part;
            measure(part);
            area += part.area;
            groups.add(part);
        }
        float widest = 2 * (float) Math.sqrt(area / most) + 1.5f;
        while (true) {
            Part small = null;
            for (Part part : groups) {
                if (!done.contains(part) && (groups.size() > most || part.area < CRUMB) && (small == null || part.area < small.area)) {
                    small = part;
                }
            }
            if (small == null) {
                return new ArrayList<>(groups);
            }
            boolean crumb = small.area < CRUMB;
            Set<Part> beside = beside(small, touch.joined);
            if (beside.isEmpty()) {
                beside = beside(small, touch.near);
            }
            Part into = null;
            float least = crumb ? Float.MAX_VALUE : widest;
            for (Part part : beside) {
                float cost = compact(small, part);
                if (cost < least) {
                    least = cost;
                    into = part;
                }
            }
            if (into == null && beside.isEmpty() && stage != Stage.KEEL && stage != Stage.SHELL) {
                for (Part part : groups) {
                    if (part != small && apart(small, part) < 1 && compact(small, part) < least) {
                        least = compact(small, part);
                        into = part;
                    }
                }
            }
            if (into == null) {
                done.add(small);
                continue;
            }
            groups.remove(small);
            into.plates.addAll(small.plates);
            for (int i : small.plates) {
                partOf[i] = into;
            }
            measure(into);
        }
    }

    private Set<Part> beside(Part part, int[][] touching) {
        Set<Part> out = new LinkedHashSet<>();
        for (int i : part.plates) {
            for (int k : touching[i]) {
                if (partOf[k] != null && partOf[k] != part && partOf[k].stage == part.stage && partOf[k].skin) {
                    out.add(partOf[k]);
                }
            }
        }
        return out;
    }

    private static float compact(Part a, Part b) {
        Vector3f size = new Vector3f(a.hi).max(b.hi).sub(new Vector3f(a.lo).min(b.lo));
        boolean folded = a.normal.dot(b.normal) < 0.3f * a.normal.length() * b.normal.length();
        return size.length() + (folded && size.get(size.minComponent()) > 1.2f ? 2 : 0);
    }

    /** Small named parts and stray skin join what they sit on. */
    private void ride() {
        for (Part part : parts.stream().sorted(Comparator.comparingDouble(p -> p.area)).toList()) {
            if (part.area >= RIDER && !(part.skin && beside(part).isEmpty())) {
                continue;
            }
            Part on = beside(part).stream().max(Comparator.comparingInt((Part p) -> -p.stage.ordinal()).thenComparingDouble(p -> p.area))
                    .orElseGet(() -> nearest(part));
            if (on != null) {
                for (int i : part.plates) {
                    partOf[i] = on;
                    loose[i] = true;
                }
                on.plates.addAll(part.plates);
                part.plates.clear();
            }
        }
    }

    private Set<Part> beside(Part part) {
        Set<Part> out = new LinkedHashSet<>();
        for (int i : part.plates) {
            for (int k : touch.near[i]) {
                if (partOf[k] != part && !loose[k]) {
                    out.add(partOf[k]);
                }
            }
        }
        return out;
    }

    private @Nullable Part nearest(Part part) {
        Part best = null;
        float least = SITS;
        for (Part other : parts) {
            if (other != part && !other.plates.isEmpty() && apart(part, other) < least) {
                float gap = gap(part.plates, other.plates, least);
                if (gap < least) {
                    least = gap;
                    best = other;
                }
            }
        }
        return best;
    }

    private static float apart(Part a, Part b) {
        return new Vector3f(a.lo).sub(b.hi).max(new Vector3f(b.lo).sub(a.hi)).max(new Vector3f()).length();
    }

    /** Between the skins; {@code within} = no need to look further. */
    private float gap(List<Integer> a, List<Integer> b, float within) {
        float least = within;
        for (int i : a) {
            for (int k : b) {
                ShardCut.Shard p = cut.shards[i], q = cut.shards[k];
                if (p.centre().distance(q.centre()) - p.extent() - q.extent() < least) {
                    least = Math.min(least, touch.gap(i, k));
                }
            }
        }
        return least;
    }

    /** Small pieces not joined to the part's main one: not carried through the air beside it. */
    private void loosen(Part part) {
        Set<Integer> left = new LinkedHashSet<>(part.plates);
        List<List<Integer>> clusters = new ArrayList<>();
        while (!left.isEmpty()) {
            List<Integer> cluster = new ArrayList<>(List.of(left.iterator().next()));
            left.remove(cluster.getFirst());
            for (int at = 0; at < cluster.size(); at++) {
                for (int k : touch.near[cluster.get(at)]) {
                    if (left.remove(k)) {
                        cluster.add(k);
                    }
                }
            }
            clusters.add(cluster);
        }
        List<Integer> main = clusters.stream().max(Comparator.comparingDouble(this::area)).orElseThrow();
        for (List<Integer> cluster : clusters) {
            boolean apart = cluster != main && area(cluster) < CRUMB;
            cluster.forEach(i -> loose[i] = apart);
        }
    }

    private float area(List<Integer> plates) {
        float area = 0;
        for (int i : plates) {
            area += cut.shards[i].area();
        }
        return area;
    }

    /** On the centre line and too heavy for an arm. */
    private static boolean hoisted(Part part) {
        return !part.skin && Math.abs(part.lo.x + part.hi.x) < 1 && part.area > 3 || part.stage == Stage.INTERIOR && part.area > 3;
    }

    // Order

    private void jacks() {
        List<Part> keel = parts.stream().filter(p -> p.stage == Stage.KEEL).toList();
        Vector3f from = new Vector3f(Float.MAX_VALUE), to = new Vector3f(-Float.MAX_VALUE);
        keel.forEach(p -> {
            from.min(p.lo);
            to.max(p.hi);
        });
        int rows = Math.max(2, shop.bridges());
        float length = to.z - from.z;
        for (int row = 0; row < rows; row++) {
            float z = from.z + length * Mth.lerp(row / (rows - 1f), 0.14f, 0.86f);
            for (int side = -1; side <= 1; side += 2) {
                Vector3f best = null;
                Part on = null;
                float least = Float.MAX_VALUE;
                float x = side * Math.min(1.2f + length * 0.02f, width(z) * 0.45f);
                for (Part part : keel) {
                    for (int i : part.plates) {
                        for (Vector3f p : loose[i] ? new Vector3f[0] : touch.points[i]) {
                            float cost = (float) Math.hypot(p.x - x, p.z - z) + 1.5f * (p.y - from.y);
                            if (cost < least) {
                                least = cost;
                                best = p;
                                on = part;
                            }
                        }
                    }
                }
                Vector3f top = best;
                if (top != null && jacks.stream().noneMatch(j -> j.distance(top) < 0.5f)) {
                    jacks.add(top);
                    on.propped = true;
                }
            }
        }
    }

    /** What no chain of touching parts leads to gets {@link Part#on}. */
    private void link() {
        boolean[] on = new boolean[partOf.length];
        List<Part> there = new ArrayList<>(), left = new ArrayList<>(parts);
        while (!left.isEmpty()) {
            List<Part> next = left.stream().filter(p -> holds(p, on)).toList();
            if (next.isEmpty()) {
                Part best = null;
                float least = Float.MAX_VALUE;
                for (Part part : left) {
                    for (Part other : there) {
                        if (apart(part, other) < least) {
                            float gap = gap(part.plates, other.plates, least);
                            if (gap < least) {
                                least = gap;
                                best = part;
                                part.on = other;
                            }
                        }
                    }
                }
                for (Part part : left) {
                    part.on = part == best ? part.on : null;
                }
                best.gap = least;
                next = List.of(best);
            }
            next.forEach(p -> p.plates.forEach(i -> on[i] = true));
            there.addAll(next);
            left.removeAll(next);
        }
    }

    /** Half width of the hull at {@code z}. */
    private float width(float z) {
        float out = 0;
        for (int i = 0; i < pool.length; i++) {
            if (pool[i] == Stage.KEEL || pool[i] == Stage.SHELL) {
                for (Vector3f p : touch.points[i]) {
                    if (Math.abs(p.z - z) < CELL) {
                        out = Math.max(out, Math.abs(p.x));
                    }
                }
            }
        }
        return out;
    }

    private float cost(Part part) {
        float own = switch (part.stage) {
            case KEEL, SHELL -> 0.7f * (part.lo.y - lo.y)
                    + jacks.stream().map(j -> Math.abs(j.z - part.centre.z)).min(Float::compare).orElse(0f);
            case WINGS -> Math.abs(part.centre.x) + 0.2f * Math.abs(part.centre.z);
            default -> part.centre.y - Math.min(part.area, 40) * 0.05f;
        };
        return part.stage.ordinal() * 1000 + own;
    }

    private void schedule() {
        for (int b = 0; b < home.length; b++) {
            home[b] = Mth.lerp((b + 0.5f) / home.length, shop.lo().z, shop.hi().z);
        }
        boolean[] on = new boolean[partOf.length];
        List<Part> left = new ArrayList<>(parts);
        Map<Part, Float> costs = new HashMap<>();
        parts.forEach(p -> costs.put(p, cost(p)));
        left.sort(Comparator.comparingDouble(costs::get));
        float[] at = home;
        while (!left.isEmpty()) {
            Stage[] stages = left.stream().map(p -> p.stage).distinct().sorted().toArray(Stage[]::new);
            List<Part> ready = List.of();
            for (Stage stage : stages) {
                // The next stage fills idle arms unless it closes this one in.
                Stage last = Arrays.stream(stages).filter(s -> s.compareTo(stage) > 0 && s != Stage.SHELL).findFirst()
                        .filter(s -> s.ordinal() == stage.ordinal() + 1).orElse(stage);
                List<Part> now = left.stream().filter(p -> p.stage.compareTo(stage) <= 0 && holds(p, on)).toList();
                if (!now.isEmpty()) {
                    ready = last == stage ? now : left.stream().filter(p -> p.stage.compareTo(last) <= 0 && holds(p, on)).toList();
                    break;
                }
            }
            at = round(ready, at, on);
            left.removeIf(p -> p.round == stations.size());
        }
        parts.sort(Comparator.comparingInt(p -> p.round));
        for (int k = 0; k < parts.size(); k++) {
            parts.get(k).index = k;
        }
        standing = parts.stream().filter(p -> p.stage.compareTo(Stage.WINGS) <= 0).mapToInt(p -> p.round).max().orElse(0);
    }

    /** Rounds count from 1 while planning. */
    private float[] round(List<Part> ready, float[] before, boolean[] on) {
        int round = stations.size() + 1;
        List<List<Part>> crews = new ArrayList<>();
        List<Float> stands = new ArrayList<>();
        Set<Part> taken = new HashSet<>();
        for (Part first : ready) {
            if (crews.size() == shop.bridges()) {
                break;
            }
            if (taken.contains(first)) {
                continue;
            }
            float z = first.centre.z;
            List<Part> crew = new ArrayList<>(List.of(first));
            first.hoisted = hoisted(first);
            if (!first.hoisted) {
                first.side = first.centre.x >= 0 ? 0 : 1;
                Part partner = ready.stream().filter(p -> p != first && !taken.contains(p) && !hoisted(p)
                                && Math.abs(p.centre.z - first.centre.z) < ABREAST
                                && (Math.min(Math.abs(p.centre.x), Math.abs(first.centre.x)) < 0.3f || p.centre.x > 0 != first.centre.x > 0))
                        .min(Comparator.comparingDouble(p -> Math.abs(p.centre.z - first.centre.z) + Math.abs(p.centre.y - first.centre.y)
                                + 5 * Math.abs(p.stage.ordinal() - first.stage.ordinal()))).orElse(null);
                if (partner != null) {
                    crew.add(partner);
                    first.side = first.centre.x >= partner.centre.x ? 0 : 1;
                    partner.side = 1 - first.side;
                    z = (z + partner.centre.z) / 2;
                }
            }
            float stand = Math.clamp(z, shop.lo().z, shop.hi().z);
            if (stands.stream().anyMatch(s -> Math.abs(s - stand) < GAP)) {
                continue;
            }
            List<Float> with = new ArrayList<>(stands);
            with.add(stand);
            with.sort(null);
            if (assign(with, before) == null) {
                continue;
            }
            stands.add(stand);
            crews.add(crew);
            taken.addAll(crew);
        }
        List<Float> sorted = stands.stream().sorted().toList();
        int[] bridges = assign(sorted, before);
        float[] at = spread(sorted, bridges, before);
        for (int k = 0; k < crews.size(); k++) {
            int bridge = bridges[sorted.indexOf(stands.get(k))];
            for (Part part : crews.get(k)) {
                part.bridge = bridge;
                part.round = round;
                hold(part, at[bridge]);
                seam(part, on, at[bridge]);
            }
        }
        crews.forEach(crew -> crew.forEach(p -> p.plates.forEach(i -> on[i] = true)));
        stations.add(at);
        return at;
    }

    /** Bridges for the stands, in order, moving least; null = no room beside them for the idle ones. */
    private int @Nullable [] assign(List<Float> stands, float[] before) {
        int n = before.length, m = stands.size();
        int[] best = null;
        float least = Float.MAX_VALUE;
        for (int bits = 0; bits < 1 << n; bits++) {
            if (Integer.bitCount(bits) != m) {
                continue;
            }
            int[] own = new int[m];
            float cost = 0, from = shop.lo().z;
            int free = 0, k = 0;
            boolean fits = true;
            for (int b = 0; b < n; b++) {
                if ((bits >> b & 1) == 0) {
                    free++;
                    continue;
                }
                float z = stands.get(k);
                fits &= z - from >= (k == 0 ? free : free + 1) * GAP - 1e-3f;
                cost += Math.abs(before[b] - z);
                own[k++] = b;
                from = z;
                free = 0;
            }
            fits &= shop.hi().z - from >= free * GAP - 1e-3f;
            if (fits && cost < least) {
                least = cost;
                best = own;
            }
        }
        return best;
    }

    private float[] spread(List<Float> stands, int[] bridges, float[] before) {
        float[] at = before.clone();
        for (int k = 0; k < bridges.length; k++) {
            at[bridges[k]] = stands.get(k);
        }
        for (int b = 0; b < at.length; b++) {
            int bridge = b;
            if (Arrays.stream(bridges).anyMatch(k -> k == bridge)) {
                continue;
            }
            float from = b == 0 ? shop.lo().z : at[b - 1] + GAP, to = shop.hi().z - GAP * (at.length - 1 - b);
            for (int k : bridges) {
                if (k > b) {
                    to = at[k] - GAP * (k - b);
                    break;
                }
            }
            at[b] = Math.clamp(at[b], from, Math.max(from, to));
        }
        return at;
    }

    private boolean holds(Part part, boolean[] on) {
        if (part.propped || part.on != null && on[part.on.plates.getFirst()]) {
            return true;
        }
        for (int i : part.plates) {
            if (loose[i]) {
                continue;
            }
            for (int k : touch.near[i]) {
                if (on[k]) {
                    return true;
                }
            }
            if (part.stage == Stage.KEEL) {
                for (Vector3f p : touch.points[i]) {
                    if (p.y < FLOOR) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /** Side it is worked from and where the tool takes it. */
    private void hold(Part part, float station) {
        List<Integer> carried = part.plates.stream().filter(i -> !loose[i]).toList();
        Vector3f middle = new Vector3f(part.lo).add(part.hi).mul(0.5f), size = new Vector3f(part.hi).sub(part.lo);
        float side = part.side == 0 ? 1 : -1;
        if (part.hoisted) {
            part.normal.set(0, 1, 0);
        } else {
            boolean under = part.stage == Stage.GEAR || part.stage == Stage.STORES;
            if (part.stage == Stage.WINGS || !part.skin && !under && size.y < Math.max(size.x, size.z) * 0.5f) {
                part.normal.set(0, 1, 0);
            } else if (!part.skin || part.normal.lengthSquared() < 1e-4f * part.area * part.area) {
                part.normal.set(side, 0, 0);
            }
            part.normal.normalize();
            part.normal.y = Math.max(0, part.normal.y);
            if (part.normal.x * side < 0) {
                part.normal.x = 0;
            }
            part.normal.z *= 0.5f;
            part.normal.add(side * 0.3f, under ? 0 : 0.2f, 0).normalize();
        }
        Vector3f aim = new Vector3f(middle).fma(size.length(), part.normal);
        float least = Float.MAX_VALUE;
        for (int i : carried) {
            for (Vector3f p : touch.points[i]) {
                Vector3f off = new Vector3f(p).sub(middle);
                float along = off.dot(part.normal);
                float cost = off.fma(-along, part.normal).length() - along;
                if (!part.hoisted) {
                    cost += 6 * Math.max(0, beyond(part, p, station));
                }
                if (cost < least) {
                    least = cost;
                    part.grip.set(p);
                }
            }
        }
    }

    /** Parts of it that touch what is built, a few far apart, in order round its middle. */
    private void seam(Part part, boolean[] on, float station) {
        List<Vector3f> at = new ArrayList<>();
        for (int i : part.plates) {
            boolean beside = Arrays.stream(touch.near[i]).anyMatch(k -> on[k]);
            for (Vector3f p : beside && !loose[i] ? touch.points[i] : new Vector3f[0]) {
                if (touch.touches(p, on)) {
                    at.add(p);
                }
            }
        }
        List<Vector3f> seen = at.stream().filter(p -> beyond(part, p, station) <= 0
                && (part.hoisted || new Vector3f(p).sub(part.centre).dot(part.normal) >= -0.1f)).toList();
        part.seam.add(seen.isEmpty() ? part.grip : seen.getFirst());
        while (part.seam.size() < Math.min(WELDS, seen.size())) {
            part.seam.add(seen.stream().max(Comparator.comparingDouble(p ->
                    part.seam.stream().mapToDouble(p::distanceSquared).min().orElseThrow())).orElseThrow());
        }
        part.seam.sort(Comparator.comparingDouble(p -> Math.atan2(p.y - part.centre.y + (p.x - part.centre.x) * part.normal.y, p.z - part.centre.z)));
        if (part.seam.getLast().distanceSquared(part.grip) < part.seam.getFirst().distanceSquared(part.grip)) {
            Collections.reverse(part.seam);
        }
    }

    // Reach

    /** Shoulder above the wrist it serves; on its level under a wing. */
    static float rise(Part part) {
        return part.stage == Stage.STORES ? 0.2f : 1.8f;
    }

    /** Where the arm's shoulder hangs for the tool to touch {@code at}. */
    Vector3f shoulder(int side, Vector3f at, Vector3f normal, float rise, float station) {
        return shoulder(shop, side, at, normal, rise, station);
    }

    static Vector3f shoulder(Shop shop, int side, Vector3f at, Vector3f normal, float rise, float station) {
        Vector3f wrist = new Vector3f(at).fma(shop.tool(), normal);
        float s = side == 0 ? 1 : -1, y = Math.clamp(wrist.y + rise, LOWEST, shop.hi().y - shop.hang());
        float along = Math.abs(station - wrist.z), flat = ARM * ARM - (y - wrist.y) * (y - wrist.y) - along * along;
        float out = shop.rail(side) - 0.6f;
        out = Mth.lerp(Math.clamp((along - 1) / 2, 0, 1), out, Math.min(out, shop.mouth()));
        Vector3f shoulder = new Vector3f(s * Math.clamp(s * wrist.x + (float) Math.sqrt(Math.max(0, flat)), 0.9f, out), y, station);
        for (int k = 0; k < SETTLE; k++) {
            float above = elbow(shoulder, wrist, shop.reach()) - (shop.hi().y - ELBOW);
            if (above <= 0) {
                break;
            }
            shoulder.y = Math.max(LOWEST, shoulder.y - 1.3f * above);
        }
        return shoulder;
    }

    /** Height of an elbow halfway, bent upward. */
    private static float elbow(Vector3f shoulder, Vector3f wrist, float reach) {
        Vector3f line = new Vector3f(wrist).sub(shoulder);
        float square = line.lengthSquared(), flat = line.x * line.x + line.z * line.z;
        return (shoulder.y + wrist.y) / 2 + (float) Math.sqrt(Math.max(0, reach * reach - square) / 4 * flat / Math.max(square, 1e-6f));
    }

    private float beyond(Part part, Vector3f at, float station) {
        return shoulder(part.side, at, part.normal, rise(part), station).distance(new Vector3f(at).fma(shop.tool(), part.normal)) - shop.reach() + 0.15f;
    }

    // Paint

    private void roofs() {
        int across = Mth.ceil(Math.max(hi.x, -lo.x) / CELL) + 1, along = Mth.ceil((hi.z - lo.z) / CELL) + 1;
        tops = new float[along][across * 2];
        for (float[] row : tops) {
            Arrays.fill(row, Float.NaN);
        }
        for (Vector3f[] plate : touch.points) {
            for (Vector3f p : plate) {
                int z = (int) ((p.z - lo.z) / CELL), x = (int) Math.floor(p.x / CELL) + across;
                if (!(tops[z][x] >= p.y)) {
                    tops[z][x] = p.y;
                }
            }
        }
    }

    /** Per side: inboard and outboard end of the spray gun's stroke by row, cells. */
    private float[][][] strokes() {
        float[][][] out = new float[2][2][tops.length];
        for (int side = 0; side < 2; side++) {
            float[][] raw = new float[2][tops.length];
            for (int row = 0; row < tops.length; row++) {
                int first = 1, last = 0;
                for (int x = 0; x < tops[row].length / 2; x++) {
                    float top = top(row, side, x);
                    if (top > ceiling()) {
                        first = x + 2;
                    } else if (top > -Float.MAX_VALUE) {
                        last = x;
                    }
                }
                raw[0][row] = first;
                raw[1][row] = Math.max(first, last) + 0.5f;
            }
            for (int end = 0; end < 2; end++) {
                for (int row = 0; row < tops.length; row++) {
                    int from = Math.max(0, row - SMOOTH), to = Math.min(tops.length, row + SMOOTH + 1);
                    for (int k = from; k < to; k++) {
                        out[side][end][row] += raw[end][k] / (to - from);
                    }
                }
            }
        }
        return out;
    }

    private float[][] slope(int side) {
        int rows = tops.length, cells = tops[0].length / 2;
        float[][] out = new float[rows][cells];
        for (int row = 0; row < rows; row++) {
            for (int x = 0; x < cells; x++) {
                out[row][x] = high(row, side, x);
            }
        }
        float drop = CELL * SLOPE;
        for (int row = 0; row < rows; row++) {
            for (int x = 0; x < cells; x++) {
                out[row][x] = Math.max(out[row][x], Math.max(row > 0 ? out[row - 1][x] - drop : lo.y, x > 0 ? out[row][x - 1] - drop : lo.y));
            }
        }
        for (int row = rows - 1; row >= 0; row--) {
            for (int x = cells - 1; x >= 0; x--) {
                out[row][x] = Math.max(out[row][x], Math.max(row < rows - 1 ? out[row + 1][x] - drop : lo.y, x < cells - 1 ? out[row][x + 1] - drop : lo.y));
            }
        }
        return out;
    }

    private float ceiling() {
        return shop.hi().y - shop.hang() - shop.tool() - 0.6f;
    }

    /** Spray gun over the skin at {@code z}, {@code sweep} 0 = inboard .. 1 = outboard. */
    Vector3f over(int side, float z, float sweep) {
        float at = Math.clamp((z - lo.z) / CELL, 0, tops.length - 1.001f);
        int row = (int) at, half = tops[0].length / 2;
        float[] ends = {Mth.lerp(at - row, strokes[side][0][row], strokes[side][0][row + 1]), Mth.lerp(at - row, strokes[side][1][row], strokes[side][1][row + 1])};
        float x = Math.clamp(Mth.lerp(sweep, ends[0], ends[1]), 0, half - 1.001f), y = 0;
        for (int k = 0; k < 4; k++) {
            float share = ((k & 1) == 0 ? 1 - x + (int) x : x - (int) x) * (k < 2 ? 1 - at + row : at - row);
            y += share * (slopes == null ? high(row + k / 2, side, (int) x + (k & 1)) : slopes[side][row + k / 2][(int) x + (k & 1)]);
        }
        return new Vector3f((side == 0 ? 1 : -1) * x * CELL, Math.min(ceiling(), y), z);
    }

    private float top(int row, int side, int x) {
        int half = tops[row].length / 2;
        float out = -Float.MAX_VALUE;
        for (int z = Math.max(0, row - 2); z <= Math.min(tops.length - 1, row + 2); z++) {
            float top = tops[z][side == 0 ? half + x : half - 1 - x];
            out = top > out ? top : out;
        }
        return out;
    }

    private float high(int row, int side, int x) {
        float out = -Float.MAX_VALUE;
        for (int d = -1; d <= 1; d++) {
            if (x + d >= 0 && x + d < tops[row].length / 2) {
                out = Math.max(out, top(row, side, x + d));
            }
        }
        return out == -Float.MAX_VALUE ? lo.y + 1 : out;
    }

    int rounds() {
        return stations.size();
    }

    float start(Part part) {
        return (part.round - 1) * PAINT / rounds();
    }

    float end(Part part) {
        return part.round * PAINT / rounds();
    }
}
