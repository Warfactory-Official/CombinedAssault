package com.wf.combinedassault.vehicle;

import com.wf.combinedassault.mixin.vehicle.DistanceManagerAccessor;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.wflib.core.api.Ground;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TickingTracker;
import net.minecraft.server.level.TicketType;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Comparator;
import java.util.UUID;

/**
 * Keeps a body let loose far from any player ticking, until it lies still or {@link #MOST} ticks.
 * Low: chunk tickets. Above {@link #CLEAR} ({@link #aloft}): a ticking mark alone, nothing loaded or generated; the body
 * and all joined to it must answer {@code isAlwaysTicking} with {@link #aloft}.
 */
public final class Airfall {

    private static final int LIES = 100;
    private static final int MOST = 12_000;
    /** Blocks ticketed ahead, ground plan. */
    private static final double AHEAD = 96;
    private static final double MOST_TICKS = 40;
    /** Blocks over the build limit: time to generate the ground on the way down. */
    private static final double CLEAR = 2000;
    /** Blocks over the build limit: a falling body waits here for its ground, longest hull clear of the top chunk section. */
    private static final double FLOOR = 64;
    private static final double MOST_AHEAD = 256;

    private static final TicketType<UUID> MARK = TicketType.create("combinedassault_aloft", Comparator.<UUID>naturalOrder());
    /** Entities tick within 3 chunks of the mark: a whole rocket on its side. */
    private static final int MARK_LEVEL = 28;

    /** Not {@code forceChunk}, which generates inside the tick. */
    private static final TicketType<UUID> GROUND = TicketType.create("combinedassault_airfall", Comparator.<UUID>naturalOrder());
    /** Ticket level 31: entities tick. */
    private static final int GROUND_RADIUS = 2;

    private LongOpenHashSet ground = new LongOpenHashSet();
    private int still;
    private int age;
    private boolean aloft;
    private boolean hanging;
    @Nullable
    private ChunkPos marked;
    /** Of {@link #marked}: a body may have gone to another level since. */
    @Nullable
    private ServerLevel markedIn;

    /** Server, each tick. */
    public void tick(AbstractVehicle vehicle, ServerLevel level) {
        if (vehicle.getY() > level.getMaxBuildHeight() + CLEAR) {
            rise(vehicle, level);
            claim(vehicle, level, new LongOpenHashSet());
            hanging = false;
            return;
        }
        still = vehicle.onGround() ? still + 1 : 0;
        if (still < LIES && ++age < MOST) {
            claim(vehicle, level, path(vehicle, level));
        } else {
            release(vehicle, level);
        }
        if (aloft) {
            settle(vehicle, level);
        }
    }

    private static LongOpenHashSet path(AbstractVehicle vehicle, ServerLevel level) {
        Vec3 from = vehicle.position();
        Vec3 way = vehicle.getDeltaMovement();
        double speed = way.horizontalDistance();
        double reach = way.y < 0 && from.y > level.getMaxBuildHeight()
                ? Math.min(speed * (from.y - level.getMinBuildHeight()) / -way.y, MOST_AHEAD)
                : Math.min(speed * MOST_TICKS, AHEAD);
        int steps = Mth.ceil(reach / 16);
        Vec3 step = steps == 0 ? Vec3.ZERO : new Vec3(way.x, 0, way.z).scale(reach / speed / steps);
        Ground seen = Ground.of(level);
        LongOpenHashSet out = new LongOpenHashSet();
        for (int i = 0; i <= steps; i++) {
            Vec3 at = from.add(step.scale(i));
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    out.add(new ChunkPos(BlockPos.containing(seen.real(from, at.add(dx * 16, 0, dz * 16)))).toLong());
                }
            }
        }
        return out;
    }

    private void claim(AbstractVehicle vehicle, ServerLevel level, LongOpenHashSet wanted) {
        for (LongIterator it = wanted.iterator(); it.hasNext(); ) {
            long key = it.nextLong();
            if (!ground.remove(key)) {
                level.getChunkSource().addRegionTicket(GROUND, new ChunkPos(key), GROUND_RADIUS, vehicle.getUUID());
            }
        }
        for (LongIterator it = ground.iterator(); it.hasNext(); ) {
            level.getChunkSource().removeRegionTicket(GROUND, new ChunkPos(it.nextLong()), GROUND_RADIUS, vehicle.getUUID());
        }
        ground = wanted;
    }

    /** {@link #tick} no longer runs without loaded chunks. */
    public boolean aloft() {
        return aloft;
    }

    /** Waits for its ground; the body must skip its solve, which keeps its velocity. */
    public boolean hanging() {
        return hanging;
    }

    /** {@code vehicle} leaves a body held by {@code from}. */
    public void part(Airfall from, AbstractVehicle vehicle, ServerLevel level) {
        if (from.aloft) {
            rise(vehicle, level);
        }
    }

    public void release(AbstractVehicle vehicle, ServerLevel level) {
        claim(vehicle, level, new LongOpenHashSet());
        if (vehicle.isRemoved()) {
            mark(vehicle, level, null);
        }
    }

    /** {@code vehicle} was moved over an edge of the ground: {@link #tick} no longer runs at the old mark. */
    public void crossed(AbstractVehicle vehicle, ServerLevel level) {
        if (marked != null) {
            mark(vehicle, level, vehicle.chunkPosition());
        }
    }

    private void rise(AbstractVehicle vehicle, ServerLevel level) {
        aloft = true;
        mark(vehicle, level, vehicle.chunkPosition());
    }

    private void settle(AbstractVehicle vehicle, ServerLevel level) {
        // Earlier: the chunk, once loaded, starts tracking the body a second time and throws.
        if (ready(vehicle, level)) {
            aloft = false;
            hanging = false;
            mark(vehicle, level, null);
            return;
        }
        hanging = vehicle.getY() < level.getMaxBuildHeight() + FLOOR;
        mark(vehicle, level, vehicle.chunkPosition());
    }

    private boolean ready(AbstractVehicle vehicle, ServerLevel level) {
        for (LongIterator it = ground.iterator(); it.hasNext(); ) {
            if (!level.isPositionEntityTicking(new ChunkPos(it.nextLong()).getWorldPosition())) {
                return false;
            }
        }
        return level.isPositionEntityTicking(vehicle.blockPosition());
    }

    private void mark(AbstractVehicle vehicle, ServerLevel level, @Nullable ChunkPos at) {
        if (at == null ? marked == null : at.equals(marked) && level == markedIn) {
            return;
        }
        if (marked != null) {
            marks(markedIn).removeTicket(MARK, marked, MARK_LEVEL, vehicle.getUUID());
        }
        if (at != null) {
            marks(level).addTicket(MARK, at, MARK_LEVEL, vehicle.getUUID());
        }
        marked = at;
        markedIn = at == null ? null : level;
    }

    private static TickingTracker marks(ServerLevel level) {
        return ((DistanceManagerAccessor) level.getChunkSource().chunkMap.getDistanceManager()).combinedassault$ticking();
    }
}
