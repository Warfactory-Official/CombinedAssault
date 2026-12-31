package com.wf.combinedassault.render.gem;

import com.mojang.blaze3d.systems.RenderSystem;
import com.wf.combinedassault.pack.CommonAssetsManager;
import com.wf.combinedassault.render.entity.vehicle.VehicleFrame;
import com.wf.combinedassault.render.gem.CarPlan.Trip;
import com.wf.combinedassault.render.gem.shard.ShardCloud;
import com.wf.combinedassault.render.gem.shard.ShardCut;
import com.wf.combinedassault.vehicle.data.BaseVehicleData;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.gemrender.gltf.GemRenderGltfModel;
import com.wf.gemrender.gltf.NodeTable;
import com.wf.gemrender.texture.Paint;
import com.wf.gemrender.texture.VariantUv;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.Arrays;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

/**
 * A rail car put together by four arms, wheels and frame on the track, then the body, held over them. A pure function of
 * the ticks since it began. Render thread; coordinates: the car's own.
 */
@OnlyIn(Dist.CLIENT)
public final class CarAssembly {

    public static final int ARMS = CarPlan.LANES;

    /**
     * What one arm does. {@code base}: its foot; {@code tool}: tool wheel, quarter turns, 0 = gripper, 1 = welder, -1 = nutrunner.
     */
    public static final class Arm {
        public final Vector3f base = new Vector3f(), at = new Vector3f(), normal = new Vector3f();
        public float tool;
        public VehicleAssembly.Work work = VehicleAssembly.Work.MOVE;
    }

    private static final int REVERSE = 0xFF8C8C8C;

    private final AbstractVehicle ghost;
    private final CarPlan.Shop shop;
    private final float ticks;
    @Nullable
    private CompletableFuture<ShardCut> cutting;
    private volatile CarPlan plan;
    private ShardCut cut;
    private ShardCloud cloud;
    private Paint paint = Paint.NONE;
    private final CarPlan.Pose pose = new CarPlan.Pose();
    /** Per trip, for the frame being drawn; not {@code seen} = under the floor. */
    private Matrix4f[] places;
    private boolean[] seen;
    private int[] tripOf;
    private boolean released;

    private CarAssembly(AbstractVehicle ghost, CarPlan.Shop shop, float ticks) {
        this.ghost = ghost;
        this.shop = shop;
        this.ticks = ticks;
    }

    /**
     * @param ticks  until the car is whole
     * @param floor  of the hall
     * @param raised body over its place until then
     * @param spread hoist posts off the middle, along the car
     */
    @Nullable
    @SuppressWarnings("rawtypes")
    public static CarAssembly open(ResourceLocation vehicle, ClientLevel level, Vec3 at, int ticks, float floor, float raised, float spread) {
        Optional<BaseVehicleData> data = CommonAssetsManager.vehicleDataManager().getVehicleData(vehicle);
        if (data.isEmpty()) {
            return null;
        }
        AbstractVehicle ghost = data.get().construct(level, at, 0, 0);
        ghost.setDisplayId(vehicle);
        ghost.initData();
        ghost.initDisplayData();
        VehicleAssembly.unlist(ghost);
        return new CarAssembly(ghost, new CarPlan.Shop(floor, raised, spread), ticks);
    }

    /** Advances loading; true once the rest works. */
    public boolean ready(Executor background) {
        if (cloud != null || released) {
            return cloud != null;
        }
        if (cutting == null) {
            // One pose per tick: posed before its model is loaded => empty until the next tick.
            ghost.tickCount++;
            if (!(VehicleFrame.prepare(ghost, 1) instanceof GemRenderModelInstance gem)) {
                return false;
            }
            GemRenderGltfModel model = ((GemRenderVehicleModel) gem.model()).gltf();
            if (model == null || gem.snapshot() == null) {
                return false;
            }
            paint = VehiclePaints.forVehicle(ghost, model);
            Matrix4f[] rest = Arrays.stream(gem.snapshot().palette()).limit(model.jointCount()).map(Matrix4f::new).toArray(Matrix4f[]::new);
            NodeTable table = model.layout().nodeTable();
            cutting = CompletableFuture.supplyAsync(() -> {
                ShardCut parts = ShardCut.parts(model, rest, RestPalettes.of(model), CarPlan.whole(table, rest.length), REVERSE);
                if (parts != null) {
                    plan = new CarPlan(parts, table, shop, ticks);
                }
                return parts;
            }, background);
            return false;
        }
        if (!cutting.isDone()) {
            return false;
        }
        cut = cutting.join();
        if (cut == null || !ShardCloud.ready(cut)) {
            return false;
        }
        places = plan.trips.stream().map(trip -> new Matrix4f()).toArray(Matrix4f[]::new);
        seen = new boolean[places.length];
        tripOf = Arrays.stream(plan.of).mapToInt(plan.trips::indexOf).toArray();
        cloud = new ShardCloud(cut);
        return true;
    }

    /**
     * @param t      ticks since it began
     * @param raised body over its place on the frame, blocks
     */
    public void draw(float t, float raised, Matrix4f at, int light) {
        for (int k = 0; k < places.length; k++) {
            Trip trip = plan.trips.get(k);
            seen[k] = plan.place(trip, t, places[k]);
            if (trip.stage.high()) {
                places[k].translate(0, raised, 0);
            }
        }
        cloud.draw((i, out) -> {
            if (seen[tripOf[i]]) {
                out.set(places[tripOf[i]]).translate(cut.shards[i].centre());
            } else {
                out.scaling(0);
            }
        }, at, light, VariantUv.NONE, paint);
    }

    /** Of the frame last drawn: straps on parts in loose pieces, unit bars along z. */
    public void straps(float t, Consumer<Matrix4f> bar) {
        Matrix4f out = new Matrix4f();
        for (int k = 0; k < places.length; k++) {
            Trip trip = plan.trips.get(k);
            if (!seen[k] || trip.straps.isEmpty()) {
                continue;
            }
            plan.arm(trip.lane, t, pose);
            for (Vector3f[] strap : trip.straps) {
                if (plan.strap(trip, strap, t, places[k], pose.at, out)) {
                    bar.accept(out);
                }
            }
        }
    }

    /** @param lane bit 0 = the car's right (-x), bit 1 = its rear (-z) */
    public void arm(int lane, float t, Arm out) {
        plan.arm(lane, t, pose);
        pose.into(out);
    }

    /** Of a shop without work. */
    public static void parked(int lane, float floor, Arm out) {
        CarPlan.park(lane, floor, new CarPlan.Pose()).into(out);
    }

    /**
     * Lift in the pit beside the track.
     *
     * @param top of the lift, under its part
     * @return length of the part along the pit, 0 = lift down
     */
    public float lift(int lane, float t, Vector3f top) {
        Trip trip = plan.lift(lane, t, top);
        return trip == null ? 0 : trip.size.z;
    }

    public void release() {
        if (!released) {
            released = true;
            if (cutting != null) {
                cutting.thenAccept(parts -> {
                    if (parts != null) {
                        RenderSystem.recordRenderCall(() -> ShardCloud.release(parts));
                    }
                });
            }
            cloud = null;
        }
    }
}
