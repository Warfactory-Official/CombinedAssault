package com.wf.combinedassault.rail;

import com.wf.combinedassault.rail.geom.TrackPath;
import com.wf.combinedassault.rail.geom.TrackSample;
import com.wf.combinedassault.rail.map.Pose;
import com.wf.combinedassault.rail.map.RailMap;
import com.wf.wflib.platform.nbt.Nbt;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Optional;

/** Click to start or to continue existing track, click again to lay up to there, sneak-click to start over. */
public class TrackItem extends Item {

    private static final double REACH = 1.5;
    private static final double HEADING_STEP = Math.PI / 12;
    private static final String START = "track_start";

    public TrackItem(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(RailBlockItem.hint("item.combinedassault.track.hint"));
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        if (context.getLevel() instanceof ServerLevel level && context.getPlayer() instanceof ServerPlayer player) {
            Vec3 at = context.getClickLocation();
            ItemStack stack = context.getItemInHand();
            double heading = Math.toRadians(player.getYRot() + 90);
            boolean clear = player.isSecondaryUseActive();
            Pose start = start(stack);
            int held = Price.held(player, this);
            if (clear && start == null) {
                level.getServer().execute(() -> {
                    RailLevel.TakenUp taken = RailLevel.get(level).takeUp(at, REACH);
                    RailLevel.onOwner(level, player.blockPosition(), () -> {
                        taken.items().forEach((item, count) -> Price.give(player, item, count));
                        player.displayClientMessage(taken.message(), true);
                    });
                });
                return InteractionResult.SUCCESS;
            }
            level.getServer().execute(() -> {
                Click click = clear ? new Click(null, Component.translatable("rail.combinedassault.cleared"), 0)
                        : click(RailLevel.get(level), start, at, heading, held);
                RailLevel.onOwner(level, player.blockPosition(), () -> {
                    setStart(stack, click.next());
                    Price.take(player, stack, click.cost());
                    player.displayClientMessage(click.message(), true);
                });
            });
        }
        return InteractionResult.SUCCESS;
    }

    /** {@code cost}: track items used. */
    public record Click(Pose next, Component message, int cost) {
    }

    /** Main thread. {@code held}: track items to pay with. */
    public static Click click(RailLevel rail, Pose start, Vec3 at, double heading, int held) {
        if (start == null) {
            if (rail.repair(at.x, at.y, at.z, REACH)) {
                return new Click(null, Component.translatable("rail.combinedassault.repaired"), 0);
            }
            Pose snapped = rail.map().snap(at.x, at.y, at.z, heading, REACH);
            return new Click(snapped != null ? snapped : new Pose(Math.floor(at.x) + 0.5, at.y, Math.floor(at.z) + 0.5,
                    Math.round(heading / HEADING_STEP) * HEADING_STEP, 0), Component.translatable("rail.combinedassault.start"), 0);
        }
        Optional<TrackPath> path = plan(rail.map(), start, at);
        if (path.isEmpty()) {
            return new Click(start, Component.translatable("rail.combinedassault.no_curve"), 0);
        }
        int cost = Price.items(path.get().length());
        if (cost > held) {
            return new Click(start, Component.translatable("rail.combinedassault.too_few", cost, held), 0);
        }
        Component refusal = rail.lay(path.get());
        if (refusal != null) {
            return new Click(start, refusal, 0);
        }
        TrackSample end = new TrackSample();
        path.get().sample(path.get().length(), end);
        return new Click(new Pose(end.x, end.y, end.z, end.heading, end.grade),
                Component.translatable("rail.combinedassault.laid", Math.round(path.get().length())), cost);
    }

    public static Optional<TrackPath> plan(RailMap map, Pose start, Vec3 at) {
        Pose target = map.snapTarget(at.x, at.y, at.z, Math.atan2(at.z - start.z(), at.x - start.x()), REACH);
        if (target != null) {
            return RailMap.toPose(start, target);
        }
        return RailMap.toPoint(start, Math.floor(at.x) + 0.5, at.y, Math.floor(at.z) + 0.5);
    }

    public static Pose start(ItemStack stack) {
        CompoundTag tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        if (!Nbt.contains(tag, START)) {
            return null;
        }
        CompoundTag s = Nbt.getCompound(tag, START);
        return new Pose(Nbt.getDouble(s, "x"), Nbt.getDouble(s, "y"), Nbt.getDouble(s, "z"), Nbt.getDouble(s, "heading"),
                Nbt.getDouble(s, "grade"));
    }

    private static void setStart(ItemStack stack, Pose pose) {
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
            tag.remove(START);
            if (pose != null) {
                CompoundTag s = new CompoundTag();
                s.putDouble("x", pose.x());
                s.putDouble("y", pose.y());
                s.putDouble("z", pose.z());
                s.putDouble("heading", pose.heading());
                s.putDouble("grade", pose.grade());
                tag.put(START, s);
            }
        });
    }
}
