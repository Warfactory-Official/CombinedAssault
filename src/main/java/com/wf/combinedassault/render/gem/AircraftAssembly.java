package com.wf.combinedassault.render.gem;

import com.wf.combinedassault.pack.CommonAssetsManager;
import com.wf.combinedassault.render.entity.vehicle.VehicleFrame;
import com.wf.combinedassault.render.gem.AircraftPlan.Part;
import com.wf.combinedassault.render.gem.VehicleAssembly.Work;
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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

/**
 * An aircraft under construction, a pure function of progress 0..1, and the overhead {@link Bridge}s building it.
 * Machinery in the axes of the {@link Shop} it was opened with. Render thread.
 */
@OnlyIn(Dist.CLIENT)
public final class AircraftAssembly {

    /**
     * Bridges on rails along the aircraft, each with an arm to the left, one to the right and a hoist.
     *
     * @param lo      right rail; height parts are handed over at; aft end of the rails
     * @param hi      left rail; height of the rails; front end
     * @param from    aft end of the parts carts' way
     * @param to      its front end
     * @param mouth   shoulders at most this far from the middle for work beyond the ends of the rails
     * @param reach   shoulder to wrist
     * @param tool    wrist to contact
     * @param hang    shoulder at its highest, below the rails
     * @param hook    lifting point at its highest, below the rails
     * @param flown   no rails: a bridge = one drone at the hook, one at each tool; loads come off the ground beside the aircraft
     */
    public record Shop(Vector3f lo, Vector3f hi, float from, float to, int bridges, float mouth, float reach, float tool, float hang, float hook,
                       boolean flown) {

        /** Open ground around an aircraft of this size. */
        static Shop around(Vector3f lo, Vector3f hi, int crews) {
            float side = Math.max(hi.x, -lo.x) + CLEAR;
            return new Shop(new Vector3f(-side, STACK, lo.z), new Vector3f(side, hi.y + CEILING, hi.z), lo.z + 1, hi.z - 1, crews, side, 1000, 0.65f,
                    0.5f, 1.5f, true);
        }

        public Shop moved(Vector3f by) {
            return new Shop(new Vector3f(lo).add(by), new Vector3f(hi).add(by), from + by.z, to + by.z, bridges, mouth, reach, tool, hang, hook, flown);
        }

        /** Distance of the rail from the aircraft's middle; 0 left, 1 right. */
        float rail(int side) {
            return side == 0 ? hi.x : -lo.x;
        }

        float cart(float z) {
            return Math.clamp(z, from, to);
        }
    }

    /** {@code at}: tool contact; {@code normal}: from the work to the tool. */
    public record Arm(Vector3f shoulder, Vector3f at, Vector3f normal, Work work) {

        private Arm moved(Vector3f by) {
            return new Arm(new Vector3f(shoulder).add(by), new Vector3f(at).add(by), normal, work);
        }

        private Arm to(Arm next, float s) {
            return new Arm(new Vector3f(shoulder).lerp(next.shoulder, s), new Vector3f(at).lerp(next.at, s),
                    new Vector3f(normal).lerp(next.normal, s).normalize(), Work.MOVE);
        }
    }

    /**
     * @param z    along the rails
     * @param cart both parts carts, along the rails
     * @param arms left, right
     * @param hook lifting point
     * @param loaded a section hangs from it
     */
    public record Bridge(float z, float cart, Arm[] arms, Vector3f hook, boolean loaded) {

        private Bridge moved(Vector3f by) {
            return new Bridge(z + by.z, cart + by.z, new Arm[]{arms[0].moved(by), arms[1].moved(by)}, new Vector3f(hook).add(by), loaded);
        }

        /** On the way to {@code next}, {@code s} 0..1. */
        public Bridge to(Bridge next, float s) {
            return new Bridge(Mth.lerp(s, z, next.z), Mth.lerp(s, cart, next.cart), new Arm[]{arms[0].to(next.arms[0], s), arms[1].to(next.arms[1], s)},
                    new Vector3f(hook).lerp(next.hook, s), false);
        }
    }

    private static final int REVERSE = 0xFF8C8C8C;
    /** {@link Shop#flown}: loads beside the wing tips, airspace above the aircraft; blocks. */
    public static final float CLEAR = 2, CEILING = 3;
    /** Small loads are taken at this height. */
    private static final float STACK = 1.1f;
    /** Thickness of a slice painted at once: least, share of the length. */
    private static final float SLICE = 0.1f, SLICES = 1 / 200f;

    private static final class Mount {
        final ModelCache.Handle<GemRenderGltfModel> model;
        final Matrix4f at;
        final Part part;
        @Nullable CompletableFuture<ShardCut> cutting;
        /** Own primed copy: the model itself is shared with live vehicles. */
        @Nullable ShardCut primed;
        @Nullable ShardCloud cloud;

        Mount(ModelCache.Handle<GemRenderGltfModel> model, Matrix4f at, Part part) {
            this.model = model;
            this.at = at;
            this.part = part;
        }
    }

    private record Prepared(AircraftPlan plan, AircraftPlan.Nodes nodes, ShardCut plates, ShardCut slices) {
    }

    private final AbstractVehicle ghost;
    private final int ticks;
    /** Vehicle axes: +x left, +z nose. */
    private @Nullable Shop shop;
    private final int crews;
    private final Vector3f aside;
    private final Matrix4f frame = new Matrix4f();

    private @Nullable GemRenderGltfModel gltf;
    private Matrix4f[] pose;
    private Paint paint = Paint.NONE;
    private @Nullable CompletableFuture<Prepared> preparing;
    private Executor background;
    private @Nullable Prepared prepared;
    private AircraftPlan plan;
    private AircraftMotion motion;
    /** {plates, primed plates, slices, primed slices}. */
    private ShardCut[] cuts;
    private ShardCloud[] clouds;
    private final Map<ResourceLocation, PrimerSheet> primers = new HashMap<>();
    private final List<Mount> mounts = new ArrayList<>();
    private Matrix4f[] placed;
    private boolean ready;
    private boolean released;

    private AircraftAssembly(AbstractVehicle ghost, int ticks, @Nullable Shop hall, int crews, Vector3f middle) {
        this.ghost = ghost;
        this.ticks = ticks;
        this.crews = crews;
        Vec3 c = ghost.centerOffset;
        frame.translate((float) c.x, (float) c.y, (float) c.z).rotate(ghost.rotYXZ(1)).translate((float) -c.x, (float) -c.y, (float) -c.z);
        aside = frame.invert(new Matrix4f()).transformPosition(new Vector3f(middle)).negate();
        shop = hall == null ? null : hall.moved(new Vector3f(aside).negate());
    }

    /**
     * @param origin world, on the floor
     * @param ticks  the build takes: short => fewer, larger parts
     * @param hall   relative to {@code middle}, its z along {@code yaw}
     * @param middle of the hall's floor, world axes from {@code origin}
     * @return null for an unknown vehicle
     */
    public static @Nullable AircraftAssembly open(ResourceLocation vehicle, ClientLevel level, Vec3 origin, float yaw, int ticks,
                                                  Shop hall, Vector3f middle) {
        AbstractVehicle ghost = ghost(vehicle, level, origin, yaw);
        return ghost == null ? null : new AircraftAssembly(ghost, ticks, hall, hall.bridges, middle);
    }

    /** Built by drones in the open; {@link #bridges} relative to {@code origin}, one per crew. */
    public static @Nullable AircraftAssembly flown(ResourceLocation vehicle, ClientLevel level, Vec3 origin, float yaw, int ticks, int crews) {
        AbstractVehicle ghost = ghost(vehicle, level, origin, yaw);
        return ghost == null ? null : new AircraftAssembly(ghost, ticks, null, crews, new Vector3f());
    }

    @SuppressWarnings("rawtypes")
    private static @Nullable AbstractVehicle ghost(ResourceLocation vehicle, ClientLevel level, Vec3 origin, float yaw) {
        Optional<BaseVehicleData> data = CommonAssetsManager.vehicleDataManager().getVehicleData(vehicle);
        if (data.isEmpty()) {
            return null;
        }
        AbstractVehicle ghost = data.get().construct(level, origin, 0, yaw);
        ghost.setDisplayId(vehicle);
        ghost.initData();
        ghost.initDisplayData();
        VehicleAssembly.unlist(ghost);
        return ghost;
    }

    /** Machinery at rest, axes of {@code hall}; every build starts from it. */
    public static Bridge[] idle(Shop hall) {
        return AircraftMotion.idle(hall);
    }

    /** Advances loading; true once the rest works. */
    public boolean ready(Executor background) {
        if (ready || released) {
            return ready;
        }
        this.background = background;
        if (preparing == null) {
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
            preparing = CompletableFuture.supplyAsync(() -> prepare(model, rest), background);
            return false;
        }
        if (!preparing.isDone()) {
            return false;
        }
        if (prepared == null) {
            prepared = preparing.join();
            if (prepared == null) {
                return false;
            }
            plan = prepared.plan;
            shop = plan.shop;
            motion = new AircraftMotion(plan);
            placed = plan.parts.stream().map(p -> new Matrix4f()).toArray(Matrix4f[]::new);
            cuts = new ShardCut[]{prepared.plates, prepared.plates.reskinned(this::primed), prepared.slices, prepared.slices.reskinned(this::primed)};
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

    private @Nullable Prepared prepare(GemRenderGltfModel model, Matrix4f[] rest) {
        AircraftPlan.Nodes nodes = AircraftPlan.Nodes.of(model, pose);
        ShardCut plates = ShardCut.parts(model, pose, rest, nodes.whole(), REVERSE);
        if (plates == null) {
            return null;
        }
        AircraftPlan plan = AircraftPlan.of(plates, nodes, shop != null ? shop : around(plates), ticks);
        float slice = Math.max(SLICE, (plan.hi.z - plan.lo.z) * SLICES);
        return new Prepared(plan, nodes, plates, ShardCut.slices(model, pose, rest, slice, 2));
    }

    private Shop around(ShardCut plates) {
        Vector3f lo = new Vector3f(Float.MAX_VALUE), hi = new Vector3f(-Float.MAX_VALUE);
        for (Vector3f[] plate : plates.touch.points) {
            for (Vector3f p : plate) {
                lo.min(p);
                hi.max(p);
            }
        }
        return Shop.around(lo, hi, crews);
    }

    /** {@link #ready} only: both ends of the near edge of the ground the loads are taken from, left of the aircraft; mirrored right. */
    public Vector3f[] yard() {
        return new Vector3f[]{new Vector3f(shop.hi.x, 0, shop.from).add(aside), new Vector3f(shop.hi.x, 0, shop.to).add(aside)};
    }

    private Material primed(Material material) {
        if (material.transparency() != Transparency.OPAQUE) {
            return material;
        }
        PrimerSheet sheet = primers.computeIfAbsent(material.texture(), t -> PrimerSheet.of(t, GltfMaterial.bands(material)));
        return SimpleMaterial.builderOf(material).texture(sheet.id).build();
    }

    private void mounts(NodeTable table) {
        for (PartUnit<?> unit : ghost.getPartUnits()) {
            for (PartMount mount : unit.getData().getMounts()) {
                int slot = table.slotOfName(mount.node());
                if (slot >= 0 && slot < pose.length && mount.carriedBy(unit)) {
                    mounts.add(new Mount(GemRenderModelLoader.mount(mount.model()), pose[slot], carrier(slot)));
                }
            }
        }
    }

    /** Part with the skin nearest to a node's origin: of the node's own part if it has skin. */
    private Part carrier(int slot) {
        Vector3f at = pose[slot].getTranslation(new Vector3f());
        int root = prepared.nodes.root()[slot];
        Part best = null;
        float least = Float.MAX_VALUE;
        for (int i = 0; i < plan.partOf.length; i++) {
            float far = root >= 0 && prepared.nodes.root()[plan.cut.joints[i]] != root ? 1e6f : 0;
            for (Vector3f p : plan.cut.touch.points[i]) {
                float distance = p.distanceSquared(at) + far;
                if (distance < least) {
                    least = distance;
                    best = plan.partOf[i];
                }
            }
        }
        return best;
    }

    /** Not part of {@link #ready}: a mount whose model fails to load must not hold the aircraft back. */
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
                mount.cutting = CompletableFuture.supplyAsync(() -> ShardCut.parts(carried, rest, rest, whole, REVERSE), background);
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

    public Bridge[] bridges(float progress) {
        Bridge[] out = new Bridge[shop.bridges];
        Arrays.setAll(out, b -> motion.bridge(b, progress).moved(aside));
        return out;
    }

    /** Skin the first parts are held at while {@link #propped}. */
    public List<Vector3f> jacks() {
        return plan.jacks.stream().map(p -> new Vector3f(p).add(aside)).toList();
    }

    /** 1 = jacks up under the hull, 0 = sunk away. */
    public float propped(float progress) {
        return motion.propped(progress);
    }

    /** @param world world axes, vehicle origin at 0 -> pass space */
    public void draw(float progress, Matrix4f world, int light) {
        Matrix4f at = new Matrix4f(world).mul(frame);
        if (progress >= AircraftPlan.PAINT) {
            slices(progress, at, light, false);
            if (progress < 1) {
                slices(progress, at, light, true);
            }
        } else {
            for (int k = 0; k < placed.length; k++) {
                if (!motion.place(plan.parts.get(k), progress, placed[k])) {
                    placed[k].scaling(0);
                }
            }
            plates(progress, at, light, false);
            plates(progress, at, light, true);
        }
        Matrix4f carried = new Matrix4f();
        for (Mount mount : mounts) {
            prime(mount);
            if (!motion.place(mount.part, progress, carried)) {
                continue;
            }
            Matrix4f model = new Matrix4f(at).mul(carried).mul(mount.at);
            if (mount.cloud == null || progress >= AircraftPlan.PAINT && motion.painted(mount.at.m32(), progress)) {
                draw(mount, model, light);
            } else {
                mount.cloud.draw((i, out) -> out.translation(mount.primed.shards[i].centre()), model, light, VariantUv.NONE, Paint.NONE);
            }
        }
    }

    private void plates(float progress, Matrix4f at, int light, boolean grey) {
        clouds[grey ? 1 : 0].draw((i, out) -> {
            if (plan.primed[i] != grey) {
                out.scaling(0);
                return;
            }
            Part part = plan.partOf[i];
            out.set(placed[part.index]).translate(plan.cut.shards[i].centre());
            if (plan.loose[i]) {
                out.scale(motion.fitted(part, progress));
            }
        }, at, light, VariantUv.NONE, grey ? Paint.NONE : paint);
    }

    private void slices(float progress, Matrix4f at, int light, boolean grey) {
        ShardCut cut = cuts[2];
        clouds[grey ? 3 : 2].draw((i, out) -> {
            Vector3f centre = cut.shards[i].centre();
            boolean painted = prepared.nodes.bare()[cut.joints[i]] || motion.painted(centre.z, progress);
            out.translation(centre);
            if (painted == grey) {
                out.scale(0);
            }
        }, at, light, VariantUv.NONE, grey ? Paint.NONE : paint);
    }

    private void draw(Mount mount, Matrix4f model, int light) {
        GemRenderGltfModel carried = mount.model.get();
        if (carried != null) {
            Matrix4f[] rest = RestPalettes.of(carried);
            DirectRenderer.submitPalette(carried, rest, null, model, light, OverlayTexture.NO_OVERLAY, 0xFFFFFFFF, DirectPass.LEVEL,
                    VariantUv.NONE, TextureSlots.NONE, DrawLook.BODY, carried.paintable() ? paint : Paint.NONE, carried.paintReference(), rest);
        }
    }
}
