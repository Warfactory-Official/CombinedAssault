package com.wf.combinedassault.rail.station;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

import java.util.LinkedHashMap;
import java.util.Map;

/** Cells of the loader about the middle of the track under it: x to the lift, y from the track block, z along the track. */
final class LoaderFrame {

    /** Control cabinet. */
    static final BlockPos CORE = new BlockPos(3, 1, 1);
    static final Map<BlockPos, LoaderBlock.Part> CELLS = new LinkedHashMap<>();

    static {
        for (int side = -3; side <= 3; side += 6) {
            box(side, 0, -2, side, 0, 2);
            box(side, 1, -2, side, 6, -2);
            box(side, 1, 2, side, 6, 2);
            box(side, 3, -1, side, 3, 1);
        }
        box(3, 1, 0, 3, 10, 0);
        box(3, 1, -1, 3, 1, 1);
        box(3, 2, 1, 3, 2, 1);
        box(-3, 7, -2, 3, 7, 2);
        box(-1, 8, -1, 1, 8, 1);
        box(-3, 9, -2, 2, 9, 2);
        for (int x = -3; x <= 2; x++) {
            for (int z = -2; z <= 2; z++) {
                if (x == -3 || x == 2 || Math.abs(z) == 2) {
                    box(x, 10, z, x, 10, z);
                }
            }
        }
        CELLS.put(CORE, LoaderBlock.Part.CORE);
    }

    private LoaderFrame() {
    }

    private static void box(int x0, int y0, int z0, int x1, int y1, int z1) {
        BlockPos.betweenClosed(x0, y0, z0, x1, y1, z1).forEach(cell -> CELLS.put(cell.immutable(), LoaderBlock.Part.FULL));
    }

    /** {@code lift}: where local +x points. */
    static BlockPos turned(BlockPos cell, Direction lift) {
        return switch (lift) {
            case NORTH -> new BlockPos(cell.getZ(), cell.getY(), -cell.getX());
            case WEST -> new BlockPos(-cell.getX(), cell.getY(), -cell.getZ());
            case SOUTH -> new BlockPos(-cell.getZ(), cell.getY(), cell.getX());
            default -> cell;
        };
    }

    static BlockPos middle(BlockPos core, Direction lift) {
        return core.subtract(turned(CORE, lift));
    }

    static Vec3 chute(BlockPos core, Direction lift) {
        return Vec3.atBottomCenterOf(middle(core, lift));
    }
}
