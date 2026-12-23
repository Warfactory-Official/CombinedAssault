package com.wf.combinedassault.rail;

import com.wf.combinedassault.rail.car.RailCar;
import com.wf.combinedassault.rail.geom.TrackPath;
import com.wf.combinedassault.rail.plan.Piers;
import com.wf.wflib.build.api.BuildJobs;
import com.wf.wflib.build.api.WorkBase;
import com.wf.wflib.build.api.WorkBases;
import com.wf.wflib.drone.api.DroneDispatchers;
import com.wf.wflib.recon.api.ReconOwners;
import com.wf.wflib.work.api.WorkData;
import com.wf.wflib.work.api.WorkJob;
import com.wf.wflib.work.api.WorkStatus;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.Container;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** The construction drones of one pylon car. */
final class DroneCrew implements WorkBase {

    /** Reach for blueprints nobody sent it to, m. */
    private static final double RANGE = 128;
    private static final double CRUISE = 10;
    private static final int LAUNCH = 30;
    /** Ticks until a lost drone is replaced. */
    private static final int REBUILD = 6000;
    /** Ticks without a block placed after which the drill stops waiting. */
    private static final int STALL = 1200;
    /** Above the rails, m (model: tools/internal/model_rail.py). */
    private static final double DECK = 1.4;

    private final UUID car;
    private volatile Vec3 pad = Vec3.ZERO;
    private volatile List<RailCar> stores = List.of();
    private volatile UUID side;
    /** Drones in the air, and when the lost ones are replaced. */
    private final Set<UUID> out = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Long> lost = new ConcurrentHashMap<>();
    private volatile boolean covered;
    /** The last look at the hold found something for a job. */
    private volatile boolean supplied;
    private volatile boolean looking;

    DroneCrew(UUID car) {
        this.car = car;
    }

    @Override
    public UUID id() {
        return car;
    }

    @Override
    public Vec3 pad() {
        return pad;
    }

    @Override
    public List<? extends Container> stores() {
        return stores.stream().filter(c -> !c.isRemoved()).toList();
    }

    @Override
    public boolean takes(WorkJob job) {
        return Vec3.atCenterOf(job.centre()).distanceTo(pad) < RANGE && DroneDispatchers.permits(BuildJobs.factionOf(job), side);
    }

    @Override
    public void home(UUID drone) {
        out.remove(drone);
    }

    int away() {
        return out.size();
    }

    /** Main thread. */
    void tick(ServerLevel level, RailCar pylon, RailTraffic.Place place, List<RailCar> train) {
        pad = new Vec3(place.x(), place.y() + DECK, place.z());
        stores = train;
        WorkBases.put(this);
        long now = level.getGameTime();
        Set<UUID> seen = WorkBases.drones(level, car);
        out.addAll(seen);
        for (UUID drone : List.copyOf(out)) {
            if (!seen.contains(drone) && out.remove(drone)) {
                lost.put(drone, now + REBUILD);
            }
        }
        lost.values().removeIf(at -> now >= at);
        if (now % LAUNCH != 0 || looking) {
            return;
        }
        List<WorkJob> open = WorkBases.jobs(level, car).stream().filter(WorkJob::workable).toList();
        if (open.isEmpty()) {
            return;
        }
        looking = true;
        RailLevel.onOwner(level, BlockPos.containing(pad), () -> {
            look(level, pylon, open);
            looking = false;
        });
    }

    /** The thread that owns the car. */
    private void look(ServerLevel level, RailCar pylon, List<WorkJob> open) {
        if (pylon.isRemoved()) {
            return;
        }
        side = ReconOwners.owningEntity(pylon);
        covered = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(pad.x), (int) Math.floor(pad.z)) > pad.y + 1;
        WorkJob job = open.stream().filter(j -> WorkBases.needs(level, j).stream().anyMatch(this::holds)).findFirst().orElse(null);
        supplied = job != null;
        if (job != null && !covered && out.size() + lost.size() < pylon.drones()) {
            out.add(WorkBases.launch(level, this, job, CRUISE));
        }
    }

    private boolean holds(Item item) {
        return stores.stream().anyMatch(c -> !c.isRemoved() && c.countItem(item) > 0);
    }

    void dismiss(ServerLevel level) {
        own(level).forEach(job -> WorkData.get(level).cancel(job.id()));
    }

    private List<WorkJob> own(ServerLevel level) {
        return WorkBases.jobs(level, car).stream().filter(job -> car.equals(BuildJobs.baseOf(job))).toList();
    }

    /** The piers of one planned route. */
    static final class Bridges {
        private final Map<Integer, Set<BlockPos>> cells = new ConcurrentHashMap<>();
        private final Map<Integer, UUID> jobs = new HashMap<>();
        private final Map<Integer, Item> of = new HashMap<>();
        private int done;
        private long moved;
        private boolean busy;

        /** What keeps the drill from laying {@code piece}; null = nothing. */
        TrackBuilder.State hold(ServerLevel level, DroneCrew crew, int piece) {
            Set<BlockPos> piers = cells.get(piece);
            if (piers == null) {
                return TrackBuilder.State.PLANNING;
            }
            if (piers.isEmpty() || crew.covered) {
                return null;
            }
            UUID id = jobs.get(piece);
            WorkJob job = id == null ? null : WorkData.get(level).byId(id);
            if (id == null) {
                return TrackBuilder.State.NO_BLOCKS;
            }
            if (job == null || job.over()) {
                return null;
            }
            long now = level.getGameTime();
            if (job.queue().done() != done || moved == 0) {
                done = job.queue().done();
                moved = now;
            }
            if (!crew.supplied && crew.out.isEmpty()) {
                moved = now;
                return TrackBuilder.State.NO_BLOCKS;
            }
            return now - moved > STALL ? null : TrackBuilder.State.PIERS;
        }

        /** Main thread. Looks at the ground under {@code path} once it is loaded, then has its piers built. */
        void prepare(ServerLevel level, RailTraffic traffic, DroneCrew crew, int piece, TrackPath path, UUID faction, BlockPos middle) {
            if (busy) {
                return;
            }
            Set<BlockPos> piers = cells.get(piece);
            if (piers == null) {
                busy = true;
                RailLevel.onOwner(level, middle, () -> {
                    Set<BlockPos> found = Piers.under(path, pos -> ground(level, pos), pos -> level.getBlockState(pos).canBeReplaced());
                    traffic.ask(r -> {
                        cells.put(piece, found);
                        busy = false;
                    });
                });
            } else if (!piers.isEmpty() && level.getGameTime() % LAUNCH == 0) {
                WorkJob job = jobs.containsKey(piece) ? WorkData.get(level).byId(jobs.get(piece)) : null;
                if (jobs.containsKey(piece) && (job == null || job.over())) {
                    return;
                }
                busy = true;
                RailLevel.onOwner(level, BlockPos.containing(crew.pad), () -> {
                    Item item = job != null && crew.holds(of.get(piece)) ? of.get(piece) : crew.fill();
                    traffic.ask(r -> {
                        busy = false;
                        if (item == null || item == of.get(piece)) {
                            return;
                        }
                        if (job != null) {
                            WorkData.get(level).cancel(job.id());
                        }
                        BlockState state = ((BlockItem) item).getBlock().defaultBlockState();
                        Map<BlockPos, BlockState> blocks = new HashMap<>();
                        piers.forEach(pos -> blocks.put(pos, state));
                        if (job != null) {
                            blocks.keySet().removeAll(placed(job));
                        }
                        if (!blocks.isEmpty()) {
                            WorkJob next = BuildJobs.place(level, blocks, "bridge piers", crew.car, faction);
                            WorkData.get(level).add(next);
                            jobs.put(piece, next.id());
                            of.put(piece, item);
                        }
                    });
                });
            }
        }

        private static Set<BlockPos> placed(WorkJob job) {
            Set<BlockPos> out = new HashSet<>();
            for (int i = 0; i < job.queue().size(); i++) {
                if (job.queue().statusOf(i) == WorkStatus.DONE) {
                    out.add(job.queue().order(i).at());
                }
            }
            return out;
        }

        private static boolean ground(ServerLevel level, BlockPos pos) {
            BlockState there = level.getBlockState(pos);
            return there.isFaceSturdy(level, pos, Direction.UP) && !there.is(BlockTags.LEAVES) && !there.is(BlockTags.LOGS);
        }
    }

    /** What it has to build piers with, or null. */
    private Item fill() {
        for (RailCar store : stores) {
            for (int i = 0; !store.isRemoved() && i < store.getContainerSize(); i++) {
                ItemStack stack = store.getItem(i);
                if (stack.is(TrackBuilder.FILL) && stack.getItem() instanceof BlockItem) {
                    return stack.getItem();
                }
            }
        }
        return null;
    }
}
