package com.wf.combinedassault.rail.station.client;

import com.wf.combinedassault.rail.station.LoaderBlockEntity;
import com.wf.gemrender.particle.ParticleBuffer;
import com.wf.gemrender.particle.ParticleCollision;
import com.wf.gemrender.particle.ParticleEmitter;
import com.wf.gemrender.particle.ParticleLook;
import com.wf.gemrender.particle.ParticleStyle;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Items pouring out of a chute onto the cargo below; one emitter per kind, as each has its own sprite. */
final class ItemFall {

    record Stream(TextureAtlasSprite sprite, ParticleEmitter emitter) {
    }

    private static final int STYLE = ParticleBuffer.getInstance().registerStyle(ParticleStyle.builder()
            .gravity(16)
            .size(0.34F, 0)
            .alpha(1, 1)
            .fadeOut(0.95F)
            .stopsOnContact()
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

    static void tick(LoaderBlockEntity loader) {
        ItemFall fall = (ItemFall) loader.fx;
        if (loader.isRemoved() || !loader.pouring() || loader.samples().isEmpty()) {
            return;
        }
        if (fall == null) {
            loader.fx = fall = new ItemFall();
        }
        fall.pour(loader, (ClientLevel) loader.getLevel());
    }

    private void pour(LoaderBlockEntity loader, ClientLevel level) {
        Vec3 middle = loader.middle();
        if (kinds != loader.samples()) {
            close();
            kinds = loader.samples();
            streams = kinds.stream().map(kind -> Minecraft.getInstance().getItemRenderer().getModel(kind, level, null, 0).getParticleIcon())
                    .distinct().map(sprite -> new Stream(sprite, ParticleEmitter.create(STYLE, CAPACITY, middle.x, middle.y, middle.z))).toList();
        }
        RandomSource random = level.random;
        double mouth = middle.y + MOUTH;
        int look = ParticleLook.lit(level, middle.x, mouth - 0.5, middle.z, ParticleLook.WHITE);
        for (int i = 0; i < PER_TICK; i++) {
            double floor = loader.surface() + 0.12 + PILE * random.nextDouble() * random.nextDouble();
            ParticleCollision.Probe cargo = (x0, y0, z0, x1, y1, z1, into) -> {
                if (y0 < floor || y1 >= floor) {
                    return false;
                }
                into.fraction = (float) ((y0 - floor) / (y0 - y1));
                into.normal = ParticleCollision.PLUS_Y;
                return true;
            };
            double x = Mth.lerp(random.nextDouble(), -HALF, HALF), z = Mth.lerp(random.nextDouble(), -HALF, HALF);
            streams.get(random.nextInt(streams.size())).emitter().spawn(cargo, middle.x + x, mouth + 0.6 * random.nextDouble(), middle.z + z,
                    x * 0.9, -3, z * 1.6, REST + random.nextFloat(), 0.8F + 0.4F * random.nextFloat(), random.nextFloat() * Mth.TWO_PI, 1, 0, look);
        }
    }

    void close() {
        streams.forEach(stream -> stream.emitter().close());
        streams = List.of();
        kinds = List.of();
    }
}
