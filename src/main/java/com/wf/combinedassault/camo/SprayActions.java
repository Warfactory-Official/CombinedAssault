package com.wf.combinedassault.camo;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.vehicle.audio.VehicleSoundEvents;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.lock.VehicleLock;
import com.wf.combinedassault.vehicle.work.ToolWork;
import com.wf.wflib.probe.api.ProbeActions;
import com.wf.wflib.probe.api.ProbeInventory;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** Probe row: repaint to {@code arg} = index into {@link Finishes#of}. Spray can carried. Creative: at once. */
public final class SprayActions {

    public static final ResourceLocation SPRAY = CombinedAssault.modLocation("spray");
    /** Rattle, aim: {@code OPEN} of {@code tools/spray_can.py}. */
    public static final int LEAD_TICKS = 22;
    static final int TICKS = 100;
    private static final int SHAKE_TICK = 3;
    /** {@code spray_can_hiss_*} less their cross-fade. */
    private static final int HISS_TICKS = 10;

    private SprayActions() {
    }

    static void register() {
        ProbeActions.registerTimedEntity(SPRAY, new ProbeActions.TimedEntity() {
            @Override
            public int ticks(ServerPlayer player, Entity entity, int arg) {
                if (finish(player, entity, arg) == null) {
                    return 0;
                }
                if (player.getAbilities().instabuild) {
                    sound(player, VehicleSoundEvents.SPRAY_CAN_HISS.get());
                    perform(player, entity, arg);
                    return 0;
                }
                ToolWork.begin(player, entity, SPRAY, arg, elapsed -> {
                    if (elapsed == SHAKE_TICK) {
                        sound(player, VehicleSoundEvents.SPRAY_CAN_SHAKE.get());
                    } else if (elapsed >= LEAD_TICKS && (elapsed - LEAD_TICKS) % HISS_TICKS == 0) {
                        sound(player, VehicleSoundEvents.SPRAY_CAN_HISS.get());
                    }
                });
                return TICKS;
            }

            @Override
            public boolean holds(ServerPlayer player, Entity entity, int arg) {
                return finish(player, entity, arg) != null;
            }

            @Override
            public boolean perform(ServerPlayer player, Entity entity, int arg) {
                ResourceLocation finish = finish(player, entity, arg);
                if (finish == null) {
                    return false;
                }
                ((AbstractVehicle) entity).setDisplayId(finish);
                return true;
            }
        });
    }

    /** Null = refused. */
    @Nullable
    private static ResourceLocation finish(ServerPlayer player, Entity entity, int index) {
        if (!(entity instanceof AbstractVehicle vehicle) || vehicle.isDestroyed() || !VehicleLock.permits(vehicle, player)
                || ProbeInventory.find(player, stack -> stack.is(CamoContent.SPRAY_CAN.get())).isEmpty()) {
            return null;
        }
        List<ResourceLocation> finishes = Finishes.of(vehicle.getDisplayId());
        return index < 0 || index >= finishes.size() || finishes.get(index).equals(vehicle.getDisplayId()) ? null : finishes.get(index);
    }

    private static void sound(ServerPlayer player, SoundEvent sound) {
        player.level().playSound(null, player.getX(), player.getEyeY(), player.getZ(), sound, SoundSource.PLAYERS, 0.6f,
                0.95f + 0.1f * player.getRandom().nextFloat());
    }
}
