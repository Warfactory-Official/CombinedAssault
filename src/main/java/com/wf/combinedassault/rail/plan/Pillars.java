package com.wf.combinedassault.rail.plan;

import com.wf.combinedassault.rail.geom.TrackPath;
import com.wf.combinedassault.rail.geom.TrackSample;
import com.wf.combinedassault.rail.map.TrackKind;
import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/** What carries a monorail's girder. */
public final class Pillars {

    private static final double SPACING = 25;
    private static final double IN_CURVE = 20;
    /** From the girder's middle; a car swung out clears {@link #NEAREST}. */
    private static final double ASIDE = 3.5;
    private static final double NEAREST = 3;
    private static final int DEEP = 64;
    /** Tried in turn where something is in the way, m along the girder. */
    private static final double[] SHIFTS = {0, 3, -3, 6, -6};

    /** {@code blocks} from {@code top} down to the ground. */
    public record Pillar(double at, BlockPos top, int blocks) {
    }

    private Pillars() {
    }

    /**
     * @param ground carries a pillar
     * @param open   a block can be put there
     */
    public static List<Pillar> under(TrackPath path, Predicate<BlockPos> ground, Predicate<BlockPos> open) {
        double length = path.length();
        TrackSample s = new TrackSample();
        double bend = 0;
        for (double at = 0; at < length; at++) {
            path.sample(at, s);
            bend = Math.max(bend, Math.abs(s.curvature));
        }
        List<Pillar> out = new ArrayList<>();
        int n = Math.max(1, (int) Math.round(length / (bend > 1e-6 ? IN_CURVE : SPACING)));
        for (int i = 0; i < n; i++) {
            Pillar found = null;
            for (int k = 0; found == null && k < SHIFTS.length * 2; k++) {
                double at = length * (i + 0.5) / n + SHIFTS[k / 2];
                found = at < 0 || at > length ? null : at(path, at, k % 2 == 0 ? ASIDE : -ASIDE, ground, open);
            }
            if (found != null) {
                out.add(found);
            }
        }
        return out;
    }

    private static Pillar at(TrackPath path, double at, double side, Predicate<BlockPos> ground, Predicate<BlockPos> open) {
        TrackSample s = new TrackSample();
        path.sample(at, s);
        BlockPos top = BlockPos.containing(s.x - Math.sin(s.heading) * side, Math.round(s.y - TrackKind.UNDERSIDE) + TrackKind.GIRDER,
                s.z + Math.cos(s.heading) * side);
        at = Math.clamp(at + along(s, top), 0, path.length());
        path.sample(at, s);
        if (Math.abs(aside(s, top)) < NEAREST) {
            return null;
        }
        int blocks = 0;
        for (BlockPos pos = top; !ground.test(pos); pos = pos.below()) {
            if (++blocks > DEEP || !open.test(pos)) {
                return null;
            }
        }
        return blocks == 0 ? null : new Pillar(at, top, blocks);
    }

    /** From {@code s} to the middle of the pillar's block, along the girder. */
    public static double along(TrackSample s, BlockPos post) {
        return (post.getX() + 0.5 - s.x) * Math.cos(s.heading) + (post.getZ() + 0.5 - s.z) * Math.sin(s.heading);
    }

    /** The same toward the right of it. */
    public static double aside(TrackSample s, BlockPos post) {
        return (post.getZ() + 0.5 - s.z) * Math.cos(s.heading) - (post.getX() + 0.5 - s.x) * Math.sin(s.heading);
    }
}
