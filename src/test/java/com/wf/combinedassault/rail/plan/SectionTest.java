package com.wf.combinedassault.rail.plan;

import com.wf.combinedassault.rail.geom.TrackPath;
import com.wf.combinedassault.rail.map.Pose;
import com.wf.combinedassault.rail.map.RailMap;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SectionTest {

    private static TrackPath straight(double heading, double length) {
        return RailMap.toPoint(new Pose(8.5, 40, 8.5, heading, 0), 8.5 + Math.cos(heading) * length, 40, 8.5 + Math.sin(heading) * length).orElseThrow();
    }

    @Test
    void aLampEveryTwelveMetres() {
        for (double heading : new double[] {0, 0.5, Math.PI / 2, 2.4, -1.1}) {
            List<Section.Cell> lamps = Section.of(straight(heading, 48)).stream().filter(c -> c.kind() == Section.Kind.LAMP).toList();
            assertEquals(4, lamps.size(), "heading " + heading);
            assertTrue(lamps.stream().allMatch(c -> c.pos().getY() == 47));
        }
    }

    @Test
    void piersStandOnTheGroundUnderTheBed() {
        Set<BlockPos> piers = Piers.under(straight(Math.PI / 2, 24), pos -> pos.getY() < 20, pos -> pos.getY() >= 20);
        assertEquals(20, piers.stream().mapToInt(BlockPos::getY).min().orElseThrow());
        assertEquals(38, piers.stream().mapToInt(BlockPos::getY).max().orElseThrow());
        assertEquals(2, piers.stream().map(BlockPos::getZ).distinct().count());
    }

    @Test
    void noPiersInABankOrOverAnAbyss() {
        TrackPath path = straight(0, 24);
        assertTrue(Piers.under(path, pos -> pos.getY() < 37, pos -> true).isEmpty());
        assertTrue(Piers.under(path, pos -> false, pos -> true).isEmpty());
    }
}
