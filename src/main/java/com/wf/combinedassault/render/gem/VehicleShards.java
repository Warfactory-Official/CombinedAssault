package com.wf.combinedassault.render.gem;

import com.wf.combinedassault.aircraft.FixedWingVehicle;
import com.wf.combinedassault.aircraft.RotaryWingVehicle;
import com.wf.combinedassault.aircraft.RotorStrike;
import com.wf.combinedassault.ballistics.component.NodeSystems;
import com.wf.combinedassault.naval.ShipVehicle;
import com.wf.combinedassault.render.gem.shard.ShardCloud;
import com.wf.combinedassault.render.gem.shard.ShardCut;
import com.wf.combinedassault.render.entity.vehicle.VehicleFrame;
import com.wf.combinedassault.render.model.VehicleModelInstance;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.gemrender.gltf.GemRenderGltfModel;
import com.wf.gemrender.gltf.NodeTable;
import com.wf.gemrender.texture.Paint;
import com.wf.gemrender.texture.VariantUv;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.AxisAngle4f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.CompletableFuture;

/**
 * Aircraft and crushed submarines destroyed while in the client level, drawn or not: cut into plates off thread while
 * the hull still draws, then replaced by a {@link Breakup} / {@link Implosion}, which outlives the entity.
 */
@OnlyIn(Dist.CLIENT)
public final class VehicleShards {

    /** Alive-velocity smoothing: weight of the newest tick. */
    private static final float TRACK = 0.7f;
    /** Blocks/tick^2 on a hull waiting for its pieces: {@link Breakup} before anything has broken off. */
    private static final double SINK = 0.025;

    private static final Map<AbstractVehicle, State> STATES = new WeakHashMap<>();
    private static final List<Wreck> LIVE = new ArrayList<>();

    private VehicleShards() {
    }

    interface Wreck {
        ClientLevel level();

        /** False = gone. */
        boolean tick();

        AABB bounds();

        void draw(Vec3 camera, float partial);

        void release();
    }

    private static final class State {
        boolean alive;
        boolean replaced;
        CompletableFuture<ShardCut> cutting;
        /** Set while cutting: the entity may leave the level first. */
        AbstractVehicle held;
        /** Set while cutting: what {@link #adrift} draws. */
        GemRenderModelInstance hull;
        WeakReference<GemRenderModelInstance> model = new WeakReference<>(null);
        VariantUv variant;
        Paint paint;
        /** Per tick: what the sections inherit. */
        Vec3 velocity = Vec3.ZERO;
        final Vector3f omega = new Vector3f();
        Quaternionf last;
        int tick = Integer.MIN_VALUE;
    }

    /** Hull is drawn by the break-up: {@link VehicleGemVisual} draws nothing. */
    public static boolean hides(AbstractVehicle vehicle) {
        synchronized (STATES) {
            State state = STATES.get(vehicle);
            return state != null && state.replaced;
        }
    }

    /** Joined the client level. Entity ids repeat across levels and are the map's equality: a stale state goes first. */
    public static void added(AbstractVehicle vehicle) {
        if (vehicle instanceof FixedWingVehicle || vehicle instanceof RotaryWingVehicle || vehicle instanceof ShipVehicle) {
            synchronized (STATES) {
                STATES.remove(vehicle);
                STATES.put(vehicle, new State());
            }
        }
    }

    /** From the entity renderer, every frame the vehicle is drawn. */
    public static void watch(AbstractVehicle vehicle, VehicleModelInstance active) {
        State state;
        synchronized (STATES) {
            state = STATES.get(vehicle);
        }
        if (state == null || state.replaced) {
            return;
        }
        if (active instanceof GemRenderModelInstance gem && state.model.get() != gem) {
            state.model = new WeakReference<>(gem);
        }
        destroyed(state, vehicle);
    }

    /** Left the client level: destruction and removal can arrive between two ticks. */
    public static void removed(AbstractVehicle vehicle) {
        synchronized (STATES) {
            State state = STATES.get(vehicle);
            if (state != null) {
                destroyed(state, vehicle);
            }
        }
    }

    private static void destroyed(State state, AbstractVehicle vehicle) {
        if (!vehicle.shredded() || !state.alive || state.replaced || state.cutting != null) {
            return;
        }
        GemRenderModelInstance gem = state.model.get();
        if (gem == null && VehicleFrame.prepare(vehicle, 1) instanceof GemRenderModelInstance undrawn) {
            gem = undrawn;
        }
        if (gem != null) {
            cut(state, vehicle, gem);
        }
    }

    private static void track(State state, AbstractVehicle vehicle) {
        if (vehicle.tickCount == state.tick) {
            return;
        }
        state.tick = vehicle.tickCount;
        state.alive |= !vehicle.isDestroyed();
        state.velocity = state.velocity.scale(1 - TRACK).add(new Vec3(vehicle.getX() - vehicle.xo,
                vehicle.getY() - vehicle.yo, vehicle.getZ() - vehicle.zo).scale(TRACK));
        Quaternionf now = new Quaternionf(vehicle.rotYXZ());
        if (state.last != null) {
            Quaternionf delta = new Quaternionf(now).mul(state.last.invert());
            if (delta.w < 0) {
                delta.set(-delta.x, -delta.y, -delta.z, -delta.w);
            }
            AxisAngle4f axis = new AxisAngle4f(delta);
            Vector3f omega = new Vector3f(axis.x, axis.y, axis.z).mul(axis.angle);
            if (omega.isFinite()) {
                state.omega.mul(1 - TRACK).add(omega.mul(TRACK));
            }
        }
        state.last = now;
    }

    private static void cut(State state, AbstractVehicle vehicle, GemRenderModelInstance gem) {
        GemRenderModelInstance.Snapshot snapshot = gem.snapshot();
        GemRenderGltfModel gltf = ((GemRenderVehicleModel) gem.model()).gltf();
        if (snapshot == null || gltf == null) {
            return;
        }
        Matrix4f[] death = Arrays.stream(snapshot.palette()).limit(gltf.jointCount()).map(Matrix4f::new)
                .toArray(Matrix4f[]::new);
        Matrix4f[] rest = RestPalettes.of(gltf);
        int[] rotors = rotors(gltf);
        long seed = seed(vehicle);
        Vector3f hit = vehicle.killPoint();
        state.variant = DamageSkin.destroyed(gltf, vehicle);
        state.paint = VehiclePaints.forVehicle(vehicle, gltf);
        state.held = vehicle;
        state.hull = gem;
        state.cutting = CompletableFuture.supplyAsync(() -> ShardCut.of(gltf, death, rest, rotors, hit, seed),
                Util.backgroundExecutor());
    }

    private static long seed(AbstractVehicle vehicle) {
        return vehicle.getUUID().getLeastSignificantBits();
    }

    /** Per joint: 1 + index of the topmost rotor node above it, 0 = airframe. */
    private static int[] rotors(GemRenderGltfModel gltf) {
        NodeTable table = gltf.layout().nodeTable();
        int[] parents = table.parentSlots();
        int[] out = new int[gltf.jointCount()];
        List<Integer> tops = new ArrayList<>();
        for (int slot = 0; slot < out.length; slot++) {
            int top = -1;
            for (int at = slot; at >= 0 && at < parents.length; at = parents[at]) {
                String name = table.nodeName(at);
                if (name != null && RotorStrike.rotor(NodeSystems.kind(name))) {
                    top = at;
                }
            }
            if (top >= 0) {
                if (!tops.contains(top)) {
                    tops.add(top);
                }
                out[slot] = 1 + tops.indexOf(top);
            }
        }
        return out;
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        LIVE.removeIf(wreck -> {
            if (wreck.level() == level) {
                return false;
            }
            wreck.release();
            return true;
        });
        if (level == null || minecraft.isPaused() || !level.tickRateManager().runsNormally()) {
            return;
        }
        synchronized (STATES) {
            for (Map.Entry<AbstractVehicle, State> entry : STATES.entrySet()) {
                State state = entry.getValue();
                if (state.replaced) {
                    continue;
                }
                track(state, entry.getKey());
                destroyed(state, entry.getKey());
                if (adrift(state)) {
                    drift(state);
                }
                if (state.cutting != null && state.cutting.isDone() && uploaded(state.cutting.join())) {
                    start(state, entry.getKey(), level);
                }
            }
        }
        for (Iterator<Wreck> it = LIVE.iterator(); it.hasNext(); ) {
            Wreck wreck = it.next();
            if (!wreck.tick()) {
                wreck.release();
                it.remove();
            }
        }
    }

    /** Removed by the server, pieces not ready: hull flown and drawn here. */
    private static boolean adrift(State state) {
        return state.held != null && state.held.isRemoved();
    }

    private static void drift(State state) {
        AbstractVehicle vehicle = state.held;
        vehicle.setOldPosAndRot();
        if (!vehicle.implodes()) {
            state.velocity = state.velocity.subtract(0, SINK, 0);
        }
        vehicle.setPos(vehicle.position().add(state.velocity));
    }

    private static void drawAdrift(State state, Vec3 camera, float partial) {
        AbstractVehicle vehicle = state.held;
        Vec3 at = vehicle.getPosition(partial).subtract(camera);
        Vector3f pivot = vehicle.centerOffset.toVector3f();
        Matrix4f pose = new Matrix4f().translation((float) at.x, (float) at.y, (float) at.z).translate(pivot)
                .rotate(vehicle.rotYXZ(partial)).translate(pivot.negate());
        GemRenderPreview.drawLevel(vehicle, state.hull, pose,
                Breakup.light((ClientLevel) vehicle.level(), vehicle.position()));
    }

    private static boolean uploaded(@Nullable ShardCut cut) {
        return cut == null || ShardCloud.ready(cut);
    }

    private static void start(State state, AbstractVehicle vehicle, ClientLevel level) {
        ShardCut cut = state.cutting.join();
        state.held = null;
        state.hull = null;
        if (cut == null || vehicle.level() != level) {
            if (cut != null) {
                ShardCloud.release(cut);
            }
            state.alive = false;
            state.cutting = null;
            return;
        }
        // Last tick's pose: the wreck steps once before it is drawn.
        Vec3 anchor = new Vec3(vehicle.xo, vehicle.yo, vehicle.zo);
        Vector3f pivot = vehicle.centerOffset.toVector3f();
        Quaternionf rotation = new Quaternionf(vehicle.rotYXZ(0));
        LIVE.add(vehicle.implodes()
                ? new Implosion(level, cut, state.variant, state.paint, anchor, pivot, rotation, seed(vehicle))
                : new Breakup(level, cut, state.variant, state.paint, anchor, pivot, rotation, state.velocity, state.omega,
                        seed(vehicle)));
        state.replaced = true;
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
            return;
        }
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        synchronized (STATES) {
            for (State state : STATES.values()) {
                if (adrift(state) && state.held.level() == Minecraft.getInstance().level) {
                    drawAdrift(state, event.getCamera().getPosition(), partial);
                }
            }
        }
        for (Wreck wreck : LIVE) {
            if (wreck.bounds() != null && event.getFrustum().isVisible(wreck.bounds())) {
                wreck.draw(event.getCamera().getPosition(), partial);
            }
        }
    }
}
