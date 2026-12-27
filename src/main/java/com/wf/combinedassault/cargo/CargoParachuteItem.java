package com.wf.combinedassault.cargo;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.vehicle.audio.VehicleSoundEvents;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.work.ToolWork;
import com.wf.wflib.probe.api.ProbeActions;
import com.wf.wflib.probe.api.ProbeJobs;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Use on a vehicle: fits a cargo parachute; sneak-use on a fitted one takes it back. Creative: at once. */
public class CargoParachuteItem extends Item {

    /** Timed action; {@code arg} {@link #ADD} or {@link #TAKE}. */
    public static final ResourceLocation FIT = CombinedAssault.modLocation("cargo_parachute");
    private static final int ADD = 0, TAKE = 1;
    /** {@code OPEN}, {@code PULL} of {@code tools/cargo_parachute.py}. */
    private static final int LEAD_TICKS = 18, PULL_TICKS = 12;
    private static final int PRESS_TICK = 11;
    static final int TICKS = LEAD_TICKS + 4 * PULL_TICKS;

    public CargoParachuteItem() {
        super(new Item.Properties().stacksTo(16));
    }

    static void register() {
        ProbeActions.registerTimedEntity(FIT, new ProbeActions.TimedEntity() {
            @Override
            public int ticks(ServerPlayer player, Entity entity, int arg) {
                if (!(entity instanceof AbstractVehicle vehicle) || !ready(player, vehicle, arg)) {
                    return 0;
                }
                if (player.getAbilities().instabuild) {
                    perform(player, entity, arg);
                    return 0;
                }
                ToolWork.begin(player, entity, FIT, arg, elapsed -> {
                    if (elapsed == PRESS_TICK) {
                        sound(player, VehicleSoundEvents.STRAP_PRESS.get());
                    } else if (elapsed >= LEAD_TICKS && elapsed < TICKS && (elapsed - LEAD_TICKS) % PULL_TICKS == 0) {
                        sound(player, VehicleSoundEvents.STRAP_RATCHET.get());
                    }
                });
                return TICKS;
            }

            @Override
            public boolean holds(ServerPlayer player, Entity entity, int arg) {
                return entity instanceof AbstractVehicle vehicle && ready(player, vehicle, arg);
            }

            @Override
            public boolean perform(ServerPlayer player, Entity entity, int arg) {
                if (!(entity instanceof AbstractVehicle vehicle) || !ready(player, vehicle, arg)) {
                    return false;
                }
                vehicle.parachute().setFitted(arg == ADD);
                if (!player.getAbilities().instabuild) {
                    if (arg == ADD) {
                        player.getMainHandItem().shrink(1);
                    } else {
                        player.getInventory().placeItemBackInInventory(new ItemStack(CargoContent.CARGO_PARACHUTE.get()));
                    }
                }
                sound(player, (arg == ADD ? VehicleSoundEvents.STRAP_PRESS : VehicleSoundEvents.STRAP_RELEASE).get());
                tell(player, arg == ADD ? "fitted" : "removed");
                return true;
            }
        });
    }

    private static boolean ready(ServerPlayer player, AbstractVehicle vehicle, int arg) {
        return player.getMainHandItem().getItem() instanceof CargoParachuteItem && VehicleParachute.accepts(vehicle) && !vehicle.isDestroyed()
                && !vehicle.parachuteDeployed() && vehicle.parachute().fitted() == (arg == TAKE);
    }

    /** Server, main hand. @return whether the click was this item's */
    public static boolean tryFit(AbstractVehicle vehicle, Player player, ItemStack stack) {
        if (!(stack.getItem() instanceof CargoParachuteItem)) {
            return false;
        }
        ServerPlayer server = (ServerPlayer) player;
        if (ProbeJobs.busy(server)) {
            return true;
        }
        boolean fitted = vehicle.parachute().fitted();
        if (!VehicleParachute.accepts(vehicle)) {
            tell(player, "refused");
        } else if (fitted && !player.isShiftKeyDown()) {
            tell(player, "already");
        } else {
            ProbeActions.performEntity(server, vehicle, FIT, fitted ? TAKE : ADD);
        }
        return true;
    }

    private static void tell(Player player, String message) {
        player.displayClientMessage(Component.translatable("message.combinedassault.cargo_parachute." + message), true);
    }

    private static void sound(Player player, SoundEvent sound) {
        player.level().playSound(null, player.getX(), player.getY() + 1, player.getZ(), sound, SoundSource.PLAYERS, 0.7f,
                0.95f + 0.1f * player.getRandom().nextFloat());
    }
}
