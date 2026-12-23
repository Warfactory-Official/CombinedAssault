package com.wf.combinedassault.rail.geom;

/** One point of a track, written in place by {@link TrackShape#sample}. Blocks and radians. */
public final class TrackSample {

    public double x;
    public double y;
    public double z;
    /** From +X toward +Z. */
    public double heading;
    /** dy / ds, positive uphill in the direction of rising chainage. */
    public double grade;
    /** d(heading) / ds, 1 / blocks; positive turns toward +Z. */
    public double curvature;
    /** Same sign as the curvature it balances: unbalanced lateral = v^2 * curvature - g * sin(cant). */
    public double cant;

    /** The same point travelled the other way. */
    public void reverse() {
        heading = Math.IEEEremainder(heading + Math.PI, 2 * Math.PI);
        grade = -grade;
        curvature = -curvature;
        cant = -cant;
    }
}
