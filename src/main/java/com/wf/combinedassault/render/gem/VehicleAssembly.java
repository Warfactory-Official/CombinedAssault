package com.wf.combinedassault.render.gem;

import com.mojang.blaze3d.vertex.PoseStack;
import com.wf.combinedassault.ballistics.component.ComponentKind;
import com.wf.combinedassault.ballistics.hit.HitModel;
import com.wf.combinedassault.ballistics.hit.VehicleHits;
import com.wf.combinedassault.dynamics.part.JointedLeg;
import com.wf.combinedassault.dynamics.part.LegBones;
import com.wf.combinedassault.dynamics.part.TrackUnit;
import com.wf.combinedassault.pack.CommonAssetsManager;
import com.wf.combinedassault.render.entity.vehicle.VehicleFrame;
import com.wf.combinedassault.render.gem.shard.ShardCloud;
import com.wf.combinedassault.render.gem.shard.ShardCut;
import com.wf.combinedassault.render.gem.shard.SkinTouch;
import com.wf.combinedassault.vehicle.OversizedVehicles;
import com.wf.combinedassault.vehicle.data.BaseVehicleData;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.entity.TrackedVehicle;
import com.wf.combinedassault.vehicle.entity.WheeledVehicle;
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
import com.wf.wflib.physics.api.CarrierDecks;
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
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.SequencedMap;
import java.util.Set;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;
import java.util.regex.Pattern;
import java.util.stream.Stream;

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
        MOVE, CARRY, WELD, SPRAY, BOLT
    }

    /** {@code at}: tool contact (crane: lifting point); {@code normal}: from the work to the tool. */
    public record Job(int lane, Work work, Vector3f at, Vector3f normal) {
    }

    /**
     * The factory's machinery, coordinates as {@link Job}.
     *
     * @param pickups   per lane, where parts come from; {@link #CRANE}: as high as its hook goes, loads travel there
     * @param rests     per lane, idle tool
     * @param shoulders per arm; its wrist gets {@code reach} from it, the contact is {@code tool} beyond the wrist
     * @param travel    per arm: its base slides from {@code shoulders} as far as this; 0 = bolted down
     * @param engines   size of the stand-in engine, blocks: wheeled, tracked
     */
    public record Rig(Vector3f[] pickups, Vector3f[] rests, Vector3f[] shoulders, Vector3f[] travel, float reach, float tool,
                      Vector3f[] engines) {

        /** Where the arm's shoulder stands for its wrist to be at {@code wrist}. */
        public Vector3f shoulder(int lane, Vector3f wrist) {
            Vector3f along = travel[lane], out = new Vector3f(shoulders[lane]);
            float square = along.lengthSquared();
            return square == 0 ? out : out.fma(Mth.clamp(new Vector3f(wrist).sub(out).dot(along) / square, 0, 1), along);
        }

        private Rig into(Matrix4f frame) {
            return new Rig(turned(pickups, frame), turned(rests, frame), turned(shoulders, frame),
                    Arrays.stream(travel).map(d -> frame.transformDirection(new Vector3f(d))).toArray(Vector3f[]::new), reach, tool, engines);
        }

        private static Vector3f[] turned(Vector3f[] points, Matrix4f by) {
            return Arrays.stream(points).map(p -> by.transformPosition(new Vector3f(p))).toArray(Vector3f[]::new);
        }
    }

    /** {@link #LEGS}: bones and feet of a {@link JointedLeg}, each whole. */
    public enum Stage {
        CHASSIS, LEGS, RUNNING, TRACKS, ENGINE, INTERIOR, BODY, OPENING, ARMAMENT, PAINT;

        private Work join() {
            return this == CHASSIS || this == BODY ? Work.WELD : Work.BOLT;
        }
    }

    /** Body's shift from its place, vehicle axes; feet stay planted. 0 while parts go on. */
    @FunctionalInterface
    public interface Sink {
        Vector3f at(float progress);
    }

    /**
     * How a kind of vehicle goes together.
     *
     * @param stages     in order, with their shares of the time; those the vehicle has nothing for are left out
     * @param holds      what carries the first parts, shares of the hull's box, each moved to the skin nearest to it;
     *                   null = a stand under each quarter
     * @param downwards  painted from the top down, not along the vehicle
     * @param transverse the engine lies across a bay wider than long
     */
    public record Scheme(SequencedMap<Stage, Float> stages, @Nullable List<Vector3f> holds, boolean downwards, boolean transverse,
                         @Nullable Sink sink) {

        /** @param stages {@link Stage}, share, ... */
        public static SequencedMap<Stage, Float> stages(Object... stages) {
            SequencedMap<Stage, Float> out = new LinkedHashMap<>();
            for (int i = 0; i < stages.length; i += 2) {
                out.put((Stage) stages[i], (Float) stages[i + 1]);
            }
            return out;
        }
    }

    public static final Scheme STANDARD = new Scheme(Scheme.stages(Stage.CHASSIS, 0.15f, Stage.RUNNING, 0.13f, Stage.TRACKS, 0.13f,
            Stage.ENGINE, 0.07f, Stage.INTERIOR, 0.09f, Stage.BODY, 0.26f, Stage.OPENING, 0.09f, Stage.ARMAMENT, 0.11f,
            Stage.PAINT, 0.13f), null, false, false, null);

    private static final Pattern RUNNING = Pattern.compile(
            "^(?!.*(spare|fifth)).*((?<!hand_?)wheel(?!house)|track|tire|tyre|roller|sprocket)");
    private static final Pattern INTERIOR = Pattern.compile(
            "interior|seat|steer|dash|pedal|lever|handbrake|screen|cabin|cockpit|yoke|throttle");
    /** Interior nodes fitted in their own colours; the rest of the interior is primed with the hull. */
    private static final Pattern TRIM = Pattern.compile("seat|steer|dash|pedal|lever|handbrake|screen|yoke|throttle");
    /** Interior part brought in on its own, from {@link #LARGE} m2 of skin. */
    private static final Pattern FURNITURE = Pattern.compile("^(?!.*gun).*(seat|dash)");
    private static final float LARGE = 1.5f;
    /** {@link Stage#INTERIOR} weight each step after the first adds. */
    private static final float INTERIOR_STEP = 0.045f;
    private static final float ARMAMENT_STEP = 0.03f;
    private static final float REACH = 0.35f;
    private static final Pattern BONNET = Pattern.compile("bonnet|hood");
    private static final Pattern OPENING = Pattern.compile("door|hatch|tailgate|ramp|canopy|bonnet|hood|spare|fifth");
    private static final Pattern ARMAMENT = Pattern.compile("turret|cannon|barrel|gun|^mg|_mg|mount|rotor|blade|wing|(?<!tri|bi)pod");
    private static final Pattern POD = Pattern.compile("(?<!tri|bi)pod");
    /** Own part inside a turret. */
    private static final Pattern FITTED = Pattern.compile("^(?!.*turret).*(cannon|gun|^mg|_mg|hatch|(?<!tri|bi)pod)");

    /** Most of one part's time: tool to the pickup, part to its place; the rest = weld. */
    private static final float FETCH = 0.16f;
    private static final float PLACED = 0.55f;
    /** Ticks the same take where there is time enough: arm, crane. */
    private static final int FETCHING = 50, CARRYING = 90, HOOKING = 80, HOISTING = 140;
    /** Crane after its lift: up and away; most of the part's time, ticks. */
    private static final float FREE = 0.2f;
    private static final int FREEING = 50;
    /** One weld: tool to the seam, bead, tool off it; ticks. Every {@link #LOOK}th one the arm stands back. */
    static final int REACHING = 24, BEAD = 42, LIFTING = 10, STITCH = REACHING + BEAD + LIFTING;
    private static final int LOOK = 5;
    private static final float CLEAR = 0.14f, BACK = 0.55f;
    /** Share in which a {@link #loose} plate comes on. */
    private static final float FITTING = 0.1f;
    /** Ticks one plate group should get at least. */
    private static final int UNIT_TICKS = 200;
    private static final int UNITS = 64;
    /** Most ticks one part takes; its arm goes over earlier seams for the rest, this many ticks each. */
    private static final int UNIT_MOST = 700, SEAMING = 350;
    /** Earlier parts it does that on, seam points of each. */
    private static final int LATEST = 8, POINTS = 4;
    /** Most ticks of the stages without plates to share out: in all, per part. */
    private static final int ENGINE_MOST = 1000, TRACKS_MOST = 1600, PART_MOST = 350;
    /** Hull height share built first, as the chassis. */
    private static final float LOW = 0.38f;
    /** Share of the hull's skin above its top: aerials. */
    private static final float WHIPS = 0.01f;
    private static final float SLICE = 0.1f;
    /** m2: smaller hull pieces go in with a neighbour. */
    private static final float CRUMB = 0.3f;
    /** Lowest skin this far above the bed stands on it. */
    private static final float FLOOR = 0.1f;
    private static final int WELDS = 6;
    /** Trolley's least distance to the shoulders; bridge's way on behind the pickup. */
    private static final float CRANE_SIDE = 0.8f;
    private static final float CRANE_END = 0.45f;
    /** Magnet's gap to a part with something higher beside the grip. */
    private static final float HOVER = 0.08f;
    /** Between grips tried for the crane. */
    private static final float GRIPS = 0.1f;
    /** Of an arm's reach kept back for the weld's sway. */
    private static final float SPARE = 0.2f;
    /** Blocks further from the best grip a block out of reach counts for; {@link #STRETCH}: reach above all. */
    private static final float PULL = 4;
    private static final float STRETCH = 1000;
    private static final float ENGINE_LEAST = 0.45f;
    private static final int REVERSE = 0xFF8C8C8C;
    /** Node with this share of a legged vehicle's skin, legs aside, is its hull whatever its name. */
    private static final float MOST = 0.5f;
    /** Most progress an idle tool takes to its rest, ticks; the same for the stands. */
    private static final float RETURN = 0.015f;
    private static final int RETURNING = 60;
    /** Paint: share of the stage to the start, ticks; ticks a sweep takes. */
    private static final float APPROACH = 0.06f;
    private static final int APPROACHING = 60, SWEEP = 100;
    private static final float GUN_GAP = 0.45f;
    private static final int SWEEPS = 7;

    private static final class Unit {
        Stage stage;
        final List<Integer> shards = new ArrayList<>();
        final Vector3f centre = new Vector3f();
        final Vector3f normal = new Vector3f();
        /** Where it is welded on. */
        final List<Vector3f> seam = new ArrayList<>();
        /** Tool contact, on its skin. */
        final Vector3f grip = new Vector3f();
        float area;
        boolean seat;
        boolean lifted;
        /** Crane: from where it was to the pickup, from there to over the grip. */
        CraneWay.Route fetch;
        CraneWay.Route way;
        int lane;
        float start;
        float end;
        /** Shares of its time: held by the tool, in its place, crane off it. */
        float held = FETCH;
        float placed = PLACED;
        float freed = 1 - FREE;

        Unit(Stage stage) {
            this.stage = stage;
        }

        float time(float progress) {
            return (progress - start) / (end - start);
        }

        void timed(float ticks) {
            held = Math.min(FETCH, (lifted ? HOOKING : FETCHING) / ticks);
            placed = held + Math.min(PLACED - FETCH, (lifted ? HOISTING : CARRYING) / ticks);
            freed = 1 - Math.min(FREE, FREEING / ticks);
        }
    }

    /** One lane's piece of work; {@code unit} null = spraying. {@code seam} = only joins there, a part it did not bring. */
    private record Event(@Nullable Unit unit, @Nullable List<Vector3f> seam, float start, float end) {
    }

    private static final class Mount {
        final ModelCache.Handle<GemRenderGltfModel> model;
        final Matrix4f at;
        final int joint;
        final @Nullable Unit unit;
        @Nullable CompletableFuture<ShardCut> cutting;
        /** Own primed copy: the model itself is shared with live vehicles. */
        @Nullable ShardCut primed;
        @Nullable ShardCloud cloud;

        Mount(ModelCache.Handle<GemRenderGltfModel> model, Matrix4f at, int joint, @Nullable Unit unit) {
            this.model = model;
            this.at = at;
            this.joint = joint;
            this.unit = unit;
        }
    }

    private final AbstractVehicle ghost;
    private final int ticks;
    private final float returning;
    private final Matrix4f frame = new Matrix4f();
    private final Rig rig;
    private final Scheme scheme;

    private @Nullable GemRenderGltfModel gltf;
    private Matrix4f[] pose;
    private int[] rootOf;
    private List<Leg> legs;
    private final Set<Integer> bodies = new HashSet<>();
    private @Nullable CompletableFuture<ShardCut[]> cutting;
    private Paint paint = Paint.NONE;
    private final Map<ResourceLocation, PrimerSheet> primers = new HashMap<>();
    private SkinTouch touch;
    private boolean[] built;
    /** What the crane has to get past: now, right after its last lift. */
    private CraneWay way;
    private CraneWay left;
    private @Nullable Unit lifted;
    /** After its last lift. */
    private CraneWay.Route park;
    private @Nullable VehicleHits hits;
    private List<TrackUnit> tracks;
    /** {plates, primed plates, slices, primed slices}. */
    private ShardCut[] cuts;
    private ShardCloud[] clouds;
    private Executor background;
    private boolean ready;
    private boolean released;

    private final SequencedMap<Stage, float[]> windows = new LinkedHashMap<>();
    private ShardCut plates;
    private Unit[] unitOf;
    private @Nullable Unit block;
    /** Per plate: comes on once its part is in place. */
    private boolean[] loose;
    /** Per plate: cuts through the engine; not there until the bonnet hides both. */
    private boolean[] through;
    private boolean[] primedPlate;
    private boolean[] primedSlice;
    private final List<Unit> units = new ArrayList<>();
    private final List<List<Event>> lanes = new ArrayList<>();
    private final List<Mount> mounts = new ArrayList<>();
    private final Vector3f lo = new Vector3f(Float.MAX_VALUE);
    private final Vector3f hi = new Vector3f(-Float.MAX_VALUE);
    /** Skin of all parts, heights. */
    private float lowest = Float.MAX_VALUE;
    private float highest = -Float.MAX_VALUE;
    /** Skin the first parts are held at. */
    private Vector3f[] stands = new Vector3f[ARMS];
    private final Vector3f engine = new Vector3f();
    private float engineScale;
    private boolean across;
    /** Over the engine bay; null = body plates close it. */
    private @Nullable Unit bonnet;

    private final Matrix4f scratch = new Matrix4f();
    private final Vector3f v = new Vector3f();
    private final Vector3f w = new Vector3f();

    private VehicleAssembly(AbstractVehicle ghost, int ticks, Rig rig, Scheme scheme) {
        this.ghost = ghost;
        this.ticks = ticks;
        returning = Math.min(RETURN, (float) RETURNING / ticks);
        this.scheme = scheme;
        Vec3 c = ghost.centerOffset;
        // Origin over the soles.
        double lift = ghost.getSuspensionUnits().stream().filter(JointedLeg.class::isInstance)
                .mapToDouble(leg -> -leg.restGround()).max().orElse(0);
        frame.translate((float) c.x, (float) (c.y + lift), (float) c.z).rotate(ghost.rotYXZ(1))
                .translate((float) -c.x, (float) -c.y, (float) -c.z);
        this.rig = rig.into(new Matrix4f(frame).invert());
    }

    /** Lane whose quadrant holds {@code at} (as the API's coordinates) for a vehicle facing {@code yaw}. */
    public static int arm(float yaw, Vector3f at) {
        Vector3f local = new Vector3f(at).rotateY(yaw * Mth.DEG_TO_RAD);
        return (local.x >= 0 ? 0 : 1) + (local.z >= 0 ? 0 : 2);
    }

    /**
     * @param origin  world, on the bed: suspension stands on what is there
     * @param ticks   the build takes: short => fewer, larger plate groups
     * @return null for an unknown vehicle
     */
    @SuppressWarnings("rawtypes")
    public static @Nullable VehicleAssembly open(ResourceLocation vehicle, ClientLevel level, Vec3 origin, float yaw, int ticks,
                                                 Rig rig, Scheme scheme) {
        Optional<BaseVehicleData> data = CommonAssetsManager.vehicleDataManager().getVehicleData(vehicle);
        if (data.isEmpty()) {
            return null;
        }
        AbstractVehicle ghost = data.get().construct(level, origin, 0, yaw);
        ghost.setDisplayId(vehicle);
        ghost.initData();
        ghost.initDisplayData();
        unlist(ghost);
        return new VehicleAssembly(ghost, ticks, rig, scheme);
    }

    /** Large hulls enter these by themselves: level queries for the finished vehicle would find the ghost. */
    static void unlist(AbstractVehicle ghost) {
        OversizedVehicles.setRegistered(ghost, false);
        CarrierDecks.unregister(ghost);
    }

    /** Advances loading; true once {@link #draw} and {@link #jobs} work. */
    public boolean ready(Executor background) {
        if (ready || released) {
            return ready;
        }
        this.background = background;
        if (cutting == null) {
            ghost.tickCount++;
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
            Matrix4f[] rest = RestPalettes.of(model);
            NodeTable table = model.layout().nodeTable();
            legs = ghost.getSuspensionUnits().stream().filter(JointedLeg.class::isInstance)
                    .map(leg -> new Leg((JointedLeg) leg, table, rest)).toList();
            rootOf = roots(table);
            for (int joint = 0; joint < pose.length; joint++) {
                if (rootOf[joint] >= 0 && stage(table, rootOf[joint]) == Stage.LEGS) {
                    pose[joint].set(rest[joint]);
                }
            }
            hits = ghost.hits();
            tracks = ghost.getPartUnits().stream().filter(TrackUnit.class::isInstance).map(TrackUnit.class::cast).toList();
            cutting = CompletableFuture.supplyAsync(() -> {
                ShardCut plates = ShardCut.parts(model, pose, rest, whole(), REVERSE);
                if (plates != null && !legs.isEmpty() && body(plates)) {
                    rootOf = roots(table);
                    plates = ShardCut.parts(model, pose, rest, whole(), REVERSE);
                }
                if (plates == null) {
                    return null;
                }
                ShardCut[] out = {plates, null, ShardCut.slices(model, pose, rest, SLICE, scheme.downwards ? 1 : 2), null};
                plan(plates, out[2]);
                return out;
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
            mounts(gltf.layout().nodeTable());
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
                        () -> ShardCut.parts(carried, rest, rest, whole, REVERSE), background);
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

    /** A leg in its rest pose. */
    private static final class Leg {
        /** Hip to ankle, then foot. */
        final int[] slots;
        final Matrix4f[] unposed;
        final LegBones bones;
        final Vector3f ankle;

        Leg(JointedLeg leg, NodeTable table, Matrix4f[] rest) {
            List<String> names = leg.boneNodes();
            int n = names.size();
            slots = new int[n + 1];
            unposed = new Matrix4f[n];
            Vector3f[] joints = new Vector3f[n + 1];
            Quaternionf[] rotations = new Quaternionf[n];
            for (int i = 0; i <= n; i++) {
                slots[i] = table.slotOfName(i < n ? names.get(i) : leg.footNode());
                joints[i] = rest[slots[i]].getTranslation(new Vector3f());
            }
            for (int i = 0; i < n; i++) {
                rotations[i] = rest[slots[i]].getNormalizedRotation(new Quaternionf());
                unposed[i] = new Matrix4f().translation(joints[i]).rotate(rotations[i]).invert();
            }
            ankle = joints[n];
            bones = LegBones.of(leg.footNode(), joints, rotations);
        }

        int part(int slot) {
            for (int i = 0; i < slots.length; i++) {
                if (slots[i] == slot) {
                    return i;
                }
            }
            return -1;
        }
    }

    /** Per part node: its shift with the body {@code by} off its place; absent = with the body. */
    private Map<Integer, Matrix4f> sunk(Vector3f by) {
        Map<Integer, Matrix4f> out = new HashMap<>();
        for (Leg leg : legs) {
            leg.bones.solve(new Vector3f(leg.ankle).sub(by), new Vector3f(0, 1, 0));
            for (int i = 0; i < leg.unposed.length; i++) {
                out.put(leg.slots[i], new Matrix4f().translation(by).translate(leg.bones.joint[i]).rotate(leg.bones.rotation[i])
                        .mul(leg.unposed[i]));
            }
            out.put(leg.slots[leg.unposed.length], new Matrix4f());
        }
        return out;
    }

    private int[] whole() {
        return Arrays.stream(rootOf).map(r -> r + 1).toArray();
    }

    /** Finds a named node that is the hull itself. */
    private boolean body(ShardCut cut) {
        NodeTable table = gltf.layout().nodeTable();
        Map<Integer, Float> areas = new HashMap<>();
        float all = 0;
        for (int i = 0; i < cut.shards.length; i++) {
            int root = rootOf[cut.joints[i]];
            if (root < 0 || stage(table, root) != Stage.LEGS) {
                all += cut.shards[i].area();
                areas.merge(root, cut.shards[i].area(), Float::sum);
            }
        }
        for (Map.Entry<Integer, Float> e : areas.entrySet()) {
            if (e.getKey() >= 0 && e.getValue() > MOST * all) {
                return bodies.add(e.getKey());
            }
        }
        return false;
    }

    /** Per joint: node its part hangs on, -1 = hull. */
    private int[] roots(NodeTable table) {
        int[] parents = table.parentSlots();
        int[] out = new int[pose.length];
        for (int joint = 0; joint < out.length; joint++) {
            out[joint] = -1;
            int fitted = -1, wheel = -1, pod = -1;
            for (int at = joint; at >= 0 && at < parents.length; at = parents[at]) {
                Stage stage = stage(table, at);
                if (stage == Stage.LEGS) {
                    out[joint] = at;
                    break;
                }
                if (stage == null || parents[at] < 0) {
                    continue;
                }
                if (stage == Stage.RUNNING && wheel < 0) {
                    wheel = at;
                }
                if (pod < 0 && POD.matcher(name(table, at)).find()) {
                    pod = at;
                }
                if (FITTED.matcher(name(table, at)).find()) {
                    fitted = at;
                }
                out[joint] = at;
            }
            if (out[joint] >= 0) {
                Stage top = stage(table, out[joint]);
                out[joint] = top == Stage.RUNNING ? wheel : top != Stage.ARMAMENT ? out[joint]
                        : pod >= 0 ? pod : fitted >= 0 ? fitted : out[joint];
            }
        }
        return out;
    }

    private static String name(NodeTable table, int slot) {
        String name = table.nodeName(slot);
        return name == null ? "" : name.toLowerCase(Locale.ROOT);
    }

    private @Nullable Stage stage(NodeTable table, int slot) {
        if (legs.stream().anyMatch(leg -> leg.part(slot) >= 0)) {
            return Stage.LEGS;
        }
        if (bodies.contains(slot)) {
            return null;
        }
        String name = name(table, slot);
        return INTERIOR.matcher(name).find() ? Stage.INTERIOR : ARMAMENT.matcher(name).find() ? Stage.ARMAMENT
                : RUNNING.matcher(name).find() ? Stage.RUNNING : OPENING.matcher(name).find() ? Stage.OPENING : null;
    }

    /** A hatch on a turret goes in after it. */
    private @Nullable Stage stageOf(NodeTable table, int root) {
        Stage stage = stage(table, root);
        if (stage == Stage.OPENING) {
            int[] parents = table.parentSlots();
            for (int at = parents[root]; at >= 0; at = parents[at]) {
                if (stage(table, at) == Stage.ARMAMENT) {
                    return Stage.ARMAMENT;
                }
            }
        }
        return stage;
    }

    private void plan(ShardCut cut, ShardCut sliced) {
        touch = cut.touch;
        plates = cut;
        NodeTable table = gltf.layout().nodeTable();
        int n = cut.shards.length;
        unitOf = new Unit[n];
        built = new boolean[n];
        loose = new boolean[n];
        through = new boolean[n];
        primedPlate = new boolean[n];
        Map<Integer, Unit> named = new HashMap<>();
        Map<Integer, Unit> inside = new HashMap<>();
        List<Integer> hull = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            for (Vector3f p : touch.points[i]) {
                lowest = Math.min(lowest, p.y);
                highest = Math.max(highest, p.y);
            }
            int root = rootOf[cut.joints[i]];
            if (root < 0) {
                hull.add(i);
                primedPlate[i] = true;
                for (Vector3f p : touch.points[i]) {
                    lo.min(p);
                    hi.max(p);
                }
                continue;
            }
            Stage stage = stageOf(table, root);
            Unit unit = (stage == Stage.INTERIOR ? inside : named).computeIfAbsent(root, r -> new Unit(stage));
            unit.shards.add(i);
            unitOf[i] = unit;
            primedPlate[i] = takesPrimer(table, stage, cut.joints[i]);
        }
        hi.y = roof(hull);
        for (Map.Entry<Integer, Unit> e : named.entrySet()) {
            if (BONNET.matcher(name(table, e.getKey())).find()) {
                bonnet = e.getValue();
            }
        }
        List<Unit> interior = furnish(table, inside);
        primedSlice = new boolean[sliced.shards.length];
        for (int i = 0; i < primedSlice.length; i++) {
            int root = rootOf[sliced.joints[i]];
            Stage stage = root < 0 ? null : stageOf(table, root);
            primedSlice[i] = takesPrimer(table, stage, sliced.joints[i]);
        }
        units.addAll(named.values());
        units.addAll(interior);
        units.forEach(this::settle);
        List<Unit> riders = units.stream().filter(this::stranded).toList();
        units.removeAll(riders);
        named.values().removeAll(riders);
        if (riders.contains(bonnet)) {
            bonnet = null;
        }

        boolean[] low = low(hull);
        boolean[] before = new boolean[n];
        for (int i = 0; i < n; i++) {
            before[i] = low[i] || unitOf[i] != null && unitOf[i].stage == Stage.RUNNING;
        }
        boolean[] whole = new boolean[n];
        List<Unit> bearers = bearers(hull, low);
        List<Unit> armament = named.values().stream().filter(u -> u.stage == Stage.ARMAMENT).toList();
        for (int i = 0; i < n; i++) {
            whole[i] = unitOf[i] == null || unitOf[i].stage != Stage.ARMAMENT;
        }
        boolean motorised = ghost instanceof WheeledVehicle || ghost instanceof TrackedVehicle || bay() != null;
        float total = 0;
        for (Stage stage : scheme.stages.keySet()) {
            boolean present = switch (stage) {
                case INTERIOR -> !interior.isEmpty();
                case LEGS, RUNNING, OPENING, ARMAMENT -> named.values().stream().anyMatch(u -> u.stage == stage);
                case TRACKS -> !tracks.isEmpty();
                case ENGINE -> motorised;
                default -> true;
            };
            if (present) {
                windows.put(stage, new float[]{total, total += scheme.stages.get(stage)
                        + (stage == Stage.INTERIOR ? INTERIOR_STEP * (rounds(interior, before, Set.of(), false).size() - 1)
                        : stage == Stage.ARMAMENT ? ARMAMENT_STEP * (rounds(armament, whole, Set.of(), false).size() - 1) : 0)});
            }
        }
        share(stage -> switch (stage) {
            case ENGINE -> ENGINE_MOST;
            case TRACKS -> TRACKS_MOST;
            case LEGS, RUNNING, OPENING -> PART_MOST * (int) named.values().stream().filter(u -> u.stage == stage).count();
            default -> Integer.MAX_VALUE;
        });
        for (Unit unit : units) {
            if (!windows.containsKey(unit.stage)) {
                throw new IllegalStateException(ghost.getDisplayId() + ": no " + unit.stage + " in the scheme");
            }
        }
        plates(Stage.CHASSIS, hull.stream().filter(i -> low[i]).toList());
        if (motorised) {
            engine(hull, low);
        }
        plates(Stage.BODY, hull.stream().filter(i -> !low[i] && !through[i]).toList());
        List<Unit> panels = units.stream().filter(u -> u.stage == Stage.BODY && stranded(u)).toList();
        units.removeAll(panels);
        Stream.concat(panels.stream(), riders.stream()).forEach(unit -> ride(unit, panels));
        bearers.forEach(unit -> unit.stage = Stage.BODY);
        schedule(stands(hull.stream().filter(i -> low[i]).toList()));
    }

    /** Weights to shares of the build, {@code most} ticks each; what that leaves over goes to the others. */
    private void share(ToIntFunction<Stage> most) {
        Map<Stage, Float> shares = new LinkedHashMap<>();
        Set<Stage> open = new HashSet<>(windows.keySet());
        float left = 1;
        while (true) {
            float weight = (float) open.stream().mapToDouble(stage -> windows.get(stage)[1] - windows.get(stage)[0]).sum(), each = left / weight;
            List<Stage> over = open.stream().filter(stage -> (windows.get(stage)[1] - windows.get(stage)[0]) * each * ticks > most.applyAsInt(stage)).toList();
            if (over.isEmpty()) {
                open.forEach(stage -> shares.put(stage, (windows.get(stage)[1] - windows.get(stage)[0]) * each));
                break;
            }
            for (Stage stage : over) {
                shares.put(stage, (float) most.applyAsInt(stage) / ticks);
                left -= shares.get(stage);
                open.remove(stage);
            }
        }
        float from = 0;
        for (Map.Entry<Stage, float[]> e : windows.entrySet()) {
            e.setValue(new float[]{from, from += shares.get(e.getKey())});
        }
        windows.lastEntry().getValue()[1] = 1;
    }

    /** Too high for the crane, and no arm gets to any of it. */
    private boolean stranded(Unit unit) {
        if (!unit.lifted || unit.grip.y <= rig.pickups[CRANE].y || regrip(unit, u -> !fouls(u)) || stretch(unit)) {
            return false;
        }
        hang(unit);
        return true;
    }

    /** Gives the part to an arm by whatever skin it gets to; false = none does. */
    private boolean stretch(Unit unit) {
        boolean hull = unit.stage == Stage.CHASSIS || unit.stage == Stage.BODY;
        if (hull) {
            tally(unit);
        }
        unit.lifted = arm(unit, new Vector3f(unit.normal), hull, STRETCH) > 0;
        return !unit.lifted;
    }

    /** Goes in on the hull part it touches most. */
    private void ride(Unit unit, List<Unit> riders) {
        Map<Unit, Integer> beside = new LinkedHashMap<>();
        for (int i : unit.shards) {
            for (int k : touch.near[i]) {
                if (unitOf[k] != null && unitOf[k].stage == Stage.BODY && !riders.contains(unitOf[k])) {
                    beside.merge(unitOf[k], 1, Integer::sum);
                }
            }
        }
        if (beside.isEmpty()) {
            units.add(unit);
            unit.stage = Stage.BODY;
            return;
        }
        Unit into = beside.entrySet().stream().max(Map.Entry.comparingByValue()).orElseThrow().getKey();
        into.shards.addAll(unit.shards);
        unit.shards.forEach(i -> unitOf[i] = into);
        settle(into, into.lane);
    }

    /** Upper hull next to nothing but armament: the pieces of that standing on the chassis. */
    private List<Unit> bearers(List<Integer> hull, boolean[] low) {
        Set<Unit> beside = new LinkedHashSet<>();
        for (int i : hull) {
            for (int k : low[i] ? new int[0] : touch.near[i]) {
                if (low[k] || unitOf[k] != null && unitOf[k].stage != Stage.ARMAMENT) {
                    return List.of();
                }
                if (unitOf[k] != null) {
                    beside.add(unitOf[k]);
                }
            }
        }
        return beside.stream().filter(unit -> holds(unit, low)).toList();
    }

    private float roof(List<Integer> hull) {
        float over = area(hull) * WHIPS;
        for (int i : hull.stream().sorted(Comparator.comparingDouble(i -> -top(i))).toList()) {
            over -= plates.shards[i].area();
            if (over < 0) {
                return top(i);
            }
        }
        return hi.y;
    }

    private float top(int shard) {
        float top = -Float.MAX_VALUE;
        for (Vector3f p : touch.points[shard]) {
            top = Math.max(top, p.y);
        }
        return top;
    }

    /** Hull shards built first: the lowest; a patch cut off from its own half goes with the other. */
    private boolean[] low(List<Integer> hull) {
        boolean[] low = new boolean[unitOf.length];
        float height = lo.y + (hi.y - lo.y) * LOW;
        for (int i : hull) {
            low[i] = plates.shards[i].centre().y < height;
        }
        for (int pass = 0; pass < 2; pass++) {
            boolean from = pass == 0;
            boolean[] seen = new boolean[low.length];
            for (int first : hull) {
                if (seen[first] || low[first] != from) {
                    continue;
                }
                List<Integer> patch = new ArrayList<>(List.of(first));
                seen[first] = true;
                float area = 0;
                boolean other = false;
                for (int at = 0; at < patch.size(); at++) {
                    area += plates.shards[patch.get(at)].area();
                    for (int k : touch.near[patch.get(at)]) {
                        if (unitOf[k] != null) {
                            continue;
                        }
                        if (low[k] != from) {
                            other = true;
                        } else if (!seen[k]) {
                            seen[k] = true;
                            patch.add(k);
                        }
                    }
                }
                if (other && area < LARGE) {
                    patch.forEach(i -> low[i] = !from);
                }
            }
        }
        // What only hangs on the body goes in with the body.
        List<List<Integer>> patches = new ArrayList<>();
        boolean[] seen = new boolean[low.length];
        for (int first : hull) {
            if (seen[first] || !low[first]) {
                continue;
            }
            List<Integer> patch = new ArrayList<>(List.of(first));
            seen[first] = true;
            for (int at = 0; at < patch.size(); at++) {
                for (int k : touch.joined[patch.get(at)]) {
                    if (unitOf[k] == null && low[k] && !seen[k]) {
                        seen[k] = true;
                        patch.add(k);
                    }
                }
            }
            patches.add(patch);
        }
        patches.sort(Comparator.comparingDouble(patch -> -patch.stream().mapToDouble(i -> plates.shards[i].area()).sum()));
        for (List<Integer> patch : patches.subList(Math.min(1, patches.size()), patches.size())) {
            if (patch.stream().anyMatch(i -> Arrays.stream(touch.near[i]).anyMatch(k -> unitOf[k] == null && !low[k]))) {
                patch.forEach(i -> low[i] = false);
            }
        }
        carriers(low);
        return low;
    }

    /** Adds to {@code low} the hull pieces between it and the running gear nothing else would hold. */
    private void carriers(boolean[] low) {
        boolean[] on = low.clone();
        List<Unit> left = new ArrayList<>(units.stream().filter(u -> u.stage == Stage.RUNNING).toList());
        while (!left.isEmpty()) {
            List<Unit> held = left.stream().filter(u -> holds(u, on)).toList();
            if (held.isEmpty()) {
                held = List.of(left.getFirst());
                for (int i : carrier(left.getFirst(), low)) {
                    low[i] = true;
                    on[i] = true;
                }
            }
            left.removeAll(held);
            held.forEach(u -> u.shards.forEach(i -> on[i] = true));
        }
    }

    /** Fewest hull pieces, each joined to the next, from {@code unit} to one in {@code low}; none => empty. */
    private List<Integer> carrier(Unit unit, boolean[] low) {
        Map<Integer, Integer> from = new HashMap<>();
        List<Integer> open = new ArrayList<>();
        for (int i : unit.shards) {
            for (int k : touch.near[i]) {
                if (unitOf[k] == null && from.putIfAbsent(k, -1) == null) {
                    open.add(k);
                }
            }
        }
        for (int at = 0; at < open.size(); at++) {
            int piece = open.get(at);
            for (int k : touch.joined[piece]) {
                if (low[k]) {
                    List<Integer> way = new ArrayList<>();
                    for (int i = piece; i >= 0; i = from.get(i)) {
                        way.add(i);
                    }
                    return way;
                }
                if (unitOf[k] == null && from.putIfAbsent(k, piece) == null) {
                    open.add(k);
                }
            }
        }
        return List.of();
    }

    /** A stand under each quarter, or the scheme's; returns the parts they hold. */
    private Set<Unit> stands(List<Integer> chassis) {
        Set<Unit> held = new HashSet<>();
        if (scheme.holds != null) {
            stands = new Vector3f[scheme.holds.size()];
            for (int k = 0; k < stands.length; k++) {
                Vector3f wish = new Vector3f(hi).sub(lo).mul(scheme.holds.get(k)).add(lo);
                Unit on = null;
                for (int i : chassis) {
                    for (Vector3f p : touch.points[i]) {
                        if (on == null || p.distanceSquared(wish) < stands[k].distanceSquared(wish)) {
                            stands[k] = p;
                            on = unitOf[i];
                        }
                    }
                }
                held.add(on);
            }
            return held;
        }
        Vector3f middle = new Vector3f(lo).add(hi).mul(0.5f);
        for (int lane = 0; lane < ARMS; lane++) {
            float x = middle.x + (lane % 2 == 0 ? 0.55f : -0.55f) * halfWidth(), z = middle.z + (lane < 2 ? 0.6f : -0.6f) * halfLength();
            float least = Float.MAX_VALUE;
            for (int i : chassis) {
                for (Vector3f p : touch.points[i]) {
                    float cost = (float) Math.hypot(p.x - x, p.z - z) + 2 * (p.y - lo.y);
                    if (cost < least) {
                        least = cost;
                        stands[lane] = p;
                    }
                }
            }
            Vector3f top = new Vector3f(stands[lane]);
            Unit on = null;
            for (int i : chassis) {
                for (Vector3f p : touch.points[i]) {
                    if (Math.hypot(p.x - top.x, p.z - top.z) < 0.16 && p.y <= stands[lane].y) {
                        stands[lane] = p;
                        on = unitOf[i];
                    }
                }
            }
            stands[lane] = new Vector3f(top.x, stands[lane].y, top.z);
            held.add(on);
        }
        return held;
    }

    /** Tub, then furniture; a small part rides with the nearest dash, the tub if none is within a hand's reach. */
    private List<Unit> furnish(NodeTable table, Map<Integer, Unit> roots) {
        Unit tub = new Unit(Stage.INTERIOR);
        List<Unit> large = new ArrayList<>(), small = new ArrayList<>();
        roots.forEach((root, unit) -> {
            tally(unit);
            String name = name(table, root);
            unit.seat = name.contains("seat");
            if (FURNITURE.matcher(name).find() && unit.area >= LARGE) {
                large.add(unit);
            } else if (TRIM.matcher(name).find()) {
                small.add(unit);
            } else {
                tub.shards.addAll(unit.shards);
            }
        });
        for (Unit unit : small) {
            large.stream().filter(u -> !u.seat && gap(u, unit) < REACH).min(Comparator.comparingDouble(u -> gap(u, unit)))
                    .orElse(tub).shards.addAll(unit.shards);
        }
        if (!tub.shards.isEmpty()) {
            large.add(0, tub);
        }
        large.forEach(unit -> unit.shards.forEach(i -> unitOf[i] = unit));
        return large;
    }

    /** Between the parts' boxes. */
    private float gap(Unit a, Unit b) {
        Vector3f[] p = box(a), q = box(b);
        return new Vector3f(p[0]).sub(q[1]).max(new Vector3f(q[0]).sub(p[1])).max(new Vector3f()).length();
    }

    private Vector3f[] box(Unit unit) {
        Vector3f min = new Vector3f(Float.MAX_VALUE), max = new Vector3f(-Float.MAX_VALUE);
        for (int i : unit.shards) {
            for (Vector3f p : touch.points[i]) {
                min.min(p);
                max.max(p);
            }
        }
        return new Vector3f[]{min, max};
    }

    private static boolean takesPrimer(NodeTable table, @Nullable Stage stage, int joint) {
        return stage != Stage.RUNNING && (stage != Stage.INTERIOR || !TRIM.matcher(name(table, joint)).find());
    }

    private int laneOf(Vector3f at) {
        return (at.x >= 0 ? 0 : 1) + (at.z >= (lo.z + hi.z) * 0.5f ? 0 : 2);
    }

    /** Hull plates merged to what each arm has time for: smallest group into one it touches, of like facing. */
    private void plates(Stage stage, List<Integer> of) {
        float[] window = windows.get(stage);
        int most = Mth.clamp(Math.round((window[1] - window[0]) * ticks / UNIT_TICKS), 1, UNITS);
        Set<Unit> groups = new LinkedHashSet<>();
        Set<Unit> alone = new HashSet<>();
        int[] own = new int[ARMS];
        for (int i : of) {
            Unit unit = new Unit(stage);
            unit.shards.add(i);
            tally(unit);
            unit.lane = laneOf(unit.centre);
            own[unit.lane]++;
            unitOf[i] = unit;
            groups.add(unit);
        }
        while (groups.size() > 1) {
            Unit small = groups.stream().filter(u -> !alone.contains(u) && (own[u.lane] > most || u.area < CRUMB))
                    .min(Comparator.comparingDouble(u -> u.area)).orElse(null);
            if (small == null) {
                break;
            }
            Set<Unit> beside = beside(small, touch.joined);
            if (beside.isEmpty() && small.area < CRUMB) {
                beside = beside(small, touch.near);
            }
            if (beside.isEmpty() && small.area >= CRUMB) {
                alone.add(small);
                continue;
            }
            Unit into = beside.isEmpty() ? nearest(small, groups) : beside.stream().min(Comparator.comparingDouble(u ->
                    u.centre.distance(small.centre) + (u.normal.dot(small.normal) < 0.5f * u.normal.length() * small.normal.length() ? 1.5f : 0)
                            + (u.lane == small.lane ? 0 : 3))).orElseThrow();
            groups.remove(small);
            own[small.lane]--;
            into.shards.addAll(small.shards);
            small.shards.forEach(i -> unitOf[i] = into);
            tally(into);
        }
        for (Unit unit : groups) {
            settle(unit, unit.lane);
        }
        units.addAll(groups);
    }

    private Set<Unit> beside(Unit unit, int[][] touching) {
        Set<Unit> out = new LinkedHashSet<>();
        for (int i : unit.shards) {
            for (int k : touching[i]) {
                if (unitOf[k] != null && unitOf[k] != unit && unitOf[k].stage == unit.stage) {
                    out.add(unitOf[k]);
                }
            }
        }
        return out;
    }

    /** Small pieces with a gap to the unit's main one: not carried through the air beside it. */
    private void loosen(Unit unit) {
        List<List<Integer>> clusters = new ArrayList<>();
        Set<Integer> left = new LinkedHashSet<>(unit.shards);
        while (!left.isEmpty()) {
            List<Integer> cluster = new ArrayList<>(List.of(left.iterator().next()));
            left.remove(cluster.get(0));
            for (int at = 0; at < cluster.size(); at++) {
                for (int k : touch.joined[cluster.get(at)]) {
                    if (left.remove(k)) {
                        cluster.add(k);
                    }
                }
            }
            clusters.add(cluster);
        }
        List<Integer> main = clusters.stream().max(Comparator.comparingDouble(this::area)).orElseThrow();
        for (List<Integer> cluster : clusters) {
            if (cluster != main && area(cluster) < CRUMB) {
                cluster.forEach(i -> loose[i] = true);
            }
        }
    }

    private float area(List<Integer> shards) {
        float area = 0;
        for (int i : shards) {
            area += plates.shards[i].area();
        }
        return area;
    }

    /** By skin, of the few nearest by centre. */
    private Unit nearest(Unit unit, Set<Unit> of) {
        return of.stream().filter(u -> u != unit).sorted(Comparator.comparingDouble(u -> u.centre.distance(unit.centre))).limit(6)
                .min(Comparator.comparingDouble(u -> skinGap(unit, u.shards))).orElseThrow();
    }

    private float skinGap(Unit unit, List<Integer> to) {
        float least = Float.MAX_VALUE;
        for (int i : unit.shards) {
            ShardCut.Shard a = plates.shards[i];
            for (int k : to) {
                ShardCut.Shard b = plates.shards[k];
                if (a.centre().distance(b.centre()) - a.extent() - b.extent() < least) {
                    least = Math.min(least, touch.gap(i, k));
                }
            }
        }
        return least;
    }

    /** Area, its centre, its facing (not of length 1). */
    private void tally(Unit unit) {
        unit.centre.zero();
        unit.normal.zero();
        unit.area = 0;
        for (int i : unit.shards) {
            ShardCut.Shard shard = plates.shards[i];
            unit.area += shard.area();
            unit.centre.fma(shard.area(), shard.centre());
            unit.normal.fma(shard.core() ? 0 : shard.area(), shard.normal());
        }
        unit.centre.div(Math.max(unit.area, 1e-6f));
    }

    private void settle(Unit unit) {
        settle(unit, -1);
    }

    /** Lane ({@code wish} unless only another one reaches), side it is worked from and grip, once its shards are known. */
    private void settle(Unit unit, int wish) {
        tally(unit);
        loosen(unit);
        unit.lifted = unit.stage == Stage.INTERIOR && !unit.seat || unit.stage == Stage.ARMAMENT && unit.area > 4;
        boolean hull = unit.stage == Stage.CHASSIS || unit.stage == Stage.BODY;
        if (!hull) {
            Vector3f[] box = box(unit);
            box[0].add(box[1], unit.centre).mul(0.5f);
        }
        unit.lane = wish < 0 ? laneOf(unit.centre) : wish;
        Vector3f facing = new Vector3f(unit.normal);
        if (unit.lifted) {
            hang(unit);
        }
        if (!unit.lifted || unit.grip.y > rig.pickups[CRANE].y) {
            unit.lifted = arm(unit, facing, hull, PULL) > 0 && unit.stage != Stage.RUNNING;
            if (unit.lifted) {
                hang(unit);
            }
        }
    }

    /** Lane and grip of the arm least short of the part. @return blocks it is short, 0 = holds it */
    private float arm(Unit unit, Vector3f facing, boolean hull, float pull) {
        float least = Float.MAX_VALUE;
        int best = unit.lane;
        for (int lane : new int[]{unit.lane, unit.lane ^ 2, unit.lane ^ 1, unit.lane ^ 3}) {
            unit.normal.set(facing);
            float beyond = grasp(unit, lane, hull, pull);
            if (beyond < least - 0.02f) {
                least = beyond;
                best = lane;
            }
            if (beyond <= 0) {
                break;
            }
        }
        unit.lane = best;
        unit.normal.set(facing);
        grasp(unit, best, hull, pull);
        return least;
    }

    /** From the crane, by its top. */
    private void hang(Unit unit) {
        unit.normal.set(0, 1, 0);
        Vector3f over = new Vector3f(unit.centre);
        float least = Float.MAX_VALUE;
        for (int i : carried(unit)) {
            for (Vector3f p : touch.points[i]) {
                float d = (float) Math.hypot(p.x - unit.centre.x, p.z - unit.centre.z);
                if (d < least) {
                    least = d;
                    over.set(p);
                }
            }
        }
        unit.grip.set(over.x, top(unit, over), over.z);
    }

    /** Highest skin the magnet meets over {@code at}: a part is lifted by that, not by an aerial beside it. */
    private float top(Unit unit, Vector3f at) {
        float top = -Float.MAX_VALUE;
        for (int i : carried(unit)) {
            for (Vector3f p : touch.points[i]) {
                if (Math.max(Math.abs(p.x - at.x), Math.abs(p.z - at.z)) < CraneWay.MAGNET) {
                    top = Math.max(top, p.y);
                }
            }
        }
        return top;
    }

    /** Where the crane may wait and take parts on: home, then the runway's other end, or next to them where something stands there. */
    private List<Vector3f> waits(CraneWay way) {
        Vector3f home = rig.pickups[CRANE], middle = middle();
        Vector3f far = new Vector3f(home.x, home.y, 2 * middle.z - home.z);
        return Stream.of(home, far).map(p -> way.straight(p, p) ? p : way.nearest(p)).filter(Objects::nonNull).toList();
    }

    /** Between the arms. */
    private Vector3f middle() {
        Vector3f middle = new Vector3f();
        Arrays.stream(rig.shoulders).forEach(middle::add);
        return middle.div(rig.shoulders.length);
    }

    /** The crane gets the part to its place, from the pickup whence it passes highest over what is there. */
    private boolean lifts(Unit unit) {
        float top = way.top(unit.grip);
        if (Math.max(top, unit.grip.y) > rig.pickups[CRANE].y || top > unit.grip.y + HOVER) {
            return false;
        }
        unit.grip.y = Math.max(unit.grip.y, top);
        float least = Float.MAX_VALUE;
        for (Vector3f at : waits(way)) {
            CraneWay.Route fetch = fetch(at), over = fetch == null ? null : way.way(at, unit.grip);
            float depth = over == null ? Float.MAX_VALUE
                    : way.depth(over, unit.shards.stream().map(i -> touch.points[i]).toList(), unit.grip);
            if (depth < least - HOVER) {
                least = depth;
                unit.fetch = fetch;
                unit.way = over;
            }
        }
        return least < Float.MAX_VALUE;
    }

    /** From where the last lift, or home, leaves the crane. */
    private CraneWay.@Nullable Route fetch(Vector3f to) {
        Vector3f from = lifted == null ? rig.pickups[CRANE] : lifted.grip;
        if (lifted == null && !way.straight(from, from)) {
            from = to;
        }
        CraneWay.Route out = left.way(from, to);
        return out == null ? null : out.dipping(way, rig.pickups[CRANE].y - rig.rests[CRANE].y);
    }

    /** Has the crane take the part where nothing is in its way, else gives it to an arm. */
    private void fit(Unit unit) {
        if (!fouls(unit) && lifts(unit)) {
            return;
        }
        if (!unit.shards.isEmpty()) {
            if (regrip(unit, u -> !fouls(u) && lifts(u)) || lifts(unit) || regrip(unit, this::lifts) || stretch(unit)) {
                return;
            }
            hang(unit);
        }
        // FIXME: out of reach for all machinery: straight through what is there.
        unit.fetch = CraneWay.Route.straight(lifted == null ? rig.pickups[CRANE] : lifted.grip, rig.pickups[CRANE], rig.pickups[CRANE].y);
        unit.way = CraneWay.Route.straight(rig.pickups[CRANE], unit.grip, rig.pickups[CRANE].y);
    }

    /** Another grip for the crane, nearest to the middle; none => as it was. */
    private boolean regrip(Unit unit, Predicate<Unit> fits) {
        Vector3f was = new Vector3f(unit.grip);
        Map<Long, Vector3f> columns = new HashMap<>();
        for (int i : carried(unit)) {
            for (Vector3f p : touch.points[i]) {
                columns.putIfAbsent((long) Math.floor(p.x / GRIPS) << 32 ^ (int) Math.floor(p.z / GRIPS), p);
            }
        }
        for (Vector3f p : columns.values().stream().sorted(Comparator.comparingDouble(p ->
                Math.hypot(p.x - unit.centre.x, p.z - unit.centre.z))).toList()) {
            unit.grip.set(p.x, top(unit, p), p.z);
            if (unit.grip.y <= rig.pickups[CRANE].y && fits.test(unit)) {
                return true;
            }
        }
        unit.grip.set(was);
        return false;
    }

    /** The part itself is in the crane's way while it hangs there. */
    private boolean fouls(Unit unit) {
        for (int i : unit.shards) {
            if (loose[i] ? CraneWay.over(touch.points[i], unit.grip) : CraneWay.fouls(touch.points[i], unit.grip)) {
                return true;
            }
        }
        return false;
    }

    private CraneWay with(CraneWay way, Unit unit) {
        CraneWay out = way.copy();
        unit.shards.forEach(i -> out.build(touch.points[i]));
        return out;
    }

    /** The crane gets away from the part it has put in place. */
    private boolean leaves(Unit unit, CraneWay way) {
        return way.top(unit.grip) <= unit.grip.y + HOVER && waits(way).stream().anyMatch(p -> way.way(unit.grip, p) != null);
    }

    /** {@code round} is in place; the crane goes on from there. */
    private void pass(List<Unit> round) {
        round.forEach(unit -> unit.shards.forEach(i -> way.build(touch.points[i])));
        round.stream().filter(VehicleAssembly::crane).forEach(unit -> {
            lifted = unit;
            left = way.copy();
        });
    }

    private List<Integer> carried(Unit unit) {
        return unit.shards.stream().filter(i -> !loose[i]).toList();
    }

    /** @return blocks the arm of {@code lane} is short of the grip, 0 = holds it */
    private float grasp(Unit unit, int lane, boolean hull, float pull) {
        Vector3f middle = new Vector3f(lo).add(hi).mul(0.5f);
        Vector3f out = new Vector3f(unit.centre).sub(middle);
        out.div(Math.max(0.1f, hi.x - lo.x), Math.max(0.1f, hi.y - lo.y), Math.max(0.1f, hi.z - lo.z));
        if (unit.stage == Stage.RUNNING) {
            out.y = out.z = 0;
        }
        if (!hull || unit.normal.lengthSquared() < 1e-4f * unit.area * unit.area) {
            int axis = out.maxComponent();
            unit.normal.zero().setComponent(axis, out.get(axis) < 0 ? -1 : 1);
        }
        unit.normal.normalize();
        // An arm reaches from its own side, never from below.
        if (unit.normal.y < 0) {
            unit.normal.y = 0;
        }
        if (unit.normal.x * (lane % 2 == 0 ? 1 : -1) < 0) {
            unit.normal.x = 0;
        }
        unit.normal.add(lane % 2 == 0 ? 0.3f : -0.3f, 0.12f, 0).normalize();
        float depth = 0;
        for (int i : unit.shards) {
            for (Vector3f p : touch.points[i]) {
                depth = Math.max(depth, new Vector3f(p).sub(unit.centre).dot(unit.normal));
            }
        }
        Vector3f aim = new Vector3f(unit.centre).fma(depth, unit.normal);
        float least = Float.MAX_VALUE;
        for (int i : carried(unit)) {
            for (Vector3f p : touch.points[i]) {
                float cost = p.distance(aim) + pull * Math.max(0, beyond(lane, p, unit.normal));
                if (cost < least) {
                    least = cost;
                    unit.grip.set(p);
                }
            }
        }
        return Math.max(0, beyond(lane, unit.grip, unit.normal));
    }

    /** Blocks {@code at} is out of the arm's reach; negative = within. */
    private float beyond(int lane, Vector3f at, Vector3f normal) {
        Vector3f wrist = new Vector3f(at).fma(rig.tool, normal);
        return wrist.distance(rig.shoulder(lane, wrist)) - rig.reach + SPARE;
    }

    /** Points of the part next to what is {@link #built}, a few far apart, in order round its middle; none => of all its skin. */
    private void seam(Unit unit) {
        List<Vector3f> at = new ArrayList<>(), all = new ArrayList<>();
        for (int i : unit.shards) {
            all.addAll(Arrays.asList(touch.points[i]));
            for (Vector3f p : touch.points[i]) {
                if (touch.touches(p, built)) {
                    at.add(p);
                }
            }
        }
        if (at.isEmpty()) {
            at = all;
        }
        // Weld where the arm can see it.
        List<Vector3f> seen = at.stream().filter(p -> new Vector3f(p).sub(unit.centre).dot(unit.normal) >= -0.1f).toList();
        if (!seen.isEmpty() && !crane(unit)) {
            at = seen;
        }
        if (!crane(unit)) {
            at = at.stream().filter(p -> beyond(unit.lane, p, unit.normal) <= 0).toList();
        }
        unit.seam.clear();
        if (at.isEmpty()) {
            unit.seam.add(unit.grip);
            return;
        }
        unit.seam.add(at.get(0));
        while (unit.seam.size() < Math.min(WELDS, at.size())) {
            unit.seam.add(at.stream().max(Comparator.comparingDouble(p ->
                    unit.seam.stream().mapToDouble(p::distanceSquared).min().orElseThrow())).orElseThrow());
        }
        unit.seam.sort(Comparator.comparingDouble(p -> Math.atan2(p.y - unit.centre.y,
                Math.abs(unit.normal.x) > Math.abs(unit.normal.z) ? p.z - unit.centre.z : p.x - unit.centre.x)));
    }

    /**
     * What goes on together, one part a lane: only what touches something in {@code there} or an earlier round, or stands
     * on the floor or a stand ({@code held}), and does not shut the crane in. Nothing does => the one nearest to what is there.
     *
     * @param planned false = only how many
     */
    private List<List<Unit>> rounds(List<Unit> of, boolean[] there, Set<Unit> held, boolean planned) {
        boolean[] on = there.clone();
        List<Unit> left = new ArrayList<>(of);
        List<List<Unit>> rounds = new ArrayList<>();
        while (!left.isEmpty()) {
            if (planned) {
                left.stream().filter(u -> crane(u) && (held.contains(u) || holds(u, on))).forEach(this::fit);
            }
            boolean fitting = left.stream().anyMatch(u -> !u.seat);
            List<Unit> round = new ArrayList<>();
            List<Unit> next = left.stream().filter(u -> !(u.seat && fitting) && (held.contains(u) || holds(u, on))).toList();
            Unit load = next.stream().filter(VehicleAssembly::crane).min(Comparator.comparingDouble(u -> -u.area)).orElse(null);
            CraneWay after = planned && load != null ? with(way, load) : null;
            if (after != null && !leaves(load, after)) {
                after = null;
            }
            for (int lane = 0; lane < ARMS; lane++) {
                int at = lane;
                for (Unit unit : next.stream().filter(u -> !crane(u) && u.lane == at).sorted(Comparator.comparingDouble(u -> u.centre.y)).toList()) {
                    CraneWay then = after == null ? null : with(after, unit);
                    if (then == null || leaves(load, then)) {
                        after = then;
                        round.add(unit);
                        break;
                    }
                }
            }
            if (load != null) {
                round.add(load);
            }
            if (round.isEmpty()) {
                List<Integer> to = java.util.stream.IntStream.range(0, on.length).filter(i -> on[i]).boxed().toList();
                Unit nearest = left.stream().min(Comparator.comparingDouble(u -> skinGap(u, to))).orElseThrow();
                if (planned && crane(nearest)) {
                    fit(nearest);
                }
                round.add(nearest);
            }
            if (planned) {
                pass(round);
            }
            left.removeAll(round);
            round.forEach(u -> u.shards.forEach(i -> on[i] = true));
            rounds.add(round);
        }
        return rounds;
    }

    private boolean holds(Unit unit, boolean[] on) {
        for (int i : unit.shards) {
            for (int k : touch.near[i]) {
                if (on[k]) {
                    return true;
                }
            }
            for (Vector3f p : touch.points[i]) {
                if (unit.stage != Stage.LEGS && p.y < FLOOR) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Hit geometry's engine bay. */
    private float @Nullable [] bay() {
        if (hits != null) {
            for (HitModel.Node node : hits.model().nodes()) {
                float[] b = node.bounds();
                if (node.kind() == ComponentKind.ENGINE && inside(b[0] + b[3], lo.x, hi.x) && inside(b[1] + b[4], lo.y, hi.y)
                        && inside(b[2] + b[5], lo.z, hi.z)) {
                    return b;
                }
            }
        }
        return null;
    }

    private static boolean inside(float twice, float from, float to) {
        return twice * 0.5f > from && twice * 0.5f < to;
    }

    /** In {@link #bay}, else over the front axle (tracked: rear): fills it, on what is below, under what closes it. */
    private void engine(List<Integer> hull, boolean[] low) {
        float width = hi.x - lo.x, height = hi.y - lo.y, length = hi.z - lo.z;
        Vector3f bay = new Vector3f(width * 0.45f, height * 0.4f, length * 0.25f);
        engine.set((lo.x + hi.x) * 0.5f, lo.y + height * 0.32f, tracks.isEmpty() ? hi.z - length * 0.2f : lo.z + length * 0.2f);
        float[] b = bay();
        if (b != null) {
            engine.set((b[0] + b[3]) * 0.5f, (b[1] + b[4]) * 0.5f, (b[2] + b[5]) * 0.5f);
            bay.set(b[3] - b[0], b[4] - b[1], b[5] - b[2]);
        }
        Vector3f size = new Vector3f(rig.engines[tracks.isEmpty() ? 0 : 1]);
        across = scheme.transverse && bay.x > bay.z;
        if (across) {
            size.set(size.z, size.y, size.x);
        }
        Vector3f fit = new Vector3f(bay).div(size);
        engineScale = Mth.clamp(fit.get(fit.minComponent()), across ? ENGINE_LEAST : 0.6f, 1.4f);
        float floor = -Float.MAX_VALUE;
        for (int i : hull) {
            for (Vector3f p : touch.points[i]) {
                if (p.y < engine.y && low[i] && over(p, size, 0.4f)) {
                    floor = Math.max(floor, p.y);
                }
            }
        }
        if (floor == -Float.MAX_VALUE) {
            floor = engine.y - size.y * engineScale * 0.5f;
        }
        float lid = hi.y;
        for (int i = 0; i < unitOf.length; i++) {
            if (unitOf[i] == null ? !low[i] : unitOf[i] == bonnet) {
                for (Vector3f p : touch.points[i]) {
                    if (p.y > floor + size.y * ENGINE_LEAST && over(p, size, 0.3f)) {
                        lid = Math.min(lid, p.y);
                    }
                }
            }
        }
        engineScale = Mth.clamp((lid - floor) / size.y, ENGINE_LEAST, engineScale);
        engine.y = floor + size.y * engineScale * 0.5f;
        for (int i : hull) {
            through[i] = bonnet != null && !low[i] && Arrays.stream(touch.points[i])
                    .anyMatch(p -> Math.abs(p.y - engine.y) < size.y * engineScale * 0.45f && over(p, size, 0.45f));
        }
    }

    private boolean over(Vector3f p, Vector3f size, float share) {
        return Math.abs(p.x - engine.x) < size.x * engineScale * share && Math.abs(p.z - engine.z) < size.z * engineScale * share;
    }

    private void schedule(Set<Unit> held) {
        for (int lane = 0; lane < LANES; lane++) {
            lanes.add(new ArrayList<>());
        }
        if (windows.containsKey(Stage.ENGINE)) {
            block = new Unit(Stage.ENGINE);
            block.lifted = true;
            block.centre.set(engine);
            block.normal.set(0, 1, 0);
            block.grip.set(engine).add(0, rig.engines[tracks.isEmpty() ? 0 : 1].y * engineScale * 0.5f, 0);
            block.seam.add(new Vector3f(engine));
        }
        Vector3f home = rig.pickups[CRANE], middle = middle();
        float side = Math.abs(rig.shoulders[0].x - middle.x) - CRANE_SIDE, end = Math.abs(home.z - middle.z) + CRANE_END;
        way = new CraneWay(home.y, new Vector3f(middle).sub(side, 0, end), new Vector3f(middle).add(side, 0, end));
        left = way;
        int[] gone = new int[ARMS];
        List<Unit> before = List.of();
        for (Stage stage : windows.keySet()) {
            float[] window = windows.get(stage);
            if (stage == Stage.PAINT || stage == Stage.TRACKS) {
                Unit band = stage == Stage.PAINT ? null : new Unit(stage);
                lanes.subList(0, ARMS).forEach(lane -> lane.add(new Event(band, null, window[0], window[1])));
                continue;
            }
            if (stage == Stage.ENGINE) {
                fit(block);
                pass(List.of(block));
            }
            List<List<Unit>> rounds = stage == Stage.ENGINE ? List.of(List.of(block))
                    : rounds(units.stream().filter(u -> u.stage == stage).toList(), built, stage == Stage.CHASSIS ? held : Set.of(), true);
            float step = (window[1] - window[0]) / Math.max(1, rounds.size()), most = Math.min(step, (float) UNIT_MOST / ticks);
            List<Unit> done = new ArrayList<>();
            for (int r = 0; r < rounds.size(); r++) {
                float start = window[0] + step * r;
                Unit load = null;
                Set<Integer> busy = new HashSet<>();
                for (Unit unit : rounds.get(r)) {
                    unit.start = start;
                    unit.end = start + most;
                    unit.timed(most * ticks);
                    if (stage != Stage.ENGINE) {
                        seam(unit);
                    }
                    load = crane(unit) ? unit : load;
                    int lane = crane(unit) ? CRANE : unit.lane;
                    busy.add(lane);
                    lanes.get(lane).add(new Event(unit, null, unit.start, unit.end));
                }
                rounds.get(r).forEach(unit -> unit.shards.forEach(i -> built[i] = true));
                for (int lane = 0; load != null && lane < ARMS; lane++) {
                    if (!busy.contains(lane) && beyond(lane, helped(load, lane), HELPING[lane % 2]) <= 0) {
                        lanes.get(lane).add(new Event(load, List.of(helped(load, lane)), Mth.lerp(load.placed, load.start, load.end), load.end));
                    }
                }
                if (stage != Stage.ENGINE) {
                    done.addAll(rounds.get(r));
                }
                List<Unit> there = done.isEmpty() ? before : done.subList(Math.max(0, done.size() - LATEST), done.size());
                for (int lane = 0; lane < ARMS; lane++) {
                    Event last = lanes.get(lane).isEmpty() ? null : lanes.get(lane).getLast();
                    gone[lane] = again(lane, there, last == null ? start : Math.max(start, last.end), start + step, gone[lane]);
                }
            }
            before = done.isEmpty() ? before : done;
        }
        park = waits(way).stream().map(this::fetch).filter(Objects::nonNull).findFirst()
                .orElseGet(() -> CraneWay.Route.straight(lifted == null ? home : lifted.grip, home, home.y));
    }

    /** An arm's spare time: joins parts already {@code there}, one after the other from the {@code next}th on; returns the one after. */
    private int again(int lane, List<Unit> there, float from, float to, int next) {
        Vector3f facing = HELPING[lane % 2];
        List<Map.Entry<Unit, List<Vector3f>>> reached = there.stream().map(unit -> Map.entry(unit, unit.seam.stream().filter(p -> beyond(lane, p, facing) <= 0)
                        .sorted(Comparator.comparingDouble(p -> rig.shoulder(lane, p).distanceSquared(p))).limit(POINTS)
                        .sorted(Comparator.comparingDouble(p -> p.z)).toList()))
                .filter(e -> !e.getValue().isEmpty()).toList();
        int count = reached.isEmpty() ? 0 : Math.round((to - from) * ticks / SEAMING);
        for (int i = 0; i < count; i++) {
            Map.Entry<Unit, List<Vector3f>> e = reached.get((next + i) % reached.size());
            lanes.get(lane).add(new Event(e.getKey(), e.getValue(), Mth.lerp((float) i / count, from, to), Mth.lerp((i + 1f) / count, from, to)));
        }
        return next + count;
    }

    private static boolean crane(Unit unit) {
        return unit.lifted;
    }

    private void mounts(NodeTable table) {
        for (PartUnit<?> part : ghost.getPartUnits()) {
            for (PartMount mount : part.getData().getMounts()) {
                int slot = table.slotOfName(mount.node());
                if (slot < 0 || slot >= pose.length || !mount.carriedBy(part)) {
                    continue;
                }
                int root = rootOf[slot];
                Vector3f at = pose[slot].getTranslation(new Vector3f());
                Unit unit = null;
                float least = Float.MAX_VALUE;
                for (int i = 0; i < unitOf.length; i++) {
                    if (rootOf[plates.joints[i]] == root) {
                        for (Vector3f p : touch.points[i]) {
                            if (p.distanceSquared(at) < least) {
                                least = p.distanceSquared(at);
                                unit = unitOf[i];
                            }
                        }
                    }
                }
                mounts.add(new Mount(GemRenderModelLoader.mount(mount.model()), pose[slot], slot, unit));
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
        float c = Mth.clamp((t - unit.held) / (unit.placed - unit.held), 0, 1);
        if (c >= 1) {
            return out.zero();
        }
        if (crane(unit)) {
            float up = (rig.pickups[CRANE].y - unit.grip.y) * (1 - ease((c - 0.5f) / 0.5f));
            unit.way.at(ease(c / 0.5f), out).sub(unit.grip);
            out.y = up;
            return out;
        }
        Vector3f from = rig.pickups[unit.lane];
        out.set(from).sub(unit.grip);
        float e = ease(c), way = 1 - e, bend = 3 * e * way * way;
        // Comes in along the normal: cubic with both inner points off the face.
        out.mul(way * way * way).fma(bend, new Vector3f(from).sub(unit.grip).mul(0.6f).add(0, 1.1f, 0));
        return out.fma(3 * e * e * way, new Vector3f(unit.normal).mul(1.1f));
    }

    private Matrix4f place(@Nullable Unit unit, float progress, Matrix4f out) {
        if (unit == null) {
            return out.identity();
        }
        float t = unit.time(progress);
        if (t <= unit.held) {
            return out.scaling(0);
        }
        if (t >= unit.placed) {
            return out.identity();
        }
        return carried(unit, t, out);
    }

    private Matrix4f carried(Unit unit, float t, Matrix4f out) {
        offset(unit, t, v);
        return out.translation(unit.grip.x + v.x, unit.grip.y + v.y, unit.grip.z + v.z).rotateY(turn(unit, t))
                .scale(ease((t - unit.held) / (unit.placed - unit.held) / 0.14f)).translate(-unit.grip.x, -unit.grip.y, -unit.grip.z);
    }

    private static float turn(Unit unit, float t) {
        return unit.normal.y == 1 ? 0 : (1 - ease((t - unit.held) / (unit.placed - unit.held))) * (unit.lane % 2 == 0 ? 0.9f : -0.9f);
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
        if (lane == CRANE && (before == null || progress >= before.end)) {
            normal.set(0, 1, 0);
            waiting(before, progress, 0, at);
            return Work.MOVE;
        }
        if (before != null && progress < before.end) {
            return active(lane, before, (progress - before.start) / (before.end - before.start), progress, at, normal);
        }
        rest(lane, at, normal);
        if (before != null) {
            Vector3f from = new Vector3f(), facing = new Vector3f();
            active(lane, before, 1, before.end, from, facing);
            float s = ease((progress - before.end) / returning);
            at.set(from.lerp(at, s));
            normal.set(facing.lerp(normal, s));
        }
        return Work.MOVE;
    }

    /** The crane between lifts, on its way to the pickup of the next or parked; {@code on}: share it has done of the rest of that way. */
    private void waiting(@Nullable Event before, float progress, float on, Vector3f at) {
        List<Event> events = lanes.get(CRANE);
        int next = before == null ? 0 : events.indexOf(before) + 1;
        CraneWay.Route route = next < events.size() ? events.get(next).unit.fetch : park;
        float gone = before != null ? ease((progress - before.end) / returning) : next < events.size() ? 0 : 1;
        route.at(gone + (1 - gone) * on, at);
        at.y -= route.dip() * (before == null ? 1 : gone) * (1 - on);
    }

    private void rest(int lane, Vector3f at, Vector3f normal) {
        at.set(rig.rests[lane]);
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
        float s = ease((event.start - before.end) / returning);
        at.lerp(rest, s);
        normal.lerp(up, s);
    }

    private Work active(int lane, Event event, float t, float progress, Vector3f at, Vector3f normal) {
        if (event.unit == null) {
            return spray(lane, event, t, at, normal);
        }
        Unit unit = event.unit;
        if (unit.stage == Stage.TRACKS) {
            return band(lane, event, t, at, normal);
        }
        if (lane == CRANE) {
            normal.set(0, 1, 0);
            if (t < unit.held) {
                int index = lanes.get(lane).indexOf(event);
                waiting(index == 0 ? null : lanes.get(lane).get(index - 1), event.start, ease(t / unit.held), at);
                return Work.MOVE;
            }
            at.set(unit.grip).add(offset(unit, t, v));
            if (t > unit.freed) {
                at.y += (rig.pickups[CRANE].y - at.y) * ease((t - unit.freed) / (1 - unit.freed));
                return Work.MOVE;
            }
            return Work.CARRY;
        }
        float length = (event.end - event.start) * ticks;
        if (event.seam != null) {
            normal.set(HELPING[lane % 2]);
            Vector3f best = event.seam.getFirst();
            float come = Math.min(0.25f, FETCHING / length);
            if (t < come) {
                entry(lane, event, at, w);
                at.lerp(best, ease(t / come)).fma(AWAY * Mth.sin(t / come * Mth.PI), normal);
                normal.set(w.lerp(normal, ease(t / come)));
                return Work.MOVE;
            }
            return stitch(event.seam, best, (t - come) * length, (1 - come) * length, at, normal, unit.stage.join());
        }
        if (t < unit.held) {
            entry(lane, event, at, normal);
            float s = ease(t / unit.held);
            at.lerp(carried(unit, unit.held, scratch).transformPosition(w.set(unit.grip)), s);
            normal.lerp(w.set(unit.normal).rotateY(turn(unit, unit.held)), s);
            return Work.MOVE;
        }
        normal.set(unit.normal);
        if (t < unit.placed) {
            carried(unit, t, scratch).transformPosition(at.set(unit.grip));
            normal.rotateY(turn(unit, t));
            return Work.CARRY;
        }
        return stitch(unit.seam, unit.grip, (t - unit.placed) * length, (1 - unit.placed) * length, at, normal, unit.stage.join());
    }

    /**
     * Bead by bead along {@code seam}, there and back as long as there is time.
     *
     * @param from tool as it begins
     * @param t    ticks into it, {@code all} of them
     */
    static Work stitch(List<Vector3f> seam, Vector3f from, float t, float all, Vector3f at, Vector3f normal) {
        return stitch(seam, from, t, all, at, normal, Work.WELD);
    }

    /** @param join {@link Work#WELD}, or {@link Work#BOLT}: tool held still */
    static Work stitch(List<Vector3f> seam, Vector3f from, float t, float all, Vector3f at, Vector3f normal, Work join) {
        float half = join == Work.WELD ? 0.06f : 0;
        int beads = Math.max(1, Math.round(all / STITCH));
        float bead = all / beads, scale = bead / STITCH;
        int k = Math.min((int) (t / bead), beads - 1);
        float s = (t - k * bead) / scale;
        Vector3f to = bead(seam, k), last = k == 0 ? from : bead(seam, k - 1);
        float along = (k % 2 == 0 ? 2 : -2) * half * Mth.clamp((s - REACHING) / BEAD - 0.5f, -0.5f, 0.5f);
        Vector3f side = new Vector3f(normal).cross(0, 1, 0);
        boolean across = side.lengthSquared() > 1e-3f;
        side.set(across ? side.normalize() : side.set(1, 0, 0));
        if (s < REACHING) {
            float off = k == 0 ? 0 : lifted(k - 1);
            float over = Mth.lerp(ease(s / REACHING), off, 0) + 0.1f * Mth.sin(s / REACHING * Mth.PI);
            float left = k == 0 ? 0 : k % 2 == 0 ? -half : half;
            at.set(last).fma(left, side).lerp(new Vector3f(to).fma(along, side), ease(s / REACHING)).fma(over, normal);
            return Work.MOVE;
        }
        at.set(to).fma(along, side);
        if (s < REACHING + BEAD) {
            return join;
        }
        at.fma(lifted(k) * ease((s - REACHING - BEAD) / LIFTING), normal);
        return Work.MOVE;
    }

    private static float lifted(int bead) {
        return bead % LOOK == LOOK - 1 ? BACK : CLEAR;
    }

    private static Vector3f bead(List<Vector3f> seam, int k) {
        int n = seam.size();
        int at = n == 1 ? 0 : k % (2 * n - 2);
        return seam.get(at < n ? at : 2 * n - 2 - at);
    }

    /** Side an arm welds another lane's part from: left, right. */
    private static final Vector3f[] HELPING = {new Vector3f(1, 0.6f, 0).normalize(), new Vector3f(-1, 0.6f, 0).normalize()};

    /** Off the vehicle on the way there. */
    private static final float AWAY = 0.5f;

    /** Point of the seam next to the arm. */
    private Vector3f helped(Unit unit, int lane) {
        return unit.seam.stream().min(Comparator.comparingDouble(p -> rig.shoulder(lane, p).distanceSquared(p))).orElseThrow();
    }

    /** Share of the track laid at {@code t} of its time; the rest = closing it. */
    private static float laid(float t) {
        return Mth.clamp((t - 0.06f) / 0.8f, 0, 1);
    }

    /** Each side's two arms hand the track's leading end over at half length; the rear one closes it. */
    private Work band(int lane, Event event, float t, Vector3f at, Vector3f normal) {
        float side = lane % 2 == 0 ? 1 : -1, end = lane < 2 ? 1 : -1, middle = (lo.z + hi.z) * 0.5f;
        Vector3f head = new Vector3f();
        if (tracks.stream().noneMatch(track -> track.layingEnd(side > 0, laid(t), 1, head))) {
            rest(lane, at, normal);
            return Work.MOVE;
        }
        float own = ease((end * (head.z - middle) + 0.4f) / 0.8f);
        Vector3f aside = new Vector3f(head.x + side * 0.7f, lo.y + (hi.y - lo.y) * 0.6f, middle + end * halfLength() * 0.5f);
        Vector3f facing = new Vector3f(side, 0.15f, 0).normalize();
        aside.lerp(head, own);
        if (t < 0.06f) {
            entry(lane, event, at, normal);
            at.lerp(aside, ease(t / 0.06f));
            normal.lerp(facing, ease(t / 0.06f));
            return Work.MOVE;
        }
        at.set(aside);
        normal.set(facing);
        return own < 0.5f ? Work.MOVE : laid(t) < 1 ? Work.CARRY : event.unit.stage.join();
    }

    private float approach() {
        float[] window = windows.get(Stage.PAINT);
        return Math.min(APPROACH, APPROACHING / ((window[1] - window[0]) * ticks));
    }

    private int sweeps() {
        float[] window = windows.get(Stage.PAINT);
        return Math.max(SWEEPS, Math.round((window[1] - window[0]) * ticks / SWEEP));
    }

    private float swept(float t) {
        return Mth.clamp((t - approach()) / (1 - 2 * approach()), 0, 1);
    }

    private Work spray(int lane, Event event, float t, Vector3f at, Vector3f normal) {
        float side = lane % 2 == 0 ? 1 : -1, half = (hi.z - lo.z) * 0.5f, s = swept(t);
        float z = (lane < 2 ? hi.z : lo.z + half) - s * half;
        float wave = Mth.sin(s * sweeps() * Mth.TWO_PI);
        float mid = (lo.y + hi.y) * 0.5f, reach = (hi.y - lo.y) * 0.5f;
        float lean = Math.max(0, wave) * 0.55f;
        w.set((side > 0 ? hi.x : lo.x) + side * (GUN_GAP - lean), mid + wave * reach + lean * 0.7f, z);
        if (scheme.downwards) {
            lean = 0;
            w.set((side > 0 ? hi.x : lo.x) + side * GUN_GAP, Mth.lerp(s, highest, lowest),
                    (lo.z + hi.z + (lane < 2 ? half : -half)) * 0.5f + wave * half * 0.5f);
        }
        Vector3f facing = new Vector3f(side, lean * 1.4f, 0).normalize();
        if (t < approach()) {
            Vector3f from = new Vector3f(w);
            entry(lane, event, at, normal);
            at.lerp(from, ease(t / approach()));
            normal.lerp(facing, ease(t / approach()));
            return Work.MOVE;
        }
        at.set(w);
        normal.set(facing);
        // Too far up or down: sprays from further away.
        Vector3f wrist = w.fma(rig.tool, facing), shoulder = rig.shoulder(lane, wrist);
        float over = wrist.distance(shoulder) - rig.reach;
        if (over > 0) {
            at.fma(over / wrist.distance(shoulder), new Vector3f(shoulder).sub(wrist));
        }
        return s < 1 ? Work.SPRAY : Work.MOVE;
    }

    // Drawing

    private void sink(Map<Integer, Matrix4f> sunk, Vector3f by, int joint, Matrix4f out) {
        Matrix4f own = sunk.get(rootOf[joint]);
        if (own == null) {
            out.translateLocal(by);
        } else {
            out.mulLocal(own);
        }
    }

    /** @param at world axes, vehicle origin -> pass space */
    public void draw(float progress, Matrix4f at, int light) {
        Vector3f by = scheme.sink == null ? new Vector3f() : scheme.sink.at(progress);
        boolean sinks = by.lengthSquared() > 0;
        Map<Integer, Matrix4f> sunk = sinks ? sunk(by) : Map.of();
        Matrix4f model = new Matrix4f(at).mul(frame);
        float[] window = windows.get(Stage.PAINT);
        boolean painting = progress >= window[0];
        ShardCut cut = cuts[painting ? 2 : 0];
        if (painting) {
            float s = swept((progress - window[0]) / (window[1] - window[0]));
            int sections = cut.sections.length;
            float half = scheme.downwards ? sections : sections * 0.5f;
            for (int primer = 0; primer < (s < 1 ? 2 : 1); primer++) {
                boolean grey = primer == 1;
                clouds[2 + primer].draw((i, out) -> {
                    float slice = cut.sections.length - 1 - cut.shards[i].section();
                    boolean painted = !primedSlice[i] || slice % half < s * half || s >= 1;
                    out.translation(cut.shards[i].centre());
                    if (painted == grey) {
                        out.scale(0);
                    } else if (sinks) {
                        sink(sunk, by, cut.joints[i], out);
                    }
                }, model, light, VariantUv.NONE, grey ? Paint.NONE : paint);
            }
        } else {
            for (int primer = 0; primer < 2; primer++) {
                boolean grey = primer == 1;
                clouds[primer].draw((i, out) -> {
                    if (primedPlate[i] != grey || through[i] && progress < bonnet.end) {
                        out.scaling(0);
                    } else {
                        place(unitOf[i], progress, out).translate(cut.shards[i].centre());
                        if (loose[i]) {
                            out.scale(ease((unitOf[i].time(progress) - unitOf[i].placed) / FITTING));
                        }
                        if (sinks) {
                            sink(sunk, by, cut.joints[i], out);
                        }
                    }
                }, model, light, VariantUv.NONE, grey ? Paint.NONE : paint);
            }
        }
        for (Mount mount : mounts) {
            prime(mount);
            if (progress < (mount.unit == null ? window[0] : mount.unit.start)) {
                continue;
            }
            place(mount.unit, progress, scratch);
            if (sinks) {
                sink(sunk, by, mount.joint, scratch);
            }
            Matrix4f placed = new Matrix4f(model).mul(scratch);
            if (mount.cloud == null || painted(mount.at, progress)) {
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
            for (TrackUnit track : tracks) {
                track.render(stack, light, 1, laid((progress - laying[0]) / (laying[1] - laying[0])));
            }
        }
    }

    /** Spray guns have passed it. */
    private boolean painted(Matrix4f at, float progress) {
        float[] window = windows.get(Stage.PAINT);
        float s = swept((progress - window[0]) / (window[1] - window[0]));
        if (s >= 1 || progress < window[0]) {
            return s >= 1;
        }
        if (scheme.downwards) {
            return highest - at.m31() < s * (highest - lowest);
        }
        float along = Mth.clamp((hi.z - at.m32()) / (hi.z - lo.z), 0, 0.999f);
        return along % 0.5f < s * 0.5f;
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

    /** Stand-in engine about its centre, until bonnet or body hides it; false = not there. */
    public boolean engine(float progress, Matrix4f out) {
        if (block == null || progress < block.start || progress >= (bonnet == null ? windows.get(Stage.BODY)[1] : bonnet.end)) {
            return false;
        }
        place(block, progress, out).translate(engine).rotateY(across ? Mth.HALF_PI : 0).scale(engineScale);
        out.mulLocal(frame);
        return true;
    }

    public boolean tracked() {
        return !tracks.isEmpty();
    }

    /** Skin the hull is held at while {@link #propped}. */
    public List<Vector3f> stands() {
        return Arrays.stream(stands).map(p -> frame.transformPosition(new Vector3f(p))).toList();
    }

    private float halfWidth() {
        return (hi.x - lo.x) * 0.5f;
    }

    private float halfLength() {
        return (hi.z - lo.z) * 0.5f;
    }

    /** 1 = stands up under the hull, 0 = sunk away once it is on its wheels or legs. */
    public float propped(float progress) {
        double on = Stream.of(Stage.RUNNING, Stage.TRACKS, Stage.LEGS).map(windows::get).filter(Objects::nonNull)
                .mapToDouble(window -> window[1]).max().orElse(1);
        return 1 - ease((progress - (float) on) / Math.min(0.02f, (float) RETURNING / ticks));
    }
}
