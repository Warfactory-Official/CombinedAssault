package com.wf.combinedassault.camo.client;

import com.wf.combinedassault.camo.CamoPlacement;
import com.wf.combinedassault.camo.CamoTargeting;
import com.wf.combinedassault.camo.Finishes;
import com.wf.combinedassault.camo.SprayActions;
import com.wf.combinedassault.render.gem.PaintColours;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.util.VectorUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.Particle;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.List;

/** Paint mist from a worker's spray can to the hull under their crosshair, in the finish's own colours. */
public final class SprayMist {

    private static final int PER_TICK = 5;
    private static final double SPREAD = 0.35, ARM = 0.75, SIDE = 0.18, DROP = 0.12;

    private SprayMist() {
    }

    public static void tick(Player worker, Entity target, int arg, int elapsed) {
        if (elapsed < SprayActions.LEAD_TICKS || !(target instanceof AbstractVehicle vehicle)) {
            return;
        }
        List<ResourceLocation> finishes = Finishes.of(vehicle.getDisplayId());
        VectorUtil.HitBone hit = VectorUtil.hitHull(vehicle, CamoTargeting.rayStart(worker), CamoTargeting.rayEnd(worker),
                CamoPlacement.PLATE_NORMAL);
        if (arg >= finishes.size() || hit == null) {
            return;
        }
        int[] colours = PaintColours.of(finishes.get(arg));
        RandomSource random = worker.getRandom();
        Vec3 look = worker.getLookAngle();
        Vec3 right = Vec3.directionFromRotation(0, worker.getYRot() + 90);
        Vec3 nozzle = worker.getEyePosition().add(look.scale(ARM)).add(right.scale(SIDE)).add(0, -DROP, 0);
        for (int i = 0; i < PER_TICK; i++) {
            int rgb = colours[random.nextInt(colours.length)];
            double along = Math.sqrt(random.nextDouble());
            Vec3 at = nozzle.lerp(hit.position(), along).add(new Vec3(random.nextGaussian(), random.nextGaussian(), random.nextGaussian())
                    .scale(SPREAD * 0.5 * along)).subtract(look.scale(0.08));
            float r = (rgb >> 16 & 255) / 255f, g = (rgb >> 8 & 255) / 255f, b = (rgb & 255) / 255f;
            Particle dust = Minecraft.getInstance().particleEngine.createParticle(
                    new DustParticleOptions(new Vector3f(r, g, b), 0.3f + 0.5f * (float) along), at.x, at.y, at.z, 0, 0, 0);
            if (dust != null) {
                // Vanilla dust jitters each channel on its own: white => pink.
                float shade = 0.85f + 0.15f * random.nextFloat();
                dust.setColor(r * shade, g * shade, b * shade);
            }
        }
    }
}
