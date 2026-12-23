package com.wf.combinedassault.rail.map;

/** How track hands power to a train. */
public enum Supply {
    OVERHEAD, THIRD_RAIL;

    int bit() {
        return 1 << ordinal();
    }
}
