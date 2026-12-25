package com.wf.combinedassault.cargo.fill;

import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CargoHeapTest {

    /** The rail wagon's box. */
    private static final Vector3f BOX = new Vector3f(2.6f, 1.3f, 12.7f);
    private static final CargoHeap.Shape CUBE = new CargoHeap.Shape(true, 1, 1);
    private static final CargoHeap.Shape SPRITE = new CargoHeap.Shape(false, 1, 0.8f);
    private static final CargoHeap.Shape[][] MIXES = {{CUBE}, {SPRITE}, {CUBE, SPRITE, SPRITE, CUBE}};

    private static List<CargoHeap.Piece> lay(CargoHeap.Shape[] shapes, int level) {
        int[] shares = new int[shapes.length];
        java.util.Arrays.fill(shares, CargoSummary.SHARES / shapes.length);
        return CargoHeap.lay(BOX, level, shapes, shares);
    }

    private static float top(List<CargoHeap.Piece> pieces) {
        float top = 0;
        for (CargoHeap.Piece piece : pieces) {
            top = Math.max(top, piece.y() + piece.extent().y);
        }
        return top;
    }

    @Test
    void staysInTheBox() {
        for (CargoHeap.Shape[] mix : MIXES) {
            for (int level = 0; level <= CargoSummary.LEVELS; level++) {
                for (CargoHeap.Piece piece : lay(mix, level)) {
                    Vector3f e = piece.extent();
                    assertTrue(Math.abs(piece.x()) + e.x <= BOX.x / 2 + 1e-4f && Math.abs(piece.z()) + e.z <= BOX.z / 2 + 1e-4f
                            && piece.y() - e.y >= -1e-4f && piece.y() + e.y <= BOX.y + 1e-4f, "level " + level + ": " + piece);
                }
            }
        }
    }

    /** Same turn = same column and layer: it must not have moved. Cargo only grows upward and outward. */
    @Test
    void aFullerHoldMovesNothing() {
        for (CargoHeap.Shape[] mix : MIXES) {
            Map<String, CargoHeap.Piece> seen = new HashMap<>();
            float top = 0;
            for (int level = 1; level <= CargoSummary.LEVELS; level++) {
                List<CargoHeap.Piece> pieces = lay(mix, level);
                for (CargoHeap.Piece piece : pieces) {
                    if (piece.filler()) {
                        continue;
                    }
                    CargoHeap.Piece before = seen.put(piece.kind() + " " + piece.yaw() + " " + piece.roll(), piece);
                    assertTrue(before == null || before.equals(piece), before + " -> " + piece);
                }
                assertTrue(top(pieces) >= top - 1e-4f, "level " + level + " lower than the one below");
                top = top(pieces);
            }
        }
    }

    @Test
    void peakIsTheCargoSurface() {
        for (CargoHeap.Shape[] mix : MIXES) {
            assertEquals(0, lay(mix, 0).size());
            assertEquals(BOX.y, top(lay(mix, CargoSummary.LEVELS)), 1e-3f);
            for (int level = 1; level < CargoSummary.LEVELS; level++) {
                float surface = BOX.y * level / CargoSummary.LEVELS;
                float item = mix.length == 1 && mix[0] == SPRITE ? 0.2f : 0.45f;
                assertEquals(surface, top(lay(mix, level)), item, "level " + level);
            }
        }
    }

    /** Volume under the column tops, share of a full box. */
    @Test
    void growsWithTheFill() {
        float quarter = volume(lay(MIXES[1], CargoSummary.LEVELS / 4));
        float half = volume(lay(MIXES[1], CargoSummary.LEVELS / 2));
        float full = volume(lay(MIXES[1], CargoSummary.LEVELS));
        assertTrue(quarter > 0.1f * full && quarter < 0.3f * full, quarter / full + " at a quarter");
        assertTrue(half > 0.3f * full && half < 0.55f * full, half / full + " at half");
    }

    private static float volume(List<CargoHeap.Piece> pieces) {
        Map<String, Float> tops = new HashMap<>();
        for (CargoHeap.Piece piece : pieces) {
            if (!piece.filler()) {
                tops.merge(Math.round(piece.x() * 2) + " " + Math.round(piece.z() * 2), piece.y() + piece.extent().y, Math::max);
            }
        }
        return (float) tops.values().stream().mapToDouble(Float::doubleValue).sum();
    }

    @Test
    void noSquarePits() {
        float dx = BOX.x / 5;
        float dz = BOX.z / 22;
        for (int level = 1; level <= CargoSummary.LEVELS; level++) {
            java.util.Set<Long> filled = new java.util.HashSet<>();
            for (CargoHeap.Piece piece : lay(MIXES[0], level)) {
                long i = (long) ((piece.x() + BOX.x / 2) / dx);
                long j = (long) ((piece.z() + BOX.z / 2) / dz);
                filled.add(j * 5 + i);
            }
            for (int j = 1; j < 21; j++) {
                for (int i = 1; i < 4; i++) {
                    long k = j * 5 + i;
                    assertTrue(filled.contains(k) || !filled.containsAll(List.of(k - 1, k + 1, k - 5, k + 5)),
                            "pit at " + i + "," + j + " level " + level);
                }
            }
        }
    }

    @Test
    void cappedAndTheSameEveryTime() {
        for (CargoHeap.Shape[] mix : MIXES) {
            List<CargoHeap.Piece> full = lay(mix, CargoSummary.LEVELS);
            assertTrue(full.stream().filter(piece -> !piece.filler()).count() <= 240, "items " + full.size());
            assertEquals(full, lay(mix, CargoSummary.LEVELS));
        }
    }
}
