package com.wf.combinedassault.walker;

import com.wf.wflib.physics.api.CellTops;
import net.minecraft.util.Mth;

/** Ground the feet can use. */
@FunctionalInterface
interface Terrain extends CellTops {
    /** {@link #top(int, int, int)} at a point: hull pieces end inside a cell. */
    default double top(double px, int y, double pz) {
        return top(Mth.floor(px), y, Mth.floor(pz));
    }

    default Footing footing(double px, double py, double pz) {
        return Footing.GROUND;
    }
}
