package com.wf.combinedassault.rail;

import com.wf.combinedassault.rail.map.RailMap;
import com.wf.combinedassault.rail.map.Supply;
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
import java.util.Set;

/** Click a piece of track to electrify it or take that down again; sneak-click for all the track joined to it. */
public class WireItem extends Item {

    private static final double REACH = 2;

    private final Supply supply;

    public WireItem(Supply supply, Properties properties) {
        super(properties);
        this.supply = supply;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(RailBlockItem.hint(supply == Supply.OVERHEAD ? "item.combinedassault.overhead_wire.hint" : "item.combinedassault.third_rail.hint"));
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        if (context.getLevel() instanceof ServerLevel level && context.getPlayer() instanceof ServerPlayer player) {
            Vec3 at = context.getClickLocation();
            boolean all = player.isSecondaryUseActive();
            ItemStack stack = context.getItemInHand();
            int held = Price.held(player, this);
            level.getServer().execute(() -> {
                Click click = click(RailLevel.get(level), at, all, held);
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

    /** {@code cost}: items used, negative = handed back. */
    public record Click(Component message, int cost) {
    }

    /** Main thread. {@code held}: items to pay with. */
    public Click click(RailLevel rail, Vec3 at, boolean all, int held) {
        RailMap map = rail.map();
        RailMap.Hit hit = map.nearest(at.x, at.y, at.z, REACH);
        if (hit == null) {
            return new Click(Component.translatable("rail.combinedassault.no_track"), 0);
        }
        boolean on = !map.supplied(hit.edge(), supply);
        double metres = 0;
        int cost = 0;
        Component refusal = null;
        for (int edge : all ? map.connected(hit.edge()) : Set.of(hit.edge())) {
            if (map.supplied(edge, supply) != on) {
                double length = map.path(edge).length();
                int price = on ? Price.items(length) : -Price.refund(length);
                Component why = cost + price > held ? Component.translatable("rail.combinedassault.too_few", price, held - cost)
                        : rail.electrify(edge, supply, on);
                if (why == null) {
                    metres += length;
                    cost += price;
                } else {
                    refusal = why;
                }
            }
        }
        return new Click(refusal != null ? refusal : Component.translatable("rail.combinedassault." + (on ? "electrified" : "cut_off"), Math.round(metres)), cost);
    }
}
