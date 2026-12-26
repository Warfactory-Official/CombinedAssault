package com.wf.combinedassault.service;

import com.wf.combinedassault.ballistics.component.VehicleSystems;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

/** {@link ServiceInfo} at work: server, truck and customer both parked, neither a wreck. Worst system first; the truck itself is left out. */
public final class ServiceBay {

    private static final double PARKED = 0.01 * 0.01;
    /** Ticks between neighbour searches. */
    private static final int LOOK = 40;
    private static final double SEEN = 12;

    private final ServiceInfo info;
    /** Ticks into the current repair; back to 0 when the truck moves or nobody needs one. */
    private int worked;

    public ServiceBay(ServiceInfo info) {
        this.info = info;
    }

    public void tick(AbstractVehicle truck) {
        if (!(truck.level() instanceof ServerLevel level)) {
            return;
        }
        if (!parked(truck)) {
            worked = 0;
            return;
        }
        if ((truck.tickCount + truck.getId()) % LOOK != 0) {
            return;
        }
        boolean done = worked + LOOK >= info.seconds * 20;
        boolean busy = false;
        for (AbstractVehicle customer : level.getEntitiesOfClass(AbstractVehicle.class, truck.getBoundingBox().inflate(info.reach),
                v -> v != truck && parked(v))) {
            VehicleSystems.Cell cell = worst(customer);
            if (cell == null) {
                continue;
            }
            busy = true;
            if (done) {
                cell.step();
            }
            show(level, truck, customer, cell, done);
        }
        worked = busy && !done ? worked + LOOK : 0;
    }

    private void show(ServerLevel level, AbstractVehicle truck, AbstractVehicle customer, VehicleSystems.Cell cell, boolean done) {
        level.playSound(null, customer, done ? SoundEvents.ANVIL_USE : SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 0.4f, 1.4f);
        level.sendParticles(ParticleTypes.CRIT, customer.getX(), customer.getY() + 1, customer.getZ(), done ? 16 : 5, 0.8, 0.4, 0.8, 0.05);
        Component system = Component.translatable("component.combinedassault." + cell.kind().code);
        Component text = done ? Component.translatable("tips.service.done", customer.getDisplayName(), system)
                : Component.translatable("tips.service.working", truck.getDisplayName(), customer.getDisplayName(), system,
                info.seconds - (worked + LOOK) / 20);
        for (Player player : level.players()) {
            if (player.distanceToSqr(customer) < SEEN * SEEN) {
                player.displayClientMessage(text, true);
            }
        }
    }

    private static boolean parked(AbstractVehicle vehicle) {
        return !vehicle.isDestroyed() && vehicle.onGround() && vehicle.getDeltaMovement().horizontalDistanceSqr() < PARKED;
    }

    @Nullable
    private static VehicleSystems.Cell worst(AbstractVehicle customer) {
        VehicleSystems.Cell worst = null;
        for (VehicleSystems.Cell cell : VehicleSystems.cells(customer)) {
            if (cell.ratio() < 1 && (worst == null || cell.ratio() < worst.ratio())) {
                worst = cell;
            }
        }
        return worst;
    }

}
