package com.wf.combinedassault.rail.station.client;

import com.wf.combinedassault.render.item.ItemMesh;
import com.wf.combinedassault.rail.station.Loading;
import com.wf.combinedassault.rail.station.Unloading;
import com.wf.gemrender.particle.ParticleBuffer;
import com.wf.gemrender.particle.ParticleCollision;
import com.wf.gemrender.particle.ParticleEmitter;
import com.wf.gemrender.particle.ParticleLook;
import com.wf.gemrender.particle.ParticleStyle;
import dev.engine_room.flywheel.api.model.Model;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Items falling out of a chute or a grab onto what is below; one emitter per kind, as each has its own mesh. */
public final class ItemFall {

    record Stream(Model model, ParticleEmitter emitter) {
    }

    private static final int STYLE = ParticleBuffer.getInstance().registerStyle(ParticleStyle.builder()
            .gravity(16)
            .size(0.8F, 0)
            .alpha(1, 1)
            .fadeOut(0.95F)
            .spin(7)
            .bouncesOnContact(0.18F, 0.5F)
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

    private volatile List<Stream> streams = List.of();
    private List<ItemStack> kinds = List.of();

    List<Stream> streams() {
        return streams;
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
        if (ItemStack.listMatches(kinds, now)) {
            return;
        }
        close();
        kinds = now;
        List<Model> meshes = kinds.stream().map(kind -> ItemMesh.of(kind, level)).distinct().toList();
        streams = meshes.stream().map(mesh -> new Stream(mesh, ParticleEmitter.create(STYLE, CAPACITY / meshes.size(), at.x, at.y, at.z))).toList();
    }

    /** {@code lit}: height the light is read at; the bin of a multiblock is solid blocks. */
    private void pour(ClientLevel level, Vec3 at, int count, double mouth, double bottom, double lit, double halfX, double halfZ) {
        RandomSource random = level.random;
        for (int i = 0; i < count; i++) {
            double height = random.nextDouble() * random.nextDouble();
            double floor = bottom + PILE * height;
            Stream stream = streams.get(random.nextInt(streams.size()));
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
            int look = ParticleLook.lit(level, at.x + x, lit, at.z + z, grey << 16 | grey << 8 | grey);
            stream.emitter.spawn(cargo, at.x + x, mouth + 0.6 * random.nextDouble(), at.z + z,
                    x * SPREAD, -3, z * SPREAD, REST + random.nextFloat(), 0.8F + 0.4F * random.nextFloat(), random.nextFloat() * Mth.TWO_PI, 1, 0, look);
        }
    }

    private void close() {
        streams.forEach(stream -> stream.emitter().close());
        streams = List.of();
        kinds = List.of();
    }
}
