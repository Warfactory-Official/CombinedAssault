package com.wf.combinedassault.rail.car;

import com.wf.wflib.platform.nbt.Nbt;
import net.minecraft.nbt.CompoundTag;

/** Fire, water and steam of one locomotive. Without water nothing burns. */
public final class Boiler {

    /** Bar; what the car's energy is at most. */
    public static final float FULL = 16;
    /** Full traction down to this. */
    private static final float WORKING = 8;
    /** Bar a tick a full fire raises: cold to full in 2 min. */
    private static final float RAISE = FULL / 2400;
    /** Bar a tick at full throttle: more than the fire raises. */
    private static final float USE = FULL / 1600;
    private static final float COOLING = FULL / 32000;
    private static final float WATER = 225;
    /** Furnace ticks a full fire burns a tick. */
    private static final float DRAUGHT = 8;
    /** Share of the fire kept in at full pressure. */
    private static final float BANKED = 0.1F;

    /** What it is fed from. */
    public interface Feed {
        /** Furnace ticks of the next piece of fuel, taken; 0 = none. */
        int fuel();

        /** Takes {@code mb} of water; false = not there. */
        boolean water(int mb);
    }

    private float pressure;
    private float fire;
    private float boiled;

    public float pressure() {
        return pressure;
    }

    public void setPressure(float bar) {
        pressure = Math.clamp(bar, 0, FULL);
    }

    public boolean burning() {
        return fire > 0;
    }

    /** Share of full traction. */
    public float output() {
        return Math.min(1, pressure / WORKING);
    }

    public void tick(boolean lit, float throttle, Feed feed) {
        boolean wet = boiled < 1 || feed.water((int) boiled);
        if (wet) {
            boiled -= (int) boiled;
        }
        if (lit && wet && fire <= 0) {
            fire = feed.fuel();
        }
        float made = 0;
        if (lit && wet && fire > 0) {
            float draught = pressure < FULL ? 1 : BANKED;
            made = RAISE * draught;
            boiled += made * WATER;
            fire = Math.max(0, fire - DRAUGHT * draught);
        }
        setPressure(pressure + made - USE * throttle * output() - COOLING);
    }

    CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putFloat("pressure", pressure);
        tag.putFloat("fire", fire);
        tag.putFloat("boiled", boiled);
        return tag;
    }

    void load(CompoundTag tag) {
        pressure = Nbt.getFloat(tag, "pressure");
        fire = Nbt.getFloat(tag, "fire");
        boiled = Nbt.getFloat(tag, "boiled");
    }

    /** A boiler whose car is stored: works off what was on board, and leaves what it used in the car's save. */
    public static final class Away implements Feed {

        /** Pieces are not told apart without the car. */
        private static final int PIECE = 1600;

        private final Boiler boiler = new Boiler();
        private final CompoundTag tag;

        /** {@code tag}: the car's {@code "Boiler"}, written by {@link RailCar#stow}. */
        public Away(CompoundTag tag) {
            this.tag = tag;
            boiler.load(tag);
        }

        /** Share of full traction. */
        public float run(float throttle) {
            boiler.tick(true, throttle, this);
            tag.merge(boiler.save());
            return boiler.output();
        }

        @Override
        public int fuel() {
            int taken = Math.min(PIECE, tag.getInt("fuel"));
            tag.putInt("fuel", tag.getInt("fuel") - taken);
            tag.putInt("usedFuel", tag.getInt("usedFuel") + taken);
            return taken;
        }

        @Override
        public boolean water(int mb) {
            if (tag.getInt("water") < mb) {
                return false;
            }
            tag.putInt("water", tag.getInt("water") - mb);
            tag.putInt("usedWater", tag.getInt("usedWater") + mb);
            return true;
        }
    }
}
