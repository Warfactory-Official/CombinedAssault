package com.wf.combinedassault.rail.station;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.ballistics.component.ArmorRepair;
import com.wf.combinedassault.ballistics.component.VehicleSystems;
import com.wf.combinedassault.rail.car.RailCar;
import com.wf.wflib.armor.api.hull.HullWear;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Comparator;
import java.util.List;

/** Repairs the car standing on the workshop's second track, worst system first, {@link #STEP} / {@link #BITE} plates a step. */
public final class Mending {

    public interface Machine extends StationMachine {
        Mending mending();
    }

    public static final TagKey<Item> PLATES = TagKey.create(Registries.ITEM, CombinedAssault.modLocation("rail_shop_plates"));
    /** Ticks a step and a plate take. */
    private static final int STEP = 100, BITE = 25;
    private static final int LOOK = 20;

    private int worked;
    private boolean damaged;
    private boolean working;
    private boolean changed;

    /** At work, on both sides. */
    public boolean working() {
        return working;
    }

    @Nullable
    public static RailCar car(Level level, Vec3 middle, Direction lift) {
        RailCar car = Hoisting.car(level, middle, lift, 1);
        return car == null || car.railSpeed() != 0 || car.isDestroyed() ? null : car;
    }

    /** {@code ready}: power and a plate are there. True: a plate is used up. */
    public boolean tick(ServerLevel level, Vec3 middle, Direction lift, boolean ready) {
        if (level.getGameTime() % LOOK == 0) {
            RailCar car = car(level, middle, lift);
            damaged = car != null && damaged(car);
        }
        boolean now = ready && damaged;
        changed |= now != working;
        working = now;
        if (!now) {
            return false;
        }
        if (++worked < STEP) {
            return worked % BITE == 0;
        }
        worked = 0;
        RailCar car = car(level, middle, lift);
        if (car == null || !mend(car)) {
            damaged = false;
            return false;
        }
        level.playSound(null, car.getX(), car.getY(), car.getZ(), SoundEvents.ANVIL_USE, SoundSource.BLOCKS, 0.8F, 1.1F);
        return true;
    }

    private static List<VehicleSystems.Cell> worst(RailCar car) {
        return VehicleSystems.cells(car).stream().filter(cell -> cell.ratio() < 1).sorted(Comparator.comparingDouble(VehicleSystems.Cell::ratio)).toList();
    }

    private static boolean damaged(RailCar car) {
        if (!worst(car).isEmpty()) {
            return true;
        }
        for (HullWear.Face face : HullWear.Face.VALUES) {
            if (car.hullWear().worn(face)) {
                return true;
            }
        }
        return false;
    }

    private static boolean mend(RailCar car) {
        for (VehicleSystems.Cell cell : worst(car)) {
            if (cell.step()) {
                return true;
            }
        }
        for (HullWear.Face face : HullWear.Face.VALUES) {
            if (car.hullWear().worn(face) && car.hullWear().repair(face, ArmorRepair.BAND)) {
                return true;
            }
        }
        return false;
    }

    public boolean takeChanged() {
        boolean was = changed;
        changed = false;
        return was;
    }

    /** Client. */
    public void show(boolean working) {
        this.working = working;
    }
}
