package com.wf.combinedassault.rail.station;

import com.wf.combinedassault.rail.car.RailCar;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.FluidUtil;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import org.jetbrains.annotations.Nullable;

import java.util.Comparator;

/**
 * Hose that couples itself to the tank car standing beside it and pumps either way.
 * Owner: ticks it on both sides, sends {@link #save} when {@link #takeChanged}.
 */
public final class Hosing {

    /** Ticks from the cradle to the car. */
    public static final int REACH_TICKS = 30;
    /** Of the drawn station, tools/internal/model_station.py: hose off the drum, nozzle in its cradle. */
    public static final Vec3 DRUM = new Vec3(2.64, 6.42, 0), REST = new Vec3(2.95, 2.3, 0);
    private static final int INTERVAL = 10;
    /** Nothing pumped for this long: back into the cradle. */
    private static final int LINGER = 60;
    /** The car's coupling off the middle of the station along the track; hose from the cradle to it. */
    private static final double ALONG = 1.5, REACH = 3;

    /** On the client: 0 or the car's entity id. */
    private int car;
    private boolean out;
    private int way;
    private int wayBefore;
    private int idle;
    private boolean pumping;
    private boolean changed;
    /** In the station's tank. */
    private FluidStack fluid = FluidStack.EMPTY;
    /** Eighths of it. */
    private int level;
    @Nullable
    private Vec3 last;

    /** 0 = in the cradle, 1 = on the car. */
    public float reach(float partial) {
        return Mth.lerp(partial, wayBefore, way) / REACH_TICKS;
    }

    public boolean pumping() {
        return pumping;
    }

    public FluidStack fluid() {
        return fluid;
    }

    public float filled() {
        return level / 8F;
    }

    /** Where the hose is going or was last, world; null: never out. */
    @Nullable
    public Vec3 coupling(Level level, Vec3 middle, Direction side, float partial) {
        if (level.getEntity(car) instanceof RailCar on) {
            Vec3 port = port(on, middle, side, partial);
            if (port != null) {
                last = port;
            }
        }
        return last;
    }

    /** Server. {@code fills}: into the car. Returns the mB pumped this tick. */
    public int tick(Level level, Vec3 middle, Direction side, IFluidHandler tank, boolean fills, int most) {
        wayBefore = way;
        RailCar on = level.getEntity(car) instanceof RailCar at && ready(at, middle, side) ? at : null;
        if (out && on == null) {
            back(level, middle, side, SoundEvents.CHAIN_BREAK);
        }
        if (!out && way == 0 && level.getGameTime() % INTERVAL == 0 && most > 0) {
            RailCar near = car(level, middle, side);
            if (near != null && pump(near, tank, fills, most, false) > 0) {
                car = near.getId();
                out = changed = true;
                idle = 0;
            }
        }
        way = Mth.clamp(way + (out ? 1 : -1), 0, REACH_TICKS);
        if (out && way == REACH_TICKS && wayBefore < way) {
            sound(level, middle, side, SoundEvents.IRON_TRAPDOOR_CLOSE);
        }
        int moved = out && way == REACH_TICKS ? pump(on, tank, fills, most, true) : 0;
        idle = moved > 0 ? 0 : idle + 1;
        if (out && way == REACH_TICKS && idle > LINGER) {
            back(level, middle, side, SoundEvents.IRON_TRAPDOOR_OPEN);
        }
        // a pipe behind it can feed in gulps
        boolean now = out && way == REACH_TICKS && idle < INTERVAL;
        FluidStack held = tank.getFluidInTank(0);
        int eighths = held.isEmpty() ? 0 : Math.max(1, Math.round(8F * held.getAmount() / tank.getTankCapacity(0)));
        if (now != pumping || eighths != this.level || !FluidStack.isSameFluidSameComponents(held, fluid)) {
            pumping = now;
            this.level = eighths;
            fluid = held.isEmpty() ? FluidStack.EMPTY : held.copyWithAmount(1);
            changed = true;
        }
        return moved;
    }

    /** Client. */
    public void tickClient() {
        wayBefore = way;
        way = Mth.clamp(way + (out ? 1 : -1), 0, REACH_TICKS);
    }

    /** The structure is gone. */
    public void drop() {
        out = pumping = false;
        way = wayBefore = 0;
        changed = true;
    }

    private void back(Level level, Vec3 middle, Direction side, SoundEvent sound) {
        out = false;
        changed = true;
        sound(level, middle, side, sound);
    }

    private static void sound(Level level, Vec3 middle, Direction side, SoundEvent sound) {
        level.playSound(null, BlockPos.containing(middle.relative(side, 2).add(0, 2, 0)), sound, SoundSource.BLOCKS, 1, 0.8F);
    }

    private static int pump(RailCar car, IFluidHandler tank, boolean fills, int most, boolean really) {
        return (fills ? FluidUtil.tryFluidTransfer(car.cargoTank(), tank, most, really) : FluidUtil.tryFluidTransfer(tank, car.cargoTank(), most, really)).getAmount();
    }

    /** Tank car standing where the hose gets to it. */
    @Nullable
    public static RailCar car(Level level, Vec3 middle, Direction side) {
        return level.getEntitiesOfClass(RailCar.class, new AABB(middle, middle.add(0, 5, 0)).inflate(2), car -> ready(car, middle, side))
                .stream().findFirst().orElse(null);
    }

    private static boolean ready(RailCar car, Vec3 middle, Direction side) {
        return car.isRailed() && car.railSpeed() == 0 && car.cargoTank() != null && port(car, middle, side, 1) != null;
    }

    /** The car's coupling this station gets to. */
    @Nullable
    private static Vec3 port(RailCar car, Vec3 middle, Direction side, float partial) {
        Vec3 cradle = middle.relative(side, REST.x).add(0, REST.y, 0);
        Direction.Axis track = side.getClockWise().getAxis();
        return car.fluidPorts(partial).stream()
                .filter(at -> Math.abs(at.get(track) - middle.get(track)) < ALONG && at.distanceTo(cradle) < REACH)
                .min(Comparator.comparingDouble(cradle::distanceToSqr)).orElse(null);
    }

    public boolean takeChanged() {
        boolean was = changed;
        changed = false;
        return was;
    }

    public CompoundTag save(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("car", car);
        tag.putBoolean("out", out);
        tag.putInt("way", way);
        tag.putBoolean("pumping", pumping);
        tag.putInt("level", level);
        tag.put("fluid", fluid.saveOptional(registries));
        return tag;
    }

    /** Client: of {@link #save}. */
    public void load(CompoundTag tag, HolderLookup.Provider registries) {
        car = tag.getInt("car");
        out = tag.getBoolean("out");
        way = tag.getInt("way");
        pumping = tag.getBoolean("pumping");
        level = tag.getInt("level");
        fluid = FluidStack.parseOptional(registries, tag.getCompound("fluid"));
    }

    /** Block entity with a hose; {@link com.wf.combinedassault.rail.station.client.HosingVisual} draws it. */
    public interface Machine extends StationMachine {

        Hosing hosing();
    }
}
