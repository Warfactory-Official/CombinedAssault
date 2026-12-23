package com.wf.combinedassault.rail.geom;

/** Constant-curvature plan segment; curvature is signed, positive turns toward +Z. */
public record Arc(double length, double curvature) implements PlanElement {

    public Arc {
        if (!Double.isFinite(length) || length <= 0) {
            throw new IllegalArgumentException("length must be finite and > 0: " + length);
        }
        if (!Double.isFinite(curvature) || curvature == 0) {
            throw new IllegalArgumentException("curvature must be finite and non-zero: " + curvature);
        }
    }
}
