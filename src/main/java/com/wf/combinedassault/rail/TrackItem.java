package com.wf.combinedassault.rail;

import com.wf.combinedassault.rail.geom.TrackPath;
import com.wf.combinedassault.rail.geom.TrackSample;
import com.wf.combinedassault.rail.map.Pose;
import com.wf.combinedassault.rail.map.RailMap;
import com.wf.combinedassault.rail.map.TrackKind;
import com.wf.wflib.platform.nbt.Nbt;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import com.wf.combinedassault.rail.consist.CarSpec;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Click to start or to continue existing track, click again to lay up to there, sneak-click to start over. */
public class TrackItem extends Item {

    private static final double REACH = 1.5;
    private static final double HEADING_STEP = Math.PI / 12;
    private static final String START = "track_start";
    private static final String TRACKS = "tracks";

    /** From the ground clicked to a girder's underside. */
    private static final int HIGH = 9;

    public final TrackKind kind;

    public TrackItem(TrackKind kind, Properties properties) {
        super(properties);
        this.kind = kind;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(RailBlockItem.hint(getDescriptionId() + ".hint"));
        if (tracks(stack) > 1) {
            lines.add(Component.translatable("rail.combinedassault.tracks", tracks(stack)));
        }
    }

    /** Sneak-click into the air: lays one more side by side, after the most one again. */
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (kind != TrackKind.RAILS || !player.isSecondaryUseActive()) {
            return InteractionResultHolder.pass(stack);
        }
        if (!level.isClientSide()) {
            int tracks = tracks(stack) % CarSpec.MOST_TRACKS + 1;
            setTracks(stack, tracks);
            player.displayClientMessage(Component.translatable("rail.combinedassault.tracks", tracks), true);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
    }

    /** Laid side by side with every click, the first where it is clicked, the others to its right. */
    public static int tracks(ItemStack stack) {
        CompoundTag tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        return Nbt.contains(tag, TRACKS) ? Nbt.getInt(tag, TRACKS) : 1;
    }

    public static void setTracks(ItemStack stack, int tracks) {
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
            tag.remove(TRACKS);
            if (tracks > 1) {
                tag.putInt(TRACKS, tracks);
            }
        });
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
            int tracks = tracks(stack);
            if (clear && start == null) {
                level.getServer().execute(() -> {
                    RailLevel.TakenUp taken = RailLevel.get(level).takeUp(kind, at, REACH);
                    RailLevel.onOwner(level, player.blockPosition(), () -> {
                        taken.items().forEach((item, count) -> Price.give(player, item, count));
                        player.displayClientMessage(taken.message(), true);
                    });
                });
                return InteractionResult.SUCCESS;
            }
            level.getServer().execute(() -> {
                Click click = clear ? new Click(null, Component.translatable("rail.combinedassault.cleared"), 0)
                        : click(kind, RailLevel.get(level), start, at, heading, held, tracks);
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
        return click(TrackKind.RAILS, rail, start, at, heading, held, 1);
    }

    public static Click click(TrackKind kind, RailLevel rail, Pose start, Vec3 clicked, double heading, int held, int tracks) {
        Vec3 at = aim(kind, rail.map(), clicked);
        if (start == null) {
            if (rail.repair(kind, at.x, at.y, at.z, REACH)) {
                return new Click(null, Component.translatable("rail.combinedassault.repaired"), 0);
            }
            Pose snapped = rail.map().snap(kind, at.x, at.y, at.z, heading, REACH);
            Vec3 free = free(kind, at);
            return new Click(snapped != null ? snapped : new Pose(free.x, free.y, free.z,
                    Math.round(heading / HEADING_STEP) * HEADING_STEP, 0), Component.translatable("rail.combinedassault.start"), 0);
        }
        List<TrackPath> paths = plan(kind, rail.map(), start, clicked, tracks);
        if (paths.isEmpty()) {
            return new Click(start, Component.translatable("rail.combinedassault.no_curve"), 0);
        }
        int cost = paths.stream().mapToInt(each -> Price.items(each.length())).sum();
        if (cost > held) {
            return new Click(start, Component.translatable("rail.combinedassault.too_few", cost, held), 0);
        }
        Component refusal = rail.lay(kind, paths);
        if (refusal != null) {
            return new Click(start, refusal, 0);
        }
        TrackPath path = paths.getFirst();
        TrackSample end = new TrackSample();
        path.sample(path.length(), end);
        return new Click(new Pose(end.x, end.y, end.z, end.heading, end.grade),
                Component.translatable("rail.combinedassault.laid", Math.round(path.length())), cost);
    }

    /** The track clicked first, then those to its right; empty unless all of them can be laid in one piece each. */
    public static List<TrackPath> plan(TrackKind kind, RailMap map, Pose start, Vec3 clicked, int tracks) {
        Optional<TrackPath> first = plan(kind, map, start, clicked);
        if (first.isEmpty()) {
            return List.of();
        }
        List<TrackPath> out = new ArrayList<>(List.of(first.get()));
        for (int track = 1; track < tracks; track++) {
            Optional<TrackPath> next = first.get().parallel(track * CarSpec.SPACING);
            if (next.isEmpty()) {
                return List.of();
            }
            out.add(next.get());
        }
        return out;
    }

    private static Optional<TrackPath> plan(TrackKind kind, RailMap map, Pose start, Vec3 clicked) {
        Vec3 at = aim(kind, map, clicked);
        Pose target = map.snapTarget(kind, at.x, at.y, at.z, Math.atan2(at.z - start.z(), at.x - start.x()), REACH);
        Vec3 free = free(kind, at);
        return target != null ? RailMap.toPose(kind, start, target) : RailMap.toPoint(kind, start, free.x, free.y, free.z);
    }

    private static Vec3 free(TrackKind kind, Vec3 at) {
        return kind == TrackKind.RAILS ? new Vec3(Math.floor(at.x) + 0.5, at.y, Math.floor(at.z) + 0.5) : at;
    }

    /** Where track ends when {@code clicked}: a girder's middle runs between blocks, high above or along the one already there. */
    private static Vec3 aim(TrackKind kind, RailMap map, Vec3 clicked) {
        if (kind == TrackKind.RAILS) {
            return clicked;
        }
        RailMap.Hit there = map.overhead(clicked.x, clicked.y, clicked.z, REACH + 1);
        if (there != null) {
            TrackSample s = new TrackSample();
            map.path(there.edge()).sample(there.chainage(), s);
            return new Vec3(s.x, s.y, s.z);
        }
        return new Vec3(Math.round(clicked.x), Math.round(clicked.y) + HIGH + TrackKind.UNDERSIDE, Math.round(clicked.z));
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
