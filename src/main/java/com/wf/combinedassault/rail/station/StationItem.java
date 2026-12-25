package com.wf.combinedassault.rail.station;

import com.wf.combinedassault.rail.RailLevel;
import com.wf.combinedassault.rail.geom.TrackSample;
import com.wf.combinedassault.rail.map.RailMap;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** Click straight, level track: the station goes over it, cabinet on the player's side. */
public class StationItem extends BlockItem {

    private static final double REACH = 2;
    /** sin of the largest angle off north-south or east-west. */
    private static final double SKEW = 0.05;
    private static final double RISE = 0.15;

    public StationItem(StationBlock block, Properties properties) {
        super(block, properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("item." + BuiltInRegistries.ITEM.getKey(this).toLanguageKey() + ".hint").withStyle(ChatFormatting.GRAY));
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        if (context.getLevel() instanceof ServerLevel level && context.getPlayer() instanceof ServerPlayer player) {
            Vec3 at = context.getClickLocation(), from = player.position();
            ItemStack stack = context.getItemInHand();
            level.getServer().execute(() -> {
                Spot spot = spot(RailLevel.get(level).map(), at, from);
                RailLevel.onOwner(level, BlockPos.containing(at), () -> {
                    Component refusal = spot.refusal() != null ? spot.refusal() : place(level, spot);
                    if (refusal != null) {
                        player.displayClientMessage(refusal, true);
                    } else if (stack.is(this)) {
                        stack.consume(1, player);
                    }
                });
            });
        }
        return InteractionResult.sidedSuccess(context.getLevel().isClientSide);
    }

    public record Spot(BlockPos middle, Direction lift, @Nullable Component refusal) {
    }

    /** Main thread. */
    public Spot spot(RailMap map, Vec3 at, Vec3 from) {
        RailMap.Hit hit = map.nearest(at.x, at.y, at.z, REACH);
        if (hit == null) {
            return new Spot(null, null, Component.translatable("rail.combinedassault.no_track"));
        }
        TrackSample s = new TrackSample(), end = new TrackSample();
        map.path(hit.edge()).sample(hit.chainage(), s);
        double half = ((StationBlock) getBlock()).frame.half();
        for (double way = -half; way <= half; way += half / 3) {
            double along = Math.clamp(hit.chainage() + way, 0, map.path(hit.edge()).length());
            map.path(hit.edge()).sample(along, end);
            boolean alongZ = Math.abs(Math.cos(end.heading)) < SKEW, alongX = Math.abs(Math.sin(end.heading)) < SKEW;
            if (!alongZ && !alongX || Math.abs(end.y - s.y) > RISE) {
                return new Spot(null, null, Component.translatable("rail.combinedassault.not_straight", (int) (2 * half)));
            }
        }
        boolean alongZ = Math.abs(Math.cos(s.heading)) < SKEW;
        Direction lift = alongZ ? from.x > s.x ? Direction.EAST : Direction.WEST : from.z > s.z ? Direction.SOUTH : Direction.NORTH;
        return new Spot(BlockPos.containing(s.x, s.y + 0.01, s.z), lift, null);
    }

    @Nullable
    public Component place(ServerLevel level, Spot spot) {
        StationBlock block = (StationBlock) getBlock();
        if (!block.hasRoom(level, spot.middle(), spot.lift())) {
            return Component.translatable("rail.combinedassault.loader_no_room");
        }
        block.build(level, spot.middle(), spot.lift());
        return null;
    }
}
