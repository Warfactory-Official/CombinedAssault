package com.wf.combinedassault.render.gem;

import com.mojang.blaze3d.systems.RenderSystem;
import com.wf.combinedassault.render.entity.vehicle.VehicleFrame;
import com.wf.combinedassault.render.gem.shard.ShardCloud;
import com.wf.combinedassault.render.gem.shard.ShardCut;
import com.wf.combinedassault.pack.CommonAssetsManager;
import com.wf.combinedassault.vehicle.data.BaseVehicleData;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.gemrender.gltf.GemRenderGltfModel;
import com.wf.gemrender.gltf.NodeTable;
import com.wf.gemrender.texture.Paint;
import com.wf.gemrender.texture.VariantUv;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * A rail car under construction, plate by plate: wheels and frame on the track, then the body, bottom up, held over them.
 * Render thread; coordinates: the car's own.
 */
@OnlyIn(Dist.CLIENT)
public final class CarAssembly {

    private static final Pattern WHEELS = Pattern.compile("^(axle|driver|cross|rod|main|pony)_\\w*$"), FRAME = Pattern.compile("^chassis$");
    /** Cut into plates; every other node is one piece. */
    private static final Pattern CUT = Pattern.compile("^(chassis|body|cab)$");
    /** Shares of the time until the car is whole: wheels, frame, body. */
    private static final float ROLLING = 0.08F, FRAMED = 0.35F, PLATED = 0.96F;
    /** One plate's share, and how far out it comes from. */
    private static final float FITTING = 0.035F, OUT = 0.9F;
    /** Height of one course of body plates. */
    private static final float COURSE = 0.8F;
    private static final int REVERSE = 0xFF8C8C8C;

    private final AbstractVehicle ghost;
    @Nullable
    private CompletableFuture<ShardCut> cutting;
    private ShardCut cut;
    private ShardCloud cloud;
    private Paint paint = Paint.NONE;
    /** Per plate: on the track; when it begins to come. */
    private boolean[] low;
    private float[] start;
    private boolean released;

    private CarAssembly(AbstractVehicle ghost) {
        this.ghost = ghost;
    }

    @Nullable
    @SuppressWarnings("rawtypes")
    public static CarAssembly open(ResourceLocation vehicle, ClientLevel level, Vec3 at) {
        Optional<BaseVehicleData> data = CommonAssetsManager.vehicleDataManager().getVehicleData(vehicle);
        if (data.isEmpty()) {
            return null;
        }
        AbstractVehicle ghost = data.get().construct(level, at, 0, 0);
        ghost.setDisplayId(vehicle);
        ghost.initData();
        ghost.initDisplayData();
        return new CarAssembly(ghost);
    }

    /** Advances loading; true once {@link #draw} works. */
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
            Matrix4f[] pose = Arrays.stream(gem.snapshot().palette()).limit(model.jointCount()).map(Matrix4f::new).toArray(Matrix4f[]::new);
            NodeTable table = model.layout().nodeTable();
            cutting = CompletableFuture.supplyAsync(() -> {
                int[] whole = IntStream.range(0, pose.length).map(joint -> named(table, joint, CUT) ? 0 : joint + 1).toArray();
                ShardCut parts = ShardCut.parts(model, pose, RestPalettes.of(model), whole, REVERSE);
                if (parts != null) {
                    plan(parts, table);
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
        cloud = new ShardCloud(cut);
        return true;
    }

    private static boolean named(NodeTable table, int slot, Pattern pattern) {
        String name = table.nodeName(slot);
        return name != null && pattern.matcher(name.toLowerCase(Locale.ROOT)).matches();
    }

    private void plan(ShardCut parts, NodeTable table) {
        int n = parts.shards.length;
        low = new boolean[n];
        start = new float[n];
        List<Integer> wheels = pick(parts, joint -> named(table, joint, WHEELS)), frame = pick(parts, joint -> named(table, joint, FRAME));
        wheels.forEach(i -> low[i] = true);
        frame.forEach(i -> low[i] = true);
        Comparator<Integer> along = Comparator.comparingDouble(i -> parts.shards[i].centre().z);
        List<Integer> body = pick(parts, joint -> named(table, joint, CUT) && !named(table, joint, FRAME));
        spread(wheels, along, 0, ROLLING);
        spread(frame, along, ROLLING, body.isEmpty() ? PLATED : FRAMED);
        spread(body, Comparator.<Integer>comparingInt(i -> course(parts, i))
                .thenComparingDouble(i -> (course(parts, i) % 2 == 0 ? 1 : -1) * parts.shards[i].centre().z), FRAMED, PLATED);
        List<Integer> plates = Stream.concat(frame.stream(), body.stream()).toList();
        for (int i : pick(parts, joint -> !named(table, joint, WHEELS) && !named(table, joint, CUT))) {
            // Never before the plate that carries it.
            plates.stream().min(Comparator.comparingDouble(plate -> parts.shards[plate].centre().distanceSquared(parts.shards[i].centre()))).ifPresent(plate -> {
                low[i] = low[plate];
                start[i] = start[plate] + FITTING;
            });
        }
    }

    private static int course(ShardCut parts, int i) {
        return Mth.floor(parts.shards[i].centre().y / COURSE);
    }

    private static List<Integer> pick(ShardCut parts, Predicate<Integer> joint) {
        return IntStream.range(0, parts.shards.length).filter(i -> joint.test(parts.joints[i])).boxed().toList();
    }

    private void spread(List<Integer> plates, Comparator<Integer> order, float from, float to) {
        List<Integer> sorted = plates.stream().sorted(order).toList();
        for (int k = 0; k < sorted.size(); k++) {
            start[sorted.get(k)] = Mth.lerp((float) k / sorted.size(), from, to - FITTING);
        }
    }

    private static float ease(float t) {
        t = Mth.clamp(t, 0, 1);
        return t * t * (3 - 2 * t);
    }

    /** @param raised body over its place on the frame, blocks */
    public void draw(float progress, float raised, Matrix4f at, int light) {
        cloud.draw((i, out) -> {
            float t = ease((progress - start[i]) / FITTING);
            ShardCut.Shard shard = cut.shards[i];
            out.translation(shard.centre()).translate(0, low[i] ? 0 : raised, 0);
            Vector3f way = shard.normal();
            // Along the plate's outward side: normals of thin plates point either way.
            float out0 = (way.x * shard.centre().x + way.y * Math.max(0, shard.centre().y - 2) >= 0 ? 1 : -1) * OUT * (1 - t);
            out.translate(way.x * out0, way.y * out0, way.z * out0).scale(t);
        }, at, light, VariantUv.NONE, paint);
    }

    /** Where plates are being joined now, on the car. */
    public void seams(float progress, float raised, List<Vector3f> out) {
        for (int i = 0; i < start.length; i++) {
            float t = (progress - start[i]) / FITTING;
            if (t > 0.7F && t < 1.2F) {
                out.add(new Vector3f(cut.shards[i].centre()).add(0, low[i] ? 0 : raised, 0));
            }
        }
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
