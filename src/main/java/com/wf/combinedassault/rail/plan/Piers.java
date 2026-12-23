package com.wf.combinedassault.rail.plan;

import com.wf.combinedassault.rail.geom.TrackPath;
import com.wf.combinedassault.rail.geom.TrackSample;
import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/** What stands under a bridge. */
public final class Piers {

    private static final double SPACING = 12;
    private static final double LEG = 1.2;
    private static final double BEAM = 1.75;
    /** A lower bed is a bank, not a bridge. */
    private static final int LOW = 3;
    private static final int DEEP = 64;

    private Piers() {
    }

    /**
     * @param ground carries a pier
     * @param open a block can be put there
     */
    public static Set<BlockPos> under(TrackPath path, Predicate<BlockPos> ground, Predicate<BlockPos> open) {
        Set<BlockPos> out = new LinkedHashSet<>();
        TrackSample s = new TrackSample();
        int n = Math.max(1, (int) Math.round(path.length() / SPACING));
        for (int i = 0; i < n; i++) {
            path.sample(path.length() * (i + 0.5) / n, s);
            List<BlockPos> pier = new ArrayList<>();
            boolean high = false;
            boolean stands = true;
            for (double side : new double[] {-LEG, LEG}) {
                BlockPos.MutableBlockPos pos = at(s, side).mutable();
                int down = 0;
                while (!ground.test(pos) && down <= DEEP) {
                    pier.add(pos.immutable());
                    pos.move(0, -1, 0);
                    down++;
                }
                high |= down >= LOW;
                stands &= down <= DEEP;
            }
            if (!high || !stands) {
                continue;
            }
            for (double side = -BEAM; side <= BEAM; side += 0.5) {
                pier.add(at(s, side));
            }
            pier.stream().filter(open).forEach(out::add);
        }
        return out;
    }

    /** Right below the block that carries the bed. */
    private static BlockPos at(TrackSample s, double side) {
        return BlockPos.containing(s.x - Math.sin(s.heading) * side, Math.floor(s.y + 1e-6) - 2, s.z + Math.cos(s.heading) * side);
    }
}
