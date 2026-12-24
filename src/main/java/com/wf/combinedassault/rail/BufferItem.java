package com.wf.combinedassault.rail;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Click an end of track to close it with a buffer stop, or to take that down again. */
public class BufferItem extends Item {

    /** Ground a buffer stop covers past the end of the track, m. */
    public static final double LENGTH = 2.2;
    private static final double REACH = 3;

    public BufferItem(Properties properties) {
        super(properties);
    }

    /** {@code cost}: items used, negative = handed back. */
    public record Click(Component message, int cost) {
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(RailBlockItem.hint("item.combinedassault.buffer_stop.hint"));
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        if (context.getLevel() instanceof ServerLevel level && context.getPlayer() instanceof ServerPlayer player) {
            Vec3 at = context.getClickLocation();
            ItemStack stack = context.getItemInHand();
            level.getServer().execute(() -> {
                Click click = RailLevel.get(level).buffer(at, REACH);
                RailLevel.onOwner(level, player.blockPosition(), () -> {
                    if (click.cost() < 0) {
                        Price.give(player, this, -click.cost());
                    } else {
                        Price.take(player, stack, click.cost());
                    }
                    player.displayClientMessage(click.message(), true);
                });
            });
        }
        return InteractionResult.SUCCESS;
    }
}
