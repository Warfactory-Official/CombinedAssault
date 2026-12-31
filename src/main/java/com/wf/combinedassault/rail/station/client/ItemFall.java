package com.wf.combinedassault.rail.station.client;

import com.wf.combinedassault.render.gem.DirectMesh;
import com.wf.combinedassault.render.item.ItemMesh;
import com.wf.combinedassault.rail.station.Loading;
import com.wf.combinedassault.rail.station.Unloading;
import com.wf.gemrender.particle.ParticleBuffer;
import com.wf.gemrender.particle.ParticleCollision;
import com.wf.gemrender.particle.ParticleEmitter;
import com.wf.gemrender.particle.ParticleLook;
import com.wf.gemrender.particle.ParticleStyle;
import dev.engine_room.flywheel.api.model.Model;
import dev.engine_room.flywheel.api.visualization.VisualizationManager;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Items falling out of a chute or a grab onto what is below; one emitter per kind, as each has its own mesh. */
public final class ItemFall {

    record Stream(Model model, ParticleEmitter emitter) {
    }

    private static final float GRAVITY = 16, SIZE = 0.8F, SPIN = 7, RESTITUTION = 0.18F, FRICTION = 0.5F;
    private static final int STYLE = ParticleBuffer.getInstance().registerStyle(ParticleStyle.builder()
            .gravity(GRAVITY)
            .size(SIZE, 0)
            .alpha(1, 1)
            .fadeOut(0.95F)
            .spin(SPIN)
            .bouncesOnContact(RESTITUTION, FRICTION)
            .build());
    /** Of the chute, over the middle of the track. */
    private static final double MOUTH = 6.2, HALF = 0.5;
    private static final int PER_TICK = 3;
    /** Underside of the open grab. */
    private static final double GRAB = 5.2;
    private static final int PER_DROP = 9;
    private static final double SPREAD = 1;
    /** Lying on the cargo, s. */
    private static final float REST = 2.2F;
    private static final double PILE = 0.35;
    private static final int CAPACITY = 256;
    /** Ticks after which the last item of a kind is gone. */
    private static final int GONE = (int) Math.ceil((REST + 1) * 20);

    /** Where Flywheel is off, and the particles with it. Bounces once. */
    private record Drop(Model model, Vec3 from, double driftX, double driftZ, double floor, double born, float life, float size,
                        float turn, int argb, int light) {

        private static final double FALL = 3;

        boolean gone(double time) {
            return time - born > life * 20;
        }

        void draw(Matrix4f pose, BlockPos origin, double time) {
            double age = Math.max(0, time - born) / 20;
            double hit = (Math.sqrt(FALL * FALL + 2 * GRAVITY * Math.max(0, from.y - floor)) - FALL) / GRAVITY;
            double fallen = Math.min(age, hit), up = RESTITUTION * (FALL + GRAVITY * hit), after = Math.clamp(age - hit, 0, 2 * up / GRAVITY);
            double moved = fallen + FRICTION * after;
            DirectMesh.submit(model, pose.translate((float) (from.x + driftX * moved - origin.getX()),
                            (float) (from.y - (FALL + GRAVITY / 2 * fallen) * fallen + (up - GRAVITY / 2 * after) * after - origin.getY()),
                            (float) (from.z + driftZ * moved - origin.getZ()), new Matrix4f())
                    .rotateY(turn).rotateX((float) (turn + SPIN * moved)).scale(SIZE * size), light, argb);
        }
    }

    private final List<Drop> drops = new ArrayList<>();
    /** Falling or lying. */
    private volatile List<Stream> streams = List.of();
    /** Of {@link #kinds}. */
    private volatile List<Stream> poured = List.of();
    private final Map<Stream, Long> ended = new HashMap<>();
    private List<ItemStack> kinds = List.of();

    List<Stream> streams() {
        return streams;
    }

    List<Stream> poured() {
        return poured;
    }

    /** {@code pose}: world axes at {@code origin}. */
    void draw(Matrix4f pose, BlockPos origin, double time) {
        drops.removeIf(drop -> drop.gone(time));
        drops.forEach(drop -> drop.draw(pose, origin, time));
    }

    /** Client tick of a chute. */
    public static void tick(Loading loading, ClientLevel level, Vec3 middle) {
        if (loading.chute(1) == 0 || loading.samples().isEmpty()) {
            return;
        }
        if (loading.fx == null) {
            loading.fx = new ItemFall();
        }
        ItemFall fall = (ItemFall) loading.fx;
        fall.kinds(loading.samples(), level, middle);
        if (loading.pouring()) {
            fall.pour(level, middle, PER_TICK, middle.y + MOUTH, loading.surface() + 0.12, loading.surface() + 0.3, HALF, HALF);
        }
    }

    /** Client tick of a grab. */
    public static void tick(Unloading unloading, ClientLevel level, Vec3 middle, Direction side) {
        if (unloading.samples().isEmpty()) {
            return;
        }
        if (unloading.fx == null) {
            unloading.fx = new ItemFall();
        }
        ItemFall fall = (ItemFall) unloading.fx;
        Vec3 bin = middle.add(Vec3.atLowerCornerOf(side.getNormal()).scale(Unloading.BIN));
        fall.kinds(unloading.samples(), level, bin);
        if (unloading.dropping()) {
            boolean x = side.getAxis() == Direction.Axis.X;
            fall.pour(level, bin, PER_DROP, middle.y + GRAB, middle.y + Unloading.BIN_FLOOR + 0.12, middle.y + GRAB, x ? 0.35 : 0.6, x ? 0.6 : 0.35);
        }
    }

    /** The machine is gone. */
    public static void end(Object fx) {
        if (fx instanceof ItemFall fall) {
            fall.close();
        }
    }

    private void kinds(List<ItemStack> now, ClientLevel level, Vec3 at) {
        long time = level.getGameTime();
        List<Stream> all = new ArrayList<>(streams);
        if (!ItemStack.listMatches(kinds, now)) {
            kinds = now;
            List<Stream> next = new ArrayList<>();
            for (Model mesh : kinds.stream().map(kind -> ItemMesh.of(kind, level)).distinct().toList()) {
                Stream stream = all.stream().filter(old -> old.model == mesh).findFirst().orElse(null);
                if (stream == null) {
                    stream = new Stream(mesh, ParticleEmitter.create(STYLE, CAPACITY, at.x, at.y, at.z));
                    all.add(stream);
                }
                next.add(stream);
                ended.remove(stream);
            }
            poured.stream().filter(old -> !next.contains(old)).forEach(old -> ended.put(old, time));
            poured = List.copyOf(next);
        }
        all.removeIf(stream -> {
            boolean gone = ended.containsKey(stream) && time - ended.get(stream) > GONE;
            if (gone) {
                ended.remove(stream);
                stream.emitter.close();
            }
            return gone;
        });
        if (!all.equals(streams)) {
            streams = List.copyOf(all);
        }
    }

    /** {@code lit}: height the light is read at; the bin of a multiblock is solid blocks. */
    private void pour(ClientLevel level, Vec3 at, int count, double mouth, double bottom, double lit, double halfX, double halfZ) {
        RandomSource random = level.random;
        boolean direct = !VisualizationManager.supportsVisualization(level);
        drops.removeIf(drop -> drop.gone(level.getGameTime()));
        for (int i = 0; i < count; i++) {
            double height = random.nextDouble() * random.nextDouble();
            double floor = bottom + PILE * height;
            Stream stream = poured.get(random.nextInt(poured.size()));
            int grey = (int) (255 * (0.75 + 0.15 * height + 0.1 * random.nextDouble()));
            ParticleCollision.Probe cargo = (x0, y0, z0, x1, y1, z1, into) -> {
                if (y0 < floor || y1 >= floor) {
                    return false;
                }
                into.fraction = (float) ((y0 - floor) / (y0 - y1));
                into.normal = ParticleCollision.PLUS_Y;
                return true;
            };
            double x = Mth.lerp(random.nextDouble(), -halfX, halfX), z = Mth.lerp(random.nextDouble(), -halfZ, halfZ);
            if (direct) {
                drops.add(new Drop(stream.model, new Vec3(at.x + x, mouth + 0.6 * random.nextDouble(), at.z + z), x * SPREAD, z * SPREAD, floor, level.getGameTime(),
                        REST + random.nextFloat(), 0.8F + 0.4F * random.nextFloat(), random.nextFloat() * Mth.TWO_PI,
                        0xFF << 24 | grey << 16 | grey << 8 | grey, LevelRenderer.getLightColor(level, BlockPos.containing(at.x + x, lit, at.z + z))));
                continue;
            }
            int look = ParticleLook.lit(level, at.x + x, lit, at.z + z, grey << 16 | grey << 8 | grey);
            stream.emitter.spawn(cargo, at.x + x, mouth + 0.6 * random.nextDouble(), at.z + z,
                    x * SPREAD, -3, z * SPREAD, REST + random.nextFloat(), 0.8F + 0.4F * random.nextFloat(), random.nextFloat() * Mth.TWO_PI, 1, 0, look);
        }
    }

    private void close() {
        streams.forEach(stream -> stream.emitter().close());
        streams = poured = List.of();
        ended.clear();
        drops.clear();
        kinds = List.of();
    }
}
