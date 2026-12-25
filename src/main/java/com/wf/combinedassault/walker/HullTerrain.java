package com.wf.combinedassault.walker;

import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.wflib.physics.api.CellTops;
import com.wf.wflib.physics.api.DeckSnapshot;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Blocks plus the solid pieces of the vehicles around. Tick thread. */
final class HullTerrain implements Terrain {
    /** Past the bounds: the longest step and its search. */
    private static final double REACH = 3;
    private static final double EPSILON = 1.0e-6;

    private record Piece(AbstractVehicle hull, double x, double y, double z, Quaternionf inverse, Vector3f up, Vector3f half) {
    }

    private static final int CELLS = 1 << 14;

    private final CellTops blocks;
    /** Blocks already asked for this tick: a leg without a foothold asks some 20 000 times for a few hundred. */
    private final long[] cells = new long[CELLS];
    private final int[] asked = new int[CELLS];
    private final double[] tops = new double[CELLS];
    private int now;
    private final List<Piece> pieces = new ArrayList<>();
    /** Pieces over the last point asked for: bottom, top, index. */
    private double[] spans = new double[24];
    private int spanCount;
    private double spanX = Double.NaN, spanZ;
    private final Vector3f origin = new Vector3f();

    HullTerrain(Level level) {
        blocks = CellTops.live(level);
    }

    void refresh(AbstractVehicle walker) {
        now++;
        pieces.clear();
        spanX = Double.NaN;
        AABB box = walker.getBoundingBox().inflate(REACH);
        for (AbstractVehicle hull : walker.level().getEntitiesOfClass(AbstractVehicle.class, box,
                v -> v != walker && v.collides() && !v.legsLift() && v.carriedBy() != walker)) {
            gather(hull, box);
        }
    }

    private void gather(AbstractVehicle hull, AABB box) {
        DeckSnapshot deck = hull.deckSnapshot();
        Vector3f centre = deck.inverse().transform(new Vector3f((float) (box.getCenter().x - deck.pivotX()),
                (float) (box.getCenter().y - deck.pivotY()), (float) (box.getCenter().z - deck.pivotZ())));
        float reach = (float) Math.sqrt(box.getXsize() * box.getXsize() + box.getYsize() * box.getYsize() + box.getZsize() * box.getZsize()) / 2;
        float[] boxes = deck.boxes(), frames = deck.frames();
        for (int i = 0, count = deck.count(); i < count; i++) {
            int o = i * 6, f = i * DeckSnapshot.FRAME;
            if (boxes[o] > centre.x + reach || boxes[o + 3] < centre.x - reach || boxes[o + 1] > centre.y + reach
                    || boxes[o + 4] < centre.y - reach || boxes[o + 2] > centre.z + reach || boxes[o + 5] < centre.z - reach) {
                continue;
            }
            Vector3f at = deck.rotation().transform(new Vector3f(frames[f], frames[f + 1], frames[f + 2]));
            Quaternionf inverse = new Quaternionf(deck.rotation())
                    .mul(frames[f + 6], frames[f + 7], frames[f + 8], frames[f + 9]).conjugate();
            pieces.add(new Piece(hull, deck.pivotX() + at.x, deck.pivotY() + at.y, deck.pivotZ() + at.z, inverse,
                    inverse.transform(new Vector3f(0, 1, 0)), new Vector3f(frames[f + 3], frames[f + 4], frames[f + 5])));
        }
    }

    private double block(int x, int y, int z) {
        int at = x & 31 | (z & 31) << 5 | (y & 15) << 10;
        long cell = BlockPos.asLong(x, y, z);
        if (asked[at] != now || cells[at] != cell) {
            asked[at] = now;
            cells[at] = cell;
            tops[at] = blocks.top(x, y, z);
        }
        return tops[at];
    }

    @Override
    public double top(int x, int y, int z) {
        return top(x + 0.5, y, z + 0.5);
    }

    @Override
    public double top(double px, int y, double pz) {
        double top = block(Mth.floor(px), y, Mth.floor(pz));
        if (pieces.isEmpty()) {
            return top;
        }
        look(px, pz);
        for (int i = 0; i < spanCount; i++) {
            if (spans[i * 3] < y + 1 && spans[i * 3 + 1] > y) {
                double over = Math.min(spans[i * 3 + 1], y + 1);
                top = Double.isNaN(top) ? over : Math.max(top, over);
            }
        }
        return top;
    }

    @Override
    public Footing footing(double px, double py, double pz) {
        if (!pieces.isEmpty()) {
            look(px, pz);
            for (int i = 0; i < spanCount; i++) {
                if (Math.abs(spans[i * 3 + 1] - py) < EPSILON) {
                    return new HullFooting(pieces.get((int) spans[i * 3 + 2]).hull);
                }
            }
        }
        return Footing.GROUND;
    }

    private void look(double px, double pz) {
        if (px == spanX && pz == spanZ) {
            return;
        }
        spanX = px;
        spanZ = pz;
        spanCount = 0;
        for (int i = 0, size = pieces.size(); i < size; i++) {
            Piece piece = pieces.get(i);
            piece.inverse.transform(origin.set((float) (px - piece.x), 0, (float) (pz - piece.z)));
            double low = Double.NEGATIVE_INFINITY, high = Double.POSITIVE_INFINITY;
            for (int k = 0; k < 3 && low <= high; k++) {
                double o = origin.get(k), d = piece.up.get(k), e = piece.half.get(k);
                if (Math.abs(d) < 1.0e-6) {
                    if (Math.abs(o) > e) {
                        high = Double.NEGATIVE_INFINITY;
                    }
                    continue;
                }
                double a = (-e - o) / d, b = (e - o) / d;
                low = Math.max(low, Math.min(a, b));
                high = Math.min(high, Math.max(a, b));
            }
            if (low > high) {
                continue;
            }
            if (spans.length < (spanCount + 1) * 3) {
                spans = Arrays.copyOf(spans, spans.length * 2);
            }
            spans[spanCount * 3] = piece.y + low;
            spans[spanCount * 3 + 1] = piece.y + high;
            spans[spanCount * 3 + 2] = i;
            spanCount++;
        }
    }
}
