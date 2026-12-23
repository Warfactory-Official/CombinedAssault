package com.wf.combinedassault.rail.plan;

import com.wf.combinedassault.rail.geom.TrackPath;
import com.wf.combinedassault.rail.geom.TrackSample;
import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** What has to be true of the blocks around a piece of track before it is laid, near end first. */
public final class Section {

    /** {@code OPEN}: nothing there; {@code FLOOR}: carries the bed; {@code WALL}: neither runs nor falls in; {@code LAMP}: lit when under a roof. */
    public enum Kind { OPEN, FLOOR, WALL, LAMP }

    public record Cell(BlockPos pos, Kind kind) {
    }

    private static final double OPEN = 2.25;
    private static final double FLOOR = 1.75;
    private static final double WALL = 3.25;
    /** Leaves room for overhead wire. */
    private static final int HEIGHT = 7;
    /** Between lamps, half metres. */
    private static final int LIT = 24;

    private Section() {
    }

    private static final class Column {
        final int x;
        final int z;
        int y;
        double side;
        boolean lamp;

        Column(int x, int z) {
            this.x = x;
            this.z = z;
            y = Integer.MIN_VALUE;
            side = Double.POSITIVE_INFINITY;
        }
    }

    public static List<Cell> of(TrackPath path) {
        Map<Long, Column> columns = new LinkedHashMap<>();
        TrackSample s = new TrackSample();
        int n = (int) Math.ceil(path.length() * 2);
        for (int i = 0; i <= n; i++) {
            path.sample(path.length() * i / n, s);
            int y = (int) Math.floor(s.y + 1e-6);
            for (double side = -WALL; side <= WALL; side += 0.5) {
                int x = (int) Math.floor(s.x - Math.sin(s.heading) * side);
                int z = (int) Math.floor(s.z + Math.cos(s.heading) * side);
                Column column = columns.computeIfAbsent(BlockPos.asLong(x, 0, z), k -> new Column(x, z));
                column.y = Math.max(column.y, y);
                column.side = Math.min(column.side, Math.abs(side));
                column.lamp |= i % LIT == LIT / 2 && side == 0.25;
            }
        }
        List<Cell> out = new ArrayList<>();
        for (Column c : columns.values()) {
            boolean open = c.side <= OPEN;
            if (c.side <= FLOOR) {
                out.add(new Cell(new BlockPos(c.x, c.y - 1, c.z), Kind.FLOOR));
            }
            if (open) {
                out.add(new Cell(new BlockPos(c.x, c.y + HEIGHT, c.z), Kind.WALL));
                if (c.lamp) {
                    out.add(new Cell(new BlockPos(c.x, c.y + HEIGHT, c.z), Kind.LAMP));
                }
            }
            for (int up = HEIGHT - 1; up >= 0; up--) {
                out.add(new Cell(new BlockPos(c.x, c.y + up, c.z), open ? Kind.OPEN : Kind.WALL));
            }
        }
        // Walls first: nothing runs in while the inside is opened.
        out.sort((a, b) -> Boolean.compare(a.kind() == Kind.OPEN, b.kind() == Kind.OPEN));
        return out;
    }
}
