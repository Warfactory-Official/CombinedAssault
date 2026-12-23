package com.wf.combinedassault.rail.consist;

/** Track geometry along the route, addressed by chainage in blocks (metres). */
public interface Line {
    /** dy / ds, positive uphill in increasing s. */
    double grade(double s);

    /** d(heading) / ds, 1/m; positive turns toward +Z. */
    double curvature(double s);

    /** Signed radians of cant; positive balances positive curvature. */
    double cant(double s);
}
