package com.wf.combinedassault.rail;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.rail.plan.RoutePlan;
import com.wf.combinedassault.rail.plan.Section;
import com.wf.combinedassault.rail.car.RailCar;
import com.wf.combinedassault.rail.consist.Controls;
import com.wf.combinedassault.rail.geom.TrackPath;
import com.wf.combinedassault.rail.geom.TrackSample;
import com.wf.combinedassault.rail.map.Pose;
import com.wf.combinedassault.rail.map.RailMap;
import com.wf.combinedassault.rail.net.RailNetwork;
import com.wf.combinedassault.rail.net.TrackCursor;
import com.wf.combinedassault.rail.train.Train;
import com.wf.wflib.build.api.WorkBases;
import com.wf.wflib.rail.api.Alignment;
import com.wf.wflib.rail.api.Routes;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.DoubleBinaryOperator;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/** Drill locomotives at work: each builds a planned route from the open end of the track behind it. Main thread. */
public final class TrackBuilder {

    /** {@code NO_WAY}: no track fits the route from here; {@code BARRED}: someone else's ground. */
    public enum State {
        PLANNING, MOVING, WORKING, NO_TRACK, NO_BLOCKS, NO_POWER, OBSTRUCTED, BARRED, NO_WAY, PIERS;

        public Component text() {
            return Component.translatable("screen.track_build.state." + name().toLowerCase(Locale.ROOT), Math.round(RailMap.MAX_GRADE * 100));
        }

        /** Goes on by itself. */
        private boolean busy() {
            return this == PLANNING || this == MOVING || this == WORKING || this == PIERS;
        }
    }

    public static final TagKey<net.minecraft.world.item.Item> FILL = TagKey.create(Registries.ITEM, CombinedAssault.modLocation("track_fill"));
    /** Set into a tunnel's roof when carried. */
    private static final TagKey<net.minecraft.world.item.Item> LAMP = TagKey.create(Registries.ITEM, CombinedAssault.modLocation("track_lamp"));
    /** Blocks dug or placed a tick, and blocks looked at. */
    private static final int WORK = 4;
    private static final int LOOKS = 400;
    /** From the cutting head to the end of the track, m: stands there; works up to there. */
    private static final double STAND = 2;
    private static final double REACH = 6;
    private static final double CRAWL = 1.4;
    private static final int RETRY = 40;
    private static final double MARK = 6;
    /** How far ahead of the drill drones build piers, m. */
    private static final double AHEAD = 96;

    private final RailLevel rail;
    private final ServerLevel level;
    private final Map<UUID, Job> jobs = new LinkedHashMap<>();
    /** By pylon car. */
    private final Map<UUID, DroneCrew> crews = new HashMap<>();

    private static final class Job {
        final UUID route;
        final UUID asker;
        /** Told the asker since the last piece laid. */
        State told;
        State state = State.PLANNING;
        /** Null until planned. */
        List<TrackPath> pieces;
        DroneCrew.Bridges bridges;
        int next;
        List<Section.Cell> cells;
        int cell;
        boolean busy;
        long notBefore;

        Job(UUID route, UUID asker) {
            this.route = route;
            this.asker = asker;
        }
    }

    TrackBuilder(RailLevel rail, ServerLevel level) {
        this.rail = rail;
        this.level = level;
    }

    /** {@code route} null stops it; {@code asker}: player told why it halts, or null. */
    public void build(UUID car, UUID route, UUID asker) {
        DroneCrew crew = crew(car);
        if (crew != null) {
            crew.dismiss(level);
        }
        if (route == null) {
            jobs.remove(car);
        } else {
            jobs.put(car, new Job(route, asker));
        }
    }

    /** Null when it builds nothing. */
    public State state(UUID car) {
        Job job = jobs.get(car);
        return job == null ? null : job.state;
    }

    /** Null when it builds nothing. */
    public UUID route(UUID car) {
        Job job = jobs.get(car);
        return job == null ? null : job.route;
    }


    /** The first in the train of {@code car}; null = none. */
    private DroneCrew crew(UUID car) {
        Train train = rail.trains().of(car);
        return train == null ? null : train.cars().stream().map(c -> crews.get(c.id())).filter(Objects::nonNull).findFirst().orElse(null);
    }

    private void crews(RailTraffic traffic, long now) {
        Set<UUID> here = new HashSet<>();
        traffic.live.forEach((id, car) -> {
            RailTraffic.Place place = traffic.place(id);
            Train train = rail.trains().of(id);
            if (car.drones() == 0 || car.isRemoved() || place == null || train == null) {
                return;
            }
            here.add(id);
            DroneCrew crew = crews.computeIfAbsent(id, DroneCrew::new);
            crew.tick(level, car, place, train.cars().stream().map(c -> traffic.live.get(c.id())).filter(Objects::nonNull).toList());
            if (now % 20 == 0 && crew.away() > 0) {
                rail.keep(new ChunkPos(BlockPos.containing(place.x(), place.y(), place.z())), 1);
            }
        });
        crews.keySet().removeIf(id -> {
            if (here.contains(id)) {
                return false;
            }
            WorkBases.remove(id);
            return true;
        });
        traffic.away = crews.entrySet().stream().collect(Collectors.toUnmodifiableMap(Map.Entry::getKey, e -> e.getValue().away()));
    }

    /** Piers for the bridges the drill comes to next. */
    private void bridge(RailTraffic traffic, DroneCrew crew, Job job, UUID faction, long now) {
        TrackSample s = new TrackSample();
        double ahead = 0;
        for (int i = job.next; i < job.pieces.size() && ahead < AHEAD; i++) {
            TrackPath piece = job.pieces.get(i);
            boolean loaded = true;
            for (double at : new double[] {0, 0.5, 1}) {
                piece.sample(piece.length() * at, s);
                BlockPos pos = BlockPos.containing(s.x, s.y, s.z);
                if (now % 20 == 0) {
                    rail.keep(new ChunkPos(pos), 1);
                }
                loaded &= level.isLoaded(pos);
            }
            piece.sample(piece.length() / 2, s);
            if (loaded) {
                job.bridges.prepare(level, traffic, crew, i, piece, faction, BlockPos.containing(s.x, s.y, s.z));
            }
            ahead += piece.length();
        }
    }

    void tick(RailTraffic traffic) {
        long now = level.getGameTime();
        crews(traffic, now);
        jobs.entrySet().removeIf(e -> rail.trains().of(e.getKey()) == null || !step(traffic, e.getKey(), e.getValue(), now));
        jobs.values().forEach(this::tell);
        traffic.digging = jobs.entrySet().stream().filter(e -> e.getValue().state == State.WORKING).map(Map.Entry::getKey)
                .collect(Collectors.toUnmodifiableSet());
    }

    private void tell(Job job) {
        if (job.asker == null || job.state.busy() || job.state == job.told) {
            return;
        }
        job.told = job.state;
        ServerPlayer asker = level.getServer().getPlayerList().getPlayer(job.asker);
        if (asker != null) {
            asker.displayClientMessage(Component.translatable("rail.combinedassault.drill", job.state.text()), false);
        }
    }

    /** False when there is nothing left to do. */
    private boolean step(RailTraffic traffic, UUID car, Job job, long now) {
        RailTraffic.Place place = traffic.place(car);
        if (place == null) {
            return true;
        }
        if (now % 20 == 0) {
            rail.keep(new ChunkPos(BlockPos.containing(place.x(), place.y(), place.z())), 1);
            if (job.pieces != null && job.next < job.pieces.size()) {
                TrackSample ahead = new TrackSample();
                TrackPath piece = job.pieces.get(job.next);
                piece.sample(piece.length(), ahead);
                rail.keep(new ChunkPos(BlockPos.containing(ahead.x, ahead.y, ahead.z)), 1);
            }
        }
        Alignment route = Routes.get(level, job.route);
        if (route == null) {
            return false;
        }
        DroneCrew crew = job.pieces == null ? null : crew(car);
        if (crew != null) {
            bridge(traffic, crew, job, route.ownerFaction(), now);
        }
        if (job.busy || now < job.notBefore) {
            return true;
        }
        if (job.pieces == null) {
            plan(traffic, car, job, route);
            return true;
        }
        if (job.next == job.pieces.size()) {
            return false;
        }
        TrackPath piece = job.pieces.get(job.next);
        if (gap(traffic, car, piece) > REACH) {
            job.state = rail.trains().of(car).cars().stream().anyMatch(c -> traffic.orders.getOrDefault(c.id(), RailTraffic.Order.NONE).output() > 0)
                    ? State.MOVING : State.NO_POWER;
            return true;
        }
        if (job.cells == null) {
            List<Section.Cell> cells = Section.of(piece);
            if (barred(cells, route.ownerFaction())) {
                job.state = State.BARRED;
                job.notBefore = now + RETRY;
                return true;
            }
            TrackBuilder.State held = crew == null ? null : job.bridges.hold(level, crew, job.next);
            if (held != null) {
                job.state = held;
                return true;
            }
            job.cells = cells;
            job.cell = 0;
        }
        List<RailCar> holds = rail.trains().of(car).cars().stream().map(c -> traffic.live.get(c.id())).toList();
        if (holds.contains(null)) {
            return true;
        }
        job.busy = true;
        int from = job.cell;
        List<Section.Cell> cells = job.cells;
        RailLevel.onOwner(level, BlockPos.containing(place.x(), place.y(), place.z()), () -> {
            Done done = work(cells, from, holds, piece.length());
            traffic.ask(r -> finish(job, piece, done));
        });
        return true;
    }

    /** {@code state}: why it stopped, null = the piece is ready and paid for. */
    private record Done(int cell, State state) {
    }

    private void finish(Job job, TrackPath piece, Done done) {
        job.busy = false;
        job.cell = done.cell();
        if (done.state() != null) {
            job.state = done.state();
            job.notBefore = done.state() == State.WORKING ? 0 : level.getGameTime() + RETRY;
            return;
        }
        if (rail.lay(piece) != null) {
            // Something moved in, or the network changed: look again from where the track ends now.
            job.state = State.OBSTRUCTED;
            job.pieces = null;
            job.cells = null;
            job.notBefore = level.getGameTime() + RETRY;
            return;
        }
        TrackSample s = new TrackSample();
        for (double at = 0; at < piece.length(); at += MARK) {
            piece.sample(at, s);
            Routes.laid(level, job.route, s.x, s.z);
        }
        job.next++;
        job.told = null;
        job.cells = null;
        job.state = State.MOVING;
    }

    /** The thread that owns the ground there. */
    private Done work(List<Section.Cell> cells, int from, List<RailCar> holds, double length) {
        if (holds.stream().anyMatch(RailCar::isRemoved)) {
            return new Done(from, State.WORKING);
        }
        int left = WORK;
        for (int i = from; i < cells.size(); i++) {
            Section.Cell cell = cells.get(i);
            BlockPos pos = cell.pos();
            if (left == 0 || i - from == LOOKS || !level.isLoaded(pos)) {
                return new Done(i, State.WORKING);
            }
            BlockState there = level.getBlockState(pos);
            if (there.is(RailContent.TRACK)) {
                continue;
            }
            boolean fluid = !there.getFluidState().isEmpty();
            if (cell.kind() == Section.Kind.LAMP) {
                if (there.isAir() || there.hasBlockEntity() || there.getLightEmission(level, pos) > 0) {
                    continue;
                }
                ItemStack lamp = take(holds, stack -> stack.is(LAMP) && stack.getItem() instanceof BlockItem, 1);
                if (lamp == null) {
                    continue;
                }
                Block.getDrops(there, level, pos, null).forEach(drop -> store(holds, drop));
                level.setBlock(pos, ((BlockItem) lamp.getItem()).getBlock().defaultBlockState(), Block.UPDATE_ALL);
                left--;
                continue;
            }
            if (cell.kind() == Section.Kind.OPEN) {
                if (there.isAir()) {
                    continue;
                }
                if (there.hasBlockEntity() || there.getDestroySpeed(level, pos) < 0) {
                    return new Done(i, State.OBSTRUCTED);
                }
                if (!(fluid && there.canBeReplaced())) {
                    Block.getDrops(there, level, pos, null).forEach(drop -> store(holds, drop));
                }
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            } else {
                boolean sound = cell.kind() == Section.Kind.FLOOR ? there.isFaceSturdy(level, pos, Direction.UP)
                        : !fluid && !(there.getBlock() instanceof FallingBlock);
                if (sound) {
                    continue;
                }
                if (there.hasBlockEntity()) {
                    return new Done(i, State.OBSTRUCTED);
                }
                ItemStack block = take(holds, stack -> stack.is(FILL) && stack.getItem() instanceof BlockItem, 1);
                if (block == null) {
                    return new Done(i, State.NO_BLOCKS);
                }
                level.setBlock(pos, ((BlockItem) block.getItem()).getBlock().defaultBlockState(), Block.UPDATE_ALL);
            }
            left--;
        }
        return new Done(cells.size(), take(holds, stack -> stack.is(RailContent.TRACK_ITEM.get()), Price.items(length)) == null
                ? State.NO_TRACK : null);
    }

    /** All of {@code count} or nothing; null = not there. */
    private static ItemStack take(List<RailCar> holds, Predicate<ItemStack> wanted, int count) {
        int there = 0;
        for (RailCar car : holds) {
            for (int i = 0; i < car.getContainerSize(); i++) {
                there += wanted.test(car.getItem(i)) ? car.getItem(i).getCount() : 0;
            }
        }
        if (there < count) {
            return null;
        }
        ItemStack out = null;
        for (RailCar car : holds) {
            for (int i = 0; i < car.getContainerSize() && count > 0; i++) {
                if (wanted.test(car.getItem(i))) {
                    out = car.removeItem(i, Math.min(count, car.getItem(i).getCount()));
                    count -= out.getCount();
                }
            }
        }
        return out;
    }

    /** What finds no room is tipped. */
    private static void store(List<RailCar> holds, ItemStack stack) {
        for (boolean empty : new boolean[] {false, true}) {
            for (RailCar car : holds) {
                for (int i = 0; i < car.getContainerSize() && !stack.isEmpty(); i++) {
                    ItemStack there = car.getItem(i);
                    if (empty && there.isEmpty()) {
                        car.setItem(i, stack.split(stack.getMaxStackSize()));
                    } else if (!empty && ItemStack.isSameItemSameComponents(there, stack)) {
                        int fits = Math.min(stack.getCount(), there.getMaxStackSize() - there.getCount());
                        if (fits > 0) {
                            car.setItem(i, there.copyWithCount(there.getCount() + fits));
                            stack.shrink(fits);
                        }
                    }
                }
            }
        }
    }

    private boolean barred(List<Section.Cell> cells, UUID faction) {
        Set<ChunkPos> seen = new HashSet<>();
        for (Section.Cell cell : cells) {
            ChunkPos chunk = new ChunkPos(cell.pos());
            if (seen.add(chunk) && !Routes.territory(level, faction, cell.pos()).allowed()) {
                return true;
            }
        }
        return false;
    }

    private void plan(RailTraffic traffic, UUID car, Job job, Alignment route) {
        job.state = State.PLANNING;
        job.busy = true;
        Pose end = openEnd(car);
        DoubleBinaryOperator ground = ground();
        Util.backgroundExecutor().execute(() -> {
            List<TrackPath> pieces = RoutePlan.from(end, route, ground);
            traffic.ask(r -> {
                job.busy = false;
                DroneCrew crew = crew(car);
                if (crew != null) {
                    crew.dismiss(level);
                }
                job.pieces = pieces;
                job.bridges = new DroneCrew.Bridges();
                job.next = 0;
                if (pieces == null) {
                    job.state = State.NO_WAY;
                    job.notBefore = level.getGameTime() + RETRY * 5;
                }
            });
        });
    }

    /** As generated: the route runs through ground that is not loaded. */
    private DoubleBinaryOperator ground() {
        var chunks = level.getChunkSource();
        var random = chunks.randomState();
        return (x, z) -> {
            int bx = (int) Math.floor(x);
            int bz = (int) Math.floor(z);
            int bottom = chunks.getGenerator().getBaseHeight(bx, bz, Heightmap.Types.OCEAN_FLOOR_WG, level, random);
            int surface = chunks.getGenerator().getBaseHeight(bx, bz, Heightmap.Types.WORLD_SURFACE_WG, level, random);
            return surface > bottom ? surface + 2 : bottom;
        };
    }

    /** Where the track behind {@code car} ends, facing out of it. */
    private Pose openEnd(UUID car) {
        Train train = rail.trains().of(car);
        int i = train.indexOf(car);
        RailNetwork net = rail.map().net();
        TrackCursor at = train.path().cursor(train.consist().position(i));
        int edge = at.edge;
        boolean rising = at.forward == train.cars().get(i).turned();
        Set<Integer> passed = new HashSet<>();
        for (int out = net.exitAt(RailNetwork.end(edge, rising)); out != -1 && passed.add(edge); out = net.exitAt(RailNetwork.end(edge, rising))) {
            edge = RailNetwork.edgeOf(out);
            rising = !RailNetwork.atTo(out);
        }
        TrackPath path = rail.map().path(edge);
        TrackSample s = new TrackSample();
        path.sample(rising ? path.length() : 0, s);
        return rising ? Pose.of(s) : Pose.of(s).turned();
    }

    private double gap(RailTraffic traffic, UUID car, TrackPath piece) {
        RailTraffic.Place place = traffic.place(car);
        Train train = rail.trains().of(car);
        TrackSample s = new TrackSample();
        piece.sample(0, s);
        return new Vec3(s.x, s.y, s.z).distanceTo(new Vec3(place.x(), place.y(), place.z())) - train.consist().length(train.indexOf(car)) / 2;
    }

    /** Null unless a drill of this train has track to go to. */
    Controls drive(RailTraffic traffic, Train train) {
        for (int i = 0; i < train.cars().size(); i++) {
            Train.Car car = train.cars().get(i);
            Job job = jobs.get(car.id());
            RailTraffic.Place place = traffic.place(car.id());
            if (job == null || place == null) {
                continue;
            }
            Controls out = new Controls();
            out.lead = i;
            out.reverser = car.turned() ? 1 : -1;
            double left = job.pieces == null || job.next == job.pieces.size() ? 0 : gap(traffic, car.id(), job.pieces.get(job.next)) - STAND;
            double speed = left <= 0 ? 0 : Math.min(CRAWL, Math.sqrt(0.3 * left));
            if (speed == 0 || -place.speed() > speed + 0.3) {
                out.trainBrake = 0.5;
                out.locoBrake = 1;
            } else if (-place.speed() < speed) {
                out.throttle = 0.3;
            }
            return out;
        }
        return null;
    }

    ListTag save() {
        ListTag out = new ListTag();
        jobs.forEach((car, job) -> {
            CompoundTag tag = new CompoundTag();
            tag.putUUID("car", car);
            tag.putUUID("route", job.route);
            if (job.asker != null) {
                tag.putUUID("asker", job.asker);
            }
            out.add(tag);
        });
        return out;
    }

    void load(ListTag list) {
        for (Tag each : list) {
            CompoundTag tag = (CompoundTag) each;
            build(tag.getUUID("car"), tag.getUUID("route"), tag.hasUUID("asker") ? tag.getUUID("asker") : null);
        }
    }
}
