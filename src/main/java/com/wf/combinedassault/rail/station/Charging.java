package com.wf.combinedassault.rail.station;

import com.wf.combinedassault.rail.RailSounds;
import com.wf.combinedassault.rail.car.RailCar;
import com.wf.wflib.audio.api.SoundSpec;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Contact arm that comes down on the electric locomotive standing under it.
 * Owner: ticks it on both sides, sends {@link #save} when {@link #takeChanged}.
 */
public final class Charging {

    /** Of the drawn station, tools/internal/model_station.py: the pads with the arm folded, how far they go down. */
    private static final double PADS = 7.08;
    public static final float DOWN = 2.8F;
    /** Blocks per tick. */
    private static final float SPEED = 0.05F;
    private static final int INTERVAL = 10;
    /** Nothing taken for this long: up again. */
    private static final int LINGER = 60;
    /** The car's contact off the middle of the station: along the track, across it. */
    private static final double ALONG = 1.5, ACROSS = 0.25;
    /** Fuller batteries are left alone. */
    private static final float TOPPED = 0.98F;
    private static final int STEPS = 20;

    private int car;
    private boolean out;
    /** Blocks down to the car. */
    private float depth;
    private float way;
    private float wayBefore;
    private int idle;
    private boolean flowing;
    private boolean changed;
    /** Of {@link #STEPS}. */
    private int level;

    /** Blocks the pads are down. */
    public float lowered(float partial) {
        return Mth.lerp(partial, wayBefore, way);
    }

    public boolean moving() {
        return way != wayBefore;
    }

    /** Power goes into a car. */
    public boolean flowing() {
        return flowing;
    }

    public float filled() {
        return (float) level / STEPS;
    }

    /** Server. {@code ticks}: of the car's own charging speed per tick. Returns the FE taken. */
    public int tick(Level level, Vec3 middle, Direction side, int offered, int ticks, double filled) {
        wayBefore = way;
        RailCar on = out && level.getEntity(car) instanceof RailCar at && ready(at, middle, side) ? at : null;
        if (out && on == null) {
            up(level, middle);
        }
        if (!out && way == 0 && offered > 0 && level.getGameTime() % INTERVAL == 0) {
            RailCar near = car(level, middle, side);
            if (near != null && near.rawEnergy() < TOPPED * near.maxEnergy()) {
                on = near;
                car = near.getId();
                depth = (float) depth(near, middle);
                out = changed = true;
                idle = 0;
            }
        }
        way = Mth.clamp(way + (out ? SPEED : -SPEED), 0, depth);
        boolean touching = out && way == depth;
        if (touching && wayBefore < way) {
            sound(level, middle, RailSounds.CONTACT_ON);
        }
        int taken = 0;
        if (on != null) {
            on.plugged();
            taken = touching ? on.charge(offered, ticks) : 0;
            idle = taken > 0 || !touching ? 0 : idle + 1;
            if (idle > LINGER) {
                up(level, middle);
            }
        }
        // a cable behind it can feed in gulps
        boolean now = out && touching && idle < INTERVAL;
        int step = (int) Math.ceil(filled * STEPS);
        if (now != flowing || step != this.level) {
            flowing = now;
            this.level = step;
            changed = true;
        }
        return taken;
    }

    /** Client. */
    public void tickClient() {
        wayBefore = way;
        way = Mth.clamp(way + (out ? SPEED : -SPEED), 0, depth);
    }

    /** The structure is gone. */
    public void drop() {
        out = flowing = false;
        way = wayBefore = 0;
        changed = true;
    }

    private void up(Level level, Vec3 middle) {
        out = false;
        changed = true;
        if (way == depth) {
            sound(level, middle, RailSounds.CONTACT_OFF);
        }
    }

    private void sound(Level level, Vec3 middle, SoundSpec sound) {
        RailSounds.at((ServerLevel) level, middle.add(0, PADS - depth, 0), sound);
    }

    /** Electric car whose contact stands under the arm. */
    @Nullable
    public static RailCar car(Level level, Vec3 middle, Direction side) {
        return level.getEntitiesOfClass(RailCar.class, new AABB(middle, middle.add(0, 5, 0)).inflate(2), car -> ready(car, middle, side))
                .stream().findFirst().orElse(null);
    }

    private static boolean ready(RailCar car, Vec3 middle, Direction side) {
        Vec3 contact = car.isRailed() && car.railSpeed() == 0 && car.isElectric() ? car.chargeContact() : null;
        if (contact == null) {
            return false;
        }
        Vec3 off = contact.subtract(middle);
        Direction.Axis track = side.getClockWise().getAxis();
        double depth = depth(car, middle);
        return Math.abs(off.get(track)) < ALONG && Math.abs(off.get(side.getAxis())) < ACROSS && depth > 0 && depth <= DOWN;
    }

    private static double depth(RailCar car, Vec3 middle) {
        return PADS - (car.chargeContact().y - middle.y);
    }

    public boolean takeChanged() {
        boolean was = changed;
        changed = false;
        return was;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putBoolean("out", out);
        tag.putFloat("depth", depth);
        tag.putFloat("way", way);
        tag.putBoolean("flowing", flowing);
        tag.putInt("level", level);
        return tag;
    }

    /** Client: of {@link #save}. */
    public void load(CompoundTag tag) {
        out = tag.getBoolean("out");
        depth = tag.getFloat("depth");
        way = tag.getFloat("way");
        flowing = tag.getBoolean("flowing");
        level = tag.getInt("level");
    }

    /** Block entity with a contact arm; {@link com.wf.combinedassault.rail.station.client.ChargingLook} draws it. */
    public interface Machine extends StationMachine {

        Charging charging();
    }
}
