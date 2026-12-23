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
