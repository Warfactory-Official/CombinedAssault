package com.wf.combinedassault.rail.car;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.ballistics.component.ComponentKind;
import com.wf.combinedassault.ballistics.component.SystemRepair;
import com.wf.combinedassault.rail.RailLevel;
import com.wf.combinedassault.rail.RailTraffic;
import com.wf.wflib.probe.api.ProbeActions;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** Probe action: a derailed car back onto the track beside it. */
public final class Rerail {

    public static final ResourceLocation ACTION = CombinedAssault.modLocation("rerail");
    public static final int TICKS = 200;
    /** From the car's middle to the track. */
    public static final double REACH = 5;
    private static final int DURABILITY = 10;
    private static final double STILL = 0.02;
    private static final String KEY = "rail.combinedassault.rerail";

    private Rerail() {
    }

    public static void register() {
        ProbeActions.registerTimedEntity(ACTION, new ProbeActions.TimedEntity() {
            @Override
            public int ticks(ServerPlayer player, Entity entity, int arg) {
                Component refusal = entity instanceof RailCar car && offered(car) ? refusal(player, car) : null;
                if (refusal != null) {
                    tell(player, refusal);
                }
                return holds(player, entity, arg) ? TICKS : 0;
            }

            @Override
            public boolean holds(ServerPlayer player, Entity entity, int arg) {
                return entity instanceof RailCar car && offered(car) && refusal(player, car) == null;
            }

            @Override
            public boolean perform(ServerPlayer player, Entity entity, int arg) {
                if (!holds(player, entity, arg)) {
                    return false;
                }
                RailCar car = (RailCar) entity;
                Vec3 at = car.position();
                double heading = car.trackHeading();
                double load = car.hauled();
                RailTraffic.of(player.serverLevel()).ask(rail -> {
                    boolean on = rail.board(car, load, at, heading, REACH);
                    RailLevel.onOwner(player.serverLevel(), player.blockPosition(), () -> done(player, car, on));
                });
                return true;
            }
        });
    }

    private static void done(ServerPlayer player, RailCar car, boolean on) {
        if (!on) {
            tell(player, Component.translatable(KEY + ".no_room"));
            return;
        }
        if (!player.getAbilities().instabuild) {
            ItemStack tool = SystemRepair.tool(player, ComponentKind.HULL);
            tool.hurtAndBreak(DURABILITY, player.serverLevel(), player, item -> {});
        }
        car.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.8F, 0.6F);
    }

    private static void tell(ServerPlayer player, Component why) {
        player.displayClientMessage(why.copy().withStyle(ChatFormatting.RED), true);
    }

    public static boolean offered(RailCar car) {
        return !car.isRailed() && !car.isHeld() && !car.isDestroyed();
    }

    /** Null = can start. The track itself: client by its own map, server when the work is done. */
    @Nullable
    public static Component refusal(Player player, RailCar car) {
        if (car.getDeltaMovement().length() > STILL) {
            return Component.translatable(KEY + ".moving");
        }
        return player.getAbilities().instabuild || !SystemRepair.tool(player, ComponentKind.HULL).isEmpty() ? null
                : Component.translatable("repair.combinedassault.need_tool", SystemRepair.toolName(ComponentKind.HULL));
    }
}
