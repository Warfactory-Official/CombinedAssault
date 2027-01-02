package com.wf.combinedassault.rocket.client;

import com.wf.combinedassault.dynamics.PhysicsEngine;
import com.wf.combinedassault.render.animation.context.VehicleContext;
import com.wf.combinedassault.rocket.RocketVehicle;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** Binding sources {@code felt_g} (1 = at rest), {@code cabin_air} 0..1, {@code flight_seconds}. */
public final class RocketContext extends VehicleContext<RocketVehicle> {

    /** Share of the gap a needle closes per tick. */
    private static final double NEEDLE = 0.15;

    @Nullable
    private Vec3 step;
    private int seenTick;
    private double felt = 1;

    public RocketContext(RocketVehicle rocket) {
        super(rocket);
    }

    @Override
    public void tick() {
        super.tick();
        if (!entity.crewed() || entity.tickCount == seenTick) {
            return;
        }
        seenTick = entity.tickCount;
        Vec3 now = new Vec3(entity.getX() - entity.xo, entity.getY() - entity.yo, entity.getZ() - entity.zo);
        if (step != null) {
            felt += (now.subtract(step).add(entity.up().scale(PhysicsEngine.G * entity.surroundings().gravity(entity.position()))).length() / PhysicsEngine.G - felt) * NEEDLE;
        }
        step = now;
    }

    @Override
    public float getBindingValue(String source, Float param) {
        return switch (source) {
            case "felt_g" -> (float) felt;
            case "cabin_air" -> entity.isDestroyed() ? 0 : 1;
            case "flight_seconds" -> entity.launched() == 0 ? 0 : (entity.level().getGameTime() - entity.launched() + partialTick) / 20F;
            default -> super.getBindingValue(source, param);
        };
    }
}
