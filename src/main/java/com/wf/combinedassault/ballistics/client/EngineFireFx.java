package com.wf.combinedassault.ballistics.client;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.ballistics.component.ComponentKind;
import com.wf.combinedassault.ballistics.component.VehicleSystems;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.wflib.audio.api.AudioCategory;
import com.wf.wflib.audio.api.SoundSpec;
import com.wf.wflib.audio.api.client.Emitter;
import com.wf.wflib.fire.api.FireType;
import com.wf.wflib.fire.api.client.Flames;
import com.wf.wflib.fx.api.WFLights;
import com.wf.wflib.geom.api.HostFrame;
import com.wf.wflib.geom.api.OBB;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Flames of a burning vehicle: out of its outer surface round the engine, then the fuel, then the wheels. */
@EventBusSubscriber(value = Dist.CLIENT)
public final class EngineFireFx {
    private static final double RANGE_SQR = 160.0 * 160.0;
    private static final int ROAR_FADE = 15;
    private static final SoundSpec ROAR = new SoundSpec(CombinedAssault.modLocation("fire.burn"), 1, 1, 0.08f, 80, 0);
    private static final Map<AbstractVehicle, Blaze> BLAZES = new HashMap<>();
    private static final Map<AbstractVehicle, Emitter> ROARS = new HashMap<>();

    private EngineFireFx() {
    }

    @SubscribeEvent
    public static void onTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        BLAZES.keySet().removeIf(vehicle -> !lit(vehicle, level));
        ROARS.entrySet().removeIf(roar -> {
            boolean over = !lit(roar.getKey(), level);
            if (over) {
                roar.getValue().fadeOut(ROAR_FADE);
            }
            return over;
        });
        if (level == null || mc.player == null || mc.isPaused()) {
            return;
        }
        for (Entity entity : level.entitiesForRendering()) {
            if (entity instanceof AbstractVehicle vehicle && Blaze.burn(vehicle) > 0
                    && vehicle.distanceToSqr(mc.player) < RANGE_SQR) {
                burn(level, vehicle);
                roar(mc, vehicle);
            }
        }
    }

    private static boolean lit(AbstractVehicle vehicle, ClientLevel level) {
        return vehicle.level() == level && !vehicle.isRemoved() && Blaze.burn(vehicle) > 0;
    }

    private static void roar(Minecraft mc, AbstractVehicle vehicle) {
        Emitter roar = ROARS.get(vehicle);
        if (roar == null || roar.isStopped()) {
            roar = Emitter.following(ROAR, AudioCategory.VEHICLES, vehicle, new Vec3(0, 1, 0), true);
            ROARS.put(vehicle, roar);
            mc.getSoundManager().play(roar);
        }
        roar.setLevel(0.35f + 0.65f * Blaze.burn(vehicle));
    }

    private static void burn(ClientLevel level, AbstractVehicle vehicle) {
        Blaze blaze = BLAZES.get(vehicle);
        if (blaze == null || !blaze.alive()) {
            blaze = new Blaze(vehicle);
            if (!Flames.spawn(level, FireType.NORMAL, vehicle.position(), Blaze.PER_TICK, blaze)) {
                blaze.emit((x, y, z, vx, vy, vz, life, size) ->
                        level.addParticle(ParticleTypes.FLAME, x, y, z, vx / 20, vy / 20, vz / 20));
                return;
            }
            BLAZES.put(vehicle, blaze);
        }
        blaze.light();
    }

    private static final class Blaze implements Flames.Source {
        static final int PER_TICK = 30;
        private static final int SPOTS = 40;
        private static final double REACH = 8, LICK = 0.2;
        private static final ComponentKind[] SPREAD = {ComponentKind.ENGINE, ComponentKind.FUEL, ComponentKind.WHEEL};

        private final AbstractVehicle vehicle;
        private final RandomSource random;
        private final Vector3f[] spots = new Vector3f[SPOTS];
        private final int[] parts = new int[SPOTS];
        private int cursor;
        private Vec3 last;
        private boolean over;

        Blaze(AbstractVehicle vehicle) {
            this.vehicle = vehicle;
            this.random = vehicle.level().random;
            this.last = vehicle.position();
        }

        static float burn(AbstractVehicle vehicle) {
            return vehicle.isDestroyed() ? 0 : vehicle.getEntityData().get(AbstractVehicle.BURN);
        }

        @Override
        public boolean alive() {
            over |= vehicle.isRemoved() || burn(vehicle) <= 0;
            return !over;
        }

        @Override
        public void emit(Flames.Sink sink) {
            float burn = burn(vehicle);
            int lit = Math.max(4, Math.round(SPOTS * burn));
            for (int i = 0; i < 2; i++) {
                cursor = (cursor + 1) % lit;
                probe(cursor, burn);
            }
            Vec3 speed = vehicle.position().subtract(last).scale(20 * 0.4);
            last = vehicle.position();
            for (int n = Math.round(PER_TICK * (0.2f + 0.8f * burn)); n > 0; n--) {
                int i = random.nextInt(lit);
                Vec3 at = spots[i] == null ? null : HostFrame.toWorld(vehicle, parts[i], spots[i]);
                if (at != null) {
                    sink.flame(at.x + random.nextGaussian() * LICK, at.y + random.nextDouble() * 0.2, at.z + random.nextGaussian() * LICK,
                            speed.x + (random.nextDouble() - 0.5) * 0.5, speed.y + 0.3 + random.nextDouble() * (0.5 + 0.5 * burn),
                            speed.z + (random.nextDouble() - 0.5) * 0.5, 0.4f + random.nextFloat() * 0.4f,
                            0.3f + (0.2f + 0.4f * burn) * random.nextFloat());
                }
            }
        }

        /** A point of the outer surface seen from a random side: flames show outside the hull, wherever the engine sits. */
        private void probe(int i, float burn) {
            int kinds = burn < 0.45f ? 1 : burn < 0.8f ? 2 : 3;
            Vec3 site = site(SPREAD[random.nextInt(kinds)]);
            double yaw = random.nextDouble() * Mth.TWO_PI, up = 0.7 * random.nextDouble(), flat = Math.sqrt(1 - up * up);
            Vec3 from = site.add(Math.cos(yaw) * flat * REACH, up * REACH, Math.sin(yaw) * flat * REACH);
            double spread = 0.4 + 1.1 * burn;
            List<OBB> boxes = vehicle.getOBBs();
            OBB.SegmentHit hit = OBB.first(boxes, from, site.add(random.nextGaussian() * spread, random.nextGaussian() * spread * 0.4,
                    random.nextGaussian() * spread));
            if (hit != null) {
                parts[i] = boxes.indexOf(hit.obb());
                spots[i] = HostFrame.toLocal(vehicle, parts[i], hit.point());
            }
        }

        private Vec3 site(ComponentKind kind) {
            Vec3 pick = null;
            int found = 0;
            for (VehicleSystems.Cell cell : VehicleSystems.cells(vehicle)) {
                if (cell.kind() == kind) {
                    for (VehicleSystems.Member member : cell.members()) {
                        Vec3 at = member.anchor(vehicle);
                        if (at != null && random.nextInt(++found) == 0) {
                            pick = at;
                        }
                    }
                }
            }
            return pick != null ? pick : vehicle.getBoundingBox().getCenter();
        }

        void light() {
            if (vehicle.tickCount % 2 == 0) {
                float burn = burn(vehicle);
                Vec3 at = site(ComponentKind.ENGINE);
                WFLights.flash(at.x, at.y + 1.5, at.z, 8 + 6 * burn, 0xFF9A48, (6 + 12 * burn) * (0.8f + 0.4f * random.nextFloat()), 4);
            }
        }
    }
}
