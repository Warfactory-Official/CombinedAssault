package com.wf.combinedassault.vehicle.wheel;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** Radial picker over probe actions on one entity: server sends the snapshot, a click sends {@code action(arg)} back as the probe row would. */
public final class ActionWheel {

    public static final int MAX_SLOTS = 8;

    /** @param refusal non-null = slot shown, not choosable */
    public record Slot(ItemStack icon, Component label, Component detail, @Nullable Component refusal,
                       ResourceLocation action, int arg) {
    }

    private ActionWheel() {
    }

    public static void open(ServerPlayer player, Entity target, Component title, List<Slot> slots) {
        PacketDistributor.sendToPlayer(player, new ServerOpenActionWheel(target.getId(), title,
                slots.subList(0, Math.min(slots.size(), MAX_SLOTS))));
    }
}
