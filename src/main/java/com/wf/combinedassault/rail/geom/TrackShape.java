package com.wf.combinedassault.rail.geom;

/** Immutable centreline of one track piece, addressed by chainage in {@code [0, length]}. */
public interface TrackShape {

    /** Arc length in space, blocks. */
    double length();

    /** Chainage outside the piece clamps to its ends. No allocation. */
    void sample(double chainage, TrackSample out);
}
