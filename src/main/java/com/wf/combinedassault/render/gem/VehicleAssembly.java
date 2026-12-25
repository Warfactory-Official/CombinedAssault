package com.wf.combinedassault.render.gem;

import com.mojang.blaze3d.vertex.PoseStack;
import com.wf.combinedassault.ballistics.component.ComponentKind;
import com.wf.combinedassault.ballistics.hit.HitModel;
import com.wf.combinedassault.ballistics.hit.VehicleHits;
import com.wf.combinedassault.dynamics.part.TrackUnit;
import com.wf.combinedassault.pack.CommonAssetsManager;
import com.wf.combinedassault.render.entity.vehicle.VehicleFrame;
import com.wf.combinedassault.render.gem.shard.ShardCloud;
import com.wf.combinedassault.render.gem.shard.ShardCut;
import com.wf.combinedassault.vehicle.data.BaseVehicleData;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.part.PartUnit;
import com.wf.combinedassault.vehicle.part.data.PartMount;
import com.wf.gemrender.asset.ModelCache;
import com.wf.gemrender.direct.DirectPass;
import com.wf.gemrender.direct.DirectRenderer;
import com.wf.gemrender.direct.DrawLook;
import com.wf.gemrender.direct.TextureSlots;
import com.wf.gemrender.gltf.GemRenderGltfModel;
import com.wf.gemrender.gltf.GltfMaterial;
import com.wf.gemrender.gltf.NodeTable;
import com.wf.gemrender.texture.Paint;
import com.wf.gemrender.texture.VariantUv;
import dev.engine_room.flywheel.api.material.Material;
import dev.engine_room.flywheel.api.material.Transparency;
import dev.engine_room.flywheel.lib.material.SimpleMaterial;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.regex.Pattern;

/**
 * A vehicle under construction, a pure function of progress 0..1: hull in plates ({@link ShardCut}), named nodes whole,
 * grey primer, then paint. Coordinates in and out: world axes, vehicle origin at 0. Render thread.
 */
@OnlyIn(Dist.CLIENT)
public final class VehicleAssembly {

    /** Lanes 0..3 = arms: bit 0 = the vehicle's right (-x), bit 1 = its rear (-z). */
    public static final int ARMS = 4;
    public static final int CRANE = 4;
    public static final int LANES = 5;

    public enum Work {
        MOVE, CARRY, WELD, SPRAY
    }

    /** {@code at}: tool contact (crane: lifting point); {@code normal}: from the work to the tool. */
    public record Job(int lane, Work work, Vector3f at, Vector3f normal) {
    }

    private enum Stage {
        CHASSIS(0.15f), RUNNING(0.13f), TRACKS(0.06f), ENGINE(0.07f), INTERIOR(0.09f), BODY(0.26f), OPENING(0.09f),
        ARMAMENT(0.11f), PAINT(0.13f);

        final float weight;

        Stage(float weight) {
            this.weight = weight;
        }
    }

    private static final Pattern RUNNING = Pattern.compile("wheel(?!house)|track|tire|tyre|roller|sprocket");
    private static final Pattern INTERIOR = Pattern.compile(
            "interior|seat|steer|dash|pedal|lever|handbrake|screen|cabin|cockpit|yoke|throttle");
    /** Interior nodes fitted in their own colours; the rest of the interior is primed with the hull. */
    private static final Pattern TRIM = Pattern.compile("seat|steer|dash|pedal|lever|handbrake|screen|yoke|throttle");
    private static final Pattern OPENING = Pattern.compile("door|hatch|tailgate|ramp|canopy");
    private static final Pattern ARMAMENT = Pattern.compile("turret|cannon|barrel|gun|^mg|_mg|mount|rotor|blade|wing");
    /** Own part inside a turret. */
    private static final Pattern FITTED = Pattern.compile("^(?!.*turret).*(cannon|gun|^mg|_mg|hatch)");

    /** Shares of one part's time: tool to the pickup, part to its place; the rest = weld. */
    private static final float FETCH = 0.16f;
    private static final float PLACED = 0.55f;
    /** Ticks one plate group should get at least. */
    private static final int UNIT_TICKS = 34;
    private static final int UNITS = 9;
    /** Hull height share built first, as the chassis. */
    private static final float LOW = 0.38f;
    private static final float SLICE = 0.1f;
    /** Share of a part's skin below its lifting point: aerials stick out above the hook. */
    private static final float SOLID = 0.9f;
    private static final int REVERSE = 0xFF8C8C8C;
    /** Progress an idle tool takes to its rest. */
    private static final float RETURN = 0.015f;
    private static final float GUN_GAP = 0.45f;
    private static final int SWEEPS = 7;

    private static final class Unit {
        final Stage stage;
        final List<Integer> shards = new ArrayList<>();
        final Vector3f centre = new Vector3f();
        final Vector3f normal = new Vector3f();
        final List<Vector3f> seam = new ArrayList<>();
        /** Centre -> contact along {@link #normal}. */
        float depth;
        float area;
        int lane;
        float start;
        float end;

        Unit(Stage stage) {
            this.stage = stage;
        }

        float time(float progress) {
            return (progress - start) / (end - start);
        }

        /** Extreme point along {@code normal}: tool contact. */
        Vector3f contact(Vector3f out) {
            return out.set(centre).fma(depth, normal);
        }
    }

    /** One lane's piece of work; {@code unit} null = spraying. {@code own} false = only welds another lane's part. */
    private record Event(@Nullable Unit unit, boolean own, float start, float end) {
    }

    private static final class Mount {
        final ModelCache.Handle<GemRenderGltfModel> model;
        final Matrix4f at;
        final @Nullable Unit unit;
        @Nullable CompletableFuture<ShardCut> cutting;
        /** Own primed copy: the model itself is shared with live vehicles. */
        @Nullable ShardCut primed;
        @Nullable ShardCloud cloud;

        Mount(ModelCache.Handle<GemRenderGltfModel> model, Matrix4f at, @Nullable Unit unit) {
            this.model = model;
            this.at = at;
            this.unit = unit;
        }
    }

    private final AbstractVehicle ghost;
    private final int ticks;
    private final Matrix4f frame = new Matrix4f();
    private final Vector3f[] pickups;
    private final Vector3f[] rests;

    private @Nullable GemRenderGltfModel gltf;
    private Matrix4f[] pose;
    private int[] rootOf;
    private @Nullable CompletableFuture<ShardCut[]> cutting;
    private Paint paint = Paint.NONE;
    private final Map<ResourceLocation, PrimerSheet> primers = new HashMap<>();
    private float[][] tops;
    /** {plates, primed plates, slices, primed slices}. */
    private ShardCut[] cuts;
    private ShardCloud[] clouds;
    private Executor background;
    private boolean ready;
    private boolean released;

    private final Map<Stage, float[]> windows = new EnumMap<>(Stage.class);
    private Unit[] unitOf;
    private boolean[] primedPlate;
    private boolean[] primedSlice;
    private final List<Unit> units = new ArrayList<>();
    private final List<List<Event>> lanes = new ArrayList<>();
    private final List<Mount> mounts = new ArrayList<>();
    private final Vector3f lo = new Vector3f(Float.MAX_VALUE);
    private final Vector3f hi = new Vector3f(-Float.MAX_VALUE);
    private float underside;
    private final Vector3f engine = new Vector3f();

    private final Matrix4f scratch = new Matrix4f();
    private final Vector3f v = new Vector3f();
    private final Vector3f w = new Vector3f();

    private VehicleAssembly(AbstractVehicle ghost, int ticks, Vector3f[] pickups, Vector3f[] rests) {
        this.ghost = ghost;
        this.ticks = ticks;
        Vec3 c = ghost.centerOffset;
        frame.translate((float) c.x, (float) c.y, (float) c.z).rotate(ghost.rotYXZ(1))
                .translate((float) -c.x, (float) -c.y, (float) -c.z);
        Matrix4f back = new Matrix4f(frame).invert();
        this.pickups = Arrays.stream(pickups).map(p -> back.transformPosition(new Vector3f(p))).toArray(Vector3f[]::new);
        this.rests = Arrays.stream(rests).map(p -> back.transformPosition(new Vector3f(p))).toArray(Vector3f[]::new);
    }

    /** Lane whose quadrant holds {@code at} (as the API's coordinates) for a vehicle facing {@code yaw}. */
    public static int arm(float yaw, Vector3f at) {
        Vector3f local = new Vector3f(at).rotateY(yaw * Mth.DEG_TO_RAD);
        return (local.x >= 0 ? 0 : 1) + (local.z >= 0 ? 0 : 2);
    }

    /**
     * @param origin  world, on the bed: suspension stands on what is there
     * @param ticks   the build takes: short => fewer, larger plate groups
     * @param pickups per lane, where parts come from; {@link #CRANE}: as high as its hook goes, loads travel there;
     *                {@code rests}: idle tool
     * @return null for an unknown vehicle
     */
    @SuppressWarnings("rawtypes")
    public static @Nullable VehicleAssembly open(ResourceLocation vehicle, ClientLevel level, Vec3 origin, float yaw, int ticks,
                                                 Vector3f[] pickups, Vector3f[] rests) {
        Optional<BaseVehicleData> data = CommonAssetsManager.vehicleDataManager().getVehicleData(vehicle);
        if (data.isEmpty()) {
            return null;
        }
        AbstractVehicle ghost = data.get().construct(level, origin, 0, yaw);
        ghost.setDisplayId(vehicle);
        ghost.initData();
        ghost.initDisplayData();
        return new VehicleAssembly(ghost, ticks, pickups, rests);
    }

    /** Advances loading; true once {@link #draw} and {@link #jobs} work. */
    public boolean ready(Executor background) {
        if (ready || released) {
            return ready;
        }
        this.background = background;
        if (cutting == null) {
            if (!(VehicleFrame.prepare(ghost, 1) instanceof GemRenderModelInstance gem)) {
                return false;
            }
            GemRenderGltfModel model = ((GemRenderVehicleModel) gem.model()).gltf();
            GemRenderModelInstance.Snapshot snapshot = gem.snapshot();
            if (model == null || snapshot == null) {
                return false;
            }
            gltf = model;
            paint = VehiclePaints.forVehicle(ghost, model);
            pose = Arrays.stream(snapshot.palette()).limit(model.jointCount()).map(Matrix4f::new).toArray(Matrix4f[]::new);
            rootOf = roots(model.layout().nodeTable(), pose.length);
            int[] whole = Arrays.stream(rootOf).map(r -> r + 1).toArray();
            Matrix4f[] rest = RestPalettes.of(model);
            cutting = CompletableFuture.supplyAsync(() -> {
                tops = ShardCut.tops(model, pose, rest);
                ShardCut plates = ShardCut.of(model, pose, rest, whole, null, 0, REVERSE);
                return plates == null ? null : new ShardCut[]{plates, null, ShardCut.slices(model, pose, rest, SLICE), null};
            }, background);
            return false;
        }
        if (!cutting.isDone()) {
            return false;
        }
        if (cuts == null) {
            cuts = cutting.join();
            if (cuts == null) {
                return false;
            }
            cuts[1] = cuts[0].reskinned(this::primed);
            cuts[3] = cuts[2].reskinned(this::primed);
            plan();
        }
        boolean uploaded = true;
        for (ShardCut cut : cuts) {
            uploaded &= ShardCloud.ready(cut);
        }
        if (uploaded) {
            clouds = Arrays.stream(cuts).map(ShardCloud::new).toArray(ShardCloud[]::new);
            ready = true;
        }
        return ready;
    }

    /** Not part of {@link #ready}: a mount whose model fails to load must not hold the vehicle back. */
    private void prime(Mount mount) {
        if (mount.cloud != null) {
            return;
        }
        if (mount.primed == null) {
            GemRenderGltfModel carried = mount.model.get();
            if (carried == null) {
                return;
            }
            if (mount.cutting == null) {
                Matrix4f[] rest = RestPalettes.of(carried);
                int[] whole = new int[carried.jointCount()];
                Arrays.fill(whole, 1);
                mount.cutting = CompletableFuture.supplyAsync(
                        () -> ShardCut.of(carried, rest, rest, whole, null, 0, REVERSE), background);
            }
            if (!mount.cutting.isDone() || mount.cutting.join() == null) {
                return;
            }
            mount.primed = mount.cutting.join().reskinned(this::primed);
        }
        if (ShardCloud.ready(mount.primed)) {
            mount.cloud = new ShardCloud(mount.primed);
        }
    }

    public void release() {
        if (released) {
            return;
        }
        released = true;
        ready = false;
        if (cuts != null) {
            for (ShardCut cut : cuts) {
                ShardCloud.release(cut);
            }
        }
        for (Mount mount : mounts) {
            if (mount.primed != null) {
                ShardCloud.release(mount.primed);
            }
        }
        primers.values().forEach(PrimerSheet::release);
        primers.clear();
    }

    private Material primed(Material material) {
        if (material.transparency() != Transparency.OPAQUE) {
            return material;
        }
        PrimerSheet sheet = primers.computeIfAbsent(material.texture(),
                t -> PrimerSheet.of(t, GltfMaterial.bands(material)));
        return SimpleMaterial.builderOf(material).texture(sheet.id).build();
    }

    // Plan

    /** Per joint: node its part hangs on, -1 = hull. */
    private static int[] roots(NodeTable table, int joints) {
        int[] parents = table.parentSlots();
        int[] out = new int[joints];
        for (int joint = 0; joint < joints; joint++) {
            out[joint] = -1;
            int fitted = -1, wheel = -1;
            for (int at = joint; at >= 0 && at < parents.length; at = parents[at]) {
                Stage stage = stage(table.nodeName(at));
                if (stage == null || parents[at] < 0) {
                    continue;
                }
                if (stage == Stage.RUNNING && wheel < 0) {
                    wheel = at;
                }
                if (FITTED.matcher(name(table, at)).find()) {
                    fitted = at;
                }
                out[joint] = at;
            }
            if (out[joint] >= 0) {
                Stage top = stage(table.nodeName(out[joint]));
                out[joint] = top == Stage.RUNNING ? wheel : top == Stage.ARMAMENT && fitted >= 0 ? fitted : out[joint];
            }
        }
        return out;
    }

    private static String name(NodeTable table, int slot) {
        String name = table.nodeName(slot);
        return name == null ? "" : name.toLowerCase(Locale.ROOT);
    }

    private static @Nullable Stage stage(@Nullable String raw) {
        String name = raw == null ? "" : raw.toLowerCase(Locale.ROOT);
        return INTERIOR.matcher(name).find() ? Stage.INTERIOR : ARMAMENT.matcher(name).find() ? Stage.ARMAMENT
                : RUNNING.matcher(name).find() ? Stage.RUNNING : OPENING.matcher(name).find() ? Stage.OPENING : null;
    }

    private void plan() {
        ShardCut cut = cuts[0];
        NodeTable table = gltf.layout().nodeTable();
        int n = cut.shards.length;
        unitOf = new Unit[n];
        primedPlate = new boolean[n];
        Map<Integer, Unit> named = new HashMap<>();
        Unit inside = new Unit(Stage.INTERIOR);
        List<Integer> hull = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            ShardCut.Shard shard = cut.shards[i];
            for (Vector3f p : List.of(new Vector3f(shard.centre()).sub(shard.extent() * 0.5f, shard.extent() * 0.5f, shard.extent() * 0.5f),
                    new Vector3f(shard.centre()).add(shard.extent() * 0.5f, shard.extent() * 0.5f, shard.extent() * 0.5f))) {
                if (rootOf[cut.joints[i]] < 0) {
                    lo.min(p);
                    hi.max(p);
                }
            }
        }
        for (int i = 0; i < n; i++) {
            int root = rootOf[cut.joints[i]];
            if (root < 0) {
                hull.add(i);
                primedPlate[i] = true;
                continue;
            }
            Stage stage = stage(table.nodeName(root));
            Unit unit = stage == Stage.INTERIOR ? inside : named.computeIfAbsent(root, r -> new Unit(stage));
            unit.shards.add(i);
            unitOf[i] = unit;
            primedPlate[i] = takesPrimer(table, stage, cut.joints[i]);
        }
        if (!inside.shards.isEmpty()) {
            named.put(-1, inside);
        }
        ShardCut sliced = cuts[2];
        primedSlice = new boolean[sliced.shards.length];
        for (int i = 0; i < primedSlice.length; i++) {
            int root = rootOf[sliced.joints[i]];
            Stage stage = root < 0 ? null : stage(table.nodeName(root));
            primedSlice[i] = takesPrimer(table, stage, sliced.joints[i]);
        }

        List<TrackUnit> tracks = tracks();
        float total = 0;
        for (Stage stage : Stage.values()) {
            boolean present = switch (stage) {
                case RUNNING, OPENING, ARMAMENT, INTERIOR -> named.values().stream().anyMatch(u -> u.stage == stage);
                case TRACKS -> !tracks.isEmpty();
                default -> true;
            };
            if (present) {
                windows.put(stage, new float[]{total, total += stage.weight});
            }
        }
        for (float[] window : windows.values()) {
            window[0] /= total;
            window[1] /= total;
        }

        named.values().forEach(unit -> {
            measure(unit);
            if (crane(unit)) {
                unit.normal.set(0, 1, 0);
                unit.depth = liftingHeight(unit) - unit.centre.y;
            }
        });
        units.addAll(named.values());
        float low = lo.y + (hi.y - lo.y) * LOW;
        plates(Stage.CHASSIS, hull.stream().filter(i -> cut.shards[i].centre().y < low).toList());
        plates(Stage.BODY, hull.stream().filter(i -> cut.shards[i].centre().y >= low).toList());
        underside = lo.y;
        engine();
        schedule();
        mounts(table);
    }

    private static boolean takesPrimer(NodeTable table, @Nullable Stage stage, int joint) {
        return stage != Stage.RUNNING && (stage != Stage.INTERIOR || !TRIM.matcher(name(table, joint)).find());
    }

    private List<TrackUnit> tracks() {
        return ghost.getPartUnits().stream().filter(TrackUnit.class::isInstance).map(TrackUnit.class::cast).toList();
    }

    private int laneOf(Vector3f at) {
        return (at.x >= 0 ? 0 : 1) + (at.z >= (lo.z + hi.z) * 0.5f ? 0 : 2);
    }

    /** Hull plates merged to what each arm has time for: smallest group into its nearest of like facing. */
    private void plates(Stage stage, List<Integer> of) {
        float[] window = windows.get(stage);
        int most = Mth.clamp(Math.round((window[1] - window[0]) * ticks / UNIT_TICKS), 1, UNITS);
        for (int lane = 0; lane < ARMS; lane++) {
            List<Unit> groups = new ArrayList<>();
            for (int i : of) {
                if (laneOf(cuts[0].shards[i].centre()) == lane) {
                    Unit unit = new Unit(stage);
                    unit.shards.add(i);
                    measure(unit);
                    groups.add(unit);
                }
            }
            while (groups.size() > most) {
                Unit small = groups.stream().min(Comparator.comparingDouble(u -> u.area)).orElseThrow();
                groups.remove(small);
                Unit near = groups.stream().min(Comparator.comparingDouble(u -> u.centre.distance(small.centre)
                        + (u.normal.dot(small.normal) < 0.5f ? 1.5f : 0))).orElseThrow();
                near.shards.addAll(small.shards);
                measure(near);
            }
            for (Unit unit : groups) {
                unit.lane = lane;
                unit.shards.forEach(i -> unitOf[i] = unit);
            }
            units.addAll(groups);
        }
    }

    private void measure(Unit unit) {
        ShardCut cut = cuts[0];
        unit.centre.zero();
        unit.normal.zero();
        unit.seam.clear();
        unit.area = 0;
        boolean plates = unit.stage == Stage.CHASSIS || unit.stage == Stage.BODY;
        Vector3f min = new Vector3f(Float.MAX_VALUE), max = new Vector3f(-Float.MAX_VALUE);
        for (int i : unit.shards) {
            ShardCut.Shard shard = cut.shards[i];
            unit.area += shard.area();
            unit.centre.fma(shard.area(), shard.centre());
            unit.normal.fma(shard.core() ? 0 : shard.area(), shard.normal());
            if (plates) {
                Vector3f side = new Vector3f(shard.normal().y, shard.normal().z, shard.normal().x);
                Vector3f up = new Vector3f(shard.normal()).cross(side);
                float r = shard.extent() * 0.62f;
                for (int k = 0; k < 4; k++) {
                    unit.seam.add(new Vector3f(shard.centre()).fma((k & 1) == 0 ? r : -r, side)
                            .fma((k & 2) == 0 ? r : -r, up));
                }
            } else {
                unit.seam.addAll(Arrays.asList(cut.sections[shard.section()].hull()));
            }
        }
        for (Vector3f p : unit.seam) {
            min.min(p);
            max.max(p);
        }
        unit.centre.div(Math.max(unit.area, 1e-6f));
        if (!plates) {
            min.add(max, unit.centre).mul(0.5f);
        }
        Vector3f middle = new Vector3f(lo).add(hi).mul(0.5f);
        Vector3f out = new Vector3f(unit.centre).sub(middle);
        out.div(Math.max(0.1f, hi.x - lo.x), Math.max(0.1f, hi.y - lo.y), Math.max(0.1f, hi.z - lo.z));
        if (unit.stage == Stage.RUNNING) {
            out.y = out.z = 0;
        }
        if (!plates || unit.normal.lengthSquared() < 1e-4f * unit.area * unit.area) {
            int axis = out.maxComponent();
            unit.normal.zero().setComponent(axis, out.get(axis) < 0 ? -1 : 1);
        }
        unit.normal.normalize();
        // An arm reaches from its own side, never from below.
        if (unit.normal.y < 0) {
            unit.normal.y = 0;
        }
        unit.normal.add(unit.centre.x >= middle.x ? 0.3f : -0.3f, 0.12f, 0).normalize();
        unit.depth = 0;
        for (Vector3f p : unit.seam) {
            unit.depth = Math.max(unit.depth, new Vector3f(p).sub(unit.centre).dot(unit.normal));
        }
        unit.depth = plates ? Math.min(unit.depth, 0.06f) : unit.depth;
        unit.lane = laneOf(unit.centre);
        // Weld where the arm can see it: the half of the outline on its side.
        unit.seam.removeIf(p -> new Vector3f(p).sub(unit.centre).dot(unit.normal) < (plates ? -0.25f : 0));
        if (unit.seam.isEmpty()) {
            unit.seam.add(unit.contact(new Vector3f()));
        }
        unit.seam.sort(Comparator.comparingDouble(p -> Math.atan2(p.y - unit.centre.y,
                Math.abs(unit.normal.x) > Math.abs(unit.normal.z) ? p.z - unit.centre.z : p.x - unit.centre.x)));
    }

    private float liftingHeight(Unit unit) {
        List<float[]> skin = new ArrayList<>();
        float area = 0;
        for (int joint : unit.shards.stream().mapToInt(i -> cuts[0].joints[i]).distinct().toArray()) {
            for (int i = 0; i < tops[joint].length; i += 2) {
                skin.add(new float[]{tops[joint][i], tops[joint][i + 1]});
                area += tops[joint][i + 1];
            }
        }
        skin.sort(Comparator.comparingDouble(t -> t[0]));
        float below = 0;
        for (float[] triangle : skin) {
            below += triangle[1];
            if (below >= area * SOLID) {
                return triangle[0];
            }
        }
        return unit.centre.y;
    }

    /** Hit geometry's engine, else over the front axle (tracked: rear). */
    private void engine() {
        VehicleHits hits = ghost.hits();
        if (hits != null) {
            List<HitModel.Node> nodes = hits.model().nodes();
            for (int i = 0; i < nodes.size(); i++) {
                if (nodes.get(i).kind() == ComponentKind.ENGINE) {
                    float[] b = nodes.get(i).bounds();
                    engine.set((b[0] + b[3]) * 0.5f, (b[1] + b[4]) * 0.5f, (b[2] + b[5]) * 0.5f);
                    if (engine.x > lo.x && engine.x < hi.x && engine.y > lo.y && engine.y < hi.y && engine.z > lo.z
                            && engine.z < hi.z) {
                        return;
                    }
                }
            }
        }
        float length = hi.z - lo.z;
        engine.set((lo.x + hi.x) * 0.5f, lo.y + (hi.y - lo.y) * 0.32f,
                windows.containsKey(Stage.TRACKS) ? lo.z + length * 0.2f : hi.z - length * 0.2f);
    }

    private void schedule() {
        for (int lane = 0; lane < LANES; lane++) {
            lanes.add(new ArrayList<>());
        }
        Unit block = new Unit(Stage.ENGINE);
        block.centre.set(engine);
        block.normal.set(0, 1, 0);
        block.depth = 0.45f;
        block.seam.add(new Vector3f(engine));
        units.add(block);
        for (Stage stage : windows.keySet()) {
            float[] window = windows.get(stage);
            if (stage == Stage.TRACKS || stage == Stage.PAINT) {
                continue;
            }
            for (int lane = 0; lane < LANES; lane++) {
                int at = lane;
                List<Unit> own = new ArrayList<>();
                for (Unit unit : units) {
                    if (unit.stage == stage && (crane(unit) ? CRANE : unit.lane) == at) {
                        own.add(unit);
                    }
                }
                // Turret before its gun: the part others hang on is the largest.
                own.sort(lane == CRANE ? Comparator.comparingDouble(u -> -u.area)
                        : Comparator.comparingDouble(u -> u.centre.y));
                float step = (window[1] - window[0]) / Math.max(1, own.size());
                for (int i = 0; i < own.size(); i++) {
                    Unit unit = own.get(i);
                    unit.start = window[0] + step * i;
                    unit.end = unit.start + step;
                    lanes.get(lane).add(new Event(unit, true, unit.start, unit.end));
                }
            }
            for (int lane = 0; lane < ARMS; lane++) {
                int arm = lane;
                if (lanes.get(lane).stream().noneMatch(e -> e.unit.stage == stage)) {
                    for (Event e : lanes.get(CRANE)) {
                        if (e.unit.stage == stage) {
                            lanes.get(arm).add(new Event(e.unit, false, Mth.lerp(PLACED, e.start, e.end), e.end));
                        }
                    }
                }
            }
        }
        for (int lane = 0; lane < ARMS; lane++) {
            float[] window = windows.get(Stage.PAINT);
            lanes.get(lane).add(new Event(null, true, window[0], window[1]));
        }
        lanes.forEach(l -> l.sort(Comparator.comparingDouble(Event::start)));
    }

    private boolean crane(Unit unit) {
        return unit.stage == Stage.INTERIOR || unit.stage == Stage.ENGINE
                || unit.stage == Stage.ARMAMENT && unit.area > 4;
    }

    private void mounts(NodeTable table) {
        for (PartUnit<?> part : ghost.getPartUnits()) {
            for (PartMount mount : part.getData().getMounts()) {
                int slot = table.slotOfName(mount.node());
                if (slot < 0 || slot >= pose.length || !mount.carriedBy(part)) {
                    continue;
                }
                int root = rootOf[slot];
                Unit unit = null;
                for (int i = 0; i < unitOf.length && unit == null && root >= 0; i++) {
                    unit = rootOf[cuts[0].joints[i]] == root ? unitOf[i] : null;
                }
                mounts.add(new Mount(GemRenderModelLoader.mount(mount.model()), pose[slot], unit));
            }
        }
    }

    // Motion

    private static float ease(float t) {
        t = Mth.clamp(t, 0, 1);
        return t * t * (3 - 2 * t);
    }

    /** Offset of a part from its place at {@code t} of its time. */
    private Vector3f offset(Unit unit, float t, Vector3f out) {
        float c = Mth.clamp((t - FETCH) / (PLACED - FETCH), 0, 1);
        if (c >= 1) {
            return out.zero();
        }
        Vector3f from = pickups[crane(unit) ? CRANE : unit.lane];
        out.set(from).sub(unit.centre);
        if (crane(unit)) {
            out.y -= unit.depth;
            out.mul(1 - ease(c / 0.5f), 1 - ease((c - 0.5f) / 0.5f), 1 - ease(c / 0.5f));
            return out;
        }
        float e = ease(c), way = 1 - e, bend = 3 * e * way * way;
        // Comes in along the normal: cubic with both inner points off the face.
        out.mul(way * way * way).fma(bend, new Vector3f(from).sub(unit.centre).mul(0.6f).add(0, 1.1f, 0));
        return out.fma(3 * e * e * way, new Vector3f(unit.normal).mul(1.1f));
    }

    private Matrix4f place(@Nullable Unit unit, float progress, Matrix4f out) {
        if (unit == null) {
            return out.identity();
        }
        float t = unit.time(progress);
        if (t <= FETCH) {
            return out.scaling(0);
        }
        if (t >= PLACED) {
            return out.identity();
        }
        offset(unit, t, v);
        float c = (t - FETCH) / (PLACED - FETCH);
        float turn = crane(unit) ? 0 : (1 - ease(c)) * (unit.lane % 2 == 0 ? 0.9f : -0.9f);
        return out.translation(unit.centre.x + v.x, unit.centre.y + v.y, unit.centre.z + v.z).rotateY(turn)
                .scale(ease(c / 0.14f)).translate(-unit.centre.x, -unit.centre.y, -unit.centre.z);
    }

    /** What every lane's tool is doing at {@code progress}; {@code out} cleared first. */
    public void jobs(float progress, List<Job> out) {
        out.clear();
        for (int lane = 0; lane < LANES; lane++) {
            Vector3f at = new Vector3f(), normal = new Vector3f();
            Work work = work(lane, progress, at, normal);
            out.add(new Job(lane, work, frame.transformPosition(at), frame.transformDirection(normal).normalize()));
        }
    }

    private Work work(int lane, float progress, Vector3f at, Vector3f normal) {
        List<Event> events = lanes.get(lane);
        Event before = null;
        for (Event event : events) {
            if (event.start > progress) {
                break;
            }
            before = event;
        }
        if (before != null && progress < before.end) {
            return active(lane, before, (progress - before.start) / (before.end - before.start), progress, at, normal);
        }
        rest(lane, at, normal);
        if (before != null) {
            Vector3f from = new Vector3f(), facing = new Vector3f();
            active(lane, before, 1, before.end, from, facing);
            float s = ease((progress - before.end) / RETURN);
            at.set(from.lerp(at, s));
            normal.set(facing.lerp(normal, s));
        }
        return Work.MOVE;
    }

    private void rest(int lane, Vector3f at, Vector3f normal) {
        at.set(rests[lane]);
        normal.set(0, 1, 0);
    }

    /** Where the tool was as {@code event} begins. */
    private void entry(int lane, Event event, Vector3f at, Vector3f normal) {
        int index = lanes.get(lane).indexOf(event);
        Event before = index > 0 ? lanes.get(lane).get(index - 1) : null;
        if (before == null) {
            rest(lane, at, normal);
            return;
        }
        Vector3f rest = new Vector3f(), up = new Vector3f();
        rest(lane, rest, up);
        active(lane, before, 1, before.end, at, normal);
        float s = ease((event.start - before.end) / RETURN);
        at.lerp(rest, s);
        normal.lerp(up, s);
    }

    private Work active(int lane, Event event, float t, float progress, Vector3f at, Vector3f normal) {
        if (event.unit == null) {
            return spray(lane, event, t, at, normal);
        }
        Unit unit = event.unit;
        if (lane == CRANE) {
            normal.set(0, 1, 0);
            if (t < FETCH) {
                entry(lane, event, at, normal);
                at.lerp(w.set(pickups[CRANE]), ease(t / FETCH));
                return Work.MOVE;
            }
            unit.contact(at).add(offset(unit, t, v));
            if (t > 0.8f) {
                at.y += (pickups[CRANE].y - at.y) * ease((t - 0.8f) / 0.2f);
                return Work.MOVE;
            }
            return Work.CARRY;
        }
        float weld = event.own ? (t - PLACED) / (1 - PLACED) : t;
        if (event.own && t < FETCH) {
            entry(lane, event, at, normal);
            float s = ease(t / FETCH);
            at.lerp(unit.contact(w).add(offset(unit, FETCH, v)), s);
            normal.lerp(unit.normal, s);
            return Work.MOVE;
        }
        normal.set(unit.normal);
        if (event.own && t < PLACED) {
            unit.contact(at).add(offset(unit, t, v));
            return Work.CARRY;
        }
        if (!event.own) {
            Vector3f best = null;
            for (Vector3f p : unit.seam) {
                float d = pickups[lane].distanceSquared(p);
                best = best == null || d < pickups[lane].distanceSquared(best) ? p : best;
            }
            normal.set(lane % 2 == 0 ? 1 : -1, 0.6f, 0).normalize();
            if (weld < 0.25f) {
                entry(lane, event, at, w);
                at.lerp(best, ease(weld / 0.25f));
                return Work.MOVE;
            }
            at.set(best).add(0, 0, 0.18f * Mth.sin(weld * 9));
            return Work.WELD;
        }
        float reach = ease(weld / 0.12f);
        float along = Mth.clamp((weld - 0.12f) / 0.88f, 0, 1) * Math.min(unit.seam.size() - 1, 5);
        int k = Math.min((int) along, unit.seam.size() - 1);
        at.set(unit.seam.get(k)).lerp(unit.seam.get(Math.min(k + 1, unit.seam.size() - 1)), ease((along - k) * 1.5f));
        if (reach < 1) {
            at.set(unit.contact(new Vector3f()).lerp(at, reach));
        }
        return reach < 1 ? Work.MOVE : Work.WELD;
    }

    private float swept(float t) {
        return Mth.clamp((t - 0.06f) / 0.88f, 0, 1);
    }

    private Work spray(int lane, Event event, float t, Vector3f at, Vector3f normal) {
        float side = lane % 2 == 0 ? 1 : -1, half = (hi.z - lo.z) * 0.5f, s = swept(t);
        float z = (lane < 2 ? hi.z : lo.z + half) - s * half;
        float wave = Mth.sin(s * SWEEPS * Mth.TWO_PI);
        float mid = (lo.y + hi.y) * 0.5f, reach = (hi.y - lo.y) * 0.5f;
        float lean = Math.max(0, wave) * 0.55f;
        w.set((side > 0 ? hi.x : lo.x) + side * (GUN_GAP - lean), mid + wave * reach + lean * 0.7f, z);
        Vector3f facing = new Vector3f(side, lean * 1.4f, 0).normalize();
        if (t < 0.06f || t > 0.94f) {
            Vector3f from = new Vector3f(w);
            if (t < 0.06f) {
                entry(lane, event, at, normal);
            } else {
                rest(lane, at, normal);
            }
            float e = ease(t < 0.06f ? t / 0.06f : (1 - t) / 0.06f);
            at.lerp(from, e);
            normal.lerp(facing, e);
            return Work.MOVE;
        }
        at.set(w);
        normal.set(facing);
        return Work.SPRAY;
    }

    // Drawing

    /** @param at world axes, vehicle origin -> pass space */
    public void draw(float progress, Matrix4f at, int light) {
        Matrix4f model = new Matrix4f(at).mul(frame);
        float[] window = windows.get(Stage.PAINT);
        boolean painting = progress >= window[0];
        ShardCut cut = cuts[painting ? 2 : 0];
        if (painting) {
            float s = swept((progress - window[0]) / (window[1] - window[0]));
            int sections = cut.sections.length;
            float half = sections * 0.5f;
            for (int primer = 0; primer < (s < 1 ? 2 : 1); primer++) {
                boolean grey = primer == 1;
                clouds[2 + primer].draw((i, out) -> {
                    float slice = cut.sections.length - 1 - cut.shards[i].section();
                    boolean painted = !primedSlice[i] || slice % half < s * half || s >= 1;
                    out.translation(cut.shards[i].centre());
                    if (painted == grey) {
                        out.scale(0);
                    }
                }, model, light, VariantUv.NONE, grey ? Paint.NONE : paint);
            }
        } else {
            for (int primer = 0; primer < 2; primer++) {
                boolean grey = primer == 1;
                clouds[primer].draw((i, out) -> {
                    if (primedPlate[i] != grey) {
                        out.scaling(0);
                    } else {
                        place(unitOf[i], progress, out).translate(cut.shards[i].centre());
                    }
                }, model, light, VariantUv.NONE, grey ? Paint.NONE : paint);
            }
        }
        for (Mount mount : mounts) {
            prime(mount);
            if (progress < (mount.unit == null ? window[0] : mount.unit.start)) {
                continue;
            }
            Matrix4f placed = new Matrix4f(model).mul(place(mount.unit, progress, scratch));
            if (mount.cloud == null || painted(mount.at.m32(), progress)) {
                draw(mount, placed, light);
            } else {
                mount.cloud.draw((i, out) -> out.translation(mount.primed.shards[i].centre()), placed.mul(mount.at), light,
                        VariantUv.NONE, Paint.NONE);
            }
        }
        float[] laying = windows.get(Stage.TRACKS);
        if (laying != null && progress > laying[0]) {
            PoseStack stack = new PoseStack();
            stack.last().pose().set(model);
            for (TrackUnit track : tracks()) {
                track.render(stack, light, 1, Mth.clamp((progress - laying[0]) / (laying[1] - laying[0]), 0, 1));
            }
        }
    }

    /** Spray guns have passed length {@code z}. */
    private boolean painted(float z, float progress) {
        float[] window = windows.get(Stage.PAINT);
        float s = swept((progress - window[0]) / (window[1] - window[0]));
        float along = Mth.clamp((hi.z - z) / (hi.z - lo.z), 0, 0.999f);
        return s >= 1 || progress >= window[0] && along % 0.5f < s * 0.5f;
    }

    private void draw(Mount mount, Matrix4f model, int light) {
        GemRenderGltfModel carried = mount.model.get();
        if (carried != null) {
            Matrix4f[] rest = RestPalettes.of(carried);
            DirectRenderer.submitPalette(carried, rest, null, model.mul(mount.at), light, OverlayTexture.NO_OVERLAY,
                    0xFFFFFFFF, DirectPass.LEVEL, VariantUv.NONE, TextureSlots.NONE, DrawLook.BODY,
                    carried.paintable() ? paint : Paint.NONE, carried.paintReference(), rest);
        }
    }

    /** Stand-in engine's centre and lift, until the body hides it; false = not there. */
    public boolean engine(float progress, Matrix4f out) {
        Unit block = lanes.get(CRANE).stream().map(Event::unit).filter(u -> u.stage == Stage.ENGINE).findFirst().orElseThrow();
        float[] body = windows.get(Stage.BODY);
        if (progress < block.start || progress >= body[1]) {
            return false;
        }
        place(block, progress, out).translate(engine);
        out.mulLocal(frame);
        return true;
    }

    /** Height of the hull's underside; it needs holding up while {@link #propped}. */
    public float underside() {
        return underside;
    }

    /** Half width, half length of the hull. */
    public float halfWidth() {
        return (hi.x - lo.x) * 0.5f;
    }

    public float halfLength() {
        return (hi.z - lo.z) * 0.5f;
    }

    /** 1 = stands up under the hull, 0 = sunk away once it is on its wheels. */
    public float propped(float progress) {
        float[] on = windows.getOrDefault(Stage.TRACKS, windows.get(Stage.RUNNING));
        return on == null ? 1 : 1 - ease((progress - on[1]) / 0.02f);
    }

    /** {@code 0xRRGGBB} of the paint mist. */
    public int paintColour() {
        return gltf.paintable() ? gltf.paintReference() : 0x7A7862;
    }
}
