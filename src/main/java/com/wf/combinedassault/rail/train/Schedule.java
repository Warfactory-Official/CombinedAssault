package com.wf.combinedassault.rail.train;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Stops in order, over and over. Any stop of that name will do. */
public record Schedule(List<Stop> stops) {

    public static final int MOST_STOPS = 64;
    public static final int LONGEST_NAME = 64;
    public static final int LONGEST_WAIT = 20 * 3600;

    /** {@code IDLE}: no cargo moved for the time given. {@code FULL} and {@code EMPTY} look at every car that has a hold. */
    public enum Until { TIME, FULL, EMPTY, IDLE, REDSTONE }

    /** {@code ticks} matters to {@link Until#TIME} and {@link Until#IDLE}. */
    public record Stop(String name, Until until, int ticks) {
        public Stop {
            if (name.length() > LONGEST_NAME || ticks < 0 || ticks > LONGEST_WAIT) {
                throw new IllegalArgumentException("stop " + name + " " + ticks);
            }
        }
    }

    public Schedule {
        if (stops.size() > MOST_STOPS) {
            throw new IllegalArgumentException(stops.size() + " stops");
        }
        stops = List.copyOf(stops);
    }

    /** Where a train bound for stop {@code next} of {@code old} goes on: that stop, else the first later one kept, else 0. */
    public int resume(Schedule old, int next) {
        int n = old.stops.size();
        for (int k = 0; k < n; k++) {
            int found = find(old, (next + k) % n);
            if (found >= 0) {
                return found;
            }
        }
        return 0;
    }

    /** A name may recur: unchanged up to the stop, then unchanged from it on, then the nearest. */
    private int find(Schedule old, int stop) {
        int shift = stops.size() - old.stops.size();
        if (stop < stops.size() && same(old, 0, stop + 1, 0)) {
            return stop;
        }
        if (stop + shift >= 0 && same(old, stop, old.stops.size(), shift)) {
            return stop + shift;
        }
        int best = -1;
        for (int i = 0; i < stops.size(); i++) {
            if (stops.get(i).name.equals(old.stops.get(stop).name) && (best < 0 || Math.abs(i - stop) < Math.abs(best - stop))) {
                best = i;
            }
        }
        return best;
    }

    private boolean same(Schedule old, int from, int to, int shift) {
        for (int i = from; i < to; i++) {
            if (!stops.get(i + shift).name.equals(old.stops.get(i).name)) {
                return false;
            }
        }
        return true;
    }

    public void write(DataOutput out) throws IOException {
        out.writeInt(stops.size());
        for (Stop stop : stops) {
            out.writeUTF(stop.name);
            out.writeByte(stop.until.ordinal());
            out.writeInt(stop.ticks);
        }
    }

    public static Schedule read(DataInput in) throws IOException {
        List<Stop> stops = new ArrayList<>();
        for (int left = in.readInt(); left > 0; left--) {
            stops.add(new Stop(in.readUTF(), Until.values()[in.readUnsignedByte()], in.readInt()));
        }
        return new Schedule(stops);
    }
}
