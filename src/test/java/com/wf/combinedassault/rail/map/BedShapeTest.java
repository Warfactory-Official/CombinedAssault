package com.wf.combinedassault.rail.map;

import com.wf.combinedassault.rail.geom.TrackPath;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BedShapeTest {

    private static double area(BedShape.Piece p) {
        double twice = 0;
        for (int i = 0; i < p.x().length; i++) {
            int j = (i + 1) % p.x().length;
            twice += p.z()[i] * p.x()[j] - p.z()[j] * p.x()[i];
        }
        return twice / 2;
    }

    private static void covers(TrackPath path) {
        BedShape shape = new BedShape();
        shape.add(path);
        double area = 0;
        Map<List<Long>, Double> heights = new HashMap<>();
        for (RailMap.Bed bed : RailMap.bed(path)) {
            for (BedShape.Piece piece : shape.at(bed.x(), bed.y(), bed.z())) {
                assertTrue(area(piece) >= 0, "turned over");
                area += area(piece);
                for (int i = 0; i < piece.x().length; i++) {
                    double y = bed.y() + piece.y()[i];
                    List<Long> at = List.of(Math.round((bed.x() + piece.x()[i]) * 100), Math.round((bed.z() + piece.z()[i]) * 100));
                    Double met = heights.putIfAbsent(at, y);
                    assertTrue(met == null || Math.abs(met - y) < 0.04, "step of " + (met == null ? 0 : met - y));
                }
            }
        }
        // Whole blocks reach past both ends.
        assertEquals(path.length() * 2 * RailMap.HALF_WIDTH, area, path.length() * 0.03 + 5);
    }

    @Test
    void theBedIsAsWideAsTheTrackAndWithoutSteps() {
        covers(RailMap.toPoint(new Pose(0.5, 64, 0.5, 0, 0), 60.5, 64, 0.5).orElseThrow());
        covers(RailMap.toPoint(new Pose(0.5, 64, 0.5, 0.6, 0), 60, 64, 41.6).orElseThrow());
        covers(RailMap.toPoint(new Pose(0.5, 64, 0.5, 0, 0), 60.5, 64, 30.5).orElseThrow());
        covers(RailMap.toPoint(new Pose(0.5, 64.3, 0.5, 0, 0), 60.5, 65.5, 20.5).orElseThrow());
    }

    @Test
    void blocksAwayFromTrackAreNobodys() {
        BedShape shape = new BedShape();
        shape.add(RailMap.toPoint(new Pose(0.5, 64, 0.5, 0, 0), 60.5, 64, 0.5).orElseThrow());
        assertTrue(shape.at(30, 64, 5).isEmpty());
        assertTrue(shape.at(30, 60, 0).isEmpty());
        assertTrue(shape.at(30, 64, 0).getFirst().whole());
    }
}
