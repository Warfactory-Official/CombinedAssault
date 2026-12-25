package com.wf.combinedassault.rail.station.client;

import com.wf.combinedassault.rail.station.Loading;
import com.wf.gemrender.particle.ParticleBuffer;
import com.wf.gemrender.particle.ParticleCollision;
import com.wf.gemrender.particle.ParticleEmitter;
import com.wf.gemrender.particle.ParticleLook;
import com.wf.gemrender.particle.ParticleStyle;
import dev.engine_room.flywheel.api.model.Model;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Items pouring out of a chute onto the cargo below; one emitter per kind, as each has its own mesh. */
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
        if (!loading.pouring() || loading.samples().isEmpty()) {
            return;
        }
        if (loading.fx == null) {
            loading.fx = new ItemFall();
        }
        ((ItemFall) loading.fx).pour(loading, level, middle);
    }

    /** The machine is gone. */
    public static void end(Loading loading) {
        if (loading.fx instanceof ItemFall fall) {
            fall.close();
        }
    }

    private void pour(Loading loading, ClientLevel level, Vec3 middle) {
        if (kinds != loading.samples()) {
            close();
            kinds = loading.samples();
            List<Model> meshes = kinds.stream().map(kind -> ItemMesh.of(kind, level)).distinct().toList();
            streams = meshes.stream().map(mesh -> new Stream(mesh, ParticleEmitter.create(STYLE, CAPACITY / meshes.size(), middle.x, middle.y, middle.z))).toList();
        }
        RandomSource random = level.random;
        double mouth = middle.y + MOUTH;
        for (int i = 0; i < PER_TICK; i++) {
            double height = random.nextDouble() * random.nextDouble();
            double floor = loading.surface() + 0.12 + PILE * height;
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
            double x = Mth.lerp(random.nextDouble(), -HALF, HALF), z = Mth.lerp(random.nextDouble(), -HALF, HALF);
            int look = ParticleLook.lit(level, middle.x + x, floor + 0.2, middle.z + z, grey << 16 | grey << 8 | grey);
            stream.emitter.spawn(cargo, middle.x + x, mouth + 0.6 * random.nextDouble(), middle.z + z,
                    x * 0.9, -3, z * 1.6, REST + random.nextFloat(), 0.8F + 0.4F * random.nextFloat(), random.nextFloat() * Mth.TWO_PI, 1, 0, look);
        }
    }

    private void close() {
        streams.forEach(stream -> stream.emitter().close());
        streams = List.of();
        kinds = List.of();
    }
}
