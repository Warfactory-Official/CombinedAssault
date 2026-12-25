package com.wf.combinedassault.vehicle.util;

import com.wf.combinedassault.aircraft.EntityUtil;
import com.wf.combinedassault.dynamics.part.SuspensionUnit;
import com.wf.combinedassault.dynamics.structure.VehicleCubeOBB;
import com.wf.combinedassault.render.RenderParticles;
import com.wf.combinedassault.render.particle.SmokeCloudOption;
import com.wf.combinedassault.render.fx.DustFx;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.wflib.geom.api.OBB;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Vector3f;

import java.util.List;
import java.util.function.Function;

public final class ParticleUtil {

    private static final DustParticleOptions WHITE_DUST = new DustParticleOptions(new Vector3f(1.0F, 1.0F, 1.0F), 3.0F);

    public static void spawnWaterSurfaceBubbles(Level level, RandomSource random, VehicleCubeOBB mainCubeOBB) {
        OBB obb = mainCubeOBB.obb();
        AABB bounds = OBB.toAABB(List.of(obb));
        Vector3f[] axes = obb.getAxes();
        Vector3f extents = obb.extents();
        int minY = Mth.floor(bounds.minY);
        int maxY = Mth.floor(bounds.maxY);
        int surfaceSearchMaxY = maxY + 8;
        int spawned = 0;
        float margin = 0.12f;
        for (int side = 0; side < 4 && spawned < 32; side++) {
            for (int sample = 0; sample < 8 && spawned < 32; sample++) {
                float along = ((sample + 0.5f) / 8 - 0.5f) * 2;
                float localX;
                float localZ;
                if (side == 0 || side == 1) {
                    localX = side == 0 ? extents.x + margin : -extents.x - margin;
                    localZ = along * extents.z;
                } else {
                    localX = along * extents.x;
                    localZ = side == 2 ? extents.z + margin : -extents.z - margin;
                }
                Vector3f worldPoint = obb.localToWorld(new Vector3f(localX, 0, localZ), axes);
                BlockPos column = BlockPos.containing(worldPoint.x, worldPoint.y, worldPoint.z);
                for (int y = surfaceSearchMaxY; y >= minY; y--) {
                    BlockPos pos = new BlockPos(column.getX(), y, column.getZ());
                    FluidState fluidState = level.getFluidState(pos);
                    if (!fluidState.is(FluidTags.WATER)) {
                        continue;
                    }
                    double surfaceY = y + fluidState.getHeight(level, pos);
                    if (surfaceY < bounds.minY) {
                        continue;
                    }
                    double spawnY = Math.min(worldPoint.y, surfaceY - 0.08);
                    spawnY = Math.max(spawnY, bounds.minY + 0.05);
                    level.addParticle(ParticleTypes.BUBBLE,
                            worldPoint.x, spawnY, worldPoint.z,
                            0, 0.025 + random.nextDouble() * 0.02, 0);
                    spawned++;
                    break;
                }
            }
        }
    }

    public static void spawnEngineSmoke(Level level, Iterable<Vec3> offsets, Vec3 vehiclePosition, Vec3 previousVehiclePosition,
                                        Function<Vec3, Vec3> positionTransform, Vec3 velocity,
                                        int count, int lifetime, float startSize, float endSize) {
        spawnEngineSmoke(level, offsets, vehiclePosition, previousVehiclePosition, positionTransform, offset -> velocity,
                count, lifetime, startSize, endSize);
    }

    /** @param velocityAt exhaust offset -> world velocity */
    public static void spawnEngineSmoke(Level level, Iterable<Vec3> offsets, Vec3 vehiclePosition, Vec3 previousVehiclePosition,
                                        Function<Vec3, Vec3> positionTransform, Function<Vec3, Vec3> velocityAt,
                                        int count, int lifetime, float startSize, float endSize) {
        Vec3 movement = vehiclePosition.subtract(previousVehiclePosition);
        for (Vec3 offset : offsets) {
            Vec3 smokePosition = positionTransform.apply(vehiclePosition.add(offset)).subtract(movement);
            Vec3 velocity = velocityAt.apply(offset);
            for (int i = 0; i < count; i++) {
                level.addParticle(new SmokeCloudOption(0.3f, 0.3f, 0.3f,
                                0.0f, 0.0f, 0.0f, 0.7f,
                                lifetime, startSize, endSize, 0.005f), true,
                        smokePosition.x, smokePosition.y, smokePosition.z,
                        velocity.x + (level.random.nextDouble() - 0.5) * 0.05,
                        velocity.y + (level.random.nextDouble() - 0.5) * 0.05,
                        velocity.z + (level.random.nextDouble() - 0.5) * 0.05);
            }
        }
    }

    public static void spawnTracks(Level level, float trackSize, float yaw, Vec3... positions) {
        for (Vec3 position : positions) {
            var surfaceY = EntityUtil.blockSurfaceY(level, position, 0.25);
            if (surfaceY.isPresent()) {
                level.addParticle(RenderParticles.TRACK.get(), true, position.x, surfaceY.getAsDouble() + 0.001, position.z,
                        trackSize, yaw, 0);
            }
        }
    }

    /** Wheel marks under the rearmost row of grounded suspension units. */
    @OnlyIn(Dist.CLIENT)
    public static void spawnSuspensionTracks(AbstractVehicle vehicle, float trackSize) {
        double rearRowZ = Double.POSITIVE_INFINITY;
        for (SuspensionUnit<?> suspension : vehicle.getSuspensionUnits()) {
            rearRowZ = Math.min(rearRowZ, suspension.getPivotOffset().z);
        }
        for (SuspensionUnit<?> suspension : vehicle.getSuspensionUnits()) {
            if (suspension.isGrounded() && suspension.getPivotOffset().z <= rearRowZ + 1.0 / 16) {
                suspension.probeBottoms(1, true, position -> spawnTracks(vehicle.level(), trackSize, vehicle.getYRot(), position));
            }
        }
    }

    @OnlyIn(Dist.CLIENT)
    public static void spawnSuspensionDust(AbstractVehicle vehicle) {
        for (SuspensionUnit<?> suspension : vehicle.getSuspensionUnits()) {
            if (suspension.isGrounded()) {
                suspension.probeBottoms(1, false, position -> spawnTrackDust(vehicle, position));
            }
        }
    }

    @OnlyIn(Dist.CLIENT)
    public static void spawnTrackDust(AbstractVehicle vehicle, Vec3... positions) {
        Level level = vehicle.level();
        Vec3 movement = vehicle.getDeltaMovement();
        RandomSource random = level.random;
        float speed = (float) Math.min(movement.length(), 0.5);
        for (Vec3 position : positions) {
            var surfaceY = EntityUtil.blockSurfaceY(level, position, 0.25);
            if (surfaceY.isEmpty()) {
                continue;
            }
            double groundY = surfaceY.getAsDouble();
            BlockPos groundPos = BlockPos.containing(position.x, groundY - 0.01, position.z);
            var state = level.getBlockState(groundPos);
            if (state.isAir() || !state.getFluidState().isEmpty()
                    || !level.getFluidState(BlockPos.containing(position.x, groundY + 0.1, position.z)).isEmpty()) {
                continue;
            }
            float randomX = 2 * (random.nextFloat() - 0.5f);
            float randomY = 2 * (random.nextFloat() - 0.5f);
            float randomZ = 2 * (random.nextFloat() - 0.5f);
            ClientLevel client = (ClientLevel) level;
            if (state.is(BlockTags.SAND) || state.is(BlockTags.SNOW)) {
                var sprite = Minecraft.getInstance().getBlockRenderer().getBlockModelShaper()
                        .getBlockModel(state).getParticleIcon();
                int pixel = sprite.getPixelRGBA(0, random.nextInt(sprite.contents().width()),
                        random.nextInt(sprite.contents().height()));
                // ABGR -> RGB.
                int color = (pixel & 255) << 16 | (pixel & 0xFF00) | (pixel >> 16 & 255);
                float scale = 1 + 7 * speed + random.nextFloat() * 2;
                float gravity = random.nextFloat() * -0.12f;
                DustFx.sand(client, position.x - movement.x * 1.5 + speed * randomX,
                        position.y + 0.2 - movement.y * 1.5 + speed * randomY,
                        position.z - movement.z * 1.5 + speed * randomZ,
                        movement.x, movement.y, movement.z, color, scale, gravity);
            } else {
                DustFx.crumb(client, position.x + 0.2f * randomX, position.y + 0.1 + 0.2f * randomY,
                        position.z + 0.2f * randomZ, groundPos, state);
            }
        }
    }

    public static void spawnRotorDownwash(Level level, RandomSource random, BlockPos vehiclePosition, double radius) {
        BlockPos surface = null;
        for (int y = 1; y <= 32; y++) {
            BlockPos checkPosition = vehiclePosition.below(y);
            if (!level.getBlockState(checkPosition).isAir()) {
                surface = checkPosition;
                break;
            }
        }
        if (surface == null) {
            return;
        }
        int pointCount = 8;
        int particleCount = 2;
        for (int i = 0; i < pointCount; i++) {
            for (int j = 0; j < particleCount; j++) {
                double bias = ((2 * Math.PI) / pointCount) * random.nextDouble();
                double angle = (i * 2 * Math.PI) / pointCount;
                double x = surface.getX() + radius * Math.cos(angle + bias) + random.nextDouble() * 0.5;
                double y = surface.getY() + 1.3;
                double z = surface.getZ() + radius * Math.sin(angle + bias) + random.nextDouble() * 0.5;
                level.addParticle(WHITE_DUST, true, x, y, z, 0, 0, 0);
            }
        }
    }

    public static void spawnWingVortices(Level level, Iterable<Vec3> offsets, Vec3 vehiclePosition, Function<Vec3, Vec3> positionTransform) {
        for (Vec3 offset : offsets) {
            Vec3 position = positionTransform.apply(vehiclePosition.add(offset));
            level.addParticle(WHITE_DUST, true, position.x, position.y, position.z, 0, 0, 0);
        }
    }

    public static void spawnAerobaticSmoke(Level level, RandomSource random, Iterable<Vec3> offsets,
                                           Vec3 vehiclePosition, Vec3 previousPosition, Vec3 movement,
                                           Function<Vec3, Vec3> positionTransform,
                                           float red, float green, float blue) {
        Vec3 step = vehiclePosition.subtract(previousPosition);
        int segments = (int) step.length();
        Vec3 direction = step.normalize();
        for (Vec3 offset : offsets) {
            for (int i = 0; i <= segments; i++) {
                Vec3 position = positionTransform.apply(vehiclePosition.add(offset))
                        .subtract(direction.scale(i))
                        .subtract(movement);
                level.addParticle(new SmokeCloudOption(false, red, green, blue, red, green, blue,
                                0.5f, 0.1f, 1200, 0.3f, 5f, 0.01f), true,
                        position.x, position.y, position.z,
                        random.triangle(0, 0.1f),
                        random.triangle(0, 0.1f),
                        random.triangle(0, 0.1f));
            }
        }
    }

    public static void spawnDestroyedVehicleCloud(Level level, Vec3 center, float vehicleRadius, double vehicleHeight) {
        double angle = level.random.nextDouble() * Math.PI * 2;
        float radius = (float) (level.random.nextDouble() * vehicleRadius * 0.3);
        double x = center.x + Math.cos(angle) * radius;
        double y = center.y + (level.random.nextDouble() - 0.5) * Math.max(1, vehicleHeight * 0.25);
        double z = center.z + Math.sin(angle) * radius;
        float heat = level.random.nextFloat();
        float startR = 0.16f + heat * 0.12f;
        float startG = 0.13f + heat * 0.08f;
        float startB = 0.11f + heat * 0.06f;
        float end = 0.06f + heat * 0.08f;
        float size = Math.max(1.5f, vehicleRadius * (0.3f + heat * 0.2f));
        double vx = Math.cos(angle) * (0.1 + level.random.nextDouble() * 0.08);
        double vz = Math.sin(angle) * (0.1 + level.random.nextDouble() * 0.08);
        double vy = vehicleRadius / 30 + level.random.nextDouble() * 0.12;
        level.addParticle(new SmokeCloudOption(startR, startG, startB, end, end, end,
                        (int) (60 + level.random.nextDouble() * 30), size, -0.002f),
                true, x, y, z, vx, vy, vz);
        for (int i = 0; i < 3; i++) {
            level.addParticle(RenderParticles.FIRE.get(), true, center.x + (level.random.nextDouble() - 0.5) * vehicleRadius * 0.4,
                    center.y + vehicleHeight * 0.4, center.z + (level.random.nextDouble() - 0.5) * vehicleRadius * 0.4,
                    0, 0.04 + level.random.nextDouble() * 0.06, 0);
        }
    }

    /** Ticks propellant burns out of an open turret ring. */
    public static final int AMMUNITION_FIRE = 20 * 12;

    public static void spawnAmmunitionFire(Level level, Vec3 ring, Vec3 up, int age) {
        RandomSource random = level.random;
        float left = 1 - (float) age / AMMUNITION_FIRE;
        int count = Mth.ceil(12 * left);
        for (int i = 0; i < count; i++) {
            Vec3 at = ring.add((random.nextDouble() - 0.5) * 1.2, 0, (random.nextDouble() - 0.5) * 1.2);
            Vec3 speed = up.scale((0.35 + random.nextDouble() * 0.7) * (0.3 + 0.7 * left))
                    .add((random.nextDouble() - 0.5) * 0.12, 0, (random.nextDouble() - 0.5) * 0.12);
            if (i % 4 != 0) {
                level.addParticle(RenderParticles.FIRE.get(), true, at.x, at.y, at.z, speed.x, speed.y, speed.z);
                continue;
            }
            level.addParticle(new SmokeCloudOption(0.95f, 0.4f + random.nextFloat() * 0.2f, 0.1f, 0.08f, 0.07f, 0.07f,
                            0.95f, 14 + random.nextInt(14), 0.5f, 0.7f + 0.9f * left, -0.002f),
                    true, at.x, at.y, at.z, speed.x, speed.y, speed.z);
        }
        if (random.nextFloat() < left) {
            level.addParticle(ParticleTypes.LAVA, true, ring.x, ring.y + 0.3, ring.z, 0, 0, 0);
        }
    }

    public static void spawnDestroyedPartCloud(Level level, Vec3 center, double partDepth) {
        double angle = level.random.nextDouble() * Math.PI * 2;
        float radius = (float) (level.random.nextDouble() * partDepth / 2 * 0.5);
        double x = center.x + Math.cos(angle) * radius;
        double y = center.y + (level.random.nextDouble() - 0.5) * 0.5;
        double z = center.z + Math.sin(angle) * radius;
        float heat = level.random.nextFloat();
        float startR = 0.16f + heat * 0.12f;
        float startG = 0.13f + heat * 0.08f;
        float startB = 0.11f + heat * 0.06f;
        float end = 0.06f + heat * 0.08f;
        double vx = Math.cos(angle) * (0.02 + level.random.nextDouble() * 0.06);
        double vz = Math.sin(angle) * (0.02 + level.random.nextDouble() * 0.06);
        double vy = 0.05 + level.random.nextDouble() * 0.12;
        level.addParticle(new SmokeCloudOption(startR, startG, startB, end, end, end,
                        (int) (40 + level.random.nextDouble() * 20), radius + heat, -0.002f),
                true, x, y, z, vx, vy, vz);
        level.addParticle(RenderParticles.FIRE.get(), true, x, y, z, vx, vy, vz);
    }

    public static void spawnWreckageSmoke(Level level, AABB boundingBox, int count) {
        for (int i = 0; i < count; i++) {
            double x = Mth.nextDouble(RandomSource.create(), boundingBox.minX, boundingBox.maxX);
            double y = Mth.nextDouble(RandomSource.create(), boundingBox.minY, boundingBox.maxY);
            double z = Mth.nextDouble(RandomSource.create(), boundingBox.minZ, boundingBox.maxZ);
            double vx = (level.random.nextDouble() - 0.5D) * 0.02D;
            double vy = level.random.nextDouble() * 0.05D + 0.02D;
            double vz = (level.random.nextDouble() - 0.5D) * 0.02D;
            level.addParticle(ParticleTypes.LARGE_SMOKE, true, x, y, z, vx, vy, vz);
        }
    }

}
