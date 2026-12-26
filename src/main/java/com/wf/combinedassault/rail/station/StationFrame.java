package com.wf.combinedassault.rail.station;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

import java.util.LinkedHashSet;
import java.util.Set;

/** Cells of a station about the middle of the track under it: x to its working side, y from the track block, z along the track. */
public final class StationFrame {

    /** Core: control cabinet. */
    static final StationFrame LOADER = new StationFrame(new BlockPos(3, 1, 1));
    static final StationFrame UNLOADER = new StationFrame(new BlockPos(6, 1, 0));

    static final StationFrame FLUID = new StationFrame(new BlockPos(6, 1, 1));
    static final StationFrame CHARGER = new StationFrame(new BlockPos(5, 1, 2));
    static final StationFrame CRANE = new StationFrame(new BlockPos(10, 1, -7));

    static final StationFrame SHOP = new StationFrame(new BlockPos(-4, 2, 0));

    static {
        for (int side = -3; side <= 3; side += 6) {
            LOADER.box(side, 0, -2, side, 0, 2);
            LOADER.box(side, 1, -2, side, 6, -2);
            LOADER.box(side, 1, 2, side, 6, 2);
            LOADER.box(side, 3, -1, side, 3, 1);
        }
        LOADER.box(3, 1, 0, 3, 10, 0);
        LOADER.box(3, 1, -1, 3, 1, 1);
        LOADER.box(3, 2, 1, 3, 2, 1);
        LOADER.box(-3, 7, -2, 3, 7, 2);
        LOADER.box(-1, 8, -1, 1, 8, 1);
        LOADER.box(-3, 9, -2, 2, 9, 2);
        for (int x = -3; x <= 2; x++) {
            for (int z = -2; z <= 2; z++) {
                if (x == -3 || x == 2 || Math.abs(z) == 2) {
                    LOADER.box(x, 10, z, x, 10, z);
                }
            }
        }
        for (int end = -4; end <= 4; end += 8) {
            UNLOADER.box(-3, 0, end, -3, 6, end);
            UNLOADER.box(3, 0, end, 3, 6, end);
            UNLOADER.box(-3, 7, end, 3, 7, end);
            UNLOADER.box(-3, 6, end * 3 / 4, -3, 6, end * 3 / 4);
            UNLOADER.box(3, 6, end * 3 / 4, 3, 6, end * 3 / 4);
        }
        UNLOADER.box(-3, 7, -3, -3, 7, 3);
        for (int side = -1; side <= 1; side += 2) {
            UNLOADER.box(3, 7, side, 3, 7, side * 3);
            UNLOADER.box(-3, 8, side, 6, 8, side);
            UNLOADER.box(6, 0, side, 6, 7, side);
            UNLOADER.box(4, 1, side, 5, 3, side);
        }
        UNLOADER.box(4, 0, -1, 5, 1, 1);
        UNLOADER.box(6, 0, 0, 6, 1, 0);
        for (int side = -4; side <= 10; side += 14) {
            int in = side < 0 ? 1 : -1;
            CRANE.box(side, 8, -7, side, 9, 7);
            for (int end = -7; end <= 7; end += 14) {
                int way = -Integer.signum(end);
                CRANE.box(side, 0, end, side, 7, end);
                CRANE.box(side, 6, end + way, side, 7, end + way);
                CRANE.box(side, 7, end + 2 * way, side, 7, end + 2 * way);
                CRANE.box(side + in, 7, end, side + in, 8, end);
                CRANE.box(side + 2 * in, 8, end, side + 2 * in, 8, end);
                CRANE.box(-3, 9, end, 9, 9, end);
            }
        }
        CRANE.box(-4, 4, -6, -4, 4, 6);
        for (int side = -4; side <= 11; side += 15) {
            SHOP.box(side, 0, -10, side, 0, 10);
            SHOP.box(side, 6, -10, side, 6, 10);
            SHOP.box(side, 11, -10, side, 11, 10);
            for (int post = -10; post <= 10; post += 5) {
                SHOP.box(side, 1, post, side, 10, post);
                SHOP.box(side, 10, Math.max(-10, post - 1), side, 10, Math.min(10, post + 1));
            }
        }
        for (int deck = 4; deck <= 10; deck += 6) {
            SHOP.box(deck, 2, -7, deck, 2, 7);
            for (int leg = -5; leg <= 5; leg += 5) {
                SHOP.box(deck, 0, leg, deck, 1, leg);
            }
        }
        for (int end = -10; end <= 10; end += 20) {
            SHOP.box(-4, 13, end, 11, 13, end);
            for (int corner : new int[] {-4, -3, 10, 11}) {
                SHOP.box(corner, 12, end, corner, 12, end);
            }
        }
        SHOP.box(-4, 1, -1, -4, 2, 1);
        FLUID.box(3, 0, -2, 6, 0, 2);
        for (int end = -2; end <= 2; end += 4) {
            FLUID.box(3, 1, end, 3, 6, end);
        }
        FLUID.box(3, 7, -2, 4, 7, 2);
        FLUID.box(4, 1, -2, 6, 4, 0);
        FLUID.box(4, 1, 1, 6, 1, 2);
        FLUID.box(4, 2, 1, 4, 6, 1);
        FLUID.box(3, 6, 0, 3, 6, 1);
        CHARGER.box(-3, 0, -1, -3, 0, 1);
        CHARGER.box(3, 0, -2, 5, 0, 2);
        for (int end = -1; end <= 1; end += 2) {
            CHARGER.box(-3, 1, end, -3, 6, end);
            CHARGER.box(3, 1, end, 3, 6, end);
        }
        CHARGER.box(-3, 4, 0, -3, 4, 0);
        CHARGER.box(-3, 6, 0, -3, 6, 0);
        CHARGER.box(3, 1, 0, 3, 6, 0);
        CHARGER.box(-3, 7, -1, 3, 7, 1);
        CHARGER.box(0, 8, 0, 0, 8, 0);
        CHARGER.box(4, 1, -2, 5, 4, 1);
        CHARGER.box(4, 5, -1, 5, 5, 0);
        CHARGER.box(4, 1, 2, 5, 1, 2);
    }

    final BlockPos core;
    final Set<BlockPos> cells = new LinkedHashSet<>();

    private StationFrame(BlockPos core) {
        this.core = core;
    }

    private void box(int x0, int y0, int z0, int x1, int y1, int z1) {
        BlockPos.betweenClosed(new BlockPos(x0, y0, z0), new BlockPos(x1, y1, z1)).forEach(cell -> cells.add(cell.immutable()));
    }

    /** Along the track from the middle to the outer face. */
    double half() {
        return cells.stream().mapToInt(cell -> Math.abs(cell.getZ())).max().orElseThrow() + 0.5;
    }

    /** {@code way}: where local +x points. */
    static BlockPos turned(BlockPos cell, Direction way) {
        return switch (way) {
            case NORTH -> new BlockPos(cell.getZ(), cell.getY(), -cell.getX());
            case WEST -> new BlockPos(-cell.getX(), cell.getY(), -cell.getZ());
            case SOUTH -> new BlockPos(-cell.getZ(), cell.getY(), cell.getX());
            default -> cell;
        };
    }

    BlockPos middle(BlockPos core, Direction way) {
        return core.subtract(turned(this.core, way));
    }

    Vec3 foot(BlockPos core, Direction way) {
        return Vec3.atBottomCenterOf(middle(core, way));
    }
}
